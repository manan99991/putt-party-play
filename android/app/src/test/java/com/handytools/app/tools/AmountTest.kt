package com.handytools.app.tools

import com.handytools.app.tools.business.Mileage
import com.handytools.app.tools.fitit.FitPlan
import com.handytools.app.tools.invoice.InvoiceLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

/** Numbers people type, read right in every region (the iPhone's AmountTests, same cases). */
class AmountTest {
    @Test fun typedAmounts() {
        for ((t, v) in listOf("1,200" to 1200.0, "1,234.56" to 1234.56, "1.234,56" to 1234.56, "12.50" to 12.5, "12,50" to 12.5, "$1,200.00" to 1200.0, "1,234,567" to 1_234_567.0, "0.125" to 0.125,
            "1.125" to 1.125, ".5" to 0.5, "85" to 85.0, "1 200" to 1200.0, "1250,50" to 1250.5)) assertEquals("$t in the US", v, Amount.parse(t, Locale.US) ?: -1.0, 0.0001)
        for ((t, v) in listOf("1.200" to 1200.0, "1.234,56" to 1234.56, "4,5" to 4.5, "1,125" to 1.125, "1.234.567" to 1_234_567.0)) assertEquals("$t in Germany", v, Amount.parse(t, Locale.GERMANY) ?: -1.0, 0.0001)
        assertEquals(123_456.5, Amount.parse("1,23,456.50", Locale("en", "IN"))!!, 0.001); assertEquals(120.0, Amount.parse("१२०", Locale("hi", "IN"))!!, 0.0)
        for (none in listOf("", "  ", ".", "abc", ",")) assertNull(none, Amount.parse(none, Locale.US))
    }
    @Test fun everyPlaceThatTakesANumberUsesIt() {
        val was = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals(1200.0, InvoiceLogic.number("1,200"), 0.0); assertEquals(1200.0, Mileage.number("1,200"), 0.0); assertEquals(1_200_000L, FitPlan.custom("1,200", false)); assertEquals(1_500_000L, FitPlan.custom("1,5", true))
        } finally { Locale.setDefault(was) }
    }
    @Test fun aPriceSurvivesTheBox() {
        for (l in listOf(Locale.US, Locale.GERMANY, Locale("en", "IN"), Locale.FRANCE, Locale("hi", "IN"), Locale.JAPAN)) for (v in listOf(12_345.67, 1_234_567.0, 0.99, 1200.0, 85.0, 1.125, 4.5))
            assertEquals("$v in $l: ${Amount.typed(v, l)}", v, Amount.parse(Amount.typed(v, l), l) ?: -1.0, 0.00001)
    }
}
