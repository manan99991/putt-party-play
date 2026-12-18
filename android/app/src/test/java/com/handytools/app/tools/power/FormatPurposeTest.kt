package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Test

/** Format Fixer's job-worded targets map to the right converter settings. */
class FormatPurposeTest {
    private fun p(name: String) = FormatPurpose.all.first { it.name == name }

    @Test fun purposesPickTheRightFormat() {
        assertEquals(1, p("A website, Windows or Android won't open it").imgTarget)  // JPG
        assertEquals(0, p("Keep the see-through background").imgTarget)              // PNG (transparency)
        assertEquals(2, p("Smallest file").imgTarget)                               // WEBP
        assertEquals(3, p("Print or a document").imgTarget)                         // PDF
        assertEquals(1, p("Just the sound").vidMode)                                // audio-only
        // Every purpose maps to a real target index the screen offers.
        assertEquals(5, FormatPurpose.all.size)
        FormatPurpose.all.forEach { assertEquals(true, it.imgTarget in 0..3 && it.vidMode in 0..2) }
    }
}
