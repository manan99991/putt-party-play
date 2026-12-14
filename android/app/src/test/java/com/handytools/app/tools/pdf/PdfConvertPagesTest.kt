package com.handytools.app.tools.pdf

import org.junit.Assert.assertEquals
import org.junit.Test

/** PDF Convert's page choice and sizes match the iPhone: all pages, or a range kept inside the document. */
class PdfConvertPagesTest {
    @Test fun allPages() = assertEquals(listOf(0, 1, 2, 3), PdfConvert.pages(4, true, 2, 3))
    @Test fun aRange() = assertEquals(listOf(1, 2), PdfConvert.pages(4, false, 2, 3))
    @Test fun backwardsAndOutside() {
        assertEquals(listOf(1, 2, 3), PdfConvert.pages(4, false, 9, 2))
        assertEquals(listOf(0), PdfConvert.pages(4, false, 0, 1))
        assertEquals(emptyList<Int>(), PdfConvert.pages(0, false, 1, 3))
    }
    @Test fun sizesAreTheIphones() = assertEquals(listOf(1000, 1600, 2550), PdfConvert.sizes.map { it.second })
}

class PdfConvertTablesTest {
    @Test fun keepsRowsWithTwoFilledCells() = assertEquals(listOf(listOf("Apples", "4")),
        PdfConvert.keepRows(listOf(listOf("Apples", "4"), listOf("Heading", ""), listOf("", " "))))
    @Test fun countsWords() = assertEquals(4, PdfConvert.words(" one two\nthree  four "))
}
