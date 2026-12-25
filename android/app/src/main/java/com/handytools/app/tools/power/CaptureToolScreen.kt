package com.handytools.app.tools.power

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.handytools.app.Limits
import com.handytools.app.Usage
import com.handytools.app.tools.Share
import com.handytools.app.tools.comeIntoView
import com.handytools.app.tools.receipts.Receipt
import com.handytools.app.tools.receipts.ReceiptStore
import com.handytools.app.ui.ChipRow
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HandyHaptics
import com.handytools.app.ui.HandyTokens
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.Pill
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.PreviewBox
import com.handytools.app.ui.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date
import java.util.Locale

private val TRANSLATE_LANGS = listOf(
    "es" to "Spanish", "fr" to "French", "de" to "German", "hi" to "Hindi", "zh" to "Chinese",
    "ja" to "Japanese", "ar" to "Arabic", "pt" to "Portuguese", "ru" to "Russian", "it" to "Italian",
)

private fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

/** Starts the intent; on failure shows [fallback] and runs [onFail] (e.g. copy the data instead). */
private fun open(ctx: Context, intent: Intent, fallback: String = com.handytools.app.I18n.t("No app on this phone can do that."), onFail: () -> Unit = {}) {
    try { ctx.startActivity(intent); com.handytools.app.tools.Handed.over() } catch (_: Exception) { toast(ctx, fallback); onFail() }
}

private fun copy(ctx: Context, text: String, msg: String = "Copied") {
    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(com.handytools.app.I18n.t("Tenzy"), text))
    toast(ctx, msg)
}

/**
 * Capture — point the camera at a receipt, card, flyer, sign or document. Text is read on the
 * phone (ML Kit), the capture is classified, and the next step is one tap away. Nothing is uploaded.
 */
@Composable
fun CaptureToolScreen() {
    PowerToolPage(route = "capture") { CapturePanel() }
}

/**
 * Capture's body as a reusable Column-scope panel, so it can sit as a tab beside the Documents
 * panels. Behaviour is identical to the former standalone screen — only the wrapper changed.
 */
@Composable
fun ColumnScope.CapturePanel() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<CaptureResult?>(null) }
    // Two receipts side by side in one photo are two results.
    var several by remember { mutableStateOf<List<CaptureResult>>(emptyList()) }
    var noText by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var quotaNote by remember { mutableStateOf<String?>(null) }
    var pendingCamera by remember { mutableStateOf<Uri?>(null) }
    var cameraDenied by remember { mutableStateOf(false) }

    val tts = remember { mutableStateOf<TextToSpeech?>(null) }
    var speaking by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val engine = TextToSpeech(ctx) { }
        tts.value = engine
        onDispose { engine.stop(); engine.shutdown() }
    }

    com.handytools.app.tools.AskForWork(if (result == null) null else bitmap)

    fun reset() { result = null; several = emptyList(); noText = false; status = null; quotaNote = null; speaking = false; tts.value?.stop() }

    fun analyse(bmp: Bitmap) {
        bitmap = bmp; reset(); busy = true
        if (!Usage.hasRoom(ctx, "ocr", Limits.FREE_OCR_PER_DAY)) {
            busy = false; noText = true
            quotaNote = com.handytools.app.I18n.f("You've used today's %@ free scans — Go Pro for unlimited. The photo still saves as PDF and shares below.", Limits.FREE_OCR_PER_DAY)
            return
        }
        scope.launch {
            val texts = withContext(Dispatchers.IO) {
                runCatching { com.handytools.app.tools.receipts.ReceiptRows.papers(com.handytools.app.tools.receipts.ReceiptEyes.read(com.handytools.app.tools.receipts.ReceiptRows.readable(bmp))) }.getOrNull()
            }
            busy = false
            when {
                texts == null -> { noText = true; status = "Couldn't read that photo — try more light or get closer." }
                texts.all { it.isBlank() } -> { noText = true; status = "No text found — try more light or get closer." }
                else -> {
                    Usage.use(ctx, "ocr", Limits.FREE_OCR_PER_DAY) // only after OCR succeeded
                    several = texts.filter { it.isNotBlank() }.map { CaptureClassifier.classify(it) }
                    result = several.first()
                    HandyHaptics.success(ctx)
                }
            }
        }
    }

    fun onPicked(uri: Uri?) {
        if (uri == null) return
        busy = true; status = null
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { CaptureImages.load(ctx, uri) }
            if (bmp == null) { busy = false; status = "Couldn't open that image. Try another one." }
            else analyse(bmp)
        }
    }

    val library = com.handytools.app.tools.rememberLinePhotos(busy = { busy }) { uri: Uri? -> onPicked(uri) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok: Boolean ->
        val uri = pendingCamera
        if (ok && uri != null) onPicked(uri)
    }
    fun shoot() {
        val file = File(ctx.cacheDir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
        pendingCamera = uri
        try { camera.launch(uri) } catch (_: Exception) {
            cameraDenied = true
            library.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }
    val cameraPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted: Boolean ->
        if (granted) shoot() else {
            cameraDenied = true
            library.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }

    fun speak(text: String) {
        val engine = tts.value ?: run { toast(ctx, com.handytools.app.I18n.t("Read-aloud isn't available on this phone")); return }
        if (speaking) { engine.stop(); speaking = false; return }
        engine.setLanguage(Locale.getDefault())
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "capture")
        speaking = true
        toast(ctx, com.handytools.app.I18n.t("Reading aloud"))
    }

    fun savePdf() {
        val bmp = bitmap ?: return
        scope.launch {
            val f = withContext(Dispatchers.IO) {
                runCatching { CaptureImages.toPdf(bmp, File(ctx.cacheDir, (result?.let { CaptureClassifier.fileStem(it) } ?: "capture") + ".pdf")) }.getOrNull()
            }
            if (f == null) toast(ctx, com.handytools.app.I18n.t("Couldn't make the PDF — try again.")) else com.handytools.app.tools.LookFirst.show(f, "application/pdf")
        }
    }

    fun sharePhoto() {
        val bmp = bitmap ?: return
        scope.launch {
            val f = withContext(Dispatchers.IO) { runCatching { CaptureImages.saveJpeg(bmp, File(ctx.cacheDir, "capture_share.jpg")) }.getOrNull() }
            if (f == null) toast(ctx, com.handytools.app.I18n.t("Couldn't share that photo.")) else Share.file(ctx, f, "image/jpeg")
        }
    }

    // Preview — the photo, big, at the top.
    val bmp = bitmap
        if (bmp == null) {
            PreviewBox(minHeight = 190.dp) {
                Column(Modifier.padding(HandyTokens.Space24), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(com.handytools.app.I18n.t("Point the camera at a receipt, card, flyer, sign or document."), textAlign = TextAlign.Center, color = Handy.palette.textSecondary)
                    Spacer(Modifier.height(HandyTokens.Space8))
                    Text(com.handytools.app.I18n.t("Tenzy works out what it is and offers the next step."), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = Handy.palette.textSecondary)
                }
            }
        } else {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
                Image(bmp.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(min = 120.dp, max = if (result == null) 400.dp else 220.dp), contentScale = ContentScale.Fit)
            }
        }
        Spacer(Modifier.height(HandyTokens.Space12))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            HPrimaryButton(if (busy) "Reading…" else "📷 Take photo", modifier = Modifier.weight(1f), enabled = !busy) {
                if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) shoot()
                else cameraPerm.launch(Manifest.permission.CAMERA)
            }
            HSecondaryButton("🖼 Library", modifier = Modifier.weight(1f), enabled = !busy) {
                library.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        }
        if (cameraDenied) NoteText(com.handytools.app.I18n.t("Camera isn't allowed for Tenzy — pick a photo from Library instead, or allow it in Settings › Apps › Tenzy."))

        if (bitmap == null && !busy) {
            SectionLabel("Or try a sample")
            ChipRow {
                CaptureSamples.all.forEach { s ->
                    HChip(s.chip, selected = false) {
                        bitmap = s.render(); reset()
                        result = CaptureClassifier.classify(s.text)
                    }
                }
            }
        }

        if (busy) Text(com.handytools.app.I18n.t("Reading the text…"), color = Handy.palette.textSecondary, modifier = Modifier.padding(top = HandyTokens.Space12))
        status?.let { Spacer(Modifier.height(HandyTokens.Space12)); Pill(it, HandyColors.Amber) }
        quotaNote?.let { Spacer(Modifier.height(HandyTokens.Space12)); Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = HandyColors.Accent) }

        val r = result
        if (r != null) {
            Spacer(Modifier.height(HandyTokens.Space12))
            if (several.size > 1) ChipRow { several.forEachIndexed { i, x -> HChip("${i + 1}. " + x.merchant.ifBlank { com.handytools.app.I18n.t(x.kind.label) }, x === r) { result = x } } }
            // What it turned out to be comes into view by itself; it used to land under the photo, off the screen.
            Spacer(Modifier.fillMaxWidth().then(Modifier.comeIntoView(bitmap, 420)).height(1.dp))
            Pill("✓ " + com.handytools.app.I18n.t("Detected") + ": " + com.handytools.app.I18n.t(if (r.bill) "Bill" else r.kind.label), HandyColors.Success)
            FieldGrid(r.fields)
            com.handytools.app.tools.receipts.CheckTotal(r.check)
            SectionLabel("What next?")
            CaptureActions(r, speaking, onSpeak = { speak(r.spoken()) }, onPdf = { savePdf() }, onShare = { sharePhoto() }, bitmap = bitmap)
            AllText(r.text)
        } else if (noText && bitmap != null) {
            Spacer(Modifier.height(HandyTokens.Space12))
            SectionLabel("Available for any photo")
            HPrimaryButton("📄 Save as PDF") { savePdf() }
            Spacer(Modifier.height(HandyTokens.Space8))
            HSecondaryButton("📤 Share photo") { sharePhoto() }
        }

        NoteText(com.handytools.app.I18n.t("Read on your phone. Nothing is uploaded."))
}

// ---------------------------------------------------------------------------------------------

@Composable
private fun FieldGrid(fields: List<Pair<String, String>>) {
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = HandyTokens.Space16, vertical = HandyTokens.Space8)) {
            fields.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                    Text(com.handytools.app.I18n.t(k), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary, modifier = Modifier.padding(end = HandyTokens.Space12))
                    SelectionContainer(Modifier.weight(1f)) {
                        Text(v, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionButton(label: String, primary: Boolean, onClick: () -> Unit) {
    Spacer(Modifier.height(HandyTokens.Space8))
    if (primary) HPrimaryButton(label, onClick = onClick) else HSecondaryButton(label, onClick = onClick)
}

@Composable
private fun CaptureActions(r: CaptureResult, speaking: Boolean, onSpeak: () -> Unit, onPdf: () -> Unit, onShare: () -> Unit, bitmap: Bitmap?) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var reminderOpen by remember(r) { mutableStateOf(false) }
    // What the receipt itself promises comes first; otherwise the usual lengths.
    val back = remember(r) { com.handytools.app.tools.receipts.ReceiptVault.guessReturnDays(r.text, r.purchaseMs?.let { com.handytools.app.tools.receipts.ReceiptVault.day(it) }) }
    val warranty = remember(r) { com.handytools.app.tools.receipts.ReceiptVault.guessWarrantyMonths(r.text) }
    var forWarranty by remember(r) { mutableStateOf(back == null && warranty != null) }
    var translateOpen by remember(r) { mutableStateOf(false) }
    // The day it was bought, as read or put in; never today's in its place.
    var bought by remember(r) { mutableStateOf(r.purchaseMs) }
    val readLabel = if (speaking) "⏹ Stop reading" else "🔊 Read aloud"

    when (r.kind) {
        CaptureKind.RECEIPT -> {
            com.handytools.app.tools.receipts.CheckDate(bought == null) { bought = com.handytools.app.tools.receipts.ReceiptVault.ms(it) }
            ActionButton("🧾 Save receipt + total", true) {
                scope.launch {
                    val path = withContext(Dispatchers.IO) {
                        runCatching {
                            val f = File(ctx.filesDir, "receipt_${System.currentTimeMillis()}.jpg")
                            if (bitmap != null) CaptureImages.saveJpeg(bitmap, f).absolutePath else ""
                        }.getOrDefault("")
                    }
                    val list = ReceiptStore.load(ctx).toMutableList()
                    // The warranty and the return window only when the receipt prints them; nothing is made up.
                    val id = System.currentTimeMillis(); val day = bought?.let { com.handytools.app.tools.receipts.ReceiptVault.day(it) }
                    list.add(Receipt(id, r.merchant.ifBlank { "Receipt" }, if (r.check) "" else r.total, bought ?: 0L, com.handytools.app.tools.receipts.ReceiptVault.guessWarrantyMonths(r.text) ?: 0, path, r.text,
                        com.handytools.app.tools.receipts.ReceiptVault.items(r.text), com.handytools.app.tools.receipts.ReceiptVault.guessReturnDays(r.text, day), id))
                    ReceiptStore.save(ctx, list)
                    HandyHaptics.success(ctx)
                    toast(ctx, com.handytools.app.I18n.f("Saved to Receipts · %@ · %@", (if (r.check) "" else r.total).ifBlank { "no total" }, r.merchant.ifBlank { "Receipt" }))
                }
            }
            ActionButton("📅 Set return / warranty reminder", false) { reminderOpen = !reminderOpen }
            if (reminderOpen && bought == null) Text(com.handytools.app.I18n.t("Choose the date first: the reminder is counted from it."), Modifier.testTag("capture-needs-day"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            else if (reminderOpen) {
                val base = bought!!
                val from = com.handytools.app.tools.receipts.ReceiptVault.day(base)
                val whenMs = com.handytools.app.tools.receipts.ReceiptVault.ms(if (forWarranty) from.plusMonths((warranty ?: 12).toLong()) else from.plusDays((back ?: 30).toLong()))
                SectionLabel("Remind me on")
                ChipRow {
                    HChip(if ((back ?: 30) == 30) "30 days (return)" else com.handytools.app.I18n.fmt("%d days", back!!) + " · " + com.handytools.app.I18n.t("Return window"), !forWarranty) { forWarranty = false }
                    HChip(when (val w = warranty ?: 12) { 12 -> "1 year (warranty)"; else -> (if (w % 12 == 0) com.handytools.app.I18n.fmt("%d years", w / 12) else com.handytools.app.I18n.fmt("%d months", w)) + " · " + com.handytools.app.I18n.t("Warranty") }, forWarranty) { forWarranty = true }
                }
                Spacer(Modifier.height(HandyTokens.Space8))
                HPrimaryButton(com.handytools.app.I18n.f("Set reminder · %@", CaptureClassifier.dayFmt.format(Date(whenMs)))) {
                    val title = (if (!forWarranty) "Return window ends: " else "Warranty ends: ") + r.merchant.ifBlank { "receipt" }
                    open(ctx, Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                        .putExtra(CalendarContract.Events.TITLE, title)
                        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, whenMs)
                        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, whenMs + 3_600_000L)
                        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
                        .putExtra(CalendarContract.Events.DESCRIPTION, com.handytools.app.I18n.f("Total %@. Scanned with Tenzy.", r.total.ifBlank { "—" })), com.handytools.app.I18n.f("No calendar app found — the date is %@.", CaptureClassifier.dayFmt.format(Date(whenMs))))
                    reminderOpen = false
                }
            }
            ActionButton("📊 Export items to spreadsheet (CSV)", false) {
                val f = File(ctx.cacheDir, CaptureClassifier.fileStem(r) + ".csv")
                runCatching { f.writeText(CaptureClassifier.csv(r)) }
                    .onSuccess { com.handytools.app.tools.LookFirst.show(f, "text/csv") }
                    .onFailure { toast(ctx, com.handytools.app.I18n.t("Couldn't write the CSV — try again.")) }
            }
            ActionButton(readLabel, false, onSpeak)
        }
        CaptureKind.CARD -> {
            ActionButton("👤 Save to Contacts", true) {
                open(ctx, Intent(ContactsContract.Intents.Insert.ACTION).apply {
                    type = ContactsContract.RawContacts.CONTENT_TYPE
                    if (r.name.isNotBlank()) putExtra(ContactsContract.Intents.Insert.NAME, r.name)
                    if (r.phone.isNotBlank()) putExtra(ContactsContract.Intents.Insert.PHONE, r.phone)
                    if (r.email.isNotBlank()) putExtra(ContactsContract.Intents.Insert.EMAIL, r.email)
                    if (r.company.isNotBlank()) putExtra(ContactsContract.Intents.Insert.COMPANY, r.company)
                    if (r.title.isNotBlank()) putExtra(ContactsContract.Intents.Insert.JOB_TITLE, r.title)
                    putExtra(ContactsContract.Intents.Insert.NOTES, com.handytools.app.I18n.t("Scanned with Tenzy"))
                }, com.handytools.app.I18n.t("No contacts app found — the card text is copied instead.")) { copy(ctx, r.text, com.handytools.app.I18n.t("Copied the card text")) }
            }
            if (r.phone.isNotBlank()) ActionButton("📞 Call ${r.phone}", false) {
                open(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + r.phone.filter { it.isDigit() || it == '+' })), com.handytools.app.I18n.t("This device can't make calls — number copied.")) { copy(ctx, r.phone, "Copied ${r.phone}") }
            } else ActionButton("📞 No phone number found — copy card text", false) { copy(ctx, r.text, com.handytools.app.I18n.t("Copied the card text")) }
            if (r.email.isNotBlank()) ActionButton("✉️ Email ${r.email}", false) {
                open(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + r.email)), com.handytools.app.I18n.t("No email app found — address copied.")) { copy(ctx, r.email, "Copied ${r.email}") }
            } else ActionButton("✉️ No email found — copy card text", false) { copy(ctx, r.text, com.handytools.app.I18n.t("Copied the card text")) }
            ActionButton(readLabel, false, onSpeak)
        }
        CaptureKind.FLYER -> {
            ActionButton("📅 Add to calendar", true) {
                val start = r.startMs ?: (System.currentTimeMillis() + 3_600_000L)
                val end = r.endMs ?: (start + 2 * 3_600_000L)
                open(ctx, Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                    .putExtra(CalendarContract.Events.TITLE, r.event.ifBlank { "Event" })
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
                    .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, r.startMs != null && r.endMs != null && r.endMs - r.startMs == 24 * 3_600_000L)
                    .putExtra(CalendarContract.Events.EVENT_LOCATION, r.venue)
                    .putExtra(CalendarContract.Events.DESCRIPTION, r.text), com.handytools.app.I18n.t("No calendar app found — event text copied.")) { copy(ctx, r.text, "Copied") }
            }
            if (r.venue.isNotBlank()) ActionButton(com.handytools.app.I18n.f("🗺️ Open in Maps · %@", r.venue.take(28)), false) {
                open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(r.venue))), com.handytools.app.I18n.t("No maps app found — venue copied.")) { copy(ctx, r.venue, "Copied ${r.venue}") }
            } else ActionButton("🗺️ No venue found — search the flyer text in Maps", false) {
                open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(r.event.ifBlank { r.text.take(60) }))))
            }
            ActionButton("📤 Share event", false) {
                Share.text(ctx, listOf(r.event, r.fields.firstOrNull { it.first == "When" }?.second.orEmpty(), r.venue).filter { it.isNotBlank() && it != "—" }.joinToString("\n") + "\n\n" + r.text)
            }
            ActionButton(readLabel, false, onSpeak)
        }
        CaptureKind.DOCUMENT, CaptureKind.SIGN -> {
            // A bill: the day it has to be paid by goes in the calendar.
            val due = r.dueMs
            if (r.bill && due != null) ActionButton("Add the due date to my calendar", true) {
                open(ctx, Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                    .putExtra(CalendarContract.Events.TITLE, com.handytools.app.I18n.f("Pay %@", r.merchant.ifBlank { com.handytools.app.I18n.t("Bill").lowercase() }) + (if (r.total.isBlank()) "" else " · ${r.total}"))
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, due + 9 * 3_600_000L).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, due + 10 * 3_600_000L)
                    .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true).putExtra(CalendarContract.Events.DESCRIPTION, r.fields.joinToString("\n") { "${it.first}: ${it.second}" }),
                    com.handytools.app.I18n.f("No calendar app found — the date is %@.", CaptureClassifier.dayFmt.format(Date(due))))
            }
            ActionButton("📋 Copy all text", !(r.bill && r.dueMs != null)) { copy(ctx, r.text, com.handytools.app.I18n.f("Copied %@ words", r.words)) }
            ActionButton("🌐 Translate this", false) { translateOpen = !translateOpen }
            if (translateOpen) InlineTranslate(r.text)
            ActionButton("📄 Save as PDF", false, onPdf)
            ActionButton(readLabel, false, onSpeak)
        }
    }
    Spacer(Modifier.height(HandyTokens.Space8))
    HSecondaryButton("📤 Share photo", onClick = onShare)
}

/** On-device ML Kit translation of the recognised text, right here — no screen hop. */
@Composable
private fun InlineTranslate(text: String) {
    val ctx = LocalContext.current
    var other by remember { mutableStateOf("es") }
    var enToX by remember { mutableStateOf(true) }
    var output by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val overQuota = !Usage.hasRoom(ctx, "translate", Limits.FREE_TRANSLATE_PER_DAY)
    val otherName = TRANSLATE_LANGS.firstOrNull { it.first == other }?.second ?: other

    SectionLabel("Translate")
    ChipRow { HChip(if (enToX) "English → $otherName" else "$otherName → English", true) { enToX = !enToX } }
    Spacer(Modifier.height(HandyTokens.Space8))
    com.handytools.app.ui.ChipRow {
        TRANSLATE_LANGS.forEach { (code, nm) -> HChip(nm, other == code) { other = code; output = "" } }
    }
    if (overQuota) Text(com.handytools.app.I18n.f("You've used today's %@ free translations. Go Pro for unlimited — or copy the text into any translator.", Limits.FREE_TRANSLATE_PER_DAY),
        style = MaterialTheme.typography.bodySmall, color = HandyColors.Accent, modifier = Modifier.padding(top = HandyTokens.Space8))
    Spacer(Modifier.height(HandyTokens.Space8))
    HPrimaryButton(if (working) "Translating…" else "Translate", enabled = !working && !overQuota) {
        working = true; error = null; output = ""
        val src = if (enToX) "en" else other
        val tgt = if (enToX) other else "en"
        val translator = Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.fromLanguageTag(src) ?: TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.fromLanguageTag(tgt) ?: TranslateLanguage.SPANISH)
                .build()
        )
        translator.downloadModelIfNeeded()
            .addOnSuccessListener {
                translator.translate(text)
                    .addOnSuccessListener { out -> output = out; working = false; translator.close(); Usage.use(ctx, "translate", Limits.FREE_TRANSLATE_PER_DAY) }
                    .addOnFailureListener { error = "Couldn't translate that — text is copied so you can paste it anywhere."; working = false; translator.close(); copy(ctx, text) }
            }
            .addOnFailureListener { error = com.handytools.app.I18n.f("Couldn't download the %@ pack (needs a connection once). Text copied for any translator.", otherName); working = false; translator.close(); copy(ctx, text) }
    }
    error?.let { Text(com.handytools.app.I18n.t(it), color = HandyColors.Danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = HandyTokens.Space8)) }
    if (output.isNotEmpty()) {
        Spacer(Modifier.height(HandyTokens.Space8))
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(HandyTokens.Space16)) {
                SelectionContainer { Text(output, style = MaterialTheme.typography.bodyLarge) }
                Spacer(Modifier.height(HandyTokens.Space8))
                HSecondaryButton("Copy translation") { copy(ctx, output) }
            }
        }
    }
}

@Composable
private fun AllText(text: String) {
    val ctx = LocalContext.current
    var expanded by remember(text) { mutableStateOf(false) }
    Spacer(Modifier.height(HandyTokens.Space12))
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(HandyTokens.Space16)) {
            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(com.handytools.app.I18n.t("All text"), style = MaterialTheme.typography.titleMedium)
                Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = Handy.palette.textSecondary)
            }
            if (expanded) {
                Spacer(Modifier.height(HandyTokens.Space8))
                SelectionContainer { Text(text, style = MaterialTheme.typography.bodyMedium) }
                Spacer(Modifier.height(HandyTokens.Space12))
                HSecondaryButton("Copy") { copy(ctx, text) }
            } else {
                Text(text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty() + " …", style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Samples — the prototype's canvas placeholders, drawn the same way so the full flow can be tried
// without a photo. They don't touch OCR, so they never cost a scan.

private class CaptureSample(val chip: String, val lines: List<String>, private val bg: Int, private val fg: Int, private val h: Int) {
    val text: String get() = lines.joinToString("\n")
    fun render(): Bitmap {
        val bmp = Bitmap.createBitmap(600, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(bg)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fg; textSize = 26f; isFakeBoldText = true }
        lines.forEachIndexed { i, l -> c.drawText(l, 30f, 50f + i * 32f, p) }
        return bmp
    }
}

private object CaptureSamples {
    val all = listOf(
        CaptureSample("Receipt", listOf("WHOLE FOODS MARKET", "", "Organic bananas      3.49", "Oat milk             4.99", "Sourdough            6.50", "Coffee beans        14.99", "Greens               5.21", "", "TOTAL              $42.18", "VISA ****4821", "14 JUN 2026 10:42"), 0xFFF4F1EA.toInt(), 0xFF222222.toInt(), 460),
        CaptureSample("Business card", listOf("", "  Priya Natarajan", "  Head of Partnerships", "  Northwind Labs", "", "  priya@northwind.io", "  +1 (312) 555-0148", "  northwind.io"), 0xFF1F2A44.toInt(), 0xFFFFFFFF.toInt(), 360),
        CaptureSample(com.handytools.app.I18n.t("Event flyer"), listOf("", "   SUMMER BLOCK PARTY", "", "   Sat 18 Jul 2026 · 4–9 PM", "   Riverside Park, Naperville", "", "   Live music · Food trucks", "   Free entry"), 0xFF7A2CFF.toInt(), 0xFFFFFFFF.toInt(), 460),
        CaptureSample("Document", listOf("SERVICE AGREEMENT", "", "This agreement is made between", "Northwind Labs (\"Provider\") and", "the Client, effective 1 Aug 2026.", "", "1. Scope. Provider will deliver…", "2. Term. Twelve (12) months.", "3. Fees. As set out in Schedule A."), 0xFFFFFFFF.toInt(), 0xFF222222.toInt(), 460),
    )
}
