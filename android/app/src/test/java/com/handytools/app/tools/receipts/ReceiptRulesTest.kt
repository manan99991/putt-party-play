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
}
