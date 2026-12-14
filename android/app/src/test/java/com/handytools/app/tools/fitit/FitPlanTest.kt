package com.handytools.app.tools.fitit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fit Under a Limit: the iPhone's SizeTarget rules on Android. */
class FitPlanTest {
    @Test fun limitsReadTheWayFormsCountThem() {
        assertEquals("2 MB", FitPlan.format(2_000_000))
        assertEquals("2.4 MB", FitPlan.format(2_400_000))
        assertEquals("25 MB", FitPlan.format(25_000_000))
        assertEquals("240 KB", FitPlan.format(240_000))
        assertEquals(1_500_000L, FitPlan.custom("1,5", true))
        assertEquals(200_000L, FitPlan.custom(" 200 ", false))
        assertNull(FitPlan.custom("abc", true)); assertNull(FitPlan.custom("0", true))
        assertTrue("a hair under, so a site's counting never tips it over", FitPlan.budget(2_000_000) < 2_000_000)
    }

    @Test fun videosAreNeverOfferedPhotoSizedLimits() {
        val video = FitPlan.places.filter { FitPlan.forVideo(it.bytes) }
        assertTrue(video.none { it.bytes < 1_000_000 })
        assertTrue(FitPlan.places.any { it.name.startsWith("US visa") && it.bytes == 240_000L })
        assertEquals(FitPlan.places.size, FitPlan.places.map { it.name }.toSet().size)
    }

    @Test fun bestQualityIsTheHighestThatFits() {
        // A pretend photo whose size grows with quality: 10 KB per point.
        val size = { q: Int -> q * 10_000L }
        assertEquals(92, FitPlan.bestQuality(2_000_000, 70, size))
        val q = FitPlan.bestQuality(800_000, 70, size)!!
        assertTrue("fits", size(q) <= 800_000); assertTrue("as high as it can go", size(q + 2) > 800_000)
        assertNull("even the floor is too big", FitPlan.bestQuality(500_000, 70, size))
    }

    @Test fun shrinkingStartsNearTheSizeTheBudgetHolds() {
        assertEquals(4000, FitPlan.startSide(4000, 10_000_000, 2_000_000))
        val s = FitPlan.startSide(4000, 250_000, 4_000_000)
        assertTrue(s in 900..1100)
    }

    @Test fun videoBitrateAndFrameFitTheLimit() {
        val b = FitPlan.videoBitrate(16_000_000, 60.0)
        assertTrue("16 MB for a minute leaves room for sound", b * 60 / 8 < 16_000_000)
        assertEquals(720, FitPlan.videoHeight(2_000_000, 2160))
        assertEquals(480, FitPlan.videoHeight(5_000_000, 480))
        assertEquals(95, FitPlan.saved(4_800_000, 236_000))
        assertEquals(0, FitPlan.saved(0, 10))
    }
}
