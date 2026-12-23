package com.handytools.app.tools.collage

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.handytools.app.I18n
import com.handytools.app.I18n.t
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.Share
import com.handytools.app.tools.power.CodesEngine
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.SliderRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Collage (the iPhone's CollageView, ported 12 Dec): pick 2 to 12 photos, choose a layout and where it's going
 * (Story, Portrait, Square, Wide), tune spacing, corners and background, add a caption, and watch it update live.
 * Faces stay in frame. Saves full-size, ready to post. Everything happens on the phone.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun CollageScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val photos = remember { mutableStateListOf<Bitmap>() }
    val focus = remember { mutableStateListOf<Focus?>() }
    var layout by remember { mutableStateOf(CollageLayout.GRID) }
    var format by remember { mutableStateOf(CollageFormat.PORTRAIT) }
    var gap by remember { mutableFloatStateOf(0.015f) }
    var corner by remember { mutableFloatStateOf(0.02f) }
    var bg by remember { mutableIntStateOf(0) }
    var caption by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<File?>(null) }
    var resultBmp by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }   // bumps on every change so the preview redraws

    val backgrounds = listOf("White" to 0xFFFFFFFF.toInt(), "Black" to 0xFF000000.toInt(), "Cream" to 0xFFF7F0E0.toInt(),
        "Blush" to 0xFFFAE0E0.toInt(), "Sage" to 0xFFD4E0CC.toInt())

    /** The one just taken out, with where it was, to put it back. */
    var taken by remember { mutableStateOf<Triple<Int, Bitmap, Focus?>?>(null) }
    fun changed() { result = null; resultBmp = null; version++ }

    val picker = com.handytools.app.tools.rememberManyPhotos(12) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberManyPhotos
        loading = true; note = null
        scope.launch {
            val imgs = withContext(Dispatchers.IO) { uris.take(12).mapNotNull { SafeBitmap.decode(ctx, it, 1600) } }
            loading = false
            if (imgs.isEmpty()) { note = t("Couldn't open those photos — try others."); return@launch }
            photos.clear(); photos.addAll(imgs); focus.clear(); taken = null
            (uris.take(12).size - imgs.size).let { if (it > 0) note = I18n.f("%d of those photos couldn't be opened. The rest are here.", it) }
            layout = CollageLayout.suited(imgs.size); changed()
            // Faces, off the main thread, so every crop keeps them in frame.
            val found = withContext(Dispatchers.Default) { imgs.map { faceFocus(it) } }
            if (found.size == photos.size) { focus.clear(); focus.addAll(found); changed() }
        }
    }

    // A quick low-res redraw for the live preview.
    LaunchedEffect(version) {
        if (photos.isEmpty()) { preview = null; return@LaunchedEffect }
        val imgs = photos.toList(); val fx = if (focus.size == imgs.size) focus.toList() else null
        val f = format; val l = layout; val g = gap; val c = corner; val b = backgrounds[bg].second; val foot = caption.trim().ifEmpty { null }
        preview = withContext(Dispatchers.Default) { CollageLayout.render(imgs, l, f.w / 3, f.h / 3, g, c, b, fx, foot) }
    }

    fun make() {
        working = true; note = null
        val imgs = photos.toList(); val fx = if (focus.size == imgs.size) focus.toList() else null
        val f = format; val l = layout; val g = gap; val c = corner; val b = backgrounds[bg].second; val foot = caption.trim().ifEmpty { null }
        scope.launch {
            val out = withContext(Dispatchers.Default) {
                runCatching {
                    val bmp = CollageLayout.render(imgs, l, f.w, f.h, g, c, b, fx, foot)
                    val file = File(ctx.cacheDir, "Tenzy collage ${f.ratio.replace(":", "x")}.jpg")
                    file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                    bmp to file
                }.getOrNull()
            }
            working = false
            if (out == null) note = t("Couldn't save the collage — try again.") else { resultBmp = out.first; result = out.second }
        }
    }

    PowerToolPage("collage") {
        if (photos.isEmpty()) {
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(t("Pick 2 to 12 photos — Grid, Hero, Mosaic or a photo strip, ready for Stories or a post."),
                        style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
                    HPrimaryButton("Choose photos", Modifier.fillMaxWidth().testTag("collage-pick")) {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    if (loading) NoteText(t("Getting your photos…"))
                    note?.let { Text(com.handytools.app.I18n.t(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            }
            return@PowerToolPage
        }

        // The live preview, at the shape it'll be posted.
        Box(Modifier.fillMaxWidth().heightIn(max = 380.dp), contentAlignment = Alignment.Center) {
            val shown = resultBmp ?: preview
            Box(Modifier.aspectRatio(format.w.toFloat() / format.h).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface).testTag("collage-preview")) {
                shown?.let { Image(it.asImageBitmap(), t("Collage preview"), Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            }
        }

        if (photos.size > 1) {
            NoteText(t("Tap a photo to make it the big one · hold to remove"))
            // Wraps onto more lines rather than scrolling sideways.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                photos.forEachIndexed { i, p ->
                    Image(p.asImageBitmap(), if (i == 0) t("First photo") else t("Make this photo first"),
                        Modifier.size(56.dp).clip(RoundedCornerShape(10.dp))
                            .border(if (i == 0) 3.dp else 1.dp, if (i == 0) MaterialTheme.colorScheme.primary else Handy.palette.border, RoundedCornerShape(10.dp))
                            .combinedClickable(onClick = {
                                if (i > 0) { photos.add(0, photos.removeAt(i)); if (focus.size == photos.size) focus.add(0, focus.removeAt(i)); changed() }
                            }, onLongClick = {
                                if (photos.size > 2) { val at = if (focus.size == photos.size) focus.removeAt(i) else null; taken = Triple(i, photos.removeAt(i), at); changed() }
                            }),
                        contentScale = ContentScale.Crop)
                }
                IconButton({
                    val order = photos.indices.shuffled()
                    val p = order.map { photos[it] }; val f = if (focus.size == photos.size) order.map { focus[it] } else focus.toList()
                    photos.clear(); photos.addAll(p); focus.clear(); focus.addAll(f); changed()
                }, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surface)) {
                    Icon(Icons.Outlined.Shuffle, t("Shuffle"), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }

        taken?.let { (i, p, f) -> HSecondaryButton("Put it back", Modifier.testTag("collage-undo")) {
            val at = i.coerceAtMost(photos.size); if (focus.size == photos.size) focus.add(at, f); photos.add(at, p); taken = null; changed() } }
        if (photos.size == 1) NoteText(t("A collage needs two photos or more. Pick them together."))

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(caption, { caption = it.take(48); changed() }, Modifier.weight(1f).testTag("collage-caption"),
                placeholder = { Text(t("Add a caption (optional)")) }, singleLine = true)
            if (caption.isEmpty()) TextButton({ caption = LocalDate.now().format(DateTimeFormatter.ofPattern("d MMMM yyyy")); changed() }) { Text(t("Today")) }
            else TextButton({ caption = ""; changed() }) { Text(t("Clear")) }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CollageLayout.entries.forEach { l -> HChip(t(l.title), l == layout) { layout = l; changed() } }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CollageFormat.entries.forEach { f -> HChip("${t(f.title)} · ${f.ratio}", f == format) { format = f; changed() } }
        }
        SliderRow(t("Spacing"), "", gap, { gap = it }, 0f..0.05f, onFinished = { changed() })
        SliderRow(t("Corners"), "", corner, { corner = it }, 0f..0.08f, onFinished = { changed() })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            backgrounds.forEachIndexed { i, (name, color) ->
                Box(Modifier.size(44.dp).clip(CircleShape).combinedClickable(onClick = { bg = i; changed() }).testTag("collage-bg-$name"), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(32.dp).clip(CircleShape).background(Color(color))
                        .border(if (bg == i) 3.dp else 1.dp, if (bg == i) MaterialTheme.colorScheme.primary else Handy.palette.border, CircleShape))
                }
            }
        }
        note?.let { Text(com.handytools.app.I18n.t(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

        val file = result
        if (file != null && resultBmp != null) {
            // The finished collage is what the preview now shows; keep it or send it.
            Text(t("Your collage is ready"), style = MaterialTheme.typography.titleSmall, color = HandyColors.Success)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HPrimaryButton("Save to Photos", Modifier.weight(1f).testTag("collage-save")) {
                    val ok = CodesEngine.saveJpegToGallery(ctx, resultBmp!!, file.name)
                    note = if (ok) null else t("Couldn't save to your photos — try Share instead.")
                    if (ok) android.widget.Toast.makeText(ctx, t("Saved to Photos"), android.widget.Toast.LENGTH_SHORT).show()
                }
                HSecondaryButton("Share", Modifier.weight(1f).testTag("collage-share")) { Share.file(ctx, file, "image/jpeg") }
            }
        } else {
            HPrimaryButton(if (working) "Making…" else "Make collage", Modifier.fillMaxWidth().testTag("collage-make"), enabled = !working && photos.size > 1) { make() }
        }
        TextButton({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth()) {
            Text(t("Choose different photos"))
        }
    }
}

/** Where a photo's faces are, 0…1 from the top-left, or null when it has none. */
private suspend fun faceFocus(b: Bitmap): Focus? = runCatching {
    val finder = FaceDetection.getClient(FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST).build())
    val faces = finder.process(InputImage.fromBitmap(b, 0)).await()
    finder.close()
    if (faces.isEmpty()) null
    else Focus(faces.map { it.boundingBox.exactCenterX() }.average().toFloat() / b.width,
        faces.map { it.boundingBox.exactCenterY() }.average().toFloat() / b.height)
}.getOrNull()
