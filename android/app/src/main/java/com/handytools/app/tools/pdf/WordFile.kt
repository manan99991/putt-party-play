package com.handytools.app.tools.pdf

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * A PDF as a Word document that can be worked on (the iPhone's WordFile, 24 Dec): its words put back together into paragraphs,
 * with headings, lists and tables, page after page. Typed pages give their own words; scanned ones are read. Pictures and the
 * exact layout stay in the PDF, and the page says so. This part is pure (the reading is in [WordRead]).
 */
object WordFile {
    /** One line of a page. Box: 0..1 of the page, top left first; size in points (0 when read from a scan). [cells]: the pieces that stand apart. */
    data class Line(val text: String, val x: Float, val y: Float, val w: Float, val h: Float, val size: Float, val bold: Boolean = false, val cells: List<String> = listOf(text)) {
        val right get() = x + w; val bottom get() = y + h; val midY get() = y + h / 2
    }
    sealed class Block {
        data class Text(val text: String, val size: Float, val bold: Boolean, val heading: Int, val bullet: Boolean) : Block()
        data class Table(val rows: List<List<String>>) : Block()
    }

    fun words(pages: List<List<Block>>): Int = pages.flatten().sumOf { b -> when (b) {
        is Block.Text -> b.text.split(' ').count { it.isNotBlank() }
        is Block.Table -> b.rows.flatten().sumOf { c -> c.split(' ').count { it.isNotBlank() } } } }

    /** A table first: three rows or more that each stand in the same three columns or more, with short cells
     *  (three columns of running text aren't one). The lines above and below are paragraphs. */
    fun blocks(lines: List<Line>, read: Boolean): List<Block> {
        var best: IntRange? = null; var i = 0
        while (i < lines.size) {
            val n = lines[i].cells.size
            if (n >= 3) { var j = i; while (j + 1 < lines.size && lines[j + 1].cells.size == n) j++
                if (j - i + 1 >= 3 && (best == null || j - i > best.last - best.first)) best = i..j; i = j + 1 } else i++
        }
        best?.let { r ->
            val sizes = lines.slice(r).flatMap { it.cells }.filter { it.isNotBlank() }.map { c -> c.split(' ').count { it.isNotBlank() } }.sorted()
            if (sizes.isNotEmpty() && sizes[sizes.size / 2] <= 3)
                return paragraphs(lines.take(r.first), read) + Block.Table(lines.slice(r).map { it.cells }) + paragraphs(lines.drop(r.last + 1), read)
        }
        return paragraphs(lines, read)
    }

    private val dotRx = Regex("^\\s*[•▪◦‣●○■·*–-]\\s+")
    private val numRx = Regex("^\\s*\\(?\\d{1,3}[.)]\\s+")

    fun paragraphs(lines: List<Line>, read: Boolean): List<Block> {
        if (lines.isEmpty()) return emptyList()
        val left = lines.minOf { it.x }; val right = lines.maxOf { it.right }
        // The size most letters have is the running text.
        val bySize = lines.flatMap { l -> List(maxOf(1, l.text.length / 8)) { l.size } }.sorted(); val body = maxOf(1f, bySize[bySize.size / 2])
        val slack = if (read) 0.35f else 0.12f
        data class P(var text: String, val line: Line, var last: Line, val bullet: Boolean)
        val out = ArrayList<P>()
        for (l in lines) {
            val dot = dotRx.find(l.text); val numbered = numRx.containsMatchIn(l.text)
            val clean = dot?.let { l.text.substring(it.range.last + 1) } ?: l.text
            val p = out.lastOrNull()
            if (p != null && dot == null && !numbered && kotlin.math.abs(l.size - p.last.size) <= p.last.size * slack && (l.bold == p.last.bold || read) &&
                l.y - p.last.bottom < p.last.h * 0.9f && l.y > p.last.y && p.last.right > right - (right - left) * 0.15f) { p.text = joined(p.text, clean); p.last = l }
            else out += P(clean, l, l, dot != null)
        }
        return out.map { p ->
            val big = p.line.size / body
            val short = p.text.length < 90 && !p.text.endsWith(".")
            val heading = if (!short || p.bullet) 0 else if (big >= (if (read) 1.7f else 1.45f)) 1 else if (big >= (if (read) 1.45f else 1.15f) || (!read && p.line.bold)) 2 else 0
            Block.Text(p.text, if (read) 0f else p.line.size, p.line.bold, heading, p.bullet)
        }
    }

    /** "govern-" + "ment" is one word; Chinese and Japanese lines join without a space. */
    fun joined(a: String, b: String): String {
        if (a.isEmpty() || b.isEmpty()) return a + b
        val end = a.last(); val next = b.first()
        if (end == '-' && a.length > 1 && a[a.length - 2].isLetter() && next.isLowerCase()) return a.dropLast(1) + b
        if (end.code in 0x2E80 until 0xAC00) return a + b
        return "$a $b"
    }

    private fun x(s: String) = s.filter { it.code >= 32 || it == '\t' }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** The .docx itself: a heading style for each level, a page break after every page, the paper the size of the first page (points). */
    fun file(pages: List<List<Block>>, paperW: Float, paperH: Float): ByteArray {
        val body = StringBuilder()
        pages.forEachIndexed { n, blocks ->
            for (b in blocks) when (b) {
                is Block.Text -> {
                    var pr = if (b.heading > 0) "<w:pStyle w:val=\"Heading${b.heading}\"/>" else ""
                    if (b.bullet) pr += "<w:ind w:left=\"360\" w:hanging=\"360\"/>"
                    var rp = if (b.bold) "<w:b/>" else ""
                    if (b.size > 0) { val half = Math.round(b.size.coerceIn(7f, 48f) * 2); rp += "<w:sz w:val=\"$half\"/><w:szCs w:val=\"$half\"/>" }
                    body.append("<w:p>").append(if (pr.isEmpty()) "" else "<w:pPr>$pr</w:pPr>").append("<w:r>").append(if (rp.isEmpty()) "" else "<w:rPr>$rp</w:rPr>")
                        .append(if (b.bullet) "<w:t xml:space=\"preserve\">•</w:t><w:tab/>" else "").append("<w:t xml:space=\"preserve\">${x(b.text)}</w:t></w:r></w:p>")
                }
                is Block.Table -> {
                    val cols = maxOf(1, b.rows.maxOf { it.size }); val wide = (maxOf(200f, paperW - 108f) * 20).toInt() / cols
                    val side = listOf("top", "left", "bottom", "right", "insideH", "insideV").joinToString("") { "<w:$it w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"BFBFBF\"/>" }
                    body.append("<w:tbl><w:tblPr><w:tblW w:w=\"0\" w:type=\"auto\"/><w:tblBorders>$side</w:tblBorders></w:tblPr><w:tblGrid>").append("<w:gridCol w:w=\"$wide\"/>".repeat(cols)).append("</w:tblGrid>")
                    for (r in b.rows) body.append("<w:tr>").append((0 until cols).joinToString("") { c -> "<w:tc><w:tcPr><w:tcW w:w=\"$wide\" w:type=\"dxa\"/></w:tcPr><w:p><w:r><w:t xml:space=\"preserve\">${x(r.getOrElse(c) { "" })}</w:t></w:r></w:p></w:tc>" }).append("</w:tr>")
                    body.append("</w:tbl><w:p/>")
                }
            }
            if (n < pages.size - 1) body.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
        }
        val head = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"; val w = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""
        val size = "<w:sectPr><w:pgSz w:w=\"${(paperW * 20).toInt()}\" w:h=\"${(paperH * 20).toInt()}\"/><w:pgMar w:top=\"1080\" w:right=\"1080\" w:bottom=\"1080\" w:left=\"1080\" w:header=\"720\" w:footer=\"720\" w:gutter=\"0\"/></w:sectPr>"
        fun style(n: Int, half: Int) = "<w:style w:type=\"paragraph\" w:styleId=\"Heading$n\"><w:name w:val=\"heading $n\"/><w:basedOn w:val=\"Normal\"/><w:next w:val=\"Normal\"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:before=\"240\" w:after=\"80\"/><w:outlineLvl w:val=\"${n - 1}\"/></w:pPr><w:rPr><w:b/><w:sz w:val=\"$half\"/></w:rPr></w:style>"
        val styles = head + "<w:styles $w><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:cs=\"Arial\"/><w:sz w:val=\"22\"/></w:rPr></w:rPrDefault><w:pPrDefault><w:pPr><w:spacing w:after=\"120\"/></w:pPr></w:pPrDefault></w:docDefaults><w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style>${style(1, 36)}${style(2, 28)}</w:styles>"
        val kind = "application/vnd.openxmlformats-officedocument.wordprocessingml"; val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val parts = listOf(
            "[Content_Types].xml" to head + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"$kind.document.main+xml\"/><Override PartName=\"/word/styles.xml\" ContentType=\"$kind.styles+xml\"/></Types>",
            "_rels/.rels" to head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/officeDocument\" Target=\"word/document.xml\"/></Relationships>",
            "word/document.xml" to head + "<w:document $w><w:body>$body$size</w:body></w:document>",
            "word/styles.xml" to styles,
            "word/_rels/document.xml.rels" to head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/styles\" Target=\"styles.xml\"/></Relationships>")
        val o = ByteArrayOutputStream()
        ZipOutputStream(o).use { z -> parts.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray(Charsets.UTF_8)); z.closeEntry() } }
        return o.toByteArray()
    }

    /** The words of a .docx read back, paragraph by paragraph (for tests and the preview). Pure. */
    fun readBack(docx: ByteArray): List<String> {
        val xml = java.util.zip.ZipInputStream(docx.inputStream()).use { z -> generateSequence { z.nextEntry }.firstOrNull { it.name == "word/document.xml" }?.let { z.readBytes().toString(Charsets.UTF_8) } } ?: return emptyList()
        return Regex("<w:p>(.*?)</w:p>").findAll(xml).map { m -> Regex("<w:t[^>]*>(.*?)</w:t>").findAll(m.groupValues[1]).joinToString("") { it.groupValues[1] }
            .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&") }.filter { it.isNotBlank() }.toList()
    }

    /** Splits a line's letters into cells where a gap wider than about a letter's height stands between them. Pure.
     *  [xs]: each letter's left and right, [hs]: its height (any unit, the same for all). */
    fun cells(chars: String, lefts: List<Float>, rights: List<Float>, hs: List<Float>): List<String> {
        val out = ArrayList<String>(); val cur = StringBuilder(); var lastRight = Float.NaN; var lastH = 0f
        chars.forEachIndexed { i, c ->
            if (c == ' ') { if (cur.isNotEmpty()) cur.append(' '); return@forEachIndexed }
            if (!lastRight.isNaN() && lefts[i] - lastRight > maxOf(hs[i], lastH) * 1.1f) { cur.toString().trim().takeIf { it.isNotEmpty() }?.let(out::add); cur.clear() }
            cur.append(c); lastRight = rights[i]; lastH = hs[i]
        }
        cur.toString().trim().takeIf { it.isNotEmpty() }?.let(out::add)
        return out.ifEmpty { listOf(chars.trim()) }
    }
}
