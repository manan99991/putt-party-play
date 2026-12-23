package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the night recorder keeps over a whole night (the iPhone's NightListenTests). */
class NightListenTest {
    private fun night(minutes: Int, level: (Double) -> Double) = SoundEventDetector().also { d -> for (i in 0 until minutes * 600) d.feed(level(i / 10.0), i / 10.0) }

    @Test fun aFanIsNotRecordedAllNight() {
        val d = night(480) { if (it < 600) 34.0 else 52 + kotlin.math.sin(it) }
        assertTrue("${d.events.size} clips", d.events.size <= 2); assertFalse(d.recording); assertTrue(d.baselineDB > 48)
    }
    @Test fun aNoiseOverTheFanIsStillCaught() {
        val d = night(60) { t -> if (t < 600) 34.0 else if (t > 2400 && t < 2403) 75.0 else 52.0 }
        assertEquals(75.0, d.events.last().peakDB, 0.0); assertEquals(2400.0, d.events.last().start, 1.0)
    }
    @Test fun snoringKeepsBeingRecorded() {
        val d = night(30) { t -> if (t < 300) 34.0 else if (t % 5 < 2) 58.0 else 35.0 }
        assertTrue("${d.events.size} clips", d.events.size > 15); assertTrue(d.baselineDB < 40)
    }
}
