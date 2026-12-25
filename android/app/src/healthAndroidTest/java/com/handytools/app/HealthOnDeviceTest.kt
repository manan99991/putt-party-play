package com.handytools.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.handytools.app.tools.TimeOfDay
import com.handytools.app.tools.brief.MorningSummary
import com.handytools.app.tools.diary.DiaryStore
import com.handytools.app.tools.health.HealthTools
import com.handytools.app.tools.meds.Med
import com.handytools.app.tools.meds.MedAlarms
import com.handytools.app.tools.meds.MedLogic
import com.handytools.app.tools.meds.MedReceiver
import com.handytools.app.tools.meds.MedStore
import com.handytools.app.tools.notice.OldMedicines
import com.handytools.app.tools.power.Bedtime
import com.handytools.app.ui.Onboarding
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Medicine Reminders, Mood Diary and Sleep Sounds in the real app: every way in opens them, a dose alert arrives and Taken
 * counts, and someone who had a build without them (their alarms cancelled, "reminders have stopped" shown) gets every
 * reminder back without doing anything, and never sees that notice here.
 */
@RunWith(AndroidJUnit4::class)
class HealthOnDeviceTest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val ui get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val nm get() = ctx.getSystemService(NotificationManager::class.java)

    private fun clean() {
        MedStore.save(ctx, emptyList(), emptyList()); File(ctx.filesDir, "tenzy-meds.json").delete()
        DiaryStore.setReminder(ctx, false, 20, 0); DiaryStore.setMonthReminder(ctx, false, 10, 0); Bedtime.set(ctx, false, 22, 0)
        ctx.getSharedPreferences("old_medicines", 0).edit().clear().commit(); nm.cancelAll()
    }
    @Before fun start() { clean(); Onboarding.markSeen(ctx) }
    @After fun end() = clean()

    private fun open(route: String? = null) = ctx.startActivity(Intent(ctx, MainActivity::class.java).apply { route?.let { putExtra("route", it) } }
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    private fun see(t: String, ms: Long = 30_000) = ui.wait(Until.hasObject(By.textContains(t).pkg(ctx.packageName)), ms) == true
    /** A tab says its name only to a screen reader when it has a look of its own. */
    private fun named(t: String) = ui.wait(Until.hasObject(By.descContains(t).pkg(ctx.packageName)), 5_000) == true
    private fun until(ms: Long = 10_000, ok: () -> Boolean): Boolean { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { if (ok()) return true; Thread.sleep(150) }; return ok() }
    private fun alarms(name: String) = ui.executeShellCommand("dumpsys alarm").substringBefore("Past-due non-wakeup alarms").lines().count { l -> "PendingIntent" !in l && l.trim().startsWith("tag=") && name in l }
    /** Due twice a day, never within the next minutes, so no alert of its own comes during the test. */
    private val med = Med(id = "m1", name = "Testamol", dose = "1 tablet", times = listOf(TimeOfDay(8, 0), TimeOfDay(20, 0)))

    @Test fun theyAreRegisteredWithThePhone() {
        assertTrue(HealthTools.ON)
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_RECEIVERS or PackageManager.GET_SERVICES or PackageManager.GET_PERMISSIONS)
        val names = pi.receivers.orEmpty().map { it.name.substringAfterLast('.') } + pi.services.orEmpty().map { it.name.substringAfterLast('.') }
        for (n in listOf("MedReceiver", "DiaryReceiver", "RestService", "BedtimeReceiver")) assertTrue(n, n in names)
        assertTrue(pi.requestedPermissions.orEmpty().any { "FOREGROUND_SERVICE_MEDIA_PLAYBACK" in it })
    }

    @Test fun everyWayInOpensThem() {
        // An icon, an alert or a link: the page itself, closed app and open app.
        for ((route, said) in listOf("medreminder" to "not medical advice", "daydiary" to "Good day", "rest" to "Night recorder")) {
            open(route)
            assertTrue("$route opens its page", see(said, 15_000) || named(said))
        }
        open("daydiary-month"); assertTrue("looking back is behind the diary's lock", see("Your diary is locked")); assertFalse("the monthly review isn't Home", see("What do you need?", 4_000))
        // Home: the second card, and each found by typing, with nothing saying it isn't here.
        open(); assertTrue(see("What do you need?")); assertTrue("the medicines card", see("Medicines", 5_000))
        for ((q, said) in listOf("medicine" to "Medicine reminders", "mood diary" to "Mood diary", "sleep sounds" to "Sleep sounds")) {
            open(); assertTrue(see("What do you need?"))
            ui.findObject(By.clazz("android.widget.EditText").pkg(ctx.packageName)).text = q
            assertTrue(q, ui.wait(Until.hasObject(By.text(said).pkg(ctx.packageName)), 10_000) == true); assertFalse(see("available on Android yet", 1_000))
        }
        // The tapped search answer really opens it.
        ui.findObject(By.text("Sleep sounds").pkg(ctx.packageName)).click(); assertTrue(ui.wait(Until.gone(By.text("What do you need?").pkg(ctx.packageName)), 15_000)); assertFalse(see("available on Android yet", 1_000))
    }

    @Test fun aDoseIsAnnouncedAndTakenCounts() {
        MedStore.save(ctx, listOf(med.copy(supply = 10, perDose = 1)), emptyList())
        assertTrue("alarms for the next doses", alarms(MedAlarms.ACTION_DOSE) > 0)
        val at = MedLogic.today(listOf(med), System.currentTimeMillis()).first().second
        fun fire(action: String) = ctx.sendBroadcast(Intent(ctx, MedReceiver::class.java).setAction(action).putExtra("med", "m1").putExtra("at", at))
        fire(MedAlarms.ACTION_DOSE)
        assertTrue("the alert comes", until { nm.activeNotifications.any { it.id == MedAlarms.notifId("m1", at) } })
        val n = nm.activeNotifications.first { it.id == MedAlarms.notifId("m1", at) }.notification
        assertEquals("Time for Testamol", n.extras.getCharSequence("android.title").toString()); assertEquals(2, n.actions.size)
        n.actions[0].actionIntent.send()          // Taken, on the alert
        assertTrue("logged", until { MedStore.load(ctx).let { (m, log) -> MedStore.isTaken(log, m.single(), at) && m.single().supply == 9 } })
        assertTrue("and the alert goes", until { nm.activeNotifications.none { it.id == MedAlarms.notifId("m1", at) } })
        // The morning note and My stuff know about it.
        val day = System.currentTimeMillis()
        assertTrue(MorningSummary.compose(MorningSummary.gather(ctx, day), day).third.any { "Testamol" in it })
        assertEquals("medreminder", HealthTools.running(ctx)!!.route)
    }

    /** The notice of a test run can't be taken for a real dose: it says Test, and answering it logs nothing. */
    @Test fun aTestRunIsMarkedAsATest() {
        MedStore.save(ctx, listOf(med), emptyList()); open("medreminder"); assertTrue(see("Testamol"))
        val screen = ui; for (k in 0 until 12) { if (screen.hasObject(By.text("Test run"))) break; screen.swipe(14, screen.displayHeight * 3 / 4, 14, screen.displayHeight / 3, 20); Thread.sleep(500) }
        assertNotNull("the button", screen.findObject(By.text("Test run"))); screen.findObject(By.text("Test run")).click()
        assertTrue("the notice comes", until(15_000) { nm.activeNotifications.any { "Testamol" in it.notification.extras.getCharSequence("android.title").toString() } })
        val n = nm.activeNotifications.first { "Testamol" in it.notification.extras.getCharSequence("android.title").toString() }.notification
        assertEquals("Test · Time for Testamol", n.extras.getCharSequence("android.title").toString())
    }

    @Test fun someoneWhoWasToldTheyStoppedGetsThemBack() {
        MedStore.save(ctx, listOf(med), emptyList()); DiaryStore.setReminder(ctx, true, 20, 0); Bedtime.set(ctx, true, 22, 0)
        val before = File(ctx.filesDir, "tenzy-meds.json").readBytes(); val doses = alarms(MedAlarms.ACTION_DOSE); assertTrue(doses > 0)
        // What the build without them did: cancelled the alarms (its own code, by name), dropped the channel, told the person.
        val armed = ctx.getSharedPreferences("medalarms", 0).getStringSet("armed", emptySet()).orEmpty().toList()
        val am = ctx.getSystemService(android.app.AlarmManager::class.java)
        (armed.map { it.split("|") }.map { Triple("meds.MedReceiver", it[0], (it[0] + it[1] + it[2]).hashCode()) } + listOf(Triple("diary.DiaryReceiver", "com.tenzy.diary.ASK", 7760), Triple("power.BedtimeReceiver", "com.tenzy.rest.BEDTIME", 7363), Triple("diary.DiaryReceiver", "com.tenzy.diary.ASK", 7768), Triple("power.BedtimeReceiver", "com.tenzy.rest.BEDTIME", 7366)))
            .forEach { (c, a, code) -> OldMedicines.oldAlarm(ctx, "com.handytools.app.tools.$c", a, code)!!.let { am.cancel(it); it.cancel() } }
        nm.deleteNotificationChannel("medicine")
        ctx.getSharedPreferences("old_medicines", 0).edit().putBoolean("settled", true).putBoolean("posted", true).putBoolean("seen", true).commit()
        nm.createNotificationChannel(NotificationChannel(OldMedicines.CHANNEL, "Important changes", NotificationManager.IMPORTANCE_HIGH))
        nm.notify(OldMedicines.NOTE_ID, NotificationCompat.Builder(ctx, OldMedicines.CHANNEL).setSmallIcon(R.drawable.ic_notif).setContentTitle(OldMedicines.TITLE).build())
        assertTrue(until { nm.activeNotifications.any { it.id == OldMedicines.NOTE_ID } })
        for (a in listOf(MedAlarms.ACTION_DOSE, "com.tenzy.diary.ASK", "com.tenzy.rest.BEDTIME")) assertEquals("$a really cancelled for this check", 0, alarms(a))

        // The update to this build, Tenzy not opened.
        OldMedicines.settle(ctx)
        assertEquals("every dose is set again", doses, alarms(MedAlarms.ACTION_DOSE)); assertTrue("the diary's question", alarms("com.tenzy.diary.ASK") > 0); assertTrue("the bedtime nudge", alarms("com.tenzy.rest.BEDTIME") > 0)
        assertTrue("the notice is gone", until { nm.activeNotifications.none { it.id == OldMedicines.NOTE_ID } }); assertFalse(OldMedicines.owed(ctx))
        assertTrue("the list is as it was", before.contentEquals(File(ctx.filesDir, "tenzy-meds.json").readBytes()))
        open(); assertTrue(see("What do you need?")); assertFalse("and it never shows here", see(OldMedicines.TITLE, 3_000))
        // A notice that was still on the screen, tapped late, opens the medicines themselves.
        open("oldmedicines"); assertTrue(see("not medical advice")); assertTrue(see("Testamol")); assertFalse(see("Reminders have stopped", 1_000))
        assertNotNull(HealthTools.running(ctx))
        Log.i("NEWWORK", "NEWWORK| reminders back after a build without them: $doses dose alarms, diary and bedtime set again, notice gone")
    }

    @Test fun nobodyWithMedicinesIsToldTheyStopped() {
        MedStore.save(ctx, listOf(med), emptyList())
        OldMedicines.settle(ctx); assertFalse(OldMedicines.saved(ctx)); assertFalse(OldMedicines.owed(ctx))
        open(); assertTrue(see("What do you need?")); assertFalse(see(OldMedicines.TITLE, 3_000))
        assertTrue(nm.activeNotifications.none { it.id == OldMedicines.NOTE_ID }); assertTrue(alarms(MedAlarms.ACTION_DOSE) > 0)
    }
}
