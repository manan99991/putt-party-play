package com.handytools.app.tools.billsplit

import java.text.NumberFormat
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Split the Bill (twin of iOS Engines/BillSplit.swift). Shared items split evenly between the people on them; tax and
 * tip shared in proportion to what each person had; the shares always add up to the bill to the cent.
 */
object BillSplit {
    /** `who[i]` is the set of people (indexes) on item i. An item nobody is on is shared by everyone. */
    fun shares(items: List<Double>, who: List<Set<Int>>, people: Int, tax: Double, tip: Double): List<Double> {
        if (people <= 0) return emptyList()
        val sub = DoubleArray(people)
        items.forEachIndexed { i, amt ->
            val on = (if (i < who.size) who[i] else emptySet()).filter { it in 0 until people }.toSet()
            val list = if (on.isEmpty()) (0 until people).toSet() else on
            for (p in list) sub[p] += amt / list.size
        }
        val itemsTotal = sub.sum()
        val extra = tax + tip
        val raw = DoubleArray(people) { p -> sub[p] + (if (itemsTotal > 0) extra * sub[p] / itemsTotal else extra / people) }
        // Round to cents and hand the leftover pennies to the largest remainders, so it adds up exactly.
        val total = ((items.sum() + extra) * 100).roundToLong()
        val cents = LongArray(people) { floor(raw[it] * 100).toLong() }
        var left = total - cents.sum()
        val order = raw.indices.sortedByDescending { raw[it] * 100 - cents[it] }
        var k = 0
        while (left > 0 && order.isNotEmpty()) { cents[order[k % order.size]] += 1; left -= 1; k += 1 }
        return cents.map { it / 100.0 }
    }

    /** What the receipt charged beyond its items, tax and tip: a discount (below zero) or a service charge. A dropped discount line had
     *  everyone together paying more than the bill. 0 when it adds up, when there's no total, or when the gap is so big that an item
     *  was probably misread (then [looksIncomplete]). */
    fun adjustment(items: List<Double>, tax: Double, tip: Double, total: Double?): Double =
        unlisted(items, tax, tip, total).let { if (kotlin.math.abs(it) <= 0.4 * items.sum()) it else 0.0 }
    /** True when the items read can't be the whole bill. */
    fun looksIncomplete(items: List<Double>, tax: Double, tip: Double, total: Double?): Boolean =
        unlisted(items, tax, tip, total) != 0.0 && adjustment(items, tax, tip, total) == 0.0
    private fun unlisted(items: List<Double>, tax: Double, tip: Double, total: Double?): Double {
        if (total == null || total <= 0 || items.isEmpty()) return 0.0
        val g = ((total - items.sum() - tax - tip) * 100).roundToLong() / 100.0
        // Some receipts print the total before a tip that is written in by hand.
        return if (kotlin.math.abs(g) < 0.02 || (tip > 0 && kotlin.math.abs(g + tip) < 0.02)) 0.0 else g
    }

    /** The money the receipt is in ("EUR"); empty: this phone's own. */
    var currency = ""
    fun money(v: Double): String {
        val f = NumberFormat.getCurrencyInstance(); f.maximumFractionDigits = 2
        val c = if (currency.isEmpty()) null else runCatching { java.util.Currency.getInstance(currency) }.getOrNull()
        if (c != null) { f.currency = c; val n = c.defaultFractionDigits.coerceIn(0, 2); f.minimumFractionDigits = n; f.maximumFractionDigits = n }
        return f.format(v)
    }

    /** The whole split in one message for the group chat. */
    fun group(people: List<String>, shares: List<Double>, place: String, plain: String, at: String, total: String): String =
        (listOf(if (place.isEmpty()) plain else at.replace("%@", place)) + people.zip(shares).map { (p, s) -> "$p: ${money(s)}" } + "$total: ${money(shares.sum())}").joinToString("\n")

    /** One person taken off the table: their things are shared by who's left on them, and everyone after moves up a place. */
    fun without(person: Int, who: List<Set<Int>>): List<Set<Int>> = who.map { w -> w.filter { it != person }.map { if (it > person) it - 1 else it }.toSet() }

    /** The message to send someone: their items and what they owe. `template` is "Hi %1$s, your share%2$s is %3$s." */
    fun message(name: String, owes: Double, items: List<String>, place: String, template: String, at: String): String {
        val what = if (items.isEmpty()) "" else " (" + items.take(4).joinToString(", ") + (if (items.size > 4) "…" else "") + ")"
        return String.format(template, name, if (place.isEmpty()) "" else " $at $place", money(owes)) + what
    }
}
