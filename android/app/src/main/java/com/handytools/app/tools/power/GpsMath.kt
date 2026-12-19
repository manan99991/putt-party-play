package com.handytools.app.tools.power

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The GPS Dashboard's arithmetic (the iPhone's TripTracker, GeoFormat, SpeedWarning and ParkingMeter): trip distance /
 * time / max / average with GPS-noise filtering, the speed warning that chimes once, the parking meter's two alerts,
 * and the read-outs. Pure, unit-tested without a satellite.
 */
object GpsMath {
    /** Metres between two points (haversine). */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val p1 = lat1 * PI / 180; val p2 = lat2 * PI / 180
        val dp = (lat2 - lat1) * PI / 180; val dl = (lon2 - lon1) * PI / 180
        val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * r * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    /** Distance, moving time, top and average speed of a trip, from fixes. */
    class Trip {
        var distance = 0.0; private set          // metres
        var movingSeconds = 0.0; private set
        var maxSpeed = 0.0; private set          // m/s
        var samples = 0; private set
        var running = true
        private var lastLat = 0.0; private var lastLon = 0.0; private var lastMs = -1L
        val averageSpeed: Double get() = if (movingSeconds > 0) distance / movingSeconds else 0.0

        /** Accept a fix: poor accuracy, teleports and out-of-order times are ignored. */
        fun add(lat: Double, lon: Double, speed: Double, accuracy: Double, timeMs: Long) {
            if (!running || accuracy < 0 || accuracy > 50) return
            samples++
            if (speed > maxSpeed && speed < 140) maxSpeed = speed      // 140 m/s ≈ 500 km/h: above that is a glitch
            if (lastMs >= 0) {
                val dt = (timeMs - lastMs) / 1000.0
                if (dt <= 0 || dt >= 60) { lastLat = lat; lastLon = lon; lastMs = timeMs; return }
                val d = distance(lastLat, lastLon, lat, lon)
                if (d / dt < 140 && d > max(2.0, accuracy * 0.5)) { distance += d; movingSeconds += dt }
                else if (speed > 0.5) movingSeconds += dt
            }
            lastLat = lat; lastLon = lon; lastMs = timeMs
        }

        fun reset() { distance = 0.0; movingSeconds = 0.0; maxSpeed = 0.0; samples = 0; lastMs = -1L }
    }

    // Read-outs

    /** Miles where road signs use them (the US, the UK, Liberia, Myanmar and US territories), km elsewhere. */
    fun regionUsesMetric(country: String = java.util.Locale.getDefault().country): Boolean =
        country.uppercase() !in setOf("US", "GB", "LR", "MM", "PR", "VI", "GU", "AS", "MP")

    fun speed(mps: Double, metric: Boolean): String = String.format(java.util.Locale.US, "%.0f", max(0.0, mps) * (if (metric) 3.6 else 2.23694))
    fun speedUnit(metric: Boolean) = if (metric) "km/h" else "mph"
    fun speedIn(mps: Double, metric: Boolean) = mps * (if (metric) 3.6 else 2.23694)
    fun distanceText(m: Double, metric: Boolean): String {
        if (metric) return if (m < 1000) String.format(java.util.Locale.US, "%.0f m", m) else String.format(java.util.Locale.US, "%.2f km", m / 1000)
        val ft = m * 3.28084
        return if (ft < 1000) String.format(java.util.Locale.US, "%.0f ft", ft) else String.format(java.util.Locale.US, "%.2f mi", m / 1609.344)
    }
    fun altitude(m: Double, metric: Boolean) = if (metric) String.format(java.util.Locale.US, "%.0f m", m) else String.format(java.util.Locale.US, "%.0f ft", m * 3.28084)
    fun duration(s: Double): String {
        val t = s.toInt()
        return if (t >= 3600) String.format(java.util.Locale.US, "%d:%02d:%02d", t / 3600, t / 60 % 60, t % 60) else String.format(java.util.Locale.US, "%d:%02d", t / 60, t % 60)
    }
    fun decimal(lat: Double, lon: Double) = String.format(java.util.Locale.US, "%.5f, %.5f", lat, lon)
    /** Degrees-minutes-seconds, e.g. 37°46'29.7"N 122°25'09.8"W */
    fun dms(lat: Double, lon: Double): String {
        fun part(v: Double, pos: String, neg: String): String {
            val a = abs(v); val d = a.toInt(); val mf = (a - d) * 60; val m = mf.toInt(); val s = (mf - m) * 60
            return String.format(java.util.Locale.US, "%d°%02d'%04.1f\"%s", d, m, s, if (v >= 0) pos else neg)
        }
        return part(lat, "N", "S") + " " + part(lon, "E", "W")
    }
    fun mapsLink(lat: Double, lon: Double) = String.format(java.util.Locale.US, "https://maps.google.com/?q=%.5f,%.5f", lat, lon)
    fun cardinal(deg: Double): String = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[(((deg % 360 + 360) % 360 + 22.5) / 45).toInt() % 8]

    // Speed warning

    /** "Warn me above 70": one chime when you go over, then quiet until you're back under by a margin (or 20 s pass). */
    class SpeedWarning {
        var armed = true; private set
        private var lastWarnMs: Long? = null
        fun check(speed: Double, limit: Double, nowMs: Long = System.currentTimeMillis()): Boolean {
            if (limit <= 0) return false
            if (speed < limit - 3.0) { armed = true; return false }
            if (speed <= limit || !armed) return false
            lastWarnMs?.let { if (nowMs - it < 20_000) return false }
            armed = false; lastWarnMs = nowMs
            return true
        }
    }

    fun warnChoices(metric: Boolean) = if (metric) listOf(30, 50, 80, 100, 120) else listOf(25, 35, 45, 55, 65, 75)

    // Parking meter

    val meterLengths = listOf(30 to "30 min", 60 to "1 hour", 120 to "2 hours", 240 to "4 hours")
    val meterLeads = listOf(5, 10, 15)

    /** When the two alerts fire; the heads-up is skipped if it's already past. */
    fun meterTimes(endsMs: Long, lead: Int, nowMs: Long = System.currentTimeMillis()): Pair<Long?, Long?> {
        val soon = endsMs - lead * 60_000L
        return (if (soon > nowMs) soon else null) to (if (endsMs > nowMs) endsMs else null)
    }

    /** Whole minutes left at [nowMs] (rounded up, so "ends in 1 minute" until it's really up). */
    fun minutesLeft(endsMs: Long, nowMs: Long): Int = max(0, ((endsMs - nowMs + 59_999) / 60_000).toInt())
}
