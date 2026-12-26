package com.handytools.app.tools.receipts

import kotlin.math.abs

/**
 * What the camera gets wrong on a receipt, put right before it's read (26 Dec, owner: "$12.0šł", item codes read into the name, a
 * quantity column taken for the price), and the two numbers to choose between when the lines and the printed total still disagree.
 * The iPhone's ReceiptFix.swift, rule for rule. Pure, unit-tested (ReceiptFixTest).
 */
object ReceiptFix {
    private val lookAlike = mapOf('O' to '0', 'o' to '0', 'l' to '1', 'I' to '1', '|' to '1', 'S' to '5', 'B' to '8', 'Z' to '2')
    private val junkPrice = Regex("""(?<![\w.,])([$€£₹¥]?\s?\d{1,6}[.,])([0-9OolI|SBZ]{1,2})([^\s\d.,$€£₹¥]*)""")
    private val hasCents = Regex("""\d[.,]\d{2}\b""")
    private val leadingCode = Regex("""(?i)^\s*(?:#|sku\s*:?\s*|item\s*:?\s*)?(?:\d{4,14}|[A-Z]{1,4}-?\d{4,}[A-Z0-9-]*)\s+(?=(?:\d{1,3}\s+)?\S*[A-Za-zÀ-ÿ])""")
    private val middleCode = Regex("""(?<=[A-Za-zÀ-ÿ%)])\s+\d{6,14}(?=\s)""")
    private val taxFlag = Regex("""(\d[.,]\d{2})\s+(?:[A-Z]{1,2}\*?|\*)\s*$""")

    fun clean(text: String): String = text.split("\n").joinToString("\n") { cleanLine(it) }

    /** A line as the receipt printed it. Lines without a price are left exactly as they are. */
    fun cleanLine(raw: String): String {
        var s = junkPrice.replace(raw) { m ->
            val g = m.groupValues
            val digits = g[2].map { lookAlike[it] ?: it }.joinToString("")
            // At least one real digit after the point: "1.Soup" is a numbered line, not a price.
            if (!digits.all { it.isDigit() } || g[2].none { it.isDigit() }) return@replace g[0]
            val tail = g[3]
            val junk = tail.isNotEmpty() && tail.any { it.code > 127 || !it.isLetterOrDigit() }
            if (digits == g[2] && !junk) return@replace g[0]
            val cents = if (digits.length == 1 && (junk || g[2] != digits)) digits + "0" else digits
            g[1] + cents + (if (junk) "" else tail)
        }
        if (!hasCents.containsMatchIn(s)) return raw
        s = leadingCode.replace(s, "")
        s = middleCode.replace(s, "")
        s = taxFlag.replace(s, "$1")
        return s
    }

    private val at = Regex("""(?<![\d.,])(\d{1,3}(?:[.,]\d{1,3})?)\s*(?:lb|lbs|kg|g|oz|ea|pcs?|st|stk)?\s*(?:@|x|X|×|\*)\s*[$€£₹¥]?\s?(\d{1,5}[.,]\d{2})\b""")
    /** "2 @ 3.49", "3 x $1.99", "2.31 lb @ 0.59/lb": how many and the price of one. */
    fun atPrice(line: String): Pair<Double, Double>? {
        val m = at.find(line) ?: return null
        val q = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val u = m.groupValues[2].replace(',', '.').toDoubleOrNull() ?: return null
        return if (q > 0 && q < 1000 && u > 0) q to u else null
    }

    /** When the lines and the printed total disagree: both numbers, so the person picks one with a tap. */
    data class Mismatch(val printed: Double, val fromLines: Double, val subtotalBacksPrinted: Boolean)

    fun mismatch(items: List<Double>, total: Double?, tax: Double?, tip: Double?, subtotal: Double?, off: Double = 0.0): Mismatch? {
        val t = total ?: return null
        if (t <= 0 || items.isEmpty()) return null
        val sum = items.sum(); val extra = (tax ?: 0.0) + (tip ?: 0.0)
        val near = { a: Double -> abs(a - t) <= 0.02 }
        if (near(sum) || near(sum + extra) || near(sum - off) || near(sum - off + extra)) return null
        val lines = Math.round((sum - off + extra) * 100) / 100.0
        val backed = subtotal?.let { abs(it + extra - off - t) <= 0.02 || abs(it + extra - t) <= 0.02 } ?: false
        return Mismatch(t, lines, backed)
    }

    /** One price per line that is the price of ONE ("5  Hinge  5.60" is five at 5.60): the amounts read that way, when only that adds up. */
    fun unitPrices(items: List<Pair<Double?, Double>>, total: Double?, tax: Double?, tip: Double?, subtotal: Double?): List<Double>? {
        if (items.none { (it.first ?: 1.0) > 1 }) return null
        val t = total ?: return null
        val asRead = items.map { it.second }
        val extra = (tax ?: 0.0) + (tip ?: 0.0)
        fun ok(s: Double) = abs(s - t) <= 0.02 || abs(s + extra - t) <= 0.02 || subtotal?.let { abs(s - it) <= 0.02 } == true
        if (ok(asRead.sum())) return null
        val times = items.map { (q, a) -> if (q != null && q > 1) Math.round(a * q * 100) / 100.0 else a }
        return if (ok(times.sum())) times else null
    }
}
