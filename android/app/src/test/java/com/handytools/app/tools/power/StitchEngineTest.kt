package com.handytools.app.tools.power

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Long Screenshot's alignment maths, held to real output on made-up row signatures (no Bitmap needed):
 * it finds the shared status/nav chrome, the per-pair overlap, and the true top-to-bottom order even when
 * the shots are picked out of order. Twin of iOS Stitcher.
 */
class StitchEngineTest {

    // A long page: 10 identical header rows, unique content rows, 8 identical footer rows.
    private fun shot(fromRow: Int, rows: Int): IntArray {
        val out = ArrayList<Int>()
        repeat(10) { out.add(5000) }                       // status bar / header
        for (k in 0 until rows) out.add(100 + (fromRow + k) * 7)   // page content, unique per row
        repeat(8) { out.add(3000) }                        // nav bar / footer
        return out.toIntArray()
    }

    @Test fun findsChromeOverlapAndOrder() {
        val a = shot(0, 180)      // page rows 0..179
        val b = shot(150, 180)    // page rows 150..329 — overlaps a by 30 content rows

        assertEquals("shared header found once", 10, StitchEngine.commonTop(a, b))
        assertEquals("shared footer found once", 8, StitchEngine.commonBottom(a, b))
        assertEquals("the 30-row overlap is measured", 30, StitchEngine.bestOverlap(a, b, 10, 8))

        // The real order is a then b, however they're handed in.
        assertArrayEquals(intArrayOf(0, 1), StitchEngine.inferOrder(listOf(a, b)))
        assertArrayEquals(intArrayOf(1, 0), StitchEngine.inferOrder(listOf(b, a)))
    }

    @Test fun unrelatedShotsAreNotFalselyOverlapped() {
        val a = shot(0, 180)
        val other = IntArray(190) { 9000 + it * 11 }       // a different screen entirely
        assertEquals("no convincing overlap → 0", 0, StitchEngine.bestOverlap(a, other, 0, 0))
    }

    @Test fun threeInOrderChainCorrectly() {
        val a = shot(0, 180)
        val b = shot(150, 180)    // overlaps a
        val c = shot(300, 180)    // overlaps b
        // Handed in shuffled, the chain comes back a → b → c.
        val order = StitchEngine.inferOrder(listOf(c, a, b))
        assertArrayEquals(intArrayOf(1, 2, 0), order)
        assertTrue(order.size == 3)
    }
}
