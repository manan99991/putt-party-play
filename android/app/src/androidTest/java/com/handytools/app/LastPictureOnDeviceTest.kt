package com.handytools.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.media.MediaExtractor
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.builder.Block
import com.handytools.app.tools.builder.Chain
import com.handytools.app.tools.builder.ChainRunner
import com.handytools.app.tools.builder.Outcome
import com.handytools.app.tools.builder.Payload
import com.handytools.app.tools.builder.Step
import com.handytools.app.tools.builder.VideoSteps
import com.handytools.app.tools.power.Pace
import com.handytools.app.tools.power.VideoMake
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Every tool that makes a film again keeps every picture, the last one too (24 Dec: on Android 11 the last four were lost). The film's pictures carry their own
 * numbers. Run on Android 11 and 14 (the workflow's "api").
 */
@RunWith(AndroidJUnit4::class)
class LastPictureOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx get() = inst.targetContext
    private fun asset(n: String) = File(ctx.cacheDir, n).also { f -> inst.context.assets.open("tools-a/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun times(f: File): List<Long> { val x = MediaExtractor(); x.setDataSource(f.path); for (i in 0 until x.trackCount) if (x.getTrackFormat(i).getString("mime")!!.startsWith("video/")) x.selectTrack(i); val out = ArrayList<Long>(); while (x.sampleTime >= 0) { out += x.sampleTime; if (!x.advance()) break }; x.release(); return out.sorted() }
    /** The number in the bars; [turn]: how to turn it back first. */
    private fun number(f: File, us: Long, turn: Float): Int = MediaMetadataRetriever().run { try { setDataSource(f.path); var b: Bitmap = getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST) ?: return -1; if (turn != 0f) b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(turn) }, true)
        var n = 0; for (k in 0 until 10) n = n * 2 + if (Color.green(b.getPixel(((k + 0.5) * b.width / 10).toInt(), b.height * 6 / 10)) > 120) 1 else 0; n } finally { release() } }
    private fun step(b: Block, src: File, vararg s: Pair<String, String>): File? = runBlocking { ChainRunner.run(Chain("t", "t", listOf(Step(b, mapOf(*s)))), Payload.Clip(Uri.fromFile(src))) }.let { ((it as? Outcome.Done)?.value as? Payload.Clip)?.uri?.path?.let(::File) }

    @Test fun nothingIsLostAtTheEnd() { val src = asset("pace-30.mp4"); val uri = Uri.fromFile(src); val wrong = ArrayList<String>(); val api = android.os.Build.VERSION.SDK_INT
        fun one(name: String, count: Int, last: Int?, turn: Float = 0f, make: suspend () -> File?) { val t = System.currentTimeMillis(); val f = runCatching { runBlocking { make() } }.getOrElse { wrong += "$name: $it"; return }; val took = System.currentTimeMillis() - t; if (f == null || !f.exists()) { wrong += "$name: nothing made"; return }
            val at = times(f); val n = if (last == null) null else number(f, at.last(), turn); android.util.Log.i("NEWWORK", "NEWWORK|last|Android api $api, $name: ${at.size} of $count pictures, last one is $n, made in $took ms"); if (at.size != count) wrong += "$name: ${at.size} of $count pictures"; if (n != last) wrong += "$name: ends at picture $n, not $last" }
        one("smaller", 120, 119) { com.handytools.app.tools.autoruns.HeavyVideos.encode(ctx, uri, 400_000, "video/avc") }
        one("shrink", 120, 119) { VideoSteps.shrink(ctx, uri, 45_000) }
        one("turn", 120, 119, turn = -90f) { VideoSteps.rotate(ctx, uri, 90) }
        one("tall", 120, null) { VideoSteps.vertical(ctx, uri, true) }
        one("square with the whole picture", 120, null) { VideoMake.reframe(ctx, uri, 1, 1, true) { } }
        one("for social", 120, null) { com.handytools.app.tools.postit.TallVideo.make(ctx, uri) }
        one("celebrate", 120, null) { step(Block.VIDEO_CELEBRATE, src) }
        one("hide faces", 120, null) { File(ctx.cacheDir, "hidden.mp4").also { com.handytools.app.tools.power.ScrubberEngine.scrubVideo(ctx, uri, it, faces = true, text = false) } }
        one("three times faster", 61, 119) { Pace.make(ctx, uri, 3.0) }
        one("two joined", 240, 119) { VideoSteps.join(ctx, listOf(uri, uri)) }
        assertEquals(emptyList<String>(), wrong)
    }
}
