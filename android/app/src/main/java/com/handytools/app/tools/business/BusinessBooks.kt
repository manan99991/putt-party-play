package com.handytools.app.tools.business

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Business miles and the price list (the iPhone's BusinessBooks): pure rules, so a JVM test holds them. Money content is
 * general guidance only — the estimate says so, and the rate is the published IRS one.
 */
object Mileage {
    enum class Purpose(val title: String) { BUSINESS("Business"), MEDICAL("Medical"), CHARITY("Charity") }

    data class Trip(
        val id: String, val date: Long, val from: String, val to: String, val why: String, val miles: Double,
        val roundTrip: Boolean = false, val purpose: Purpose = Purpose.BUSINESS,
        /** Typed in kilometres: kept as typed, so 12 km never comes back as 12.1. */ val km: Double? = null,
    ) {
        /** The distance that counts: there and back when it's a round trip. */
        val counted: Double get() = round1(if (roundTrip) miles * 2 else miles)
        fun distance(inKm: Boolean): Double = if (inKm) round1((km ?: (miles * PER_MILE)) * (if (roundTrip) 2 else 1)) else counted
        /** One way, in the unit on screen, as a person would type it. */
        fun typed(inKm: Boolean): String = com.handytools.app.tools.Amount.typed(if (inKm) km ?: round1(miles * PER_MILE) else if (km == null) miles else round1(miles))
    }

    const val PER_MILE = 1.609344

    /** Kilometres or miles, and a rate of the person's own where the IRS one means nothing (the iPhone's Rule). Without a rate
     *  of their own, kilometres show no estimate rather than a wrong one. */
    data class Rule(val km: Boolean = false, val own: Double? = null, val sign: String = "$") {
        fun rate(t: Trip): Double = own ?: if (km) 0.0 else Mileage.rate(t.purpose, t.date)
        val unit: String get() = if (km) "km" else "mi"
        val money: String get() = if (own == null) "$" else sign
        companion object { fun usual(country: String = Locale.getDefault().country) = country.uppercase().ifEmpty { "US" } !in setOf("US", "GB", "LR", "MM") }
    }

    /** The years with drives in them, newest first; this year always. */
    fun years(trips: List<Trip>, now: Long = System.currentTimeMillis()): List<Int> = (trips.map { ymd(it.date) / 10000 } + ymd(now) / 10000).distinct().sortedDescending()

    /**
     * IRS standard mileage rates in dollars a mile from the day each applies (irs.gov): 2025 business 70¢, medical 21¢;
     * 2026 business 72.5¢, medical 20.5¢ (IR-2025-128), raised from 1 July 2026 to 76¢ and 23.5¢ (Internal Revenue
     * Bulletin 2026-29). Charity is 14¢ by law. A date after the newest known uses the newest.
     */
    private data class Period(val y: Int, val m: Int, val d: Int, val rates: Map<Purpose, Double>) { val key get() = y * 10000 + m * 100 + d }
    private val periods = listOf(
        Period(2025, 1, 1, mapOf(Purpose.BUSINESS to 0.70, Purpose.MEDICAL to 0.21, Purpose.CHARITY to 0.14)),
        Period(2026, 1, 1, mapOf(Purpose.BUSINESS to 0.725, Purpose.MEDICAL to 0.205, Purpose.CHARITY to 0.14)),
        Period(2026, 7, 1, mapOf(Purpose.BUSINESS to 0.76, Purpose.MEDICAL to 0.235, Purpose.CHARITY to 0.14)),
    )

    private fun ymd(t: Long): Int { val c = Calendar.getInstance().apply { timeInMillis = t }; return c.get(Calendar.YEAR) * 10000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH) }

    /** The rate for a drive on [date]. */
    fun rate(p: Purpose, date: Long): Double = (periods.lastOrNull { it.key <= ymd(date) } ?: periods[0]).rates[p] ?: 0.0

    /** The rate in force at the end of [year] (the newest known for it), and the year it's from. */
    fun rate(p: Purpose, year: Int): Pair<Double, Int> {
        val known = periods.map { it.y }
        val y = if (year in known) year else known.filter { it <= year }.maxOrNull() ?: known.max()
        return (periods.last { it.y == y }.rates[p] ?: 0.0) to y
    }

    /** True when the rate changed during [year] (2026: 1 July). */
    fun changedMidYear(year: Int) = periods.any { it.y == year && it.m > 1 }

    fun round1(v: Double) = (v * 10).roundToLong() / 10.0
    fun round2(v: Double) = (v * 100).roundToLong() / 100.0

    data class Totals(val miles: Map<Purpose, Double>, val estimate: Double, val trips: Int) { val total get() = round1(miles.values.sum()) }

    private fun same(a: Long, b: Long, field: Int): Boolean {
        val x = Calendar.getInstance().apply { timeInMillis = a }; val y = Calendar.getInstance().apply { timeInMillis = b }
        return x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && (field == Calendar.YEAR || x.get(field) == y.get(field))
    }

    /** Miles by purpose and the rough deduction for the trips in the month ([Calendar.MONTH]) or year of [day]. */
    fun totals(trips: List<Trip>, field: Int, day: Long, rule: Rule = Rule()): Totals {
        val miles = mutableMapOf<Purpose, Double>(); var est = 0.0; var n = 0
        trips.filter { same(it.date, day, field) }.forEach { t ->
            val far = t.distance(rule.km); n++; miles[t.purpose] = round1((miles[t.purpose] ?: 0.0) + far); est += far * rule.rate(t)
        }
        return Totals(miles, round2(est), n)
    }

    /** The places and reasons used before, most used first — one tap fills them in again. */
    fun usual(trips: List<Trip>, limit: Int = 4): List<Trip> =
        trips.groupBy { "${it.from.lowercase()}→${it.to.lowercase()}→${it.why.lowercase()}" }.values
            .sortedWith(compareByDescending<List<Trip>> { it.size }.thenByDescending { g -> g.maxOf { it.date } })
            .take(limit).map { g -> g.maxBy { it.date } }

    /** "12.4", "12,4 mi" → 12.4; nothing usable → 0. */
    fun number(s: String): Double = com.handytools.app.tools.Amount.parse(s) ?: 0.0

    private fun cell(s: String) = if (s.any { it in ",\"\n" }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    /** The spreadsheet an accountant opens in Excel, Sheets or Numbers: one row a trip, then the totals. */
    fun csv(trips: List<Trip>, rule: Rule = Rule()): String {
        val rows = mutableListOf(listOf("Date", "From", "To", "Purpose", "Why", "Round trip", if (rule.km) "Kilometers" else "Miles", cell("Rate (${rule.money}/${if (rule.km) "km" else "mile"})"), cell("Estimate (${rule.money})")).joinToString(","))
        var miles = 0.0; var est = 0.0
        trips.sortedBy { it.date }.forEach { t ->
            val r = rule.rate(t); val far = t.distance(rule.km); val e = round2(far * r)
            miles += far; est += e
            val c = GregorianCalendar().apply { timeInMillis = t.date }
            val day = String.format(Locale.US, "%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
            rows += listOf(day, cell(t.from), cell(t.to), t.purpose.title, cell(t.why), if (t.roundTrip) "Yes" else "No",
                String.format(Locale.US, "%.1f", far), String.format(Locale.US, "%.3f", r), String.format(Locale.US, "%.2f", e)).joinToString(",")
        }
        rows += listOf("Total", "", "", "", "", "", String.format(Locale.US, "%.1f", round1(miles)), "", String.format(Locale.US, "%.2f", round2(est))).joinToString(",")
        return rows.joinToString("\n") + "\n"
    }

    /** "42.5", "12": the miles as a person writes them ("%g" made 42.5000 of it). */
    fun plain(miles: Double): String = java.math.BigDecimal(miles).setScale(1, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    fun fileName(year: Int) = "Mileage $year.csv"
}

object PriceList {
    data class Item(val id: String, val name: String, val price: Double, val unit: String = "",
                    /** "Repairs", "Drinks": the heading it stands under. */ val group: String? = null) {
        val label: String get() = if (unit.isBlank()) name else "$name (${unit.trim()})"
    }

    val units = listOf("each", "per hour", "per day", "per visit", "per item", "per sq ft", "per m²", "per mile")

    /** "$1,250.00" — the symbol people already use on their invoices. */
    fun money(v: Double, symbol: String): String = symbol + String.format(Locale.US, "%,.2f", v)

    /** One line on the invoice for a list item: its label, 1, its price. */
    fun invoiceLine(i: Item): Triple<String, String, String> = Triple(i.label, "1", String.format(Locale.US, "%.2f", i.price))
}
