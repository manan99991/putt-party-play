package com.handytools.app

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
import com.handytools.app.tools.builder.TextTidy
import com.handytools.app.tools.power.VideoMake
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/** Sixty seconds with twelve loud half seconds at 3, 8, 13 … 58 s: at every speed all twelve are there, each at its moment, to the very end (24 Dec: the iPhone's own stretcher fell behind). */
@RunWith(AndroidJUnit4::class)
class ClicksOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx get() = inst.targetContext
    /** When each loud part begins, and how long all of it is. */
    private fun clicks(f: File, apart: Double): Pair<List<Double>, Double> {
        val all = ArrayList<Float>(); var hz = 44_100; AudioCore.decode(ctx, AudioCore.Piece(Uri.fromFile(f)), onFormat = { r, _ -> hz = r }) { x, n, _ -> for (i in 0 until n) all += x[i]; true }
        val w = hz / 500; val loud = (0 until all.size / w).map { k -> var m = 0f; for (i in k * w until (k + 1) * w) m = maxOf(m, abs(all[i])); m }; val top = loud.max(); val out = ArrayList<Double>(); var last = -1.0
        loud.forEachIndexed { k, v -> if (v > top * 0.35) { val t = k / 500.0; if (last < 0 || t - last > apart) out += t; last = t } }; return out to all.size / hz.toDouble() }
    @Test fun everyClickIsThereAtItsMoment() { val film = File(ctx.cacheDir, "clicks.mp4").also { f -> inst.context.assets.open("tools-a/clicks-60.mp4").use { i -> f.outputStream().use { i.copyTo(it) } } }
        val sound = File(ctx.cacheDir, "clicks.m4a"); AudioCore.render(ctx, listOf(AudioCore.Piece(Uri.fromFile(film))), sound, AudioMath.Format.M4A); val wrong = ArrayList<String>()
        for (r in listOf(0.1, 0.5, 2.0, 4.0, 5.0, 10.0, 30.0)) for (way in listOf("sound tool", "video page", "build step")) {
            val src = if (way == "sound tool") sound else film; val (was, long) = clicks(src, 1.0); if (was.size != 12) { wrong += "the source has ${was.size}"; continue }
            val out = when (way) { "sound tool" -> File(ctx.cacheDir, "clicks-out.m4a").also { AudioCore.render(ctx, listOf(AudioCore.Piece(Uri.fromFile(src))), it, AudioMath.Format.M4A, shaper = SpeedShaper(r.toFloat())) }
                "video page" -> runBlocking { VideoMake.speed(ctx, Uri.fromFile(src), r) { } }
                else -> runBlocking { ChainRunner.run(Chain("t", "t", listOf(Step(Block.VIDEO_SPEED, mapOf("speed" to TextTidy.speedSetting(r)!!)))), Payload.Clip(Uri.fromFile(src))) }.let { File(((it as Outcome.Done).value as Payload.Clip).uri.path!!) } }!!
            val (now, len) = clicks(out, 1.0 / r); val off = if (now.size == 12) now.indices.map { now[it] - was[it] / r } else emptyList()
            android.util.Log.i("NEWWORK", "NEWWORK|clicks|$way at $r: ${now.size} of 12, off by ${if (off.isEmpty()) "?" else "%.3f to %.3f s".format(off.min(), off.max())}, the last at ${now.lastOrNull()} (due ${"%.3f".format(was.last() / r)}), $len s of ${"%.3f".format(long / r)}")
            // Sixty milliseconds is less than an eye or ear notices; slowed, a hundredth of the time between two.
            val fine = maxOf(0.06, 0.05 / r); if (now.size != 12 || off.any { abs(it) > fine }) wrong += "$way at $r: ${now.size} of 12, $off"; if (abs(len - long / r) > maxOf(0.12, 0.05 / r)) wrong += "$way at $r: $len s of ${long / r}"; if (out != film && out != sound) out.delete() }
        assertEquals(emptyList<String>(), wrong)
    }
}
