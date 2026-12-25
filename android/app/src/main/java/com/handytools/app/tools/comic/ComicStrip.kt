package com.handytools.app.tools.comic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.handytools.app.tools.builder.PixelArt
import com.handytools.app.tools.collage.Box
import com.handytools.app.tools.collage.CollageLayout
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A comic strip from 1–4 pictures (the iPhone's ComicStrip, ported 12 Dec): each inked, framed in a bold black panel with
 * white gutters, a speech bubble per panel with a tail, and an optional yellow title — the newspaper-strip look.
 */
object ComicStrip {
    /** Panel layout: a 2×2 grid for four, a strip otherwise. */
    fun layout(n: Int) = if (n == 4) CollageLayout.GRID else CollageLayout.STRIP

    /** Comic ink on a photo (flat colour blocks with ink lines), downsized first so it's quick. */
    fun ink(src: Bitmap, maxEdge: Int = 1000): Bitmap {
        val k = min(1f, maxEdge.toFloat() / max(src.width, src.height))
        val b = if (k < 1f) Bitmap.createScaledBitmap(src, (src.width * k).roundToInt(), (src.height * k).roundToInt(), true) else src
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        val out = PixelArt.apply(px.map { it and 0xFFFFFF }.toIntArray(), b.width, b.height, "comic")
        return Bitmap.createBitmap(IntArray(out.size) { out[it] or (0xFF shl 24) }, b.width, b.height, Bitmap.Config.ARGB_8888)
    }

    /** The four story panels from one photo: the same person, framed a little differently each time (wide, close, closer, wide). */
    /** Where the faces are, as parts of the picture (0..1): what a crop has to keep. */
    data class Spot(val left: Float, val top: Float, val right: Float, val bottom: Float)

    suspend fun faces(b: Bitmap): Spot? {
        val r = runCatching { com.handytools.app.tools.power.ScrubberEngine.detectFaces(b) }.getOrDefault(emptyList()); if (r.isEmpty()) return null
        // The whole head: a found face ends at the brow.
        val h = r.maxOf { it.height() } * 0.35f
        return Spot((r.minOf { it.left } / b.width.toFloat()).coerceIn(0f, 1f), ((r.minOf { it.top } - h) / b.height).coerceIn(0f, 1f), (r.maxOf { it.right } / b.width.toFloat()).coerceIn(0f, 1f), (r.maxOf { it.bottom } / b.height.toFloat()).coerceIn(0f, 1f))
    }

    /** Where a window of [size] starts along a picture of [full], wanting [want], so that [from]..[to] is inside it whenever it fits. */
    internal fun start(full: Float, size: Float, want: Float, from: Float, to: Float): Float {
        var s = want
        if (to - from <= size) { if (s > from) s = from; if (s + size < to) s = to - size } else s = (from + to) / 2 - size / 2
        return s.coerceIn(0f, max(0f, full - size))
    }

    fun storyCrops(src: Bitmap, keep: Spot? = null): List<Bitmap> {
        val zooms = listOf(1f, 0.78f, 0.6f, 0.92f)
        val shifts = listOf(0f to 0f, -0.08f to -0.06f, 0.06f to -0.1f, 0.04f to 0.04f)
        return zooms.zip(shifts).map { (z, s) ->
            val w = (src.width * z).roundToInt(); val h = (src.height * z).roundToInt()
            val sw = src.width.toFloat(); val sh = src.height.toFloat()
            val x = start(sw, w.toFloat(), (sw - w) / 2 + s.first * sw, (keep?.left ?: 0.5f) * sw, (keep?.right ?: 0.5f) * sw).toInt().coerceIn(0, src.width - w)
            val y = start(sh, h.toFloat(), (sh - h) / 2 + s.second * sh, (keep?.top ?: 0.5f) * sh, (keep?.bottom ?: 0.5f) * sh).toInt().coerceIn(0, src.height - h)
            Bitmap.createBitmap(src, x, y, w, h)
        }
    }

    fun render(panels: List<Bitmap>, words: List<String>, title: String, cw: Int, ch: Int, focus: List<Spot?> = emptyList()): Bitmap {
        val short = min(cw, ch).toFloat()
        val gap = (short * 0.03f).roundToInt().toFloat()
        val titleH = if (title.isBlank()) 0f else (short * 0.11f).roundToInt().toFloat()
        val frames = layout(panels.size).frames(panels.size, cw.toFloat(), ch - titleH, gap).map { Box(it.x, it.y + titleH, it.w, it.h) }
        val border = max(3f, (short * 0.007f).roundToInt().toFloat())
        val out = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); c.drawColor(Color.WHITE)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.BLACK }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        if (titleH > 0) {
            val box = RectF(gap, gap * 0.6f, cw - gap, titleH)
            fill.color = Color.rgb(255, 224, 51); c.drawRect(box, fill)
            stroke.strokeWidth = border; c.drawRect(box, stroke)
            text(c, title.uppercase(), RectF(box.left + gap * 0.5f, box.top + 4, box.right - gap * 0.5f, box.bottom - 4), box.height() * 0.42f)
        }
        val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        frames.forEachIndexed { i, f ->
            val img = panels.getOrNull(i) ?: return@forEachIndexed
            var face: RectF? = null
            c.save(); c.clipRect(f.x, f.y, f.right, f.bottom)
            val k = max(f.w / img.width, f.h / img.height); val w = img.width * k; val h = img.height * k
            c.drawBitmap(img, Rect(0, 0, img.width, img.height), focus.getOrNull(i).let { s ->
                val x = f.x - start(w, f.w, w / 2 - f.w / 2, (s?.left ?: 0.5f) * w, (s?.right ?: 0.5f) * w); val y = f.y - start(h, f.h, h / 2 - f.h / 2, (s?.top ?: 0.5f) * h, (s?.bottom ?: 0.5f) * h)
                if (s != null) face = RectF(x + s.left * w, y + s.top * h, x + s.right * w, y + s.bottom * h)
                RectF(x, y, x + w, y + h) }, bmpPaint)
            c.restore()
            stroke.strokeWidth = border * 1.6f; c.drawRect(f.x, f.y, f.right, f.bottom, stroke)
            val t = words.getOrNull(i)?.trim().orEmpty()
            if (t.isNotEmpty()) bubble(c, t, f, border, face)
        }
        return out
    }

    private fun bubbleFace() = Typeface.create("casual", Typeface.BOLD)

    /** A white rounded speech bubble near the top of [panel], with a tail pointing down toward the speaker. */
    private fun bubble(c: Canvas, text: String, panel: Box, border: Float, face: RectF? = null) {
        val maxW = (panel.w * 0.72f).toInt()
        var size = panel.h * 0.075f
        var lay: StaticLayout
        while (true) {
            lay = layout(text, size, maxW)
            if (lay.height <= panel.h * 0.38f || size <= 10f) break
            size -= 2f
        }
        val widest = (0 until lay.lineCount).maxOf { lay.getLineWidth(it) }
        val pad = size * 0.6f
        val b = RectF(panel.x + panel.w * 0.06f, panel.y + panel.h * 0.05f, 0f, 0f)
        b.right = b.left + min(maxW.toFloat(), widest) + pad * 2; b.bottom = b.top + lay.height + pad * 2
        // Over the speaker's face when it's at the top: then the words go to the bottom of the panel, and the tail points up.
        val low = face != null && face.top < b.bottom && panel.bottom - face.bottom > face.top - panel.y
        if (low) b.offset(0f, panel.bottom - panel.h * 0.05f - b.bottom)
        val edge = if (low) b.top else b.bottom; val way = if (low) -1f else 1f
        val tailX = b.left + b.width() * 0.35f
        val tail = Path().apply {
            moveTo(tailX - size * 0.5f, edge - 2 * way); lineTo(tailX + size * 1.4f, if (low) edge - size * 1.5f else min(panel.bottom - 6, edge + size * 1.5f)); lineTo(tailX + size * 0.6f, edge - 2 * way); close()
        }
        val r = min(b.height(), b.width()) * 0.45f
        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = border; strokeJoin = Paint.Join.ROUND }
        c.drawPath(tail, white); c.drawPath(tail, ink)
        c.drawRoundRect(b, r, r, white); c.drawRoundRect(b, r, r, ink)
        c.drawRect(tailX - size * 0.5f + border, edge - border * 1.2f, tailX + size * 0.6f - border, edge + border * 1.2f, white)
        c.save(); c.translate(b.left + pad + (min(maxW.toFloat(), widest) - lay.width) / 2, b.top + pad); lay.draw(c); c.restore()
    }

    private fun layout(s: String, size: Float, width: Int): StaticLayout {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; typeface = bubbleFace(); color = Color.BLACK }
        return StaticLayout.Builder.obtain(s, 0, s.length, p, max(width, 1)).setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build()
    }

    private fun text(c: Canvas, s: String, r: RectF, size0: Float) {
        var size = size0; var lay = layout(s, size, r.width().toInt())
        while (lay.height > r.height() && size > 10f) { size -= 2f; lay = layout(s, size, r.width().toInt()) }
        c.save(); c.translate(r.left, r.top + (r.height() - lay.height) / 2); lay.draw(c); c.restore()
    }
}
