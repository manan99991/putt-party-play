package com.handytools.app.tools.power

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.handytools.app.I18n
import com.handytools.app.LocalOpenTool
import com.handytools.app.MainActivity
import com.handytools.app.Permissions
import com.handytools.app.R
import com.handytools.app.tools.Share
import com.handytools.app.ui.ChipRow
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HandyHaptics
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private fun t(s: String) = I18n.t(s)
private val Danger get() = com.handytools.app.ui.HandyColors.Danger

/** The fixes the page and the HUD share, with the trip counting under them. */
object GpsFeed {
    val fix = androidx.compose.runtime.mutableStateOf<Location?>(null)
    val trip = GpsMath.Trip()
    val tripTick = androidx.compose.runtime.mutableIntStateOf(0)
    fun take(l: Location) {
        fix.value = l
        trip.add(l.latitude, l.longitude, if (l.hasSpeed()) l.speed.toDouble() else 0.0, if (l.hasAccuracy()) l.accuracy.toDouble() else -1.0, l.time)
        tripTick.intValue++
    }
}

/** The parking meter's heads-up and "time's up" (the iPhone's ParkingMeter); the words are worked out when each fires. */
object GpsMeter {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("gps", 0)
    fun ends(ctx: Context): Long? = prefs(ctx).getLong("meter.ends", 0L).takeIf { it > System.currentTimeMillis() }
    fun lead(ctx: Context) = prefs(ctx).getInt("meter.lead", 10)
    private fun pi(ctx: Context, what: String, code: Int) = PendingIntent.getBroadcast(ctx, code, Intent(ctx, MeterReceiver::class.java).setAction(what),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Sets both alerts: the heads-up near [lead] minutes before (its words say the real minutes left), and one once time is up. */
    fun set(ctx: Context, endsMs: Long, lead: Int) {
        cancel(ctx)
        prefs(ctx).edit().putLong("meter.ends", endsMs).putInt("meter.lead", lead).apply()
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val (soon, end) = GpsMath.meterTimes(endsMs, lead)
        // Ordinary inexact alarms (no exact-alarm permission): the heads-up may land a few minutes either side, so it
        // says the minutes actually left; "time's up" is only ever after the meter has run out.
        soon?.let { am.setWindow(AlarmManager.RTC_WAKEUP, it - 3 * 60_000L, 6 * 60_000L, pi(ctx, MeterReceiver.SOON, 7471)) }
        end?.let { am.setWindow(AlarmManager.RTC_WAKEUP, it, 5 * 60_000L, pi(ctx, MeterReceiver.END, 7472)) }
    }

    fun setLead(ctx: Context, lead: Int) { prefs(ctx).edit().putInt("meter.lead", lead).apply(); ends(ctx)?.let { set(ctx, it, lead) } }

    fun cancel(ctx: Context) {
        prefs(ctx).edit().remove("meter.ends").apply()
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pi(ctx, MeterReceiver.SOON, 7471)); am.cancel(pi(ctx, MeterReceiver.END, 7472))
    }

    /** How far the car is, when we know both places. */
    fun walk(ctx: Context): String? {
        val p = ctx.getSharedPreferences("parked_spot", 0)
        if (!p.contains("lat")) return null
        val here = GpsFeed.fix.value ?: return null
        val metric = GpsMath.regionUsesMetric()
        return GpsMath.distanceText(GpsMath.distance(here.latitude, here.longitude, p.getFloat("lat", 0f).toDouble(), p.getFloat("lon", 0f).toDouble()), metric)
    }

    fun post(ctx: Context, end: Boolean, test: Boolean = false) {
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel("gpsdash", I18n.t("GPS Dashboard"), NotificationManager.IMPORTANCE_HIGH))
        val endsMs = ends(ctx) ?: (System.currentTimeMillis() + lead(ctx) * 60_000L)
        val left = if (test) lead(ctx) else GpsMath.minutesLeft(endsMs, System.currentTimeMillis())
        if (!test && !end && left <= 0) return
        val away = walk(ctx)?.let { " " + I18n.fmt("Your car is %@ away.", it) } ?: ""
        val (title, body) = if (end) t("Parking time is up") to t("Your meter just ran out.") + away + " " + t("Tap for walking directions.")
            else I18n.fmt(if (left == 1) "Parking ends in %d minute" else "Parking ends in %d minutes", left) to t("Time to head back.") + away + " " + t("Tap for walking directions.")
        val open = PendingIntent.getActivity(ctx, 7473, Intent(ctx, MainActivity::class.java).putExtra("route", "parked")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching {
            nm.notify(if (end) 7475 else 7474, NotificationCompat.Builder(ctx, "gpsdash").setSmallIcon(R.drawable.ic_notif)
                .setContentTitle((if (test) t("Test run") + " · " else "") + title).setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setContentIntent(open).setAutoCancel(true).build())
        }
        if (end && !test) prefs(ctx).edit().remove("meter.ends").apply()
    }
}

class MeterReceiver : BroadcastReceiver() {
    companion object { const val SOON = "com.tenzy.gps.METER_SOON"; const val END = "com.tenzy.gps.METER_END" }
    override fun onReceive(ctx: Context, intent: Intent) {
        runCatching { when (intent.action) { SOON -> GpsMeter.post(ctx, end = false); END -> GpsMeter.post(ctx, end = true) } }
    }
}

/**
 * GPS Dashboard (the iPhone's GPSDashboardView, ported 14 Dec): find the car again (with Find my car), a parking meter
 * with a heads-up and a Test run, your exact location to copy or send, and a driving dashboard — live speed that turns
 * red over your speed warning (one chime), heading, altitude, accuracy, a trip computer, and a mirrored windshield HUD.
 */
@Composable
fun GpsDashboardToolScreen() {
    val ctx = LocalContext.current
    val openTool = LocalOpenTool.current
    val lm = remember { ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    fun hasLoc() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val prefs = remember { ctx.getSharedPreferences("gps", 0) }
    var granted by remember { mutableStateOf(hasLoc()) }
    var locationOff by remember { mutableStateOf(false) }
    var metric by remember { mutableStateOf(prefs.getBoolean("metric", GpsMath.regionUsesMetric())) }
    var limit by remember { mutableDoubleStateOf(prefs.getFloat("speedLimit", 0f).toDouble()) }
    var hud by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    val warning = remember { GpsMath.SpeedWarning() }
    val beep = remember { runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90) }.getOrNull() }
    fun chime() { runCatching { beep?.startTone(ToneGenerator.TONE_PROP_BEEP2, 400) }; HandyHaptics.success(ctx) }
    val fix by GpsFeed.fix
    GpsFeed.tripTick.intValue   // read so the page redraws on every fix

    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    val listener = remember { LocationListener { l ->
        GpsFeed.take(l)
        val v = GpsMath.speedIn(if (l.hasSpeed()) l.speed.toDouble() else 0.0, prefs.getBoolean("metric", GpsMath.regionUsesMetric()))
        if (warning.check(v, prefs.getFloat("speedLimit", 0f).toDouble())) chime()
    } }
    DisposableEffect(granted) {
        if (granted && hasLoc()) {
            locationOff = !lm.isProviderEnabled(LocationManager.GPS_PROVIDER) && !lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            try {
                lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { if (GpsFeed.fix.value == null) GpsFeed.fix.value = it }
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener)
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000L, 0f, listener)
            } catch (_: SecurityException) {}
        }
        onDispose { try { lm.removeUpdates(listener) } catch (_: Exception) {}; beep?.release() }
    }

    PowerToolPage("gpsdash") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!granted) {
                Text(t("GPS Dashboard needs location access to read your speed and position. Nothing is uploaded — it stays on your phone."), color = Handy.palette.textSecondary)
                HPrimaryButton("Allow location", Modifier.testTag("gps-allow")) { perm.launch(Manifest.permission.ACCESS_FINE_LOCATION) }
            }
            // 1) Find the car again.
            Section("Find my car", "Drop a pin where you parked, then get walking directions back to it.")
            ParkCard(openTool)
            // 2) Your exact spot.
            Section("My location", "Your exact coordinates — copy them or text them to someone meeting you.")
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val f = fix
                    if (f == null) Text(t(if (locationOff) "Turn on Location to get a fix." else "Waiting for a GPS fix…"), fontSize = 13.sp, color = Handy.palette.textSecondary)
                    else {
                        Text(GpsMath.decimal(f.latitude, f.longitude), fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.testTag("gps-decimal"))
                        Text(GpsMath.dms(f.latitude, f.longitude), fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Handy.palette.textSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HSecondaryButton(if (copied) "Copied" else "Copy", Modifier.weight(1f).testTag("gps-copy")) {
                                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Tenzy", GpsMath.decimal(f.latitude, f.longitude)))
                                copied = true; HandyHaptics.success(ctx)
                            }
                            HSecondaryButton("Send my location", Modifier.weight(1f).testTag("gps-send")) {
                                Share.text(ctx, t("I'm here:") + " " + GpsMath.decimal(f.latitude, f.longitude) + "\n" + GpsMath.mapsLink(f.latitude, f.longitude))
                            }
                        }
                    }
                }
            }
            // 3) The driving instruments.
            Section("Driving dashboard", "Live speed, heading, altitude and a trip computer. Tap HUD to reflect speed in your windshield at night.")
            val f = fix
            val mps = if (f != null && f.hasSpeed()) f.speed.toDouble() else 0.0
            val over = limit > 0 && GpsMath.speedIn(mps, metric) > limit
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(GpsMath.speed(mps, metric), fontSize = 88.sp, fontWeight = FontWeight.Bold, color = if (over) Danger else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("gps-speed"))
                        Text(" " + GpsMath.speedUnit(metric), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Handy.palette.textSecondary, modifier = Modifier.padding(bottom = 16.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HChip("mph", !metric) { metric = false; prefs.edit().putBoolean("metric", false).apply() }
                        Box(Modifier.size(6.dp))
                        HChip("km/h", metric) { metric = true; prefs.edit().putBoolean("metric", true).apply() }
                        Box(Modifier.weight(1f))
                        HSecondaryButton("HUD", Modifier.size(width = 96.dp, height = 44.dp).testTag("gps-hud")) { hud = true }
                    }
                }
            }
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row {
                        Text("⚠️ " + t("Speed warning"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        Text(if (limit > 0) "${limit.toInt()} ${GpsMath.speedUnit(metric)}" else t("Off"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.testTag("gps-limit"))
                    }
                    ChipRow {
                        HChip("Off", limit == 0.0) { limit = 0.0; prefs.edit().putFloat("speedLimit", 0f).apply() }
                        GpsMath.warnChoices(metric).forEach { v -> HChip("$v", limit.toInt() == v) { limit = v.toDouble(); prefs.edit().putFloat("speedLimit", v.toFloat()).apply() } }
                    }
                    Text(t("Chimes once when you go over, and the number turns red. Works while this screen or the HUD is open."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    HSecondaryButton("Test run — hear the chime", Modifier.fillMaxWidth().testTag("gps-speed-test")) { chime() }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile("Heading", if (f != null && f.hasBearing()) "${f.bearing.toInt()}° ${GpsMath.cardinal(f.bearing.toDouble())}" else "—", Modifier.weight(1f))
                Tile("Altitude", if (f != null && f.hasAltitude()) GpsMath.altitude(f.altitude, metric) else "—", Modifier.weight(1f))
                Tile("GPS ±", if (f != null && f.hasAccuracy()) (if (metric) "${f.accuracy.toInt()} m" else "${(f.accuracy * 3.28).toInt()} ft") else "—", Modifier.weight(1f))
            }
            TripCard(metric)
            Text(t("Speed comes from GPS, so it lags a second and reads low under trees or between tall buildings. Trip tracking pauses when you leave the app."),
                fontSize = 12.sp, color = Handy.palette.textSecondary)
        }
    }
    if (hud) Hud(metric) { hud = false }
}

@Composable
private fun Section(title: String, sub: String) {
    Column(Modifier.padding(top = 8.dp)) {
        Text(t(title), fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = MaterialTheme.colorScheme.onBackground)
        Text(t(sub), fontSize = 12.sp, color = Handy.palette.textSecondary)
    }
}

@Composable
private fun Tile(k: String, v: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(v, fontWeight = FontWeight.SemiBold, maxLines = 1, color = MaterialTheme.colorScheme.onSurface)
        Text(t(k), fontSize = 11.sp, color = Handy.palette.textSecondary)
    }
}

@Composable
private fun TripCard(metric: Boolean) {
    GpsFeed.tripTick.intValue   // read so the page redraws on every fix
    var running by remember { mutableStateOf(GpsFeed.trip.running) }
    val tr = GpsFeed.trip
    HCard(Modifier.fillMaxWidth().testTag("gps-trip")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("Trip"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                TextButton({ tr.running = !tr.running; running = tr.running }, Modifier.testTag("gps-trip-pause")) { Text(t(if (running) "Pause" else "Resume"), color = HandyColors.Accent) }
                TextButton({ tr.reset(); GpsFeed.tripTick.intValue++ }, Modifier.testTag("gps-trip-reset")) { Text(t("Reset"), color = HandyColors.Accent) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Tile("Distance", GpsMath.distanceText(tr.distance, metric), Modifier.weight(1f).testTag("gps-trip-distance"))
                Tile("Moving", GpsMath.duration(tr.movingSeconds), Modifier.weight(1f))
                Tile("Max", GpsMath.speed(tr.maxSpeed, metric) + " " + GpsMath.speedUnit(metric), Modifier.weight(1f))
                Tile("Average", GpsMath.speed(tr.averageSpeed, metric) + " " + GpsMath.speedUnit(metric), Modifier.weight(1f))
            }
        }
    }
}

/** Find my car: the saved spot, how far it is and the meter if one runs. Parking itself has one page, Where I Parked, and this opens it. */
@Composable
private fun ParkCard(openTool: ((String) -> Unit)?) {
    val ctx = LocalContext.current
    val p = remember { ctx.getSharedPreferences("parked_spot", 0) }
    val fix by GpsFeed.fix
    val has = p.contains("lat")
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (has) {
                val at = p.getLong("at", 0L)
                Text("🚗 " + t("Your car") + (if (at > 0) " · " + Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalTime().format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)) else ""),
                    fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                val f = fix
                if (f != null) Text(I18n.fmt("%@ away", GpsMath.distanceText(GpsMath.distance(f.latitude, f.longitude, p.getFloat("lat", 0f).toDouble(), p.getFloat("lon", 0f).toDouble()),
                    GpsMath.regionUsesMetric())), color = HandyColors.Accent, modifier = Modifier.testTag("gps-car-away"))
                HPrimaryButton("Walk me back", Modifier.testTag("gps-walk")) { openTool?.invoke("parked") }
            } else {
                Text(t("Leaving the car? Save the spot and Tenzy walks you back to it later."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                HPrimaryButton("Park here — remember this spot", Modifier.testTag("gps-park")) { openTool?.invoke("parked") }
            }
            val ends = GpsMeter.ends(ctx)
            TextButton({ openTool?.invoke("parked") }, Modifier.testTag("gps-meter-open")) {
                Text("⏱ " + (if (ends != null) t("Runs out at") + " " + Instant.ofEpochMilli(ends).atZone(ZoneId.systemDefault()).toLocalTime().format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)) else t("Parking meter")), color = HandyColors.Accent)
            }
        }
    }
}

/** Paid parking: when it runs out and a heads-up before. Set once; Test run shows the alert. */
@Composable
internal fun MeterCard() {
    val ctx = LocalContext.current
    var ends by remember { mutableLongStateOf(GpsMeter.ends(ctx) ?: 0L) }
    var lead by remember { mutableIntStateOf(GpsMeter.lead(ctx)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var notifOff by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> notifOff = !ok }
    fun ensure(): Boolean {
        if (Permissions.canPostNotifications(ctx)) return true
        if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else notifOff = true
        return false
    }
    LaunchedEffect(ends) { while (ends > 0) { now = System.currentTimeMillis(); if (now >= ends) { ends = 0L; break }; delay(1000) } }
    fun setTo(ms: Long) { ensure(); GpsMeter.set(ctx, ms, lead); ends = ms; HandyHaptics.success(ctx) }
    HCard(Modifier.fillMaxWidth().testTag("gps-meter")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("⏱ " + t("Parking meter"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            if (ends > 0) {
                val at = Instant.ofEpochMilli(ends).atZone(ZoneId.systemDefault()).toLocalTime().format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
                Text(I18n.fmt("Runs out at %1\$@ · we'll remind you %2\$d min before", at, lead), fontWeight = FontWeight.SemiBold, color = HandyColors.Accent)
                Text(GpsMath.duration(((ends - now) / 1000.0).coerceAtLeast(0.0)), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("gps-meter-left"))
                TextButton({ GpsMeter.cancel(ctx); ends = 0L }, Modifier.testTag("gps-meter-cancel")) { Text(t("Cancel the reminder"), color = HandyColors.Accent) }
            } else {
                Text(t("Paid parking? Tell Tenzy when it runs out and get a heads-up in time to walk back."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                ChipRow { GpsMath.meterLengths.forEach { (m, l) -> HChip(l, false) { setTo(System.currentTimeMillis() + m * 60_000L) } } }
                TextButton({
                    val c = java.time.LocalTime.now().plusHours(1)
                    TimePickerDialog(ctx, { _, h, m ->
                        var at = java.time.LocalDate.now().atTime(h, m)
                        if (!at.isAfter(java.time.LocalDateTime.now())) at = at.plusDays(1)
                        setTo(at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
                    }, c.hour, c.minute, android.text.format.DateFormat.is24HourFormat(ctx)).show()
                }, Modifier.testTag("gps-meter-at")) { Text(t("Or runs out at…"), color = HandyColors.Accent) }
            }
            com.handytools.app.ui.ChipFlow(verticalAlignment = Alignment.CenterVertically) {
                Text(t("Remind me"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                Box(Modifier.size(8.dp))
                ChipRow { GpsMath.meterLeads.forEach { m -> HChip("$m " + t("min before"), lead == m) { lead = m; GpsMeter.setLead(ctx, m) } } }
            }
            if (notifOff) TextButton({ runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
                Text(t("Notifications are off for Tenzy — open Settings"), color = HandyColors.Accent)
            }
            HSecondaryButton("Test run", Modifier.fillMaxWidth().testTag("gps-meter-test")) { if (ensure()) { GpsMeter.post(ctx, end = false, test = true); sent = true } }
            if (sent) Text(t("Test sent — it's in your notifications now."), fontSize = 12.sp, color = HandyColors.Accent)
        }
    }
}

/** The windshield HUD: huge green speed on black, mirrored so it reads right in the glass; screen kept on and bright. */
@Composable
private fun Hud(metric: Boolean, onClose: () -> Unit) {
    var mirrored by remember { mutableStateOf(true) }
    val fix by GpsFeed.fix
    GpsFeed.tripTick.intValue   // read so the page redraws on every fix
    com.handytools.app.ui.SolidDialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        DisposableEffect(Unit) {
            val w = (view.parent as? DialogWindowProvider)?.window
            w?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            w?.attributes = w?.attributes?.apply { screenBrightness = 1f }
            onDispose { }
        }
        Box(Modifier.fillMaxSize().background(Color.Black).testTag("gps-hud-screen")) {
            val f = fix
            val green = Color(0xFF4DFF66)
            Column(Modifier.align(Alignment.Center).graphicsLayer { scaleX = if (mirrored) -1f else 1f }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(GpsMath.speed(if (f != null && f.hasSpeed()) f.speed.toDouble() else 0.0, metric), fontSize = 170.sp, fontWeight = FontWeight.Black, color = green)
                Text(GpsMath.speedUnit(metric), fontSize = 34.sp, fontWeight = FontWeight.SemiBold, color = green)
                Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                    if (f != null && f.hasBearing()) Text(GpsMath.cardinal(f.bearing.toDouble()), fontSize = 40.sp, fontWeight = FontWeight.Bold, color = green.copy(alpha = 0.7f))
                    Text(GpsMath.distanceText(GpsFeed.trip.distance, metric), fontSize = 40.sp, fontWeight = FontWeight.Bold, color = green.copy(alpha = 0.7f))
                }
            }
            Box(Modifier.align(Alignment.TopStart).padding(20.dp).size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable(onClick = onClose)
                .semantics { contentDescription = t("Close HUD") }, contentAlignment = Alignment.Center) { Text("✕", color = Color.White, fontSize = 18.sp) }
            Box(Modifier.align(Alignment.TopEnd).padding(20.dp).size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable { mirrored = !mirrored }
                .semantics { contentDescription = t("Mirror") }.testTag("gps-hud-mirror"), contentAlignment = Alignment.Center) { Text("⇋", color = Color.White, fontSize = 20.sp) }
            Text(t(if (mirrored) "Mirrored for the windshield · tap to flip" else "Normal view"), Modifier.align(Alignment.BottomCenter).padding(24.dp), fontSize = 12.sp, color = Color.White.copy(alpha = 0.4f))
        }
    }
}
