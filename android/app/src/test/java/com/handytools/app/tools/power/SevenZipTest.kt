package com.handytools.app.tools.power

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** 7-Zip archives made with py7zr (LZMA2 with a packed header, LZMA, Deflate, stored), unpacked byte for byte. */
class SevenZipTest {
    private fun file(n: String) = javaClass.getResourceAsStream("/oldkinds/$n")!!.readBytes()
    private val note = "hello from seven zip\n".repeat(3).toByteArray()
    private fun unpack(n: String): Map<String, ByteArray> { val out = LinkedHashMap<String, ByteArray>(); SevenZip.walk(file(n)) { name, _, dir, data -> if (!dir) out[name] = data.readBytes(); true }; return out }

    @Test fun lzma2WithFolders() {
        val m = unpack("trip-lzma2.7z")
        assertEquals(setOf("trip/note.txt", "trip/photo.bin"), m.keys)
        assertArrayEquals(note, m["trip/note.txt"]); assertArrayEquals(ByteArray(256 * 40) { (it % 256).toByte() }, m["trip/photo.bin"])
    }
    @Test fun lzmaDeflateAndStored() { for (n in listOf("trip-lzma.7z", "trip-deflate.7z", "trip-copy.7z")) assertArrayEquals(n, note, unpack(n)["note.txt"]) }
    @Test fun x86FilterIsUndone() = assertArrayEquals(file("code.bin"), unpack("trip-bcj.7z")["code.bin"])
    @Test fun aBrokenArchiveSaysSoAndNeverCrashes() {
        val b = file("trip-lzma2.7z"); val cut = b.copyOf(b.size / 2)
        val r = runCatching { SevenZip.entries(cut) }
        assertEquals(true, r.exceptionOrNull() is SevenZip.Unsupported)
        val junk = SevenZip.MAGIC + ByteArray(100) { 0x55 }
        assertEquals(true, runCatching { SevenZip.walk(junk) { _, _, _, _ -> true } }.isFailure)
    }
}
