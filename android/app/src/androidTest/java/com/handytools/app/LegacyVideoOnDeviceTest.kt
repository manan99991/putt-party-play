package com.handytools.app

import android.content.Context
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.handytools.app.tools.power.LegacyVideo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 14 Dec: old video on Android (VOB with MPEG-2 + AC3, an interlaced VOB, a WMV) becomes an MP4 that plays — FFmpeg (LGPL,
 * decoders only) reads it, the phone's encoders write H.264/AAC (the save path). 18 Dec: Open now PLAYS the old video on the
 * fly (no blocking transcode), and a saveable MP4 is prepared in the background. From the outside: Open with a VOB lands on
 * the file page, Open plays it straight away. And each file inside a ZIP or a TAR.GZ gets its own file page, Open first.
 *
 * Made-up files only (FFmpeg colour bars / test pattern and a tone; a made-up list), never anyone's own.
 */
@RunWith(AndroidJUnit4::class)
class LegacyVideoOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private val device: UiDevice = UiDevice.getInstance(inst)

    @After fun home() { device.pressHome() }

    private fun log(s: String) = android.util.Log.i("LEGACY", "LEGACY| $s")

    private fun fixture(name: String): File {
        val dir = File(ctx.cacheDir, "fixtures").apply { mkdirs() }
        val f = File(dir, name)
        inst.context.assets.open("files/$name").use { i -> f.outputStream().use { i.copyTo(it) } }
        return f
    }

    private fun content(f: File): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)

    private fun launch(i: Intent) {
        i.setPackage(ctx.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(i)
    }

    private fun find(text: String, ms: Long = 20_000): UiObject2? = device.wait(Until.findObject(By.text(text)), ms)

    /** Tap a button by its text, re-finding it if the handle goes stale (Compose recomposes mid-tap on a busy emulator). */
    private fun clickStable(text: String, tries: Int = 4) {
        for (i in 0 until tries) {
            val o = device.wait(Until.findObject(By.text(text)), 20_000) ?: continue
            try { o.click(); return } catch (e: androidx.test.uiautomator.StaleObjectException) { device.waitForIdle(500) }
        }
        throw AssertionError("couldn't tap \"$text\" (stale every try)")
    }

    /** Converts one fixture and checks the MP4 is a real, playable H.264/AAC video of about the right length. */
    private fun convertAndPlay(name: String, expectSound: Boolean = true): LegacyVideo.Stats {
        assertTrue("this build has no old-video reader (FFmpeg libraries missing)", LegacyVideo.available)
        val src = fixture(name)
        val out = File(ctx.cacheDir, "legacy-test/${name.substringBeforeLast('.')}.mp4").apply { parentFile?.mkdirs(); delete() }
        val seen = ArrayList<Float>()
        val t0 = System.currentTimeMillis()
        val stats = LegacyVideo.convert(src, out, { seen += it }, { false })
        val took = System.currentTimeMillis() - t0
        assertTrue("$name: no MP4 written", out.exists() && out.length() > 1000)
        // Progress moved forward and finished at 100%.
        assertTrue("$name: progress never reported", seen.size >= 2)
        assertTrue("$name: progress went backwards: $seen", seen.zipWithNext().all { (a, b) -> b >= a })
        assertEquals("$name: progress didn't end at 100%", 1f, seen.last(), 0.001f)

        // Tracks: H.264 picture, AAC sound.
        val ex = MediaExtractor(); ex.setDataSource(out.path)
        val mimes = (0 until ex.trackCount).map { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME) ?: "" }
        ex.release()
        assertTrue("$name: no H.264 picture in the MP4: $mimes", "video/avc" in mimes)
        if (expectSound) assertTrue("$name: no AAC sound in the MP4: $mimes", "audio/mp4a-latm" in mimes)

        // Length > 0 (about 2 s, as made) and a real picture inside.
        val ms = LegacyVideo.durationMs(out)
        assertTrue("$name: MP4 duration $ms ms", ms > 1_000)
        val r = MediaMetadataRetriever(); r.setDataSource(out.path)
        val frame = r.getFrameAtTime(1_000_000)
        r.release()
        assertNotNull("$name: no picture could be decoded from the MP4", frame)

        // The phone's own player takes it: prepared, with a duration > 0.
        val mp = MediaPlayer(); mp.setDataSource(out.path); mp.prepare()
        val playerMs = mp.duration
        val played = runCatching { mp.setVolume(0f, 0f); mp.start(); Thread.sleep(1500); mp.currentPosition }.getOrDefault(-1)
        mp.release()
        assertTrue("$name: the player says it lasts $playerMs ms", playerMs > 0)
        log("$name → ${out.length()} bytes, ${stats.width}x${stats.height}, ${stats.frames} pictures (${stats.deinterlaced} through the deinterlacer), " +
            "${stats.audioBytes} bytes of sound, MP4 ${ms} ms, player ${playerMs} ms (position after 1.5 s: $played), ${seen.size} progress steps, ${took} ms")
        return stats
    }

    @Test fun readerIsInThisBuild() {
        assertTrue("FFmpeg libraries aren't in this build", LegacyVideo.available)
        val v = LegacyVideo.version()
        log("reader: $v")
        assertTrue("not LGPL: $v", v != null && v.contains("LGPL"))
    }

    @Test fun dvdVobWithMpeg2AndAc3BecomesAPlayingMp4() {
        val s = convertAndPlay("dvd-ac3.vob")
        // The MP4 keeps an even size the encoder takes.
        assertTrue("odd size ${s.width}x${s.height}", s.width % 2 == 0 && s.height % 2 == 0)
        assertTrue("sound missing", s.audioBytes > 0)
    }

    @Test fun interlacedVobIsDeinterlaced() {
        val s = convertAndPlay("dvd-interlaced.vob")
        assertTrue("the interlaced VOB never went through the deinterlacer", s.deinterlaced > 0)
    }

    @Test fun wmvBecomesAPlayingMp4() { convertAndPlay("clip.wmv") }

    @Test fun mpeg2WithMp2SoundBecomesAPlayingMp4() { convertAndPlay("dvd-mp2.vob") }

    /**
     * From outside, as a file manager sends it: the file page, Open first; Open PLAYS the old video straight away
     * (decoded on the fly), never a blocking "converting…" wait, and a saveable MP4 is prepared in the background.
     */
    @Test fun openWithAVobPlaysStraightAwayWithoutAFullTranscodeFirst() {
        val f = fixture("dvd-ac3.vob")
        // A fresh start every run (the MP4 is kept between opens of the same file).
        File(ctx.cacheDir, "converted").deleteRecursively()
        launch(Intent(Intent.ACTION_VIEW).setDataAndType(content(f), "application/octet-stream"))
        val open = find("Open", 30_000)
        assertNotNull("no file page (no Open row) for a VOB", open)
        // Never a "can't play" line.
        assertNull("a 'can't play' card showed", device.findObject(By.textContains("can't play this kind of video yet")))
        clickStable("Open")
        // The direct player comes up fast and reaches "Playing" — decoded on the fly, NOT after a full transcode. (The
        // player surface carries a spoken label with its state; a bare SurfaceView isn't in the a11y tree.)
        val playing = device.wait(Until.findObject(By.descContains("Playing video")), 20_000)
        assertNotNull("Open didn't play the video on the fly (player never reached Playing)", playing)
        // It was never blocked by a "converting…" screen before viewing, and never said it can't play.
        assertNull("a blocking converting screen showed before viewing",
            device.findObject(By.textContains("can't play this kind of video on its own")))
        assertNull("a 'can't play' card showed after Open", device.findObject(By.textContains("can't play this kind of video yet")))
        log("Open: played on the fly (player reached Playing), no blocking convert")
    }

    /** Each file inside a ZIP, and inside a gzipped TAR, opens on its own page with Open first. */
    @Test fun eachFileInsideAnArchiveGetsItsOwnPage() {
        for ((archive, inside, mime) in listOf(Triple("bundle.zip", "notes.txt", "application/zip"), Triple("bundle.tgz", "list.txt", "application/gzip"))) {
            val f = fixture(archive)
            launch(Intent(Intent.ACTION_VIEW).setDataAndType(content(f), mime))
            assertNotNull("$archive: no file page", find("Open", 30_000))
            clickStable("Open")
            val entry = device.wait(Until.findObject(By.text(inside)), 30_000)
            assertNotNull("$archive: $inside isn't listed inside; on screen: " + device.findObjects(By.textContains("")).take(40).joinToString(" / ") { it.text ?: "" }, entry)
            clickStable(inside)  // open the file inside the archive
            // Its own page: Open first, then the ways on (the archive's viewer has no "Open" row, only "Open a file").
            val open = find("Open", 20_000)
            assertNotNull("$archive › $inside: its page has no Open row", open)
            val other = device.findObject(By.text("Open with another app"))
            if (other != null) assertTrue("$archive › $inside: Open isn't first", open!!.visibleBounds.top < other.visibleBounds.top)
            // Re-find right before tapping and retry if the handle went stale (the page recomposes under us).
            clickStable("Open")
            assertNotNull("$archive › $inside: Open didn't show the file", device.wait(Until.findObject(By.text(inside)), 20_000))
            log("$archive › $inside: own page, Open first, opened")
            device.pressHome()
        }
    }
}
