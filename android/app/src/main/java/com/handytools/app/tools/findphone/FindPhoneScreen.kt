package com.handytools.app.tools.findphone

import android.Manifest
import android.app.KeyguardManager
import android.app.WallpaperManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.text.TextPaint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.handytools.app.I18n.t
import com.handytools.app.ui.BigToggle
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.SliderRow
import java.text.DateFormat
import java.util.Date

/**
 * Phone safety (Manan, 14 Dec; was Find My Phone, twin of iOS FindPhoneView): one page, one screen. The one lime button,
 * then what it watches for in his order (picked up, unplugged, clap or whistle), then "somewhere else? Find My Device".
 * Everything set once sits under More options, so the first screen never scrolls.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FindPhoneScreen() {
    val ctx = LocalContext.current
    val prefs = remember { FindPhoneSettings.prefs(ctx) }
    val mode by FindPhoneService.mode.collectAsState()
    val reason by FindPhoneService.reason.collectAsState()
    val until by FindPhoneService.until.collectAsState()
    val ringingNow by FindPhoneService.ringingNow.collectAsState()
    val stopNote by FindPhoneService.stopNote.collectAsState()
    remember { FindPhoneService.loadLastRang(ctx); 0 }
    val lastRang by FindPhoneService.lastRang.collectAsState()
    var claps by remember { mutableStateOf(FindPhoneSettings.claps(ctx)) }
    var whistle by remember { mutableStateOf(FindPhoneSettings.whistle(ctx)) }
    var sens by remember { mutableStateOf(FindPhoneSettings.sensitivity(ctx).toFloat()) }
    var hours by remember { mutableStateOf(FindPhoneSettings.hours(ctx)) }
    var flash by remember { mutableStateOf(FindPhoneSettings.flash(ctx)) }
    var guardPickup by remember { mutableStateOf(FindPhoneSettings.guardPickup(ctx)) }
    var guardUnplug by remember { mutableStateOf(FindPhoneSettings.guardUnplug(ctx)) }
    var alwaysReady by remember { mutableStateOf(FindPhoneSettings.alwaysReady(ctx)) }
    var evening by remember { mutableStateOf(FindPhoneSettings.remindEvening(ctx)) }
    var micDenied by remember { mutableStateOf(false) }
    var notifyDenied by remember { mutableStateOf(false) }
    var needsCharger by remember { mutableStateOf(false) }
    var showLost by remember { mutableStateOf(false) }
    var pendingTest by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var howOpen by remember { mutableStateOf(!prefs.getBoolean("howSeen", false)) }
    LaunchedEffect(Unit) { prefs.edit().putBoolean("howSeen", true).apply() }
    val guarding = guardPickup || guardUnplug
    val ears = claps || whistle
    val busy = mode == FindPhoneService.Mode.LISTENING || mode == FindPhoneService.Mode.RINGING

    fun isPlugged(): Boolean {
        val i = ctx.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        return (i?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    }
    fun go(test: Boolean) {
        if (!test && guardUnplug) {
            needsCharger = !isPlugged()
            if (needsCharger && !guardPickup) return
        } else needsCharger = false
        FindPhoneService.start(ctx, test)
    }

    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        val ok = r[Manifest.permission.RECORD_AUDIO] == true
        micDenied = !ok
        if (ok) go(pendingTest)
    }
    fun turnOn(test: Boolean) {
        pendingTest = test
        val need = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) need += Manifest.permission.RECORD_AUDIO
        if (!test && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) need += Manifest.permission.POST_NOTIFICATIONS
        if (need.isEmpty()) go(test) else askMic.launch(need.toTypedArray())
    }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        notifyDenied = !ok
        evening = ok
        prefs.edit().putBoolean("remindEvening", ok).apply()
        FindPhoneNudge.arm(ctx, mode == FindPhoneService.Mode.OFF)
    }
    fun setEvening(on: Boolean) {
        if (on && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askNotify.launch(Manifest.permission.POST_NOTIFICATIONS); return
        }
        evening = on
        prefs.edit().putBoolean("remindEvening", on).apply()
        FindPhoneNudge.arm(ctx, mode == FindPhoneService.Mode.OFF)
    }
    // A guard alarm stops only after the phone's own lock (PIN, pattern, fingerprint or face).
    val unlock = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) FindPhoneService.found(ctx)
    }
    fun found() {
        if (FindPhoneService.isThief(reason)) {
            val km = ctx.getSystemService(KeyguardManager::class.java)
            @Suppress("DEPRECATION")
            val i = if (km?.isDeviceSecure == true) km.createConfirmDeviceCredentialIntent(t("Stop the alarm"), null) else null
            if (i != null) unlock.launch(i) else FindPhoneService.found(ctx)
        } else FindPhoneService.found(ctx)
    }
    fun openFindMyDevice() {
        val app = ctx.packageManager.getLaunchIntentForPackage("com.google.android.apps.adm")
        val i = app ?: android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse("https://www.google.com/android/find"))
        runCatching { ctx.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    if (showLost) { LostScreenEditor(onClose = { showLost = false }); return }

    PowerToolPage("findphone") {
        HCard(onClick = { howOpen = !howOpen }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(t("How to use") + if (howOpen) "  ▴" else "  ▾", fontWeight = FontWeight.SemiBold)
                if (howOpen) {
                    listOf("Turn it on before you put your phone down.",
                        "Picked up or unplugged? A loud alarm only you can stop.",
                        "Lost in the couch? Clap 3 times or whistle. It rings, even on silent.").forEachIndexed { i, line ->
                        Text("${i + 1}. " + t(line), color = Handy.palette.textSecondary, fontSize = 13.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        HCard {
            Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ringingNow) {
                    val thief = FindPhoneService.isThief(reason)
                    Text(if (thief) "🚨" else "📣", fontSize = 48.sp)
                    Text(t(if (thief) (if (reason == "moved") "Someone picked up your phone." else "Someone unplugged your phone.") else "Here I am!"),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    HPrimaryButton(if (thief) "Stop alarm" else "Found it") { found() }
                } else {
                    Text(t(if (busy) "On" else "Off"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (busy) {
                        Text(until?.let { t("Stops at") + " " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it)) } ?: t("Until I stop it"),
                            color = Handy.palette.textSecondary, fontSize = 13.sp)
                        HSecondaryButton("Turn off") { FindPhoneService.turnOff(ctx) }
                    } else {
                        HPrimaryButton("Turn on", enabled = (ears || guarding) && mode == FindPhoneService.Mode.OFF) { turnOn(false) }
                    }
                    lastRang?.let { Text(it, color = Handy.palette.textSecondary, fontSize = 12.sp, maxLines = 1) }
                }
            }
        }
        stopNote?.let { note ->
            Spacer(Modifier.height(10.dp))
            HCard { Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("⚠ " + t("Listening stopped"), fontWeight = FontWeight.SemiBold, color = HandyColors.Danger)
                Text(note, color = Handy.palette.textSecondary, fontSize = 13.sp)
            } }
        }
        if (micDenied) {
            Spacer(Modifier.height(10.dp))
            HCard { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("Tenzy needs the microphone to hear you clap."), fontWeight = FontWeight.SemiBold)
                HSecondaryButton("Open Settings") {
                    ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))
                }
            } }
        }
        Spacer(Modifier.height(10.dp))
        HCard {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) {
                fun save(k: String, v: Boolean) = prefs.edit().putBoolean(k, v).apply()
                BigToggle(t("Alarm if someone picks it up"), guardPickup) { if (!busy) { guardPickup = it; save("guardPickup", it) } }
                BigToggle(t("Alarm if someone unplugs it"), guardUnplug) { if (!busy) { guardUnplug = it; save("guardUnplug", it) } }
                Text(t("In a café, a library or on a train."), color = Handy.palette.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                if (needsCharger) Text(t("Plug in your charger first, then turn it on."), color = HandyColors.Danger, fontSize = 13.sp)
                BigToggle(t("Clap or whistle to make it ring"), ears) { if (!busy) { claps = it; whistle = it; save("claps", it); save("whistle", it) } }
                if (busy) NoteText(t("Turn it off to change these."))
            }
        }
        Spacer(Modifier.height(10.dp))
        HCard(onClick = { openFindMyDevice() }) {
            Text(t("Phone somewhere else? Open Find My Device") + "  ↗", fontWeight = FontWeight.SemiBold, maxLines = 1,
                modifier = Modifier.fillMaxWidth().padding(14.dp))
        }
        Spacer(Modifier.height(6.dp))
        HCard(onClick = { more = !more }) {
            Text(t("More options") + if (more) "  ▴" else "  ▾", fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth().padding(14.dp))
        }
        if (more) {
            Spacer(Modifier.height(10.dp))
            HCard {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    fun save(k: String, v: Boolean) = prefs.edit().putBoolean(k, v).apply()
                    BigToggle(t("Always ready"), alwaysReady) { alwaysReady = it; save("alwaysReady", it) }
                    Text(t("Turns itself back on every time you open Tenzy, until you turn it off."), color = Handy.palette.textSecondary, fontSize = 12.sp)
                    BigToggle(t("Remind me at 8 PM if it's off"), evening) { setEvening(it) }
                    if (notifyDenied) {
                        Text(t("Notifications are off for Tenzy"), color = HandyColors.Danger, fontSize = 13.sp)
                        HSecondaryButton("Open notification settings") {
                            ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                        }
                    }
                    BigToggle(t("Flash the light too"), flash) { if (!busy) { flash = it; save("flash", it) } }
                    SliderRow(t("How far away"), t(if (sens < 0.85f) "Same room" else if (sens < 1.4f) "Next room" else "Across the house"), sens,
                        onChange = { if (!busy) sens = it }, range = 0.6f..1.8f, onFinished = { prefs.edit().putFloat("sens", sens).apply() })
                    Text(t("Keep listening for"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                        listOf(1 to "1 hour", 4 to "4 hours", 8 to "8 hours", 0 to "Until I stop it").forEach { (h, label) ->
                            HChip(t(label), selected = hours == h) { if (!busy) { hours = h; prefs.edit().putInt("hours", h).apply() } }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            HCard {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (mode) {
                        FindPhoneService.Mode.TESTING -> {
                            Text(t("Clap 3 times or whistle now…"), fontWeight = FontWeight.SemiBold)
                            HSecondaryButton("Cancel") { FindPhoneService.stop(ctx) }
                        }
                        FindPhoneService.Mode.HEARD_TEST -> {
                            Text("✓ " + t("Heard you! It works from where you are."), fontWeight = FontWeight.SemiBold, color = HandyColors.Success)
                            HSecondaryButton("Done") { FindPhoneService.stop(ctx) }
                        }
                        else -> {
                            HSecondaryButton("Test run", enabled = mode == FindPhoneService.Mode.OFF && ears) { turnOn(true) }
                            NoteText(t("Try it from where you'd usually be: clap 3 times or whistle, and you'll hear a short chime."))
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            HCard(onClick = { showLost = true }) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text(t("Make an “If found, call…” lock screen"), fontWeight = FontWeight.SemiBold)
                    Text(t("Whoever finds your phone can call you without unlocking it."), color = Handy.palette.textSecondary, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            NoteText(t("Heard on your phone only — nothing is recorded or sent. While it listens you'll see a notification and the microphone indicator. It keeps listening with the screen locked. Listening uses some battery; it stops by itself after the time you pick."))
        }
    }
}

/** Draws the "If found, please call" picture at the screen's own size (twin of iOS LostScreen.render). */
object LostScreen {
    fun render(phone: String, note: String, photo: Bitmap?, w: Int, h: Int, title: String): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (photo != null && photo.width > 0 && photo.height > 0) {
            val s = maxOf(w.toFloat() / photo.width, h.toFloat() / photo.height)
            val pw = photo.width * s; val ph = photo.height * s
            c.drawBitmap(photo, null, RectF((w - pw) / 2, (h - ph) / 2, (w + pw) / 2, (h + ph) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            val p = Paint().apply { shader = LinearGradient(0f, 0f, w * 0.4f, h.toFloat(), 0xFF4A33D9.toInt(), 0xFF140F38.toInt(), Shader.TileMode.CLAMP) }
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        }
        val cw = w * 0.84f; val ch = h * 0.17f
        val card = RectF((w - cw) / 2, h * 0.58f, (w + cw) / 2, h * 0.58f + ch)
        c.drawRoundRect(card, w * 0.06f, w * 0.06f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x8C000000.toInt() })
        val u = w / 100f
        fun line(s: String, size: Float, bold: Boolean, y: Float) {
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt(); textSize = size; textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
            }
            // Shrink long lines to fit the card.
            while (tp.measureText(s) > card.width() - 24 && tp.textSize > 8) tp.textSize -= 1
            c.drawText(s, card.centerX(), y + size, tp)
        }
        line(title, u * 5.2f, true, card.top + ch * 0.12f)
        line(phone, u * 8.6f, true, card.top + ch * 0.36f)
        if (note.isNotEmpty()) line(note, u * 4.4f, false, card.top + ch * 0.68f)
        return out
    }
}

@Composable
private fun LostScreenEditor(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("findphone", 0) }
    var phone by remember { mutableStateOf(prefs.getString("lost.phone", "") ?: "") }
    var note by remember { mutableStateOf(prefs.getString("lost.note", "") ?: "") }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var done by remember { mutableStateOf<String?>(null) }
    val dm = ctx.resources.displayMetrics
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) photo = runCatching { ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 }) } }.getOrNull()
        done = null
    }
    val preview = remember(phone, note, photo) {
        LostScreen.render(phone.ifEmpty { "(555) 010-0000" }, note, photo, dm.widthPixels / 3, dm.heightPixels / 3, t("If found, please call"))
    }
    androidx.activity.compose.BackHandler { onClose() }
    PowerToolPage("findphone") {
        OutlinedTextField(phone, { phone = it; done = null; prefs.edit().putString("lost.phone", it).apply() },
            label = { Text(t("A number to call (a friend's or your partner's)")) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(note, { note = it; done = null; prefs.edit().putString("lost.note", it).apply() },
            label = { Text(t("Optional line, like “Reward offered”")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        HSecondaryButton(if (photo == null) "Use one of your photos behind it" else "Choose another photo") {
            pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        Spacer(Modifier.height(10.dp))
        Image(preview.asImageBitmap(), null, contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).clip(RoundedCornerShape(22.dp)))
        Spacer(Modifier.height(10.dp))
        HPrimaryButton("Set as lock screen", enabled = phone.count { it.isDigit() } >= 6) {
            val full = LostScreen.render(phone, note, photo, dm.widthPixels, dm.heightPixels, t("If found, please call"))
            done = runCatching {
                WallpaperManager.getInstance(ctx).setBitmap(full, null, true, WallpaperManager.FLAG_LOCK)
                t("Done. Lock your phone to see it.")
            }.getOrElse { t("Tenzy couldn't set the lock screen on this phone.") }
        }
        done?.let { Spacer(Modifier.height(8.dp)); Text(it, fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(8.dp))
        HSecondaryButton("Close") { onClose() }
    }
}
