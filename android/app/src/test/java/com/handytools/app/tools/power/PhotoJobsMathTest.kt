package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Photo Studio's jobs on made-up pixels: the product box and placement, the face crop, and a dull photo really fixed. */
class PhotoJobsMathTest {
    private fun solid(w: Int, h: Int, c: Int) = IntArray(w * h) { c }

    @Test fun aProductIsTrimmedCentredAndFillsTheSquare() {
        val w = 400; val h = 300
        val px = IntArray(w * h)                              // see-through, with a 100×50 product at (150, 120)
        for (y in 120 until 170) for (x in 150 until 250) px[y * w + x] = 0xFF884422.toInt()
        val b = PhotoJobsMath.opaqueBounds(px, w, h)!!
        assertEquals(150, b.x); assertEquals(120, b.y); assertEquals(100, b.w); assertEquals(50, b.h)
        val p = PhotoJobsMath.placement(b, 2000, 0.85)
        assertEquals(1700.0, p[2], 0.5)                       // the wide side fills 85%
        assertEquals(150.0, p[0], 0.5); assertEquals((2000 - 850) / 2.0, p[1], 0.5)
        assertNull(PhotoJobsMath.opaqueBounds(IntArray(16), 4, 4))
    }

    @Test fun theProfileCropCentresTheFace() {
        val c = PhotoJobsMath.profileCrop(400, 300, 200, 240, 1000, 1400)
        val side = c[2]
        assertTrue("head about 55% of the frame", (240 * 1.3) / side in 0.5..0.6)
        assertEquals("centred on the face", 500.0, c[0] + side / 2.0, 1.0)
        assertTrue("room above the hair", c[1] < 300 - 60)
        val edge = PhotoJobsMath.profileCrop(0, 0, 300, 300, 600, 600)
        assertTrue(edge[0] >= 0 && edge[1] >= 0 && edge[0] + edge[2] <= 600)
    }

    @Test fun aDullDarkPhotoComesBackBrighterWithMoreContrast() {
        val w = 64; val h = 64
        // A murky picture: everything squeezed between 30 and 90.
        val px = IntArray(w * h) { i -> val v = 30 + (i % w) * 60 / w; (0xFF shl 24) or (v shl 16) or ((v + 5) shl 8) or (v - 5) }
        val before = px.copyOf()
        PhotoJobsMath.enhance(px, w, h)
        val (m0, s0) = PhotoJobsMath.stats(before); val (m1, s1) = PhotoJobsMath.stats(px)
        assertTrue("brighter ($m0 → $m1)", m1 > m0 * 1.2)
        assertTrue("more contrast ($s0 → $s1)", s1 > s0 * 1.5)
        val words = PhotoJobsMath.changes(before, w, px, w)
        assertTrue(words.toString(), words.any { it.endsWith("brighter") } && words.any { it.endsWith("more contrast") })
        // Black & white really is grey.
        val mono = IntArray(w * h) { 0xFF336699.toInt() }
        PhotoJobsMath.enhance(mono, w, h, PhotoJobsMath.Look.MONO)
        val c = mono[w * 10 + 10]
        assertEquals((c shr 16) and 0xFF, c and 0xFF)
        assertEquals(listOf("enlarged 100 → 200 px wide"), PhotoJobsMath.changes(solid(4, 4, -1), 100, solid(4, 4, -1), 200))
    }
}
