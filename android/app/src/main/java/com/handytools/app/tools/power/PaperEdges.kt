package com.handytools.app.tools.power

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The sheet of paper in a photo from the library, cut out and laid flat, as the camera scanner and the iPhone do. Only when it's sure: one
 * bright sheet with four corners on something darker. Otherwise the photo stays as it is. [find] is pure and unit-tested.
 */
object PaperEdges {
    data class P(val x: Float, val y: Float)

    /** The corners (top left, top right, bottom right, bottom left; 0…1) of the paper in a small [w] × [h] picture of brightness, or null. */
    fun find(light: IntArray, w: Int, h: Int): List<P>? {
        if (w < 40 || h < 40) return null
        // A little blur, so print and grain don't break the sheet up.
        val soft = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) { var s = 0; var n = 0; for (dy in -1..1) for (dx in -1..1) { val a = x + dx; val b = y + dy; if (a in 0 until w && b in 0 until h) { s += light[b * w + a]; n++ } }; soft[y * w + x] = s / n }
        val cut = otsu(soft); var hi = 0L; var hn = 0; var lo = 0L; var ln = 0
        for (v in soft) if (v > cut) { hi += v; hn++ } else { lo += v; ln++ }
        if (hn == 0 || ln == 0 || hi / hn - lo / ln < 45) return null       // no clear difference between paper and table
        // The largest bright piece.
        val mark = IntArray(w * h); var id = 0; var best = 0; var bestN = 0; var next = 0; val q = IntArray(w * h)
        for (i in soft.indices) if (soft[i] > cut && mark[i] == 0) {
            id++; var a = 0; var b = 0; q[b++] = i; mark[i] = id
            while (a < b) { val p = q[a++]; val x = p % w; val y = p / w
                if (x > 0 && soft[p - 1] > cut && mark[p - 1] == 0) { mark[p - 1] = id; q[b++] = p - 1 }; if (x < w - 1 && soft[p + 1] > cut && mark[p + 1] == 0) { mark[p + 1] = id; q[b++] = p + 1 }
                if (y > 0 && soft[p - w] > cut && mark[p - w] == 0) { mark[p - w] = id; q[b++] = p - w }; if (y < h - 1 && soft[p + w] > cut && mark[p + w] == 0) { mark[p + w] = id; q[b++] = p + w } }
            if (b > bestN) { next = bestN; bestN = b; best = id } else if (b > next) next = b
        }
        if (next > bestN * 0.35f) return null                                 // two sheets side by side: both stay
        // Print leaves holes: a row counts from the first bright dot to the last.
        var area = 0; var tl = 0; var tr = 0; var br = 0; var bl = 0; var first = true
        fun x(i: Int) = i % w
        fun y(i: Int) = i / w
        for (yy in 0 until h) { var a = -1; var b = -1; for (xx in 0 until w) if (mark[yy * w + xx] == best) { if (a < 0) a = xx; b = xx }
            if (a < 0) continue; area += b - a + 1
            for (i in intArrayOf(yy * w + a, yy * w + b)) { if (first) { tl = i; tr = i; br = i; bl = i; first = false }
                if (x(i) + y(i) < x(tl) + y(tl)) tl = i; if (x(i) - y(i) > x(tr) - y(tr)) tr = i; if (x(i) + y(i) > x(br) + y(br)) br = i; if (x(i) - y(i) < x(bl) - y(bl)) bl = i } }
        val share = area.toFloat() / (w * h); if (share < 0.15f || share > 0.93f) return null
        val c = listOf(tl, tr, br, bl).map { P(x(it).toFloat(), y(it).toFloat()) }
        if (c.count { it.x < w * 0.015f || it.y < h * 0.015f || it.x > w * 0.985f - 1 || it.y > h * 0.985f - 1 } >= 2) return null   // runs out of the picture
        var twice = 0f; for (i in 0..3) { val a = c[i]; val b = c[(i + 1) % 4]; twice += a.x * b.y - b.x * a.y }
        val four = abs(twice) / 2
        if (four <= 0 || area / four !in 0.9f..1.12f) return null             // not four straight sides: a face, a plate, a page folded over
        // Opposite sides about as long as each other, and every corner near square.
        fun d(a: P, b: P) = hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()).toFloat()
        val top = d(c[0], c[1]); val bottom = d(c[3], c[2]); val left = d(c[0], c[3]); val right = d(c[1], c[2])
        if (min(top, bottom) / max(top, bottom) < 0.55f || min(left, right) / max(left, right) < 0.55f || min(top, left) < 20) return null
        for (i in 0..3) { val a = c[(i + 3) % 4]; val b = c[i]; val e = c[(i + 1) % 4]; val cos = ((a.x - b.x) * (e.x - b.x) + (a.y - b.y) * (e.y - b.y)) / (d(a, b) * d(e, b)); if (abs(cos) > 0.45f) return null }
        return c.map { P((it.x + 0.5f) / w, (it.y + 0.5f) / h) }
    }

    private fun otsu(v: IntArray): Int {
        val hist = IntArray(256); for (x in v) hist[x.coerceIn(0, 255)]++
        var sum = 0.0; for (i in 0..255) sum += i.toDouble() * hist[i]
        var wb = 0.0; var sb = 0.0; var best = 0.0; var at = 127
        for (i in 0..255) { wb += hist[i]; if (wb == 0.0) continue; val wf = v.size - wb; if (wf == 0.0) break; sb += i.toDouble() * hist[i]; val m = sb / wb - (sum - sb) / wf; val between = wb * wf * m * m; if (between > best) { best = between; at = i } }
        return at
    }

    /** The paper's corners in [photo], or null when none is found for sure. */
    fun corners(photo: Bitmap): List<P>? = runCatching {
        val k = 220f / max(photo.width, photo.height); val w = max(1, (photo.width * k).toInt()); val h = max(1, (photo.height * k).toInt())
        val small = Bitmap.createScaledBitmap(photo, w, h, true); val px = IntArray(w * h); small.getPixels(px, 0, w, 0, 0, w, h); if (small !== photo) small.recycle()
        find(IntArray(px.size) { i -> val p = px[i]; min(p shr 16 and 255, min(p shr 8 and 255, p and 255)) }, w, h)
    }.getOrNull()

    /** Four corners that can be a page: in order round it, not crossed, not a sliver. */
    fun fits(c: List<P>): Boolean {
        if (c.size != 4) return false
        val turns = (0..3).map { i -> val a = c[i]; val b = c[(i + 1) % 4]; val d = c[(i + 2) % 4]; (b.x - a.x) * (d.y - b.y) - (b.y - a.y) * (d.x - b.x) }
        val twice = (0..3).sumOf { i -> val a = c[i]; val b = c[(i + 1) % 4]; (a.x * b.y - b.x * a.y).toDouble() }
        return turns.all { it > 0 } && twice / 2 > 0.02
    }

    /** [photo] cut to its paper and laid flat, or null when no paper is found for sure. */
    fun flat(photo: Bitmap): Bitmap? = corners(photo)?.let { cut(photo, it) }

    /** [photo] cut along the corners [c] and laid flat. */
    fun cut(photo: Bitmap, c: List<P>): Bitmap? = runCatching {
        val s = c.map { P(it.x * photo.width, it.y * photo.height) }
        fun d(a: P, b: P) = hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()).toFloat()
        val ow = max(d(s[0], s[1]), d(s[3], s[2])).toInt().coerceAtLeast(1); val oh = max(d(s[0], s[3]), d(s[1], s[2])).toInt().coerceAtLeast(1)
        // A hair inside the edge, so no strip of table is left.
        val e = 0.006f * min(ow, oh)
        val m = Matrix().apply { setPolyToPoly(floatArrayOf(s[0].x, s[0].y, s[1].x, s[1].y, s[2].x, s[2].y, s[3].x, s[3].y), 0, floatArrayOf(-e, -e, ow + e, -e, ow + e, oh + e, -e, oh + e), 0, 4) }
        Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888).also { Canvas(it).drawBitmap(photo, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)) }
    }.getOrNull()
}
