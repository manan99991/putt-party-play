package com.handytools.app.tools.billsplit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToLong

/** The iPhone's BillSplitTests. */
class BillSplitTest {
    @Test fun eachPaysForWhatTheyHadPlusTheirShareOfTaxAndTip() {
        // Ana had the 20 burger, Ben the 10 salad, both shared the 6 fries. Tax 3, tip 6.
        val s = BillSplit.shares(listOf(20.0, 10.0, 6.0), listOf(setOf(0), setOf(1), setOf(0, 1)), 2, 3.0, 6.0)
        assertEquals(28.75, s[0], 0.001)
        assertEquals(16.25, s[1], 0.001)
        assertEquals(45.0, s.sum(), 0.001)
    }
    @Test fun penniesAlwaysAddUp() {
        val s = BillSplit.shares(listOf(10.0), listOf(setOf(0, 1, 2)), 3, 0.0, 0.0)
        assertEquals(10.0, s.sum(), 0.0001)
        assertEquals(setOf(333L, 334L), s.map { (it * 100).roundToLong() }.toSet())
    }
    @Test fun anItemNobodyTookIsShared() = assertEquals(listOf(16.0, 4.0), BillSplit.shares(listOf(12.0, 8.0), listOf(setOf(0), emptySet()), 2, 0.0, 0.0))
    @Test fun noPeopleNoShares() = assertTrue(BillSplit.shares(listOf(5.0), listOf(setOf(0)), 0, 0.0, 0.0).isEmpty())
    @Test fun theMessageNamesThePlaceAndItems() {
        val m = BillSplit.message("Ana", 12.5, listOf("Burger", "Fries"), "Joe's", "Hi %1\$s, your share%2\$s is %3\$s.", "at")
        assertTrue(m, m.startsWith("Hi Ana, your share at Joe's is ") && m.endsWith("(Burger, Fries)"))
    }
    /** A discount or a service charge printed on the receipt is shared too, so everyone together pays the bill. */
    @Test fun aDiscountIsSharedOut() {
        val off = BillSplit.adjustment(listOf(20.0, 30.0), 4.05, 0.0, 49.05); assertEquals(-5.0, off, 0.001)
        val s = BillSplit.shares(listOf(20.0, 30.0), listOf(setOf(0), setOf(1)), 2, 4.05 + off, 0.0)
        assertEquals(49.05, s.sum(), 0.001); assertEquals(19.62, s[0], 0.011); assertEquals(29.43, s[1], 0.011)
    }
    @Test fun aBillThatAddsUpOrIsMisreadIsLeftAlone() {
        assertEquals(0.0, BillSplit.adjustment(listOf(20.0, 30.0), 4.0, 0.0, 54.0), 0.0); assertEquals("total printed before the tip", 0.0, BillSplit.adjustment(listOf(20.0, 30.0), 4.0, 9.0, 54.0), 0.0)
        assertEquals(0.0, BillSplit.adjustment(listOf(20.0, 30.0), 4.0, 0.0, null), 0.0); assertEquals("an item is missing: nothing made up", 0.0, BillSplit.adjustment(listOf(20.0), 4.0, 0.0, 120.0), 0.0)
        org.junit.Assert.assertTrue(BillSplit.looksIncomplete(listOf(20.0), 4.0, 0.0, 120.0)); org.junit.Assert.assertFalse(BillSplit.looksIncomplete(listOf(20.0, 30.0), 4.0, 0.0, 54.0))
    }
    @Test fun theWholeSplitGoesInOneMessageAndSomeoneCanLeave() {
        val items = listOf(12.0, 8.5, 20.0); val who = listOf(setOf(0), setOf(1, 2), setOf(2)); val shares = BillSplit.shares(items, who, 3, 3.24, 7.0)
        val text = BillSplit.group(listOf("Ana", "Ben", "Cleo"), shares, "Lou's", "The bill, split:", "The bill at %@, split:", "Total")
        assertEquals(5, text.lines().size); assertEquals("The bill at Lou's, split:", text.lines()[0]); assertTrue(text, text.endsWith("Total: " + BillSplit.money(50.74)))
        val left = BillSplit.without(1, who); assertEquals("Cleo's things stay Cleo's", listOf(setOf(0), setOf(1), setOf(1)), left)
        assertEquals(50.74, BillSplit.shares(items, left, 2, 3.24, 7.0).sum(), 0.001)
    }
}
