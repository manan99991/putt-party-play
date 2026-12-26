package com.handytools.app.tools.planner

import com.handytools.app.tools.SavedList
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.ui.dragSelectArea
import com.handytools.app.ui.dragSelectRow
import com.handytools.app.I18n
import com.handytools.app.I18n.t
import com.handytools.app.MainActivity
import com.handytools.app.Permissions
import com.handytools.app.R
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.Share
import com.handytools.app.tools.bin.AppBin
import com.handytools.app.ui.BigToggle
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkProgress
import com.handytools.app.ui.rememberCamera
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import com.handytools.app.tools.planner.PlannerLogic.Entry

/** The planner's entries, kept in Tenzy's own files on the phone (the iPhone's PlannerStore). */
object PlannerStore {
    fun fromBoard(b: BoardReader.Board, source: String, today: LocalDate) = PlannerLogic.fromBoard(b, source, today)
    fun today(all: List<Entry>, now: LocalDateTime) = PlannerLogic.today(all, now)
    fun week(all: List<Entry>, now: LocalDateTime) = PlannerLogic.week(all, now)
    fun lists(all: List<Entry>) = PlannerLogic.lists(all)
    fun ics(events: List<Entry>, stamp: LocalDateTime) = PlannerLogic.ics(events, stamp)
    fun checklist(items: List<Entry>) = PlannerLogic.checklist(items)

    private fun file(ctx: Context) = File(File(ctx.filesDir, "planner").apply { mkdirs() }, "planner.json")
    var entries by mutableStateOf<List<Entry>>(emptyList())
        private set
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        entries = SavedList.read(file(ctx), this::one)
    }
    private fun one(o: JSONObject) =
                Entry(o.getString("id"), o.getString("text"), o.optString("list"), o.optBoolean("done"),
                    o.optString("due").takeIf { it.isNotEmpty() }?.let { LocalDateTime.parse(it) }, o.optBoolean("hasTime"),
                    o.optString("person").takeIf { it.isNotEmpty() }, o.optString("place"), o.optBoolean("isEvent"), o.optString("source"),
                    o.optString("repeats").takeIf { it.isNotEmpty() }?.let { r -> runCatching { PlannerLogic.Repeats.valueOf(r) }.getOrNull() },
                    if (o.has("reminds")) o.optBoolean("reminds") else null, o.optInt("dom", 0).takeIf { it > 0 })

    private fun json(list: List<Entry>): JSONArray = JSONArray().apply {
        list.forEach { e -> put(JSONObject().put("id", e.id).put("text", e.text).put("list", e.list).put("done", e.done).put("due", e.due?.toString() ?: "")
            .put("hasTime", e.hasTime).put("person", e.person ?: "").put("place", e.place).put("isEvent", e.isEvent).put("source", e.source)
            .put("repeats", e.repeats?.name ?: "").apply { e.reminds?.let { r -> put("reminds", r) }; e.dayOfMonth?.let { d -> put("dom", d) } }) }
    }

    private fun save(ctx: Context) { SavedList.write(file(ctx), json(entries), this::one); arm(ctx) }

    /** Adds new entries, skipping exact repeats (the same board read twice). How many were new. */
    fun add(ctx: Context, new: List<Entry>): Int {
        val fresh = new.filter { n -> entries.none { it.text == n.text && it.list == n.list && it.due == n.due } }
        entries = entries + fresh; save(ctx); return fresh.size
    }
    /** Sets a reminder for each of [items] with a time still to come. How many were new, and whether some had no room. */
    fun remind(ctx: Context, items: List<Entry>): Pair<Int, Boolean> {
        val own = com.handytools.app.tools.builder.OwnReminders; val have = own.load(ctx); val zone = ZoneId.systemDefault()
        val new = PlannerLogic.toRemind(items, LocalDateTime.now()).map { (e, at) -> e to at.atZone(zone).toInstant().toEpochMilli() }.filter { (e, ms) -> have.none { it.text == e.text && it.onceAtMs == ms } }
        val room = (own.LIMIT - have.size).coerceAtLeast(0)
        new.take(room).forEach { (e, ms) -> val t = java.time.Instant.ofEpochMilli(ms).atZone(zone)
            own.add(ctx, com.handytools.app.tools.builder.OwnReminders.Reminder(UUID.randomUUID().toString(), e.text, true, ms, com.handytools.app.tools.builder.Schedule(t.hour, t.minute), "planner")) }
        return minOf(room, new.size) to (new.size > room)
    }
    /** Ticks it off or back on; one that repeats moves on to its next day, which is returned. */
    fun toggle(ctx: Context, e: Entry, now: LocalDateTime = LocalDateTime.now()): LocalDateTime? {
        val cur = entries.firstOrNull { it.id == e.id } ?: return null
        val (new, next) = PlannerLogic.ticked(cur, now)
        entries = entries.map { if (it.id == e.id) new else it }; save(ctx); return next
    }
    fun update(ctx: Context, e: Entry) { entries = entries.map { if (it.id == e.id) e else it }; save(ctx) }
    fun reorder(ctx: Context, ids: List<String>) { entries = PlannerLogic.reorder(entries, ids); save(ctx) }
    /** The 20 soonest things with a time and an alert, each a reminder of its own (the iPhone's rescheduleAlerts). */
    fun alerts(ctx: Context) { runCatching { remind(ctx, PlannerLogic.ringing(entries, LocalDateTime.now())) } }
    /** For a test: the list on this phone as it is in the file. */
    fun reload(ctx: Context) { loaded = false; load(ctx) }
    fun remove(ctx: Context, e: Entry) {
        // Kept in Recently deleted for 30 days, like everything deleted inside Tenzy.
        runCatching { AppBin.keep(ctx, "item", e.text, file(ctx), "id", e.id) }
        entries = entries.filter { it.id != e.id }; save(ctx)
    }

    // ---------------------------------------------------------------- the 8:00 note

    fun morningOn(ctx: Context) = ctx.getSharedPreferences("planner", 0).getBoolean("morning", false)
    fun setMorning(ctx: Context, on: Boolean) { ctx.getSharedPreferences("planner", 0).edit().putBoolean("morning", on).apply(); arm(ctx) }

    private fun alarmPi(ctx: Context) = PendingIntent.getBroadcast(ctx, 7830, Intent(ctx, PlannerReceiver::class.java).setAction(PlannerReceiver.MORNING),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun arm(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(alarmPi(ctx))
        if (!morningOn(ctx)) return
        var at = LocalDate.now().atTime(8, 0)
        if (!at.isAfter(LocalDateTime.now())) at = at.plusDays(1)
        am.setWindow(AlarmManager.RTC_WAKEUP, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), 10 * 60_000L, alarmPi(ctx))
    }

    /** "3 things today: …" — only when something is due (or always, for a test). */
    fun morning(ctx: Context, test: Boolean = false) {
        if (!Permissions.canPostNotifications(ctx)) return
        load(ctx)
        val due = entries.filter { !it.done && it.due?.toLocalDate() == LocalDate.now() }
        if (due.isEmpty() && !test) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel("planner", I18n.t("Photo to Checklist"), NotificationManager.IMPORTANCE_DEFAULT))
        val title = (if (test) I18n.t("Test run") + " · " else "") + when (due.size) { 0 -> I18n.t("Nothing due today"); 1 -> I18n.t("1 thing today"); else -> "${due.size} " + I18n.t("things today") }
        val body = if (due.isEmpty()) I18n.t("This is how your 8:00 note will look.") else due.take(4).joinToString(" · ") { it.text }
        val open = PendingIntent.getActivity(ctx, 7831, Intent(ctx, MainActivity::class.java).putExtra("route", "planner")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching { nm.notify(7832, NotificationCompat.Builder(ctx, "planner").setSmallIcon(R.drawable.ic_notif).setContentTitle(title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setContentIntent(open).setAutoCancel(true).build()) }
    }
}

class PlannerReceiver : BroadcastReceiver() {
    companion object { const val MORNING = "com.tenzy.planner.MORNING" }
    override fun onReceive(ctx: Context, intent: Intent) {
        runCatching { if (intent.action == MORNING && PlannerStore.morningOn(ctx)) PlannerStore.morning(ctx); PlannerStore.arm(ctx) }
    }
}

/** The photo's text with where each piece sits, for the board reader. */
suspend fun boardLines(photo: Bitmap): List<BoardReader.Line> {
    val r = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    return try {
        val t = r.process(InputImage.fromBitmap(photo, 0)).await()
        val w = photo.width.toDouble(); val h = photo.height.toDouble()
        t.textBlocks.flatMap { it.lines }.mapNotNull { l -> l.boundingBox?.let { b -> BoardReader.Line(l.text, b.left / w, b.top / h, b.width() / w, b.height() / h) } }
    } catch (_: Throwable) { emptyList() } finally { r.close() }
}

/**
 * Photo to Checklist (the iPhone's PlannerView, ported 14 Dec): snap a whiteboard, a wall calendar, a list or a family
 * week; check what was read, then it becomes a planner you can tick off — Today, This week and your lists — with an
 * 8:00 note of what's due (with a Test run), a calendar file for the events and a checklist to share.
 */
@Composable
fun PlannerScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = PlannerStore
    remember { s.load(ctx); 0 }
    var tab by remember { mutableStateOf(0) }
    var reading by remember { mutableStateOf(false) }
    var board by remember { mutableStateOf<BoardReader.Board?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }

    fun read(uri: Uri) {
        reading = true; error = null
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { SafeBitmap.decode(ctx, uri, 3000) }
            val b = if (bmp == null) null else BoardReader.parse(boardLines(bmp), LocalDateTime.now())
            reading = false
            if (b == null || b.isEmpty) error = t("Couldn't find a list, calendar or schedule in that photo. Try one taken straight on, closer, in good light.")
            else board = b.copy(notes = b.notes + "Read by text recognition. Handwriting can be misread — tap any item to fix it.")
        }
    }
    val picker = com.handytools.app.tools.rememberLinePhotos(busy = { reading }) { u -> if (u != null) read(u) }
    val camera = rememberCamera { read(it) }

    PowerToolPage("planner", compactHeader = s.entries.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (reading) WorkProgress("Reading your photo…")
            else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HPrimaryButton("Read a photo", Modifier.weight(1f).testTag("planner-photo")) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                HSecondaryButton("Take one", Modifier.weight(1f).testTag("tool-camera")) { camera() }
            }
            error?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }
            note?.let { Text("✓ $it", fontSize = 13.sp, color = HandyColors.Accent) }
            AddTyped { new ->
                val n = PlannerStore.add(ctx, new); note = I18n.f("%@ added to your planner", n)
                val today = LocalDate.now()
                tab = if (new.any { it.due?.toLocalDate() == today }) 0 else if (new.all { it.due != null && it.due.isBefore(LocalDateTime.now().plusDays(6)) }) 1 else 2
            }
            if (s.entries.isEmpty()) {
                HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(t("Works with"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        listOf("A whiteboard of to-do lists — ticked items come in as done", "A wall calendar with notes and sticky notes — times become events",
                            "A team or family week — who does what each day", "A handwritten list on paper or the fridge").forEach {
                            Text("✓ " + t(it), fontSize = 12.sp, color = Handy.palette.textSecondary)
                        }
                    }
                }
                return@Column
            }
            com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Today", "This week", "Lists").forEachIndexed { i, n -> HChip(n, tab == i) { tab = i } }
            }
            val now = LocalDateTime.now()
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (tab) {
                        0 -> {
                            val items = PlannerStore.today(s.entries, now)
                            if (items.isEmpty()) Text(t("Nothing dated for today. Your lists are under Lists."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                            items.forEach { EntryRow(it) }
                            if (items.isNotEmpty()) SendRow(items)
                        }
                        1 -> {
                            val w = PlannerStore.week(s.entries, now)
                            if (w.isEmpty()) Text(t("Nothing dated in the next 7 days."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                            w.forEach { (day, items) ->
                                Text(DateTimeFormatter.ofPattern("EEEE d MMMM").format(day), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                items.forEach { EntryRow(it) }
                            }
                            if (w.isNotEmpty()) SendRow(w.flatMap { it.second })
                        }
                        else -> PlannerStore.lists(s.entries).forEach { (name, items) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(name, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                                Text("${items.count { !it.done }} " + t("left"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                            }
                            items.forEachIndexed { i, e -> EntryRow(e, showDate = true, up = if (i > 0) ({ PlannerStore.reorder(ctx, items.map { it.id }.toMutableList().apply { add(i - 1, removeAt(i)) }) }) else null,
                                down = if (i < items.size - 1) ({ PlannerStore.reorder(ctx, items.map { it.id }.toMutableList().apply { add(i + 1, removeAt(i)) }) }) else null) }
                            SendRow(items)
                        }
                    }
                }
            }
            MorningCard()
        }
    }

    board?.let { b -> BoardReview(b, onClose = { board = null }) { picked ->
        val n = PlannerStore.add(ctx, PlannerStore.fromBoard(picked, t("From your photo"), LocalDate.now()))
        board = null; note = "$n " + t("added to your planner")
    } }
}

@Composable
private fun EntryRow(e: Entry, showDate: Boolean = false, up: (() -> Unit)? = null, down: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(e.done, {
            PlannerStore.toggle(ctx, e)?.let { next -> android.widget.Toast.makeText(ctx, I18n.f("Done. Next: %@", DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale(I18n.lang)).format(next)), android.widget.Toast.LENGTH_SHORT).show(); PlannerStore.alerts(ctx) }
        }, Modifier.testTag("planner-tick"))
        Column(Modifier.weight(1f).clickable { editing = true }.testTag("planner-row")) {
            Text((if (e.isEvent) "📅 " else "") + e.text, textDecoration = if (e.done) TextDecoration.LineThrough else null,
                color = if (e.done) Handy.palette.textSecondary else MaterialTheme.colorScheme.onSurface)
            val meta = listOfNotNull(if (showDate) e.due?.let { DateTimeFormatter.ofPattern("EEE d").format(it) } else null,
                if (e.hasTime) e.due?.let { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(it) } else null,
                if (e.list == e.person) null else e.person, e.place.ifEmpty { null }, e.repeats?.let { t(it.title) }, if (e.reminds == true) "🔔" else null)
            if (meta.isNotEmpty()) Text(meta.joinToString(" · "), fontSize = 11.sp, color = Handy.palette.textSecondary)
        }
        up?.let { TextButton(it) { Text("↑", color = Handy.palette.textSecondary) } }
        down?.let { TextButton(it) { Text("↓", color = Handy.palette.textSecondary) } }
        TextButton({ PlannerStore.remove(ctx, e) }) { Text("🗑", color = Handy.palette.textSecondary) }
    }
    if (editing) EntryEdit(e) { editing = false }
}

/** Typed or pasted, a line for each thing: "Call the dentist Friday 3pm", "Water the plants every Sunday". */
@Composable
private fun AddTyped(onAdd: (List<Entry>) -> Unit) {
    val ctx = LocalContext.current
    var typing by remember { mutableStateOf("") }
    var off by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) PlannerStore.alerts(ctx) else off = true }
    fun add() {
        val new = PlannerLogic.typed(typing, t("My list"), LocalDateTime.now()); typing = ""
        if (new.isEmpty()) return
        onAdd(new)
        if (new.any { it.reminds == true }) { if (Permissions.canPostNotifications(ctx)) PlannerStore.alerts(ctx) else if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else off = true }
    }
    OutlinedTextField(typing, { v -> if (v.endsWith("\n") && !v.trim().contains('\n')) { typing = v.trim(); add() } else typing = v }, Modifier.fillMaxWidth().testTag("planner-add"),
        placeholder = { Text(t("Add: call Sam Friday 3pm")) }, maxLines = 5)
    if (typing.isNotBlank()) HSecondaryButton("Add", Modifier.fillMaxWidth().testTag("planner-add-go")) { add() }
    if (off) TextButton({ runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
        Text(t("Notifications are off for Tenzy — open Settings"), color = HandyColors.Accent)
    }
}

/** One thing on the list, to change: its words, list, how often, an alert at its time. */
@Composable
private fun EntryEdit(start: Entry, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var e by remember { mutableStateOf(start) }
    AlertDialog(onDismissRequest = onClose, title = { Text(t("Change")) }, text = {
        Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(e.text, { e = e.copy(text = it) }, Modifier.fillMaxWidth().testTag("planner-text"), label = { Text(t("What to do")) })
            if (!e.isEvent) OutlinedTextField(e.list, { e = e.copy(list = it) }, Modifier.fillMaxWidth(), label = { Text(t("List")) }, singleLine = true)
            BigToggle(t("On a day"), e.due != null) { on -> e = if (on) e.copy(due = e.due ?: LocalDate.now().atStartOfDay()) else e.copy(due = null, hasTime = false, repeats = null, reminds = null) }
            e.due?.let { d ->
                HSecondaryButton(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(d), Modifier.fillMaxWidth().testTag("planner-day")) {
                    android.app.DatePickerDialog(ctx, { _, y, m, dd -> e = e.copy(due = d.withYear(y).withMonth(m + 1).withDayOfMonth(dd), dayOfMonth = null) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
                }
                BigToggle(t("At a time"), e.hasTime) { on -> e = if (on) e.copy(hasTime = true, due = d.withHour(minOf(23, LocalDateTime.now().hour + 1)).withMinute(0), reminds = true) else e.copy(hasTime = false, due = d.toLocalDate().atStartOfDay(), reminds = null) }
                if (e.hasTime) HSecondaryButton(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(d), Modifier.fillMaxWidth().testTag("planner-time")) {
                    android.app.TimePickerDialog(ctx, { _, h, mi -> e = e.copy(due = d.withHour(h).withMinute(mi)) }, d.hour, d.minute, android.text.format.DateFormat.is24HourFormat(ctx)).show()
                }
            }
            if (e.due != null) {
                Text(t("Repeats"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HChip(t("Never"), e.repeats == null) { e = e.copy(repeats = null) }
                    PlannerLogic.Repeats.entries.forEach { r -> HChip(t(r.title), e.repeats == r) { e = e.copy(repeats = r) } }
                }
                if (e.hasTime) BigToggle(t("Remind me at that time"), e.reminds == true) { e = e.copy(reminds = it) }
            }
            OutlinedTextField(e.person.orEmpty(), { e = e.copy(person = it.ifEmpty { null }) }, Modifier.fillMaxWidth(), label = { Text(t("Who")) }, singleLine = true)
            OutlinedTextField(e.place, { e = e.copy(place = it) }, Modifier.fillMaxWidth(), label = { Text(t("Place")) }, singleLine = true)
        }
    }, confirmButton = {
        TextButton({ PlannerStore.update(ctx, e.copy(text = e.text.trim(), list = e.list.trim().ifEmpty { t("My list") }, dayOfMonth = if (e.repeats != start.repeats) null else e.dayOfMonth)); PlannerStore.alerts(ctx); onClose() }, enabled = e.text.isNotBlank()) { Text(t("Keep")) }
    }, dismissButton = { TextButton(onClose) { Text(t("Cancel")) } })
}

@Composable
private fun SendRow(items: List<Entry>) {
    val ctx = LocalContext.current
    var said by remember(items) { mutableStateOf<String?>(null) }
    fun remind() {
        val (n, full) = PlannerStore.remind(ctx, items)
        said = if (n == 0 && full) "You have 30 reminders, the most Tenzy keeps. Remove one in My stuff first." else if (n == 0) "These are already in your reminders." else I18n.f(if (full) "%@ reminders set. There is no room for the others." else "%@ reminders set. They are in My stuff.", n)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) remind() else said = "Notifications are off for Tenzy — open Settings" }
    // A reminder of its own for each thing with a day still to come (the iPhone puts them in Apple's Reminders, which Android doesn't have).
    if (PlannerLogic.toRemind(items, LocalDateTime.now()).isNotEmpty()) {
        HSecondaryButton("Remind me of each one", Modifier.fillMaxWidth().testTag("planner-remind")) {
            if (Permissions.canPostNotifications(ctx)) remind() else if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else said = "Notifications are off for Tenzy — open Settings"
        }
        said?.let { Text(t(it), fontSize = 12.sp, color = HandyColors.Accent) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (items.any { !it.isEvent && !it.done }) HSecondaryButton("Share as a checklist", Modifier.weight(1f)) { Share.text(ctx, PlannerStore.checklist(items)) }
        if (items.any { it.isEvent }) HSecondaryButton("To Calendar", Modifier.weight(1f)) {
            val f = File(File(ctx.cacheDir, "planner").apply { mkdirs() }, "Tenzy events.ics").also { it.writeText(PlannerStore.ics(items, LocalDateTime.now())) }
            val u = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, "text/calendar").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .onFailure { Share.file(ctx, f, "text/calendar") }
        }
    }
}

@Composable
private fun MorningCard() {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(PlannerStore.morningOn(ctx)) }
    var notifOff by remember { mutableStateOf(false) }
    var tested by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (!ok) { notifOff = true; on = false; PlannerStore.setMorning(ctx, false) } }
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BigToggle(t("A note at 8:00 with what's due that day"), on) { v ->
                on = v; PlannerStore.setMorning(ctx, v)
                if (v && !Permissions.canPostNotifications(ctx)) { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else notifOff = true }
            }
            if (notifOff) TextButton({ runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
                Text(t("Notifications are off for Tenzy — open Settings"), color = HandyColors.Accent)
            }
            // The test is there before it's switched on: hear and see it first.
            run {
                HSecondaryButton("Test run", Modifier.fillMaxWidth().testTag("planner-test")) {
                    if (Permissions.canPostNotifications(ctx)) { PlannerStore.morning(ctx, test = true); tested = true }
                    else if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else notifOff = true
                }
                if (tested) Text(t("Test sent — it's in your notifications now."), fontSize = 12.sp, color = HandyColors.Accent)
            }
        }
    }
}

/** What was read, each line tickable and fixable, before anything goes into the planner. */
@Composable
private fun BoardReview(start: BoardReader.Board, onClose: () -> Unit, onAdd: (BoardReader.Board) -> Unit) {
    var b by remember { mutableStateOf(start) }
    var editing by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var value by remember { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }
    if (asking) com.handytools.app.tools.LeaveQuestion({ asking = false }, onClose)
    else AlertDialog(onDismissRequest = { asking = true }, title = { Text(t("From your photo")) },
        text = {
            // Hold a line and slide over the others to tick or untick them together.
            val drag = com.handytools.app.ui.rememberDragSelect(
                { id -> val i = id.drop(1).toInt(); if (id[0] == 't') b.tasks.getOrNull(i)?.include == true else b.events.getOrNull(i)?.include == true },
                { id, on ->
                    val i = id.drop(1).toInt()
                    b = if (id[0] == 't') b.copy(tasks = b.tasks.mapIndexed { n, x -> if (n == i) x.copy(include = on) else x })
                    else b.copy(events = b.events.mapIndexed { n, x -> if (n == i) x.copy(include = on) else x })
                })
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).dragSelectArea(drag).testTag("board-lines"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                b.notes.forEach { Text(t(it), fontSize = 11.sp, color = Handy.palette.textSecondary) }
                var last = "\u0000"
                b.tasks.forEachIndexed { i, task ->
                    if (task.section != last) { last = task.section; if (task.section.isNotEmpty()) Text(task.section, fontWeight = FontWeight.SemiBold) }
                    Row(Modifier.dragSelectRow(drag, "t$i"), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(task.include, { v -> b = b.copy(tasks = b.tasks.toMutableList().also { l -> l[i] = l[i].copy(include = v) }) })
                        // Ticked on the paper: it goes in as done, and looks done here.
                        Column(Modifier.weight(1f).clickable { editing = "task" to i; value = task.text }) {
                            Text(task.text, textDecoration = if (task.done) TextDecoration.LineThrough else null, color = if (task.done) Handy.palette.textSecondary else MaterialTheme.colorScheme.onSurface)
                            if (task.done) Text(t("Already done"), Modifier.testTag("board-done"), fontSize = 12.sp, color = HandyColors.Accent)
                        }
                    }
                }
                if (b.events.isNotEmpty()) Text(t("Events"), fontWeight = FontWeight.SemiBold)
                b.events.forEachIndexed { i, e ->
                    Row(Modifier.dragSelectRow(drag, "e$i"), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(e.include, { v -> b = b.copy(events = b.events.toMutableList().also { l -> l[i] = l[i].copy(include = v) }) })
                        Text(e.title + (e.date?.let { " · " + DateTimeFormatter.ofPattern("EEE d MMM").format(it) + if (e.hasTime) " " + DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(it) else "" } ?: ""), Modifier.weight(1f).clickable { editing = "event" to i; value = e.title })
                    }
                }
                if (b.people.isNotEmpty()) Text(t("Who does what"), fontWeight = FontWeight.SemiBold)
                b.people.forEach { p -> Text("${p.person} · ${p.day}: ${p.what}", fontSize = 13.sp) }
                Spacer(Modifier.width(1.dp))
            }
        },
        confirmButton = {
            val n = b.tasks.count { it.include } + b.events.count { it.include } + b.people.size
            TextButton({ onAdd(b) }, enabled = n > 0) { Text(t("Add to my planner") + " ($n)") }
        },
        dismissButton = { TextButton(onClose) { Text(t("Cancel")) } })
    editing?.let { (kind, i) ->
        AlertDialog(onDismissRequest = { editing = null }, title = { Text(t("Fix it")) },
            text = { OutlinedTextField(value, { value = it }, singleLine = true) },
            confirmButton = { TextButton({
                b = if (kind == "task") b.copy(tasks = b.tasks.toMutableList().also { it[i] = it[i].copy(text = value) })
                    else b.copy(events = b.events.toMutableList().also { it[i] = it[i].copy(title = value) })
                editing = null
            }) { Text(t("Done")) } },
            dismissButton = { TextButton({ editing = null }) { Text(t("Cancel")) } })
    }
}
