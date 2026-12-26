package com.handytools.app.tools.power

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/** Page filters for the Scan tab, applied with a ColorMatrix on the bitmap. */
internal enum class DocScanFilter(val label: String) { COLOR("Color"), GRAY("Grayscale"), BW("B&W") }

/** One scanned page: the source bitmap plus a rotation in degrees (0/90/180/270). */
/** [whole]: the photo before it was cut to its paper, so it can be put back. */
internal class DocScanPage(val source: Bitmap, val rotation: Int = 0, val id: String = java.util.UUID.randomUUID().toString(), val whole: Bitmap? = null)

/** Something placed on a page in Sign & fill. Coordinates are fractions of the page size. */
internal data class SignPlaced(
    val id: Long,
    val isSignature: Boolean,
    val cx: Float,
    val cy: Float,
    val w: Float,          // width as a fraction of page width (signature only)
    val textFrac: Float,   // text height as a fraction of page height (text only)
    val text: String,
    val bitmap: Bitmap?,
)

internal data class DocPdfInfo(val uri: Uri, val name: String, val size: Long, val pages: Int)

/** On-device document helpers shared by the Documents tool. Nothing leaves the phone. */
internal object DocEngine {

    fun findActivity(ctx: Context): Activity? {
        var c: Context = ctx
        while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
        return null
    }

    fun outFile(ctx: Context, prefix: String, ext: String = "pdf") =
        File(ctx.cacheDir, "$prefix-${System.currentTimeMillis()}.$ext")

    // ------------------------------------------------------------------ bitmaps

    /** Decode an image URI honoring EXIF rotation, scaled so the long edge is at most [maxEdge].
     *
     *  Reads the bytes ONCE and decodes with [BitmapFactory.decodeByteArray], which is robust where
     *  `decodeStream` returns null for valid images on content-URI streams that don't support
     *  mark/reset (the 19 Dec "can't decode a standard PNG" bug). If that still returns null — some
     *  valid PNG/WebP/HEIC and animated-first-frame cases — it falls back to [ImageDecoder]. Only when
     *  BOTH fail is the image treated as un-decodable, so common formats never dead-end here. Shared by
     *  every tool that previews an image (File Viewer, photo tools, archive thumbnails, …). */
    fun loadBitmap(ctx: Context, uri: Uri, maxEdge: Int = 2000, lowMem: Boolean = false): Bitmap? {
        return try {
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            if (bytes.isEmpty()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth > 0 && maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample; if (lowMem) inPreferredConfig = Bitmap.Config.RGB_565 }
            var bmp = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) }.getOrNull()
            if (bmp == null && android.os.Build.VERSION.SDK_INT >= 28) {
                // ImageDecoder reads several valid images (PNG/WebP/HEIC, GIF first frame) that decodeByteArray nulls on.
                bmp = runCatching {
                    val src = android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))
                    android.graphics.ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                        decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE  // usable with Canvas / createBitmap
                        decoder.isMutableRequired = false
                        val longest = maxOf(info.size.width, info.size.height)
                        if (longest > maxEdge && longest > 0) {
                            val s = maxEdge.toFloat() / longest
                            decoder.setTargetSize((info.size.width * s).toInt().coerceAtLeast(1), (info.size.height * s).toInt().coerceAtLeast(1))
                        }
                    }
                }.getOrNull()
            }
            if (bmp == null) bmp = com.handytools.app.SafeBitmap.tiff(bytes, maxEdge)   // 26 Dec: TIFF, which the phone's readers don't take
            if (bmp == null) return null
            val rot = try { ExifInterface(java.io.ByteArrayInputStream(bytes)).rotationDegrees } catch (_: Exception) { 0 }
            val scale = maxEdge.toFloat() / maxOf(bmp.width, bmp.height)
            if (scale < 1f) bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt().coerceAtLeast(1), (bmp.height * scale).toInt().coerceAtLeast(1), true)
            if (rot != 0) {
                val m = Matrix().apply { postRotate(rot.toFloat()) }
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            }
            bmp
        } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
    }

    /** Rotate + filter a page into a fresh bitmap (what the preview shows and the PDF gets). */
    fun process(src: Bitmap, rotation: Int, filter: DocScanFilter, lowMem: Boolean = false): Bitmap {
        val swap = rotation % 180 != 0
        val w = if (swap) src.height else src.width
        val h = if (swap) src.width else src.height
        val out = Bitmap.createBitmap(w, h, if (lowMem) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        when (filter) {
            DocScanFilter.COLOR -> {}
            DocScanFilter.GRAY -> paint.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
            DocScanFilter.BW -> {
                val cm = ColorMatrix().apply { setSaturation(0f) }
                val s = 1.8f; val t = (1f - s) * 128f + 14f
                cm.postConcat(ColorMatrix(floatArrayOf(s, 0f, 0f, 0f, t, 0f, s, 0f, 0f, t, 0f, 0f, s, 0f, t, 0f, 0f, 0f, 1f, 0f)))
                paint.colorFilter = ColorMatrixColorFilter(cm)
            }
        }
        c.save()
        c.translate(w / 2f, h / 2f)
        c.rotate(rotation.toFloat())
        c.drawBitmap(src, -src.width / 2f, -src.height / 2f, paint)
        c.restore()
        return out
    }

    fun thumbnail(src: Bitmap, maxEdge: Int = 240): Bitmap {
        val scale = maxEdge.toFloat() / maxOf(src.width, src.height)
        if (scale >= 1f) return src
        return Bitmap.createScaledBitmap(src, (src.width * scale).toInt().coerceAtLeast(1), (src.height * scale).toInt().coerceAtLeast(1), true)
    }

    // ------------------------------------------------------------------ scan → searchable PDF

    /**
     * Writes every page to an A4 PDF. Each page's recognised text (ML Kit, on-device) is drawn
     * underneath the page image at the block positions so the PDF is searchable without the text
     * ever being visible. If OCR fails for a page we still export the image page — never fail.
     */
    suspend fun exportSearchablePdf(ctx: Context, pages: List<DocScanPage>, filter: DocScanFilter, watermark: String? = null): File? {
        if (pages.isEmpty()) return null
        val recognizer = try { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) } catch (_: Exception) { null }
        val doc = PdfDocument()
        try {
            pages.forEachIndexed { i, src ->
                // NOTE: PdfDocument records pages and only rasterises at writeTo(), so every bitmap drawn
                // must stay alive (never recycled) until the file is written. RGB_565 halves the cost.
                val bmp = process(src.source, src.rotation, filter, lowMem = true)
                val landscape = bmp.width > bmp.height
                val pw = if (landscape) 842 else 595
                val ph = if (landscape) 595 else 842
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, i + 1).create())
                val c = page.canvas
                c.drawColor(Color.WHITE)
                val scale = minOf(pw.toFloat() / bmp.width, ph.toFloat() / bmp.height)
                val w = bmp.width * scale; val h = bmp.height * scale
                val left = (pw - w) / 2f; val top = (ph - h) / 2f
                val text = try {
                    if (recognizer == null) null else {
                        val ocrIn = if (bmp.config == Bitmap.Config.ARGB_8888) bmp else (bmp.copy(Bitmap.Config.ARGB_8888, false) ?: bmp)
                        val t = recognizer.process(InputImage.fromBitmap(ocrIn, 0)).await()
                        if (ocrIn !== bmp) ocrIn.recycle()
                        t
                    }
                } catch (_: Exception) { null }
                if (text != null) {
                    // Alpha 1 (not 0): the PDF backend drops fully transparent draws entirely.
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; alpha = 1 }
                    for (block in text.textBlocks) for (line in block.lines) {
                        val box = line.boundingBox ?: continue
                        val lh = box.height() * scale
                        if (lh < 1f || line.text.isBlank()) continue
                        paint.textSize = lh * 0.85f
                        paint.textScaleX = 1f
                        val measured = paint.measureText(line.text)
                        if (measured > 0f) paint.textScaleX = (box.width() * scale / measured).coerceIn(0.3f, 3f)
                        c.drawText(line.text, left + box.left * scale, top + box.bottom * scale - lh * 0.2f, paint)
                    }
                }
                c.drawBitmap(bmp, null, RectF(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
                // Watermark for a copy — a faint diagonal stamp (who it's for), burned into every page.
                val mark = watermark?.trim()
                if (!mark.isNullOrEmpty()) {
                    c.save()
                    val wp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb(60, 110, 110, 120); textAlign = Paint.Align.CENTER
                        textSize = (pw * 0.11f) / (1f + mark.length * 0.03f)
                    }
                    c.rotate(-30f, pw / 2f, ph / 2f)
                    c.drawText(mark, pw / 2f, ph / 2f, wp)
                    c.restore()
                }
                doc.finishPage(page)
            }
            val f = outFile(ctx, "Tenzy-scan")
            FileOutputStream(f).use { doc.writeTo(it) }; com.handytools.app.tools.fitit.PdfShrink.light(f)
            return f
        } catch (_: Exception) {
            return null
        } finally {
            doc.close()
            try { recognizer?.close() } catch (_: Exception) {}
        }
    }

    // ------------------------------------------------------------------ scan → searchable PDF under a size limit

    /** One recognised line and where it sits on the processed page bitmap. */
    internal data class OcrLine(val text: String, val box: Rect)

    /** Recognise every line on [bmp] (on-device, Latin), returning each line with its box. Empty if OCR can't run. */
    private suspend fun ocrLines(recognizer: com.google.mlkit.vision.text.TextRecognizer?, bmp: Bitmap): List<OcrLine> {
        if (recognizer == null) return emptyList()
        return try {
            val ocrIn = if (bmp.config == Bitmap.Config.ARGB_8888) bmp else (bmp.copy(Bitmap.Config.ARGB_8888, false) ?: bmp)
            val t = recognizer.process(InputImage.fromBitmap(ocrIn, 0)).await()
            if (ocrIn !== bmp) ocrIn.recycle()
            val out = ArrayList<OcrLine>()
            for (block in t.textBlocks) for (line in block.lines) {
                val box = line.boundingBox ?: continue
                if (box.height() < 1 || line.text.isBlank()) continue
                out += OcrLine(line.text, box)
            }
            out
        } catch (_: Exception) { emptyList() }
    }

    /** Draw the invisible, searchable text layer for one page from its OCR lines, scaled onto the page. */
    private fun drawTextLayer(c: Canvas, lines: List<OcrLine>, scale: Float, left: Float, top: Float) {
        // Alpha 1 (not 0): the PDF backend drops fully transparent draws entirely, so the text stays searchable but unseen.
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; alpha = 1 }
        for (l in lines) {
            val box = l.box
            val lh = box.height() * scale
            if (lh < 1f) continue
            paint.textSize = lh * 0.85f
            paint.textScaleX = 1f
            val measured = paint.measureText(l.text)
            if (measured > 0f) paint.textScaleX = (box.width() * scale / measured).coerceIn(0.3f, 3f)
            c.drawText(l.text, left + box.left * scale, top + box.bottom * scale - lh * 0.2f, paint)
        }
    }

    private class PreparedPage(val bmp: Bitmap, val lines: List<OcrLine>)

    /** Write the pages to a PDF with the searchable text layer kept, drawing each page image capped at [imageMaxEdge] px
     *  on its longest side. The text is drawn as real (invisible) text, never rasterised, so it stays searchable however
     *  small the image gets. */
    private fun renderPrepared(ctx: Context, prepared: List<PreparedPage>, imageMaxEdge: Int, watermark: String?): File? {
        val doc = PdfDocument()
        try {
            prepared.forEachIndexed { i, p ->
                val full = p.bmp
                val landscape = full.width > full.height
                val pw = if (landscape) 842 else 595
                val ph = if (landscape) 595 else 842
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, i + 1).create())
                val c = page.canvas
                c.drawColor(Color.WHITE)
                val scale = minOf(pw.toFloat() / full.width, ph.toFloat() / full.height)
                val w = full.width * scale; val h = full.height * scale
                val leftPx = (pw - w) / 2f; val topPx = (ph - h) / 2f
                drawTextLayer(c, p.lines, scale, leftPx, topPx)
                // Downsample the drawn image only (text layer above is untouched).
                val longest = maxOf(full.width, full.height)
                val img = if (longest > imageMaxEdge) {
                    val s = imageMaxEdge.toFloat() / longest
                    Bitmap.createScaledBitmap(full, (full.width * s).toInt().coerceAtLeast(1), (full.height * s).toInt().coerceAtLeast(1), true)
                } else full
                c.drawBitmap(img, null, RectF(leftPx, topPx, leftPx + w, topPx + h), Paint(Paint.FILTER_BITMAP_FLAG))
                if (img !== full) img.recycle()
                val mark = watermark?.trim()
                if (!mark.isNullOrEmpty()) {
                    c.save()
                    val wp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb(60, 110, 110, 120); textAlign = Paint.Align.CENTER
                        textSize = (pw * 0.11f) / (1f + mark.length * 0.03f)
                    }
                    c.rotate(-30f, pw / 2f, ph / 2f)
                    c.drawText(mark, pw / 2f, ph / 2f, wp)
                    c.restore()
                }
                doc.finishPage(page)
            }
            val f = outFile(ctx, "Tenzy-scan")
            FileOutputStream(f).use { doc.writeTo(it) }; com.handytools.app.tools.fitit.PdfShrink.light(f)
            return f
        } catch (_: Exception) {
            return null
        } finally { doc.close() }
    }

    /**
     * Export the scanned pages as a searchable PDF kept under [targetBytes]. The invisible OCR text layer is always
     * kept (drawn as real text, never flattened); only the page images are downsampled, step by step, until the file
     * fits. Best-effort: if even the smallest image can't reach the target, the smallest attempt is returned with
     * fits=false so the page can say so honestly — never a dead end. OCR runs once per page.
     */
    suspend fun exportSearchablePdfUnderBytes(ctx: Context, pages: List<DocScanPage>, filter: DocScanFilter, targetBytes: Long, watermark: String? = null): Pair<File, Boolean>? {
        if (pages.isEmpty() || targetBytes <= 0) return null
        val recognizer = try { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) } catch (_: Exception) { null }
        val prepared = ArrayList<PreparedPage>()
        try {
            pages.forEach { src ->
                val bmp = process(src.source, src.rotation, filter, lowMem = true)
                prepared += PreparedPage(bmp, ocrLines(recognizer, bmp))
            }
            var best: File? = null
            for (edge in listOf(2200, 1700, 1300, 1000, 800, 650, 500, 380, 300)) {
                val f = renderPrepared(ctx, prepared, edge, watermark) ?: continue
                if (best != null && best !== f) best!!.delete()
                best = f
                if (f.length() <= targetBytes) return f to true
            }
            return best?.let { it to false }
        } catch (_: Exception) {
            return null
        } finally {
            prepared.forEach { it.bmp.recycle() }
            try { recognizer?.close() } catch (_: Exception) {}
        }
    }

    // ------------------------------------------------------------------ PDF reading

    fun isPdf(ctx: Context, uri: Uri): Boolean {
        val t = ctx.contentResolver.getType(uri) ?: ""
        if (t == "application/pdf") return true
        return displayName(ctx, uri).lowercase().endsWith(".pdf")
    }

    fun displayName(ctx: Context, uri: Uri): String {
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) return c.getString(0)
            }
        } catch (_: Exception) {}
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    fun pdfInfo(ctx: Context, uri: Uri): DocPdfInfo {
        var name = "document.pdf"; var size = -1L
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    if (!c.isNull(0)) name = c.getString(0)
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        } catch (_: Exception) {}
        return DocPdfInfo(uri, name, size, pdfPageCount(ctx, uri))
    }

    fun pdfPageCount(ctx: Context, uri: Uri): Int = try {
        ctx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd -> PdfRenderer(pfd).use { it.pageCount } } ?: 0
    } catch (_: Exception) { 0 }

    fun renderPdfPage(ctx: Context, uri: Uri, index: Int, maxEdge: Int = 1600): Bitmap? = try {
        ctx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            PdfRenderer(pfd).use { r ->
                if (index !in 0 until r.pageCount) null
                else r.openPage(index).use { p ->
                    val scale = maxEdge.toFloat() / maxOf(p.width, p.height)
                    val bmp = Bitmap.createBitmap((p.width * scale).toInt().coerceAtLeast(1), (p.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }
    } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }

    /** PDF page [index] or the image itself, for the Sign & fill preview. */
    fun loadPage(ctx: Context, uri: Uri, isPdf: Boolean, index: Int, maxEdge: Int = 1600): Bitmap? =
        if (isPdf) renderPdfPage(ctx, uri, index, maxEdge) else loadBitmap(ctx, uri, maxEdge)

    private fun eachPage(ctx: Context, uri: Uri, scale: Float, block: (Bitmap, Int) -> Unit) {
        ctx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            PdfRenderer(pfd).use { r ->
                for (i in 0 until r.pageCount) {
                    r.openPage(i).use { p ->
                        val bmp = Bitmap.createBitmap((p.width * scale).toInt().coerceAtLeast(1), (p.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        // Keep the 565 copy (half the memory); bitmaps drawn into a PdfDocument must
                        // outlive writeTo(), so the callback never recycles what it draws.
                        val small = bmp.copy(Bitmap.Config.RGB_565, false) ?: bmp
                        if (small !== bmp) bmp.recycle()
                        block(small, i)
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ sign & fill export

    /** Draw [items] onto page bitmap [bmp] (same maths as the on-screen overlay). */
    fun drawPlaced(c: Canvas, bmp: Bitmap, items: List<SignPlaced>) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF14148A.toInt() }
        val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        items.forEach { it ->
            val sig = it.bitmap
            if (it.isSignature && sig != null) {
                val w = it.w * bmp.width
                val h = w * sig.height / sig.width
                val l = it.cx * bmp.width - w / 2f; val t = it.cy * bmp.height - h / 2f
                c.drawBitmap(sig, null, RectF(l, t, l + w, t + h), bmpPaint)
            } else if (!it.isSignature) {
                textPaint.textSize = it.textFrac * bmp.height
                val tw = textPaint.measureText(it.text)
                c.drawText(it.text, it.cx * bmp.width - tw / 2f, it.cy * bmp.height + textPaint.textSize * 0.35f, textPaint)
            }
        }
    }

    /** Flatten every page (PDF) or the single image with its placed items into a new PDF. */
    fun exportSigned(ctx: Context, uri: Uri, isPdf: Boolean, pageCount: Int, items: Map<Int, List<SignPlaced>>): File? {
        val doc = PdfDocument()
        try {
            var n = 0
            if (isPdf) {
                eachPage(ctx, uri, 2f) { bmp, i ->
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(bmp.width, bmp.height, ++n).create())
                    page.canvas.drawBitmap(bmp, 0f, 0f, null)
                    drawPlaced(page.canvas, bmp, items[i] ?: emptyList())
                    doc.finishPage(page)
                }
            } else {
                val bmp = loadBitmap(ctx, uri, 2000) ?: return null
                val page = doc.startPage(PdfDocument.PageInfo.Builder(bmp.width, bmp.height, ++n).create())
                page.canvas.drawBitmap(bmp, 0f, 0f, null)
                drawPlaced(page.canvas, bmp, items[0] ?: emptyList())
                doc.finishPage(page)
            }
            if (n == 0) return null
            val f = outFile(ctx, "Tenzy-signed")
            FileOutputStream(f).use { doc.writeTo(it) }; com.handytools.app.tools.fitit.PdfShrink.light(f)
            return f
        } catch (_: Exception) {
            return null
        } finally { doc.close() }
    }

    // ------------------------------------------------------------------ merge / split / compress / rotate / images

    fun merge(ctx: Context, uris: List<Uri>): File? {
        if (uris.isEmpty()) return null
        val doc = PdfDocument(); var n = 0
        try {
            uris.forEach { uri ->
                try {
                    eachPage(ctx, uri, 2f) { bmp, _ ->
                        val page = doc.startPage(PdfDocument.PageInfo.Builder(bmp.width, bmp.height, ++n).create())
                        page.canvas.drawBitmap(bmp, 0f, 0f, null)
                        doc.finishPage(page)
                    }
                } catch (_: Exception) {}
            }
            if (n == 0) return null
            val f = outFile(ctx, "Tenzy-merged")
            FileOutputStream(f).use { doc.writeTo(it) }; com.handytools.app.tools.fitit.PdfShrink.light(f)
            return f
        } catch (_: Exception) { return null } finally { doc.close() }
    }

    /** Pages (0-based) → one PDF; null → every page as its own PDF (capped at [maxFiles]). */
    fun split(ctx: Context, uri: Uri, pages: List<Int>?, maxFiles: Int = 30): List<File> {
        val out = ArrayList<File>()
        try {
            if (pages != null && pages.isNotEmpty()) {
                val want = pages.toSet()
                val doc = PdfDocument(); var n = 0
                eachPage(ctx, uri, 2f) { bmp, i ->
                    if (i in want) {
                        val page = doc.startPage(PdfDocument.PageInfo.Builder(bmp.width, bmp.height, ++n).create())
                        page.canvas.drawBitmap(bmp, 0f, 0f, null)
                        doc.finishPage(page)
                    }
                }
                if (n > 0) {
                    val f = outFile(ctx, "Tenzy-pages")
                    FileOutputStream(f).use { doc.writeTo(it) }; com.handytools.app.tools.fitit.PdfShrink.light(f)
                    out += f
                }
                doc.close()
            } else {
                eachPage(ctx, uri, 2f) { bmp, i ->
                    if (out.size < maxFiles) {
                        val doc = PdfDocument()
                        val page = doc.startPage(PdfDocument.PageInfo.Builder(bmp.width, bmp.height, 1).create())
                        page.canvas.drawBitmap(bmp, 0f, 0f, null)
                        doc.finishPage(page)
                        val f = File(ctx.cacheDir, "Tenzy-page-${i + 1}-${System.currentTimeMillis()}.pdf")
                        FileOutputStream(f).use { doc.writeTo(it) }; com.handytools.app.tools.fitit.PdfShrink.light(f)
                        doc.close()
                        out += f
                    }
                }
            }
        } catch (_: Exception) {}
        return out
    }

    /** A smaller copy: the pictures inside first, with the words left as they are; else the pages drawn small. Null when it can't be read or doesn't get smaller. */
    fun compress(ctx: Context, uri: Uri): File? {
        val f = outFile(ctx, "Tenzy-small"); val src = File(ctx.cacheDir, "small-in-${System.nanoTime()}.pdf")
        try {
            ctx.contentResolver.openInputStream(uri)?.use { i -> src.outputStream().use { i.copyTo(it) } } ?: return null
            if (com.handytools.app.tools.fitit.PdfShrink.light(src, f, 1300, 55) && f.length() < src.length() * 0.8) return f
            val pages = ArrayList<com.handytools.app.tools.builder.JpegPdf.Page>()
            eachPage(ctx, uri, 1.6f) { bmp, _ -> val o = ByteArrayOutputStream(); bmp.compress(Bitmap.CompressFormat.JPEG, 55, o); pages += com.handytools.app.tools.builder.JpegPdf.Page(o.toByteArray(), bmp.width, bmp.height) }
            if (pages.isEmpty()) return null
            val drawn = com.handytools.app.tools.builder.JpegPdf.make(pages)
            if (drawn.size < (if (f.exists() && f.length() > 0) minOf(f.length(), src.length()) else src.length())) f.writeBytes(drawn)
            return f.takeIf { it.length() in 1 until src.length() }
        } catch (_: Exception) { return null } finally { src.delete() }
    }

    fun rotate(ctx: Context, uri: Uri, degrees: Int): File? {
        val doc = PdfDocument(); var n = 0
        try {
            eachPage(ctx, uri, 2f) { bmp, _ ->
                val m = Matrix().apply { postRotate(degrees.toFloat()) }
                val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                val page = doc.startPage(PdfDocument.PageInfo.Builder(r.width, r.height, ++n).create())
                page.canvas.drawBitmap(r, 0f, 0f, null)
                doc.finishPage(page)
                if (r !== bmp) bmp.recycle()
            }
            if (n == 0) return null
            val f = outFile(ctx, "Tenzy-rotated")
            FileOutputStream(f).use { doc.writeTo(it) }; com.handytools.app.tools.fitit.PdfShrink.light(f)
            return f
        } catch (_: Exception) { return null } finally { doc.close() }
    }

    fun toImages(ctx: Context, uri: Uri, max: Int = 20): List<File> {
        val out = ArrayList<File>()
        try {
            eachPage(ctx, uri, 2f) { bmp, i ->
                if (out.size < max) {
                    val f = File(ctx.cacheDir, "Tenzy-page-${i + 1}-${System.currentTimeMillis()}.jpg")
                    FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                    bmp.recycle()
                    out += f
                }
            }
        } catch (_: Exception) {}
        return out
    }

    /** Split a spec into groups of 0-based page indices, one group per comma part (so each part becomes its own PDF).
     *  "1-2, 3, 4-" over 6 pages → [[0,1],[2],[3,4,5]]. "4-" is open-ended to the last page. Blank/garbage → one
     *  group per page (split everything). Pure; unit-tested. Matches the iPhone's split spec. */
    fun splitParts(spec: String, pageCount: Int): List<List<Int>> {
        if (pageCount <= 0) return emptyList()
        val tokens = spec.split(",", ";").map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return (0 until pageCount).map { listOf(it) }
        val parts = ArrayList<List<Int>>()
        for (t in tokens) {
            val m = Regex("""^(\d+)\s*[-–]\s*(\d*)$""").find(t)
            val idxs = if (m != null) {
                val a = m.groupValues[1].toInt()
                val b = m.groupValues[2].toIntOrNull() ?: pageCount
                (minOf(a, b)..maxOf(a, b)).filter { it in 1..pageCount }.map { it - 1 }
            } else t.toIntOrNull()?.let { if (it in 1..pageCount) listOf(it - 1) else null } ?: emptyList()
            if (idxs.isNotEmpty()) parts += idxs
        }
        return if (parts.isEmpty()) (0 until pageCount).map { listOf(it) } else parts
    }

    /** "1-3, 5" → [0,1,2,4] clipped to [max]. Empty/garbage → empty list (meaning: every page). */
    fun parseRange(s: String, max: Int): List<Int> {
        val out = LinkedHashSet<Int>()
        s.split(",", ";", " ").map { it.trim() }.filter { it.isNotEmpty() }.forEach { part ->
            val m = Regex("""^(\d+)\s*[-–]\s*(\d+)$""").find(part)
            if (m != null) {
                val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt()
                for (p in minOf(a, b)..maxOf(a, b)) if (p in 1..max) out += p - 1
            } else part.toIntOrNull()?.let { if (it in 1..max) out += it - 1 }
        }
        return out.toList()
    }

    fun prettySize(bytes: Long): String = if (bytes <= 0) "" else com.handytools.app.tools.Bytes.said(bytes)
}
