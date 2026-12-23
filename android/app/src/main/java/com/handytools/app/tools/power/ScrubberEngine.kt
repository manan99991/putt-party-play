package com.handytools.app.tools.power

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * The engine behind the Scrubber: find faces and text in a photo (or a video), paint those
 * regions out, and write a clean copy with no metadata. Pure logic — no Compose — and meant to
 * run off the main thread. ML Kit face + text detection run fully on-device; nothing is uploaded.
 *
 * Why blurring text hides so much: licence plates, names, street addresses, card and account
 * numbers are all *text*, so the text pass is what actually scrubs them. The face pass covers
 * the people. The metadata strip drops EXIF (GPS, device, timestamps) simply by re-encoding the
 * pixels to a fresh JPEG/PNG — a re-encoded bitmap carries no EXIF at all.
 */
internal object ScrubberEngine {

    /** How a region gets hidden. Both are destructive — the original pixels are gone in the output. */
    enum class HideStyle(val label: String) { PIXELATE("Pixelate"), BLUR("Blur"), BLOCK("Black bars"), EMOJI("Emoji") }

    /** Everything detected (and manually added) for one image, in that image's own pixel coords. */
    data class Detection(val faces: List<Rect>, val text: List<Rect>)

    /**
     * Robust image load. ImageDecoder (API 28+) decodes HEIC/HEIF and the usual formats, applies EXIF
     * rotation itself, and — crucially — downsamples to [maxEdge] DURING decode, so a big camera photo
     * never blows up to a full-resolution bitmap first (that OOM'd the old BitmapFactory path and made
     * every pick fail with "couldn't open those images"). Mutable + software so ML Kit and the canvas
     * can both use it. Falls back to the shared BitmapFactory loader on older phones / any failure.
     */
    fun loadBitmap(ctx: Context, uri: Uri, maxEdge: Int = 2400): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val src = ImageDecoder.createSource(ctx.contentResolver, uri)
                return ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = true
                    val longest = maxOf(info.size.width, info.size.height)
                    if (longest > maxEdge) {
                        val scale = maxEdge.toFloat() / longest
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }
            }
        }
        return DocEngine.loadBitmap(ctx, uri, maxEdge)
    }

    /** True when the photo carries GPS coordinates in its EXIF — the "this photo contains your location"
     *  warning, read from the original before the clean copy strips it. Never throws. */
    fun hasLocation(ctx: Context, uri: Uri): Boolean = try {
        ctx.contentResolver.openInputStream(uri)?.use { ins ->
            androidx.exifinterface.media.ExifInterface(ins).latLong != null
        } ?: false
    } catch (_: Throwable) { false }

    /** The location-card line, so a test holds the exact words. */
    fun locationNote(hasLocation: Boolean): String =
        if (hasLocation) "This photo contains your location" else "No location data in this photo"

    private val faceOptions = FaceDetectorOptions.Builder()
        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
        .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
        .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
        .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
        .setMinFaceSize(0.06f)
        .build()

    /** Faces as padded bounding boxes in [bmp] pixel space. Never throws — returns [] on any failure. */
    suspend fun detectFaces(bmp: Bitmap): List<Rect> {
        val detector = FaceDetection.getClient(faceOptions)
        return try {
            detector.process(InputImage.fromBitmap(bmp, 0)).await()
                .mapNotNull { it.boundingBox }
                .map { pad(it, bmp, 0.10f) }
        } catch (_: Exception) {
            emptyList()
        } finally {
            try { detector.close() } catch (_: Exception) {}
        }
    }

    /** Every text block as a padded bounding box in [bmp] pixel space (plates, names, numbers…). */
    suspend fun detectText(bmp: Bitmap): List<Rect> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val out = ArrayList<Rect>()
            for (block in recognizer.process(InputImage.fromBitmap(bmp, 0)).await().textBlocks) {
                block.boundingBox?.let { out.add(pad(it, bmp, 0.06f)) }
            }
            out
        } catch (_: Exception) {
            emptyList()
        } finally {
            try { recognizer.close() } catch (_: Exception) {}
        }
    }

    private fun pad(r: Rect, bmp: Bitmap, frac: Float): Rect {
        val dx = (r.width() * frac).toInt()
        val dy = (r.height() * frac).toInt()
        return Rect(
            (r.left - dx).coerceAtLeast(0),
            (r.top - dy).coerceAtLeast(0),
            (r.right + dx).coerceAtMost(bmp.width),
            (r.bottom + dy).coerceAtMost(bmp.height),
        )
    }

    /**
     * Return a fresh bitmap with every rect in [rects] hidden by [style]. The source is never
     * mutated. Rects are clipped to the bitmap, so manual boxes dragged off the edge are safe.
     */
    fun scrub(src: Bitmap, rects: List<Rect>, style: HideStyle): Bitmap {
        val copy = src.copy(Bitmap.Config.ARGB_8888, true)
        if (rects.isEmpty()) return copy
        val canvas = Canvas(copy)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        for (r in rects) {
            val c = Rect(
                r.left.coerceAtLeast(0), r.top.coerceAtLeast(0),
                r.right.coerceAtMost(copy.width), r.bottom.coerceAtMost(copy.height),
            )
            if (c.width() < 2 || c.height() < 2) continue
            val region = try {
                Bitmap.createBitmap(copy, c.left, c.top, c.width(), c.height())
            } catch (_: Exception) {
                continue
            }
            val hidden = when (style) {
                HideStyle.PIXELATE -> pixelate(region)
                HideStyle.BLUR -> blur(region)
                HideStyle.BLOCK -> solid(region)
                HideStyle.EMOJI -> emoji(region)
            }
            canvas.drawBitmap(hidden, null, c, paint)
        }
        return copy
    }

    /** A solid black bar. */
    private fun solid(region: Bitmap): Bitmap = Bitmap.createBitmap(region.width, region.height, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.BLACK) }

    /** A black bar with a sunglasses emoji on it: fun for faces, and the pixels underneath are still gone. */
    private fun emoji(region: Bitmap): Bitmap {
        val out = solid(region)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = minOf(region.width, region.height) * 0.9f; textAlign = Paint.Align.CENTER }
        val m = p.fontMetrics
        Canvas(out).drawText("😎", out.width / 2f, out.height / 2f - (m.ascent + m.descent) / 2f, p)
        return out
    }

    /** How many blocks (across, down) stand for a covered part, whatever the photo's size: [across] over its width, never by dots, or a big photo's face stays a face. */
    fun blocks(w: Int, h: Int, across: Int): Pair<Int, Int> = minOf(across, w).coerceAtLeast(1) to Math.round(across.toFloat() * h / w.coerceAtLeast(1)).coerceIn(1, across * 2)

    /** Twelve blocks across, each the average of what it covers (the iPhone's). Fully opaque. */
    private fun pixelate(region: Bitmap): Bitmap {
        val (dw, dh) = blocks(region.width, region.height, 12)
        val small = average(region, dw, dh)
        return Bitmap.createScaledBitmap(small, region.width, region.height, false)
    }

    /** Halved again and again, so every dot counts in the average: one jump down keeps single dots of the original. */
    private fun average(b: Bitmap, w: Int, h: Int): Bitmap {
        var x = b; while (x.width / 2 > w && x.height / 2 > h) x = Bitmap.createScaledBitmap(x, x.width / 2, x.height / 2, true)
        return Bitmap.createScaledBitmap(x, w, h, true)
    }

    /** Soft blur: shrink hard with bilinear filtering, blow back up filtered — detail is unrecoverable. */
    private fun blur(region: Bitmap): Bitmap {
        val (dw, dh) = blocks(region.width, region.height, 8)
        val small = average(region, dw, dh)
        return Bitmap.createScaledBitmap(small, region.width, region.height, true)
    }

    /** A square manual-brush box centred on a bitmap-space point, [sizePx] on a side. */
    fun brushRect(cx: Int, cy: Int, sizePx: Int): Rect {
        val half = (sizePx / 2).coerceAtLeast(6)
        return Rect(cx - half, cy - half, cx + half, cy + half)
    }

    // ---------------------------------------------------------------- output (metadata-free)

    /**
     * Write [bmp] to [out] as a fresh JPEG/PNG. Because it is a re-encode of raw pixels, the file
     * has no EXIF — no GPS, no device model, no timestamps. Returns the file, or null on failure.
     */
    fun writeBitmap(ctx: Context, bmp: Bitmap, png: Boolean): File? {
        return try {
            val f = File(ctx.cacheDir, "Scrubbed-${System.currentTimeMillis()}." + if (png) "png" else "jpg")
            FileOutputStream(f).use {
                if (png) bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                else bmp.compress(Bitmap.CompressFormat.JPEG, 92, it)
            }
            f
        } catch (_: Exception) {
            null
        }
    }

    /** Write [bmp] straight into a SAF document the user chose with CreateDocument. */
    fun writeBitmapToUri(ctx: Context, bmp: Bitmap, uri: Uri, png: Boolean): Boolean {
        return try {
            ctx.contentResolver.openOutputStream(uri)?.use {
                if (png) bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                else bmp.compress(Bitmap.CompressFormat.JPEG, 92, it)
            } ?: return false
            true
        } catch (_: Exception) {
            false
        }
    }

    // ---------------------------------------------------------------- video (best-effort)

    /** Oriented pixel size of a video (width/height swapped for 90°/270° rotation). */
    data class VideoInfo(val width: Int, val height: Int)

    fun videoInfo(ctx: Context, uri: Uri): VideoInfo? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(ctx, uri)
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: return null
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: return null
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot % 180 != 0) VideoInfo(h, w) else VideoInfo(w, h)
        } catch (_: Exception) {
            null
        } finally {
            try { r.release() } catch (_: Exception) {}
        }
    }

    /** The clean video in a file: [why] is null when it worked, [found] says whether anything was there to hide. */
    data class Scrubbed(val why: String?, val found: Boolean)

    /**
     * What was private, and where, at each moment that was looked at (in the video's own upright pixels).
     *
     * 22 Dec: six moments were looked at in the whole clip and those boxes stayed put, so a number that came up in between, or
     * a face that moved, was readable in a "clean" video. Now the clip is looked at five times a second, and what is seen is
     * covered from a little before to a little after it was seen, along the way it moved: covering too much is the right mistake.
     */
    class Seen(looks: List<Pair<Double, List<Box>>>) {
        data class Box(val l: Int, val t: Int, val r: Int, val b: Int) {
            fun with(o: Box) = Box(minOf(l, o.l), minOf(t, o.t), maxOf(r, o.r), maxOf(b, o.b))
            /** Near enough to be the same thing a moment later. */
            fun near(o: Box): Boolean {
                val dx = kotlin.math.abs((l + r) - (o.l + o.r)) / 2; val dy = kotlin.math.abs((t + b) - (o.t + o.b)) / 2
                return dx <= maxOf(r - l, o.r - o.l) && dy <= 3 * maxOf(b - t, o.b - o.t)
            }
        }
        private val looks = looks.sortedBy { it.first }
        val found: Boolean get() = looks.any { it.second.isNotEmpty() }

        fun at(t: Double): List<Box> {
            val out = LinkedHashSet<Box>()
            for ((when_, boxes) in looks) if (kotlin.math.abs(when_ - t) <= AROUND) out += boxes
            // Between two looks (however far apart, when some couldn't be read): both, and the way from one to the other.
            val k = looks.indexOfLast { it.first <= t }
            val a = looks.getOrNull(k)?.second.orEmpty(); val b = looks.getOrNull(k + 1)?.second.orEmpty()
            out += a; out += b
            for (x in a) for (y in b) if (x.near(y)) out += x.with(y)
            // Lost from sight for a moment and there again (a turned head, a blurred word): it was there all along.
            for ((t0, before) in looks) if (t0 <= t && t - t0 <= LOST) for ((t1, later) in looks) if (t1 > t && t1 - t0 <= LOST) for (x in before) for (y in later) if (x.near(y)) out += x.with(y)
            return out.toList()
        }
        companion object { const val EVERY = 0.2; const val AROUND = 0.45; const val LOST = 2.0 }
    }

    /** The last clip: how many moments were looked at, and the milliseconds spent waiting for frames and looking at them. */
    @Volatile internal var lastTimes = Triple(0, 0L, 0L)

    /** Looks through the whole clip. Null when it couldn't be looked at properly: then nothing may be called clean. */
    private suspend fun look(ctx: Context, uri: Uri, info: VideoInfo, faces: Boolean, text: Boolean, progress: (Float) -> Unit): Seen? {
        var r = MediaMetadataRetriever()
        val faceFinder = if (faces) FaceDetection.getClient(faceOptions) else null
        val reader = if (text) TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) else null
        try {
            r.setDataSource(ctx, uri)
            val seconds = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: return null) / 1000.0
            val k = minOf(1.0, 1920.0 / maxOf(info.width, info.height, 1)); val w = (info.width * k).toInt().coerceAtLeast(2); val h = (info.height * k).toInt().coerceAtLeast(2)
            val n = maxOf(1, kotlin.math.ceil(seconds / Seen.EVERY).toInt())
            val looks = ArrayList<Pair<Double, List<Seen.Box>>>(n)
            // Where the time went, for the tests: waiting for a frame, and for the two finders.
            var waited = 0L; var looked = 0L
            fun open(us: Long): Bitmap? {
                fun one() = runCatching {
                    if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST, w, h) else r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)
                }.getOrNull()
                // Once the phone's frame reader has stumbled it gives nothing more for the rest of the clip: a fresh one carries on from here.
                return one() ?: run {
                    val again = MediaMetadataRetriever()
                    if (runCatching { again.setDataSource(ctx, uri) }.isSuccess) { runCatching { r.release() }; r = again; one() ?: runCatching { r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) }.getOrNull()?.takeIf { us > 0 } }
                    else { runCatching { again.release() }; null }
                }
            }
            coroutineScope {
                // The next frame is opened while this one is looked at, and faces and words are looked for side by side. Every moment is
                // still looked at, by both, at the same size: only the waiting is shared. One reader, so never two frames at once.
                fun fetch(i: Int) = async(Dispatchers.IO) { open((i * Seen.EVERY * 1e6).toLong()) }
                var next = fetch(0)
                for (i in 0 until n) {
                    ensureActive()
                    val t = i * Seen.EVERY; val t0 = System.nanoTime(); val frame = next.await(); waited += System.nanoTime() - t0
                    if (i + 1 < n) next = fetch(i + 1)
                    if (frame != null) {
                        val t1 = System.nanoTime(); val sx = info.width.toFloat() / frame.width; val sy = info.height.toFloat() / frame.height
                        val img = InputImage.fromBitmap(frame, 0); val boxes = ArrayList<Rect>()
                        // One frame the finder trips over is one frame not looked at, not the end of the whole video.
                        val seen = try {
                            val f = faceFinder?.process(img); val x = reader?.process(img)
                            f?.await()?.forEach { boxes += pad(it.boundingBox, frame, 0.16f) }
                            x?.await()?.textBlocks?.forEach { b -> b.boundingBox?.let { boxes += pad(it, frame, 0.08f) } }; true
                        } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("Scrubber", "frame at $t: ${e.message}"); false }
                        if (seen) looks += t to boxes.map { val q = scaleRect(it, sx, sy); Seen.Box(q.left, q.top, q.right, q.bottom) }
                        // A finder that failed or was stopped may still be holding the picture: then it's left to be cleared away.
                        if (seen) frame.recycle()
                        looked += System.nanoTime() - t1
                    }
                    progress((i + 1f) / n)
                }
            }
            lastTimes = Triple(n, waited / 1_000_000, looked / 1_000_000)
            // A few frames may not open; half of them missing means nobody really looked.
            if (looks.size * 2 < n) android.util.Log.w("Scrubber", "looked at ${looks.size} of $n")
            return if (looks.size * 2 >= n) Seen(looks) else null
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) { android.util.Log.w("Scrubber", e); return null
        } finally {
            runCatching { r.release() }; runCatching { faceFinder?.close() }; runCatching { reader?.close() }
        }
    }

    /** The boxes over the video, changing with it. */
    @androidx.annotation.OptIn(UnstableApi::class)
    private class Cover(private val seen: Seen, private val w: Int, private val h: Int) : BitmapOverlay() {
        private val clear = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        private var last: List<Seen.Box> = emptyList()
        private var picture: Bitmap = clear
        override fun getBitmap(presentationTimeUs: Long): Bitmap {
            val now = seen.at(presentationTimeUs / 1e6)
            if (now != last) { last = now; picture = overlayBitmap(w, h, now.map { Rect(it.l, it.t, it.r, it.b) }) ?: clear }
            return picture
        }
    }

    /** Looks through the clip, then writes it again with everything private covered and nothing hidden in the file. */
    @androidx.annotation.OptIn(UnstableApi::class)
    suspend fun scrubVideo(ctx: Context, src: Uri, out: File, faces: Boolean, text: Boolean, progress: (Float) -> Unit = {}): Scrubbed {
        val info = withContext(Dispatchers.IO) { videoInfo(ctx, src) } ?: return Scrubbed("it couldn't be opened", false)
        val seen = if (!faces && !text) Seen(emptyList()) else
            withContext(Dispatchers.IO) { look(ctx, src, info, faces, text) { progress(it * 0.6f) } } ?: return Scrubbed("it couldn't be looked through", false)
        val effects = ArrayList<Effect>()
        if (seen.found) effects.add(OverlayEffect(ImmutableList.of<TextureOverlay>(Cover(seen, info.width, info.height))))
        val edited = EditedMediaItem.Builder(MediaItem.fromUri(src)).setEffects(Effects(emptyList(), effects)).build()
        val why = VideoJob.run({ progress(0.6f + it * 0.4f) }) { l -> Transformer.Builder(ctx).setMaxDelayBetweenMuxerSamplesMs(VideoJob.PATIENCE_MS).addListener(l).build().also { it.start(edited, out.absolutePath) } }
        if (why != null) out.delete()
        return Scrubbed(why, seen.found)
    }

    private fun scaleRect(r: Rect, sx: Float, sy: Float) = Rect(
        (r.left * sx).toInt(), (r.top * sy).toInt(), (r.right * sx).toInt(), (r.bottom * sy).toInt(),
    )

    /**
     * A full-frame transparent overlay (at oriented video size) with solid redaction boxes painted
     * where things were detected. Fed to a Media3 OverlayEffect, which centres a native-size overlay
     * over each frame, so these boxes land exactly on the video. Returns null if there's nothing to hide.
     */
    fun overlayBitmap(width: Int, height: Int, rects: List<Rect>): Bitmap? {
        if (width <= 0 || height <= 0 || rects.isEmpty()) return null
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(17, 17, 22) }
        val radius = (minOf(width, height) * 0.015f)
        for (r in rects) {
            val left = r.left.coerceIn(0, width).toFloat()
            val top = r.top.coerceIn(0, height).toFloat()
            val right = r.right.coerceIn(0, width).toFloat()
            val bottom = r.bottom.coerceIn(0, height).toFloat()
            if (right - left < 2 || bottom - top < 2) continue
            canvas.drawRoundRect(left, top, right, bottom, radius, radius, fill)
        }
        return bmp
    }
}
