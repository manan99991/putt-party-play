package com.handytools.app.tools.shrink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shrink Videos' three strengths, the same numbers as the iPhone's VideoStrength. */
class VideoStrengthTest {
    @Test fun sharesMatchTheIphone() {
        assertEquals(0.62, VideoStrength.SAME.share(true), 1e-9); assertEquals(0.5, VideoStrength.SAME.share(false), 1e-9)
        assertEquals(0.45, VideoStrength.SMALLER.share(true), 1e-9); assertEquals(0.35, VideoStrength.SMALLER.share(false), 1e-9)
        assertEquals(0.28, VideoStrength.SMALLEST.share(true), 1e-9); assertEquals(0.2, VideoStrength.SMALLEST.share(false), 1e-9)
        assertEquals(34.0, VideoStrength.SAME.floor, 1e-9); assertEquals(30.0, VideoStrength.SMALLEST.floor, 1e-9)
    }

    @Test fun eachStrengthIsSmallerThanTheOneBefore() {
        val bytes = 200_000_000L; val secs = 60.0
        val a = VideoStrength.SAME.bitrates(bytes, secs, false).first(); val b = VideoStrength.SMALLER.bitrates(bytes, secs, false).first(); val c = VideoStrength.SMALLEST.bitrates(bytes, secs, false).first()
        assertTrue(a > b && b > c)
        // Always below the original's own rate, so a copy can be smaller.
        assertTrue(VideoStrength.entries.all { s -> s.bitrates(bytes, secs, true).all { it < bytes * 8 / secs * 0.8 } })
        assertTrue(VideoStrength.SAME.bitrates(0, secs, false).isEmpty())
    }

    @Test fun onlySmallestChangesTheFrameAndKeepsItEven() {
        assertNull(VideoStrength.SAME.height(3840, 2160)); assertNull(VideoStrength.SMALLER.height(3840, 2160))
        assertEquals(1080, VideoStrength.SMALLEST.height(3840, 2160))
        assertNull("already Full HD", VideoStrength.SMALLEST.height(1920, 1080))
        assertEquals(0, VideoStrength.SMALLEST.height(2160, 1213)!! % 2)
    }
}
