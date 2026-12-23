package com.handytools.app.tools.business

import com.handytools.app.tools.ReadingOrder.Piece
import kotlin.math.abs

/**
 * Reads a photo of a price list, menu or price board into items with prices, so the list isn't typed in by hand (the iPhone's
 * PriceRead, same rules). On the phone only. Nothing is added until the person has looked at it.
 */
object PriceRead {
    data class Found(val name: String, val price: Double, val unit: String = "")
    /** [symbol] is "$", "€"… as printed, when the page shows one. */
    data class Page(val items: List<Found>, val symbol: String?)

    fun read(lines: List<Piece>): Page {
        val rows = inRows(lines)
        // A bare "12" is only a price when it stands in its own column, or when the whole page prints prices that way.
        val out = items(rows, false).ifEmpty { items(rows, true) }
        val all = lines.joinToString(" ") { it.text }
        return Page(out, symbols.firstOrNull { it in all })
    }

    /** Pieces of text on the same printed line, left to right: each against the piece nearest to it sideways, as a crooked photo climbs along the line. */
    private fun inRows(lines: List<Piece>): List<List<Piece>> {
        fun mid(p: Piece) = (p.left + p.right) / 2
        val rows = ArrayList<ArrayList<Piece>>()
        for (l in lines.filter { it.text.isNotBlank() }.sortedBy { it.y }) {
            val r = rows.lastOrNull { row -> row.minBy { abs(mid(it) - mid(l)) }.let { near -> abs(near.y - l.y) < 0.55f * minOf(near.height, l.height) } }
            if (r != null) r += l else rows += arrayListOf(l)
        }
        return rows.map { r -> r.sortedBy { it.left } }
    }

    private fun items(rows: List<List<Piece>>, bare: Boolean): List<Found> {
        val out = ArrayList<Found>(); var above: Piece? = null          // a line with a name and no price yet
        for (row in rows) {
            var name = ""; var last: Found? = null; var tookOne = false; var sizes = 1
            for (piece in row) {
                val alone = row.size > 1 && name.isNotEmpty()
                val hit = price(piece.text, bare || alone)
                if (hit == null) { name = (name + " " + piece.text).trim(); last = null; sizes = 1; continue }
                var label = clean(name + " " + hit.before)
                val a = above; val l = last
                if (!isName(label) && l != null) { sizes++; label = "${l.name} ($sizes)" }          // "Latte 3.50 4.50": two sizes on one line
                else if (!isName(label) && !tookOne && a != null && (row[0].y - row[0].height / 2) - (a.y + a.height / 2) < 1.2f * a.height) label = clean(a.text)     // the price printed under its name
                if (isName(label) && hit.value > 0 && !isTotal(label)) {
                    val (n, u) = unitIn(label); val f = Found(n, hit.value, hit.unit.ifEmpty { u })
                    out += f; tookOne = true; if (last == null) last = f
                }
                name = ""
            }
            above = if (!tookOne && row.size == 1) row[0] else null
        }
        return out
    }

    val symbols = listOf("$", "€", "£", "¥", "₹")
    private val unitWords = listOf("sq\\.? ?ft|square foot|ft²|ft2" to "per sq ft", "m²|m2|sqm" to "per m²", "hours?|hrs?|h" to "per hour", "days?" to "per day",
        "visits?" to "per visit", "items?" to "per item", "miles?|mi" to "per mile", "each|ea\\.?" to "each")
    data class Hit(val before: String, val value: Double, val unit: String)
    private const val NUMBER = "\\d{1,3}(?: \\d{3})+,\\d{2}|\\d{1,3}(?:[.,]\\d{3})+(?:[.,]\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?"
    private val PRICE = Regex("(?:[$€£¥₹]\\s*)?(?:$NUMBER)(?:\\s*[$€£¥₹]|[.,]-)?$")

    /** The price a piece of text ends with, what stands before it, and its unit ("$85/hr"). */
    fun price(text: String, bareAllowed: Boolean): Hit? {
        var t = text.trim(); var unit = ""
        for ((w, u) in unitWords) {
            val lead = if (u == "each") "(?:/|per |a )?\\s*" else "(?:/|per |an? )\\s*"
            val m = Regex("(?<=\\d)[\\s€£]*$lead(?:$w)$", RegexOption.IGNORE_CASE).find(t) ?: continue
            unit = u; t = t.substring(0, m.range.first) + m.value.filter { it in "€£" }; break
        }
        val m = PRICE.find(t) ?: return null
        val raw = m.value; val before = t.substring(0, m.range.first)
        // "A4", "2025-12", "Mo-Fr 9:30", "-5.00", "(630) 555-0100" are not prices.
        before.lastOrNull()?.let { c -> if (c.isLetterOrDigit() || c in "-–:/+#(" && !before.endsWith(" -") && !before.endsWith(" –")) return null }
        val marked = raw.any { it in "$€£¥₹" } || raw.endsWith(",-") || raw.endsWith(".-")
        val digits = raw.filter { it in "0123456789.," }.trim('.', ',')
        val cents = Regex("[.,]\\d{2}$").containsMatchIn(digits)
        val lead = before.trim(); val dotted = lead.endsWith("..") || lead.endsWith("…")
        // A bare number that is a year, starts with 0 or follows another number (a phone number) is not a price.
        val plausible = digits.length <= 5 && !digits.startsWith("0") && lead.lastOrNull()?.isDigit() != true && !Regex("^(19|20)\\d{2}$").matches(digits)
        if (!(marked || cents || dotted || bareAllowed && plausible)) return null
        return value(digits)?.let { Hit(before, it, unit) }
    }

    /** "1,200" and "1.200" are twelve hundred; "4,50" and "4.50" are four and a half. */
    private fun value(s: String): Double? {
        val i = s.indexOfLast { it in ".," }; if (i < 0) return s.toDoubleOrNull()
        val tail = s.substring(i + 1); val whole = s.substring(0, i).filter { it.isDigit() }
        return (if (tail.length == 3) whole + tail else "$whole.$tail").toDoubleOrNull()
    }

    private fun clean(s: String) = s.replace(Regex("[.…·_]{2,}|…"), " ").replace(Regex("\\s+"), " ").trim { it in " -–—:•*·|=>~,.@" }
    private fun isName(s: String) = s.count { it.isLetter() } >= 2
    private fun isTotal(s: String) = Regex("^(sub ?-?total|grand total|total|tax|vat|tip|change|balance|amount due)\\b", RegexOption.IGNORE_CASE).containsMatchIn(s)
    /** "Labour (per hour)" keeps its unit in the unit, not in the name. */
    private fun unitIn(s: String): Pair<String, String> {
        for ((w, u) in unitWords) {
            val m = Regex("[\\s,(-]+" + (if (u == "each") "(?:per )?" else "per ") + "(?:$w)\\)?$", RegexOption.IGNORE_CASE).find(s) ?: continue
            val n = clean(s.substring(0, m.range.first)); if (isName(n)) return n to u
        }
        return s to ""
    }

    /** The one already in the list, by its name and unit, or null. */
    fun match(f: Found, items: List<PriceList.Item>): PriceList.Item? {
        fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        return items.firstOrNull { key(it.name) == key(f.name) && (f.unit.isEmpty() || it.unit.isEmpty() || it.unit == f.unit) }
    }
    fun same(f: Found, items: List<PriceList.Item>) = match(f, items)?.let { abs(it.price - f.price) < 0.005 } == true
    /** Into the list: a known one gets the new price, the rest are added. */
    fun take(f: Found, items: List<PriceList.Item>, id: () -> String): List<PriceList.Item> {
        val was = match(f, items) ?: return items + PriceList.Item(id(), f.name.trim(), f.price, f.unit)
        return items.map { if (it.id == was.id) it.copy(price = f.price, unit = it.unit.ifEmpty { f.unit }) else it }
    }
}
