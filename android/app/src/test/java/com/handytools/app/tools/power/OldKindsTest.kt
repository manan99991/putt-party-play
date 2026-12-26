package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bug hunt 26 Dec: readable files were called damaged or shown as raw data because their name was trusted over their
 * bytes. Every kind here is a real file made with ffmpeg, LibreOffice, Pillow or tifffile (the same tools as the hunt).
 */
class OldKindsTest {
    private fun file(n: String) = javaClass.getResourceAsStream("/oldkinds/$n")!!.readBytes()
    private fun head(n: String) = file(n).let { it.copyOf(minOf(it.size, FileSniff.HEAD)) }

    @Test fun soundAndVideoKindsAreKnownByTheirBytes() {
        assertEquals("audio/aiff", FileSniff.corrected("application/octet-stream", head("tone.aiff")))
        assertEquals("audio/x-caf", FileSniff.corrected("application/octet-stream", head("tone-head.caf")))
        assertEquals("audio/x-ms-wma", FileSniff.corrected("video/x-ms-asf", head("tone.wma")))
        assertEquals("video/x-ms-wmv", FileSniff.corrected("application/octet-stream", head("clip.wmv")))
        assertEquals("video/x-flv", FileSniff.corrected("application/octet-stream", head("flash.flv")))
        assertEquals("video/mpeg", FileSniff.corrected("application/octet-stream", head("mpeg2.vob")))
        assertEquals("video/x-msvideo", FileSniff.corrected("application/octet-stream", head("old.avi")))
        assertEquals("image/tiff", FileSniff.corrected("image/x-adobe-dng", head("camera.dng")))
    }

    @Test fun archivesAndOfficeFilesAreKnownByTheirBytes() {
        val sevenZip = byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C, 0, 4) + ByteArray(40)
        assertEquals("application/x-7z-compressed", FileSniff.corrected("application/octet-stream", sevenZip))
        val zip = byteArrayOf(0x50, 0x4B, 3, 4) + ByteArray(40)
        assertEquals("a ZIP called .pdf is a ZIP", "application/zip", FileSniff.corrected("application/pdf", zip))
        val docx = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        assertEquals("a Word file stays a Word file", docx, FileSniff.corrected(docx, zip))
        assertEquals("application/msword", FileSniff.corrected("application/msword", head("letter.doc")))
        assertEquals("application/vnd.ms-excel", FileSniff.corrected("application/vnd.ms-excel", head("costs.xls")))
        assertEquals("application/x-ole-storage", FileSniff.corrected("application/pdf", head("letter.doc")))
    }

    @Test fun anOldWordFileIsReadAsText() {
        assertEquals("doc", OldOffice.kind(file("letter.doc")))
        val t = OldOffice.docText(file("letter.doc"))
        assertNotNull(t); t!!
        assertTrue(t, t.contains("Quote") && t.contains("Paint the fence: \$120") && t.contains("café ünïcode"))
        assertTrue("no Word marks on the page: $t", t.none { it.code < 0x20 && it != '\n' && it != '\t' })
    }

    @Test fun anOldExcelFileIsReadAsATable() {
        assertEquals("xls", OldOffice.kind(file("costs.xls")))
        val rows = OldOffice.xlsRows(file("costs.xls"))
        assertEquals(listOf(listOf("Item", "Cost"), listOf("Paint", "120"), listOf("Brushes", "15.5"), listOf("Café", "3")), rows)
    }

    @Test fun tiffAndPlainDngAreReadByTenzy() {
        for ((n, colour) in listOf("photo.tiff" to 0xFFC81E1E.toInt(), "photo-lzw.tiff" to 0xFFC81E1E.toInt(), "camera.dng" to 0xFF00B400.toInt())) {
            val p = TiffLite.decode(file(n)); assertNotNull(n, p); p!!
            assertEquals(n, 64 to 48, p.width to p.height)
            assertTrue("$n: every pixel ${Integer.toHexString(colour)}, got ${Integer.toHexString(p.argb[0])} / ${Integer.toHexString(p.argb.last())}", p.argb.all { it == colour })
        }
        assertEquals(32 to 24, TiffLite.decode(file("photo.tiff"), 32)!!.let { it.width to it.height })
        assertEquals(64 to 48, TiffLite.size(file("camera.dng")))
    }

    @Test fun lzwReadsWhatItShould() {
        // "ABABABA" through TIFF LZW, codes 256 65 66 258 260 257 at 9 bits.
        val codes = intArrayOf(256, 65, 66, 258, 260, 257); var bits = 0L; var n = 0
        val out = java.io.ByteArrayOutputStream(); var acc = 0; var accBits = 0
        for (c in codes) { acc = (acc shl 9) or c; accBits += 9; while (accBits >= 8) { out.write((acc shr (accBits - 8)) and 0xFF); accBits -= 8 } }
        if (accBits > 0) out.write((acc shl (8 - accBits)) and 0xFF); bits += 0; n += 0
        val b = out.toByteArray()
        assertEquals("ABABABA", String(TiffLite.lzw(b, 0, b.size, 100), Charsets.ISO_8859_1))
    }
}
