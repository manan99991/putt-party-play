package com.handytools.app.tools.pricewatch

import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max

/**
 * Price Watch's reading rules (the iPhone's NumberWatch and PageWatcher): find the number a person means on a web page,
 * and say once per crossing when it goes past their line. Pure, so a JVM test holds them.
 */
enum class Condition(val label: String) { ABOVE("goes above"), BELOW("drops below"), CHANGES("changes at all") }

data class Watch(val condition: Condition = Condition.BELOW, val value: Double = 0.0, val near: String = "")

/** What a watch remembers between checks, so it speaks once per crossing — not every time it looks. */
data class Memory(val last: Double? = null, val armed: Boolean = true, val fired: Long? = null)

object NumberReader {
    /** "1,299.99" / "1.299,99" / "$45" / "€ 12,50" / "-3.2" → a number. Null when there's no number at all. */
    fun number(raw: String): Double? {
        var s = raw.filter { it.isDigit() || it == '.' || it == ',' || it == '-' }
        if (s.none { it.isDigit() }) return null
        val dot = s.lastIndexOf('.'); val comma = s.lastIndexOf(',')
        s = when {
            dot >= 0 && comma >= 0 -> if (comma > dot) s.replace(".", "").replace(',', '.') else s.replace(",", "")
            comma >= 0 -> if (s.length - comma - 1 == 2) s.replace(',', '.') else s.replace(",", "")
            dot >= 0 && (s.count { it == '.' } > 1 || (s.length - dot - 1 == 3 && s.length > 5)) -> s.replace(".", "")
            else -> s
        }
        return s.toDoubleOrNull()
    }

    private val pattern = Regex("""(?:[$€£₹¥]\s?)?-?\d{1,3}(?:[,.]\d{3})*(?:[.,]\d{1,2})?(?!\d|[.,]\d)(?:\s?[$€£₹¥])?|(?:[$€£₹¥]\s?)?-?\d+(?:[.,]\d+)?""")

    data class Found(val value: Double, val money: Boolean, val offset: Int, val end: Int = offset)

    fun all(text: String): List<Found> = pattern.findAll(text).mapNotNull { m ->
        val s = m.value.trim()
        number(s)?.let { Found(it, s.any { c -> c in "$€£₹¥" }, m.range.first, m.range.last + 1) }
    }.toList()

    /** The number a person means: the one right after their words ("Total"); else the first amount of money; else the first number. */
    fun pick(text: String, near: String): Double? {
        val found = all(text)
        if (found.isEmpty()) return null
        val h = near.trim()
        if (h.isNotEmpty()) wholeWord(h, text)?.let { r ->
            val end = r.last + 1
            found.firstOrNull { it.offset >= end && it.offset - end < 120 }?.let { return it.value }
            found.lastOrNull { it.offset < end }?.let { return it.value }
        }
        return (found.firstOrNull { it.money } ?: found[0]).value
    }

    /** The words as a word on their own ("Total", not the end of "Subtotal"); the first loose match if there's none. */
    fun wholeWord(h: String, text: String): IntRange? {
        var from = 0; var loose: IntRange? = null
        while (true) {
            val i = text.indexOf(h, from, ignoreCase = true); if (i < 0) break
            val r = i until i + h.length
            if (loose == null) loose = r
            val before = text.getOrNull(i - 1); val after = text.getOrNull(i + h.length)
            if (before?.isLetter() != true && after?.isLetter() != true) return r
            from = i + h.length
        }
        return loose
    }

    fun plain(v: Double): String = if (v == Math.rint(v)) v.toLong().toString() else String.format(Locale.US, "%.2f", v)

    /** Should the watch speak up for this reading? Once per crossing: it re-arms only after the number goes back. */
    fun evaluate(w: Watch, value: Double, m: Memory, now: Long): Pair<Boolean, Memory> = when (w.condition) {
        Condition.CHANGES -> {
            val last = m.last
            if (last != null && abs(last - value) > 0.0001) true to m.copy(last = value, fired = now) else false to m.copy(last = value)
        }
        else -> {
            val hit = if (w.condition == Condition.ABOVE) value > w.value else value < w.value
            when {
                !hit -> false to m.copy(last = value, armed = true)
                !m.armed -> false to m.copy(last = value)
                else -> true to m.copy(last = value, armed = false, fired = now)
            }
        }
    }

    /** A number for the Test run that really is past the line, near what the page said last; never "is 0". */
    fun sample(w: Watch, last: Double?): Double = when (w.condition) {
        Condition.ABOVE -> last?.takeIf { it > w.value } ?: (w.value * 1.05).let { if (it > w.value) it else 1.0 }
        Condition.BELOW -> last?.takeIf { it < w.value } ?: (w.value * 0.95)
        Condition.CHANGES -> (last ?: 20.0) * 0.9
    }

    fun message(w: Watch, value: Double, previous: Double?, what: String): String {
        val v = plain(value)
        return when (w.condition) {
            Condition.ABOVE -> com.handytools.app.I18n.f("%@ is %@ — above your %@.", what, v, plain(w.value))
            Condition.BELOW -> com.handytools.app.I18n.f("%@ is %@ — below your %@.", what, v, plain(w.value))
            Condition.CHANGES -> previous?.let { com.handytools.app.I18n.f("%@ changed from %@ to %@.", what, plain(it), v) } ?: "$what is $v."
        }
    }
}

object PageReader {
    /**
     * The product's own price as the shop declares it for search engines and apps (JSON-LD offers, itemprop="price",
     * product:price:amount). Far more reliable than the first "$" on a page, which is often a banner or an add-on.
     */
    fun structuredPrices(html: String): List<String> {
        val patterns = listOf(
            """(?i)itemprop\s*=\s*["']price["'][^>]*?content\s*=\s*["']\$?([0-9][0-9.,]*)""",
            """(?i)content\s*=\s*["']\$?([0-9][0-9.,]*)["'][^>]*?itemprop\s*=\s*["']price["']""",
            """(?i)(?:product|og):price:amount["'][^>]*?content\s*=\s*["']([0-9][0-9.,]*)""",
            """(?i)"(?:price|lowPrice)"\s*:\s*"?([0-9][0-9.,]*)"?""",
            """(?i)data-price\s*=\s*["']\$?([0-9][0-9.,]*)""",
        )
        for (p in patterns) {
            val out = Regex(p).findAll(html).take(3).map { it.groupValues[1] }.filter { (NumberReader.number(it) ?: 0.0) > 0 }.distinct().toList()
            if (out.isNotEmpty()) return out   // the first kind found is the shop's own; don't mix kinds
        }
        return emptyList()
    }

    /** Page HTML → the words a person sees (scripts, styles and tags removed). The declared price leads. */
    fun visibleText(html: String): String {
        val structured = structuredPrices(html)
        var s = html
        listOf("""(?is)<script\b.*?</script>""", """(?is)<style\b.*?</style>""", """(?is)<noscript\b.*?</noscript>""", """(?s)<!--.*?-->""").forEach { s = s.replace(Regex(it), " ") }
        s = s.replace(Regex("""(?s)<[^>]+>"""), " ")
        listOf("&nbsp;" to " ", "&amp;" to "&", "&pound;" to "£", "&euro;" to "€", "&#36;" to "$", "&quot;" to "\"", "&#39;" to "'", "&lt;" to "<", "&gt;" to ">")
            .forEach { (e, r) -> s = s.replace(e, r) }
        structured.firstOrNull()?.let { s = "Product price $$it · $s" }
        return s.replace(Regex("""\s+"""), " ").trim()
    }

    /**
     * The amount to watch. With words given, the number next to them. Otherwise the shop's declared price; and when that's
     * missing and the first amount is wildly off the person's own target, the amount closest to what they watch for.
     */
    fun bestValue(text: String, w: Watch): Double? {
        val first = NumberReader.pick(text, w.near) ?: return null
        if (w.near.isNotBlank() || text.startsWith("Product price")) return first
        // No sign of money anywhere, and nothing to say which number is meant: a year or "1 of 3" isn't a price.
        if (NumberReader.all(text).none { it.money }) return if (w.condition == Condition.CHANGES || w.value <= 0) null else NumberReader.all(text).map { it.value }.filter { it > 0 }.minByOrNull { abs(ln(it / w.value)) }?.takeIf { abs(ln(it / w.value)) <= ln(4.0) }
        if (w.condition == Condition.CHANGES || w.value <= 0) return first
        fun ratio(v: Double) = abs(ln(max(v, 0.01) / w.value))
        if (ratio(first) <= ln(4.0)) return first
        val best = NumberReader.all(text).filter { it.money }.map { it.value }.minByOrNull { ratio(it) }
        return if (best != null && ratio(best) < ratio(first)) best else first
    }

    /** The amounts of money on the page, each with the words just before it — tap one to watch it instead. */
    fun candidates(text: String, limit: Int = 6): List<Pair<Double, String>> {
        val out = mutableListOf<Pair<Double, String>>()
        val found = NumberReader.all(text)
        for ((k, f) in found.withIndex()) {
            if (!f.money || out.any { abs(it.first - f.value) < 0.005 }) continue
            // Only the words since the previous number, so one price never borrows another's label.
            val from = max(max(0, f.offset - 40), found.getOrNull(k - 1)?.end ?: 0)
            val before = text.substring(from.coerceAtMost(f.offset), f.offset)
            val words = before.split(" ").filter { it.isNotBlank() }.takeLast(3).joinToString(" ").trim { !it.isLetterOrDigit() }
            out += f.value to words
            if (out.size == limit) break
        }
        return out
    }

    /** A typed address → a web address, or null. */
    fun url(typed: String): String? {
        var s = typed.trim()
        if (s.isEmpty()) return null
        if (!s.lowercase().startsWith("http")) s = "https://$s"
        val host = Regex("""^https?://([^/\s?#]+)""").find(s)?.groupValues?.get(1) ?: return null
        return if (host.contains('.')) s else null
    }

    fun host(url: String): String = Regex("""^https?://(?:www\.)?([^/\s?#]+)""").find(url)?.groupValues?.get(1) ?: url
}
