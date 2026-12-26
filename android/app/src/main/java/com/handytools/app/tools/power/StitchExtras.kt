package com.handytools.app.tools.power

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.MediaStore
import com.handytools.app.tools.pdf.PdfMarkup
import com.handytools.app.tools.pdf.RedactFinder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The parts of Long Screenshot around the joining (the iPhone's StitchExtras): the screenshots just taken while
 * scrolling, the tall picture as PDF pages, and faces and personal numbers hidden. The deciding is plain maths and tested.
 */
object StitchExtras {
    /** How many of the newest screenshots belong to one scrolling run: each within [maxGapMs] of the next. */
    fun burstCount(newestFirst: List<Long>, maxGapMs: Long = 90_000, limit: Int = 12): Int {
        if (newestFirst.isEmpty()) return 0
        var n = 1
        while (n < minOf(limit, newestFirst.size) && newestFirst[n - 1] - newestFirst[n] <= maxGapMs) n++
        return n
    }

    /** The screenshots of the latest scrolling run, oldest first (top of the page first). */
    suspend fun latestRun(ctx: Context, limit: Int = 12): List<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val all = ArrayList<Pair<Uri, Long>>()
            ctx.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media.BUCKET_DISPLAY_NAME),
                null, null, MediaStore.Images.Media.DATE_ADDED + " DESC")?.use { c ->
                while (c.moveToNext() && all.size < limit) if ((c.getString(2) ?: "").equals("Screenshots", true))
                    all += ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0)) to c.getLong(1) * 1000
            }
            all.take(burstCount(all.map { it.second }, limit = limit)).map { it.first }.reversed()
        }.getOrDefault(emptyList())
    }

    /** Page cuts down a tall picture (top, height): each [pageHeight] tall, the last one shorter. */
    fun pageSlices(height: Int, pageHeight: Int): List<Pair<Int, Int>> {
        if (height <= 0 || pageHeight <= 0) return emptyList()
        return (0 until height step pageHeight).map { y -> y to minOf(pageHeight, height - y) }
    }

    /** The tall picture as a PDF, cut into pages shaped like A4 so it prints and reads like a document. */
    fun pdf(img: Bitmap, out: File): Int {
        val doc = PdfDocument()
        try {
            val slices = pageSlices(img.height, Math.round(img.width * 1.414f))
            val scale = 595f / img.width
            slices.forEachIndexed { i, (y, h) ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, i + 1).create())
                page.canvas.drawBitmap(img, Rect(0, y, img.width, y + h), RectF(0f, 0f, 595f, h * scale), null)
                doc.finishPage(page)
            }
            out.outputStream().use { doc.writeTo(it) }; com.handytools.app.tools.fitit.PdfShrink.light(out)
            return slices.size
        } finally { doc.close() }
    }

    /** Faces and personal numbers hidden, read in phone-screen-sized pieces so small chat text is still found. */
    suspend fun hidePersonal(img: Bitmap): Pair<Bitmap, Int> = withContext(Dispatchers.Default) {
        val rects = ArrayList<Rect>()
        val sliceH = maxOf(200, img.width * 2)
        var y = 0
        while (y < img.height) {
            val h = minOf(sliceH, img.height - y)
            val piece = Bitmap.createBitmap(img, 0, y, img.width, h)
            ScrubberEngine.detectFaces(piece).forEach { rects += Rect(it.left, it.top + y, it.right, it.bottom + y) }
            RedactFinder.find(PdfMarkup.ocr(piece)).forEach {
                rects += Rect((it.l * img.width).toInt(), y + (it.t * h).toInt(), (it.r * img.width).toInt(), y + (it.b * h).toInt())
            }
            if (piece !== img) piece.recycle()
            if (y + h >= img.height) break
            y += (sliceH * 0.9f).toInt()              // a little overlap so nothing on a cut is missed
        }
        val merged = merge(rects)
        (if (merged.isEmpty()) img else ScrubberEngine.scrub(img, merged, ScrubberEngine.HideStyle.BLOCK)) to merged.size
    }

    /** The same thing found twice, in two overlapping pieces, counts once. */
    private fun merge(rects: List<Rect>): List<Rect> {
        val out = ArrayList<Rect>()
        for (r in rects) { val same = out.firstOrNull { Rect.intersects(it, r) }; if (same != null) same.union(r) else out += Rect(r) }
        return out
    }
}
