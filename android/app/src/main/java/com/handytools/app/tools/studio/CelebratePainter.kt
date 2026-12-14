package com.handytools.app.tools.studio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.handytools.app.tools.studio.CelebrateThemes.Layer
import com.handytools.app.tools.studio.CelebrateThemes.loop
import com.handytools.app.tools.studio.CelebrateThemes.r
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Draws a celebration's decorations for any moment of a video: the iPhone's Celebrate.Painter, layer for layer and
 * number for number (same particles, same motion, same colours). Deterministic: time t always looks the same, so the
 * preview and the saved video match. Transparent everywhere there is no decoration.
 */
class CelebratePainter(theme: CelebrateThemes.Theme, w: Int, h: Int, private val amount: Double = 1.0) {
    val layers: List<Layer> = theme.layers.sortedBy { it.depth }
    val width = max(2, w)
    val height = max(2, h)
    private val W = width.toFloat()
    private val H = height.toFloat()
    private val u = min(W, H)
    private val sprites = HashMap<String, Bitmap>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val add = PorterDuffXfermode(PorterDuff.Mode.ADD)
    private val screen = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    val hasLight: Boolean get() = layers.any { it.isLight }

    /**
     * The decorations at [t] seconds into [into] (cleared first). [light] picks the half: true the light (it
     * brightens the video), false the rest (it sits on top), null everything.
     */
    fun draw(into: Bitmap, t: Double, light: Boolean? = null) {
        into.eraseColor(Color.TRANSPARENT)
        val c = Canvas(into)
        if (into.width != width || into.height != height) c.scale(into.width / W, into.height / H)
        for (l in layers) if (light == null || l.isLight == light) layer(l, t, c)
    }

    fun image(t: Double, light: Boolean? = null): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { draw(it, t, light) }

    private fun count(n: Double) = max(1, (n * amount).roundToInt())
    private fun argb(hex: Int, a: Float = 1f) = Color.argb((a.coerceIn(0f, 1f) * 255).roundToInt(), (hex shr 16) and 255, (hex shr 8) and 255, hex and 255)

    private fun layer(l: Layer, t: Double, c: Canvas) {
        when (l) {
            is Layer.Snow -> snow(t, c)
            is Layer.Confetti -> confetti(t, l.p, c)
            is Layer.Sparkles -> sparkles(t, l.p, c)
            is Layer.Lights -> lights(t, l.p, c)
            is Layer.Fireworks -> fireworks(t, l.p, c)
            is Layer.Fall -> fall(t, l.e, c)
            is Layer.Rise -> rise(t, l.e, c)
            is Layer.Fly -> fly(t, l.e, c)
            is Layer.Corners -> corners(t, l.e, c)
            is Layer.Diyas -> diyas(t, c)
            is Layer.Powder -> powder(t, l.p, c)
            is Layer.Bubbles -> bubbles(t, c)
            is Layer.Stars -> stars(t, c)
            is Layer.Glow -> glow(t, l.c, c)
            is Layer.Bokeh -> bokeh(t, l.p, c)
            is Layer.Embers -> embers(t, l.c, c)
            is Layer.Rays -> rays(t, l.c, c)
            is Layer.Sleigh -> sleigh(t, c)
        }
    }

    // Sprites, drawn once and reused every frame.

    private fun radial(key: String, d: Int, colors: IntArray, stops: FloatArray): Bitmap = sprites.getOrPut(key) {
        val b = Bitmap.createBitmap(d, d, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(d / 2f, d / 2f, d / 2f, colors, stops, Shader.TileMode.CLAMP)
        Canvas(b).drawRect(0f, 0f, d.toFloat(), d.toFloat(), p)
        b
    }

    /** A soft round light: white in the middle fading to nothing. */
    private fun dot() = radial("dot", 64, intArrayOf(Color.WHITE, Color.argb(140, 255, 255, 255), Color.TRANSPARENT), floatArrayOf(0f, 0.35f, 1f))

    /** A lens's out-of-focus light: a soft disc with a slightly brighter rim. */
    private fun disc() = radial("disc", 96, intArrayOf(Color.argb(128, 255, 255, 255), Color.argb(158, 255, 255, 255), Color.argb(217, 255, 255, 255), Color.TRANSPARENT),
        floatArrayOf(0f, 0.7f, 0.88f, 1f))

    /** An emoji as a picture (the phone's own emoji font). */
    private fun glyph(e: String): Bitmap = sprites.getOrPut("g:$e") {
        val side = 160
        val b = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = side * 0.8f; textAlign = Paint.Align.CENTER }
        val fm = p.fontMetrics
        // An older phone's emoji font may not have a newer emoji (🪈 is from 2022): a sparkle instead of an empty box.
        val shown = if (p.hasGlyph(e)) e else "✨"
        Canvas(b).drawText(shown, side / 2f, side / 2f - (fm.ascent + fm.descent) / 2f, p)
        b
    }

    /** A sprite centred on (x, y), [s] across, turned [angle] radians and stretched; tinted to [tint] when given. */
    private fun put(img: Bitmap, c: Canvas, x: Float, y: Float, s: Float, angle: Float = 0f, sx: Float = 1f, sy: Float = 1f,
                    alpha: Float = 1f, tint: Int? = null, mode: PorterDuffXfermode? = null) {
        if (s <= 0.5f || alpha <= 0.01f) return
        c.save()
        c.translate(x, y)
        if (angle != 0f) c.rotate(Math.toDegrees(angle.toDouble()).toFloat())
        if (sx != 1f || sy != 1f) c.scale(sx, sy)
        paint.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
        paint.colorFilter = tint?.let { PorterDuffColorFilter(it or (0xFF shl 24), PorterDuff.Mode.SRC_IN) }
        paint.xfermode = mode
        c.drawBitmap(img, null, RectF(-s / 2, -s / 2, s / 2, s / 2), paint)
        paint.colorFilter = null; paint.xfermode = null; paint.alpha = 255
        c.restore()
    }

    // Layers

    /** Snow with depth: tiny slow flakes far away, a few big soft out-of-focus ones right in front of the lens. */
    private fun snow(t: Double, c: Canvas) {
        for (i in 0 until count(110.0)) {
            val z = r(i, 1)
            val near = z > 0.9f
            val s = if (near) u * (0.045f + 0.05f * r(i, 7)) else u * (0.006f + 0.024f * z * z)
            val y = loop(r(i, 2), 0.035f + 0.12f * z, t, 1.15f) * H - H * 0.07f
            val x = loop(r(i, 3), 0.008f + 0.012f * z, t, 1.1f) * W - W * 0.05f +
                sin(t.toFloat() * (0.5f + r(i, 4)) + r(i, 5) * 6) * u * (0.02f + 0.05f * z)
            put(dot(), c, x, y, s, alpha = if (near) 0.32f else 0.4f + 0.55f * z)
        }
    }

    private fun confetti(t: Double, p: List<Int>, c: Canvas) {
        val tf = t.toFloat()
        for (i in 0 until count(70.0)) {
            val y = loop(r(i, 11), 0.16f + 0.12f * r(i, 12), t, 1.2f) * H - H * 0.1f
            val x = r(i, 13) * W + sin(tf * 1.6f + r(i, 14) * 6) * u * 0.04f
            val spin = tf * (2 + 3 * r(i, 15)) + r(i, 16) * 6
            val flip = cos(tf * (4 + 4 * r(i, 17)) + r(i, 18) * 6)
            val w = u * 0.022f; val h = u * 0.011f
            c.save(); c.translate(x, y); c.rotate(Math.toDegrees(spin.toDouble()).toFloat()); c.scale(max(0.08f, abs(flip)), 1f)
            fill.color = argb(p[i % max(1, p.size)], 0.95f)
            if (i % 3 == 0) c.drawOval(-h, -h, h, h, fill) else c.drawRect(-w / 2, -h / 2, w / 2, h / 2, fill)
            c.restore()
        }
    }

    private fun sparkles(t: Double, p: List<Int>, c: Canvas) {
        val star = Path()
        for (i in 0 until count(26.0)) {
            val period = 1.3 + 1.4 * r(i, 21)
            val phase = r(i, 22) * period
            val cycle = floor((t + phase) / period).toInt()
            val f = ((t + phase) / period - cycle).toFloat()
            val b = sin(f * PI.toFloat()).pow(2)
            val px = r(i * 31 + cycle, 23) * W; val py = r(i * 31 + cycle, 24) * H
            val s = u * (0.02f + 0.035f * r(i, 25)) * b
            put(dot(), c, px, py, s * 1.6f, alpha = 0.7f * b, tint = p[i % max(1, p.size)])
            if (s <= 0.5f) continue
            c.save(); c.translate(px, py); c.rotate(Math.toDegrees(t * 0.8).toFloat())
            fill.color = Color.argb((0.95f * b * 255).roundToInt().coerceIn(0, 255), 255, 255, 255)
            for (k in 0 until 2) {
                c.save(); c.rotate(k * 90f)
                star.reset(); star.moveTo(0f, -s); star.lineTo(s * 0.12f, 0f); star.lineTo(0f, s); star.lineTo(-s * 0.12f, 0f); star.close()
                c.drawPath(star, fill)
                c.restore()
            }
            c.restore()
        }
    }

    private fun lights(t: Double, p: List<Int>, c: Canvas) {
        val top = H * 0.035f; val sag = H * 0.045f
        fun wireY(x: Float) = top + sag * abs(sin(PI.toFloat() * x / (W / 2)))
        val wire = Path(); wire.moveTo(0f, wireY(0f))
        var x = 0f
        while (x <= W) { wire.lineTo(x, wireY(x)); x += W / 60 }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(230, 20, 51, 26); strokeWidth = max(1.5f, u * 0.004f) }
        c.drawPath(wire, stroke)
        val n = 14
        for (i in 0 until n) {
            val bx = W * (i + 0.5f) / n
            val by = wireY(bx) + u * 0.016f
            val col = p[i % max(1, p.size)]
            val tw = 0.55f + 0.45f * sin(t.toFloat() * 2.6f + i * 1.9f)
            put(dot(), c, bx, by + u * 0.01f, u * 0.11f * tw, alpha = 0.75f * tw, tint = col)
            fill.color = argb(col); c.drawOval(bx - u * 0.009f, by - u * 0.004f, bx + u * 0.009f, by + u * 0.024f, fill)
            fill.color = Color.argb((0.6f * tw * 255).roundToInt().coerceIn(0, 255), 255, 255, 255)
            c.drawOval(bx - u * 0.004f, by + u * 0.002f, bx + u * 0.002f, by + u * 0.012f, fill)
            fill.color = Color.rgb(38, 38, 38); c.drawRect(bx - u * 0.006f, by - u * 0.012f, bx + u * 0.006f, by - u * 0.003f, fill)
        }
    }

    /**
     * Real fireworks: a rocket climbs with a sparking tail, bursts with a flash that lights the sky, and its stars fly
     * out, slow in the air, fall and fade (white-hot first, then their colour, crackling as they die). Three kinds: a
     * full peony, a golden willow that weeps long trails, and a ring.
     */
    private fun fireworks(t: Double, p: List<Int>, c: Canvas) {
        val cycle = 2.7
        val slots = if (amount >= 1.3) 5 else if (amount >= 0.9) 4 else 3
        val gold = Color.rgb(255, 199, 89)
        val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; xfermode = add }
        for (k in 0 until slots) {
            val off = cycle * k / slots
            val b = floor((t + off) / cycle).toInt()
            val tau = (t + off - b * cycle).toFloat()
            val key = b * 13 + k
            val ax = W * (0.15f + 0.7f * r(key, 31)); val ay = H * (0.1f + 0.3f * r(key, 32))
            val launchX = ax + (r(key, 35) - 0.5f) * W * 0.18f
            val col = p[(r(key, 33) * p.size).toInt() % max(1, p.size)] or (0xFF shl 24)
            val kind = (r(key, 36) * 3).toInt()            // 0 peony · 1 willow · 2 ring
            val climb = 0.6f
            if (tau < climb) {
                val q = tau / climb; val e = 1 - (1 - q) * (1 - q)
                val hx = launchX + (ax - launchX) * e; val hy = H * 1.02f + (ay - H * 1.02f) * e
                for (i in 0 until 7) {
                    val back = i * u * 0.02f * (1.2f - q)
                    put(dot(), c, hx + (r(i, key) - 0.5f) * u * 0.01f, hy + back, u * (0.03f - i * 0.003f),
                        alpha = (1 - i / 7f) * 0.9f, tint = if (i == 0) Color.WHITE else gold, mode = add)
                }
                continue
            }
            val s = tau - climb
            val life = if (kind == 1) 1.95f else 1.45f
            if (s >= life) continue
            val fade = 1 - s / life
            put(dot(), c, ax, ay, u * 1.2f, alpha = 0.22f * fade * fade, tint = col, mode = add)
            if (s < 0.22f) put(dot(), c, ax, ay, u * 0.16f, alpha = 1 - s / 0.22f, tint = Color.WHITE, mode = add)
            val n = if (kind == 2) 44 else 70
            val speed = u * (0.5f + 0.2f * r(key, 34))
            val drag = if (kind == 1) 1.1f else 2.3f
            val g = u * (if (kind == 1) 0.26f else 0.17f)
            fun atX(a: Float, v: Float, tt: Float) = ax + cos(a) * v * (1 - exp(-drag * tt)) / drag
            fun atY(a: Float, v: Float, tt: Float) = ay + sin(a) * v * (1 - exp(-drag * tt)) / drag + 0.5f * g * tt * tt
            val trail = if (kind == 1) 0.55f else 0.2f
            val path = Path()
            val hx = FloatArray(n); val hy = FloatArray(n)
            for (j in 0 until n) {
                val a = j.toFloat() / n * 2 * PI.toFloat() + r(j, key) * 0.14f
                val v = speed * (if (kind == 2) 1f else 0.55f + 0.45f * r(j, key + 1))
                val t0 = max(0f, s - trail)
                path.moveTo(atX(a, v, t0), atY(a, v, t0))
                hx[j] = atX(a, v, s); hy[j] = atY(a, v, s)
                path.lineTo(hx[j], hy[j])
            }
            trailPaint.strokeWidth = u * (if (kind == 1) 0.007f else 0.009f)
            val tc = if (kind == 1) gold else col
            trailPaint.color = Color.argb((0.7f * fade * 255).roundToInt().coerceIn(0, 255), Color.red(tc), Color.green(tc), Color.blue(tc))
            c.drawPath(path, trailPaint)
            val hot = s < 0.25f
            for (j in 0 until n) {
                var a = fade
                if (s > life * 0.55f && r(j, key + (s * 18).toInt()) < 0.45f) a *= 0.2f   // crackle as the stars die
                put(dot(), c, hx[j], hy[j], u * (if (hot) 0.036f else 0.028f), alpha = a, tint = if (hot) Color.WHITE else tc, mode = add)
            }
        }
    }

    /** Leaves, petals, flowers drifting down with depth, each one tumbling as it falls. */
    private fun fall(t: Double, e: List<String>, c: Canvas) {
        if (e.isEmpty()) return
        val tf = t.toFloat()
        for (i in 0 until count(22.0)) {
            val z = r(i, 49)
            val s = u * (0.035f + 0.1f * z)
            val y = loop(r(i, 42), 0.05f + 0.1f * z, t, 1.25f) * H - H * 0.12f
            val x = r(i, 44) * W + sin(tf * (0.6f + r(i, 45)) + r(i, 46) * 6) * u * (0.04f + 0.06f * z)
            val ang = sin(tf * 1.1f + r(i, 47) * 6) * 0.8f + tf * 0.5f * (r(i, 48) - 0.5f)
            val tumble = cos(tf * (1.2f + 2 * r(i, 50)) + r(i, 51) * 6)
            put(glyph(e[i % e.size]), c, x, y, s, angle = ang, sx = max(0.2f, abs(tumble)), alpha = 0.55f + 0.45f * z)
        }
    }

    private fun rise(t: Double, e: List<String>, c: Canvas) {
        if (e.isEmpty()) return
        val tf = t.toFloat()
        for (i in 0 until count(12.0)) {
            val z = r(i, 57)
            val s = u * (0.05f + 0.09f * z)
            val y = H * 1.1f - loop(r(i, 52), 0.05f + 0.07f * z, t, 1.3f) * H
            val x = r(i, 54) * W + sin(tf * (0.8f + r(i, 55)) + r(i, 56) * 6) * u * 0.04f
            put(glyph(e[i % e.size]), c, x, y, s, angle = sin(tf * 1.3f + i) * 0.12f, alpha = 0.6f + 0.4f * z)
        }
    }

    private fun fly(t: Double, e: List<String>, c: Canvas) {
        if (e.isEmpty()) return
        val tf = t.toFloat()
        for (i in 0 until count(5.0)) {
            val right = i % 2 == 0
            val s = u * (0.07f + 0.05f * r(i, 61))
            val px = loop(r(i, 62), 0.07f + 0.06f * r(i, 63), t, 1.4f) - 0.2f
            val x = (if (right) px else 1 - px) * W
            val y = H * (0.08f + 0.36f * r(i, 64)) + sin(tf * 2 + r(i, 65) * 6) * u * 0.03f
            val flap = 0.7f + 0.3f * abs(sin(tf * 9 + r(i, 66) * 6))
            put(glyph(e[i % e.size]), c, x, y, s, sx = if (right) -1f else 1f, sy = flap)
        }
    }

    private fun corners(t: Double, e: List<String>, c: Canvas) {
        if (e.isEmpty()) return
        val s = u * 0.12f; val inset = u * 0.1f
        val spots = listOf(inset to H - inset * 1.1f, W - inset to H - inset * 1.1f, W - inset to inset * 1.7f, inset to inset * 1.7f)
        val used = if (amount < 0.9) 2 else 4
        val tf = t.toFloat()
        for (i in 0 until used) {
            val bob = 1 + 0.07f * sin(tf * 2.2f + i * 1.3f)
            val (x, y) = spots[i]
            // A soft shadow under each one, so it sits on any background.
            put(dot(), c, x, y + u * 0.012f, s * bob * 1.05f, alpha = 0.35f, tint = Color.BLACK)
            put(glyph(e[i % e.size]), c, x, y, s * bob, angle = sin(tf * 1.4f + i) * 0.09f)
        }
    }

    /** A row of oil lamps along the bottom: a warm pool of light on the floor, and real flames that flicker. */
    private fun diyas(t: Double, c: Canvas) {
        val n = if (W > H) 9 else 6
        val warm = Color.rgb(255, 153, 38)
        val pool = Paint().apply { shader = LinearGradient(0f, H, 0f, H - u * 0.35f, Color.argb(102, 255, 153, 38), Color.argb(0, 255, 153, 38), Shader.TileMode.CLAMP) }
        c.drawRect(0f, H - u * 0.35f, W, H, pool)
        val tf = t.toFloat()
        val flamePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until n) {
            val x = W * (i + 0.5f) / n; val y = H - u * 0.06f
            val flick = 0.82f + 0.18f * sin(tf * 11 + i * 2.3f) * sin(tf * 7.3f + i)
            val sway = sin(tf * 5.1f + i * 1.7f) * u * 0.004f
            put(dot(), c, x, y - u * 0.04f, u * 0.24f * flick, alpha = 0.6f, tint = warm)
            put(glyph("🪔"), c, x, y, u * 0.1f)
            val fh = u * 0.05f * flick; val fw = u * 0.018f
            val bx = x + u * 0.004f; val by = y - u * 0.028f
            val tx = bx + sway; val ty = by - fh
            val flame = Path()
            flame.moveTo(tx, ty)
            flame.quadTo(bx + fw * 1.3f, by - fh * 0.2f, bx, by + fw * 0.4f)
            flame.quadTo(bx - fw * 1.3f, by - fh * 0.2f, tx, ty)
            flamePaint.shader = LinearGradient(bx, by, tx, ty, intArrayOf(Color.rgb(255, 250, 217), Color.rgb(255, 191, 51), Color.argb(230, 255, 89, 13)),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            c.drawPath(flame, flamePaint)
        }
    }

    private fun powder(t: Double, p: List<Int>, c: Canvas) {
        val cycle = 2.6
        val slots = if (amount >= 1.3) 5 else if (amount >= 0.9) 4 else 3
        for (k in 0 until slots) {
            val off = cycle * k / slots
            val b = floor((t + off) / cycle).toInt()
            val tau = ((t + off - b * cycle) / cycle).toFloat()
            val key = b * 17 + k
            val cx = W * (0.1f + 0.8f * r(key, 71)); val cy = H * (0.1f + 0.8f * r(key, 72))
            val col = p[(r(key, 73) * p.size).toInt() % max(1, p.size)]
            val grow = 1 - (1 - min(1f, tau * 1.6f)).pow(3)
            val alpha = 0.75f * (1 - tau)
            for (j in 0 until 7) {
                val a = r(j, key + 5) * 2 * PI.toFloat()
                val d = u * 0.12f * grow * r(j, key + 6)
                put(dot(), c, cx + cos(a) * d, cy + sin(a) * d, u * (0.18f + 0.3f * grow) * (0.6f + 0.4f * r(j, key + 7)), alpha = alpha, tint = col)
            }
        }
    }

    private fun bubbles(t: Double, c: Canvas) {
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(179, 255, 255, 255) }
        val tf = t.toFloat()
        for (i in 0 until count(18.0)) {
            val s = u * (0.025f + 0.045f * r(i, 81))
            val y = H * 1.05f - loop(r(i, 82), 0.08f + 0.08f * r(i, 83), t, 1.2f) * H
            val x = r(i, 84) * W + sin(tf * 1.5f + r(i, 85) * 6) * u * 0.03f
            ring.strokeWidth = max(1f, s * 0.06f)
            fill.color = Color.argb(31, 255, 255, 255); c.drawOval(x - s / 2, y - s / 2, x + s / 2, y + s / 2, fill)
            c.drawOval(x - s / 2, y - s / 2, x + s / 2, y + s / 2, ring)
            fill.color = Color.argb(191, 255, 255, 255)
            c.drawOval(x - s * 0.25f, y - s * 0.3f, x - s * 0.07f, y - s * 0.16f, fill)
        }
    }

    private fun stars(t: Double, c: Canvas) {
        val tf = t.toFloat()
        for (i in 0 until count(45.0)) {
            val tw = sin(tf * (1 + 2 * r(i, 91)) + r(i, 92) * 6).pow(2)
            put(dot(), c, r(i, 93) * W, r(i, 94) * H * 0.42f, u * (0.008f + 0.014f * r(i, 95)) * (0.6f + 0.6f * tw), alpha = 0.35f + 0.65f * tw)
        }
    }

    /** Big soft out-of-focus lights drifting slowly, twinkling: the look of a lens at a party. */
    private fun bokeh(t: Double, p: List<Int>, c: Canvas) {
        if (p.isEmpty()) return
        val tf = t.toFloat()
        for (i in 0 until count(16.0)) {
            val z = r(i, 101)
            val s = u * (0.08f + 0.24f * z)
            val x = loop(r(i, 102), 0.01f + 0.02f * (1 - z), t, 1.3f) * W * 1.3f - W * 0.15f
            val y = r(i, 103) * H + sin(tf * 0.5f + r(i, 104) * 6) * u * 0.03f
            val tw = 0.6f + 0.4f * sin(tf * (0.8f + r(i, 105)) + r(i, 106) * 6)
            put(disc(), c, x, y, s, alpha = (0.14f + 0.2f * (1 - z)) * tw, tint = p[i % p.size], mode = add)
        }
    }

    /** Glowing sparks rising and flickering out, like over a lamp or a bonfire. */
    private fun embers(t: Double, hex: Int, c: Canvas) {
        val tf = t.toFloat()
        for (i in 0 until count(40.0)) {
            val z = r(i, 111)
            val y = H * 1.05f - loop(r(i, 112), 0.05f + 0.08f * z, t, 1.25f) * H
            val x = r(i, 113) * W + sin(tf * (1.2f + r(i, 114) * 1.5f) + r(i, 115) * 6) * u * 0.05f
            val flick = 0.5f + 0.5f * sin(tf * (7 + r(i, 116) * 6) + r(i, 117) * 6)
            val life = max(0f, min(1f, y / H * 1.5f))
            put(dot(), c, x, y, u * (0.012f + 0.02f * z) * (0.7f + 0.3f * flick), alpha = (0.45f + 0.55f * flick) * life, tint = hex, mode = add)
        }
    }

    /** Slow beams of warm light falling from the top corner, gently shifting: late-afternoon light through a window. */
    private fun rays(t: Double, hex: Int, c: Canvas) {
        val ox = W * 0.12f; val oy = -H * 0.06f
        val len = hypot(W, H) * 1.3f
        val beamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = screen }
        val tf = t.toFloat()
        for (i in 0 until 6) {
            val mid = 0.3f + i * 0.13f + sin(tf * 0.25f + i * 1.7f) * 0.03f
            val half = 0.03f + 0.03f * r(i, 121)
            val beam = Path()
            beam.moveTo(ox, oy)
            beam.lineTo(ox + len * sin(mid - half), oy + len * cos(mid - half))
            beam.lineTo(ox + len * sin(mid + half), oy + len * cos(mid + half))
            beam.close()
            val pulse = 0.75f + 0.25f * sin(tf * (0.6f + r(i, 122)) + i)
            beamPaint.shader = LinearGradient(ox, oy, ox + len * 0.6f * sin(mid), oy + len * 0.6f * cos(mid), argb(hex, 0.3f * pulse), argb(hex, 0f), Shader.TileMode.CLAMP)
            c.drawPath(beam, beamPaint)
        }
        put(dot(), c, W * 0.12f, 0f, u * 1.1f, alpha = 0.4f, tint = hex, mode = screen)
    }

    /** Santa's sleigh and two reindeer sweep across the sky every few seconds, trailing gold sparkle. */
    private fun sleigh(t: Double, c: Canvas) {
        val cycle = 9.0; val cross = 4.6
        val ph = ((t % cycle) / cross).toFloat()
        if (ph >= 1) return
        val s = u * 0.1f
        val x = W * 1.2f - (W * 1.4f + s * 3) * ph
        val y = H * 0.2f - sin(ph * PI.toFloat()) * u * 0.07f
        val gold = Color.rgb(255, 214, 115)
        val tf = t.toFloat()
        for (i in 0 until 18) {
            val back = i * u * 0.028f
            val k = 1 - i / 18f
            put(dot(), c, x + s * 1.1f + back, y + s * 0.2f + sin(tf * 6 + i) * u * 0.008f, u * 0.026f * k + u * 0.006f,
                alpha = 0.9f * k, tint = if (i % 3 == 0) Color.WHITE else gold, mode = add)
        }
        val bob = sin(tf * 7) * u * 0.006f
        put(glyph("🦌"), c, x - s * 1.9f, y - bob, s)
        put(glyph("🦌"), c, x - s * 0.95f, y + bob, s)
        put(glyph("🛷"), c, x + s * 0.3f, y + s * 0.2f, s * 1.05f)
        put(glyph("🎅"), c, x + s * 0.3f, y - s * 0.25f, s * 0.75f)
    }

    private fun glow(t: Double, hex: Int, c: Canvas) {
        val k = 0.85f + 0.15f * sin(t.toFloat() * 1.4f)
        val far = hypot(W, H) / 2
        val p = Paint().apply {
            shader = RadialGradient(W / 2, H / 2, far, intArrayOf(argb(hex, 0f), argb(hex, 0f), argb(hex, 0.42f * k)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, W, H, p)
    }
}
