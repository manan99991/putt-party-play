package com.handytools.app.tools.sticker

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.handytools.app.tools.sticker.StickerLogic.Motion
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Animated stickers (the iPhone's StickerMotion): the finished still sticker moves on a see-through square — a hop, a
 * jelly wobble, a pop with a burst, a heartbeat with hearts floating up, a laughing shake, a flip, a float with
 * twinkles, a confetti party, a disco colour spin. Every move is a seamless loop, drawn on the phone, saved as a
 * looping GIF with a see-through background (what every chat app and the gallery play).
 */
object StickerMotion {
    /** One loop of the move on a [side]-pixel square. */
    fun frames(sticker: Bitmap, motion: Motion, side: Int = StickerLogic.CANVAS, count: Int = StickerLogic.FRAMES): List<Bitmap> {
        if (sticker.width <= 0 || sticker.height <= 0 || count <= 0) return emptyList()
        val s = side.toFloat()
        val hops = StickerLogic.hops(motion)
        val box = s * StickerLogic.box(motion).toFloat()
        val k = box / max(sticker.width, sticker.height)
        val w = sticker.width * k; val h = sticker.height * k
        val base = if (hops) s * 0.93f else s / 2 + h / 2
        val disco = if (motion == Motion.DISCO) (0 until count).map { hue(sticker, it.toFloat() / count * 360f) } else emptyList()
        val confetti = if (motion == Motion.PARTY) StickerLogic.confetti(s.toDouble()) else emptyList()
        val hearts = if (motion == Motion.LOVE) StickerLogic.hearts(s.toDouble()) else emptyList()
        val draw = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        return (0 until count).map { i ->
            val p = i.toDouble() / count
            val m = StickerLogic.pose(motion, p)
            val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            if (hops) groundShadow(c, s, w, base, m.lift.toFloat())
            if (motion == Motion.PARTY) drawConfetti(c, confetti.filter { !it.front }, p, s)
            if (motion == Motion.LOVE) drawHearts(c, hearts.filter { !it.front }, p, s)
            if (motion == Motion.POP) burst(c, p.toFloat(), s / 2, base - h / 2, box * 0.58f)
            c.save()
            c.translate(s / 2 + (m.dx * s).toFloat(), base - (m.lift * s).toFloat())
            if (hops) c.scale(m.sx.toFloat(), m.sy.toFloat())
            c.translate(0f, -h / 2)
            c.rotate(Math.toDegrees(m.angle).toFloat())
            if (m.skew != 0.0) c.concat(Matrix().apply { setSkew(m.skew.toFloat(), 0f) })
            if (!hops) c.scale(m.sx.toFloat(), m.sy.toFloat())
            val art = if (motion == Motion.DISCO) disco[i % disco.size] else sticker
            c.drawBitmap(art, null, RectF(-w / 2, -h / 2, w / 2, h / 2), draw)
            c.restore()
            if (motion == Motion.PARTY) drawConfetti(c, confetti.filter { it.front }, p, s)
            if (motion == Motion.LOVE) drawHearts(c, hearts.filter { it.front }, p, s)
            if (motion == Motion.FLOAT) twinkles(c, p, s, RectF((s - w) / 2, base - h, (s + w) / 2, base))
            if (motion == Motion.LOL) laughs(c, p, s)
            out
        }
    }

    private fun groundShadow(c: Canvas, side: Float, width: Float, base: Float, lift: Float) {
        val k = max(0.35f, 1 - lift * 3.2f)
        val w = width * 0.62f * k; val h = side * 0.035f * k
        c.drawOval(RectF(side / 2 - w / 2, base - h / 2, side / 2 + w / 2, base + h / 2), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb((255 * 0.16f * k).toInt(), 0, 0, 0) })
    }

    /** Pop: eight short rays fly out as it lands. */
    private fun burst(c: Canvas, p: Float, cx: Float, cy: Float, r: Float) {
        if (p <= 0.04f || p >= 0.34f) return
        val t = (p - 0.04f) / 0.30f
        val colors = intArrayOf(0xFFFFCC00.toInt(), 0xFFFF2D55.toInt(), 0xFF30B0C7.toInt(), 0xFFFF9500.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = max(1f, r * 0.06f * (1 - t)) }
        for (k in 0 until 8) {
            val a = k / 8.0 * Math.PI * 2 + Math.PI / 8
            val r0 = r * (0.7f + 0.2f * t); val r1 = r * (0.82f + 0.25f * t)
            paint.color = colors[k % colors.size]; paint.alpha = (255 * (1 - t * 0.6f)).toInt()
            c.drawLine(cx + (cos(a) * r0).toFloat(), cy + (sin(a) * r0).toFloat(), cx + (cos(a) * r1).toFloat(), cy + (sin(a) * r1).toFloat(), paint)
        }
    }

    private fun twinkles(c: Canvas, p: Double, side: Float, r: RectF) {
        val spots = listOf(doubleArrayOf(-0.06, 0.12, 0.09, 0.0), doubleArrayOf(1.04, 0.05, 0.07, 0.33), doubleArrayOf(1.08, 0.62, 0.08, 0.66),
            doubleArrayOf(-0.08, 0.74, 0.06, 0.5), doubleArrayOf(0.5, -0.1, 0.06, 0.17), doubleArrayOf(0.86, 1.02, 0.05, 0.83))
        for (sp in spots) {
            val v = max(0.0, sin(Math.PI * 2 * (p + sp[3])))
            if (v <= 0.02) continue
            val size = (side * sp[2] * (0.4 + 0.6 * v)).toFloat()
            val cx = r.left + r.width() * sp[0].toFloat(); val cy = r.top + r.height() * sp[1].toFloat()
            val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb((230 * v).toInt(), 255, 217, 102); maskFilter = BlurMaskFilter(max(1f, size * 0.4f), BlurMaskFilter.Blur.NORMAL) }
            c.drawPath(star(cx, cy, size * 1.2f), glow)
            c.drawPath(star(cx, cy, size), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb((255 * v).toInt(), 255, 242, 191) })
        }
    }

    private fun star(cx: Float, cy: Float, size: Float): Path {
        val r = size / 2; val w = size * 0.14f
        return Path().apply {
            moveTo(cx, cy - r)
            quadTo(cx + w, cy - w, cx + r, cy); quadTo(cx + w, cy + w, cx, cy + r)
            quadTo(cx - w, cy + w, cx - r, cy); quadTo(cx - w, cy - w, cx, cy - r); close()
        }
    }

    /** LOL: "HA" bubbles pop up on either side while it laughs. */
    private fun laughs(c: Canvas, p: Double, side: Float) {
        val spots = listOf(doubleArrayOf(0.13, 0.16, 0.02, -0.25), doubleArrayOf(0.82, 0.12, 0.16, 0.2), doubleArrayOf(0.86, 0.42, 0.3, 0.15))
        val face = Typeface.create("sans-serif-black", Typeface.BOLD)
        for (sp in spots) {
            val t = (p - sp[2]) / 0.32
            if (t <= 0 || t >= 1) continue
            val sc = (if (t < 0.25) t / 0.25 * 1.15 else 1.15 - 0.15 * min(1.0, (t - 0.25) / 0.2)).toFloat()
            val alpha = if (t > 0.8) (1 - t) / 0.2 else 1.0
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = side * 0.1f; color = 0xFFFFD61A.toInt(); this.alpha = (255 * alpha).toInt() }
            val edge = Paint(fill).apply { style = Paint.Style.STROKE; strokeWidth = side * 0.018f; color = 0xFF141414.toInt(); this.alpha = (255 * alpha).toInt(); strokeJoin = Paint.Join.ROUND }
            val tw = fill.measureText("HA")
            c.save()
            c.translate(side * sp[0].toFloat(), (side * sp[1] - t * side * 0.04).toFloat())
            c.rotate(Math.toDegrees(sp[3]).toFloat())
            c.scale(sc, sc)
            val y = -(fill.fontMetrics.ascent + fill.fontMetrics.descent) / 2
            c.drawText("HA", -tw / 2, y, edge); c.drawText("HA", -tw / 2, y, fill)
            c.restore()
        }
    }

    private fun drawConfetti(c: Canvas, pieces: List<StickerLogic.Confetto>, p: Double, side: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (cf in pieces) {
            val y = StickerLogic.confettoY(cf, p, side.toDouble()).toFloat()
            val x = (cf.x * side + sin((p * 2 + cf.sway) * Math.PI * 2) * side * 0.02).toFloat()
            c.save()
            c.translate(x, y)
            c.rotate(Math.toDegrees(p * cf.spin * Math.PI * 2 + cf.sway * 6).toFloat())
            c.scale(1f, max(0.2f, abs(cos((p * 2 + cf.phase) * Math.PI * 2)).toFloat()))
            paint.color = cf.color.toInt()
            val w = cf.w.toFloat()
            c.drawRect(-w / 2, -w * 0.3f, w / 2, w * 0.3f, paint)
            c.restore()
        }
    }

    private fun drawHearts(c: Canvas, hearts: List<StickerLogic.Heart>, p: Double, side: Float) {
        for (h in hearts) {
            val t = (p + h.phase) % 1.0
            val y = (side * (0.95 - 0.85 * t)).toFloat()
            val x = (side * h.x + sin((t * 2 + h.sway) * Math.PI * 2) * side * 0.025).toFloat()
            val a = if (t < 0.15) t / 0.15 else if (t > 0.75) (1 - t) / 0.25 else 1.0
            val s = (h.size * (0.7 + 0.3 * min(1.0, t * 3))).toFloat()
            c.drawPath(heart(x, y, s), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = h.color.toInt(); alpha = (255 * a).toInt() })
        }
    }

    private fun heart(cx: Float, cy: Float, s: Float): Path {
        val w = s; val h = s * 0.92f; val top = cy - h * 0.32f
        return Path().apply {
            moveTo(cx, cy + h * 0.5f)
            cubicTo(cx - w * 0.12f, cy + h * 0.3f, cx - w / 2, cy + h * 0.1f, cx - w / 2, top)
            arcTo(RectF(cx - w / 2, top - w / 4, cx, top + w / 4), 180f, 180f, false)
            arcTo(RectF(cx, top - w / 4, cx + w / 2, top + w / 4), 180f, 180f, false)
            cubicTo(cx + w / 2, cy + h * 0.1f, cx + w * 0.12f, cy + h * 0.3f, cx, cy + h * 0.5f)
            close()
        }
    }

    /** The whole sticker's colours turned [degrees] round the colour wheel (Disco). */
    fun hue(src: Bitmap, degrees: Float): Bitmap {
        val a = Math.toRadians(degrees.toDouble())
        val cosA = cos(a).toFloat(); val sinA = sin(a).toFloat()
        val lr = 0.213f; val lg = 0.715f; val lb = 0.072f
        val m = ColorMatrix(floatArrayOf(
            lr + cosA * (1 - lr) + sinA * (-lr), lg + cosA * (-lg) + sinA * (-lg), lb + cosA * (-lb) + sinA * (1 - lb), 0f, 0f,
            lr + cosA * (-lr) + sinA * 0.143f, lg + cosA * (1 - lg) + sinA * 0.140f, lb + cosA * (-lb) + sinA * (-0.283f), 0f, 0f,
            lr + cosA * (-lr) + sinA * (-(1 - lr)), lg + cosA * (-lg) + sinA * lg, lb + cosA * (1 - lb) + sinA * lb, 0f, 0f,
            0f, 0f, 0f, 1f, 0f))
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(m) })
        return out
    }

    /** A looping GIF with a see-through background (its edge is hard: GIFs have no half-see-through). */
    fun gif(frames: List<Bitmap>): ByteArray? = if (frames.isEmpty()) null else
        runCatching { com.handytools.app.tools.gifmaker.GifEncoder.encodeClear(frames, StickerLogic.DELAY_CS) }.getOrNull()
}
