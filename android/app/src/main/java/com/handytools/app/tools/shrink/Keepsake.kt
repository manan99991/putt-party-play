package com.handytools.app.tools.shrink

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.handytools.app.tools.power.Pace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * What an original holds besides its picture (24 Dec: a smaller copy never takes its place if something would be lost without a word). Used by Shrink Photos,
 * Shrink Videos, Free up space, the autorun and "save and bin the original". What can be carried over is (date, place, album, favorite, every detail in the
 * file); what can't leaves that item alone, with the reason. The reasons are English and translated where they're shown.
 */
object Keepsake {
    const val MOTION = "It's a motion photo. A smaller copy would lose the moving part."
    const val HDR_PHOTO = "It's an HDR photo. A smaller copy would lose its extra brightness."
    const val DEPTH = "It's a portrait with depth. A smaller copy would lose the depth, so its background couldn't be changed later."
    const val ROUND = "It's a 360° picture. A smaller copy couldn't be looked around in."
    const val MORE = "It holds more than one picture. A smaller copy would keep only the first."
    const val PLACE = "It may hold the place where it was taken, and Tenzy isn't allowed to read that, so a copy could lose it."
    const val SLOW = "It's a slow-motion video. A smaller copy wouldn't play slowly any more."
    const val HDR_VIDEO = "It's an HDR video, and this phone can't make a smaller one that is."
    const val TRACKS = "It has more than one sound track. A smaller copy would keep only the first."
    const val DATE = "Its date or place couldn't be carried over to a smaller copy."

    const val BROKEN = "The copy didn't come out whole, so your original was kept."

    /** The original with nothing hidden: Android takes the place out of what other apps read unless they ask for it. */
    fun whole(ctx: Context, u: Uri): Uri = if (Build.VERSION.SDK_INT >= 29 && u.authority == MediaStore.AUTHORITY && allowed(ctx)) runCatching { MediaStore.setRequireOriginal(u) }.getOrDefault(u) else u
    fun allowed(ctx: Context) = Build.VERSION.SDK_INT < 29 || ctx.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED

    // ------------------------------------------------------------------ photos

    /** One piece of a JPEG before its picture: [kind] is the marker, [from]..[to] the whole piece with its marker. */
    private class Piece(val kind: Int, val from: Int, val to: Int)
    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
    private fun pieces(b: ByteArray): List<Piece> { val out = ArrayList<Piece>(); var i = 2
        while (i + 4 <= b.size && u8(b, i) == 0xFF) { val k = u8(b, i + 1); if (k == 0xFF) { i++; continue }; if (k == 0xDA || k == 0xD9) break; val n = (u8(b, i + 2) shl 8) + u8(b, i + 3); if (i + 2 + n > b.size) break; out += Piece(k, i, i + 2 + n); i += 2 + n }
        return out }
    /** Where the first picture ends. */
    private fun end(b: ByteArray): Int { var i = pieces(b).lastOrNull()?.to ?: 2
        while (i + 1 < b.size) { if (u8(b, i) != 0xFF) { i++; continue }; val k = u8(b, i + 1)
            if (k == 0xD9) return i + 2; if (k == 0 || k == 0xFF || k in 0xD0..0xD7 || k == 1) { i += (if (k == 0xFF) 1 else 2) } else { if (i + 3 >= b.size) break; i += 2 + (u8(b, i + 2) shl 8) + u8(b, i + 3) } }
        return b.size }
    private fun has(b: ByteArray, w: String, from: Int, to: Int): Boolean { val p = w.toByteArray(Charsets.ISO_8859_1); val last = minOf(to, b.size) - p.size
        for (i in from..last) if (b[i] == p[0] && p.indices.all { b[i + it] == p[it] }) return true
        return false }

    /** Whether a photo says where it was taken; null when it may, and Android keeps it from us. A photo from the picker is looked up in the phone's own list. The place itself goes nowhere: not on the page, not in a log. */
    fun photoPlace(ctx: Context, u: Uri): Boolean? {
        fun read(x: Uri): ByteArray? = runCatching { ctx.contentResolver.openInputStream(x)?.use { it.readBytes() } }.getOrNull()
        fun at(b: ByteArray?) = b != null && runCatching { ExifInterface(b.inputStream()).latLong != null }.getOrDefault(false)
        val given = read(u); if (at(given)) return true
        val own = com.handytools.app.tools.power.OriginalVideo.idIn(u.toString())?.let { android.content.ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, it) }
        val open = if (own == null || !allowed(ctx)) null else read(whole(ctx, own))
        // The very same photo, seen whole: the same length.
        if (open != null && given != null && open.size == given.size) return at(open)
        return if (given != null && hiddenPlace(given)) null else false
    }

    /** What a remade JPEG would lose, or null. [placed]: whether the bytes were read with nothing hidden. */
    fun photoLoss(b: ByteArray, placed: Boolean = true): String? {
        if (b.size < 4 || u8(b, 0) != 0xFF || u8(b, 1) != 0xD8) return null
        val head = pieces(b); val top = head.lastOrNull()?.to ?: 2; val tail = end(b)
        fun said(vararg w: String) = w.any { x -> has(b, x, 0, top) }
        fun after(vararg w: String) = w.any { x -> has(b, x, tail, b.size) }
        return when {
            said("MotionPhoto=\"1\"", "MotionPhoto>1<", "MicroVideo=\"1\"", "Semantic=\"MotionPhoto\"") || after("ftypmp4", "ftypisom", "ftypqt", "ftypmp42", "ftyphvc1", "MotionPhoto_Data") -> MOTION
            said("GDepth", "photos/dd/1.0", "depthmap", "DepthMap") || after("DualShot_DepthMap", "DepthMap") -> DEPTH
            said("hdrgm:", "hdr-gain-map", "iso:ts:21496", "GainMap", "HDRGainMap") || after("hdrgm:", "hdr-gain-map", "iso:ts:21496", "HDRGainMap") -> HDR_PHOTO
            said("GPano:", "ProjectionType=\"equirectangular") -> ROUND
            // Another picture behind the first. A camera's few bytes of its own there are nothing a person can miss.
            b.size - tail > 8_192 && (tail until b.size).any { b[it] != 0.toByte() } -> MORE
            !placed && hiddenPlace(b) -> PLACE
            else -> null
        }
    }
    /**
     * The details name a place, and there's nothing in it: Android wrote over it on the way to us. It leaves the names standing, so they are looked up in the
     * file itself: the list of details (IFD0) points to the list about the place, which names a latitude (2) or a longitude (4).
     */
    private fun hiddenPlace(b: ByteArray): Boolean = runCatching { ExifInterface(b.inputStream()).latLong == null && namesPlace(b) }.getOrDefault(false)
    private fun namesPlace(b: ByteArray): Boolean {
        val e = pieces(b).firstOrNull { it.kind == 0xE1 && has(b, "Exif\u0000\u0000", it.from + 4, it.from + 10) } ?: return false
        val t = ByteBuffer.wrap(b, e.from + 10, e.to - e.from - 10).slice(); t.order(if (t.get(0) == 'I'.code.toByte()) java.nio.ByteOrder.LITTLE_ENDIAN else java.nio.ByteOrder.BIG_ENDIAN)
        fun names(at: Int): Map<Int, Int> { if (at <= 0 || at + 2 > t.limit()) return emptyMap(); val n = t.getShort(at).toInt() and 0xFFFF; return (0 until n).map { at + 2 + it * 12 }.filter { it + 12 <= t.limit() }.associate { (t.getShort(it).toInt() and 0xFFFF) to t.getInt(it + 8) } }
        val about = names(names(t.getInt(4))[0x8825] ?: return false); return 2 in about || 4 in about
    }

    /** [made] with every detail piece of [from] exactly as it was: the camera's, the place, the words, the rating. */
    fun withDetails(made: ByteArray, from: ByteArray): ByteArray {
        val keep = pieces(from).filter { it.kind == 0xE1 || it.kind == 0xED || it.kind == 0xFE }; if (keep.isEmpty()) return made
        val own = pieces(made); val out = java.io.ByteArrayOutputStream(made.size + keep.sumOf { it.to - it.from }); out.write(made, 0, 2)
        own.filter { it.kind == 0xE0 }.forEach { out.write(made, it.from, it.to - it.from) }; keep.forEach { out.write(from, it.from, it.to - it.from) }
        own.filter { it.kind != 0xE0 && it.kind != 0xE1 && it.kind != 0xED && it.kind != 0xFE }.forEach { out.write(made, it.from, it.to - it.from) }
        val rest = own.lastOrNull()?.to ?: 2; out.write(made, rest, made.size - rest); return out.toByteArray()
    }

    // ------------------------------------------------------------------ videos

    private fun <T> ask(ctx: Context, u: Uri, f: (MediaMetadataRetriever) -> T): T? { val r = MediaMetadataRetriever(); return try { r.setDataSource(ctx, u); f(r) } catch (_: Throwable) { null } finally { runCatching { r.release() } } }
    /** What a smaller video would lose, or null. */
    fun videoLoss(ctx: Context, u: Uri): String? {
        val v = runCatching { com.handytools.app.tools.power.Pace.look(ctx, u) }.getOrNull() ?: return null
        val filmed = ask(ctx, u) { it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toDoubleOrNull() } ?: 0.0
        var sounds = 0; runCatching { val x = MediaExtractor(); try { x.setDataSource(ctx, u, null); for (i in 0 until x.trackCount) if (x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")) sounds++ } finally { x.release() } }
        return when { v.fps >= 100 || filmed >= 100 || filmed > 0 && filmed > v.fps * 1.5 -> SLOW; v.mime == "video/dolby-vision" -> HDR_VIDEO; sounds > 1 -> TRACKS; else -> null }
    }
    fun place(ctx: Context, u: Uri): String? = ask(ctx, u) { it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION) }?.takeIf { it.isNotBlank() }

    /** The film has a place that Android took out on the way to us: its box is there with nothing in it, or is an empty one (named "free", or all zeros) among the film's own details, where nothing else leaves one. */
    fun hiddenPlace(ctx: Context, u: Uri): Boolean = Build.VERSION.SDK_INT >= 29 && u.authority == MediaStore.AUTHORITY && place(ctx, whole(ctx, u)) == null && runCatching { ctx.contentResolver.openFileDescriptor(u, "r")?.use { d -> java.io.FileInputStream(d.fileDescriptor).channel.use { c -> var there = false; val read = { p: Long, b: ByteBuffer -> c.read(b, p) > 0 }
        boxes(0, c.size(), read) { name, a, z -> if (name == "moov") boxes(a, z, read) { n, q, e -> if (n == "udta") boxes(q, e, read) { w, _, _ -> if (w == "\u00A9xyz" || w == "loci" || w == "free" || w.all { ch -> ch.code == 0 }) there = true; true }; true }; name != "moov" }; there } } ?: false }.getOrDefault(false)

    /** The original's place and date put into [made]; false when they couldn't be, so the copy isn't good enough to take its place. [taken]: the day the phone's list has, in ms. */
    suspend fun carry(ctx: Context, original: Uri, made: File, taken: Long): Boolean {
        val u = whole(ctx, original); val at = place(ctx, u); val mine = Uri.fromFile(made)
        if (at != null && place(ctx, mine) == null) { val m = Regex("""([+-]\d+(?:\.\d+)?)([+-]\d+(?:\.\d+)?)""").find(at) ?: return false; if (!placed(ctx, made, m.groupValues[1].toFloat(), m.groupValues[2].toFloat()) || place(ctx, mine) == null) return false }
        val when0 = runCatching { ctx.contentResolver.openFileDescriptor(u, "r")?.use { d -> java.io.FileInputStream(d.fileDescriptor).channel.use { c -> born(c) } } }.getOrNull()?.takeIf { it > 0 } ?: day(ctx, original, taken).let { if (it > 0) it / 1000 + EPOCH else 0 }
        return when0 == 0L || runCatching { RandomAccessFile(made, "rw").use { f -> dated(f, when0) } }.getOrDefault(false)
    }
    /** Seconds between 1904, where films count from, and 1970. */
    private const val EPOCH = 2_082_844_800L

    /** For the tests: the copy stops after so many pieces, as on a phone that runs out of room. */
    @Volatile internal var cutAt = 0
    /** For the tests: done to a finished copy after everything has been carried over. */
    @Volatile internal var spoil: ((File) -> Unit)? = null

    /** Why the last one didn't match, for the log and the tests. */
    @Volatile internal var unlike = ""
    /** Whether [made], as it will be kept, is all of [original]: every picture, as long, its sound as long, and it opens. An original only goes after this. */
    suspend fun matches(ctx: Context, original: Uri, made: File): Boolean {
        val mine = Uri.fromFile(made); val b = Pace.through(ctx, mine)
        // A trimmed original counts by what it shows.
        val a = Pace.through(ctx, original).let { r -> withContext(Dispatchers.IO) { com.handytools.app.tools.power.Hidden.of(ctx, original) }?.let { h -> Pace.Read(r.all, r.times.filter { it < h.us - 1_000 }, h.us, r.why) } ?: r }
        fun span(r: Pace.Read) = if (r.times.isEmpty()) 0L else r.times.last() - r.times.first()
        val (sa, sb) = withContext(Dispatchers.IO) { heard(ctx, original) to heard(ctx, mine) }
        val why = a.why ?: b.why ?: if (abs(a.times.size - b.times.size) > 2) "${b.times.size} pictures of ${a.times.size}" else if (abs(span(a) - span(b)) > 150_000 || abs(a.us - b.us) > 500_000) "${b.us / 1000} ms of ${a.us / 1000}"
            else if ((sa == null) != (sb == null) || sa != null && sb != null && abs(sa - sb) > 300_000) "${sb?.div(1000)} ms of sound, not ${sa?.div(1000)}" else Pace.faulty(ctx, mine, b)
        unlike = why.orEmpty(); if (why != null) android.util.Log.w("Keepsake", "the copy isn't whole: $why"); return why == null
    }
    /** How long the sound goes on, from its first piece to its last; null without any. */
    private fun heard(ctx: Context, u: Uri): Long? { val x = MediaExtractor(); try { x.setDataSource(ctx, u, null); val t = (0 until x.trackCount).firstOrNull { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") } ?: return null
        x.selectTrack(t); if (x.sampleTrackIndex < 0) return null
        // Most films start their sound a few hundredths before zero (what the encoder needs to get going): that's sound too.
        val from = x.sampleTime.coerceAtLeast(0); var to = from; val end = com.handytools.app.tools.power.Hidden.of(ctx, u)?.us ?: Long.MAX_VALUE; while (x.sampleTrackIndex >= 0 && x.sampleTime < end) { to = maxOf(to, x.sampleTime); if (!x.advance()) break }; return to - from } catch (_: Exception) { return null } finally { x.release() } }
    /** Whether what the phone's gallery now holds is [f], byte for byte. When it isn't, it's taken away again. */
    fun arrived(ctx: Context, f: File, u: Uri): Boolean { val ok = runCatching { (ctx.contentResolver.openInputStream(whole(ctx, u)) ?: throw java.io.FileNotFoundException("this file can\'t be opened")).buffered(1 shl 16).use { a -> f.inputStream().buffered(1 shl 16).use { b -> val p = ByteArray(1 shl 16); val q = ByteArray(1 shl 16)
            fun fill(s: java.io.InputStream, z: ByteArray): Int { var n = 0; while (n < z.size) { val k = s.read(z, n, z.size - n); if (k < 0) break; n += k }; return n }
            var same = true; while (same) { val n = fill(a, p); val m = fill(b, q); if (n != m || !p.contentEquals(q)) same = false; if (n < p.size) break }; same } } }.getOrDefault(false)
        if (!ok) { android.util.Log.w("Keepsake", "what was saved isn't what was made"); runCatching { ctx.contentResolver.delete(u, null, null) } }; return ok }

    /** The same tracks in a new file that also says where. */
    private suspend fun placed(ctx: Context, f: File, lat: Float, lon: Float): Boolean { val out = File(f.path + ".place"); var ok = false; val x = MediaExtractor(); var m: MediaMuxer? = null
        try { x.setDataSource(f.path); m = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4); m.setLocation(lat, lon); val to = HashMap<Int, Int>(); var room = 1 shl 20; var pictures = 0; var wrote = 0
            for (i in 0 until x.trackCount) { val g = x.getTrackFormat(i); val k = g.getString(MediaFormat.KEY_MIME).orEmpty(); if (!k.startsWith("video/") && !k.startsWith("audio/")) continue
                if (k.startsWith("video/") && g.containsKey(MediaFormat.KEY_ROTATION)) m.setOrientationHint(g.getInteger(MediaFormat.KEY_ROTATION)); if (g.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) room = maxOf(room, g.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)); to[i] = m.addTrack(g); x.selectTrack(i) }
            m.start(); val b = ByteBuffer.allocateDirect(room); val info = MediaCodec.BufferInfo()
            while (true) { val n = x.readSampleData(b, 0); if (n < 0) break; info.set(0, n, x.sampleTime, if (x.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0); m.writeSampleData(to[x.sampleTrackIndex]!!, b, info); wrote++; if (wrote == cutAt) break; x.advance(); b.clear() }
            m.stop(); ok = wrote > 0 && matches(ctx, Uri.fromFile(f), out)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("Keepsake", "place: $e") } finally { runCatching { m?.release() }; x.release() }
        return if (ok && out.renameTo(f)) true else { out.delete(); false } }

    /** The boxes of an MP4 from [at] to [end]: name, where its inside starts, where it ends. */
    private inline fun boxes(at: Long, end: Long, read: (Long, ByteBuffer) -> Boolean, each: (String, Long, Long) -> Boolean) { var p = at; val h = ByteBuffer.allocate(16)
        while (p + 8 <= end) { h.clear(); if (!read(p, h)) return; h.flip(); if (h.remaining() < 8) return; var n = h.int.toLong() and 0xFFFFFFFFL; val name = ByteArray(4).also { h.get(it) }.toString(Charsets.ISO_8859_1); var inside = 8L
            if (n == 1L && h.remaining() >= 8) { n = h.long; inside = 16 } else if (n == 0L) n = end - p; if (n < inside) return; if (!each(name, p + inside, minOf(end, p + n))) return; p += n } }
    /** When the film says it was made, in its own counting; 0 when it doesn't. */
    private fun born(c: java.nio.channels.FileChannel): Long { var out = 0L; val read = { p: Long, b: ByteBuffer -> c.read(b, p) > 0 }
        boxes(0, c.size(), read) { name, a, z -> if (name != "moov") true else { boxes(a, z, read) { n, q, _ -> if (n != "mvhd") true else { val b = ByteBuffer.allocate(12); c.read(b, q); b.flip(); out = if (b.get(0).toInt() == 1) b.getLong(4) else b.getInt(4).toLong() and 0xFFFFFFFFL; false } }; false } }
        return out }
    /** That day written over the one in every heading of [f] that has one. */
    private fun dated(f: RandomAccessFile, day: Long): Boolean { var done = false; val c = f.channel; val read = { p: Long, b: ByteBuffer -> c.read(b, p) > 0 }
        fun stamp(q: Long) { val v = ByteBuffer.allocate(1); c.read(v, q); val b = if (v.get(0).toInt() == 1) ByteBuffer.allocate(16).putLong(day).putLong(day) else ByteBuffer.allocate(8).putInt(day.toInt()).putInt(day.toInt()); b.flip(); c.write(b, q + 4) }
        fun walk(a: Long, z: Long) { boxes(a, z, read) { n, q, e -> when (n) { "moov", "trak", "mdia" -> walk(q, e); "mvhd" -> { stamp(q); done = true }; "tkhd", "mdhd" -> stamp(q) }; true } }
        walk(0, c.size()); return done }

    // ------------------------------------------------------------------ the phone's own list

    /** Which card it's on and whether it's a favorite, for the copy that takes its place. */
    class Listed(val volume: String?, val favorite: Boolean)
    fun listed(ctx: Context, u: Uri): Listed = runCatching {
        val want = listOfNotNull("volume_name".takeIf { Build.VERSION.SDK_INT >= 29 }, "is_favorite".takeIf { Build.VERSION.SDK_INT >= 30 }); if (want.isEmpty()) return Listed(null, false)
        ctx.contentResolver.query(u, want.toTypedArray(), null, null, null)?.use { c -> if (!c.moveToFirst()) null else Listed(c.getString(0), want.size > 1 && c.getInt(1) == 1) } }.getOrNull() ?: Listed(null, false)
    /** The day an original stands under in the gallery: its own, or the file's when it has none. */
    fun day(ctx: Context, u: Uri, taken: Long): Long = if (taken > 0) taken else runCatching { ctx.contentResolver.query(u, arrayOf(MediaStore.MediaColumns.DATE_MODIFIED), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) * 1000 else 0L } }.getOrNull() ?: 0L
    /** The day in the phone's list, once the file has been looked at; put right when the phone read another. */
    fun dayRight(ctx: Context, u: Uri, taken: Long) { if (taken <= 0) return; runCatching { val now = ctx.contentResolver.query(u, arrayOf("datetaken"), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else 0L } ?: 0L
        if (kotlin.math.abs(now - taken) > 1000) ctx.contentResolver.update(u, ContentValues().apply { put("datetaken", taken) }, null, null) } }
}
