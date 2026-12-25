package com.handytools.app.tools.pdf

import android.content.Context
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.tasks.await
import java.io.File

/** Reads a PDF's pages into [WordFile] lines: a typed page's own words with their size and boldness; a scanned page read by the text reader. */
object WordRead {
    /** The finished .docx and how many words went in, or null when no readable words were found on the pages. */
    suspend fun make(ctx: Context, file: File, only: List<Int>?, progress: (Float) -> Unit = {}): Pair<ByteArray, Int>? {
        PdfCore.init(ctx)
        val pages = ArrayList<List<WordFile.Block>>(); var paperW = 612f; var paperH = 792f
        PDDocument.load(file).use { d ->
            if (d.isEncrypted && !d.currentAccessPermission.canExtractContent()) return null
            val wanted = (only ?: (0 until d.numberOfPages).toList()).filter { it in 0 until d.numberOfPages }
            if (wanted.isEmpty()) return null
            d.getPage(wanted.first()).let { p -> val mb = p.cropBox; if (p.rotation % 180 == 0) { paperW = mb.width; paperH = mb.height } else { paperW = mb.height; paperH = mb.width } }
            wanted.forEachIndexed { k, i ->
                val typed = own(d, i)
                pages += if (typed.sumOf { l -> l.text.count { it.isLetterOrDigit() } } >= 20) WordFile.blocks(typed, read = false) else WordFile.blocks(read(file, i, paperH), read = true)
                progress((k + 1f) / wanted.size)
            }
        }
        val words = WordFile.words(pages)
        return if (words == 0) null else WordFile.file(pages, paperW, paperH) to words
    }

    /** A typed page's lines, top to bottom, each with its letters' size, boldness and the cells that stand apart. */
    fun own(d: PDDocument, i: Int): List<WordFile.Line> {
        val out = ArrayList<WordFile.Line>(); val cur = ArrayList<TextPosition>(); val text = StringBuilder()
        val s = object : PDFTextStripper() {
            fun flush() {
                val t = text.toString().trim()
                if (t.isNotEmpty() && cur.isNotEmpty()) {
                    val pw = cur[0].pageWidth.coerceAtLeast(1f); val ph = cur[0].pageHeight.coerceAtLeast(1f)
                    val l = cur.minOf { it.xDirAdj }; val r = cur.maxOf { it.xDirAdj + it.widthDirAdj }
                    val size = cur.map { it.fontSizeInPt }.sorted()[cur.size / 2]
                    // The whole line's height, ascent to descent (a letter's own height is only the capitals'), as the iPhone's selection gives it.
                    val top = cur.minOf { it.yDirAdj - maxOf(it.heightDir, it.fontSizeInPt * 0.75f) }; val bot = cur.maxOf { it.yDirAdj + it.fontSizeInPt * 0.22f }
                    val bold = cur.count { p -> p.font?.name?.let { n -> Regex("Bold|Black|Heavy|Semibold", RegexOption.IGNORE_CASE).containsMatchIn(n) } == true } > cur.size / 2
                    // The line's letters again with their places, a space where a word ended, for the cells.
                    val chars = StringBuilder(); val ls = ArrayList<Float>(); val rs = ArrayList<Float>(); val hs = ArrayList<Float>(); var prev: TextPosition? = null
                    for (p in cur) { if (prev != null && p.xDirAdj - (prev.xDirAdj + prev.widthDirAdj) > p.widthOfSpace * 0.5f) { chars.append(' '); ls += 0f; rs += 0f; hs += 0f }
                        (p.unicode ?: "").forEach { c -> chars.append(c); ls += p.xDirAdj; rs += p.xDirAdj + p.widthDirAdj; hs += maxOf(p.heightDir, size * 0.7f) }; prev = p }
                    out += WordFile.Line(t, l / pw, top / ph, (r - l) / pw, (bot - top).coerceAtLeast(1f) / ph, size, bold, WordFile.cells(chars.toString(), ls, rs, hs))
                }
                cur.clear(); text.clear()
            }
            override fun writeString(t: String, positions: MutableList<TextPosition>) { text.append(t); cur.addAll(positions) }
            override fun writeWordSeparator() { text.append(' ') }
            override fun writeLineSeparator() { flush() }
            override fun writePageEnd() { flush() }
        }
        s.sortByPosition = true; s.startPage = i + 1; s.endPage = i + 1
        runCatching { s.getText(d) }
        return out
    }

    /** A scanned page read by the text reader: each line with its place, sized from its height on the page. */
    suspend fun read(file: File, i: Int, paperH: Float): List<WordFile.Line> {
        val b = PdfCore.render(file, i, 2000) ?: return emptyList()
        val rec = com.google.mlkit.vision.text.TextRecognition.getClient(com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val t = runCatching { rec.process(com.google.mlkit.vision.common.InputImage.fromBitmap(b, 0)).await() }.getOrNull() ?: return emptyList()
            val w = b.width.toFloat(); val h = b.height.toFloat()
            t.textBlocks.flatMap { it.lines }.mapNotNull { ln -> val r = ln.boundingBox ?: return@mapNotNull null
                val els = ln.elements.mapNotNull { e -> e.boundingBox?.let { e.text to it } }
                val chars = els.joinToString(" ") { it.first }
                val ls = ArrayList<Float>(); val rs = ArrayList<Float>(); val hs = ArrayList<Float>()
                els.forEachIndexed { k, (tx, bx) -> if (k > 0) { ls += 0f; rs += 0f; hs += 0f }; tx.forEach { _ -> ls += bx.left.toFloat(); rs += bx.right.toFloat(); hs += bx.height().toFloat() } }
                // Words of one cell sit a space apart; a gap wider than about a letter starts the next cell.
                val cells = if (els.size > 1) WordFile.cells(chars, ls, rs, hs) else listOf(ln.text)
                WordFile.Line(ln.text, r.left / w, r.top / h, r.width() / w, r.height() / h, r.height() / h * paperH * 0.8f, false, cells)
            }.sortedWith(compareBy({ (it.y * 100).toInt() }, { it.x }))
        } finally { rec.close(); b.recycle() }
    }
}
