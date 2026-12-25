package com.handytools.app.tools.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.Paint
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTerminalField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.tasks.await
import java.io.File

/** Something laid on a page by Sign or Mark up. Positions are fractions of the page as shown (top-left origin). */
sealed class Mark {
    /** A signature, a date, typed text or initials, as a picture [w] of the page wide, centred at (cx, cy). */
    data class Picture(val id: Long, val bmp: Bitmap, val cx: Float, val cy: Float, val w: Float) : Mark()
    /** A see-through highlighter sweep. */
    data class Highlight(val rect: NRect, val color: Int) : Mark()
    /** A freehand line; [width] is a fraction of the page width. */
    data class Ink(val pts: List<Pair<Float, Float>>, val width: Float, val color: Int) : Mark()
    /** A line under the words of [rect] ([strike]: through their middle). */
    data class Line(val rect: NRect, val strike: Boolean, val width: Float, val color: Int) : Mark()
    /** An arrow from (x1, y1) to (x2, y2), its head at the end. */
    data class Arrow(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val width: Float, val color: Int) : Mark()
    /** An empty box round [rect]. */
    data class Frame(val rect: NRect, val width: Float, val color: Int) : Mark()
    /** Typed words, their top left at (x, y), [size] a fraction of the page width. Written as real text, so they can be searched. */
    data class Words(val text: String, val x: Float, val y: Float, val size: Float, val color: Int) : Mark()
}

/** Where an arrow's head goes: the two ends of its barbs, [len] long, about 28° each side. Pure. */
object ArrowHead {
    fun barbs(x1: Float, y1: Float, x2: Float, y2: Float, len: Float): List<Pair<Float, Float>> {
        val a = kotlin.math.atan2((y2 - y1).toDouble(), (x2 - x1).toDouble()); val s = Math.toRadians(28.0)
        return listOf(a + Math.PI - s, a + Math.PI + s).map { t -> (x2 + len * kotlin.math.cos(t)).toFloat() to (y2 + len * kotlin.math.sin(t)).toFloat() }
    }
}

/**
 * The Android PDF tools' engine (PDFBox, on the phone). Sign and Mark up draw ON TOP of the original pages, so the page
 * stays sharp and its words stay selectable — better than flattening to a picture. Redact does the opposite on purpose:
 * a page with a box becomes a picture with the box burnt in, so nothing is left under it. Make Searchable lays the read
 * words invisibly over each scanned page. Fill a Form writes into the form's own fields, so it stays a working form.
 */
object PdfMarkup {
    class Locked : Exception()

    internal fun open(ctx: Context, src: File): PDDocument {
        PdfCore.init(ctx)
        val doc = try { PDDocument.load(src) } catch (e: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) { throw Locked() }
        if (doc.isEncrypted) doc.isAllSecurityToBeRemoved = true   // opened without a password: save a plain copy
        return doc
    }

    internal fun shown(page: PDPage): Triple<Float, Float, FloatArray> {
        val b: PDRectangle = page.cropBox ?: page.mediaBox
        val (w, h) = PageMath.shownSize(b.width, b.height, page.rotation)
        return Triple(w, h, PageMath.shownToUser(b.lowerLeftX, b.lowerLeftY, b.upperRightX, b.upperRightY, page.rotation))
    }

    private fun rgb(c: Int) = floatArrayOf(AColor.red(c) / 255f, AColor.green(c) / 255f, AColor.blue(c) / 255f)

    /** Draws [marks] over each page and saves a new file. Pages without marks are copied untouched. */
    fun stamp(ctx: Context, src: File, out: File, marks: Map<Int, List<Mark>>): Boolean = runCatching {
        open(ctx, src).use { doc ->
            for ((i, list) in marks) {
                if (list.isEmpty() || i !in 0 until doc.numberOfPages) continue
                val page = doc.getPage(i)
                val (sw, sh, m) = shown(page)
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.transform(Matrix(m[0], m[1], m[2], m[3], m[4], m[5]))
                    for (mark in list) when (mark) {
                        is Mark.Highlight -> {
                            cs.saveGraphicsState()
                            cs.setGraphicsStateParameters(PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.38f })
                            val c = rgb(mark.color); cs.setNonStrokingColor(c[0], c[1], c[2])
                            val p = PageMath.toShownPoints(mark.rect, sw, sh)
                            cs.addRect(p[0], p[1], p[2], p[3]); cs.fill()
                            cs.restoreGraphicsState()
                        }
                        is Mark.Ink -> if (mark.pts.size > 1) {
                            cs.saveGraphicsState()
                            val c = rgb(mark.color); cs.setStrokingColor(c[0], c[1], c[2])
                            cs.setLineWidth((mark.width * sw).coerceAtLeast(0.5f)); cs.setLineCapStyle(1); cs.setLineJoinStyle(1)
                            mark.pts.forEachIndexed { k, (x, y) -> if (k == 0) cs.moveTo(x * sw, (1 - y) * sh) else cs.lineTo(x * sw, (1 - y) * sh) }
                            cs.stroke()
                            cs.restoreGraphicsState()
                        }
                        is Mark.Line -> {
                            cs.saveGraphicsState(); val c = rgb(mark.color); cs.setStrokingColor(c[0], c[1], c[2])
                            cs.setLineWidth((mark.width * sw).coerceAtLeast(0.5f)); cs.setLineCapStyle(1)
                            val y = if (mark.strike) (mark.rect.t + mark.rect.b) / 2 else mark.rect.b
                            cs.moveTo(mark.rect.l * sw, (1 - y) * sh); cs.lineTo(mark.rect.r * sw, (1 - y) * sh); cs.stroke(); cs.restoreGraphicsState()
                        }
                        is Mark.Frame -> {
                            cs.saveGraphicsState(); val c = rgb(mark.color); cs.setStrokingColor(c[0], c[1], c[2]); cs.setLineWidth((mark.width * sw).coerceAtLeast(0.5f)); cs.setLineJoinStyle(1)
                            val p = PageMath.toShownPoints(mark.rect, sw, sh); cs.addRect(p[0], p[1], p[2], p[3]); cs.stroke(); cs.restoreGraphicsState()
                        }
                        is Mark.Arrow -> {
                            cs.saveGraphicsState(); val c = rgb(mark.color); cs.setStrokingColor(c[0], c[1], c[2]); cs.setLineWidth((mark.width * sw).coerceAtLeast(0.5f)); cs.setLineCapStyle(1); cs.setLineJoinStyle(1)
                            // In points, so the head keeps its angle on a page that isn't square.
                            val ax = mark.x1 * sw; val ay = (1 - mark.y1) * sh; val bx = mark.x2 * sw; val by = (1 - mark.y2) * sh
                            cs.moveTo(ax, ay); cs.lineTo(bx, by)
                            ArrowHead.barbs(ax, ay, bx, by, maxOf(8f, mark.width * sw * 4f)).forEach { (x, y) -> cs.moveTo(bx, by); cs.lineTo(x, y) }
                            cs.stroke(); cs.restoreGraphicsState()
                        }
                        is Mark.Words -> {
                            val font = com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA; val size = (mark.size * sw).coerceAtLeast(4f); val c = rgb(mark.color)
                            cs.beginText(); cs.setFont(font, size); cs.setNonStrokingColor(c[0], c[1], c[2])
                            mark.text.lines().forEachIndexed { k, line -> if (k == 0) cs.newLineAtOffset(mark.x * sw, (1 - mark.y) * sh - size) else cs.newLineAtOffset(0f, -size * 1.2f); cs.showText(encodable(font, line)) }
                            cs.endText()
                        }
                        is Mark.Picture -> {
                            val img = LosslessFactory.createFromImage(doc, mark.bmp)
                            val w = mark.w * sw
                            val h = w * mark.bmp.height / mark.bmp.width.coerceAtLeast(1)
                            val left = mark.cx * sw - w / 2
                            val top = mark.cy * sh - h / 2
                            cs.drawImage(img, left, sh - top - h, w, h)
                        }
                    }
                }
            }
            doc.save(out)
        }
        true
    }.getOrDefault(false)

    /**
     * Redaction that really removes: each page with a box is drawn as a picture (about 200 dpi) with solid black burnt
     * in, and replaces the page. Other pages are copied as they were. The form layer, notes and document details are
     * left behind, so nothing hidden rides along.
     */
    /**
     * Blacking out that really removes: a page with a box on it is drawn afresh as a picture with the black already in it, and only that
     * picture goes in, never the page's words, links, notes or form values. The words that can still be seen are read from that picture and
     * written back invisibly, so the copy can still be searched (none within half its height of black, none that is a [hidden] word).
     * The file's own details (author, title, dates, XMP), its list of contents, form and attachments are never copied; on the pages left as
     * they are, a link or note that names something hidden is left off. (The iPhone's PDFRedactor.)
     */
    suspend fun redact(ctx: Context, src: File, out: File, boxes: Map<Int, List<NRect>>, hidden: List<String> = emptyList()): Boolean = runCatching {
        open(ctx, src).use { doc ->
            PDDocument().use { dst ->
                val font = PDType1Font.HELVETICA
                for (i in 0 until doc.numberOfPages) {
                    val list = boxes[i].orEmpty()
                    val page = doc.getPage(i)
                    if (list.isEmpty()) {
                        val kept = dst.importPage(page)
                        kept.cosObject.removeItem(COSName.METADATA)
                        runCatching {
                            val anns = kept.annotations
                            val clean = anns.filter { an -> val said = listOfNotNull(an.contents, (an.cosObject.getDictionaryObject(COSName.A) as? com.tom_roush.pdfbox.cos.COSDictionary)?.getString(COSName.URI)).joinToString(" ")
                                hidden.none { RedactFinder.stands(it, said) } }
                            if (clean.size != anns.size) kept.annotations = clean
                        }
                        continue
                    }
                    val (sw, sh, _) = shown(page)
                    val px = (sw / 72f * 200f).toInt().coerceIn(600, 2200)
                    val bmp = PdfCore.render(src, i, px) ?: return@runCatching false
                    val c = Canvas(bmp)
                    val ink = Paint().apply { color = AColor.BLACK; style = Paint.Style.FILL }
                    list.forEach { r -> c.drawRect(r.l * bmp.width, r.t * bmp.height, r.r * bmp.width, r.b * bmp.height, ink) }
                    val np = PDPage(PDRectangle(sw, sh))
                    dst.addPage(np)
                    val img = JPEGFactory.createFromImage(dst, bmp, 0.85f)
                    val seen = runCatching { ocr(bmp) }.getOrDefault(emptyList())
                    bmp.recycle()
                    PDPageContentStream(dst, np).use { cs ->
                        cs.drawImage(img, 0f, 0f, sw, sh)
                        val back = seen.flatMap { l -> l.words.ifEmpty { listOf(l.text to l.box) } }
                            .filter { (w, r) -> RedactFinder.mayWriteBack(w, r, list, hidden) }
                        if (back.isNotEmpty()) {
                            cs.beginText(); cs.setRenderingMode(RenderingMode.NEITHER)
                            for ((w, r) in back) {
                                val text = encodable(font, w); if (text.isBlank()) continue
                                val fs = (r.height * sh * 0.85f).coerceAtLeast(1f)
                                cs.setFont(font, fs)
                                val natural = font.getStringWidth(text) / 1000f * fs
                                if (natural > 0f) cs.setHorizontalScaling((r.width * sw / natural * 100f).coerceIn(20f, 400f))
                                cs.setTextMatrix(Matrix.getTranslateInstance(r.l * sw, (1 - r.b) * sh + r.height * sh * 0.2f))
                                cs.showText(text)
                            }
                            cs.endText()
                        }
                    }
                }
                dst.save(out)
            }
        }
        true
    }.getOrDefault(false)

    /** The page's own words, each with its place as the page is shown (fractions), as one line per word; empty for a scan. */
    fun textLines(ctx: Context, file: File, page: Int): List<OcrLine> = runCatching {
        open(ctx, file).use { doc ->
            val (sw, sh, _) = shown(doc.getPage(page))
            val out = mutableListOf<OcrLine>()
            val st = object : PDFTextStripper() {
                override fun writeString(text: String?, pos: MutableList<com.tom_roush.pdfbox.text.TextPosition>?) {
                    val ps = pos.orEmpty(); var word = StringBuilder(); var box: NRect? = null
                    fun flush() { val b = box; if (word.isNotBlank() && b != null) out += OcrLine(word.toString(), b, listOf(word.toString() to b)); word = StringBuilder(); box = null }
                    for (p in ps) {
                        val ch = p.unicode ?: continue
                        if (ch.isBlank()) { flush(); continue }
                        val r = NRect(p.xDirAdj / sw, (p.yDirAdj - p.heightDir) / sh, (p.xDirAdj + p.widthDirAdj) / sw, p.yDirAdj / sh).clamp()
                        box = box?.let { NRect(minOf(it.l, r.l), minOf(it.t, r.t), maxOf(it.r, r.r), maxOf(it.b, r.b)) } ?: r
                        word.append(ch)
                    }
                    flush()
                }
            }
            st.startPage = page + 1; st.endPage = page + 1; st.sortByPosition = true
            st.getText(doc)
            out
        }
    }.getOrDefault(emptyList())

    /** Everything a PDF says in words (empty for a picture-only scan or a file that can't be read). */
    fun text(ctx: Context, file: File, page: Int? = null): String = runCatching {
        open(ctx, file).use { doc ->
            val s = PDFTextStripper()
            if (page != null) { s.startPage = page + 1; s.endPage = page + 1 }
            s.getText(doc)
        }
    }.getOrDefault("")

    /** The page's lines of words, read on the phone, as fractions of the page. */
    suspend fun ocr(bmp: Bitmap): List<OcrLine> {
        val rec = runCatching { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }.getOrNull() ?: return emptyList()
        return try {
            val t = rec.process(InputImage.fromBitmap(bmp, 0)).await()
            val w = bmp.width.toFloat(); val h = bmp.height.toFloat()
            t.textBlocks.flatMap { it.lines }.mapNotNull { l ->
                val b = l.boundingBox ?: return@mapNotNull null
                OcrLine(l.text, NRect(b.left / w, b.top / h, b.right / w, b.bottom / h).clamp(),
                    l.elements.mapNotNull { e -> e.boundingBox?.let { r -> e.text to NRect(r.left / w, r.top / h, r.right / w, r.bottom / h).clamp() } })
            }
        } catch (_: Throwable) { emptyList() } finally { runCatching { rec.close() } }
    }

    /**
     * Make Searchable: every page is read on the phone and its words laid invisibly over the page, exactly where they
     * are, so Find, select and copy work in any PDF app. Pages that already have words are left alone. The pages look
     * the same. Returns the words added, or null when the file can't be read.
     */
    suspend fun searchable(ctx: Context, src: File, out: File, every: Boolean = false, left: (Int) -> Unit = {}, progress: (Int, Int) -> Unit): Int? = runCatching {
        open(ctx, src).use { doc ->
            val n = doc.numberOfPages
            val font = PDType1Font.HELVETICA
            var words = 0; var kept = 0
            for (i in 0 until n) {
                val already = runCatching { PDFTextStripper().apply { startPage = i + 1; endPage = i + 1 }.getText(doc) }.getOrDefault("")
                // 24 Dec: a page with 200 letters or more is typed already and is left alone (counted), unless every page is asked for (a patchy scan).
                if (!every && Searchable.letters(already) >= 200) kept++
                else {
                    val bmp = PdfCore.render(src, i, 1800)
                    val had = Searchable.key(already)
                    // Only what can't be found yet, so nothing is in the file twice.
                    val lines = bmp?.let { ocr(it) }.orEmpty().filter { l -> had.isEmpty() || !had.contains(Searchable.key(l.text)) }
                    if (lines.isEmpty() && Searchable.letters(already) > 0) kept++
                    bmp?.recycle()
                    if (lines.isNotEmpty()) {
                        val page = doc.getPage(i)
                        val (sw, sh, m) = shown(page)
                        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                            cs.transform(Matrix(m[0], m[1], m[2], m[3], m[4], m[5]))
                            cs.beginText()
                            cs.setRenderingMode(RenderingMode.NEITHER)
                            for (l in lines) {
                                val text = encodable(font, l.text)
                                if (text.isBlank()) continue
                                val fs = (l.box.height * sh * 0.85f).coerceAtLeast(1f)
                                cs.setFont(font, fs)
                                val natural = font.getStringWidth(text) / 1000f * fs
                                if (natural > 0f) cs.setHorizontalScaling((l.box.width * sw / natural * 100f).coerceIn(20f, 400f))
                                cs.setTextMatrix(Matrix.getTranslateInstance(l.box.l * sw, (1 - l.box.b) * sh + l.box.height * sh * 0.2f))
                                cs.showText(text)
                                words += Searchable.words(text)
                            }
                            cs.endText()
                        }
                    }
                }
                progress(i + 1, n)
            }
            doc.save(out)
            left(kept)
            words
        }
    }.getOrNull()

    /** Only the letters the built-in font can write (the reader's alphabet), so one odd sign never loses a line. */
    internal fun encodable(font: PDType1Font, s: String): String = buildString {
        for (ch in s) if (runCatching { font.encode(ch.toString()) }.isSuccess) append(ch) else append(' ')
    }.trim()

    // ---------------------------------------------------------------- forms

    /** Every fillable field in reading order; empty for a PDF without a form. Throws [Locked] for a password-locked file. */
    fun fields(ctx: Context, file: File): List<FormField> = open(ctx, file).use { doc ->
        val form = doc.documentCatalog.acroForm ?: return emptyList()
        val out = mutableListOf<FormField>()
        for (f in form.fieldTree) {
            if (f !is PDTerminalField) continue
            val kind = when (f) {
                is PDCheckBox -> FormField.Kind.CHECKBOX
                is PDRadioButton, is PDChoice -> FormField.Kind.CHOICE
                is PDTextField -> FormField.Kind.TEXT
                else -> null
            } ?: continue
            val w: PDAnnotationWidget? = f.widgets.firstOrNull()
            val page = w?.let { pageOf(doc, it) } ?: 0
            val r = w?.rectangle
            val name = (f.alternateFieldName ?: f.partialName ?: "").trim().ifEmpty { FormField.fallbackName(kind, out.size + 1) }
            val value = when (f) {
                is PDCheckBox -> if (f.isChecked) "1" else ""
                is PDChoice -> runCatching { f.value.joinToString(", ") }.getOrNull().orEmpty()        // its own text is "[Monthly]"
                else -> runCatching { f.valueAsString }.getOrNull().orEmpty()
            }
            val options = when (f) {
                is PDChoice -> runCatching { f.options }.getOrNull().orEmpty()
                is PDRadioButton -> runCatching { f.onValues.toList() }.getOrNull().orEmpty()
                else -> emptyList()
            }
            out += FormField(f.fullyQualifiedName ?: "f${out.size}", page, name, kind, value, options,
                (f as? PDTextField)?.isMultiline ?: false, r?.upperRightY ?: 0f, r?.lowerLeftX ?: 0f)
        }
        FormField.ordered(out)
    }

    private fun pageOf(doc: PDDocument, w: PDAnnotationWidget): Int {
        w.page?.let { p -> val i = doc.pages.indexOf(p); if (i >= 0) return i }
        for (i in 0 until doc.numberOfPages) if (runCatching { doc.getPage(i).annotations.any { it.cosObject == w.cosObject } }.getOrDefault(false)) return i
        return 0
    }

    /**
     * The file with its form's answers drawn into the pages. Android's own PDF drawing leaves form answers out, so a filled form
     * looked empty in the preview, in pictures made from it and under a signature. The same file when it has no form.
     */
    fun drawn(ctx: Context, src: File): File = runCatching {
        open(ctx, src).use { doc ->
            val form = doc.documentCatalog.acroForm
            if (form == null || form.fields.isEmpty()) return@runCatching src
            form.flatten()
            File.createTempFile("drawn_", ".pdf", ctx.cacheDir).also { doc.save(it) }
        }
    }.getOrDefault(src)

    /** Writes [values] (field id → value; "1"/"" for a checkbox) into the form. Returns how many fields now hold an answer, or null. */
    fun fill(ctx: Context, src: File, out: File, values: Map<String, String>): Boolean = runCatching {
        open(ctx, src).use { doc ->
            val form = doc.documentCatalog.acroForm ?: return@runCatching false
            for (f in form.fieldTree) {
                if (f !is PDTerminalField) continue
                val v = values[f.fullyQualifiedName] ?: continue
                val ok = runCatching {
                    when (f) {
                        is PDCheckBox -> if (v.isEmpty()) f.unCheck() else f.check()
                        is PDRadioButton -> if (v.isNotEmpty()) f.value = v
                        is PDChoice -> f.setValue(v)
                        is PDTextField -> f.value = v
                    }
                }.isSuccess
                // A font the form can't draw with: keep the answer in the field and ask readers to draw it themselves.
                if (!ok) { f.cosObject.setString(COSName.V, v); form.needAppearances = true }
            }
            doc.save(out)
        }
        true
    }.getOrDefault(false)
}
