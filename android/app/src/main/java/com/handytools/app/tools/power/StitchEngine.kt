package com.handytools.app.tools.power

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Stitches scrolling screenshots into one tall image — the twin of iOS `Stitcher`. Consecutive shots share an
 * overlapping band (the part that didn't move between captures); this (1) works out the real top-to-bottom order
 * even if the shots were picked out of order, (2) detects the fixed chrome (status bar / header at the top, nav
 * bar / keyboard at the bottom) so it appears once, and (3) finds and removes the per-pair overlap. If it can't
 * find a confident overlap for a pair it simply stacks them — it never fails.
 *
 * The order, chrome and overlap maths work on one luminance signature per row (a pure IntArray), so a JVM test
 * holds them to real output on made-up signatures. Only the pixel work (reading signatures, composing) needs a Bitmap.
 */
object StitchEngine {

    /** 16 evenly-spaced columns, each row summed to a single luminance signature. */
    fun rowSignatures(bmp: Bitmap): IntArray {
        val w = bmp.width; val h = bmp.height
        val cols = IntArray(16) { ((it + 1) * w) / 17 }
        val sig = IntArray(h)
        val px = IntArray(w)
        for (y in 0 until h) {
            bmp.getPixels(px, 0, w, 0, y, w, 1)
            var s = 0
            for (c in cols) { val p = px[c]; s += ((p shr 16) and 0xFF) + ((p shr 8) and 0xFF) + (p and 0xFF) }
            sig[y] = s
        }
        return sig
    }

    private fun avgMag(sig: IntArray): Double {
        if (sig.isEmpty()) return 1.0
        var s = 0L; for (v in sig) s += v
        return max(1.0, s.toDouble() / sig.size)
    }

    private fun rowDiff(a: IntArray, ia: Int, b: IntArray, ib: Int): Int = abs(a[ia] - b[ib])

    /** Rows from the top that are (nearly) identical in both — the status bar / header. */
    fun commonTop(a: IntArray, b: IntArray): Int {
        val thr = (avgMag(a) + avgMag(b)) * 0.5 * 0.01
        var n = 0; val lim = min(a.size, b.size)
        while (n < lim && rowDiff(a, n, b, n) <= thr) n++
        return n
    }

    /** Rows from the bottom that are (nearly) identical — the nav bar / keyboard. */
    fun commonBottom(a: IntArray, b: IntArray): Int {
        val thr = (avgMag(a) + avgMag(b)) * 0.5 * 0.01
        var n = 0; val lim = min(a.size, b.size)
        while (n < lim && rowDiff(a, a.size - 1 - n, b, b.size - 1 - n) <= thr) n++
        return n
    }

    /** Best vertical overlap of A's bottom content against B's top content: the overlap length in rows and the
     *  average per-row error of that fit (err == Double.MAX_VALUE when nothing is convincing). */
    fun overlapFit(a: IntArray, b: IntArray, header: Int, footer: Int): Pair<Int, Double> {
        val aEnd = a.size - footer
        val bStart = header
        val maxL = min(aEnd - header, b.size - footer - bStart) - 2
        if (maxL < 12) return 0 to Double.MAX_VALUE
        // An overlap has to show something: a strip of empty background fits any other, and that is how an unrelated pair looked joined.
        val shows = (avgMag(a) + avgMag(b)) * 0.5 * 0.04
        var enough = Int.MAX_VALUE; var seen = 0
        for (r in 0 until maxL) if (abs(b[bStart + r] - b[bStart]) >= shows && ++seen == 6) { enough = r + 1; break }
        val minL = max(12, enough); if (minL > maxL) return 0 to Double.MAX_VALUE
        var bestL = 0; var bestErr = Double.MAX_VALUE
        var L = maxL
        while (L >= minL) {
            var err = 0L; val step = max(1, L / 48); var count = 0; var r = 0
            while (r < L) {
                err += rowDiff(a, aEnd - L + r, b, bStart + r); count++
                if (count > 6 && err / count > bestErr) break
                r += step
            }
            val avg = err.toDouble() / max(1, count)
            if (avg < bestErr) { bestErr = avg; bestL = L }
            L--
        }
        return bestL to bestErr
    }

    /** Overlap length (rows) between A's bottom content and B's top content; 0 if none convincing. */
    fun bestOverlap(a: IntArray, b: IntArray, header: Int, footer: Int): Int {
        val (len, err) = overlapFit(a, b, header, footer)
        val thr = (avgMag(a) + avgMag(b)) * 0.5 * 0.03
        return if (err < thr) len else 0
    }

    /** Infer the top-to-bottom order of shots supplied in ANY order: score every ordered pair "i sits directly
     *  above j" by how well i's bottom flows into j's top, then greedily chain from the image nothing sits above. */
    fun inferOrder(sigs: List<IntArray>): IntArray {
        val n = sigs.size
        if (n <= 1) return IntArray(n) { it }
        val err = Array(n) { DoubleArray(n) { Double.MAX_VALUE } }
        for (i in 0 until n) for (j in 0 until n) if (i != j) {
            val h = min(commonTop(sigs[i], sigs[j]), sigs[i].size / 4)
            val f = min(commonBottom(sigs[i], sigs[j]), sigs[i].size / 4)
            err[i][j] = overlapFit(sigs[i], sigs[j], h, f).second
        }
        // Start at the image least likely to have anything above it (worst best-incoming score).
        var start = 0; var worstIncoming = -1.0
        for (j in 0 until n) {
            var bestIn = Double.MAX_VALUE
            for (i in 0 until n) if (i != j) bestIn = min(bestIn, err[i][j])
            if (bestIn > worstIncoming) { worstIncoming = bestIn; start = j }
        }
        val used = BooleanArray(n)
        val order = ArrayList<Int>(); order.add(start); used[start] = true
        var cur = start
        // Accept a link only when it's genuinely convincing, relative to the rows' own magnitude.
        val threshold = sigs.map { avgMag(it) }.average() * 0.03
        while (true) {
            var next = -1; var bestE = threshold
            for (j in 0 until n) if (!used[j] && err[cur][j] < bestE) { bestE = err[cur][j]; next = j }
            if (next == -1) break
            order.add(next); used[next] = true; cur = next
        }
        for (j in 0 until n) if (!used[j]) order.add(j)
        return order.toIntArray()
    }

    /** Whether [b] carries on from [a]: they share a stretch of the same content. */
    fun follows(a: IntArray, b: IntArray): Boolean = bestOverlap(a, b, min(commonTop(a, b), a.size / 4), min(commonBottom(a, b), a.size / 4)) > 0

    /**
     * The order to join in: the person's own whenever every shot carries on from the one before it, or when no better one is
     * found. Only an order in which every pair fits may replace it (shots picked in the wrong order).
     */
    fun order(sigs: List<IntArray>): IntArray {
        fun fits(o: IntArray) = (1 until o.size).all { follows(sigs[o[it - 1]], sigs[o[it]]) }
        val theirs = IntArray(sigs.size) { it }
        if (fits(theirs)) return theirs
        val found = inferOrder(sigs)
        return if (fits(found)) found else theirs
    }

    /** [image], where it was joined ([seams], pixels from the top), and the joins with nothing in common ([gaps], 0 = the first): a part is missing there. */
    class Joined(val image: Bitmap, val seams: List<Int>, val gaps: List<Int>)

    fun join(bitmaps: List<Bitmap>): Joined? {
        val loose = ArrayList<Int>()
        return stitchWithSeams(bitmaps) { loose.add(it) }?.let { (b, s) -> Joined(b, s, loose) }
    }

    /** Stitch [bitmaps] into one tall image; also returns where each join sits (pixels from the top). Null on failure. */
    fun stitchWithSeams(bitmaps: List<Bitmap>, onGap: (Int) -> Unit = {}): Pair<Bitmap, List<Int>>? {
        if (bitmaps.isEmpty()) return null
        if (bitmaps.size == 1) return bitmaps[0] to emptyList()
        return try {
            val width = bitmaps.minOf { it.width }
            var norm = bitmaps.map { if (it.width == width) it else Bitmap.createScaledBitmap(it, width, it.height * width / it.width, true) }
            var sigs = norm.map { rowSignatures(it) }
            val order = order(sigs)
            norm = order.map { norm[it] }
            sigs = order.map { sigs[it] }

            var header = 0; var footer = 0
            if (sigs.size >= 2) {
                header = min(commonTop(sigs[0], sigs[1]), sigs[0].size / 4)
                footer = min(commonBottom(sigs[0], sigs[1]), sigs[0].size / 4)
            }
            // Per-piece visible band: skip the shared header (and the removed overlap) except on the first shot;
            // skip the shared footer except on the last.
            val tops = IntArray(norm.size)
            for (i in 1 until norm.size) { val same = bestOverlap(sigs[i - 1], sigs[i], header, footer); if (same == 0) onGap(i - 1); tops[i] = header + same }
            data class Piece(val bmp: Bitmap, val top: Int, val height: Int)
            val pieces = ArrayList<Piece>()
            for (i in norm.indices) {
                val top = if (i == 0) 0 else tops[i]
                val bottom = if (i == norm.size - 1) norm[i].height else norm[i].height - footer
                val h = bottom - top
                if (h > 0) pieces.add(Piece(norm[i], top, h))
            }
            if (pieces.isEmpty()) return null
            val totalH = pieces.sumOf { it.height }
            val out = Bitmap.createBitmap(width, totalH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            var y = 0
            val seams = ArrayList<Int>()
            for ((idx, p) in pieces.withIndex()) {
                canvas.drawBitmap(p.bmp, Rect(0, p.top, width, p.top + p.height), Rect(0, y, width, y + p.height), null)
                y += p.height
                if (idx < pieces.size - 1) seams.add(y)
            }
            out to seams
        } catch (_: Throwable) { null }
    }

    /** Stitch [bitmaps] top-to-bottom, removing detected overlaps. Null on failure. */
    fun stitch(bitmaps: List<Bitmap>): Bitmap? = stitchWithSeams(bitmaps)?.first
}
