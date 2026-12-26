package com.handytools.app.tools.power

import android.content.Intent
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.filled.CheckCircle
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.Dataset
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HandyTokens
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Universal File Viewer — "open anything". Hand it any file (from the picker, a share, or the
 * system "Open with" chooser) and it identifies the real type by content and reads it on-device:
 * images, PDFs, text/JSON/XML/CSV, zip-family archives (browse + peek inside), SQLite databases,
 * APKs, audio/video, and a hex/strings view for anything unknown. Nothing is uploaded.
 */
@Composable
fun FileViewerToolScreen(initialUri: Uri? = null) {
    val ctx = LocalContext.current
    val openTool = com.handytools.app.LocalOpenTool.current
    var uri by remember { mutableStateOf(initialUri) }
    var meta by remember { mutableStateOf<FileViewer.Meta?>(null) }
    var loading by remember { mutableStateOf(false) }

    // Pick one OR several files, then hand them to the file-options page — Open first, then every tool for that kind.
    // This is why a video now plays in-app smoothly (software decode, no 4 GB "converting" wait) with the full video
    // tools, exactly as a shared-in video does: every way in lands on the same FileOptionsScreen. If there's nowhere
    // to route (no nav host), fall back to showing the first file inline here.
    fun take(picked: List<Uri>) {
        if (picked.isNotEmpty()) {
            // One file with no tools of its own (a sheet, a letter, a zip): it opens here at once. A photo, a video, a PDF or a sound gets its page.
            val only = picked.singleOrNull()?.takeIf { com.handytools.app.tools.builder.kindOf(com.handytools.app.tools.power.FileArrivals.mimeOf(ctx, it), false).let { k -> k == null || k == com.handytools.app.tools.builder.Kind.TEXT } }
            if (only != null) { uri = only; meta = null }
            else if (openTool != null) { com.handytools.app.tools.power.FileArrivals.give(picked); openTool("fileoptions") }
            else { uri = picked.first(); meta = null }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { picked -> take(picked.orEmpty()) }
    // A file handed over from another page opens here too.
    LaunchedEffect(Unit) { take(com.handytools.app.tools.ToolInbox.take(emptySet())) }

    LaunchedEffect(uri) {
        val u = uri ?: return@LaunchedEffect
        loading = true
        meta = withContext(Dispatchers.IO) { runCatching { FileViewer.probe(ctx, u) }.getOrNull() }
        loading = false
    }

    PowerToolPage("fileviewer") {
        HPrimaryButton("Open a file", icon = Icons.Outlined.Folder) { picker.launch(arrayOf("*/*")) }
        NoteText(com.handytools.app.I18n.t("Everything is read on your phone — nothing is uploaded. Tenzy also appears in other apps' “Open with” list, so you can send a file straight here."))

        val u = uri
        val m = meta
        if (loading) {
            Box(Modifier.fillMaxWidth().padding(top = HandyTokens.Space24), contentAlignment = Alignment.Center) { com.handytools.app.ui.Coming() }
        } else if (u != null && m != null) {
            Spacer(Modifier.height(HandyTokens.Space12))
            FileShown(u, m)
        }
    }
}

/** 14 Dec: one file, shown the way its kind is meant to be read — the File Opener page, and each file under Open on the
 *  file page (FileOptionsScreen), several one after another. Reads the file itself (off the main thread). */
@Composable
fun FilePreview(uri: Uri) {
    val ctx = LocalContext.current
    var meta by remember(uri) { mutableStateOf<FileViewer.Meta?>(null) }
    LaunchedEffect(uri) { meta = withContext(Dispatchers.IO) { runCatching { FileViewer.probe(ctx, uri) }.getOrNull() } }
    val m = meta
    if (m == null) { com.handytools.app.ui.Coming(); return }
    FileShown(uri, m)
}

@Composable
private fun FileShown(u: Uri, m: FileViewer.Meta) {
    val ctx = LocalContext.current
    val empty by androidx.compose.runtime.produceState(false, u) { value = withContext(Dispatchers.IO) { runCatching { (ctx.contentResolver.openInputStream(u) ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { it.read() } < 0 }.getOrDefault(false) } }
    if (empty) {
        HCard(Modifier.fillMaxWidth().testTag("file-empty")) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(com.handytools.app.I18n.t(EMPTY), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(m.name, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            Text(com.handytools.app.I18n.t("There is nothing in it, so nothing can be done with it. It may not have downloaded all the way: get it or have it sent again."), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        } }
        return
    }
    Column {
            HeaderCard(u, m)
            Spacer(Modifier.height(HandyTokens.Space12))
            when (m.kind) {
                FileViewer.Kind.IMAGE -> ImageRenderer(u)
                FileViewer.Kind.PDF -> LockedFirst(u) { PdfView(it) }
                FileViewer.Kind.TEXT, FileViewer.Kind.JSON, FileViewer.Kind.XML -> { ReadableView(u, m.name); TextRenderer(u, m.kind) }
                FileViewer.Kind.CSV -> CsvRenderer(u)
                FileViewer.Kind.ARCHIVE -> ArchiveRenderer(u)
                FileViewer.Kind.SQLITE -> SqliteRenderer(u)
                FileViewer.Kind.APK -> ApkRenderer(u)
                FileViewer.Kind.AUDIO -> AudioRenderer(u, m)
                FileViewer.Kind.VIDEO -> VideoRenderer(u, m)
                FileViewer.Kind.EBOOK -> EbookRenderer(u)
                FileViewer.Kind.DOC -> DocRenderer(u)
                FileViewer.Kind.FONT -> FontRenderer(u, m.name)
                FileViewer.Kind.BINARY -> BinaryRenderer(u, m.name, m.typeLabel)
            }
    }
}

/** A PDF with a password is asked for it here, and then shown. The file itself stays locked. */
@Composable
private fun LockedFirst(u: Uri, show: @Composable (Uri) -> Unit) {
    val ctx = LocalContext.current
    var open by remember(u) { mutableStateOf<Uri?>(null) }
    var locked by remember(u) { mutableStateOf<java.io.File?>(null) }
    LaunchedEffect(u) {
        val lock = withContext(Dispatchers.IO) {
            val shut = try { (ctx.contentResolver.openFileDescriptor(u, "r") ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { PdfRenderer(it).close() }; false } catch (_: SecurityException) { true } catch (_: Throwable) { false }
            if (!shut) null else com.handytools.app.tools.pdf.PdfCore.copy(ctx, u)
        }
        if (lock == null) open = u else locked = lock
    }
    val f = locked; val o = open
    if (o != null) show(o)
    else if (f == null) com.handytools.app.ui.Coming()
    else com.handytools.app.tools.pdf.PdfPassword(f, com.handytools.app.tools.pdf.PdfCore.name(ctx, u), "This PDF is locked. Type its password to read it. The file itself stays locked.") { locked = null; open = it }
}

/* ---------------- header + actions ---------------- */

@Composable
private fun HeaderCard(uri: Uri, m: FileViewer.Meta) {
    val ctx = LocalContext.current
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(kindIcon(m.kind), null, Modifier.size(34.dp), tint = HandyColors.Accent)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        m.typeLabel + " · " + FileViewer.humanSize(m.size) + (m.detail?.let { " · $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HChip("↗  Open with", false) { openExternally(ctx, uri, m.mime) }
                HChip("⇪  Share", false) { shareFile(ctx, uri, m.mime) }
            }
        }
    }
}

private fun kindIcon(k: FileViewer.Kind) = when (k) {
    FileViewer.Kind.ARCHIVE -> Icons.Outlined.Folder
    FileViewer.Kind.SQLITE -> Icons.Outlined.Dataset
    FileViewer.Kind.APK -> Icons.Outlined.Memory
    FileViewer.Kind.TEXT, FileViewer.Kind.JSON, FileViewer.Kind.XML, FileViewer.Kind.CSV -> Icons.Outlined.Article
    FileViewer.Kind.EBOOK -> Icons.Outlined.MenuBook
    FileViewer.Kind.DOC -> Icons.Outlined.Description
    FileViewer.Kind.FONT -> Icons.Outlined.Article
    else -> Icons.Outlined.InsertDriveFile
}

internal fun openExternally(ctx: android.content.Context, uri: Uri, mime: String) {
    try {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime.ifEmpty { "*/*" }).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(Intent.createChooser(i, com.handytools.app.I18n.t("Open with")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {}
}

private fun shareFile(ctx: android.content.Context, uri: Uri, mime: String) {
    try {
        val i = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uri).setType(mime.ifEmpty { "*/*" }).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) { android.widget.Toast.makeText(ctx, com.handytools.app.I18n.t("Nothing on this phone can take that file."), android.widget.Toast.LENGTH_SHORT).show() }
}

/* ---------------- a bounded, scrollable mono panel used by text/hex ---------------- */

@Composable
private fun MonoPanel(text: String, fit: Boolean = false, maxHeight: Int = 460) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxWidth().heightIn(max = maxHeight.dp).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface).border(1.dp, Handy.palette.border, RoundedCornerShape(12.dp))
            .verticalScroll(rememberScrollState())
    ) {
        // Long lines wrap; a table of bytes ([fit]) is set small enough to keep its columns. Nothing runs off the side.
        val base = MaterialTheme.typography.bodySmall; val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        val size = if (fit) remember(text, maxWidth) { val most = text.lineSequence().take(200).maxOf { it.length }.coerceAtLeast(1); ((maxWidth.value - 20f) / (most * 0.61f) / scale).coerceIn(5f, 12f) } else base.fontSize.value
        Text(text, Modifier.fillMaxWidth().padding(10.dp), style = base.copy(fontSize = androidx.compose.ui.unit.TextUnit(size, androidx.compose.ui.unit.TextUnitType.Sp)),
            fontFamily = if (fit) FontFamily.Monospace else null, color = MaterialTheme.colorScheme.onSurface, softWrap = !fit)
    }
}

/* ---------------- renderers ---------------- */

@Composable
private fun ImageRenderer(uri: Uri) {
    val ctx = LocalContext.current
    var bmp by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var done by remember(uri) { mutableStateOf(false) }
    LaunchedEffect(uri) { bmp = withContext(Dispatchers.IO) { FileViewer.decodeImageSmart(ctx, uri) }; done = true }
    var scale by remember { mutableStateOf(1f) }
    var ox by remember { mutableStateOf(0f) }
    var oy by remember { mutableStateOf(0f) }
    val b = bmp
    Box(
        Modifier.fillMaxWidth().height(380.dp).clip(RoundedCornerShape(12.dp)).background(HandyColors.SurfaceDark)
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 6f)
                    ox += pan.x; oy += pan.y
                    if (scale == 1f) { ox = 0f; oy = 0f }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        when {
            b != null -> Image(b.asImageBitmap(), com.handytools.app.I18n.t("Image preview"), Modifier.fillMaxWidth().graphicsLayer(scaleX = scale, scaleY = scale, translationX = ox, translationY = oy))
            !done -> com.handytools.app.ui.Coming()
            else -> Text(com.handytools.app.I18n.t("This file looks damaged or uses a very rare format this phone can't open — try “Open with” above."), style = MaterialTheme.typography.bodySmall, color = androidx.compose.ui.graphics.Color.White, modifier = Modifier.padding(24.dp))
        }
    }
    if (b != null) NoteText(com.handytools.app.I18n.t("Pinch to zoom, drag to pan."))
}

/** Up to [most] bytes of a stream. */
private fun java.io.InputStream.readNBytesUpTo(most: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream(); val b = ByteArray(1 shl 16)
    while (out.size() < most) { val n = read(b); if (n < 0) break; out.write(b, 0, n) }
    return out.toByteArray()
}

@Composable
private fun PdfView(uri: Uri) {
    val ctx = LocalContext.current
    var page by remember(uri) { mutableStateOf(0) }
    var count by remember(uri) { mutableStateOf(0) }
    var bmp by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var problem by remember(uri, page) { mutableStateOf<String?>(null) }
    // Some providers hand over a pipe that PdfRenderer can't seek in. Fall back to a private cache copy.
    val localCopy = remember(uri) { arrayOfNulls<java.io.File>(1) }
    var form by remember(uri) { mutableStateOf<Boolean?>(null) }
    fun openRenderer(): PdfRenderer? {
        // The phone's own drawing leaves out what was typed into a form, so a filled form looked empty: those are drawn into the page first.
        if (form == null) form = runCatching { (ctx.contentResolver.openInputStream(uri) ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { s -> val b = s.readNBytesUpTo(12_000_000); String(b, Charsets.ISO_8859_1).contains("/AcroForm") } }.getOrDefault(false)
        if (form == true && localCopy[0] == null) runCatching {
            val f = java.io.File(ctx.cacheDir, "viewer-${System.nanoTime()}.pdf"); (ctx.contentResolver.openInputStream(uri) ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            localCopy[0] = com.handytools.app.tools.pdf.PdfMarkup.drawn(ctx, f)
        }
        if (form != true) runCatching { ctx.contentResolver.openFileDescriptor(uri, "r")?.let { return PdfRenderer(it) } }
        return runCatching {
            val f = localCopy[0] ?: java.io.File(ctx.cacheDir, "viewer-${System.nanoTime()}.pdf").also { out ->
                ctx.contentResolver.openInputStream(uri)?.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
                localCopy[0] = out
            }
            PdfRenderer(android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY))
        }.getOrNull()
    }
    LaunchedEffect(uri, page) {
        problem = null
        bmp = null
        bmp = withContext(Dispatchers.IO) {
            val r = openRenderer()
            if (r == null) { problem = "This PDF can't be opened on this phone's viewer."; return@withContext null }
            try {
                count = r.pageCount
                if (page !in 0 until r.pageCount) return@withContext null
                // Try a sharp render first, then smaller ones: a huge scanned page can run the phone out of memory.
                for (w in intArrayOf(1400, 1000, 700, 450)) {
                    val out = runCatching {
                        r.openPage(page).use { p ->
                            val h = (w.toFloat() / p.width * p.height).toInt().coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            p.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmap
                        }
                    }.getOrNull()
                    if (out != null) return@withContext out
                }
                problem = com.handytools.app.I18n.f("Page %@ couldn't be drawn here. Use Next to skip it.", page + 1)
                null
            } catch (_: Throwable) {
                problem = com.handytools.app.I18n.f("Page %@ couldn't be drawn here. Use Next to skip it.", page + 1)
                null
            } finally { runCatching { r.close() } }
        }
    }
    val b = bmp
    Box(Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 560.dp).clip(RoundedCornerShape(12.dp)).background(if (b != null) Color.White else MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
        if (b != null) Image(b.asImageBitmap(), "PDF page ${page + 1}", Modifier.testTag("pdf-page").fillMaxWidth().verticalScroll(rememberScrollState()))
        else if (problem != null) Text(problem ?: "", style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary, modifier = Modifier.padding(16.dp))
        else com.handytools.app.ui.Coming()
    }
    if (count > 0) {
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            HSecondaryButton("‹ Prev", Modifier.weight(1f), enabled = page > 0) { if (page > 0) page-- }
            Text("Page ${page + 1} / $count", style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            HSecondaryButton("Next ›", Modifier.weight(1f), enabled = page < count - 1) { if (page < count - 1) page++ }
        }
    }
}

@Composable
private fun TextRenderer(uri: Uri, kind: FileViewer.Kind) {
    val ctx = LocalContext.current
    var text by remember(uri) { mutableStateOf<String?>(null) }
    var truncated by remember(uri) { mutableStateOf(false) }
    LaunchedEffect(uri) {
        val r = withContext(Dispatchers.IO) { FileViewer.textHead(ctx, uri, kind) }
        text = r.first; truncated = r.second
    }
    val t = text
    if (t == null) { com.handytools.app.ui.Coming(); return }
    MonoPanel(t)
    if (truncated) NoteText(com.handytools.app.I18n.t("Showing the first part of a large file."))
}

@Composable
private fun CsvRenderer(uri: Uri) {
    val ctx = LocalContext.current
    var rows by remember(uri) { mutableStateOf<List<List<String>>?>(null) }
    LaunchedEffect(uri) { rows = withContext(Dispatchers.IO) { FileViewer.csvRows(ctx, uri) } }
    val data = rows
    if (data == null) { com.handytools.app.ui.Coming(); return }
    TableView(data)
}

/** How a table fits a page [room] wide: each column's share, or null when there are too many to read side by side (then each row is a card). */
internal fun tableFit(data: List<List<String>>, room: Float): List<Float>? {
    val rows = data.take(200); val columns = rows.maxOf { it.size }
    val need = (0 until columns).map { c -> (rows.maxOf { it.getOrNull(c)?.length ?: 0 } * 7.2f + 14f).coerceAtLeast(34f) }
    if (need.sum() <= room) { val spare = (room - need.sum()) / columns; return need.map { it + spare } }
    // Words may take two or three lines, numbers and days may not: they keep the width they need.
    val fixed = (0 until columns).map { c -> rows.drop(1).all { r -> (r.getOrNull(c) ?: "").let { v -> v.isBlank() || v.none { it.isLetter() } } } }
    val least = need.mapIndexed { c, w -> if (fixed[c]) w else minOf(w, 86f) }
    if (columns > 6 || least.sum() > room) return null
    val give = need.indices.sumOf { (need[it] - least[it]).toDouble() }.toFloat()
    return need.indices.map { least[it] + (room - least.sum()) * (if (give == 0f) 1f / columns else (need[it] - least[it]) / give) }
}

/** Rows and columns that always fit the page: narrow columns wrap, and a table with many columns shows each row as a card. Never sideways. */
@Composable
internal fun TableView(data: List<List<String>>, /** How many rows there are, when only the first came. */ all: Int = 0) {
    if (data.isEmpty()) { NoteText(com.handytools.app.I18n.t("No rows found.")); return }
    val scroll = rememberScrollState(); val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.62f).dp.coerceAtLeast(300.dp)).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface).border(1.dp, Handy.palette.border, RoundedCornerShape(12.dp)).testTag("table-view")) {
        val fit = remember(data, maxWidth, scale) { tableFit(data, (maxWidth.value - 16f) / scale) }
        Column(Modifier.verticalScroll(scroll).padding(8.dp)) {
            if (fit != null) data.take(501).forEachIndexed { ri, row ->
                Row(Modifier.fillMaxWidth()) {
                    fit.forEachIndexed { c, w ->
                        com.handytools.app.ui.WholeWords(row.getOrElse(c) { "" }, Modifier.weight(w).padding(horizontal = 6.dp, vertical = 5.dp),
                            MaterialTheme.typography.bodySmall.copy(fontWeight = if (ri == 0) FontWeight.SemiBold else FontWeight.Normal),
                            if (ri == 0) HandyColors.Accent else MaterialTheme.colorScheme.onSurface, maxLines = 4)
                    }
                }
            } else data.drop(1).take(500).forEachIndexed { ri, row ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp).testTag("table-card-$ri"), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    row.forEachIndexed { c, v -> if (v.isNotBlank()) Row {
                        Text(data[0].getOrElse(c) { "" }, Modifier.weight(0.36f), style = MaterialTheme.typography.bodySmall, color = HandyColors.Accent)
                        Text(v, Modifier.weight(0.64f), style = MaterialTheme.typography.bodySmall, fontWeight = if (c < 2) FontWeight.SemiBold else FontWeight.Normal, color = MaterialTheme.colorScheme.onSurface)
                    } }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Handy.palette.border))
            }
        }
    }
    val n = (data.size - 1).coerceAtLeast(0)
    val shown = minOf(n, 500); val whole = maxOf(n, all)
    NoteText(if (shown < whole) com.handytools.app.I18n.f("Showing the first %@ of %@.", shown, whole) else "$n " + com.handytools.app.I18n.t(if (n == 1) "row" else "rows"))
}

/** What's inside an archive (the iPhone's, 10 Dec — Manan: "preview all the files inside, select several, save and share
 *  them right from Tenzy"). A grid with thumbnails for pictures; tap to preview one, Select (hold and slide across to pick
 *  a run) or Select all, then Share, Save to a folder or Save to gallery for everything picked at once. */
@Composable
private fun ArchiveRenderer(uri: Uri) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var entries by remember(uri) { mutableStateOf<List<FileViewer.ZEntry>?>(null) }
    var peekName by remember(uri) { mutableStateOf<String?>(null) }
    var peekText by remember(uri) { mutableStateOf<String?>(null) }
    var peekBmp by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var selecting by remember(uri) { mutableStateOf(false) }
    var selected by remember(uri) { mutableStateOf(setOf<String>()) }
    var working by remember(uri) { mutableStateOf(false) }
    var note by remember(uri) { mutableStateOf<String?>(null) }
    val thumbs = remember(uri) { androidx.compose.runtime.mutableStateMapOf<String, Bitmap>() }
    val openRoute = com.handytools.app.LocalOpenTool.current
    LaunchedEffect(uri) { entries = withContext(Dispatchers.IO) { runCatching { FileViewer.zipEntries(ctx, uri) }.getOrNull() ?: emptyList() } }
    val list = entries
    if (list == null) { com.handytools.app.ui.Coming(); return }
    val every = list.filter { !it.isDir }; val files = every.take(1000)
    fun isPic(n: String) = n.substringAfterLast('.', "").lowercase() in setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "heic")
    fun isVid(n: String) = n.substringAfterLast('.', "").lowercase() in setOf("mp4", "mov", "m4v", "3gp", "webm", "mkv")
    // Thumbnails for the pictures, made off the main thread, a few at a time.
    LaunchedEffect(uri, files.size) {
        for (e in files.filter { isPic(it.name) }.take(120)) {
            if (thumbs.containsKey(e.name)) continue
            val bmp = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = FileViewer.zipEntryBytes(ctx, uri, e.name, 25_000_000) ?: return@runCatching null
                    val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                    var ss = 1; while (o.outWidth / ss > 360 || o.outHeight / ss > 360) ss *= 2
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = ss })
                }.getOrNull()
            }
            if (bmp != null) thumbs[e.name] = bmp
        }
    }
    val picked = every.filter { it.name in selected }
    val pickedMedia = picked.count { isPic(it.name) || isVid(it.name) }

    fun act(kind: String, tree: Uri? = null) {
        working = true; note = null
        scope.launch {
            val out = withContext(Dispatchers.IO) { FileViewer.extractEntries(ctx, uri, picked.map { it.name }.toSet()) }
            working = false
            if (out.isEmpty()) { note = com.handytools.app.I18n.t("Couldn't read those files."); return@launch }
            when (kind) {
                "share" -> com.handytools.app.tools.Share.files(ctx, out, if (out.all { isPic(it.name) }) "image/*" else "*/*")
                "folder" -> if (tree != null) {
                    val n = withContext(Dispatchers.IO) {
                        runCatching {
                            val cr = ctx.contentResolver
                            val dir = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, android.provider.DocumentsContract.getTreeDocumentId(tree))
                            out.count { f ->
                                val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "application/octet-stream"
                                val doc = android.provider.DocumentsContract.createDocument(cr, dir, mime, f.name)
                                doc != null && cr.openOutputStream(doc)?.use { o -> f.inputStream().use { it.copyTo(o) } } != null
                            }
                        }.getOrDefault(0)
                    }
                    note = com.handytools.app.I18n.t("Saved %d to the folder you chose.").format(n)
                }
                "gallery" -> {
                    val n = withContext(Dispatchers.IO) {
                        out.count { f ->
                            val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: return@count false
                            val k = if (isPic(f.name)) MediaEngine.Kind.IMAGE else if (isVid(f.name)) MediaEngine.Kind.VIDEO else return@count false
                            MediaEngine.saveToGallery(ctx, f.name, mime, k, file = f) != null
                        }
                    }
                    note = com.handytools.app.I18n.t("%d saved to your gallery").format(n)
                }
            }
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree -> if (tree != null) act("folder", tree) }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(com.handytools.app.I18n.t("%d files").format(every.size), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary, modifier = Modifier.weight(1f))
        if (selecting) Text(com.handytools.app.I18n.t(if (selected.size == every.size) "Clear" else "Select all"), color = HandyColors.Accent, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable { selected = if (selected.size == every.size) emptySet() else every.map { it.name }.toSet() }.padding(8.dp))
        Text(com.handytools.app.I18n.t(if (selecting) "Done" else "Select"), color = HandyColors.Accent, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable { selecting = !selecting; if (!selecting) selected = emptySet() }.padding(8.dp))
    }
    Text(com.handytools.app.I18n.t(if (selecting) "Tap, or hold and slide across files to pick them." else "Tap a file to open it and see everything for it. Tap Select to save or share several at once."),
        style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
    Spacer(Modifier.height(8.dp))

    if (every.size > files.size) NoteText(com.handytools.app.I18n.f("Showing the first %@ of %@; Select all still covers every one.", files.size, every.size))
    // Hold and slide across files to pick (or un-pick) a run in one stroke, like the iPhone.
    val bounds = remember(uri) { mutableMapOf<String, androidx.compose.ui.geometry.Rect>() }
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val nowSelected by androidx.compose.runtime.rememberUpdatedState(selected)
    val nowSelecting by androidx.compose.runtime.rememberUpdatedState(selecting)
    fun hit(p: androidx.compose.ui.geometry.Offset): String? { val g = p + origin; return bounds.entries.firstOrNull { it.value.contains(g) }?.key }
    Column(Modifier.onGloballyPositioned { origin = it.positionInRoot() }.pointerInput(uri) {
        var mode = true
        detectDragGesturesAfterLongPress(
            onDragStart = { p -> if (!nowSelecting) selecting = true; hit(p)?.let { n -> mode = n !in nowSelected; selected = if (mode) nowSelected + n else nowSelected - n } },
            onDrag = { change, _ -> change.consume(); hit(change.position)?.let { n -> selected = if (mode) nowSelected + n else nowSelected - n } },
        )
    }) {
        files.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { e ->
                    val on = e.name in selected
                    Column(Modifier.weight(1f).onGloballyPositioned { bounds[e.name] = it.boundsInRoot() }.testTag("archive-entry").clickable {
                        if (selecting) selected = if (on) selected - e.name else selected + e.name
                        else if (openRoute != null) {
                            // 14 Dec: each file inside gets its own file page — Open first, then every tool for that kind.
                            scope.launch {
                                val f = withContext(Dispatchers.IO) { FileViewer.extractEntries(ctx, uri, setOf(e.name)) }.firstOrNull()
                                if (f != null) openRoute(FileArrivals.page(LegacyJobs.shareable(ctx, f)))
                                else { peekName = e.name; peekText = null; peekBmp = null }
                            }
                        }
                        else { peekName = e.name; peekText = null; peekBmp = null }
                    }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surface)
                            .border(if (on) 3.dp else 1.dp, if (on) HandyColors.Accent else Handy.palette.border, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                            val t = thumbs[e.name]
                            if (t != null) Image(t.asImageBitmap(), e.name, Modifier.matchParentSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                            else Icon(if (isVid(e.name)) Icons.Outlined.PlayArrow else Icons.Outlined.InsertDriveFile, null, tint = HandyColors.Accent, modifier = Modifier.size(28.dp))
                            if (selecting) Icon(if (on) androidx.compose.material.icons.Icons.Filled.CheckCircle else androidx.compose.material.icons.Icons.Outlined.Circle, null,
                                tint = if (on) HandyColors.Accent else androidx.compose.ui.graphics.Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(20.dp))
                        }
                        Text(e.name.substringAfterLast('/'), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
                        if (e.size > 0) Text(FileViewer.humanSize(e.size), style = MaterialTheme.typography.labelSmall, color = Handy.palette.textSecondary)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    if (selecting && selected.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Text(com.handytools.app.I18n.t(if (selected.size == 1) "%d file picked" else "%d files picked").format(selected.size), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(8.dp))
        HPrimaryButton(com.handytools.app.I18n.t("Share"), enabled = !working, icon = Icons.Outlined.Share) { act("share") }
        Spacer(Modifier.height(8.dp))
        HSecondaryButton(com.handytools.app.I18n.t("Save to a folder")) { if (!working) pickFolder.launch(null) }
        if (pickedMedia > 0) { Spacer(Modifier.height(8.dp)); HSecondaryButton(com.handytools.app.I18n.t("Save %d to gallery").format(pickedMedia)) { if (!working) act("gallery") } }
    }
    if (working) { Spacer(Modifier.height(8.dp)); Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(18.dp), color = HandyColors.Accent); Spacer(Modifier.width(8.dp)); Text(com.handytools.app.I18n.t("Getting your files ready…")) } }
    note?.let { NoteText(it) }

    val pn = peekName
    if (pn != null) {
        LaunchedEffect(pn) {
            val bytes = withContext(Dispatchers.IO) { FileViewer.zipEntryBytes(ctx, uri, pn, 20_000_000) }
            if (bytes != null) {
                if (isPic(pn)) peekBmp = withContext(Dispatchers.IO) { runCatching { android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull() }
                else peekText = String(bytes.copyOf(minOf(bytes.size, 1_000_000)), Charsets.UTF_8)
            } else peekText = com.handytools.app.I18n.t("Couldn't read this file.")
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(pn.substringAfterLast('/'))
            Spacer(Modifier.weight(1f))
            Text(com.handytools.app.I18n.t("Share"), color = HandyColors.Accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable {
                scope.launch { val f = withContext(Dispatchers.IO) { FileViewer.extractEntries(ctx, uri, setOf(pn)) }; if (f.isNotEmpty()) com.handytools.app.tools.Share.files(ctx, f, "*/*") }
            }.padding(8.dp))
            Text(com.handytools.app.I18n.t("Close"), color = Handy.palette.textSecondary, modifier = Modifier.clickable { peekName = null }.padding(8.dp))
        }
        val pb = peekBmp; val pt = peekText
        when {
            pb != null -> Image(pb.asImageBitmap(), pn, Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(10.dp)).background(HandyColors.SurfaceDark))
            pt != null -> { MonoPanel(pt.take(60_000), maxHeight = 320); if (pt.length > 60_000) NoteText(com.handytools.app.I18n.t("Showing the first part of a large file.")) }
            else -> com.handytools.app.ui.Coming()
        }
    }
}

@Composable
private fun SqliteRenderer(uri: Uri) {
    val ctx = LocalContext.current
    var dbFile by remember(uri) { mutableStateOf<File?>(null) }
    var tables by remember(uri) { mutableStateOf<List<Pair<String, Int>>?>(null) }
    var selected by remember(uri) { mutableStateOf<String?>(null) }
    var cols by remember(uri) { mutableStateOf<List<String>>(emptyList()) }
    var rows by remember(uri) { mutableStateOf<List<List<String>>>(emptyList()) }
    LaunchedEffect(uri) {
        val f = withContext(Dispatchers.IO) { FileViewer.copyToCache(ctx, uri, "db") }
        dbFile = f
        tables = if (f != null) withContext(Dispatchers.IO) { FileViewer.sqliteTables(f) } else emptyList()
    }
    val tl = tables
    if (tl == null) { com.handytools.app.ui.Coming(); return }
    if (tl.isEmpty()) { NoteText(com.handytools.app.I18n.t("No readable tables (the file may be encrypted or not a database).")); return }
    SectionLabel("${tl.size} table${if (tl.size == 1) "" else "s"}")
    com.handytools.app.ui.ChipRow {
        tl.forEach { (name, n) -> HChip("$name · $n", selected == name) { selected = name } }
    }
    val sel = selected; val f = dbFile
    if (sel != null && f != null) {
        LaunchedEffect(sel) {
            val r = withContext(Dispatchers.IO) { FileViewer.sqliteRows(f, sel, 500) }
            cols = r.first; rows = r.second
        }
        Spacer(Modifier.height(8.dp))
        if (cols.isEmpty()) { NoteText(com.handytools.app.I18n.t("(empty)")); return }
        TableView(listOf(cols) + rows, tl.firstOrNull { it.first == sel }?.second?.toString()?.toIntOrNull() ?: 0)
    }
}

@Composable
private fun ApkRenderer(uri: Uri) {
    val ctx = LocalContext.current
    var info by remember(uri) { mutableStateOf<FileViewer.ApkInfo?>(null) }
    var failed by remember(uri) { mutableStateOf(false) }
    LaunchedEffect(uri) {
        val f = withContext(Dispatchers.IO) { FileViewer.copyToCache(ctx, uri, "apk") }
        val i = if (f != null) withContext(Dispatchers.IO) { FileViewer.apkInfo(ctx, f) } else null
        info = i; failed = i == null
    }
    val a = info
    if (failed) { NoteText(com.handytools.app.I18n.t("Couldn't parse this APK.")); return }
    if (a == null) { com.handytools.app.ui.Coming(); return }
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            kv("App", a.label); kv("Package", a.pkg); kv("Version", "${a.versionName} (${a.versionCode})")
            kv("Min / Target SDK", "${a.minSdk} / ${a.targetSdk}")
            kv("Signature (SHA-256)", a.signature)
        }
    }
    Spacer(Modifier.height(10.dp))
    SectionLabel("${a.permissions.size} permission${if (a.permissions.size == 1) "" else "s"}")
    Box(Modifier.fillMaxWidth().heightIn(max = 300.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface).border(1.dp, Handy.palette.border, RoundedCornerShape(12.dp)).verticalScroll(rememberScrollState())) {
        Column(Modifier.padding(10.dp)) {
            if (a.permissions.isEmpty()) Text(com.handytools.app.I18n.t("None requested."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            a.permissions.forEach { Text("• ${it.substringAfterLast('.')}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(vertical = 2.dp)) }
        }
    }
}

@Composable
private fun AudioRenderer(uri: Uri, m: FileViewer.Meta) {
    val ctx = LocalContext.current
    var meta by remember(uri) { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var playing by remember(uri) { mutableStateOf(false) }
    val player = remember(uri) { MediaPlayer() }
    LaunchedEffect(uri) {
        meta = withContext(Dispatchers.IO) { FileViewer.mediaMeta(ctx, uri) }
        runCatching { player.setDataSource(ctx, uri); player.prepare() }
    }
    DisposableEffect(uri) { onDispose { runCatching { player.stop(); player.release() } } }
    HPrimaryButton(if (playing) "Pause" else "Play", icon = if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow) {
        runCatching { if (playing) player.pause() else player.start(); playing = !playing }
    }
    if (meta.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        HCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) { meta.forEach { kv(it.first, it.second) } } }
    }
}

@Composable
private fun VideoRenderer(uri: Uri, m: FileViewer.Meta) {
    val ctx = LocalContext.current
    var meta by remember(uri) { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    LaunchedEffect(uri) {
        meta = withContext(Dispatchers.IO) { runCatching { FileViewer.mediaMeta(ctx, uri) }.getOrDefault(emptyList()) }
    }
    // 14 Dec: old video this phone can't play (VOB, MPEG-2, WMV, Flash, Real, camcorder) becomes an MP4 right here and plays.
    // If the file page already converted this file (Open came from there), it's known to be old — go straight to the player
    // instead of decoding a frame of the original again (needsConvert probes the old codec, which is slow on some phones).
    val alreadyConverted = remember(uri) { LegacyVideo.available && LegacyJobs.get(uri)?.output != null }
    var old by remember(uri) { mutableStateOf<Boolean?>(if (alreadyConverted) true else null) }
    LaunchedEffect(uri) { if (!alreadyConverted) old = withContext(Dispatchers.IO) { LegacyVideo.needsConvert(ctx, uri, m.name) } }
    if (old == null && LegacyVideo.available) { com.handytools.app.ui.Coming(); return }
    // Old/odd formats the system decoder can't read: Tenzy's own on-the-fly reader plays them in-app.
    if (old == true) { LegacyVideoPlayer(uri, m.name) { CantPlayCard(uri, m) }; return }
    // 19 Dec: a standard, decodable video (mp4/mov/webm/…) now PLAYS IN-APP on a SurfaceView, hardware-decoded and
    // prepared off the main thread — never a still-frame-plus-"open in another app" hand-off, never a freeze. If the
    // system player errors on it after all, fall through to the on-the-fly reader, then to the kind "can't play" card.
    ModernVideoPlayer(uri) {
        if (LegacyVideo.available) LegacyVideoPlayer(uri, m.name) { CantPlayCard(uri, m) } else CantPlayCard(uri, m)
    }
    if (meta.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        HCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) { meta.forEach { kv(it.first, it.second) } } }
    }
}

/**
 * In-app player for a standard, system-decodable video. A [SurfaceView] plus the platform [MediaPlayer]: prepared
 * asynchronously (prepareAsync, never on the main thread), hardware-decoded, play/pause by tap. On any decode/IO
 * error it hands off to [fallback] (the on-the-fly legacy reader) rather than freezing or bouncing to another app.
 * A spoken label on the surface ("Playing video" / "Video paused" / …) carries state into the a11y tree so a device
 * test can assert it reaches a playing state (a bare SurfaceView draws nothing testable on its own).
 */
@Composable
private fun ModernVideoPlayer(uri: Uri, fallback: @Composable () -> Unit) {
    val ctx = LocalContext.current
    // 0 = loading, 1 = playing, 2 = paused, 3 = ended, 4 = failed.
    var state by remember(uri) { mutableStateOf(0) }
    var ratio by remember(uri) { mutableFloatStateOf(16f / 9f) }
    val player = remember(uri) { MediaPlayer() }
    DisposableEffect(uri) {
        runCatching {
            player.setOnVideoSizeChangedListener { _, w, h -> if (w > 0 && h > 0) ratio = w.toFloat() / h }
            player.setOnPreparedListener { it.start(); state = 1 }
            player.setOnCompletionListener { state = 3 }
            player.setOnErrorListener { _, _, _ -> state = 4; true }
            player.setDataSource(ctx, uri)
            player.prepareAsync()           // async: the main thread never blocks on decode/IO
        }.onFailure { state = 4 }
        onDispose { runCatching { player.stop() }; runCatching { player.release() } }
    }
    if (state == 4) { fallback(); return }

    val desc = when (state) { 1 -> "Playing video"; 2 -> "Video paused"; 3 -> "Video ended"; else -> "Loading video" }
    Box(Modifier.fillMaxWidth().aspectRatio(ratio.coerceIn(0.3f, 3f)).clip(RoundedCornerShape(12.dp))
        .background(HandyColors.SurfaceDark).testTag("modern-player")
        .semantics { contentDescription = com.handytools.app.I18n.t(desc) }, contentAlignment = Alignment.Center) {
        AndroidView(factory = { c ->
            SurfaceView(c).apply {
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(h: SurfaceHolder) { runCatching { player.setDisplay(h) } }
                    override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) {}
                    override fun surfaceDestroyed(h: SurfaceHolder) { runCatching { player.setDisplay(null) } }
                })
            }
        }, modifier = Modifier.fillMaxWidth())
        if (state == 0) com.handytools.app.ui.Coming()
        if (state == 2 || state == 3) Icon(Icons.Outlined.PlayArrow, com.handytools.app.I18n.t("Play"), Modifier.size(56.dp), tint = HandyColors.Accent)
    }
    Spacer(Modifier.height(8.dp))
    val label = when (state) { 1 -> "Pause"; 3 -> "Play again"; else -> "Play" }
    val icon = if (state == 1) Icons.Outlined.Pause else Icons.Outlined.PlayArrow
    HPrimaryButton(label, icon = icon, modifier = Modifier.testTag("modern-playpause")) {
        runCatching {
            when (state) {
                1 -> { player.pause(); state = 2 }
                3 -> { player.seekTo(0); player.start(); state = 1 }
                else -> { player.start(); state = 1 }
            }
        }
    }
}

/** A video nothing here can read: say so kindly, offer another app, and let the person ask us to support it. */
@Composable
private fun CantPlayCard(uri: Uri, m: FileViewer.Meta) {
    val ctx = LocalContext.current
    run {
        // DVD VOB, old WMV, Flash, RealVideo…: this phone's video decoders can't read it. Say so kindly, offer another
        // app (VLC and others play almost anything), and let the person ask us to support it.
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(com.handytools.app.I18n.t("This phone can't play this kind of video yet"), style = MaterialTheme.typography.titleMedium)
                Text(com.handytools.app.I18n.t("Old formats like DVD (VOB), WMV, Flash and RealVideo need a different player. Try opening it with another app, like VLC, or ask us to add it."),
                    style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                HPrimaryButton("Open with another app", icon = Icons.Outlined.OpenInNew) { openExternally(ctx, uri, m.mime) }
                AskForType(m.name)
            }
        }
    }
}

@Composable
private fun EbookRenderer(uri: Uri) {
    val ctx = LocalContext.current
    var text by remember(uri) { mutableStateOf<String?>(null) }
    LaunchedEffect(uri) { text = withContext(Dispatchers.IO) { FileViewer.ebookText(ctx, uri) } }
    val t = text
    if (t == null) { com.handytools.app.ui.Coming(); return }
    Box(
        Modifier.fillMaxWidth().heightIn(max = 520.dp).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface).border(1.dp, Handy.palette.border, RoundedCornerShape(12.dp))
            .verticalScroll(rememberScrollState())
    ) {
        Text(t, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(16.dp), lineHeight = 22.sp)
    }
    NoteText(com.handytools.app.I18n.t("Reading the book's text on-device. Tap “Open with” for a full e-reader."))
}

@Composable
private fun DocRenderer(uri: Uri) {
    val ctx = LocalContext.current
    var text by remember(uri) { mutableStateOf<String?>(null) }
    var rows by remember(uri) { mutableStateOf<List<List<String>>?>(null) }
    LaunchedEffect(uri) {
        val sheet = withContext(Dispatchers.IO) { FileViewer.sheetRows(ctx, uri) }
        if (!sheet.isNullOrEmpty()) rows = sheet else text = withContext(Dispatchers.IO) { FileViewer.officeText(ctx, uri) }
    }
    rows?.let { TableView(it); return }
    val t = text
    if (t == null) { com.handytools.app.ui.Coming(); return }
    Box(
        Modifier.fillMaxWidth().heightIn(max = 520.dp).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface).border(1.dp, Handy.palette.border, RoundedCornerShape(12.dp))
            .verticalScroll(rememberScrollState())
    ) {
        Text(t, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(16.dp), lineHeight = 22.sp)
    }
    NoteText(com.handytools.app.I18n.t("Reading the document's text on-device. Tap “Open with” to open it in an office app with full formatting."))
}

@Composable
private fun BinaryRenderer(uri: Uri, name: String, label: String = "") {
    val ctx = LocalContext.current
    // 26 Dec (formats-100): an ISO disc lists what's on it; a known kind is named in plain words.
    val disc by androidx.compose.runtime.produceState<List<FormatReaders.DiscFile>?>(null, uri) {
        value = if (label == "ISO disc image") withContext(Dispatchers.IO) { FileViewer.isoFiles(ctx, uri) } else null }
    disc?.takeIf { it.isNotEmpty() }?.let { files ->
        HCard(Modifier.fillMaxWidth().testTag("viewer-disc")) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(com.handytools.app.I18n.t("On this disc") + " · ${files.size}", style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            files.take(60).forEach { f -> Text(f.path + "  ·  " + android.text.format.Formatter.formatShortFileSize(ctx, f.size), style = MaterialTheme.typography.bodySmall) }
        } }
        Spacer(Modifier.height(10.dp))
    }
    // 26 Dec (formats-100): an Outlook message reads as mail.
    val mail by androidx.compose.runtime.produceState<FormatReaders.Readable?>(null, uri) {
        value = if (label == "Outlook message") withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)?.use { OldOffice.msg(it.readNBytesUpTo(60_000_000)) } }.getOrNull() } else null }
    mail?.let { ReadableCards(it); return }
    if (label == "JPEG XL picture") NoteText(com.handytools.app.I18n.t("This phone can't draw JPEG XL pictures yet. Tap Open with to use another app."))
    // 25 Dec: no hex or byte strings on a page people see. Plain words, and the ways on: Open with (above) or ask for it.
    HCard(Modifier.fillMaxWidth().testTag("viewer-unknown")) { Column(Modifier.padding(14.dp)) {
        // 26 Dec: an archive Tenzy can't unpack (7-Zip, RAR) is named as one, with the way on.
        val packed = name.substringAfterLast('.', "").lowercase() in setOf("7z", "rar", "bz2", "xz", "zst", "cab", "lzh", "arj", "iso")
        Text(com.handytools.app.I18n.t(if (packed) "Tenzy can't unpack this kind of archive yet." else "Tenzy can't show this kind of file yet."), style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(com.handytools.app.I18n.t(if (packed) "Tap Open with to unpack it in a files app." else "Tap Open with to use another app on your phone."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
    } }
    Spacer(Modifier.height(10.dp))
    AskForType(name)
}

/* ---------------- tiny shared row ---------------- */

@Composable
private fun kv(label: String, value: String) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(com.handytools.app.I18n.t(label), style = MaterialTheme.typography.labelSmall, color = Handy.palette.textSecondary)
        Text(value, style = MaterialTheme.typography.bodySmall, fontFamily = if (label.contains("SHA") || label.contains("MD5")) FontFamily.Monospace else FontFamily.Default, color = MaterialTheme.colorScheme.onSurface)
    }
}


/** "Not yet, tell us": a thankful one-tap email asking us to support this kind of file. */
@Composable
internal fun AskForType(name: String) {
    val ctx = LocalContext.current
    val ext = name.substringAfterLast('.', "").lowercase().take(8)
    Text(com.handytools.app.I18n.t("Thank you for trying Tenzy with this file. Tell us and we'll look at adding it in a coming update."),
        style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
    HSecondaryButton("Ask us to support this file type") {
        val subject = "Please support " + (if (ext.isEmpty()) "this file type" else ".$ext files") + " in Tenzy"
        runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + com.handytools.app.ui.SUPPORT_EMAIL + "?subject=" + Uri.encode(subject))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}


/** 26 Dec (formats-100): a font is shown in itself, with the alphabet and a sample line. WOFF is unwrapped first. */
@Composable
private fun FontRenderer(uri: Uri, name: String) {
    val ctx = LocalContext.current
    val face by androidx.compose.runtime.produceState<android.graphics.Typeface?>(null, uri) {
        value = withContext(Dispatchers.IO) { runCatching {
            val raw = (ctx.contentResolver.openInputStream(uri) ?: return@runCatching null).use { it.readNBytesUpTo(30_000_000) }
            val bytes = if (raw.size > 4 && String(raw, 0, 4, Charsets.ISO_8859_1) == "wOFF") FormatReaders.woffToSfnt(raw) ?: return@runCatching null else raw
            val f = java.io.File(ctx.cacheDir, "font-" + java.util.UUID.randomUUID() + ".ttf").apply { writeBytes(bytes) }
            try { android.graphics.Typeface.createFromFile(f).takeIf { it != android.graphics.Typeface.DEFAULT } } finally { f.delete() }
        }.getOrNull() } }
    HCard(Modifier.fillMaxWidth().testTag("viewer-font")) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val t = face
        if (t == null) {
            Text(com.handytools.app.I18n.t("Tenzy can't show this kind of file yet."), style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            Text(com.handytools.app.I18n.t("Tap Open with to use another app on your phone."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        } else {
            val fam = androidx.compose.ui.text.font.FontFamily(t)
            Text("Aa", fontFamily = fam, fontSize = androidx.compose.ui.unit.TextUnit(56f, androidx.compose.ui.unit.TextUnitType.Sp))
            Text("ABCDEFGHIJKLM NOPQRSTUVWXYZ\nabcdefghijklm nopqrstuvwxyz\n0123456789", fontFamily = fam, style = MaterialTheme.typography.bodyLarge)
            Text(com.handytools.app.I18n.t("The quick brown fox jumps over the lazy dog."), fontFamily = fam, style = MaterialTheme.typography.titleMedium)
        }
    } }
}

/** 26 Dec (formats-100): calendars, contacts, mail, subtitles and map tracks read as cards, with the one tap that
 *  lands them where they belong (Calendar, Contacts, Maps). Nothing shows for other text. */
@Composable
private fun ReadableView(uri: Uri, name: String) {
    val ctx = LocalContext.current
    val r by androidx.compose.runtime.produceState<FormatReaders.Readable?>(null, uri) {
        value = withContext(Dispatchers.IO) { runCatching {
            val b = (ctx.contentResolver.openInputStream(uri) ?: return@runCatching null).use { it.readNBytesUpTo(2_000_000) }
            FormatReaders.readable(name, String(b, Charsets.UTF_8))
        }.getOrNull() } }
    ReadableCards(r ?: return, uri)
}

@Composable
private fun ReadableCards(v: FormatReaders.Readable, uri: Uri? = null) {
    val ctx = LocalContext.current
    HCard(Modifier.fillMaxWidth().testTag("viewer-readable")) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(com.handytools.app.I18n.t(v.heading), style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        v.cards.take(40).forEach { c ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surface).padding(10.dp)) {
                Text(c.title, style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                c.lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
            }
        }
        when (v.action) {
            "calendar" -> if (uri != null) com.handytools.app.ui.HPrimaryButton(com.handytools.app.I18n.t("Add to Calendar")) { openExternally(ctx, uri, "text/calendar") }
            "contacts" -> if (uri != null) com.handytools.app.ui.HPrimaryButton(com.handytools.app.I18n.t("Add to Contacts")) { openExternally(ctx, uri, "text/x-vcard") }
            "map" -> v.cards.firstNotNullOfOrNull { c -> c.lines.firstNotNullOfOrNull { Regex("(-?\\d+\\.\\d+), (-?\\d+\\.\\d+)").find(it) } }?.let { m ->
                com.handytools.app.ui.HPrimaryButton(com.handytools.app.I18n.t("Show on the map")) {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${m.groupValues[1]},${m.groupValues[2]}?q=${m.groupValues[1]},${m.groupValues[2]}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                } }
        }
    } }
    Spacer(Modifier.height(10.dp))
}
