package com.handytools.app.tools.power

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.tasks.await
import java.io.File

/** Many codes on printable pages, and the Wi-Fi card for guests (the iPhone's batch and QRGen.wifiCard). */
object CodeSheet {
    const val ACROSS = 3; const val DOWN = 4; const val MOST = 120

    /** One code per line: "Label, https://…" or "Label<tab>text" prints the label under the code; otherwise the text itself. Pure. */
    fun lines(raw: String): List<Pair<String, String>> = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(MOST).map { l ->
        val tab = l.split("\t", limit = 2)
        if (tab.size == 2 && tab.all { it.isNotBlank() }) return@map tab[0].trim() to tab[1].trim()
        val m = Regex("^(.{1,60}?)[,;]\\s*(https?://\\S+|www\\.\\S+)$").find(l)
        if (m != null) m.groupValues[1].trim() to m.groupValues[2] else l to l
    }.distinct()

    fun pages(count: Int): Int = (count + ACROSS * DOWN - 1) / (ACROSS * DOWN)

    /** A4 pages of codes, twelve to a page, each with its label. Returns how many codes were drawn. */
    fun pdf(codes: List<Pair<String, String>>, style: String, out: File): Int {
        val doc = PdfDocument(); var drawn = 0
        try {
            codes.chunked(ACROSS * DOWN).forEachIndexed { pi, page ->
                val pg = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pi + 1).create()); val c = pg.canvas
                val cw = (595f - 60) / ACROSS; val ch = (842f - 60) / DOWN
                val words = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f; color = Color.BLACK; textAlign = Paint.Align.CENTER }
                page.forEachIndexed { i, (label, value) ->
                    val x = 30 + (i % ACROSS) * cw; val y = 30 + (i / ACROSS) * ch
                    val side = minOf(cw - 24, ch - 44)
                    CodesEngine.qrStyled(value, style)?.let { q ->
                        val left = x + (cw - side) / 2
                        c.drawBitmap(q, Rect(0, 0, q.width, q.height), RectF(left, y + 6, left + side, y + 6 + side * q.height / q.width), Paint().apply { isFilterBitmap = false }); q.recycle(); drawn++
                    }
                    c.drawText(TextUtils.ellipsize(label, words, cw - 16, TextUtils.TruncateAt.MIDDLE).toString(), x + cw / 2, y + side + 26, words)
                }
                doc.finishPage(pg)
            }
            out.outputStream().use { doc.writeTo(it) }
            return drawn
        } finally { doc.close() }
    }

    /** "Scan to join our Wi-Fi", ready for the fridge: the code, the network and the password. */
    fun wifiCard(network: String, password: String, payload: String, headline: String, networkWord: String, passwordWord: String): Bitmap? {
        val q = CodesEngine.qr(payload, 900) ?: return null
        val out = Bitmap.createBitmap(1200, 1680, Bitmap.Config.ARGB_8888); val c = Canvas(out); c.drawColor(Color.rgb(240, 243, 250))
        c.drawRoundRect(RectF(40f, 40f, 1160f, 1640f), 60f, 60f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        fun text(s: String, y: Float, size: Float, bold: Boolean, tint: Int = Color.rgb(20, 22, 34)) {
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; color = tint; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL) }
            while (p.measureText(s) > 1020 && p.textSize > 26f) p.textSize -= 2f
            c.drawText(s, 600f, y, p)
        }
        text(headline, 190f, 76f, true)
        c.drawBitmap(q, 150f, 250f, null)
        text(networkWord, 1250f, 38f, false, Color.GRAY); text(network, 1325f, 64f, true)
        if (password.isNotBlank()) { text(passwordWord, 1425f, 38f, false, Color.GRAY); text(password, 1500f, 64f, true) }
        return out
    }

    /** Reads a finished picture back the way a phone camera would. */
    suspend fun reads(b: Bitmap, expected: String): Boolean {
        val s = BarcodeScanning.getClient()
        return try { s.process(InputImage.fromBitmap(b, 0)).await().any { it.rawValue == expected } } catch (_: Exception) { false } finally { s.close() }
    }
}
