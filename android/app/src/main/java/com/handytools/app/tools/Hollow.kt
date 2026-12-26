package com.handytools.app.tools

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.handytools.app.I18n
import com.handytools.app.ui.WorkClock

/**
 * A recording or a clip with a stretch that holds nothing (a card that failed, a download with a hole in it) still plays past it, so what is made
 * from it looks whole. This finds such stretches, so the result can say what is missing. Files are only ever read.
 */
object Hollow {
    /** What was used of a file, in ms. [to] 0: to its end. */
    class Used(val uri: Uri, val from: Long = 0, val to: Long = 0, val name: String? = null)

    /** What to say with a result made from [used]; null when nothing is missing. */
    fun say(ctx: Context, used: List<Used>, sound: Boolean): String? {
        val one = used.map { it.uri }.distinct().size == 1
        val lines = used.groupBy { it.uri }.mapNotNull { (u, parts) ->
            val gaps = few(parts.flatMap { p -> missing(ctx, u, sound, p.from, p.to) })
            if (gaps.isEmpty()) return@mapNotNull null
            val which = gaps.joinToString(", ") { (a, b) -> WorkClock.clock(a / 1000) + "–" + WorkClock.clock((b + 999) / 1000) }
            if (one) I18n.f("Part of this file was damaged. Missing: %@.", which)
            else I18n.f("Part of “%@” was damaged. Missing: %@.", parts[0].name ?: com.handytools.app.tools.power.MediaEngine.displayName(ctx, u), which)
        }
        return lines.joinToString(" ").ifEmpty { null }
    }

    /** At most four stretches: the closest ones are told as one. */
    internal fun few(gaps: List<Pair<Long, Long>>): List<Pair<Long, Long>> {
        val out = ArrayList<Pair<Long, Long>>()
        for (g in gaps.sortedBy { it.first }) if (out.isNotEmpty() && g.first - out.last().second < 1_000) out[out.size - 1] = out.last().first to maxOf(out.last().second, g.second) else out += g
        while (out.size > 4) { val i = (1 until out.size).minBy { out[it].first - out[it - 1].second }; out[i - 1] = out[i - 1].first to out[i].second; out.removeAt(i) }
        return out
    }

    /** The stretches between [from] and [to] (ms) that hold nothing. A file that can't be looked through gives none: its tool says so itself. */
    fun missing(ctx: Context, uri: Uri, sound: Boolean, from: Long = 0, to: Long = 0): List<Pair<Long, Long>> = try { look(ctx, uri, if (sound) "audio/" else "video/", from, if (to > 0) to else Long.MAX_VALUE) }
        catch (e: Exception) { android.util.Log.w("Hollow", "not looked through: ${e.message}"); emptyList() }

    private fun look(ctx: Context, uri: Uri, kind: String, from: Long, to: Long): List<Pair<Long, Long>> {
        val x = MediaExtractor()
        try {
            if (uri.scheme == "file") x.setDataSource(uri.path.orEmpty()) else x.setDataSource(ctx, uri, null)
            val t = (0 until x.trackCount).firstOrNull { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith(kind) } ?: return emptyList()
            val f = x.getTrackFormat(t); val long = if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) / 1000 else 0L
            val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime == "audio/raw" || "g711" in mime) return emptyList()       // silence is written as nothing there: it can't be told from a hole
            if (kind == "audio/" && !boxed(ctx, uri)) return streamed(ctx, uri, long).mapNotNull { (a, b) -> within(a, b, from, to) }
            x.selectTrack(t); if (from > 0) x.seekTo(from * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val room = java.nio.ByteBuffer.allocate(8_000_000); val out = ArrayList<Pair<Long, Long>>(); var since = -1L; var last = -1L; var ended = false
            // The length a trimmed clip gives counts the part the trim hid, which lies before zero.
            val hid = if (from > 0) 0L else (x.sampleTime / 1000).coerceAtMost(0)
            while (true) {
                if (x.sampleTrackIndex < 0) { ended = true; break }; val ms = maxOf(0L, x.sampleTime / 1000)      // the first pieces of a recording may stand just before its start
                 if (ms > to) break
                // Bigger than any piece should be: there's something in it.
                val n = try { x.readSampleData(room, 0) } catch (_: IllegalArgumentException) { 64 }
                val hole = n <= 0 || n >= 4 && nothing(room, n, kind == "video/")      // a film's empty piece comes as one of no length
                if (hole) { if (since < 0) since = ms }
                // After a hole a film's pictures lean on ones that never came, up to the next whole one.
                else if (since >= 0 && (kind == "audio/" || x.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0)) { out += since to ms; since = -1 }
                last = maxOf(last, ms); if (n < 0 || !x.advance()) { ended = true; break }
            }
            if (since >= 0) out += since to maxOf(last, if (ended) minOf(long, to) else minOf(last, to))
            else if (ended && last >= 0 && long > 1_000 && last < (long + hid) * 9 / 10 && to > last + 1_000) out += last to long        // the list of pieces stops too soon
            return out.mapNotNull { (a, b) -> within(a, b, from, to) }
        } finally { x.release() }
    }

    private fun within(a: Long, b: Long, from: Long, to: Long): Pair<Long, Long>? { val s = maxOf(a, from); val e = minOf(b, to); return if (e - s >= 40) s to e else null }

    /** Nothing but zeros. A film's piece may still carry the length written in front of it. */
    private fun nothing(b: java.nio.ByteBuffer, n: Int, film: Boolean): Boolean = (if (film && n > 8) 5 else 0).let { s -> (s until minOf(n, 4_096)).none { b.get(it) != 0.toByte() } }

    /** MP4 and its kin, and WebM, list their pieces with their times. The rest are one long run of bytes. */
    private fun boxed(ctx: Context, uri: Uri): Boolean = open(ctx, uri).use { s -> val h = ByteArray(12); var n = 0; while (n < 12) { val k = s.read(h, n, 12 - n); if (k < 0) break; n += k }
        String(h, 4, 4, Charsets.ISO_8859_1) == "ftyp" || h[0] == 0x1A.toByte() && h[1] == 0x45.toByte() }
    private fun open(ctx: Context, uri: Uri): java.io.InputStream = if (uri.scheme == "file") java.io.File(uri.path.orEmpty()).inputStream() else (ctx.contentResolver.openInputStream(uri) ?: throw java.io.FileNotFoundException("this file can\'t be opened"))

    /** MP3, AAC, OGG, FLAC: a long run of zeros, told as a time by where it is in the file. */
    private fun streamed(ctx: Context, uri: Uri, long: Long): List<Pair<Long, Long>> {
        if (long <= 0) return emptyList()
        val runs = ArrayList<Pair<Long, Long>>(); var at = 0L; var since = -1L; var start = 0L; val b = ByteArray(65_536)
        open(ctx, uri).use { s -> while (true) { val n = s.read(b); if (n < 0) break
            // The name and cover in front of an MP3 have empty room of their own.
            if (at == 0L && n > 10 && b[0] == 'I'.code.toByte() && b[1] == 'D'.code.toByte() && b[2] == '3'.code.toByte()) start = 10L + (6..9).fold(0L) { a, i -> (a shl 7) or (b[i].toLong() and 0x7f) }
            for (i in 0 until n) { if (b[i] == 0.toByte()) { if (since < 0) since = at + i } else if (since >= 0) { if (at + i - since >= 4_096) runs += since to at + i; since = -1 } }
            at += n } }
        if (since >= 0 && at - since >= 4_096) runs += since to at
        val body = at - start; if (body <= 0) return emptyList()
        return runs.filter { it.second > start }.map { (a, z) -> (maxOf(a, start) - start) * long / body to (z - start) * long / body }
    }
}
