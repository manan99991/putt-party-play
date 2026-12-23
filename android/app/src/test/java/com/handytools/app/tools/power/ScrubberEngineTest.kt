package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Test

/** The Privacy Scrubber location card says the right thing. */
class ScrubberEngineTest {
    @Test fun locationCardWords() {
        assertEquals("This photo contains your location", ScrubberEngine.locationNote(true))
        assertEquals("No location data in this photo", ScrubberEngine.locationNote(false))
    }
}

/** What is covered in a video at each moment, from what was seen at each look. */
class ScrubberSeenTest {
    private fun box(x: Int, y: Int) = ScrubberEngine.Seen.Box(x, y, x + 100, y + 40)
    @Test fun aFindIsCoveredBeforeAndAfterItWasSeen() {
        val s = ScrubberEngine.Seen(listOf(0.0 to emptyList(), 0.2 to emptyList(), 0.4 to listOf(box(10, 10)), 0.6 to emptyList(), 0.8 to emptyList(), 1.0 to emptyList(), 1.2 to emptyList()))
        for (t in listOf(0.0, 0.1, 0.3, 0.4, 0.5, 0.8)) assertEquals("at $t", true, box(10, 10) in s.at(t))
        assertEquals(emptyList<Any>(), s.at(1.1)); assertEquals(true, s.found)
    }
    @Test fun theWayBetweenTwoLooksIsCovered() {
        val s = ScrubberEngine.Seen(listOf(1.0 to listOf(box(0, 0)), 1.2 to listOf(box(90, 60))))
        assertEquals(true, ScrubberEngine.Seen.Box(0, 0, 190, 100) in s.at(1.1))
    }
    @Test fun aFaceLostForASecondStaysCovered() {
        val s = ScrubberEngine.Seen((0..20).map { i -> i * 0.2 to (if (i == 5 || i == 12) listOf(box(i, 0)) else emptyList()) })
        for (t in listOf(1.0, 1.5, 1.7, 1.9, 2.4)) assertEquals("at $t", true, s.at(t).any { it.l <= 5 && it.r >= 112 || it == box(5, 0) || it == box(12, 0) })
        assertEquals(emptyList<Any>(), s.at(3.5))
    }
    @Test fun aGapInTheLooksIsCoveredFromBothSides() {
        val s = ScrubberEngine.Seen(listOf(0.0 to listOf(box(0, 0)), 3.0 to listOf(box(500, 300))))
        assertEquals(setOf(box(0, 0), box(500, 300)), s.at(1.5).toSet())
        assertEquals(false, ScrubberEngine.Seen(listOf(0.0 to emptyList())).found)
    }
}

/** What stands for a covered face: the same few blocks in a small photo and a big one (23 Dec: blocks of 12 dots left a face in a phone photo as clear as before). */
class ScrubberBlocksTest {
    @Test fun aBigPhotoIsCoveredAsMuchAsASmallOne() {
        for (w in listOf(60, 300, 1200, 2400)) assertEquals(12 to 16, ScrubberEngine.blocks(w, w * 4 / 3, 12))
        assertEquals("a line of words", 12 to 1, ScrubberEngine.blocks(900, 40, 12))
    }
}
