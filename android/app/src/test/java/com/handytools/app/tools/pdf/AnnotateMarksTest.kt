package com.handytools.app.tools.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Annotate (iPhone 24 Dec): a sweep sits on the line — one box per line round just the words it touched; arrows have a head. */
class AnnotateMarksTest {
    private val words = listOf(NRect(0.10f, 0.20f, 0.18f, 0.22f), NRect(0.20f, 0.20f, 0.30f, 0.22f), NRect(0.32f, 0.20f, 0.40f, 0.22f),
        NRect(0.10f, 0.24f, 0.25f, 0.26f), NRect(0.60f, 0.24f, 0.70f, 0.26f))

    @Test fun aSweepSitsOnTheLines() {
        val one = LineSnap.snap(NRect(0.19f, 0.205f, 0.35f, 0.21f), words)
        assertEquals(listOf(NRect(0.20f, 0.20f, 0.40f, 0.22f)), one)
        val two = LineSnap.snap(NRect(0.05f, 0.19f, 0.5f, 0.255f), words)
        assertEquals(2, two.size); assertEquals(NRect(0.10f, 0.24f, 0.25f, 0.26f), two[1])
        val none = NRect(0.1f, 0.6f, 0.4f, 0.62f); assertEquals("no words under it: as drawn", listOf(none), LineSnap.snap(none, words))
    }

    @Test fun anArrowHasTwoBarbsBehindItsPoint() {
        val b = ArrowHead.barbs(0f, 0f, 100f, 0f, 10f)
        assertEquals(2, b.size); b.forEach { (x, y) -> assertTrue(x < 100f && x > 85f); assertTrue(kotlin.math.abs(y) in 3f..6f) }
    }
}
