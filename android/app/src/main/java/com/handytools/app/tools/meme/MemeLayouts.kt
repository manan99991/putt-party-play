package com.handytools.app.tools.meme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * The six meme looks (the iPhone's MemeLayouts, ported 12 Dec), drawn on the phone from one photo and one top/bottom
 * pair. Every look is a format people already share — none copies a famous meme picture.
 */
object MemeLayouts {
    data class Look(val id: String, val name: String)
    val looks = listOf(Look("classic", "Classic"), Look("bar", "Caption bar"), Look("news", "Breaking news"),
        Look("poster", "Poster"), Look("subtitle", "Subtitles"), Look("polaroid", "Polaroid"))

    fun render(photo: Bitmap, top0: String, bottom0: String, look: String, width: Int = 1080): Bitmap {
        val top = top0.trim(); val bottom = bottom0.trim()
        val w = width.toFloat()
        val ratio = photo.height.toFloat() / maxOf(photo.width, 1)
        val ph = (w * ratio).roundToInt().toFloat()
        val src = Rect(0, 0, photo.width, photo.height)
        val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        fun canvas(h: Float, bg: Int = Color.BLACK): Pair<Bitmap, Canvas> {
            val b = Bitmap.createBitmap(width, ceil(h).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            return b to Canvas(b).also { it.drawColor(bg) }
        }
        when (look) {
            "bar" -> {
                val text = listOf(top, bottom).filter { it.isNotEmpty() }.joinToString(" ")
                val pad = w * 0.05f
                val tp = paint(w * 0.052f, Typeface.create(Typeface.DEFAULT, Typeface.BOLD), Color.BLACK)
                val lay = layout(text, tp, (w - pad * 2).toInt(), Layout.Alignment.ALIGN_NORMAL)
                val barH = if (text.isEmpty()) 0f else lay.height + pad * 2
                val (b, c) = canvas(barH + ph, Color.WHITE)
                c.save(); c.translate(pad, pad); lay.draw(c); c.restore()
                c.drawBitmap(photo, src, RectF(0f, barH, w, barH + ph), bmpPaint)
                return b
            }
            "news" -> {
                val bh = w * 0.16f
                val (b, c) = canvas(ph)
                c.drawBitmap(photo, src, RectF(0f, 0f, w, ph), bmpPaint)
                val y = ph - bh - w * 0.05f
                val fill = Paint()
                fill.color = Color.rgb(204, 13, 20); c.drawRect(0f, y, w * 0.3f, y + bh * 0.45f, fill)
                val tag = paint(bh * 0.28f, Typeface.create(Typeface.DEFAULT, Typeface.BOLD), Color.WHITE)
                c.drawText("BREAKING", w * 0.025f, y + bh * 0.06f - tag.ascent(), tag)
                fill.color = Color.WHITE; c.drawRect(0f, y + bh * 0.45f, w, y + bh, fill)
                fit(c, (if (top.isEmpty()) bottom else top).uppercase(), RectF(w * 0.025f, y + bh * 0.48f, w * 0.975f, y + bh * 0.96f), Typeface.create(Typeface.DEFAULT, Typeface.BOLD), Color.BLACK)
                if (top.isNotEmpty() && bottom.isNotEmpty()) {
                    fill.color = Color.argb(230, 26, 26, 26); c.drawRect(0f, y + bh, w, y + bh + w * 0.05f, fill)
                    fit(c, bottom, RectF(w * 0.025f, y + bh + w * 0.004f, w * 0.975f, y + bh + w * 0.046f), Typeface.DEFAULT, Color.WHITE)
                }
                return b
            }
            "poster" -> {
                val m = w * 0.08f; val iw = w - m * 2; val ih = (iw * ratio).roundToInt().toFloat()
                val titleH = w * 0.13f; val subH = if (bottom.isEmpty()) 0f else w * 0.07f
                val (b, c) = canvas(m + ih + m * 0.6f + titleH + subH + m * 0.8f)
                c.drawBitmap(photo, src, RectF(m, m, m + iw, m + ih), bmpPaint)
                c.drawRect(RectF(m - 6, m - 6, m + iw + 6, m + ih + 6), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 3f })
                fit(c, (if (top.isEmpty()) bottom else top).uppercase(), RectF(m, m + ih + m * 0.6f, m + iw, m + ih + m * 0.6f + titleH), Typeface.SERIF, Color.WHITE, center = true)
                if (bottom.isNotEmpty() && top.isNotEmpty()) fit(c, bottom, RectF(m, m + ih + m * 0.6f + titleH, m + iw, m + ih + m * 0.6f + titleH + subH), Typeface.DEFAULT, Color.rgb(217, 217, 217), center = true)
                return b
            }
            "subtitle" -> {
                val (b, c) = canvas(ph)
                c.drawBitmap(photo, src, RectF(0f, 0f, w, ph), bmpPaint)
                val text = listOf(top, bottom).filter { it.isNotEmpty() }.joinToString("\n")
                if (text.isNotEmpty()) {
                    val face = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    val stroke = paint(w * 0.05f, face, Color.BLACK).apply { style = Paint.Style.STROKE; strokeWidth = w * 0.008f; strokeJoin = Paint.Join.ROUND }
                    val fillP = paint(w * 0.05f, face, Color.rgb(255, 235, 51))
                    val lw = (w * 0.86f).toInt()
                    val l1 = layout(text, stroke, lw, Layout.Alignment.ALIGN_CENTER); val l2 = layout(text, fillP, lw, Layout.Alignment.ALIGN_CENTER)
                    c.save(); c.translate(w * 0.07f, ph - l2.height - w * 0.08f); l1.draw(c); l2.draw(c); c.restore()
                }
                return b
            }
            "polaroid" -> {
                val m = w * 0.06f; val iw = w - m * 2; val ih = (iw * ratio).roundToInt().toFloat(); val cap = w * 0.2f
                val (b, c) = canvas(m + ih + cap, Color.rgb(250, 250, 250))
                c.drawBitmap(photo, src, RectF(m, m, m + iw, m + ih), bmpPaint)
                val text = listOf(top, bottom).filter { it.isNotEmpty() }.joinToString(" ")
                fit(c, text, RectF(m, m + ih + cap * 0.15f, m + iw, m + ih + cap * 0.85f), Typeface.create("casual", Typeface.NORMAL), Color.rgb(38, 38, 38), center = true)
                return b
            }
            else -> {   // classic: big white letters with a black outline, top and bottom
                val (b, c) = canvas(ph)
                c.drawBitmap(photo, src, RectF(0f, 0f, w, ph), bmpPaint)
                val band = ph * 0.2f
                val impact = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                if (top.isNotEmpty()) fit(c, top.uppercase(), RectF(w * 0.04f, ph * 0.03f, w * 0.96f, ph * 0.03f + band), impact, Color.WHITE, outline = true, center = true)
                if (bottom.isNotEmpty()) fit(c, bottom.uppercase(), RectF(w * 0.04f, ph - band - ph * 0.03f, w * 0.96f, ph - ph * 0.03f), impact, Color.WHITE, outline = true, center = true, bottomAligned = true)
                return b
            }
        }
    }

    private fun paint(size: Float, face: Typeface, color: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; typeface = face; this.color = color }

    private fun layout(s: String, p: TextPaint, width: Int, align: Layout.Alignment): StaticLayout =
        StaticLayout.Builder.obtain(s, 0, s.length, p, maxOf(width, 1)).setAlignment(align).setIncludePad(false).build()

    /** Text drawn as big as it fits in [r]. */
    private fun fit(c: Canvas, s: String, r: RectF, face: Typeface, color: Int, outline: Boolean = false, center: Boolean = false, bottomAligned: Boolean = false) {
        if (s.isEmpty()) return
        var size = r.height()
        val align = if (center) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL
        var p = paint(size, face, color)
        var lay = layout(s, p, r.width().toInt(), align)
        while (size > 10f && lay.height > r.height()) { size *= 0.92f; p = paint(size, face, color); lay = layout(s, p, r.width().toInt(), align) }
        val y = if (bottomAligned) r.bottom - lay.height else r.top + (r.height() - lay.height) / 2
        c.save(); c.translate(r.left, y)
        if (outline) {
            val sp = paint(size, face, Color.BLACK).apply { style = Paint.Style.STROKE; strokeWidth = size * 0.09f; strokeJoin = Paint.Join.ROUND }
            layout(s, sp, r.width().toInt(), align).draw(c)
        }
        lay.draw(c)
        c.restore()
    }
}
