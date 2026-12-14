package com.handytools.app.tools.parked

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.handytools.app.I18n
import com.handytools.app.MainActivity
import com.handytools.app.Permissions
import com.handytools.app.R
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Save where I parked, by itself — the Android port of iOS's AutoPark (Manan, 25 Nov: "independent of anything the user
 * does on the device, always accurate"; "build around existing permissions" plus background location, which he accepted
 * being asked for only when Parking is switched on, with a plain reason).
 *
 * The iPhone uses Motion & Fitness plus GPS. Android has no activity chip here (activity recognition is a separate
 * permission that is still being decided — rulebook), so a drive is read from GPS speed alone, exactly the speed path the
 * iPhone's own rules already allow (`driving(speed >= carSpeed)`). Foreground-service-free: location is requested in the
 * background through a PendingIntent (needs ACCESS_BACKGROUND_LOCATION), woken by the phone, no ongoing notification.
 * If background location is declined it is never a dead end — nothing runs in the background, the manual "Save this spot"
 * and the Control Center / quick-save still work, and the page says how to turn hands-free saving on in Settings.
 *
 * Everything stays on the phone. Nothing is uploaded or collected.
 */

/** The rules, pure so recorded situations prove them (AutoParkTest), ported sample-for-sample from iOS AutoParkRules. */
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

/** Where the car's pin lives — the same SharedPreferences the manual Find my car reads, so an auto-save shows up there. */
object ParkSpot {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("parked_spot", 0)
    fun has(ctx: Context) = prefs(ctx).contains("lat")
    fun at(ctx: Context): Long = prefs(ctx).getLong("at", 0L)
    fun load(ctx: Context): Pair<Double, Double>? {
        val p = prefs(ctx)
        if (!p.contains("lat")) return null
        return p.getFloat("lat", 0f).toDouble() to p.getFloat("lon", 0f).toDouble()
    }
    fun save(ctx: Context, lat: Double, lng: Double, at: Long, auto: Boolean, accuracy: Double) {
        prefs(ctx).edit().putFloat("lat", lat.toFloat()).putFloat("lon", lng.toFloat())
            .putLong("at", at).putBoolean("auto", auto).putFloat("acc", accuracy.toFloat()).apply()
    }
    /** An auto pin within two minutes and 60 m of this fix is already this park (no second "Car parked" alert). */
    fun alreadySaved(ctx: Context, f: AutoParkRules.Fix): Boolean {
        val at = at(ctx); val c = load(ctx) ?: return false
        if (at == 0L || abs(at - f.time) >= 120_000) return false
        return AutoParkRules.metres(f, AutoParkRules.Fix(c.first, c.second, 0.0, 0.0, at)) < 60
    }
}

/**
 * The detector and its live state. The background half (requesting location, the receiver) is wired for a phone; the core
 * (ingest → evaluate → save + notify) is exercised directly by the on-device test with a made-up drive.
 */
object AutoPark {
    private const val PREFS = "autopark"
    const val NOTE_ID = 7490

    private var fixes = listOf<AutoParkRules.Fix>()
    private var drivingSince: Long? = null
    private var lastDriving: Long? = null
    private var motion = AutoParkRules.Motion.UNKNOWN
    private var motionSince = 0L
    private var waitingForSpot: Long? = null
    private var tracking = false
    private var handledEnd = 0L

    fun isOn(ctx: Context) = ctx.getSharedPreferences(PREFS, 0).getBoolean("on", false)

    /** True once background location is actually granted, so the page can tell a switched-on-but-limited state apart. */
    fun hasBackground(ctx: Context): Boolean =
        android.os.Build.VERSION.SDK_INT < 29 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun turnOn(ctx: Context) {
        ctx.getSharedPreferences(PREFS, 0).edit().putBoolean("on", true).apply()
        resume(ctx)
    }

    @android.annotation.SuppressLint("MissingPermission")
    fun turnOff(ctx: Context) {
        ctx.getSharedPreferences(PREFS, 0).edit().putBoolean("on", false).apply()
        reset()
        runCatching {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.removeUpdates(pending(ctx))
        }
    }

    private fun reset() {
        fixes = emptyList(); drivingSince = null; lastDriving = null; waitingForSpot = null
        motion = AutoParkRules.Motion.UNKNOWN; motionSince = 0L; tracking = false
    }

    /** Test seam: start from a clean slate so a made-up drive is read on its own. */
    fun resetForTest() { reset(); handledEnd = 0L }

    private fun pending(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(ctx, 7490, Intent(ctx, AutoParkReceiver::class.java).setAction("com.tenzy.autopark.FIX"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Switch on the background location stream — only when the switch is on and background location is granted. */
    @android.annotation.SuppressLint("MissingPermission")
    fun resume(ctx: Context) {
        if (!isOn(ctx) || !hasBackground(ctx)) return
        runCatching {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            // A fix every 30 s or 20 m: cheap away from the car, enough to catch a drive starting; GPS detail is not
            // needed to notice movement, and the finer fix at the stop comes from the extra reads once speed is seen.
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER))
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 30_000L, 20f, pending(ctx))
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 30_000L, 50f, pending(ctx))
        }
    }

    /** A real fix from the phone (through the receiver). */
    fun handle(ctx: Context, loc: Location) {
        ingest(ctx, AutoParkRules.Fix(loc.latitude, loc.longitude,
            if (loc.hasAccuracy()) loc.accuracy.toDouble() else -1.0,
            if (loc.hasSpeed()) loc.speed.toDouble() else 0.0, loc.time))
    }

    /** The core: one fix in, update the drive, save the spot when it has ended. */
    fun ingest(ctx: Context, f: AutoParkRules.Fix) {
        if (!isOn(ctx)) return
        fixes = AutoParkRules.trim(fixes + f, f.time)
        val m = AutoParkRules.motionFromSpeed(f.speed)
        if (m != motion) { motion = m; motionSince = f.time }
        evaluate(ctx, f.time)
    }

    private fun evaluate(ctx: Context, now: Long) {
        val speed = fixes.lastOrNull()?.let { if (now - it.time < 10_000) it.speed else 0.0 } ?: 0.0
        if (AutoParkRules.driving(motion, speed)) {
            if (drivingSince == null) drivingSince = now
            lastDriving = now
            waitingForSpot = null
            tracking = true
        }
        if (!tracking) return
        if (waitingForSpot == null &&
            AutoParkRules.parked(drivingSince, lastDriving, motion, motionSince, now)) {
            waitingForSpot = if (motion == AutoParkRules.Motion.WALKING) motionSince else (lastDriving ?: now)
        }
        val stop = waitingForSpot
        if (stop != null) {
            val s = AutoParkRules.spot(stop, fixes)
            if (s != null) { save(ctx, s, stop); return }
            if (now - stop > 90_000) {
                val r = AutoParkRules.roughSpot(stop, fixes)
                if (r != null) save(ctx, r, stop) else { handledEnd = stop; endDrive() }
                return
            }
        }
        if (lastDriving?.let { now - it > 600_000 } == true && waitingForSpot == null) endDrive()
    }

    private fun endDrive() {
        tracking = false; drivingSince = null; lastDriving = null; waitingForSpot = null
    }

    private fun save(ctx: Context, f: AutoParkRules.Fix, stop: Long) {
        handledEnd = maxOf(handledEnd, stop)
        if (ParkSpot.alreadySaved(ctx, f)) { endDrive(); return }
        ParkSpot.save(ctx, f.lat, f.lng, f.time, auto = true, accuracy = f.accuracy)
        notify(ctx, f.time)
        endDrive()
    }

    /** "Car parked" — mirrors the iPhone's wording; tapping it opens Find my car (the page that saved the spot). */
    fun notify(ctx: Context, at: Long, test: Boolean = false) {
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel("gpsdash", I18n.t("GPS Dashboard"), NotificationManager.IMPORTANCE_HIGH))
        val time = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(at))
        val title = (if (test) I18n.t("Test run") + " · " else "") + I18n.t("Car parked")
        val body = I18n.fmt("Saved where you parked at %@. Tap to see it and walk back.", time)
        val open = PendingIntent.getActivity(ctx, 7491, Intent(ctx, MainActivity::class.java).putExtra("route", "parked")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching {
            nm.notify(NOTE_ID, NotificationCompat.Builder(ctx, "gpsdash").setSmallIcon(R.drawable.ic_notif)
                .setContentTitle(title).setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setContentIntent(open).setAutoCancel(true).build())
        }
    }
}

/** The phone's background fixes land here and go to the detector. */
class AutoParkReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val loc = (intent.extras?.get(LocationManager.KEY_LOCATION_CHANGED) as? Location)
            ?: (intent.extras?.get("location") as? Location) ?: return
        runCatching { AutoPark.handle(ctx, loc) }
    }
}
