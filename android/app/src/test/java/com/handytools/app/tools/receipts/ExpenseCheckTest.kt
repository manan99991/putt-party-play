package com.handytools.app.tools.receipts

import com.handytools.app.tools.builder.TextTidy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

/** What goes into the expense sheet: one row a receipt, always a day, never a blank form's words or a tax that can't be. */
class ExpenseCheckTest {
    private val head = "Date,Merchant,Total,Tax,Currency"
    private val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse("2026-12-23")!!
    private fun add(sheet: String, row: String) = TextTidy.mergedList(sheet, "$head\n$row", today)

    /** 22 Dec, the owner's sheet: this gave three rows, two without a day, and a total of 301.35. */
    @Test fun oneReceiptReadThreeWaysIsOneRow() {
        var s = add("", "2026-12-20,Hotel,100.45,58.50,")
        s = add(s, ",Shop Name,100.45,58.50,"); s = add(s, ",Hotel,100.45,58.50,")
        assertEquals("$head\n2026-12-20,Hotel,100.45,,", s)
    }
    @Test fun neverABlankDayAFormsWordsOrAnImpossibleTax() {
        assertEquals("$head\nCheck the date,,12.00,,", add("", ",Your Company Name,12.00,11.00,"))
        assertEquals("$head\nCheck the date,Cafe Uno,12.00,0.96,", add("", ",Cafe Uno,12.00,0.96,"))
        for (n in listOf("Shop Name", "STORE NAME", "Receipt", "Company name:", "Reçu", "領収書", "Nombre de la tienda")) assertTrue(n, ExpenseCheck.isPlaceholder(n))
        for (n in listOf("The Name Shop", "Receipt Bank Ltd", "Hotel", "Target", "")) assertFalse(n, ExpenseCheck.isPlaceholder(n))
        assertTrue(ExpenseCheck.taxImpossible(58.50, 100.45)); assertTrue(ExpenseCheck.taxImpossible(12.0, 12.0))
        assertFalse("Hungary's 27%", ExpenseCheck.taxImpossible(27.0, 127.0)); assertFalse(ExpenseCheck.taxImpossible(null, 10.0)); assertFalse(ExpenseCheck.taxImpossible(0.0, 10.0))
    }
    @Test fun differentReceiptsAllStay() {
        var s = add("", "2026-12-20,Blue Door,4.50,0.36,")
        s = add(s, "2026-12-21,Blue Door,4.50,0.36,")          // the next day's coffee
        s = add(s, "2026-12-20,Red Door Books,4.50,,")          // another shop, same money, same day
        s = add(s, "2026-12-20,Blue Door,5.50,0.44,")
        s = add(s, ",Blue Door,4.50,,")                          // no day read and a small sum: could be today's
        assertEquals(s, 5, TextTidy.sheetRows(s))
    }
    @Test fun aNameWithACommaAndOlderRowsAreKeptAsTheyAre() {
        val old = "$head\n,\"Cafe, The\",7.75,,\n2026-11-02,Shop Name,3.00,,"
        val s = add(old, "2026-12-22,\"Smith, Sons\",20.00,1.60,")
        assertEquals("$old\n2026-12-22,\"Smith, Sons\",20.00,1.60,", s)
        assertEquals("the same again changes nothing", s, add(s, "2026-12-22,\"Smith, Sons\",20.00,1.60,"))
    }
    @Test fun otherListsAreNotTouched() = assertEquals("H\na,1\na,1", TextTidy.mergedList("H\na,1", "H\na,1"))
    @Test fun repeatsAlreadyInASheetAreFoundAndTheFullestStays() {
        val s = "$head\n,Shop Name,100.45,58.50,\n2026-12-20,Hotel,100.45,58.50,\n,Hotel,100.45,58.50,\n2026-12-20,Cafe,9.00,,"
        assertEquals(listOf(1, 3), ExpenseCheck.repeats(s))
        assertEquals("$head\n2026-12-20,Hotel,100.45,58.50,\n2026-12-20,Cafe,9.00,,", ExpenseCheck.without(ExpenseCheck.repeats(s), s))
    }
    @Test fun theReaderPassesOverAFormsWordsAndAnImpossibleTax() {
        val r = ReceiptRules.read("SHOP NAME\nHarbour Hotel\nRoom  41.95\nTax  58.50\nTotal  100.45")
        assertEquals("Harbour Hotel", r.merchant); assertEquals(100.45, r.total!!, 0.001); assertEquals(null, r.tax); assertTrue(r.taxOdd)
        val ok = ReceiptRules.read("Corner Cafe\nLatte  4.50\nTax  0.36\nTotal  4.86"); assertEquals(0.36, ok.tax!!, 0.001); assertFalse(ok.taxOdd)
    }

    @Test fun aFormsOwnWordsNeverMakeAnItemTheShop() {
        fun shop(t: String) = com.handytools.app.tools.power.CaptureClassifier.classify(t).let { assertEquals(t, com.handytools.app.tools.power.CaptureKind.RECEIPT, it.kind); it.merchant }
        assertEquals("", shop("SHOP NAME\n12 Main Street\n12/03/2026\nSandwiches\nSubtotal\nTax\nTotal\n41.95\n41.95\n58.50\n100.45\nThank you"))
        assertEquals("the day read last", "", shop("SHOP NAME\n12 Main Street\nSandwiches\nSubtotal\nTax\nTotal\nThank you\n12/03/2026\n41.95\n41.95\n58.50\n100.45"))
        assertEquals("the items read first", "", shop("Sandwiches\nSubtotal\nTax\nTotal\nSHOP NAME\n12 Main Street\n12/03/2026\n41.95\n41.95\n58.50\n100.45"))
        assertEquals("a real name under it is still read", "Harbour Hotel", shop("SHOP NAME\nHarbour Hotel\n12/03/2026\nRoom  41.95\nTax  4.10\nTotal  46.05"))
        assertEquals("a real receipt read in columns keeps its shop", "CORNER CAFE", shop("CORNER CAFE\n12 Main Street\n12/02/2026\nSandwiches\nSubtotal\nTax\nTotal\nThank you\n13.72\n13.72\n1.10\n14.82"))
        assertEquals("and under or over the word Receipt", listOf("Blue Door", "Blue Door"), listOf(shop("RECEIPT\nBlue Door\n12/02/2026\nTea  3.00\nTotal  3.00"), shop("Blue Door\nReceipt\nCash sale\n12/02/2026\nTea  3.00\nTotal  3.00")))
        assertEquals("CORNER CAFE", shop("CORNER CAFE\n12/02/2026\nSandwiches  13.72\nTax  1.10\nTotal  14.82"))
    }
}
