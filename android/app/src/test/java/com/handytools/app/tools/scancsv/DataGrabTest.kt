package com.handytools.app.tools.scancsv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Data Grabber: kind detection, tables, the total check and a real .xlsx (made-up text only). */
class DataGrabTest {
    @Test fun detectsEachKind() {
        assertEquals(DataGrab.Kind.RECEIPT, DataGrab.detect("Corner Cafe\nLatte 4.50\nMuffin 3.25\nTOTAL 7.75\nVISA ****1234"))
        assertEquals(DataGrab.Kind.CARD, DataGrab.detect("Priya Shah\nSales Director\nAcme LLC\n+1 312 555 0199\npriya@acme.com"))
        assertEquals(DataGrab.Kind.EVENT, DataGrab.detect("Summer Concert\nJoin us Saturday 12/20/2026 at 7 pm\nLincoln Park"))
        assertEquals(DataGrab.Kind.TABLE, DataGrab.detect("Name\tQty\tPrice\nApples\t3\t1.20\nPears\t2\t0.90"))
        assertEquals(DataGrab.Kind.TEXT, DataGrab.detect("Just a sentence about nothing in particular."))
    }

    @Test fun tablesAddUpAndFlagMisreads() {
        val (rows, ragged) = DataGrab.tableRows("Item\tQty\tPrice\nApples\t3\t1.20\nPears\t2\t0.90\nFigs\t4\t1.00\nPlums\t1O\t2.00\nTotal\t\t5.10")
        assertEquals(6, rows.size); assertEquals(0, ragged)
        val c = DataGrab.tableCheck(rows, header = true)
        assertTrue(2 in c.numberColumns)
        assertEquals(5.10, c.sums[2]!!, 0.001)
        assertEquals(1, c.totals.size); assertTrue("the printed total adds up", c.totals[0].ok)
        assertTrue("1O is a misread 10", (4 to 1) in c.suspect)
        assertEquals("Item,Qty,Price\nApples,3,1.20", DataGrab.tableCSV(rows.take(2)))
        assertEquals("\"a,b\"", DataGrab.csv("a,b"))
        val bad = DataGrab.tableCheck(listOf(listOf("A", "1.00"), listOf("B", "2.00"), listOf("Total", "5.00")), header = false)
        assertTrue("caught a total that doesn't add up", !bad.totals[0].ok)
    }

    @Test fun excelKeepsNumbersAsNumbers() {
        assertEquals("1234.50", DataGrab.number("1,234.50")); assertEquals("12", DataGrab.number("$12"))
        assertNull(DataGrab.number("45%")); assertNull(DataGrab.number("007")); assertNull(DataGrab.number("abc"))
        assertEquals("A", DataGrab.column(0)); assertEquals("Z", DataGrab.column(25)); assertEquals("AA", DataGrab.column(26))
        val xml = DataGrab.sheetXml(listOf(listOf("Item", "Price"), listOf("Tea & cake", "3.50")), header = true)
        assertTrue(xml.contains("<c r=\"B2\"><v>3.50</v></c>"))
        assertTrue(xml.contains("Tea &amp; cake"))
        assertTrue(xml.contains("s=\"1\""))
        assertTrue(xml.contains("state=\"frozen\""))
        val wb = DataGrab.workbook(listOf(listOf("Item", "Price"), listOf("Tea", "3.50")))!!
        val names = mutableListOf<String>()
        java.util.zip.ZipInputStream(wb.inputStream()).use { z -> var e = z.nextEntry; while (e != null) { names += e.name; e = z.nextEntry } }
        assertEquals(listOf("[Content_Types].xml", "_rels/.rels", "xl/workbook.xml", "xl/_rels/workbook.xml.rels", "xl/worksheets/sheet1.xml", "xl/styles.xml"), names)
        assertNull(DataGrab.workbook(emptyList()))
    }

    @Test fun receiptRowsForASpreadsheet() {
        val rows = DataGrab.receiptRows(listOf("Latte" to 4.5, "Muffin" to 3.25), 7.75, 0.62, null, 8.37)
        assertEquals(listOf("Item", "Amount"), rows[0])
        assertEquals(listOf("Total", "8.37"), rows.last())
        assertEquals(6, rows.size)
    }
    /** What can't be right is named, cell by cell; a sheet that's right names nothing. */
    @Test fun doubtfulCellsAreNamed() {
        val head = listOf("Item", "Units", "Price", "Total"); fun r(vararg s: String) = s.toList()
        val right = listOf(head, r("Oak plank", "4", "18.50", "74.00"), r("Screws", "200", "0.06", "12.00"), r("Varnish", "2", "24.99", "49.98"), r("Sandpaper", "15", "0.80", "12.00"), r("Glue", "1", "7.35", "7.35"))
        org.junit.Assert.assertEquals(emptyList<String>(), DataGrab.doubts(right, true)); org.junit.Assert.assertEquals(emptyList<String>(), DataGrab.doubts(listOf(listOf("Order", "Amount"), listOf("A", "$1,204.50"), listOf("B", "3.310,00"), listOf("C", "$88.00")), true))
        fun with(i: Int, c: Int, v: String) = right.mapIndexed { a, l -> if (a == i) l.mapIndexed { b, x -> if (b == c) v else x } else l }
        org.junit.Assert.assertEquals(listOf("Varnish · Total"), DataGrab.doubts(with(3, 3, "94.98"), true)); org.junit.Assert.assertEquals(listOf("Oak plank · Price"), DataGrab.doubts(with(1, 2, "18.50 18.50"), true)); org.junit.Assert.assertEquals(listOf("Screws · Price"), DataGrab.doubts(with(2, 2, ""), true))
        org.junit.Assert.assertEquals("Oak plank", TablePlaces.lettered("0ak plank")); org.junit.Assert.assertEquals("0ml", TablePlaces.lettered("0ml")); org.junit.Assert.assertEquals("0.80", TablePlaces.lettered("0.80"))
    }
}
