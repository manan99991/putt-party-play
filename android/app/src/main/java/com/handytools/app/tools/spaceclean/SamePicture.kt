package com.handytools.app.tools.spaceclean

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * When two pictures are the same picture (the iPhone's PhotoCleaner rule, same numbers): a difference hash finds the ones worth comparing,
 * then the shape must be the same and every small patch as good as equal. A photo saved again matches; another number on a calculator,
 * a changed clock or a line of text in one corner doesn't.
 */
object SamePicture {
    data class Hash(val across: Long, val down: Long)
    private const val WIDE = 128

    private fun lum(p: Int) = ((p shr 16 and 255) * 299 + (p shr 8 and 255) * 587 + (p and 255) * 114) / 1000
    private fun read(b: Bitmap, w: Int, h: Int): IntArray {
        // Halved again and again, so every dot counts; one jump down keeps single dots, and a copy saved again differs in those.
        var x = b; while (x.width / 2 >= w && x.height / 2 >= h) { val n = Bitmap.createScaledBitmap(x, x.width / 2, x.height / 2, true); if (x !== b) x.recycle(); x = n }
        val s = Bitmap.createScaledBitmap(x, w, h, true); val px = IntArray(w * h); s.getPixels(px, 0, w, 0, 0, w, h); if (s !== x) s.recycle(); if (x !== b) x.recycle()
        return IntArray(px.size) { lum(px[it]) }
    }
    fun hash(b: Bitmap?): Hash? {
        if (b == null) return null
        return runCatching { val a = read(b, 9, 8); val d = read(b, 8, 9); hashOf(a, d) }.getOrNull().also { b.recycle() }
    }
    /** [across] is 9 by 8, [down] 8 by 9. Pure. */
    fun hashOf(across: IntArray, down: IntArray): Hash {
        var h = 0L; var v = 0L
        for (y in 0 until 8) for (x in 0 until 8) { val bit = 1L shl (y * 8 + x); if (across[y * 9 + x] > across[y * 9 + x + 1]) h = h or bit; if (down[y * 8 + x] > down[(y + 1) * 8 + x]) v = v or bit }
        return Hash(h, v)
    }
    fun grey(b: Bitmap): IntArray = read(b, WIDE, (WIDE * b.height.toDouble() / b.width.coerceAtLeast(1)).roundToInt().coerceIn(16, 400))

    fun apart(a: Hash, b: Hash): Int = java.lang.Long.bitCount(a.across xor b.across) + java.lang.Long.bitCount(a.down xor b.down)
    fun sameShape(a: Pair<Int, Int>, b: Pair<Int, Int>): Boolean {
        if (a.first <= 0 || a.second <= 0 || b.first <= 0 || b.second <= 0) return true          // not known: the picture itself decides
        val x = a.first.toDouble() / a.second; val y = b.first.toDouble() / b.second; return abs(x - y) < 0.01 || abs(1 / x - y) < 0.01     // turned by its tag
    }
    fun sameContent(a: IntArray, b: IntArray, w: Int = WIDE, patch: Int = 8, patchLimit: Int = 10, meanLimit: Double = 3.5): Boolean {
        val h = a.size / w; if (h <= 0 || a.size != b.size) return false
        if (a.indices.sumOf { abs(a[it] - b[it]).toLong() } > meanLimit * a.size) return false
        for (y in 0 until h step patch) for (x in 0 until w step patch) {
            var sum = 0; var n = 0
            for (yy in y until minOf(y + patch, h)) for (xx in x until minOf(x + patch, w)) { sum += abs(a[yy * w + xx] - b[yy * w + xx]); n++ }
            if (sum > patchLimit * n) return false
        }
        return true
    }
    /** Pairs at most [within] of 128 bits apart: they must agree wholly in one of [within] + 1 slices, so only those are compared. */
    fun nearPairs(h: List<Hash>, within: Int = 10): List<Pair<Int, Int>> {
        val slices = within + 1; val seen = HashSet<Long>(); val out = ArrayList<Pair<Int, Int>>()
        fun bit(x: Hash, i: Int) = if (i < 64) x.across ushr i and 1L else x.down ushr (i - 64) and 1L
        for (s in 0 until slices) {
            val from = s * 128 / slices; val to = (s + 1) * 128 / slices; val at = HashMap<Long, ArrayList<Int>>()
            h.forEachIndexed { i, x -> var k = 0L; for (b in from until to) k = k shl 1 or bit(x, b); at.getOrPut(k) { ArrayList() } += i }
            for (m in at.values) for (x in m.indices) for (y in x + 1 until m.size) if (seen.add(m[x].toLong() * h.size + m[y]) && apart(h[m[x]], h[m[y]]) <= within) out += m[x] to m[y]
        }
        return out.sortedWith(compareBy({ it.first }, { it.second }))
    }
    /** Each set is one picture and those that match IT, not a chain of ones that each match the next. */
    fun groups(count: Int, matches: List<Pair<Int, Int>>): List<List<Int>> {
        val twins = matches.groupBy({ minOf(it.first, it.second) }, { maxOf(it.first, it.second) }); val used = HashSet<Int>(); val out = ArrayList<List<Int>>()
        for (i in 0 until count) { if (i in used) continue; val g = listOf(i) + twins[i].orEmpty().filter { it !in used }.sorted(); if (g.size > 1) { used += g; out += g } }
        return out
    }
}
