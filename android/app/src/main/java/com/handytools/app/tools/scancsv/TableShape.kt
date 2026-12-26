package com.handytools.app.tools.scancsv

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Does a picture hold a TABLE, and which way does it lean? (25 Dec: "Copy a table" on the iPhone suggested photos with no table, and
 * tables photographed at an angle came out with rows mixed up.) The same rule as the iPhone's TableShape.swift: rows whose pieces of
 * writing start or end at the same places (columns), and long ruled lines. Pure, so it's unit-tested.
 */
object TableShape {
    /** A piece of writing in 0…1 picture coordinates, y downwards. */
    data class Box(val x: Double, val y: Double, val w: Double, val h: Double) {
        val midX get() = x + w / 2; val midY get() = y + h / 2; val maxX get() = x + w
    }

    /** The page's slope (dy/dx) in a photo taken at an angle: the commonest slope between two pieces of writing side by side. */
    fun lean(boxes: List<Box>): Double {
        val bins = sortedMapOf<Int, MutableList<Double>>()
        for (a in boxes) for (b in boxes) {
            val dx = b.midX - a.midX; val dy = b.midY - a.midY
            if (dx > 0.08 && abs(dy) < 0.13 * dx) { val s = dy / dx; bins.getOrPut((s / 0.01).roundToInt()) { mutableListOf() } += s }
        }
        if (bins.isEmpty()) return 0.0
        fun near(k: Int) = (bins[k - 1].orEmpty()) + (bins[k].orEmpty()) + (bins[k + 1].orEmpty())
        var best = bins.firstKey(); for (k in bins.keys) if (near(k).size > near(best).size) best = k
        val v = near(best).sorted(); return v[v.size / 2]
    }

    /** The pieces turned back by `slope` about the middle; each keeps its size. */
    fun level(boxes: List<Box>, slope: Double): List<Box> {
        if (slope == 0.0) return boxes
        val a = atan(slope); val co = cos(a); val si = sin(a)
        return boxes.map { r ->
            val cx = r.midX - 0.5; val cy = r.midY - 0.5
            Box(cx * co + cy * si + 0.5 - r.w / 2, -cx * si + cy * co + 0.5 - r.h / 2, r.w, r.h)
        }
    }

    /** 0…1 from where the writing stands. */
    fun layoutScore(boxes: List<Box>): Double {
        var b = boxes.filter { it.w > 0.003 && it.h > 0.003 && it.h < 0.2 }
        if (b.size < 6) return 0.0
        b = level(b, lean(b))
        val hMed = b.map { it.h }.sorted()[b.size / 2]
        val rows = mutableListOf<MutableList<Box>>()
        for (r in b.sortedBy { it.midY }) {
            val last = rows.lastOrNull()?.first()
            if (last != null && abs(r.midY - last.midY) < max(hMed, min(r.h, last.h)) * 0.6) rows.last() += r else rows += mutableListOf(r)
        }
        val multi = rows.filter { it.size >= 2 }
        if (multi.size < 3) return 0.0
        val tol = 0.025
        fun columns(edge: (Box) -> Double): List<Double> {
            val xs = mutableListOf<Double>(); val seen = mutableListOf<MutableSet<Int>>()
            multi.forEachIndexed { ri, row -> for (r in row) {
                val x = edge(r); val i = xs.indexOfFirst { abs(it - x) < tol }
                if (i >= 0) { seen[i] += ri; xs[i] = (xs[i] * 3 + x) / 4 } else { xs += x; seen += mutableSetOf(ri) }
            } }
            return xs.filterIndexed { i, _ -> seen[i].size >= 3 }
        }
        val lefts = columns { it.x }; val rights = columns { it.maxX }
        fun onColumn(r: Box) = lefts.any { abs(it - r.x) < tol } || rights.any { abs(it - r.maxX) < tol }
        val aligned = multi.map { row -> row.count(::onColumn) }
        val tableRows = aligned.count { it >= 2 }
        val widths = aligned.filter { it >= 2 }.sortedDescending()
        val cols = if (widths.size >= 3) widths[2] else 0
        if (tableRows < 3 || cols < 2) return 0.0
        val colFactor = if (cols >= 3) 1.0 else 0.4
        val share = tableRows.toDouble() / max(rows.size, 1)
        return min(1.0, (tableRows - 2) / 4.0) * colFactor * (if (share >= 0.35) 1.0 else 0.5)
    }

    data class Lines(val across: Int, val down: Int)

    /** Long thin ruled lines in a grey picture (row-major, w×h); an edge between two areas is not a line. */
    fun ruledLines(px: IntArray, w: Int, h: Int, contrast: Int = 22): Lines {
        if (w <= 8 || h <= 8 || px.size < w * h) return Lines(0, 0)
        fun thin(c: Int, a: Int, b: Int) = (c - a > contrast && c - b > contrast) || (a - c > contrast && b - c > contrast)
        fun across(y: Int, x: Int) = thin(px[y * w + x], px[(y - 2) * w + x], px[(y + 2) * w + x])
        fun down(y: Int, x: Int) = thin(px[y * w + x], px[y * w + x - 2], px[y * w + x + 2])
        fun longest(n: Int, on: (Int) -> Boolean): Int {
            var run = 0; var best = 0; var gap = 0
            for (i in 0 until n) { if (on(i)) { run++; gap = 0; best = max(best, run) } else { gap++; if (gap > 2) run = 0 } }
            return best
        }
        val rowLine = BooleanArray(h)
        for (y in 2 until h - 2) { val nx = if (y + 1 < h - 2) y + 1 else y; rowLine[y] = longest(w) { across(y, it) || across(nx, it) } >= w * 0.45 }
        val colLine = BooleanArray(w)
        for (x in 2 until w - 2) { val nx = if (x + 1 < w - 2) x + 1 else x; colLine[x] = longest(h) { down(it, x) || down(it, nx) } >= h * 0.25 }
        fun count(v: BooleanArray) = v.indices.count { v[it] && (it == 0 || !v[it - 1]) }
        return Lines(count(rowLine), count(colLine))
    }

    fun gridScore(l: Lines) = when {
        l.across >= 3 && l.down >= 2 -> 1.0
        l.across >= 5 && l.down >= 1 -> 0.7
        l.across >= 5 -> 0.4
        else -> 0.0
    }

    fun score(boxes: List<Box>, lines: Lines): Double {
        if (boxes.size < 6) return 0.0
        val lay = layoutScore(boxes); val grid = gridScore(lines)
        return min(1.0, max(lay, grid * 0.75) + if (lay > 0 && grid > 0) 0.25 else 0.0)
    }

    /** A word read off the picture, in pixels. */
    data class Word(val text: String, val x: Double, val y: Double, val w: Double, val h: Double)

    /**
     * The picture's writing as rows of cells. Words on one row (measured along the page's lean) that stand closer than a letter's
     * height are one cell ("Wrench set"); farther apart, two. When it is a table (layoutScore), every cell goes under its own column,
     * taken from the rows read whole, and a cell that wasn't read stays empty in its place, so nothing slides left. Marks a ruled
     * line can be read as ("|") are not words.
     */
    /** The rows of cells, and for a table where each column and row stands (pixels), so a cell that wasn't read can be looked at again. */
    data class Grid(val rows: List<List<String>>, val cols: List<Pair<Double, Double>> = emptyList(), val rowY: List<Pair<Double, Double>> = emptyList())

    fun grid(all: List<Word>): List<List<String>> = layout(all).rows

    /** The pieces of writing (words closer than a letter's height joined), what Apple's text-rectangle finder returns. */
    fun pieces(all: List<Word>): List<Word> {
        val words = all.filter { it.text.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val hMed = words.map { it.h }.sorted()[words.size / 2]
        val out = mutableListOf<Word>()
        for (w in words.sortedWith(compareBy<Word> { Math.round((it.y + it.h / 2) / (hMed * 0.6)) }.thenBy { it.x })) {
            val p = out.lastOrNull()
            if (p != null && abs((w.y + w.h / 2) - (p.y + p.h / 2)) < 0.6 * hMed && w.x >= p.x && w.x - (p.x + p.w) < max(w.h, p.h))
                out[out.size - 1] = Word(p.text + " " + w.text, p.x, min(p.y, w.y), w.x + w.w - p.x, max(p.h, w.h))
            else out += w
        }
        return out
    }

    fun layout(all: List<Word>): Grid {
        val words = all.filter { it.text.isNotEmpty() && !Regex("[|│¦_—=\\-\\[\\]]+").matches(it.text) }
        if (words.isEmpty()) return Grid(emptyList())
        val fw = words.maxOf { it.x + it.w }.coerceAtLeast(1.0); val fh = words.maxOf { it.y + it.h }.coerceAtLeast(1.0)
        val slope = lean(words.map { Box(it.x / fw, it.y / fh, it.w / fw, it.h / fh) }) * fh / fw; val mid = fw / 2
        fun yc(w: Word) = w.y + w.h / 2 - slope * (w.x + w.w / 2 - mid)
        val hMed = words.map { it.h }.sorted()[words.size / 2]
        val rows = mutableListOf<MutableList<Word>>()
        for (w in words.sortedBy { yc(it) }) { if (rows.isNotEmpty() && abs(yc(w) - yc(rows.last().last())) < 0.6 * hMed) rows.last() += w else rows += mutableListOf(w) }
        val pieces = rows.map { r ->
            val ps = mutableListOf<Word>()
            for (w in r.sortedBy { it.x }) {
                val p = ps.lastOrNull()
                if (p != null && w.x - (p.x + p.w) < max(w.h, p.h)) ps[ps.size - 1] = Word(p.text + " " + w.text, p.x, min(p.y, w.y), w.x + w.w - p.x, max(p.h, w.h))
                else ps += w
            }
            ps
        }
        val width = pieces.maxOf { it.size }
        val isTable = layoutScore(pieces.flatten().map { Box(it.x / fw, it.y / fh, it.w / fw, it.h / fh) }) >= 0.6
        if (width < 2 || !isTable) return Grid(pieces.map { ps -> ps.map { it.text } })
        val whole = pieces.filter { it.size == width }
        val cols = (0 until width).map { c -> whole.minOf { it[c].x } to whole.maxOf { it[c].x + it[c].w } }
        val rowY = pieces.map { ps -> ps.minOf { it.y } to ps.maxOf { it.y + it.h } }
        return Grid(pieces.map { ps ->
            if (ps.size == width || ps.size == 1) ps.map { it.text } else {
                val cells = MutableList(width) { "" }
                for (p in ps) {
                    val c = (0 until width).maxWithOrNull(compareBy<Int> { max(0.0, min(p.x + p.w, cols[it].second) - max(p.x, cols[it].first)) }
                        .thenBy { -abs(p.x + p.w / 2 - (cols[it].first + cols[it].second) / 2) }) ?: 0
                    cells[c] = (cells[c] + " " + p.text).trim()
                }
                cells
            }
        }, cols, rowY)
    }

    /** Empty cells worth a second look: in a row that has most of its cells, under a column most rows fill. */
    fun missed(g: Grid): List<Pair<Int, Int>> {
        if (g.cols.isEmpty()) return emptyList()
        val w = g.cols.size; val full = g.rows.filter { it.size == w }
        return g.rows.indices.flatMap { r -> val row = g.rows[r]
            if (row.size != w || row.count { it.isEmpty() } > w / 2) emptyList()
            else row.indices.filter { c -> row[c].isEmpty() && full.count { it[c].isNotEmpty() } * 2 > full.size }.map { r to it } }
    }
}
