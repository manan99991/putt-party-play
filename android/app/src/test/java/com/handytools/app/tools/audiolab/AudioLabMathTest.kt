package com.handytools.app.tools.audiolab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** The iPhone's Audio Lab engine tests (pitch, note math, tune guide), plus the tone generator's sound. */
class AudioLabMathTest {
    private val rate = 44100.0
    private fun tone(hz: Double, n: Int = 4096, square: Boolean = false) = FloatArray(n) { i ->
        val v = sin(2 * PI * hz * i / rate); (if (square) (if (v >= 0) 0.5 else -0.5) else 0.5 * v).toFloat()
    }

    @Test fun pitchDetectionAndNoteMath() {
        val a = Pitch.detect(tone(440.0), rate)!!
        assertEquals(440.0, a.first, 1.5); assertTrue(a.second > 0.9)
        assertEquals("low E string", 82.41, Pitch.detect(tone(82.41, 8192), rate)!!.first, 1.0)
        assertEquals("square wave fundamental", 220.0, Pitch.detect(tone(220.0, square = true), rate)!!.first, 2.0)
        assertNull("silence is not a note", Pitch.detect(FloatArray(4096), rate))
        val rnd = java.util.Random(7)
        assertNull("noise is not a note", Pitch.detect(FloatArray(4096) { rnd.nextFloat() - 0.5f }, rate))
        val n = Pitch.note(440.0)
        assertEquals("A", n.name); assertEquals(4, n.octave); assertEquals(0.0, n.cents, 0.01)
        val sharp = Pitch.note(446.0)
        assertEquals("A", sharp.name); assertEquals(23.4, sharp.cents, 0.5)
        assertEquals("C", Pitch.note(261.63).name); assertEquals(4, Pitch.note(261.63).octave)
        assertEquals(440.0, Pitch.frequency(69), 1e-9); assertEquals(82.41, Pitch.frequency(40), 0.01)
        assertEquals(-7.85, Pitch.note(440.0, 442.0).cents, 0.1)
    }

    @Test fun tuneGuide() {
        val a2 = Pitch.frequency(45)
        assertEquals(TuneGuide.Move.InTune, TuneGuide.advice(110.1, a2))
        assertTrue(TuneGuide.advice(104.0, a2) is TuneGuide.Move.Up)
        assertTrue(TuneGuide.advice(116.0, a2) is TuneGuide.Move.Down)
        assertTrue(TuneGuide.advice(147.0, a2) is TuneGuide.Move.WrongString)
        assertTrue(TuneGuide.words(TuneGuide.Move.Up(50.0)).contains("tighten"))
        assertTrue(TuneGuide.words(TuneGuide.Move.Down(10.0)).contains("loosen"))
        assertEquals(listOf("E2", "A2", "D3", "G3", "B3", "E4"), TuneGuide.presets[1].second.map { val x = Pitch.note(Pitch.frequency(it)); x.name + x.octave })
    }

    @Test fun theGeneratorPlaysTheRightToneOnTheRightSide() {
        val s = ToneSynth(rate)
        s.hz = 440.0; s.pan = -1f
        val out = FloatArray(8192 * 2); s.render(out, 8192)
        val left = FloatArray(8192) { out[2 * it] }; val right = FloatArray(8192) { out[2 * it + 1] }
        assertEquals(440.0, Pitch.detect(left, rate)!!.first, 1.5)
        assertTrue("right is silent when panned left", right.all { it == 0f })
        // Water eject: 165 Hz in bursts, 300 ms on and 200 ms off.
        val w = ToneSynth(rate); w.hz = 165.0; w.wave = ToneSynth.Wave.SQUARE; w.gain = 1f; w.pulse = true
        val e = FloatArray(44100 * 2); w.render(e, 44100)
        val onAt = { sec: Double -> e[2 * (sec * rate).toInt()] != 0f }
        assertTrue(onAt(0.1)); assertTrue(!onAt(0.4)); assertTrue(onAt(0.6)); assertTrue(!onAt(0.9))
        assertEquals(16000.0, ToneSynth.glide(40.0, 16000.0, 300, 300), 1e-6)
        assertEquals(800.0, ToneSynth.glide(40.0, 16000.0, 150, 300), 1.0)
        assertEquals(440.0, ToneSynth.hzOf(ToneSynth.sliderOf(440.0)), 1e-6)
        assertEquals("440.0 Hz", ToneSynth.label(440.0)); assertEquals("5.00 kHz", ToneSynth.label(5000.0))
    }
}
