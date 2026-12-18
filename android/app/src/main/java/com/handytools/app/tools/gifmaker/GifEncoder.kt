package com.handytools.app.tools.gifmaker

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream

/**
 * Minimal, dependency-free animated GIF89a encoder: fixed 216-colour web-safe palette plus standard
 * variable-width LZW. The byte layout and LZW bit-width logic were validated against a reference
 * decoder (exact pixel round-trip) before porting here. Runs entirely on-device.
 */
object GifEncoder {
    private val LEVELS = intArrayOf(0, 51, 102, 153, 204, 255)
    private fun qLevel(v: Int): Int {
        var bi = 0; var bd = 1000
        for (i in 0..5) { val d = kotlin.math.abs(LEVELS[i] - v); if (d < bd) { bd = d; bi = i } }
        return bi
    }
    private fun paletteIndex(r: Int, g: Int, b: Int) = qLevel(r) * 36 + qLevel(g) * 6 + qLevel(b)

    private fun writeShort(o: ByteArrayOutputStream, v: Int) { o.write(v and 0xff); o.write((v ushr 8) and 0xff) }

    /** @param delayCs frame delay in centiseconds (1/100 s). */
    fun encode(frames: List<Bitmap>, delayCs: Int): ByteArray = encode(frames, List(frames.size) { delayCs })

    /** @param delaysCs each frame's own delay in centiseconds (1/100 s), one per frame. */
    /**
     * A one-picture GIF is a still: WhatsApp and some other apps treat it as a photo (or refuse it) instead of a
     * looping animation. So a single frame is written twice — it looks the same but is a real two-frame, looping GIF.
     */
    internal fun playOrder(count: Int): List<Int> = if (count == 1) listOf(0, 0) else List(count) { it }

    fun encode(frames: List<Bitmap>, delaysCs: List<Int>): ByteArray = encode(frames, delaysCs, clear = false)

    /**
     * A looping GIF whose see-through pixels stay see-through (animated stickers): palette entry 255 is the clear one,
     * and each frame is wiped before the next is drawn so nothing smears.
     */
    fun encodeClear(frames: List<Bitmap>, delayCs: Int): ByteArray = encode(frames, List(frames.size) { delayCs }, clear = true)

    /** The palette index for one pixel; [CLEAR] when [clear] and the pixel is mostly see-through. Pure. */
    internal fun indexOf(argb: Int, clear: Boolean): Int =
        if (clear && (argb ushr 24) < 128) CLEAR else paletteIndex((argb ushr 16) and 0xff, (argb ushr 8) and 0xff, argb and 0xff)
    const val CLEAR = 255

    private fun encode(frames: List<Bitmap>, delaysCs: List<Int>, clear: Boolean): ByteArray {
        require(delaysCs.size == frames.size)
        val order = playOrder(frames.size)
        val o = ByteArrayOutputStream()
        val w = frames[0].width; val h = frames[0].height
        o.write("GIF89a".toByteArray(Charsets.US_ASCII))
        writeShort(o, w); writeShort(o, h)
        o.write(0b11110111); o.write(0); o.write(0) // global table, 256 entries
        for (r in LEVELS) for (g in LEVELS) for (b in LEVELS) { o.write(r); o.write(g); o.write(b) }
        repeat(256 - 216) { o.write(0); o.write(0); o.write(0) }
        // Netscape looping extension (loop forever)
        o.write(byteArrayOf(0x21, 0xFF.toByte(), 0x0B))
        o.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        o.write(byteArrayOf(0x03, 0x01, 0x00, 0x00, 0x00))

        for (n in order) {
            val f = frames[n]
            // GCE: with [clear], dispose to background (2) and mark entry 255 see-through.
            o.write(byteArrayOf(0x21, 0xF9.toByte(), 0x04, (if (clear) 0x09 else 0x00).toByte())); writeShort(o, delaysCs[n]); o.write(if (clear) CLEAR else 0x00); o.write(0x00)
            o.write(0x2C); writeShort(o, 0); writeShort(o, 0); writeShort(o, w); writeShort(o, h); o.write(0x00) // image descriptor
            val px = IntArray(w * h)
            f.getPixels(px, 0, w, 0, 0, w, h)
            val indices = ByteArray(w * h)
            for (i in px.indices) {
                val c = px[i]
                indices[i] = indexOf(c, clear).toByte()
            }
            o.write(8) // LZW minimum code size for a 256-colour table
            val data = lzw(indices, 8)
            var i = 0
            while (i < data.size) { val n = minOf(255, data.size - i); o.write(n); o.write(data, i, n); i += n }
            o.write(0x00) // block terminator
        }
        o.write(0x3B) // trailer
        return o.toByteArray()
    }

    private fun lzw(data: ByteArray, minCodeSize: Int): ByteArray {
        val clear = 1 shl minCodeSize
        val end = clear + 1
        val o = ByteArrayOutputStream()
        var buf = 0L; var nbits = 0
        var codeSize = minCodeSize + 1
        val dict = HashMap<String, Int>()
        var next = 0
        fun reset() {
            dict.clear()
            for (i in 0 until clear) dict[i.toChar().toString()] = i
            codeSize = minCodeSize + 1
            next = end + 1
        }
        fun emit(code: Int) {
            buf = buf or (code.toLong() shl nbits); nbits += codeSize
            while (nbits >= 8) { o.write((buf and 0xff).toInt()); buf = buf shr 8; nbits -= 8 }
        }
        reset()
        emit(clear)
        var cur = ""
        for (bb in data) {
            val ch = (bb.toInt() and 0xff).toChar()
            val nk = cur + ch
            if (dict.containsKey(nk)) cur = nk
            else {
                emit(dict[cur]!!)
                dict[nk] = next; next++
                if (next > (1 shl codeSize) && codeSize < 12) codeSize++
                else if (next > 4095) { emit(clear); reset() }
                cur = ch.toString()
            }
        }
        emit(dict[cur]!!); emit(end)
        if (nbits > 0) o.write((buf and 0xff).toInt())
        return o.toByteArray()
    }
}
