package com.handytools.app.tools.power

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The photo brain on Android — the twin of the iOS PhotoBrain and the off-device Python reference. It reads what a
 * shot actually is (how dark, how flat, how clipped, what colour cast) and decides what a pro would change — white
 * balance, black/white point, a shadow/highlight tone curve, local contrast, vibrance, denoise, sharpen — then applies
 * it. Everything here is pure (ARGB int arrays, no Android framework), so it unit-tests on the JVM and matches iOS.
 *
 * The two halves of the brain — [stats] and [decide] — are identical maths to the Swift and Python versions. Only
 * [apply] pushes pixels, and it does so the portable way (a per-pixel LUT plus a separable box blur).
 */
object PhotoBrain {

    enum class Scene { EVERYDAY, NIGHT, STARS, PORTRAIT, GROUP, PET, FOOD, DOCUMENT, SNOW_BEACH, BACKLIT, LANDSCAPE, CLOSEUP, INDOOR, SUNSET }

    data class Stats(
        val black: Double, val white: Double, val mean: Double,
        val shadowClip: Double, val highClip: Double, val rms: Double,
        val mr: Double, val mg: Double, val mb: Double,
    )

    data class Params(
        val wbR: Double, val wbG: Double, val wbB: Double,
        val levBlack: Double, val levWhite: Double, val levOutLo: Double, val levOutHi: Double,
        val curve: DoubleArray, val clarity: Double, val vibrance: Double, val denoise: Double, val sharpen: Double,
    )

    private fun clamp(v: Double, lo: Double, hi: Double) = if (v < lo) lo else if (v > hi) hi else v
    private fun clampI(v: Int, lo: Int, hi: Int) = if (v < lo) lo else if (v > hi) hi else v

    // ---------------------------------------------------------------- read (pure)

    /** ARGB pixels (as from Bitmap.getPixels). */
    fun stats(argb: IntArray, w: Int, h: Int): Stats {
        if (w <= 0 || h <= 0 || argb.size < w * h) return Stats(0.0, 1.0, 0.5, 0.0, 0.0, 0.0, 0.5, 0.5, 0.5)
        val n = w * h
        val lum = DoubleArray(n)
        var shadowN = 0; var highN = 0
        var mr = 0.0; var mg = 0.0; var mb = 0.0; var midN = 0
        var sum = 0.0
        for (i in 0 until n) {
            val p = argb[i]
            val r = ((p shr 16) and 0xFF) / 255.0
            val g = ((p shr 8) and 0xFF) / 255.0
            val b = (p and 0xFF) / 255.0
            val l = 0.299 * r + 0.587 * g + 0.114 * b
            lum[i] = l; sum += l
            if (l < 2.0 / 255) shadowN++
            if (l > 253.0 / 255) highN++
            if (l > 0.15 && l < 0.9) { mr += r; mg += g; mb += b; midN++ }
        }
        val mean = sum / n
        var variance = 0.0
        for (l in lum) variance += (l - mean) * (l - mean)
        variance /= n
        val sorted = lum.clone(); sorted.sort()
        fun pct(p: Double) = sorted[min(sorted.size - 1, max(0, (p * (sorted.size - 1)).toInt()))]
        val mids: Double
        if (midN <= 16) {
            mr = 0.0; mg = 0.0; mb = 0.0
            for (i in 0 until n) {
                val p = argb[i]
                mr += ((p shr 16) and 0xFF) / 255.0; mg += ((p shr 8) and 0xFF) / 255.0; mb += (p and 0xFF) / 255.0
            }
            mids = n.toDouble()
        } else mids = midN.toDouble()
        return Stats(pct(0.01), pct(0.99), mean, shadowN.toDouble() / n, highN.toDouble() / n, sqrt(variance), mr / mids, mg / mids, mb / mids)
    }

    // ---------------------------------------------------------------- decide (pure) — mirrors iOS + Python

    fun decide(s: Stats, scene: Scene): Params {
        val gr = if (s.mr > 1e-4) s.mg / s.mr else 1.0
        val gb = if (s.mb > 1e-4) s.mg / s.mb else 1.0
        val castStrength = when (scene) { Scene.SUNSET -> 0.25; Scene.FOOD -> 0.6; else -> 0.85 }
        val wbR = clamp(1.0 + (gr - 1.0) * castStrength, 0.82, 1.18)
        val wbB = clamp(1.0 + (gb - 1.0) * castStrength, 0.82, 1.18)

        val span = s.white - s.black
        val levBlack: Double; val levWhite: Double; val levOutLo: Double; val levOutHi: Double
        if (span < 0.86 && span > 0.02) {
            levBlack = s.black; levWhite = s.white; levOutLo = 0.004
            levOutHi = if (scene == Scene.SNOW_BEACH || scene == Scene.BACKLIT) 0.98 else 0.996
        } else { levBlack = 0.0; levWhite = 1.0; levOutLo = 0.0; levOutHi = 1.0 }

        val dark = max(0.0, 0.46 - s.mean) / 0.46
        var shadowLift = when (scene) { Scene.NIGHT -> 0.55; Scene.STARS -> 0.5; Scene.BACKLIT -> 0.6; Scene.INDOOR -> 0.35; else -> 0.0 }
        shadowLift = clamp(max(shadowLift, dark * 0.5), 0.0, 0.7)
        var highlightPull = s.highClip * 3.0
        if (scene == Scene.SNOW_BEACH || scene == Scene.BACKLIT || scene == Scene.SUNSET) highlightPull = max(highlightPull, 0.25)
        highlightPull = clamp(highlightPull, 0.0, 0.5)
        val curve = doubleArrayOf(
            0.0,
            clamp(0.25 + 0.20 * shadowLift, 0.0, 1.0),
            clamp(0.5 + 0.05 * shadowLift - 0.02 * highlightPull, 0.0, 1.0),
            clamp(0.75 - 0.12 * highlightPull, 0.0, 1.0),
            1.0,
        )
        val clarity = when (scene) {
            Scene.LANDSCAPE -> 0.5; Scene.SNOW_BEACH, Scene.BACKLIT, Scene.CLOSEUP -> 0.45
            Scene.DOCUMENT -> 0.6; Scene.FOOD -> 0.35; Scene.SUNSET -> 0.3; else -> 0.3
        }
        val vibrance = when (scene) {
            Scene.FOOD, Scene.SUNSET -> 0.45; Scene.LANDSCAPE -> 0.4; Scene.SNOW_BEACH, Scene.CLOSEUP -> 0.35
            Scene.PET -> 0.3; Scene.PORTRAIT, Scene.GROUP -> 0.12; Scene.DOCUMENT -> 0.0; else -> 0.25
        }
        var denoise = when (scene) { Scene.NIGHT, Scene.STARS -> 0.9; Scene.INDOOR, Scene.BACKLIT -> 0.4; else -> 0.15 }
        denoise = clamp(max(denoise, dark * 0.6), 0.0, 1.0)
        val sharpen = when (scene) {
            Scene.DOCUMENT -> 0.7; Scene.LANDSCAPE, Scene.CLOSEUP -> 0.5; Scene.PET -> 0.45
            Scene.PORTRAIT -> 0.25; Scene.GROUP -> 0.3; else -> 0.4
        }
        return Params(wbR, 1.0, wbB, levBlack, levWhite, levOutLo, levOutHi, curve, clarity, vibrance, denoise, sharpen)
    }

    /** When Android has no live scene reader, pick a sensible scene from the shot itself. */
    fun autoScene(s: Stats): Scene = when {
        s.mean < 0.18 -> Scene.NIGHT
        s.highClip > 0.08 && s.black < 0.2 -> Scene.BACKLIT
        s.white - s.black < 0.5 -> Scene.LANDSCAPE   // flat / hazy benefits from contrast + clarity
        else -> Scene.EVERYDAY
    }

    // ---------------------------------------------------------------- apply (pure, portable)

    private fun toneLut(points: DoubleArray): DoubleArray {
        val xs = doubleArrayOf(0.0, .25, .5, .75, 1.0)
        val lut = DoubleArray(256)
        for (i in 0 until 256) {
            val x = i / 255.0
            var seg = 0
            while (seg < 3 && x > xs[seg + 1]) seg++
            val t = (x - xs[seg]) / (xs[seg + 1] - xs[seg])
            lut[i] = points[seg] + (points[seg + 1] - points[seg]) * t
        }
        return lut
    }

    /** Separable box blur via prefix sums — O(pixels), independent of radius, so it stays fast at full resolution. */
    private fun boxBlur(src: DoubleArray, w: Int, h: Int, radius: Int): DoubleArray {
        if (radius < 1) return src.clone()
        val tmp = DoubleArray(src.size); val out = DoubleArray(src.size)
        // horizontal: running prefix sum per row
        val pre = DoubleArray(w + 1)
        for (y in 0 until h) {
            val row = y * w
            pre[0] = 0.0
            for (x in 0 until w) pre[x + 1] = pre[x] + src[row + x]
            for (x in 0 until w) {
                val lo = max(0, x - radius); val hi = min(w, x + radius + 1)
                tmp[row + x] = (pre[hi] - pre[lo]) / (hi - lo)
            }
        }
        // vertical: running prefix sum per column
        val prec = DoubleArray(h + 1)
        for (x in 0 until w) {
            prec[0] = 0.0
            for (y in 0 until h) prec[y + 1] = prec[y] + tmp[y * w + x]
            for (y in 0 until h) {
                val lo = max(0, y - radius); val hi = min(h, y + radius + 1)
                out[y * w + x] = (prec[hi] - prec[lo]) / (hi - lo)
            }
        }
        return out
    }

    /** Enhance ARGB pixels in place-safe way (returns a new IntArray). Pure — the Bitmap wrapper lives in the screen. */
    fun apply(argb: IntArray, w: Int, h: Int, p: Params): IntArray {
        val n = w * h
        val r = DoubleArray(n); val g = DoubleArray(n); val b = DoubleArray(n)
        // per-pixel LUT: white balance -> levels -> tone curve
        val span = max(1e-3, p.levWhite - p.levBlack)
        val scale = (p.levOutHi - p.levOutLo) / span
        val lut = toneLut(p.curve)
        fun chan(v0: Double, gain: Double): Double {
            var v = clamp(v0 * gain, 0.0, 1.0)
            v = clamp((v - p.levBlack) * scale + p.levOutLo, 0.0, 1.0)
            return lut[clampI((v * 255).toInt(), 0, 255)]
        }
        for (i in 0 until n) {
            val px = argb[i]
            r[i] = chan(((px shr 16) and 0xFF) / 255.0, p.wbR)
            g[i] = chan(((px shr 8) and 0xFF) / 255.0, p.wbG)
            b[i] = chan((px and 0xFF) / 255.0, p.wbB)
        }
        // clarity (large-radius unsharp on luma applied to each channel)
        if (p.clarity > 0) {
            val lum = DoubleArray(n) { 0.299 * r[it] + 0.587 * g[it] + 0.114 * b[it] }
            val blur = boxBlur(lum, w, h, max(2, (min(w, h) * 0.03).toInt()))
            for (i in 0 until n) {
                val d = p.clarity * (lum[i] - blur[i])
                r[i] = clamp(r[i] + d, 0.0, 1.0); g[i] = clamp(g[i] + d, 0.0, 1.0); b[i] = clamp(b[i] + d, 0.0, 1.0)
            }
        }
        // vibrance (boost the muted colours more than the saturated ones)
        if (p.vibrance > 0) {
            for (i in 0 until n) {
                val l = 0.299 * r[i] + 0.587 * g[i] + 0.114 * b[i]
                val sat = clamp(max(max(kotlin.math.abs(r[i] - l), kotlin.math.abs(g[i] - l)), kotlin.math.abs(b[i] - l)) * 2, 0.0, 1.0)
                val amt = p.vibrance * (1 - sat)
                r[i] = clamp(l + (r[i] - l) * (1 + amt), 0.0, 1.0)
                g[i] = clamp(l + (g[i] - l) * (1 + amt), 0.0, 1.0)
                b[i] = clamp(l + (b[i] - l) * (1 + amt), 0.0, 1.0)
            }
        }
        // denoise (blend a blur, more when the lift was heavy)
        if (p.denoise > 0) {
            val rad = 1 + (p.denoise * 3).toInt(); val mix = p.denoise * 0.6
            val rb = boxBlur(r, w, h, rad); val gb = boxBlur(g, w, h, rad); val bb = boxBlur(b, w, h, rad)
            for (i in 0 until n) { r[i] = r[i] * (1 - mix) + rb[i] * mix; g[i] = g[i] * (1 - mix) + gb[i] * mix; b[i] = b[i] * (1 - mix) + bb[i] * mix }
        }
        // sharpen (small-radius unsharp)
        if (p.sharpen > 0) {
            val k = p.sharpen * 0.8
            val rb = boxBlur(r, w, h, 1); val gb = boxBlur(g, w, h, 1); val bb = boxBlur(b, w, h, 1)
            for (i in 0 until n) {
                r[i] = clamp(r[i] + k * (r[i] - rb[i]), 0.0, 1.0); g[i] = clamp(g[i] + k * (g[i] - gb[i]), 0.0, 1.0); b[i] = clamp(b[i] + k * (b[i] - bb[i]), 0.0, 1.0)
            }
        }
        val out = IntArray(n)
        for (i in 0 until n) {
            val a = (argb[i] shr 24) and 0xFF
            out[i] = (a shl 24) or ((r[i] * 255).toInt().coerceIn(0, 255) shl 16) or ((g[i] * 255).toInt().coerceIn(0, 255) shl 8) or (b[i] * 255).toInt().coerceIn(0, 255)
        }
        return out
    }

    /** Read, decide, apply — the whole brain on one ARGB frame. */
    fun enhance(argb: IntArray, w: Int, h: Int, scene: Scene? = null): IntArray {
        val s = stats(argb, w, h)
        return apply(argb, w, h, decide(s, scene ?: autoScene(s)))
    }
}
