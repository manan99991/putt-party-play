package com.handytools.app.tools.power

import android.graphics.Bitmap
import android.net.Uri
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.handytools.app.Limits
import com.handytools.app.Permissions
import com.handytools.app.Usage
import com.handytools.app.tools.Share
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HandyHaptics
import com.handytools.app.ui.HandyTokens
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.PreviewBox
import com.handytools.app.ui.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

// ------------------------------------------------------------------------------------------------
// Documents — Scan / Sign & fill / Merge & split / Word Finder. State is hoisted here so switching
// tabs never loses the pages, signature or picked files (the prototype keeps every panel alive).
// ------------------------------------------------------------------------------------------------

internal class DocScanState {
    val pages = mutableStateListOf<DocScanPage>()
    var current by mutableIntStateOf(-1)
    var filter by mutableStateOf(DocScanFilter.COLOR)
    var watermark by mutableStateOf("")
    var splitOn by mutableStateOf(false)
    var splitSpec by mutableStateOf("")
    var status by mutableStateOf<String?>(null)
    var working by mutableStateOf(false)
    // Size-limit export: keep it under an email/portal limit, text layer kept.
    var sizeLimitOn by mutableStateOf(false)
    var sizeLimitBytes by mutableStateOf(5_000_000L)
    // Reminder from a scanned bill.
    var billBusy by mutableStateOf(false)
    var billFound by mutableStateOf<BillDue.Found?>(null)
    var billSet by mutableStateOf(false)
    var billStatus by mutableStateOf<String?>(null)
    // The scan left halfway last time, and the page just taken out.
    var waiting by mutableStateOf<ScanDraft.Waiting?>(null)
    var removed by mutableStateOf<Pair<Int, DocScanPage>?>(null)
    // The page whose edges are being put right by hand, with where they start.
    var edges by mutableStateOf<Pair<Int, List<PaperEdges.P>>?>(null)
}

internal class DocSignState {
    var uri by mutableStateOf<Uri?>(null)
    var isPdf by mutableStateOf(false)
    var pageCount by mutableIntStateOf(0)
    var pageIndex by mutableIntStateOf(0)
    var page by mutableStateOf<Bitmap?>(null)
    val items = mutableStateMapOf<Int, List<SignPlaced>>()
    val strokes = mutableStateListOf<List<Offset>>()
    var pending by mutableStateOf<SignPlaced?>(null)
    var name by mutableStateOf("")
    var status by mutableStateOf<String?>(null)
    var loading by mutableStateOf(false)
}

@Composable
fun DocumentsToolScreen() {
    var tab by remember { mutableIntStateOf(0) }
    val scan = remember { DocScanState() }
    val sign = remember { DocSignState() }
    val merge = remember { DocMergeState() }
    val finder = remember { DocFinderState() }
    PowerToolPage("documents", listOf("Scan", "Sign & fill", com.handytools.app.I18n.t("Merge & split"), com.handytools.app.I18n.t("Word Finder")), tab, { tab = it }) {
        when (tab) {
            0 -> DocScanPanel(scan)
            1 -> DocSignPanel(sign)
            2 -> DocMergePanel(merge)
            else -> DocFinderPanel(finder)
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Scan
// ------------------------------------------------------------------------------------------------

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun DocScanPanel(st: DocScanState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasRoom = Usage.hasRoom(ctx, "scan", Limits.FREE_SCAN_PAGES)

    /** [cut]: photos from the library are cut to their paper; the camera scanner has done that already. */
    fun addPages(uris: List<Uri>, cut: Boolean = false) {
        if (uris.isEmpty()) return
        st.working = true
        scope.launch {
            val bitmaps = withContext(Dispatchers.IO) { uris.mapNotNull { DocEngine.loadBitmap(ctx, it, 1600, lowMem = true) } }
            val made = withContext(Dispatchers.Default) { bitmaps.map { b -> (if (cut) PaperEdges.flat(b) else null)?.let { DocScanPage(it, whole = b) } ?: DocScanPage(b) } }
            st.pages += made
            if (bitmaps.isNotEmpty()) st.current = st.pages.lastIndex
            st.status = if (bitmaps.isEmpty()) "Couldn't read that image — try another." else com.handytools.app.I18n.f("Page %@ added", st.pages.size)
            st.working = false
        }
    }

    val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val result = GmsDocumentScanningResult.fromActivityResultIntent(res.data)
        addPages(result?.pages?.map { it.imageUri } ?: emptyList())
    }
    val libraryPicker = com.handytools.app.tools.rememberManyPhotos(10) { addPages(it, cut = true) }
    // A PDF opened as pages: to add to a scan, turn round, or run under a size limit.
    val pdfPicker = com.handytools.app.tools.rememberManyFiles(setOf(com.handytools.app.tools.builder.Kind.PDF)) { uris ->
        st.working = true
        scope.launch {
            val room = 20
            val (got, more) = withContext(Dispatchers.IO) {
                val out = ArrayList<DocScanPage>(); var all = 0
                for (u in uris) { val f = com.handytools.app.tools.pdf.PdfCore.copyDrawn(ctx, u) ?: continue; val n = com.handytools.app.tools.pdf.PdfCore.pageCount(f); all += n
                    for (i in 0 until n) if (out.size < room) com.handytools.app.tools.pdf.PdfCore.render(f, i, 1240)?.let { b -> out += DocScanPage(b.copy(Bitmap.Config.RGB_565, false)); b.recycle() } }
                out to (all - out.size)
            }
            st.pages += got; if (got.isNotEmpty()) st.current = st.pages.lastIndex
            st.status = if (got.isEmpty()) "That PDF couldn't be opened. It may be damaged or locked with a password." else if (more > 0) com.handytools.app.I18n.f("The first %@ pages are here. For a longer PDF, use Organize Pages.", got.size) else null
            st.working = false
        }
    }
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) st.billFound?.let { f -> BillReminder.schedule(ctx, f.date, f.amount); st.billSet = true; st.billStatus = com.handytools.app.I18n.t("Reminder set — we'll nudge you the day before.") }
        else st.billStatus = com.handytools.app.I18n.t("Turn on notifications for Tenzy in Settings to get the reminder.")
    }

    fun scan() {
        val activity = DocEngine.findActivity(ctx)
        if (activity == null) { libraryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)); return }
        // The Play-services scanner can throw synchronously (not just fail its task) on devices where
        // the module is missing or stale — that escaped the failure listener and crashed the tool. Wrap
        // the whole entry so any throw falls back to the Library picker instead of taking down the app.
        try {
            val options = GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setPageLimit(10)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .build()
            GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
                .addOnSuccessListener { sender ->
                    try { scanLauncher.launch(IntentSenderRequest.Builder(sender).build()) }
                    catch (_: Throwable) {
                        st.status = "The camera scanner isn't available on this phone — pick a photo from Library instead."
                        libraryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                }
                .addOnFailureListener {
                    st.status = "The camera scanner isn't available on this phone — pick a photo from Library instead."
                    libraryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
        } catch (_: Throwable) {
            st.status = "The camera scanner isn't available on this phone — pick a photo from Library instead."
            libraryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }

    val page = st.pages.getOrNull(st.current)
    val shown by produceState<Bitmap?>(null, page, st.filter, page?.rotation) {
        value = if (page == null) null else withContext(Dispatchers.Default) { DocEngine.process(page.source, page.rotation, st.filter) }
    }

    // What's scanned is kept as it grows, so leaving this page or a phone call doesn't lose it.
    LaunchedEffect(Unit) { if (st.pages.isEmpty() && !st.working) { val w = withContext(Dispatchers.IO) { ScanDraft.waiting(ctx) }; if (st.pages.isEmpty()) st.waiting = w } }
    val now = st.pages.map { it.id + "/" + it.rotation } + st.filter.name
    LaunchedEffect(now) { if (st.pages.isNotEmpty()) { st.waiting = null; ScanDraft.keep(ctx, st.pages.toList(), st.filter) } }

    st.waiting?.takeIf { st.pages.isEmpty() }?.let { w ->
        HCard(Modifier.fillMaxWidth().testTag("scan-resume"), onClick = {
            if (!st.working) { st.working = true
            scope.launch {
                val was = withContext(Dispatchers.IO) { ScanDraft.load(ctx) }
                st.working = false; st.waiting = null
                if (was == null) st.status = "Couldn't open that scan again."
                else if (st.pages.isEmpty()) { st.filter = was.filter; st.pages.addAll(was.pages); st.current = 0; st.status = null }
            } }
        }) {
            Column(Modifier.padding(14.dp)) {
                Text(com.handytools.app.I18n.t("Go on with your last scan"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Text("${w.pages} " + com.handytools.app.I18n.t(if (w.pages == 1) "page" else "pages") + " · " +
                    java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(w.saved)),
                    style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            }
        }
        Spacer(Modifier.height(10.dp))
    }

    // Preview-first: the current page, big.
    val fixing = st.edges?.takeIf { it.first == st.current && page != null }
    if (fixing != null && page != null) PageCorners(page.whole ?: page.source, fixing.second) { c ->
        val i = fixing.first; val from = page.whole ?: page.source; st.edges = null
        if (c != null) scope.launch {
            val flat = withContext(Dispatchers.Default) { PaperEdges.cut(from, c) }
            if (flat != null && i in st.pages.indices) st.pages[i] = DocScanPage(flat, page.rotation, whole = from) else st.status = "Couldn't cut that page. Move the corners a little and try again."
        }
    } else if (page == null) {
        PreviewBox(minHeight = 190.dp) {
            Text(com.handytools.app.I18n.t("Scan a page — edges are found automatically."), color = Handy.palette.textSecondary,
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(24.dp))
        }
    } else {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
            val bmp = shown
            if (bmp != null) Image(bmp.asImageBitmap(), "Page ${st.current + 1}", Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height), contentScale = ContentScale.Fit)
            else Box(Modifier.fillMaxWidth().height(220.dp))
        }
    }

    // Page strip.
    if (st.pages.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        // Every page in sight, on as many lines as it takes.
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("scan-pages")) {
            st.pages.forEachIndexed { i, p ->
                val thumb = remember(p) { DocEngine.thumbnail(p.source) }
                Box(
                    Modifier.size(56.dp, 74.dp).clip(RoundedCornerShape(8.dp))
                        .border(if (i == st.current) 2.dp else 1.dp, if (i == st.current) HandyColors.Accent else Handy.palette.border, RoundedCornerShape(8.dp))
                        .background(Color.White)
                        .pointerInput(i) { detectTapGestures { st.current = i } },
                    contentAlignment = Alignment.Center
                ) { Image(thumb.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HPrimaryButton(if (st.pages.isEmpty()) "Scan page" else "Add page", Modifier.weight(1f), enabled = !st.working, icon = Icons.Outlined.DocumentScanner) { scan() }
        HSecondaryButton("Library", Modifier.weight(1f), enabled = !st.working) {
            libraryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        HSecondaryButton("PDF", Modifier.weight(0.7f).testTag("scan-pdf"), enabled = !st.working) { pdfPicker.launch(arrayOf("application/pdf")) }
    }

    Spacer(Modifier.height(10.dp))
    com.handytools.app.ui.ChipRow {
        DocScanFilter.values().forEach { f -> HChip(f.label, st.filter == f) { st.filter = f } }
        HChip("↻ Rotate", false) {
            val i = st.current
            if (i in st.pages.indices) { val p = st.pages[i]; st.pages[i] = DocScanPage(p.source, (p.rotation + 90) % 360, p.id, p.whole) }
            else st.status = "Scan or pick a page first."
        }
        if (page != null) HChip("Fix the edges", fixing != null) {
            val i = st.current
            if (fixing != null) st.edges = null else scope.launch {
                val from = page.whole ?: page.source
                val c = withContext(Dispatchers.Default) { PaperEdges.corners(from) } ?: listOf(PaperEdges.P(.08f, .08f), PaperEdges.P(.92f, .08f), PaperEdges.P(.92f, .92f), PaperEdges.P(.08f, .92f))
                st.edges = i to c
            }
        }
        st.pages.getOrNull(st.current)?.whole?.let { w -> HChip("Use the whole photo", false) { val i = st.current; val p = st.pages[i]; st.pages[i] = DocScanPage(w, p.rotation) } }
        if (st.pages.size > 1) {
            HChip("◀ Move", false) {
                val i = st.current
                if (i in 1..st.pages.lastIndex) { val p = st.pages.removeAt(i); st.pages.add(i - 1, p); st.current = i - 1; st.status = com.handytools.app.I18n.f("Page moved to %@", i) }
            }
            HChip("Move ▶", false) {
                val i = st.current
                if (i in 0 until st.pages.lastIndex) { val p = st.pages.removeAt(i); st.pages.add(i + 1, p); st.current = i + 1; st.status = com.handytools.app.I18n.f("Page moved to %@", i + 2) }
            }
        }
        HChip("Remove page", false) {
            val i = st.current
            if (i in st.pages.indices) { st.removed = i to st.pages.removeAt(i); st.current = minOf(i, st.pages.lastIndex); st.status = "Page removed" }
            else st.status = "Nothing to remove yet."
        }
        st.removed?.let { (at, p) ->
            HChip("Put the page back", false) { val i = minOf(at, st.pages.size); st.pages.add(i, p); st.current = i; st.removed = null; st.status = null }
        }
    }

    Spacer(Modifier.height(12.dp))
    OutlinedTextField(
        value = st.watermark, onValueChange = { st.watermark = it }, singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(com.handytools.app.I18n.t("Watermark for a copy (optional)")) },
        placeholder = { Text(com.handytools.app.I18n.t("e.g. For Acme Bank only")) }
    )
    Spacer(Modifier.height(10.dp))
    com.handytools.app.ui.ChipRow {
        HChip(if (st.splitOn) "Split: on" else "Split into separate PDFs", st.splitOn) { st.splitOn = !st.splitOn; if (st.splitOn) st.sizeLimitOn = false }
    }
    if (st.splitOn) {
        OutlinedTextField(
            value = st.splitSpec, onValueChange = { st.splitSpec = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            label = { Text(com.handytools.app.I18n.t("Parts, e.g. 1-2, 3, 4-")) },
            placeholder = { Text(com.handytools.app.I18n.t("blank = one PDF per page")) }
        )
    }

    // Keep it under a size limit — the text layer is kept; only the page pictures shrink to fit.
    Spacer(Modifier.height(10.dp))
    com.handytools.app.ui.ChipRow {
        HChip(if (st.sizeLimitOn) "Size limit: on" else "Keep it under a size limit", st.sizeLimitOn) { st.sizeLimitOn = !st.sizeLimitOn; if (st.sizeLimitOn) st.splitOn = false }
    }
    if (st.sizeLimitOn) {
        val limits = listOf(25_000_000L to "25 MB", 10_000_000L to "10 MB", 5_000_000L to "5 MB", 2_000_000L to "2 MB", 1_000_000L to "1 MB")
        com.handytools.app.ui.ChipRow {
            limits.forEach { (b, lbl) -> HChip(lbl, st.sizeLimitBytes == b) { st.sizeLimitBytes = b } }
        }
        NoteText(com.handytools.app.I18n.t("The searchable text stays — only the page pictures shrink to fit. If it can't reach the size, you get the smallest we can make it and a note why."))
    }

    Spacer(Modifier.height(12.dp))
    val n = st.pages.size
    HPrimaryButton(
        if (st.working) "Working…" else if (n == 0) "Export PDF (searchable)"
        else if (st.splitOn) com.handytools.app.I18n.f("Split & export · pages: %@", n)
        else if (st.sizeLimitOn) com.handytools.app.I18n.f("Export under %@ · pages: %@", DocEngine.prettySize(st.sizeLimitBytes), n)
        else if (n == 1) com.handytools.app.I18n.t("Export PDF (1 page, searchable)") else com.handytools.app.I18n.f("Export PDF (%@ pages, searchable)", n),
        enabled = n > 0 && !st.working && hasRoom
    ) {
        st.working = true; st.status = "Recognizing text…"
        scope.launch {
            if (st.sizeLimitOn) {
                val r = withContext(Dispatchers.Default) { DocEngine.exportSearchablePdfUnderBytes(ctx, st.pages.toList(), st.filter, st.sizeLimitBytes, st.watermark.ifBlank { null }) }
                st.working = false
                if (r == null) { st.status = "Couldn't write the PDF. Try again, or remove a page."; return@launch }
                val (file, fits) = r
                Usage.use(ctx, "scan", Limits.FREE_SCAN_PAGES)
                st.status = if (fits) com.handytools.app.I18n.f("PDF exported · %@ (under %@)", DocEngine.prettySize(file.length()), DocEngine.prettySize(st.sizeLimitBytes))
                    else com.handytools.app.I18n.f("Smallest we could make it · %@. To get under %@, split it or use fewer pages.", DocEngine.prettySize(file.length()), DocEngine.prettySize(st.sizeLimitBytes))
                HandyHaptics.success(ctx)
                com.handytools.app.tools.LookFirst.show(file, "application/pdf")
                return@launch
            }
            val file = withContext(Dispatchers.Default) { DocEngine.exportSearchablePdf(ctx, st.pages.toList(), st.filter, st.watermark.ifBlank { null }) }
            if (file == null) { st.working = false; st.status = "Couldn't write the PDF. Try again, or remove a page."; return@launch }
            if (st.splitOn) {
                // Split the finished searchable PDF into parts (text layer kept) — one PDF per comma part.
                val parts = DocEngine.splitParts(st.splitSpec, st.pages.size)
                val files = withContext(Dispatchers.IO) {
                    parts.mapIndexedNotNull { idx, idxs ->
                        val out = com.handytools.app.tools.pdf.PdfCore.out(ctx, "Scan part ${idx + 1}.pdf")
                        val items = idxs.map { com.handytools.app.tools.pdf.PageItem(0, it) }
                        if (com.handytools.app.tools.pdf.PdfPages.build(ctx, listOf(file), items, out)) out else null
                    }
                }
                st.working = false
                if (files.isNotEmpty()) {
                    Usage.use(ctx, "scan", Limits.FREE_SCAN_PAGES)
                    st.status = com.handytools.app.I18n.f("Split into PDFs: %@", files.size)
                    HandyHaptics.success(ctx)
                    com.handytools.app.tools.LookFirst.show(files, "application/pdf")
                } else st.status = "Couldn't split the PDF. Try a different range."
            } else {
                st.working = false
                Usage.use(ctx, "scan", Limits.FREE_SCAN_PAGES)
                st.status = "PDF exported · ${DocEngine.prettySize(file.length())}"
                HandyHaptics.success(ctx)
                com.handytools.app.tools.LookFirst.show(file, "application/pdf")
            }
        }
    }
    if (n > 0) com.handytools.app.ui.HTextButton("Pages as JPGs instead", Modifier.fillMaxWidth().testTag("scan-jpgs")) {
        if (!st.working && hasRoom) { st.working = true; st.status = null
            scope.launch {
                val files = withContext(Dispatchers.Default) { st.pages.toList().mapIndexedNotNull { i, p -> runCatching {
                    com.handytools.app.tools.pdf.PdfCore.out(ctx, "Scan page ${i + 1}.jpg").also { f -> DocEngine.process(p.source, p.rotation, st.filter).let { b -> f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) } } }
                }.getOrNull() } }
                st.working = false
                if (files.isEmpty()) st.status = "Couldn't make the pictures. Try again, or remove a page." else { Usage.use(ctx, "scan", Limits.FREE_SCAN_PAGES); com.handytools.app.tools.LookFirst.show(files, "image/jpeg") }
            } }
    }
    if (!hasRoom) Text(com.handytools.app.I18n.f("You've used today's %@ free exports. Go Pro for unlimited.", Limits.FREE_SCAN_PAGES),
        style = MaterialTheme.typography.bodySmall, color = HandyColors.Accent, modifier = Modifier.padding(top = 8.dp))
    st.status?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp)) }

    // Reminder from a scanned bill: read the due date off the page and set a one-shot reminder.
    if (st.pages.isNotEmpty()) {
        Spacer(Modifier.height(14.dp))
        com.handytools.app.ui.HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(com.handytools.app.I18n.t("Is this a bill?"), style = MaterialTheme.typography.titleSmall)
                val found = st.billFound
                if (found == null) {
                    Text(com.handytools.app.I18n.t("Find the due date on the page and I'll remind you the day before."),
                        style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                    HSecondaryButton(if (st.billBusy) "Reading…" else "Find a due date", Modifier.fillMaxWidth().testTag("scan-bill-find"), enabled = !st.billBusy) {
                        st.billBusy = true; st.billStatus = null
                        scope.launch {
                            val f = withContext(Dispatchers.Default) { BillDue.scan(ctx, st.pages.toList(), st.filter) }
                            st.billBusy = false; st.billFound = f
                            st.billStatus = if (f == null) com.handytools.app.I18n.t("No due date found on these pages.") else null
                        }
                    }
                } else {
                    val dateText = found.date.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy"))
                    Text(com.handytools.app.I18n.t("Due") + ": " + dateText + (found.amount?.let { "  ·  $it" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("scan-bill-due"))
                    if (!st.billSet) HPrimaryButton("Remind me the day before", Modifier.fillMaxWidth().testTag("scan-bill-set")) {
                        if (Build.VERSION.SDK_INT >= 33 && !Permissions.canPostNotifications(ctx)) askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else { BillReminder.schedule(ctx, found.date, found.amount); st.billSet = true; st.billStatus = com.handytools.app.I18n.t("Reminder set — we'll nudge you the day before."); HandyHaptics.success(ctx) }
                    }
                    HSecondaryButton("Test run", Modifier.fillMaxWidth().testTag("scan-bill-test")) {
                        val (title, body) = BillReminder.words(found.date, found.amount)
                        BillReminder.post(ctx, title, body, test = true)
                    }
                }
                st.billStatus?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = HandyColors.Accent, modifier = Modifier.testTag("scan-bill-status")) }
            }
        }
    }

    NoteText(com.handytools.app.I18n.t("Edge detection and the text layer run on the phone. The PDF is searchable — the recognized text sits invisibly under each page."))
}

// ------------------------------------------------------------------------------------------------
// Sign & fill
// ------------------------------------------------------------------------------------------------

@Composable
internal fun DocSignPanel(st: DocSignState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val ink = Color(0xFF14148A)
    val hasRoom = Usage.hasRoom(ctx, "sign", Limits.FREE_SIGN_PER_DAY)

    fun loadPage(index: Int) {
        val uri = st.uri ?: return
        st.loading = true
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { DocEngine.loadPage(ctx, uri, st.isPdf, index) }
            st.page = bmp; st.pageIndex = index; st.loading = false
            if (bmp == null) st.status = "Couldn't open that file. Try a PDF or an image."
        }
    }

    val picker = com.handytools.app.tools.rememberLineFiles(setOf(com.handytools.app.tools.builder.Kind.PDF, com.handytools.app.tools.builder.Kind.IMAGE), busy = { st.loading }) { uri ->
        if (uri == null) return@rememberLineFiles
        st.loading = true; st.status = null; st.items.clear(); st.pending = null; st.page = null
        scope.launch {
            val info = withContext(Dispatchers.IO) {
                val pdf = DocEngine.isPdf(ctx, uri)
                Pair(pdf, if (pdf) DocEngine.pdfPageCount(ctx, uri) else 1)
            }
            st.uri = uri; st.isPdf = info.first; st.pageCount = info.second
            loadPage(0)
        }
    }

    val page = st.page
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var dragId by remember { mutableStateOf<Long?>(null) }
    val pageItems = st.items[st.pageIndex] ?: emptyList()

    fun rectOf(p: SignPlaced, w: Int, h: Int): FloatArray {
        val sig = p.bitmap
        return if (p.isSignature && sig != null) {
            val pw = p.w * w; val ph = pw * sig.height / sig.width
            floatArrayOf(p.cx * w - pw / 2, p.cy * h - ph / 2, p.cx * w + pw / 2, p.cy * h + ph / 2)
        } else {
            val fh = p.textFrac * h; val fw = fh * 0.55f * p.text.length + fh
            floatArrayOf(p.cx * w - fw / 2, p.cy * h - fh * 0.8f, p.cx * w + fw / 2, p.cy * h + fh * 0.8f)
        }
    }

    // Preview-first: the page with everything placed on it.
    if (page == null) {
        PreviewBox(minHeight = 200.dp) {
            Text(
                if (st.loading) com.handytools.app.I18n.t("Opening…") else com.handytools.app.I18n.t("Pick a PDF or a photo of a form, then sign and fill it right here."),
                color = Handy.palette.textSecondary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(24.dp)
            )
        }
    } else {
        Box(
            Modifier.fillMaxWidth().aspectRatio(page.width.toFloat() / page.height).clip(RoundedCornerShape(12.dp))
                .background(Color.White).clipToBounds().onSizeChanged { boxSize = it }
                .pointerInput(st.pageIndex, pageItems.size) {
                    detectDragGestures(
                        onDragStart = { o ->
                            dragId = (st.items[st.pageIndex] ?: emptyList()).lastOrNull { p ->
                                val r = rectOf(p, size.width, size.height); o.x >= r[0] && o.x <= r[2] && o.y >= r[1] && o.y <= r[3]
                            }?.id
                        },
                        onDrag = { change, delta ->
                            val id = dragId ?: return@detectDragGestures
                            change.consume()
                            val list = st.items[st.pageIndex] ?: return@detectDragGestures
                            st.items[st.pageIndex] = list.map { if (it.id == id) it.copy(cx = (it.cx + delta.x / size.width).coerceIn(0f, 1f), cy = (it.cy + delta.y / size.height).coerceIn(0f, 1f)) else it }
                        },
                        onDragEnd = { dragId = null }, onDragCancel = { dragId = null }
                    )
                }
                .pointerInput(st.pending) {
                    detectTapGestures { o ->
                        val p = st.pending ?: return@detectTapGestures
                        val placed = p.copy(id = System.currentTimeMillis(), cx = o.x / size.width, cy = o.y / size.height)
                        st.items[st.pageIndex] = (st.items[st.pageIndex] ?: emptyList()) + placed
                        st.pending = null
                        st.status = if (p.isSignature) "Signature placed — drag it to adjust." else com.handytools.app.I18n.f("“%@” placed — drag to adjust.", p.text)
                        HandyHaptics.light(ctx)
                    }
                }
        ) {
            Image(page.asImageBitmap(), "Document", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            val bw = boxSize.width; val bh = boxSize.height
            if (bw > 0 && bh > 0) pageItems.forEach { p ->
                val sig = p.bitmap
                if (p.isSignature && sig != null) {
                    val w = p.w * bw; val h = w * sig.height / sig.width
                    Image(
                        sig.asImageBitmap(), null,
                        Modifier.offset { IntOffset((p.cx * bw - w / 2).roundToInt(), (p.cy * bh - h / 2).roundToInt()) }
                            .size(with(density) { w.toDp() }, with(density) { h.toDp() })
                    )
                } else if (!p.isSignature) {
                    val fh = p.textFrac * bh
                    val style = TextStyle(fontSize = with(density) { fh.toSp() }, color = ink)
                    val measured = measurer.measure(p.text, style, maxLines = 1, softWrap = false).size
                    Text(
                        p.text, style = style, maxLines = 1, softWrap = false,
                        modifier = Modifier.offset { IntOffset((p.cx * bw - measured.width / 2f).roundToInt(), (p.cy * bh - measured.height / 2f).roundToInt()) }
                    )
                }
            }
        }
        if (st.pageCount > 1) {
            Spacer(Modifier.height(8.dp))
            com.handytools.app.ui.ChipRow {
                for (i in 0 until minOf(st.pageCount, 60)) HChip("Page ${i + 1}", st.pageIndex == i) { if (!st.loading) loadPage(i) }
            }
        }
    }

    Spacer(Modifier.height(10.dp))
    if (page == null) {
        HPrimaryButton(if (st.loading) com.handytools.app.I18n.t("Opening…") else "Choose a PDF or photo", enabled = !st.loading) { picker.launch(arrayOf("application/pdf", "image/*")) }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HSecondaryButton("Change file", Modifier.weight(1f)) { picker.launch(arrayOf("application/pdf", "image/*")) }
            HSecondaryButton("Undo last", Modifier.weight(1f), enabled = pageItems.isNotEmpty()) {
                st.items[st.pageIndex] = pageItems.dropLast(1); HandyHaptics.light(ctx)
            }
        }
    }
    st.pending?.let {
        Text(
            if (it.isSignature) com.handytools.app.I18n.t("Now tap the page where the signature goes.") else com.handytools.app.I18n.f("Now tap the page where “%@” goes.", it.text),
            color = HandyColors.Accent, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp)
        )
    }

    // Signature pad.
    SectionLabel("Draw your signature")
    var padSize by remember { mutableStateOf(IntSize.Zero) }
    var currentStroke by remember { mutableStateOf<List<Offset>?>(null) }
    Box(
        Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(12.dp)).background(Color.White)
            .border(1.dp, Handy.palette.border, RoundedCornerShape(12.dp)).onSizeChanged { padSize = it }
    ) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { currentStroke = listOf(it) },
                    onDrag = { change, _ -> change.consume(); currentStroke = (currentStroke ?: emptyList()) + change.position },
                    onDragEnd = { currentStroke?.let { if (it.isNotEmpty()) st.strokes.add(it) }; currentStroke = null },
                    onDragCancel = { currentStroke = null }
                )
            }
        ) {
            (st.strokes + listOfNotNull(currentStroke)).forEach { s ->
                if (s.size > 1) {
                    val path = Path()
                    path.moveTo(s[0].x, s[0].y)
                    for (i in 1 until s.size) path.lineTo(s[i].x, s[i].y)
                    drawPath(path, ink, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                } else if (s.size == 1) drawCircle(ink, 2.dp.toPx(), s[0])
            }
        }
        if (st.strokes.isEmpty() && currentStroke == null) Text(com.handytools.app.I18n.t("Sign here with your finger"), color = Handy.palette.textSecondary,
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.align(Alignment.Center))
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HSecondaryButton("Clear", Modifier.weight(1f), enabled = st.strokes.isNotEmpty()) { st.strokes.clear() }
        HPrimaryButton("Place signature", Modifier.weight(1f), enabled = page != null) {
            if (st.strokes.isEmpty()) { st.status = "Draw a signature first."; return@HPrimaryButton }
            val bmp = signatureBitmap(st.strokes.toList(), padSize.width, padSize.height, with(density) { 4.dp.toPx() })
            if (bmp == null) { st.status = "Draw a signature first."; return@HPrimaryButton }
            st.pending = SignPlaced(0L, true, 0.5f, 0.5f, 0.32f, 0f, "", bmp)
            st.status = null
        }
    }
    if (page == null) Text(com.handytools.app.I18n.t("Choose a document above to place it."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 6.dp))

    // Fill fields.
    SectionLabel("Fill fields")
    OutlinedTextField(st.name, { st.name = it }, label = { Text(com.handytools.app.I18n.t("Your name (for Name / Initials)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(8.dp))
    fun field(text: String) {
        if (page == null) { st.status = "Choose a document first."; return }
        st.pending = SignPlaced(0L, false, 0.5f, 0.5f, 0f, 0.022f, text, null); st.status = null
    }
    val pendingText = st.pending?.takeIf { !it.isSignature }?.text
    com.handytools.app.ui.ChipRow {
        HChip("Name", pendingText != null && pendingText == st.name.trim() && st.name.isNotBlank()) {
            if (st.name.isBlank()) st.status = "Type your name above first." else field(st.name.trim())
        }
        val today = remember { SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date()) }
        HChip("Date", pendingText == today) { field(today) }
        val initials = st.name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString("") { it.first().uppercase() }
        HChip("Initials", pendingText != null && initials.isNotEmpty() && pendingText == initials) {
            if (initials.isEmpty()) st.status = "Type your name above first." else field(initials)
        }
        HChip("Checkbox ✓", pendingText == "✓") { field("✓") }
    }

    Spacer(Modifier.height(14.dp))
    val total = st.items.values.sumOf { it.size }
    HPrimaryButton(if (st.loading) "Working…" else "Export signed PDF", enabled = page != null && !st.loading && hasRoom, icon = Icons.Outlined.Edit) {
        val uri = st.uri ?: return@HPrimaryButton
        if (total == 0) { st.status = "Place a signature or a field first — then export."; return@HPrimaryButton }
        st.loading = true; st.status = "Flattening…"
        scope.launch {
            val file = withContext(Dispatchers.IO) { DocEngine.exportSigned(ctx, uri, st.isPdf, st.pageCount, st.items.toMap()) }
            st.loading = false
            if (file != null) {
                Usage.use(ctx, "sign", Limits.FREE_SIGN_PER_DAY)
                st.status = com.handytools.app.I18n.f("Signed PDF exported · %@", DocEngine.prettySize(file.length()))
                HandyHaptics.success(ctx)
                com.handytools.app.tools.LookFirst.show(file, "application/pdf")
            } else st.status = "Couldn't save the PDF. Please try again."
        }
    }
    if (!hasRoom) Text(com.handytools.app.I18n.f("You've used today's %@ free signed exports. Go Pro for unlimited.", Limits.FREE_SIGN_PER_DAY),
        style = MaterialTheme.typography.bodySmall, color = HandyColors.Accent, modifier = Modifier.padding(top = 8.dp))
    st.status?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp)) }
    NoteText(com.handytools.app.I18n.t("The signed copy is flattened on the phone and never uploaded. Tap a placed item and drag to move it."))
}

/** Rasterise the pad strokes into a transparent bitmap cropped to the ink. */
private fun signatureBitmap(strokes: List<List<Offset>>, w: Int, h: Int, strokePx: Float): Bitmap? {
    if (strokes.isEmpty() || w <= 0 || h <= 0) return null
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF14148A.toInt(); style = android.graphics.Paint.Style.STROKE
        strokeWidth = strokePx; strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND
    }
    var minX = w.toFloat(); var minY = h.toFloat(); var maxX = 0f; var maxY = 0f
    strokes.forEach { s ->
        val path = android.graphics.Path()
        s.forEachIndexed { i, o ->
            if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
            minX = minOf(minX, o.x); minY = minOf(minY, o.y); maxX = maxOf(maxX, o.x); maxY = maxOf(maxY, o.y)
        }
        if (s.size == 1) c.drawCircle(s[0].x, s[0].y, strokePx / 2, paint.apply { style = android.graphics.Paint.Style.FILL })
        else c.drawPath(path, paint.apply { style = android.graphics.Paint.Style.STROKE })
    }
    if (maxX <= minX || maxY <= minY) return null
    val pad = strokePx * 2
    val l = (minX - pad).toInt().coerceIn(0, w - 1)
    val t = (minY - pad).toInt().coerceIn(0, h - 1)
    val r = (maxX + pad).toInt().coerceIn(l + 1, w)
    val b = (maxY + pad).toInt().coerceIn(t + 1, h)
    return Bitmap.createBitmap(bmp, l, t, r - l, b - t)
}
