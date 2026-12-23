package com.handytools.app.tools.receipts

import com.google.mlkit.vision.text.Text
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * A receipt's words in its own rows. The phone's reader hands back the names as one column and the prices as the next, and pairing them up
 * again by counting puts every price one line off when a heading has none. Where they stand on the paper says which belong together, also
 * when the photo is a little crooked.
 */
object ReceiptRows {
    data class Bit(val text: String, val x: Float, val y: Float, val height: Float, val width: Float = 0f)

    fun rows(bits: List<Bit>, between: String = "  "): String {
        val out = ArrayList<ArrayList<Bit>>()
        for (b in bits.sortedBy { it.y }) {
            val r = out.lastOrNull()?.takeIf { row -> abs(row.map { it.y }.average() - b.y) < 0.5 * minOf(b.height, row.minOf { it.height }) }
            if (r != null) r += b else out += arrayListOf(b)
        }
        return out.joinToString("\n") { row -> row.sortedBy { it.x }.joinToString(between) { it.text.trim() } }
    }

    /**
     * Any page in the order a person reads it. The phone's reader gives a line that has a gap in it as two pieces, far apart ("Your water bill of"
     * … "$84.20 is due on January 12"), so words that stand on one row are put back together. A page printed in two columns of text is read
     * down the first and then down the second.
     */
    fun page(bits: List<Bit>, between: String): String {
        fun long(l: List<Bit>) = l.size >= 4 && l.map { b -> b.text.count { it.isLetter() } }.average() >= 16
        val s = bits.sortedBy { it.x - it.width / 2 }; var end = Float.NEGATIVE_INFINITY; val at = ArrayList<Pair<Float, Int>>()
        s.forEachIndexed { i, b -> val left = b.x - b.width / 2; if (i > 0 && left > end) at += (left - end) to i; end = maxOf(end, b.x + b.width / 2) }
        val cut = at.sortedByDescending { it.first }.firstOrNull { long(s.take(it.second)) && long(s.drop(it.second)) } ?: return rows(bits, between)
        return page(s.take(cut.second), between) + "\n" + page(s.drop(cut.second), between)
    }

    /** A small picture (a receipt forwarded in a chat is often 15 to 30 KB) blown up, so its print is big enough to read. */
    fun readable(b: android.graphics.Bitmap): android.graphics.Bitmap {
        val most = maxOf(b.width, b.height); if (most >= 1300) return b
        val k = 1600f / most
        return android.graphics.Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true)
    }

    /** A line and where it stands, for telling two receipts in one photo apart. */
    data class Spot(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)
    private val total = Regex("(?i)(?<!sub)(?<!sub )(?<!sub-)\\btotal\\b|\\b(amount|balance) due\\b"); private val sum = Regex("\\d+[.,]\\d{2}\\b"); private val day = Regex("\\d{1,4}[-/.]\\d{1,2}[-/.]\\d{1,4}|(?i)\\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.? \\d")
    private fun whole(l: List<Spot>) = l.size >= 4 && l.any { total.containsMatchIn(it.text) } && l.any { sum.containsMatchIn(it.text) }

    /**
     * Two receipts laid side by side, or one above the other, in one photo: which lines belong to which. Only when each side is a whole
     * receipt of its own (a total, and money). Names and prices of ONE receipt stand apart too, but only one of those sides says "total".
     */
    fun apart(all: List<Spot>): List<List<Spot>> = split(all, 8) { a, b, beside ->
        // One above the other: a card slip under its own receipt has a total too, so both need their own day, and different money.
        whole(a) && whole(b) && (beside || (a.any { day.containsMatchIn(it.text) } && b.any { day.containsMatchIn(it.text) } &&
            a.lastOrNull { total.containsMatchIn(it.text) }?.let { sum.find(it.text)?.value } != b.lastOrNull { total.containsMatchIn(it.text) }?.let { sum.find(it.text)?.value }))
    }

    /** [all] cut at its widest empty strip, side by side first, then one above the other, as long as [two] says each side is a paper of its own; again within each side. */
    internal fun split(all: List<Spot>, least: Int, two: (List<Spot>, List<Spot>, beside: Boolean) -> Boolean): List<List<Spot>> {
        fun cut(from: (Spot) -> Int, to: (Spot) -> Int, gap: Int, beside: Boolean): Pair<List<Spot>, List<Spot>>? {
            val s = all.sortedBy(from); var end = Int.MIN_VALUE; val at = ArrayList<Pair<Int, Int>>()
            s.forEachIndexed { i, l -> if (i > 0 && from(l) - end >= gap) at += (from(l) - end) to i; end = maxOf(end, to(l)) }
            return at.sortedByDescending { it.first }.map { s.take(it.second) to s.drop(it.second) }.firstOrNull { (a, b) -> two(a, b, beside) }
        }
        if (all.size < least) return listOf(all)
        val h = all.map { it.bottom - it.top }.sorted()[all.size / 2].coerceAtLeast(1)
        val parts = cut({ it.left }, { it.right }, h, true) ?: cut({ it.top }, { it.bottom }, h * 2, false) ?: return listOf(all)
        return split(parts.first, least, two) + split(parts.second, least, two)
    }

    /** The words of each receipt in the photo: usually one. */
    fun parts(t: Text): List<String> {
        val lines = t.textBlocks.flatMap { it.lines }.filter { it.boundingBox != null && it.text.isNotBlank() }
        val spots = lines.map { l -> l.boundingBox!!.let { Spot(l.text, it.left, it.top, it.right, it.bottom) } }
        val groups = apart(spots); if (groups.size < 2) return listOf(text(t))
        return groups.map { g -> val mine = lines.filterIndexed { i, _ -> spots[i] in g }; inRows(mine, mine.joinToString("\n") { it.text }) }
    }

    /** The words of a photo that can be anything: in rows for papers with amounts (each beside its own label), as the reader gave them for a
     *  card, a poster or a sign, whose columns are not rows. More than one when two receipts lie side by side. */
    fun papers(t: Text): List<String> {
        val kind = com.handytools.app.tools.power.CaptureClassifier.classify(t.text).kind
        return if (kind == com.handytools.app.tools.power.CaptureKind.RECEIPT || kind == com.handytools.app.tools.power.CaptureKind.DOCUMENT) parts(t) else listOf(t.text)
    }

    /** What was read, in whichever order adds up better. */
    fun text(t: Text): String = inRows(t.textBlocks.flatMap { it.lines }.filter { it.boundingBox != null && it.text.isNotBlank() }, t.text)
    /** Any page, in reading order: for reading aloud, lists and statements. [between]: what stands between two pieces of one row. */
    fun reading(t: Text, between: String = " "): String {
        val lines = t.textBlocks.flatMap { it.lines }.filter { it.boundingBox != null && it.text.isNotBlank() }
        return if (lines.size < 2) t.text else page(bits(lines), between)
    }
    private fun inRows(lines: List<Text.Line>, plain: String): String = if (lines.size < 2) plain else ReceiptRules.best(plain, rows(bits(lines)))
    private fun bits(lines: List<Text.Line>): List<Bit> {
        // How crooked the photo is: the middle one of the longer lines' own slopes.
        val slopes = lines.sortedByDescending { it.boundingBox!!.width() }.take(9).mapNotNull { l -> l.cornerPoints?.takeIf { it.size == 4 }?.let { atan2((it[1].y - it[0].y).toDouble(), (it[1].x - it[0].x).toDouble()) } }.sorted()
        val a = -(slopes.getOrNull(slopes.size / 2) ?: 0.0); val c = cos(a).toFloat(); val s = sin(a).toFloat()
        return lines.map { l ->
            val p = l.cornerPoints?.takeIf { it.size == 4 }; val b = l.boundingBox!!
            val x = p?.let { q -> q.sumOf { it.x } / 4f } ?: b.exactCenterX(); val y = p?.let { q -> q.sumOf { it.y } / 4f } ?: b.exactCenterY()
            val h = p?.let { q -> kotlin.math.hypot((q[3].x - q[0].x).toDouble(), (q[3].y - q[0].y).toDouble()).toFloat() } ?: b.height().toFloat()
            Bit(l.text, x * c - y * s, x * s + y * c, h.coerceAtLeast(1f), b.width().toFloat())
        }
    }
}
