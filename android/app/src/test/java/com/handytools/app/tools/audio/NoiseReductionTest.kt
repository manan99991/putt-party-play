package com.handytools.app.tools.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin

/** The noise remover and the joiner, on plain numbers. */
class NoiseReductionTest {
    private val rate = 16_000
    private fun dB(x: FloatArray, r: IntRange) = 10 * log10(r.sumOf { x[it].toDouble() * x[it] } / r.count() + 1e-12)
    private fun fed(x: FloatArray, ch: Int, r: NoiseReducer): FloatArray {
        var out = FloatArray(0); var i = 0; val rnd = Random(1)
        while (i < x.size) { val n = minOf(x.size - i, (1 + rnd.nextInt(3_000)) * ch); out += r.push(x.copyOfRange(i, i + n), n); i += n }
        return out + r.finish()
    }
    @Test fun withNothingToTakeOutTheSoundComesBackTheSame() {
        // Noise far below the sound: every pitch passes, so what comes out is what went in, to the sample, both channels.
        val x = FloatArray(rate * 2 * 2) { i -> if (i % 2 == 0) 0.3f * sin(2 * PI * 300 * (i / 2) / rate).toFloat() else 0.2f * sin(2 * PI * 700 * (i / 2) / rate).toFloat() }
        val size = NoiseSpectrum(rate, 2).size
        val r = NoiseReducer.of(rate, 2, NoiseMeter.Noise(FloatArray(size / 2 + 1) { 1e-12f }, 60.0, rate, size), 0.6)!!
        val y = fed(x, 2, r); assertEquals(x.size, y.size)
        for (i in 8_000 until x.size - 8_000) assertTrue("$i: ${x[i]} ${y[i]}", abs(x[i] - y[i]) < 0.02f)
    }
    @Test fun hissGoesAndTheToneStays() {
        val rnd = Random(3); val x = FloatArray(rate * 6) { i -> 0.03f * (rnd.nextFloat() * 2 - 1) + (if (i / rate % 2 == 1) 0.2f * sin(2 * PI * 440 * i / rate).toFloat() else 0f) }
        val m = NoiseMeter(rate, 1); m.push(x); val n = m.noise!!; assertTrue("${n.above}", n.above > 9)
        val y = fed(x, 1, NoiseReducer.of(rate, 1, n, 0.6)!!); assertEquals(x.size, y.size)
        assertTrue(dB(y, 34_000 until 46_000) < dB(x, 34_000 until 46_000) - 10); assertEquals(dB(x, 18_000 until 30_000), dB(y, 18_000 until 30_000), 1.0)
        // Learnt at one speed, used at another: still the same noise.
        assertTrue(NoiseReducer.worth(n, 0.6)); assertFalse(NoiseReducer.worth(n, 0.0)); assertFalse(NoiseReducer.worth(null, 1.0))
    }
    @Test fun aSteadySoundIsNotNoise() {
        val m = NoiseMeter(rate, 1); m.push(FloatArray(rate * 4) { 0.2f * sin(2 * PI * 440 * it / rate).toFloat() }); assertNull(NoiseReducer.of(rate, 1, m.noise, 1.0))
        val silent = NoiseMeter(rate, 1); silent.push(FloatArray(rate * 4)); assertNull(silent.noise)
    }
    @Test fun aBlendIsAsLongAsItShouldBeAndNothingIsLost() {
        val j = JoinShaper(listOf(1f, 2f), listOf(3.0, 3.0), 1.0); var out = FloatArray(0)
        for (p in 0..1) for (k in 0 until 30) out += j.shape(FloatArray(100) { 0.2f }, 100, 1, 1_000, p, k * 0.1)
        out += j.flush(1, 1_000)
        assertEquals("a second shared", 5_000, out.size); assertEquals(0.2f, out[1_000], 1e-4f); assertEquals(0.4f, out[4_500], 1e-4f); assertTrue((2_000 until 3_000).all { out[it] in 0.19f..0.46f })
    }
    @Test fun aSampleReadAndWrittenIsTheSame() { for (s in -32768..32767) assertEquals(s, AudioMath.pcm16(s / 32768f)); assertEquals(32767, AudioMath.pcm16(1.5f)) }
}
