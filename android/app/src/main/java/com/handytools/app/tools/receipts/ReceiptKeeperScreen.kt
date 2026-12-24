package com.handytools.app.tools.receipts

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.Permissions
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.Share
import com.handytools.app.tools.bin.AppBin
import com.handytools.app.tools.pdf.PdfCore
import com.handytools.app.tools.pdf.ResultCard
import com.handytools.app.ui.ChipRow
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HandyHaptics
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkProgress
import com.handytools.app.ui.rememberCamera
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private fun t(s: String) = I18n.t(s)
private val Amber = Color(0xFFF5A623)
private val Danger get() = com.handytools.app.ui.HandyColors.Danger
private fun dateText(d: LocalDate) = d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
private fun phrase(p: String, d: Int?) = if (p.contains("%d")) I18n.fmt(p, d ?: 0) else t(p)

/** A receipt being reviewed before it's filed — editable, so a bad read is a quick fix. */
private data class Draft(val image: String, val store: String, val total: String, val dateMs: Long, val text: String, val items: List<String>, val foundReturn: Int?, val foundWarranty: Int? = null, val check: Boolean = false)

/**
 * Warranty & Receipts (the iPhone's WarrantyView, ported 14 Dec): snap a receipt and it's filed with the store, date
 * and total read for you; find it later by typing roughly what you remember ("cosco tv"); track the return window
 * (read off the receipt's small print) and the warranty, with alerts before each and a Test run; and when something
 * breaks, make a claim pack PDF with the receipt and a photo of the problem. All on the phone.
 */
@Composable
fun ReceiptKeeperScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val receipts = remember { mutableStateListOf<Receipt>() }
    var busy by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf<Draft?>(null) }
    var open by remember { mutableStateOf<Receipt?>(null) }
    var query by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { receipts.clear(); receipts.addAll(ReceiptStore.load(ctx)) }
    fun persist() = ReceiptStore.save(ctx, receipts.toList())

    fun usePhoto(uri: Uri?) {
        if (uri == null) return
        busy = true; error = null
        scope.launch {
            val d = withContext(Dispatchers.IO) {
                runCatching {
                    val id = System.currentTimeMillis()
                    val dst = File(ctx.filesDir, "receipt_$id.jpg")
                    val bmp = SafeBitmap.decode(ctx, uri, 2400) ?: return@runCatching null
                    dst.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                    val text = ReceiptRows.text(ReceiptEyes.read(bmp))
                    val read = ReceiptRules.read(text)
                    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    val day = ReceiptVault.guessDate(text)
                    Draft(dst.absolutePath, read.merchant.ifBlank { lines.firstOrNull { l -> l.count { it.isLetter() } >= 3 } ?: "Receipt" },
                        read.total?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "", day?.let { ReceiptVault.ms(it) } ?: 0L,
                        text, ReceiptVault.items(text), ReceiptVault.guessReturnDays(text, day), ReceiptVault.guessWarrantyMonths(text), read.check)
                }.getOrNull()
            }
            busy = false
            if (d == null) error = t("Couldn't read that photo. Try again, or pick another.") else { draft = d; HandyHaptics.light(ctx) }
        }
    }
    val picker = com.handytools.app.tools.rememberLinePhotos(busy = { busy }) { usePhoto(it) }
    val camera = rememberCamera { usePhoto(it) }

    PowerToolPage("receipts", compactHeader = draft != null || open != null) {
        val dr = draft; val op = open
        androidx.activity.compose.BackHandler(dr == null && op != null) { open = null }
        // Read but not saved: Back asks first, for the photo may be the only one there is.
        com.handytools.app.tools.AskBeforeLeaving(dr != null) { dr?.let { File(it.image).delete() }; draft = null }
        when {
            dr != null -> DraftCard(dr, onCancel = { File(dr.image).delete(); draft = null }) { r ->
                receipts.add(0, r); persist(); draft = null; HandyHaptics.success(ctx)
            }
            op != null -> Detail(op, onClose = { open = null }, onDay = { d ->
                val n = op.copy(purchaseMs = ReceiptVault.ms(d)); val i = receipts.indexOfFirst { it.id == op.id }; if (i >= 0) { receipts[i] = n; persist(); open = n }
            }) {
                AppBin.keep(ctx, "receipt", listOf(op.merchant, op.total).filter { it.isNotBlank() }.joinToString(" · "), ReceiptStore.file(ctx), "id", op.id, listOf(File(op.imagePath)))
                receipts.removeAll { it.id == op.id }; persist(); open = null
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HPrimaryButton("Photograph", Modifier.weight(1f).testTag("tool-camera"), enabled = !busy) { camera() }
                    HSecondaryButton("From Photos", Modifier.weight(1f).testTag("warranty-from-photos"), enabled = !busy) {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                }
                if (busy) WorkProgress("Reading the receipt…")
                error?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = Danger) }
                AlertsCard()
                if (receipts.isEmpty() && !busy) {
                    HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(t("Nothing filed yet"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            Text(t("Add the receipt for anything with a warranty: a TV, a drill, an appliance. If it breaks, the proof is here."),
                                fontSize = 12.sp, color = Handy.palette.textSecondary)
                        }
                    }
                    return@Column
                }
                val today = LocalDate.now()
                val returnable = ReceiptVault.returnsClosing(receipts, 3650, today)
                val expiring = ReceiptVault.expiring(receipts, 45, today)
                if (query.isBlank() && returnable.isNotEmpty()) HCard(Modifier.fillMaxWidth().testTag("warranty-returns")) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(t("What you can still return"), fontWeight = FontWeight.SemiBold,
                            color = if (returnable.any { (it.daysLeftToReturn(today) ?: 99) <= 7 }) Amber else MaterialTheme.colorScheme.onSurface)
                        returnable.take(8).forEach { r ->
                            val d = r.daysLeftToReturn(today)
                            Row(Modifier.fillMaxWidth().clickable { open = r }.padding(vertical = 4.dp)) {
                                Text(r.merchant, Modifier.weight(1f), maxLines = 1, color = MaterialTheme.colorScheme.onSurface)
                                if (r.total.isNotBlank()) Text(r.total + "  ", fontSize = 12.sp, color = Handy.palette.textSecondary)
                                Text(phrase(ReceiptVault.returnPhrase(d), d), fontSize = 12.sp, color = if ((d ?: 99) <= 7) Amber else Handy.palette.textSecondary)
                            }
                        }
                        if (returnable.size > 8) Text("+${returnable.size - 8} " + t("more"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    }
                }
                if (query.isBlank() && expiring.isNotEmpty()) HCard(Modifier.fillMaxWidth().testTag("warranty-expiring")) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(I18n.fmt(if (expiring.size == 1) "%d warranty ending soon" else "%d warranties ending soon", expiring.size), fontWeight = FontWeight.SemiBold, color = Danger)
                        expiring.take(3).forEach { r ->
                            val d = r.daysLeftOnWarranty(today)
                            Row(Modifier.fillMaxWidth().clickable { open = r }.padding(vertical = 4.dp)) {
                                Text(r.merchant, Modifier.weight(1f), maxLines = 1, color = MaterialTheme.colorScheme.onSurface)
                                Text(phrase(ReceiptVault.warrantyPhrase(d), d), fontSize = 12.sp, color = Danger)
                            }
                        }
                    }
                }
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().testTag("warranty-search"), singleLine = true,
                    label = { Text(t("Search receipts — store, item, or a rough amount"), maxLines = 1) })
                val results = ReceiptVault.rank(receipts, query)
                if (results.isEmpty()) Text(I18n.fmt("No receipt matches “%@”. Try fewer or rougher words — spelling doesn't have to be exact.", query),
                    fontSize = 12.sp, color = Handy.palette.textSecondary)
                results.forEach { r -> ReceiptRow(r, today) { open = r } }
            }
        }
    }
}

@Composable
private fun ReceiptRow(r: Receipt, today: LocalDate, onTap: () -> Unit) {
    val thumb = remember(r.imagePath) { decodeSampled(r.imagePath, 160) }
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().clickable(onClick = onTap).padding(vertical = 4.dp).testTag("warranty-row"), verticalAlignment = Alignment.CenterVertically) {
        if (thumb != null) Image(thumb.asImageBitmap(), null, Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, Handy.palette.border, RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
        else Text("🧾", Modifier.size(46.dp), fontSize = 28.sp)
        androidx.compose.foundation.layout.Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(r.merchant, fontWeight = FontWeight.SemiBold, maxLines = 1, color = MaterialTheme.colorScheme.onSurface)
            Text((if (r.dated) dateText(ReceiptVault.day(r.purchaseMs)) else "⚠ " + t("Check the date")) + if (r.total.isNotBlank()) " · ${r.total}" else "", fontSize = 12.sp, color = Handy.palette.textSecondary)
        }
        r.daysLeftToReturn(today)?.takeIf { it >= 0 }?.let { d -> Text("↩ ${d}d  ", fontSize = 11.sp, color = if (d <= 7) Amber else Handy.palette.textSecondary) }
        r.daysLeftOnWarranty(today)?.let { d -> Text(if (d < 0) t("expired") else "${d}d", fontSize = 11.sp, color = if (d < 0) Handy.palette.textSecondary else if (d <= 45) Danger else HandyColors.Accent) }
    }
}

/** "Notify me": the two receipt alerts in plain words, each with a switch, the warranty lead time and a Test run. */
@Composable
private fun AlertsCard() {
    val ctx = LocalContext.current
    var openCard by remember { mutableStateOf(false) }
    var returns by remember { mutableStateOf(ReceiptAlerts.returnsOn(ctx)) }
    var warranty by remember { mutableStateOf(ReceiptAlerts.warrantyOn(ctx)) }
    var lead by remember { mutableIntStateOf(ReceiptAlerts.lead(ctx)) }
    var notifOff by remember { mutableStateOf(false) }
    var tested by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> notifOff = !ok }
    fun ensure() { if (!Permissions.canPostNotifications(ctx)) { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else notifOff = true } }
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().clickable { openCard = !openCard }.testTag("warranty-notify"), verticalAlignment = Alignment.CenterVertically) {
                Text("🔔 " + t("Notify me"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Text(if (openCard) "▲" else "▼", color = HandyColors.Accent)
            }
            if (openCard) {
                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Before a return window closes"), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
                    Switch(returns, { returns = it; ReceiptAlerts.set(ctx, returns = it); if (it) ensure() }, Modifier.testTag("warranty-returns-on"))
                }
                if (returns) Text(t("Two days before, and on the last morning."), fontSize = 11.sp, color = Handy.palette.textSecondary)
                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Before a warranty ends"), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
                    Switch(warranty, { warranty = it; ReceiptAlerts.set(ctx, warranty = it); if (it) ensure() })
                }
                if (warranty) ChipRow { ReceiptVault.leadChoices.forEach { d -> HChip("$d " + t("days before"), lead == d) { lead = d; ReceiptAlerts.set(ctx, lead = d) } } }
                if (notifOff) TextButton({ runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
                    Text(t("Notifications are off for Tenzy — open Settings"), color = HandyColors.Accent)
                }
                if (warranty || returns) {
                    HSecondaryButton("Test run", Modifier.fillMaxWidth().testTag("warranty-testrun")) {
                        if (!Permissions.canPostNotifications(ctx)) ensure() else { ReceiptAlerts.post(ctx, test = true); tested = true }
                    }
                    if (tested) Text(t("Test sent — it's in your notifications now."), fontSize = 12.sp, color = HandyColors.Accent)
                }
                Text(t("Alerts are set on your phone for each receipt with a date. Nothing is sent anywhere."), fontSize = 11.sp, color = Handy.palette.textSecondary)
            }
        }
    }
}

@Composable
private fun DraftCard(d: Draft, onCancel: () -> Unit, onSave: (Receipt) -> Unit) {
    var store by remember { mutableStateOf(d.store) }
    var total by remember { mutableStateOf(d.total) }
    var months by remember { mutableStateOf(d.foundWarranty) }
    var ret by remember { mutableStateOf(d.foundReturn) }
    var date by remember { androidx.compose.runtime.mutableLongStateOf(d.dateMs) }
    val img = remember(d.image) { decodeSampled(d.image, 900) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(t("Save receipt"), fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MaterialTheme.colorScheme.onBackground)
        img?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(RoundedCornerShape(12.dp)).testTag("warranty-draft-photo"), contentScale = ContentScale.Fit) }
        OutlinedTextField(store, { store = it }, Modifier.fillMaxWidth().testTag("warranty-store"), singleLine = true, label = { Text(t("Store")) })
        OutlinedTextField(total, { total = it }, Modifier.fillMaxWidth().testTag("warranty-total"), singleLine = true, label = { Text(t("Total")) })
        var right by remember { mutableStateOf(false) }; val doubt = d.check && total == d.total
        CheckTotal(doubt, right, if (total.isBlank()) null else { v -> right = v })
        val ctx = LocalContext.current
        HSecondaryButton(t("Date") + ": " + (if (date > 0) dateText(ReceiptVault.day(date)) else "—"), Modifier.fillMaxWidth().testTag("warranty-date")) {
            pickDay(ctx, if (date > 0) ReceiptVault.day(date) else null) { date = ReceiptVault.ms(it) }
        }
        CheckDate(date <= 0)
        // A warranty or a return day can only be counted from the day it was bought.
        val needsDay = date <= 0 && (months != null || ret != null)
        Text(t("Warranty"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        val lengths = listOf<Pair<String, Int?>>("No warranty" to null, "1 year" to 12, "2 years" to 24, "3 years" to 36)
        ChipRow { (lengths + listOfNotNull(d.foundWarranty?.takeIf { w -> lengths.none { it.second == w } }?.let { (if (it % 12 == 0) I18n.fmt("%d years", it / 12) else I18n.fmt("%d months", it)) to it })).forEach { (l, m) -> HChip(l, months == m) { months = m } } }
        d.foundWarranty?.let { Text("✓ " + (if (it % 12 == 0) (if (it == 12) t("Found on the receipt: 1-year warranty") else I18n.fmt("Found on the receipt: %d-year warranty", it / 12)) else I18n.fmt("Found on the receipt: %d-month warranty", it)), fontSize = 12.sp, color = Color(0xFF34B37E), modifier = Modifier.testTag("warranty-found-length")) }
        if (months != null) Text(t("We'll remind you before it ends (you choose how early under Notify me)."), fontSize = 12.sp, color = Handy.palette.textSecondary)
        Text(t("Return window"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        val options = buildList<Pair<String, Int?>> {
            add("Not tracking" to null)
            d.foundReturn?.takeIf { it !in listOf(14, 30, 60, 90) }?.let { add(I18n.fmt("%d days", it) to it) }
            listOf(14, 30, 60, 90).forEach { add(I18n.fmt("%d days", it) to it) }
        }
        ChipRow { options.forEach { (l, v) -> HChip(l, ret == v) { ret = v } } }
        d.foundReturn?.let { Text("✓ " + I18n.fmt("Found on the receipt: %d-day returns", it), fontSize = 12.sp, color = Color(0xFF34B37E), modifier = Modifier.testTag("warranty-found-return")) }
        if (needsDay) Text(t("Choose the date first: the reminder is counted from it."), Modifier.testTag("warranty-needs-day"), fontSize = 12.sp, color = Amber)
        ret?.takeIf { date > 0 }?.let { days ->
            Text(t("Return by") + " " + dateText(ReceiptVault.day(date).plusDays(days.toLong())) + " — " + t("we'll remind you 2 days before and on the last day."),
                fontSize = 12.sp, color = Handy.palette.textSecondary)
        }
        androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HSecondaryButton("Cancel", Modifier.weight(1f)) { onCancel() }
            HPrimaryButton("Save", Modifier.weight(1f).testTag("warranty-save"), enabled = (!doubt || right || total.isBlank()) && !needsDay) {
                val id = System.currentTimeMillis()
                onSave(Receipt(id, store.ifBlank { "Receipt" }, total.trim(), date, months ?: 0, d.image, d.text, d.items, ret, id))
            }
        }
    }
}

@Composable
private fun Detail(r: Receipt, onClose: () -> Unit, onDay: (LocalDate) -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val img = remember(r.imagePath) { decodeSampled(r.imagePath, 1400) }
    var note by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<Bitmap?>(null) }
    var pack by remember { mutableStateOf<File?>(null) }
    var packPreview by remember { mutableStateOf<Bitmap?>(null) }
    var making by remember { mutableStateOf(false) }
    com.handytools.app.tools.AskForWork(if (pack != null || problem == null && note.isBlank()) null else listOf(problem, note), onClose)
    fun useProblem(u: Uri?) { if (u != null) scope.launch { problem = withContext(Dispatchers.IO) { SafeBitmap.decode(ctx, u, 1600) }; pack = null } }
    // One only: the warranty letter shows one photo of the fault.
    val pickProblem = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { useProblem(it) }
    val shootProblem = rememberCamera { useProblem(it) }
    val today = LocalDate.now()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
            Text(r.merchant, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MaterialTheme.colorScheme.onBackground)
            TextButton(onClose, Modifier.testTag("warranty-close")) { Text(t("Done"), color = HandyColors.Accent) }
        }
        img?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 360.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit) }
        Fact("Store", r.merchant)
        if (r.dated) Fact("Date", dateText(ReceiptVault.day(r.purchaseMs))) else CheckDate(true) { onDay(it) }
        if (r.total.isNotBlank()) Fact("Total", r.total)
        r.warrantyEnds()?.let { end ->
            val d = r.daysLeftOnWarranty(today) ?: 0
            Fact("Warranty", if (d < 0) t("Ended") + " " + dateText(end) else t("Until") + " " + dateText(end) + " · " + I18n.fmt("%d days left", d))
        }
        r.returnBy()?.let { by -> val d = r.daysLeftToReturn(today); Fact("Return", t("By") + " " + dateText(by) + " · " + phrase(ReceiptVault.returnPhrase(d), d)) }
        if (r.items.isNotEmpty()) {
            Text(t("Items"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            r.items.forEach { Text("• $it", fontSize = 12.sp, color = Handy.palette.textSecondary) }
        }
        HSecondaryButton("Share receipt", Modifier.fillMaxWidth()) { Share.file(ctx, File(r.imagePath), "image/jpeg") }
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("🔧 " + t("Something wrong with it?"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                OutlinedTextField(note, { note = it; pack = null }, Modifier.fillMaxWidth().testTag("warranty-problem-note"), label = { Text(t("What's wrong (optional)")) })
                Text(t(if (problem == null) "A photo of the problem helps (optional)" else "Photo of the problem added"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HSecondaryButton("Take a photo", Modifier.weight(1f).testTag("warranty-problem-camera")) { shootProblem() }
                    HSecondaryButton("From Photos", Modifier.weight(1f)) { pickProblem.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                }
                if (making) WorkProgress("Making the claim pack…")
                else if (pack == null) HPrimaryButton("Make the claim pack (PDF)", Modifier.testTag("warranty-claimpack")) {
                    making = true
                    scope.launch {
                        val out = PdfCore.out(ctx, r.merchant.replace(Regex("[/\\\\:]"), "-").take(40) + " claim.pdf")
                        val ok = withContext(Dispatchers.IO) { ClaimPack.pdf(r, decodeSampled(r.imagePath, 1600), problem, note, out) }
                        packPreview = if (ok) withContext(Dispatchers.IO) { PdfCore.render(out, 0, 900) } else null
                        pack = if (ok) out else null
                        making = false
                    }
                }
                pack?.let { f -> ResultCard(f, "application/pdf", packPreview, t("Receipt, warranty details and the problem — ready to send to the shop or maker.")) { pack = null; problem = null; note = "" } }
            }
        }
        HSecondaryButton("Delete", Modifier.fillMaxWidth().testTag("warranty-delete")) { onDelete() }
    }
}

@Composable
private fun Fact(k: String, v: String) {
    androidx.compose.foundation.layout.Row {
        Text(t(k), Modifier.width(80.dp), fontSize = 12.sp, color = Handy.palette.textSecondary)
        Text(v, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
    }
}

private fun decodeSampled(path: String, target: Int): Bitmap? = try {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, opts)
    var s = 1
    while (opts.outWidth / s > target || opts.outHeight / s > target) s *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s })
} catch (e: Exception) { null }
