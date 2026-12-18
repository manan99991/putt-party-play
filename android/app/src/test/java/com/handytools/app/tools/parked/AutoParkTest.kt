package com.handytools.app.tools.parked

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Android port of iOS AutoParkTests (the parking rules): a drive ends and the car's spot is found, over made-up
 * situations. Never a red light, never a jam, never a short shuffle in a car park, never a rough fix when a good one
 * exists, and the spot is where you got out (or the garage entrance underground). Times are in milliseconds.
 */
class AutoParkTest {
    private val t0 = 1_800_000_000_000L
    private fun at(s: Double) = t0 + (s * 1000).toLong()
    private fun fix(s: Double, lat: Double, acc: Double, speed: Double = 0.0) =
        AutoParkRules.Fix(lat, -88.1, acc, speed, at(s))

    // When is the car parked?

    @Test fun walkAfterARealDriveIsParking() {
        assertTrue(AutoParkRules.parked(at(0.0), at(600.0), AutoParkRules.Motion.WALKING, at(610.0), at(616.0)))
        assertFalse("a couple of seconds of walking could be a jolt",
            AutoParkRules.parked(at(0.0), at(600.0), AutoParkRules.Motion.WALKING, at(610.0), at(612.0)))
    }

    @Test fun redLightsAndJamsAreNeverParking() {
        assertFalse(AutoParkRules.parked(at(0.0), at(600.0), AutoParkRules.Motion.DRIVING, at(560.0), at(650.0)))
        assertFalse(AutoParkRules.parked(at(0.0), at(600.0), AutoParkRules.Motion.STILL, at(600.0), at(720.0)))
    }

    @Test fun sittingInTheCarThenParkingCountsAfterThreeMinutes() {
        assertTrue(AutoParkRules.parked(at(0.0), at(600.0), AutoParkRules.Motion.STILL, at(605.0), at(785.0)))
    }

    @Test fun aShortShuffleIsNotADrive() {
        assertFalse(AutoParkRules.parked(at(0.0), at(60.0), AutoParkRules.Motion.WALKING, at(70.0), at(90.0)))
    }

    @Test fun noDriveNoParking() {
        assertFalse(AutoParkRules.parked(null, null, AutoParkRules.Motion.WALKING, at(0.0), at(60.0)))
    }

    @Test fun fastIsACarWhateverElseSays() {
        assertTrue(AutoParkRules.driving(AutoParkRules.Motion.UNKNOWN, 15.0))
        assertFalse(AutoParkRules.driving(AutoParkRules.Motion.WALKING, 1.4))
        assertTrue(AutoParkRules.driving(AutoParkRules.Motion.DRIVING, 0.0))
    }

    @Test fun motionFromSpeed() {
        assertEquals(AutoParkRules.Motion.DRIVING, AutoParkRules.motionFromSpeed(12.0))
        assertEquals(AutoParkRules.Motion.STILL, AutoParkRules.motionFromSpeed(0.3))
    }

    // Where is the car?

    @Test fun theSpotIsWhereYouGotOut() {
        val stop = at(600.0)
        val fixes = listOf(fix(540.0, 41.700, 8.0, 12.0), fix(590.0, 41.7010, 6.0, 1.0),
            fix(598.0, 41.7012, 5.0), fix(625.0, 41.7020, 5.0))
        assertEquals(41.7012, AutoParkRules.spot(stop, fixes)?.lat)
    }

    @Test fun aRoughFixNeverBeatsAGoodOne() {
        val stop = at(600.0)
        assertEquals(41.7012, AutoParkRules.spot(stop, listOf(fix(599.0, 41.9, 140.0), fix(601.0, 41.7012, 9.0)))?.lat)
    }

    @Test fun undergroundGarageUsesTheEntrance() {
        val stop = at(600.0)
        val fixes = listOf(fix(520.0, 41.6990, 7.0, 4.0), fix(540.0, 41.7000, 9.0, 2.0),
            fix(590.0, 41.7300, 160.0), fix(605.0, 41.7400, 300.0))
        assertEquals(41.7000, AutoParkRules.spot(stop, fixes)?.lat)
    }

    @Test fun nothingGoodEnoughMeansKeepListening() {
        val stop = at(600.0)
        assertNull(AutoParkRules.spot(stop, listOf(fix(600.0, 41.8, 900.0))))
        assertNull(AutoParkRules.spot(stop, listOf(fix(100.0, 41.7, 5.0))))
    }

    @Test fun inAGarageARoughSpotNearHomeBeatsNothing() {
        val fixes = listOf(fix(0.0, 1.0, 900.0), fix(540.0, 2.0, 300.0), fix(600.0, 3.0, 700.0))
        assertNull(AutoParkRules.spot(at(600.0), fixes))
        assertEquals(2.0, AutoParkRules.roughSpot(at(600.0), fixes)?.lat)
        assertNull(AutoParkRules.roughSpot(at(600.0), listOf(fix(0.0, 1.0, 900.0))))
    }

    @Test fun onlyTheLastFiveMinutesAreKept() {
        val kept = AutoParkRules.trim(listOf(fix(0.0, 1.0, 5.0), fix(500.0, 2.0, 5.0), fix(700.0, 3.0, 5.0)), at(800.0))
        assertEquals(listOf(2.0, 3.0), kept.map { it.lat })
    }

    @Test fun metresMatchesHaversine() {
        // 0.001 degrees of latitude is about 111 m.
        val d = AutoParkRules.metres(AutoParkRules.Fix(41.700, -88.1, 0.0, 0.0, 0L), AutoParkRules.Fix(41.701, -88.1, 0.0, 0.0, 0L))
        assertTrue("≈111 m ($d)", d in 108.0..114.0)
    }
}
