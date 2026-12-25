package com.handytools.app.tools.sorted

import java.util.Date
import java.util.Locale
import java.util.regex.Pattern

/** Pulls the key date and amount out of a scanned everyday document, and makes a plain summary.
 *  Pure on-device text work — no model needed, so it runs on every phone. */
object SortedEngine {

    fun parse(text: String, today: java.time.LocalDate = java.time.LocalDate.now()): Parsed {
        // A bill's labelled lines win: the day by "due" and the sum by "amount due", not the soonest day or the biggest number on the page.
        val bill = com.handytools.app.tools.receipts.BillRules.read(text, today)
        val due = bill?.due?.let { Date.from(it.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()) } ?: keyDate(text, today)
        val sign = Regex("[$£€₹]").find(text)?.value.orEmpty()
        val amount = bill?.amount?.let { sign + String.format(Locale.US, "%,.2f", it) } ?: amount(text)
        val summary = when {
            due != null && amount != null -> "Looks like something to pay by the date below — check the amount and the deadline."
            due != null -> "There's a date on this — add it to your calendar below."
            else -> "Pulled the key details from the scan."
        }
        return Parsed(if (bill != null) "Bill" else guessKind(text), if (bill != null && bill.from.isNotEmpty()) bill.from else titleGuess(text), amount, due, summary)
    }

    private val amountRe = Pattern.compile("[\\$£€]\\s?\\d[\\d,]*(?:\\.\\d{2})?")
    fun amount(text: String): String? {
        val m = amountRe.matcher(text)
        var best: String? = null
        var bestVal = -1.0
        while (m.find()) {
            val s = m.group()
            val v = s.filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 0.0
            if (v > bestVal) { bestVal = v; best = s }
        }
        return best
    }

    /** The day the paper is about, with its time when one is printed beside it: see [com.handytools.app.tools.receipts.PaperDates.key]. */
    fun keyDate(text: String, today: java.time.LocalDate = java.time.LocalDate.now()): Date? = com.handytools.app.tools.receipts.PaperDates.key(text, today)
        ?.let { f -> Date.from(f.day.atTime(f.time ?: java.time.LocalTime.MIDNIGHT).atZone(java.time.ZoneId.systemDefault()).toInstant()) }

    fun guessKind(text: String): String {
        val t = text.lowercase()
        // Whole-word match, so "sign" no longer fires on "design"/"assignment"/"signature" and
        // "form" no longer fires on "information"/"platform".
        fun has(vararg words: String) = words.any { w -> Regex("\\b${Regex.escape(w)}\\b").containsMatchIn(t) }
        return when {
            has("appointment", "appt", "visit", "booking") -> "Appointment"
            has("invoice", "amount due", "balance due", "payment due", "bill") -> "Bill"
            has("receipt", "subtotal", "total") -> "Receipt"
            has("renew", "renewal", "expires", "expiry", "notice") -> "Notice"
            has("form", "application", "signature", "please sign") -> "Form"
            else -> "Document"
        }
    }

    fun titleGuess(text: String): String =
        text.split("\n").map { it.trim() }.firstOrNull { it.length > 2 } ?: "Scanned document"

    private val urlRe = Pattern.compile("https?://[^\\s]+")

    /** The real destination host of the first link in a bill — so a payment link's true biller is shown. Null if none. */
    fun payLinkHost(text: String): String? {
        val m = urlRe.matcher(text)
        while (m.find()) {
            val host = com.handytools.app.tools.power.LinkCleaner.host(m.group().trimEnd('.', ',', ')', ']'))
            if (host != null) return host
        }
        return null
    }

    /** A caution line when a bill carries a link to pay, naming where it really goes. Null when there's no link. */
    fun payCaution(text: String): String? {
        val host = payLinkHost(text) ?: return null
        return com.handytools.app.I18n.f("This links to %@ — before you pay, check it's your real biller, not a lookalike.", host)
    }
}
