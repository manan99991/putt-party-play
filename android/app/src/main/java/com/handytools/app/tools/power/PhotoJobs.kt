package com.handytools.app.tools.power

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.ui.ChipRow
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HandyHaptics
import com.handytools.app.ui.WorkProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTransformGestures
import kotlin.math.min

/** The Photo Studio jobs drawn on the phone (the iPhone's ImageStudio listing, profile and enhance). */
object PhotoJobs {
    /** The cut-out placed on pure white for [m]: trimmed, centred, filling the square, with a soft contact shadow. */
    fun listing(cut: Bitmap, m: PhotoJobsMath.Market, shadow: Boolean): Bitmap? {
        val px = IntArray(cut.width * cut.height); cut.getPixels(px, 0, cut.width, 0, 0, cut.width, cut.height)
        val box = PhotoJobsMath.opaqueBounds(px, cut.width, cut.height) ?: return null
        val p = PhotoJobsMath.placement(box, m.side, m.fill)
        val out = Bitmap.createBitmap(m.side, m.side, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); c.drawColor(Color.WHITE)
        val dst = RectF(p[0].toFloat(), p[1].toFloat(), (p[0] + p[2]).toFloat(), (p[1] + p[3]).toFloat())
        if (shadow) {
            val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(70, 0, 0, 0); maskFilter = BlurMaskFilter(m.side * 0.02f, BlurMaskFilter.Blur.NORMAL) }
            val w = dst.width()
            c.drawOval(RectF(dst.left + w * 0.12f, dst.bottom - m.side * 0.012f, dst.left + w * 0.88f, dst.bottom + m.side * 0.012f), sp)
        }
        c.drawBitmap(cut, Rect(box.x, box.y, box.x + box.w, box.y + box.h), dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    /** The biggest face (ML Kit, bundled, on the phone). */
    suspend fun face(bmp: Bitmap): Rect? {
        val f = FaceDetection.getClient(FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE).build())
        return try { f.process(InputImage.fromBitmap(bmp, 0)).await().maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }?.boundingBox } catch (_: Throwable) { null } finally { f.close() }
    }

    /** A 1080 px square profile picture with the face centred; the background kept, blurred or a plain colour. */
    suspend fun profile(bmp: Bitmap, bg: PhotoJobsMath.ProfileBackground, plain: Int = Color.rgb(219, 230, 245)): Bitmap? {
        val f = face(bmp) ?: return null
        val c = PhotoJobsMath.profileCrop(f.left, f.top, f.width(), f.height(), bmp.width, bmp.height)
        var piece = Bitmap.createBitmap(bmp, c[0], c[1], c[2].coerceAtMost(bmp.width - c[0]), c[2].coerceAtMost(bmp.height - c[1]))
        piece = Bitmap.createScaledBitmap(piece, 1080, 1080, true)
        if (bg == PhotoJobsMath.ProfileBackground.KEEP) return piece
        val seg = Segmentation.getClient(SelfieSegmenterOptions.Builder().setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE).build())
        val mask = try { seg.process(InputImage.fromBitmap(piece, 0)).await() } catch (_: Throwable) { null } finally { seg.close() } ?: return piece
        val behind = if (bg == PhotoJobsMath.ProfileBackground.PLAIN) Bitmap.createBitmap(1080, 1080, Bitmap.Config.ARGB_8888).apply { eraseColor(plain) }
            else blur(piece)
        val out = behind.copy(Bitmap.Config.ARGB_8888, true)
        val mw = mask.width; val mh = mask.height; val buf = mask.buffer; buf.rewind()
        val conf = FloatArray(mw * mh); for (i in conf.indices) conf[i] = buf.float
        val src = IntArray(1080 * 1080); piece.getPixels(src, 0, 1080, 0, 0, 1080, 1080)
        val dst = IntArray(1080 * 1080); out.getPixels(dst, 0, 1080, 0, 0, 1080, 1080)
        for (y in 0 until 1080) for (x in 0 until 1080) {
            val a = conf[(y * mh / 1080) * mw + (x * mw / 1080)].coerceIn(0f, 1f)
            val s = src[y * 1080 + x]; val d = dst[y * 1080 + x]
            fun mix(sh: Int) = (((s shr sh) and 0xFF) * a + ((d shr sh) and 0xFF) * (1 - a)).toInt()
            dst[y * 1080 + x] = (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
        }
        out.setPixels(dst, 0, 1080, 0, 0, 1080, 1080)
        return out
    }

    /** A soft blur, by shrinking and growing back. */
    fun blur(b: Bitmap): Bitmap {
        val small = Bitmap.createScaledBitmap(b, (b.width / 24).coerceAtLeast(2), (b.height / 24).coerceAtLeast(2), true)
        return Bitmap.createScaledBitmap(small, b.width, b.height, true)
    }

    /** The fix: brighter, clearer, sharper in the chosen look, and 2× bigger if asked (up to ~4096 px). */
    fun enhance(b: Bitmap, look: PhotoJobsMath.Look, upscale: Boolean): Bitmap {
        var src = b.copy(Bitmap.Config.ARGB_8888, true)
        if (upscale) {
            val scale = min(2.0, maxOf(1.0, 4096.0 / maxOf(src.width, src.height)))
            if (scale > 1.01) src = Bitmap.createScaledBitmap(src, (src.width * scale).toInt(), (src.height * scale).toInt(), true)
        }
        val px = IntArray(src.width * src.height); src.getPixels(px, 0, src.width, 0, 0, src.width, src.height)
        PhotoJobsMath.enhance(px, src.width, src.height, look)
        src.setPixels(px, 0, src.width, 0, 0, src.width, src.height)
        return src
    }

    /** "How much": the original with the fix laid over it, from none (0) to all of it (1). */
    fun blend(original: Bitmap, fixed: Bitmap, amount: Float): Bitmap {
        if (amount >= 0.999f) return fixed
        val out = Bitmap.createBitmap(fixed.width, fixed.height, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        c.drawBitmap(original, null, android.graphics.Rect(0, 0, out.width, out.height), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        c.drawBitmap(fixed, 0f, 0f, android.graphics.Paint().apply { alpha = (amount.coerceIn(0f, 1f) * 255).toInt() })
        return out
    }

    fun pixels(b: Bitmap): IntArray {
        val s = Bitmap.createScaledBitmap(b, 64, 64, true); val px = IntArray(64 * 64); s.getPixels(px, 0, 64, 0, 0, 64, 64); return px
    }
}

/**
 * The three jobs Media Studio gained from the iPhone's Photo Studio: a product photo for a listing (pure white, centred,
 * square, sized per marketplace, soft shadow), a profile picture (face centred for the round crop; background kept,
 * blurred or plain) and fixing a dark or dull photo (looks, optional 2× bigger) — each shown before → after with what
 * changed, then saved or shared.
 */
@Composable
fun PhotoJobPanel(job: Int, photo: Bitmap?, name: String, uri: android.net.Uri? = null, onShow: (Bitmap?) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var market by remember { mutableStateOf(0) }
    var shadow by remember { mutableStateOf(true) }
    var bg by remember { mutableStateOf(PhotoJobsMath.ProfileBackground.KEEP) }
    var look by remember { mutableStateOf(PhotoJobsMath.Look.NATURAL) }
    var upscale by remember { mutableStateOf(false) }
    // "How much": from the original to the full fix. Crop, turn or straighten: one sum for the preview and the file.
    var amount by remember { mutableStateOf(1f) }
    var crop by remember(photo) { mutableStateOf(PhotoCrop()) }
    // When and where it was taken, carried to the copy.
    val stamp = remember(uri) { PhotoStamp.read(ctx, uri) }
    var batchDone by remember { mutableStateOf(0) }; var batchAll by remember { mutableStateOf(0) }
    var batchNote by remember { mutableStateOf<String?>(null) }; var batching by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var out by remember(photo, job) { mutableStateOf<Bitmap?>(null) }
    var rough by remember(photo, job) { mutableStateOf(false) }
    var changed by remember(photo, job) { mutableStateOf<List<String>>(emptyList()) }
    var error by remember(photo, job) { mutableStateOf<String?>(null) }
    var savedNote by remember(photo, job) { mutableStateOf<String?>(null) }
    val t = { s: String -> I18n.t(s) }

    var coming by remember(photo, job) { mutableStateOf(false) }

    /** [cut]: the finer cut-out, once it is here. Null for whatever can be done now. */
    suspend fun make(cut: com.handytools.app.tools.cutout.Cutout.Result? = null) {
        val p = photo ?: return
        if (cut == null) working = true
        error = null; savedNote = null
        var why: String? = null
        val r: Bitmap? = when (job) {
            0 -> (cut ?: com.handytools.app.tools.cutout.Cutout.now(ctx, p)).let { c -> rough = c == com.handytools.app.tools.cutout.Cutout.Result.NotDownloaded || (c as? com.handytools.app.tools.cutout.Cutout.Result.Cut)?.rough == true; why = com.handytools.app.tools.cutout.Cutout.message(c)
                (c as? com.handytools.app.tools.cutout.Cutout.Result.Cut)?.let { withContext(Dispatchers.Default) { PhotoJobs.listing(it.bitmap, PhotoJobsMath.markets[market], shadow) } } }
            1 -> PhotoJobs.profile(p, bg)
            3 -> withContext(Dispatchers.Default) { crop.render(p) }
            else -> withContext(Dispatchers.Default) { PhotoJobs.blend(p, PhotoJobs.enhance(p, look, upscale), amount) }
        }
        if (r == null) {
            working = false
            error = t(why?.takeIf { it != com.handytools.app.tools.cutout.Cutout.NOTHING } ?: when (job) { 0 -> "Couldn't find a clear product in that photo. Try one with the item filling more of the frame."
                1 -> "Couldn't find a face. Try a photo where your face is clear and facing the camera."; else -> "Couldn't fix that photo. Try another." })
            out = null; onShow(null); return
        }
        // What changed is worked out before the result shows, off the main thread, so its card is never empty.
        val said = withContext(Dispatchers.Default) { when (job) {
            0 -> listOf(I18n.fmt("On pure white, %1\$d × %2\$d px for %3\$@", r.width, r.height, PhotoJobsMath.markets[market].name), t("Product centered and filling the frame")) + if (shadow) listOf(t("Soft shadow under it")) else emptyList()
            1 -> listOf(t("Face centered for the round crop"), "1080 × 1080 px")
            3 -> crop.said(r)
            else -> PhotoJobsMath.changes(PhotoJobs.pixels(p), p.width, PhotoJobs.pixels(r), r.width).map { s -> s.replace(Regex("^(\\d+)% (brighter|darker|more contrast)$")) { I18n.fmt("%d%% " + it.groupValues[2], it.groupValues[1].toInt()) } }
                .ifEmpty { listOf(t("Already well exposed — color and sharpness tidied")) }
        } } + if (job != 0 && PhotoStamp.worthIt(stamp)) listOf(t("Its date and place are kept")) else emptyList()
        working = false
        changed = said; out = r; onShow(r)
        HandyHaptics.success(ctx)
    }
    suspend fun run() {
        rough = false; coming = false; make()
        val p = photo ?: return
        if (!rough) return
        // Shown at once without Google's cut-out; when that is here, the finer one takes its place. A changed option starts over.
        coming = true
        val came = try { com.handytools.app.tools.cutout.Cutout.wait(ctx) } finally { coming = false }
        if (came) com.handytools.app.tools.cutout.Cutout.of(ctx, p).let { if (it is com.handytools.app.tools.cutout.Cutout.Result.Cut && !it.rough) make(it) }
    }
    // Re-run when an option changes, so the preview always shows the current choice.
    LaunchedEffect(photo, job, market, shadow, bg, look, upscale, amount, crop) { if (photo != null) { if (job >= 2) kotlinx.coroutines.delay(140); run() } }

    /** The same job on more photos, one at a time straight from each file (thirty big photos never sit in memory together), each under its own name. */
    val more = com.handytools.app.tools.rememberManyPhotos(30) { uris ->
        if (uris.isEmpty() || batching) return@rememberManyPhotos
        batching = true; batchAll = uris.size; batchDone = 0; batchNote = null
        scope.launch {
            val failed = ArrayList<String>(); var saved = 0
            for (u in uris) {
                val nm = MediaEngine.displayName(ctx, u) ?: "photo"
                val ok = withContext(Dispatchers.Default) {
                    val b = com.handytools.app.SafeBitmap.decode(ctx, u, 4000) ?: return@withContext false
                    val r = when (job) {
                        0 -> (com.handytools.app.tools.cutout.Cutout.now(ctx, b) as? com.handytools.app.tools.cutout.Cutout.Result.Cut)?.let { PhotoJobs.listing(it.bitmap, PhotoJobsMath.markets[market], shadow) }
                        1 -> PhotoJobs.profile(b, bg)
                        3 -> crop.copy(x = 0.0, y = 0.0).render(b)
                        else -> PhotoJobs.blend(b, PhotoJobs.enhance(b, look, upscale), amount)
                    } ?: return@withContext false
                    val bytes = PhotoStamp.jpeg(ctx, r, 95, if (job == 0) emptyMap() else PhotoStamp.read(ctx, u))
                    MediaEngine.saveToGallery(ctx, MediaEngine.baseName(nm) + listOf("-listing", "-profile", "-fixed", "-cropped")[job] + ".jpg", "image/jpeg", MediaEngine.Kind.IMAGE, bytes = bytes) != null
                }
                if (ok) saved++ else failed += nm
                batchDone++
            }
            batching = false
            batchNote = I18n.fmt("%d saved to Pictures/Tenzy.", saved) + if (failed.isEmpty()) "" else " " + I18n.f("Couldn't do: %@", failed.joinToString(", "))
            com.handytools.app.ui.DoneNotice.finished(ctx, "media", "Photo Studio", I18n.fmt("%d saved to Pictures/Tenzy.", saved))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 10.dp)) {
        Text(t(listOf("On pure white, centered, square — sized for Amazon, eBay, Etsy or Marketplace", "Your face centered for the round crop every app uses", "Brighter, clearer, sharper — see exactly what changed", "Any shape, level, full quality")[job]),
            fontSize = 13.sp, color = Handy.palette.textSecondary)
        when (job) {
            0 -> {
                ChipRow { PhotoJobsMath.markets.forEachIndexed { i, m -> HChip(m.name, market == i) { market = i } } }
                Row(verticalAlignment = Alignment.CenterVertically) { Text(t("Soft shadow"), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface); Switch(shadow, { shadow = it }) }
            }
            1 -> ChipRow { PhotoJobsMath.ProfileBackground.entries.forEach { b -> HChip(b.title, bg == b) { bg = b } } }
            3 -> {
                ChipRow { PhotoCrop.Shape.entries.forEach { sh -> HChip(sh.title, crop.shape == sh) { crop = crop.copy(shape = sh, x = 0.0, y = 0.0) } } }
                ChipRow {
                    HChip("↻ " + t("Turn"), false) { crop = crop.copy(turns = (crop.turns + 1) % 4, x = 0.0, y = 0.0) }
                    HChip("⇋ " + t("Mirror"), crop.mirrored) { crop = crop.copy(mirrored = !crop.mirrored) }
                    HChip(t("Put it back"), false) { crop = PhotoCrop() }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Straighten"), color = MaterialTheme.colorScheme.onSurface)
                    androidx.compose.material3.Slider(crop.angle.toFloat(), { crop = crop.copy(angle = (Math.round(it * 10) / 10.0)) }, Modifier.weight(1f).testTag("studio-straighten"), valueRange = -45f..45f)
                    Text(String.format(java.util.Locale.getDefault(), "%.1f°", crop.angle), fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
                Text(t("Drag the picture to move it, pinch to come closer."), fontSize = 12.sp, color = Handy.palette.textSecondary)
            }
            else -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("How much"), color = MaterialTheme.colorScheme.onSurface)
                    androidx.compose.material3.Slider(amount, { amount = it }, Modifier.weight(1f).testTag("studio-amount"), valueRange = 0f..1f)
                }
                ChipRow { PhotoJobsMath.Look.entries.forEach { l -> HChip(l.title, look == l) { look = l } } }
                Row(verticalAlignment = Alignment.CenterVertically) { Text(t("Make it 2× bigger"), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface); Switch(upscale, { upscale = it }, Modifier.testTag("studio-upscale")) }
            }
        }
        if (photo == null) Text(t("Choose a photo above to start."), color = Handy.palette.textSecondary)
        if (working) WorkProgress("Working on your photo…")
        if (coming) com.handytools.app.tools.cutout.CutoutComingCard(rough = out != null)
        if (out != null && rough) Text(t(com.handytools.app.tools.cutout.Cutout.ROUGH), fontSize = 12.sp, color = Handy.palette.textSecondary)
        error?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }
        val o = out
        if (o != null && photo != null && job == 3) {
            // The crop itself, big: drag moves the picture, pinch comes closer. Never an empty corner.
            var start by remember { mutableStateOf(crop) }
            Image(remember(o) { o.asImageBitmap() }, t("After"), Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(10.dp)).testTag("studio-crop")
                .pointerInput(photo) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val sz = this.size
                        start = crop
                        val k = crop.copy(zoom = (crop.zoom * zoom).coerceIn(1.0, 8.0))
                        crop = k.moved(-pan.x.toDouble() / maxOf(1, sz.width), -pan.y.toDouble() / maxOf(1, sz.height), k, photo.width, photo.height)
                    }
                }, contentScale = ContentScale.Fit)
        }
        if (o != null && photo != null && !working) {
            if (job != 3) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(t("Before") to photo, t("After") to o).forEach { (label, b) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        val img = remember(b) { b.asImageBitmap() }
                        Image(img, label, Modifier.fillMaxWidth().height(150.dp).clip(if (job == 1) CircleShape else RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                        Text(com.handytools.app.I18n.t(label), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    }
                }
            }
            HCard(Modifier.fillMaxWidth().testTag("studio-changed")) {
                Column(Modifier.padding(12.dp)) {
                    Text(t("What changed"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                    changed.forEach { Text("✓ $it", fontSize = 12.sp, color = Handy.palette.textSecondary) }
                }
            }
            val file = MediaEngine.baseName(name) + listOf("-listing", "-profile", "-fixed", "-cropped")[job] + ".jpg"
            HPrimaryButton("Save to Photos", Modifier.testTag("studio-save")) {
                val bytes = PhotoStamp.jpeg(ctx, o, if (job == 3) 97 else 92, if (job == 0) emptyMap() else stamp)
                savedNote = if (MediaEngine.saveToGallery(ctx, file, "image/jpeg", MediaEngine.Kind.IMAGE, bytes = bytes) != null) t("Saved to Pictures/Tenzy") else t("Couldn't save to Pictures on this phone — use Share")
            }
            HSecondaryButton("Share", Modifier.fillMaxWidth()) { Share.file(ctx, MediaEngine.cacheFile(ctx, file, MediaEngine.jpeg(o, 92)), "image/jpeg") }
            savedNote?.let { Text("✓ $it", fontSize = 12.sp, color = HandyColors.Accent) }
            HSecondaryButton("Do the same to more photos", Modifier.fillMaxWidth().testTag("studio-more"), enabled = !batching) { more.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        if (batching) WorkProgress("Working on your photos…", batchDone, batchAll)
        batchNote?.let { Text(it, fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.testTag("studio-more-note")) }
    }
}
