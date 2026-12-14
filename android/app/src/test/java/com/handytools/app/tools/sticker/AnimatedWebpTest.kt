package com.handytools.app.tools.sticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Animated WebP put together from still frames: the container WhatsApp's animated stickers need. */
class AnimatedWebpTest {
    private fun le(v: Int) = byteArrayOf((v and 255).toByte(), ((v shr 8) and 255).toByte(), ((v shr 16) and 255).toByte(), ((v ushr 24) and 255).toByte())
    /** A made-up still WebP: RIFF, WEBP, one VP8L chunk of [n] bytes (odd sizes get their padding byte). */
    private fun still(n: Int, fill: Byte): ByteArray {
        val data = ByteArray(n) { fill }
        val chunk = "VP8L".toByteArray() + le(n) + data + (if (n % 2 == 1) byteArrayOf(0) else byteArrayOf())
        return "RIFF".toByteArray() + le(4 + chunk.size) + "WEBP".toByteArray() + chunk
    }

    @Test fun framesGoInAnAnimatedContainerThatLoops() {
        val made = AnimatedWebp.build(listOf(still(11, 1), still(20, 2), still(7, 3)), 512, 512, 60)!!
        assertEquals("RIFF", String(made, 0, 4)); assertEquals("WEBP", String(made, 8, 4))
        // The RIFF size covers everything after the first 8 bytes.
        val riff = (made[4].toInt() and 255) or ((made[5].toInt() and 255) shl 8) or ((made[6].toInt() and 255) shl 16)
        assertEquals(made.size - 8, riff)
        val chunks = AnimatedWebp.chunks(made)
        assertEquals(listOf("VP8X", "ANIM", "ANMF", "ANMF", "ANMF"), chunks.map { it.id })
        assertEquals(0x12, chunks[0].data[0].toInt())                  // animation + alpha
        assertEquals(511, (chunks[0].data[4].toInt() and 255) or ((chunks[0].data[5].toInt() and 255) shl 8))
        assertEquals(listOf(60, 60, 60), AnimatedWebp.frames(made))
        // Each frame carries its own picture chunk, byte for byte.
        val inner = AnimatedWebp.chunks("RIFF".toByteArray() + le(0) + "WEBP".toByteArray() + chunks[3].data.copyOfRange(16, chunks[3].data.size))
        assertEquals("VP8L", inner.single().id); assertEquals(20, inner.single().data.size)
    }

    @Test fun tooShortADelayIsRaisedAndNonWebpIsRefused() {
        assertEquals(listOf(8), AnimatedWebp.frames(AnimatedWebp.build(listOf(still(4, 9)), 512, 512, 1)!!))
        assertNull(AnimatedWebp.build(listOf("not a webp".toByteArray()), 512, 512, 60))
        assertNull(AnimatedWebp.build(emptyList(), 512, 512, 60))
        assertTrue(AnimatedWebp.chunks(byteArrayOf(1, 2, 3)).isEmpty())
    }
}
