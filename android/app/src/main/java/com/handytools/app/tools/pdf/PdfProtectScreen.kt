package com.handytools.app.tools.pdf

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.ui.ChipRow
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
import kotlinx.coroutines.withContext
import java.io.File

private fun t(s: String) = I18n.t(s)
private val Danger get() = com.handytools.app.ui.HandyColors.Danger
private val Ok = Color(0xFF34B37E)

/** Kept for older callers: the lock's strength words and the plain lock/unlock. */
object PdfProtect {
    fun strength(p: String): String = PdfSecureRules.strength(p)
    fun isLocked(ctx: Context, f: File): Boolean = PdfSecure.isLocked(ctx, f)
    fun lock(ctx: Context, src: File, password: String, out: File): Boolean =
        PdfSecure.apply(ctx, src, out, PdfSecureRules.Protection(watermark = "", openPassword = password))
    fun unlock(ctx: Context, src: File, password: String, out: File): Boolean? = PdfSecure.unlock(ctx, src, password, out)
}

@Composable
private fun PwField(value: String, onChange: (String) -> Unit, label: String, tag: String, secret: Boolean = true) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth().testTag(tag), singleLine = true, label = { Text(t(label), maxLines = 1) },
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text))
}

@Composable
private fun SwitchRow(title: String, on: Boolean, tag: String, sub: String? = null, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t(title), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            sub?.let { Text(t(it), fontSize = 12.sp, color = Handy.palette.textSecondary) }
        }
        Switch(on, onChange, Modifier.testTag(tag).semantics { contentDescription = t(title) })
    }
}

/**
 * Protect a PDF (the iPhone's PDFProtectView, ported 14 Dec) — everything at once on one screen: a watermark (diagonal,
 * repeated or along the edges, any of four colours, "For Priya · 14 Dec" on every page so a leaked copy says whose it
 * was), a password to open (or one made for you), printing and copying blocked, and the watermark burned in so it can't
 * be edited out. The preview is the real first page with the real watermark; the result is read back from the saved
 * file before Save or Share. A locked file goes straight to unlocking.
 */
@Composable
fun PdfProtectScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var src by remember { mutableStateOf<File?>(null) }
    var name by remember { mutableStateOf("Document") }
    var locked by remember { mutableStateOf(false) }
    // Off until it's wanted: someone who only came for a password sent out a contract stamped CONFIDENTIAL.
    var useMark by remember { mutableStateOf(false) }
    var useLock by remember { mutableStateOf(true) }
    var prot by remember { mutableStateOf(PdfSecureRules.Protection(watermark = t("CONFIDENTIAL"))) }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var made by remember { mutableStateOf<String?>(null) }
    var livePreview by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<File?>(null) }
    var resultPreview by remember { mutableStateOf<Bitmap?>(null) }
    var check by remember { mutableStateOf<PdfSecure.Check?>(null) }
    var applied by remember { mutableStateOf<PdfSecureRules.Protection?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0 to 0) }
    // 24 Dec: more PDFs done the same way, each read back on its own.
    var extras by remember { mutableStateOf<List<Pair<String, File>>>(emptyList()) }
    var moreDone by remember { mutableStateOf<List<File>>(emptyList()) }
    val more = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        scope.launch {
            val bad = mutableListOf<String>()
            for (u in uris) {
                val n = PdfCore.name(ctx, u); val f = withContext(Dispatchers.IO) { PdfCore.copy(ctx, u) }
                if (f != null && !withContext(Dispatchers.IO) { PdfSecure.isLocked(ctx, f) }) extras = extras + (n to f) else bad += n
            }
            note = if (bad.isEmpty()) null else I18n.f("Couldn't open %@.", bad.joinToString(", "))
        }
    }
    val current = PdfSecureRules.current(prot, useMark, useLock, pw)

    // The live preview follows every change, a moment after the last one.
    LaunchedEffect(src, current.watermark, current.recipient, current.style, current.color, current.opacity, locked) {
        val s = src ?: return@LaunchedEffect
        if (locked) return@LaunchedEffect
        delay(250)
        livePreview = withContext(Dispatchers.IO) { PdfSecure.preview(ctx, s, current.copy(burnIn = false), 700) }
    }

    fun reset() { extras = emptyList(); moreDone = emptyList(); src = null; result = null; resultPreview = null; check = null; pw = ""; pw2 = ""; made = null; note = null; livePreview = null }

    PowerToolPage("pdfprotect", compactHeader = src != null) {
        val r = result; val s = src
        when {
            r != null -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val a = applied
                check?.let { c ->
                    HCard(Modifier.fillMaxWidth().testTag("protect-checks")) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(t("Checked on the saved file"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            if (a == null) Fact(c.opensWithoutPassword, "Opens without a password")
                            else {
                                if (a.openPassword.isNotEmpty()) Fact(!c.opensWithoutPassword && c.passwordOpens, "Asks for your password, and your password opens it")
                                if (a.watermark.isNotBlank() && !a.burnIn) Fact(c.watermarkFound, I18n.fmt("“%@” is on the pages (%d)", a.watermark.trim(), c.pages))
                                if (a.burnIn && a.hasWatermark) Fact(true, I18n.fmt("Watermark burned into all %d pages", c.pages))
                                if (!a.allowPrinting) Fact(!c.printingAllowed, "Printing is blocked")
                                if (!a.allowCopying) Fact(!c.copyingAllowed, "Copying the words is blocked")
                                Fact(c.detailsClean, "Hidden details removed")
                            }
                        }
                    }
                }
                if (moreDone.isNotEmpty()) {
                    Text("✓ " + I18n.f("%d PDFs protected, each one opened again to check.", moreDone.size + 1), Modifier.testTag("protect-many-done"), fontSize = 13.sp, color = HandyColors.Accent)
                    HSecondaryButton("Share all", Modifier.fillMaxWidth().testTag("protect-share-all")) { Share.files(ctx, listOf(r) + moreDone, "application/pdf") }
                }
                note?.let { Text(t(it), fontSize = 13.sp, color = Danger) }
                ResultCard(r, "application/pdf", resultPreview,
                    if (a == null) t("The lock is off. Anyone can open this copy.") else t("Protected — checked on the saved file below.")) { reset() }
                if (a != null && a.openPassword.isNotEmpty()) {
                    HSecondaryButton("Send the password separately", Modifier.fillMaxWidth()) { Share.text(ctx, t("Password for") + " $name.pdf: ${a.openPassword}") }
                    Text(t("Send it a different way from the file — if you emailed the PDF, text the password. Then anyone who gets one without the other can't open it."),
                        fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
            }
            s == null -> PdfPicker("Choose a PDF to watermark, lock with a password, block printing and copying — all at once — or unlock.", unlocks = false) { uri ->
                scope.launch {
                    val f = withContext(Dispatchers.IO) { PdfCore.copy(ctx, uri) }
                    if (f == null) { note = t("Couldn't open that PDF."); return@launch }
                    name = PdfCore.name(ctx, uri); locked = withContext(Dispatchers.IO) { PdfSecure.isLocked(ctx, f) }; src = f; note = null
                }
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("$name.pdf", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                livePreview?.let { b ->
                    val img = remember(b) { b.asImageBitmap() }
                    Image(img, t("Page 1 as it will look"), Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(RoundedCornerShape(12.dp))
                        .border(1.dp, Handy.palette.border, RoundedCornerShape(12.dp)).testTag("protect-preview"), contentScale = ContentScale.Fit)
                }
                if (locked) {
                    HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(t("This PDF is locked."), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            PwField(pw, { pw = it }, "Its current password", "protect-current")
                            Text(t("Tenzy saves a copy that opens without a password. You need the current password — this doesn't crack files."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                        }
                    }
                } else {
                    HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SwitchRow("Watermark every page", useMark, "protect-mark") { useMark = it }
                            if (useMark) {
                                OutlinedTextField(prot.watermark, { prot = prot.copy(watermark = it) }, Modifier.fillMaxWidth().testTag("protect-mark-text"), singleLine = true,
                                    label = { Text(t("Watermark words")) })
                                ChipRow { PdfSecureRules.quickWords.forEach { w -> HChip(w, prot.watermark == t(w)) { prot = prot.copy(watermark = t(w)) } } }
                                ChipRow { PdfSecureRules.Style.entries.forEach { st -> HChip(st.title, prot.style == st) { prot = prot.copy(style = st) } } }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    PdfSecureRules.markColors.forEach { c ->
                                        Box(Modifier.size(30.dp).clip(CircleShape).background(Color(0xFF000000 or c.toLong()))
                                            .border(if (prot.color == c) 3.dp else 1.dp, if (prot.color == c) HandyColors.Accent else Handy.palette.border, CircleShape)
                                            .clickable { prot = prot.copy(color = c) }.semantics { contentDescription = t("Color") })
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(t("Strength"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                                    com.handytools.app.ui.HSlider(prot.opacity, { prot = prot.copy(opacity = it) }, Modifier.weight(1f), valueRange = 0.08f..0.45f)
                                }
                                OutlinedTextField(prot.recipient, { prot = prot.copy(recipient = it) }, Modifier.fillMaxWidth().testTag("protect-recipient"), singleLine = true,
                                    label = { Text(t("Who is this copy for? (optional)")) })
                                if (prot.recipient.isNotBlank()) Text("“" + PdfSecureRules.traceLine(prot.recipient, forWord = t("For")) + "” " +
                                    t("goes on every page — if it's passed on, it says whose copy it was."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                                SwitchRow("Burn it in", prot.burnIn, "protect-burn", "Nobody can delete the watermark in a PDF editor. The words on the pages stop being selectable.") { prot = prot.copy(burnIn = it) }
                            }
                        }
                    }
                    HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SwitchRow("Password to open", useLock, "protect-lock") { useLock = it }
                            if (useLock) {
                                PwField(pw, { pw = it }, "Password", "protect-password", secret = made == null || made != pw)
                                PwField(pw2, { pw2 = it }, "Type it again", "protect-confirm")
                                if (pw2.isNotEmpty() && pw2 != pw) Text(t("The two don't match yet."), fontSize = 12.sp, color = Color(0xFFF5A623))
                                else if (pw.isNotEmpty() && made != pw) Text(t(PdfSecureRules.strength(pw)), fontSize = 12.sp, color = Handy.palette.textSecondary)
                                else if (pw.isEmpty()) Text(t("Type a password, or switch it off."), Modifier.testTag("protect-need"), fontSize = 12.sp, color = Color(0xFFF5A623))
                                HSecondaryButton("Make a strong one for me", Modifier.fillMaxWidth().testTag("protect-make")) {
                                    val p = PdfSecureRules.strongPassword(); pw = p; pw2 = p; made = p
                                }
                                if (made != null && made == pw) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(made!!, Modifier.weight(1f).testTag("protect-made"), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
                                            color = MaterialTheme.colorScheme.onSurface)
                                        TextButton({ com.handytools.app.tools.LongCopy.copy(ctx, "Tenzy", made) }) {
                                            Text(t("Copy"), color = HandyColors.Accent)
                                        }
                                    }
                                    Text(t("Easy to read out or type, hard to guess."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                                }
                                Text(t("Anyone opening the file will need this password. Tenzy doesn't keep it — note it somewhere safe."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                            }
                        }
                    }
                    HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(t("What they can do with it"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            SwitchRow("Block printing", !prot.allowPrinting, "protect-noprint") { prot = prot.copy(allowPrinting = !it) }
                            SwitchRow("Block copying the words", !prot.allowCopying, "protect-nocopy") { prot = prot.copy(allowCopying = !it) }
                            Text(t("Honoured by Adobe, Chrome and other standard PDF apps. Nobody can switch these back on — keep your original."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                        }
                    }
                    HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            extras.forEach { x ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("📄 " + x.first, Modifier.weight(1f), maxLines = 1, color = MaterialTheme.colorScheme.onSurface)
                                    TextButton({ extras = extras.filter { it !== x } }) { Text("✕", color = Handy.palette.textSecondary) }
                                }
                            }
                            HSecondaryButton("Do more PDFs the same way", Modifier.fillMaxWidth().testTag("protect-more")) { more.launch(arrayOf("application/pdf")) }
                            if (extras.isNotEmpty()) Text(I18n.f("%d PDFs get the same password and watermark.", extras.size + 1), fontSize = 12.sp, color = Handy.palette.textSecondary)
                        }
                    }
                    val plan = PdfSecureRules.plan(current)
                    Text(if (plan.isEmpty()) t("Turn something on above.") else plan.joinToString(" · ") { t(it) }, Modifier.testTag("protect-summary"),
                        fontSize = 12.sp, color = if (plan.isEmpty()) Color(0xFFF5A623) else MaterialTheme.colorScheme.onSurface)
                }
                note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = Danger) }
                val ready = if (locked) pw.isNotEmpty() else PdfSecureRules.ready(current, useLock, pw, pw2)
                if (working) WorkProgress("Protecting every page…", progress.first, progress.second)
                else HPrimaryButton(if (locked) "Remove password" else "Protect PDF", Modifier.testTag("protect-run"), enabled = ready) {
                    working = true; note = null; progress = 0 to 0
                    val p = current
                    scope.launch {
                        val base = name.replace(Regex("[/\\\\:]"), "-").take(50).ifBlank { "Document" }
                        val out = PdfCore.out(ctx, if (locked) "$base (unlocked).pdf" else "$base (protected).pdf")
                        if (locked) {
                            when (withContext(Dispatchers.IO) { PdfSecure.unlock(ctx, s, pw, out) }) {
                                true -> { applied = null; check = withContext(Dispatchers.IO) { PdfSecure.check(ctx, out, "", "") }
                                    resultPreview = withContext(Dispatchers.IO) { PdfCore.render(out, 0, 900) }; result = out }
                                null -> note = t("That password didn't open it — check it and try again.")
                                false -> note = t("Couldn't open it with that password. The file may be damaged.")
                            }
                        } else {
                            val ok = withContext(Dispatchers.IO) { PdfSecure.apply(ctx, s, out, p) { i, n -> progress = i to n } }
                            val c = if (ok) withContext(Dispatchers.IO) { PdfSecure.check(ctx, out, p.openPassword, p.watermark) } else null
                            when {
                                !ok || c == null -> note = t("Couldn't save the PDF — try again.")
                                p.openPassword.isNotEmpty() && c.opensWithoutPassword -> note = t("The lock didn't take — try again.")
                                else -> {
                                    // The others the same way; one that didn't take is said, never handed over as protected.
                                    val others = if (extras.isEmpty()) emptyList() else withContext(Dispatchers.IO) { PdfSecure.same(ctx, extras, p) }
                                    moreDone = others.mapNotNull { it.second }
                                    others.filter { it.second == null }.map { it.first }.takeIf { it.isNotEmpty() }?.let { note = I18n.f("Couldn't protect %@.", it.joinToString(", ")) }
                                    applied = p; check = c; resultPreview = livePreview ?: withContext(Dispatchers.IO) { PdfSecure.preview(ctx, s, p, 900) }; result = out
                                }
                            }
                        }
                        working = false
                    }
                }
                TextButton({ reset() }, Modifier.fillMaxWidth()) { Text(t("Choose a different PDF"), color = HandyColors.Accent) }
            }
        }
    }
}

@Composable
private fun Fact(ok: Boolean, text: String) {
    Text((if (ok) "✓ " else "⚠ ") + t(text), fontSize = 13.sp, color = if (ok) Ok else Danger)
}
