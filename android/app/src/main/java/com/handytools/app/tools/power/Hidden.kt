package com.handytools.app.tools.power

import android.content.Context
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Trimmed clips whose trimmed-away part is still in the file (24 Dec). Many apps cut a clip by writing down which part to show and leaving the rest inside.
 * Copying such a film's pictures without opening them would carry that part along, or show it again. Here it's told, so every job makes such a film afresh from
 * what is shown. Files are only ever read.
 */
object Hidden {
    /** What the film shows: this long, from its first picture shown. */
    class Shown(val us: Long)
    /** Null when everything in the file is shown, give or take the few hundredths every encoder needs at the ends. */
    fun of(ctx: Context, uri: Uri): Shown? = runCatching {
        if (uri.scheme == "file") java.io.FileInputStream(uri.path.orEmpty()).use { read(it.channel) } else ctx.contentResolver.openFileDescriptor(uri, "r")?.use { d -> java.io.FileInputStream(d.fileDescriptor).use { read(it.channel) } }
    }.getOrElse { android.util.Log.w("Hidden", "not looked at: ${it.message}"); null }

    /** A film as an export reads it: only what it shows, up to the last picture before the cut. */
    fun film(ctx: Context, uri: Uri): androidx.media3.common.MediaItem { val h = if (VideoJob.asBefore) null else of(ctx, uri)
        return if (h == null) androidx.media3.common.MediaItem.fromUri(uri) else androidx.media3.common.MediaItem.Builder().setUri(uri).setClippingConfiguration(androidx.media3.common.MediaItem.ClippingConfiguration.Builder().setEndPositionMs((h.us / 1000 - 5).coerceAtLeast(1)).build()).build() }
    /** Where a cut to [to] ms ends: never behind what is shown. */
    fun end(ctx: Context, uri: Uri, to: Long): Long = (if (VideoJob.asBefore) null else of(ctx, uri))?.let { minOf(to, it.us / 1000 - 5) } ?: to

    private const val HEAD = 60_000L; private const val TAIL = 120_000L
    private class Box(val name: String, val from: Long, val to: Long)
    private fun bytes(c: FileChannel, at: Long, n: Int): ByteBuffer { val b = ByteBuffer.allocate(n); var p = at; while (b.hasRemaining()) { val k = c.read(b, p); if (k < 0) break; p += k }; b.flip(); return b }
    private fun boxes(c: FileChannel, from: Long, to: Long): List<Box> { val out = ArrayList<Box>(); var p = from
        while (p + 8 <= to && out.size < 4_000) { val h = bytes(c, p, 16); if (h.remaining() < 8) break; var n = h.int.toLong() and 0xFFFFFFFFL; val name = ByteArray(4).also { h.get(it) }.toString(Charsets.ISO_8859_1); var inside = 8L
            if (n == 1L && h.remaining() >= 8) { n = h.long; inside = 16 } else if (n == 0L) n = to - p
            if (n < inside) break; out += Box(name, p + inside, minOf(to, p + n)); p += n }
        return out }
    private fun List<Box>.one(name: String) = firstOrNull { it.name == name }
    /** Units a second and how many, from a heading of the film or of one track. */
    private fun clock(c: FileChannel, b: Box): Pair<Long, Long> { val v = bytes(c, b.from, 32); return if (v.get(0).toInt() == 1) (v.getInt(20).toLong() and 0xFFFFFFFFL) to v.getLong(24) else (v.getInt(12).toLong() and 0xFFFFFFFFL) to (v.getInt(16).toLong() and 0xFFFFFFFFL) }

    private fun read(c: FileChannel): Shown? {
        val moov = boxes(c, 0, c.size()).one("moov") ?: return null; val top = boxes(c, moov.from, moov.to); val film = clock(c, top.one("mvhd") ?: return null).first.coerceAtLeast(1); var hidden = false; var pictures = 0L; var sounds = 0L
        for (t in top.filter { it.name == "trak" }) { val trak = boxes(c, t.from, t.to); val mdia = trak.one("mdia")?.let { boxes(c, it.from, it.to) } ?: continue
            val kind = mdia.one("hdlr")?.let { h -> bytes(c, h.from + 8, 4).let { b -> ByteArray(4).also { b.get(it) }.toString(Charsets.ISO_8859_1) } }; if (kind != "vide" && kind != "soun") continue
            val (units, whole) = clock(c, mdia.one("mdhd") ?: continue); val list = trak.one("edts")?.let { boxes(c, it.from, it.to).one("elst") }
            if (units <= 0) continue
            if (list == null) { val all = whole * 1_000_000 / units; if (kind == "vide") pictures = maxOf(pictures, all) else sounds = maxOf(sounds, all); continue }
            val b = bytes(c, list.from, minOf(list.to - list.from, 65_536L).toInt()); val long = b.get(0).toInt() == 1; val n = b.getInt(4); val parts = ArrayList<Pair<Long, Long>>(); var p = 8; var late = 0L
            for (i in 0 until n) { if (p + (if (long) 20 else 12) > b.limit()) break; val d = if (long) b.getLong(p) else b.getInt(p).toLong() and 0xFFFFFFFFL; val m = if (long) b.getLong(p + 8) else b.getInt(p + 4).toLong(); if (m >= 0) parts += m to d else if (parts.isEmpty()) late += d; p += if (long) 20 else 12 }
            if (parts.isEmpty()) continue
            // Films with pictures that lean on later ones count from the first one shown, not from zero.
            val lead = mdia.one("minf")?.let { boxes(c, it.from, it.to).one("stbl") }?.let { boxes(c, it.from, it.to).one("ctts") }?.let { x -> bytes(c, x.from, 16).let { v -> if (v.remaining() >= 16 && v.getInt(4) > 0) v.getInt(12).toLong().coerceAtLeast(0) else 0L } } ?: 0L
            fun us(x: Long) = x * 1_000_000 / units
            val all = parts.sumOf { it.second } * 1_000_000 / film
            // A track that starts late: Android writes its part too short by just that much, and nothing is hidden.
            val wait = late * 1_000_000 / film; if (kind == "vide") pictures = maxOf(pictures, wait + all) else sounds = maxOf(sounds, wait + all)
            val from = us(parts[0].first - lead); val end = us(parts.last().first - lead) + parts.last().second * 1_000_000 / film
            if (parts.size > 1 || from > (if (kind == "soun") HEAD * 2 else HEAD) || all > 0 && whole > 0 && us(whole) - end > TAIL + wait) hidden = true
        }
        val shown = if (pictures > 0) pictures else sounds
        return if (hidden && shown > 0) Shown(shown) else null
    }
}
