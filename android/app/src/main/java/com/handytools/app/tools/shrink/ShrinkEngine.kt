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
import androidx.media3.common.MimeTypes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.log10

/**
 * Shrink Photos / Shrink Videos on Android (29 Nov, the iPhone batch): smaller copies, checked — photos over the whole
 * picture (they must look the same), videos at seven frames (at worst a touch softer, and the page says which) — and
 * offered only when they save real space. Kept copies go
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

    /** A stand-in count, for the tests. */
    internal var countStand: Int? = null

    /** Videos over 1 GB, for the reminder. */
    fun gigVideos(ctx: Context): Int = countStand ?: runCatching {
        ctx.contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.SIZE} >= ?", arrayOf("1000000000"), null)?.use { it.count } ?: 0
    }.getOrDefault(0)

    /** In the app's own files (not the cache, which Android may empty), so a stopped run finds its finished copies again. */
    private fun outDir(ctx: Context) = File(ctx.filesDir, "shrink").also { it.mkdirs() }

    /** Whether a finished copy looks the same as its original, or only close (a video made smaller by design). Pure. */
    fun looksTheSame(db: Double) = db >= SAME_PICTURE_DB

    /** How the last copy's sound was made: "as it was", or "AAC" when the original's couldn't be copied as it was. For the tests. */
    @Volatile var soundAs = ""
    /** For the tests: the sound can't be copied as it is, as on a film whose sound the phone's writer refuses. */
    @Volatile internal var refuseAsIs = false
    /**
     * A genuinely smaller copy of a video at the same picture size and frame rate: aimed at about 55% of the original, and at 40%
     * when the first try saved too little (hard-to-compress footage overshoots). Checked at seven frames; one that is clearly
     * worse is never offered. Null when no try is both smaller and good; [couldnt] is called when that says nothing about its looks:
     * the phone couldn't make the copy at this picture size, or its frames couldn't be read to check it. The same for Shrink Videos, Free up space and the autorun.
     */
    suspend fun video(ctx: Context, given: Item, couldnt: () -> Unit = {}, /** Told why, when a smaller copy would lose something: it's left alone. */ left: (String) -> Unit = {}, strength: VideoStrength = VideoStrength.SAME, progress: (Float) -> Unit): Made? {
        withContext(Dispatchers.IO) { Keepsake.videoLoss(ctx, given.uri) ?: if (Keepsake.hiddenPlace(ctx, given.uri)) Keepsake.PLACE else null }?.let { left(it); return null }
        var tried = false
        // A film that has only just reached the phone has no length in Android's list yet; the film itself has.
        val it = if (given.durationMs > 0) given else given.copy(durationMs = withContext(Dispatchers.IO) { com.handytools.app.tools.power.MediaEngine.videoDurationMs(ctx, given.uri) })
        val hevc = runCatching { androidx.media3.transformer.EncoderUtil.getSupportedEncoders(MimeTypes.VIDEO_H265).isNotEmpty() }.getOrDefault(false)
        val shown = sizeOf { r -> r.setDataSource(ctx, it.uri) }
        val srcHevc = withContext(Dispatchers.IO) { runCatching { val x = android.media.MediaExtractor(); try { x.setDataSource(ctx, it.uri, null)
            (0 until x.trackCount).any { t -> x.getTrackFormat(t).getString(android.media.MediaFormat.KEY_MIME) == MimeTypes.VIDEO_H265 } } finally { x.release() } }.getOrDefault(false) }
        val scale = shown?.let { (long, short) -> strength.height(long, short)?.let { h -> h.toFloat() / short } }
        val tries = strength.bitrates(it.bytes, it.durationMs / 1000.0, srcHevc)
        val hadSound = withContext(Dispatchers.IO) { runCatching { com.handytools.app.tools.power.Pace.look(ctx, it.uri).sound }.getOrDefault(false) }
        soundAs = ""
        for ((n, bitrate) in tries.withIndex()) {
            val from = if (n == 0) 0f else 0.9f; val span = if (n == 0) 0.9f else 0.09f
            // The sound copied as it is; if that can't be written, or comes out without its sound, written again as AAC (as on the iPhone, 25 Dec).
            suspend fun make(aac: Boolean) = com.handytools.app.tools.autoruns.HeavyVideos.encode(ctx, it.uri, bitrate, if (hevc) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264,
                { p -> progress(from + span * p.toFloat()) }, scale = scale, aac = aac)
            var made = (if (refuseAsIs || soundAs == "AAC") null else make(false)) ?: if (com.handytools.app.tools.Trouble.now) break else null
            if (made != null && hadSound && !com.handytools.app.tools.power.Pace.look(ctx, Uri.fromFile(made)).sound) { made.delete(); made = null }
            if (made == null) { made = make(true) ?: if (com.handytools.app.tools.Trouble.now) break else continue; soundAs = "AAC" } else soundAs = "as it was"
            val out = File(outDir(ctx), "tenzy-${java.util.UUID.randomUUID()}.mp4")
            if (!made.renameTo(out)) { made.copyTo(out, overwrite = true); made.delete() }
            // A phone whose encoder stops below this size hands back a smaller picture: that isn't the same video.
            if (scale == null && shown != null && shown != sizeOf { r -> r.setDataSource(out.absolutePath) }) { out.delete(); continue }
            tried = true
            val after = out.length()
            if (!videoWorthIt(it.bytes, after)) { out.delete(); continue }
            val db = withContext(Dispatchers.Default) { worstVideoMatch(ctx, it.uri, out, it.durationMs) } ?: run { out.delete(); couldnt(); return null }
            if (db < strength.floor) { out.delete(); return null }     // smaller still would only look worse
            // As much a film as the original: its colors, its sound, its day and its place.
            val same = withContext(Dispatchers.IO) { val a = com.handytools.app.tools.power.Pace.look(ctx, it.uri); val b = com.handytools.app.tools.power.Pace.look(ctx, Uri.fromFile(out)); if (a.hdr && !b.hdr) Keepsake.HDR_VIDEO else if (a.sound && !b.sound || !Keepsake.carry(ctx, it.uri, out, it.taken)) Keepsake.DATE else null }
            if (same != null) { out.delete(); left(same); return null }
            Keepsake.spoil?.invoke(out)
            // The last look, at the file as it will be kept: all of its pictures, as long, its sound as long, and it opens.
            if (!Keepsake.matches(ctx, it.uri, out)) { out.delete(); left(Keepsake.BROKEN); return null }
            progress(1f)
            return Made(it, out, out.length(), db)
        }
        if (!tried) couldnt()
        return null
    }

    /** JPEG again at quality 85 with every detail as it was, checked over the whole picture. [left]: told why, when the photo holds something a copy would lose. */
    suspend fun photo(ctx: Context, it: Item, left: (String) -> Unit = {}): Made? = withContext(Dispatchers.Default) {
        fun read(u: Uri) = runCatching { ctx.contentResolver.openInputStream(u)?.use { s -> s.readBytes() } }.getOrNull()
        // Refused after all, it's read as Android gives it, and a place that may be missing counts.
        val open = if (Keepsake.allowed(ctx)) read(Keepsake.whole(ctx, it.uri)) else null; val bytes = open ?: read(it.uri) ?: return@withContext null
        Keepsake.photoLoss(bytes, open != null || it.uri.authority != MediaStore.AUTHORITY)?.let { why -> left(why); return@withContext null }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
        // 26 Dec: PNGs stay PNG (palette, then lossless, else JPEG as an opt-in), never silently left out.
        if (it.mime == "image/png" || it.name.endsWith(".png", true)) return@withContext pngSmaller(ctx, it, bmp, left).also { bmp.recycle() }
        val out = File(outDir(ctx), "tenzy-${java.util.UUID.randomUUID()}.jpg")
        val made = java.io.ByteArrayOutputStream().also { o -> bmp.compress(Bitmap.CompressFormat.JPEG, 85, o) }.toByteArray()
        out.writeBytes(Keepsake.withDetails(made, bytes))
        val after = out.length()
        if (!photoWorthIt(it.bytes, after)) { out.delete(); return@withContext null }
        val again = BitmapFactory.decodeFile(out.absolutePath) ?: run { out.delete(); return@withContext null }
        val db = psnr(gray(bmp, 640), gray(again, 640))
        bmp.recycle(); again.recycle()
        if (db < SAME_PICTURE_DB) { out.delete(); return@withContext null }
        Made(it, out, after, db)
    }

    const val PNG_LONGEST = 4096

    /** A PNG, smaller and still PNG: 256-colour palette with dithering at the strongest deflate when it looks the same;
     *  else written again losslessly (4096 px at most); else a JPEG offered as a clear opt-in (type shown, off until
     *  picked). Null with the reason told through [left] when none of these saves anything. */
    private fun pngSmaller(ctx: Context, it: Item, bmp: Bitmap, left: (String) -> Unit): Made? {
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
        if (bmp.hasAlpha()) { left("Has see-through parts; already as small as it can be"); return null }
        val jpg = File(outDir(ctx), "tenzy-${java.util.UUID.randomUUID()}.jpg")
        jpg.outputStream().use { o -> bmp.compress(Bitmap.CompressFormat.JPEG, 90, o) }
        val again = BitmapFactory.decodeFile(jpg.absolutePath)
        val db = again?.let { a -> psnr(gray(bmp, 640), gray(a, 640)).also { a.recycle() } } ?: 0.0
        if (!photoWorthIt(it.bytes, jpg.length()) || db < SAME_PICTURE_DB) { jpg.delete(); left("Already as small as it can be"); return null }
        return Made(it, jpg, jpg.length(), db, keepNew = false, newType = "JPEG")
    }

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

    /** The upright picture's sides, longest first (a turned video is the same picture), or null when it can't be told. */
    private fun sizeOf(open: (MediaMetadataRetriever) -> Unit): Pair<Int, Int>? {
        val r = MediaMetadataRetriever()
        return try {
            open(r)
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull(); val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            if (w == null || h == null) null else maxOf(w, h) to minOf(w, h)
        } catch (_: Throwable) { null } finally { runCatching { r.release() } }
    }

    /** Frames out of one video. A reader that has stumbled gives nothing more, so a fresh one is opened for another go. */
    private class Frames(private val open: (MediaMetadataRetriever) -> Unit) {
        private var r = MediaMetadataRetriever().also(open)
        fun at(us: Long): IntArray? = get(us) ?: run { close(); r = MediaMetadataRetriever().also(open); get(us) }
        private fun get(us: Long): IntArray? = try { r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)?.let { b -> gray(b, 320).also { b.recycle() } } } catch (_: Throwable) { null }
        fun close() { runCatching { r.release() } }
    }

    /** The original's own key frames nearest to [at], each once. */
    private fun keyFrames(ctx: Context, src: Uri, at: List<Long>): List<Long> {
        val x = android.media.MediaExtractor()
        return try {
            x.setDataSource(ctx, src, null)
            val t = (0 until x.trackCount).firstOrNull { x.getTrackFormat(it).getString(android.media.MediaFormat.KEY_MIME)?.startsWith("video/") == true } ?: return emptyList(); x.selectTrack(t)
            at.map { x.seekTo(it, android.media.MediaExtractor.SEEK_TO_CLOSEST_SYNC); x.sampleTime }.filter { it >= 0 }.distinct()
        } catch (_: Throwable) { emptyList() } finally { x.release() }
    }

    /** The worst match over seven moments. One that neither reader gives up is passed over, but most must have been compared: null when they weren't. */
    internal fun worstVideoMatch(ctx: Context, src: Uri, out: File, durationMs: Long): Double? {
        var a: Frames? = null; var b: Frames? = null
        return try {
            a = Frames { it.setDataSource(ctx, src) }; b = Frames { it.setDataSource(out.absolutePath) }
            var worst = 99.0; var compared = 0
            fun look(us: Long) {
                val fa = a.at(us); val fb = if (fa == null) null else b.at(us)
                if (fa == null || fb == null) { android.util.Log.w("Shrink", "no frame at $us: ${if (fa == null) "the original" else "the copy"}"); return }
                compared++; worst = minOf(worst, psnr(fa, fb))
            }
            val at = listOf(0.05, 0.2, 0.35, 0.5, 0.65, 0.8, 0.95).map { (durationMs * it * 1000).toLong() }
            for ((n, us) in at.withIndex()) { if (n == 2 && compared == 0) break; look(us) }
            // A big film on a slow phone: a frame between two key frames takes longer to work out than the reader waits. The key frames
            // themselves open at once, and a camera writes one every second.
            if (compared < 5) { compared = 0; worst = 99.0; for (us in keyFrames(ctx, src, at)) look(us) }
            if (compared >= 5) worst else null
        } catch (_: Throwable) { null } finally { a?.close(); b?.close() }
    }

    // MARK: keeping

    /** Adds the new copy next to the original (same album, same date). Null if the phone wouldn't take it. */
    fun saveCopy(ctx: Context, m: Made, videos: Boolean): Uri? {
        // On the same card as the original, and a favorite if it was one.
        val was = Keepsake.listed(ctx, m.item.uri); val card = was.volume?.takeIf { Build.VERSION.SDK_INT >= 29 }
        val base = if (card != null) (if (videos) MediaStore.Video.Media.getContentUri(card) else MediaStore.Images.Media.getContentUri(card)) else if (videos) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val png = m.file.extension.equals("png", true)
        val name = m.item.name.substringBeforeLast('.') + (if (videos) ".mp4" else if (png) ".png" else ".jpg")
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, if (videos) "video/mp4" else if (png) "image/png" else "image/jpeg")
            val day = Keepsake.day(ctx, m.item.uri, m.item.taken); if (day > 0) put("datetaken", day)
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, m.item.folder ?: (if (videos) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES))
                put(MediaStore.MediaColumns.IS_PENDING, 1)
                if (Build.VERSION.SDK_INT >= 30 && was.favorite) put(MediaStore.MediaColumns.IS_FAVORITE, 1)
            }
        }
        val uri = runCatching { ctx.contentResolver.insert(base, v) }.getOrNull() ?: return null
        val ok = runCatching { ctx.contentResolver.openOutputStream(uri)?.use { o -> m.file.inputStream().use { it.copyTo(o) } } != null }.getOrDefault(false)
        if (!ok) { runCatching { ctx.contentResolver.delete(uri, null, null) }; return null }
        if (!Keepsake.arrived(ctx, m.file, uri)) return null
        if (Build.VERSION.SDK_INT >= 29) runCatching { ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) }
        Keepsake.dayRight(ctx, uri, Keepsake.day(ctx, m.item.uri, m.item.taken))
        return uri
    }

    fun human(b: Long): String = com.handytools.app.tools.spaceclean.SpaceCleanerEngine.humanSize(b)
}
