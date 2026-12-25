package com.handytools.app.tools.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Forms that only look like forms: printed lines, no fields (the iPhone's PDFForm.blanks and type). Until 24 Dec such a form only got
 * "use Sign and type it yourself". Its pages are read on the phone, the blanks found, and each answer typed on its own line.
 */
object FormBlanks {
    /** What a blank asks for, and where the answer goes (0…1, from the top left). */
    data class Blank(val label: String, val page: Int, val box: NRect)

    // A label is a few words, then a colon or a drawn line; what follows must be a drawn line, nothing, or the next label.
    private val ask = Regex("""(\p{L}[\p{L}\p{M}0-9 '’/()&.-]{0,40}?)\s*(?:[:：]\s*([_.…\-—]+)?|([_…]{2,}|\.{4,}))\s*(?=$|\p{L})""")
    private val signing = Regex("""\b(sign(ed|ature)?|initials)\b""", RegexOption.IGNORE_CASE)
    private val onlyLine = Regex("""^[_.…\-— ]+$""")

    /**
     * "Name: ________  Date: ____", "Email" with an empty line after it, "City ......". Signatures are left to Sign.
     * [rules]: the lines drawn on the page to write on. The reader sees a long one as a single "_", or not at all, so where they are is
     * measured.
     */
    fun find(lines: List<OcrLine>, page: Int = 0, rules: List<NRect> = emptyList()): List<Blank> {
        val out = ArrayList<Blank>()
        for (l in lines) {
            val n = max(1, l.text.length); val hits = ask.findAll(l.text).toList(); val b = l.box
            fun x(at: Int) = b.l + b.width * at / n
            // The drawn lines that belong to this piece of text: on its row, and before whatever stands next on that row.
            val next = lines.filter { it.box.l > b.l + 0.01f && abs(it.box.cy - b.cy) < max(it.box.height, b.height) * 0.6f && !onlyLine.matches(it.text) }.minOfOrNull { it.box.l } ?: 1f
            val mine = rules.filter { it.cx > b.l && it.cx < next && it.cy > b.cy - b.height * 0.1f && it.cy < b.b + b.height * 0.5f }.sortedBy { it.l }
            for ((i, m) in hits.withIndex()) {
                val label = m.groupValues[1].trim()
                if (label.length < 2 || label.split(" ").size > 6 || signing.containsMatchIn(label)) continue
                val end = m.range.last + 1; val drawn = m.groups[2] != null || m.groups[3] != null
                val from = x(m.groups[1]!!.range.last + 2) + 0.008f
                var to = if (i + 1 < hits.size) x(hits[i + 1].groups[1]!!.range.first) - 0.01f else if (drawn) b.r else 0.94f
                if (i + 1 == hits.size && !drawn) {
                    // Something printed after a colon is the answer, or not a question at all.
                    if (end < l.text.length) continue
                    // Up to whatever stands next on the same row.
                    for (o in lines) if (o.box.l > b.r - 0.005f && abs(o.box.cy - b.cy) < max(o.box.height, b.height) * 0.6f) to = min(to, o.box.l - 0.01f)
                    // The drawn line may be read as a line of its own just beside it.
                    lines.firstOrNull { it.box.l > b.r - 0.005f && abs(it.box.cy - b.cy) < b.height && onlyLine.matches(it.text) }?.let { to = max(to, it.box.r) }
                }
                if (mine.size == hits.size) { out += Blank(label, page, NRect(mine[i].l + 0.004f, b.t, mine[i].r, b.b)); continue }
                if (drawn && to - from <= 0.07f) to = min(0.94f, next - 0.01f)
                if (to - from > 0.07f) out += Blank(label, page, NRect(from, b.t, to, b.b))
            }
        }
        return out
    }

    /** Row by row, left to right, as the form is filled in by hand. */
    fun inOrder(page: List<Blank>): List<Blank> {
        val rows = ArrayList<ArrayList<Blank>>()
        for (b in page.sortedBy { it.box.cy }) rows.lastOrNull()?.takeIf { abs(it[0].box.cy - b.box.cy) < 0.6f * min(it[0].box.height, b.box.height) }?.add(b) ?: rows.add(arrayListOf(b))
        return rows.flatMap { r -> r.sortedBy { it.box.l } }
    }

    /** Every thin line drawn across at least a sixteenth of the page, 0…1 from the top left. [grey]: 0 black to 255 white, row by row. */
    fun drawnLines(grey: IntArray, w: Int, h: Int): List<NRect> {
        class Run(var x0: Int, var x1: Int, val y0: Int, var y1: Int)
        val least = max(20, w / 16); var open = ArrayList<Run>(); val out = ArrayList<NRect>()
        fun close(r: Run) { if (r.y1 - r.y0 < 9) out += NRect(r.x0.toFloat() / w, r.y0.toFloat() / h, r.x1.toFloat() / w, (r.y1 + 1f) / h) }
        for (y in 0 until h) {
            val runs = ArrayList<IntArray>(); var from = -1; var last = -10; val row = y * w
            for (x in 0..w) {
                if (x < w && grey[row + x] < 170) { if (from < 0) from = x; last = x }
                else if (from >= 0 && (x - last > 3 || x == w)) { if (last - from >= least) runs += intArrayOf(from, last); from = -1 }
            }
            val still = ArrayList<Run>()
            for (r in open) {
                val k = runs.indexOfFirst { it[0] < r.x1 && it[1] > r.x0 }
                if (k < 0) close(r) else { val t = runs.removeAt(k); r.x0 = min(r.x0, t[0]); r.x1 = max(r.x1, t[1]); r.y1 = y; still += r }
            }
            runs.forEach { still += Run(it[0], it[1], y, y) }; open = still
        }
        open.forEach(::close)
        return out
    }

    /** The blanks of a flat or scanned form, read from its first [pages] pages. */
    suspend fun read(file: File, pages: Int = 20, progress: (Int, Int) -> Unit = { _, _ -> }): List<Blank> {
        val n = min(pages, PdfCore.pageCount(file)); val out = ArrayList<Blank>()
        for (p in 0 until n) {
            progress(p, n)
            val b = PdfCore.render(file, p, 1700) ?: continue
            val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
            for (i in px.indices) { val c = px[i]; px[i] = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000 }
            val rules = drawnLines(px, b.width, b.height)
            out += inOrder(find(PdfMarkup.ocr(b), p, rules)); b.recycle()
        }
        return out
    }

    /** The answers typed onto the page, each on its own line and small enough to fit it. The page itself stays as it was. */
    fun type(ctx: Context, src: File, out: File, blanks: List<Blank>, answers: List<String>): Boolean = runCatching {
        PdfMarkup.open(ctx, src).use { doc ->
            for ((page, list) in blanks.zip(answers).filter { it.second.isNotBlank() }.groupBy { it.first.page }) {
                val p = doc.getPage(page); val (sw, sh, m) = PdfMarkup.shown(p)
                PDPageContentStream(doc, p, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.transform(Matrix(m[0], m[1], m[2], m[3], m[4], m[5]))
                    for ((b, answer) in list) {
                        val said = answer.trim(); val room = b.box.width * sw; var size = (b.box.height * sh * 0.82f).coerceIn(7f, 14f)
                        val middle = (1 - b.box.cy + b.box.height * 0.08f) * sh; val left = b.box.l * sw
                        val font = PDType1Font.HELVETICA; val plain = PdfMarkup.encodable(font, said)
                        if (plain == said) {
                            val wide = font.getStringWidth(said) / 1000f * size; if (wide > room) size *= room / wide
                            cs.beginText(); cs.setNonStrokingColor(0.05f, 0.1f, 0.45f); cs.setFont(font, size); cs.setTextMatrix(Matrix.getTranslateInstance(left, middle - size * 0.35f)); cs.showText(said); cs.endText()
                        } else {
                            // Letters the built-in font can't write go on as the phone draws them.
                            val k = 4f; val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(13, 26, 115); textSize = size * k }
                            val wide = paint.measureText(said); if (wide > room * k) paint.textSize *= room * k / wide
                            val f = paint.fontMetrics; val bmp = Bitmap.createBitmap(max(1, paint.measureText(said).toInt() + 2), max(1, (f.descent - f.ascent).toInt() + 2), Bitmap.Config.ARGB_8888)
                            Canvas(bmp).drawText(said, 1f, 1f - f.ascent, paint)
                            cs.drawImage(LosslessFactory.createFromImage(doc, bmp), left, middle - bmp.height / k / 2, bmp.width / k, bmp.height / k)
                        }
                    }
                }
            }
            doc.save(out)
        }
        true
    }.getOrDefault(false)
}
