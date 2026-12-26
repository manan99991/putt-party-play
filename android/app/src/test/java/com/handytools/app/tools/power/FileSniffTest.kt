package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Test

/** A file is what its first bytes say: the name and the sender's type are put right by them. */
class FileSniffTest {
    private fun b(vararg x: Int) = ByteArray(x.size) { x[it].toByte() } + ByteArray(40)
    private val mp4 = byteArrayOf(0, 0, 0, 0x20) + "ftypisom".toByteArray() + ByteArray(40)
    @Test fun anMp4CalledWebmIsAnMp4() = assertEquals("video/mp4", FileSniff.corrected("video/webm", mp4))
    @Test fun anMp4WithNoWordIsAVideo() = assertEquals("video/mp4", FileSniff.corrected("application/octet-stream", mp4))
    @Test fun anMp4SaidToBeSoundStaysSound() = assertEquals("audio/mp4", FileSniff.corrected("audio/mpeg", mp4))
    @Test fun aJpegCalledPdfIsAPhoto() = assertEquals("image/jpeg", FileSniff.corrected("application/pdf", b(0xFF, 0xD8, 0xFF, 0xE0)))
    @Test fun webmAndMkvAndOgg() {
        assertEquals("video/webm", FileSniff.mime(b(0x1A, 0x45, 0xDF, 0xA3) + "....webm".toByteArray()))
        assertEquals("video/x-matroska", FileSniff.mime(b(0x1A, 0x45, 0xDF, 0xA3) + "matroska".toByteArray()))
        assertEquals("audio/ogg", FileSniff.mime("OggS".toByteArray() + ByteArray(40)))
    }
    @Test fun unknownBytesKeepTheWordGiven() = assertEquals("text/plain", FileSniff.corrected("text/plain", "hello there".toByteArray()))
}
