package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure Quick Sort engine — no Android, runs in the JVM suite. */
class QuickSortTest {
    private fun cards(vararg b: Long) = b.mapIndexed { i, bytes -> QuickSort.Card("p$i", bytes) }

    @Test fun keepAndDeleteAdvanceAndFillThePile() {
        var q = QuickSort(cards(10, 20, 30))
        assertEquals("p0", q.current?.id)
        q = q.keep(); assertEquals("p1", q.current?.id); assertTrue(q.pile.isEmpty())
        q = q.delete(); assertEquals(listOf("p1"), q.pile); assertEquals("p2", q.current?.id)
        q = q.delete(); assertEquals(listOf("p1", "p2"), q.pile)
        assertTrue(q.done); assertNull(q.current)
        assertEquals("only the deleted ones count", 50L, q.pileBytes)
    }

    @Test fun undoWalksBackKeepsAndDeletesCorrectly() {
        var q = QuickSort(cards(10, 20, 30))
        q = q.delete()                       // p0 -> pile
        q = q.keep()                         // p1 kept
        assertEquals(listOf("p0"), q.pile); assertEquals(2, q.position)
        q = q.undo()                         // undo the keep of p1
        assertEquals(1, q.position); assertEquals(listOf("p0"), q.pile)
        q = q.undo()                         // undo the delete of p0 — it leaves the pile
        assertEquals(0, q.position); assertTrue(q.pile.isEmpty())
        q = q.undo()                         // nothing left to undo
        assertEquals(0, q.position)
    }

    @Test fun restoreTakesOneOrAllOutOfThePile() {
        var q = QuickSort(cards(10, 20, 30)).delete().delete()   // p0, p1 in pile
        assertEquals(listOf("p0", "p1"), q.pile)
        q = q.restore("p0"); assertEquals(listOf("p1"), q.pile)
        q = q.restoreAll(); assertTrue(q.pile.isEmpty())
    }

    @Test fun goalPicksBiggestFirstUntilTheTargetIsReached() {
        val items = cards(100, 500, 300, 50, 200)   // sorted desc: 500,300,200,100,50
        val picked = QuickSort.goal(items, 900)
        assertEquals(listOf(500L, 300L, 200L), picked.map { it.bytes })   // 500+300=800<900, +200=1000>=900, stop
    }

    @Test fun goalReturnsAllWhenThereIsNotEnough() {
        val items = cards(100, 200)
        assertEquals(2, QuickSort.goal(items, 1_000).size)
    }

    @Test fun emptyRunIsDoneWithNothingToDelete() {
        val q = QuickSort(emptyList())
        assertTrue(q.done); assertFalse(q.pile.isNotEmpty()); assertEquals(0L, q.pileBytes)
    }
}
