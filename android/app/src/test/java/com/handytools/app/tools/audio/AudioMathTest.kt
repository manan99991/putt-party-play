package com.handytools.app.tools.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** The audio tools' rules, proven on plain numbers: the same answers the iPhone's AudioEdit / RingtoneSmart tests pin. */
class AudioMathTest {

    /** A 20 ms envelope: [speech] seconds loud, then [gap] seconds near-silent, repeated. */
    private fun env(vararg parts: Pair<Double, Float>): AudioMath.Analysis {
        val list = ArrayList<Float>()
        for ((sec, level) in parts) repeat((sec / AudioMath.Analysis.WINDOW).toInt()) { list += level }
        return AudioMath.Analysis(list.size * AudioMath.Analysis.WINDOW, list.toFloatArray(), list.maxOrNull() ?: 0f)
    }

    @Test fun quietEndsAreSkippedWithALeadIn() {
        val a = env(2.0 to 0.001f, 5.0 to 0.2f, 3.0 to 0.001f)
        val (s, e) = a.soundSpan()
        assertEquals(1.85, s, 0.05)               // 0.15 s before the first word
        assertEquals(7.25, e, 0.05)               // 0.25 s after the last
    }

    @Test fun longPausesAreFoundAndShortOnesKept() {
        val a = env(2.0 to 0.2f, 1.5 to 0.001f, 2.0 to 0.2f, 0.3 to 0.001f, 2.0 to 0.2f)
        val p = a.pauses(0.0, a.duration)
        assertEquals("only the 1.5 s pause is cut, the 0.3 s breath stays", 1, p.size)
        assertEquals(1.2, p[0].endInclusive - p[0].start, 0.05)     // 0.3 s of it kept
    }

    @Test fun quietVoiceIsBoostedAndLoudOneBroughtDown() {
        val quiet = env(1.0 to 0.0005f, 4.0 to 0.02f, 1.0 to 0.0005f)
        assertTrue(quiet.boost(0.0, quiet.duration) > 1.5f)
        val loud = env(1.0 to 0.0005f, 4.0 to 0.9f, 1.0 to 0.0005f)
        assertTrue(loud.boost(0.0, loud.duration) < 1f)
        val right = env(1.0 to 0.0005f, 4.0 to 0.1f, 1.0 to 0.0005f)
        assertEquals(1f, right.boost(0.0, right.duration), 0.01f)
    }

    @Test fun barsAndLevelsAreInRange() {
        val a = env(1.0 to 0.001f, 1.0 to 0.5f)
        val b = a.bars(40)
        assertEquals(40, b.size)
        assertTrue(b.all { it in 0.04f..1f })
        assertTrue(b.last() > b.first())
        val l = a.levels(20)
        assertEquals(1f, l.maxOrNull()!!, 1e-4f)
    }

    @Test fun ringtoneStartsOnTheLoudestStretch() {
        // 120 s song: quiet intro, chorus at 40–70 s, quieter verse, the same chorus again at 90–120 s.
        val levels = FloatArray(120) { i -> when (i) { in 40 until 70 -> 1f; in 90 until 120 -> 1f; in 0 until 10 -> 0.05f; else -> 0.4f } }
        val s = AudioMath.bestStart(levels, 120.0, 30.0)
        assertEquals("the first chorus, not the last", 40.0, s, 1.0)
        assertEquals("a clip shorter than the tone starts at 0", 0.0, AudioMath.bestStart(levels, 20.0, 30.0), 0.0)
    }

    @Test fun fadesStartAndEndAtSilence() {
        assertEquals(0f, AudioMath.fadeGain(0.0, 10.0, 1.0, 2.0), 1e-6f)
        assertEquals(0.5f, AudioMath.fadeGain(0.5, 10.0, 1.0, 2.0), 1e-6f)
        assertEquals(1f, AudioMath.fadeGain(5.0, 10.0, 1.0, 2.0), 1e-6f)
        assertEquals(0.5f, AudioMath.fadeGain(9.0, 10.0, 1.0, 2.0), 1e-6f)
        assertEquals("a hard cut changes nothing", 1f, AudioMath.fadeGain(0.0, 10.0, 0.0, 0.0), 1e-6f)
        assertTrue("fades longer than the clip never go past the middle", AudioMath.fadeGain(1.0, 2.0, 5.0, 5.0) > 0.99f)
    }

    @Test fun keepRangesSkipTheCuts() {
        val k = AudioMath.keepRanges(1.0, 10.0, listOf(3.0..4.0, 6.0..7.5))
        assertEquals(3, k.size)
        assertEquals(1.0, k[0].start, 1e-9); assertEquals(3.0, k[0].endInclusive, 1e-9)
        assertEquals(4.0, k[1].start, 1e-9); assertEquals(7.5, k[2].start, 1e-9); assertEquals(10.0, k[2].endInclusive, 1e-9)
        assertEquals(listOf(1.0..10.0), AudioMath.keepRanges(1.0, 10.0, emptyList()))
    }

    @Test fun compressPicksTheBestLevelThatFits() {
        // 10 minutes under 10 MB: High (128 kbps ≈ 9.9 MB) fits.
        assertEquals(AudioMath.Level.HIGH to true, AudioMath.levelFitting(10_000_000, 600.0))
        // An hour under 10 MB: nothing fits, the smallest is used and the screen says so.
        assertEquals(AudioMath.Level.SMALLEST to false, AudioMath.levelFitting(10_000_000, 3600.0))
        assertEquals(AudioMath.Level.SMALL, AudioMath.levelFitting(5_000_000, 600.0).first)
    }

    @Test fun aacRatesAreOnesTheEncoderTakes() {
        assertEquals(24_000, AudioMath.safeAacRate(96_000, 8_000, 1))   // a phone call can't take 96 kbps
        assertEquals(128_000, AudioMath.safeAacRate(128_000, 44_100, 2))
        assertEquals(44_100, AudioMath.aacRate(44_100)); assertEquals(16_000, AudioMath.aacRate(15_000)); assertEquals(48_000, AudioMath.aacRate(96_000))
    }

    @Test fun converterChangesRateAndChannelsWithoutClicks() {
        // 1 kHz stereo at 48 kHz → mono 16 kHz, fed in odd-sized chunks: the same tone, the right length, no jumps.
        val inRate = 48_000; val n = inRate
        val x = FloatArray(n * 2) { i -> sin(2 * PI * 1000 * (i / 2) / inRate).toFloat() * 0.5f }
        val c = AudioMath.Converter(inRate, 2, 16_000, 1)
        val out = ArrayList<Float>()
        var off = 0
        val sizes = intArrayOf(2 * 777, 2 * 1024, 2 * 33, 2 * 4096)
        var k = 0
        while (off < x.size) {
            val len = minOf(sizes[k++ % sizes.size], x.size - off)
            out += c.push(x.copyOfRange(off, off + len), len).toList()
            off += len
        }
        assertTrue("about one second of output: ${out.size}", out.size in 15_990..16_001)
        for (i in 1 until out.size) assertTrue("jump at $i", abs(out[i] - out[i - 1]) < 0.25f)
        val upmix = AudioMath.Converter(16_000, 1, 16_000, 2).push(floatArrayOf(0.1f, 0.2f), 2)
        assertEquals(listOf(0.1f, 0.1f, 0.2f, 0.2f), upmix.toList())
    }

    @Test fun highPassRemovesRumbleAndKeepsVoice() {
        val rate = 16_000.0
        fun rms(hz: Double): Double {
            val f = AudioMath.Biquad("highpass", 90.0, rate)
            var s = 0.0
            for (i in 0 until 16_000) { val y = f.run(sin(2 * PI * hz * i / rate).toFloat()); if (i > 4000) s += y * y }
            return Math.sqrt(s / 12_000)
        }
        assertTrue("20 Hz rumble is cut", rms(20.0) < 0.1)
        assertTrue("a 300 Hz voice passes", rms(300.0) > 0.6)
    }

    @Test fun gatePushesDownBackgroundButNotSpeech() {
        val g = AudioMath.Gate(16_000.0, floor = 0.01f, strength = 0.6)
        var quiet = 1f; repeat(8000) { quiet = g.gain(0.01f * sin(it * 0.3).toFloat()) }
        assertTrue("background pulled toward 0.4: $quiet", quiet < 0.5f)
        var loud = 0f; repeat(8000) { loud = g.gain(0.5f * sin(it * 0.3).toFloat()) }
        assertTrue("speech passes: $loud", loud > 0.95f)
    }

    @Test fun humIsFoundAtFiftyOrSixty() {
        val rate = 8000.0
        val sixty = FloatArray(8000) { (0.3 * sin(2 * PI * 60 * it / rate) + 0.05 * sin(2 * PI * 440 * it / rate)).toFloat() }
        assertEquals(60.0, AudioMath.humHz(sixty, rate)!!, 0.0)
        val fifty = FloatArray(8000) { (0.3 * sin(2 * PI * 50 * it / rate)).toFloat() }
        assertEquals(50.0, AudioMath.humHz(fifty, rate)!!, 0.0)
        val voice = FloatArray(8000) { (0.3 * sin(2 * PI * 440 * it / rate)).toFloat() }
        assertNull(AudioMath.humHz(voice, rate))
    }

    @Test fun softLimitNeverClips() {
        for (v in listOf(-3f, -1.2f, -0.5f, 0f, 0.5f, 0.85f, 1.5f, 4f)) assertTrue(abs(AudioMath.softLimit(v)) <= 1f)
        assertEquals(0.5f, AudioMath.softLimit(0.5f), 0f)
    }

    @Test fun timeLeftNeedsEnoughToJudge() {
        assertNull(AudioMath.timeLeft(0.01f, 5000))
        assertEquals(30_000L, AudioMath.timeLeft(0.25f, 10_000))
        assertNull(AudioMath.timeLeft(1f, 10_000))
    }

    @Test fun namesAndClocks() {
        assertTrue(AudioMath.looksMachineMade("AUD-20241203-WA0004"))
        assertTrue(AudioMath.looksMachineMade("rec_1733212345"))
        assertFalse(AudioMath.looksMachineMade("Plumber quote"))
        assertEquals("Kitchen sink quote from Dave", AudioMath.openingWords("Um so kitchen sink quote from Dave on Friday about the leak. Then more."))
        assertEquals("Voice recording", AudioMath.openingWords("um uh"))
        assertEquals("1:05", AudioMath.clock(65.0)); assertEquals("1:01:01", AudioMath.clock(3661.0))
        assertEquals("a-b-c", AudioMath.safeName("a/b:c")); assertEquals("Audio", AudioMath.safeName("  "))
    }

    @Test fun editShaperFadesAcrossChunksAndRampsJoins() {
        // 2 s of full-scale stereo at 1 kHz rate, in two pieces of 1 s, fed in 250-frame chunks: the very start and end
        // are silent, the middle is untouched, and each join dips to zero over the ramp so a cut never clicks.
        val rate = 1000; val ch = 2
        val sh = EditShaper(2.0, 0.5, 0.5, 1f, listOf(1.0, 1.0), 0.05)
        val out = ArrayList<Float>()
        for (piece in 0..1) repeat(4) { out += sh.shape(FloatArray(250 * ch) { 1f }, 250 * ch, ch, rate, piece, 0.0).toList() }
        assertEquals(0f, out[0], 1e-6f)
        assertEquals(1f, out[2 * 700], 1e-3f)
        assertTrue("the join dips", out[2 * 999] < 0.1f && out[2 * 1000] < 0.1f)
        assertTrue("fade out at the end", out[out.size - 2] < 0.01f)
        val boosted = EditShaper(1.0, 0.0, 0.0, 4f).shape(FloatArray(10) { 0.9f }, 10, 1, rate, 0, 0.0)
        assertTrue("a boost never clips", boosted.all { it <= 1f })
    }
}
