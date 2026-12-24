package com.handytools.app

import android.app.NotificationManager
import android.content.Context
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.handytools.app.tools.TimeOfDay
import com.handytools.app.tools.health.HealthTools
import com.handytools.app.tools.meds.Med
import com.handytools.app.tools.meds.MedAlarms
import com.handytools.app.tools.meds.MedLogic
import com.handytools.app.tools.meds.MedStore
import com.handytools.app.tools.meds.Pattern
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Calendar

/** No medicine reminder gets lost: not on a phone that lies still, not over a restart, not when snoozed, not once a week. */
@RunWith(AndroidJUnit4::class)
class MedicineAlarmsOnDeviceTest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val ui get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val nm get() = ctx.getSystemService(NotificationManager::class.java)
    private fun log(s: String) { Log.i("NEWWORK", "NEWWORK| $s") }
    private fun until(ms: Long, ok: () -> Boolean): Boolean { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { if (ok()) return true; Thread.sleep(250) }; return ok() }
    private fun titles() = nm.activeNotifications.map { it.notification.extras.getCharSequence("android.title").toString() }
    private fun alarms(name: String) = ui.executeShellCommand("dumpsys alarm").substringBefore("Past-due non-wakeup alarms").lines().count { l -> "PendingIntent" !in l && l.trim().startsWith("tag=") && name in l }
    private fun clock(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms }.let { TimeOfDay(it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.MINUTE)) }
    private fun minute(ms: Long) = ms / 60_000 * 60_000
    private fun armed() = ctx.getSharedPreferences("medalarms", 0).getStringSet("armed", emptySet()).orEmpty()
    @Before fun start() { ctx.getSharedPreferences("medalarms", 0).edit().clear().commit(); ctx.getSharedPreferences("medcare", 0).edit().clear().commit(); MedStore.save(ctx, emptyList(), emptyList()); nm.cancelAll() }
    @After fun end() { ui.executeShellCommand("dumpsys deviceidle unforce"); ui.executeShellCommand("dumpsys battery reset"); start() }

    @Test fun aPhoneLyingStillStillRings() {
        val at = minute(System.currentTimeMillis()) + 3 * 60_000L
        MedStore.save(ctx, listOf(Med(id = "still", name = "Still Pill", times = listOf(clock(at)))), emptyList())
        ui.executeShellCommand("dumpsys battery unplug"); ui.sleep(); Thread.sleep(2_000); log("still phone: " + ui.executeShellCommand("dumpsys deviceidle force-idle").trim())
        Thread.sleep(5_000); log("state " + ui.executeShellCommand("dumpsys deviceidle get deep").trim())
        val came = until(25 * 60_000L) { titles().any { "Still Pill" in it } }
        log("still phone: ${if (came) "rang ${(System.currentTimeMillis() - at) / 1000} s after its time" else "nothing in 25 minutes"}, state ${ui.executeShellCommand("dumpsys deviceidle get deep").trim()}")
        assertTrue("it rings", came)
        nm.cancelAll(); ui.executeShellCommand("dumpsys deviceidle unforce"); assertTrue("and only once", !until(60_000) { titles().any { "Still Pill" in it } })
    }

    @Test fun aDoseWhileThePhoneWasOffIsToldOfOnce() {
        val at = minute(System.currentTimeMillis()) - 2 * 3_600_000L
        val m = Med(id = "off", name = "Off Pill", times = listOf(clock(at)), start = at - 5 * MedLogic.DAY)
        MedStore.save(ctx, listOf(m), emptyList()); val p = ctx.getSharedPreferences("medalarms", 0)
        fun wasSet() = p.edit().putStringSet("armed", armed() + "${MedAlarms.ACTION_DOSE}|off|$at").commit()
        wasSet(); HealthTools.boot(ctx); assertTrue("told", until(10_000) { titles().any { "Did you take your Off Pill" in it } })
        nm.cancelAll(); HealthTools.boot(ctx); assertTrue("once", !until(5_000) { titles().any { "Off Pill" in it } })
        MedStore.setTaken(ctx, "off", at, true); wasSet(); HealthTools.boot(ctx); assertTrue("not when it was taken", !until(5_000) { titles().any { "Off Pill" in it } })
    }

    @Test fun onceAWeekKeepsComing() {
        val day = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 5) }.get(Calendar.DAY_OF_WEEK)
        MedStore.save(ctx, listOf(Med(id = "week", name = "Week Pill", pattern = Pattern.WEEKDAYS, weekdays = setOf(day))), emptyList())
        val due = armed().single().split("|")[2].toLong(); assertEquals(day, Calendar.getInstance().apply { timeInMillis = due }.get(Calendar.DAY_OF_WEEK)); assertTrue(alarms(MedAlarms.ACTION_DOSE) > 0)
    }

    @Test fun aSnoozeOutlivesARestart() {
        val at = MedLogic.startOfDay(System.currentTimeMillis())
        MedStore.save(ctx, listOf(Med(id = "zz", name = "Snooze Pill", times = listOf(clock(at)), start = at - MedLogic.DAY)), emptyList())
        MedAlarms.snooze(ctx, "zz", at, 2); HealthTools.boot(ctx); assertTrue(alarms(MedAlarms.ACTION_AGAIN) > 0)
        assertTrue("it comes back", until(12 * 60_000L) { titles().any { "Snooze Pill" in it } })
    }
}
