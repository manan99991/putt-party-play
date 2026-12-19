package com.handytools.app.tools.parked

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Parking maths, kept pure so recorded situations can prove them (AutoParkTest).
 *
 * 18 Dec: background auto-park was dropped (owner's call) — declaring ACCESS_BACKGROUND_LOCATION pulled in Google
 * Play's heavy background-location declaration and blocked the release. Where'd I Park is now foreground-only:
 * tap "Save this spot" to drop the pin (When-In-Use), then walk back. These helpers remain because the distance /
 * bearing maths are still useful and the tests still assert them; nothing here requests or needs background location.
 */
object AutoParkRules {
    data class Fix(val lat: Double, val lng: Double, val accuracy: Double, val speed: Double, val time: Long)

    enum class Motion { DRIVING, WALKING, STILL, UNKNOWN }

    /** A drive counts once it has lasted two minutes. */
    const val minDrive = 120_000L
    /** Faster than this (25 km/h, 16 mph) is a car, whatever anything else says. */
    const val carSpeed = 7.0
    /** Still, not driving, for this long after a drive also means parked (you sat in the car before getting out). */
    const val stillWait = 180_000L
    /** A few seconds of walking, so a jolt in traffic isn't taken for getting out. */
    const val walkWait = 5_000L

    fun driving(motion: Motion, speed: Double) = motion == Motion.DRIVING || speed >= carSpeed

    /** Has the drive ended with the car parked? Walking after a real drive, or still for three minutes. */
    fun parked(drivingSince: Long?, lastDriving: Long?, motion: Motion, motionSince: Long, now: Long): Boolean {
        val start = drivingSince ?: return false
        val last = lastDriving ?: return false
        if (last - start < minDrive) return false
        return when (motion) {
            Motion.WALKING -> now - motionSince >= walkWait
            Motion.STILL -> now - maxOf(motionSince, last) >= stillWait
            Motion.DRIVING, Motion.UNKNOWN -> false
        }
    }

    fun metres(a: Fix, b: Fix): Double {
        val r = 6_371_000.0
        val p1 = a.lat * Math.PI / 180; val p2 = b.lat * Math.PI / 180
        val dp = (b.lat - a.lat) * Math.PI / 180; val dl = (b.lng - a.lng) * Math.PI / 180
        val h = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * r * atan2(sqrt(h), sqrt(1 - h))
    }

    /**
     * Where the car is, given the moment you got out (`stop`):
     * 1. a fix good to 25 m from just before to 30 s after getting out, the one nearest that moment;
     * 2. else the latest fix good to 50 m from the last three minutes of the drive (a garage hides the sky);
     * 3. else the most accurate fix good to 100 m around the stop.
     * Null when nothing is good enough yet: keep listening rather than pin the wrong place.
     */
    fun spot(stop: Long, fixes: List<Fix>): Fix? {
        val good = fixes.filter { it.accuracy >= 0 }
        val beside = good.filter { it.accuracy <= 25 && it.time >= stop - 20_000 && it.time <= stop + 30_000 }
        beside.minByOrNull { abs(it.time - stop) }?.let { return it }
        val entrance = good.filter { it.accuracy <= 50 && it.time <= stop && it.time >= stop - 180_000 }
        entrance.maxByOrNull { it.time }?.let { return it }
        val rough = good.filter { it.accuracy <= 100 && it.time >= stop - 180_000 && it.time <= stop + 60_000 }
        return rough.minByOrNull { it.accuracy }
    }

    /** When nothing is good to 100 m (a garage roof): the latest fix good to 500 m from the last five minutes. */
    fun roughSpot(stop: Long, fixes: List<Fix>): Fix? =
        fixes.filter { it.accuracy in 0.0..500.0 && it.time <= stop + 60_000 && it.time >= stop - 300_000 }
            .maxByOrNull { it.time }

    /** Keep only the last five minutes of fixes. */
    fun trim(fixes: List<Fix>, now: Long): List<Fix> = fixes.filter { now - it.time <= 300_000 }

    /** Motion from GPS speed alone (no activity chip on Android): a car over carSpeed, otherwise still. */
    fun motionFromSpeed(speed: Double): Motion = if (speed >= carSpeed) Motion.DRIVING else Motion.STILL
}
