package com.handytools.app.tools.sticker

import java.io.ByteArrayOutputStream

/**
 * An animated WebP put together from still WebP frames (Android can write still WebP but not animated): each frame's
 * own picture chunks (ALPH + VP8, or VP8L) go into an ANMF frame, after a VP8X header with the animation and alpha
 * flags and an ANIM chunk that loops for ever. This is the format WhatsApp's animated stickers must be in. Pure byte
 * work, unit-tested on the JVM.
 */
object AnimatedWebp {
    data class Chunk(val id: String, val data: ByteArray)

    private fun u24(out: ByteArrayOutputStream, v: Int) { out.write(v and 255); out.write((v shr 8) and 255); out.write((v shr 16) and 255) }
    private fun u32(out: ByteArrayOutputStream, v: Int) { u24(out, v); out.write((v ushr 24) and 255) }
    private fun le32(b: ByteArray, at: Int) = (b[at].toInt() and 255) or ((b[at + 1].toInt() and 255) shl 8) or ((b[at + 2].toInt() and 255) shl 16) or ((b[at + 3].toInt() and 255) shl 24)

    private fun chunk(out: ByteArrayOutputStream, id: String, data: ByteArray) {
        out.write(id.toByteArray(Charsets.US_ASCII)); u32(out, data.size); out.write(data)
        if (data.size % 2 == 1) out.write(0)
    }

    /** The chunks of a still WebP file (after "RIFF size WEBP"); empty if it isn't one. */
    fun chunks(webp: ByteArray): List<Chunk> {
        if (webp.size < 20 || String(webp, 0, 4, Charsets.US_ASCII) != "RIFF" || String(webp, 8, 4, Charsets.US_ASCII) != "WEBP") return emptyList()
        val out = ArrayList<Chunk>()
        var i = 12
        while (i + 8 <= webp.size) {
            val id = String(webp, i, 4, Charsets.US_ASCII)
            val size = le32(webp, i + 4)
            if (size < 0 || i + 8 + size > webp.size) break
            out += Chunk(id, webp.copyOfRange(i + 8, i + 8 + size))
            i += 8 + size + (size and 1)
        }
        return out
    }

    /** The frame's picture: its alpha and lossy image, or its lossless image. */
    fun frameData(still: ByteArray): ByteArray? {
        val parts = chunks(still).filter { it.id == "ALPH" || it.id == "VP8 " || it.id == "VP8L" }
        if (parts.none { it.id == "VP8 " || it.id == "VP8L" }) return null
        val out = ByteArrayOutputStream()
        for (c in parts) chunk(out, c.id, c.data)
        return out.toByteArray()
    }

    /**
     * An animated WebP of [frames] (still WebP files, all [width] × [height]), each shown [delayMs], looping for ever.
     * Null when a frame isn't a WebP.
     */
    fun build(frames: List<ByteArray>, width: Int, height: Int, delayMs: Int): ByteArray? {
        if (frames.isEmpty()) return null
        val body = ByteArrayOutputStream()
        body.write("WEBP".toByteArray(Charsets.US_ASCII))
        // VP8X: animation (0x02) and alpha (0x10), then the canvas size less one.
        val vp8x = ByteArrayOutputStream().apply { write(0x12); write(0); write(0); write(0); u24(this, width - 1); u24(this, height - 1) }
        chunk(body, "VP8X", vp8x.toByteArray())
        // ANIM: a see-through background, loop for ever.
        val anim = ByteArrayOutputStream().apply { u32(this, 0); write(0); write(0) }
        chunk(body, "ANIM", anim.toByteArray())
        for (f in frames) {
            val data = frameData(f) ?: return null
            val anmf = ByteArrayOutputStream()
            u24(anmf, 0); u24(anmf, 0)                      // offset (in pairs of pixels)
            u24(anmf, width - 1); u24(anmf, height - 1)
            u24(anmf, delayMs.coerceAtLeast(8))
            anmf.write(0x02)                                 // don't blend: each frame replaces the last
            anmf.write(data)
            chunk(body, "ANMF", anmf.toByteArray())
        }
        val b = body.toByteArray()
        val out = ByteArrayOutputStream()
        out.write("RIFF".toByteArray(Charsets.US_ASCII)); u32(out, b.size); out.write(b)
        return out.toByteArray()
    }

    /** How many frames and how long each one is in an animated WebP (for checks). */
    fun frames(webp: ByteArray): List<Int> = chunks(webp).filter { it.id == "ANMF" }.map { c ->
        (c.data[12].toInt() and 255) or ((c.data[13].toInt() and 255) shl 8) or ((c.data[14].toInt() and 255) shl 16)
    }
}
