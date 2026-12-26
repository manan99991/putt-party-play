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

    /** A chat: a plain dark page with bubbles, the same bar on top. 23 Dec: three shots in the right order came out 2, 3, 1. */
    private fun chat(from: Int, rows: Int): IntArray {
        val page = IntArray(1200) { 1000 }; val w = intArrayOf(5200, 3900, 6100, 2700, 4600, 3300, 5700, 2300, 4900, 3600)
        for (b in 0 until 20) for (r in 0 until 34) page[20 + b * 58 + r] = w[(b * 7 + b / 10) % 10] + (r * 37 + b * 61) % 400
        return IntArray(40) { 700 } + page.copyOfRange(from, from + rows) + IntArray(30) { 700 }
    }
    @Test fun aPersonsRightOrderIsKept() {
        val a = chat(0, 500); val b = chat(330, 500); val c = chat(660, 500)
        assertArrayEquals(intArrayOf(0, 1, 2), StitchEngine.order(listOf(a, b, c)))
        assertArrayEquals("picked in the wrong order, put right", intArrayOf(1, 2, 0), StitchEngine.order(listOf(c, a, b)))
    }
    @Test fun theirOrderStaysWhenNoneFits() {
        val a = chat(0, 300); val c = chat(800, 300)            // a part between them is missing
        assertArrayEquals(intArrayOf(0, 1), StitchEngine.order(listOf(a, c)))
        assertArrayEquals(intArrayOf(0, 1), StitchEngine.order(listOf(c, a)))
        assertEquals("and the join is known to have nothing in common", false, StitchEngine.follows(a, c))
    }
    @Test fun anEmptyStripIsNotAnOverlap() {
        val a = IntArray(300) { if (it < 200) 4000 + it * 9 else 1000 }; val b = IntArray(300) { if (it < 60) 1000 else 2500 + it * 5 }
        assertEquals(0, StitchEngine.bestOverlap(a, b, 0, 0))
    }

    /** Real shots: the clock in the bar has moved on, and a plain strip ends the screen. 23 Dec: "don't share anything", and every message in the shared part came twice. */
    @Test fun aClockThatMovedOnIsStillTheBar() {
        val rnd = java.util.Random(3); val page = ArrayList<Int>()
        while (page.size < 6000) { repeat(30) { page += 12240 }; val ink = IntArray(100) { 11000 - rnd.nextInt(5000) }; page += ink.toList() }
        fun shot(from: Int, clock: Int): IntArray { val r = java.util.Random(clock.toLong()); return (List(30) { 6100 } + List(34) { 6100 + r.nextInt(3000) } + List(106) { 6100 } + page.subList(from, from + 2100) + List(70) { 12240 }).toIntArray() }
        val a = shot(0, 1); val b = shot(1750, 2); val c = shot(3500, 3)
        for ((x, y) in listOf(a to b, b to c)) { val m = StitchEngine.meet(x, y); assertEquals("nothing twice, nothing missing", 1750, y.size - m.header - m.rows - m.footer) }
        assertTrue("one and three share nothing", !StitchEngine.follows(a, c) && !StitchEngine.follows(c, a) && !StitchEngine.follows(b, a))
        assertArrayEquals(intArrayOf(1, 2, 0), StitchEngine.order(listOf(c, a, b)))
    }
}
