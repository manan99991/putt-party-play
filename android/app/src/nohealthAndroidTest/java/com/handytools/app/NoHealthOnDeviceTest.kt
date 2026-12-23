package com.handytools.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.handytools.app.tools.builder.OwnReminders
import com.handytools.app.tools.health.HealthTools
import com.handytools.app.tools.notice.OldMedicines
import com.handytools.app.ui.Onboarding
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The build without health tools, used the way people use it (the real app, opened and tapped): no way in to any of them,
 * an honest "not yet" when asked, and for someone who had medicines saved, their alarms gone, one clear notice, and the
 * list to read and take away, with the saved file untouched.
 */
@RunWith(AndroidJUnit4::class)
class NoHealthOnDeviceTest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val ui get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val nm get() = ctx.getSystemService(NotificationManager::class.java)
    private val file get() = File(ctx.filesDir, "tenzy-meds.json")
    private val json = """{"meds":[{"id":"m1","name":"Testamol","dose":"1 tablet","note":"with food","pattern":"daily","times":[{"hour":8,"minute":0},{"hour":20,"minute":0}],"start":0}],"log":[{"med":"m1","at":1,"taken":2}]}"""

    private fun clean() { file.delete(); ctx.getSharedPreferences("old_medicines", 0).edit().clear().commit(); ctx.getSharedPreferences("medalarms", 0).edit().clear().commit(); nm.cancelAll() }
    @Before fun start() { clean(); Onboarding.markSeen(ctx) }
    @After fun end() = clean()

    private fun open(route: String? = null) = ctx.startActivity(Intent(ctx, MainActivity::class.java).apply { route?.let { putExtra("route", it) } }
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    private fun see(t: String, ms: Long = 30_000) = ui.wait(Until.hasObject(By.textContains(t).pkg(ctx.packageName)), ms) == true
    private fun tap(t: String) = ui.wait(Until.findObject(By.text(t).pkg(ctx.packageName)), 20_000).click()

    /** An alarm exactly as the old version armed it. */
    private fun oldAlarm(cls: String, action: String, code: Int): PendingIntent = PendingIntent.getBroadcast(ctx, code,
        Intent(action).setComponent(ComponentName(ctx.packageName, "com.handytools.app.tools.$cls")).putExtra("med", "m1"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        .also { ctx.getSystemService(AlarmManager::class.java).setWindow(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 3_600_000, 60_000, it) }

    /** Alarms of the removed tools the phone still has to ring (its log of past ones doesn't count). */
    private fun oldAlarms(): Int = ui.executeShellCommand("dumpsys alarm").substringBefore("Past-due non-wakeup alarms").lines().count { l -> "PendingIntent" !in l && l.trim().startsWith("tag=") && listOf("MedReceiver", "DiaryReceiver", "BedtimeReceiver", "com.tenzy.med.", "com.tenzy.diary.", "com.tenzy.rest.").any { it in l } }

    @Test fun nothingOfTheirsIsRegistered() {
        assertFalse(HealthTools.ON)
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_RECEIVERS or PackageManager.GET_SERVICES or PackageManager.GET_PERMISSIONS)
        val names = pi.receivers.orEmpty().map { it.name } + pi.services.orEmpty().map { it.name }
        assertEquals(emptyList<String>(), names.filter { n -> listOf("MedReceiver", "DiaryReceiver", "RestService", "BedtimeReceiver").any { it in n } })
        assertFalse(pi.requestedPermissions.orEmpty().any { "MEDIA_PLAYBACK" in it })
        for (c in listOf("meds.MedStore", "diary.DiaryStore", "power.RestAudio", "power.NoiseSynth")) assertNull(c, runCatching { Class.forName("com.handytools.app.tools.$c") }.getOrNull())
        for (a in listOf("art_medreminder", "art_daydiary", "art_rest", "art_fy_dose")) assertEquals(a, 0, ctx.resources.getIdentifier(a, "drawable", ctx.packageName))
    }

    @Test fun someoneWithMedicinesIsToldOnceAndKeepsTheirList() {
        file.writeText(json); val before = file.readBytes()
        val diary = File(ctx.filesDir, "daydiary/2026-12-01.day").also { it.parentFile!!.mkdirs(); it.writeBytes(byteArrayOf(1, 2, 3)) }
        val clip = File(ctx.filesDir, "Rest/night.wav").also { it.parentFile!!.mkdirs(); it.writeBytes(ByteArray(64) { 9 }) }
        val at = System.currentTimeMillis() + 3_600_000
        ctx.getSharedPreferences("medalarms", 0).edit().putStringSet("armed", setOf("com.tenzy.med.DOSE|m1|$at", "com.tenzy.med.FOLLOW|m1|$at")).commit()
        oldAlarm("meds.MedReceiver", "com.tenzy.med.DOSE", ("com.tenzy.med.DOSE" + "m1" + at).hashCode())
        oldAlarm("meds.MedReceiver", "com.tenzy.med.FOLLOW", ("com.tenzy.med.FOLLOW" + "m1" + at).hashCode())
        oldAlarm("diary.DiaryReceiver", "com.tenzy.diary.ASK", 7760); oldAlarm("diary.DiaryReceiver", "com.tenzy.diary.MONTH", 7770)
        oldAlarm("power.BedtimeReceiver", "com.tenzy.rest.BEDTIME", 7363)
        nm.createNotificationChannel(NotificationChannel("medicine", "Medicine reminders", NotificationManager.IMPORTANCE_HIGH))
        assertNotNull("the old alarms are really set for this check", OldMedicines.oldAlarm(ctx, "com.handytools.app.tools.meds.MedReceiver", "com.tenzy.med.DOSE", ("com.tenzy.med.DOSE" + "m1" + at).hashCode()))
        assertTrue("and the phone holds them", oldAlarms() > 0)

        // What the phone runs right after an update, without Tenzy being opened.
        OldMedicines.settle(ctx)
        assertNull(OldMedicines.oldAlarm(ctx, "com.handytools.app.tools.meds.MedReceiver", "com.tenzy.med.DOSE", ("com.tenzy.med.DOSE" + "m1" + at).hashCode()))
        assertNull(OldMedicines.oldAlarm(ctx, "com.handytools.app.tools.power.BedtimeReceiver", "com.tenzy.rest.BEDTIME", 7363))
        assertEquals("none is left on the phone", 0, oldAlarms())
        assertNull("its alert setting is gone", nm.getNotificationChannel("medicine"))
        val end = System.currentTimeMillis() + 5_000
        while (nm.activeNotifications.none { it.id == OldMedicines.NOTE_ID } && System.currentTimeMillis() < end) Thread.sleep(100)
        val n = nm.activeNotifications.single { it.id == OldMedicines.NOTE_ID }.notification
        assertEquals("Medicine reminders have stopped", n.extras.getCharSequence("android.title").toString())
        assertTrue(n.extras.getCharSequence("android.bigText").toString().contains("Don't rely on Tenzy for your doses"))
        assertNotNull("a tap opens the list", n.contentIntent)

        // Opened: the notice is over Home and stays until it's answered.
        open(); assertTrue(see("Medicine reminders have stopped"))
        ui.pressBack(); Thread.sleep(800); assertTrue("Back doesn't dismiss it", see("Don't rely on Tenzy", 5_000))
        tap("See my list")
        assertTrue(see("Testamol")); assertTrue(see("8:00 AM, 8:00 PM")); assertTrue(see("with food"))
        tap("Copy"); assertTrue(see("Copied."))
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val clipText = ctx.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
            assertTrue(clipText, clipText.contains("Testamol") && clipText.contains("1 tablet") && clipText.contains("8:00 AM, 8:00 PM"))
        }
        tap("Share my list"); assertTrue("the phone's share sheet opens", ui.wait(Until.gone(By.text("Share my list").pkg(ctx.packageName)), 15_000)); ui.pressBack()
        assertFalse("read, so it isn't owed again", OldMedicines.owed(ctx))
        assertTrue("and its alert is gone", nm.activeNotifications.none { it.id == OldMedicines.NOTE_ID })
        open(); assertTrue(see("What do you need?")); assertFalse("told once", see("Medicine reminders have stopped", 3_000))
        OldMedicines.settle(ctx); Thread.sleep(500); assertTrue("never posted twice", nm.activeNotifications.none { it.id == OldMedicines.NOTE_ID })

        // An old alert or icon for the medicine page opens the list, and Settings still leads to it.
        open("medreminder"); assertTrue(see("Your saved medicine list")); assertTrue(see("Testamol"))
        // Nothing they saved was touched.
        assertTrue(before.contentEquals(file.readBytes())); assertTrue(byteArrayOf(1, 2, 3).contentEquals(diary.readBytes())); assertEquals(64L, clip.length())
        diary.delete(); clip.delete()
        Log.i("NEWWORK", "NEWWORK| medicine notice: alarms cleared, told once, list read, copied and shared, file untouched")
    }

    @Test fun oldPagesOpenHomeAndNobodyElseSeesTheNotice() {
        assertFalse(OldMedicines.owed(ctx))
        for (r in listOf("medreminder", "daydiary", "daydiary-month", "rest")) { open(r); assertTrue("$r opens Home", see("What do you need?")) }
        assertFalse(see("Medicine reminders have stopped", 2_000))
        // Already open, then an old icon is tapped.
        ctx.startActivity(Intent(ctx, MainActivity::class.java).putExtra("route", "rest").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        Thread.sleep(1_500); assertTrue(see("What do you need?"))
        assertTrue("Home's second card is the day's plan", see("Plan my day", 5_000)); assertFalse(see("Medicines", 1_500))
    }

    @Test fun askingOnHomeSaysNotYetAndSetsNothing() {
        val had = OwnReminders.load(ctx).size
        for ((q, said) in listOf("remind me to take my pills every day at 8am" to "Medicine reminders aren't available on Android yet", "sleep sounds" to "Sleep sounds aren't available on Android yet", "mood diary" to "A mood diary isn't available on Android yet")) {
            open(); assertTrue(see("What do you need?"))
            ui.findObject(By.clazz("android.widget.EditText").pkg(ctx.packageName)).text = q
            assertTrue(q, see(said, 10_000)); assertTrue("a way to ask for it", see("Tell the developer", 5_000))
            assertFalse("no other offer beside it", see("Set this reminder", 1_000) || see("Build it for me", 1_000))
            ui.pressEnter(); Thread.sleep(600)
        }
        assertEquals("no plain reminder was made instead", had, OwnReminders.load(ctx).size)
    }

    @Test fun describeItSaysNotYet() {
        open("builder"); assertTrue(see("Describe it"))
        ui.findObject(By.clazz("android.widget.EditText").pkg(ctx.packageName)).text = "remind me when to take my medicine and count the pills"
        ui.pressBack(); Thread.sleep(600)
        tap("Build it for me")
        assertTrue(see("Medicine reminders aren't available on Android yet", 10_000)); assertTrue(see("Tell the developer", 5_000))
    }
}
