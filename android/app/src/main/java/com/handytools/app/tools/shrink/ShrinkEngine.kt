package com.handytools.app.tools.shrink

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.log10

/**
 * Shrink Photos / Shrink Videos on Android (29 Nov, the iPhone batch): smaller copies that look the same, checked —
 * videos at seven frames, photos over the whole picture — and offered only when they save real space. Kept copies go
 * into the same album with the original's date; the originals go to the phone's bin (30 days) through Android's own
 * confirmation.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object ShrinkEngine {
    const val SAME_PICTURE_DB = 38.0

    data class Item(val uri: Uri, val bytes: Long, val name: String, val taken: Long, val durationMs: Long, val width: Int, val height: Int, val folder: String?, val mime: String)
    /** [newType]: set when the copy is a different file type (a PNG offered as JPEG); then it's an opt-in, off until chosen. */
    data class Made(val item: Item, val file: File, val after: Long, val worstDb: Double, val keepNew: Boolean = true, val newType: String? = null) {
        val saving: Long get() = maxOf(0L, item.bytes - after)
    }

    fun videoWorthIt(original: Long, smaller: Long) = smaller in 1 until original && (original - smaller) >= maxOf(10_000_000.0, original * 0.2)
    fun photoWorthIt(original: Long, smaller: Long) = smaller in 1 until original && (original - smaller) >= maxOf(300_000.0, original * 0.2)

    /** Biggest first: videos of 25 MB and up, or JPEG photos of 1 MB and up. */
    fun candidates(ctx: Context, videos: Boolean, max: Int = 200): List<Item> {
        val base = if (videos) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val proj = mutableListOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DISPLAY_NAME,
            "datetaken", MediaStore.MediaColumns.WIDTH, MediaStore.MediaColumns.HEIGHT, MediaStore.MediaColumns.MIME_TYPE)
        if (videos) proj += MediaStore.Video.Media.DURATION
        if (Build.VERSION.SDK_INT >= 29) proj += MediaStore.MediaColumns.RELATIVE_PATH
        val min = if (videos) 25_000_000L else 1_000_000L
        val sel = "${MediaStore.MediaColumns.SIZE} >= ?" + if (videos) "" else " AND ${MediaStore.MediaColumns.MIME_TYPE} IN ('image/jpeg', 'image/png')"
        val out = ArrayList<Item>()
        runCatching {
            ctx.contentResolver.query(base, proj.toTypedArray(), sel, arrayOf(min.toString()), "${MediaStore.MediaColumns.SIZE} DESC")?.use { c ->
                while (c.moveToNext() && out.size < max) {
                    val id = c.getLong(0)
                    out += Item(ContentUris.withAppendedId(base, id), c.getLong(1), c.getString(2) ?: "", c.getLong(3), if (videos) c.getLong(proj.indexOf(MediaStore.Video.Media.DURATION)) else 0L,
                        c.getInt(4), c.getInt(5), if (Build.VERSION.SDK_INT >= 29) c.getString(proj.indexOf(MediaStore.MediaColumns.RELATIVE_PATH)) else null, c.getString(6) ?: "")
                }
            }
        }
        return out
    }

    /** Videos over 1 GB, for the reminder. */
    fun gigVideos(ctx: Context): Int = runCatching {
        ctx.contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.SIZE} >= ?", arrayOf("1000000000"), null)?.use { it.count } ?: 0
    }.getOrDefault(0)

    /** In the app's own files (not the cache, which Android may empty), so a stopped Free up gigabytes run finds its finished copies again. */
    private fun outDir(ctx: Context) = File(ctx.filesDir, "shrink").also { it.mkdirs() }

    /** HEVC at about 60% of the original bitrate, same size and frame rate, then checked frame by frame. */
    suspend fun video(ctx: Context, it: Item, progress: (Float) -> Unit): Made? {
        val out = File(outDir(ctx), "tenzy-${java.util.UUID.randomUUID()}.mp4")
        val srcBitrate = if (it.durationMs > 0) (it.bytes * 8_000 / it.durationMs).toInt() else 0
        val bitrate = if (srcBitrate > 0) (srcBitrate * 0.6).toInt().coerceAtLeast(2_000_000) else null
        val ok = withContext(Dispatchers.Main) {
            withTimeoutOrNull(60 * 60_000L) {
                coroutineScope {
                    var t: Transformer? = null
                    val ticker = launch { val h = ProgressHolder(); while (true) { delay(500); t?.let { tr -> if (tr.getProgress(h) == Transformer.PROGRESS_STATE_AVAILABLE) progress(h.progress / 100f) } } }
                    val r = suspendCancellableCoroutine<Boolean> { cont ->
                        val listener = object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (cont.isActive) cont.resume(true) }
                            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { if (cont.isActive) cont.resume(false) }
                        }
                        try {
                            val b = Transformer.Builder(ctx).setVideoMimeType(MimeTypes.VIDEO_H265).addListener(listener)
                            if (bitrate != null) b.setEncoderFactory(DefaultEncoderFactory.Builder(ctx)
                                .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build()).build())
                            t = b.build()
                            cont.invokeOnCancellation { runCatching { t?.cancel() } }
                            t!!.start(EditedMediaItem.Builder(MediaItem.fromUri(it.uri)).build(), out.absolutePath)
                        } catch (_: Throwable) { if (cont.isActive) cont.resume(false) }
                    }
                    ticker.cancel(); r
                }
            } ?: false
        }
        val after = out.length()
        if (!ok || !videoWorthIt(it.bytes, after)) { out.delete(); return null }
        val db = withContext(Dispatchers.Default) { worstVideoMatch(ctx, it.uri, out, it.durationMs) }
        if (db < SAME_PICTURE_DB) { out.delete(); return null }
        return Made(it, out, after, db)
    }

    /** JPEG again at quality 85 with every EXIF detail copied, checked over the whole picture. */
    suspend fun photo(ctx: Context, it: Item): Made? = withContext(Dispatchers.Default) {
        val bytes = runCatching { ctx.contentResolver.openInputStream(it.uri)?.use { s -> s.readBytes() } }.getOrNull() ?: return@withContext null
        val bmp0 = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
        // 26 Dec: PNGs stay PNG (the type is never changed). Written again losslessly; a very large one (over 4096 px on
        // its long side) is also brought down to 4096 px. A PNG that gets no smaller is counted as "left as it is".
        val png = it.mime == "image/png" || it.name.endsWith(".png", true)
        if (png) return@withContext pngSmaller(ctx, it, bmp0).also { bmp0.recycle() }
        val long = maxOf(bmp0.width, bmp0.height)
        val bmp = if (png && long > PNG_LONGEST) Bitmap.createScaledBitmap(bmp0, (bmp0.width.toLong() * PNG_LONGEST / long).toInt().coerceAtLeast(1), (bmp0.height.toLong() * PNG_LONGEST / long).toInt().coerceAtLeast(1), true) else bmp0
        val out = File(outDir(ctx), "tenzy-${java.util.UUID.randomUUID()}." + if (png) "png" else "jpg")
        out.outputStream().use { o -> if (png) bmp.compress(Bitmap.CompressFormat.PNG, 100, o) else bmp.compress(Bitmap.CompressFormat.JPEG, 85, o) }
        runCatching {
            val src = ExifInterface(bytes.inputStream()); val dst = ExifInterface(out.absolutePath)
            EXIF_TAGS.forEach { tag -> src.getAttribute(tag)?.let { v -> dst.setAttribute(tag, v) } }
            dst.saveAttributes()
        }
        val after = out.length()
        if (!photoWorthIt(it.bytes, after)) { out.delete(); return@withContext null }
        val again = BitmapFactory.decodeFile(out.absolutePath) ?: run { out.delete(); return@withContext null }
        val db = psnr(gray(bmp0, 640), gray(again, 640))
        if (bmp !== bmp0) bmp.recycle(); bmp0.recycle(); again.recycle()
        if (db < SAME_PICTURE_DB) { out.delete(); return@withContext null }
        Made(it, out, after, db)
    }

    const val PNG_LONGEST = 4096
    /** Why an item got no smaller copy, by uri, for its row (nothing is left out without a reason). */
    val why = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** A PNG, smaller and still PNG: 256-colour palette with dithering at the strongest deflate when it looks the same;
     *  else written again losslessly (scaled to 4096 px if huge); else a JPEG offered as a clear opt-in (type shown, off
     *  until the person picks it). Null only if even that saves nothing; the page then counts it as "left as it is". */
    private fun pngSmaller(ctx: Context, it: Item, bmp: Bitmap): Made? {
        val w = bmp.width; val h = bmp.height
        if (w.toLong() * h <= 40_000_000L) {
            val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
            val pal = PngQuant.medianCut(px, 256); val idx = PngQuant.map(px, w, h, pal, true)
            val db = PngQuant.psnrArgb(px, PngQuant.decodeIndices(idx, pal))
            if (db >= SAME_PICTURE_DB) {
                val bytes = PngQuant.write(idx, w, h, pal)
                if (photoWorthIt(it.bytes, bytes.size.toLong())) {
                    val out = File(outDir(ctx), "tenzy-${java.util.UUID.randomUUID()}.png"); out.writeBytes(bytes)
                    return Made(it, out, out.length(), db)
                }
            }
        }
        val long = maxOf(w, h)
        val scaled = if (long > PNG_LONGEST) Bitmap.createScaledBitmap(bmp, (w.toLong() * PNG_LONGEST / long).toInt().coerceAtLeast(1), (h.toLong() * PNG_LONGEST / long).toInt().coerceAtLeast(1), true) else bmp
        val out = File(outDir(ctx), "tenzy-${java.util.UUID.randomUUID()}.png")
        out.outputStream().use { o -> scaled.compress(Bitmap.CompressFormat.PNG, 100, o) }
        if (photoWorthIt(it.bytes, out.length())) {
            val db = psnr(gray(bmp, 640), gray(scaled, 640)); if (scaled !== bmp) scaled.recycle()
            if (db >= SAME_PICTURE_DB) return Made(it, out, out.length(), db)
        } else if (scaled !== bmp) scaled.recycle()
        out.delete()
        // Still PNG won't get smaller: offer it as JPEG, clearly, and only if the person picks it.
        if (bmp.hasAlpha()) { why[it.uri.toString()] = "Has see-through parts; already as small as it can be"; return null }   // JPEG would lose its transparency
        val jpg = File(outDir(ctx), "tenzy-${java.util.UUID.randomUUID()}.jpg")
        jpg.outputStream().use { o -> bmp.compress(Bitmap.CompressFormat.JPEG, 90, o) }
        val again = BitmapFactory.decodeFile(jpg.absolutePath)
        val db = again?.let { a -> psnr(gray(bmp, 640), gray(a, 640)).also { a.recycle() } } ?: 0.0
        if (!photoWorthIt(it.bytes, jpg.length()) || db < SAME_PICTURE_DB) { jpg.delete(); why[it.uri.toString()] = "Already as small as it can be"; return null }
        return Made(it, jpg, jpg.length(), db, keepNew = false, newType = "JPEG")
    }

    private val EXIF_TAGS = listOf(ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_ORIENTATION, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)

    // MARK: checking

    fun gray(b: Bitmap, width: Int): IntArray {
        val h = maxOf(1, (b.height.toLong() * width / maxOf(1, b.width)).toInt())
        val s = Bitmap.createScaledBitmap(b, width, h, true)
        val px = IntArray(width * h); s.getPixels(px, 0, width, 0, 0, width, h)
        if (s != b) s.recycle()
        return IntArray(px.size) { i -> val c = px[i]; ((c shr 16 and 0xFF) * 299 + (c shr 8 and 0xFF) * 587 + (c and 0xFF) * 114) / 1000 }
    }

    fun psnr(a: IntArray, b: IntArray): Double {
        val n = minOf(a.size, b.size); if (n == 0) return 0.0
        var sum = 0.0
        for (i in 0 until n) { val d = (a[i] - b[i]).toDouble(); sum += d * d }
        val mse = sum / n
        return if (mse == 0.0) 99.0 else 10 * log10(255.0 * 255.0 / mse)
    }

    private fun worstVideoMatch(ctx: Context, src: Uri, out: File, durationMs: Long): Double {
        val a = MediaMetadataRetriever(); val b = MediaMetadataRetriever()
        return try {
            a.setDataSource(ctx, src); b.setDataSource(out.absolutePath)
            var worst = 99.0
            for (f in listOf(0.05, 0.2, 0.35, 0.5, 0.65, 0.8, 0.95)) {
                val us = (durationMs * f * 1000).toLong()
                val fa = a.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST) ?: return 0.0
                val fb = b.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST) ?: return 0.0
                worst = minOf(worst, psnr(gray(fa, 320), gray(fb, 320)))
                fa.recycle(); fb.recycle()
            }
            worst
        } catch (_: Throwable) { 0.0 } finally { runCatching { a.release() }; runCatching { b.release() } }
    }

    // MARK: keeping

    /** Adds the new copy next to the original (same album, same date). Null if the phone wouldn't take it. */
    fun saveCopy(ctx: Context, m: Made, videos: Boolean): Uri? {
        val base = if (videos) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val png = m.file.extension.equals("png", true)
        val name = m.item.name.substringBeforeLast('.') + (if (videos) ".mp4" else if (png) ".png" else ".jpg")
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, if (videos) "video/mp4" else if (png) "image/png" else "image/jpeg")
            if (m.item.taken > 0) put("datetaken", m.item.taken)
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, m.item.folder ?: (if (videos) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES))
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val uri = runCatching { ctx.contentResolver.insert(base, v) }.getOrNull() ?: return null
        val ok = runCatching { ctx.contentResolver.openOutputStream(uri)?.use { o -> m.file.inputStream().use { it.copyTo(o) } } != null }.getOrDefault(false)
        if (!ok) { runCatching { ctx.contentResolver.delete(uri, null, null) }; return null }
        if (Build.VERSION.SDK_INT >= 29) runCatching { ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) }
        return uri
    }

    fun human(b: Long): String = com.handytools.app.tools.spaceclean.SpaceCleanerEngine.humanSize(b)
}
