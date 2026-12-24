package com.handytools.app

import android.app.NotificationManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.TimeOfDay
import com.handytools.app.tools.builder.VideoSteps
import com.handytools.app.tools.meds.Med
import com.handytools.app.tools.meds.MedStore
import com.handytools.app.tools.meds.Pattern
import com.handytools.app.tools.power.ConverterEngine
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Calendar

/** Only looks at what 1.0.24 does, and writes it down. Never merge. */
@RunWith(AndroidJUnit4::class)
class Look24OnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private fun log(s: String) { Log.i("NEWWORK", "NEWWORK| $s") }

    @Test fun thePlace() {
        val room = File(ctx.cacheDir, "look").apply { mkdirs() }
        for (n in listOf("located.mp4", "located-plain.mov", "located-ordinary.mp4", "located-face.mp4", "located-face.mov")) {
            val f = File(room, n).also { o -> inst.context.assets.open("look/$n").use { i -> o.outputStream().use { i.copyTo(it) } } }; val u = Uri.fromFile(f)
            val jobs = listOf<Pair<String, suspend () -> File?>>("To MP4" to { VideoSteps.toMp4(ctx, u) }, "Mute" to { VideoSteps.mute(ctx, u) }, "Turn" to { VideoSteps.rotate(ctx, u, 90) }, "Trim" to { VideoSteps.trim(ctx, u, 0, 2_000) }, "Hide faces and location" to { File(room, "h-${System.nanoTime()}.mp4").also { o -> com.handytools.app.tools.power.ScrubberEngine.scrubVideo(ctx, u, o, true, true) } }, "2x" to { VideoSteps.speed(ctx, u, 2.0) },
                "Convert, page" to { export(u, File(room, "c.mp4"), false) }, "Mute, page" to { export(u, File(room, "m.mp4"), true) })
            for ((name, make) in jobs) { val o = runBlocking { runCatching { make() }.getOrNull() }
                val p = o?.let { x -> MediaMetadataRetriever().run { try { setDataSource(x.path); extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION) } finally { release() } } }
                val raw = o?.readBytes()?.let { String(it, Charsets.ISO_8859_1) }.orEmpty()
                log("1.0.24, $n, $name: ${if (o == null) "nothing made" else "place $p, in the bytes ${listOf("+41.78", "+52.50", "ISO6709", "Tenzy test").filter { it in raw }}"}") } }
    }

    private suspend fun export(u: Uri, out: File, mute: Boolean): File? { out.delete(); val done = java.util.concurrent.CountDownLatch(1); var bad = false
        inst.runOnMainSync { ConverterEngine.startVideoExport(ctx, u, null, out, object : androidx.media3.transformer.Transformer.Listener {
            override fun onCompleted(composition: androidx.media3.transformer.Composition, result: androidx.media3.transformer.ExportResult) { done.countDown() }
            override fun onError(composition: androidx.media3.transformer.Composition, result: androidx.media3.transformer.ExportResult, e: androidx.media3.transformer.ExportException) { bad = true; done.countDown() } }, mute) }
        done.await(120, java.util.concurrent.TimeUnit.SECONDS); return out.takeIf { !bad && it.length() > 0 } }

    @Test fun onceAWeek() {
        val day = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 5) }.get(Calendar.DAY_OF_WEEK)
        MedStore.save(ctx, listOf(Med(id = "week", name = "Week Pill", times = listOf(TimeOfDay(8, 0)), pattern = Pattern.WEEKDAYS, weekdays = setOf(day))), emptyList())
        log("1.0.24, a medicine due in five days: alarms set ${ctx.getSharedPreferences("medalarms", 0).getStringSet("armed", emptySet())}")
        MedStore.save(ctx, emptyList(), emptyList())
    }

    @Test fun aPhoneLyingStill() {
        val ui = androidx.test.uiautomator.UiDevice.getInstance(inst); val nm = ctx.getSystemService(NotificationManager::class.java); nm.cancelAll()
        val at = System.currentTimeMillis() / 60_000 * 60_000 + 3 * 60_000L; val c = Calendar.getInstance().apply { timeInMillis = at }
        MedStore.save(ctx, listOf(Med(id = "still", name = "Still Pill", times = listOf(TimeOfDay(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))))), emptyList())
        ui.executeShellCommand("dumpsys battery unplug"); ui.sleep(); Thread.sleep(2_000); log("1.0.24 still phone: " + ui.executeShellCommand("dumpsys deviceidle force-idle").trim())
        val end = System.currentTimeMillis() + 20 * 60_000L; var came = false
        while (!came && System.currentTimeMillis() < end) { came = nm.activeNotifications.any { "Still Pill" in it.notification.extras.getCharSequence("android.title").toString() }; Thread.sleep(500) }
        log("1.0.24 still phone: ${if (came) "rang ${(System.currentTimeMillis() - at) / 1000} s after its time" else "nothing in 17 minutes after its time"}, state ${ui.executeShellCommand("dumpsys deviceidle get deep").trim()}")
        ui.executeShellCommand("dumpsys deviceidle unforce"); ui.executeShellCommand("dumpsys battery reset"); MedStore.save(ctx, emptyList(), emptyList())
    }
}
