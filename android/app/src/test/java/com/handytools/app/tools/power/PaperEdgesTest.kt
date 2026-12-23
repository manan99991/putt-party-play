package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Paper in a photo from the library: found when it's one light sheet on a darker table, left alone otherwise. */
class PaperEdgesTest {
    private val w = 160; private val h = 220
    /** A table with [sheets] (four corners each) drawn light on it, with lines of print. */
    private fun photo(vararg sheets: List<Pair<Int, Int>>) = IntArray(w * h) { i -> val x = i % w; val y = i / w
        val on = sheets.any { s -> (0..3).all { k -> val (ax, ay) = s[k]; val (bx, by) = s[(k + 1) % 4]; (bx - ax) * (y - ay) - (by - ay) * (x - ax) >= 0 } }
        if (!on) 60 + (x * 7 + y * 13) % 12 else if (y % 12 == 0 && x % 5 != 0) 70 else 235 }
    @Test fun aSheetOnATable() {
        val c = PaperEdges.find(photo(listOf(20 to 30, 140 to 24, 146 to 196, 16 to 200)), w, h); assertNotNull(c)
        listOf(20 to 30, 140 to 24, 146 to 196, 16 to 200).zip(c!!).forEach { (p, q) -> assertEquals(p.first.toFloat(), q.x * w, 4f); assertEquals(p.second.toFloat(), q.y * h, 4f) }
    }
    @Test fun anythingElseIsLeftAlone() {
        assertNull("nothing there", PaperEdges.find(photo(), w, h)); assertNull("the page fills the photo", PaperEdges.find(IntArray(w * h) { 240 }, w, h))
        assertNull("two receipts side by side", PaperEdges.find(photo(listOf(8 to 30, 70 to 30, 70 to 190, 8 to 190), listOf(90 to 30, 152 to 30, 152 to 190, 90 to 190)), w, h))
        assertNull("a round plate", PaperEdges.find(IntArray(w * h) { i -> val x = i % w - 80; val y = i / w - 110; if (x * x + y * y < 60 * 60) 230 else 50 }, w, h))
        assertNull("runs out of the picture", PaperEdges.find(photo(listOf(-20 to -10, 120 to -10, 120 to 150, -20 to 150)), w, h))
    }
}
