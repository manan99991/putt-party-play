package com.handytools.app.tools.receipts

import java.time.LocalDate

/**
 * A bill is something still to pay; a receipt is something already paid. Both are full of amounts, so a bill's own words come first (the
 * iPhone's ScanSmart rules): "amount due", "due date", "pay by", an account number, a billing period. What to pay is the sum by "amount due"
 * and the day is the one by "due", never the start of the billing period. Pure, unit-tested.
 */
object BillRules {
    data class Bill(val from: String, val amount: Double?, val due: LocalDate?, val account: String = "")

    private fun has(p: String, t: String) = Regex(p, RegexOption.IGNORE_CASE).containsMatchIn(t)
    private const val SUM = "\\b(total amount due|amount due|total due|balance due|new balance|amount payable|please pay|pay this amount|minimum payment)\\b"
    private const val DAY = "\\b(payment due( date| by| on)?|due date|due by|due on|date due|pay by|payment date|payable by|is due)\\b"
    /** What only a till prints: paid, by card or in cash. */
    private const val PAID = "\\b(change( due)?|tendered|approved|auth(orization)? code|cash|amount paid|paid in full|paid with|payment received|thank you for (shopping|your purchase))\\b|\\b(visa|mastercard|amex|debit|discover)\\b[^\\n]{0,12}\\d{4}\\b"

    fun isBill(text: String): Boolean {
        val due = has(DAY, text)
        // "Payment received" and a late fee stand on bills too, so a printed due date settles it, unless it was paid at a till.
        if (due) return !has("\\b(change due|tendered|auth(orization)? code|paid in full)\\b", text)
        return has(SUM, text) && has("\\b(account\\s*(no|number|#)|billing period|service period|statement date|invoice|e?bill\\b|meter)", text) && !has(PAID, text)
    }

    fun read(text: String, today: LocalDate = LocalDate.now()): Bill? {
        if (!isBill(text)) return null
        val money = Regex("(?:[$€£₹¥]\\s?)?-?\\d{1,3}(?:[,.]?\\d{3})*[.,]\\d{2}\\b")
        fun after(p: String, t: String = text): Sequence<String> = Regex(p, RegexOption.IGNORE_CASE).findAll(t).map { m -> t.substring(m.range.last + 1).take(90) }
        val plain = ReceiptMoney.plain(text); val dayFirst = PaperPlace.dayFirst(text)
        val sums = listOf("\\b(total amount due|amount due|total due|amount payable|pay this amount|please pay)\\b", "\\b(balance due|new balance)\\b", "\\bminimum payment\\b", "\\b(new charges|total charges)\\b")
        val amount = sums.firstNotNullOfOrNull { p -> after(p, plain).firstNotNullOfOrNull { rest -> money.find(rest)?.let { ReceiptRules.amount(it.value) } } }
        val due = after(DAY).firstNotNullOfOrNull { PaperDates.all(it, today, dayFirst).firstOrNull()?.day }
            ?: Regex("(?i)\\bdue\\b").findAll(text).firstNotNullOfOrNull { m -> PaperDates.all(text.substring(m.range.last + 1).take(60), today, dayFirst).firstOrNull()?.day }
        val from = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(8).firstOrNull { l ->
            l.count { it.isLetter() } >= 3 && l.length <= 40 && !has("\\d{3,}|@|www\\.|page \\d|^(dear|to|re|date|invoice|statement|account|bill)\\b", l) } ?: ""
        val account = Regex("(?i)\\baccount\\s*(?:no\\.?|number|#)?\\s*:?\\s*([0-9][0-9 -]{3,20}[0-9])").find(text)?.groupValues?.get(1).orEmpty()
        return Bill(from, amount, due, account)
    }
}
