package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProMarksTest {
    private val grey = 0xFF606060.toInt(); private val white = 0xFFFFFFFF.toInt()
    private fun step(soft: Int) = IntArray(64 * 40) { i -> val x = i % 64; val v = (0x40 + 0x80 * ((x - 32 + soft / 2f) / soft).coerceIn(0f, 1f)).toInt(); (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
    @Test fun aSharpEdgeIsRedAndASoftOneIsNot() {
        assertTrue(ProMarks.of(step(1), 64, 40, true, false).count { it == ProMarks.RED } >= 38)
        assertEquals(0, ProMarks.of(step(20), 64, 40, true, false).count { it != 0 })
    }
    @Test fun onlyWhatIsTooBrightIsStriped() {
        val m = ProMarks.of(IntArray(64 * 40) { if (it % 64 < 32) white else grey }, 64, 40, false, true)
        assertTrue((0 until 40).all { y -> (0 until 32).any { m[y * 64 + it] == ProMarks.STRIPE } }); assertTrue((0 until 40).all { y -> (32 until 64).none { m[y * 64 + it] != 0 } })
        assertFalse("stripes, not a block", (0 until 32).all { m[it] != 0 })
    }
}

class PageCornersTest {
    private fun p(vararg v: Float) = v.toList().chunked(2).map { PaperEdges.P(it[0], it[1]) }
    @Test fun fourCornersRoundAPage() {
        assertTrue(PaperEdges.fits(p(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f))); assertTrue(PaperEdges.fits(p(.1f, .2f, .8f, .1f, .9f, .9f, .05f, .8f)))
        assertFalse("crossed", PaperEdges.fits(p(.9f, .1f, .1f, .1f, .9f, .9f, .1f, .9f))); assertFalse("a sliver", PaperEdges.fits(p(0f, 0f, 1f, 0f, 1f, .01f, 0f, .01f)))
        assertFalse("folded in", PaperEdges.fits(p(0f, 0f, 1f, 0f, .2f, .3f, 0f, 1f)))
    }
}
