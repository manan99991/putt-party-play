package com.handytools.app.tools.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Convert → Word (the iPhone's WowPDFTests): paragraphs joined, headings found, bullets and tables kept, and the .docx read back. */
class WordFileTest {
    private fun l(t: String, y: Float, size: Float = 11f, bold: Boolean = false, w: Float = 0.8f, cells: List<String> = listOf(t)) =
        WordFile.Line(t, 0.1f, y, w, 0.015f, size, bold, cells)

    @Test fun headingsParagraphsBulletsAndATable() {
        val lines = listOf(
            l("Quarterly report", 0.05f, 22f, true, 0.3f),
            l("Sales rose in every region this quarter and the new", 0.10f), l("stores opened on time.", 0.117f, w = 0.3f),
            l("• Three new shops", 0.15f, w = 0.3f), l("• Online up 12%", 0.17f, w = 0.3f),
            l("Region Sales Change", 0.22f, cells = listOf("Region", "Sales", "Change")), l("North 120 +4", 0.24f, cells = listOf("North", "120", "+4")),
            l("South 98 +2", 0.26f, cells = listOf("South", "98", "+2")))
        val b = WordFile.blocks(lines, read = false)
        assertEquals(WordFile.Block.Text("Quarterly report", 22f, true, 1, false), b[0])
        assertEquals("Sales rose in every region this quarter and the new stores opened on time.", (b[1] as WordFile.Block.Text).text)
        assertTrue((b[2] as WordFile.Block.Text).bullet); assertEquals("Three new shops", (b[2] as WordFile.Block.Text).text)
        assertEquals(listOf("North", "120", "+4"), (b.last() as WordFile.Block.Table).rows[1])
        val docx = WordFile.file(listOf(b, listOf(WordFile.Block.Text("Page two", 11f, false, 0, false))), 612f, 792f)
        val back = WordFile.readBack(docx)
        assertTrue(back.contains("Quarterly report")); assertTrue(back.contains("Page two")); assertTrue(back.any { it.contains("stores opened on time.") })
        val xml = java.util.zip.ZipInputStream(docx.inputStream()).use { z -> generateSequence { z.nextEntry }.first { it.name == "word/document.xml" }; z.readBytes().toString(Charsets.UTF_8) }
        assertTrue("a page break between pages", xml.contains("w:br w:type=\"page\"")); assertTrue(xml.contains("Heading1")); assertTrue(xml.contains("<w:tbl>"))
        assertEquals(31, WordFile.words(listOf(b)))
    }

    @Test fun joiningAndCells() {
        assertEquals("government", WordFile.joined("govern-", "ment")); assertEquals("东京大学", WordFile.joined("东京", "大学")); assertEquals("a b", WordFile.joined("a", "b"))
        val t = "Name  Price"; val ls = listOf(0f, 1f, 2f, 3f, 0f, 0f, 20f, 21f, 22f, 23f, 24f); val rs = ls.map { it + 1f }; val hs = List(11) { 2f }
        assertEquals(listOf("Name", "Price"), WordFile.cells(t, ls, rs, hs))
    }
}
