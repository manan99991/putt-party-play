package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The GPS Dashboard's sums (the iPhone's TripTracker / GeoFormat / SpeedWarning / ParkingMeter tests, ported). */
class GpsMathTest {
    @Test fun tripAccumulatesAndFiltersNoise() {
        val t = GpsMath.Trip()
        for (i in 0 until 10) t.add(37.0 + i * 0.0009, -122.0, 10.0, 5.0, i * 10_000L)
        assertEquals(900.0, t.distance, 20.0); assertEquals(90.0, t.movingSeconds, 0.01)
        assertEquals(10.0, t.maxSpeed, 0.0); assertEquals(10.0, t.averageSpeed, 0.3)
        t.add(38.0, -122.0, 10.0, 500.0, 100_000L)
        t.add(39.0, -122.0, 10.0, 5.0, 110_000L)
        assertEquals(900.0, t.distance, 20.0)
        t.running = false
        t.add(39.001, -122.0, 10.0, 5.0, 120_000L)
        assertEquals("paused trips don't grow", 900.0, t.distance, 20.0)
        t.reset()
        assertEquals(0.0, t.distance, 0.0); assertFalse(t.running)
    }

    @Test fun readOuts() {
        assertEquals("36", GpsMath.speed(10.0, true)); assertEquals("22", GpsMath.speed(10.0, false))
        assertEquals("1.00 mi", GpsMath.distanceText(1609.344, false)); assertEquals("250 m", GpsMath.distanceText(250.0, true))
        assertEquals("1:02:05", GpsMath.duration(3725.0)); assertEquals("1:05", GpsMath.duration(65.0))
        assertEquals("37°46'29.7\"N 122°25'09.9\"W", GpsMath.dms(37.774929, -122.419416))
        assertTrue(GpsMath.mapsLink(37.774929, -122.419416).startsWith("https://maps.google.com/?q=37.77493,-122.41942"))
        assertEquals("NE", GpsMath.cardinal(40.0)); assertEquals("N", GpsMath.cardinal(359.0))
        assertFalse(GpsMath.regionUsesMetric("US")); assertTrue(GpsMath.regionUsesMetric("DE"))
    }

    @Test fun meterAndSpeedWarning() {
        val now = 1_800_000_000_000L
        val t = GpsMath.meterTimes(now + 3_600_000, 10, now)
        assertEquals(now + 3_000_000, t.first); assertEquals(now + 3_600_000, t.second)
        assertNull("a heads-up in the past is skipped", GpsMath.meterTimes(now + 300_000, 10, now).first)
        assertNull("never for a meter that's run out", GpsMath.meterTimes(now - 1000, 10, now).second)
        assertEquals(10, GpsMath.minutesLeft(now + 600_000, now)); assertEquals(1, GpsMath.minutesLeft(now + 5_000, now)); assertEquals(0, GpsMath.minutesLeft(now, now))

        val w = GpsMath.SpeedWarning()
        assertFalse(w.check(60.0, 65.0, now))
        assertTrue("chimes going over", w.check(67.0, 65.0, now))
        assertFalse("once, not every second", w.check(70.0, 65.0, now + 5_000))
        assertFalse("hovering doesn't re-arm", w.check(64.0, 65.0, now + 30_000))
        assertFalse(w.check(66.0, 65.0, now + 40_000))
        assertFalse(w.check(55.0, 65.0, now + 50_000))
        assertTrue("re-arms after slowing down", w.check(68.0, 65.0, now + 80_000))
        assertFalse("off means off", GpsMath.SpeedWarning().check(120.0, 0.0, now))
    }
}
