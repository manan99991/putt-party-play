package com.handytools.app.tools.receipts

import com.google.mlkit.vision.text.Text
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * A receipt's words in its own rows. The phone's reader hands back the names as one column and the prices as the next, and pairing them up
 * again by counting puts every price one line off when a heading has none. Where they stand on the paper says which belong together, also
 * when the photo is a little crooked.
 */
object ReceiptRows {
    data class Bit(val text: String, val x: Float, val y: Float, val height: Float)

    fun rows(bits: List<Bit>): String {
        val out = ArrayList<ArrayList<Bit>>()
        for (b in bits.sortedBy { it.y }) {
            val r = out.lastOrNull()?.takeIf { row -> abs(row.map { it.y }.average() - b.y) < 0.5 * minOf(b.height, row.minOf { it.height }) }
            if (r != null) r += b else out += arrayListOf(b)
        }
        return out.joinToString("\n") { row -> row.sortedBy { it.x }.joinToString("  ") { it.text.trim() } }
    }

    /** A small picture (a receipt forwarded in a chat is often 15 to 30 KB) blown up, so its print is big enough to read. */
    fun readable(b: android.graphics.Bitmap): android.graphics.Bitmap {
        val most = maxOf(b.width, b.height); if (most >= 1300) return b
        val k = 1600f / most
        return android.graphics.Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true)
    }

    /** What was read, in whichever order adds up better. */
    fun text(t: Text): String {
        val lines = t.textBlocks.flatMap { it.lines }.filter { it.boundingBox != null && it.text.isNotBlank() }
        if (lines.size < 2) return t.text
        // How crooked the photo is: the middle one of the longer lines' own slopes.
        val slopes = lines.sortedByDescending { it.boundingBox!!.width() }.take(9).mapNotNull { l -> l.cornerPoints?.takeIf { it.size == 4 }?.let { atan2((it[1].y - it[0].y).toDouble(), (it[1].x - it[0].x).toDouble()) } }.sorted()
        val a = -(slopes.getOrNull(slopes.size / 2) ?: 0.0); val c = cos(a).toFloat(); val s = sin(a).toFloat()
        val bits = lines.map { l ->
            val p = l.cornerPoints?.takeIf { it.size == 4 }; val b = l.boundingBox!!
            val x = p?.let { q -> q.sumOf { it.x } / 4f } ?: b.exactCenterX(); val y = p?.let { q -> q.sumOf { it.y } / 4f } ?: b.exactCenterY()
            val h = p?.let { q -> kotlin.math.hypot((q[3].x - q[0].x).toDouble(), (q[3].y - q[0].y).toDouble()).toFloat() } ?: b.height().toFloat()
            Bit(l.text, x * c - y * s, x * s + y * c, h.coerceAtLeast(1f))
        }
        return ReceiptRules.best(t.text, rows(bits))
    }
}
