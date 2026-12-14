package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 14 Dec: the MP4 an old video becomes — a size every encoder takes, the picture's own shape, never past 1080p. */
class LegacyVideoSizeTest {
    @Test fun aDvdPictureKeepsItsShape() {
        // 720×480 shown at 16:9 is 853 wide: an encoder that wants multiples of 16 gets 848×480.
        assertEquals(848 to 480, LegacyVideo.encoderSize(853, 480) { w, h -> w % 16 == 0 && h % 16 == 0 })
        // An encoder that takes any even size gets the even size.
        assertEquals(852 to 480, LegacyVideo.encoderSize(853, 480) { _, _ -> true })
    }

    @Test fun bigVideoIsBroughtDownTo1080p() {
        assertEquals(1920 to 1080, LegacyVideo.encoderSize(3840, 2160) { _, _ -> true })
        assertEquals(1080 to 1920, LegacyVideo.encoderSize(2160, 3840) { _, _ -> true })
    }

    @Test fun tinyOrOddSizesStayEvenAndUsable() {
        val (w, h) = LegacyVideo.encoderSize(5, 3) { _, _ -> true }
        assertTrue(w >= 16 && h >= 16 && w % 2 == 0 && h % 2 == 0)
    }

    @Test fun oldKindsAreNamedAndOrdinaryOnesAreNot() {
        assertEquals("DVD video", LegacyVideo.kindName("VOB"))
        assertEquals("Windows Media video", LegacyVideo.kindName("wmv"))
        assertTrue("vob" in LegacyVideo.EXTS && "wmv" in LegacyVideo.EXTS && "flv" in LegacyVideo.EXTS && "rm" in LegacyVideo.EXTS)
        // Data files, PostScript and tracker music share these names: their first bytes decide.
        assertFalse("dat" in LegacyVideo.EXTS || "ps" in LegacyVideo.EXTS || "mod" in LegacyVideo.EXTS || "mp4" in LegacyVideo.EXTS)
    }
}
