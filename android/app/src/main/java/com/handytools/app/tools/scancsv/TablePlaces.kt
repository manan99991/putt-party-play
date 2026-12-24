package com.handytools.app.tools.scancsv

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * A table read by where its words stand (23 Dec: one quantity that wasn't read moved the price into its column, and "9:41" became the
 * heading). The fullest row gives the columns; every other cell goes under the one it stands under; what wasn't read stays blank; the
 * clock and the title above are not rows. Pure, unit-tested.
 */
object TablePlaces {
    data class Word(val text: String, val left: Int, val right: Int)
    data class Cell(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int, val words: List<Word> = emptyList()) { val mid get() = (top + bottom) / 2.0 }
    /** [rows] of the same width; [title] stood over them; [columns] and [lines] are where they stand, for a second look at a blank. */
    /** "0ak plank": a zero that starts a word of small letters is the letter O. "0ml" and "0kg" stay. */
    fun lettered(cell: String): String = Regex("""(?<![\p{L}\p{N}.,])0(?=\p{Ll}{2,})(?!(?:mm|cm|km|kg|mg|ml|cl|pm|am|th|nd|rd|st|hrs?|min|mins|sec|secs|pcs|lbs?|ft|in|oz)\b)""").replace(cell, "O")
    data class Sheet(val title: String?, val rows: List<List<String>>, val columns: List<IntRange>, val lines: List<IntRange>) {
        fun text(): String = (listOfNotNull(title) + rows.map { it.joinToString("\t") }).joinToString("\n")
    }
    private val bar = Regex("(?i)^(\\d{1,2}[:.]\\d{2}( ?[ap]\\.?m\\.?)?|\\d{1,3} ?%|[45]G\\+?|LTE|wi-?fi)$")

    /** Null when the words don't stand in columns. */
    fun sheet(cells: List<Cell>): Sheet? {
        val all = cells.filter { it.text.isNotBlank() }; if (all.size < 6) return null
        val h = all.map { it.bottom - it.top }.sorted()[all.size / 2].coerceAtLeast(1)
        val lines = ArrayList<MutableList<Cell>>()
        for (c in all.sortedBy { it.mid }) { val l = lines.lastOrNull(); if (l != null && abs(l.map { it.mid }.average() - c.mid) < 0.6 * h) l += c else lines += mutableListOf(c) }
        val full = lines.maxOf { it.size }; if (full < 3) return null
        // The fullest rows' own cells, side by side, are the columns; rows that agree widen them.
        val cols = lines.first { it.size == full }.sortedBy { it.left }.map { intArrayOf(it.left, it.right) }
        fun over(c: IntArray, l: Int, r: Int) = min(c[1], r) - max(c[0], l)
        fun hits(l: Int, r: Int) = cols.indices.filter { over(cols[it], l, r) > 0.3 * min(cols[it][1] - cols[it][0], r - l) }
        for (l in lines) if (l.size >= full - 1) for (c in l) hits(c.left, c.right).singleOrNull()?.let { i ->
            val a = min(cols[i][0], c.left); val b = max(cols[i][1], c.right)
            if (cols.indices.none { it != i && over(cols[it], a, b) > 0 }) { cols[i][0] = a; cols[i][1] = b } }
        fun near(l: Int, r: Int): Int = hits(l, r).maxByOrNull { over(cols[it], l, r) } ?: cols.indices.minBy { i -> if (r < cols[i][0]) cols[i][0] - r else l - cols[i][1] }
        fun placed(l: List<Cell>): List<String> {
            val out = Array(cols.size) { ArrayList<String>() }
            for (c in l.sortedBy { it.left }) {
                // "Order Customer" read as one: each word goes under its own column.
                if (hits(c.left, c.right).size > 1 && c.words.size > 1) c.words.forEach { w -> out[near(w.left, w.right)] += w.text } else out[near(c.left, c.right)] += c.text.trim()
            }
            return out.map { it.joinToString(" ") }
        }
        val rows = lines.map { it to placed(it) }
        val need = max(2, (cols.size + 1) / 2); val first = rows.indexOfFirst { (_, r) -> r.count { it.isNotEmpty() } >= max(need, min(3, cols.size)) }
        if (first < 0 || rows.drop(first).count { (_, r) -> r.count { it.isNotEmpty() } >= need } < 3) return null
        val above = rows.take(first).map { (l, _) -> l.filterNot { bar.matches(it.text.trim()) }.sortedBy { it.left }.joinToString(" ") { it.text.trim() } }.filter { t -> t.any { it.isLetter() } }
        val body = rows.drop(first)
        return Sheet(above.lastOrNull(), body.map { it.second }, cols.map { it[0]..it[1] }, body.map { (l, _) -> l.minOf { it.top }..l.maxOf { it.bottom } })
    }

    /** The blanks worth a second look: a column of numbers with some missing ([row] to [column]). */
    fun blanks(s: Sheet): List<Pair<Int, Int>> = s.columns.indices.flatMap { c ->
        val v = s.rows.drop(1).map { it[c] }; val said = v.filter { it.isNotEmpty() }
        if (said.isEmpty() || said.size == v.size || said.count { x -> x.any { it.isDigit() } } < 0.8 * said.size) emptyList() else v.indices.filter { v[it].isEmpty() }.map { it + 1 to c }
    }
    /** A lone figure is too short for the reader, so it's shown three times side by side; what comes back must be the same thing three times. */
    fun thrice(read: String): String? { val s = read.filterNot { it.isWhitespace() }; if (s.isEmpty() || s.length % 3 != 0) return null; val a = s.take(s.length / 3); return a.takeIf { s == a + a + a && a.any { it.isDigit() } } }

    /** Order numbers, years, codes: figures that nobody adds up. */
    fun isNumbering(head: String, values: List<String>): Boolean {
        if (Regex("(?i)^\\W*(order|orders|no|nr|num|number|#|id|ref|invoice|inv|bill|sku|code|account|acct|phone|tel|zip|postcode|plz|year|row|line|item no|po|ticket|room|bestellung|pedido|commande|ordine|番号|编号|क्रम|क्रमांक)\\W*(no|nr|number|id|#)?\\W*$").matches(head.trim())) return true
        val n = values.mapNotNull { it.trim().toLongOrNull() }
        return n.size >= 3 && n.size == values.size && n.zipWithNext().all { (a, b) -> b - a == 1L }
    }
}
