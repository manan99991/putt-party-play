package com.handytools.app.tools

import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * A number a person types: a price, a quantity, miles (the iPhone's Amount, same rules). Invoices, the price list, miles, the
 * inventory, the exchange rate and size limits each had their own reader, and "1,200" came out as 1.20.
 */
object Amount {
    /** The number as a person would type it here, every digit kept: 12345.67 → "12345.67" (or "12345,67"). */
    fun typed(v: Double, locale: Locale = Locale.getDefault()): String =
        java.text.DecimalFormat("0.####", DecimalFormatSymbols.getInstance(locale)).format(v)

    /** Null when there's no number in it. With both marks, the last one is the decimal mark. One mark followed by exactly three
     *  digits is read the way this phone's region writes numbers ("1,200" is twelve hundred in the US, 1.2 in Germany). */
    fun parse(text: String, locale: Locale = Locale.getDefault()): Double? {
        // Digits of any script, then only digits and the two marks.
        val plain = text.mapNotNull { c -> Character.digit(c, 10).takeIf { it >= 0 && c.isDigit() }?.let { '0' + it } ?: c.takeIf { it == '.' || it == ',' } }.joinToString("")
        val s = plain.trim('.', ',')
        if (s.isEmpty()) return null
        val marks = s.filter { it == '.' || it == ',' }
        if (marks.isEmpty()) return if (plain[0] == '.' || plain[0] == ',') "0.$s".toDoubleOrNull() else s.toDoubleOrNull()       // ".5" is a half
        val at = s.indexOfLast { it == '.' || it == ',' }
        val head = s.substring(0, at).filter { it.isDigit() }; val tail = s.substring(at + 1)
        val decimal = when {
            marks.toSet().size == 2 -> true
            marks.length > 1 -> false                              // 1,234,567
            tail.length != 3 || head == "0" -> true                // 4,50   0,125
            else -> s[at] == DecimalFormatSymbols.getInstance(locale).decimalSeparator
        }
        return (if (decimal) "$head.$tail" else head + tail).toDoubleOrNull()
    }
}
