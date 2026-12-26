package com.handytools.app

import android.media.MediaExtractor
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.DamagedFile
import com.handytools.app.tools.builder.VideoSteps
import com.handytools.app.tools.power.VideoMake
import com.handytools.app.tools.power.VideoRescue
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** 25 Dec: a damaged video through Trim, Mute and To MP4 (the Video page and Build your own): the best that can be made, or a plain word that it's damaged. Never a crash, never an empty file. */
@RunWith(AndroidJUnit4::class)
class DamagedVideoOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx get() = inst.targetContext
    private fun asset(n: String) = File(ctx.cacheDir, n).also { f -> inst.context.assets.open("tools-a/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun pictures(f: File): Int { val x = MediaExtractor(); return try { x.setDataSource(f.path); val t = (0 until x.trackCount).first { x.getTrackFormat(it).getString("mime")!!.startsWith("video/") }; x.selectTrack(t); var n = 0; while (x.sampleTime >= 0) { n++; if (!x.advance()) break }; n } catch (_: Throwable) { 0 } finally { x.release() } }

    @Test fun damagedVideosGiveTheBestThereIsOrSaySo() {
        // A stuck export gives up after StillMoving.LIMIT standing still (10 min for people); 18 jobs of 10 min each made run 51875810444 look hung for 3.5 h.
        com.handytools.app.tools.StillMoving.LIMIT = 30_000L
        try { run() } finally { com.handytools.app.tools.StillMoving.LIMIT = 600_000L }
    }
    private fun run() {
        val whole = asset("pace-30.mp4"); val bytes = whole.readBytes(); val wrong = ArrayList<String>()
        // Cut off part way (a download that broke off), and with a stretch of noise in the middle.
        val cut = File(ctx.cacheDir, "cut.mp4").also { it.writeBytes(bytes.copyOf(bytes.size * 6 / 10)) }
        val noisy = File(ctx.cacheDir, "noisy.mp4").also { f -> val b = bytes.copyOf(); for (i in b.size / 2 until minOf(b.size, b.size / 2 + 20_000)) b[i] = (i * 31).toByte(); f.writeBytes(b) }
        val junk = File(ctx.cacheDir, "junk.mp4").also { it.writeBytes(ByteArray(50_000) { i -> (i * 7).toByte() }) }
        for (src in listOf(cut, noisy, junk)) {
            val u = Uri.fromFile(src)
            val jobs = listOf<Pair<String, suspend () -> File?>>(
                "Trim" to { VideoMake.trim(ctx, u, 0, 2_000) { } }, "Mute" to { VideoMake.mute(ctx, u) { } }, "To MP4" to { VideoMake.mp4(ctx, u) { } },
                "Trim, step" to { VideoSteps.trim(ctx, u, 0, 2_000) }, "Mute, step" to { VideoSteps.mute(ctx, u) }, "To MP4, step" to { VideoSteps.toMp4(ctx, u) })
            for ((name, job) in jobs) {
                // 26 Dec: a job that never ends (run 51875810444 sat here 3.5 h) is a failure with its name, not a hung run.
                val f = try { runBlocking { kotlinx.coroutines.withTimeout(180_000) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { job() } } } }
                    catch (e: kotlinx.coroutines.TimeoutCancellationException) { android.util.Log.i("NEWWORK", "NEWWORK|damaged|${src.name} $name HUNG"); wrong += "${src.name} $name never finished (3 min)"; continue }
                    catch (e: Throwable) { wrong += "${src.name} $name crashed: $e"; continue }
                val said = DamagedFile.why(ctx, u, "video/mp4", src.name)
                android.util.Log.i("NEWWORK", "NEWWORK|damaged|${src.name} $name: ${f?.let { "${pictures(it)} pictures, ${it.length()} bytes" } ?: "nothing, says: $said"} ${VideoMake.takeNote() ?: ""}")
                // Noise inside the pictures (noisy.mp4) passes every quick look, so the page can only give its general "couldn't" line: in 1.0.27's list (25 Dec), not hidden.
                if (f == null && said == null && src != noisy) wrong += "${src.name} $name: nothing made and nothing said"
                if (f == null && said == null && src == noisy) android.util.Log.i("NEWWORK", "NEWWORK|damaged|KNOWN for 1.0.27: ${src.name} $name only gets the page's general line")
                if (f != null && (f.length() == 0L || pictures(f) == 0 || !VideoRescue.usable(ctx, f))) wrong += "${src.name} $name: an empty file"
            }
        }
        assertEquals(emptyList<String>(), wrong)
    }
}
