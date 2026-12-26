package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 25 Dec: joined clips lost pictures. Clips made the same way are joined piece by piece: every picture of each, in order, with no overlap and no gap. */
class JoinPlanTest {
    private val h264 = JoinPlan.Track("video/avc", 1080, 1920, setup = listOf("6742", "68ce"))
    private val aac = JoinPlan.Track("audio/mp4a-latm", rate = 44100, channels = 2, setup = listOf("1210"))
    /** 4 seconds at 30 a second: pictures at 0 … 119 × 33 333 µs. */
    private val four = JoinPlan.Clip(h264, aac, 119 * 33_333L, 3_970_000L, 33_333L)

    @Test fun clipsMadeTheSameWayAreCopied() {
        assertTrue(JoinPlan.copyable(listOf(four, four)))
        assertTrue(JoinPlan.copyable(listOf(four, four.copy(sound = null).copy(sound = aac))))
        assertFalse("another size is made again", JoinPlan.copyable(listOf(four, four.copy(picture = h264.copy(width = 720)))))
        assertFalse("other picture settings", JoinPlan.copyable(listOf(four, four.copy(picture = h264.copy(setup = listOf("6743", "68ce"))))))
        assertFalse("one with sound, one without", JoinPlan.copyable(listOf(four, four.copy(sound = null))))
        assertFalse("another kind of sound", JoinPlan.copyable(listOf(four, four.copy(sound = aac.copy(rate = 48000)))))
        assertFalse("one clip isn't a join", JoinPlan.copyable(listOf(four)))
        assertFalse("sound alone", JoinPlan.copyable(listOf(four.copy(picture = null), four.copy(picture = null))))
    }

    /** Two of the same 120-picture clip make 240 pictures; the second starts one picture's time after the first's last. */
    @Test fun everyPictureIsThereInOrder() {
        val starts = JoinPlan.starts(listOf(four, four))
        assertEquals(0L, starts[0])
        val pictures = starts.flatMap { s -> (0 until 120).map { s + it * 33_333L } }
        assertEquals(240, pictures.size)
        assertEquals("never two at one time, never out of order", pictures.sorted().distinct(), pictures)
        val gap = pictures[120] - pictures[119]
        assertTrue("no gap and no overlap at the join: $gap", gap in 33_333L..33_333L + 30_000L)
    }

    @Test fun theTimeBetweenPicturesIsTheUsualOne() {
        assertEquals(33_333L, JoinPlan.frame((0 until 30).map { it * 33_333L } + listOf(2_000_000L)))
        assertEquals(33_333L, JoinPlan.frame(emptyList()))
    }
}
