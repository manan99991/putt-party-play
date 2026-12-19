package com.handytools.app.tools.studio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.media3.common.Effect
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.RgbAdjustment
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Put me in a scene/place (the iPhone's StageFX, on Android): the whole finished clip placed onto a surface inside a
 * scene drawn on the phone — a billboard, a mirror, the beach, Times Square, a cinema screen, a TV, a phone in a hand, a
 * framed photo, a stadium jumbotron, a magazine cover, a hologram — so it reads as part of the place. Nothing downloaded.
 *
 * Mirrors the proven reference (tools/effects-ref/stages.py) and the iOS engine (ios/HandyTools/Engines/StageFX.swift):
 * the same geometry constants (Canvas is y-down, like the reference, so no flip is needed here). The scene is a full-frame
 * bitmap, opaque everywhere except a transparent panel hole, with occluders (a hand, a masthead) drawn on top; Media3
 * cover-scales the video into that hole. Billboard here is front-facing (the iPhone tilts it) — a noted parity trade-off.
 */
@androidx.annotation.OptIn(UnstableApi::class)
object StageFX {
    data class Scene(val id: String, val name: String, val emoji: String)

    val scenes = listOf(
        Scene("billboard", "On a billboard", "📺"),
        Scene("mirror", "In a mirror", "🪞"),
        Scene("beach", "At the beach", "🏝️"),
        Scene("timessquare", "Times Square", "🌆"),
        Scene("cinema", "On the big screen", "🎦"),
        Scene("tv", "On the TV", "📺"),
        Scene("phone", "On a phone", "📱"),
        Scene("frame", "Framed on the wall", "🖼️"),
        Scene("jumbotron", "On the jumbotron", "🏟️"),
        Scene("magazine", "Magazine cover", "📔"),
        Scene("hologram", "As a hologram", "👾"),
    )
    fun scene(id: String?): Scene? = id?.let { i -> scenes.firstOrNull { it.id == i } }

    /** The panel rectangle as fractions [x0, y0, x1, y1] (y down), for each scene. Axis-aligned (Media3 can't keystone).
     *  Pure — no Android types — so the geometry is unit-tested on the JVM. */
    fun panelFrac(id: String): DoubleArray = when (id) {
        "billboard" -> doubleArrayOf(0.26, 0.16, 0.74, 0.52)
        "mirror" -> doubleArrayOf(0.17, 0.09, 0.83, 0.87)
        "beach" -> doubleArrayOf(0.21, 0.23, 0.83, 0.77)
        "timessquare" -> doubleArrayOf(0.28, 0.07, 0.72, 0.72)
        "cinema" -> doubleArrayOf(0.10, 0.10, 0.90, 0.64)
        "tv" -> doubleArrayOf(0.15, 0.18, 0.85, 0.70)
        "phone" -> doubleArrayOf(0.29, 0.14, 0.71, 0.82)
        "frame" -> doubleArrayOf(0.18, 0.14, 0.82, 0.82)
        "jumbotron" -> doubleArrayOf(0.14, 0.08, 0.86, 0.60)
        "magazine" -> doubleArrayOf(0.06, 0.05, 0.94, 0.95)
        "hologram" -> doubleArrayOf(0.22, 0.14, 0.78, 0.80)
        else -> doubleArrayOf(0.2, 0.1, 0.8, 0.8)
    }

    /** The panel rectangle in pixels. */
    fun panel(id: String, w: Int, h: Int): RectF {
        val f = panelFrac(id)
        return RectF((f[0] * w).toFloat(), (f[1] * h).toFloat(), (f[2] * w).toFloat(), (f[3] * h).toFloat())
    }

    fun flip(id: String) = id == "mirror"
    fun scan(id: String) = id == "hologram"

    /** The cyan tint of the hologram, applied to the clip before it lands; null for every other scene. */
    @UnstableApi fun tint(id: String): Effect? =
        if (id == "hologram") RgbAdjustment.Builder().setRedScale(0.45f).setGreenScale(0.95f).setBlueScale(1.15f).build() else null

    /**
     * The cover scale + NDC translate that puts the full-frame clip onto the panel: scale `k` (no squish; the hole clips
     * the overflow), and NDC offset (tx, ty) to the panel centre. NDC is [-1,1], y up (like VideoEffects.motion). Returns
     * [k, tx, ty]; negative k flips. Pure — unit-tested on the JVM.
     */
    fun coverTransform(id: String, flip: Boolean): FloatArray {
        val f = panelFrac(id)
        val k = max(f[2] - f[0], f[3] - f[1]).toFloat()       // cover the panel in both dimensions
        val cx = ((f[0] + f[2]) / 2).toFloat()
        val cyTop = ((f[1] + f[3]) / 2).toFloat()
        return floatArrayOf(if (flip) -k else k, cx * 2f - 1f, 1f - 2f * cyTop)
    }

    /** The Media3 matrix built from [coverTransform]: scaleX carries the flip, scaleY is the positive cover scale. */
    fun ndcMatrix(id: String, flip: Boolean): Matrix {
        val t = coverTransform(id, flip)
        return Matrix().apply { setScale(t[0], abs(t[0])); postTranslate(t[1], t[2]) }
    }

    // ---- scene drawing (Canvas, y-down — identical constants to stages.py) ----

    private fun col(r: Double, g: Double, b: Double, a: Double = 1.0) =
        Color.argb((a * 255).toInt().coerceIn(0, 255), (r * 255).toInt().coerceIn(0, 255), (g * 255).toInt().coerceIn(0, 255), (b * 255).toInt().coerceIn(0, 255))

    /** The scene: opaque everywhere, with a transparent hole at the panel and occluders drawn on top of the clip. */
    fun sceneBitmap(id: String, w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val W = w.toFloat(); val H = h.toFloat()
        fun rect(x0: Double, y0: Double, x1: Double, y1: Double) = RectF((x0 * W).toFloat(), (y0 * H).toFloat(), (x1 * W).toFloat(), (y1 * H).toFloat())
        fun fillR(x0: Double, y0: Double, x1: Double, y1: Double, color: Int) { p.shader = null; p.color = color; c.drawRect(rect(x0, y0, x1, y1), p) }
        fun vgrad(top: Int, bot: Int) { p.shader = LinearGradient(0f, 0f, 0f, H, top, bot, Shader.TileMode.CLAMP); p.color = Color.WHITE; c.drawRect(0f, 0f, W, H, p); p.shader = null }
        fun radial(cx: Double, cy: Double, rad: Double, color: Int) {
            p.shader = RadialGradient((cx * W).toFloat(), (cy * H).toFloat(), (rad * max(W, H)).toFloat(), color, Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, W, H, p); p.shader = null
        }
        fun poly(pts: List<Pair<Double, Double>>, color: Int) {
            val path = Path(); pts.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo((x * W).toFloat(), (y * H).toFloat()) else path.lineTo((x * W).toFloat(), (y * H).toFloat()) }
            path.close(); p.shader = null; p.color = color; c.drawPath(path, p)
        }
        // A frame ring: fill the panel expanded by `thick` (the panel hole, punched later, leaves just the ring).
        fun border(pn: RectF, color: Int, thick: Double) {
            p.shader = null; p.color = color
            c.drawRect(pn.left - (thick * W).toFloat(), pn.top - (thick * H).toFloat(), pn.right + (thick * W).toFloat(), pn.bottom + (thick * H).toFloat(), p)
        }
        val pn = panel(id, w, h)

        when (id) {
            "billboard" -> {
                vgrad(col(0.47, 0.59, 0.82), col(0.78, 0.76, 0.86))
                fillR(0.0, 0.62, 1.0, 1.0, col(0.27, 0.28, 0.31))
                fillR(0.03, 0.30, 0.20, 0.62, col(0.35, 0.37, 0.43))
                fillR(0.80, 0.26, 0.97, 0.62, col(0.33, 0.35, 0.41))
                fillR(0.48, 0.52, 0.52, 0.64, col(0.20, 0.20, 0.23))  // pole
                border(pn, col(0.12, 0.12, 0.14), 0.03)
            }
            "mirror" -> {
                vgrad(col(0.86, 0.84, 0.90), col(0.62, 0.60, 0.68))
                fillR(0.0, 0.88, 1.0, 1.0, col(0.42, 0.40, 0.46))
                border(pn, col(0.55, 0.42, 0.16), 0.055)
                border(pn, col(0.80, 0.64, 0.30), 0.035)
            }
            "beach" -> {
                vgrad(col(0.42, 0.72, 0.98), col(0.80, 0.90, 0.98))
                fillR(0.0, 0.46, 1.0, 0.60, col(0.10, 0.50, 0.66))
                fillR(0.0, 0.58, 1.0, 1.0, col(0.90, 0.80, 0.55))
                radial(0.78, 0.16, 0.5, col(1.0, 0.95, 0.7, 0.5))
                border(pn, col(0.98, 0.98, 0.96), 0.03)
            }
            "timessquare" -> {
                vgrad(col(0.03, 0.03, 0.10), col(0.18, 0.10, 0.26))
                for ((bx0, bx1) in listOf(0.0 to 0.26, 0.74 to 1.0)) {
                    fillR(bx0, 0.0, bx1, 1.0, col(0.05, 0.05, 0.09))
                    val cols = ((bx1 - bx0) * 6).toInt() + 2
                    for (ci in 0 until cols) for (ri in 0 until 14) if ((ci * 7 + ri * 13) % 3 == 0) {
                        val x = bx0 + (ci + 0.5) / cols * (bx1 - bx0); val y = 0.04 + ri * 0.066; val hue = ((ci + ri) % 5) / 5.0
                        fillR(x - 0.012, y, x + 0.012, y + 0.03, col(0.9 * (0.5 + 0.5 * sin(6.28 * hue)), 0.5, 0.9 * (0.5 + 0.5 * sin(6.28 * (hue + 0.3))), 0.9))
                    }
                }
                radial(0.5, 0.95, 0.7, col(1.0, 0.5, 0.3, 0.25))
                border(pn, col(0.02, 0.02, 0.04), 0.02)
            }
            "cinema" -> {
                vgrad(col(0.02, 0.02, 0.04), col(0.06, 0.05, 0.08))
                radial(0.5, 0.37, 0.7, col(0.6, 0.6, 0.7, 0.10))
                for (ri in 0..2) { val yy = listOf(0.72, 0.82, 0.93)[ri]; for (ci in 0 until 7) { val x = (ci + 0.5) / 7; val rr = 0.05 - ri * 0.004; fillR(x - rr, yy, x + rr, yy + 0.08 + ri * 0.02, col(0.02, 0.02, 0.03)) } }
                border(pn, col(0.01, 0.01, 0.02), 0.02)
            }
            "tv" -> {
                vgrad(col(0.30, 0.28, 0.34), col(0.20, 0.19, 0.24))
                fillR(0.06, 0.80, 0.94, 0.90, col(0.26, 0.18, 0.12))
                fillR(0.10, 0.90, 0.90, 0.93, col(0.18, 0.12, 0.08))
                radial(0.90, 0.30, 0.4, col(1.0, 0.82, 0.5, 0.35))
                for (k in 0 until 5) { val ang = -1.2 + k * 0.28; val x = 0.10 + 0.03 * sin(k.toDouble())
                    poly(listOf(x to 0.80, (x + 0.02) to 0.80, (x + 0.02 + 0.12 * cos(ang)) to (0.80 - 0.22 * abs(sin(ang))), (x + 0.10 * cos(ang)) to (0.80 - 0.22 * abs(sin(ang)))), col(0.10, 0.34, 0.16)) }
                border(pn, col(0.05, 0.05, 0.06), 0.03)
            }
            "phone" -> {
                vgrad(col(0.55, 0.60, 0.72), col(0.30, 0.34, 0.44))
                fillR(0.26, 0.10, 0.74, 0.86, col(0.08, 0.08, 0.10))  // phone body (the hole leaves a bezel)
            }
            "frame" -> {
                vgrad(col(0.90, 0.88, 0.84), col(0.74, 0.71, 0.66))
                border(pn, col(0.46, 0.32, 0.18), 0.045)
                border(pn, col(0.80, 0.64, 0.36), 0.03)
                fillR(0.10, 0.88, 0.90, 0.90, col(0.60, 0.56, 0.50))
            }
            "jumbotron" -> {
                vgrad(col(0.30, 0.55, 0.85), col(0.10, 0.22, 0.40))
                fillR(0.0, 0.70, 1.0, 1.0, col(0.08, 0.10, 0.16))
                val rng = SeededRandom(5)
                for (i in 0 until 160) { val x = rng.next(); val y = 0.72 + rng.next() * 0.26; fillR(x, y, x + 0.004, y + 0.004, col(rng.next() * 0.6 + 0.3, rng.next() * 0.6 + 0.3, rng.next() * 0.6 + 0.3, 0.8)) }
                border(pn, col(0.03, 0.03, 0.05), 0.03)
            }
            "magazine" -> vgrad(col(0.12, 0.12, 0.16), col(0.04, 0.04, 0.06))
            "hologram" -> {
                vgrad(col(0.01, 0.02, 0.05), col(0.02, 0.05, 0.10))
                fillR(0.40, 0.90, 0.60, 0.96, col(0.10, 0.30, 0.40))
                radial(0.5, 0.95, 0.5, col(0.2, 0.8, 1.0, 0.25))
            }
        }

        // Punch the panel hole so the clip shows through.
        p.shader = null; p.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR); c.drawRect(pn, p); p.xfermode = null

        // Occluders, on top of the clip.
        if (id == "phone") {
            poly(listOf(0.60 to 1.0, 0.99 to 1.0, 0.99 to 0.62, 0.70 to 0.80), col(0.86, 0.68, 0.55))
            poly(listOf(0.70 to 0.80, 0.80 to 0.70, 0.84 to 0.78, 0.78 to 0.90), col(0.80, 0.62, 0.50))
        }
        if (id == "magazine") {
            fillR(0.06, 0.05, 0.94, 0.17, col(0.92, 0.12, 0.28, 0.92))
            fillR(0.08, 0.78, 0.66, 0.84, col(1.0, 1.0, 1.0, 0.16))
            fillR(0.80, 0.86, 0.94, 0.95, col(1.0, 1.0, 1.0, 0.92))
            for (bx in 0 until 10) fillR(0.81 + bx * 0.012, 0.87, 0.815 + bx * 0.012, 0.94, col(0.0, 0.0, 0.0, 0.9))
        }
        return bmp
    }

    /** Hologram scan-lines, over the panel only (semi-transparent); null for every other scene. */
    fun scanBitmap(id: String, w: Int, h: Int): Bitmap? {
        if (id != "hologram") return null
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); val p = Paint()
        val pn = panel(id, w, h)
        p.color = Color.argb(70, 0, 20, 30)
        var y = pn.top
        val step = max(3f, h / 240f)
        while (y < pn.bottom) { c.drawRect(pn.left, y, pn.right, y + step / 2f, p); y += step }
        return bmp
    }
}

/** A tiny deterministic generator so the jumbotron crowd is the same every build (matches stages.py's seeded rng). */
private class SeededRandom(seed: Long) {
    private var state = seed * -0x61c8864680b583ebL + 1
    fun next(): Double {
        state = state xor (state shl 13); state = state xor (state ushr 7); state = state xor (state shl 17)
        return (state ushr 11).toDouble() / (1L shl 53).toDouble()
    }
}
