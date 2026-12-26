package com.handytools.app.tools.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import com.handytools.app.I18n
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.security.SecureRandom
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Protect a PDF in one pass (the iPhone's PDFSecure): a watermark on every page (diagonal, repeated or along the edges,
 * in a colour, naming who the copy is for), a password to open, printing and copying blocked, the watermark burned in
 * so it can't be edited out, and the hidden details (author, app) dropped. Then the saved file is read back to check
 * each of those really took. On the phone, with PDFBox.
 */
object PdfSecure {
    private val font by lazy { PDType1Font.HELVETICA_BOLD }   // after PdfCore.init: the font metrics are app resources

    /** Can the built-in font write these words? Otherwise the watermark is drawn as a picture (any language). */
    private fun encodable(s: String) = s.isEmpty() || runCatching { font.encode(s) }.isSuccess
    private fun width(s: String, fs: Float) = font.getStringWidth(s) / 1000f * fs

    private fun rgb(c: Int) = floatArrayOf(((c shr 16) and 0xFF) / 255f, ((c shr 8) and 0xFF) / 255f, (c and 0xFF) / 255f)

    /** One page's watermark, drawn in the page as it's shown (origin bottom-left, in points). */
    private fun mark(doc: PDDocument, page: PDPage, p: PdfSecureRules.Protection, i: Int, n: Int, trace: String, pageWord: String) {
        val b: PDRectangle = page.cropBox ?: page.mediaBox
        val (w, h) = PageMath.shownSize(b.width, b.height, page.rotation)
        val m = PageMath.shownToUser(b.lowerLeftX, b.lowerLeftY, b.upperRightX, b.upperRightY, page.rotation)
        val text = p.watermark.trim()
        val col = rgb(p.color)
        val alpha = p.opacity.coerceIn(0.05f, 0.6f)
        val vector = encodable(text) && encodable(trace) && encodable(pageWord)
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
            cs.transform(Matrix(m[0], m[1], m[2], m[3], m[4], m[5]))
            if (!vector) {
                // Words the built-in font can't write (Hindi, Chinese…): the same layout, drawn as a see-through picture.
                val k = 2f
                val bmp = Bitmap.createBitmap((w * k).toInt().coerceAtLeast(1), (h * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                drawBitmapMark(Canvas(bmp), p, i, n, w * k, h * k, trace, pageWord)
                val img = LosslessFactory.createFromImage(doc, bmp)
                cs.drawImage(img, 0f, 0f, w, h)
                bmp.recycle()
                return@use
            }
            val gs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = alpha }
            cs.setNonStrokingColor(col[0], col[1], col[2])
            val angle = atan2(h, w)
            if (text.isNotEmpty()) when (p.style) {
                PdfSecureRules.Style.DIAGONAL -> {
                    cs.saveGraphicsState(); cs.setGraphicsStateParameters(gs)
                    val diag = sqrt(w * w + h * h)
                    val fs = min(diag * 0.7f / max(1f, width(text, 1f)), h * 0.4f)
                    cs.beginText(); cs.setFont(font, fs)
                    val tm = Matrix.getTranslateInstance(w / 2, h / 2)
                    tm.rotate(angle.toDouble()); tm.translate(-width(text, fs) / 2, -fs * 0.35f)
                    cs.setTextMatrix(tm); cs.showText(text); cs.endText()
                    cs.restoreGraphicsState()
                }
                PdfSecureRules.Style.TILED -> {
                    cs.saveGraphicsState(); cs.setGraphicsStateParameters(gs)
                    val line = listOf(text, trace).filter { it.isNotEmpty() }.joinToString("  ·  ")
                    val fs = max(9f, w / 26f)
                    val tw = width(line, fs)
                    val span = sqrt(w * w + h * h)
                    var y = -span / 2; var row = 0
                    while (y < span / 2) {
                        var x = -span / 2 + (if (row % 2 == 0) 0f else (tw + fs * 3) / 2)
                        while (x < span / 2) {
                            cs.beginText(); cs.setFont(font, fs)
                            val tm = Matrix.getTranslateInstance(w / 2, h / 2); tm.rotate(angle.toDouble()); tm.translate(x, y)
                            cs.setTextMatrix(tm); cs.showText(line); cs.endText()
                            x += tw + fs * 3
                        }
                        y += fs * 1.2f * 3.2f; row++
                    }
                    cs.restoreGraphicsState()
                }
                PdfSecureRules.Style.FOOTER -> {
                    cs.saveGraphicsState()
                    cs.setGraphicsStateParameters(PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = min(1f, alpha * 3) })
                    val fs = max(10f, w / 34f)
                    val spacing = fs * 0.25f
                    val tw = width(text, fs) + spacing * (text.length - 1)
                    for (yy in listOf(h - h * 0.02f - fs, h * 0.035f)) {
                        cs.beginText(); cs.setFont(font, fs); cs.setCharacterSpacing(spacing)
                        cs.newLineAtOffset((w - tw) / 2, yy); cs.showText(text); cs.endText()
                    }
                    cs.restoreGraphicsState()
                }
            }
            // Who it's for, small on every page, so a leaked copy says whose it was.
            if (trace.isNotEmpty() && !(p.style == PdfSecureRules.Style.TILED && text.isNotEmpty())) {
                cs.saveGraphicsState(); cs.setGraphicsStateParameters(PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.75f })
                val fs = max(8f, w / 60f)
                val line = "$trace · $pageWord ${i + 1}/$n"
                cs.beginText(); cs.setFont(font, fs); cs.newLineAtOffset(w - width(line, fs) - w * 0.04f, h * 0.012f + fs * 0.2f); cs.showText(line); cs.endText()
                cs.restoreGraphicsState()
            }
        }
    }

    /** The same watermark drawn with the phone's own fonts (any language), on a see-through picture of the page. */
    private fun drawBitmapMark(c: Canvas, p: PdfSecureRules.Protection, i: Int, n: Int, w: Float, h: Float, trace: String, pageWord: String) {
        val text = p.watermark.trim()
        val alpha = (p.opacity.coerceIn(0.05f, 0.6f) * 255).toInt()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt() or p.color; this.alpha = alpha; typeface = Typeface.DEFAULT_BOLD }
        val angle = -Math.toDegrees(atan2(h, w).toDouble()).toFloat()
        if (text.isNotEmpty()) when (p.style) {
            PdfSecureRules.Style.DIAGONAL -> {
                val diag = sqrt(w * w + h * h)
                paint.textSize = 100f; paint.textSize = min(100f * diag * 0.7f / max(1f, paint.measureText(text)), h * 0.4f)
                c.save(); c.translate(w / 2, h / 2); c.rotate(angle); c.drawText(text, -paint.measureText(text) / 2, paint.textSize * 0.35f, paint); c.restore()
            }
            PdfSecureRules.Style.TILED -> {
                val line = listOf(text, trace).filter { it.isNotEmpty() }.joinToString("  ·  ")
                paint.textSize = max(18f, w / 26f)
                val fs = paint.textSize; val tw = paint.measureText(line); val span = sqrt(w * w + h * h)
                c.save(); c.translate(w / 2, h / 2); c.rotate(angle)
                var y = -span / 2; var row = 0
                while (y < span / 2) {
                    var x = -span / 2 + (if (row % 2 == 0) 0f else (tw + fs * 3) / 2)
                    while (x < span / 2) { c.drawText(line, x, y, paint); x += tw + fs * 3 }
                    y += fs * 1.2f * 3.2f; row++
                }
                c.restore()
            }
            PdfSecureRules.Style.FOOTER -> {
                paint.textSize = max(20f, w / 34f); paint.alpha = min(255, alpha * 3); paint.letterSpacing = 0.25f
                val tw = paint.measureText(text)
                c.drawText(text, (w - tw) / 2, h * 0.02f + paint.textSize, paint)
                c.drawText(text, (w - tw) / 2, h - h * 0.035f, paint)
            }
        }
        if (trace.isNotEmpty() && !(p.style == PdfSecureRules.Style.TILED && text.isNotEmpty())) {
            paint.textSize = max(16f, w / 60f); paint.alpha = 191; paint.letterSpacing = 0f
            val line = "$trace · $pageWord ${i + 1}/$n"
            c.drawText(line, w - paint.measureText(line) - w * 0.04f, h - h * 0.012f, paint)
        }
    }

    /**
     * Applies a whole protection and saves [out]. [progress] gets (page, pages) while burning in. False for an unreadable or
     * locked file.
     */
    fun apply(ctx: Context, src: File, out: File, p: PdfSecureRules.Protection, progress: (Int, Int) -> Unit = { _, _ -> }): Boolean = runCatching {
        PdfCore.init(ctx)
        val trace = PdfSecureRules.traceLine(p.recipient, forWord = I18n.t("For"))
        val pageWord = I18n.t("Page")
        val marked = File.createTempFile("mark_", ".pdf", ctx.cacheDir)
        try {
            PDDocument.load(src).use { doc ->
                val n = doc.numberOfPages
                if (p.hasWatermark) for (i in 0 until n) mark(doc, doc.getPage(i), p, i, n, trace, pageWord)
                doc.save(marked)
            }
            val burn = p.burnIn && p.hasWatermark
            val final = if (burn) PDDocument().also { dst ->
                PDDocument.load(marked).use { doc ->
                    val n = doc.numberOfPages
                    for (i in 0 until n) {
                        val page = doc.getPage(i)
                        val b = page.cropBox ?: page.mediaBox
                        val (sw, sh) = PageMath.shownSize(b.width, b.height, page.rotation)
                        val px = (sw / 72f * 200f).toInt().coerceIn(600, 2200)
                        val bmp = PdfCore.render(marked, i, px) ?: error("page $i")
                        val np = PDPage(PDRectangle(sw, sh)); dst.addPage(np)
                        val img = JPEGFactory.createFromImage(dst, bmp, 0.88f)
                        PDPageContentStream(dst, np).use { it.drawImage(img, 0f, 0f, sw, sh) }
                        bmp.recycle(); progress(i + 1, n)
                    }
                }
            } else PDDocument.load(marked)
            final.use { d ->
                // Hidden details (author, title, the app that made it) don't ride along.
                d.documentInformation = PDDocumentInformation().apply { creator = "Tenzy"; producer = "Tenzy" }
                d.documentCatalog.metadata = null
                if (p.encrypts) {
                    val perm = AccessPermission().apply { setCanPrint(p.allowPrinting); setCanExtractContent(p.allowCopying) }
                    // A separate owner password nobody knows, so the open password can't lift the restrictions.
                    val owner = if (p.restricts) ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) } else p.openPassword
                    d.protect(StandardProtectionPolicy(owner, p.openPassword, perm).apply { encryptionKeyLength = 256 })
                }
                d.save(out)
            }
        } finally { marked.delete() }
        true
    }.getOrDefault(false)

    /** Page 1 exactly as it will look: the same watermark pass on a one-page copy, drawn. */
    fun preview(ctx: Context, src: File, p: PdfSecureRules.Protection, width: Int = 900): Bitmap? = runCatching {
        PdfCore.init(ctx)
        val one = File.createTempFile("prev_", ".pdf", ctx.cacheDir)
        try {
            PDDocument.load(src).use { doc ->
                val n = doc.numberOfPages
                PDDocument().use { d ->
                    val page = d.importPage(doc.getPage(0))
                    if (p.hasWatermark) mark(d, page, p, 0, n, PdfSecureRules.traceLine(p.recipient, forWord = I18n.t("For")), I18n.t("Page"))
                    d.save(one)
                }
            }
            PdfCore.render(one, 0, width)
        } finally { one.delete() }
    }.getOrNull()

    /** What the saved file really does, read back from it. */
    data class Check(val opensWithoutPassword: Boolean, val passwordOpens: Boolean, val printingAllowed: Boolean, val copyingAllowed: Boolean,
                     val watermarkFound: Boolean, val pages: Int, val detailsClean: Boolean)

    fun check(ctx: Context, file: File, password: String, watermark: String): Check? = runCatching {
        PdfCore.init(ctx)
        val free = try { PDDocument.load(file).use { true } } catch (_: InvalidPasswordException) { false }
        val doc = try { PDDocument.load(file, password) } catch (_: InvalidPasswordException) { return Check(free, false, true, true, false, 0, false) }
        doc.use { d ->
            val perm = d.currentAccessPermission
            val w = watermark.trim()
            val found = w.isNotEmpty() && runCatching { PDFTextStripper().getText(d).contains(w, ignoreCase = true) }.getOrDefault(false)
            val info = d.documentInformation
            Check(free, true, perm.canPrint(), perm.canExtractContent(), found, d.numberOfPages,
                info.author == null && info.title == null && d.documentCatalog.metadata == null)
        }
    }.getOrNull()

    /** The same protection on each file, each read back: one whose lock didn't take is never handed over as protected (null). */
    fun same(ctx: Context, files: List<Pair<String, File>>, p: PdfSecureRules.Protection, progress: (Int, Int) -> Unit = { _, _ -> }): List<Pair<String, File?>> =
        files.mapIndexed { i, (name, f) ->
            val base = name.replace(Regex("[/\\\\:]"), "-").take(50).ifBlank { "Document" }
            val out = PdfCore.out(ctx, "$base (protected).pdf")
            val pages = runCatching { PdfCore.init(ctx); PDDocument.load(f).use { it.numberOfPages } }.getOrNull()
            val ok = pages != null && apply(ctx, f, out, p)
            val c = if (ok) check(ctx, out, p.openPassword, p.watermark) else null
            progress(i + 1, files.size)
            name to out.takeIf { c != null && c.pages == pages && (p.openPassword.isEmpty() || (!c.opensWithoutPassword && c.passwordOpens)) }
        }

    fun isLocked(ctx: Context, f: File): Boolean = runCatching { PdfCore.init(ctx); PDDocument.load(f).use { false } }.getOrElse { it is InvalidPasswordException }

    /** Null = wrong password; false = another problem. */
    fun unlock(ctx: Context, src: File, password: String, out: File): Boolean? = try {
        PdfCore.init(ctx)
        PDDocument.load(src, password).use { d -> d.isAllSecurityToBeRemoved = true; d.save(out) }
        true
    } catch (_: InvalidPasswordException) { null } catch (e: Throwable) { android.util.Log.w("NEWWORK", "NEWWORK|unlock|${e.javaClass.simpleName}: ${e.message?.take(120)}"); false }
}
