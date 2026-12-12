package com.handytools.app.tools.findphone

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** The iPhone's PhoneFinderTests, sound for sound (same seeded generator), so both phones are held to one bar. */
class PhoneFinderTest {
    private val sr = 48_000.0
    private var seed: ULong = 42u
    private fun rnd(): Double { seed = seed * 6364136223846793005uL + 1442695040888963407uL; return (seed shr 11).toDouble() / (1L shl 53).toDouble() }
    private fun gauss(): Double { val u = max(rnd(), 1e-12); val v = rnd(); return sqrt(-2 * ln(u)) * cos(2 * PI * v) }

    private fun clap(amp: Double = 0.7): DoubleArray {
        val n = (0.12 * sr).toInt()
        val x = DoubleArray(n) { i -> val t = i / sr; gauss() * exp(-t / 0.012) * min(1.0, t / 0.0008) }
        var prev = 0.0
        for (i in x.indices) { val v = x[i]; val d = v - prev; prev = v; x[i] = d * 0.7 + v * 0.3 }
        val m = x.maxOf { abs(it) }
        return DoubleArray(n) { amp * x[it] / m }
    }
    private fun knock(amp: Double = 0.6) = DoubleArray((0.08 * sr).toInt()) { i -> val t = i / sr; amp * sin(2 * PI * 180 * t) * exp(-t / 0.015) + amp * 0.2 * gauss() * exp(-t / 0.003) }
    private fun key() = DoubleArray((0.01 * sr).toInt()) { i -> 0.08 * gauss() * exp(-i / sr / 0.002) }
    private fun tone(dur: Double, f: Double = 1800.0, amp: Double = 0.3): DoubleArray {
        var ph = 0.0
        return DoubleArray((dur * sr).toInt()) { i -> val t = i / sr; ph += 2 * PI * f * (1 + 0.01 * sin(2 * PI * 5 * t)) / sr; amp * sin(ph) * min(1.0, t / 0.03) }
    }
    private fun room(secs: Double, noise: Double = 0.004) = DoubleArray((secs * sr).toInt()) { gauss() * noise }
    private fun place(secs: Double, events: List<Pair<Double, DoubleArray>>, noise: Double = 0.004): DoubleArray {
        val y = room(secs, noise)
        for ((t0, s) in events) { val i = (t0 * sr).toInt(); for (k in s.indices) if (i + k < y.size) y[i + k] += s[k] }
        return y
    }
    private fun speech(secs: Double): DoubleArray {
        var ph = 0.0
        val x = DoubleArray((secs * sr).toInt()) { i ->
            val t = i / sr; ph += 2 * PI * (120 + 20 * sin(2 * PI * 0.7 * t)) / sr
            var v = 0.0; for (k in 1..24) v += sin(k * ph) / k
            v * max(0.0, sin(2 * PI * 4 * t)).pow(2) * 0.25 + gauss() * 0.004
        }
        var s = 0.1
        while (s < secs) { val i = (s * sr).toInt(); for (k in 0 until (0.02 * sr).toInt()) if (i + k < x.size) x[i + k] += gauss() * exp(-k / sr / 0.004) * 0.15; s += 0.25 }
        return x
    }
    private fun music(secs: Double): DoubleArray {
        val x = DoubleArray((secs * sr).toInt()) { i -> val t = i / sr; 0.1 * (sin(2 * PI * 220 * t) + sin(2 * PI * 277 * t) + sin(2 * PI * 330 * t)) }
        var s = 0.0
        while (s < secs) {
            val i = (s * sr).toInt(); for (k in 0 until (0.1 * sr).toInt()) if (i + k < x.size) { val t = k / sr; x[i + k] += 0.5 * sin(2 * PI * 60 * t) * exp(-t / 0.03) }
            val j = ((s + 0.25) * sr).toInt(); for (k in 0 until (0.03 * sr).toInt()) if (j + k < x.size) x[j + k] += 0.25 * gauss() * exp(-k / sr / 0.005)
            s += 0.5
        }
        return x
    }
    private fun add(a: DoubleArray, b: DoubleArray) = DoubleArray(min(a.size, b.size)) { a[it] + b[it] }

    private fun feedAll(x: DoubleArray, feed: (FloatArray) -> Boolean): Boolean {
        val f = FloatArray(x.size) { x[it].toFloat() }
        var heard = false
        var i = 0
        while (i < f.size) { if (feed(f.copyOfRange(i, min(f.size, i + 4800)))) heard = true; i += 4800 }
        return heard
    }
    private fun claps(x: DoubleArray, needed: Int = 3): Boolean { val d = PhoneFinder.Claps(sr, needed); return feedAll(x) { d.feed(it) } }
    private fun whistle(x: DoubleArray): Boolean { val d = PhoneFinder.Whistle(sr); return feedAll(x) { d.feed(it) } }

    @Test fun threeClapsRing() = assertTrue(claps(place(4.0, listOf(1.0 to clap(), 1.4 to clap(0.6), 1.8 to clap(0.8)))))
    @Test fun softFarClapsRing() = assertTrue(claps(place(4.0, listOf(1.0 to clap(0.12), 1.45 to clap(0.1), 1.9 to clap(0.12)))))
    @Test fun fourAndFiveClapsRing() {
        assertTrue(claps(place(5.0, listOf(1.0 to clap(), 1.4 to clap(), 1.8 to clap(), 2.2 to clap()))))
        assertTrue(claps(place(5.0, (0 until 5).map { (1 + 0.35 * it) to clap() })))
    }
    @Test fun clapsOverSpeechAndMusicRing() {
        val c = place(4.0, listOf(1.0 to clap(), 1.4 to clap(), 1.8 to clap()))
        assertTrue("over speech", claps(add(speech(4.0), c)))
        val m = place(4.0, listOf(1.0 to clap(), 1.45 to clap(), 1.9 to clap()))
        assertTrue("over music", claps(add(music(4.0), m)))
    }
    @Test fun twoClapsDoNot() = assertFalse(claps(place(4.0, listOf(1.0 to clap(), 1.4 to clap()))))
    @Test fun speechMusicTypingKnockingDoNot() {
        assertFalse("speech", claps(speech(8.0)))
        assertFalse("music", claps(music(8.0)))
        assertFalse("loud music", claps(music(8.0).map { it * 2 }.toDoubleArray()))
        val keys = ArrayList<Pair<Double, DoubleArray>>(); var t = 0.5; while (t < 5.5) { keys.add(t to key()); t += 0.13 }
        assertFalse("typing", claps(place(6.0, keys)))
        assertFalse("knock knock knock", claps(place(4.0, listOf(1.0 to knock(), 1.2 to knock(), 1.4 to knock()))))
        assertFalse("loud steady noise", claps(room(6.0, 0.05)))
    }
    @Test fun slowOrUnevenClapsDoNot() {
        assertFalse("2 s apart", claps(place(8.0, listOf(1.0 to clap(), 3.0 to clap(), 5.0 to clap()))))
        assertFalse("uneven", claps(place(4.0, listOf(1.0 to clap(), 1.25 to clap(), 2.0 to clap()))))
    }
    @Test fun aHeldWhistleRings() {
        assertTrue(whistle(place(3.0, listOf(1.0 to tone(0.8)))))
        assertTrue("quiet whistle", whistle(place(3.0, listOf(1.0 to tone(0.8, amp = 0.05)))))
        assertTrue("lower whistle", whistle(place(3.0, listOf(1.0 to tone(0.8, f = 1200.0)))))
    }
    @Test fun shortBeepsSpeechMusicAndNoiseDoNotWhistle() {
        assertFalse("0.2 s", whistle(place(3.0, listOf(1.0 to tone(0.2)))))
        assertFalse("short beep", whistle(place(3.0, listOf(1.0 to tone(0.3, f = 3000.0)))))
        assertFalse("speech", whistle(speech(8.0)))
        assertFalse("music", whistle(music(8.0)))
        assertFalse("noise", whistle(room(8.0, 0.05)))
    }

    @Test fun lyingStillIsNotMoved() {
        assertFalse(PhoneFinder.moved(0.0, 0.0, -1.0, 0.02, -0.01, -0.99))
        assertFalse("a tap on the table", PhoneFinder.moved(0.0, 0.0, -1.0, 0.1, 0.05, -1.05))
    }
    @Test fun pickedUpIsMoved() {
        assertTrue("tilted 30°", PhoneFinder.moved(0.0, 0.0, -1.0, 0.0, -0.5, -0.86))
        assertTrue("lifted fast", PhoneFinder.moved(0.0, 0.0, -1.0, 0.0, 0.0, -1.5))
        assertTrue("stood up", PhoneFinder.moved(0.0, 0.0, -1.0, 0.0, -1.0, 0.0))
    }
}
