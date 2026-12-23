package com.handytools.app.tools.builder

import java.io.ByteArrayOutputStream
import java.util.Locale

/**
 * Photos into one PDF, each kept as the JPEG it is. Android's own PDF maker stores a drawn photo unpacked, which made 20 photos of
 * 5.6 MB into a 55 MB file nobody could email (23 Dec). Pure, so a JVM test holds the file's shape.
 */
object JpegPdf {
    /** One page's picture: a baseline RGB JPEG and its size in pixels. */
    class Page(val jpeg: ByteArray, val w: Int, val h: Int)

    /** The long side of a page's picture: sharp on paper (about 240 dots an inch on A4) and small enough to send. */
    const val LONG_SIDE = 2000
    const val QUALITY = 85

    /** [size]: "auto" (each page the shape of its photo), "a4" or "letter" (white margins round it). */
    fun make(pages: List<Page>, size: String = "auto"): ByteArray {
        val out = ByteArrayOutputStream(pages.sumOf { it.jpeg.size } + 1024 * (pages.size + 1)); val at = ArrayList<Int>()
        fun put(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
        fun obj(body: () -> Unit) { at.add(out.size()); put("${at.size} 0 obj\n"); body(); put("\nendobj\n") }
        fun n(v: Float) = String.format(Locale.US, "%.2f", v)
        put("%PDF-1.4\n%"); out.write(byteArrayOf(0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte())); put("\n")
        obj { put("<< /Type /Catalog /Pages 2 0 R >>") }
        obj { put("<< /Type /Pages /Count ${pages.size} /Kids [" + pages.indices.joinToString(" ") { "${3 + it * 3} 0 R" } + "] >>") }
        pages.forEachIndexed { i, p ->
            val me = 3 + i * 3
            val pw: Float; val ph: Float; val w: Float; val h: Float
            if (size == "a4" || size == "letter") {
                pw = if (size == "a4") 595f else 612f; ph = if (size == "a4") 842f else 792f
                val k = minOf((pw - 48f) / p.w, (ph - 48f) / p.h); w = p.w * k; h = p.h * k
            } else { val k = 842f / maxOf(p.w, p.h, 1); pw = maxOf(p.w * k, 1f); ph = maxOf(p.h * k, 1f); w = pw; h = ph }
            val draw = "q ${n(w)} 0 0 ${n(h)} ${n((pw - w) / 2)} ${n((ph - h) / 2)} cm /P Do Q"
            obj { put("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${n(pw)} ${n(ph)}] /Contents ${me + 1} 0 R /Resources << /XObject << /P ${me + 2} 0 R >> >> >>") }
            obj { put("<< /Length ${draw.length} >>\nstream\n$draw\nendstream") }
            obj { put("<< /Type /XObject /Subtype /Image /Width ${p.w} /Height ${p.h} /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${p.jpeg.size} >>\nstream\n"); out.write(p.jpeg); put("\nendstream") }
        }
        val x = out.size()
        put("xref\n0 ${at.size + 1}\n0000000000 65535 f \n"); at.forEach { put(String.format(Locale.US, "%010d 00000 n \n", it)) }
        put("trailer\n<< /Size ${at.size + 1} /Root 1 0 R >>\nstartxref\n$x\n%%EOF\n")
        return out.toByteArray()
    }

    /** A picture made ready for its page: no larger than it needs to be, on white where it was see-through. */
    fun page(bmp: android.graphics.Bitmap, longSide: Int = LONG_SIDE): Page {
        val k = minOf(1f, longSide.toFloat() / maxOf(bmp.width, bmp.height)); val w = maxOf(1, (bmp.width * k).toInt()); val h = maxOf(1, (bmp.height * k).toInt())
        val flat = if (k == 1f && !bmp.hasAlpha() && bmp.config == android.graphics.Bitmap.Config.ARGB_8888) bmp else android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also {
            android.graphics.Canvas(it).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(bmp, null, android.graphics.Rect(0, 0, w, h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) } }
        val o = ByteArrayOutputStream(); flat.compress(android.graphics.Bitmap.CompressFormat.JPEG, QUALITY, o); if (flat !== bmp) flat.recycle()
        return Page(o.toByteArray(), w, h)
    }
}
