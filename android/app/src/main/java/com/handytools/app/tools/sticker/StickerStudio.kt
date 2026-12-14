package com.handytools.app.tools.sticker

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.handytools.app.tools.builder.FunSteps
import com.handytools.app.tools.builder.PixelArt
import com.handytools.app.tools.sticker.StickerLogic.Backdrop
import com.handytools.app.tools.sticker.StickerLogic.Edge
import com.handytools.app.tools.sticker.StickerLogic.EdgeColor
import com.handytools.app.tools.sticker.StickerLogic.Look
import com.handytools.app.tools.sticker.StickerLogic.Style
import java.io.ByteArrayOutputStream
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * One cut-out subject → a designed sticker (the iPhone's StickerStudio): the subject's look, its edge (none, thin,
 * die-cut, double) in a colour or a rainbow sweep, a comic keyline, a neon glow, a soft drop shadow, a badge / tile /
 * starburst behind it, bold sticker words and sparkles. Drawn on the phone; the result is a trimmed, see-through bitmap.
 */
object StickerStudio {
    private fun argb(c: EdgeColor): Int = c.argb.toInt()
    private val INK = 0xFF141414.toInt()

    /** Crop to the visible pixels. Null when nothing is visible. */
    fun trim(img: Bitmap): Bitmap? {
        val r = FunSteps.solidBounds(img) ?: return null
        return Bitmap.createBitmap(img, r.left, r.top, r.width(), r.height())
    }

    /** The finished sticker. [subject] is a see-through cut-out; [side] is the subject's long side in the output. */
    fun render(subject: Bitmap, style: Style, side: Int = 900): Bitmap? {
        val trimmed = trim(subject) ?: return null
        val k = side.toFloat() / max(trimmed.width, trimmed.height)
        val sw = max(1, (trimmed.width * k).roundToInt()); val sh = max(1, (trimmed.height * k).roundToInt())
        val looked = applyLook(style.look, Bitmap.createScaledBitmap(trimmed, sw, sh, true))
        val l = StickerLogic.layout(style, side.toFloat())
        val cw = (sw + l.margin * 2).roundToInt(); val ch = (sh + l.margin * 2 + l.captionH * 0.6f).roundToInt()
        val subj = RectF(l.margin, l.margin, l.margin + sw, l.margin + sh)
        val art = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        val c = Canvas(art)
        if (style.backdrop != Backdrop.NONE) drawBackdrop(c, style.backdrop, style.backdropColor, RectF(subj.left - l.backPad, subj.top - l.backPad, subj.right + l.backPad, subj.bottom + l.backPad))
        if (l.glow > 0) {
            // The silhouette in colour, blurred, twice for strength.
            val col = if (style.edgeColor == EdgeColor.WHITE) argb(EdgeColor.PINK) else argb(style.edgeColor)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; maskFilter = BlurMaskFilter(l.glow, BlurMaskFilter.Blur.NORMAL) }
            val shape = looked.extractAlpha()
            val g = RectF(subj.left - l.glow * 0.6f, subj.top - l.glow * 0.6f, subj.right + l.glow * 0.6f, subj.bottom + l.glow * 0.6f)
            c.drawBitmap(shape, null, g, p); c.drawBitmap(shape, null, g, p)
        }
        val total = l.edge + l.double
        if (l.outline > 0) ring(c, looked, subj, total + l.outline, INK, false)
        if (l.double > 0) {
            ring(c, looked, subj, total, argb(style.edgeColor), style.edgeColor == EdgeColor.RAINBOW)
            ring(c, looked, subj, l.edge, Color.WHITE, false)
        } else if (l.edge > 0) ring(c, looked, subj, l.edge, argb(style.edgeColor), style.edgeColor == EdgeColor.RAINBOW)
        c.drawBitmap(looked, null, subj, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        if (style.sparkles) drawSparkles(c, subj, side.toFloat())
        if (l.captionH > 0) drawCaption(c, style.caption, subj, l.captionH, cw.toFloat())
        if (!style.shadow) return trim(art) ?: art
        // A soft drop shadow under the whole design.
        val out = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        val oc = Canvas(out)
        val blur = Paint().apply { maskFilter = BlurMaskFilter(max(1f, l.shadow), BlurMaskFilter.Blur.NORMAL) }
        val off = IntArray(2)
        val shadow = art.extractAlpha(blur, off)
        oc.drawBitmap(shadow, off[0].toFloat(), off[1] + l.shadow * 0.6f, Paint().apply { color = Color.argb(90, 0, 0, 0) })
        oc.drawBitmap(art, 0f, 0f, null)
        return trim(out) ?: out
    }

    /** The silhouette grown by [radius] (stamped round a circle), in a colour or a rainbow sweep. */
    private fun ring(c: Canvas, img: Bitmap, rect: RectF, radius: Float, color: Int, rainbow: Boolean) {
        if (radius <= 0.5f) return
        val pad = radius + 2
        val w = (rect.width() + pad * 2).roundToInt(); val h = (rect.height() + pad * 2).roundToInt()
        val grown = Bitmap.createBitmap(max(1, w), max(1, h), Bitmap.Config.ARGB_8888)
        val gc = Canvas(grown)
        val shape = img.extractAlpha()
        val solid = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.color = Color.WHITE }
        val steps = max(24, (radius / 1.5f).toInt())
        for (r in floatArrayOf(radius, radius * 0.66f, radius * 0.33f)) {
            for (i in 0 until steps) {
                val a = i.toDouble() / steps * 2 * Math.PI
                val x = pad + (cos(a) * r).toFloat(); val y = pad + (sin(a) * r).toFloat()
                gc.drawBitmap(shape, null, RectF(x, y, x + rect.width(), y + rect.height()), solid)
            }
        }
        gc.drawBitmap(shape, null, RectF(pad, pad, pad + rect.width(), pad + rect.height()), solid)
        val fill = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) }
        if (rainbow) fill.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(0xFFFF66B3.toInt(), 0xFFFFD94D.toInt(), 0xFF66F2B3.toInt(), 0xFF66B3FF.toInt(), 0xFFBF80FF.toInt()), null, Shader.TileMode.CLAMP)
        else fill.color = color
        gc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), fill)
        c.drawBitmap(grown, rect.left - pad, rect.top - pad, null)
    }

    /** The subject in the chosen look, its see-through shape kept. */
    fun applyLook(look: Look, img: Bitmap): Bitmap {
        if (look == Look.ORIGINAL) return img
        val w = img.width; val h = img.height
        val styled: Bitmap = when (look) {
            Look.CARTOON, Look.PENCIL -> {
                val flat = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                Canvas(flat).apply { drawColor(Color.WHITE); drawBitmap(img, 0f, 0f, null) }
                val px = IntArray(w * h); flat.getPixels(px, 0, w, 0, 0, w, h)
                val made = PixelArt.apply(px, w, h, if (look == Look.CARTOON) "comic" else "sketch")
                for (i in made.indices) made[i] = made[i] or (0xFF shl 24)
                Bitmap.createBitmap(made, w, h, Bitmap.Config.ARGB_8888)
            }
            else -> {
                val m = ColorMatrix()
                when (look) {
                    Look.POP -> { m.setSaturation(1.7f); m.postConcat(contrast(1.15f)) }
                    Look.NOIR -> { m.setSaturation(0f); m.postConcat(contrast(1.35f)) }
                    else -> {   // retro: warm, faded, a little flat
                        m.setSaturation(0.9f)
                        m.postConcat(ColorMatrix(floatArrayOf(1.08f, 0.05f, 0f, 0f, 12f, 0.02f, 1.0f, 0.02f, 0f, 6f, 0f, 0.05f, 0.82f, 0f, -4f, 0f, 0f, 0f, 1f, 0f)))
                        m.postConcat(contrast(0.95f))
                    }
                }
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                Canvas(out).drawBitmap(img, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(m) })
                return out
            }
        }
        // Put the original see-through shape back on the styled pixels.
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawBitmap(styled, 0f, 0f, null)
        c.drawBitmap(img, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        return out
    }

    private fun contrast(k: Float): ColorMatrix {
        val t = 128f * (1 - k)
        return ColorMatrix(floatArrayOf(k, 0f, 0f, 0f, t, 0f, k, 0f, 0f, t, 0f, 0f, k, 0f, t, 0f, 0f, 0f, 1f, 0f))
    }

    private fun drawBackdrop(c: Canvas, b: Backdrop, color: EdgeColor, r: RectF) {
        val fill = if (color == EdgeColor.RAINBOW) argb(EdgeColor.YELLOW) else argb(color)
        val path = Path()
        when (b) {
            Backdrop.CIRCLE -> path.addCircle(r.centerX(), r.centerY(), max(r.width(), r.height()) / 2, Path.Direction.CW)
            Backdrop.TILE -> { val rad = min(r.width(), r.height()) * 0.18f; path.addRoundRect(r, rad, rad, Path.Direction.CW) }
            Backdrop.BURST -> {
                val outer = max(r.width(), r.height()) * 0.56f; val inner = outer * 0.8f
                for (i in 0 until 32) {
                    val a = i / 32.0 * 2 * Math.PI - Math.PI / 2
                    val rad = if (i % 2 == 0) outer else inner
                    val x = r.centerX() + (cos(a) * rad).toFloat(); val y = r.centerY() + (sin(a) * rad).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }
            Backdrop.NONE -> return
        }
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = fill })
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = INK; style = Paint.Style.STROKE; strokeWidth = max(3f, r.width() * 0.012f) })
    }

    private fun drawSparkles(c: Canvas, r: RectF, side: Float) {
        val spots = listOf(Triple(0.02f, 0.06f, 0.16f), Triple(0.9f, 0.02f, 0.12f), Triple(0.95f, 0.7f, 0.14f), Triple(0.0f, 0.8f, 0.1f))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for ((x, y, s) in spots) {
            p.textSize = side * s
            val cx = r.left + r.width() * x; val cy = r.top + r.height() * y
            val fm = p.fontMetrics
            c.drawText("✨", cx - p.measureText("✨") / 2, cy - (fm.ascent + fm.descent) / 2, p)
        }
    }

    /** Bold, round sticker words with a thick dark edge — readable on any chat background. */
    private fun drawCaption(c: Canvas, text: String, under: RectF, height: Float, canvasWidth: Float) {
        val t = text.uppercase()
        val face = Typeface.create("sans-serif-black", Typeface.BOLD)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = height * 0.62f }
        while (p.textSize > 10 && p.measureText(t) > canvasWidth * 0.92f) p.textSize -= 2
        val x = (canvasWidth - p.measureText(t)) / 2
        val y = under.bottom - height * 0.35f - p.fontMetrics.ascent
        val edge = Paint(p).apply { style = Paint.Style.STROKE; strokeWidth = p.textSize * 0.18f; color = INK; strokeJoin = Paint.Join.ROUND }
        c.drawText(t, x, y, edge)
        c.drawText(t, x, y, Paint(p).apply { color = Color.WHITE })
    }

    /** PNG bytes (keeps the see-through background — a JPEG would put it on a white box). */
    fun png(b: Bitmap): ByteArray = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    /** A printable A4 sheet: 12 stickers of about 6 cm, 3 across; a short pack repeats to fill the page. */
    fun sheetPdf(stickers: List<Bitmap>): ByteArray? {
        if (stickers.isEmpty()) return null
        val cells = StickerLogic.sheet(stickers.size)
        val doc = PdfDocument()
        return try {
            val note = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 8f; color = Color.GRAY }
            val draw = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            cells.groupBy { it.page }.toSortedMap().forEach { (pageNo, list) ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNo + 1).create())
                val pc = page.canvas
                pc.drawText(com.handytools.app.I18n.t("Tenzy sticker sheet · print at 100% on sticker paper, then cut around the white edge"), 32f, 842f - 26f, note)
                for (cell in list) {
                    val s = stickers[cell.sticker]
                    val k = min(cell.size / max(1, s.width), cell.size / max(1, s.height))
                    val w = s.width * k; val h = s.height * k
                    val cx = cell.x + cell.size / 2; val cy = cell.y + cell.size / 2
                    pc.drawBitmap(s, null, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), draw)
                }
                doc.finishPage(page)
            }
            ByteArrayOutputStream().also { doc.writeTo(it) }.toByteArray()
        } catch (_: Throwable) { null } finally { doc.close() }
    }
}
