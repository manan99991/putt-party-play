package com.handytools.app.tools.audiolab

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Pitch math (the iPhone's Pitch, ported 14 Dec): nearest note, a string's frequency, and the live pitch of a buffer. Pure. */
object Pitch {
    val names = listOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")

    data class Note(val name: String, val octave: Int, val cents: Double)

    private fun log2(x: Double) = ln(x) / ln(2.0)

    /** Nearest note to a frequency: name, octave, and cents off (−50…50). */
    fun note(hz: Double, a4: Double = 440.0): Note {
        if (hz <= 0) return Note("—", 0, 0.0)
        val n = 12 * log2(hz / a4) + 69
        val midi = n.roundToInt()
        return Note(names[((midi % 12) + 12) % 12], Math.floorDiv(midi, 12) - 1, (n - midi) * 100)
    }

    fun frequency(midi: Int, a4: Double = 440.0) = a4 * 2.0.pow((midi - 69) / 12.0)

    /** Fundamental frequency via the normalised square difference function (McLeod-style peak pick).
     *  From 35 Hz: a bass guitar's low E is 41. Null when the signal is too quiet or too noisy to trust (clarity < 0.85). */
    fun detect(x: FloatArray, sampleRate: Double, minHz: Double = 35.0, maxHz: Double = 1500.0): Pair<Double, Double>? {
        val n = x.size
        if (n < 1024) return null
        var sq = 0.0; for (v in x) sq += v * v
        if (sqrt(sq / n) <= 0.005) return null
        val maxLag = minOf(n / 2, (sampleRate / minHz).toInt()); val minLag = maxOf(2, (sampleRate / maxHz).toInt())
        if (maxLag <= minLag) return null
        val nsdf = FloatArray(maxLag + 1)
        for (lag in minLag..maxLag) {
            var acf = 0.0; var m = 0.0
            for (i in 0 until n - lag) { val a = x[i]; val b = x[i + lag]; acf += a * b; m += a * a + b * b }
            nsdf[lag] = if (m > 0) (2 * acf / m).toFloat() else 0f
        }
        var start = minLag
        while (start < maxLag && nsdf[start] > 0) start++
        var best = -1; var bestV = 0f
        var i = start
        while (i < maxLag) {
            if (nsdf[i] > 0) {
                var peak = i
                while (i < maxLag && nsdf[i] > 0) { if (nsdf[i] > nsdf[peak]) peak = i; i++ }
                if (nsdf[peak] > bestV) { bestV = nsdf[peak]; best = peak }
            } else i++
        }
        if (best <= 0) return null
        var chosen = best
        i = start
        while (i < maxLag) {
            if (nsdf[i] > 0) {
                var peak = i
                while (i < maxLag && nsdf[i] > 0) { if (nsdf[i] > nsdf[peak]) peak = i; i++ }
                if (nsdf[peak] >= 0.9f * bestV) { chosen = peak; break }
            } else i++
        }
        val clarity = nsdf[chosen].toDouble()
        if (clarity < 0.85) return null
        var lag = chosen.toDouble()
        if (chosen in 1 until maxLag) {
            val a = nsdf[chosen - 1].toDouble(); val b = nsdf[chosen].toDouble(); val c = nsdf[chosen + 1].toDouble()
            val d = a - 2 * b + c
            if (d != 0.0) lag += 0.5 * (a - c) / d
        }
        return sampleRate / lag to clarity
    }
}

/** One string at a time: how far off it is and which way to turn the peg (the iPhone's TuneGuide). Pure. */
object TuneGuide {
    sealed class Move { data class WrongString(val heard: Double) : Move(); data class Up(val cents: Double) : Move(); data class Down(val cents: Double) : Move(); object InTune : Move() }

    fun advice(hz: Double, target: Double): Move {
        if (hz <= 0 || target <= 0) return Move.WrongString(hz)
        val cents = 1200 * ln(hz / target) / ln(2.0)
        if (abs(cents) > 450) return Move.WrongString(hz)
        if (abs(cents) <= 5) return Move.InTune
        return if (cents < 0) Move.Up(-cents) else Move.Down(cents)
    }

    fun words(m: Move) = when (m) {
        is Move.WrongString -> "That's a different string — play the one shown"
        is Move.Up -> if (m.cents > 30) "Tune up — tighten the peg" else "Nearly — tighten a touch"
        is Move.Down -> if (m.cents > 30) "Tune down — loosen the peg" else "Nearly — loosen a touch"
        Move.InTune -> "In tune — hold it…"
    }

    /** Instrument presets: MIDI numbers of the open strings, low to high (the iPhone's list). */
    val presets = listOf("Chromatic" to emptyList(), "Guitar" to listOf(40, 45, 50, 55, 59, 64), "Drop D" to listOf(38, 45, 50, 55, 59, 64),
        "Half step down" to listOf(39, 44, 49, 54, 58, 63), "Open G" to listOf(38, 43, 50, 55, 59, 62), "DADGAD" to listOf(38, 45, 50, 55, 57, 62),
        "Bass" to listOf(28, 33, 38, 43), "Ukulele" to listOf(67, 60, 64, 69), "Violin" to listOf(55, 62, 69, 76), "Mandolin" to listOf(55, 62, 69, 76),
        "Viola" to listOf(48, 55, 62, 69), "Cello" to listOf(36, 43, 50, 57), "Banjo" to listOf(67, 50, 55, 59, 62))
}

/** The tone generator's sound (the iPhone's ToneGenerator render block), as plain sample math. Pure. */
class ToneSynth(private val rate: Double) {
    enum class Wave(val title: String) { SINE("Sine"), SQUARE("Square"), TRIANGLE("Triangle") }
    @Volatile var hz = 440.0
    @Volatile var gain = 0.5f
    @Volatile var wave = Wave.SINE
    @Volatile var pan = 0f          // −1 left … 1 right
    @Volatile var pulse = false     // water eject: 300 ms on / 200 ms off
    private var phase = 0.0
    private var t = 0.0

    /** Fills [out] with interleaved stereo frames (L, R, L, R …). */
    fun render(out: FloatArray, frames: Int) {
        val inc = hz / rate
        val lg = gain * minOf(1f, 1 - pan); val rg = gain * minOf(1f, 1 + pan)
        for (i in 0 until frames) {
            phase += inc; if (phase >= 1) phase -= 1
            t += 1 / rate
            var s = when (wave) {
                Wave.SQUARE -> if (phase < 0.5) 1f else -1f
                Wave.TRIANGLE -> (4 * abs(phase - 0.5) - 1).toFloat()
                Wave.SINE -> sin(2 * PI * phase).toFloat()
            }
            if (pulse && t % 0.5 >= 0.3) s = 0f
            s *= 0.6f
            out[2 * i] = s * lg; out[2 * i + 1] = s * rg
        }
    }

    companion object {
        /** A logarithmic glide: the frequency at step [i] of [steps] from [from] to [to]. */
        fun glide(from: Double, to: Double, i: Int, steps: Int) = from * (to / from).pow(i.toDouble() / steps)
        /** The slider's position (0…1) for a frequency between 20 Hz and 20 kHz, and back. */
        fun sliderOf(hz: Double) = (kotlin.math.log10(hz) - kotlin.math.log10(20.0)) / 3.0
        fun hzOf(slider: Double) = 10.0.pow(kotlin.math.log10(20.0) + slider * 3.0)
        fun label(hz: Double) = if (hz < 1000) String.format(java.util.Locale.US, "%.1f Hz", hz) else String.format(java.util.Locale.US, "%.2f kHz", hz / 1000)
    }
}
