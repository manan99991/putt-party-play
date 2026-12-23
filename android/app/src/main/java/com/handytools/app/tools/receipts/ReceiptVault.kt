package com.handytools.app.tools.receipts

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min

/**
 * One stored receipt (the iPhone's Receipt). The picture is a file; everything else was read once and kept, so search
 * is instant and works offline. `warrantyMonths` 0 = no warranty tracked; `returnDays` null = no return window.
 */
data class Receipt(
    val id: Long,
    val merchant: String,
    val total: String,
    val purchaseMs: Long,
    val warrantyMonths: Int,
    val imagePath: String,
    val rawText: String = "",
    val items: List<String> = emptyList(),
    val returnDays: Int? = null,
    val addedMs: Long = id,
) {
    val warrantyEndMs: Long
        get() = Calendar.getInstance().apply { timeInMillis = purchaseMs; add(Calendar.MONTH, warrantyMonths) }.timeInMillis

    fun warrantyEnds(zone: ZoneId = ZoneId.systemDefault()): LocalDate? =
        if (warrantyMonths <= 0) null else Instant.ofEpochMilli(purchaseMs).atZone(zone).toLocalDate().plusMonths(warrantyMonths.toLong())

    /** Last day to return it: the purchase day + the store's return window. */
    fun returnBy(zone: ZoneId = ZoneId.systemDefault()): LocalDate? {
        val d = returnDays ?: return null
        if (d <= 0) return null
        return Instant.ofEpochMilli(purchaseMs).atZone(zone).toLocalDate().plusDays(d.toLong())
    }

    fun daysLeftToReturn(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Int? =
        returnBy(zone)?.let { ChronoUnit.DAYS.between(today, it).toInt() }

    fun daysLeftOnWarranty(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Int? =
        warrantyEnds(zone)?.let { ChronoUnit.DAYS.between(today, it).toInt() }
}

/** Reading a receipt's text, searching loosely, and when to remind (the iPhone's ReceiptScan / ReceiptSearch / reminders). Pure. */
object ReceiptVault {
    // Reading

    /**
     * The store's return window from its small print: "returns within 30 days", "30-day return policy", "refund or
     * exchange within 14 days", or "return by 12/15/2026" (counted from the purchase day). Null when it doesn't say.
     */
    fun guessReturnDays(text: String, purchase: LocalDate?, today: LocalDate = LocalDate.now()): Int? {
        val t = text.lowercase().replace("\n", " ")
        val patterns = listOf(
            """(\d{1,3})[\s-]*day[s]?\s+(?:money[\s-]*back\s+)?(?:return|refund|exchange)""",
            """(?:return|refund|exchange)[a-z\s,/&]{0,40}?within\s+(\d{1,3})\s+day""",
            """(?:return|refund|exchange)[a-z\s,/&]{0,40}?(\d{1,3})\s+day""",
        )
        for (p in patterns) {
            val n = Regex(p).find(t)?.groupValues?.get(1)?.toIntOrNull() ?: continue
            if (n in 1..365) return n
        }
        val m = Regex("""(?:return(?:s)?\s+(?:by|before|until|accepted\s+until)|return\s+deadline:?)\s+(.{4,30})""").find(t) ?: return null
        val whenDay = dates(m.groupValues[1], today).firstOrNull() ?: return null
        val days = ChronoUnit.DAYS.between(purchase ?: today, whenDay).toInt()
        return if (days in 1..365) days else null
    }

    private val counts = mapOf("one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "ten" to 10)
    /** "2 YEAR MANUFACTURER WARRANTY", "Warranty: 24 months", "limited warranty 90 days" in months; null when the paper names no length (the iPhone's rule). */
    fun guessWarrantyMonths(text: String): Int? {
        val t = text.lowercase().replace("\n", " "); val n = "(\\d{1,3}|one|two|three|four|five|ten)"
        for (p in listOf("\\b$n[\\s-]*(year|yr|month|mo|day)s?\\b[a-z\\s,&'-]{0,40}\\b(?:warranty|guarantee)", "\\b(?:warranty|guarantee)\\b[a-z\\s,:&'-]{0,30}?\\b$n[\\s-]*(year|yr|month|mo|day)s?\\b")) {
            val m = Regex(p).find(t) ?: continue
            val v = m.groupValues[1].toIntOrNull() ?: counts[m.groupValues[1]] ?: continue
            val k = when (m.groupValues[2][0]) { 'y' -> v * 12; 'm' -> v; else -> Math.round(v / 30.0).toInt() }
            if (k in 1..300) return k
        }
        return null
    }

    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val dateRe = Regex(
        """(?i)\b(\d{4})-(\d{1,2})-(\d{1,2})\b""" +
            """|\b(\d{1,2})[/.\-](\d{1,2})[/.\-](\d{2,4})\b""" +
            """|\b(\d{1,2})(?:st|nd|rd|th)?\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.?,?\s+(\d{4})\b""" +
            """|\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.?\s+(\d{1,2})(?:st|nd|rd|th)?,?\s+(\d{4})\b"""
    )

    /** Every date written in [text]. "05/06/2026" is read month first, unless that can't be a date. */
    fun dates(text: String, today: LocalDate = LocalDate.now()): List<LocalDate> = dateRe.findAll(PaperDates.mended(text)).mapNotNull { m ->
        val g = m.groupValues
        runCatching {
            when {
                g[1].isNotEmpty() -> LocalDate.of(g[1].toInt(), g[2].toInt(), g[3].toInt())
                g[4].isNotEmpty() -> {
                    var y = g[6].toInt(); if (y < 100) y += 2000
                    val a = g[4].toInt(); val b = g[5].toInt()
                    if (a <= 12) LocalDate.of(y, a, b) else LocalDate.of(y, b, a)
                }
                g[7].isNotEmpty() -> LocalDate.of(g[9].toInt(), months.indexOf(g[8].lowercase().take(3)) + 1, g[7].toInt())
                else -> LocalDate.of(g[12].toInt(), months.indexOf(g[10].lowercase().take(3)) + 1, g[11].toInt())
            }
        }.getOrNull()
    }.toList()

    /** The purchase day: the latest date on the receipt that isn't in the future. */
    fun guessDate(text: String, today: LocalDate = LocalDate.now()): LocalDate? =
        dates(text, today).filter { !it.isAfter(today.plusDays(1)) && it.year >= 1990 }.maxOrNull()

    /** What was bought, for search and the claim pack: the lines with a price of their own (an address or a phone number isn't one). */
    fun items(text: String): List<String> = ReceiptRules.read(text).items.map { it.first }.filter { n -> n.count { it.isLetter() } >= 3 }.take(12).ifEmpty { guessItems(text.lines().map { it.trim() }.filter { it.isNotEmpty() }) }
    fun guessItems(lines: List<String>): List<String> = lines.filter { l ->
        val low = l.lowercase()
        l.count { it.isLetter() } >= 3 && listOf("total", "subtotal", "tax", "change", "cash", "visa", "mastercard", "balance", "receipt", "thank").none { low.contains(it) }
    }.take(8)

    // Searching

    private val stop = setOf("the", "a", "an", "of", "for", "my", "to", "and", "is", "it", "that", "this", "with", "in", "on")

    fun normalize(s: String): String = s.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").split(' ').filter { it.isNotEmpty() }.joinToString(" ")
    private fun tokens(s: String) = normalize(s).split(' ').filter { it.length >= 2 }

    fun levenshtein(a: String, b: String): Int {
        if (a.isEmpty()) return b.length; if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }; var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) cur[j] = if (a[i - 1] == b[j - 1]) prev[j - 1] else min(prev[j - 1], min(prev[j], cur[j - 1])) + 1
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    /** Similarity of two words, 0…1: exact or containment scores high; otherwise an edit-distance ratio, weak ones zeroed. */
    fun sim(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.length >= 3 && b.contains(a)) return 0.95
        if (b.length >= 3 && a.contains(b)) return 0.9
        val ratio = 1 - levenshtein(a, b).toDouble() / max(a.length, b.length)
        return if (ratio >= 0.6) ratio else 0.0
    }

    /** 0…1 match of a query against a receipt; the store name counts most, then items, then the rest of its words. */
    fun score(query: String, store: String, items: List<String>, rawText: String): Double {
        val q = tokens(query).filter { it !in stop }
        if (q.isEmpty()) return 0.0
        val st = tokens(store).toSet(); val it2 = items.flatMap { tokens(it) }.toSet(); val raw = tokens(rawText).toSet()
        fun best(w: String, s: Set<String>) = s.maxOfOrNull { sim(w, it) } ?: 0.0
        return q.sumOf { w -> maxOf(best(w, st), best(w, it2) * 0.92, best(w, raw) * 0.85) } / q.size
    }

    /** Forgiving search: "cosco tv" finds the Costco television. Empty query = newest first. */
    fun rank(receipts: List<Receipt>, query: String): List<Receipt> {
        if (normalize(query).isEmpty()) return receipts.sortedByDescending { it.addedMs }
        return receipts.map { it to score(query, it.merchant, it.items, it.rawText) }.filter { it.second >= 0.5 }
            .sortedWith(compareByDescending<Pair<Receipt, Double>> { it.second }.thenByDescending { it.first.addedMs }).map { it.first }
    }

    // Lists and alerts

    fun returnsClosing(list: List<Receipt>, within: Int, today: LocalDate = LocalDate.now()): List<Receipt> =
        list.filter { r -> r.daysLeftToReturn(today)?.let { it in 0..within } == true }.sortedBy { it.daysLeftToReturn(today) }

    fun expiring(list: List<Receipt>, within: Int, today: LocalDate = LocalDate.now()): List<Receipt> =
        list.filter { r -> r.daysLeftOnWarranty(today)?.let { it in 0..within } == true }.sortedBy { it.daysLeftOnWarranty(today) }

    val leadChoices = listOf(7, 14, 30)

    enum class Alert { WARRANTY, RETURN_SOON, RETURN_LAST_DAY }

    /**
     * What a receipt should say today: its warranty ends in [lead] days; its return window closes in 2 days; or today is
     * the last day to return it. The daily check posts these.
     */
    fun alertsFor(r: Receipt, today: LocalDate, lead: Int, warrantyOn: Boolean, returnsOn: Boolean): List<Alert> {
        val out = mutableListOf<Alert>()
        if (warrantyOn && r.daysLeftOnWarranty(today) == lead) out += Alert.WARRANTY
        if (returnsOn) when (r.daysLeftToReturn(today)) { 2 -> out += Alert.RETURN_SOON; 0 -> out += Alert.RETURN_LAST_DAY }
        return out
    }

    fun returnPhrase(d: Int?): String = when {
        d == null -> ""
        d < 0 -> "return window closed"
        d == 0 -> "last day to return"
        d == 1 -> "1 day to return"
        else -> "%d days to return"
    }

    fun warrantyPhrase(d: Int?): String = when {
        d == null -> ""
        d == 0 -> "ends today"
        d == 1 -> "1 day left"
        else -> "%d days left"
    }

    /** The receipt's day as LocalDate (for the pickers). */
    fun day(ms: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    fun ms(d: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Long = d.atStartOfDay(zone).toInstant().toEpochMilli() + 12 * 3_600_000L
}
