package com.handytools.app.tools.power

/**
 * TIFF (and the plain DNGs some apps write, which are TIFFs) read by Tenzy itself: Android's own decoders don't read
 * TIFF at all, so a good scan or photo was called "damaged" (bug hunt, 26 Dec). Reads every strip or tile of the
 * biggest picture in the file: no compression, PackBits, LZW and Deflate, with or without the horizontal predictor;
 * 8 or 16 bits; grey, grey + alpha, RGB, RGBA, palette and CMYK. Anything else gives null (then the page says the phone
 * can't show this kind, never "damaged"). Pure Kotlin, so it is tested on the computer.
 */
object TiffLite {
    class Picture(val width: Int, val height: Int, val argb: IntArray)

    fun isTiff(b: ByteArray): Boolean = b.size >= 8 && ((b[0] == 'I'.code.toByte() && b[1] == 'I'.code.toByte() && b[2].toInt() == 42 && b[3].toInt() == 0) ||
        (b[0] == 'M'.code.toByte() && b[1] == 'M'.code.toByte() && b[2].toInt() == 0 && b[3].toInt() == 42))

    /** Width and height of the picture [decode] would read, without reading it. */
    fun size(b: ByteArray): Pair<Int, Int>? = runCatching { best(b)?.let { it.w to it.h } }.getOrNull()

    /** The picture, shrunk by whole steps so its longest edge is at most about [maxEdge]. Null when it can't be read. */
    fun decode(b: ByteArray, maxEdge: Int = 4096): Picture? = try { best(b)?.let { read(b, it, maxEdge) } } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }

    private class Ifd(val tags: Map<Int, LongArray>) {
        fun one(t: Int, d: Long = 0) = tags[t]?.firstOrNull() ?: d
        val w get() = one(256).toInt(); val h get() = one(257).toInt()
    }

    private fun u16(b: ByteArray, i: Int, le: Boolean) = if (le) (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8) else ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
    private fun u32(b: ByteArray, i: Int, le: Boolean): Long = if (le) (u16(b, i, true).toLong() or (u16(b, i + 2, true).toLong() shl 16)) else ((u16(b, i, false).toLong() shl 16) or u16(b, i + 2, false).toLong())

    private fun ifds(b: ByteArray): List<Ifd> {
        val le = b[0] == 'I'.code.toByte()
        val out = ArrayList<Ifd>(); val seen = HashSet<Long>()
        val queue = ArrayDeque<Long>().apply { add(u32(b, 4, le)) }
        while (queue.isNotEmpty() && out.size < 32) {
            val at = queue.removeFirst(); if (at <= 0 || at + 2 > b.size || !seen.add(at)) continue
            val p = at.toInt(); val n = u16(b, p, le); if (p + 2 + n * 12 > b.size) continue
            val tags = HashMap<Int, LongArray>()
            for (k in 0 until n) {
                val e = p + 2 + k * 12; val tag = u16(b, e, le); val type = u16(b, e + 2, le); val count = u32(b, e + 4, le)
                val size = when (type) { 1, 2, 6, 7 -> 1; 3, 8 -> 2; 4, 9, 13 -> 4; 5, 10, 12 -> 8; else -> 0 }
                if (size == 0 || count <= 0 || count > 10_000_000) continue
                val data = if (size * count <= 4) e + 8 else u32(b, e + 8, le).toInt()
                if (data < 0 || data + size * count > b.size) continue
                val c = count.toInt()
                tags[tag] = LongArray(c) { j -> when (size) { 1 -> (b[data + j].toLong() and 0xFF); 2 -> u16(b, data + 2 * j, le).toLong(); 8 -> u32(b, data + 8 * j, le); else -> u32(b, data + 4 * j, le) } }
            }
            out += Ifd(tags)
            tags[330]?.forEach { queue.add(it) }                      // SubIFDs: a DNG's full picture is often there
            queue.add(u32(b, p + 2 + n * 12, le).takeIf { p + 6 + n * 12 <= b.size } ?: 0)
        }
        return out
    }

    private fun supported(d: Ifd): Boolean {
        val comp = d.one(259, 1).toInt(); val photo = d.one(262, 1).toInt(); val bits = d.one(258, 1).toInt(); val spp = d.one(277, 1).toInt()
        return d.w > 0 && d.h > 0 && comp in setOf(1, 5, 8, 32946, 32773) && photo in setOf(0, 1, 2, 3, 5) && bits in setOf(8, 16) && spp in 1..5 &&
            d.one(284, 1).toInt() == 1 && (d.tags[273] != null || d.tags[324] != null)
    }

    private fun best(b: ByteArray): Ifd? = if (!isTiff(b)) null else ifds(b).filter(::supported).maxByOrNull { it.w.toLong() * it.h }

    private fun read(b: ByteArray, d: Ifd, maxEdge: Int): Picture {
        val le = b[0] == 'I'.code.toByte()
        val w = d.w; val h = d.h; val comp = d.one(259, 1).toInt(); val photo = d.one(262, 1).toInt(); val bits = d.one(258, 1).toInt()
        val spp = d.one(277, 1).toInt(); val pred = d.one(317, 1).toInt(); val bpp = spp * bits / 8
        val tiled = d.tags[324] != null
        val tw = if (tiled) d.one(322).toInt() else w; val th = if (tiled) d.one(323).toInt() else d.one(278, h.toLong()).toInt().coerceIn(1, h)
        val offs = d.tags[if (tiled) 324 else 273]!!; val lens = d.tags[if (tiled) 325 else 279] ?: LongArray(offs.size) { (b.size - offs[it]).coerceAtLeast(0) }
        val step = generateSequence(1) { it * 2 }.first { maxOf(w, h) / it <= maxEdge }
        val ow = (w + step - 1) / step; val oh = (h + step - 1) / step
        val px = IntArray(ow * oh)
        val map = d.tags[320]
        val across = if (tiled) (w + tw - 1) / tw else 1
        for (k in offs.indices) {
            val o = offs[k].toInt(); val n = lens.getOrElse(k) { 0 }.toInt().coerceAtMost(b.size - o); if (o < 0 || n <= 0) continue
            val rowBytes = tw * bpp; val want = rowBytes * th
            val raw = when (comp) { 1 -> b.copyOfRange(o, o + minOf(n, want)); 32773 -> packBits(b, o, n, want); 5 -> lzw(b, o, n, want); else -> inflate(b, o, n, want) }
            if (pred == 2) for (r in 0 until th) { val s = r * rowBytes; if (bits == 8) for (i in spp until rowBytes) { if (s + i >= raw.size) break; raw[s + i] = (raw[s + i] + raw[s + i - spp]).toByte() } }
            val x0 = if (tiled) (k % across) * tw else 0; val y0 = if (tiled) (k / across) * th else k * th
            for (r in 0 until th) {
                val y = y0 + r; if (y >= h || y % step != 0) continue
                for (c in 0 until tw) {
                    val x = x0 + c; if (x >= w || x % step != 0) continue
                    val i = r * rowBytes + c * bpp; if (i + bpp > raw.size) continue
                    fun s(j: Int): Int = if (bits == 8) raw[i + j].toInt() and 0xFF else if (le) raw[i + 2 * j + 1].toInt() and 0xFF else raw[i + 2 * j].toInt() and 0xFF
                    val argb = when (photo) {
                        0, 1 -> { var g = s(0); if (photo == 0) g = 255 - g; val a = if (spp >= 2) s(1) else 255; (a shl 24) or (g shl 16) or (g shl 8) or g }
                        3 -> { val v = if (bits == 8) raw[i].toInt() and 0xFF else u16(raw, i, le); val m = map
                            if (m == null) 0xFF000000.toInt() or (v shl 16) or (v shl 8) or v
                            else { val nn = m.size / 3; val r0 = (m.getOrElse(v) { 0 } shr 8).toInt() and 0xFF; val g0 = (m.getOrElse(nn + v) { 0 } shr 8).toInt() and 0xFF; val b0 = (m.getOrElse(2 * nn + v) { 0 } shr 8).toInt() and 0xFF
                                0xFF000000.toInt() or (r0 shl 16) or (g0 shl 8) or b0 } }
                        5 -> { val k4 = if (spp >= 4) s(3) else 0; val r0 = (255 - s(0)) * (255 - k4) / 255; val g0 = (255 - s(1)) * (255 - k4) / 255; val b0 = (255 - s(2)) * (255 - k4) / 255
                            0xFF000000.toInt() or (r0 shl 16) or (g0 shl 8) or b0 }
                        else -> { val a = if (spp >= 4) s(3) else 255; (a shl 24) or (s(0) shl 16) or (s(1) shl 8) or s(2) }
                    }
                    px[(y / step) * ow + x / step] = argb
                }
            }
        }
        return Picture(ow, oh, px)
    }

    private fun packBits(b: ByteArray, o: Int, n: Int, want: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(want); var i = o; val end = o + n
        while (i < end && out.size() < want) {
            val c = b[i++].toInt()
            if (c >= 0) { val k = minOf(c + 1, end - i); out.write(b, i, k); i += k } else if (c != -128) { if (i >= end) break; val v = b[i++].toInt(); repeat(1 - c) { out.write(v) } }
        }
        return out.toByteArray()
    }

    private fun inflate(b: ByteArray, o: Int, n: Int, want: Int): ByteArray {
        val z = java.util.zip.Inflater(); z.setInput(b, o, n); val out = ByteArray(want); var got = 0
        try { while (got < want && !z.finished()) { val k = z.inflate(out, got, want - got); if (k == 0 && (z.needsInput() || z.needsDictionary())) break; got += k } } finally { z.end() }
        return out
    }

    /** TIFF's LZW: codes MSB first, 256 = clear, 257 = end, code width grows one early. */
    internal fun lzw(b: ByteArray, o: Int, n: Int, want: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(want)
        val table = arrayOfNulls<ByteArray>(4096); for (i in 0 until 256) table[i] = byteArrayOf(i.toByte())
        var next = 258; var width = 9; var prev: ByteArray? = null
        var bitPos = o.toLong() * 8; val endBit = (o + n).toLong() * 8
        while (bitPos + width <= endBit && out.size() < want) {
            var code = 0; for (k in 0 until width) { val p = bitPos + k; code = (code shl 1) or ((b[(p / 8).toInt()].toInt() shr (7 - (p % 8).toInt())) and 1) }
            bitPos += width
            if (code == 257) break
            if (code == 256) { next = 258; width = 9; prev = null; continue }
            val entry = when { code < next && table[code] != null -> table[code]!!; prev != null -> prev + prev[0]; else -> break }
            out.write(entry)
            if (prev != null && next < 4096) { table[next++] = prev + entry[0] }
            prev = entry
            if (next + 1 >= (1 shl width) && width < 12) width++
        }
        return out.toByteArray()
    }
}
