package com.handytools.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.audio.AudioCore
import com.handytools.app.tools.audio.AudioMath
import com.handytools.app.tools.audio.SpeedShaper
import com.handytools.app.tools.builder.Block
import com.handytools.app.tools.builder.Chain
import com.handytools.app.tools.builder.ChainRunner
import com.handytools.app.tools.builder.Outcome
import com.handytools.app.tools.builder.Payload
import com.handytools.app.tools.builder.Step
import com.handytools.app.tools.KeptPages
import com.handytools.app.tools.power.Pace
import com.handytools.app.tools.power.Speeds
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Every speed on real files (24 Dec): 30 and 60 pictures a second, a 240 slow-motion clip, upright and sideways, with and without sound, and HDR. Each picture
 * carries its own number in black and white bars, and the sound (220 Hz) gets loud at a known moment, so the length, the size, every picture's place, the last
 * picture, the pitch and the step between sound and picture are read from the finished file itself.
 */
@RunWith(AndroidJUnit4::class)
class PaceOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx get() = inst.targetContext
    private fun log(s: String) = android.util.Log.i("NEWWORK", "NEWWORK|pace|$s")
    private fun asset(n: String) = File(ctx.cacheDir, n).also { f -> inst.context.assets.open("tools-a/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
    private val rates = Speeds.TIMES + Speeds.TIMES.map { 1 / it }
    private fun words(r: Double) = com.handytools.app.tools.builder.TextTidy.speedWords(r)

    private class Seen(val seconds: Double, val shown: Pair<Int, Int>, val pictures: Int, val times: List<Long>)
    private fun see(f: File): Seen {
        val x = android.media.MediaExtractor(); val times = ArrayList<Long>(); x.setDataSource(f.path)
        for (i in 0 until x.trackCount) if (x.getTrackFormat(i).getString("mime")!!.startsWith("video/")) x.selectTrack(i)
        while (x.sampleTime >= 0) { times += x.sampleTime; if (!x.advance()) break }; x.release(); times.sort()
        return MediaMetadataRetriever().run { setDataSource(f.path); val w = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)!!.toInt(); val h = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)!!.toInt()
            val turned = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)!!.toInt() % 180 != 0; val s = extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() / 1000.0; release(); Seen(s, if (turned) h to w else w to h, times.size, times) }
    }
    /** The number in the bars of the picture shown at [us]; -1 when there's none. */
    private fun number(f: File, us: Long, turned: Boolean): Int = MediaMetadataRetriever().run { try { setDataSource(f.path); var b: Bitmap = getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST) ?: return -1
        if (turned) b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(-90f) }, true)
        var n = 0; for (k in 0 until 10) { val p = b.getPixel(((k + 0.5) * b.width / 10).toInt(), b.height * 6 / 10); n = n * 2 + if (Color.green(p) > 120) 1 else 0 }; n } finally { release() } }
    /** Pitch, when it gets loud, and how long the sound is. */
    private fun hear(f: File): Triple<Double, Double, Double> {
        val all = ArrayList<Float>(); var hz = 44_100; assertTrue(AudioCore.decode(ctx, AudioCore.Piece(Uri.fromFile(f)), onFormat = { r, _ -> hz = r }) { x, n, _ -> for (i in 0 until n) all += x[i]; true })
        val w = hz / 100; val loud = (0 until all.size / w).map { k -> (k * w until (k + 1) * w).maxOf { abs(all[it]) } }; val top = loud.max(); val jump = loud.indexOfFirst { it > top * 0.6 } / 100.0
        val from = all.size / 5; val to = all.size * 4 / 5; val up = (from + 1 until to).count { all[it - 1] < 0 && all[it] >= 0 }
        return Triple(up / ((to - from) / hz.toDouble()), jump, all.size / hz.toDouble())
    }
    private fun check(name: String, fps: Double, secs: Double, sound: Boolean, turned: Boolean = false, rates: List<Double> = this.rates): List<String> { val src = asset(name); val was = see(src); val wrong = ArrayList<String>(); val jump = if (secs > 2.5) 2.0 else 1.0
        val count = was.pictures; assertEquals("$name reads as it was made", 0, number(src, 0, turned)); assertEquals(count - 1, number(src, was.times.last(), turned))
        for (r in rates) { val t = System.currentTimeMillis(); val f = runBlocking { Pace.make(ctx, Uri.fromFile(src), r) }; val took = System.currentTimeMillis() - t; val say = "$name ${words(r)}"
            if (f == null) { wrong += "$say: nothing made"; continue }
            fun no(ok: Boolean, what: String) { if (!ok) wrong += "$say: $what" }
            val s = see(f); val want = was.seconds / r; val n = Speeds.every(fps, r); val gap = n / (fps * r); val last = number(f, s.times.last(), turned); val first = number(f, s.times.first(), turned)
            no(abs(s.seconds - want) < 0.12, "is ${s.seconds} s, not $want"); no(s.shown == was.shown, "is ${s.shown}, not ${was.shown}"); no(first == 0, "starts at picture $first"); no(last == count - 1, "ends at picture $last of $count")
            // Android 11's emulator loses the last four pictures of any film the library makes again, also one only made smaller (PaceProbe), so those may be missing here; copied ones never.
            val lost = if (n == 1) 0 else 4 / n + 1; no(if (n == 1) s.pictures == count else abs(s.pictures - (count + n - 1) / n) <= lost + 1, "${s.pictures} pictures of $count, one in $n")
            // Evenly spaced, and each one where it belongs.
            val steps = s.times.zipWithNext { a, b -> (b - a) / 1e6 }.dropLast(1 + lost); no(steps.all { abs(it - gap) < gap * 0.25 + 0.002 }, "uneven: ${steps.minOrNull()} to ${steps.maxOrNull()}, not $gap")
            for (k in 1..3) { val at = s.times[s.times.size * k / 4]; val got = number(f, at, turned); no(abs(got - at / 1e6 * r * fps) <= n + 1.0, "picture $got at ${at / 1e6} s") }
            var heard = "none"
            if (!sound || r > Speeds.SOUND) no(!Pace.look(ctx, Uri.fromFile(f)).sound, "has a sound track") else { val (hz, at, long) = hear(f); heard = "${hz.toInt()} Hz, loud at %.2f, %.2f s".format(at, long)
                no(abs(hz - 220) < if (r > 10) 45 else 22, "sounds at $hz Hz"); no(abs(at - jump / r) < 0.12 + 0.03 / r, "loud at $at, not ${jump / r}"); no(abs(long - want) < 0.15 + 0.02 / r, "sound lasts $long, not $want") }
            log("$say: ${s.seconds} s of ${"%.2f".format(want)}, ${s.shown}, ${s.pictures} of $count pictures, last $last, sound $heard, ${src.length() / 1000} KB to ${f.length() / 1000} KB, made in $took ms"); f.delete() }
        return wrong
    }
    @Test fun thirtyPicturesSideways() = assertEquals(emptyList<String>(), check("pace-30.mp4", 30.0, 4.0, true))
    @Test fun sixtyPicturesUpright() = assertEquals(emptyList<String>(), check("pace-60-up.mp4", 60.0, 4.0, true, turned = true))
    @Test fun withoutSound() = assertEquals(emptyList<String>(), check("pace-30-quiet.mp4", 30.0, 4.0, false))
    @Test fun aRealSlowMotionClip() = assertEquals(emptyList<String>(), check("pace-slow-240.mp4", 240.0, 2.0, true))
    @Test fun theFarEnds() = assertEquals(emptyList<String>(), check("pace-30.mp4", 30.0, 4.0, true, rates = listOf(20.0, 32.0, 50.0, 100.0)))
    /** Copied, HDR stays HDR bit for bit. Made again it stays HDR only where the phone's encoder can; which way it went here is logged. */
    @Test fun hdrStaysHdr() { val src = asset("pace-hdr.mp4"); val was = Pace.look(ctx, Uri.fromFile(src)); assertTrue("the clip is HDR", was.hdr); val wrong = ArrayList<String>()
        for (r in listOf(0.1, 1 / 3.0, 0.5, 1.5, 2.0)) { val f = runBlocking { Pace.make(ctx, Uri.fromFile(src), r) }; val v = f?.let { Pace.look(ctx, Uri.fromFile(it)) }; log("HDR ${words(r)}: ${v?.hdr}, ${v?.mime}, ${v?.seconds} s, sound ${v?.sound}"); if (v == null || !v.hdr || !v.sound || abs(v.seconds - was.seconds / r) > 0.12 || see(f).pictures != 120) wrong += words(r) }
        val f = runBlocking { Pace.make(ctx, Uri.fromFile(src), 5.0) }; val v = f?.let { Pace.look(ctx, Uri.fromFile(it)) }; log("HDR 5x faster, made again: hdr ${v?.hdr}, ${v?.mime}, ${v?.seconds} s"); assertEquals(emptyList<String>(), wrong)
        assertTrue("5x faster is made too, HDR or not", v != null && abs(v.seconds - was.seconds / 5) < 0.12)
    }
    /** Joined first, then at a speed, as a tool built from steps does it. */
    @Test fun joinedVideosAtASpeed() { val two = File(ctx.cacheDir, "two.mp4"); val made = runBlocking { com.handytools.app.tools.studio.Reels.export(ctx, androidx.media3.transformer.Composition.Builder(androidx.media3.transformer.EditedMediaItemSequence(listOf("pace-30.mp4", "located.mp4").map { androidx.media3.transformer.EditedMediaItem.Builder(androidx.media3.common.MediaItem.fromUri(Uri.fromFile(asset(it)))).build() })).build(), two) { } }; assertTrue(made)
        val was = see(two); for (r in listOf(1 / 3.0, 1.5, 5.0)) { val out = runBlocking { ChainRunner.run(Chain("t", "t", listOf(Step(Block.VIDEO_SPEED, mapOf("speed" to com.handytools.app.tools.builder.TextTidy.speedSetting(r)!!)))), Payload.Clip(Uri.fromFile(two))) }; val f = File(((out as Outcome.Done).value as Payload.Clip).uri.path!!); val s = see(f); val v = Pace.look(ctx, Uri.fromFile(f)); log("joined ${words(r)}: ${was.seconds} to ${s.seconds} s, sound ${v.sound}, ${s.pictures} pictures")
            assertEquals(words(r), was.seconds / r, s.seconds, 0.2); assertTrue(v.sound); assertEquals(was.shown, s.shown) } }
    @Test fun theSoundToolKeepsThePitch() { val src = File(ctx.cacheDir, "tone.m4a"); AudioCore.render(ctx, listOf(AudioCore.Piece(Uri.fromFile(asset("pace-30.mp4")))), src, AudioMath.Format.M4A); val wrong = ArrayList<String>()
        for (r in rates + 32.0) { val out = File(ctx.cacheDir, "tone-out.m4a"); AudioCore.render(ctx, listOf(AudioCore.Piece(Uri.fromFile(src))), out, AudioMath.Format.M4A, shaper = SpeedShaper(r.toFloat())); val (hz, at, long) = hear(out); log("sound ${words(r)}: ${hz.toInt()} Hz, loud at $at, $long s"); if (r <= 10 && abs(hz - 220) > 22 || abs(long - 4 / r) > 0.15 + 0.02 / r) wrong += "${words(r)}: $hz Hz, $long s" }
        assertEquals(emptyList<String>(), wrong) }

    @Test fun thePagesShowEverySpeed() { val h = Hands(); try { inst.runOnMainSync { for (r in listOf("video", "audiomix")) KeptPages.drop(KeptPages.of(h.ctx, r)) }
        h.offer = listOf(asset("pace-30.mp4")); h.open("video"); h.tap("Choose a video"); Thread.sleep(3000); h.tap("Speed"); Thread.sleep(800); h.tap("10×"); assertTrue("the new length", h.until(5, "10x faster · 0:04 → 0:00.4")); h.shot("speed-video")
        for (w in listOf("Faster", "Slower", "Your own number", "× faster", "× slower")) assertTrue(w, h.find(w) != null)
        h.ui.findObjects(androidx.test.uiautomator.By.desc("10x slower")).first().click(); assertTrue(h.until(5, "10x slower · 0:04 → 0:40")); assertTrue(h.says("This will look choppy: 3 pictures a second are left.")); h.shot("speed-video-choppy")
        h.type(0, "7"); h.tap("× faster"); assertTrue(h.until(5, "7x faster · 0:04 → 0:01")); h.type(0, "50"); assertTrue("it says there's no sound", h.until(5, "At this speed the clip plays without sound.")); h.shot("speed-video-own"); assertFalse("nothing made yet", h.says("Use this as the source"))
        h.type(0, "2.5"); h.tap("Change speed"); assertTrue(h.until(60, "Use this as the source")); h.shot("speed-video-made")
    } finally { h.close() } }
}
