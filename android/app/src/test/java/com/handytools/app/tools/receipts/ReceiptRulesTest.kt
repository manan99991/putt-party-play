package com.handytools.app.tools.receipts

import org.junit.Assert.assertEquals
import org.junit.Test

/** Receipts as the camera reads them: the total, never the cash handed over. */
class ReceiptRulesTest {
    @Test fun cashIsNotTheTotal() {
        val r = ReceiptRules.read("HOME MASTER HARDWARE\nSubtotal : 15.90\nTotal Amt Rounded 15.90\nPayment 50.00\nChange Due : 34.10")
        assertEquals("HOME MASTER HARDWARE", r.merchant); assertEquals(15.90, r.total!!, 0.001)
    }
    @Test fun labelsThenAmounts() {
        val r = ReceiptRules.read("SANYU STATIONERY SHOP\nTOTAL SALES INCLUSIVE GST @6%\nDISCOUNT\nTOTAL\nROUND ADJ\nFINAL TOTAL\n14.90\n0.00\n14.90\n0.00\n14.90\nCASH\nCHANGE\n20.00\n5.10")
        assertEquals(14.90, r.total!!, 0.001)
    }
    @Test fun roundedTotalWins() {
        val r = ReceiptRules.read("ARAWAK\nTOTAL SALES INCL. GST\n48.93\nROUNDING ADJUSTMENT\n0.02\nTOTAL AFTER ROUNDING\n48.95\nVISA\n48.95")
        assertEquals(48.95, r.total!!, 0.001)
    }
    @Test fun itemsTaxAndTipForSplitTheBill() {
        val r = ReceiptRules.read("JOE'S DINER\n2 Burger  9.00  18.00\nCaesar Salad  10.50\nFries  6.00\nSubtotal  34.50\nSales Tax 8%  2.76\nTip  6.00\nTotal  43.26\nVISA  43.26")
        assertEquals(listOf("Burger" to 18.0, "Caesar Salad" to 10.5, "Fries" to 6.0), r.items)
        assertEquals(2.76, r.tax!!, 0.001); assertEquals(6.0, r.tip!!, 0.001); assertEquals(43.26, r.total!!, 0.001)
    }
    @Test fun aHeadingWithoutAPriceDoesntMoveThePrices() {
        val plain = "CORNER CAFE\nBurger\nSalad\nTax\nDiscount\nTotal\n12.00\n10.00\n1.80\n-3.00\n20.80"
        val r = ReceiptRules.read(plain); assertEquals(20.80, r.total!!, 0.001); assertEquals(1.80, r.tax!!, 0.001); assertEquals(listOf("Burger" to 12.0, "Salad" to 10.0), r.items)
        assertEquals("nothing gained, so it's left as the reader gave it", plain, ReceiptRules.best(plain, "x"))
    }
    @Test fun rowsComeFromWhereTheWordsStand() {
        val b = ReceiptRows.Bit("Burger", 50f, 100f, 20f)
        val t = ReceiptRows.rows(listOf(b, b.copy(text = "Harbour Grill", y = 20f), b.copy(text = "Salad", y = 140f), b.copy(text = "Total", y = 180f), b.copy(text = "Thank you", y = 220f), b.copy(text = "12.00", x = 400f, y = 104f), b.copy(text = "10.00", x = 400f, y = 137f), b.copy(text = "22.00", x = 400f, y = 183f)))
        assertEquals("Harbour Grill\nBurger  12.00\nSalad  10.00\nTotal  22.00\nThank you", t)
        assertEquals("the reading that adds up is taken", t, ReceiptRules.best("Harbour Grill\nBurger 2.00\nTotal 22.00", t))
    }
}
