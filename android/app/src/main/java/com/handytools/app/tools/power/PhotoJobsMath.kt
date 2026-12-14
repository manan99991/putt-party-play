package com.handytools.app.tools.power

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Photo Studio's jobs, the plain arithmetic (the iPhone's ImageStudio): a product placed on white for a marketplace,
 * a profile picture framed on the face, a dark or dull photo fixed (levels, shadows, a healthy middle, clarity, colour,
 * a look) and what changed, in words. Works on ARGB pixel arrays; pure, unit-tested off the phone.
 */
object PhotoJobsMath {
    /** Where a product photo is going, and what that place wants: square, white, the product filling most of it. */
    data class Market(val id: String, val name: String, val side: Int, val fill: Double)
    val markets = listOf(Market("amazon", "Amazon", 2000, 0.85), Market("ebay", "eBay", 1600, 0.8), Market("etsy", "Etsy", 2000, 0.75), Market("fbm", "Marketplace", 1200, 0.78))

    enum class Look(val title: String) { NATURAL("Natural"), VIVID("Vivid"), WARM("Warm"), MONO("Black & white") }
    enum class ProfileBackground(val title: String) { KEEP("Keep"), BLUR("Blur"), PLAIN("Plain colour") }

    data class Box(val x: Int, val y: Int, val w: Int, val h: Int)

    /** The box around everything not see-through (alpha above [threshold]), top-left origin. Null when it's all clear. */
    fun opaqueBounds(px: IntArray, w: Int, h: Int, threshold: Int = 24): Box? {
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        val step = max(1, min(w, h) / 600)
        var y = 0
        while (y < h) { var x = 0; while (x < w) { if ((px[y * w + x] ushr 24) > threshold) { minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y) }; x += step }; y += step }
        if (maxX < minX || maxY < minY) return null
        return Box(minX, minY, min(w - minX, maxX - minX + step), min(h - minY, maxY - minY + step))
    }

    /** Where the trimmed product sits on the square: centred, filling [fill] of it. (left, top, width, height) */
    fun placement(box: Box, side: Int, fill: Double): DoubleArray {
        val s = min(side * fill / box.w, side * fill / box.h)
        val w = box.w * s; val h = box.h * s
        return doubleArrayOf((side - w) / 2, (side - h) / 2, w, h)
    }

    /**
     * The square crop for a profile picture from the face box: the head (crown to chin) about 55% of the height, a
     * little room above the hair, centred on the face, kept inside the photo. (left, top, side)
     */
    fun profileCrop(faceL: Int, faceT: Int, faceW: Int, faceH: Int, w: Int, h: Int): IntArray {
        val crown = faceT - faceH * 0.25; val chin = faceT + faceH * 1.05
        val head = max(1.0, chin - crown)
        var side = min(head / 0.55, min(w, h).toDouble())
        side = max(side, min(w, h) * 0.3)
        val cx = faceL + faceW / 2.0
        var left = cx - side / 2; var top = crown - side * 0.2
        left = left.coerceIn(0.0, w - side); top = top.coerceIn(0.0, h - side)
        return intArrayOf(left.toInt(), top.toInt(), side.toInt())
    }

    private fun lum(c: Int) = 0.299 * ((c shr 16) and 0xFF) + 0.587 * ((c shr 8) and 0xFF) + 0.114 * (c and 0xFF)

    /** Mean and spread of the light, 0…255. */
    fun stats(px: IntArray): Pair<Double, Double> {
        if (px.isEmpty()) return 0.0 to 0.0
        var s = 0.0; var s2 = 0.0
        val step = max(1, px.size / 20000)
        var n = 0; var i = 0
        while (i < px.size) { val l = lum(px[i]); s += l; s2 += l * l; n++; i += step }
        val m = s / n
        return m to sqrt(max(0.0, s2 / n - m * m))
    }

    /** Plain words for what a fix did, measured on both: brighter, more contrast, enlarged. */
    fun changes(before: IntArray, beforeW: Int, after: IntArray, afterW: Int): List<String> {
        val (m0, s0) = stats(before); val (m1, s1) = stats(after)
        val out = mutableListOf<String>()
        val bright = (m1 - m0) / max(1.0, m0) * 100
        if (abs(bright) >= 4) out += String.format(java.util.Locale.US, if (bright > 0) "%d%% brighter" else "%d%% darker", Math.round(abs(bright)))
        val contrast = (s1 - s0) / max(1.0, s0) * 100
        if (abs(contrast) >= 5) out += if (contrast > 0) String.format(java.util.Locale.US, "%d%% more contrast", Math.round(contrast)) else "softer contrast"
        if (afterW >= beforeW * 3 / 2) out += "enlarged $beforeW → $afterW px wide"
        return out
    }

    private fun clamp(v: Double) = v.coerceIn(0.0, 255.0)

    /**
     * One-tap clean-up for a dull or dark shot: stretch the levels (1%…99.5%), open the shadows, lift a dim photo toward a
     * healthy middle (never darker than it came in), add clarity and a touch of colour, then the chosen look and a light
     * sharpen. In place on [px] ([w]×[h]).
     */
    fun enhance(px: IntArray, w: Int, h: Int, look: Look = Look.NATURAL) {
        if (px.isEmpty()) return
        // Levels from the light histogram.
        val hist = IntArray(256)
        for (c in px) hist[lum(c).toInt().coerceIn(0, 255)]++
        fun pct(p: Double): Int { var acc = 0; val goal = px.size * p; for (i in 0..255) { acc += hist[i]; if (acc >= goal) return i }; return 255 }
        val lo = pct(0.01).toDouble(); val hi = max(lo + 40, pct(0.995).toDouble())
        val before = stats(px).first / 255
        val levelled = DoubleArray(256) { ((it - lo) / (hi - lo) * 255).coerceIn(0.0, 255.0) }
        // Shadows: lift the bottom third gently.
        val shadow = DoubleArray(256) { val x = levelled[it] / 255; val lift = 0.45 * (1 - x) * (1 - x) * x * 1.6; (x + lift).coerceIn(0.0, 1.0) * 255 }
        var mean = 0.0
        var i = 0; val step = max(1, px.size / 20000); var n = 0
        while (i < px.size) { mean += shadow[lum(px[i]).toInt().coerceIn(0, 255)] / 255; n++; i += step }
        mean /= max(1, n)
        val target = if (before < 0.42) max(before, min(0.46, before * 1.25)) else before
        val gamma = if (mean > 0.02 && mean < target - 0.01) (kotlin.math.ln(target) / kotlin.math.ln(mean)).coerceIn(0.55, 1.0) else 1.0
        val curve = DoubleArray(256) { (shadow[it] / 255).pow(gamma) * 255 }
        val vib = when (look) { Look.NATURAL -> 0.18; Look.VIVID -> 0.55; Look.WARM -> 0.25; Look.MONO -> 0.0 }
        for (k in px.indices) {
            val c = px[k]; val a = c ushr 24
            var r = ((c shr 16) and 0xFF).toDouble(); var g = ((c shr 8) and 0xFF).toDouble(); var b = (c and 0xFF).toDouble()
            val l0 = 0.299 * r + 0.587 * g + 0.114 * b
            val l1 = curve[l0.toInt().coerceIn(0, 255)]
            val k1 = if (l0 > 1) l1 / l0 else 1.0
            r = clamp(r * k1); g = clamp(g * k1); b = clamp(b * k1)
            // Vibrance: more colour where there's little, less push where there's plenty.
            val l = 0.299 * r + 0.587 * g + 0.114 * b
            val sat = (max(r, max(g, b)) - min(r, min(g, b))) / 255
            val boost = 1 + vib * (1 - sat)
            r = clamp(l + (r - l) * boost); g = clamp(l + (g - l) * boost); b = clamp(l + (b - l) * boost)
            when (look) {
                Look.VIVID -> { r = clamp((r - 128) * 1.08 + 128); g = clamp((g - 128) * 1.08 + 128); b = clamp((b - 128) * 1.08 + 128) }
                Look.WARM -> { r = clamp(r * 1.06 + 4); b = clamp(b * 0.92) }
                Look.MONO -> { val m = clamp((l - 128) * 1.12 + 128); r = m; g = m; b = m }
                Look.NATURAL -> {}
            }
            px[k] = (a shl 24) or (r.toInt() shl 16) or (g.toInt() shl 8) or b.toInt()
        }
        sharpen(px, w, h, 0.5)
    }

    /** A light 3×3 unsharp mask. */
    fun sharpen(px: IntArray, w: Int, h: Int, amount: Double) {
        if (w < 3 || h < 3) return
        val src = px.copyOf()
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            var sr = 0; var sg = 0; var sb = 0
            for (dy in -1..1) for (dx in -1..1) { val c = src[i + dy * w + dx]; sr += (c shr 16) and 0xFF; sg += (c shr 8) and 0xFF; sb += c and 0xFF }
            val c = src[i]
            val r = clamp(((c shr 16) and 0xFF) + amount * (((c shr 16) and 0xFF) - sr / 9.0))
            val g = clamp(((c shr 8) and 0xFF) + amount * (((c shr 8) and 0xFF) - sg / 9.0))
            val b = clamp((c and 0xFF) + amount * ((c and 0xFF) - sb / 9.0))
            px[i] = (c and -0x1000000) or (r.toInt() shl 16) or (g.toInt() shl 8) or b.toInt()
        }
    }
}
