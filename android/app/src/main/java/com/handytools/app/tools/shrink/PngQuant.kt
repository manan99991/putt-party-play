package com.handytools.app.tools.shrink

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * PNG made smaller while staying PNG (26 Dec, Manan: no file type silently left out). Pure Kotlin, so it is unit-tested
 * on the JVM and gives the same result as the iPhone's PngQuant.swift:
 *  - colours brought down to a palette of at most 256 (median cut over red, green, blue and transparency) with
 *    Floyd–Steinberg dithering, so gradients don't band;
 *  - written as an indexed PNG (PLTE + tRNS) at the strongest deflate, trying each row filter and keeping the smallest.
 * The caller checks the result looks the same as the original (the same-picture bar) before offering it.
 */
object PngQuant {
    /** [argb] pixels, row by row. Returns an indexed PNG's bytes, or null when the picture can't be put in 256 colours sensibly. */
    fun encode(argb: IntArray, w: Int, h: Int, colours: Int = 256, dither: Boolean = true): ByteArray? {
        if (w <= 0 || h <= 0 || argb.size < w * h) return null
        val palette = medianCut(argb, colours.coerceIn(2, 256))
        val idx = map(argb, w, h, palette, dither)
        return write(idx, w, h, palette)
    }

    /** The pixels the palette PNG shows, for the same-picture check. */
    fun decodeIndices(idx: ByteArray, palette: IntArray): IntArray = IntArray(idx.size) { palette[idx[it].toInt() and 0xFF] }

    // MARK: median cut

    fun medianCut(argb: IntArray, colours: Int): IntArray {
        // Count distinct colours (5 bits a channel + 3 bits of alpha keeps the histogram small and fast).
        val hist = HashMap<Int, IntArray>()   // key -> [count, a, r, g, b sums]
        val step = maxOf(1, argb.size / 400_000)
        var i = 0
        while (i < argb.size) {
            val c = argb[i]; val a = c ushr 24; val r = c shr 16 and 0xFF; val g = c shr 8 and 0xFF; val b = c and 0xFF
            val k = ((a shr 5) shl 15) or ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
            val e = hist.getOrPut(k) { IntArray(5) }
            e[0]++; e[1] += a; e[2] += r; e[3] += g; e[4] += b
            i += step
        }
        val all = hist.values.map { e -> intArrayOf(e[1] / e[0], e[2] / e[0], e[3] / e[0], e[4] / e[0], e[0]) }
        if (all.size <= colours) return all.map { pack(it) }.toIntArray()
        val boxes = mutableListOf(all)
        while (boxes.size < colours) {
            // Split the box with the widest spread (weighted by how many pixels it holds).
            var best = -1; var bestScore = -1L; var bestCh = 0
            for ((n, box) in boxes.withIndex()) {
                if (box.size < 2) continue
                for (ch in 0..3) {
                    var lo = 255; var hi = 0; var cnt = 0L
                    for (p in box) { lo = minOf(lo, p[ch]); hi = maxOf(hi, p[ch]); cnt += p[4] }
                    val score = (hi - lo).toLong() * (if (ch == 0) 2 else 1) * cnt
                    if (score > bestScore) { bestScore = score; best = n; bestCh = ch }
                }
            }
            if (best < 0 || bestScore <= 0) break
            val box = boxes.removeAt(best).sortedBy { it[bestCh] }
            val total = box.sumOf { it[4].toLong() }
            var acc = 0L; var cut = 1
            for ((n, p) in box.withIndex()) { acc += p[4]; if (acc * 2 >= total) { cut = (n + 1).coerceIn(1, box.size - 1); break } }
            boxes += box.subList(0, cut); boxes += box.subList(cut, box.size)
        }
        return boxes.map { box ->
            var n = 0L; var a = 0L; var r = 0L; var g = 0L; var b = 0L
            for (p in box) { val c = p[4].toLong(); n += c; a += p[0] * c; r += p[1] * c; g += p[2] * c; b += p[3] * c }
            pack(intArrayOf((a / n).toInt(), (r / n).toInt(), (g / n).toInt(), (b / n).toInt()))
        }.toIntArray()
    }

    private fun pack(p: IntArray) = (p[0].coerceIn(0, 255) shl 24) or (p[1].coerceIn(0, 255) shl 16) or (p[2].coerceIn(0, 255) shl 8) or p[3].coerceIn(0, 255)

    // MARK: mapping with dithering

    fun map(argb: IntArray, w: Int, h: Int, pal: IntArray, dither: Boolean): ByteArray {
        val out = ByteArray(w * h)
        val cache = HashMap<Int, Int>()
        fun nearest(a: Int, r: Int, g: Int, b: Int): Int {
            val key = (a shl 24) or (r shl 16) or (g shl 8) or b
            cache[key]?.let { return it }
            var best = 0; var bd = Int.MAX_VALUE
            for (n in pal.indices) {
                val c = pal[n]
                val da = (c ushr 24) - a; val dr = (c shr 16 and 0xFF) - r; val dg = (c shr 8 and 0xFF) - g; val db = (c and 0xFF) - b
                val d = 2 * da * da + dr * dr + dg * dg + db * db
                if (d < bd) { bd = d; best = n; if (d == 0) break }
            }
            if (cache.size < 200_000) cache[key] = best
            return best
        }
        // Error rows for Floyd–Steinberg, per channel (a, r, g, b).
        var cur = Array(4) { FloatArray(w + 2) }; var next = Array(4) { FloatArray(w + 2) }
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = argb[y * w + x]
                val ch = intArrayOf(c ushr 24, c shr 16 and 0xFF, c shr 8 and 0xFF, c and 0xFF)
                val v = IntArray(4) { k -> (ch[k] + if (dither) cur[k][x + 1] else 0f).toInt().coerceIn(0, 255) }
                val n = nearest(v[0], v[1], v[2], v[3])
                out[y * w + x] = n.toByte()
                if (dither) {
                    val p = pal[n]; val pv = intArrayOf(p ushr 24, p shr 16 and 0xFF, p shr 8 and 0xFF, p and 0xFF)
                    for (k in 0..3) {
                        val e = (v[k] - pv[k]).toFloat()
                        cur[k][x + 2] += e * 7 / 16; next[k][x] += e * 3 / 16; next[k][x + 1] += e * 5 / 16; next[k][x + 2] += e / 16
                    }
                }
            }
            val t = cur; cur = next; next = t; for (k in 0..3) next[k].fill(0f)
        }
        return out
    }

    // MARK: indexed PNG writer

    fun write(idx: ByteArray, w: Int, h: Int, pal: IntArray): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        val depth = when { pal.size <= 2 -> 1; pal.size <= 4 -> 2; pal.size <= 16 -> 4; else -> 8 }
        chunk(o, "IHDR", be(w) + be(h) + byteArrayOf(depth.toByte(), 3, 0, 0, 0))
        chunk(o, "PLTE", ByteArray(pal.size * 3) { i -> val c = pal[i / 3]; ((c shr (16 - 8 * (i % 3))) and 0xFF).toByte() })
        val lastOpaque = pal.indexOfLast { (it ushr 24) != 255 }
        if (lastOpaque >= 0) chunk(o, "tRNS", ByteArray(lastOpaque + 1) { (pal[it] ushr 24).toByte() })
        // Pack rows at the bit depth; palette rows compress best with filter 0 (none) or 1 (sub): try both, keep the smaller.
        val rowBytes = (w * depth + 7) / 8
        fun rows(filter: Int): ByteArray {
            val raw = ByteArray((rowBytes + 1) * h)
            for (y in 0 until h) {
                val base = y * (rowBytes + 1); raw[base] = filter.toByte()
                val line = ByteArray(rowBytes)
                for (x in 0 until w) {
                    val v = idx[y * w + x].toInt() and 0xFF
                    val bit = x * depth; val shift = 8 - depth - (bit % 8)
                    line[bit / 8] = (line[bit / 8].toInt() or (v shl shift)).toByte()
                }
                for (i in 0 until rowBytes) {
                    val left = if (filter == 1 && i > 0) line[i - 1].toInt() else 0
                    raw[base + 1 + i] = (line[i].toInt() - left).toByte()
                }
            }
            return raw
        }
        fun deflate(b: ByteArray): ByteArray {
            val d = Deflater(Deflater.BEST_COMPRESSION); d.setInput(b); d.finish()
            val out = ByteArrayOutputStream(); val buf = ByteArray(64 * 1024)
            while (!d.finished()) { val n = d.deflate(buf); out.write(buf, 0, n) }
            d.end(); return out.toByteArray()
        }
        val best = listOf(rows(0), rows(1)).map { deflate(it) }.minByOrNull { it.size }!!
        chunk(o, "IDAT", best)
        chunk(o, "IEND", ByteArray(0))
        return o.toByteArray()
    }

    private fun be(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    private fun chunk(o: ByteArrayOutputStream, type: String, data: ByteArray) {
        o.write(be(data.size)); val t = type.toByteArray(Charsets.US_ASCII); o.write(t); o.write(data)
        val crc = CRC32(); crc.update(t); crc.update(data); o.write(be(crc.value.toInt()))
    }

    /** Same-picture check in colour (all four channels), in dB. */
    fun psnrArgb(a: IntArray, b: IntArray): Double {
        val n = minOf(a.size, b.size); if (n == 0) return 0.0
        var sum = 0.0
        for (i in 0 until n) {
            val x = a[i]; val y = b[i]
            for (s in intArrayOf(24, 16, 8, 0)) { val d = ((x ushr s) and 0xFF) - ((y ushr s) and 0xFF); sum += d * d }
        }
        val mse = sum / (n * 4.0)
        return if (mse == 0.0) 99.0 else 10 * kotlin.math.log10(255.0 * 255.0 / mse)
    }
}
