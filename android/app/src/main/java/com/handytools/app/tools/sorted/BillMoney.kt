package com.handytools.app.tools.sorted

import java.time.LocalDate
import java.time.YearMonth

/**
 * The money and the rhythm of bills (the iPhone's BillExtras.swift, 24 Dec). "1.234,56 €", "R$ 89,90" and "CHF 40" count as what they are,
 * a month's total keeps each currency apart, and a bill that comes back puts the next one in the list when this one is paid. Pure.
 */
object BillMoney {
    private const val signs = """(?:R\$|A\$|C\$|US\$|HK\$|S\$|MX\$|[$£€₹¥₩₽₺₴₫₦₱₪฿]|\b(?:USD|EUR|GBP|INR|CHF|AUD|CAD|NZD|JPY|CNY|RMB|BRL|MXN|ZAR|SEK|NOK|DKK|PLN|CZK|HUF|TRY|AED|SGD|HKD|THB|KRW|Rs\.?|kr|zł|Kč|Ft)(?![A-Za-z]))"""
    private const val number = """\d{1,3}(?:[.,]\d{2,3}|['’\u00A0\u202F]\d{3}| \d{3}(?=[ .,]\d))+(?:[.,]\d{2})?(?!\d)|\d+(?:[.,]\d{2})?"""
    private val pattern = Regex("$signs\\s?(?:$number)|(?:$number)\\s?$signs")
    private val signRe = Regex(signs)

    /** The sign or code as printed, and the number. */
    fun split(text: String): Pair<String, Double>? {
        val digits = text.replace(Regex("""(?<=\d)[ '’\u00A0\u202F](?=\d{3})"""), "")
        val n = Regex("""\d[\d.,]*""").find(digits) ?: return null
        val raw = n.value.trim('.', ',')
        // Money has two digits after its mark or none: "1.200" is twelve hundred everywhere.
        val last = raw.indexOfLast { it == '.' || it == ',' }
        val v = if (last >= 0) { val tail = raw.substring(last + 1); if (tail.length == 3 || tail.isEmpty()) raw.filter { it.isDigit() }.toDoubleOrNull() else (raw.substring(0, last).filter { it.isDigit() } + "." + tail).toDoubleOrNull() } else raw.toDoubleOrNull()
        v ?: return null
        val sign = (digits.substring(0, n.range.first) + " " + digits.substring(n.range.last + 1)).trim()
        return (signRe.find(sign)?.value ?: "") to v
    }

    /** Every amount printed with a currency, as printed. */
    fun all(text: String): List<String> = pattern.findAll(text).map { it.value.trim() }.toList()

    /** "€1.234,56 + $40.00", the biggest first; nothing is ever added across currencies. */
    fun total(amounts: List<String>): String {
        val by = LinkedHashMap<String, Double>(); val shown = HashMap<String, String>()
        for (a in amounts) { val (s, v) = split(a) ?: continue; if (v <= 0) continue; by[s] = (by[s] ?: 0.0) + v; shown.putIfAbsent(s, a) }
        return by.entries.sortedByDescending { it.value }.joinToString(" + ") { (s, v) ->
            val like = shown[s].orEmpty(); val comma = Regex(""",\d{2}(?!\d)""").containsMatchIn(like)
            val cents = !(v == Math.rint(v) && !Regex("""[.,]\d{2}(?!\d)""").containsMatchIn(like))
            val all = Math.round(v * 100); val whole = all / 100; val c = all % 100
            val w = whole.toString().reversed().chunked(3).joinToString(if (comma) "." else ",").reversed()
            val num = if (cents) w + (if (comma) "," else ".") + "%02d".format(c) else w
            val after = like.firstOrNull()?.isDigit() == true; val gap = if (s.length > 1 || after) " " else ""
            if (s.isEmpty()) num else if (after) num + gap + s else s + gap + num
        }
    }
}

/** How often a bill comes back. */
enum class BillRepeats(val title: String) {
    WEEKLY("Every week"), MONTHLY("Every month"), QUARTERLY("Every 3 months"), YEARLY("Every year");

    /** The next date. A bill of the 31st stays at the month's end and goes back to the 31st: [day] is the day it really falls on. */
    fun next(after: LocalDate, day: Int): LocalDate {
        if (this == WEEKLY) return after.plusDays(7)
        val m = YearMonth.from(after).plusMonths(when (this) { MONTHLY -> 1L; QUARTERLY -> 3L; else -> 12L })
        return m.atDay(minOf(day, m.lengthOfMonth()))
    }

    companion object {
        /** The letter says itself that it comes back. */
        fun rhythm(text: String): BillRepeats? {
            fun has(p: String) = Regex(p, RegexOption.IGNORE_CASE).containsMatchIn(text)
            if (has("""\b(quarterly|every (3|three) months|per quarter|trimestral|trimestriel|trimestrale|vierteljährlich)\b""")) return QUARTERLY
            if (has("""\b(annual (fee|bill|premium|membership)|yearly|per year|once a year|every year|jährlich|anual|annuel|annuale)\b""")) return YEARLY
            if (has("""\b(monthly (bill|statement|payment|instal\w*|rent|premium|fee|charge)|every month|per month|each month|billing period|mensual|mensuel|mensile|mensal|monatlich)\b""")) return MONTHLY
            return null
        }

        /** The next one of a bill that comes back, when this one is dealt with. Null when it doesn't, or when the next is there already. */
        fun following(i: Letter, all: List<Letter>): Letter? {
            val r = i.repeats ?: return null; val due = i.due ?: return null
            val series = i.series ?: i.id
            if (all.any { (it.series ?: it.id) == series && it.id != i.id && (it.due ?: LocalDate.MIN).isAfter(due) }) return null
            val day = i.day ?: due.dayOfMonth
            return i.copy(id = java.util.UUID.randomUUID().toString(), due = r.next(due, day), done = false, added = System.currentTimeMillis(), day = day, series = series, page = null)
        }
    }
}
