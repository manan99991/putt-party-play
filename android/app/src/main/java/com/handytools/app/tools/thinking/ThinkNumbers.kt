package com.handytools.app.tools.thinking

import java.text.NumberFormat
import java.util.Locale

/**
 * The arithmetic in a decision, done exactly from the person's own numbers — the twin of iOS `ThinkNumbers.swift`
 * (10 Dec, on Manan's iPhone: "used Civic for 14000 or lease a new one for 299 a month" came back with the 14,000
 * car as the "lower upfront cost" and no totals). The model is never asked to add up; this does, and the answer
 * shows it as "The numbers". Pure and deterministic, so a JVM test holds it to the iPhone's output.
 */
object ThinkNumbers {
    data class Amount(val value: Double, val monthly: Boolean)

    // Groups: 1=number, 2=cents, 3=k, 4=currency words, 5=monthly, 6=non-money unit.
    private val amountRe = Regex(
        """(?:[\$£€₹]\s?)?(\d{1,3}(?:,\d{3})+|\d+)(?:\.(\d{1,2}))?\s*(k\b)?""" +
            """(\s*(?:dollars|bucks|usd|pounds|euros|rupees))?""" +
            """(\s*(?:(?:a|per|each|/)\s*(?:month|mo)\b|monthly|a month\b))?""" +
            """(\s*(?:miles?|mi\b|km\b|kms?\b|%|percent|years?|yrs?|months?|weeks?|days?|hours?|hrs?|minutes?|mins?|people|kids|times|x\b))?""",
        RegexOption.IGNORE_CASE
    )

    /** Every amount written, and whether it's per month. Miles, years, percentages and the like are not money. */
    fun amounts(text: String): List<Amount> {
        val out = ArrayList<Amount>()
        for (m in amountRe.findAll(text)) {
            val g = m.groups
            if (g[6] != null) continue                                   // 15000 miles, 3 years, 20%
            val numStr = g[1]?.value ?: continue
            var v = numStr.replace(",", "").toDoubleOrNull() ?: continue
            g[2]?.value?.let { c -> ("0.$c").toDoubleOrNull()?.let { v += it } }
            if (g[3] != null) v *= 1000                                  // 14k
            val monthly = g[5] != null
            val marked = m.value.any { it in "\$£€₹" } || g[4] != null
            // A bare small number with nothing saying it's money ("2 options", "1 car") isn't a price.
            if (!monthly && !marked && v < 100) continue
            out.add(Amount(v, monthly))
        }
        return out
    }

    private fun hasRe(text: String, pattern: String) =
        Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(text)

    /** "The numbers": a monthly cost against a one-off price — when they meet, and the totals over 3 and 5 years.
     *  Null when the words don't hold exactly that comparison. */
    fun compare(text: String): List<String>? {
        // A price paid over time (a mortgage, a loan, money down) isn't paid up front: these sums would mislead.
        if (hasRe(text, """\b(mortgage|loan|financ\w*|down ?payment|\d+\s?% down|deposit|interest|apr)\b""")) return null
        val a = amounts(text)
        val monthly = a.filter { it.monthly }
        val once = a.filter { !it.monthly }
        val m = monthly.singleOrNull()?.value ?: return null
        if (m <= 0) return null
        val price = once.maxByOrNull { it.value }?.value ?: return null
        if (price <= m * 2) return null
        val sym = text.firstOrNull { it in "\$£€₹" }?.toString() ?: ""
        fun money(v: Double): String {
            val f = NumberFormat.getNumberInstance(Locale.getDefault())
            f.maximumFractionDigits = if (v == Math.rint(v)) 0 else 2
            f.minimumFractionDigits = 0
            return sym + f.format(v)
        }
        val months = price / m
        val years = months / 12
        val yearsText = if (years < 1) "" else String.format(Locale.getDefault(), com.handytools.app.I18n.t(" (about %.1f years)"), years)
        val lines = ArrayList<String>()
        lines.add(com.handytools.app.I18n.f("%@ a month adds up to %@ after about %@ months.", money(m), money(price), Math.round(months)).dropLast(1) + yearsText + (if (com.handytools.app.I18n.lang in setOf("ja", "zh")) "。" else if (com.handytools.app.I18n.lang == "hi") "।" else "."))
        lines.add(com.handytools.app.I18n.f("Over 3 years %@ a month is %@; over 5 years, %@.", money(m), money(m * 36), money(m * 60)))
        lines.add(com.handytools.app.I18n.f("%@ is paid up front; %@ a month starts smaller and keeps going.", money(price), money(m)))
        val miles = yearlyMiles(text)
        if (miles != null && miles > 12000 && hasRe(text, """\blease""")) {
            val f = NumberFormat.getNumberInstance(Locale.getDefault())
            lines.add(com.handytools.app.I18n.f("Many leases allow 10,000–12,000 miles a year; at %@ you'd likely pay for extra miles — ask for the cap before signing.", f.format(miles.toLong())))
        }
        return lines
    }

    private val milesRe = Regex(
        """(\d{1,3}(?:,\d{3})+|\d+)\s*(k)?\s*(?:miles?|mi)\s*(?:a|per|each|/)\s*(year|yr|month|mo)""",
        RegexOption.IGNORE_CASE
    )

    /** "15000 miles a year", "15k miles per year", "1,200 miles a month" → miles a year. */
    fun yearlyMiles(text: String): Int? {
        val m = milesRe.find(text) ?: return null
        var v = m.groups[1]?.value?.replace(",", "")?.toIntOrNull() ?: return null
        if (m.groups[2] != null) v *= 1000
        if (m.groups[3]?.value?.lowercase()?.startsWith("mo") == true) v *= 12
        return v
    }

    /** A pro saying an option costs less up front when it's the one-off price beside a monthly one is wrong, left out. */
    fun wrongUpfront(point: String, option: String, others: List<String>): Boolean {
        val p = point.lowercase()
        if (!Regex("""\b(lower|less|smaller|cheaper)\b.*\b(up ?front|initial|to start|at the start)\b""")
                .containsMatchIn(p)) return false
        val price = amounts(option).firstOrNull { !it.monthly }?.value ?: return false
        return others.any { o -> amounts(o).any { it.monthly && it.value < price } }
    }
}
