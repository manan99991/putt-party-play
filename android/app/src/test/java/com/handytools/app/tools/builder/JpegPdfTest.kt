package com.handytools.app.tools.builder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Many photos as one PDF: the photos go in as they are, and every address in the file's index is right. */
class JpegPdfTest {
    @Test fun thePhotosGoInAsTheyAre() {
        val pages = (1..30).map { JpegPdf.Page(ByteArray(1000 + it) { i -> (i * it).toByte() }, 1200, 800 + it) }
        for (size in listOf("auto", "a4", "letter")) {
            val b = JpegPdf.make(pages, size); val s = String(b, Charsets.ISO_8859_1)
            assertTrue("hardly larger than the photos", b.size < pages.sumOf { it.jpeg.size } + 30 * 700)
            assertTrue(s.startsWith("%PDF-1.4")); assertTrue("/Count 30 " in s); assertEquals(30, s.split("/DCTDecode").size - 1)
            val x = s.substringAfterLast("startxref\n").substringBefore("\n").toInt(); assertTrue(s.startsWith("xref\n0 93\n", x))
            s.substring(x).lines().drop(3).take(92).forEachIndexed { i, l -> assertEquals(20, l.length + 1); assertTrue(s.startsWith("${i + 1} 0 obj", l.take(10).toInt())) }
            pages.forEach { assertTrue(String(it.jpeg, Charsets.ISO_8859_1) in s) }
        }
        assertTrue("[0 0 595.00 842.00]" in String(JpegPdf.make(pages, "a4"), Charsets.ISO_8859_1))
    }

    /** Shrinking or locking comes after the join, on the one file. */
    @Test fun whatIsDonePerPageAndWhatIsDoneAfterwards() {
        fun c(vararg b: Block, combine: Boolean = true) = Chain("t", "t", b.map { Step(it) }, combine = combine).let { x -> x.stepsPerPage.map { it.block } to x.stepsAfterJoin.map { it.block } }
        assertEquals(listOf(Block.STAMP) to listOf(Block.PDF_SHRINK), c(Block.STAMP, Block.PHOTO_PDF, Block.PDF_SHRINK))
        assertEquals(listOf(Block.PDF_PAGES) to listOf(Block.PDF_LOCK), c(Block.PDF_PAGES, Block.PDF_LOCK))
        assertEquals(listOf(Block.WATERMARK) to emptyList<Block>(), c(Block.WATERMARK))
        assertEquals(listOf(Block.PHOTO_PDF, Block.PDF_LOCK) to emptyList<Block>(), c(Block.PHOTO_PDF, Block.PDF_LOCK, combine = false))
    }
}
