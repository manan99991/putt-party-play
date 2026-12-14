package com.handytools.app.tools.receipts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import java.time.LocalDate
import org.junit.Test

/** Warranty & Receipts (the iPhone's ReceiptSearch / ReceiptScan / reminder tests, ported). */
class ReceiptVaultTest {
    private val day = LocalDate.of(2026, 11, 1)
    private fun r(id: Long, store: String, items: List<String>, months: Int = 0, ret: Int? = null, bought: LocalDate = day) =
        Receipt(id, store, "", ReceiptVault.ms(bought), months, "x.jpg", store + " " + items.joinToString(" "), items, ret, id)

    @Test fun fuzzySearchFindsTypoAndVagueWords() {
        val all = listOf(r(1, "Costco Wholesale", listOf("Samsung 55\" TV", "Rotisserie Chicken")), r(2, "Home Depot", listOf("DeWalt Cordless Drill", "Screws")))
        assertEquals("Costco Wholesale", ReceiptVault.rank(all, "cosco tv").first().merchant)
        assertEquals("Home Depot", ReceiptVault.rank(all, "the drill").first().merchant)
        assertTrue(ReceiptVault.rank(all, "airplane ticket").isEmpty())
        assertEquals(2, ReceiptVault.rank(all, "   ").size)
        assertEquals(1.0, ReceiptVault.sim("tv", "tv"), 0.0001)
        assertTrue(ReceiptVault.sim("cosco", "costco") > 0.6)
        assertEquals(0.0, ReceiptVault.sim("cat", "elephant"), 0.0)
    }

    @Test fun returnWindowIsReadOffTheReceipt() {
        assertEquals(30, ReceiptVault.guessReturnDays("RETURNS ACCEPTED WITHIN 30 DAYS WITH RECEIPT", null))
        assertEquals(30, ReceiptVault.guessReturnDays("30-Day Return Policy", null))
        assertEquals(14, ReceiptVault.guessReturnDays("Refund or exchange within 14 days of purchase", null))
        assertNull(ReceiptVault.guessReturnDays("Store hours 9-5, 7 days a week\nTOTAL 45.99", null))
        assertEquals(14, ReceiptVault.guessReturnDays("Return by 11/15/2026", day))
    }

    @Test fun theDateIsTheLatestNotInTheFuture() {
        val today = LocalDate.of(2026, 12, 14)
        assertEquals(LocalDate.of(2026, 11, 3), ReceiptVault.guessDate("Member since 01/02/2019\nDate: 11/03/2026 14:22\nTOTAL 9.99", today))
        assertEquals(LocalDate.of(2026, 12, 2), ReceiptVault.guessDate("2 Dec 2026\nReturn by 1 Jan 2027", today))
        assertEquals(LocalDate.of(2026, 3, 25), ReceiptVault.guessDate("25/03/2026", today))
        assertNull(ReceiptVault.guessDate("no date here", today))
    }

    @Test fun returnsAndWarrantiesAndTheirAlerts() {
        val today = LocalDate.of(2026, 11, 20)
        val tv = r(1, "Costco", listOf("TV"), months = 1, ret = 21)          // returns until 22 Nov, warranty until 1 Dec
        assertEquals(2, tv.daysLeftToReturn(today)); assertEquals(11, tv.daysLeftOnWarranty(today))
        assertEquals(listOf(ReceiptVault.Alert.RETURN_SOON), ReceiptVault.alertsFor(tv, today, 7, true, true))
        assertEquals(listOf(ReceiptVault.Alert.RETURN_LAST_DAY), ReceiptVault.alertsFor(tv, today.plusDays(2), 7, true, true))
        assertEquals(listOf(ReceiptVault.Alert.WARRANTY), ReceiptVault.alertsFor(tv, today.plusDays(4), 7, true, true))
        assertTrue("switched off: silent", ReceiptVault.alertsFor(tv, today, 7, true, false).isEmpty())
        val none = r(2, "Cafe", listOf("Coffee"))
        assertNull(none.warrantyEnds()); assertNull(none.daysLeftOnWarranty(today)); assertNull(none.returnBy())
        assertEquals(listOf(tv), ReceiptVault.returnsClosing(listOf(tv, none), 7, today))
        assertEquals(listOf(tv), ReceiptVault.expiring(listOf(tv, none), 45, today))
        assertEquals("last day to return", ReceiptVault.returnPhrase(0)); assertEquals("return window closed", ReceiptVault.returnPhrase(-1))
    }

    @Test fun itemsLeaveOutTotalsAndPayment() {
        assertEquals(listOf("DeWalt Drill", "Screws pack"), ReceiptVault.guessItems(listOf("DeWalt Drill", "Screws pack", "SUBTOTAL 10", "VISA 1234", "Thank you", "12")))
    }
}
