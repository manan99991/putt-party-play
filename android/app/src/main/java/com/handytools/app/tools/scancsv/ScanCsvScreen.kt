package com.handytools.app.tools.scancsv

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.I18n
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.Share
import com.handytools.app.tools.cards.CardReader
import com.handytools.app.tools.power.CaptureClassifier
import com.handytools.app.tools.receipts.Receipt
import com.handytools.app.tools.receipts.ReceiptRules
import com.handytools.app.tools.receipts.ReceiptStore
import com.handytools.app.tools.receipts.ReceiptVault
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
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

private fun t(s: String) = I18n.t(s)
private val Amber = Color(0xFFF5A623)
private val Ok = Color(0xFF34B37E)

/** The photo's text, row by row: words on one line stay together, columns split by a tab. */
internal fun rowsText(vt: com.google.mlkit.vision.text.Text): String {
    data class Cell(val text: String, val left: Int, val top: Int, val height: Int)
    val cells = vt.textBlocks.flatMap { b -> b.lines.mapNotNull { l -> l.boundingBox?.let { r -> Cell(l.text.trim(), r.left, r.top, r.height()) } } }.filter { it.text.isNotBlank() }
    if (cells.isEmpty()) return ""
    val medianH = cells.map { it.height }.sorted()[cells.size / 2].toDouble().coerceAtLeast(1.0)
    val sorted = cells.sortedBy { it.top + it.height / 2.0 }
    val rows = ArrayList<MutableList<Cell>>(); var cur = mutableListOf(sorted[0]); var last = sorted[0].top + sorted[0].height / 2.0
    for (c in sorted.drop(1)) { val cy = c.top + c.height / 2.0; if (cy - last > 0.6 * medianH) { rows += cur; cur = mutableListOf(c) } else cur += c; last = cy }
    rows += cur
    return rows.joinToString("\n") { r -> r.sortedBy { it.left }.joinToString("\t") { it.text } }
}

/** The table in what was read, by where the words stand; null when they don't stand in columns. */
internal fun sheetOf(seen: com.google.mlkit.vision.text.Text): TablePlaces.Sheet? = TablePlaces.sheet(seen.textBlocks.flatMap { it.lines }.mapNotNull { l -> l.boundingBox?.let { r -> TablePlaces.Cell(l.text, r.left, r.top, r.right, r.bottom, l.elements.mapNotNull { e -> e.boundingBox?.let { TablePlaces.Word(e.text, it.left, it.right) } }) } })

/** A photo's words, in the order its kind needs: a table by its columns, a receipt by its rows, anything else line by line. Waits; not on the main thread. */
internal fun photoText(photo: android.graphics.Bitmap): String {
    var bmp = com.handytools.app.tools.receipts.ReceiptRows.readable(photo)
    var seen = com.handytools.app.tools.receipts.ReceiptEyes.read(bmp); val slip = com.handytools.app.tools.receipts.ReceiptRows.text(seen); var sheet = sheetOf(seen)
    // One degree crooked split every row of a table in two, and the second look at a blank landed on its neighbor (24 Dec): turned straight, it's read again.
    val tilt = com.handytools.app.tools.ReadingOrder.tilt(seen)
    if (kotlin.math.abs(tilt) in 0.35..20.0) {
        val m = android.graphics.Matrix().apply { postRotate(-tilt.toFloat()) }; val flat = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        val again = com.handytools.app.tools.receipts.ReceiptEyes.read(flat); val straight = sheetOf(again)
        if (straight != null && DataGrab.detect(straight.text()) == DataGrab.Kind.TABLE) { bmp = flat; seen = again; sheet = straight }
        else if (DataGrab.detect(slip) != DataGrab.Kind.RECEIPT) { bmp = flat; seen = again; sheet = straight }
    }
    if (DataGrab.detect(slip) == DataGrab.Kind.RECEIPT && !(sheet != null && DataGrab.headedTable(sheet.text().lines()))) return slip
    if (sheet == null) return rowsText(seen)
    // A table: every word under its own column (TableShape), each empty cell looked at again on its own — the proven reader (26 Dec:
    // on the dark and the zebra sheets the TablePlaces re-read lost cells; TableShape got 31/32 and 32/32).
    return readTable(bmp, seen)
}

/** Each word as its own piece, in picture pixels, for the column finder. */
private fun wordsOf(vt: com.google.mlkit.vision.text.Text) = vt.textBlocks.flatMap { b -> b.lines.flatMap { l -> l.elements.mapNotNull { e -> e.boundingBox?.let { r ->
    TableShape.Word(e.text.trim(), r.left.toDouble(), r.top.toDouble(), r.width().toDouble(), r.height().toDouble()) } } } }

/** The table's rows (tab-separated cells), every word under its own column; an empty cell is cut out, enlarged, flipped if it's light-on-dark,
 *  and read once more on its own — a lone letter or digit is what the reader misses. A cell still unread stays empty in its place. Blocking. */
internal fun readTable(bmp: android.graphics.Bitmap, vt: com.google.mlkit.vision.text.Text): String {
    val g = TableShape.layout(wordsOf(vt))
    val todo = TableShape.missed(g).take(40)
    if (todo.isEmpty()) return g.rows.joinToString("\n") { it.joinToString("\t") }
    val rows = g.rows.map { it.toMutableList() }
    val r = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        for ((ri, c) in todo) {
            val (x0, x1) = g.cols[c]; val (y0, y1) = g.rowY[ri]; val h = y1 - y0
            val l = (x0 - h * 0.3).toInt().coerceIn(0, bmp.width - 1); val rr = (x1 + h * 0.3).toInt().coerceIn(l + 1, bmp.width)
            val t = (y0 - h * 0.4).toInt().coerceIn(0, bmp.height - 1); val b = (y1 + h * 0.4).toInt().coerceIn(t + 1, bmp.height)
            val crop = android.graphics.Bitmap.createBitmap(bmp, l, t, rr - l, b - t)
            val k = maxOf(1.0, 96.0 / (b - t)); val big = android.graphics.Bitmap.createScaledBitmap(crop, ((rr - l) * k).toInt().coerceAtLeast(32), ((b - t) * k).toInt().coerceAtLeast(32), true)
            val pad = android.graphics.Bitmap.createBitmap(big.width + 64, big.height + 64, android.graphics.Bitmap.Config.ARGB_8888)
            // Light writing on a dark cell (a dark-mode sheet) is turned dark-on-light, the way the reader reads best.
            val dark = run { var sum = 0L; val px = IntArray(big.width * big.height); big.getPixels(px, 0, big.width, 0, 0, big.width, big.height)
                for (v in px) sum += ((v shr 16 and 0xff) + (v shr 8 and 0xff) + (v and 0xff)) / 3; sum / maxOf(1, px.size) < 110 }
            val paint = if (dark) android.graphics.Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix(floatArrayOf(
                -1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f))) } else null
            android.graphics.Canvas(pad).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(big, 32f, 32f, paint) }
            val got = runCatching { com.google.android.gms.tasks.Tasks.await(r.process(InputImage.fromBitmap(pad, 0))).text.replace("\n", " ").trim() }.getOrDefault("")
            // A missed cell is one short piece; anything longer, or a piece of a neighbour ("ish" of "English"), is the next cell seen through the cut's edge.
            val own = rows[ri].filterIndexed { i, v -> i != c && v.isNotEmpty() }.map { it.lowercase() }
            if (got.isNotEmpty() && !got.contains(' ') && got.length <= 14 && !Regex("[|│¦_—=\\-\\[\\]]+").matches(got) && own.none { it.contains(got.lowercase()) }) rows[ri][c] = got
        }
    } finally { r.close() }
    return rows.joinToString("\n") { it.joinToString("\t") }
}
/** One blank cell looked at by itself, bigger, three times side by side: a single figure is too short for the reader. */
private fun again(bmp: android.graphics.Bitmap, x: IntRange, y: IntRange, eye: com.google.mlkit.vision.text.TextRecognizer): String? {
    val pad = (y.last - y.first) / 3; val box = android.graphics.Rect((x.first - pad).coerceAtLeast(0), (y.first - pad).coerceAtLeast(0), (x.last + pad).coerceAtMost(bmp.width), (y.last + pad).coerceAtMost(bmp.height)); if (box.width() < 4 || box.height() < 4) return null
    // Only as wide as what's in it, or the three would stand too far apart to be one line.
    val px = IntArray(box.width() * box.height()); bmp.getPixels(px, 0, box.width(), box.left, box.top, box.width(), box.height())
    fun grey(p: Int) = ((p shr 16 and 255) * 3 + (p shr 8 and 255) * 6 + (p and 255)) / 10
    val paper = px.map(::grey).sorted()[px.size / 2]; val ink = (0 until box.width()).filter { i -> (0 until box.height()).any { j -> kotlin.math.abs(grey(px[j * box.width() + i]) - paper) > 70 } }; if (ink.isEmpty()) return null
    val l = (ink.first() - 3).coerceAtLeast(0); val w = (ink.last() + 4).coerceAtMost(box.width()) - l; val k = 64f / box.height(); val cw = (w * k).toInt().coerceAtLeast(1)
    val one = android.graphics.Bitmap.createBitmap(bmp, box.left + l, box.top, w, box.height()); val out = android.graphics.Bitmap.createBitmap(cw * 3 + 80, 128, android.graphics.Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(out).apply { drawColor(px.sortedBy(::grey)[px.size / 2]); for (n in 0..2) drawBitmap(one, null, android.graphics.Rect(40 + n * cw, 32, 40 + (n + 1) * cw, 96), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
    return TablePlaces.thrice(com.google.android.gms.tasks.Tasks.await(eye.process(InputImage.fromBitmap(out, 0))).text)
}

/** Kept between visits to the page (and set by tests with made-up text). */
object DataGrabSession { var text by mutableStateOf(""); var photo: Uri? = null }

/**
 * Data Grabber (the iPhone's DataGrabView, ported 14 Dec): a photo of a receipt becomes rows (and a filed receipt or a
 * spreadsheet), a business card becomes a contact in the phone's Contacts, a flyer becomes a calendar event, and a
 * printed table becomes a real Excel file or CSV — with its columns summed and its printed total checked. It guesses
 * the kind; one tap switches it. All read on the phone.
 */
@Composable
fun ScanCsvScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val text = DataGrabSession.text
    val auto = remember(text) { DataGrab.detect(text) }
    var picked by remember(text) { mutableStateOf<DataGrab.Kind?>(null) }
    val kind = picked ?: if (auto == DataGrab.Kind.TEXT) DataGrab.Kind.TABLE else auto
    var showText by remember { mutableStateOf(false) }

    fun usePhoto(uri: Uri?) {
        if (uri == null) return
        busy = true; error = null
        scope.launch {
            val s = withContext(Dispatchers.IO) {
                runCatching {
                    val bmp = SafeBitmap.decode(ctx, uri) ?: return@runCatching null
                    photoText(bmp)
                }.getOrNull()
            }
            busy = false
            if (s.isNullOrBlank()) error = t("No text found in that image.") else { DataGrabSession.photo = uri; DataGrabSession.text = s; HandyHaptics.light(ctx) }
        }
    }
    val picker = com.handytools.app.tools.rememberLinePhotos(busy = { busy }) { usePhoto(it) }
    val camera = rememberCamera { usePhoto(it) }

    PowerToolPage("scancsv", compactHeader = text.isNotBlank()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (text.isBlank()) {
                HPrimaryButton("Take a photo", Modifier.testTag("tool-camera"), enabled = !busy) { camera() }
                HSecondaryButton("Choose a photo or screenshot", Modifier.fillMaxWidth(), enabled = !busy) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                com.handytools.app.tools.power.SuggestedPhotos(com.handytools.app.tools.power.PhotoKinds.Kind.TABLE) { usePhoto(it) }
                HSecondaryButton("Paste", Modifier.fillMaxWidth().testTag("datagrab-paste"), enabled = !busy) {
                    when (val p = com.handytools.app.tools.Pasted.read(ctx)) {
                        is com.handytools.app.tools.Pasted.Words -> { DataGrabSession.photo = null; DataGrabSession.text = p.text }
                        is com.handytools.app.tools.Pasted.Picture -> usePhoto(p.uri)
                        com.handytools.app.tools.Pasted.Nothing -> error = t(com.handytools.app.tools.Pasted.EMPTY)
                    }
                }
                if (busy) WorkProgress("Reading…")
                Text(t("Receipt → rows, business card → contact, flyer → calendar event, printed table → Excel or CSV."), fontSize = 12.sp, color = Handy.palette.textSecondary)
            } else {
                if (busy) WorkProgress("Reading…")          // the next of several, while the one before is still on the page
                ChipRow { listOf(DataGrab.Kind.RECEIPT, DataGrab.Kind.CARD, DataGrab.Kind.EVENT, DataGrab.Kind.TABLE).forEach { k -> HChip(k.title, kind == k) { picked = k } } }
                if (kind != auto && auto != DataGrab.Kind.TEXT) Text(I18n.fmt("Detected as %1\$@ — you switched to %2\$@.", t(auto.title).lowercase(), t(kind.title).lowercase()), fontSize = 12.sp, color = Handy.palette.textSecondary)
                when (kind) {
                    DataGrab.Kind.RECEIPT -> ReceiptPart(text)
                    DataGrab.Kind.CARD -> CardPart(text)
                    DataGrab.Kind.EVENT -> EventPart(text)
                    else -> TablePart(text)
                }
                // The phone's own AI, only where it has one: lines the reader jumbled put back into neat rows. Numbers are checked, never changed.
                var smart by remember { mutableStateOf(false) }
                var tidy by remember(text) { mutableStateOf<String?>(null) }
                LaunchedEffect(Unit) { smart = com.handytools.app.tools.ai.OnDeviceAI.isAvailable() }
                if (smart && kind == DataGrab.Kind.TABLE) {
                    HSecondaryButton(if (busy) "Tidying…" else "Tidy the rows", Modifier.fillMaxWidth().testTag("datagrab-tidy"), enabled = !busy) {
                        busy = true
                        scope.launch {
                            val said = com.handytools.app.tools.ai.OnDeviceAI.ask("This text was read from a photo of a table and may be jumbled. Return only the table, one row per line, cells separated by a tab. Keep every word and number exactly.", text.take(5000), 40_000)?.trim()
                            busy = false
                            if (said != null && DataGrab.faithful(text, said)) { DataGrabSession.text = said } else tidy = com.handytools.app.I18n.t("It couldn't be tidied without changing something, so it's left as it was read.")
                        }
                    }
                    tidy?.let { Text(t(it), fontSize = 12.sp, color = Handy.palette.textSecondary) }
                }
                TextButton({ showText = !showText }) { Text(t("Text that was read") + if (showText) " ▲" else " ▼", color = HandyColors.Accent) }
                if (showText) Text(text, fontSize = 12.sp, color = Handy.palette.textSecondary)
                Row {
                    TextButton({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(t("Different photo"), color = HandyColors.Accent) }
                    TextButton({ DataGrabSession.text = ""; error = null }, Modifier.testTag("datagrab-restart")) { Text(t("Start over"), color = HandyColors.Accent) }
                }
            }
            error?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun Field(label: String, value: String, tag: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth().testTag(tag), singleLine = true, label = { Text(t(label)) })
}

private fun saveAndShare(ctx: Context, name: String, bytes: ByteArray, mime: String) {
    val f = File(File(ctx.cacheDir, "out").apply { mkdirs() }, name); f.writeBytes(bytes)
    // Seen first, with Save and Share under it.
    if (mime == "text/x-vcard") Share.file(ctx, f, mime) else com.handytools.app.tools.LookFirst.show(f, mime)
}

@Composable
private fun ReceiptPart(text: String) {
    val ctx = LocalContext.current
    val r = remember(text) { ReceiptRules.read(text) }
    var filed by remember(text) { mutableStateOf(false) }
    var right by remember(text) { mutableStateOf(false) }
    var bought by remember(text) { mutableStateOf(ReceiptVault.guessDate(text)) }
    val money = { v: Double -> String.format(java.util.Locale.US, "%.2f", v) }
    HCard(Modifier.fillMaxWidth().testTag("datagrab-receipt")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(r.merchant.ifBlank { t("Receipt") }, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            r.items.forEach { (n, v) -> Row { Text(n, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface); Text(money(v), color = MaterialTheme.colorScheme.onSurface) } }
            r.subtotal?.let { Row { Text(t("Subtotal"), Modifier.weight(1f), color = Handy.palette.textSecondary); Text(money(it), color = Handy.palette.textSecondary) } }
            r.tax?.let { Row { Text(t("Tax"), Modifier.weight(1f), color = Handy.palette.textSecondary); Text(money(it), color = Handy.palette.textSecondary) } }
            if (r.taxOdd) Text("⚠ " + t("The tax is too big for this total. One of the two was read wrong: check them against the receipt."), Modifier.testTag("datagrab-tax-odd"), fontSize = 12.sp, color = Amber)
            r.tip?.let { Row { Text(t("Tip"), Modifier.weight(1f), color = Handy.palette.textSecondary); Text(money(it), color = Handy.palette.textSecondary) } }
            r.total?.let { Row { Text(t("Total"), Modifier.weight(1f), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface); Text(money(it), Modifier.testTag("datagrab-total"), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) } }
            Row { Text(t("Date"), Modifier.weight(1f), color = Handy.palette.textSecondary); Text(bought?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ReceiptVault.ms(it))) } ?: "—", Modifier.testTag("datagrab-date"), color = Handy.palette.textSecondary) }
            com.handytools.app.tools.receipts.CheckDate(bought == null) { bought = it }
            com.handytools.app.tools.receipts.CheckTotal(r.check, right, if (r.total == null) null else { v -> right = v })
        }
    }
    val rows = DataGrab.receiptRows(r.items, r.subtotal, r.tax, r.tip, r.total)
    HPrimaryButton("Open as a spreadsheet (.xlsx)", Modifier.testTag("datagrab-receipt-xlsx")) {
        DataGrab.workbook(rows, "Receipt")?.let { saveAndShare(ctx, (r.merchant.ifBlank { "Receipt" }).replace(Regex("[/\\\\:]"), "-") + ".xlsx", it, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet") }
    }
    HSecondaryButton(if (filed) "Filed in Warranty & Receipts" else "Keep it in Warranty & Receipts", Modifier.fillMaxWidth().testTag("datagrab-file"), enabled = !filed && (!r.check || right || r.total == null)) {
        val id = System.currentTimeMillis()
        val day = bought
        var path = ""
        DataGrabSession.photo?.let { u -> runCatching { val f = File(ctx.filesDir, "receipt_$id.jpg"); SafeBitmap.decode(ctx, u, 2400)?.let { b -> f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) } }; path = f.absolutePath } }
        val list = ReceiptStore.load(ctx).toMutableList()
        list += Receipt(id, r.merchant.ifBlank { "Receipt" }, r.total?.let(money) ?: "", day?.let { ReceiptVault.ms(it) } ?: 0L, ReceiptVault.guessWarrantyMonths(text) ?: 0, path, text,
            ReceiptVault.items(text), ReceiptVault.guessReturnDays(text, day), id)
        ReceiptStore.save(ctx, list); filed = true; HandyHaptics.success(ctx)
    }
}

@Composable
private fun CardPart(text: String) {
    val ctx = LocalContext.current
    val read = remember(text) { CardReader.card(text) }
    var c by remember(text) { mutableStateOf(read) }
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Field("Name", c.name, "datagrab-name") { c = c.copy(name = it) }
            Field("Title", c.title, "datagrab-title") { c = c.copy(title = it) }
            Field("Company", c.company, "datagrab-company") { c = c.copy(company = it) }
            Field("Phone", c.phones.joinToString(", "), "datagrab-phone") { v -> c = c.copy(phones = v.split(",").map { it.trim() }.filter { it.isNotEmpty() }) }
            Field("Email", c.emails.joinToString(", "), "datagrab-email") { v -> c = c.copy(emails = v.split(",").map { it.trim() }.filter { it.isNotEmpty() }) }
            Field("Website", c.website, "datagrab-web") { c = c.copy(website = it) }
            Field("Address", c.address, "datagrab-address") { c = c.copy(address = it) }
        }
    }
    // Lands in the phone's own Contacts "new contact" screen, filled in — the person checks it and taps Save there.
    HPrimaryButton("Add to Contacts", Modifier.testTag("datagrab-contact")) { com.handytools.app.ui.Outside.open(ctx, contactIntent(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    HSecondaryButton("Share as a contact card (.vcf)", Modifier.fillMaxWidth()) { saveAndShare(ctx, c.name.ifBlank { "Contact" } + ".vcf", CardReader.vcard(c).toByteArray(), "text/x-vcard") }
}

fun contactIntent(c: CardReader.Card): Intent = Intent(ContactsContract.Intents.Insert.ACTION).setType(ContactsContract.RawContacts.CONTENT_TYPE).apply {
    putExtra(ContactsContract.Intents.Insert.NAME, c.name)
    putExtra(ContactsContract.Intents.Insert.JOB_TITLE, c.title)
    putExtra(ContactsContract.Intents.Insert.COMPANY, c.company)
    c.phones.getOrNull(0)?.let { putExtra(ContactsContract.Intents.Insert.PHONE, it) }
    c.phones.getOrNull(1)?.let { putExtra(ContactsContract.Intents.Insert.SECONDARY_PHONE, it) }
    c.emails.getOrNull(0)?.let { putExtra(ContactsContract.Intents.Insert.EMAIL, it) }
    c.emails.getOrNull(1)?.let { putExtra(ContactsContract.Intents.Insert.SECONDARY_EMAIL, it) }
    if (c.address.isNotBlank()) putExtra(ContactsContract.Intents.Insert.POSTAL, c.address)
    if (c.website.isNotBlank()) putParcelableArrayListExtra(ContactsContract.Intents.Insert.DATA, arrayListOf(ContentValues().apply {
        put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE); put(ContactsContract.CommonDataKinds.Website.URL, c.website)
    }))
}

@Composable
private fun EventPart(text: String) {
    val ctx = LocalContext.current
    val e = remember(text) { CaptureClassifier.asEvent(text) }
    var title by remember(text) { mutableStateOf(e.event) }
    var place by remember(text) { mutableStateOf(e.venue) }
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Field("Event", title, "datagrab-event") { title = it }
            Text(t("When") + ": " + (e.startMs?.let { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it)) } ?: t("No date found — set it in the calendar")),
                Modifier.testTag("datagrab-when"), color = if (e.startMs == null) Amber else MaterialTheme.colorScheme.onSurface)
            Field("Where", place, "datagrab-where") { place = it }
        }
    }
    // Lands in the phone's calendar, filled in, to check and save there.
    HPrimaryButton("Add to Calendar", Modifier.testTag("datagrab-calendar")) {
        val i = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, title).putExtra(CalendarContract.Events.EVENT_LOCATION, place)
            .putExtra(CalendarContract.Events.DESCRIPTION, text.take(8_000))
        e.startMs?.let { i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, it) }
        e.endMs?.let { i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, it) }
        runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

@Composable
private fun TablePart(text: String) {
    val ctx = LocalContext.current
    var header by remember { mutableStateOf(true) }
    var copied by remember(text) { mutableStateOf(false) }
    val (rows, ragged) = remember(text) { DataGrab.tableRows(text) }
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (rows.isEmpty()) { Text(t("No table found — each line becomes a row; columns split on tabs, commas or wide gaps."), fontSize = 12.sp, color = Handy.palette.textSecondary); return@Column }
            val width = rows.first().size
            Text(I18n.fmt("%1\$d rows × %2\$d columns", rows.size, width) + if (ragged > 0) " · " + I18n.fmt("%d short rows filled with blanks", ragged) else "",
                Modifier.testTag("datagrab-size"), fontSize = 12.sp, color = if (ragged > 0) Amber else Handy.palette.textSecondary)
            val check = DataGrab.tableCheck(rows, header).let { c ->
                // From a photo, a hole in a column of figures is a cell that couldn't be read, twice: it stays empty and is marked.
                if (DataGrabSession.photo == null || !header) c else c.copy(suspect = c.suspect + c.numberColumns.flatMap { n -> rows.indices.drop(1).filter { r -> rows[r].getOrNull(n).isNullOrBlank() && rows[r].count { it.isNotBlank() } > 1 }.map { it to n } }) }
            if (check.totals.isNotEmpty()) check.totals.forEach { tot ->
                Text(if (tot.ok) "✓ " + I18n.fmt("Adds up: the rows make %.2f, as the total says", tot.added) else "⚠ " + I18n.fmt("Check this: the total says %1\$.2f, the rows add to %2\$.2f", tot.printed, tot.added),
                    Modifier.testTag("datagrab-total-check"), fontSize = 12.sp, color = if (tot.ok) Ok else Amber)
            } else if (check.sums.isNotEmpty() && rows.size > 2) Text(check.numberColumns.mapNotNull { col -> check.sums[col]?.let { (if (header) rows[0].getOrNull(col) ?: "" else I18n.fmt("Column %d", col + 1)) + ": " + String.format(java.util.Locale.US, "%.2f", it) } }.joinToString(" · "),
                fontSize = 12.sp, color = Handy.palette.textSecondary)
            if (check.suspect.isNotEmpty()) Text("⚠ " + I18n.fmt(if (check.suspect.size == 1) "%d cell may be misread — marked in orange. Compare with the photo." else "%d cells may be misread — marked in orange. Compare with the photo.", check.suspect.size),
                fontSize = 12.sp, color = Amber)
            // The whole table at once, every column across the width (no sideways scrolling); a column with long words gets more of it.
            val share = remember(rows) { (0 until width).map { c -> (rows.take(40).maxOf { r -> (r.getOrNull(c) ?: "").split(' ').maxOf { it.length } }).coerceIn(4, 12).toFloat() } }
            Column(Modifier.border(0.5.dp, Handy.palette.border)) {
                rows.take(40).forEachIndexed { ri, r ->
                    Row(Modifier.background(when { header && ri == 0 -> HandyColors.Accent.copy(alpha = 0.12f); ri % 2 == 0 -> MaterialTheme.colorScheme.surface; else -> Color.Transparent })) {
                        r.forEachIndexed { ci, v ->
                            Box(Modifier.weight(share.getOrElse(ci) { 4f }).background(if ((ri to ci) in check.suspect) Amber.copy(alpha = 0.35f) else Color.Transparent).border(0.25.dp, Handy.palette.border).padding(horizontal = 4.dp, vertical = 5.dp)) {
                                com.handytools.app.ui.WholeWords(v, Modifier.fillMaxWidth(), MaterialTheme.typography.bodySmall.copy(fontSize = if (width > 4) 11.sp else 13.sp, fontWeight = if (header && ri == 0) FontWeight.SemiBold else FontWeight.Normal),
                                    MaterialTheme.colorScheme.onSurface, maxLines = 3, textAlign = if (DataGrab.number(v) != null) TextAlign.End else TextAlign.Start)
                            }
                        }
                    }
                }
            }
            if (rows.size > 40) Text(I18n.fmt("+%d more rows in the file", rows.size - 40), fontSize = 11.sp, color = Handy.palette.textSecondary)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("First row is the header"), Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                Switch(header, { header = it }, Modifier.testTag("datagrab-header"))
            }
        }
    }
    if (rows.isNotEmpty()) {
        HPrimaryButton("Save as Excel (.xlsx)", Modifier.testTag("datagrab-xlsx")) {
            DataGrab.workbook(rows, "Table", header)?.let { saveAndShare(ctx, tableName(text) + ".xlsx", it, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HSecondaryButton("Save CSV", Modifier.weight(1f).testTag("datagrab-csv")) { saveAndShare(ctx, tableName(text) + ".csv", DataGrab.tableCSV(rows).toByteArray(), "text/csv") }
            HSecondaryButton(if (copied) "Copied" else "Copy for a spreadsheet", Modifier.weight(1f)) {
                com.handytools.app.tools.LongCopy.copy(ctx, "Tenzy", DataGrab.tabs(rows)); copied = true
            }
        }
        Text(t("Excel keeps numbers as numbers, so they add up and sort. Opens in Excel, Google Sheets and Numbers."), fontSize = 12.sp, color = Handy.palette.textSecondary)
    }
}

private fun tableName(text: String): String = DataGrab.title(text)?.replace(Regex("[/\\\\:*?\"<>|]"), "-")?.take(50) ?: "Table"
