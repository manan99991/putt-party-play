package com.handytools.app.tools.power

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * "Pick a moment": which instants of a video are worth keeping as a photo (25 Dec, Manan: the still tool didn't pick the most
 * amazing moment). Each sampled frame is described by what the phone saw in it — how crisp it is, whether people in it smile and
 * have their eyes open (ML Kit), how well the face is shot, how much is happening, how loud it is — and this turns those into a
 * score and the best few moments to choose from. The same rule as the iPhone's MomentPick.swift (and tools/moments_ref.py).
 */
object MomentPick {
    /** What was seen in one sampled frame. null = not known, which counts as middling, never as bad. */
    data class Frame(
        val t: Double,
        /** 0…1: how much fine detail a light blur takes away (blurred ≈0.1, crisp ≈0.4–0.6). */
        val crisp: Double,
        val luma: Double,
        val faces: Int = 0,
        val smile: Double? = null,
        val eyesOpen: Double? = null,
        val faceQuality: Double? = null,
        /** −1…1. ML Kit has no aesthetics score, so on Android this stays null. */
        val aesthetics: Double? = null,
        val motion: Double = 0.0,
        val loud: Double = 0.0,
        val thumb: IntArray = IntArray(0),
    )

    data class Moment(val t: Double, val score: Double, val why: String)

    fun crispScore(c: Double) = min(1.0, max(0.0, (c - 0.15) / 0.25))

    private fun quantile(v: List<Double>, q: Double): Double {
        if (v.isEmpty()) return 0.0
        val s = v.sorted(); return s[min(s.size - 1, (q * (s.size - 1) + 0.5).toInt())]
    }

    fun scores(f: List<Frame>): List<Double> {
        val mot = f.map { it.motion }; val mMax = mot.maxOrNull() ?: 0.0; val mMed = quantile(mot, 0.5)
        val loud = f.map { it.loud }; val lMax = loud.maxOrNull() ?: 0.0; val lMed = quantile(loud, 0.5)
        val anyFace = f.any { it.faces > 0 }
        return f.map { x ->
            val sh = crispScore(x.crisp)
            val mo = if (mMax > 0 && mMax > 2.5 * mMed + 1e-6) x.motion / mMax else 0.0
            val lo = if (lMax > 0 && lMax > 3 * lMed + 1e-6) max(0.0, (x.loud - lMed) / (lMax - lMed)) else 0.0
            val face = if (x.faces > 0) 0.35 * (x.smile ?: 0.3) + 0.30 * (x.eyesOpen ?: 0.5) + 0.15 * (x.faceQuality ?: 0.5) else 0.0
            val aes = x.aesthetics?.let { (it + 1) / 2 } ?: 0.5
            var s = 0.30 * sh + face + 0.10 * aes + 0.12 * mo * (if (sh > 0.5) 1.0 else 0.5) + 0.15 * lo
            if (sh < 0.45) s *= 0.5
            if (x.luma < 25 || x.luma > 235) s *= 0.15
            if (anyFace && x.faces == 0) s *= 0.6
            s
        }
    }

    fun same(a: IntArray, b: IntArray): Double {
        if (a.isEmpty() || a.size != b.size) return 255.0
        var d = 0L; for (i in a.indices) d += abs(a[i] - b[i])
        return d.toDouble() / a.size
    }

    /** The best moment first, then up to k − 1 others worth a look: apart in time, at least 55% as good, and not the same picture again. */
    fun pick(f: List<Frame>, length: Double, k: Int = 4): List<Moment> {
        val sc = scores(f); val gap = max(0.5, length / 10)
        val chosen = mutableListOf<Int>()
        for (i in sc.indices.sortedByDescending { sc[it] }) {
            if (chosen.isNotEmpty() && sc[i] < 0.55 * sc[chosen[0]]) break
            if (chosen.all { abs(f[i].t - f[it].t) >= gap && same(f[i].thumb, f[it].thumb) >= 6 }) chosen += i
            if (chosen.size == k) break
        }
        return chosen.map { Moment(f[it].t, sc[it], why(f[it], f)) }
    }

    fun why(x: Frame, all: List<Frame>): String {
        val r = mutableListOf<String>()
        if (x.faces > 0 && (x.smile ?: 0.0) >= 0.6) r += if (x.faces > 1) "Smiles" else "Big smile"
        if (x.faces > 0 && (x.eyesOpen ?: 0.0) >= 0.7 && r.size < 2) r += "Eyes open"
        val lMax = all.maxOfOrNull { it.loud } ?: 0.0; val mMax = all.maxOfOrNull { it.motion } ?: 0.0
        if (r.size < 2 && lMax > 0 && x.loud >= 0.9 * lMax && lMax > 3 * quantile(all.map { it.loud }, 0.5)) r += "Loudest moment"
        if (r.size < 2 && mMax > 0 && x.motion >= 0.9 * mMax && mMax > 2.5 * quantile(all.map { it.motion }, 0.5)) r += "Most action"
        if (r.isEmpty()) r += if (crispScore(x.crisp) >= 0.8) "Sharpest" else "Clear shot"
        return r.joinToString(" · ")
    }

    fun sampleTimes(length: Double): List<Double> {
        if (length <= 0.2) return listOf(max(0.0, length / 2))
        val n = min(40.0, max(16.0, length * 4)).toInt(); val lo = length * 0.03; val hi = length * 0.97
        return (0 until n).map { lo + (hi - lo) * it / (n - 1) }
    }

    fun loudness(t: Double, windows: List<Double>, step: Double = 0.1): Double {
        if (windows.isEmpty()) return 0.0
        val c = (t / step).toInt(); val a = max(0, c - 2); val b = min(windows.size - 1, c + 2)
        return if (a <= b) windows.subList(a, b + 1).max() else 0.0
    }

    /** Crispness of a grey picture (row-major, w×h): 1 − (detail left after a 3×3 box blur) / (detail before). */
    fun crispness(px: IntArray, w: Int, h: Int): Double {
        if (w <= 3 || h <= 3 || px.size < w * h) return 0.0
        fun energy(g: DoubleArray): Double {
            var e = 0.0
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                if (x < w - 1) { val d = g[i + 1] - g[i]; e += d * d }
                if (y < h - 1) { val d = g[i + w] - g[i]; e += d * d }
            }
            return e / (w * h)
        }
        val g = DoubleArray(w * h) { px[it].toDouble() }
        val b = DoubleArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0.0; var n = 0.0
            for (dy in -1..1) for (dx in -1..1) { val yy = y + dy; val xx = x + dx; if (yy in 0 until h && xx in 0 until w) { s += g[yy * w + xx]; n += 1 } }
            b[y * w + x] = s / n
        }
        val e = energy(g); return if (e < 1e-6) 0.0 else max(0.0, 1 - energy(b) / e)
    }

    fun difference(a: IntArray, b: IntArray) = if (a.isEmpty() || a.size != b.size) 0.0 else same(a, b)

    /** Each inner frame's motion: the smaller of its differences to the frame before and after (0 for the first and last). */
    fun withMotion(f: List<Frame>): List<Frame> = f.mapIndexed { i, x ->
        if (i == 0 || i == f.size - 1) x else x.copy(motion = min(difference(x.thumb, f[i - 1].thumb), difference(x.thumb, f[i + 1].thumb)))
    }

    /** RMS of 16-bit mono samples, in windows of `win` samples. */
    fun rmsWindows(samples: ShortArray, count: Int, win: Int, carry: DoubleArray, out: MutableList<Double>) {
        // carry[0] = running sum of squares, carry[1] = samples in it
        for (i in 0 until count) {
            val v = samples[i] / 32768.0; carry[0] += v * v; carry[1] += 1.0
            if (carry[1] >= win) { out += sqrt(carry[0] / carry[1]); carry[0] = 0.0; carry[1] = 0.0 }
        }
    }
}
