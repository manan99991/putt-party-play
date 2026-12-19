package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Price Check's sums (the iPhone's PriceBrain / PriceMath / LabelDecode tests, ported). */
class PriceMathTest {
    private fun e(id: Int, name: String, price: Double, size: String) = PriceMath.Entry(id, name, price, size)

    @Test fun unitPriceComparesAcrossDifferentUnits() {
        val ranked = PriceMath.rank(listOf(e(1, "Jar", 3.0, "500 g"), e(2, "Tub", 5.0, "1 kg")))
        val best = ranked.first { it.bestValue }
        assertEquals("Tub", best.entry.name)
        assertEquals(16, best.savingsPct!!.toInt())
        assertEquals("per 100 g", best.label)
        assertEquals("Metric", PriceMath.rank(listOf(e(1, "US", 4.0, "16 oz"), e(2, "Metric", 4.0, "500 g"))).first { it.bestValue }.entry.name)
        // Not typed yet: never "best".
        assertTrue(PriceMath.rank(listOf(e(1, "", 0.0, "500 g"), e(2, "", 3.0, "1 kg"))).none { it.bestValue })
        assertEquals("add a size to compare", PriceMath.rank(listOf(e(1, "", 2.0, ""), e(2, "", 3.0, "1 kg")))[0].label)
    }

    @Test fun troyOunceForPreciousMetals() {
        assertTrue(PriceMath.looksPrecious(listOf("1 oz Sunshine Minting Gold Bar", "50 gram Gold Bar")))
        assertFalse(PriceMath.looksPrecious(listOf("Peanut butter", "Olive oil")))
        val bar1 = e(1, "1 oz Sunshine Gold Bar", 4039.99, "1 oz"); val bar50 = e(2, "50 gram Gold Bar", 6469.99, "50 g")
        val troy = PriceMath.rank(listOf(bar1, bar50), troyOunce = true).first { it.bestValue }
        assertEquals("50 gram Gold Bar", troy.entry.name)
        assertEquals(0, troy.savingsPct!!.toInt())
        assertTrue(PriceMath.aboutTheSame(troy.savingsPct))
        assertTrue(PriceMath.rank(listOf(bar1, bar50), troyOunce = false).first { it.bestValue }.savingsPct!! > 5)
    }

    @Test fun salePriceAndSplitTheBill() {
        val s = PriceMath.sale(100.0, listOf(30.0, 20.0))
        assertEquals(56.0, s.final, 0.001); assertEquals("30% then 20% is 44% off", "44", PriceMath.percent(s.realPercent))
        val t = PriceMath.sale(59.99, listOf(25.0, 0.0), 8.25)
        assertEquals(44.99, t.final - t.tax, 0.001); assertEquals(3.71, t.tax, 0.001)
        assertEquals("never below free", 0.0, PriceMath.sale(10.0, listOf(150.0)).final, 0.0)
        assertEquals("12.5", PriceMath.percent(12.5))
        val sp = PriceMath.split(100.0, 8.0, 20.0, 3, true)
        assertEquals(20.0, sp.tip, 0.0); assertEquals(128.0, sp.total, 0.0); assertEquals(43.0, sp.each, 0.0)
        assertTrue("rounding never leaves the bill short", sp.each * 3 >= sp.total); assertEquals(1.0, sp.extra, 0.001)
        assertEquals(38.34, PriceMath.split(100.0, 0.0, 15.0, 3, false).each, 0.001)
        assertEquals(22.0, PriceMath.split(100.0, 10.0, 20.0, 1, false, tipOnPreTax = false).tip, 0.0)
        assertEquals("Bill \$128.00 with 20% tip, split 3 ways: \$43.00 each.", PriceMath.splitText(sp, 3, 20.0) { "$" + String.format(java.util.Locale.US, "%.2f", it) })
    }

    @Test fun splitIsExactToTheCent() {
        assertEquals(0.55, PriceMath.split(1.10, 0.0, 0.0, 2, false).each, 0.0001)
        assertEquals(10.10, PriceMath.split(30.30, 0.0, 0.0, 3, false).each, 0.0001)
        assertEquals("an even \$10 isn't rounded up to \$11", 10.0, PriceMath.split(30.0, 0.0, 0.0, 3, true).each, 0.0001)
        var cents = 100
        while (cents <= 20000) {
            for (n in 2..8) {
                val s = PriceMath.split(cents / 100.0, 0.0, 0.0, n, false)
                val want = (cents + n - 1) / n
                assertEquals("$cents ÷ $n", want, Math.round(s.each * 100).toInt())
            }
            cents += 7
        }
    }

    @Test fun labelDecodeFlagsAndServingMath() {
        val r = PriceMath.decodeLabel("Ingredients: water, high fructose corn syrup, red 40. 6 servings per container. 150 calories per serving.")
        assertTrue(r.flags.any { it.note.contains("sugar") })
        assertTrue(r.flags.any { it.term.contains("red 40") })
        assertNotNull(r.servingNote)
        assertTrue(r.servingNote!!.contains("900"))
        assertTrue(PriceMath.decodeLabel("plain water").flags.isEmpty())
    }
}
