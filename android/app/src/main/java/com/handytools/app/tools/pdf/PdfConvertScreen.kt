package com.handytools.app.tools.pdf

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.PowerToolPage
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/** Convert a PDF into photos (one per page, sharp enough to read) or into text you can copy — a scan's words are
 *  read on the phone when the PDF has no text inside. */
object PdfConvert {
    /** The iPhone's sizes: small for email, sharp for sharing, 300 dpi for printing. */
    val sizes = listOf("Small, for email" to 1000, "Sharp, for sharing" to 1600, "For printing (300 dpi)" to 2550)

    /** The pages to turn into pictures: all, or a range (1-based, either way round, kept inside the document). Pure. */
    fun pages(count: Int, all: Boolean, from: Int, to: Int): List<Int> =
        if (all || count <= 0) (0 until count).toList() else (minOf(from, to).coerceIn(1, count) - 1 until maxOf(from, to).coerceIn(1, count)).toList()

    fun images(ctx: Context, src: File, base: String, only: List<Int>? = null, width: Int = 1654, png: Boolean = false, onPage: (Int, Int) -> Unit = { _, _ -> }): List<File> {
        val list = only ?: (0 until PdfCore.pageCount(src)).toList()
        return list.mapIndexedNotNull { k, i ->
            onPage(k + 1, list.size)
            PdfCore.render(src, i, width)?.let { b ->
                val f = PdfCore.out(ctx, "$base - page ${i + 1}." + if (png) "png" else "jpg")
                f.outputStream().use { b.compress(if (png) android.graphics.Bitmap.CompressFormat.PNG else android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }; b.recycle(); f
            }
        }
    }

    /** All the chosen pages as one long picture, top to bottom: up to 16,000 dots high, then a next one. */
    fun longPictures(ctx: Context, src: File, base: String, only: List<Int>, width: Int, png: Boolean, onPage: (Int, Int) -> Unit = { _, _ -> }): List<File> {
        val max = 16_000; val out = ArrayList<File>(); val strip = ArrayList<android.graphics.Bitmap>()
        fun flush() {
            if (strip.isEmpty()) return
            val h = strip.sumOf { it.height }; val w = strip.maxOf { it.width }
            val all = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(all).apply { drawColor(android.graphics.Color.WHITE); var y = 0f; strip.forEach { b -> drawBitmap(b, (w - b.width) / 2f, y, null); y += b.height; b.recycle() } }
            strip.clear(); out += PdfCore.out(ctx, "$base-long-${out.size + 1}." + if (png) "png" else "jpg").also { f -> f.outputStream().use { all.compress(if (png) android.graphics.Bitmap.CompressFormat.PNG else android.graphics.Bitmap.CompressFormat.JPEG, 92, it) } }
            all.recycle()
        }
        only.forEachIndexed { k, i ->
            onPage(k + 1, only.size)
            val b = PdfCore.render(src, i, width) ?: return@forEachIndexed
            if (strip.sumOf { it.height } + b.height > max) flush()
            strip += b
        }
        flush()
        // One picture: no number on its name.
        if (out.size == 1) { val one = PdfCore.out(ctx, "$base-long." + if (png) "png" else "jpg"); if (out[0].renameTo(one)) out[0] = one }
        return out
    }

    /** The words of the [only] pages (all when null). Each page by itself: typed words as they are, a scanned page read. */
    suspend fun text(ctx: Context, src: File, only: List<Int>? = null, onPage: (Int, Int) -> Unit = { _, _ -> }): String {
        PdfCore.init(ctx)
        val list = only ?: (0 until PdfCore.pageCount(src)).toList()
        val inside = runCatching { PDDocument.load(src).use { d -> list.map { i -> PDFTextStripper().apply { startPage = i + 1; endPage = i + 1 }.getText(d).trim() } } }.getOrDefault(list.map { "" })
        val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            return list.mapIndexed { k, i ->
                if (inside[k].length > 20) return@mapIndexed inside[k]
                onPage(k + 1, list.size)
                val b = PdfCore.render(src, i, 1654) ?: return@mapIndexed inside[k]
                runCatching { com.handytools.app.tools.ReadingOrder.of(rec.process(InputImage.fromBitmap(b, 0)).await()) }.getOrDefault("").trim().ifEmpty { inside[k] }.also { b.recycle() }
            }.filter { it.isNotBlank() }.joinToString("\n\n")
        } finally { rec.close() }
    }

    /** The iPhone's "Tables as a spreadsheet": read each chosen page, keep rows with at least two filled cells. */
    suspend fun tables(src: File, only: List<Int>, onPage: (Int, Int) -> Unit = { _, _ -> }): List<List<String>> = withContext(Dispatchers.IO) {
        val all = ArrayList<List<String>>()
        only.forEachIndexed { k, i ->
            onPage(k + 1, only.size)
            val b = PdfCore.render(src, i, 1654) ?: return@forEachIndexed
            // Copy a table's reader: every value under its own heading, a value that wasn't read left blank.
            val read = runCatching { com.handytools.app.tools.scancsv.photoText(b) }.getOrNull() ?: return@forEachIndexed
            all += keepRows(com.handytools.app.tools.scancsv.DataGrab.tableRows(read).first)
        }
        all
    }

    /** Pure: rows with at least two filled cells. */
    fun keepRows(rows: List<List<String>>) = rows.filter { r -> r.count { it.isNotBlank() } >= 2 }

    fun words(text: String) = text.split(Regex("\\s+")).count { it.isNotBlank() }
}

@Composable
fun PdfConvertScreen() {
    val ctx = LocalContext.current
    // The work and what comes of it belong to the page, not the screen: closed or not, it goes on and its result waits here.
    val page = com.handytools.app.tools.rememberKeptPage("pdfconvert")
    val scope = page.scope
    var src by page.keep("src") { mutableStateOf<File?>(null) }
    var name by page.keep("name") { mutableStateOf("Document") }
    var progress by page.keep("progress") { mutableStateOf<String?>(null) }
    var text by page.keep("text") { mutableStateOf<String?>(null) }
    var images by page.keep("images") { mutableStateOf<List<File>>(emptyList()) }
    var all by page.keep("all") { mutableStateOf(true) }
    var from by page.keep("from") { mutableStateOf(1) }
    var to by page.keep("to") { mutableStateOf(1) }
    var width by page.keep("width") { mutableStateOf(1600) }
    var png by page.keep("png") { mutableStateOf(false) }
    var tableNote by page.keep("tableNote") { mutableStateOf<String?>(null) }
    var tableRows by page.keep("tableRows") { mutableStateOf<List<List<String>>>(emptyList()) }
    var long by page.keep("long") { mutableStateOf(false) }
    var word by page.keep("word") { mutableStateOf<File?>(null) }
    var wordCount by page.keep("wordCount") { mutableStateOf(0) }
    var problem by page.keep("problem") { mutableStateOf<String?>(null) }

    var count by page.keep("count") { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(src) { count = src?.let { withContext(Dispatchers.IO) { PdfCore.pageCount(it) } } ?: 0 }
    var job by page.keep("job") { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var done by page.keep("done") { mutableStateOf(0) }
    var outOf by page.keep("outOf") { mutableStateOf(0) }
    var started by page.keep("started") { mutableStateOf(0L) }
    page.hold {
        if (word != null) com.handytools.app.tools.KeptPage.Made(listOf(word!!)) else if (images.isNotEmpty()) com.handytools.app.tools.KeptPage.Made(images) else text?.takeIf { it.isNotBlank() }?.let { com.handytools.app.tools.KeptPage.Made(emptyList(), it) }
    }
    fun begin(words: String) { progress = words; done = 0; outOf = 0; started = System.currentTimeMillis() }
    fun stop() { job?.cancel(); job = null; progress = null; tableNote = null }
    fun fresh() { word = null; problem = null; long = false; images = emptyList(); text = null; src = null; tableRows = emptyList(); tableNote = null; all = true; from = 1; to = 1 }

    PowerToolPage("pdfconvert", compactHeader = src != null) {
        val s = src
        when {
            s == null -> PdfPicker("Choose a PDF, then turn it into pictures, Word or text.") { uri ->
                scope.launch { src = withContext(Dispatchers.IO) { PdfCore.copyDrawn(ctx, uri) }; name = PdfCore.name(ctx, uri) }
            }
            word != null -> {
                val w = word!!
                val lines = remember(w) { runCatching { WordFile.readBack(w.readBytes()) }.getOrDefault(emptyList()) }
                Text("✓ " + I18n.f("Your Word document is ready: %d words.", wordCount), color = androidx.compose.ui.graphics.Color(0xFF34B37E), fontSize = 14.sp, modifier = Modifier.testTag("convert-word"))
                Spacer(Modifier.size(8.dp))
                // What's in it, before it's saved or sent.
                com.handytools.app.ui.HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp).heightIn(max = 380.dp).verticalScroll(rememberScrollState()).testTag("convert-word-preview")) {
                        lines.take(80).forEach { l -> Text(l, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(vertical = 2.dp)) }
                    }
                }
                Spacer(Modifier.size(6.dp))
                Text(I18n.t("Opens in Word, Pages and Google Docs."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                Spacer(Modifier.size(8.dp))
                ResultCard(w, "application/vnd.openxmlformats-officedocument.wordprocessingml.document", null, w.name, stays = true) { fresh() }
            }
            text != null -> {
                Text(I18n.t("The text"), fontSize = 17.sp, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.size(8.dp))
                SelectionContainer { Text(text.orEmpty().ifBlank { I18n.t("No words were found in this PDF.") }, fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()).testTag("pdf-text")) }
                Spacer(Modifier.size(12.dp))
                HPrimaryButton("Share the text") { Share.text(ctx, text.orEmpty()) }
                Spacer(Modifier.size(8.dp))
                HSecondaryButton("Save as a text file") {
                    val f = PdfCore.out(ctx, "$name.txt").apply { writeText(text.orEmpty()) }
                    Share.file(ctx, f, "text/plain")
                }
                Text("${PdfConvert.words(text.orEmpty())} " + I18n.t("words"), fontSize = 13.sp, color = Handy.palette.textSecondary)
                Spacer(Modifier.size(8.dp))
                HSecondaryButton("Tables as a spreadsheet (Excel)", modifier = Modifier.testTag("convert-tables")) {
                    tableNote = I18n.t("Reading the tables…")
                    job = page.long {
                        val only = PdfConvert.pages(count, all, from, to)
                        val rows = withContext(Dispatchers.IO) { PdfConvert.tables(s, only) { i, n -> tableNote = I18n.t("Reading the tables…") + " $i / $n" } }
                        tableRows = rows
                        tableNote = if (rows.size < 2) I18n.t("No table found on these pages.")
                            else I18n.fmt("%@ rows × %@ columns — numbers kept as numbers.", "${rows.size}", "${rows.maxOf { it.size }}")
                    }
                }
                tableNote?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = Handy.palette.textSecondary, modifier = Modifier.testTag("convert-table-note")) }
                if (tableRows.size >= 2) {
                    Spacer(Modifier.size(8.dp))
                    HSecondaryButton("Open in Excel or Sheets") {
                        com.handytools.app.tools.scancsv.DataGrab.workbook(tableRows, "Tables")?.let { bytes ->
                            val f = PdfCore.out(ctx, "$name.xlsx").apply { writeBytes(bytes) }
                            Share.file(ctx, f, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                        }
                    }
                }
                Spacer(Modifier.size(8.dp))
                HSecondaryButton("Start again") { fresh() }
            }
            images.isNotEmpty() -> {
                ResultCard(images.first(), if (png) "image/png" else "image/jpeg", remember(images) { android.graphics.BitmapFactory.decodeFile(images.first().path) },
                    if (images.size == 1) I18n.t("1 photo") else "${images.size} " + I18n.t("photos, one per page"), all = images, stays = true) { fresh() }
                if (images.size > 1) {
                    Spacer(Modifier.size(12.dp))
                    PageGrid(images)
                    Spacer(Modifier.size(8.dp))
                    com.handytools.app.ui.HTextButton(I18n.t("See them all"), Modifier.fillMaxWidth()) { com.handytools.app.tools.LookFirst.show(images, if (png) "image/png" else "image/jpeg") }
                }
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("$name.pdf · $count " + I18n.t(if (count == 1) "page" else "pages"), color = MaterialTheme.colorScheme.onBackground)
                if (count > 1) {
                    com.handytools.app.ui.ChipRow {
                        com.handytools.app.ui.HChip("All pages", all) { all = true }
                        com.handytools.app.ui.HChip("Choose pages", !all) { all = false; if (to <= 1) { from = 1; to = count } }
                    }
                    if (!all) androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(I18n.t("From page") + " $from", Modifier.weight(1f).testTag("pdf-from"), color = MaterialTheme.colorScheme.onBackground)
                        androidx.compose.material3.TextButton({ if (from > 1) from-- }) { Text("−", fontSize = 22.sp) }
                        androidx.compose.material3.TextButton({ if (from < count) from++ }, Modifier.testTag("pdf-from-plus")) { Text("+", fontSize = 22.sp) }
                        Text(I18n.t("To page") + " $to", Modifier.weight(1f).testTag("pdf-to"), color = MaterialTheme.colorScheme.onBackground)
                        androidx.compose.material3.TextButton({ if (to > 1) to-- }, Modifier.testTag("pdf-to-minus")) { Text("−", fontSize = 22.sp) }
                        androidx.compose.material3.TextButton({ if (to < count) to++ }) { Text("+", fontSize = 22.sp) }
                    }
                }
                if (PdfConvert.pages(count, all, from, to).size > 1) androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(I18n.t("All in one long picture"), Modifier.weight(1f), color = MaterialTheme.colorScheme.onBackground)
                    androidx.compose.material3.Switch(long, { long = it }, Modifier.testTag("convert-long"))
                }
                com.handytools.app.ui.ChipRow { PdfConvert.sizes.forEach { (l, w) -> com.handytools.app.ui.HChip(l, width == w) { width = w } } }
                androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(I18n.t("PNG (lossless, larger)"), Modifier.weight(1f), color = MaterialTheme.colorScheme.onBackground)
                    androidx.compose.material3.Switch(png, { png = it })
                }
                progress?.let {
                    com.handytools.app.ui.WorkProgress(it, done, outOf, started)
                    com.handytools.app.ui.HTextButton(I18n.t("Stop"), Modifier.fillMaxWidth().testTag("convert-stop")) { stop() }
                }
                HPrimaryButton("Turn into photos", enabled = progress == null, modifier = Modifier.testTag("pdf-to-images")) {
                    begin("Making the photos…")
                    job = page.long {
                        val only = PdfConvert.pages(count, all, from, to)
                        images = withContext(Dispatchers.IO) { if (long && only.size > 1) PdfConvert.longPictures(ctx, s, name, only, width, png) { i, n -> ensureActive(); done = i - 1; outOf = n }
                            else PdfConvert.images(ctx, s, name, only, width, png) { i, n -> ensureActive(); done = i - 1; outOf = n } }
                        progress = null
                    }
                }
                HSecondaryButton("Make a Word document", enabled = progress == null, modifier = Modifier.testTag("pdf-to-word")) {
                    begin("Writing your document…"); problem = null
                    job = page.long {
                        val made = withContext(Dispatchers.IO) { WordRead.make(ctx, s, PdfConvert.pages(count, all, from, to)) { f -> done = (f * 100).toInt(); outOf = 100 } }
                        progress = null
                        if (made == null) problem = I18n.t("No readable words were found on these pages, so there is nothing to put in a Word document.")
                        else { wordCount = made.second; word = PdfCore.out(ctx, "$name.docx").apply { writeBytes(made.first) } }
                    }
                }
                Text(I18n.t("Word: a document you can change, with its headings, lists and tables. Text: just the words. Both work on scans too."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                problem?.let { Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("convert-problem")) }
                HSecondaryButton("Turn into text", enabled = progress == null, modifier = Modifier.testTag("pdf-to-text")) {
                    begin("Reading…")
                    job = page.long {
                        text = withContext(Dispatchers.IO) { PdfConvert.text(ctx, s, PdfConvert.pages(count, all, from, to)) { i, n -> ensureActive(); done = i - 1; outOf = n } }
                        progress = null
                    }
                }
                com.handytools.app.ui.HTextButton(I18n.t("Choose a different PDF"), Modifier.fillMaxWidth()) { stop(); fresh() }
            }
        }
    }
}

/** Every page made, three to a row, small. */
@Composable
private fun PageGrid(files: List<File>) {
    Column(Modifier.testTag("pdf-pages"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        files.take(60).chunked(3).forEach { row ->
            androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { f ->
                    val pic by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, f) {
                        value = withContext(Dispatchers.IO) { runCatching { android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 6 })?.asImageBitmap() }.getOrNull() }
                    }
                    androidx.compose.foundation.layout.Box(Modifier.weight(1f).aspectRatio(0.77f)) { pic?.let { androidx.compose.foundation.Image(it, f.nameWithoutExtension, Modifier.fillMaxWidth()) } }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
