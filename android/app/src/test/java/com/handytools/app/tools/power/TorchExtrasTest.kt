package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The emergency siren really rises and falls between its two notes, and is loud. */
class TorchExtrasTest {
    @Test fun theSirenSweepsLowHighLow() {
        val rate = 22050
        val s = TorchExtras.siren(2.0, rate)
        assertEquals(44100, s.size)
        val start = TorchExtras.pitch(s, 0, 1100, rate)            // the first 50 ms: near the low note
        val middle = TorchExtras.pitch(s, 10500, 11600, rate)      // half way through a sweep: near the high note
        assertTrue("starts low ($start Hz)", start in 600.0..800.0)
        assertTrue("climbs high ($middle Hz)", middle in 1400.0..1600.0)
        assertTrue("loud", s.maxOf { kotlin.math.abs(it.toInt()) } > 25000)
        assertEquals(listOf(0, 5, 15, 60), TorchExtras.autoOffChoices)
    }
}
