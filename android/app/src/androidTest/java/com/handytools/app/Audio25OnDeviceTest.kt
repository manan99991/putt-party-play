package com.handytools.app

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.audio.AudioCleanScreen
import com.handytools.app.tools.audio.AudioConvertScreen
import com.handytools.app.tools.audio.AudioCore
import com.handytools.app.tools.audio.AudioEditScreen
import com.handytools.app.tools.audio.AudioInbox
import com.handytools.app.tools.audio.AudioJobs
import com.handytools.app.tools.audio.AudioMath
import com.handytools.app.tools.audio.joinSounds
import com.handytools.app.ui.HandyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin

/** What the audio tools really hand back, measured from the files (the iPhone's StrengthAudioTests). */
@RunWith(AndroidJUnit4::class)
class Audio25OnDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("NEWWORK", "NEWWORK| $s")
    private val rate = 44_100

    private fun file(x: FloatArray, channels: Int = 1): File = File(ctx.cacheDir, "audio25-${System.nanoTime()}.wav").also { f ->
        AudioCore.WavSink(f, rate, channels).run { val y = FloatArray(x.size * channels) { x[it / channels] }; write(y, y.size); assertTrue(finish()) }
    }
    private fun sound(f: File): FloatArray = AudioCore.monoAt(ctx, AudioCore.Piece(Uri.fromFile(f)), rate, 600.0)!!
    private fun tone(hz: Double, s: Double, level: Float) = FloatArray((s * rate).toInt()) { level * sin(2 * PI * hz * it / rate).toFloat() }
    private fun dB(x: FloatArray, r: IntRange) = 10 * log10(r.sumOf { x[it].toDouble() * x[it] } / r.count() + 1e-12)
    /** How much of it is not these pitches, in dB: what's left under the "voice". */
    private fun rest(x: FloatArray, r: IntRange, hz: List<Double>): Double {
        val y = DoubleArray(r.count()) { x[r.first + it].toDouble() }
        for (f in hz) for (w in listOf<(Double) -> Double>(::sin, ::cos)) {
            val k = y.indices.sumOf { y[it] * w(2 * PI * f * it / rate) } * 2 / y.size; for (i in y.indices) y[i] -= k * w(2 * PI * f * i / rate)
        }
        return 10 * log10(y.sumOf { it * it } / y.size + 1e-12)
    }
    private fun at(from: Double, to: Double) = (from * rate).toInt() until (to * rate).toInt()

    private fun tapText(t: String) { rule.onAllNodesWithText(t, useUnmergedTree = true).onFirst().performScrollTo().performClick(); rule.waitForIdle() }
    private fun says(t: String) = rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun made(tool: String, button: String): AudioJobs.Result {
        rule.waitUntil(30_000) { says(button) }; tapText(button)
        rule.waitUntil(120_000) { AudioJobs.state(tool).let { it.result != null || it.error != null } }
        return AudioJobs.state(tool).result ?: throw AssertionError(AudioJobs.state(tool).error)
    }

    @Test fun hissIsTakenOutFromUnderTheVoiceToo() {
        val n = 8 * rate; val pitches = listOf(220.0, 440.0, 660.0, 880.0); val r = Random(7)
        val x = FloatArray(n) { 0.05f * (r.nextFloat() * 2 - 1) }
        for (f in pitches) { val t = tone(f, 8.0, 0.09f); for (i in 0 until n) { val s = i.toDouble() / rate; if (s > 0.8 && s % 1.6 < 1.0) x[i] += t[i] } }
        AudioInbox.give("audioclean", Uri.fromFile(file(x)) to "Memo"); rule.setContent { HandyTheme { AudioCleanScreen() } }
        rule.waitUntil(30_000) { says("Even out the volume") }
        rule.onNodeWithContentDescription("Even out the volume").performScrollTo().performClick(); rule.onNodeWithContentDescription("Cut rumble & hum").performScrollTo().performClick(); tapText("WAV")
        val res = made("audioclean", "Clean it up"); val y = sound(res.files.single()); assertTrue(res.facts.toString(), res.facts.contains("Background noise down"))
        assertEquals("the length changed", n.toDouble(), y.size.toDouble(), 2_000.0)
        val word = at(3.4, 4.1); val gap = at(4.35, 4.7)
        log("clean: gap ${dB(x, gap)} -> ${dB(y, gap)}, under the voice ${rest(x, word, pitches)} -> ${rest(y, word, pitches)}, voice ${dB(x, word)} -> ${dB(y, word)}")
        assertTrue("the gaps are quieter", dB(y, gap) < dB(x, gap) - 10); assertTrue("the hiss is still there under the words", rest(y, word, pitches) < rest(x, word, pitches) - 6)
        assertEquals("the voice itself is as loud as it was", dB(x, word), dB(y, word), 1.5)
    }
    @Test fun aSongWithNoNoiseIsLeftAlone() {
        val a = tone(220.0, 5.0, 0.12f); val b = tone(330.0, 5.0, 0.12f); val song = file(FloatArray(a.size) { a[it] + b[it] }, channels = 2)
        AudioInbox.give("audioclean", Uri.fromFile(song) to "Song"); rule.setContent { HandyTheme { AudioCleanScreen() } }
        rule.waitUntil(30_000) { says("Even out the volume") }
        rule.onNodeWithContentDescription("Even out the volume").performScrollTo().performClick(); tapText("WAV")
        val res = made("audioclean", "Clean it up"); val y = sound(res.files.single()); val was = sound(song); val mid = 40_000 until 180_000
        assertEquals(dB(was, mid), dB(y, mid), 0.3); assertTrue(res.facts.toString(), res.facts.contains("No steady noise found to take out"))
    }
    @Test fun aQuietClipIsAsLoudAsTheOthersAndTheyFollowInOrder() {
        val a = file(tone(300.0, 3.0, 0.4f)); val b = file(tone(600.0, 3.0, 0.03f)); val both = listOf(Uri.fromFile(a), Uri.fromFile(b)); val out = File(ctx.cacheDir, "join25.m4a")
        val y = sound(joinSounds(ctx, both, out, gap = 1.0)); assertEquals(7.0, y.size.toDouble() / rate, 0.2)
        val one = at(1.0, 2.0); val two = at(5.0, 6.0); log("join: ${dB(y, one)} and ${dB(y, two)}")
        assertEquals("one clip is louder than the other", dB(y, one), dB(y, two), 2.5)
        assertTrue("the first clip comes first", rest(y, one, listOf(300.0)) < dB(y, one) - 15); assertTrue("then the second", rest(y, two, listOf(600.0)) < dB(y, two) - 15)
        assertTrue("the pause is silent", dB(y, at(3.3, 3.75)) < -55)
        val z = sound(joinSounds(ctx, both, out, even = false)); assertTrue("left alone when that's asked for", dB(z, one) - dB(z, at(4.1, 5.0)) > 18)
    }
    @Test fun blendedClipsOverlapWithoutAHoleOrABump() {
        val y = sound(joinSounds(ctx, listOf(file(tone(300.0, 6.0, 0.2f)), file(tone(500.0, 6.0, 0.2f))).map { Uri.fromFile(it) }, File(ctx.cacheDir, "blend25.m4a"), blend = 2.0))
        assertEquals(10.0, y.size.toDouble() / rate, 0.2)
        val levels = (2 until 18).map { dB(y, at(it * 0.5, it * 0.5 + 0.4)) }; log("blend: $levels"); assertTrue("$levels", levels.max() - levels.min() < 2.5)
    }
    @Test fun theMiddleIsCutOutFromThePage() {
        val x = tone(300.0, 3.0, 0.2f) + tone(900.0, 2.0, 0.2f) + tone(500.0, 3.0, 0.2f)
        AudioInbox.give("audioedit", Uri.fromFile(file(x)) to "Talk"); rule.setContent { HandyTheme { AudioEditScreen() } }
        rule.waitUntil(30_000) { says("Cut this part out") }; tapText("Cut this part out")       // begins with 3.2 to 4.8
        tapText("Hard cut"); tapText("WAV")
        repeat(1) { rule.onNodeWithContentDescription("Start earlier").performScrollTo().performClick(); rule.onNodeWithContentDescription("End later").performScrollTo().performClick() }     // 2.7 to 5.3
        val res = made("audioedit", "Make the clip"); val y = sound(res.files.single()); log("cut out: ${res.facts}, ${y.size.toDouble() / rate} s")
        assertEquals(5.4, y.size.toDouble() / rate, 0.05); assertTrue(res.facts.toString(), res.facts.any { it.startsWith("Cut out") })
        assertTrue("the start is untouched", rest(y, at(0.5, 2.5), listOf(300.0)) < -40); assertTrue("the end follows straight on", rest(y, at(2.8, 5.0), listOf(500.0)) < -40)
    }
    @Test fun aFlacIsExactAndSmaller() {
        val r = Random(5); val a = tone(220.0, 6.0, 0.3f); val b = tone(554.0, 6.0, 0.2f); val src = file(FloatArray(a.size) { a[it] + b[it] + 0.002f * r.nextFloat() })
        AudioInbox.give("audioconvert", Uri.fromFile(src) to "Music"); rule.setContent { HandyTheme { AudioConvertScreen() } }
        rule.waitUntil(30_000) { says("What's it for?") }; tapText("Keep every detail, half the size")
        val out = made("audioconvert", "Convert").files.single(); assertEquals("flac", out.extension); assertEquals("fLaC", out.readBytes().copyOf(4).decodeToString())
        val x = sound(src); val y = sound(out); log("flac: ${src.length()} -> ${out.length()}, ${x.size} and ${y.size} samples")
        assertEquals("nothing cut off", x.size, y.size); assertTrue("every sample is the same", x.contentEquals(y)); assertTrue(out.length() < src.length() * 0.8)
        assertEquals("players can show how long it is", 6.0, AudioCore.info(ctx, Uri.fromFile(out))!!.durationSec, 0.1)
        val again = AudioCore.render(ctx, listOf(AudioCore.Piece(Uri.fromFile(src))), File(ctx.cacheDir, "again25.wav"), AudioMath.Format.WAV); assertTrue("a WAV copy is exact too", x.contentEquals(sound(again)))
    }
}
