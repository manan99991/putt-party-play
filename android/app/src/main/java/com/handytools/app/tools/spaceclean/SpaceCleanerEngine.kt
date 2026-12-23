package com.handytools.app.tools.spaceclean

import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.Executors

data class MediaItem(val uri: Uri, val name: String, val size: Long, val bucket: String)

data class CleanGroup(val label: String, val items: List<MediaItem>, val reclaim: Long)

data class CleanReport(
    val totalBytes: Long,
    val exactDupes: List<CleanGroup>,
    val similar: List<CleanGroup>,
    val screenshots: CleanGroup?,
    val largeFiles: CleanGroup?
) {
    val reclaimable get() =
        exactDupes.sumOf { it.reclaim } + similar.sumOf { it.reclaim } +
        (screenshots?.reclaim ?: 0L) + (largeFiles?.reclaim ?: 0L)
}

/** On-device photo/storage cleanup: exact dupes, look-alikes, the screenshot pile, and large images. */
object SpaceCleanerEngine {
    /** Run [f] over [items] on all cores (the work is I/O + image decode, so this is ~N× faster). */
    private fun <T, R> parallelMap(items: List<T>, f: (T) -> R): List<R> {
        if (items.size < 8) return items.map(f)
        val pool = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors().coerceIn(2, 6))
        return try { pool.invokeAll(items.map { x -> Callable { f(x) } }).map { it.get() } } finally { pool.shutdown() }
    }

    private const val LARGE = 20L * 1024 * 1024 // 20 MB
    private const val SIMILAR_CAP = 1500        // cap perceptual hashing for responsiveness

    fun scan(ctx: Context): CleanReport {
        val cr = ctx.contentResolver
        val images = mutableListOf<MediaItem>()
        val proj = arrayOf(
            MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.SIZE, MediaStore.Images.Media.BUCKET_DISPLAY_NAME
        )
        cr.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, proj, null, null,
            "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val iN = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val iS = c.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            val iB = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                images.add(MediaItem(
                    ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id),
                    c.getString(iN) ?: "image", c.getLong(iS), c.getString(iB) ?: ""))
            }
        }
        val total = images.sumOf { it.size }

        // Exact duplicates: same size, confirmed by a content hash (the first and the last 1 MB).
        val exact = mutableListOf<CleanGroup>()
        val candidates = images.groupBy { it.size }.values.filter { it.size > 1 }
        val hashedBySize = parallelMap(candidates.flatten()) { m -> m to contentHash(ctx, m.uri) }.toMap()
        candidates.forEach { sameSize ->
            val byHash = hashMapOf<String, MutableList<MediaItem>>()
            sameSize.forEach { m -> hashedBySize[m]?.let { h -> byHash.getOrPut(h) { mutableListOf() }.add(m) } }
            byHash.values.filter { it.size > 1 }.forEach { g ->
                exact.add(CleanGroup("${g.size} identical copies", g, g.drop(1).sumOf { it.size }))
            }
        }
        // Copies of the same video, across the whole library (26 Nov, the iPhone's bug report: two 31.1 MB copies of
        // one clip weren't shown). A copy is byte-for-byte the same size, confirmed by the same content hash.
        exact += videoCopies(ctx)
        val exactUris = exact.flatMap { it.items }.map { it.uri }.toHashSet()

        // Look-alikes via difference-hash (dHash), excluding exact dupes already found. Three guards
        // kill the false positives that made unrelated photos cluster together:
        //  • skip the Screenshots bucket — flat UI shots have low-detail hashes that collide, and they
        //    already have their own pile below;
        //  • skip near-uniform hashes (mostly one tone) that would match almost anything;
        //  • require a matching aspect ratio AND a tight hamming distance (≤ 4 of 64 bits).
        val similar = mutableListOf<CleanGroup>()
        val toHash = images.filter { it.uri !in exactUris && !it.bucket.equals("Screenshots", true) }
            .take(SIMILAR_CAP)
        // Require real information content: mostly-dark or mostly-bright shots (an almost all-0 or
        // all-1 dHash) match nearly anything, which grouped unrelated dark photos/UI as "look-alikes".
        val hashed = parallelMap(toHash) { m -> dHash(ctx, m.uri)?.let { fp -> if (fp.detail in 20..44) fp to m else null } }
            .filterNotNull()
        val used = hashSetOf<Uri>()
        for (i in hashed.indices) {
            val (f1, m1) = hashed[i]
            if (m1.uri in used) continue
            val cluster = mutableListOf(m1)
            for (j in i + 1 until hashed.size) {
                val (f2, m2) = hashed[j]
                if (m2.uri in used) continue
                val sameShape = kotlin.math.abs(f1.aspect - f2.aspect) <= 0.08f * maxOf(f1.aspect, f2.aspect)
                // Two genuine look-alikes have comparable complexity AND a very tight hash distance.
                // Tightened from ≤4 to ≤3 and added the complexity guard to stop false matches.
                val sameComplexity = kotlin.math.abs(f1.detail - f2.detail) <= 6
                if (sameShape && sameComplexity && hamming(f1.hash, f2.hash) <= 3) { cluster.add(m2); used.add(m2.uri) }
            }
            if (cluster.size > 1) { used.add(m1.uri); similar.add(CleanGroup("${cluster.size} look-alikes", cluster, cluster.drop(1).sumOf { it.size })) }
        }

        val shots = images.filter { it.bucket.equals("Screenshots", true) }
        val screenshots = if (shots.isNotEmpty()) CleanGroup("${shots.size} screenshots", shots, shots.sumOf { it.size }) else null

        val large = images.filter { it.size >= LARGE }.sortedByDescending { it.size }
        val largeFiles = if (large.isNotEmpty()) CleanGroup("${large.size} large images", large, large.sumOf { it.size }) else null

        return CleanReport(total, exact, similar, screenshots, largeFiles)
    }

    /** Every set of identical videos in the library (any age): same size to the byte, then the same content hash. */
    fun videoCopies(ctx: Context): List<CleanGroup> {
        val videos = mutableListOf<MediaItem>()
        val proj = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.SIZE, MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
        runCatching {
            ctx.contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj, null, null, "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val iN = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val iS = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val iB = c.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                while (c.moveToNext()) {
                    val size = c.getLong(iS); if (size <= 0) continue
                    videos.add(MediaItem(ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, c.getLong(iId)),
                        c.getString(iN) ?: "video", size, c.getString(iB) ?: ""))
                }
            }
        }
        val sameSize = sameSizeSets(videos.map { it.size }).map { set -> set.map { videos[it] } }
        val hashed = parallelMap(sameSize.flatten()) { m -> m to contentHash(ctx, m.uri) }.toMap()
        return sameSize.flatMap { set ->
            set.groupBy { hashed[it] }.filterKeys { it != null }.values.filter { it.size > 1 }
                .map { g -> CleanGroup("${g.size} copies of the same video", g, g.drop(1).sumOf { it.size }) }
        }
    }

    /** The sets of identical copies that would be gone altogether if [uris] went: every copy the phone has is among them. A photo with no copy isn't one. */
    fun wholeSets(ctx: Context, uris: Collection<Uri>): List<List<Uri>> {
        val going = uris.toHashSet()
        fun of(base: Uri): List<Pair<Uri, Long>> {
            val out = ArrayList<Pair<Uri, Long>>()
            runCatching { ctx.contentResolver.query(base, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.SIZE), null, null, null)?.use { c -> while (c.moveToNext()) out += ContentUris.withAppendedId(base, c.getLong(0)) to c.getLong(1) } }
            return out
        }
        return (of(MediaStore.Images.Media.EXTERNAL_CONTENT_URI) + of(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)).filter { it.second > 0 }.groupBy { it.second }.values
            .filter { s -> s.count { it.first in going } > 1 }
            .flatMap { s -> s.map { it.first }.groupBy { contentHash(ctx, it) }.filterKeys { it != null }.values }.filter { s -> s.size > 1 && s.all { it in going } }
    }

    /** Indexes grouped by identical size, only where two or more share it. Pure, unit-tested. */
    fun sameSizeSets(sizes: List<Long>): List<List<Int>> =
        sizes.indices.groupBy { sizes[it] }.values.filter { it.size > 1 }

    private fun contentHash(ctx: Context, uri: Uri): String? = runCatching {
        ctx.contentResolver.openInputStream(uri)?.use { ins ->
            val md = MessageDigest.getInstance("MD5")
            val buf = ByteArray(1 shl 16); var n = 0; var read = 0L
            while (read < (1L shl 20) && ins.read(buf).also { n = it } > 0) { md.update(buf, 0, n); read += n }
            // And its end: two clips can start alike and be the same size without being copies.
            val left = ins.available().toLong() - (1L shl 20)
            if (left > 0) { var gone = 0L; while (gone < left) { val k = ins.skip(left - gone); if (k <= 0) break; gone += k } }
            while (ins.read(buf).also { n = it } > 0) md.update(buf, 0, n)
            md.digest().joinToString("") { "%02x".format(it) }
        }
    }.getOrNull()

    /** A perceptual fingerprint: the dHash bits, the source aspect ratio, and how many bits are set
     *  (its "detail" — a near-uniform image sets very few/many bits and is unreliable to match on). */
    private data class Fingerprint(val hash: Long, val aspect: Float, val detail: Int)

    private fun dHash(ctx: Context, uri: Uri): Fingerprint? = runCatching {
        val bmp = thumb(ctx, uri) ?: return null
        val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(bmp, 9, 8, true)
        var hash = 0L; var bit = 0
        for (y in 0 until 8) for (x in 0 until 8) {
            if (gray(small.getPixel(x, y)) > gray(small.getPixel(x + 1, y))) hash = hash or (1L shl bit)
            bit++
        }
        bmp.recycle(); small.recycle()
        Fingerprint(hash, aspect, java.lang.Long.bitCount(hash))
    }.getOrNull()

    /** A small bitmap for fingerprinting. Uses the system's cached thumbnail where available (fast),
     *  otherwise a bounds-first decode sampled down to ~64 px so we never decode a full 12 MP photo. */
    private fun thumb(ctx: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= 29) {
            runCatching { return ctx.contentResolver.loadThumbnail(uri, Size(96, 96), null) }
        }
        // Fallback (pre-29, or when the system thumbnail fails): robust byte-based decode down to a tiny
        // fingerprinting size. A valid image must never dead-end here — a dropped decode is a missed
        // duplicate. SafeBitmap also orients via EXIF, so two copies that differ only by rotation tag
        // still fingerprint alike.
        return com.handytools.app.SafeBitmap.decode(ctx, uri, 96)
    }

    private fun gray(p: Int): Int {
        val r = (p shr 16) and 0xff; val g = (p shr 8) and 0xff; val b = p and 0xff
        return (r * 299 + g * 587 + b * 114) / 1000
    }

    private fun hamming(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /** Move to the system Trash — RECOVERABLE for ~30 days (not a hard delete). User confirms.
     *  Directly answers the #1 user fear with these tools: accidental/false-positive deletion. */
    fun trashRequest(ctx: Context, uris: List<Uri>): IntentSender? {
        if (uris.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return MediaStore.createTrashRequest(ctx.contentResolver, uris, true).intentSender
    }

    /** Pre-Android-11 best-effort direct delete. */
    fun deleteLegacy(ctx: Context, uris: List<Uri>): Int {
        var n = 0
        uris.forEach { runCatching { if (ctx.contentResolver.delete(it, null, null) > 0) n++ } }
        return n
    }

    fun humanSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0; if (kb < 1024) return "%.0f KB".format(kb)
        val mb = kb / 1024.0; if (mb < 1024) return "%.1f MB".format(mb)
        return "%.2f GB".format(mb / 1024.0)
    }
}
