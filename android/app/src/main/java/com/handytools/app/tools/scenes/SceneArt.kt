package com.handytools.app.tools.scenes

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Draws a scene around a cut-out person: the backdrop and props behind, the person, then props and caption in front. */
object SceneArt {
    const val W = 1080
    const val H = 1350

    private fun emoji(c: Canvas, e: String, x: Float, y: Float, size: Float, rotate: Float = 0f) {
        if (!com.handytools.app.ui.OldEmoji.has(e)) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; textAlign = Paint.Align.CENTER }
        c.save(); c.rotate(rotate, x, y); c.drawText(e, x, y + size * 0.35f, p); c.restore()
    }

    private fun vgrad(c: Canvas, top: Int, bottom: Int, y0: Float = 0f, y1: Float = H.toFloat()) {
        c.drawRect(0f, y0, W.toFloat(), y1, Paint().apply { shader = LinearGradient(0f, y0, 0f, y1, top, bottom, Shader.TileMode.CLAMP) })
    }

    private fun stars(c: Canvas, r: Random, n: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        repeat(n) { p.alpha = 120 + r.nextInt(135); c.drawCircle(r.nextFloat() * W, r.nextFloat() * H * 0.8f, 1.5f + r.nextFloat() * 3f, p) }
    }

    /** The person as a cartoon: flat painted colours, an ink outline where the picture changes sharply, a white sticker edge. */
    fun cartoon(src: Bitmap): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h); src.getPixels(px, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x; val a = px[i] ushr 24
            if (a < 30) { out[i] = 0; continue }
            val l = Scenes.luma(px[i])
            val gx = if (x in 1 until w - 1) abs(Scenes.luma(px[i + 1]) - Scenes.luma(px[i - 1])) else 0
            val gy = if (y in 1 until h - 1) abs(Scenes.luma(px[i + w]) - Scenes.luma(px[i - w])) else 0
            out[i] = if (gx + gy > 70 && l < 200) (a shl 24) or 0x1A1A1A else Scenes.posterize(px[i])
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    /** A white edge around the cut-out, like a sticker, so the person reads clearly on any backdrop. */
    private fun stickerEdge(c: Canvas, person: Bitmap, dst: RectF) {
        val alpha = person.extractAlpha()
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; maskFilter = BlurMaskFilter(6f, BlurMaskFilter.Blur.SOLID) }
        for (k in 0 until 8) {
            val a = Math.toRadians(k * 45.0); val d = 7f
            c.drawBitmap(alpha, null, RectF(dst.left + (cos(a) * d).toFloat(), dst.top + (sin(a) * d).toFloat(), dst.right + (cos(a) * d).toFloat(), dst.bottom + (sin(a) * d).toFloat()), p)
        }
    }

    fun draw(scene: Scenes.Scene, person: Bitmap, cartoonLook: Boolean, seed: Int): Bitmap {
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val r = Random(seed)
        back(c, scene.id, r)
        val who = if (cartoonLook) cartoon(person) else person
        val box = Scenes.place(scene.spot, W, H, who.width, who.height)
        val dst = RectF(box[0].toFloat(), box[1].toFloat(), (box[0] + box[2]).toFloat(), (box[1] + box[3]).toFloat())
        c.save()
        c.rotate(scene.spot.tilt, dst.centerX(), dst.centerY())
        if (scene.id == "hero") { // a red cape streaming behind
            val cape = Path().apply { moveTo(dst.centerX() - dst.width() * 0.15f, dst.top + dst.height() * 0.3f); lineTo(dst.centerX() + dst.width() * 0.2f, dst.top + dst.height() * 0.3f)
                lineTo(dst.right + dst.width() * 0.5f, dst.bottom); lineTo(dst.left - dst.width() * 0.1f, dst.bottom + dst.height() * 0.05f); close() }
            c.drawPath(cape, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD32F2F.toInt() })
        }
        if (scene.id == "vampire") {
            val cape = Path().apply { moveTo(dst.centerX(), dst.top + dst.height() * 0.25f); lineTo(dst.right + dst.width() * 0.25f, dst.bottom); lineTo(dst.left - dst.width() * 0.25f, dst.bottom); close() }
            c.drawPath(cape, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2A0A12.toInt() })
        }
        stickerEdge(c, who, dst)
        val tint = when (scene.id) {
            "zombie" -> android.graphics.PorterDuffColorFilter(0x5560C060, android.graphics.PorterDuff.Mode.SRC_ATOP)
            "wanted" -> android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f); postConcat(android.graphics.ColorMatrix(floatArrayOf(
                1f, 0f, 0f, 0f, 40f, 0f, 1f, 0f, 0f, 20f, 0f, 0f, 1f, 0f, -10f, 0f, 0f, 0f, 1f, 0f))) })
            else -> null
        }
        c.drawBitmap(who, null, dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { colorFilter = tint })
        c.restore()
        front(c, scene, dst, r)
        caption(c, com.handytools.app.I18n.t(scene.caption))
        return out
    }

    private fun back(c: Canvas, id: String, r: Random) {
        val w = W.toFloat(); val h = H.toFloat()
        when (id) {
            "toilet" -> { c.drawColor(0xFFE3F2FD.toInt()); val p = Paint().apply { color = 0xFFBBDEFB.toInt(); strokeWidth = 4f }
                var x = 0f; while (x < w) { c.drawLine(x, 0f, x, h * 0.7f, p); x += 90f }; var y = 0f; while (y < h * 0.7f) { c.drawLine(0f, y, w, y, p); y += 90f }
                c.drawRect(0f, h * 0.7f, w, h, Paint().apply { color = 0xFF90A4AE.toInt() }) }
            "jail" -> { c.drawColor(0xFFB0BEC5.toInt()); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF607D8B.toInt(); strokeWidth = 3f; textSize = 30f }
                for (k in 0..6) { val y = h * 0.12f + k * 110f; c.drawLine(w * 0.05f, y, w * 0.2f, y, p); c.drawText("${7 - k}'", w * 0.06f, y - 8f, p) } }
            "bull" -> { vgrad(c, 0xFF81D4FA.toInt(), 0xFFFFE0B2.toInt(), 0f, h * 0.6f); vgrad(c, 0xFFD7A86E.toInt(), 0xFFB07A3E.toInt(), h * 0.6f, h) }
            "wanted" -> { c.drawColor(0xFF6D4C41.toInt()); c.drawRect(w * 0.08f, h * 0.06f, w * 0.92f, h * 0.94f, Paint().apply { color = 0xFFF3E0B5.toInt() })
                val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3E2723.toInt(); textSize = 150f; typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD); textAlign = Paint.Align.CENTER }
                c.drawText(com.handytools.app.I18n.t("WANTED"), w / 2, h * 0.19f, t)
                c.drawRect(w * 0.22f, h * 0.22f, w * 0.78f, h * 0.76f, Paint().apply { color = 0xFFE8D19F.toInt() }) }
            "pilot" -> { vgrad(c, 0xFF1E88E5.toInt(), 0xFFBBDEFB.toInt(), 0f, h * 0.62f); emoji(c, "☁️", w * 0.2f, h * 0.18f, 160f); emoji(c, "☁️", w * 0.78f, h * 0.3f, 120f)
                c.drawRect(0f, h * 0.62f, w, h, Paint().apply { color = 0xFF263238.toInt() }) }
            "fire" -> { c.drawColor(0xFFFFCC80.toInt()); c.drawRect(0f, h * 0.75f, w, h, Paint().apply { color = 0xFF8D6E63.toInt() }) }
            "shark" -> { vgrad(c, 0xFF4FC3F7.toInt(), 0xFF01579B.toInt()); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55FFFFFF; style = Paint.Style.STROKE; strokeWidth = 6f }
                for (k in 0..5) { val y = h * 0.1f + k * 90f; val path = Path(); path.moveTo(0f, y); var x = 0f; while (x < w) { path.quadTo(x + 45f, y - 25f, x + 90f, y); x += 90f }; c.drawPath(path, p) }
                emoji(c, "🦈", w * 0.72f, h * 0.78f, 420f, -10f) }
            "dino" -> { vgrad(c, 0xFFA5D6A7.toInt(), 0xFF1B5E20.toInt()); emoji(c, "🌴", w * 0.1f, h * 0.5f, 260f); emoji(c, "🌴", w * 0.92f, h * 0.45f, 220f)
                emoji(c, "🦖", w * 0.72f, h * 0.66f, 520f) }
            "hero" -> { vgrad(c, 0xFF0D47A1.toInt(), 0xFF64B5F6.toInt()); val p = Paint().apply { color = 0xFF263238.toInt() }
                var x = 0f; while (x < w) { val bh = h * (0.18f + r.nextFloat() * 0.25f); c.drawRect(x, h - bh, x + 110f, h, p)
                    val win = Paint().apply { color = 0xFFFFF176.toInt() }; var wy = h - bh + 20f; while (wy < h - 20f) { if (r.nextBoolean()) c.drawRect(x + 20f, wy, x + 40f, wy + 20f, win); if (r.nextBoolean()) c.drawRect(x + 70f, wy, x + 90f, wy + 20f, win); wy += 45f }
                    x += 120f } }
            "space" -> { c.drawColor(0xFF070620.toInt()); stars(c, r, 160); emoji(c, "🌕", w * 0.8f, h * 0.18f, 280f); emoji(c, "🪐", w * 0.15f, h * 0.65f, 200f); emoji(c, "🚀", w * 0.18f, h * 0.2f, 180f, 30f) }
            "dinner" -> { vgrad(c, 0xFF3E2723.toInt(), 0xFF1B0F0B.toInt()); c.drawCircle(w / 2, h * 0.4f, w * 0.6f, Paint().apply { shader = RadialGradient(w / 2, h * 0.4f, w * 0.6f, 0x66FFB74D, 0x00000000, Shader.TileMode.CLAMP) }) }
            "paris" -> { vgrad(c, 0xFFFFCDD2.toInt(), 0xFFFFF3E0.toInt()); emoji(c, "🗼", w * 0.72f, h * 0.45f, 700f) }
            "proposal" -> { vgrad(c, 0xFFF8BBD0.toInt(), 0xFFFCE4EC.toInt()); repeat(10) { emoji(c, "💗", r.nextFloat() * w, r.nextFloat() * h * 0.5f, 60f + r.nextFloat() * 60f) } }
            "haunted" -> { vgrad(c, 0xFF1A0033.toInt(), 0xFF4A148C.toInt()); emoji(c, "🌕", w * 0.8f, h * 0.15f, 200f); emoji(c, "🏚️", w * 0.75f, h * 0.55f, 420f) }
            "zombie" -> { vgrad(c, 0xFF0B1A0F.toInt(), 0xFF263238.toInt()); emoji(c, "🌕", w * 0.2f, h * 0.15f, 220f); emoji(c, "🪦", w * 0.15f, h * 0.88f, 200f); emoji(c, "🪦", w * 0.86f, h * 0.86f, 240f) }
            "vampire" -> { vgrad(c, 0xFF311B92.toInt(), 0xFF120024.toInt()); emoji(c, "🌕", w * 0.78f, h * 0.15f, 220f); emoji(c, "🏰", w * 0.2f, h * 0.5f, 360f) }
            "carpet" -> { c.drawColor(0xFF212121.toInt()); val floor = Path().apply { moveTo(w * 0.3f, h * 0.55f); lineTo(w * 0.7f, h * 0.55f); lineTo(w, h); lineTo(0f, h); close() }
                c.drawPath(floor, Paint().apply { color = 0xFFC62828.toInt() })
                repeat(14) { val x = r.nextFloat() * w; val y = r.nextFloat() * h * 0.5f; c.drawCircle(x, y, 60f, Paint().apply { shader = RadialGradient(x, y, 60f, Color.WHITE, 0x00FFFFFF, Shader.TileMode.CLAMP) }) } }
            "rock" -> { c.drawColor(0xFF0D0D0D.toInt()); listOf(0xFFE91E63, 0xFF2196F3, 0xFFFFEB3B).forEachIndexed { k, col ->
                val beam = Path().apply { moveTo(w * (0.2f + k * 0.3f), 0f); lineTo(w * (0.05f + k * 0.35f), h); lineTo(w * (0.35f + k * 0.3f), h); close() }
                c.drawPath(beam, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col.toInt(); alpha = 70 }) }
                c.drawRect(0f, h * 0.9f, w, h, Paint().apply { color = 0xFF424242.toInt() }) }
            "lottery" -> { vgrad(c, 0xFFFFF59D.toInt(), 0xFFFFB300.toInt()) }
            "island" -> { vgrad(c, 0xFF81D4FA.toInt(), 0xFF0288D1.toInt()); c.drawOval(RectF(w * 0.1f, h * 0.6f, w * 0.9f, h * 0.82f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE082.toInt() })
                emoji(c, "🌴", w * 0.75f, h * 0.5f, 380f); emoji(c, "☀️", w * 0.15f, h * 0.12f, 200f) }
            else -> c.drawColor(0xFF7C3AED.toInt())
        }
    }

    private fun front(c: Canvas, s: Scenes.Scene, d: RectF, r: Random) {
        val w = W.toFloat(); val h = H.toFloat()
        when (s.id) {
            "toilet" -> { emoji(c, "🚽", d.centerX(), d.bottom - d.height() * 0.05f, d.width() * 0.9f); emoji(c, "📰", d.centerX() + d.width() * 0.15f, d.centerY(), d.width() * 0.45f, -12f) }
            "jail" -> { val bar = Paint().apply { color = 0xFF37474F.toInt() }; var x = 40f; while (x < w) { c.drawRect(x, 0f, x + 26f, h, bar); x += 150f }
                c.drawRect(d.centerX() - 200f, d.bottom - 260f, d.centerX() + 200f, d.bottom - 140f, Paint().apply { color = 0xFF111111.toInt() }) }
            "bull" -> { emoji(c, "🐂", w * 0.74f, h * 0.78f, 520f); emoji(c, "💨", w * 0.98f, h * 0.88f, 200f) }
            "wanted" -> { val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3E2723.toInt(); textSize = 72f; typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD); textAlign = Paint.Align.CENTER }
                c.drawText(com.handytools.app.I18n.t("$5,000 REWARD"), w / 2, h * 0.84f, t) }
            "pilot" -> { val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF37474F.toInt() }; c.drawRect(0f, h * 0.8f, w, h, dash)
                val dial = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF90CAF9.toInt(); style = Paint.Style.STROKE; strokeWidth = 8f }
                for (k in 0..4) c.drawCircle(w * (0.12f + k * 0.19f), h * 0.9f, 60f, dial); emoji(c, "🧢", d.centerX(), d.top + d.height() * 0.06f, d.width() * 0.5f) }
            "fire" -> { repeat(12) { emoji(c, "🔥", r.nextFloat() * w, h * (0.55f + r.nextFloat() * 0.4f), 160f + r.nextFloat() * 120f) }; emoji(c, "☕", d.right - d.width() * 0.1f, d.centerY(), d.width() * 0.3f) }
            "shark" -> emoji(c, "🫧", d.right, d.top, 140f)
            "dino" -> emoji(c, "💨", d.right + 80f, d.bottom - 60f, 180f)
            "dinner" -> { c.drawRect(0f, h * 0.78f, w, h, Paint().apply { color = 0xFF5D4037.toInt() }); emoji(c, "🕯️", w * 0.2f, h * 0.76f, 180f); emoji(c, "🍷", w * 0.8f, h * 0.78f, 170f); emoji(c, "🌹", w * 0.5f, h * 0.86f, 150f) }
            "paris" -> { emoji(c, "💐", d.right, d.centerY() + d.height() * 0.1f, d.width() * 0.4f); repeat(6) { emoji(c, "❤️", r.nextFloat() * w, r.nextFloat() * h * 0.4f, 70f) } }
            "proposal" -> emoji(c, "💍", d.right + 40f, d.centerY(), 220f)
            "haunted" -> { emoji(c, "👻", d.right + 60f, d.top + 80f, 260f, 10f); emoji(c, "🦇", w * 0.2f, h * 0.2f, 140f); emoji(c, "🦇", w * 0.4f, h * 0.12f, 100f) }
            "zombie" -> emoji(c, "🧟", w * 0.85f, h * 0.6f, 240f)
            "vampire" -> { emoji(c, "🦇", w * 0.15f, h * 0.15f, 140f); emoji(c, "🦇", w * 0.85f, h * 0.35f, 120f) }
            "carpet" -> { emoji(c, "📸", w * 0.12f, h * 0.7f, 180f, -15f); emoji(c, "📸", w * 0.88f, h * 0.72f, 180f, 15f); emoji(c, "⭐", w * 0.5f, h * 0.08f, 140f) }
            "rock" -> { emoji(c, "🎸", d.centerX(), d.centerY() + d.height() * 0.15f, d.width() * 0.7f, -25f); emoji(c, "🎤", w * 0.88f, h * 0.7f, 160f) }
            "lottery" -> { repeat(18) { emoji(c, "💵", r.nextFloat() * w, r.nextFloat() * h * 0.85f, 90f + r.nextFloat() * 60f, r.nextFloat() * 60f - 30f) }; emoji(c, "🎉", w * 0.12f, h * 0.15f, 180f); emoji(c, "🎉", w * 0.88f, h * 0.15f, 180f) }
            "island" -> emoji(c, "👋", d.right + 20f, d.top + 40f, 140f)
        }
    }

    private fun caption(c: Canvas, text: String) {
        if (text.isBlank()) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 76f; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER; color = Color.WHITE }
        while (p.measureText(text) > W * 0.9f && p.textSize > 30f) p.textSize -= 4f
        val y = H - 60f
        val stroke = Paint(p).apply { style = Paint.Style.STROKE; strokeWidth = 12f; color = 0xFF111111.toInt(); strokeJoin = Paint.Join.ROUND }
        c.drawText(text, W / 2f, y, stroke); c.drawText(text, W / 2f, y, p)
    }

    /** The cut-out trimmed to the person, at most [maxSide] tall, so a scene draws fast. */
    fun trim(cut: Bitmap, maxSide: Int = 900): Bitmap? {
        val w = cut.width; val h = cut.height
        val px = IntArray(w * h); cut.getPixels(px, 0, w, 0, 0, w, h)
        val b = Scenes.alphaBounds(IntArray(px.size) { px[it] ushr 24 }, w, h) ?: return null
        val t = Bitmap.createBitmap(cut, b[0], b[1], b[2], b[3])
        val k = min(1f, maxSide.toFloat() / maxOf(t.width, t.height))
        return if (k < 1f) Bitmap.createScaledBitmap(t, (t.width * k).toInt().coerceAtLeast(1), (t.height * k).toInt().coerceAtLeast(1), true) else t
    }
}
