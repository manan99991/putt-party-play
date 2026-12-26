package com.handytools.app.tools.receipts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

/** 26 Dec, the owner's receipt ("$12.0šł", item codes, a total the lines don't reach): the iPhone's ReceiptFixTests, same cases. */
class ReceiptFixTest {
    @Test fun junkAfterAPriceIsTakenOffAndTheCentCompleted() {
        assertEquals("Lorem ipsum  $12.00", ReceiptFix.cleanLine("Lorem ipsum  $12.0šł"))
        assertEquals("Taco al pastor  3.50", ReceiptFix.cleanLine("Taco al pastor  3.5O"))
        assertEquals("Bagel  3.25", ReceiptFix.cleanLine("Bagel  3.2S"))
    }
    @Test fun linesWithoutAPriceKeepEveryDigit() {
        for (l in listOf("1234 Main St", "12/20/2026 14:05", "Tel 555.123.4567", "1.Soup of the day", "Location : Lorem Ip 123 567", "Receipt #1234567")) assertEquals(l, l, ReceiptFix.cleanLine(l))
        assertEquals("Apples 2.5kg  4.12", ReceiptFix.cleanLine("Apples 2.5kg  4.12"))
    }
    @Test fun itemCodesBarcodesAndTaxFlagsAreNotPartOfTheName() {
        assertEquals("1  Lorem ipsum  $12.00", ReceiptFix.cleanLine("1234  1  Lorem ipsum  $12.00"))
        assertEquals("Euod tempor  $3.40", ReceiptFix.cleanLine("2345  Euod tempor  $3.40"))
        assertEquals("CEREAL  4.29", ReceiptFix.cleanLine("071234567890 CEREAL  4.29 F"))
        assertEquals("MILK 2%  3.49", ReceiptFix.cleanLine("MILK 2%  071234567890  3.49"))
        assertEquals("Cat food  1.75", ReceiptFix.cleanLine("SKU-48213 Cat food  1.75"))
        assertEquals("2 Wood screws  4.50", ReceiptFix.cleanLine("2 Wood screws  4.50"))
    }
    @Test fun atPrices() {
        assertEquals(2.0 to 3.49, ReceiptFix.atPrice("2 @ 3.49"))
        assertEquals(1.99, ReceiptFix.atPrice("3 x $1.99")!!.second, 0.0)
        assertEquals(2.31, ReceiptFix.atPrice("  2.31 lb @ 0.59 /lb")!!.first, 0.0)
        assertNull(ReceiptFix.atPrice("Total 12.00"))
    }
    @Test fun aQuantityLineUnderAnItemSetsItsAmount() {
        val r = ReceiptRules.read("GREEN LEAF MARKET\n12/19/2026\nAVOCADO  5.00\n  4 @ 1.25\nMILK  3.49\nTOTAL  8.49")
        assertEquals(listOf(5.00, 3.49), r.items.map { it.second }); assertFalse(r.check)
    }
    @Test fun onePricePerLineIsThePriceOfOneWhenOnlyThatAddsUp() {
        val r = ReceiptRules.read("NORTH BAY HARDWARE\n12/18/2026\n2  Wood screws box  4.50\n5  Hinge brass  5.60\n1  Paint roller  7.25\nSubtotal  44.25\nTax 8%  3.54\nTOTAL  47.79")
        assertEquals(listOf(9.00, 28.00, 7.25), r.items.map { it.second }); assertFalse(r.check)
        assertEquals(listOf(9.00, 7.25), ReceiptRules.read("SHOP\n2  Screws  9.00\n1  Roller  7.25\nTOTAL  16.25").items.map { it.second })
    }
    @Test fun theOwnersReceiptIsHeldWithBothNumbers() {
        val text = "Order\nReceipt #1234567\nLorem Ipsum Shop Name\n12/20/2026 00:00:00\nAddress\nClient  : Lorem Ipsum\nITEM QTY  DESCRIPTION  COST\n1234  1  Lorem ipsum  $12.0šł\n2345  Euod tempor  $3.40\n3456  5  Duis aute irure  $5.60\n5678  7  Ut enim ad  $2.95\n6789  Nacididuntei  $13.65\nTOTAL  $123.06"
        val r = ReceiptRules.read(text)
        assertEquals(123.06, r.total!!, 0.001); assertTrue(r.check)
        assertEquals("Lorem ipsum", r.items.first().first); assertEquals(12.00, r.items.first().second, 0.001)
        val m = ReceiptFix.mismatch(r.items.map { it.second }, r.total, r.tax, r.tip, r.subtotal)
        assertNotNull(m); assertEquals(123.06, m!!.printed, 0.001)
    }
    @Test fun theMismatchSaysWhenTheSubtotalBacksThePrintedTotal() {
        val m = ReceiptFix.mismatch(listOf(4.75, 3.25, 9.50), 12.96, 0.96, null, 12.00)!!
        assertTrue(m.subtotalBacksPrinted); assertEquals(18.46, m.fromLines, 0.001)
        assertNull(ReceiptFix.mismatch(listOf(9.0, 3.0), 14.96, 0.96, 2.0, 12.0))
    }

    // the sheet

    private val day = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private fun held(total: Double) = ExpenseSheet.Held("PRAIRIE DINER", day.parse("2026-12-15")!!.time, total, 0.96, 2.0, 12.0, "$", listOf("Pancakes" to 9.0, "Coffee" to 3.0), "Meals")
    @Test fun addingSaysTheRowAndNeverAddsTheSameReceiptTwice() {
        val (one, n1) = ExpenseSheet.merged("", held(14.96))!!
        assertEquals(2, n1); assertEquals(ExpenseSheet.HEADER, one.lines().first())
        assertEquals(listOf("2026-12-15", "PRAIRIE DINER", "14.96", "0.96", "$", "Meals"), ExpenseCheck.fields(one.lines()[1]))
        assertNull("same shop, day and total", ExpenseSheet.merged(one, held(14.96)))
        val (_, n2) = ExpenseSheet.merged(one, held(20.00))!!
        assertEquals(3, n2)
        // An older sheet keeps its columns: the row is written under them.
        val old = "Date,Merchant,Total,Tax,Currency\n2026-12-01,Shell,35.84,,$"
        val (both, n3) = ExpenseSheet.merged(old, held(14.96))!!
        assertEquals(3, n3); assertEquals(5, ExpenseCheck.fields(both.lines().last()).size)
    }
    @Test fun namesAndPlaces() {
        assertEquals("Expenses.xlsx", ExpenseSheet.shownName("Expenses.csv"))
        assertEquals("Files › Documents › Tenzy › Expenses.xlsx", ExpenseSheet.place("Expenses.csv"))
        assertEquals("Expenses.csv", ExpenseSheet.freshName("Expenses", emptySet()))
        assertEquals("Expenses (2).csv", ExpenseSheet.freshName("Expenses", setOf("Expenses.csv")))
        assertEquals("14.96", ExpenseSheet.row(held(14.96), ExpenseSheet.HEADER)[2])
    }
}
