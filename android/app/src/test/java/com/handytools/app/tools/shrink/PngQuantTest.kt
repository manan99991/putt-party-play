package com.handytools.app.tools.shrink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 26 Dec: a PNG made smaller stays PNG: a real palette PNG, at most 256 colours, and it looks the same on a screenshot. */
class PngQuantTest {
    private fun shot(w: Int, h: Int) = IntArray(w * h) { i -> val x = i % w; val y = i / w
        when { y < 60 -> 0xFF2563EB.toInt(); y in 100..110 && x % 7 < 4 -> 0xFF111111.toInt(); y > 300 -> (0xFF shl 24) or ((x * 255 / w) shl 16) or (120 shl 8) or 200; else -> 0xFFF8FAFC.toInt() } }

    @Test fun writesARealPalettePng() {
        val w = 600; val h = 400; val px = shot(w, h)
        val png = PngQuant.encode(px, w, h)!!
        assertEquals(0x89.toByte(), png[0]); assertEquals('P'.code.toByte(), png[1])
        assertEquals(3, png[25].toInt())          // IHDR colour type 3 = palette
        assertTrue("not small: ${png.size}", png.size < w * h)
    }
    @Test fun screenshotLooksTheSame() {
        val w = 600; val h = 400; val px = shot(w, h)
        val pal = PngQuant.medianCut(px, 256); assertTrue(pal.size <= 256)
        val idx = PngQuant.map(px, w, h, pal, true)
        assertTrue(PngQuant.psnrArgb(px, PngQuant.decodeIndices(idx, pal)) >= ShrinkEngine.SAME_PICTURE_DB)
    }
    @Test fun keepsTransparency() {
        val px = IntArray(64 * 64) { if (it % 64 < 32) 0x00000000 else 0xFFFF0000.toInt() }
        val png = PngQuant.encode(px, 64, 64)!!
        assertTrue("no tRNS chunk", String(png, Charsets.ISO_8859_1).contains("tRNS"))
    }
}
