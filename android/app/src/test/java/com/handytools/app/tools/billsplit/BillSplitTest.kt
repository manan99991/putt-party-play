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
}
