package com.handytools.app.tools.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure page-plan logic behind Organize Pages — no Android, no PDFBox, so it runs in the JVM suite. */
class PdfPagesLogicTest {

    @Test fun startListsEveryPageOfOneSourceInOrder() {
        assertEquals(listOf(PageItem(0, 0), PageItem(0, 1), PageItem(0, 2)), PdfPages.start(3))
    }

    @Test fun moveShufflesWithinBoundsAndStaysPutAtTheEdge() {
        val s = PdfPages.start(3)
        assertEquals(listOf(PageItem(0, 1), PageItem(0, 0), PageItem(0, 2)), PdfPages.move(s, 0, 1))
        assertEquals(s, PdfPages.move(s, 0, -1))   // first page can't move up
        assertEquals(s, PdfPages.move(s, 2, 1))    // last page can't move down
    }

    @Test fun turnOneAdvancesJustThatPageAndWrapsAt360() {
        var s = PdfPages.start(2)
        s = PdfPages.turn(s, 1)
        assertEquals(listOf(0, 90), s.map { it.turn })
        repeat(3) { s = PdfPages.turn(s, 1) }      // 90 -> 180 -> 270 -> 0
        assertEquals(listOf(0, 0), s.map { it.turn })
    }

    @Test fun turnAllAdvancesEveryPage() {
        val s = PdfPages.turnAll(PdfPages.start(3).map { it.copy(turn = 90) })
        assertEquals(listOf(180, 180, 180), s.map { it.turn })
    }

    @Test fun originalRebuildsEverySourceInOrderFromThumbKeys() {
        // Two PDFs added: source 0 has 2 pages, source 1 has 3 — keys arrive in any order.
        val keys = listOf(1 to 2, 0 to 1, 1 to 0, 0 to 0, 1 to 1)
        assertEquals(
            listOf(PageItem(0, 0), PageItem(0, 1), PageItem(1, 0), PageItem(1, 1), PageItem(1, 2)),
            PdfPages.original(keys)
        )
    }

    @Test fun movedIsTrueOnlyWhenAPageLeftItsPlaceOrTurnedOrCameFromAnAddedPdf() {
        val s = PdfPages.start(3)
        assertFalse(PdfPages.moved(s, 0))                       // page 1, still first
        assertTrue(PdfPages.moved(PdfPages.turn(s, 0), 0))      // turned
        assertTrue(PdfPages.moved(s.reversed(), 0))             // moved
        assertTrue(PdfPages.moved(listOf(PageItem(1, 0)), 0))   // from an added PDF
    }

    @Test fun undoAllReturnsToTheOriginalOrderAfterEditing() {
        val keys = (0 until 4).map { 0 to it }
        val edited = PdfPages.turnAll(PdfPages.move(PdfPages.start(4), 0, 3)).filterIndexed { i, _ -> i != 1 }
        assertTrue(edited != PdfPages.original(keys))
        // original() ignores the edits and rebuilds straight from the source pages present.
        assertEquals(PdfPages.start(4), PdfPages.original(keys))
    }
}
