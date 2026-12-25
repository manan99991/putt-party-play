package com.handytools.app.tools.sticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The iPhone's sticker-from-a-video rules: 2 s, 12 frames, a missing frame borrows the one before, forwards and back. */
class VideoStickerTest {
    @Test fun twelveFramesInsideTwoSeconds() {
        val t = VideoSticker.times(1.0, 10.0)
        assertEquals(12, t.size)
        assertEquals(1.0 + 2.0 * 0.5 / 12, t.first(), 1e-9)
        assertEquals(1.0 + 2.0 * 11.5 / 12, t.last(), 1e-9)
    }
    @Test fun startStaysInsideTheVideo() {
        assertEquals(8.0, VideoSticker.start(9.5, 10.0), 1e-9)
        assertEquals(0.0, VideoSticker.start(-1.0, 10.0), 1e-9)
        assertEquals(0.0, VideoSticker.start(3.0, 1.5), 1e-9)
    }
    @Test fun aMissingFrameBorrowsTheOneBefore() {
        assertEquals(listOf("a", "a", "b", "b", "c"), VideoSticker.fill(listOf(null, "a", "b", null, "c")))
    }
    @Test fun mostlyNothingIsNothing() {
        assertNull(VideoSticker.fill(listOf(null, null, "a", null)))
        assertNull(VideoSticker.fill(listOf<String?>(null, "a")))
    }
    @Test fun forwardsAndBackWithoutAJump() {
        assertEquals(listOf(1, 2, 3, 4, 3, 2), VideoSticker.pingPong(listOf(1, 2, 3, 4)))
        assertEquals(22, VideoSticker.pingPong((1..12).toList()).size)
    }
    @Test fun pace() { assertEquals(9, VideoSticker.DELAY_CS) }
}
