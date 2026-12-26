package com.handytools.app.tools.power

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Transformer
import com.handytools.app.tools.comeIntoView
import com.handytools.app.tools.Share
import com.handytools.app.ui.ChipRow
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
import com.handytools.app.ui.SliderRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val IMAGE_FORMATS = listOf(ConverterEngine.ImageFormat.PNG, ConverterEngine.ImageFormat.JPEG, ConverterEngine.ImageFormat.WEBP)
private fun isVideo(ctx: android.content.Context, u: Uri): Boolean = (ctx.contentResolver.getType(u) ?: "").startsWith("video/")

/** What a finished file is, by its name; [fallback] when that says nothing. */
internal fun mimeOf(f: File, fallback: String): String = when (f.extension.lowercase()) {
    "jpg", "jpeg" -> "image/jpeg"; "png" -> "image/png"; "webp" -> "image/webp"; "pdf" -> "application/pdf"
    "mp4" -> "video/mp4"; "m4a" -> "audio/mp4"; else -> fallback
}
private const val PDF_TARGET = 3 // index that means "Images -> one PDF"
private val VIDEO_TARGETS = listOf("480p" to 480, "720p" to 720, "1080p" to 1080, "Original" to 0)

/**
 * Universal Converter — hand it a file and it offers the conversions that genuinely work for that
 * type: images between PNG/JPEG/WEBP (HEIC in too), images <-> PDF, and audio/video transcode via
 * Media3, all on the phone. Best-effort: an unsupported type says so and points at what IS possible,
 * and nothing here touches a quota.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private val AUDIO_BITRATES = listOf("Small · 64 kbps" to 64_000, "Standard · 128 kbps" to 128_000, "High · 256 kbps" to 256_000, "Max · 320 kbps" to 320_000)

@Composable
fun ConverterToolScreen() {
    val ctx = LocalContext.current
    // Kept by the app, so a job carries on when this page is closed.
    val page = com.handytools.app.tools.rememberKeptPage("converter")
    val scope = page.scope

    var single by page.keep("single") { mutableStateOf<ConverterEngine.Src?>(null) }
    var batch by page.keep("batch") { mutableStateOf<List<Uri>?>(null) }
    var skipped by page.keep("skipped") { mutableIntStateOf(0) }   // non-image files dropped from a multi-pick
    var inspecting by page.keep("inspecting") { mutableStateOf(false) }

    var imgTarget by page.keep("imgTarget") { mutableIntStateOf(1) }    // default JPEG
    var pdfTarget by page.keep("pdfTarget") { mutableIntStateOf(0) }    // 0 = PNG, 1 = JPEG
    var vidTarget by page.keep("vidTarget") { mutableIntStateOf(1) }    // default 720p
    var vidMode by page.keep("vidMode") { mutableIntStateOf(0) }      // 0 = MP4, 1 = audio only (M4A), 2 = muted MP4
    var srcSizeText by page.keep("srcSizeText") { mutableStateOf<String?>(null) }
    var quality by page.keep("quality") { mutableFloatStateOf(90f) }
    var audioSel by page.keep("audioSel") { mutableStateOf(1) }
    var pdfSharp by page.keep("pdfSharp") { mutableStateOf(1) }   // 0 = 150 dpi, 1 = 200 dpi, 2 = 300 dpi

    var job by page.keep("job") { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var working by page.keep("working") { mutableStateOf(false) }
    var progress by page.keep("progress") { mutableStateOf<Float?>(null) } // null while working = indeterminate
    var results by page.keep("results") { mutableStateOf<List<File>?>(null) }
    page.hold { com.handytools.app.tools.KeptPage.Made(results.orEmpty()) }
    var resultMime by page.keep("resultMime") { mutableStateOf("*/*") }
    var resultSummary by page.keep("resultSummary") { mutableStateOf<String?>(null) }
    var error by page.keep("error") { mutableStateOf<String?>(null) }
    var savedNote by page.keep("savedNote") { mutableStateOf<String?>(null) }

    fun reset() { results = null; resultSummary = null; error = null; savedNote = null }

    // One file of ANY type (image / PDF / audio / video) — full per-type conversion options.
    val pickOne = com.handytools.app.tools.rememberLineFiles(setOf(com.handytools.app.tools.builder.Kind.PDF, com.handytools.app.tools.builder.Kind.AUDIO), busy = { working }) { picked ->
        if (picked != null) { reset(); batch = null; skipped = 0; single = ConverterEngine.Src(picked, "", ConverterEngine.Category.OTHER, "") }
    }
    // Several photos at once via the Android photo picker — reliable multi-select (checkboxes), unlike
    // the document picker which needed a long-press selection mode and often picked just one.
    val pickPhotos = com.handytools.app.tools.rememberManyPhotos(30, setOf(com.handytools.app.tools.builder.Kind.IMAGE, com.handytools.app.tools.builder.Kind.VIDEO)) { picked ->
        if (!picked.isNullOrEmpty()) {
            reset(); single = null; skipped = 0
            if (picked.size == 1) single = ConverterEngine.Src(picked[0], "", ConverterEngine.Category.OTHER, "")
            else batch = picked
        }
    }

    // Identify a single pick off the main thread, then settle its real metadata.
    LaunchedEffect(single?.uri) {
        val u = single?.uri ?: return@LaunchedEffect
        if (single?.typeLabel?.isNotEmpty() == true) return@LaunchedEffect
        inspecting = true
        val s = withContext(Dispatchers.IO) { ConverterEngine.inspect(ctx, u) }
        srcSizeText = withContext(Dispatchers.IO) { ConverterEngine.humanSize(com.handytools.app.tools.power.FileViewer.sizeOf(ctx, u)) }
        single = s; inspecting = false
        imgTarget = if (s.category == ConverterEngine.Category.IMAGE) 1 else imgTarget
    }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { dest ->
        val file = results?.firstOrNull()
        if (dest != null && file != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching { ctx.contentResolver.openOutputStream(dest)?.use { out -> file.inputStream().use { it.copyTo(out) } } }.isSuccess
                }
                if (ok) page.saved(); savedNote = if (ok) com.handytools.app.I18n.t("Saved to the location you chose.") else "Couldn't write there — try Share instead."
            }
        }
    }

    // Save ALL converted files into a folder the user picks (SAF tree). Works API 26+, no extra deps.
    val saveTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val files = results
        if (tree != null && files != null) {
            scope.launch {
                val n = withContext(Dispatchers.IO) {
                    runCatching {
                        val cr = ctx.contentResolver
                        val dirId = android.provider.DocumentsContract.getTreeDocumentId(tree)
                        val dir = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, dirId)
                        files.count { f ->
                            val doc = android.provider.DocumentsContract.createDocument(cr, dir, mimeOf(f, resultMime), f.name)
                            doc != null && cr.openOutputStream(doc)?.use { out -> f.inputStream().use { it.copyTo(out) } } != null
                        }
                    }.getOrDefault(0)
                }
                if (n == files.size) page.saved(); savedNote = if (n == files.size) com.handytools.app.I18n.f("Saved all %@ files to the folder you chose.", n)
                    else if (n > 0) com.handytools.app.I18n.f("Saved %@ of %@ — try Share for the rest.", n, files.size)
                    else "Couldn't write there — try Share instead."
            }
        }
    }

    // ---- conversion runners ----

    fun showImages(files: List<File>, mime: String) {
        results = files.ifEmpty { null }
        resultMime = mime
        resultSummary = when {
            files.isEmpty() -> null
            files.size == 1 -> "Done · ${ConverterEngine.humanSize(files[0].length())}"
            else -> com.handytools.app.I18n.f("Done · %@ files", files.size)
        }
        error = if (files.isEmpty()) "Couldn't convert this one. The format may not be readable on this phone." else null
        working = false; progress = null
    }

    fun convertImageLike(uris: List<Uri>) {
        working = true; progress = null; reset()
        job = page.long {
            if (imgTarget == PDF_TARGET) {
                val pdf = withContext(Dispatchers.IO) { ConverterEngine.imagesToPdf(ctx, uris, quality.toInt()) }
                showImages(listOfNotNull(pdf), "application/pdf")
            } else {
                val fmt = IMAGE_FORMATS[imgTarget]
                val files = withContext(Dispatchers.IO) { uris.mapNotNull { ConverterEngine.convertImage(ctx, it, fmt, quality.toInt()) } }
                showImages(files, fmt.mime)
            }
        }
    }

    fun convertPdf(src: ConverterEngine.Src) {
        working = true; progress = null; reset()
        val fmt = if (pdfTarget == 1) ConverterEngine.ImageFormat.JPEG else ConverterEngine.ImageFormat.PNG
        job = page.long {
            val files = withContext(Dispatchers.IO) { ConverterEngine.pdfToImages(ctx, src.uri, fmt, quality.toInt(), when (pdfSharp) { 0 -> 1240; 2 -> 2480; else -> 1654 }) }
            showImages(files, fmt.mime)
        }
    }

    fun runMedia(from: Uri, out: File, mime: String, start: (Transformer.Listener) -> Transformer) {
        working = true; progress = 0f; reset()
        job = page.long {
            val why = VideoJob.run(ctx, listOf(from), out, { progress = it }, start)
            working = false; progress = null
            if (why == null) { results = listOf(out); resultMime = mime; resultSummary = "Done · ${ConverterEngine.humanSize(out.length())}" }
            else error = com.handytools.app.tools.PhoneRoom.why(ctx, com.handytools.app.I18n.f("Couldn't convert this (%@).", why))
        }
    }

    fun mediaOut(name: String): Pair<File, String> {
        if (vidMode == 1) return ConverterEngine.fresh(ctx, ConverterEngine.baseName(name), "m4a") to "audio/mp4"
        val h = VIDEO_TARGETS[vidTarget].second
        val tag = if (vidMode == 2) "muted" else if (h > 0) "${h}p" else "mp4"
        return ConverterEngine.fresh(ctx, ConverterEngine.baseName(name) + " ($tag)", "mp4") to "video/mp4"
    }
    fun startVideo(u: Uri, out: File, l: Transformer.Listener): Transformer =
        if (vidMode == 1) ConverterEngine.startAudioExport(ctx, u, out, l, AUDIO_BITRATES[audioSel].second)
        else ConverterEngine.startVideoExport(ctx, u, VIDEO_TARGETS[vidTarget].second.takeIf { it > 0 }, out, l, removeAudio = vidMode == 2)

    /** Photos and videos picked together: each kind goes to its own format, one after another. One that fails never stops the rest. */
    fun convertMixed(uris: List<Uri>) {
        working = true; progress = 0f; reset()
        job = page.long {
            val out = ArrayList<File>(); val total = uris.size
            val pics = uris.filterNot { isVideo(ctx, it) }; val vids = uris - pics.toSet()
            var done = 0
            if (pics.isNotEmpty() && imgTarget == PDF_TARGET) {
                withContext(Dispatchers.IO) { ConverterEngine.imagesToPdf(ctx, pics, quality.toInt()) }?.let { out += it }
                done = pics.size; progress = done / total.toFloat()
            } else for (u in pics) {
                withContext(Dispatchers.IO) { ConverterEngine.convertImage(ctx, u, IMAGE_FORMATS[imgTarget], quality.toInt()) }?.let { out += it }
                done++; progress = done / total.toFloat()
            }
            for (u in vids) {
                val (f, _) = mediaOut(withContext(Dispatchers.IO) { MediaEngine.displayName(ctx, u) })
                val base = done
                if (VideoJob.run(ctx, listOf(u), f, { p -> progress = (base + p) / total }) { l -> startVideo(u, f, l) } == null && f.length() > 0) out += f
                done++; progress = done / total.toFloat()
            }
            showImages(out, if (out.map { mimeOf(it, "*/*") }.distinct().size == 1) mimeOf(out[0], "*/*") else "*/*")
            val wanted = vids.size + if (imgTarget == PDF_TARGET) minOf(1, pics.size) else pics.size
            val failed = wanted - out.size
            if (out.isNotEmpty() && failed > 0) error = com.handytools.app.tools.Trouble.take() ?: com.handytools.app.I18n.f("%@ of %@ couldn't be converted and were left out.", failed, wanted)
        }
    }

    fun convert() {
        val b = batch
        val s = single
        when {
            b != null -> if (b.any { isVideo(ctx, it) }) convertMixed(b) else convertImageLike(b)
            s != null && s.category == ConverterEngine.Category.IMAGE -> convertImageLike(listOf(s.uri))
            s != null && s.category == ConverterEngine.Category.PDF -> convertPdf(s)
            s != null && s.category == ConverterEngine.Category.AUDIO -> {
                val out = ConverterEngine.fresh(ctx, ConverterEngine.baseName(s.name), "m4a")
                runMedia(s.uri, out, "audio/mp4") { l -> ConverterEngine.startAudioExport(ctx, s.uri, out, l, AUDIO_BITRATES[audioSel].second) }
            }
            s != null && s.category == ConverterEngine.Category.VIDEO -> {
                val (out, mime) = mediaOut(s.name)
                runMedia(s.uri, out, mime) { l -> startVideo(s.uri, out, l) }
            }
        }
    }

    PowerToolPage("converter", compactHeader = single != null || batch != null) {
        HPrimaryButton("Choose a file", icon = Icons.Outlined.InsertDriveFile) { pickOne.launch(arrayOf("*/*")) }
        Spacer(Modifier.height(HandyTokens.Space8))
        HSecondaryButton("Choose several photos or videos") {
            pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
        }
        NoteText(com.handytools.app.I18n.t("Photos, PDFs, sound and video. Everything stays on your phone."))

        if (inspecting) {
            Spacer(Modifier.height(HandyTokens.Space16))
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = HandyColors.Accent)
        }

        val b = batch
        val s = single

        // ---- picked summary ----
        if (b != null) {
            Spacer(Modifier.height(HandyTokens.Space12))
            val sub = com.handytools.app.I18n.t("Convert each, or combine into one PDF") +
                if (skipped > 0) com.handytools.app.I18n.f(" · Skipped, not pictures: %@. Convert those one at a time", skipped) else ""
            val vids = b.count { isVideo(ctx, it) }
            PickedCard(if (vids == 0) com.handytools.app.I18n.f("Pictures selected: %@", b.size) else if (vids == b.size) com.handytools.app.I18n.f("%@ videos selected", vids) else com.handytools.app.I18n.f("%@ photos and %@ videos selected", b.size - vids, vids),
                if (vids == 0) sub else "Each one is converted on its own")
        } else if (s != null && s.typeLabel.isNotEmpty()) {
            Spacer(Modifier.height(HandyTokens.Space12))
            PickedCard(s.name, s.typeLabel + (srcSizeText?.let { " · $it" } ?: ""))
        }

        // ---- target chooser ----
        val mixed = b != null && b.any { isVideo(ctx, it) } && b.any { !isVideo(ctx, it) }
        val category = when {
            b != null -> if (b.all { isVideo(ctx, it) }) ConverterEngine.Category.VIDEO else ConverterEngine.Category.IMAGE
            s != null && s.typeLabel.isNotEmpty() -> s.category
            else -> null
        }

        // What's it for? — job-worded targets that set the format for you (the chips below still change it).
        if (category != null) {
            SectionLabel(com.handytools.app.I18n.t("What's it for?"))
            ChipRow {
                FormatPurpose.all.forEach { p ->
                    val on = imgTarget == p.imgTarget && vidMode == p.vidMode
                    HChip(com.handytools.app.I18n.t(p.name), on) { imgTarget = p.imgTarget; vidMode = p.vidMode; reset() }
                }
            }
            Spacer(Modifier.height(HandyTokens.Space8))
        }

        for (shownFor in if (mixed) listOf(ConverterEngine.Category.IMAGE, ConverterEngine.Category.VIDEO) else listOf(category)) when (shownFor) {
            ConverterEngine.Category.IMAGE -> {
                SectionLabel(if (mixed) "Photos to" else "Convert to")
                ChipRow {
                    IMAGE_FORMATS.forEachIndexed { i, f -> HChip(f.label, imgTarget == i) { imgTarget = i; reset() } }
                    HChip(if (b != null) "Combine → PDF" else "PDF", imgTarget == PDF_TARGET) { imgTarget = PDF_TARGET; reset() }
                }
                if (imgTarget == 1 || imgTarget == 2 || imgTarget == PDF_TARGET) {
                    SliderRow("Quality", "${quality.toInt()}", quality, { quality = it }, 20f..100f)
                }
            }
            ConverterEngine.Category.PDF -> {
                SectionLabel("Convert pages to")
                ChipRow {
                    HChip("PNG", pdfTarget == 0) { pdfTarget = 0; reset() }
                    HChip("JPEG", pdfTarget == 1) { pdfTarget = 1; reset() }
                }
                SectionLabel("Sharpness")
                ChipRow {
                    HChip("Standard · 150 dpi", pdfSharp == 0) { pdfSharp = 0; reset() }
                    HChip("Sharp · 200 dpi", pdfSharp == 1) { pdfSharp = 1; reset() }
                    HChip("Print · 300 dpi", pdfSharp == 2) { pdfSharp = 2; reset() }
                }
                if (pdfTarget == 1) SliderRow("Quality", "${quality.toInt()}", quality, { quality = it }, 20f..100f)
            }
            ConverterEngine.Category.AUDIO -> {
                SectionLabel("Convert to")
                ChipRow {
                    HChip("M4A (AAC)", true) { }
                }
                SectionLabel("Quality")
                ChipRow {
                    AUDIO_BITRATES.forEachIndexed { i, (label, _) -> HChip(label, audioSel == i) { audioSel = i; reset() } }
                }
            }
            ConverterEngine.Category.VIDEO -> {
                SectionLabel(if (mixed) "Videos to" else "Convert to")
                ChipRow {
                    HChip("MP4 video", vidMode == 0) { vidMode = 0; reset() }
                    HChip("Muted MP4", vidMode == 2) { vidMode = 2; reset() }
                    HChip("Audio only · M4A", vidMode == 1) { vidMode = 1; reset() }
                }
                if (vidMode != 1) {
                    SectionLabel("Resolution (H.264)")
                    ChipRow {
                        VIDEO_TARGETS.forEachIndexed { i, (label, _) -> HChip(label, vidTarget == i) { vidTarget = i; reset() } }
                    }
                } else {
                    SectionLabel("Audio quality")
                    ChipRow { AUDIO_BITRATES.forEachIndexed { i, (label, _) -> HChip(label, audioSel == i) { audioSel = i; reset() } } }
                }
            }
            ConverterEngine.Category.OTHER -> {
                Spacer(Modifier.height(HandyTokens.Space8))
                NoteText(com.handytools.app.I18n.f("I can't convert a \"%@\" yet — the converter handles images, PDFs, audio and video. Open it in the File Viewer to read it, or pick a different file.", s?.typeLabel ?: "file"))
            }
            null -> {}
        }

        // ---- convert button ----
        if (category != null && category != ConverterEngine.Category.OTHER) {
            Spacer(Modifier.height(HandyTokens.Space16))
            if (results == null || working) HPrimaryButton(if (working) "Converting…" else "Convert", enabled = !working) { convert() }
            else HSecondaryButton("Convert again", Modifier.fillMaxWidth()) { convert() }
        }

        // ---- progress ----
        if (working) {
            Spacer(Modifier.height(HandyTokens.Space12))
            val began = remember { System.currentTimeMillis() }
            com.handytools.app.ui.WorkProgress("Converting…", ((progress ?: 0f) * 10_000).toInt(), if ((progress ?: 0f) > 0f) 10_000 else 0, began)
            com.handytools.app.ui.HTextButton("Stop", Modifier.fillMaxWidth().testTag("convert-stop")) { job?.cancel(); job = null; working = false; progress = null }
        }

        // ---- error ----
        error?.let {
            Spacer(Modifier.fillMaxWidth().comeIntoView(it, 90).height(HandyTokens.Space12))
            Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodyMedium, color = HandyColors.Danger)
        }

        // ---- result ----
        val out = results
        if (!working && out != null) {
            Spacer(Modifier.height(HandyTokens.Space16))
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(HandyTokens.Space16)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(28.dp), tint = HandyColors.Success)
                        Spacer(Modifier.width(HandyTokens.Space12))
                        Column(Modifier.weight(1f)) {
                            Text(com.handytools.app.I18n.t("Converted"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            resultSummary?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
                        }
                    }
                    // Preview the actual output before saving/sharing — a thumbnail of the first result.
                    Spacer(Modifier.height(HandyTokens.Space12))
                    if (out.size == 1 && resultMime.startsWith("audio/")) com.handytools.app.tools.audio.PlayRow(out.first())
                    else if (out.size == 1 && resultMime.startsWith("video/")) com.handytools.app.tools.studio.ResultPlayer(out.first(), "converted-video")
                    else ConvertedPreview(out.first(), mimeOf(out.first(), resultMime), extra = out.size - 1)
                    Spacer(Modifier.height(HandyTokens.Space12))
                    if (out.size == 1) {
                        HPrimaryButton("Save", icon = Icons.Outlined.Download) { saver.launch(out.first().name) }
                    } else {
                        HPrimaryButton(com.handytools.app.I18n.f("Save all %@", out.size), icon = Icons.Outlined.Download) { saveTree.launch(null) }
                    }
                    Spacer(Modifier.height(HandyTokens.Space8))
                    HSecondaryButton(if (out.size == 1) "Share" else "Share all ${out.size}") {
                        if (out.size == 1) Share.file(ctx, out.first(), resultMime) else Share.files(ctx, out, resultMime)
                    }
                    if (out.size > 1) com.handytools.app.ui.HTextButton("See them all") { com.handytools.app.tools.LookFirst.show(out, resultMime) }
                    if (out.size > 1) NoteText(com.handytools.app.I18n.t("“Save all” writes every file to a folder you pick; Share hands them all over at once."))
                    savedNote?.let { NoteText(it) }
                }
            }
        }
    }
}

/** Preview of the converted output — an image/PDF-page/video-frame thumbnail, so the user sees the
 *  real result before saving or sharing. Falls back to a labelled tile for audio / unpreviewable types. */
@Composable
private fun ConvertedPreview(file: File, mime: String, extra: Int) {
    val ctx = LocalContext.current
    var bmp by remember(file.path, mime) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var loading by remember(file.path, mime) { mutableStateOf(true) }
    LaunchedEffect(file.path, mime) {
        bmp = withContext(Dispatchers.IO) { loadPreviewBitmap(file, mime) }
        loading = false
    }
    Box(
        Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(12.dp))
            .background(if (Handy.palette.isDark) Color(0xFF101014) else Color(0xFFEFF0F6)),
        contentAlignment = Alignment.Center
    ) {
        val b = bmp
        when {
            loading -> CircularProgressIndicator(color = HandyColors.Accent)
            b != null -> Image(b.asImageBitmap(), com.handytools.app.I18n.t("Converted preview"), Modifier.fillMaxWidth().height(200.dp), contentScale = ContentScale.Fit)
            mime.startsWith("audio/") -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.GraphicEq, null, Modifier.size(40.dp), tint = HandyColors.Accent)
                Spacer(Modifier.height(HandyTokens.Space8))
                Text(com.handytools.app.I18n.t("Audio ready — tap Share to play"), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
            }
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.InsertDriveFile, null, Modifier.size(40.dp), tint = HandyColors.Accent)
                Spacer(Modifier.height(HandyTokens.Space8))
                Text(com.handytools.app.I18n.t("Ready to save"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            }
        }
        if (extra > 0) {
            Box(
                Modifier.align(Alignment.BottomEnd).padding(HandyTokens.Space8)
                    .clip(RoundedCornerShape(50)).background(Color(0xCC000000)).padding(horizontal = 10.dp, vertical = 4.dp)
            ) { Text("+$extra more", style = MaterialTheme.typography.labelSmall, color = Color.White) }
        }
    }
}

/** Decode a small preview bitmap for the converted output, off the main thread. */
private fun loadPreviewBitmap(file: File, mime: String): android.graphics.Bitmap? = runCatching {
    when {
        mime.startsWith("image/") -> {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, o)
            val sample = (maxOf(o.outWidth, o.outHeight) / 1200).coerceAtLeast(1)
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        }
        mime == "application/pdf" -> {
            android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                android.graphics.pdf.PdfRenderer(pfd).use { r ->
                    if (r.pageCount == 0) null else r.openPage(0).use { pg ->
                        val w = 1240; val h = (w * pg.height.toFloat() / pg.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
                        val out = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                        out.eraseColor(android.graphics.Color.WHITE)
                        pg.render(out, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        out
                    }
                }
            }
        }
        mime.startsWith("video/") -> {
            val mr = android.media.MediaMetadataRetriever()
            try { mr.setDataSource(file.path); mr.getFrameAtTime(0) } finally { mr.release() }
        }
        else -> null
    }
}.getOrNull()

@Composable
private fun PickedCard(title: String, subtitle: String) {
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(HandyTokens.Space16)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.InsertDriveFile, null, Modifier.size(28.dp), tint = HandyColors.Accent)
                Spacer(Modifier.width(HandyTokens.Space12))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 2)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                }
            }
        }
    }
}
