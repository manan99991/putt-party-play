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

/** The photo's text, row by row: words on one line stay together, columns split by a tab. A photo taken at an angle is read along
 *  its own lean (TableShape.lean, 25 Dec): otherwise a tilted table's rows run into each other and cells land in the wrong row. */
internal fun rowsText(vt: com.google.mlkit.vision.text.Text): String {
    // Word by word (ML Kit's lines join neighbouring cells: "Customer Qty Amount" came back as one, 25 Dec on the emulator).
    val words = vt.textBlocks.flatMap { b -> b.lines.flatMap { l -> l.elements.mapNotNull { e -> e.boundingBox?.let { r ->
        TableShape.Word(e.text.trim(), r.left.toDouble(), r.top.toDouble(), r.width().toDouble(), r.height().toDouble()) } } } }
    return TableShape.grid(words).joinToString("\n") { it.joinToString("\t") }
}

private fun wordsOf(vt: com.google.mlkit.vision.text.Text) = vt.textBlocks.flatMap { b -> b.lines.flatMap { l -> l.elements.mapNotNull { e -> e.boundingBox?.let { r ->
    TableShape.Word(e.text.trim(), r.left.toDouble(), r.top.toDouble(), r.width().toDouble(), r.height().toDouble()) } } } }

/** The same rows, and every empty cell of a table looked at once more on its own, cut out and made large: a lone letter or digit is
 *  what the reader misses most (25 Dec: the "L" of a league table and a stock count). A cell still unread stays empty in its place. */
internal suspend fun readTable(bmp: android.graphics.Bitmap, vt: com.google.mlkit.vision.text.Text): String {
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
            // A white margin round it: the reader skips writing that touches the edge.
            val pad = android.graphics.Bitmap.createBitmap(big.width + 64, big.height + 64, android.graphics.Bitmap.Config.ARGB_8888)
            // Light writing on a dark cell (a dark-mode sheet) is turned dark on light, the way the reader reads best.
            val dark = run { var sum = 0L; val px = IntArray(big.width * big.height); big.getPixels(px, 0, big.width, 0, 0, big.width, big.height)
                for (v in px) sum += ((v shr 16 and 0xff) + (v shr 8 and 0xff) + (v and 0xff)) / 3; sum / maxOf(1, px.size) < 110 }
            val paint = if (dark) android.graphics.Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix(floatArrayOf(
                -1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f))) } else null
            android.graphics.Canvas(pad).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(big, 32f, 32f, paint) }
            val got = runCatching { r.process(InputImage.fromBitmap(pad, 0)).await().text.replace("\n", " ").trim() }.getOrDefault("")
            // A missed cell is one short piece; anything longer, or a piece of a neighbour ("ish" of "English"), is the next cell seen
            // through the edge of the cut, and the cell stays empty.
            val own = rows[ri].filterIndexed { i, v -> i != c && v.isNotEmpty() }.map { it.lowercase() }
            if (got.isNotEmpty() && !got.contains(' ') && got.length <= 14 && !Regex("[|│¦_—=\\-\\[\\]]+").matches(got) && own.none { it.contains(got.lowercase()) }) rows[ri][c] = got
        }
    } finally { r.close() }
    return rows.joinToString("\n") { it.joinToString("\t") }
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
                    val r = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                    try { readTable(bmp, r.process(InputImage.fromBitmap(bmp, 0)).await()) } finally { r.close() }
                }.getOrNull()
            }
            busy = false
            if (s.isNullOrBlank()) error = t("No text found in that image.") else { DataGrabSession.photo = uri; DataGrabSession.text = s; HandyHaptics.light(ctx) }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { usePhoto(it) }
    val camera = rememberCamera { usePhoto(it) }

    PowerToolPage("scancsv", compactHeader = text.isNotBlank()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (text.isBlank()) {
                HPrimaryButton("Take a photo", Modifier.testTag("tool-camera"), enabled = !busy) { camera() }
                HSecondaryButton("Choose a photo or screenshot", Modifier.fillMaxWidth(), enabled = !busy) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                com.handytools.app.tools.power.SuggestedPhotos(com.handytools.app.tools.power.PhotoKinds.Kind.TABLE) { usePhoto(it) }
                HSecondaryButton("Paste text", Modifier.fillMaxWidth().testTag("datagrab-paste")) {
                    val clip = (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                    if (clip.isBlank()) error = t("There's no text to paste yet — copy some first.") else { DataGrabSession.photo = null; DataGrabSession.text = clip }
                }
                if (busy) WorkProgress("Reading…")
                Text(t("Receipt → rows, business card → contact, flyer → calendar event, printed table → Excel or CSV."), fontSize = 12.sp, color = Handy.palette.textSecondary)
            } else {
                ChipRow { listOf(DataGrab.Kind.RECEIPT, DataGrab.Kind.CARD, DataGrab.Kind.EVENT, DataGrab.Kind.TABLE).forEach { k -> HChip(k.title, kind == k) { picked = k } } }
                if (kind != auto && auto != DataGrab.Kind.TEXT) Text(I18n.fmt("Detected as %1\$@ — you switched to %2\$@.", t(auto.title).lowercase(), t(kind.title).lowercase()), fontSize = 12.sp, color = Handy.palette.textSecondary)
                when (kind) {
                    DataGrab.Kind.RECEIPT -> ReceiptPart(text)
                    DataGrab.Kind.CARD -> CardPart(text)
                    DataGrab.Kind.EVENT -> EventPart(text)
                    else -> TablePart(text)
                }
                TextButton({ showText = !showText }) { Text(t("Text that was read") + if (showText) " ▲" else " ▼", color = HandyColors.Accent) }
                if (showText) Text(text, fontSize = 12.sp, color = Handy.palette.textSecondary)
                Row {
                    TextButton({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(t("Different photo"), color = HandyColors.Accent) }
                    TextButton({ DataGrabSession.text = ""; error = null }, Modifier.testTag("datagrab-restart")) { Text(t("Start over"), color = HandyColors.Accent) }
                }
            }
            error?.let { Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun Field(label: String, value: String, tag: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth().testTag(tag), singleLine = true, label = { Text(t(label)) })
}

private fun saveAndShare(ctx: Context, name: String, bytes: ByteArray, mime: String) {
    val f = File(File(ctx.cacheDir, "out").apply { mkdirs() }, name); f.writeBytes(bytes); Share.file(ctx, f, mime)
}

@Composable
private fun ReceiptPart(text: String) {
    val ctx = LocalContext.current
    val r = remember(text) { ReceiptRules.read(text) }
    var filed by remember(text) { mutableStateOf(false) }
    val money = { v: Double -> String.format(java.util.Locale.US, "%.2f", v) }
    HCard(Modifier.fillMaxWidth().testTag("datagrab-receipt")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(r.merchant.ifBlank { t("Receipt") }, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            r.items.forEach { (n, v) -> Row { Text(n, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface); Text(money(v), color = MaterialTheme.colorScheme.onSurface) } }
            r.subtotal?.let { Row { Text(t("Subtotal"), Modifier.weight(1f), color = Handy.palette.textSecondary); Text(money(it), color = Handy.palette.textSecondary) } }
            r.tax?.let { Row { Text(t("Tax"), Modifier.weight(1f), color = Handy.palette.textSecondary); Text(money(it), color = Handy.palette.textSecondary) } }
            r.tip?.let { Row { Text(t("Tip"), Modifier.weight(1f), color = Handy.palette.textSecondary); Text(money(it), color = Handy.palette.textSecondary) } }
            r.total?.let { Row { Text(t("Total"), Modifier.weight(1f), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface); Text(money(it), Modifier.testTag("datagrab-total"), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) } }
        }
    }
    val rows = DataGrab.receiptRows(r.items, r.subtotal, r.tax, r.tip, r.total)
    HPrimaryButton("Open as a spreadsheet (.xlsx)", Modifier.testTag("datagrab-receipt-xlsx")) {
        DataGrab.workbook(rows, "Receipt")?.let { saveAndShare(ctx, (r.merchant.ifBlank { "Receipt" }).replace(Regex("[/\\\\:]"), "-") + ".xlsx", it, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet") }
    }
    HSecondaryButton(if (filed) "Filed in Warranty & Receipts" else "Keep it in Warranty & Receipts", Modifier.fillMaxWidth().testTag("datagrab-file"), enabled = !filed) {
        val id = System.currentTimeMillis()
        val day = ReceiptVault.guessDate(text)
        var path = ""
        DataGrabSession.photo?.let { u -> runCatching { val f = File(ctx.filesDir, "receipt_$id.jpg"); SafeBitmap.decode(ctx, u, 2400)?.let { b -> f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) } }; path = f.absolutePath } }
        val list = ReceiptStore.load(ctx).toMutableList()
        list += Receipt(id, r.merchant.ifBlank { "Receipt" }, r.total?.let(money) ?: "", day?.let { ReceiptVault.ms(it) } ?: id, 0, path, text,
            ReceiptVault.guessItems(text.lines()), ReceiptVault.guessReturnDays(text, day), id)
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
    HPrimaryButton("Add to Contacts", Modifier.testTag("datagrab-contact")) { ctx.startActivity(contactIntent(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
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
            .putExtra(CalendarContract.Events.DESCRIPTION, text.take(800))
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
            val check = DataGrab.tableCheck(rows, header)
            if (check.totals.isNotEmpty()) check.totals.forEach { tot ->
                Text(if (tot.ok) "✓ " + I18n.fmt("Adds up: the rows make %.2f, as the total says", tot.added) else "⚠ " + I18n.fmt("Check this: the total says %1\$.2f, the rows add to %2\$.2f", tot.printed, tot.added),
                    Modifier.testTag("datagrab-total-check"), fontSize = 12.sp, color = if (tot.ok) Ok else Amber)
            } else if (check.sums.isNotEmpty() && rows.size > 2) Text(check.numberColumns.mapNotNull { col -> check.sums[col]?.let { (if (header) rows[0].getOrNull(col) ?: "" else I18n.fmt("Column %d", col + 1)) + ": " + String.format(java.util.Locale.US, "%.2f", it) } }.joinToString(" · "),
                fontSize = 12.sp, color = Handy.palette.textSecondary)
            if (check.suspect.isNotEmpty()) Text("⚠ " + I18n.fmt(if (check.suspect.size == 1) "%d cell may be misread — marked in orange. Compare with the photo." else "%d cells may be misread — marked in orange. Compare with the photo.", check.suspect.size),
                fontSize = 12.sp, color = Amber)
            // The whole table at once, every column across the width (no sideways scrolling); long cells shorten.
            Column(Modifier.border(0.5.dp, Handy.palette.border)) {
                rows.take(40).forEachIndexed { ri, r ->
                    Row(Modifier.background(when { header && ri == 0 -> HandyColors.Accent.copy(alpha = 0.12f); ri % 2 == 0 -> MaterialTheme.colorScheme.surface; else -> Color.Transparent })) {
                        r.forEachIndexed { ci, v ->
                            Box(Modifier.weight(1f).background(if ((ri to ci) in check.suspect) Amber.copy(alpha = 0.35f) else Color.Transparent).border(0.25.dp, Handy.palette.border).padding(horizontal = 4.dp, vertical = 5.dp)) {
                                Text(v, fontSize = if (width > 4) 11.sp else 13.sp, fontWeight = if (header && ri == 0) FontWeight.SemiBold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    textAlign = if (DataGrab.number(v) != null) TextAlign.End else TextAlign.Start, modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.onSurface)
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
            DataGrab.workbook(rows, "Table", header)?.let { saveAndShare(ctx, "Table.xlsx", it, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HSecondaryButton("Save CSV", Modifier.weight(1f).testTag("datagrab-csv")) { saveAndShare(ctx, "Table.csv", DataGrab.tableCSV(rows).toByteArray(), "text/csv") }
            HSecondaryButton(if (copied) "Copied" else "Copy for a spreadsheet", Modifier.weight(1f)) {
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Tenzy", DataGrab.tabs(rows))); copied = true
            }
        }
        Text(t("Excel keeps numbers as numbers, so they add up and sort. Opens in Excel, Google Sheets and Numbers."), fontSize = 12.sp, color = Handy.palette.textSecondary)
    }
}
