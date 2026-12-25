package com.handytools.app.tools.sorted

import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.tools.Share
import com.handytools.app.ui.ChipRow
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Arrangement

/** Sorted — snap a bill, appointment card, form or notice; get what it is, what you owe, and the key
 *  date, then add it to your calendar in a tap. OCR + date/amount extraction run on every phone; the
 *  "add to calendar" opens the system Calendar prefilled, so Sorted needs no calendar permission. */
@Composable
fun SortedScreen() {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var text by remember { mutableStateOf(TextFieldValue("")) }
    var working by remember { mutableStateOf(false) }
    var parsed by remember { mutableStateOf<Parsed?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // What was read, open to correction before it's kept.
    var draft by remember { mutableStateOf<Letter?>(null) }
    var letters by remember { mutableStateOf(LetterStore.load(ctx)) }
    var note by remember { mutableStateOf<String?>(null) }
    // The photo just read: kept with the letter when it's kept.
    var page by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var seeing by remember { mutableStateOf<Letter?>(null) }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (!ok) note = "Notifications are off for Tenzy, so reminders can't reach you. Turn them on in Settings." }
    fun wantNotify() { if (android.os.Build.VERSION.SDK_INT >= 33 && !com.handytools.app.Permissions.canPostNotifications(ctx)) askNotify.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
    fun makeSense() {
        val p = SortedEngine.parse(text.text); parsed = p; note = null
        val due = p.due?.toInstant()?.atZone(java.time.ZoneId.systemDefault())?.toLocalDate()
        draft = Letter(kind = p.kind, title = p.title, amount = p.amount, due = due, summary = p.summary, remindDays = if (due != null) 1 else null, repeats = BillRepeats.rhythm(text.text))
    }

    // A letter put back from Recently deleted gets its reminder again.
    androidx.compose.runtime.LaunchedEffect(Unit) { LetterStore.sync(ctx) }

    fun usePhoto(uri: Uri?) {
        if (uri == null) return
        working = true; parsed = null; error = null
        scope.launch {
        val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.handytools.app.SafeBitmap.decode(ctx, uri) }
        if (bmp == null) { working = false; error = "Couldn't open that image. Try another one."; return@launch }
        page = bmp
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { working = false; val words = com.handytools.app.tools.ReadingOrder.of(it); text = TextFieldValue(words); if (words.isBlank()) error = "No readable text found in that image." else makeSense() }
            .addOnFailureListener { working = false; error = "Couldn't read that document. Try another photo." }
        }
    }
    val picker = com.handytools.app.tools.rememberLinePhotos(busy = { working }) { uri -> usePhoto(uri) }
    val camera = com.handytools.app.ui.rememberCamera { usePhoto(it) }

    // Once it's read, the answer comes first and the words it came from fold away under one line.
    var showWords by remember { mutableStateOf(false) }
    PowerToolPage("sorted", compactHeader = parsed != null) {
        com.handytools.app.tools.AskForWork(draft)
        if (parsed != null) com.handytools.app.ui.HTextButton(com.handytools.app.I18n.t("Text that was read") + if (showWords) " ▲" else " ▼", Modifier.testTag("sorted-words")) { showWords = !showWords }
        if (parsed == null || showWords) HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                BasicTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    decorationBox = { inner ->
                        if (text.text.isBlank()) Text(com.handytools.app.I18n.t("Snap or paste the document…"), style = MaterialTheme.typography.bodyLarge, color = Handy.palette.textSecondary)
                        inner()
                    })
            }
        }
        Spacer(Modifier.size(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HPrimaryButton("Photo", modifier = Modifier.weight(1f)) {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            HSecondaryButton(com.handytools.app.I18n.t("Camera"), Modifier.weight(1f).testTag("tool-camera")) { camera() }
            HSecondaryButton("Paste", Modifier.weight(1f).testTag("sorted-paste")) {
                scope.launch { when (val w = com.handytools.app.tools.Pasted.words(ctx)) { null -> note = com.handytools.app.tools.Pasted.EMPTY; "" -> note = com.handytools.app.tools.Pasted.NO_WORDS; else -> { text = TextFieldValue(w); page = null; makeSense() } } }
            }
        }

        if (text.text.trim().length >= 4 && (parsed == null || showWords)) {
            Spacer(Modifier.size(8.dp))
            if (parsed == null) HPrimaryButton("Make sense of it", enabled = !working, modifier = Modifier.fillMaxWidth()) { makeSense() }
            else HSecondaryButton("Make sense of it", enabled = !working, modifier = Modifier.fillMaxWidth()) { makeSense() }
        }
        if (working) { Spacer(Modifier.size(12.dp)); Text(com.handytools.app.I18n.t("Reading it…"), color = Handy.palette.textSecondary) }
        error?.let { Spacer(Modifier.size(12.dp)); Text(com.handytools.app.I18n.t(it), color = com.handytools.app.ui.HandyColors.Danger, style = MaterialTheme.typography.bodySmall) }

        val p = parsed; val d = draft
        if (p != null && d != null) {
            Spacer(Modifier.size(12.dp))
            Column(Modifier.fillMaxWidth()) {
                HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(com.handytools.app.I18n.t(d.kind).uppercase(), style = MaterialTheme.typography.labelSmall, color = com.handytools.app.ui.HandyColors.Accent)
                        Text(com.handytools.app.I18n.t("Check it and fix anything"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                        Spacer(Modifier.size(8.dp))
                        OutlinedTextField(d.title, { draft = d.copy(title = it) }, Modifier.fillMaxWidth().testTag("letter-title"), singleLine = true, label = { Text(com.handytools.app.I18n.t("What it is")) })
                        Spacer(Modifier.size(6.dp))
                        OutlinedTextField(d.amount.orEmpty(), { draft = d.copy(amount = it.ifBlank { null }) }, Modifier.fillMaxWidth().testTag("letter-amount"), singleLine = true, label = { Text(com.handytools.app.I18n.t("Amount")) })
                        Spacer(Modifier.size(8.dp))
                        ChipRow {
                            com.handytools.app.ui.HChip((d.due ?: java.time.LocalDate.now().plusDays(7)).let { day -> if (d.due == null) com.handytools.app.I18n.t("Add a date") else day.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)) }, d.due != null) {
                                val day = d.due ?: java.time.LocalDate.now().plusDays(7)
                                android.app.DatePickerDialog(ctx, { _, y, m, dd -> draft = draft?.copy(due = java.time.LocalDate.of(y, m + 1, dd), remindDays = draft?.remindDays ?: 1) }, day.year, day.monthValue - 1, day.dayOfMonth).show()
                            }
                            if (d.due != null) com.handytools.app.ui.HChip(com.handytools.app.I18n.t("No date"), false) { draft = d.copy(due = null, remindDays = null) }
                        }
                        if (d.due != null) {
                            Spacer(Modifier.size(8.dp))
                            Text(com.handytools.app.I18n.t("Repeats"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                            Spacer(Modifier.size(6.dp))
                            ChipRow {
                                com.handytools.app.ui.HChip(com.handytools.app.I18n.t("Never"), d.repeats == null) { draft = d.copy(repeats = null) }
                                BillRepeats.entries.forEach { r -> com.handytools.app.ui.HChip(com.handytools.app.I18n.t(r.title), d.repeats == r) { draft = d.copy(repeats = r, day = d.due.dayOfMonth) } }
                            }
                            Spacer(Modifier.size(8.dp))
                            Text(com.handytools.app.I18n.t("Remind me"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                            Spacer(Modifier.size(6.dp))
                            ChipRow { Letters.choices.forEach { (days, label) -> com.handytools.app.ui.HChip(com.handytools.app.I18n.t(label), d.remindDays == days) { draft = d.copy(remindDays = days); if (days != null) wantNotify() } } }
                            if (d.remindDays != null) {
                                Spacer(Modifier.size(8.dp))
                                ChipRow { listOf(7, 9, 12, 18).forEach { h -> com.handytools.app.ui.HChip(java.time.LocalTime.of(h, 0).format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT)), d.hour == h) { draft = d.copy(hour = h) } } }
                                if (d.remindDays > 0) com.handytools.app.ui.BigToggle(com.handytools.app.I18n.t("And again on the day"), d.alsoOnDay) { draft = d.copy(alsoOnDay = it) }
                                if (Letters.remindAt(d, java.time.LocalDateTime.now()).isEmpty()) Text(com.handytools.app.I18n.t("That moment has passed. Pick a later one."), style = MaterialTheme.typography.bodySmall, color = com.handytools.app.ui.HandyColors.Danger)
                                else HSecondaryButton("Test run", Modifier.testTag("letter-test")) { wantNotify(); note = if (LetterStore.post(ctx, d, test = true)) "Test sent. Pull down to see it." else "Notifications are off for Tenzy, so reminders can't reach you. Turn them on in Settings." }
                            }
                        }
                        // Call, email or copy what the letter printed.
                        val phones = Letters.phones(text.text); val mails = Letters.emails(text.text); val ref = Letters.reference(text.text)
                        if (phones.isNotEmpty() || mails.isNotEmpty() || ref != null) {
                            Spacer(Modifier.size(10.dp))
                            Text(com.handytools.app.I18n.t("From the letter"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                            Spacer(Modifier.size(6.dp))
                            ChipRow {
                                phones.forEach { n -> com.handytools.app.ui.HChip("☎ $n", false) { runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + n.filter { it.isDigit() || it == '+' }))) } } }
                                mails.forEach { m -> com.handytools.app.ui.HChip("✉ $m", false) { runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$m"))) } } }
                                ref?.let { com.handytools.app.ui.HChip("${com.handytools.app.I18n.t("Copy")} $it", false) { com.handytools.app.tools.power.CodesEngine.copy(ctx, "Reference", it); note = "Copied" } }
                            }
                        }
                        SortedEngine.payCaution(text.text)?.let { caution ->
                            Spacer(Modifier.size(8.dp))
                            Text(com.handytools.app.I18n.t(caution), style = MaterialTheme.typography.bodySmall, color = com.handytools.app.ui.HandyColors.Danger)
                        }
                    }
                }
                Spacer(Modifier.size(8.dp))
                HPrimaryButton("Keep it in My letters", modifier = Modifier.fillMaxWidth().testTag("letter-keep")) {
                    val kept = if (d.page == null) page?.let { b -> LetterPages.keep(ctx, listOf(b)) } else d.page
                    LetterStore.save(ctx, d.copy(page = kept)); letters = LetterStore.load(ctx); draft = null; parsed = null; text = TextFieldValue(""); page = null
                    note = if (Letters.remindAt(d, java.time.LocalDateTime.now()).isNotEmpty()) "Kept, with your reminder set." else "Kept in My letters."
                }
                Spacer(Modifier.size(8.dp))
                if (d.due != null) {
                    HSecondaryButton("Add to Calendar", modifier = Modifier.fillMaxWidth()) {
                        // The time the letter gives; nine in the morning when it gives none.
                        val at = p.due?.toInstant()?.atZone(java.time.ZoneId.systemDefault())?.takeIf { it.toLocalDate() == d.due }?.toLocalTime()?.takeIf { it != java.time.LocalTime.MIDNIGHT } ?: java.time.LocalTime.of(9, 0)
                        val start = Calendar.getInstance().apply { set(d.due.year, d.due.monthValue - 1, d.due.dayOfMonth, at.hour, at.minute, 0) }
                        val title = if (d.amount != null) "${d.title} — ${d.amount}" else d.title
                        val intent = Intent(Intent.ACTION_INSERT)
                            .setData(CalendarContract.Events.CONTENT_URI)
                            .putExtra(CalendarContract.Events.TITLE, title)
                            .putExtra(CalendarContract.Events.DESCRIPTION, p.summary)
                            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start.timeInMillis)
                            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start.timeInMillis + 3600_000)
                        runCatching { ctx.startActivity(intent) }
                    }
                    Spacer(Modifier.size(8.dp))
                }
                HSecondaryButton("Copy / Share", modifier = Modifier.fillMaxWidth()) { Share.text(ctx, Parsed(d.kind, d.title, d.amount, d.due?.let { Date.from(it.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()) }, d.summary).shareText()) }
                Text(com.handytools.app.I18n.t("A reading aid, not official advice — always check the original for the exact terms and deadline."),
                    style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 10.dp))
            }
        }
        note?.let { Spacer(Modifier.size(10.dp)); Text(com.handytools.app.I18n.t(it), color = Handy.palette.textSecondary, style = MaterialTheme.typography.bodySmall) }

        if (letters.isNotEmpty()) {
            Spacer(Modifier.size(20.dp))
            Text(com.handytools.app.I18n.t("My letters"), style = MaterialTheme.typography.titleLarge)
            Letters.monthTotals(letters).forEach { (m, n, sum) ->
                Text(m.atDay(1).format(java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy")) + " · $n " + com.handytools.app.I18n.t("due") + if (sum.isNotEmpty()) " · $sum" else "",
                    style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 4.dp))
            }
            val today = java.time.LocalDate.now()
            Letters.ordered(letters).forEach { l ->
                Spacer(Modifier.size(8.dp))
                HCard(Modifier.fillMaxWidth().testTag("letter-row")) {
                    Row(Modifier.padding(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(l.done, { LetterStore.toggleDone(ctx, l); letters = LetterStore.load(ctx) })
                        Column(Modifier.weight(1f)) {
                            Text(l.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            val late = Letters.overdue(l, today)
                            Text(listOfNotNull(l.amount, l.due?.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)), if (late) com.handytools.app.I18n.t("overdue") else null).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = if (late) com.handytools.app.ui.HandyColors.Danger else Handy.palette.textSecondary)
                            if (l.page != null && LetterPages.file(ctx, l.page).exists()) Text(com.handytools.app.I18n.t("See the letter"), style = MaterialTheme.typography.labelLarge, color = com.handytools.app.ui.HandyColors.Accent,
                                modifier = Modifier.testTag("letter-see").clickable { seeing = l }.padding(vertical = 4.dp))
                        }
                        com.handytools.app.ui.HTextButton(com.handytools.app.I18n.t("Open")) { draft = l; parsed = Parsed(l.kind, l.title, l.amount, null, l.summary); note = null }
                        com.handytools.app.ui.HTextButton(com.handytools.app.I18n.t("Delete")) { LetterStore.delete(ctx, l); letters = LetterStore.load(ctx) }
                    }
                }
            }
            Text(com.handytools.app.I18n.t("Kept on this phone. Tick one when it's done and its reminder stops."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 8.dp))
        }
        seeing?.let { l -> LetterPageView(l) { seeing = null } }
    }
}

data class Parsed(val kind: String, val title: String, val amount: String?, val due: Date?, val summary: String) {
    fun shareText(): String {
        val sb = StringBuilder("$kind: $title\n$summary")
        if (amount != null) sb.append("\nAmount: $amount")
        if (due != null) sb.append("\nDate: ${DateFormat.getDateInstance(DateFormat.FULL).format(due)}")
        return sb.append(com.handytools.app.I18n.t("\n\n(Reading aid, not advice — Tenzy)")).toString()
    }
}

/** The letter's kept page: to look at, and to send. */
@Composable
private fun LetterPageView(l: Letter, close: () -> Unit) {
    val ctx = LocalContext.current
    val name = l.page ?: return
    val pic = remember(name) { LetterPages.picture(ctx, name) }
    com.handytools.app.ui.SolidDialog(close, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).testTag("letter-page")) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(com.handytools.app.I18n.t("The letter"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                com.handytools.app.ui.HTextButton(com.handytools.app.I18n.t("Done"), Modifier.testTag("letter-page-done")) { close() }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                if (pic != null) androidx.compose.foundation.Image(pic.asImageBitmap(), l.title, Modifier.fillMaxWidth())
                else Text(com.handytools.app.I18n.t("Couldn't open that image. Try another one."), color = Handy.palette.textSecondary)
            }
            HPrimaryButton("Share", Modifier.fillMaxWidth().padding(16.dp).testTag("letter-page-share")) { Share.file(ctx, LetterPages.file(ctx, name), "application/pdf") }
        }
    }
}
