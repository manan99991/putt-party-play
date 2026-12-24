package com.handytools.app.tools.power

import com.handytools.app.tools.scancsv.DataGrab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeSheetTest {
    @Test fun oneCodePerLineWithItsLabel() {
        val l = CodeSheet.lines("Table 1, https://example.com/menu?t=1\nTable 2\thttps://example.com/2\n\nHello, world\nhttps://example.com/3")
        assertEquals(listOf("Table 1" to "https://example.com/menu?t=1", "Table 2" to "https://example.com/2", "Hello, world" to "Hello, world", "https://example.com/3" to "https://example.com/3"), l)
        assertEquals("every line", 500, CodeSheet.lines((1..500).joinToString("\n") { "code $it" }).size)
    }

    @Test fun twelveToAPage() { assertEquals(1, CodeSheet.pages(12)); assertEquals(2, CodeSheet.pages(13)); assertEquals(0, CodeSheet.pages(0)) }

    @Test fun aTidiedTableMayMoveThingsButNeverChangeANumber() {
        assertTrue(DataGrab.faithful("Milk 2\n4.50 Bread", "Item\tPrice\nBread\t4.50\nMilk\t2"))
        assertFalse(DataGrab.faithful("Milk 4.50", "Milk\t4.60")); assertFalse(DataGrab.faithful("Milk 4.50 Eggs 3.00", "Milk\t4.50")); assertFalse(DataGrab.faithful("a", " "))
    }
}
