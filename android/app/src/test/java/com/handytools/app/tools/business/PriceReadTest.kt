package com.handytools.app.tools.business

import com.handytools.app.tools.ReadingOrder.Piece
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Price List's photo reader: the iPhone's own cases. */
class PriceReadTest {
    private fun p(s: String, bare: Boolean = false) = PriceRead.price(s, bare)?.value

    @Test fun pricesAreReadTheWayTheyArePrinted() {
        for ((s, v) in listOf("Faucet repair $120" to 120.0, "Boiler $1,250.00" to 1250.0, "Kessel 1.250,00 €" to 1250.0, "Chaudière 1 250,00 €" to 1250.0, "Café 2,50" to 2.5, "Coffee ........ 4" to 4.0, "$85/hr" to 85.0)) assertEquals(s, v, p(s)!!, 0.0)
        assertEquals("per hour", PriceRead.price("$85/hr", false)!!.unit); assertEquals("each", PriceRead.price("4.00 each", false)!!.unit)
        assertEquals(12.0, p("12", true)!!, 0.0); assertNull("a bare number isn't a price on a page that prints prices with cents", p("Room 12"))
        for (no in listOf("(630) 555-0100", "555 0100", "Open 9:30", "Since 1998", "Paper A4", "2025-12")) assertNull(no, p(no, true))
    }

    private fun line(s: String, x: Float, y: Float) = Piece(s, x, x + 0.1f, y, 0.03f)
    @Test fun aMenuWithoutCurrencySignsAndTwoSizes() {
        val whole = PriceRead.read(listOf(line("Soup", 0.1f, 0.1f), line("6", 0.8f, 0.101f), line("Pasta", 0.1f, 0.2f), line("14", 0.8f, 0.198f)))
        assertEquals(listOf("Soup" to 6.0, "Pasta" to 14.0), whole.items.map { it.name to it.price })
        val sizes = PriceRead.read(listOf(line("Latte", 0.1f, 0.1f), line("3.50", 0.6f, 0.1f), line("4.50", 0.8f, 0.1f), line("Total", 0.1f, 0.3f), line("8.00", 0.8f, 0.3f)))
        assertEquals("both sizes kept, the total left out", listOf("Latte" to 3.5, "Latte (2)" to 4.5), sizes.items.map { it.name to it.price })
    }

    @Test fun readingTheSamePhotoTwiceMakesNoCopies() {
        var n = 0; var l = emptyList<PriceList.Item>(); fun take(f: PriceRead.Found) { l = PriceRead.take(f, l) { "${n++}" } }
        take(PriceRead.Found("Faucet repair", 120.0)); take(PriceRead.Found("Labour", 85.0, "per hour")); take(PriceRead.Found("faucet  repair", 135.0))
        assertEquals(listOf(135.0, 85.0), l.map { it.price }); assertTrue(PriceRead.same(PriceRead.Found("Labour", 85.0, "per hour"), l)); assertFalse(PriceRead.same(PriceRead.Found("Labour", 90.0, "per hour"), l))
    }
}
