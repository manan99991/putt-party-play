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

    fun money(v: Double): String = NumberFormat.getCurrencyInstance().apply { maximumFractionDigits = 2 }.format(v)

    /** The message to send someone: their items and what they owe. `template` is "Hi %1$s, your share%2$s is %3$s." */
    fun message(name: String, owes: Double, items: List<String>, place: String, template: String, at: String): String {
        val what = if (items.isEmpty()) "" else " (" + items.take(4).joinToString(", ") + (if (items.size > 4) "…" else "") + ")"
        return String.format(template, name, if (place.isEmpty()) "" else " $at $place", money(owes)) + what
    }
}
