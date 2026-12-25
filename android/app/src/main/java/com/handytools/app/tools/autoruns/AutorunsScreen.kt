package com.handytools.app.tools.autoruns

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import android.provider.MediaStore
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.handytools.app.ui.dragSelectArea
import com.handytools.app.ui.dragSelectRow
import com.handytools.app.I18n
import com.handytools.app.Permissions
import com.handytools.app.ui.BackArrow
import com.handytools.app.ui.ChipRow
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Autoruns (the iPhone's My stuff › Set an autorun): each autorun Android does, in the iPhone's sections — a switch, when
 * it comes back, and Test run. A notification (or Test run) opens its run, which shows everything it made before
 * anything is saved or deleted.
 */
@Composable
fun AutorunsScreen() {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf<SmartRuns.Kind?>(null) }
    var running by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<SmartRuns.Kind?>(null) }
    // Opened from a notification that said its result is there: that result, as it was made.
    var fromNotice by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val tapped = Autoruns.pending
    LaunchedEffect(tapped) { tapped?.let { id -> SmartRuns.Kind.of(id)?.let { fromNotice = Autoruns.pendingReady; running = it }; Autoruns.pending = null; Autoruns.pendingReady = false } }
    // A tapped summary of one of the person's own tools: that tool's results.
    var ownOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val tappedOwn = CustomRuns.pending
    LaunchedEffect(tappedOwn) { tappedOwn?.let { ownOpen = it; CustomRuns.pending = null } }
    ownOpen?.let { id -> CustomRunReview(id) { ownOpen = null }; return }
    val r = running
    if (r != null) { val made = remember(r, fromNotice) { if (fromNotice) AutorunMade.load(ctx, r) else null }; AutorunRun(r, made) { running = null; fromNotice = false }; return }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = HandyTokens.Gutter)) {
        BackArrow(Modifier.padding(top = HandyTokens.Space4))
        Text(I18n.t("Smart autoruns"), style = MaterialTheme.typography.headlineMedium)
        Text(I18n.t("Small jobs done for you each day"),
            style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
        Spacer(Modifier.height(HandyTokens.Space12))
        // Ready for you: today's results, each one tap from what was made.
        val ready = remember(running) { AutorunMade.today(ctx).filter { AutorunMade.load(ctx, it.first) != null } }
        val own = remember(running, ownOpen) { CustomRuns.today(ctx) }
        if (ready.isNotEmpty() || own.isNotEmpty()) {
            Text(I18n.t("Ready for you"), Modifier.padding(bottom = HandyTokens.Space8), style = MaterialTheme.typography.titleSmall, color = Handy.palette.textSecondary)
            ready.forEach { (k, short, where) ->
                HCard(Modifier.fillMaxWidth().testTag("ready-${k.id}"), onClick = { fromNotice = true; running = k }) {
                    Column(Modifier.padding(HandyTokens.Space12)) {
                        Text(I18n.t(k.title), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(short, where).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 2)
                    }
                }
                Spacer(Modifier.height(HandyTokens.Space8))
            }
            own.forEach { (id, name, line) ->
                HCard(Modifier.fillMaxWidth().testTag("ready-own-$id"), onClick = { ownOpen = id }) {
                    Column(Modifier.padding(HandyTokens.Space12)) {
                        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(line, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 2)
                    }
                }
                Spacer(Modifier.height(HandyTokens.Space8))
            }
        }
        SmartRuns.Section.entries.forEach { section ->
            val kinds = Autoruns.here(ctx).filter { it.section == section }
            if (kinds.isEmpty()) return@forEach
            Text(I18n.t(section.title), Modifier.padding(top = HandyTokens.Space12, bottom = HandyTokens.Space8),
                style = MaterialTheme.typography.titleSmall, color = Handy.palette.textSecondary)
            kinds.forEach { k ->
                AutorunCard(k, expanded = open == k, onToggle = { open = if (open == k) null else k }, onTest = { running = k })
                Spacer(Modifier.height(HandyTokens.Space8))
            }
        }
        Spacer(Modifier.height(HandyTokens.Space24))
    }
}

private fun timeLabel(ctx: Context, h: Int, m: Int): String =
    LocalTime.of(h, m).format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm a", Locale.getDefault()))

@Composable
private fun AutorunCard(k: SmartRuns.Kind, expanded: Boolean, onToggle: () -> Unit, onTest: () -> Unit) {
    val ctx = LocalContext.current
    var plan by remember { mutableStateOf(Autoruns.plan(ctx, k)) }
    fun set(p: SmartRuns.Plan) { plan = p; Autoruns.setPlan(ctx, k, p) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    HCard(Modifier.fillMaxWidth().testTag("autorun-${k.id}"), onClick = onToggle) {
        Column(Modifier.padding(HandyTokens.Space12), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).background(Color(k.color), CircleShape))
                Spacer(Modifier.width(HandyTokens.Space8))
                Column(Modifier.weight(1f)) {
                    Text(I18n.t(k.title), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val times = plan.times.joinToString(" · ") { (h, m) -> timeLabel(ctx, h, m) }
                    Text(if (plan.on) times else I18n.t("Off"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 1)
                }
                Switch(plan.on, { on ->
                    set(plan.copy(on = on))
                    if (on && !Permissions.canPostNotifications(ctx) && Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                }, Modifier.testTag("autorun-${k.id}-switch"))
            }
            if (expanded) {
                Text(I18n.t(Autoruns.line(k)), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                ChipRow {
                    HChip(timeLabel(ctx, plan.hour, plan.minute), false) {
                        TimePickerDialog(ctx, { _, h, m -> set(plan.copy(hour = h, minute = m)) }, plan.hour, plan.minute, DateFormat.is24HourFormat(ctx)).show()
                    }
                    if (!k.weekly) {
                        HChip(I18n.t("Once a day"), !plan.twice) { set(plan.copy(twice = false)) }
                        HChip(I18n.t("Twice a day"), plan.twice) { set(plan.copy(twice = true)) }
                    }
                }
                if (k.weekly) {
                    val names = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
                    ChipRow { (1..7).forEach { d -> HChip(I18n.t(names[d - 1]), plan.weekday == d) { set(plan.copy(weekday = d)) } } }
                }
                if (k in AutorunMade.autoCan) {
                    // Review: made and waiting for a look. Auto: finished for you (rows added, picture or video saved, PDF in Downloads); originals are never touched.
                    var auto by remember { mutableStateOf(AutorunMade.auto(ctx, k)) }
                    ChipRow {
                        HChip(I18n.t("Let me look first"), !auto) { auto = false; AutorunMade.setAuto(ctx, k, false) }
                        HChip(I18n.t("Do it for me"), auto) { auto = true; AutorunMade.setAuto(ctx, k, true) }
                    }
                }
                HSecondaryButton(I18n.t("Test run"), Modifier.fillMaxWidth().testTag("autorun-${k.id}-test")) { onTest() }
            }
        }
    }
}

/** One autorun's run: does the work with a live progress bar, then shows what it made. */
@Composable
fun AutorunRun(k: SmartRuns.Kind, made: AutorunMade.Made? = null, onClose: () -> Unit) {
    when (k) {
        SmartRuns.Kind.HEAVY_VIDEOS -> HeavyVideosRun(made as? AutorunMade.Made.Smaller, onClose)
        SmartRuns.Kind.OVERDUE_INVOICES -> OverdueInvoicesRun(onClose)
        SmartRuns.Kind.CONTACTS_BACKUP -> ContactsBackupRun(made as? AutorunMade.Made.Backup, onClose)
        SmartRuns.Kind.READY_TO_POST -> ReadyToPostRun(made as? AutorunMade.Made.Clips, onClose)
        SmartRuns.Kind.DAY_COLLAGE -> DayCollageRun(made as? AutorunMade.Made.Collage, onClose)
        SmartRuns.Kind.WEEK_FILM -> WeekFilmRun(made as? AutorunMade.Made.Film, onClose)
        SmartRuns.Kind.TIDY_PHOTOS -> TidyPhotosRun(made as? AutorunMade.Made.Tidy, onClose)
        SmartRuns.Kind.RECEIPTS -> ReceiptsRun(onClose, already = made is AutorunMade.Made.Receipts)
        SmartRuns.Kind.BUSINESS_CARDS -> PaperRun(k, made as? AutorunMade.Made.Cards, onClose)
        SmartRuns.Kind.PAPER_PDFS -> PaperPdfsRun(made as? AutorunMade.Made.Pdfs, onClose)
        SmartRuns.Kind.VOICE_NOTES -> VoiceNotesRun(made as? AutorunMade.Made.Notes, onClose)
        else -> LaunchedEffect(k) { onClose() }
    }
}

private fun canReadVideos(ctx: Context): Boolean = ContextCompat.checkSelfPermission(ctx,
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

@Composable
private fun HeavyVideosRun(made: AutorunMade.Made.Smaller?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var allowed by remember { mutableStateOf(made != null || canReadVideos(ctx)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok }
    val run = SmallerRun; val ready = run.ready; val safe = run.safe; val left = run.left
    val delete = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        run.answered(res.resultCode == android.app.Activity.RESULT_OK)
    }

    LaunchedEffect(allowed) {
        if (made != null) { run.show(made); return@LaunchedEffect }
        if (!allowed) { ask.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE); return@LaunchedEffect }
        run.begin(ctx)
    }
    DisposableEffect(Unit) { onDispose { if (com.handytools.app.tools.hostActivity(ctx)?.isChangingConfigurations != true) run.leave() } }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = HandyTokens.Gutter),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        HTextButton(I18n.t("‹ Back")) { onClose() }
        Text(I18n.t("Smaller videos"), style = MaterialTheme.typography.headlineMedium)
        if (!allowed) { Text(I18n.t("Tenzy needs to see your videos to find the heavy ones."), color = Handy.palette.textSecondary); return@Column }
        if (!run.finished) {
            Text(run.stage, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            RunBar(run.progress) { onClose() }
            return@Column
        }
        if (ready.isNotEmpty()) {
            Text("${I18n.t("Saves")} ${HeavyVideos.human(ready.sumOf { it.saving })} — ${I18n.t("same picture size, same frame rate, checked frame by frame.")}",
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("smartvideos-total"))
        }
        if (ready.isEmpty() && left.isEmpty() && run.answer == null) Text(I18n.t("Nothing heavy — every new video is already a sensible size."), color = Handy.palette.textSecondary)
        ready.forEach { s ->
            HCard(Modifier.fillMaxWidth().testTag("smartvideo-row")) {
                Column(Modifier.padding(HandyTokens.Space12), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(s.item.name, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${HeavyVideos.human(s.item.bytes)} → ${HeavyVideos.human(s.bytes)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(I18n.t(if (com.handytools.app.tools.shrink.ShrinkEngine.looksTheSame(s.worstDb)) com.handytools.app.I18n.t("Looks the same — 7 frames checked") else com.handytools.app.I18n.t("A touch softer — look before you keep")),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    var look by remember(s.file) { mutableStateOf(false) }
                    HTextButton(I18n.t("Preview the new copy"), Modifier.testTag("smartvideo-preview")) { look = true }
                    if (look) com.handytools.app.tools.reclaim.CompareSheet(com.handytools.app.tools.shrink.ShrinkEngine.Made(
                        com.handytools.app.tools.shrink.ShrinkEngine.Item(s.item.uri, s.item.bytes, s.item.name, s.item.created, (s.item.seconds * 1000).toLong(), s.item.width, s.item.height, null, "video/mp4"),
                        s.file, s.bytes, s.worstDb), true) { look = false }
                }
            }
        }
        left.forEach { (item, why) ->
            Text("${item.name}: ${I18n.t(why)}", style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (safe.isNotEmpty() && !run.saving) Text("${safe.size} ${I18n.t(if (safe.size == 1) "smaller copy saved to your videos, with its original date." else "smaller copies saved to your videos, with their original dates.")}",
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("smartvideos-saved"))
        run.missed.forEach { s -> Text(I18n.f("Couldn't save the smaller copy of “%@”. The original was kept.", s.item.name), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("smartvideos-missed")) }
        run.answer?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
        val rest = ready.size - safe.size
        if (rest > 0) HPrimaryButton(if (run.saving) I18n.t("Saving…") else if (run.missed.isNotEmpty()) I18n.t("Try again") else "${I18n.t("Save")} $rest ${I18n.t(if (rest == 1) "smaller copy" else "smaller copies")}",
            Modifier.fillMaxWidth().testTag("smartvideos-save"), enabled = !run.saving) { run.save(ctx) }
        if (safe.isNotEmpty() && !run.saving && run.answer == null && Build.VERSION.SDK_INT >= 30) {
            HSecondaryButton("${I18n.t("Delete the")} ${safe.size} ${I18n.t(if (safe.size == 1) "original" else "originals")} · ${I18n.t("frees")} ${HeavyVideos.human(safe.sumOf { it.saving })}",
                Modifier.fillMaxWidth().testTag("smartvideos-delete")) {
                runCatching { MediaStore.createTrashRequest(ctx.contentResolver, run.originals(), true) }.getOrNull()?.let { pi ->
                    delete.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                }
            }
            Text(I18n.t("Your phone asks first. Originals stay in its trash for 30 days."), style = MaterialTheme.typography.labelSmall, color = Handy.palette.textSecondary)
        }
        Spacer(Modifier.height(HandyTokens.Space24))
    }
}

/** Every overdue invoice with its reminder ready: read it, send it from your email app, or mark it paid. */
@Composable
private fun OverdueInvoicesRun(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val k = SmartRuns.Kind.OVERDUE_INVOICES
    val now = remember { System.currentTimeMillis() }
    var docs by remember { mutableStateOf(OverdueInvoices.overdue(com.handytools.app.tools.invoice.InvoiceStore.load(ctx), now)) }
    var showing by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { Autoruns.markRun(ctx, k, now); Autoruns.clearReady(ctx, k) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = HandyTokens.Gutter),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        HTextButton(I18n.t("‹ Back")) { onClose() }
        Text(I18n.t(k.title), style = MaterialTheme.typography.headlineSmall)
        if (docs.isEmpty()) Text(I18n.t("Nothing is overdue — every invoice is paid or not due yet."), color = Handy.palette.textSecondary)
        docs.forEach { d ->
            val late = OverdueInvoices.daysLate(d, now)
            val (subject, body) = remember(d.id) { OverdueInvoices.reminder(d, now) }
            HCard(Modifier.fillMaxWidth().testTag("overdue-${d.number}"), onClick = { showing = if (showing == d.id) null else d.id }) {
                Column(Modifier.padding(HandyTokens.Space12), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space4)) {
                    Text(d.who.ifBlank { d.number }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${d.number} · ${OverdueInvoices.amount(d)} · $late ${I18n.t("days late")}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (showing == d.id) {
                        Text(subject, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(body, style = MaterialTheme.typography.bodySmall)
                    }
                    HPrimaryButton(I18n.t("Email the reminder"), Modifier.fillMaxWidth().testTag("overdue-send")) {
                        val pdf = runCatching { com.handytools.app.tools.invoice.buildInvoicePdf(ctx, d) }.getOrNull()
                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = if (pdf != null) "application/pdf" else "text/plain"
                            OverdueInvoices.email(d.to)?.let { putExtra(android.content.Intent.EXTRA_EMAIL, arrayOf(it)) }
                            putExtra(android.content.Intent.EXTRA_SUBJECT, subject); putExtra(android.content.Intent.EXTRA_TEXT, body)
                            pdf?.let {
                                putExtra(android.content.Intent.EXTRA_STREAM, com.handytools.app.tools.Share.address(ctx, com.handytools.app.tools.Share.steady(ctx, it)))
                                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                        }
                        runCatching { ctx.startActivity(android.content.Intent.createChooser(intent, I18n.t("Email the reminder"))) }
                    }
                    HTextButton(I18n.t("Mark paid"), Modifier.fillMaxWidth()) {
                        com.handytools.app.tools.invoice.InvoiceStore.setPaid(ctx, d.id, true)
                        docs = docs.filterNot { it.id == d.id }
                    }
                }
            }
        }
        Spacer(Modifier.height(HandyTokens.Space24))
    }
}

/** This week's copy of every contact, and anyone who's disappeared since the last one, one tap from coming back. */
@Composable
private fun ContactsBackupRun(made: AutorunMade.Made.Backup?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val k = SmartRuns.Kind.CONTACTS_BACKUP
    var allowed by remember { mutableStateOf(made != null || ContactsBackup.canRead(ctx)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok }
    var result by remember { mutableStateOf(made?.result) }
    var working by remember { mutableStateOf(made == null) }
    LaunchedEffect(allowed) {
        if (made != null) return@LaunchedEffect
        if (!allowed) { ask.launch(Manifest.permission.READ_CONTACTS); working = false; return@LaunchedEffect }
        working = true
        result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { ContactsBackup.make(ctx) }.getOrNull() }
        Autoruns.markRun(ctx, k, System.currentTimeMillis()); Autoruns.clearReady(ctx, k)
        working = false
    }
    fun open(cards: List<ContactsBackup.Card>) {
        val f = ContactsBackup.handBack(ctx, cards)
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
        runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, "text/x-vcard")
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = HandyTokens.Gutter),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        HTextButton(I18n.t("‹ Back")) { onClose() }
        Text(I18n.t("My contacts backup"), style = MaterialTheme.typography.headlineSmall)
        if (!allowed) { Text(I18n.t("Tenzy needs to see your contacts to copy them."), color = Handy.palette.textSecondary); return@Column }
        if (working) { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()); return@Column }
        val r = result
        if (r == null) { Text(I18n.t("There are no contacts on this phone to copy."), color = Handy.palette.textSecondary); return@Column }
        Text(I18n.fmt("%d contacts copied, kept on this phone.", r.count), style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("contacts-copied"))
        if (r.gone.isNotEmpty()) {
            Text(I18n.t("Deleted by mistake, or lost with an account? Bring them back exactly as they were."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            r.gone.forEach { c ->
                HCard(Modifier.fillMaxWidth().testTag("contact-gone")) {
                    Row(Modifier.padding(HandyTokens.Space12), verticalAlignment = Alignment.CenterVertically) {
                        Text(c.name.ifBlank { c.numbers.firstOrNull().orEmpty() }, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        HTextButton(I18n.t("Bring back")) { open(listOf(c)) }
                    }
                }
            }
            if (r.gone.size > 1) HSecondaryButton(I18n.t("Bring them all back"), Modifier.fillMaxWidth()) { open(r.gone) }
        } else if (r.since != null) Text(I18n.t("Everyone from last week's copy is still here."), color = Handy.palette.textSecondary)
        HPrimaryButton(I18n.t("Email it to myself"), Modifier.fillMaxWidth()) {
            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider",
                java.io.File(ctx.cacheDir, r.file.name).also { r.file.copyTo(it, overwrite = true) })
            val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/x-vcard")
                .putExtra(android.content.Intent.EXTRA_SUBJECT, I18n.t("My contacts backup"))
                .putExtra(android.content.Intent.EXTRA_TEXT, I18n.t("A copy of my contacts, to keep safe. Open the attachment on any phone or computer to bring them back."))
                .putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            runCatching { ctx.startActivity(android.content.Intent.createChooser(i, I18n.t("Email it to myself"))) }
        }
        Spacer(Modifier.height(HandyTokens.Space24))
    }
}

/** Today's best clips made tall with the look on: watch each, then save it to your videos or post it. */
@Composable
private fun ReadyToPostRun(given: AutorunMade.Made.Clips?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val k = SmartRuns.Kind.READY_TO_POST
    var allowed by remember { mutableStateOf(canReadVideos(ctx) || given != null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok }
    var stage by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf(0.0) }
    var finished by remember { mutableStateOf(given != null) }
    val made = remember { mutableStateListOf<Pair<ReadyToPost.Clip, java.io.File>>().apply { given?.let { addAll(it.made) } } }
    val saved = remember { mutableStateListOf<String>() }
    var job by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(allowed) {
        if (given != null) return@LaunchedEffect
        if (!allowed) { ask.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE); return@LaunchedEffect }
        job = scope.launch {
            val now = System.currentTimeMillis()
            stage = I18n.t("Looking at your new videos…")
            val clips = ReadyToPost.find(ctx, Autoruns.windowFor(ctx, k, now))
            clips.forEachIndexed { i, c ->
                stage = "${I18n.t("Making it ready to post")} · ${i + 1} / ${clips.size}"
                ReadyToPost.make(ctx, c.uri) { p -> progress = (i + p) / clips.size }?.let { made += c to it }
            }
            Autoruns.markRun(ctx, k, now); Autoruns.clearReady(ctx, k)
            finished = true
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = HandyTokens.Gutter),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        HTextButton(I18n.t("‹ Back")) { job?.cancel(); onClose() }
        Text(I18n.t("Ready to post"), style = MaterialTheme.typography.headlineSmall)
        if (!allowed) { Text(I18n.t("Tenzy needs to see your videos to find new clips."), color = Handy.palette.textSecondary); return@Column }
        if (!finished) {
            Text(stage, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            RunBar(progress) { job?.cancel(); onClose() }
            return@Column
        }
        if (made.isEmpty()) Text(I18n.t("No new clips to make ready — film something and try again."), color = Handy.palette.textSecondary)
        made.forEach { (c, f) ->
            com.handytools.app.tools.studio.ResultPlayer(f, "ready-${c.uri.lastPathSegment}")
            Row(horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                HSecondaryButton(I18n.t(if (c.uri.toString() in saved) "Saved to your videos" else "Save to my videos"), Modifier.weight(1f), enabled = c.uri.toString() !in saved) {
                    if (ReadyToPost.saveVideo(ctx, f, c.name.substringBeforeLast('.') + " (ready to post).mp4", c.created) != null) saved += c.uri.toString()
                }
                HPrimaryButton(I18n.t("Post it"), Modifier.weight(1f)) { com.handytools.app.tools.Share.file(ctx, f, "video/mp4") }
            }
        }
        Spacer(Modifier.height(HandyTokens.Space24))
    }
}

private fun canReadPhotos(ctx: Context): Boolean = ContextCompat.checkSelfPermission(ctx,
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

/** How far a run is, how long it's been, and Stop (what it already made or found is kept). */
@Composable
private fun RunBar(progress: Double, onStop: () -> Unit) {
    var seconds by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1000); seconds++ } }
    val p = progress.toFloat().coerceIn(0f, 1f)
    if (p <= 0f) LinearProgressIndicator(modifier = Modifier.fillMaxWidth().testTag("autorun-progress"))     // moving, not an empty bar, until there's something to show
    else com.handytools.app.ui.ThinBar(progress = { p }, modifier = Modifier.fillMaxWidth().testTag("autorun-progress"))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("%d:%02d".format(seconds / 60, seconds % 60), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        HTextButton(I18n.t("Stop"), Modifier.testTag("autorun-stop")) { onStop() }
    }
}

/**
 * Receipts that aren't in the expense sheet yet, however old. Each shows up the moment it's read and can be looked over while the
 * rest are still being looked for; it waits here until it's added or skipped, and then it never comes back.
 */
@Composable
internal fun ReceiptsRun(onClose: () -> Unit, gather: suspend (Context, (Int, Int) -> Unit, () -> Unit) -> Int =
        { c, progress, found -> PaperFinds.gatherReceipts(c, progress = progress, found = found) }, /** Read already, with no page open: they're shown as they are. */ already: Boolean = false) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val k = SmartRuns.Kind.RECEIPTS
    var allowed by remember { mutableStateOf(canReadPhotos(ctx) || already) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok }
    var state by remember { mutableStateOf(ReceiptsWaiting.load(ctx)) }
    var at by remember { mutableStateOf(0 to 0) }
    var working by remember { mutableStateOf(false) }
    var missed by remember { mutableStateOf(0) }
    var stopped by remember { mutableStateOf(false) }
    var turn by remember { mutableStateOf(0) }
    val left = remember { mutableStateListOf<String>() }      // unticked: they go on waiting
    var done by remember { mutableStateOf<String?>(null) }
    var skipped by remember { mutableStateOf<PaperFinds.Receipt?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var folder by remember { mutableStateOf(PaperFinds.pdfFolder(ctx)) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree -> tree?.let { PaperFinds.setPdfFolder(ctx, it); folder = it; turn++ } }
    LaunchedEffect(allowed, turn) {
        if (already && turn == 0) return@LaunchedEffect
        if (!allowed) { ask.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE); return@LaunchedEffect }
        job?.cancel()
        working = true; stopped = false; at = 0 to 0; missed = 0
        val mine = scope.launch {
            val now = System.currentTimeMillis()
            missed = gather(ctx, { d, n -> scope.launch { if (d >= at.first) at = d to n } }) { scope.launch { state = ReceiptsWaiting.load(ctx) } }
            Autoruns.markRun(ctx, k, now); Autoruns.clearReady(ctx, k)
        }
        job = mine
        mine.invokeOnCompletion { scope.launch { if (job === mine) { state = ReceiptsWaiting.load(ctx); working = false } } }
    }
    fun settle(s: ReceiptsWaiting.State) { state = s; if (s.waiting.isEmpty()) Autoruns.quiet(ctx, k) }
    val day = remember { java.text.SimpleDateFormat("d MMM yyyy", Locale.getDefault()) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = HandyTokens.Gutter),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        HTextButton(I18n.t("‹ Back")) { job?.cancel(); onClose() }
        Text(I18n.t("Receipts waiting"), style = MaterialTheme.typography.headlineSmall)
        if (!allowed) { Text(I18n.t("To find your receipts, Tenzy needs to look through your photos. It reads them on this phone only — nothing is uploaded."), color = Handy.palette.textSecondary); return@Column }
        if (working) {
            val (d, n) = at
            Text(if (n == 0) I18n.t("Looking for photos…") else "${I18n.t("Looking at photo")} ${minOf(n, d + 1)} ${I18n.t("of")} $n", Modifier.testTag("receipts-stage"), style = MaterialTheme.typography.bodyMedium)
            RunBar(if (n == 0) 0.0 else d.toDouble() / n) { stopped = true; job?.cancel(); working = false; state = ReceiptsWaiting.load(ctx) }
        } else {
            if (stopped) Text(I18n.t("Stopped. What was found is kept."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            if (missed > 0) Text(if (missed == 1) I18n.t("1 photo couldn't be opened in time.") else I18n.fmt("%d photos couldn't be opened in time.", missed), Modifier.testTag("receipts-missed"),
                style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            if (stopped || missed > 0) HSecondaryButton("Look again", Modifier.fillMaxWidth().testTag("receipts-again")) { turn++ }
        }
        done?.let { Text(it, Modifier.testTag("receipts-done"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
        skipped?.let { r -> HTextButton("${I18n.t("Put it back")} · ${r.merchant.ifBlank { I18n.t("Receipt") }}", Modifier.testTag("receipt-undo")) { settle(ReceiptsWaiting.update(ctx) { it.putBack(r) }); skipped = null } }
        val list = state.waiting
        if (list.isEmpty() && !working && !stopped && done == null) Text(I18n.t("No receipt that isn't in your sheet or skipped already."), Modifier.testTag("receipts-none"), color = Handy.palette.textSecondary)
        if (list.isNotEmpty()) Text(I18n.t("They wait here until you add or skip them."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        list.forEach { r ->
            val id = r.photo
            HCard(Modifier.fillMaxWidth().testTag("receipt-row")) {
                Column(Modifier.padding(HandyTokens.Space12), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space4)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.merchant.ifBlank { I18n.t("Receipt") }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOf(r.dateMs?.let { day.format(java.util.Date(it)) } ?: "", r.total, if (r.tax.isBlank()) "" else "${I18n.t("Tax")} ${r.tax}").filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 1)
                        }
                        androidx.compose.material3.Checkbox(id !in left, { on -> if (on) left.remove(id) else left.add(id) }, Modifier.testTag("receipt-tick"))
                    }
                    // Why an older one is here.
                    if (r.saved > 0) Text(I18n.fmt("Saved to your phone %@", day.format(java.util.Date(r.saved))), Modifier.testTag("receipt-saved"), style = MaterialTheme.typography.labelSmall, color = Handy.palette.textSecondary, maxLines = 2)
                    com.handytools.app.tools.receipts.CheckDate(r.dateMs == null) { d -> state = ReceiptsWaiting.update(ctx) { it.changed(r.copy(dateMs = com.handytools.app.tools.receipts.ReceiptVault.ms(d), dated = true)) } }
                    if (r.taxOdd) Text(I18n.t("The tax is too big for this total. One of the two was read wrong: check them against the receipt."), Modifier.testTag("receipt-tax-odd"),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    // Held back until the total is put in, or said to be right.
                    if (r.check || r.total.isBlank()) {
                        com.handytools.app.tools.receipts.CheckTotal(true, false, if (r.total.isBlank()) null else { on -> if (on) state = ReceiptsWaiting.update(ctx) { it.changed(r.copy(check = false)) } })
                        var sum by remember(id) { mutableStateOf(r.total) }
                        fun keep() { com.handytools.app.tools.Amount.parse(sum)?.takeIf { it > 0 }?.let { v -> state = ReceiptsWaiting.update(ctx) { it.changed(r.copy(total = String.format(java.util.Locale.US, "%.2f", v), check = false, taxOdd = false)) } } }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.OutlinedTextField(sum, { sum = it }, Modifier.weight(1f).testTag("receipt-sum"), singleLine = true, label = { Text(I18n.t("Total")) }, keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { keep() }),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal, imeAction = androidx.compose.ui.text.input.ImeAction.Done))
                            HTextButton(I18n.t("Done"), Modifier.testTag("receipt-sum-done")) { keep() }
                        }
                    }
                    if (r.merchant.isBlank()) {
                        var shop by remember(id) { mutableStateOf("") }
                        androidx.compose.material3.OutlinedTextField(shop, { shop = it }, Modifier.fillMaxWidth().testTag("receipt-shop"), singleLine = true, label = { Text(I18n.t("Which shop?")) },
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { if (shop.isNotBlank()) state = ReceiptsWaiting.update(ctx) { it.changed(r.copy(merchant = shop.trim())) } }),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done))
                    }
                    Row {
                        HTextButton(I18n.t("See the photo")) { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(id)).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)) } }
                        HTextButton(I18n.t("Skip"), Modifier.testTag("receipt-skip")) { settle(ReceiptsWaiting.update(ctx) { it.dealt(listOf(r)) }); skipped = r; done = null }
                    }
                }
            }
        }
        val chosen = list.filter { it.photo !in left && !it.check && it.total.isNotBlank() && it.dateMs != null }
        if (chosen.isNotEmpty()) HPrimaryButton(I18n.fmt("Add %d to my expense sheet", chosen.size), Modifier.fillMaxWidth().testTag("receipts-add")) {
            val r = PaperFinds.addToSheet(ctx, chosen)
            settle(ReceiptsWaiting.update(ctx) { it.dealt(chosen) }); skipped = null
            done = listOfNotNull(if (r.rows > 0) I18n.fmt("Added to %@.", r.sheet.nameWithoutExtension) else null,
                if (r.already > 0) I18n.fmt("%d already in it, so not added again.", r.already) else null).joinToString(" ")
        }
        // PDFs: Android only shows an app the folder it's given, so the person says where theirs are saved, once.
        HTextButton(I18n.t(if (folder == null) "Also read receipts saved as PDFs" else "Change the PDF folder"), Modifier.fillMaxWidth().testTag("receipts-pdf-folder")) { pickFolder.launch(null) }
        Spacer(Modifier.height(HandyTokens.Space24))
    }
}

/** Today's best photos of people as one picture: see it, then save it or send it. */
@Composable
private fun DayCollageRun(given: AutorunMade.Made.Collage?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val k = SmartRuns.Kind.DAY_COLLAGE
    var allowed by remember { mutableStateOf(canReadPhotos(ctx) || given != null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok }
    var stage by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf(0.0) }
    var finished by remember { mutableStateOf(given != null) }
    var made by remember { mutableStateOf(given?.file) }
    var count by remember { mutableStateOf(given?.count ?: 0) }
    var saved by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(allowed) {
        if (given != null) return@LaunchedEffect
        if (!allowed) { ask.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE); return@LaunchedEffect }
        job = scope.launch {
            val now = System.currentTimeMillis()
            stage = I18n.t("Looking at your new photos…")
            val photos = PhotoDays.find(ctx, Autoruns.windowFor(ctx, k, now))
            val picks = SmartRuns.collagePicks(PhotoDays.read(ctx, photos) { p -> progress = p * 0.8 })
            count = picks.size
            if (picks.size >= 2) { stage = I18n.t("Arranging the photos…"); made = PhotoDays.collage(ctx, picks.map { Uri.parse(it.id) }) }
            progress = 1.0
            Autoruns.markRun(ctx, k, now); Autoruns.clearReady(ctx, k)
            finished = true
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = HandyTokens.Gutter),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        HTextButton(I18n.t("‹ Back")) { job?.cancel(); onClose() }
        Text(I18n.t(k.title), style = MaterialTheme.typography.headlineSmall)
        if (!allowed) { Text(I18n.t("Tenzy needs to see your photos to find new ones."), color = Handy.palette.textSecondary); return@Column }
        if (!finished) {
            Text(stage, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            RunBar(progress) { job?.cancel(); onClose() }
            return@Column
        }
        val f = made
        if (f == null) { Text(I18n.t("Not enough new sharp photos of people for a collage."), color = Handy.palette.textSecondary); return@Column }
        val pic = remember(f) { android.graphics.BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() }
        pic?.let { androidx.compose.foundation.Image(it, I18n.t(k.title), Modifier.fillMaxWidth().testTag("collage")) }
        Text(I18n.fmt("%d photos, the best of each moment.", count), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            HSecondaryButton(I18n.t(if (saved) "Saved to your photos" else "Save to my photos"), Modifier.weight(1f), enabled = !saved) {
                saved = com.handytools.app.tools.power.MediaEngine.saveToGallery(ctx, "Collage " + System.currentTimeMillis() + ".jpg", "image/jpeg",
                    com.handytools.app.tools.power.MediaEngine.Kind.IMAGE, file = f) != null
            }
            HPrimaryButton(I18n.t("Share"), Modifier.weight(1f)) { com.handytools.app.tools.Share.file(ctx, f, "image/jpeg") }
        }
        Spacer(Modifier.height(HandyTokens.Space24))
    }
}

/** The week's best moments as one short film to Tenzy's own music: watch it, then save it or share it. */
@Composable
private fun WeekFilmRun(given: AutorunMade.Made.Film?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val k = SmartRuns.Kind.WEEK_FILM
    var allowed by remember { mutableStateOf(canReadPhotos(ctx) || given != null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok }
    var stage by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf(0.0) }
    var finished by remember { mutableStateOf(given != null) }
    var made by remember { mutableStateOf(given?.file) }
    var saved by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(allowed) {
        if (given != null) return@LaunchedEffect
        if (!allowed) { ask.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE); return@LaunchedEffect }
        job = scope.launch {
            val now = System.currentTimeMillis()
            made = WeekFilm.make(ctx, Autoruns.weekWindow(now), { s -> stage = I18n.t(s) }) { p -> progress = p }
            Autoruns.markRun(ctx, k, now); Autoruns.clearReady(ctx, k)
            finished = true
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = HandyTokens.Gutter),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        HTextButton(I18n.t("‹ Back")) { job?.cancel(); onClose() }
        Text(I18n.t(k.title), style = MaterialTheme.typography.headlineSmall)
        if (!allowed) { Text(I18n.t("Tenzy needs to see your photos to find this week's."), color = Handy.palette.textSecondary); return@Column }
        if (!finished) {
            Text(stage, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            RunBar(progress) { job?.cancel(); onClose() }
            return@Column
        }
        val f = made
        if (f == null) { Text(I18n.t("Not enough photos of people this week for a film."), color = Handy.palette.textSecondary); return@Column }
        com.handytools.app.tools.studio.ResultPlayer(f, "week-film")
        Row(horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            HSecondaryButton(I18n.t(if (saved) "Saved to your videos" else "Save to my videos"), Modifier.weight(1f), enabled = !saved) {
                saved = ReadyToPost.saveVideo(ctx, f, "My week " + System.currentTimeMillis() + ".mp4", System.currentTimeMillis()) != null
            }
            HPrimaryButton(I18n.t("Share"), Modifier.weight(1f)) { com.handytools.app.tools.Share.file(ctx, f, "video/mp4") }
        }
        Spacer(Modifier.height(HandyTokens.Space24))
    }
}

/** What could be tidied, grouped with what's kept and why; pick the groups, then the phone confirms the move to the bin. */
@Composable
private fun TidyPhotosRun(given: AutorunMade.Made.Tidy?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val k = SmartRuns.Kind.TIDY_PHOTOS
    var allowed by remember { mutableStateOf(canReadPhotos(ctx) || given != null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok }
    var progress by remember { mutableStateOf(0.0) }
    var groups by remember { mutableStateOf(given?.groups) }
    val picked = remember { mutableStateListOf<String>().apply { given?.let { g -> addAll(g.groups.map { it.id }) } } }
    var done by remember { mutableStateOf<String?>(null) }
    var sure by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    val bin = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == android.app.Activity.RESULT_OK) {
            done = I18n.t("Moved to the trash — you can bring them back from there for 30 days.")
            groups = groups?.filterNot { it.id in picked }; picked.clear()
        }
    }
    LaunchedEffect(allowed) {
        if (given != null) return@LaunchedEffect
        if (!allowed) { ask.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE); return@LaunchedEffect }
        job = scope.launch {
            val now = System.currentTimeMillis()
            val found = TidyPhotos.scan(ctx, now) { p -> progress = p }
            groups = found; picked.clear(); picked.addAll(found.map { it.id })
            Autoruns.markRun(ctx, k, now); Autoruns.clearReady(ctx, k)
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = HandyTokens.Gutter),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        HTextButton(I18n.t("‹ Back")) { job?.cancel(); onClose() }
        Text(I18n.t("Tidy up"), style = MaterialTheme.typography.headlineSmall)
        if (!allowed) { Text(I18n.t("Tenzy needs to see your photos to tidy them."), color = Handy.palette.textSecondary); return@Column }
        val g = groups
        if (g == null) {
            Text(I18n.t("Looking through your photos…"), style = MaterialTheme.typography.bodyMedium)
            RunBar(progress) { job?.cancel(); onClose() }
            return@Column
        }
        done?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
        if (g.isEmpty() && done == null) Text(I18n.t("Nothing to tidy — no old screenshots, copies or look-alikes."), color = Handy.palette.textSecondary)
        // Hold one and slide over the others to pick them together.
        val drag = com.handytools.app.ui.rememberDragSelect({ it in picked }) { id, on -> if (on) { if (id !in picked) picked.add(id) } else picked.remove(id); sure = false }
        Column(Modifier.dragSelectArea(drag), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) { g.forEach { grp ->
            HCard(Modifier.fillMaxWidth().dragSelectRow(drag, grp.id).testTag("tidy-${grp.id}"), onClick = { if (grp.id in picked) picked.remove(grp.id) else picked.add(grp.id); sure = false }) {
                Row(Modifier.padding(HandyTokens.Space12), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(I18n.fmt(grp.title, grp.remove.size), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${HeavyVideos.human(grp.bytes)} · ${I18n.t(grp.why)}", style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 2)
                    }
                    androidx.compose.material3.Checkbox(grp.id in picked, { on -> if (on) picked.add(grp.id) else picked.remove(grp.id); sure = false })
                }
            }
        } }
        val chosen = g.filter { it.id in picked }
        if (chosen.isNotEmpty()) {
            val uris = chosen.flatMap { it.remove }
            val label = I18n.fmt("Move %d to the trash · frees %@", uris.size, HeavyVideos.human(chosen.sumOf { it.bytes }))
            HPrimaryButton(label, Modifier.fillMaxWidth().testTag("tidy-delete")) {
                val sender = com.handytools.app.tools.spaceclean.SpaceCleanerEngine.trashRequest(ctx, uris)
                if (sender != null) bin.launch(IntentSenderRequest.Builder(sender).build())
                else if (!sure) sure = true
                else { com.handytools.app.tools.spaceclean.SpaceCleanerEngine.deleteLegacy(ctx, uris); done = I18n.t("Deleted."); groups = g.filterNot { it.id in picked }; picked.clear(); sure = false }
            }
            if (sure) Text(I18n.t("This phone has no trash: tap again to delete them for good."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            Text(I18n.t("Your phone asks first. Originals stay in its trash for 30 days."), style = MaterialTheme.typography.labelSmall, color = Handy.palette.textSecondary)
        }
        Spacer(Modifier.height(HandyTokens.Space24))
    }
}

/** Today's receipts (into the expense sheet) or business cards (into Contacts), read and shown for a look first. */
@Composable
private fun PaperRun(k: SmartRuns.Kind, given: AutorunMade.Made.Cards?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var allowed by remember { mutableStateOf(canReadPhotos(ctx) || given != null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok }
    val contacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    var progress by remember { mutableStateOf(0.0) }
    var found by remember { mutableStateOf(given?.let { emptyList<PaperFinds.Receipt>() to it.cards }) }
    val left = remember { mutableStateListOf<String>() }      // photos the person left out
    var done by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val window = remember { Autoruns.windowFor(ctx, k, System.currentTimeMillis()) }
    LaunchedEffect(allowed) {
        if (given != null) return@LaunchedEffect
        if (!allowed) { ask.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE); return@LaunchedEffect }
        if (!ContactsBackup.canRead(ctx)) contacts.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS))
        job = scope.launch {
            val now = System.currentTimeMillis()
            found = PaperFinds.read(ctx, window) { p -> progress = p }
            Autoruns.markRun(ctx, k, now); Autoruns.clearReady(ctx, k)
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = HandyTokens.Gutter),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        HTextButton(I18n.t("‹ Back")) { job?.cancel(); onClose() }
        Text(I18n.t(k.title), style = MaterialTheme.typography.headlineSmall)
        if (!allowed) { Text(I18n.t("Tenzy needs to see your photos to find new ones."), color = Handy.palette.textSecondary); return@Column }
        val f = found
        if (f == null) {
            Text(I18n.t("Looking at your new photos…"), style = MaterialTheme.typography.bodyMedium)
            RunBar(progress) { job?.cancel(); onClose() }
            return@Column
        }
        done?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
        run {
            val list = f.second
            if (list.isEmpty() && done == null) Text(I18n.t("No business cards in your new photos."), color = Handy.palette.textSecondary)
            list.forEach { c ->
                val id = c.photo
                HCard(Modifier.fillMaxWidth().testTag("card-row")) {
                    Row(Modifier.padding(HandyTokens.Space12), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.name.ifBlank { c.email.ifBlank { c.phone } }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOf(c.title, c.company).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { c.phone.ifBlank { c.email } },
                                style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            c.already?.let { Text("${I18n.t("Already in Contacts as")} $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 1) }
                        }
                        if (c.already == null) androidx.compose.material3.Checkbox(id !in left, { on -> if (on) left.remove(id) else left.add(id) })
                    }
                }
            }
            val chosen = list.filter { it.already == null && it.photo !in left }
            if (chosen.isNotEmpty() && done == null) HPrimaryButton(I18n.fmt("Save %d to Contacts", chosen.size), Modifier.fillMaxWidth().testTag("cards-save")) {
                val n = PaperFinds.saveCards(ctx, chosen)
                done = if (n > 0) I18n.fmt("%d saved to Contacts, each with the day you met.", n) else I18n.t("Contacts wouldn't take them — check that Tenzy can use Contacts.")
            }
        }
        Spacer(Modifier.height(HandyTokens.Space24))
    }
}

/** Today's pages as searchable PDFs: each to look through, then save or send. */
@Composable
private fun PaperPdfsRun(given: AutorunMade.Made.Pdfs?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val k = SmartRuns.Kind.PAPER_PDFS
    var allowed by remember { mutableStateOf(canReadPhotos(ctx) || given != null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok }
    var progress by remember { mutableStateOf(0.0) }
    var docs by remember { mutableStateOf(given?.docs) }
    var job by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(allowed) {
        if (given != null) return@LaunchedEffect
        if (!allowed) { ask.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE); return@LaunchedEffect }
        job = scope.launch {
            val now = System.currentTimeMillis()
            docs = PaperPdfs.make(ctx, Autoruns.windowFor(ctx, k, now)) { p -> progress = p }
            Autoruns.markRun(ctx, k, now); Autoruns.clearReady(ctx, k)
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = HandyTokens.Gutter),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        HTextButton(I18n.t("‹ Back")) { job?.cancel(); onClose() }
        Text(I18n.t(k.title), style = MaterialTheme.typography.headlineSmall)
        if (!allowed) { Text(I18n.t("Tenzy needs to see your photos to find new ones."), color = Handy.palette.textSecondary); return@Column }
        val d = docs
        if (d == null) {
            Text(I18n.t("Looking at your new photos…"), style = MaterialTheme.typography.bodyMedium)
            RunBar(progress) { job?.cancel(); onClose() }
            return@Column
        }
        if (d.isEmpty()) Text(I18n.t("No pages of paper in your new photos."), color = Handy.palette.textSecondary)
        d.forEach { doc ->
            HCard(Modifier.fillMaxWidth().testTag("paper-row")) {
                Column(Modifier.padding(HandyTokens.Space12), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space4)) {
                    Text(doc.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(I18n.fmt("%d pages · words you can search", doc.pages.size), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 2)
                    Row(horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                        HSecondaryButton(I18n.t("Open"), Modifier.weight(1f)) {
                            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider",
                                java.io.File(ctx.cacheDir, doc.file.name).also { doc.file.copyTo(it, overwrite = true) })
                            runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, "application/pdf")
                                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }
                        HPrimaryButton(I18n.t("Share"), Modifier.weight(1f)) {
                            com.handytools.app.tools.Share.file(ctx, java.io.File(ctx.cacheDir, doc.file.name).also { doc.file.copyTo(it, overwrite = true) }, "application/pdf")
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(HandyTokens.Space24))
    }
}

/** Today's voice memos, each listened to on the phone and written up: what it's about, the details, the to-dos. */
@Composable
private fun VoiceNotesRun(given: AutorunMade.Made.Notes?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val k = SmartRuns.Kind.VOICE_NOTES
    var folder by remember { mutableStateOf(VoiceNotes.folder(ctx)) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree -> tree?.let { VoiceNotes.setFolder(ctx, it); folder = it } }
    var progress by remember { mutableStateOf(0.0) }
    var notes by remember { mutableStateOf(given?.notes) }
    var job by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(folder) {
        if (folder == null || given != null) return@LaunchedEffect
        job = scope.launch {
            val now = System.currentTimeMillis()
            notes = VoiceNotes.make(ctx, Autoruns.windowFor(ctx, k, now)) { p -> progress = p }
            Autoruns.markRun(ctx, k, now); Autoruns.clearReady(ctx, k)
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = HandyTokens.Gutter),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        HTextButton(I18n.t("‹ Back")) { job?.cancel(); onClose() }
        Text(I18n.t(k.title), style = MaterialTheme.typography.headlineSmall)
        Text(I18n.t("Heard on your phone — nothing was sent anywhere."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        if (folder == null && given == null) {
            Text(I18n.t("First choose the folder your voice memos are saved in."), color = Handy.palette.textSecondary)
            HPrimaryButton(I18n.t("Choose the folder your memos go in…"), Modifier.fillMaxWidth()) { pick.launch(null) }
            return@Column
        }
        val n = notes
        if (n == null) {
            Text(I18n.t("Listening to your new memos…"), style = MaterialTheme.typography.bodyMedium)
            RunBar(progress) { job?.cancel(); onClose() }
            return@Column
        }
        if (n.isEmpty()) Text(I18n.t("No new voice memos in that folder."), color = Handy.palette.textSecondary)
        n.forEach { note ->
            HCard(Modifier.fillMaxWidth().testTag("memo-note")) {
                Column(Modifier.padding(HandyTokens.Space12), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space4)) {
                    Text(note.memo.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(note.about, style = MaterialTheme.typography.bodyMedium)
                    note.details.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
                    note.todos.forEach { Text("☐ $it", style = MaterialTheme.typography.bodySmall) }
                    HSecondaryButton(I18n.t("Email the notes"), Modifier.fillMaxWidth()) {
                        val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(android.content.Intent.EXTRA_SUBJECT, note.memo.name).putExtra(android.content.Intent.EXTRA_TEXT, note.text)
                        runCatching { ctx.startActivity(android.content.Intent.createChooser(i, I18n.t("Email the notes"))) }
                    }
                }
            }
        }
        HTextButton(I18n.t("Choose another folder"), Modifier.fillMaxWidth()) { pick.launch(null) }
        Spacer(Modifier.height(HandyTokens.Space24))
    }
}
