package com.handytools.app.tools.audio

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * A song's title, artist, album and cover written into the file itself, the same as the iPhone's AudioTags — so every
 * music app, car and computer shows them. Pure byte work (unit-tested on the JVM):
 * - MP3: a fresh ID3v2.3 tag at the front; the audio bytes are copied untouched.
 * - M4A / MP4 audio: iTunes-style tags (©nam, ©ART, ©alb, covr) in moov › udta › meta › ilst, with every chunk offset
 *   moved along when the header grows (no re-encode, no quality lost).
 * Anything else is converted to M4A first by the screen.
 */
object AudioTagWriter {
    data class Tags(val title: String = "", val artist: String = "", val album: String = "", val cover: ByteArray? = null)

    // ---------------------------------------------------------------- MP3 (ID3v2.3)

    /** Bytes of an ID3v2 tag at the front of [d] (0 if none). */
    fun id3Length(d: ByteArray): Int {
        if (d.size < 10 || d[0] != 'I'.code.toByte() || d[1] != 'D'.code.toByte() || d[2] != '3'.code.toByte()) return 0
        val size = ((d[6].toInt() and 0x7F) shl 21) or ((d[7].toInt() and 0x7F) shl 14) or ((d[8].toInt() and 0x7F) shl 7) or (d[9].toInt() and 0x7F)
        val footer = if (d[5].toInt() and 0x10 != 0) 10 else 0
        return minOf(d.size, 10 + size + footer)
    }

    private fun be32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    private fun syncsafe(v: Int) = byteArrayOf(((v shr 21) and 0x7F).toByte(), ((v shr 14) and 0x7F).toByte(), ((v shr 7) and 0x7F).toByte(), (v and 0x7F).toByte())

    private fun frame(id: String, body: ByteArray): ByteArray = id.toByteArray(Charsets.ISO_8859_1) + be32(body.size) + byteArrayOf(0, 0) + body

    /** Text in UTF-16 with a byte-order mark (encoding 1), so any language shows right. */
    private fun textFrame(id: String, s: String): ByteArray = frame(id, byteArrayOf(1) + s.toByteArray(Charsets.UTF_16) + byteArrayOf(0, 0))

    /** A new tag for [tags] followed by [d]'s audio, with any old ID3v2 tag removed. */
    fun retagMp3(d: ByteArray, tags: Tags): ByteArray {
        val frames = ByteArrayOutputStream()
        if (tags.title.isNotBlank()) frames.write(textFrame("TIT2", tags.title))
        if (tags.artist.isNotBlank()) frames.write(textFrame("TPE1", tags.artist))
        if (tags.album.isNotBlank()) frames.write(textFrame("TALB", tags.album))
        tags.cover?.let { c ->
            val mime = if (isPng(c)) "image/png" else "image/jpeg"
            frames.write(frame("APIC", byteArrayOf(0) + mime.toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0, 3, 0) + c))
        }
        val body = frames.toByteArray()
        val out = ByteArrayOutputStream(d.size + body.size + 10)
        out.write("ID3".toByteArray()); out.write(byteArrayOf(3, 0, 0)); out.write(syncsafe(body.size)); out.write(body)
        val skip = id3Length(d)
        out.write(d, skip, d.size - skip)
        return out.toByteArray()
    }

    /** Title / artist / album / cover back out of an ID3v2.3 or v2.4 tag. */
    fun parseId3(d: ByteArray): Tags? {
        val len = id3Length(d); if (len == 0) return null
        val v = d[3].toInt()
        var i = 10; var t = Tags()
        while (i + 10 <= len) {
            val id = String(d, i, 4, Charsets.ISO_8859_1)
            if (id[0] == '\u0000') break
            val size = if (v >= 4) ((d[i + 4].toInt() and 0x7F) shl 21) or ((d[i + 5].toInt() and 0x7F) shl 14) or ((d[i + 6].toInt() and 0x7F) shl 7) or (d[i + 7].toInt() and 0x7F)
                       else ByteBuffer.wrap(d, i + 4, 4).int
            if (size <= 0 || i + 10 + size > len) break
            val body = d.copyOfRange(i + 10, i + 10 + size)
            when (id) {
                "TIT2" -> t = t.copy(title = text(body)); "TPE1" -> t = t.copy(artist = text(body)); "TALB" -> t = t.copy(album = text(body))
                "APIC" -> t = t.copy(cover = picture(body))
            }
            i += 10 + size
        }
        return t
    }

    private fun text(b: ByteArray): String {
        if (b.isEmpty()) return ""
        val cs = when (b[0].toInt()) { 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> Charsets.ISO_8859_1 }
        return String(b, 1, b.size - 1, cs).trimEnd('\u0000')
    }

    private fun picture(b: ByteArray): ByteArray? {
        var i = 1
        while (i < b.size && b[i] != 0.toByte()) i++     // mime
        i += 2                                              // its end, then the picture type
        val wide = b[0].toInt() == 1 || b[0].toInt() == 2
        if (wide) { while (i + 1 < b.size && !(b[i] == 0.toByte() && b[i + 1] == 0.toByte())) i += 2; i += 2 }
        else { while (i < b.size && b[i] != 0.toByte()) i++; i += 1 }
        return if (i < b.size) b.copyOfRange(i, b.size) else null
    }

    fun isPng(c: ByteArray) = c.size > 4 && c[0] == 0x89.toByte() && c[1] == 'P'.code.toByte()

    // ---------------------------------------------------------------- M4A (iTunes atoms)

    private class Box(val type: String, val start: Int, val header: Int, val size: Int) { val end get() = start + size }

    private fun boxes(d: ByteArray, from: Int, to: Int): List<Box> {
        val out = ArrayList<Box>()
        var i = from
        while (i + 8 <= to) {
            var size = ByteBuffer.wrap(d, i, 4).int.toLong()
            val type = String(d, i + 4, 4, Charsets.ISO_8859_1)
            var header = 8
            if (size == 1L) { if (i + 16 > to) break; size = ByteBuffer.wrap(d, i + 8, 8).long; header = 16 }
            else if (size == 0L) size = (to - i).toLong()
            if (size < header || i + size > to) break
            out += Box(type, i, header, size.toInt())
            i += size.toInt()
        }
        return out
    }

    private fun box(type: String, body: ByteArray): ByteArray = be32(body.size + 8) + type.toByteArray(Charsets.ISO_8859_1) + body

    private fun item(type: String, kind: Int, value: ByteArray): ByteArray =
        box(type, box("data", be32(kind) + be32(0) + value))

    /** moov › udta › meta › ilst holding the tags. */
    fun ilstUdta(tags: Tags): ByteArray {
        val ilst = ByteArrayOutputStream()
        val c = 0xA9.toChar()
        if (tags.title.isNotBlank()) ilst.write(item("${c}nam", 1, tags.title.toByteArray()))
        if (tags.artist.isNotBlank()) ilst.write(item("${c}ART", 1, tags.artist.toByteArray()))
        if (tags.album.isNotBlank()) ilst.write(item("${c}alb", 1, tags.album.toByteArray()))
        tags.cover?.let { ilst.write(item("covr", if (isPng(it)) 14 else 13, it)) }
        val hdlr = box("hdlr", ByteArray(8) + "mdir".toByteArray() + "appl".toByteArray() + ByteArray(9))
        val meta = box("meta", ByteArray(4) + hdlr + box("ilst", ilst.toByteArray()))
        return box("udta", meta)
    }

    /** Chunk offsets in every stco / co64 under [b] moved by [delta]. */
    private fun shiftOffsets(d: ByteArray, b: Box, delta: Long) {
        val kids = setOf("moov", "trak", "mdia", "minf", "stbl", "edts")
        for (k in boxes(d, b.start + b.header, b.end)) {
            when (k.type) {
                in kids -> shiftOffsets(d, k, delta)
                "stco" -> {
                    val bb = ByteBuffer.wrap(d)
                    val n = bb.getInt(k.start + k.header + 4)
                    for (j in 0 until n) { val at = k.start + k.header + 8 + j * 4; bb.putInt(at, (bb.getInt(at).toLong() + delta).toInt()) }
                }
                "co64" -> {
                    val bb = ByteBuffer.wrap(d)
                    val n = bb.getInt(k.start + k.header + 4)
                    for (j in 0 until n) { val at = k.start + k.header + 8 + j * 8; bb.putLong(at, bb.getLong(at) + delta) }
                }
            }
        }
    }

    /** [d] (an MP4 / M4A) with its tags replaced by [tags]. Null when it isn't a file this can safely change (fragmented, broken). */
    fun retagMp4(d: ByteArray, tags: Tags): ByteArray? {
        val top = boxes(d, 0, d.size)
        val moov = top.firstOrNull { it.type == "moov" } ?: return null
        if (top.any { it.type == "moof" } || moov.header != 8) return null
        if (top.sumOf { it.size.toLong() } != d.size.toLong()) return null
        // The new moov: everything it had except the old udta, then the new one.
        val parts = ByteArrayOutputStream()
        for (k in boxes(d, moov.start + 8, moov.end)) if (k.type != "udta") parts.write(d, k.start, k.size)
        parts.write(ilstUdta(tags))
        val newMoov = box("moov", parts.toByteArray())
        val delta = (newMoov.size - moov.size).toLong()
        // When the header comes before the sound, the sound moves along by delta: every chunk offset follows it.
        val mdatAfter = top.any { it.type == "mdat" && it.start > moov.start }
        if (mdatAfter && delta != 0L) shiftOffsets(newMoov, Box("moov", 0, 8, newMoov.size), delta)
        val out = ByteArrayOutputStream(d.size + newMoov.size)
        for (b in top) if (b === moov) out.write(newMoov) else out.write(d, b.start, b.size)
        return out.toByteArray()
    }

    /** Title / artist / album / cover back out of an MP4's ilst (for tests and to show what a file already says). */
    fun parseMp4(d: ByteArray): Tags? {
        val moov = boxes(d, 0, d.size).firstOrNull { it.type == "moov" } ?: return null
        val udta = boxes(d, moov.start + 8, moov.end).firstOrNull { it.type == "udta" } ?: return Tags()
        val meta = boxes(d, udta.start + 8, udta.end).firstOrNull { it.type == "meta" } ?: return Tags()
        val ilst = boxes(d, meta.start + 12, meta.end).firstOrNull { it.type == "ilst" } ?: return Tags()
        var t = Tags()
        val c = 0xA9.toChar()
        for (it in boxes(d, ilst.start + 8, ilst.end)) {
            val data = boxes(d, it.start + 8, it.end).firstOrNull { b -> b.type == "data" } ?: continue
            val v = d.copyOfRange(data.start + 16, data.end)
            when (it.type) {
                "${c}nam" -> t = t.copy(title = String(v)); "${c}ART" -> t = t.copy(artist = String(v)); "${c}alb" -> t = t.copy(album = String(v))
                "covr" -> t = t.copy(cover = v)
            }
        }
        return t
    }

    /** Chunk offsets as stored (for tests: proof the sound is still found after the header grows). */
    fun chunkOffsets(d: ByteArray): List<Long> {
        val out = ArrayList<Long>()
        fun walk(b: Box) {
            for (k in boxes(d, b.start + b.header, b.end)) when (k.type) {
                "moov", "trak", "mdia", "minf", "stbl" -> walk(k)
                "stco" -> { val bb = ByteBuffer.wrap(d); val n = bb.getInt(k.start + k.header + 4); for (j in 0 until n) out += bb.getInt(k.start + k.header + 8 + j * 4).toLong() }
                "co64" -> { val bb = ByteBuffer.wrap(d); val n = bb.getInt(k.start + k.header + 4); for (j in 0 until n) out += bb.getLong(k.start + k.header + 8 + j * 8) }
            }
        }
        boxes(d, 0, d.size).firstOrNull { it.type == "moov" }?.let { walk(it) }
        return out
    }
}
