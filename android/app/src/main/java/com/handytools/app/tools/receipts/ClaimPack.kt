package com.handytools.app.tools.receipts

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.handytools.app.I18n
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.min

/**
 * Everything a shop or maker asks for when something breaks (the iPhone's ClaimPack): what, where, when, how much, how
 * long the warranty has left — then the receipt and a photo of the problem. One PDF to email or show at the counter.
 */
object ClaimPack {
    /** The rows on the first page, in the phone's language. Pure enough to test. */
    fun rows(r: Receipt, note: String, today: LocalDate = LocalDate.now()): List<Pair<String, String>> {
        val df = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
        val out = mutableListOf(I18n.t("Bought from") to r.merchant)
        if (r.dated) out += I18n.t("Date of purchase") to ReceiptVault.day(r.purchaseMs).format(df)
        if (r.total.isNotBlank()) out += I18n.t("Paid") to r.total
        if (r.items.isNotEmpty()) out += I18n.t("Items") to r.items.take(6).joinToString(", ")
        r.warrantyEnds()?.let { end ->
            val days = r.daysLeftOnWarranty(today) ?: 0
            out += I18n.t("Warranty") to I18n.fmt("%1\$d months, until %2\$@", r.warrantyMonths, end.format(df)) +
                (if (days >= 0) " — " + I18n.fmt("%d days left", days) else " — " + I18n.t("ended"))
        }
        r.returnBy()?.let { out += I18n.t("Return by") to it.format(df) }
        if (note.isNotBlank()) out += I18n.t("What's wrong") to note.trim()
        out += I18n.t("Prepared") to today.format(df)
        return out
    }

    fun pdf(r: Receipt, receipt: Bitmap?, problem: Bitmap?, note: String, out: File): Boolean = runCatching {
        val doc = PdfDocument()
        try {
            var n = 1
            val page = doc.startPage(PdfDocument.PageInfo.Builder(612, 792, n++).create())
            val c = page.canvas
            c.drawColor(Color.WHITE)
            val h1 = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 26f; typeface = Typeface.DEFAULT_BOLD; color = Color.BLACK }
            c.drawText(I18n.t("Warranty claim"), 48f, 80f, h1)
            val k = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f; typeface = Typeface.DEFAULT_BOLD; color = Color.DKGRAY }
            val v = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f; color = Color.BLACK }
            var y = 112f
            for ((key, value) in rows(r, note)) {
                c.drawText(key, 48f, y + 13f, k)
                val lay = StaticLayout.Builder.obtain(value, 0, value.length, v, 360).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
                c.save(); c.translate(200f, y); lay.draw(c); c.restore()
                y += maxOf(20f, lay.height.toFloat()) + 10f
            }
            doc.finishPage(page)
            for ((title, img) in listOf(I18n.t("Receipt") to receipt, I18n.t("The problem") to problem)) {
                if (img == null) continue
                val p = doc.startPage(PdfDocument.PageInfo.Builder(612, 792, n++).create())
                p.canvas.drawColor(Color.WHITE)
                p.canvas.drawText(title, 48f, 56f, k)
                val s = min(516f / img.width, 680f / img.height)
                val dst = android.graphics.RectF(48f, 68f, 48f + img.width * s, 68f + img.height * s)
                p.canvas.drawBitmap(img, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                doc.finishPage(p)
            }
            out.outputStream().use { doc.writeTo(it) }; com.handytools.app.tools.fitit.PdfShrink.light(out)
        } finally { doc.close() }
        true
    }.getOrDefault(false)
}
