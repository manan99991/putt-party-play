package com.handytools.app.tools.shots

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The sums behind Cleaner's "Similar shots" and "Blurry" (the iPhone's ShotLook, 24 Dec): how sharp a photo is, and whether two photos
 * taken within a minute show the same thing. Plain numbers in, so it's tested on any machine. The limits are the iPhone's, measured on
 * 48 real pictures: none of the sharp ones came out blurry, 47 of 48 were found once blurred; a moved camera or a small zoom stays "similar".
 */
object ShotLook {
    const val SIDE = 48; const val LONG = 512; const val BLURRY_UNDER = 0.35; const val SIMILAR_OVER = 0.88; const val MINUTE = 60.0

    /** 0 (no edge anywhere) to 4. The sharpest of 8 x 8 tiles counts, so a portrait with a soft background is sharp. Null: nothing in it
     *  to judge by (a wall, a dark room), which is never called blurry. [g]: grey values 0..255, row by row. */
    fun sharpness(g: IntArray, w: Int, h: Int): Double? {
        if (w < 24 || h < 24 || g.size != w * h) return null
        val t = 8; val iw = w - 2; val ih = h - 2; var best: Double? = null
        for (ty in 0 until t) for (tx in 0 until t) {
            val x0 = tx * iw / t; val x1 = (tx + 1) * iw / t; val y0 = ty * ih / t; val y1 = (ty + 1) * ih / t
            var lo = 255; var hi = 0; val bins = IntArray(1021); var n = 0
            for (y in y0 until y1 + 2) for (x in x0 until x1 + 2) { val v = g[y * w + x]; lo = min(lo, v); hi = max(hi, v) }
            if (hi - lo < 24) continue
            for (y in y0 + 1 until y1 + 1) for (x in x0 + 1 until x1 + 1) {
                val i = y * w + x; bins[abs(4 * g[i] - g[i - 1] - g[i + 1] - g[i - w] - g[i + w])]++; n++
            }
            var left = max(1, n / 100); var k = 1020
            while (k > 0) { left -= bins[k]; if (left <= 0) break; k-- }
            best = max(best ?: 0.0, k.toDouble() / (hi - lo))
        }
        return best
    }
    fun isBlurry(sharpness: Double?) = sharpness != null && sharpness < BLURRY_UNDER

    /** The 48 x 48 picture compared, each square the average of the pixels under it. */
    fun small(g: IntArray, w: Int, h: Int): IntArray {
        if (w <= 0 || h <= 0 || g.size != w * h) return IntArray(0)
        return IntArray(SIDE * SIDE) { i ->
            val y0 = (i / SIDE) * h / SIDE; val y1 = max(y0 + 1, (i / SIDE + 1) * h / SIDE); val x0 = (i % SIDE) * w / SIDE; val x1 = max(x0 + 1, (i % SIDE + 1) * w / SIDE)
            var s = 0; for (y in y0 until y1) for (x in x0 until x1) s += g[y * w + x]; s / ((y1 - y0) * (x1 - x0))
        }
    }
    /** A page found in a photo counts as paper when it's a real part of the picture but not the whole frame, and has words on it. */
    fun isPage(area: Double, lines: Int) = area > 0.15 && area < 0.95 && lines >= 2
    /** How much of a picture its lines of text cover (each line's share, 0..1), counted at most once over. */
    fun textShare(boxes: List<Double>) = min(1.0, boxes.sum())

    /** How alike two small grey pictures (48 x 48) are, up to 1, at the best small move and zoom of the camera. */
    fun alike(a: IntArray, b: IntArray): Double {
        if (a.size != SIDE * SIDE || b.size != a.size) return 0.0
        val fa = FloatArray(a.size) { a[it].toFloat() }; val fb = FloatArray(b.size) { b[it].toFloat() }
        // Full size, 5% and 10% closer either way.
        val all = listOf(match(fa, fb)) + listOf(0.95f, 0.9f).flatMap { z -> listOf(match(closer(fa, z), fb), match(fa, closer(fb, z))) }
        return all.max().toDouble()
    }
    /** The middle part ([z] of the width), back at full size. */
    private fun closer(a: FloatArray, z: Float): FloatArray {
        val n = SIDE; val k = n * z; val o = (n - k) / 2
        return FloatArray(n * n) { i ->
            val y = o + (i / n + 0.5f) * k / n - 0.5f; val x = o + (i % n + 0.5f) * k / n - 0.5f
            val y0 = min(n - 2, max(0, y.toInt())); val x0 = min(n - 2, max(0, x.toInt())); val fy = y - y0; val fx = x - x0
            (a[y0 * n + x0] * (1 - fx) + a[y0 * n + x0 + 1] * fx) * (1 - fy) + (a[(y0 + 1) * n + x0] * (1 - fx) + a[(y0 + 1) * n + x0 + 1] * fx) * fy
        }
    }
    private fun match(a: FloatArray, b: FloatArray): Float {
        val n = SIDE; var best = -1f
        for (dy in -6..6) for (dx in -6..6) {
            var sa = 0f; var sb = 0f; var aa = 0f; var bb = 0f; var ab = 0f; var c = 0f
            for (y in max(0, dy) until n + min(0, dy)) for (x in max(0, dx) until n + min(0, dx)) {
                val p = a[y * n + x]; val q = b[(y - dy) * n + x - dx]
                sa += p; sb += q; aa += p * p; bb += q * q; ab += p * q; c += 1f
            }
            val va = aa - sa * sa / c; val vb = bb - sb * sb / c
            if (va > c && vb > c) best = max(best, (ab - sa * sb / c) / sqrt(va * vb))
        }
        return best
    }

    data class Shot(val id: String, val time: Double, val small: IntArray, val wide: Double, val sharp: Double?, val favourite: Boolean = false, val faces: Double = 0.0) {
        override fun equals(other: Any?) = other is Shot && other.id == id && other.time == time && other.faces == faces
        override fun hashCode() = id.hashCode()
    }
    /** Photos of the same thing, one after another: each within a minute of the one before, the same shape, and alike to the FIRST of
     *  the set, so a slow turn of the camera never becomes one long set. Newest set first; [copies]: exact copies (under Duplicates) stay out. */
    fun sets(shots: List<Shot>, copies: Set<String> = emptySet()): List<List<Shot>> {
        val out = ArrayList<List<Shot>>(); var now = ArrayList<Shot>()
        fun close() { val left = now.filter { it.id !in copies }; if (left.size > 1) out += left; now = ArrayList() }
        for (s in shots.sortedBy { it.time }) {
            val first = now.firstOrNull(); val last = now.lastOrNull()
            if (first != null && last != null && s.time - last.time <= MINUTE && abs(s.wide - first.wide) < 0.02 && alike(first.small, s.small) >= SIMILAR_OVER) { now += s; continue }
            close(); now = arrayListOf(s)
        }
        close(); return out.reversed()
    }
    /** The one Tenzy would keep, and why. Only a mark: nothing is ticked. */
    fun best(set: List<Shot>): Pair<String, String> {
        set.firstOrNull { it.favourite }?.let { return it.id to "your favourite" }
        val sharpest = set.mapNotNull { it.sharp }.maxOrNull() ?: 1.0
        fun score(s: Shot) = (s.sharp ?: 0.0) / max(0.01, sharpest) + 1.5 * s.faces
        val b = set.maxBy { score(it) }
        return b.id to if (b.faces > 0) "the best faces" else "the sharpest"
    }
}
