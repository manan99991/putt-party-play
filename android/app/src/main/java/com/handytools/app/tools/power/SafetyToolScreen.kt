package com.handytools.app.tools.power

import android.Manifest
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.tools.Share
import com.handytools.app.tools.comeIntoView
import com.handytools.app.tools.shield.ScamAnalyzer
import com.handytools.app.ui.EmptyState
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
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

private val SAFETY_TABS = listOf("Message", "Link", "Phone", "QR code", "History")

private val MESSAGE_SAMPLES = listOf(
    com.handytools.app.I18n.t("Family emergency") to "Hi grandma it's me, I lost my phone this is my new number. I'm in trouble and need \$800 for bail, please don't tell mom.",
    "Package" to "USPS: your package is held. Confirm your details to reschedule delivery: usps-redelivery.info/track",
    com.handytools.app.I18n.t("Normal text") to "Hey, running 10 min late, order me a flat white? Thanks!",
)

private fun verdictColor(v: ScamAnalyzer.Verdict): Color = when (v) {
    ScamAnalyzer.Verdict.LIKELY_SCAM -> HandyColors.Danger
    ScamAnalyzer.Verdict.SUSPICIOUS -> HandyColors.Amber
    ScamAnalyzer.Verdict.LOW_RISK -> HandyColors.Success
}

private fun verdictGlyph(v: ScamAnalyzer.Verdict): String = when (v) {
    ScamAnalyzer.Verdict.LIKELY_SCAM -> "⚠️"
    ScamAnalyzer.Verdict.SUSPICIOUS -> "❓"
    ScamAnalyzer.Verdict.LOW_RISK -> "✓"
}

/**
 * Safety — paste a message, link or number, or scan a QR code, and see exactly why it is (or
 * isn't) a scam. Runs entirely on the phone; nothing is uploaded and no link is ever opened.
 */
@Composable
fun SafetyToolScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }

    // Start empty so the placeholder ("Paste a suspicious text…") shows — a pre-filled sample looked
    // like a result already sitting there. The sample chips below still let you try an example.
    var message by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }

    var current by remember { mutableStateOf<SafetyEngine.Check?>(null) }
    var label by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf(SafetyEngine.loadHistory(ctx)) }
    var blockHint by remember { mutableStateOf<String?>(null) }

    // QR state
    var scanning by remember { mutableStateOf(false) }
    var qrImage by remember { mutableStateOf<Bitmap?>(null) }
    var qrStatus by remember { mutableStateOf<String?>(null) }
    var qrBusy by remember { mutableStateOf(false) }
    var cameraDenied by remember { mutableStateOf(false) }
    var msgBusy by remember { mutableStateOf(false) }
    var msgNote by remember { mutableStateOf<String?>(null) }

    var checks by remember { mutableStateOf(0) }
    fun show(c: SafetyEngine.Check, lbl: String? = null) {
        current = c; label = lbl; blockHint = null; checks++
        history = SafetyEngine.remember(ctx, c)
        HandyHaptics.light(ctx)
    }

    fun onQrPayload(v: String) {
        scanning = false
        show(SafetyEngine.checkQr(v), "QR: " + v.take(40))
    }

    val library = com.handytools.app.tools.rememberLinePhotos(setOf(com.handytools.app.tools.builder.Kind.FILE), busy = { qrBusy }) { uri: Uri? ->
        if (uri == null) return@rememberLinePhotos
        qrBusy = true; qrStatus = null; scanning = false
        scope.launch {
            val pair = withContext(Dispatchers.IO) {
                val bmp = CaptureImages.load(ctx, uri, 1600) ?: return@withContext null
                val code = runCatching {
                    BarcodeScanning.getClient().process(InputImage.fromBitmap(bmp, 0)).await().firstOrNull()?.rawValue
                }.getOrNull()
                bmp to code
            }
            qrBusy = false
            if (pair == null) { qrStatus = "Couldn't open that image. Try another one."; return@launch }
            qrImage = pair.first
            val code = pair.second
            if (code.isNullOrBlank()) qrStatus = com.handytools.app.I18n.t("No QR code found in that image — try a clearer, closer shot.")
            else onQrPayload(code)
        }
    }
    // Read a suspicious message straight out of a screenshot (OCR on-device), so you don't have to
    // retype it — then check it automatically.
    // 24 Dec: up to 10 screenshots of one talk, read as one: the lines one shot repeats from the last are there once.
    val msgPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        msgBusy = true; msgNote = null
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                com.handytools.app.tools.shield.ScamTalk.joined(uris.mapNotNull { uri ->
                    val bmp = CaptureImages.load(ctx, uri, 1600) ?: return@mapNotNull null
                    com.handytools.app.tools.ReadingOrder.of(bmp)?.split('\n')
                })
            }
            msgBusy = false
            if (text.isBlank()) msgNote = "Couldn't read any text in that screenshot. Try a clearer image, or paste the text."
            else { message = text; show(SafetyEngine.checkMessage(text)) }
        }
    }
    val cameraPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok: Boolean ->
        if (ok) { scanning = true; qrImage = null; qrStatus = null } else { cameraDenied = true }
    }

    fun readAndCheck(uri: Uri) {
        msgBusy = true; msgNote = null
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                val bmp = CaptureImages.load(ctx, uri, 1600) ?: return@withContext null
                com.handytools.app.tools.ReadingOrder.of(bmp)
            }
            msgBusy = false
            if (text.isNullOrBlank()) msgNote = com.handytools.app.I18n.t("Couldn't read any text in that screenshot. Try a clearer image, or paste the text.")
            else { message = text; show(SafetyEngine.checkMessage(text)) }
        }
    }

    // Paste whatever was copied and check it: a copied message (text) runs the check; a copied screenshot (an image
    // on the clipboard) is read with OCR first, exactly like Scan a screenshot — pasting never does nothing.
    fun pasteAndCheck() {
        msgNote = null
        when (val p = com.handytools.app.tools.Pasted.read(ctx)) {
            is com.handytools.app.tools.Pasted.Picture -> readAndCheck(p.uri)                                                         // a copied screenshot → OCR → check
            is com.handytools.app.tools.Pasted.Words -> { message = p.text; show(SafetyEngine.checkMessage(p.text)) }                  // a copied message → check
            com.handytools.app.tools.Pasted.Nothing -> msgNote = com.handytools.app.I18n.t("Nothing to paste yet — copy a message or a screenshot first.")
        }
    }
    // The newest screenshot on the phone, read and checked in one tap (the iPhone's "Newest screenshot").
    fun checkNewest() {
        val u = newestScreenshot(ctx)
        if (u == null) msgNote = com.handytools.app.I18n.t("No screenshots yet. Take one of the message, then tap again.") else readAndCheck(u)
    }
    val askPhotos = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok: Boolean ->
        if (ok) checkNewest() else msgNote = com.handytools.app.I18n.t("Tenzy needs Photos access to find your newest screenshot — or tap Scan a screenshot.")
    }

    // Once there is an answer it stands right under what was checked; the other ways to check come after it.
    val moreWays: @Composable () -> Unit = {
        Column {
                Spacer(Modifier.height(HandyTokens.Space8))
                HSecondaryButton(if (msgBusy) "Reading…" else "🖼 Scan a screenshot", modifier = Modifier.fillMaxWidth(), enabled = !msgBusy) {
                    msgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                Spacer(Modifier.height(HandyTokens.Space8))
                HSecondaryButton("Newest screenshot", modifier = Modifier.fillMaxWidth().testTag("safety-newest"), enabled = !msgBusy) {
                    if (!hasPhotos(ctx)) askPhotos.launch(if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_IMAGES else android.Manifest.permission.READ_EXTERNAL_STORAGE)
                    else checkNewest()
                }
        }
    }
    PowerToolPage(route = "safety", tabs = SAFETY_TABS, selected = tab, compactHeader = current != null, onTab = { tab = it; if (it != 3) scanning = false }) {
        when (tab) {
            0 -> {
                OutlinedTextField(
                    value = message, onValueChange = { message = it }, modifier = Modifier.fillMaxWidth(), minLines = 5,
                    placeholder = { Text(com.handytools.app.I18n.t("Paste a suspicious text, email, link or number…")) },
                )
                if (current == null) {
                Spacer(Modifier.height(HandyTokens.Space8))
                com.handytools.app.ui.ChipRow {
                    MESSAGE_SAMPLES.forEach { (name, text) -> HChip(name, selected = false) { message = text; show(SafetyEngine.checkMessage(text)) } }
                }
                Spacer(Modifier.height(HandyTokens.Space8))
                HSecondaryButton(if (msgBusy) "Reading…" else "📋 Paste", modifier = Modifier.fillMaxWidth().testTag("safety-paste"), enabled = !msgBusy) { pasteAndCheck() }
                }
                Spacer(Modifier.height(HandyTokens.Space12))
                HPrimaryButton("Check it", enabled = message.isNotBlank()) { show(SafetyEngine.checkMessage(message)) }
                if (current == null) moreWays()
                msgNote?.let { Text(com.handytools.app.I18n.t(it), color = HandyColors.Amber, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
            }
            1 -> {
                OutlinedTextField(value = link, onValueChange = { link = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(com.handytools.app.I18n.t("Paste a link…")) })
                Spacer(Modifier.height(HandyTokens.Space12))
                HPrimaryButton("Check link", enabled = link.isNotBlank()) { show(SafetyEngine.checkLink(link), "link") }
                NoteText(com.handytools.app.I18n.t("Checks the address itself — look-alike brands, risky endings, shorteners, raw IPs. Nothing is opened."))
            }
            2 -> {
                OutlinedTextField(value = phone, onValueChange = { phone = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(com.handytools.app.I18n.t("Phone number…")) })
                Spacer(Modifier.height(HandyTokens.Space12))
                HPrimaryButton("Check number", enabled = phone.any { it.isDigit() }) { show(SafetyEngine.checkPhone(phone), "phone") }
                NoteText(com.handytools.app.I18n.t("Spots premium-rate and spoof-pattern numbers; your phone's dialer also checks its own spam list."))
            }
            3 -> {
                val img = qrImage
                when {
                    scanning -> QrScanner(onCode = { onQrPayload(it) })
                    img != null -> Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
                        Image(img.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 360.dp), contentScale = ContentScale.Fit)
                    }
                    else -> PreviewBox(minHeight = 170.dp) {
                        Text(com.handytools.app.I18n.t("Scan a QR code before you open it — the link inside is checked first."), textAlign = TextAlign.Center, color = Handy.palette.textSecondary, modifier = Modifier.padding(HandyTokens.Space24))
                    }
                }
                Spacer(Modifier.height(HandyTokens.Space12))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                    HPrimaryButton(if (scanning) "Stop scanning" else "📷 Scan QR", modifier = Modifier.weight(1f), enabled = !qrBusy) {
                        if (scanning) { scanning = false }
                        else if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) { scanning = true; qrImage = null; qrStatus = null }
                        else { cameraPerm.launch(Manifest.permission.CAMERA) }
                    }
                    HSecondaryButton(if (qrBusy) "Reading…" else "🖼 From image", modifier = Modifier.weight(1f), enabled = !qrBusy) {
                        library.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                }
                if (cameraDenied) NoteText(com.handytools.app.I18n.t("Camera isn't allowed for Tenzy — use From image instead, or allow it in Settings › Apps › Tenzy."))
                qrStatus?.let { Spacer(Modifier.height(HandyTokens.Space12)); Pill(it, HandyColors.Amber) }
            }
            else -> {
                if (history.isEmpty()) EmptyState(Icons.Outlined.Shield, com.handytools.app.I18n.t("Checks you run appear here."), com.handytools.app.I18n.t("Message, link, phone and QR checks — last 20 are kept on this phone."))
                else {
                    history.forEach { h ->
                        HistoryRow(h) { show(SafetyEngine.rerun(h), h.kind.label.lowercase()) }
                    }
                    Spacer(Modifier.height(HandyTokens.Space12))
                    HSecondaryButton("Clear history") { SafetyEngine.clearHistory(ctx); history = emptyList() }
                }
            }
        }

        current?.let { c ->
            // The answer is what was asked for: it comes up to where it can be read, not under three more buttons.
            Spacer(Modifier.fillMaxWidth().height(HandyTokens.Space16).comeIntoView(checks, 420))
            ResultCard(
                c, label,
                onReport = { Share.text(ctx, SafetyEngine.shareText(c)) },
                onBlock = {
                    val opened = SafetyEngine.block(ctx, c.phone)
                    blockHint = when {
                        opened -> "Number copied — tap “Add a number” in the blocked list and paste it."
                        c.phone != null -> "Number copied. Open Phone › ⋮ › Settings › Blocked numbers and paste it."
                        else -> "No number in this one. In your messaging app, long-press the conversation › Block. For email, use Report spam."
                    }
                    Toast.makeText(ctx, if (c.phone != null) "Copied ${c.phone}" else "See how to block below", Toast.LENGTH_SHORT).show()
                },
            )
            blockHint?.let { NoteText(it) }
            if (tab == 0) { Column {
                Spacer(Modifier.height(HandyTokens.Space8))
                HSecondaryButton(if (msgBusy) "Reading…" else "📋 Paste", modifier = Modifier.fillMaxWidth().testTag("safety-paste"), enabled = !msgBusy) { pasteAndCheck() }
            }; moreWays() }
        }

        NoteText(com.handytools.app.I18n.t("Runs entirely on the phone — nothing is uploaded, and links are never opened. A clean result isn't a guarantee: when money or codes are involved, verify through an official channel."))
    }
}

// ---------------------------------------------------------------------------------------------

@Composable
private fun ResultCard(c: SafetyEngine.Check, label: String?, onReport: () -> Unit, onBlock: () -> Unit) {
    // 10 Dec: on phones with Gemini Nano the on-device model reads every message alongside the rules, and can only make
    // the verdict stricter (the iPhone does the same with Apple Intelligence).
    var aiVerdict by remember(c.input) { mutableStateOf<ScamAnalyzer.Verdict?>(null) }
    var aiText by remember(c.input) { mutableStateOf("") }
    var aiBusy by remember(c.input) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(c.input) {
        if (c.kind == SafetyEngine.Kind.MESSAGE && c.input.isNotBlank() && com.handytools.app.tools.ai.OnDeviceAI.isAvailable()) {
            aiBusy = true
            // A long message is read to its end, a part at a time; the most worrying answer counts.
            val reply = com.handytools.app.tools.LongSpeech.parts(c.input, 4000).mapNotNull { com.handytools.app.tools.ai.OnDeviceAI.ask(com.handytools.app.tools.shield.ScamAI.INSTRUCTIONS, "Message received:\n" + it) }.let { l -> l.maxByOrNull { r -> com.handytools.app.tools.shield.ScamAI.verdict(r)?.let { v -> com.handytools.app.tools.shield.ScamAI.score(0, v) } ?: -1 } }
            aiBusy = false
            val v = reply?.let { com.handytools.app.tools.shield.ScamAI.verdict(it) }
            if (reply != null && v != null) { aiVerdict = v; aiText = com.handytools.app.tools.shield.ScamAI.readable(reply) }
        }
    }
    val verdict = com.handytools.app.tools.shield.ScamAI.stricter(c.verdict, aiVerdict)
    val raised = verdict != c.verdict
    val score = if (raised) com.handytools.app.tools.shield.ScamAI.score(c.score, verdict) else c.score
    val color = verdictColor(verdict)
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(HandyTokens.Space16)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { score / 100f }, modifier = Modifier.size(64.dp), color = color, trackColor = Handy.palette.border, strokeWidth = 6.dp)
                    Text("$score", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(verdict.label, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = color)
                    Text(
                        (if (raised) com.handytools.app.I18n.t("The AI on this phone flagged this. See the note below.") else if (c.findings.size == 1) com.handytools.app.I18n.t("1 warning sign") else com.handytools.app.I18n.f("%@ warning signs", c.findings.size)) + (label?.let { " · $it" } ?: ""),
                        color = Handy.palette.textSecondary, fontSize = 12.sp,
                    )
                }
            }
            if (c.details.isNotEmpty()) {
                Spacer(Modifier.height(HandyTokens.Space12))
                c.details.forEach { (k, v) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(k, color = Handy.palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                        SelectionContainer { Text(v, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End) }
                    }
                }
            }
            if (c.kind == SafetyEngine.Kind.QR_TEXT || c.kind == SafetyEngine.Kind.QR_WIFI) {
                Spacer(Modifier.height(HandyTokens.Space8))
                SelectionContainer { Text(c.input, style = MaterialTheme.typography.bodyMedium) }
            }
            c.findings.forEach { f ->
                Spacer(Modifier.height(HandyTokens.Space12))
                Row {
                    Text(if (f.weight >= 3) "⚠️" else "•", fontSize = 15.sp, modifier = Modifier.padding(end = 10.dp), color = if (f.weight >= 3) HandyColors.Danger else Handy.palette.textSecondary)
                    Column {
                        Text(com.handytools.app.I18n.t(f.title), fontWeight = FontWeight.SemiBold)
                        Text(com.handytools.app.I18n.t(f.why), color = Handy.palette.textSecondary, fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(HandyTokens.Space12))
            Row {
                Text(com.handytools.app.I18n.t("✅"), fontSize = 15.sp, modifier = Modifier.padding(end = 10.dp))
                Column {
                    Text(com.handytools.app.I18n.t("What to do"), fontWeight = FontWeight.SemiBold)
                    c.advice.forEach { Text(com.handytools.app.I18n.t(it), color = Handy.palette.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp)) }
                }
            }
            if (aiBusy || aiText.isNotEmpty()) {
                Spacer(Modifier.height(HandyTokens.Space12))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Handy.palette.border).padding(12.dp)) {
                    Text(com.handytools.app.I18n.t("On-device AI"), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = HandyColors.Accent)
                    Text(if (aiBusy) com.handytools.app.I18n.t("On-device AI is reading it too…") else "${aiVerdict?.label ?: ""}. $aiText", fontSize = 14.sp)
                }
            }
            Spacer(Modifier.height(HandyTokens.Space12))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                HSecondaryButton("🚩 Report", modifier = Modifier.weight(1f), onClick = onReport)
                HSecondaryButton("⛔ Block", modifier = Modifier.weight(1f), onClick = onBlock)
            }
            if (c.kind == SafetyEngine.Kind.MESSAGE) {
                val from = remember(c.input) { ScamAnalyzer.analyze(c.input).senders }
                if (from.isNotEmpty()) {
                    Spacer(Modifier.height(HandyTokens.Space12))
                    Text(com.handytools.app.I18n.t("Who it says to contact"), fontWeight = FontWeight.SemiBold)
                    from.forEach { x -> Text((if (x.bad) "⚠️ " else "• ") + x.value + " — " + x.note, fontSize = 13.sp, color = if (x.bad) HandyColors.Danger else Handy.palette.textSecondary, modifier = Modifier.padding(top = 2.dp).testTag("safety-sender")) }
                }
            }
            if (c.kind == SafetyEngine.Kind.MESSAGE && c.verdict != ScamAnalyzer.Verdict.LOW_RISK) AlreadyHappened()
            if (c.kind == SafetyEngine.Kind.MESSAGE && c.verdict != ScamAnalyzer.Verdict.LOW_RISK) {
                Spacer(Modifier.height(HandyTokens.Space8))
                val ctx2 = androidx.compose.ui.platform.LocalContext.current
                HSecondaryButton("Warn my family — they may get the same one", Modifier.fillMaxWidth().testTag("safety-warn")) {
                    Share.text(ctx2, SafetyEngine.familyWarning(c.input, c.findings.map { com.handytools.app.I18n.t(it.title) }))
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(h: SafetyEngine.HistoryItem, onClick: () -> Unit) {
    val color = verdictColor(h.verdict)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
            Text(verdictGlyph(h.verdict), color = Color.White, fontSize = 16.sp)
        }
        Spacer(Modifier.width(HandyTokens.Space12))
        Column(Modifier.weight(1f)) {
            Text(h.input.take(60).replace('\n', ' '), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Text("${h.verdict.label} · ${h.kind.label}", color = Handy.palette.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Live camera QR scanner (CameraX + ML Kit barcodes). Stops itself as soon as a code is read. */
@OptIn(ExperimentalGetImage::class)
@Composable
private fun QrScanner(onCode: (String) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current
    val holder = remember { CameraHolder() }
    DisposableEffect(Unit) {
        onDispose { holder.release() }
    }
    AndroidView(
        factory = { context ->
            val pv = PreviewView(context)
            val future = ProcessCameraProvider.getInstance(context)
            val scanner = BarcodeScanning.getClient()
            val exec = Executors.newSingleThreadExecutor()
            holder.exec = exec
            future.addListener(com.handytools.app.ui.cameraSafely(context) {
                val provider = future.get()
                holder.provider = provider
                val preview = Preview.Builder().build().also { it.surfaceProvider = pv.surfaceProvider }
                val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                analysis.setAnalyzer(exec) { proxy ->
                    val mediaImage = proxy.image
                    if (mediaImage != null && !holder.done) {
                        scanner.process(InputImage.fromMediaImage(mediaImage, proxy.imageInfo.rotationDegrees))
                            .addOnSuccessListener { codes ->
                                val v = codes.firstOrNull()?.rawValue
                                if (v != null && !holder.done) { holder.done = true; pv.post { onCode(v) } }
                            }
                            .addOnCompleteListener { proxy.close() }
                    } else proxy.close()
                }
                try {
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                } catch (_: Exception) { }
            }, ContextCompat.getMainExecutor(context))
            pv
        },
        modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(16.dp)),
    )
    SectionLabel("Point at the code")
}

private class CameraHolder {
    @Volatile var done: Boolean = false
    var provider: ProcessCameraProvider? = null
    var exec: ExecutorService? = null
    fun release() {
        runCatching { provider?.unbindAll() }
        runCatching { exec?.shutdown() }
        provider = null; exec = null
    }
}


private fun hasPhotos(ctx: android.content.Context): Boolean = androidx.core.content.ContextCompat.checkSelfPermission(ctx,
    if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_IMAGES else android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED

/** The newest screenshot on the phone (MediaStore, newest first), or null. Needs photo access. */
internal fun newestScreenshot(ctx: android.content.Context): Uri? = runCatching {
    val uri = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val col = if (android.os.Build.VERSION.SDK_INT >= 29) android.provider.MediaStore.Images.Media.RELATIVE_PATH else android.provider.MediaStore.Images.Media.DATA
    ctx.contentResolver.query(uri, arrayOf(android.provider.MediaStore.Images.Media._ID), "$col LIKE ?", arrayOf("%Screenshot%"),
        android.provider.MediaStore.Images.Media.DATE_ADDED + " DESC")?.use { c ->
        if (c.moveToFirst()) android.content.ContentUris.withAppendedId(uri, c.getLong(0)) else null
    }
}.getOrNull()


/** "Did something happen already?": tick what happened, the first steps come first. General steps, not legal advice. */
@Composable
private fun AlreadyHappened() {
    var open by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(setOf<com.handytools.app.tools.shield.ScamTalk.Already>()) }
    Spacer(Modifier.height(HandyTokens.Space12))
    HSecondaryButton("Did something happen already?", Modifier.fillMaxWidth().testTag("safety-already")) { open = !open }
    if (open) {
        com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            com.handytools.app.tools.shield.ScamTalk.Already.entries.forEach { a -> HChip(com.handytools.app.I18n.t(a.title), a in picked) { picked = if (a in picked) picked - a else picked + a } }
        }
        com.handytools.app.tools.shield.ScamTalk.after(picked).forEachIndexed { i, s ->
            Text("${i + 1}. " + com.handytools.app.I18n.t(s), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp).testTag("safety-after"))
        }
    }
}
