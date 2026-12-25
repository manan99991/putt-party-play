package com.handytools.app.tools.pdf

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.PowerToolPage
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/** One page in the new order: which file it comes from, which page, and how far it's turned. Pure. */
data class PageItem(val source: Int, val page: Int, val turn: Int = 0)

object PdfPages {
    fun start(pages: Int, source: Int = 0) = (0 until pages).map { PageItem(source, it) }
    fun move(items: List<PageItem>, from: Int, by: Int): List<PageItem> {
        val to = (from + by).coerceIn(0, items.lastIndex)
        if (to == from) return items
        return items.toMutableList().apply { add(to, removeAt(from)) }
    }
    /** The page at [from] taken out and put in at [to]. */
    fun place(items: List<PageItem>, from: Int, to: Int): List<PageItem> = if (from !in items.indices || to !in items.indices) items else items.toMutableList().apply { add(to, removeAt(from)) }
    fun turn(items: List<PageItem>, i: Int) = items.mapIndexed { j, p -> if (j == i) p.copy(turn = (p.turn + 90) % 360) else p }
    /** Turn every page a quarter clockwise — for a whole PDF scanned sideways. */
    fun turnAll(items: List<PageItem>) = items.map { it.copy(turn = (it.turn + 90) % 360) }
    /** The pages back in their first order: every source in turn, every page, no turns. Rebuilt from the
     *  thumbnail keys so "Undo all" works even after pages were added, moved, turned or dropped. */
    fun original(keys: Collection<Pair<Int, Int>>): List<PageItem> =
        keys.sortedWith(compareBy({ it.first }, { it.second })).map { PageItem(it.first, it.second) }
    /** True when a page has been moved, turned or came from a PDF added later — so the row can say "was page N". */
    fun moved(items: List<PageItem>, i: Int): Boolean { val p = items[i]; return p.source != 0 || p.page != i || p.turn != 0 }

    /** Builds the new PDF from [sources] in [items] order. Pages are copied, not redrawn, so text stays sharp. */
    /** Which of [pages] stand on their heads: read as they are and turned round, the way that gives far more words is the right one. */
    suspend fun upsideDown(sources: List<File>, pages: List<PageItem>, onPage: (Int) -> Unit = {}): Set<Pair<Int, Int>> {
        val rec = com.google.mlkit.vision.text.TextRecognition.getClient(com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS); val out = HashSet<Pair<Int, Int>>()
        try {
            pages.forEachIndexed { k, p ->
                onPage(k); val b = PdfCore.render(sources[p.source], p.page, 1200) ?: return@forEachIndexed
                // The reader reads a page either way up, and says how each line stands in the picture.
                val lines = runCatching { rec.process(com.google.mlkit.vision.common.InputImage.fromBitmap(b, 0)).await() }.getOrNull()?.textBlocks.orEmpty().flatMap { it.lines }; b.recycle()
                var up = 0; var turned = 0
                for (l in lines) { val n = l.elements.count { e -> e.text.count { it.isLetter() } >= 3 }; when (stands(l.angle, p.turn)) { 0 -> up += n; 180 -> turned += n } }
                if (standsOnItsHead(up, turned)) out += p.source to p.page
            }
        } finally { rec.close() }
        return out
    }
    /** Several pages moved together to one place, in the order they stood. [to]: the gap they go into, counted before the move. Pure. */
    fun moved(items: List<PageItem>, picked: Collection<Int>, to: Int): List<PageItem> {
        val set = picked.toSet(); val group = picked.sorted().map { items[it] }
        val rest = items.filterIndexed { i, _ -> i !in set }.toMutableList()
        rest.addAll((to - picked.count { it < to }).coerceIn(0, rest.size), group); return rest
    }
    /** The ticked pages turned a quarter (none ticked: every page). Pure. */
    fun turned(items: List<PageItem>, picked: Set<Int>) = items.mapIndexed { i, p -> if (picked.isEmpty() || i in picked) p.copy(turn = (p.turn + 90) % 360) else p }
    /** A copy of each ticked page, put in right after it. Pure. */
    fun copied(items: List<PageItem>, picked: Set<Int>) = items.flatMapIndexed { i, p -> if (i in picked) listOf(p, p) else listOf(p) }
    /** The pages left once the ticked ones are taken out. Pure. */
    fun removed(items: List<PageItem>, picked: Set<Int>) = items.filterIndexed { i, _ -> i !in picked }
    /** Runs of [every] pages for "Split every N pages": the last run holds what's left. Pure. */
    fun runs(count: Int, every: Int): List<IntRange> = if (every <= 1) (0 until count).map { it..it } else (0 until count step every).map { it until minOf(count, it + every) }
    /** "Name – pages 1-5" or "Name – page 6". Pure. */
    fun runName(name: String, r: IntRange) = if (r.first == r.last) "$name – page ${r.last + 1}" else "$name – pages ${r.first + 1}-${r.last + 1}"

    enum class Numbers(val title: String) { NONE("None"), PLAIN("1, 2, 3"), OF_ALL("1 / 12") }
    /** The number written at the foot of page [i] of [n]. Pure. */
    fun numberText(how: Numbers, i: Int, n: Int) = when (how) { Numbers.NONE -> ""; Numbers.PLAIN -> "${i + 1}"; Numbers.OF_ALL -> "${i + 1} / $n" }

    /** An empty page the size of [like] (a page of [src]), as a one-page PDF. */
    fun blank(ctx: Context, src: File?, like: Int): File? = runCatching {
        PdfCore.init(ctx)
        val box = src?.let { f -> PDDocument.load(f).use { d -> d.getPage(like.coerceIn(0, d.numberOfPages - 1)).let { p -> if (p.rotation % 180 == 0) p.mediaBox else com.tom_roush.pdfbox.pdmodel.common.PDRectangle(p.mediaBox.height, p.mediaBox.width) } } }
            ?: com.tom_roush.pdfbox.pdmodel.common.PDRectangle.A4
        val f = File(ctx.cacheDir, "blank-${System.nanoTime()}.pdf")
        PDDocument().use { d -> d.addPage(com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle(box.width, box.height))); d.save(f) }; f
    }.getOrNull()

    /** Photos as pages, one a page, at their own shape and hardly squeezed. */
    fun photos(ctx: Context, uris: List<android.net.Uri>): File? = runCatching {
        val pages = uris.mapNotNull { u -> com.handytools.app.SafeBitmap.decode(ctx, u, 4000)?.let { b -> com.handytools.app.tools.builder.JpegPdf.page(b, 4000).also { b.recycle() } } }
        if (pages.isEmpty()) return null
        File(ctx.cacheDir, "photos-${System.nanoTime()}.pdf").apply { writeBytes(com.handytools.app.tools.builder.JpegPdf.make(pages)) }
    }.getOrNull()

    /** Page numbers at the foot of every page, in the middle, upright however the page is turned. The page itself stays as it was. */
    fun numbered(ctx: Context, file: File, how: Numbers): Boolean = how == Numbers.NONE || runCatching {
        PdfCore.init(ctx)
        PDDocument.load(file).use { d ->
            val n = d.numberOfPages; val font = com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA
            for (i in 0 until n) {
                val p = d.getPage(i); val mb = p.mediaBox; val r = ((p.rotation % 360) + 360) % 360
                val (w, h) = if (r % 180 == 0) mb.width to mb.height else mb.height to mb.width
                val t = numberText(how, i, n); val size = maxOf(7f, minOf(w, h) / 60f); val tw = font.getStringWidth(t) / 1000f * size
                com.tom_roush.pdfbox.pdmodel.PDPageContentStream(d, p, com.tom_roush.pdfbox.pdmodel.PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    val x0 = mb.lowerLeftX; val y0 = mb.lowerLeftY
                    val m = when (r) { 90 -> com.tom_roush.pdfbox.util.Matrix(0f, 1f, -1f, 0f, x0 + mb.width, y0); 180 -> com.tom_roush.pdfbox.util.Matrix(-1f, 0f, 0f, -1f, x0 + mb.width, y0 + mb.height)
                        270 -> com.tom_roush.pdfbox.util.Matrix(0f, -1f, 1f, 0f, x0, y0 + mb.height); else -> com.tom_roush.pdfbox.util.Matrix(1f, 0f, 0f, 1f, x0, y0) }
                    cs.transform(m); cs.beginText(); cs.setFont(font, size); cs.setNonStrokingColor(0.25f, 0.25f, 0.25f)
                    cs.newLineAtOffset((w - tw) / 2f, h * 0.022f + size * 0.2f); cs.showText(t); cs.endText()
                }
            }
            d.save(File(file.path + ".n"))
        }
        File(file.path + ".n").renameTo(file)
    }.getOrDefault(false)

    /** One PDF for every [every] pages ("Split every N pages"); every page its own when [every] is 1. */
    fun split(ctx: Context, sources: List<File>, items: List<PageItem>, base: String, every: Int, numbers: Numbers = Numbers.NONE): List<File> =
        runs(items.size, every).mapNotNull { r ->
            val f = PdfCore.out(ctx, runName(base, r) + ".pdf")
            if (build(ctx, sources, items.slice(r), f) && numbered(ctx, f, numbers)) f else return emptyList()
        }

    fun standsOnItsHead(up: Int, turned: Int) = turned >= 4 && turned > up * 1.5
    /** How a line stands once its page is turned by [turn]: 0 upright, 180 on its head, 90 or 270 on its side. */
    fun stands(angle: Float, turn: Int): Int = (((Math.round((angle + turn) / 90f)) % 4 + 4) % 4) * 90

    fun build(ctx: Context, sources: List<File>, items: List<PageItem>, out: File): Boolean = runCatching {
        PdfCore.init(ctx)
        val docs = sources.map { PDDocument.load(it) }
        try {
            PDDocument().use { dst ->
                items.forEach { item ->
                    val p = dst.importPage(docs[item.source].getPage(item.page))
                    if (item.turn != 0) p.rotation = (p.rotation + item.turn) % 360
                }
                dst.save(out)
            }
        } finally { docs.forEach { it.close() } }
        true
    }.getOrDefault(false)

}

@Composable
fun PdfPagesScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sources by remember { mutableStateOf(listOf<File>()) }
    var thumbs by remember { mutableStateOf(mapOf<Pair<Int, Int>, Bitmap?>()) }
    var items by remember { mutableStateOf(listOf<PageItem>()) }
    var picked by remember { mutableStateOf(setOf<Int>()) }
    var past by remember { mutableStateOf(listOf<List<PageItem>>()) }
    var numbers by remember { mutableStateOf(PdfPages.Numbers.NONE) }
    var every by remember { mutableStateOf(1) }
    var name by remember { mutableStateOf("Document") }
    var result by remember { mutableStateOf<File?>(null) }
    var working by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var moving by remember { mutableStateOf(false) }
    fun change(to: List<PageItem>) { if (to != items) { past = (past + listOf(items)).takeLast(40); items = to } }

    val inTurn = remember { kotlinx.coroutines.sync.Mutex() }      // several files go in one after another, in order
    /** A file's pages put in after place [after] (the end when null). */
    fun put(f: File?, first: Boolean, after: Int?, done: String?, uriName: String? = null) {
        working = true
        scope.launch { inTurn.withLock {
            val n = f?.let { PdfCore.pageCount(it) } ?: 0
            if (f == null || n == 0) { note = I18n.t(if (first) "That PDF couldn't be opened. It may be damaged or locked with a password." else "Couldn't add that. Your pages are as they were."); working = false; return@withLock }
            val src = if (first) 0 else sources.size
            val t = withContext(Dispatchers.IO) { (0 until n).associate { (src to it) to PdfCore.render(f, it, 240) } }
            if (first) { sources = listOf(f); thumbs = t; items = PdfPages.start(n); past = emptyList(); picked = emptySet(); uriName?.let { name = it } }
            else {
                sources = sources + f; thumbs = thumbs + t
                val at = (after ?: items.size).coerceIn(0, items.size)
                change(items.toMutableList().apply { addAll(at, PdfPages.start(n, src)) }); picked = emptySet()
                note = done ?: (I18n.t("Added") + ": $n " + I18n.t(if (n == 1) "page" else "pages"))
            }
            working = false
        } }
    }
    fun add(uri: android.net.Uri, first: Boolean) {
        scope.launch { val f = withContext(Dispatchers.IO) { PdfCore.copyDrawn(ctx, uri) }; put(f, first, null, null, PdfCore.name(ctx, uri)) }
    }
    val after: () -> Int? = { picked.maxOrNull()?.plus(1) }
    val more = com.handytools.app.tools.rememberManyFiles(setOf(com.handytools.app.tools.builder.Kind.PDF)) { it.forEach { u -> add(u, false) } }
    val pics = com.handytools.app.tools.rememberManyPhotos(60) { uris ->
        if (uris.isNotEmpty()) { working = true; note = I18n.t("Adding photos…")
            scope.launch { val f = withContext(Dispatchers.IO) { PdfPages.photos(ctx, uris) }
                if (f == null) { working = false; note = I18n.t("Those photos couldn't be opened. If they're in iCloud, give it a moment and try again.") } else put(f, false, after(), null) } }
    }

    PowerToolPage("pdfpages", compactHeader = items.isNotEmpty()) {
        com.handytools.app.tools.AskBeforeLeaving(result == null && items.isNotEmpty() && !working && items != PdfPages.original(thumbs.keys))
        if (moving) {
            var to by remember { mutableStateOf("") }
            val n = to.trim().toIntOrNull()?.takeIf { it in 0..items.size }
            val group = picked.ifEmpty { items.indices.toSet() }
            androidx.compose.material3.AlertDialog(onDismissRequest = { moving = false }, title = { Text(I18n.t("Move")) },
                text = { Column {
                    HSecondaryButton("To the front", modifier = Modifier.fillMaxWidth().testTag("pdfpages-front")) { change(PdfPages.moved(items, group, 0)); picked = (0 until group.size).toSet(); moving = false }
                    Spacer(Modifier.size(8.dp))
                    androidx.compose.material3.OutlinedTextField(to, { to = it }, Modifier.fillMaxWidth().testTag("pdfpages-to"), singleLine = true, label = { Text(I18n.t("After page")) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)) } },
                confirmButton = { androidx.compose.material3.TextButton({ val moved = PdfPages.moved(items, group, n!!); val first = (n - group.count { it < n }).coerceIn(0, moved.size - group.size); change(moved); picked = (first until first + group.size).toSet(); moving = false }, enabled = n != null) { Text(I18n.t("Move")) } },
                dismissButton = { androidx.compose.material3.TextButton({ moving = false }) { Text(I18n.t("Cancel")) } })
        }
        val r = result
        when {
            r != null -> ResultCard(r, "application/pdf", remember(r) { PdfCore.render(r, 0, 900) },
                I18n.t("New PDF ready") + " · ${PdfCore.pageCount(r)} " + I18n.t(if (PdfCore.pageCount(r) == 1) "page" else "pages") + " · " + r.name) { result = null; sources = emptyList(); thumbs = emptyMap(); items = emptyList(); picked = emptySet(); past = emptyList(); note = null }
            sources.isEmpty() -> PdfPicker("Choose a PDF. Add another one to combine them into a single file.") { add(it, true) }
            else -> {
                val original = remember(thumbs) { PdfPages.original(thumbs.keys) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${items.size} " + I18n.t(if (items.size == 1) "page" else "pages") + if (picked.isNotEmpty()) " · ${picked.size} ✓" else "", fontSize = 13.sp, color = Handy.palette.textSecondary, modifier = Modifier.weight(1f).testTag("pdfpages-count"))
                    if (past.isNotEmpty()) Text(I18n.t("Undo"), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable(onClickLabel = I18n.t("Undo")) { items = past.last(); past = past.dropLast(1); picked = emptySet(); note = null }.padding(4.dp).testTag("pdfpages-undo1"))
                    if (items != original) Text(I18n.t("Undo all"), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable(onClickLabel = I18n.t("Undo all")) { change(original); picked = emptySet(); note = null }.padding(4.dp).testTag("pdfpages-undo"))
                }
                Text(I18n.t(if (picked.isEmpty()) "Tap pages to tick them, or swipe across several. Then turn, move, copy or remove them, or save just those. Hold a page to drag it." else "The buttons work on the ticked pages."),
                    fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(vertical = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HSecondaryButton("Tick all", modifier = Modifier.weight(1f).testTag("pdfpages-tickall")) { picked = items.indices.toSet() }
                    HSecondaryButton("Tick none", enabled = picked.isNotEmpty(), modifier = Modifier.weight(1f)) { picked = emptySet() }
                }
                Spacer(Modifier.size(6.dp))
                // What to do with the ticked pages (none ticked: every page).
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HSecondaryButton("Rotate", modifier = Modifier.weight(1f).testTag("pdfpages-rotate")) { change(PdfPages.turned(items, picked)) }
                    HSecondaryButton("Move", enabled = items.size > 1, modifier = Modifier.weight(1f).testTag("pdfpages-move")) { moving = true }
                    HSecondaryButton("Copy", enabled = picked.isNotEmpty(), modifier = Modifier.weight(1f).testTag("pdfpages-copy")) { change(PdfPages.copied(items, picked)); picked = emptySet() }
                    HSecondaryButton("Remove", enabled = picked.isNotEmpty(), modifier = Modifier.weight(1f).testTag("pdfpages-remove")) {
                        if (picked.size >= items.size) note = I18n.t("A PDF needs at least one page, so untick one.") else { change(PdfPages.removed(items, picked)); picked = emptySet() }
                    }
                }
                Spacer(Modifier.size(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HSecondaryButton("Blank page", enabled = !working, modifier = Modifier.weight(1f).testTag("pdfpages-blank")) {
                        val like = items.getOrNull((after() ?: items.size) - 1) ?: items.first()
                        scope.launch { val f = withContext(Dispatchers.IO) { PdfPages.blank(ctx, sources.getOrNull(like.source), like.page) }; put(f, false, after(), I18n.t("A blank page is in.")) }
                    }
                    HSecondaryButton("Add photos", enabled = !working, modifier = Modifier.weight(1f)) { pics.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    HSecondaryButton("Add another PDF", enabled = !working, modifier = Modifier.weight(1f)) { more.launch(arrayOf("application/pdf")) }
                }
                Spacer(Modifier.size(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HSecondaryButton("Reverse order", modifier = Modifier.weight(1f)) { change(items.reversed()); picked = emptySet() }
                    HSecondaryButton("Drop blank pages", modifier = Modifier.weight(1f)) {
                        val kept = items.filterNot { p -> thumbs[p.source to p.page]?.let { PdfCore.isBlank(it) } ?: false }
                        note = when { kept.isEmpty() -> I18n.t("Every page looked blank, so nothing was removed."); kept.size == items.size -> I18n.t("No blank pages found.")
                            else -> { change(kept); picked = emptySet(); I18n.t("Removed") + " ${items.size - kept.size} " + I18n.t("blank pages") } }
                    }
                }
                Spacer(Modifier.size(6.dp))
                HSecondaryButton(if (working) "Checking which pages are upside down…" else "Fix upside-down pages", enabled = !working, modifier = Modifier.testTag("pdfpages-upside")) {
                    working = true; note = null
                    scope.launch {
                        val now = items; val flips = withContext(Dispatchers.IO) { PdfPages.upsideDown(sources, now) }
                        change(items.map { if (it.source to it.page in flips) it.copy(turn = (it.turn + 180) % 360) else it }); working = false
                        note = if (flips.isEmpty()) "No upside-down pages found." else if (flips.size == 1) "Turned 1 page the right way up." else I18n.f("Turned %@ pages the right way up.", flips.size)
                    }
                }
                note?.let { Text(I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 6.dp).testTag("pdfpages-note")) }
                PageGrid(items, thumbs, picked, onTick = { i -> picked = if (i in picked) picked - i else picked + i }, onSwipe = { i -> picked = picked + i },
                    onDrag = { from, to -> if (from != to) { change(PdfPages.place(items, from, to)); picked = emptySet() } })
                Spacer(Modifier.size(12.dp))
                Text(I18n.t("Page numbers"), fontSize = 13.sp, color = Handy.palette.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PdfPages.Numbers.values().forEach { k -> com.handytools.app.ui.HChip(I18n.t(k.title), numbers == k, modifier = Modifier.weight(1f).testTag("pdfpages-num-${k.name}")) { numbers = k } }
                }
                Spacer(Modifier.size(12.dp))
                Text(I18n.t("Make the new PDF, check the preview, then save or share. Or split it into smaller PDFs."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                Spacer(Modifier.size(6.dp))
                fun make(only: List<PageItem>) {
                    working = true
                    scope.launch {
                        val out = PdfCore.out(ctx, "$name (organized).pdf")
                        val ok = withContext(Dispatchers.IO) { PdfPages.build(ctx, sources, only, out) && PdfPages.numbered(ctx, out, numbers) }
                        working = false
                        if (ok) result = out else note = I18n.t("Couldn't build the PDF — try again.")
                    }
                }
                HPrimaryButton(if (working) "Building your PDF…" else "Make new PDF", enabled = !working && items.isNotEmpty(), modifier = Modifier.testTag("pdfpages-make")) { make(items) }
                if (picked.isNotEmpty()) { Spacer(Modifier.size(6.dp)); HSecondaryButton("Save just these", enabled = !working, modifier = Modifier.testTag("pdfpages-just")) { make(picked.sorted().map { items[it] }) } }
                if (items.size > 1) {
                    Spacer(Modifier.size(12.dp))
                    Text(I18n.t("Pages in each PDF"), fontSize = 13.sp, color = Handy.palette.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 2, 5, 10).filter { it == 1 || it < items.size }.forEach { k -> com.handytools.app.ui.HChip(if (k == 1) I18n.t("One PDF per page") else "$k", every == k, modifier = Modifier.weight(if (k == 1) 2f else 1f).testTag("pdfpages-every-$k")) { every = k } }
                    }
                    Spacer(Modifier.size(6.dp))
                    HSecondaryButton(if (every == 1) "One PDF per page" else I18n.f("Split every %d pages", every), enabled = !working, modifier = Modifier.testTag("pdfpages-split")) {
                        working = true
                        scope.launch {
                            val files = withContext(Dispatchers.IO) { PdfPages.split(ctx, sources, items, name, every, numbers) }
                            working = false
                            if (files.isNotEmpty()) com.handytools.app.tools.LookFirst.show(files, "application/pdf") else note = I18n.t("Couldn't split the PDF — try again.")
                        }
                    }
                }
            }
        }
    }
}

/** The pages three to a row (all shown, no sideways scrolling). Tap to tick, swipe across to tick several, hold one and drag it to a new place. */
@Composable
private fun PageGrid(items: List<PageItem>, thumbs: Map<Pair<Int, Int>, Bitmap?>, picked: Set<Int>, onTick: (Int) -> Unit, onSwipe: (Int) -> Unit, onDrag: (Int, Int) -> Unit) {
    val cols = 3
    var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val rows = (items.size + cols - 1) / cols
    fun at(o: androidx.compose.ui.geometry.Offset): Int? {
        if (size.width == 0 || rows == 0) return null
        val c = (o.x / (size.width / cols.toFloat())).toInt().coerceIn(0, cols - 1); val r = (o.y / (size.height / rows.toFloat())).toInt().coerceIn(0, rows - 1)
        return (r * cols + c).takeIf { it in items.indices }
    }
    var dragFrom by remember { mutableStateOf<Int?>(null) }
    var dragOver by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.fillMaxWidth().testTag("pdfpages-grid")
        .onSizeChanged { size = it }
        .pointerInput(items) { detectHorizontalDragGestures(onDragStart = { o -> at(o)?.let(onSwipe) }) { ch, _ -> at(ch.position)?.let(onSwipe) } }
        .pointerInput(items) { detectDragGesturesAfterLongPress(
            onDragStart = { o -> dragFrom = at(o); dragOver = dragFrom }, onDragEnd = { val f = dragFrom; val t = dragOver; dragFrom = null; dragOver = null; if (f != null && t != null) onDrag(f, t) },
            onDragCancel = { dragFrom = null; dragOver = null }) { ch, _ -> dragOver = at(ch.position) } }) {
        for (r in 0 until rows) Row(Modifier.fillMaxWidth()) {
            for (c in 0 until cols) {
                val i = r * cols + c
                Column(Modifier.weight(1f).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (i < items.size) {
                        val p = items[i]; val b = thumbs[p.source to p.page]; val on = i in picked
                        val edge = if (on || dragOver == i && dragFrom != null) MaterialTheme.colorScheme.primary else Handy.palette.border
                        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(8.dp)).border(if (on) 3.dp else 1.dp, edge, RoundedCornerShape(8.dp))
                            .clickable(onClickLabel = I18n.t(if (on) "Tick none" else "Page")) { onTick(i) }.testTag("pdfpages-page-$i"), contentAlignment = Alignment.Center) {
                            if (b != null) Image(remember(b) { b.asImageBitmap() }, "${I18n.t("Page")} ${i + 1}", Modifier.padding(6.dp).rotate(p.turn.toFloat()))
                            if (on) Text("✓", Modifier.align(Alignment.TopEnd).padding(6.dp), color = MaterialTheme.colorScheme.primary, fontSize = 16.sp)
                        }
                        Text("${i + 1}" + if (PdfPages.moved(items, i)) "  (" + I18n.t("was page") + " ${p.page + 1}" + (if (p.turn != 0) " · ${p.turn}°" else "") + ")" else "",
                            fontSize = 11.sp, color = Handy.palette.textSecondary, maxLines = 1, modifier = Modifier.testTag("pdfpages-was-$i"))
                    }
                }
            }
        }
    }
}

@Composable
private fun Ctl(symbol: String, label: String, onClick: () -> Unit) {
    Text(symbol, fontSize = 18.sp, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(44.dp).clickable(onClickLabel = I18n.t(label), onClick = onClick).padding(top = 10.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}
