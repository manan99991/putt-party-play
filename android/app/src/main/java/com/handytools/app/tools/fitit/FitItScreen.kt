package com.handytools.app.tools.fitit

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.tools.pdf.PdfCore
import com.handytools.app.tools.power.MediaEngine
import com.handytools.app.tools.studio.ResultPlayer
import com.handytools.app.ui.ChipRow
import com.handytools.app.ui.DoneNotice
import com.handytools.app.ui.ExampleCard
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkProgress
import com.handytools.app.ui.rememberCamera
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class FitKind { PHOTO, VIDEO, PDF }

/**
 * Fit Under a Limit (the iPhone's Fit It): a photo, video or PDF in; tap where it's going (or the exact limit); get a
 * copy that lands just under it, as sharp as the limit allows. The result is previewed — the photo, the first page or
 * the video playing — before Share (first, it's for sending) or Save.
 */
@Composable
fun FitItScreen() {
    val ctx = LocalContext.current
    // Kept by the app, so a job carries on when this page is closed.
    val page = com.handytools.app.tools.rememberKeptPage("fitit")
    val scope = page.scope
    var kind by page.keep("kind") { mutableStateOf<FitKind?>(null) }
    var uri by page.keep("uri") { mutableStateOf<Uri?>(null) }
    var pdf by page.keep("pdf") { mutableStateOf<File?>(null) }
    var srcName by page.keep("srcName") { mutableStateOf("") }
    var srcBytes by page.keep("srcBytes") { mutableLongStateOf(0L) }
    var target by page.keep("target") { mutableLongStateOf(2_000_000L) }
    var custom by page.keep("custom") { mutableStateOf("") }
    var mb by page.keep("mb") { mutableStateOf(true) }
    var job by page.keep("job") { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var working by page.keep("working") { mutableStateOf(false) }
    var progress by page.keep("progress") { mutableFloatStateOf(0f) }
    var started by page.keep("started") { mutableLongStateOf(0L) }
    var note by page.keep("note") { mutableStateOf<String?>(null) }
    var outFile by page.keep("outFile") { mutableStateOf<File?>(null) }
    page.hold { com.handytools.app.tools.KeptPage.Made(listOfNotNull(outFile)) }
    var outPreview by page.keep("outPreview") { mutableStateOf<Bitmap?>(null) }
    var info by page.keep("info") { mutableStateOf<String?>(null) }
    var fits by page.keep("fits") { mutableStateOf(true) }

    fun reset() { outFile = null; outPreview = null; info = null; note = null; fits = true }
    fun take(u: Uri, k: FitKind) {
        reset(); uri = u; kind = k; pdf = null
        srcName = MediaEngine.displayName(ctx, u); srcBytes = MediaEngine.sizeOf(ctx, u)
        if (k == FitKind.VIDEO && target < 1_000_000L) target = 16_000_000L
    }
    val camera = rememberCamera { take(it, FitKind.PHOTO) }
    val media = com.handytools.app.tools.rememberLinePhotos(setOf(com.handytools.app.tools.builder.Kind.IMAGE, com.handytools.app.tools.builder.Kind.VIDEO), busy = { working }) { u ->
        if (u != null) take(u, if ((ctx.contentResolver.getType(u) ?: "").startsWith("video")) FitKind.VIDEO else FitKind.PHOTO)
    }
    val pickPdf = com.handytools.app.tools.rememberLineFiles(setOf(com.handytools.app.tools.builder.Kind.PDF), busy = { working }) { u ->
        if (u != null) {
            reset(); kind = FitKind.PDF; uri = u; srcName = PdfCore.name(ctx, u) + ".pdf"; srcBytes = 0L   // not the last file's size while this one is read
            scope.launch { pdf = withContext(Dispatchers.IO) { PdfCore.copy(ctx, u) }; srcBytes = pdf?.length() ?: 0L
                if (pdf == null) { note = I18n.t("Couldn't read that PDF."); kind = null } }
        }
    }

    val saveDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { d ->
        val f = outFile
        if (d != null && f != null) page.saved()
        if (d != null && f != null) runCatching { ctx.contentResolver.openOutputStream(d)?.use { o -> f.inputStream().use { i -> i.copyTo(o) } } }
    }

    PowerToolPage("fitit", compactHeader = uri != null) {
        val k = kind
        if (k == null) {
            HPrimaryButton("From Photos") { media.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HSecondaryButton("Take a photo", Modifier.weight(1f).testTag("tool-camera")) { camera() }
                HSecondaryButton("Choose a PDF", Modifier.weight(1f).testTag("fitit-pdf")) { pickPdf.launch(arrayOf("application/pdf")) }
            }
            note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = com.handytools.app.ui.HandyColors.Danger, modifier = Modifier.padding(top = 6.dp)) }
            Text(I18n.t("Typical limits: email 25 MB, most portals 2 MB, government photo uploads 50–200 KB."),
                fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 8.dp))
            ExampleCard("A 4.8 MB phone photo for a 240 KB visa form: full size kept, 236 KB, still sharp.") {
                Column {
                    Text("IMG_2041.jpg · 4.8 MB → 236 KB", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                    Text(I18n.t("Fits — 95% smaller"), fontSize = 13.sp, color = Color(0xFF22C55E))
                }
            }
            return@PowerToolPage
        }
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text(srcName, fontWeight = FontWeight.SemiBold, maxLines = 1, color = MaterialTheme.colorScheme.onBackground)
                Text(if (srcBytes > 0) I18n.t("Now") + " " + FitPlan.format(srcBytes) else I18n.t("Reading it…"), fontSize = 13.sp, color = Handy.palette.textSecondary)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(I18n.t("Where is it going?"), fontSize = 13.sp, color = Handy.palette.textSecondary)
        Spacer(Modifier.height(6.dp))
        val places = FitPlan.places.filter { k != FitKind.VIDEO || FitPlan.forVideo(it.bytes) }
        ChipRow { places.forEach { p -> HChip(I18n.t(p.name) + " · " + FitPlan.format(p.bytes), target == p.bytes && custom.isEmpty()) { target = p.bytes; custom = ""; reset() } } }
        Spacer(Modifier.height(8.dp))
        Text(I18n.t("Or the exact limit:"), fontSize = 13.sp, color = Handy.palette.textSecondary)
        Spacer(Modifier.height(6.dp))
        ChipRow { FitPlan.presets.filter { k != FitKind.VIDEO || FitPlan.forVideo(it.second) }.forEach { (label, b) -> HChip(label, target == b && custom.isEmpty()) { target = b; custom = ""; reset() } } }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(custom, { custom = it; FitPlan.custom(it, mb)?.let { v -> target = v }; reset() }, singleLine = true, label = { Text(I18n.t("Custom")) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
            com.handytools.app.ui.ChipFlow(Modifier.width(130.dp).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HChip("MB", mb) { mb = true; FitPlan.custom(custom, true)?.let { target = it } }
                HChip("KB", !mb) { mb = false; FitPlan.custom(custom, false)?.let { target = it } }
            }
        }
        note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = com.handytools.app.ui.HandyColors.Danger, modifier = Modifier.padding(top = 6.dp)) }
        Spacer(Modifier.height(12.dp))
        if (working) {
            WorkProgress(if (k == FitKind.VIDEO) "Fitting your video…" else "Fitting…", (progress * 10_000).toInt(), if (progress > 0f) 10_000 else 0, started)
            HTextButton(I18n.t("Stop"), Modifier.fillMaxWidth().testTag("fitit-stop")) { job?.cancel(); job = null; working = false }
        }
        val out = outFile
        if (out == null) HPrimaryButton(if (working) "Working…" else I18n.t("Fit under") + " " + FitPlan.format(target), enabled = !working && target > 0, modifier = Modifier.testTag("fitit-go")) {
            working = true; progress = 0f; started = System.currentTimeMillis(); reset()
            val t = target; val u = uri
            job = page.long {
                when (k) {
                    FitKind.PHOTO -> {
                        val img = withContext(Dispatchers.IO) { u?.let { MediaEngine.loadImage(ctx, it, 6000) } }
                        val r = img?.let { withContext(Dispatchers.Default) { FitEngine.photo(it.bitmap, if (srcBytes > 0) minOf(t, srcBytes) else t) { p -> progress = p } } }
                        if (r == null) note = I18n.f("Couldn't get this photo under %@ without ruining it. Try a slightly larger limit.", FitPlan.format(t))
                        else {
                            val f = File(File(ctx.cacheDir, "fitit").also { it.mkdirs() }, MediaEngine.baseName(srcName) + " (fitted).jpg").also { it.writeBytes(r.bytes) }
                            outPreview = withContext(Dispatchers.Default) { android.graphics.BitmapFactory.decodeByteArray(r.bytes, 0, r.bytes.size) }
                            val full = r.width == (img?.bitmap?.width ?: r.width)
                            info = I18n.t(if (full) "Full size kept" else "Resized to fit") + " · ${r.width} × ${r.height} · ${r.quality}% " + I18n.t("quality")
                            outFile = f
                        }
                    }
                    FitKind.PDF -> {
                        val src = pdf
                        val f = File(File(ctx.cacheDir, "fitit").also { it.mkdirs() }, MediaEngine.baseName(srcName) + " (fitted).pdf")
                        val how = src?.let { s -> withContext(Dispatchers.IO) { PdfShrink.fit(ctx, s, t, f) { d, n -> progress = d.toFloat() / n } } }
                        if (how == null) note = I18n.f("Couldn't get this PDF under %@. Try a larger limit or fewer pages.", FitPlan.format(t))
                        else { outPreview = withContext(Dispatchers.IO) { PdfCore.render(f, 0, 900) }; info = when (how) {
                                PdfShrink.How.AS_IT_WAS -> I18n.t("It was already under the limit, so nothing was changed.")
                                PdfShrink.How.PICTURES -> I18n.t("Only the pictures inside were made smaller. The words are as they were.")
                                PdfShrink.How.DRAWN_WITH_WORDS -> I18n.t("To reach this size the pages became pictures. Their words can still be searched and copied.")
                                PdfShrink.How.DRAWN -> I18n.t("Pages are flattened to reach the size, so text won't be selectable in the copy.")
                            }; outFile = f }
                    }
                    FitKind.VIDEO -> {
                        val r = u?.let { FitEngine.video(ctx, it, t) { p -> progress = p } }
                        if (r == null) note = I18n.t(com.handytools.app.tools.PhoneRoom.why(ctx, "Couldn't process this video — it may be protected or damaged."))
                        else {
                            fits = r.fits; outFile = r.file
                            if (!r.fits) info = I18n.f("Smallest without wrecking it. To get under %@, trim it shorter first.", FitPlan.format(t))
                        }
                    }
                }
                working = false
            }
        } else {
            val bytes = out.length()
            Text((if (fits) I18n.t("Fits") else I18n.t("Smallest")) + " — " + FitPlan.format(bytes), fontWeight = FontWeight.Bold, fontSize = 18.sp,
                color = if (fits) Color(0xFF22C55E) else MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("fitit-result"))
            Text(I18n.t("Down from") + " " + FitPlan.format(srcBytes) + " · " + FitPlan.saved(srcBytes, bytes) + "% " + I18n.t("smaller"), fontSize = 13.sp, color = Handy.palette.textSecondary)
            info?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = Handy.palette.textSecondary) }
            Spacer(Modifier.height(8.dp))
            if (k == FitKind.VIDEO) ResultPlayer(out, "fitit-player")
            else outPreview?.let { b -> Image(remember(b) { b.asImageBitmap() }, I18n.t("Preview"), contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, Handy.palette.border, RoundedCornerShape(12.dp))) }
            Spacer(Modifier.height(10.dp))
            val mime = when (k) { FitKind.PHOTO -> "image/jpeg"; FitKind.VIDEO -> "video/mp4"; FitKind.PDF -> "application/pdf" }
            HPrimaryButton("Share", modifier = Modifier.testTag("fitit-share")) { Share.file(ctx, out, mime) }
            Spacer(Modifier.height(8.dp))
            HSecondaryButton(if (k == FitKind.PDF) "Save to my files" else "Save to Photos") {
                if (k == FitKind.PDF) saveDoc.launch(out.name)
                else {
                    val ok = MediaEngine.saveToGallery(ctx, out.name, mime, if (k == FitKind.VIDEO) MediaEngine.Kind.VIDEO else MediaEngine.Kind.IMAGE, file = out) != null
                    if (ok) page.saved(); note = I18n.t(if (ok) "Saved to Photos." else "Couldn't save it. Try Share instead.")
                }
            }
            HTextButton(I18n.t("Try another limit")) { reset() }
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HSecondaryButton("Another photo", Modifier.weight(1f)) { media.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
            HSecondaryButton("Another PDF", Modifier.weight(1f)) { pickPdf.launch(arrayOf("application/pdf")) }
        }
    }
}
