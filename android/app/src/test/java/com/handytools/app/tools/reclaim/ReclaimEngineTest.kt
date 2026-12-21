package com.handytools.app.tools.reclaim

import com.handytools.app.tools.reclaim.Reclaim.Outcome
import com.handytools.app.tools.reclaim.Reclaim.Pick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Real-output test for the bulk "Free up space" core (Part A / SpaceRecover): picks the N largest, computes the
 * reclaimed bytes correctly, and never counts a result that lost visible quality or got bigger. Asserts the actual
 * numbers the user sees, not that a screen opened.
 */
class ReclaimEngineTest {
    private val photos = listOf(
        Pick("p1", 2_000_000, false), Pick("p2", 5_000_000, false), Pick("p3", 900_000, false)
    )
    private val videos = listOf(
        Pick("v1", 40_000_000, true), Pick("v2", 1_500_000, true), Pick("v3", 120_000_000, true)
    )

    @Test fun biggestPicksTheNLargestAcrossBothLists() {
        assertEquals(listOf("v3", "v1", "p2"), Reclaim.biggest(photos, videos, 3).map { it.id })
    }

    @Test fun biggestIsSortedBiggestFirst() {
        assertEquals(listOf(120_000_000L, 40_000_000L, 5_000_000L), Reclaim.biggest(photos, videos, 3).map { it.bytes })
    }

    @Test fun biggestClampsCount() {
        assertEquals(2, Reclaim.biggest(photos, videos, 2).size)
        assertEquals(6, Reclaim.biggest(photos, videos, 99).size)
        assertTrue(Reclaim.biggest(photos, videos, 0).isEmpty())
    }

    private val outcomes = listOf(
        Outcome("a", before = 100_000_000, after = 40_000_000, qualityDb = 42.0), // keep
        Outcome("b", before = 50_000_000, after = 20_000_000, qualityDb = 39.0),  // keep
        Outcome("c", before = 30_000_000, after = 25_000_000, qualityDb = 31.0),  // drop: below floor
        Outcome("d", before = 10_000_000, after = 12_000_000, qualityDb = 50.0),  // drop: got bigger
        Outcome("e", before = 8_000_000, after = 0, qualityDb = 99.0)             // drop: zero bytes
    )

    @Test fun keptExcludesLowQualityBiggerAndZero() {
        assertEquals(listOf("a", "b"), Reclaim.kept(outcomes).map { it.id })
        assertFalse(outcomes[2].worthKeeping)
        assertFalse(outcomes[3].worthKeeping)
        assertFalse(outcomes[4].worthKeeping)
    }

    @Test fun summaryTotalsOverKeptOnly() {
        val s = Reclaim.summary(outcomes)
        assertEquals(2, s.count)
        assertEquals(150_000_000L, s.before)
        assertEquals(60_000_000L, s.after)
        assertEquals(90_000_000L, s.reclaimed)
    }

    @Test fun reclaimedIsNeverNegative() {
        assertEquals(0L, Reclaim.summary(listOf(outcomes[3])).reclaimed)
    }

    @Test fun originalsToTrashAreOnlyTheKeptOnes() {
        assertEquals(listOf("a", "b"), Reclaim.originalsToTrash(outcomes))
    }

    @Test fun savingIsClampedToZeroWhenBigger() {
        assertEquals(60_000_000L, outcomes[0].saving)
        assertEquals(0L, outcomes[3].saving)
    }

    @Test fun humanFormatsBytes() {
        assertEquals("90 MB", Reclaim.human(90_000_000))
        assertEquals("1.5 GB", Reclaim.human(1_500_000_000))
        assertEquals("512 B", Reclaim.human(512))
    }

    /** 21 Dec: videos are made smaller on purpose, so a slightly softer one counts; the page used to list it and then add up nothing. */
    @Test fun aSlightlySofterVideoCountsButAPhotoDoesNot() {
        val video = Outcome("v", before = 3_000_000_000, after = 1_600_000_000, qualityDb = 34.0, isVideo = true)
        val photo = Outcome("p", before = 9_000_000, after = 4_000_000, qualityDb = 34.0)
        val bad = Outcome("b", before = 3_000_000_000, after = 900_000_000, qualityDb = 27.0, isVideo = true)
        assertEquals(1_400_000_000L, Reclaim.summary(listOf(video, photo, bad)).reclaimed)
        assertEquals(listOf("v"), Reclaim.originalsToTrash(listOf(video, photo, bad)))
    }
}
