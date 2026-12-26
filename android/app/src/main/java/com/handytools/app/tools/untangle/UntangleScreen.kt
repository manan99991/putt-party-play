package com.handytools.app.tools.untangle

import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.I18n
import com.handytools.app.I18n.t
import com.handytools.app.MainActivity
import com.handytools.app.Permissions
import com.handytools.app.R
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.Share
import com.handytools.app.tools.power.MediaEngine
import com.handytools.app.ui.AskDictation
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The day's plan, kept while the app is open so leaving the page and coming back doesn't lose it. */
object UntangleSession {
    var input by mutableStateOf("")
    var plan by mutableStateOf<DayPlan.Plan?>(null)
    var detail by mutableStateOf(DayPlan.Detail.BALANCED)
    var energy by mutableStateOf<DayPlan.Energy?>(null)       // null = read it from what was typed
    var startIn by mutableStateOf(0)
    var nudges by mutableStateOf(false)
    var note by mutableStateOf<String?>(null)
    /** What was typed reads as a worry, a decision or a question: offered to Think it through instead of a plan. */
    var think by mutableStateOf<String?>(null)
}

/** A notification as each step starts ("Time for: Shower"), rebuilt whenever the plan re-times (the iPhone's UntangleCheckIns). */
object UntangleCheckIns {
    private const val BASE = 7900
    private const val MAX = 40
    private fun pi(ctx: Context, i: Int, s: DayPlan.Step?) = PendingIntent.getBroadcast(ctx, BASE + i,
        Intent(ctx, UntangleReceiver::class.java).setAction(UntangleReceiver.STEP).apply {
            if (s != null) putExtra("title", s.title).putExtra("minutes", s.totalMinutes).putExtra("n", i)
        }, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun schedule(ctx: Context, p: DayPlan.Plan, now: LocalDateTime = LocalDateTime.now()) {
        cancelAll(ctx)
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        p.steps.filter { it.status == DayPlan.Status.TODO && !it.isRest && it.start.isAfter(now.plusSeconds(30)) }.take(MAX).forEachIndexed { i, s ->
            val at = s.start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            runCatching { am.setWindow(AlarmManager.RTC_WAKEUP, at, 60_000L, pi(ctx, i, s)) }
        }
    }

    fun cancelAll(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        for (i in 0 until MAX) runCatching { am.cancel(pi(ctx, i, null)) }
    }

    fun post(ctx: Context, title: String, minutes: Int, n: Int) {
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel("untangle", I18n.t("Plan My Day"), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(ctx, BASE + 100 + n, Intent(ctx, MainActivity::class.java).putExtra("route", "untangle")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val body = "$minutes ${I18n.t("min")} · ${I18n.t("Open Plan My Day to tick it off or get more time.")}"
        runCatching { nm.notify(BASE + 200 + n, NotificationCompat.Builder(ctx, "untangle").setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("${I18n.t("Time for")}: $title").setContentText(body).setContentIntent(open).setAutoCancel(true).build()) }
    }
}

class UntangleReceiver : BroadcastReceiver() {
    companion object { const val STEP = "com.tenzy.untangle.STEP" }
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != STEP) return
        val title = intent.getStringExtra("title") ?: return
        UntangleCheckIns.post(ctx, title, intent.getIntExtra("minutes", 0), intent.getIntExtra("n", 0))
    }
}

private suspend fun readText(ctx: Context, uri: Uri): String {
    val bmp = withContext(Dispatchers.IO) { SafeBitmap.decode(ctx, uri, 2600) } ?: return ""
    val r = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    return try { com.handytools.app.tools.ReadingOrder.of(r.process(InputImage.fromBitmap(bmp, 0)).await()) } catch (_: Throwable) { "" } finally { r.close() }
}

/**
 * Plan My Day (the iPhone's Untangle, ported 14 Dec): type, say, paste or screenshot everything on your plate and how you
 * feel. It builds a timed plan around you — a gentle start and rests when you're low or unwell, the trip out while you
 * still have energy, why each step sits where it does and how it'll feel after — then keeps up: Done / +10 min / Skip
 * re-times the rest, a nudge arrives as each step starts, and the plan goes to your calendar with alerts in one tap.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UntangleScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = UntangleSession
    var reading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var notifOff by remember { mutableStateOf(false) }
    var card by remember { mutableStateOf<Bitmap?>(null) }
    var tick by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); tick = LocalDateTime.now() } }
    // Today's plan and what was typed are there again after the app has been closed.
    val kept = remember { ctx.getSharedPreferences("untangle", 0) }
    LaunchedEffect(Unit) { if (s.plan == null && s.input.isEmpty()) PlanKept.read(kept.getString("day", "").orEmpty()).let { (words, plan) -> s.input = words; s.plan = plan } }
    LaunchedEffect(s.input, s.plan) { delay(400); kept.edit().putString("day", PlanKept.write(s.input, s.plan)).apply() }
    LaunchedEffect(Unit) { if (s.plan == null && DayPlan.isLate(LocalDateTime.now())) s.startIn = DayPlan.TOMORROW }

    val voice = remember { AskDictation(ctx) { words -> s.input = words } }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { voice.stop() } }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) voice.start() else error = t("Microphone access is off. Turn it on in Settings › Apps › Tenzy.") }
    val notifAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> notifOff = !ok }

    fun build(anyway: Boolean = false) {
        error = null
        val text = s.input.trim()
        if (text.isEmpty()) return
        // "life, overwhelming, money, debts" is not six 20-minute tasks (the iPhone's rule): a worry, a decision, a
        // question or a message goes to Think it through, which answers it.
        s.think = null
        if (!anyway && ThinkKind.forThinking(ThinkKind.kind(text) { com.handytools.app.tools.builder.ThinkingPlaces.isPlaces(it) })) { s.plan = null; s.think = text; return }
        val start = DayPlan.startDate(s.startIn, LocalDateTime.now())
        var p = DayPlan.make(text, s.detail, s.energy, start)
        if (p.steps.isEmpty()) { error = t("Tell me at least one thing you need to do — even a small one."); return }
        // Keep progress when re-planning the same list with a different preset.
        s.plan?.let { old ->
            p = DayPlan.retime(p.copy(steps = p.steps.map { n ->
                old.steps.firstOrNull { it.title == n.title && it.kind == n.kind && !it.isRest }?.let { o -> n.copy(id = o.id, status = o.status) } ?: n
            }), start)
        }
        s.plan = p; s.note = null
        if (s.nudges) UntangleCheckIns.schedule(ctx, p)
    }
    fun update(change: (DayPlan.Plan) -> DayPlan.Plan) {
        val p = change(s.plan ?: return)
        s.plan = p
        if (s.nudges) UntangleCheckIns.schedule(ctx, p)
        if (p.remaining.none { !it.isRest }) s.note = "All done. That was a lot — well done for getting through it."
    }
    fun readShot(uri: Uri) {
        reading = true; error = null
        scope.launch {
            val text = readText(ctx, uri)
            reading = false
            if (text.isBlank()) error = t("Couldn't read any text in that picture — try a clearer screenshot.")
            else s.input = if (s.input.isEmpty()) text else s.input + "\n" + text
        }
    }
    val picker = com.handytools.app.tools.rememberLinePhotos(busy = { reading }) { u -> if (u != null) readShot(u) }

    PowerToolPage("untangle", compactHeader = s.plan != null) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // ---- What's on your plate
            OutlinedTextField(s.input, { s.input = it }, Modifier.fillMaxWidth().heightIn(min = if (s.plan == null) 130.dp else 70.dp).testTag("untangle-input"),
                placeholder = { Text(t(if (com.handytools.app.tools.health.HealthTools.ON) "Everything you need to do today, and how you feel — e.g. \"Shower, groceries, office work, not feeling well\"" else "Everything you need to do today, in any order — e.g. \"Shower, groceries, office work, tired today\""), fontSize = 13.sp) })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (voice.available) HChip(if (voice.running) "Stop" else "Talk", voice.running) {
                    if (voice.running) voice.stop() else mic.launch(Manifest.permission.RECORD_AUDIO)
                }
                HChip("Screenshot", false) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                HChip("Paste", false) {
                    error = null
                    scope.launch {
                        when (val clip = com.handytools.app.tools.Pasted.words(ctx)) {
                            null -> error = t(com.handytools.app.tools.Pasted.EMPTY)
                            "" -> error = t(com.handytools.app.tools.Pasted.NO_WORDS)
                            else -> s.input = if (s.input.isEmpty()) clip else s.input + "\n" + clip
                        }
                    }
                }
                if (s.input.isNotEmpty()) HChip("Clear", false) { s.input = ""; s.plan = null; UntangleCheckIns.cancelAll(ctx); s.nudges = false }
            }
            if (voice.running) Text(t("Listening… say everything you need to do, and how you feel."), fontSize = 12.sp, color = HandyColors.Accent)
            if (reading) WorkProgress("Reading your screenshot…")
            error?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }
            s.think?.let { words ->
                val openTool = com.handytools.app.LocalOpenTool.current
                HCard(Modifier.fillMaxWidth().testTag("untangle-think")) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(t("This reads like a worry, a decision or a question, not a to-do list."), fontWeight = FontWeight.SemiBold)
                        Text(t("Think it through answers it with you: options, what matters, a next step."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                        HPrimaryButton(t("Think it through"), Modifier.fillMaxWidth().testTag("untangle-think-go")) { ThinkSeed.text = words; openTool?.invoke("thinking") }
                        TextButton({ build(anyway = true) }, Modifier.testTag("untangle-plan-anyway")) { Text(t("Plan it as a to-do list anyway"), color = HandyColors.Accent) }
                    }
                }
            }
            if (s.plan == null) HPrimaryButton("Make my plan", Modifier.testTag("untangle-make"), enabled = s.input.isNotBlank()) { voice.stop(); build() }
            else HSecondaryButton("Re-plan", Modifier.testTag("untangle-replan"), enabled = s.input.isNotBlank()) { voice.stop(); build() }

            val p = s.plan ?: return@Column
            // ---- Header
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(progress = { p.progress.toFloat() }, Modifier.size(54.dp), color = HandyColors.Accent, strokeWidth = 6.dp, trackColor = Handy.palette.textSecondary.copy(alpha = 0.2f))
                            Text("${(p.progress * 100).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        }
                        Column {
                            val tomorrow = p.finishAt.toLocalDate() == tick.toLocalDate().plusDays(1)
                            Text(t("Done by") + " " + (if (tomorrow) t("tomorrow") + " " else "") + DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(p.finishAt),
                                fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.testTag("untangle-doneby"))
                            Text("${DayPlan.duration(p.totalMinutes)} · ${p.steps.count { !it.isRest }} ${t("steps")} · ${t(p.energy.title)}", fontSize = 12.sp, color = Handy.palette.textSecondary)
                        }
                    }
                    Text(t(p.encouragement), color = MaterialTheme.colorScheme.onSurface)
                }
            }
            // ---- Presets
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DayPlan.Detail.entries.forEach { d -> HChip(d.title, s.detail == d) { s.detail = d; build() } }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                HChip(if (com.handytools.app.tools.health.HealthTools.ON) "Read my mood" else "From my words", s.energy == null) { s.energy = null; build() }
                DayPlan.Energy.entries.forEach { e -> HChip(e.title, s.energy == e) { s.energy = e; build() } }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val starts = (if (DayPlan.isLate(tick) || s.startIn == DayPlan.TOMORROW) listOf(DayPlan.TOMORROW) else emptyList()) + listOf(0, 30, 60, 120)
                starts.forEach { m ->
                    HChip(when (m) { DayPlan.TOMORROW -> "Tomorrow, 8 AM"; 0 -> "Start now"; else -> t("Start in") + " " + DayPlan.duration(m) }, s.startIn == m) { s.startIn = m; build() }
                }
            }
            if (com.handytools.app.tools.health.HealthTools.ON) p.careNote?.let { c ->
                HCard(Modifier.fillMaxWidth()) { Text("🩺 " + t(c), Modifier.padding(12.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface) }
            }
            // ---- Steps
            val current = p.remaining.firstOrNull()?.id
            p.steps.forEach { st -> androidx.compose.runtime.key(st.id) {
                var dragged by remember { mutableStateOf(0f) }
                val rowPx = with(androidx.compose.ui.platform.LocalDensity.current) { 64.dp.toPx() }
                DayPlan.free(st, p)?.let { m -> Text(I18n.f("Free: %@", DayPlan.cardDuration(m)), fontSize = 12.sp, color = HandyColors.Accent, modifier = Modifier.testTag("untangle-free")) }
                if (!st.isRest && (st.status == DayPlan.Status.TODO || st.status == DayPlan.Status.DOING)) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton({ update { DayPlan.setLength(it, st.id, DayPlan.nudge(st.minutes, false)) } }, enabled = st.minutes > 5, modifier = Modifier.testTag("untangle-less")) { Text("−", color = HandyColors.Accent) }
                    Text(DayPlan.cardDuration(st.minutes), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                    TextButton({ update { DayPlan.setLength(it, st.id, DayPlan.nudge(st.minutes, true)) } }, enabled = st.minutes < 720, modifier = Modifier.testTag("untangle-more")) { Text("+", color = HandyColors.Accent) }
                    if (st.fixedAt == null) {
                        TextButton({ update { DayPlan.move(it, st.id, true, LocalDateTime.now()) } }) { Text("↑", color = Handy.palette.textSecondary) }
                        TextButton({ update { DayPlan.move(it, st.id, false, LocalDateTime.now()) } }) { Text("↓", color = Handy.palette.textSecondary) }
                        // Drag to order: hold the handle and move it up or down; each row's height moves it one place.
                        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.DragHandle, t("Drag to order"), tint = Handy.palette.textSecondary,
                            modifier = Modifier.testTag("untangle-drag").size(40.dp).padding(8.dp).pointerInput(st.id) {
                                detectVerticalDragGestures(onDragEnd = { dragged = 0f }, onDragCancel = { dragged = 0f }) { ch, dy ->
                                    ch.consume(); dragged += dy
                                    val by = (dragged / rowPx).toInt()
                                    if (by != 0) { update { DayPlan.drag(it, st.id, by, LocalDateTime.now()) }; dragged -= by * rowPx }
                                }
                            })
                    }
                }
                StepCard(st, st.id == current, st.id in expanded,
                    onToggle = { expanded = if (st.id in expanded) expanded - st.id else expanded + st.id },
                    onDone = { update { DayPlan.markDone(it, st.id, LocalDateTime.now()) } },
                    onMore = { update { DayPlan.extend(it, st.id, 10, LocalDateTime.now()) } },
                    onSkip = { update { DayPlan.skip(it, st.id, LocalDateTime.now()) } })
            } }
            // ---- Footer
            HPrimaryButton("Add the plan to my calendar, with alerts", Modifier.testTag("untangle-calendar")) {
                val f = File(File(ctx.cacheDir, "untangle").apply { mkdirs() }, "My plan.ics").also { it.writeText(DayPlan.ics(p, LocalDateTime.now())) }
                val u = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, "text/calendar").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { Share.file(ctx, f, "text/calendar") }
                s.note = "Opened in your calendar — each step has an alert at its start time."
            }
            HSecondaryButton(if (s.nudges) "Check-ins on — I'll nudge you as each step starts" else "Nudge me as each step starts", Modifier.testTag("untangle-nudge")) {
                if (s.nudges) { s.nudges = false; UntangleCheckIns.cancelAll(ctx) }
                else {
                    s.nudges = true; UntangleCheckIns.schedule(ctx, p)   // waiting, so they arrive as soon as notifications are allowed
                    if (!Permissions.canPostNotifications(ctx)) { if (Build.VERSION.SDK_INT >= 33) notifAsk.launch(Manifest.permission.POST_NOTIFICATIONS) else notifOff = true }
                }
            }
            if (notifOff) TextButton({ runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
                Text(t("Notifications are off for Tenzy — open Settings"), color = HandyColors.Accent)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HSecondaryButton("Share as a picture", Modifier.weight(1f).testTag("untangle-share-card")) { card = UntangleCard.image(p) }
                HSecondaryButton("Share as text", Modifier.weight(1f)) { Share.text(ctx, DayPlan.text(p)) }
            }
            s.note?.let { Text("✓ " + t(it), fontSize = 12.sp, color = HandyColors.Accent) }
            Text(t("Made on your phone. What you type or say never leaves it."), fontSize = 11.sp, color = Handy.palette.textSecondary)
        }
    }

    card?.let { img ->
        AlertDialog(onDismissRequest = { card = null }, title = { Text(t("Your plan as a picture")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Image(img.asImageBitmap(), t("Your plan as a picture"), Modifier.fillMaxWidth().testTag("untangle-card"))
                }
            },
            confirmButton = { TextButton({
                val f = File(File(ctx.cacheDir, "untangle").apply { mkdirs() }, "My plan.png")
                f.outputStream().use { img.compress(Bitmap.CompressFormat.PNG, 100, it) }
                Share.file(ctx, f, "image/png"); card = null
            }) { Text(t("Send the picture")) } },
            dismissButton = { TextButton({
                val bytes = ByteArrayOutputStream().also { img.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                val ok = MediaEngine.saveToGallery(ctx, "My plan.png", "image/png", MediaEngine.Kind.IMAGE, bytes = bytes) != null
                s.note = if (ok) "Saved to Photos." else "Couldn't save — try Send the picture instead."
                card = null
            }) { Text(t("Save to Photos")) } })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepCard(st: DayPlan.Step, current: Boolean, expanded: Boolean, onToggle: () -> Unit, onDone: () -> Unit, onMore: () -> Unit, onSkip: () -> Unit) {
    val ctx = LocalContext.current
    val open = expanded || current
    val tf = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    HCard(Modifier.fillMaxWidth().alpha(if (st.status == DayPlan.Status.SKIPPED) 0.55f else 1f)
        .then(if (current) Modifier.border(BorderStroke(2.dp, HandyColors.Accent), RoundedCornerShape(16.dp)) else Modifier).testTag("untangle-step")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().clickable(onClick = onToggle), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (st.status == DayPlan.Status.DONE) "✅" else st.kind.icon, fontSize = 20.sp, modifier = Modifier.width(28.dp))
                Column(Modifier.weight(1f)) {
                    Text(t(st.title), fontSize = if (st.isRest) 13.sp else 16.sp, fontWeight = if (st.isRest) FontWeight.Normal else FontWeight.SemiBold,
                        textDecoration = if (st.status == DayPlan.Status.DONE || st.status == DayPlan.Status.SKIPPED) TextDecoration.LineThrough else null,
                        color = if (st.status == DayPlan.Status.SKIPPED) Handy.palette.textSecondary else MaterialTheme.colorScheme.onSurface)
                    val trip = if (st.tripMinutes > 0) " (${t("incl.")} ${st.tripMinutes} ${t("min travel")})" else ""
                    Text("${tf.format(st.start)} · ${DayPlan.duration(st.totalMinutes)}$trip", fontSize = 11.sp, color = Handy.palette.textSecondary)
                }
                if (current) Text(t("Now"), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = HandyColors.OnAccent,
                    modifier = Modifier.background(HandyColors.Accent, CircleShape).padding(horizontal = 8.dp, vertical = 3.dp))
            }
            if (open && !st.isRest && st.status != DayPlan.Status.SKIPPED) {
                Text(t(st.why), fontSize = 12.sp, color = Handy.palette.textSecondary)
                st.substeps.forEach { Text("○  " + t(it), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface) }
                if (st.items.isNotEmpty()) {
                    Text(t("List"), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Handy.palette.textSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        st.items.forEach { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.background(Handy.palette.textSecondary.copy(alpha = 0.12f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp)) }
                    }
                }
                st.kind.placeQuery?.let { q ->
                    // Maps searches near wherever the phone is; nothing about the plan is sent.
                    TextButton({ runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(q))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/" + Uri.encode(q))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }) {
                        Text("📍 " + t(if (com.handytools.app.tools.health.HealthTools.ON && q == "pharmacy") "Pharmacies near me" else "Stores near me"), color = HandyColors.Accent)
                    }
                }
                Text("✨ " + t(st.feel), fontSize = 12.sp, fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.onSurface)
                if (st.status != DayPlan.Status.DONE) com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    HChip("Done", false, onClick = onDone)
                    HChip("+10 min", false, onClick = onMore)
                    TextButton(onSkip) { Text(t("Skip"), color = HandyColors.Accent) }
                }
            }
        }
    }
}
