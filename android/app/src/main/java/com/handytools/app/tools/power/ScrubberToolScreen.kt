package com.handytools.app.tools.power

import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import com.handytools.app.tools.Share
import com.handytools.app.ui.BigToggle
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HandyTokens
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.PreviewBox
import com.handytools.app.ui.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.ui.platform.testTag

/** One picked photo: the loaded bitmap plus the faces and text found in it (bitmap pixel coords). */
private class Shot(val uri: Uri, val bitmap: Bitmap, val faces: List<Rect>, val text: List<Rect>, val hasLocation: Boolean, /** Android keeps the place from us. */ val hidden: Boolean)

/**
 * Scrubber. Hand it a photo (or several) and it finds every face and every piece of text — licence
 * plates, names, addresses, card and account numbers are all text — and paints them out, then writes
 * a clean copy with no location or metadata. Drag on the image to hide anything the detector missed.
 * Everything runs on your phone; nothing is uploaded and it never costs you a credit.
 */
@OptIn(UnstableApi::class)
@Composable
fun ScrubberToolScreen() {
    val ctx = LocalContext.current
    // Kept by the app, so a job carries on when this page is closed.
    val page = com.handytools.app.tools.rememberKeptPage("scrubber")
    val scope = page.scope

    val shots = page.keep("shots") { mutableStateListOf<Shot>() }
    val manual = page.keep("manual") { mutableStateMapOf<Uri, SnapshotStateList<Rect>>() }
    var current by page.keep("current") { mutableIntStateOf(0) }

    var hideFaces by page.keep("hideFaces") { mutableStateOf(true) }
    var hideText by page.keep("hideText") { mutableStateOf(true) }
    // A finger on the photo scrolls the page; only with the brush on does it paint.
    var brush by page.keep("brush") { mutableStateOf(false) }
    var job by page.keep("job") { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var started by page.keep("started") { mutableStateOf(0L) }
    var style by page.keep("style") { mutableStateOf(ScrubberEngine.HideStyle.BLOCK) }

    var loading by page.keep("loading") { mutableStateOf(false) }
    var status by page.keep("status") { mutableStateOf<String?>(null) }

    // Preview of the currently selected shot, re-scrubbed whenever a toggle, style or brush changes.
    var preview by page.keep("preview") { mutableStateOf<Bitmap?>(null) }
    var manualRev by page.keep("manualRev") { mutableIntStateOf(0) }

    // --- video state (best-effort path) ---
    var videoUri by page.keep("videoUri") { mutableStateOf<Uri?>(null) }
    var videoWorking by page.keep("videoWorking") { mutableStateOf(false) }
    var videoProgress by page.keep("videoProgress") { mutableStateOf<Float?>(null) }
    var videoStatus by page.keep("videoStatus") { mutableStateOf<String?>(null) }
    var videoOut by page.keep("videoOut") { mutableStateOf<File?>(null) }
    page.hold { com.handytools.app.tools.KeptPage.Made(listOfNotNull(videoOut)) }
    // Found things the person tapped to show again, by photo and place in the list ("f0" a face, "t3" some words).
    val shownAgain = page.keep("shownAgain") { mutableStateListOf<Pair<Uri, String>>() }

    fun rectsFor(shot: Shot): List<Rect> {
        val out = ArrayList<Rect>()
        if (hideFaces) shot.faces.forEachIndexed { i, b -> if (shot.uri to "f$i" !in shownAgain) out.add(b) }
        if (hideText) shot.text.forEachIndexed { i, b -> if (shot.uri to "t$i" !in shownAgain) out.add(b) }
        manual[shot.uri]?.let { out.addAll(it) }
        return out
    }

    /** Everything found on [shot] that the switches cover, with its id. */
    fun found(shot: Shot): List<Pair<String, Rect>> =
        (if (hideFaces) shot.faces.mapIndexed { i, b -> "f$i" to b } else emptyList()) + (if (hideText) shot.text.mapIndexed { i, b -> "t$i" to b } else emptyList())

    fun usePhotos(picked: List<Uri>?) {
        if (picked.isNullOrEmpty()) return
        videoUri = null; videoStatus = null
        loading = true; status = null
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                picked.mapNotNull { uri ->
                    val bmp = ScrubberEngine.loadBitmap(ctx, uri)?.takeUnless { com.handytools.app.tools.DamagedPhoto.looks(ctx, uri) } ?: return@mapNotNull null
                    val faces = ScrubberEngine.detectFaces(bmp)
                    val text = ScrubberEngine.detectText(bmp)
                    com.handytools.app.tools.shrink.Keepsake.photoPlace(ctx, uri).let { Shot(uri, bmp, faces, text, it == true, it == null) }
                }
            }
            loading = false
            val bad = picked.size - loaded.size
            if (loaded.isEmpty()) { status = "Couldn't open those images — try a different photo."; return@launch }
            shots.clear(); manual.clear(); shownAgain.clear(); shots.addAll(loaded); current = 0; brush = false
            if (bad > 0) status = if (bad == 1) "One photo couldn't be opened. It may be damaged." else com.handytools.app.I18n.f("%@ photos couldn't be opened. They may be damaged.", bad)
        }
    }
    val imagePicker = com.handytools.app.tools.rememberManyFiles(setOf(com.handytools.app.tools.builder.Kind.IMAGE)) { picked -> usePhotos(picked) }
    val camera = com.handytools.app.ui.rememberCamera { usePhotos(listOf(it)) }

    val openRoute = com.handytools.app.LocalOpenTool.current
    val videoPicker = com.handytools.app.tools.rememberLineFiles(setOf(com.handytools.app.tools.builder.Kind.VIDEO), busy = { videoWorking }) { picked ->
        if (picked == null) return@rememberLineFiles
        if (LegacyVideo.sendIfOld(ctx, picked, openRoute)) return@rememberLineFiles
        shots.clear(); manual.clear(); preview = null
        videoUri = picked; videoStatus = null; videoProgress = null; videoOut = null
    }

    /** Every photo, as it will look, into Photos: Save means what Share all means. */
    fun saveAll() {
        loading = true
        scope.launch {
            val n = withContext(Dispatchers.IO) { shots.count { shot ->
                val f = ScrubberEngine.writeBitmap(ctx, ScrubberEngine.scrub(shot.bitmap, rectsFor(shot), style), png = false)
                f != null && MediaEngine.saveToGallery(ctx, f.name, "image/jpeg", MediaEngine.Kind.IMAGE, file = f) != null
            } }
            loading = false
            status = if (n == shots.size) "Saved to Photos, with no location or hidden details." else "Couldn't save it. Try Share instead."
        }
    }

    // Recompute the preview for the selected shot off the main thread.
    LaunchedEffect(shots.size, current, hideFaces, hideText, style, manualRev) {
        val shot = shots.getOrNull(current) ?: run { preview = null; return@LaunchedEffect }
        preview = withContext(Dispatchers.IO) { ScrubberEngine.scrub(shot.bitmap, rectsFor(shot), style) }
    }

    fun shareAll() {
        if (shots.isEmpty()) return
        loading = true
        scope.launch {
            val files = withContext(Dispatchers.IO) {
                shots.mapNotNull { shot ->
                    val scrubbed = ScrubberEngine.scrub(shot.bitmap, rectsFor(shot), style)
                    ScrubberEngine.writeBitmap(ctx, scrubbed, png = false)
                }
            }
            loading = false
            if (files.isEmpty()) { status = "Couldn't prepare the images to share." } else Share.files(ctx, files, "image/jpeg")
        }
    }

    fun scrubVideo() {
        val src = videoUri ?: return
        videoWorking = true; videoProgress = 0f; videoStatus = null; videoOut = null
        started = System.currentTimeMillis()
        job = page.long {
            val out = File(ctx.cacheDir, "Scrubbed-${System.currentTimeMillis()}.mp4")
            val r = ScrubberEngine.scrubVideo(ctx, src, out, hideFaces, hideText) { videoProgress = it }
            val why = r.why
            videoWorking = false; videoProgress = null
            if (why == null) { videoOut = out; videoStatus = if (r.found || (!hideFaces && !hideText)) "Watch it through before you share it." else "No faces or words were found to hide. The location and other hidden details are gone. Watch it before you share it." }
            else videoStatus = com.handytools.app.tools.PhoneRoom.why(ctx, com.handytools.app.I18n.f("Couldn't process this clip (%@). Try a shorter video.", why))
        }
    }

    PowerToolPage("scrubber", compactHeader = shots.isNotEmpty() || videoUri != null) {
        com.handytools.app.tools.AskForWork(if (shots.isEmpty()) null else listOf(shots.map { it.uri }, manual.values.map { it.size }, shownAgain.toList(), hideFaces, hideText, style))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            HPrimaryButton("Pick photos", Modifier.weight(1.3f)) {
                imagePicker.launch(arrayOf("image/*"))
            }
            HSecondaryButton(com.handytools.app.I18n.t("Camera"), Modifier.weight(1f).testTag("tool-camera")) { camera() }
            HSecondaryButton("Video", Modifier.weight(1f)) {
                videoPicker.launch(arrayOf("video/*"))
            }
        }
        NoteText(com.handytools.app.I18n.t("Faces, number plates, names, addresses and account numbers are painted out. The copy also forgets where it was taken."))

        if (shots.isEmpty()) status?.let { Spacer(Modifier.height(HandyTokens.Space8)); Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }

        // ---------------- location card (photo) ----------------
        shots.getOrNull(current)?.let { shot ->
            Spacer(Modifier.height(HandyTokens.Space8))
            Text(
                com.handytools.app.I18n.t(if (shot.hidden) "This photo may contain your location. Android keeps it from Tenzy, and the clean copy won't have it." else ScrubberEngine.locationNote(shot.hasLocation)),
                style = MaterialTheme.typography.titleSmall,
                color = if (shot.hasLocation) HandyColors.Accent else Handy.palette.textSecondary,
            )
            if (shot.hasLocation) Text(
                com.handytools.app.I18n.t("The clean copy never carries it."),
                style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary,
            )
        }

        // ---------------- photo path ----------------
        if (loading && shots.isEmpty() && videoUri == null) {
            Spacer(Modifier.height(HandyTokens.Space24))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = HandyColors.Accent) }
        }

        val shot = shots.getOrNull(current)
        if (shot != null) {
            Spacer(Modifier.height(HandyTokens.Space12))
            if (shots.size > 1) {
                com.handytools.app.ui.ChipRow {
                    shots.forEachIndexed { i, _ -> HChip("Photo ${i + 1}", i == current) { current = i } }
                }
                Spacer(Modifier.height(HandyTokens.Space8))
            }

            val shown = preview ?: shot.bitmap
            val list = manual.getOrPut(shot.uri) { mutableStateListOf() }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val wPx = with(LocalDensity.current) { maxWidth.toPx() }
                val scale = shown.width / wPx // bitmap px per screen px
                val brushPx = (shown.width * 0.08f).toInt().coerceAtLeast(16)
                var dragPx by remember(shot.uri) { mutableStateOf(0) }
                Box(
                    Modifier.fillMaxWidth().aspectRatio(shown.width.toFloat() / shown.height)
                        .clip(RoundedCornerShape(16.dp)).background(HandyColors.SurfaceDark).testTag("scrub-photo")
                        // Tap something found to show it again, tap it again to hide it.
                        .pointerInput(shot.uri, hideFaces, hideText) {
                            detectTapGestures { at ->
                                val x = (at.x * scale).toInt(); val y = (at.y * scale).toInt()
                                val hit = found(shot).filter { it.second.contains(x, y) }.minByOrNull { it.second.width().toLong() * it.second.height() } ?: return@detectTapGestures
                                val id = shot.uri to hit.first
                                if (!shownAgain.remove(id)) shownAgain.add(id)
                                manualRev++
                            }
                        }
                        .pointerInput(shot.uri, brush) {
                            if (brush) detectDragGestures(
                                onDragEnd = { manualRev++ },
                            ) { change, _ ->
                                change.consume()
                                val bx = (change.position.x * scale).toInt()
                                val by = (change.position.y * scale).toInt()
                                list.add(ScrubberEngine.brushRect(bx, by, brushPx))
                                dragPx++
                            }
                        }
                ) {
                    Image(shown.asImageBitmap(), com.handytools.app.I18n.t("Scrubbed preview"), Modifier.matchParentSize())
                    // Live feedback while dragging: translucent accent boxes the brush is laying down
                    // (the real pixelation is baked into the preview on drag end).
                    Canvas(Modifier.matchParentSize()) {
                        @Suppress("UNUSED_EXPRESSION") dragPx // read so the canvas redraws mid-drag
                        // Green round what's hidden, grey round what they chose to show.
                        for ((id, r) in found(shot)) {
                            val off = shot.uri to id in shownAgain
                            // Until the painted-out copy is drawn, what will be hidden is covered here: it is never readable under "Hiding".
                            if (!off && preview == null) drawRect(androidx.compose.ui.graphics.Color.Black, topLeft = Offset(r.left / scale, r.top / scale), size = Size(r.width() / scale, r.height() / scale))
                            drawRect(if (off) androidx.compose.ui.graphics.Color.Gray else HandyColors.Accent, topLeft = Offset(r.left / scale, r.top / scale),
                                size = Size(r.width() / scale, r.height() / scale), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                        }
                        for (r in list) {
                            drawRect(
                                HandyColors.Accent.copy(alpha = 0.28f),
                                topLeft = Offset(r.left / scale, r.top / scale),
                                size = Size(r.width() / scale, r.height() / scale),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(HandyTokens.Space8))
            Text(
                if (rectsFor(shot).size == 1) com.handytools.app.I18n.t("Hiding 1 area. Tap it to show it.") else com.handytools.app.I18n.f("Hiding %@ areas. Tap one to show it.", rectsFor(shot).size),
                style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary,
            )
            Spacer(Modifier.height(HandyTokens.Space8))
            HChip(if (brush) "Brush on: paint over the photo" else "Hide more with your finger", brush) { brush = !brush }
            if (list.isNotEmpty()) {
                Spacer(Modifier.height(HandyTokens.Space8))
                HSecondaryButton("Clear my brush strokes") { list.clear(); manualRev++ }
            }

            Spacer(Modifier.height(HandyTokens.Space12))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                HPrimaryButton(if (shots.size > 1) "Save all" else "Save", Modifier.weight(1f).testTag("scrub-save"), enabled = !loading && preview != null, icon = Icons.Outlined.Save) { saveAll() }
                HSecondaryButton(if (shots.size > 1) "Share all" else "Share", Modifier.weight(1f), enabled = !loading) { shareAll() }
            }
            status?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = HandyTokens.Space8).testTag("scrub-status")) }
        }

        // ---------------- toggles (shared by photo + video) ----------------
        if (shots.isNotEmpty() || videoUri != null) {
            Spacer(Modifier.height(HandyTokens.Space8))
            SectionLabel("What to hide")
            BigToggle("Hide faces", hideFaces) { hideFaces = it }
            BigToggle("Hide text (plates, names, numbers)", hideText) { hideText = it }
            if (videoUri == null) {
            Spacer(Modifier.height(HandyTokens.Space8))
            SectionLabel("Style")
            com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                ScrubberEngine.HideStyle.values().forEach { s ->
                    HChip(s.label, style == s) { style = s }
                }
            }
            Text(com.handytools.app.I18n.t(when (style) {
                ScrubberEngine.HideStyle.BLOCK -> "Black bars are the most private: what was there is gone."
                ScrubberEngine.HideStyle.EMOJI -> "A sticker over each one. What was under it is gone."
                else -> "Keeps the shape but removes the detail."
            }), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 6.dp))
            }
        }

        // ---------------- video path (best-effort) ----------------
        val v = videoUri
        if (v != null) {
            Spacer(Modifier.height(HandyTokens.Space12))
            PreviewBox {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    androidx.compose.material3.Icon(Icons.Outlined.Movie, null, Modifier.size(28.dp), tint = HandyColors.Accent)
                    Spacer(Modifier.height(HandyTokens.Space8))
                    Text(com.handytools.app.I18n.t("Video ready to scrub"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(HandyTokens.Space8))
            Text(
                com.handytools.app.I18n.t("Tenzy looks through the whole clip, covers the faces and words it finds and follows them as they move, and leaves out the location and other hidden details. A long clip takes a while. Watch it before you share it."),
                style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary,
            )
            if (videoWorking) {
                com.handytools.app.ui.WorkProgress("Scrubbing video…", ((videoProgress ?: 0f) * 10_000).toInt(), if ((videoProgress ?: 0f) > 0f) 10_000 else 0, started)
                com.handytools.app.ui.HTextButton(com.handytools.app.I18n.t("Stop"), Modifier.fillMaxWidth().testTag("scrub-stop")) { job?.cancel(); job = null; videoWorking = false; videoProgress = null }
            }
            Spacer(Modifier.height(HandyTokens.Space12))
            HPrimaryButton(if (videoWorking) "Scrubbing video…" else "Scrub video", enabled = !videoWorking, icon = Icons.Outlined.Movie) { scrubVideo() }
            videoOut?.let { f ->
                Spacer(Modifier.height(HandyTokens.Space12))
                com.handytools.app.tools.studio.ResultPlayer(f, "scrub-video")
                Spacer(Modifier.height(HandyTokens.Space8))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                    HPrimaryButton("Save", Modifier.weight(1f), icon = Icons.Outlined.Save) {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { MediaEngine.saveToGallery(ctx, f.name, "video/mp4", MediaEngine.Kind.VIDEO, file = f) != null }
                            if (ok) page.saved(); videoStatus = if (ok) "Saved to your videos (Movies/Tenzy)." else "Couldn't save it. Try Share instead."
                        }
                    }
                    HSecondaryButton("Share", Modifier.weight(1f)) { Share.file(ctx, f, "video/mp4") }
                }
            }
            videoStatus?.let { Spacer(Modifier.height(HandyTokens.Space8)); Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
        }
    }
}
