package com.handytools.app.tools.power

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bed
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Forest
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Thunderstorm
import androidx.compose.material.icons.outlined.Toys
import androidx.compose.material.icons.outlined.Train
import androidx.compose.material.icons.outlined.Umbrella
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.Permissions
import com.handytools.app.tools.Share
import com.handytools.app.ui.BigToggle
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.PowerToolPage
import java.text.DateFormat
import java.util.Date

private fun t(s: String) = I18n.t(s)

fun restIcon(k: NoiseSynth.Kind): ImageVector = when (k) {
    NoiseSynth.Kind.WHITE -> Icons.Outlined.GraphicEq; NoiseSynth.Kind.PINK -> Icons.Outlined.Equalizer; NoiseSynth.Kind.BROWN -> Icons.Outlined.BlurOn
    NoiseSynth.Kind.FAN -> Icons.Outlined.Toys; NoiseSynth.Kind.RAIN -> Icons.Outlined.Umbrella; NoiseSynth.Kind.OCEAN -> Icons.Outlined.Waves
    NoiseSynth.Kind.THUNDER -> Icons.Outlined.Thunderstorm; NoiseSynth.Kind.STREAM -> Icons.Outlined.WaterDrop; NoiseSynth.Kind.WIND -> Icons.Outlined.Air
    NoiseSynth.Kind.FOREST -> Icons.Outlined.Forest; NoiseSynth.Kind.CRICKETS -> Icons.Outlined.NightsStay; NoiseSynth.Kind.CAMPFIRE -> Icons.Outlined.LocalFireDepartment
    NoiseSynth.Kind.CABIN -> Icons.Outlined.Flight; NoiseSynth.Kind.TRAIN -> Icons.Outlined.Train; NoiseSynth.Kind.BOWL -> Icons.Outlined.RadioButtonChecked
    NoiseSynth.Kind.PAD -> Icons.Outlined.AutoAwesome; NoiseSynth.Kind.CHIMES -> Icons.Outlined.NotificationsNone; NoiseSynth.Kind.MUSIC_BOX -> Icons.Outlined.MusicNote
    NoiseSynth.Kind.HEARTBEAT -> Icons.Outlined.FavoriteBorder; NoiseSynth.Kind.WOMB -> Icons.Outlined.Bedtime; NoiseSynth.Kind.ROOF_RAIN -> Icons.Outlined.Home
}

private fun mixIcon(id: String): ImageVector = when (id) {
    "cabin" -> Icons.Outlined.Home; "summer" -> Icons.Outlined.NightsStay; "beach" -> Icons.Outlined.Waves
    "deep" -> Icons.Outlined.Bed; "meditate" -> Icons.Outlined.SelfImprovement; else -> Icons.Outlined.ChildCare
}

private fun tint(g: NoiseSynth.Group): List<Color> = when (g) {
    NoiseSynth.Group.NATURE -> listOf(Color(0xFF138A6B), Color(0xFF34B37E))
    NoiseSynth.Group.NOISE -> listOf(Color(0xFF3446A0), Color(0xFF6274E0))
    NoiseSynth.Group.CALM -> listOf(Color(0xFF7B3FA8), Color(0xFFD9578F))
}

private fun mixColors(id: String): List<Color> = when (id) {
    "cabin" -> listOf(Color(0xFF8A3B12), Color(0xFFD9772B)); "summer" -> listOf(Color(0xFF0F2A4A), Color(0xFF2E6B5E))
    "beach" -> listOf(Color(0xFF0B4F79), Color(0xFF2BA3C4)); "deep" -> listOf(Color(0xFF1B1D3F), Color(0xFF4B3F8F))
    "meditate" -> listOf(Color(0xFF5B2C83), Color(0xFFC2588F)); else -> listOf(Color(0xFF6A4C93), Color(0xFFE59CB5))
}

private fun duration(sec: Double): String {
    val s = sec.toInt()
    return when { s >= 3600 -> "${s / 3600} h ${(s % 3600) / 60} min"; s >= 60 -> "${s / 60} min ${s % 60} s"; else -> "$s s" }
}

private fun hourLabel(h: Int): String = java.time.LocalTime.of(h, 0).format(java.time.format.DateTimeFormatter.ofPattern("ha", java.util.Locale.getDefault())).lowercase()

/**
 * Sleep Sounds (the iPhone's RestView, ported 14 Dec): 21 sounds made live on the phone — nature, noise and calm —
 * mixed three at a time with their own levels, six ready-made mixes, a sleep timer that fades out, a nightly bedtime
 * nudge with a Test run, and a night recorder that keeps only the noisy moments with a by-the-hour look at the night.
 */
@Composable
fun RestToolScreen() {
    val ctx = LocalContext.current
    remember { RestAudio.load(ctx); NightRecorder.load(ctx); 0 }
    var tab by remember { mutableIntStateOf(0) }
    PowerToolPage("rest", tabs = listOf("Sounds", "Night recorder"), selected = tab, onTab = { tab = it }, compactHeader = true) {
        if (tab == 0) SoundsPanel() else RecorderPanel()
    }
}

@Composable
private fun SoundsPanel() {
    val ctx = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        MixCard()
        Shelf("Ready-made mixes", "One tap plays sounds that belong together.")
        ThreeUp(NoiseSynth.mixes.size) { i -> MixTile(NoiseSynth.mixes[i]) }
        NoiseSynth.Group.entries.forEach { g ->
            Shelf(g.title, g.blurb)
            ThreeUp(g.kinds.size) { i -> SoundTile(g.kinds[i]) }
        }
        Text(t("Keeps playing with the screen locked. Every sound is made live on your phone, so it never loops. Brown, Fan and Roof rain mask traffic and snoring best."),
            fontSize = 12.sp, color = Handy.palette.textSecondary)
        BedtimeCard()
    }
}

@Composable
private fun Shelf(title: String, blurb: String) {
    Column {
        Text(t(title), fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface)
        Text(t(blurb), fontSize = 12.sp, color = Handy.palette.textSecondary)
    }
}

/** Equal-width rows of three, so every shelf lines up (a short last row keeps its spacing). No sideways scrolling. */
@Composable
private fun ThreeUp(count: Int, cell: @Composable (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in 0 until count step 3) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in row until row + 3) Box(Modifier.weight(1f)) { if (i < count) cell(i) }
            }
        }
    }
}

/** The hero: what's playing, each sound's own level, one big play button, volume and the sleep timer. */
@Composable
private fun MixCard() {
    val ctx = LocalContext.current
    val layers by RestAudio.layers.collectAsState()
    val playing by RestAudio.playing.collectAsState()
    val volume by RestAudio.volume.collectAsState()
    val note by RestAudio.note.collectAsState()
    val shape = RoundedCornerShape(24.dp)
    Box(Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(Color(0xFF12143A), Color(0xFF2A2266), Color(0xFF5A2D7E))))
        .border(1.dp, Color.White.copy(alpha = 0.12f), shape)) {
        Stars(Modifier.matchParentSize(), if (playing) 1f else 0.55f)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t(if (playing) "Now playing" else "Your mix").uppercase(), fontSize = 11.sp, color = Color.White.copy(alpha = 0.7f), letterSpacing = 0.8.sp)
                    Text(if (layers.isEmpty()) t("Pick up to three sounds") else RestAudio.title, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("rest-title"))
                }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(56.dp).clip(CircleShape).background(Color.White).clickable { RestAudio.playPause(ctx) }
                    .semantics { contentDescription = t(if (playing) "Pause" else "Play") }.testTag("rest-play"), contentAlignment = Alignment.Center) {
                    Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null, Modifier.size(30.dp), tint = Color(0xFF2A1F5C))
                }
            }
            if (layers.isEmpty()) Text(t("Tap sounds below to layer them — rain with a crackling fire, waves with a breeze. Each gets its own level."),
                fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f))
            else layers.forEach { l ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("rest-layer")) {
                    Box(Modifier.size(32.dp).clip(CircleShape).background(Brush.linearGradient(tint(l.kind.group))), contentAlignment = Alignment.Center) {
                        Icon(restIcon(l.kind), null, Modifier.size(16.dp), tint = Color.White)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(t(l.kind.title), Modifier.width(88.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Slider(value = l.level.toFloat(), onValueChange = { RestAudio.setLevel(ctx, l.kind, it) }, valueRange = 0.05f..1f,
                        modifier = Modifier.weight(1f).semantics { contentDescription = t(l.kind.title) + " " + t("level") },
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.25f)))
                    Box(Modifier.size(44.dp).clickable { RestAudio.remove(ctx, l.kind) }.semantics { contentDescription = t("Remove") + " " + t(l.kind.title) },
                        contentAlignment = Alignment.Center) {
                        Box(Modifier.size(28.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Close, null, Modifier.size(14.dp), tint = Color.White)
                        }
                    }
                }
            }
            note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 12.sp, color = Color.White.copy(alpha = 0.85f)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                com.handytools.app.ui.WholeWords(t("Volume"), Modifier.width(64.dp), MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), Color.White.copy(alpha = 0.85f), maxLines = 1)
                Slider(value = volume, onValueChange = { RestAudio.setVolume(ctx, it) }, modifier = Modifier.weight(1f).semantics { contentDescription = t("Volume") },
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.25f)))
            }
            TimerRow()
        }
    }
}

@Composable
private fun TimerRow() {
    val ctx = LocalContext.current
    val minutes by RestAudio.timerMinutes.collectAsState()
    val left by RestAudio.remaining.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row {
            Text(t("Sleep timer"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.weight(1f))
            left?.let { Text(t("fades out in") + " " + duration(it.toDouble()), fontSize = 12.sp, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.testTag("rest-left")) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0, 15, 30, 45, 60, 90).forEach { m ->
                val on = minutes == m
                Box(Modifier.weight(1f).heightIn(min = 36.dp).clip(CircleShape).background(if (on) Color.White else Color.White.copy(alpha = 0.14f))
                    .clickable { RestAudio.setTimer(ctx, m) }.semantics { contentDescription = (if (m == 0) t("Off") else com.handytools.app.I18n.f("%@ min", m)) + if (on) ", " + t("selected") else "" }
                    .testTag("rest-timer-$m"), contentAlignment = Alignment.Center) {
                    Text(if (m == 0) t("Off") else "$m", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (on) Color(0xFF2A1F5C) else Color.White, maxLines = 1)
                }
            }
        }
    }
}

/** A quiet sky of stars for the Your mix card — fixed positions, drawn once. */
@Composable
private fun Stars(modifier: Modifier, alpha: Float) {
    Canvas(modifier) {
        var seed = 0x5EEDL
        fun next(): Float { seed = seed * 6364136223846793005L + 1442695040888963407L; return ((seed ushr 33).toDouble() / (1L shl 31).toDouble()).toFloat() }
        repeat(46) {
            val p = Offset(next() * size.width, next() * size.height)
            val r = 0.5f + next() * 1.3f
            drawCircle(Color.White.copy(alpha = (0.25f + 0.55f * next()) * alpha), r * density, p)
        }
    }
}

@Composable
private fun SoundTile(k: NoiseSynth.Kind) {
    val ctx = LocalContext.current
    val layers by RestAudio.layers.collectAsState()
    val playing by RestAudio.playing.collectAsState()
    val on = layers.any { it.kind == k }
    val colors = tint(k.group)
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxWidth().heightIn(min = 92.dp).clip(shape)
        .background(if (on) Brush.linearGradient(colors) else Brush.linearGradient(listOf(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.surface)))
        .border(1.dp, if (on) Color.White.copy(alpha = 0.22f) else Handy.palette.border, shape)
        .clickable { RestAudio.toggle(ctx, k) }
        .semantics { contentDescription = t(k.title) + if (on) ", " + t("In your mix") else "" }.testTag("rest-sound-${k.name}")
        .padding(horizontal = 6.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(if (on) Color.White.copy(alpha = 0.18f) else colors[0].copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(restIcon(k), null, Modifier.size(20.dp), tint = if (on) Color.White else colors[0])
        }
        Text(t(k.title) + if (on && playing) " ♪" else "", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = if (on) Color.White else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MixTile(m: NoiseSynth.Mix) {
    val ctx = LocalContext.current
    val layers by RestAudio.layers.collectAsState()
    val playing by RestAudio.playing.collectAsState()
    val on = playing && NoiseSynth.isMix(layers, m)
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxWidth().heightIn(min = 108.dp).clip(shape).background(Brush.linearGradient(mixColors(m.id)))
        .border(if (on) 2.dp else 1.dp, Color.White.copy(alpha = if (on) 0.9f else 0.15f), shape)
        .clickable { RestAudio.play(ctx, m) }
        .semantics { contentDescription = t(m.title) + ", " + if (on) t("Playing") else m.layers.joinToString(", ") { t(it.first.title) } }
        .testTag("rest-mix-${m.id}").padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(mixIcon(m.id), null, Modifier.size(20.dp), tint = Color.White)
        Spacer(Modifier.height(4.dp))
        com.handytools.app.ui.WholeWords(t(m.title), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold), color = Color.White, maxLines = 2)
        Text(m.layers.joinToString(" · ") { t(it.first.title) }, fontSize = 10.sp, lineHeight = 13.sp, color = Color.White.copy(alpha = 0.82f))
    }
}

/** A nightly "time to wind down" nudge — set once, Test run proves it. */
@Composable
private fun BedtimeCard() {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(Bedtime.on(ctx)) }
    var hour by remember { mutableIntStateOf(Bedtime.hour(ctx)) }
    var minute by remember { mutableIntStateOf(Bedtime.minute(ctx)) }
    var notifOff by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) { notifOff = true; on = false; Bedtime.set(ctx, false, hour, minute) }
    }
    val time = java.time.LocalTime.of(hour, minute).format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT))
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BigToggle(t("Bedtime nudge"), on) { v ->
                on = v; Bedtime.set(ctx, v, hour, minute)
                if (v && !Permissions.canPostNotifications(ctx)) { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else notifOff = true }
            }
            Text(t("Every night at this time, a gentle reminder to wind down — tap it to start your sound and the recorder."), fontSize = 12.sp, color = Handy.palette.textSecondary)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("Remind me at"), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
                TextButton({
                    TimePickerDialog(ctx, { _, h, m -> hour = h; minute = m; if (on) Bedtime.set(ctx, true, h, m) else Bedtime.set(ctx, false, h, m) }, hour, minute,
                        android.text.format.DateFormat.is24HourFormat(ctx)).show()
                }, Modifier.testTag("rest-bedtime-time")) { Text(time, color = HandyColors.Accent, fontWeight = FontWeight.SemiBold) }
            }
            if (notifOff) TextButton({ runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
                Text(t("Notifications are off for Tenzy — open Settings"), color = HandyColors.Accent)
            }
            if (on) Text(t("On — every night at") + " " + time + ".", fontSize = 12.sp, color = HandyColors.Accent, modifier = Modifier.testTag("rest-bedtime-on"))
            HSecondaryButton("Test run", Modifier.fillMaxWidth().testTag("rest-bedtime-test")) {
                if (!Permissions.canPostNotifications(ctx)) { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else notifOff = true }
                else { Bedtime.notify(ctx, test = true); sent = true }
            }
            if (sent) Text(t("Test sent — it's in your notifications now."), fontSize = 12.sp, color = HandyColors.Accent)
        }
    }
}

@Composable
private fun RecorderPanel() {
    val ctx = LocalContext.current
    val armed by NightRecorder.armed.collectAsState()
    val capturing by NightRecorder.capturing.collectAsState()
    val db by NightRecorder.db.collectAsState()
    val baseline by NightRecorder.baseline.collectAsState()
    val events by NightRecorder.events.collectAsState()
    val playingId by NightRecorder.playingId.collectAsState()
    val recError by NightRecorder.error.collectAsState()
    var denied by remember { mutableStateOf(false) }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) NightRecorder.start(ctx) else denied = true }
    LaunchedEffect(Unit) { NightRecorder.load(ctx) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(if (armed) (if (capturing) MaterialTheme.colorScheme.error else Color(0xFF34B37E)) else Handy.palette.border))
                    Spacer(Modifier.width(8.dp))
                    Text(t(if (armed) (if (capturing) "Recording a loud moment…" else "Listening — quiet") else "Off"), Modifier.weight(1f).testTag("rest-rec-state"),
                        fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    if (armed) Text("${db.toInt()} dB", fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
                if (armed) Text(I18n.fmt("Room baseline %d dB · triggers above %d dB", baseline.toInt(), baseline.toInt() + 12), fontSize = 12.sp, color = Handy.palette.textSecondary)
                HPrimaryButton(if (armed) "Stop for tonight" else "Start listening", Modifier.testTag("rest-rec")) {
                    if (armed) NightRecorder.stop()
                    else if (!NightRecorder.start(ctx)) askMic.launch(Manifest.permission.RECORD_AUDIO)
                }
                recError?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("rest-rec-error")) }
                if (denied) TextButton({ runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
                    Text(t("Microphone access is off. Allow it in Settings to record."), color = HandyColors.Accent)
                }
            }
        }
        if (events.isEmpty()) {
            Text(t("Nothing captured yet. Plug the phone in, put it on the nightstand, start listening, and check back in the morning."), fontSize = 12.sp, color = Handy.palette.textSecondary)
        } else {
            RestNight.summary(events.map { RestNight.Clip(it.millis, it.seconds, it.peakDB) })?.let { NightCard(it) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(I18n.fmt(if (events.size == 1) "%d moment · %@ total" else "%d moments · %@ total", events.size, duration(events.sumOf { it.seconds })),
                    Modifier.weight(1f).testTag("rest-rec-count"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                TextButton({ NightRecorder.stopPlayback(); NightRecorder.clearAll(ctx) }) { Text(t("Clear all"), color = MaterialTheme.colorScheme.error) }
            }
            events.reversed().forEach { e ->
                HCard(Modifier.fillMaxWidth().testTag("rest-clip")) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(HandyColors.Accent)
                            .clickable { if (playingId == e.id) NightRecorder.stopPlayback() else NightRecorder.play(ctx, e) }
                            .semantics { contentDescription = t(if (playingId == e.id) "Stop" else "Play") }, contentAlignment = Alignment.Center) {
                            Icon(if (playingId == e.id) Icons.Outlined.Stop else Icons.Outlined.PlayArrow, null, tint = HandyColors.OnAccent)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(e.millis)), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            Text(duration(e.seconds) + " · " + t("peak") + " ${e.peakDB.toInt()} dB", fontSize = 12.sp, color = Handy.palette.textSecondary)
                        }
                        Box(Modifier.size(44.dp).clickable { Share.file(ctx, NightRecorder.file(ctx, e), "audio/wav") }.semantics { contentDescription = t("Share") }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Share, null, tint = Handy.palette.textSecondary)
                        }
                        Box(Modifier.size(44.dp).clickable { if (playingId == e.id) NightRecorder.stopPlayback(); NightRecorder.delete(ctx, e) }.semantics { contentDescription = t("Delete") },
                            contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Delete, null, tint = Handy.palette.textSecondary) }
                    }
                }
            }
        }
        Text(t("Clips live only on this phone. A noisy night usually comes back as 5–40 short clips."), fontSize = 12.sp, color = Handy.palette.textSecondary)
    }
}

/** Last night at a glance: how many noisy moments, how long, and which hour was the worst. */
@Composable
private fun NightCard(sm: RestNight.Summary) {
    val top = sm.byHour.maxOfOrNull { it.second } ?: 1.0
    HCard(Modifier.fillMaxWidth().testTag("rest-night")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t("Last night"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text("${sm.count} " + t(if (sm.count == 1) "noisy moment" else "noisy moments") + " · " + duration(sm.seconds) + " · " + t("loudest") + " ${sm.loudestDB.toInt()} dB",
                fontSize = 12.sp, color = Handy.palette.textSecondary)
            sm.busiestHour?.let { Text(t("Noisiest around") + " " + hourLabel(it), fontWeight = FontWeight.SemiBold, color = HandyColors.Accent) }
            Row(Modifier.fillMaxWidth().height(80.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
                sm.byHour.forEach { (h, s) ->
                    Column(Modifier.weight(1f).semantics { contentDescription = hourLabel(h) + ": " + duration(s) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().height(maxOf(4.0, 60 * s / maxOf(1.0, top)).dp).clip(RoundedCornerShape(3.dp))
                            .background(HandyColors.Accent.copy(alpha = if (h == sm.busiestHour) 1f else 0.45f)))
                        Text(hourLabel(h), fontSize = 9.sp, color = Handy.palette.textSecondary, maxLines = 1)
                    }
                }
            }
        }
    }
}
