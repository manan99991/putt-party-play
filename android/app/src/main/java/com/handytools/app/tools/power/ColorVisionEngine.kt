package com.handytools.app.tools.power

import android.graphics.Bitmap

/**
 * Daltonisation — shifts the colours a given type of colour blindness confuses into differences the
 * eye can still tell apart, so (say) red/green that looks identical becomes distinguishable. Standard
 * LMS-space pipeline. Pure maths on the pixels; nothing leaves the phone.
 */
object ColorVisionEngine {

    // sRGB -> LMS (Hunt-Pointer-Estevez style, as used by common daltonize implementations)
    private val RGB2LMS = floatArrayOf(
        17.8824f, 43.5161f, 4.11935f,
        3.45565f, 27.1554f, 3.86714f,
        0.0299566f, 0.184309f, 1.46709f,
    )
    private val LMS2RGB = floatArrayOf(
        0.0809444479f, -0.130504409f, 0.116721066f,
        -0.0102485335f, 0.0540193266f, -0.113614708f,
        -0.000365296938f, -0.00412161469f, 0.693511405f,
    )
    // Simulation matrices for protanopia / deuteranopia / tritanopia (in LMS space).
    private val SIM = arrayOf(
        floatArrayOf(0f, 2.02344f, -2.52581f, 0f, 1f, 0f, 0f, 0f, 1f),          // protan
        floatArrayOf(1f, 0f, 0f, 0.494207f, 0f, 1.24827f, 0f, 0f, 1f),          // deutan
        floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, -0.395913f, 0.801109f, 0f),        // tritan
    )
    // Error-shift: push the colour the eye can't see into channels it can.
    private val SHIFT = floatArrayOf(0f, 0f, 0f, 0.7f, 1f, 0f, 0.7f, 0f, 1f)

    private fun mul(m: FloatArray, a: Float, b: Float, c: Float, out: FloatArray) {
        out[0] = m[0] * a + m[1] * b + m[2] * c
        out[1] = m[3] * a + m[4] * b + m[5] * c
        out[2] = m[6] * a + m[7] * b + m[8] * c
    }

    /** type: 0 protan, 1 deutan, 2 tritan. Returns a new corrected bitmap, or null on failure. */
    fun daltonize(src: Bitmap, type: Int): Bitmap? = try {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val sim = SIM[type.coerceIn(0, 2)]
        val lms = FloatArray(3); val lms2 = FloatArray(3); val rgb2 = FloatArray(3); val shifted = FloatArray(3)
        for (i in px.indices) {
            val p = px[i]
            val a = p.toInt() and 0xFF000000.toInt()
            val r = ((p shr 16) and 0xFF).toFloat()
            val g = ((p shr 8) and 0xFF).toFloat()
            val b = (p and 0xFF).toFloat()
            mul(RGB2LMS, r, g, b, lms)
            mul(sim, lms[0], lms[1], lms[2], lms2)
            mul(LMS2RGB, lms2[0], lms2[1], lms2[2], rgb2)
            val er = r - rgb2[0]; val eg = g - rgb2[1]; val eb = b - rgb2[2]
            mul(SHIFT, er, eg, eb, shifted)
            val nr = (r + shifted[0]).coerceIn(0f, 255f).toInt()
            val ng = (g + shifted[1]).coerceIn(0f, 255f).toInt()
            val nb = (b + shifted[2]).coerceIn(0f, 255f).toInt()
            px[i] = a or (nr shl 16) or (ng shl 8) or nb
        }
        Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    } catch (_: Throwable) { null }

    private fun lin(v: Float) = if (v <= 0.04045f) v / 12.92f else Math.pow(((v + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
    private fun srgb(v: Float): Float { val x = v.coerceIn(0f, 1f); return if (x <= 0.0031308f) x * 12.92f else (1.055f * Math.pow(x.toDouble(), 1.0 / 2.4).toFloat() - 0.055f) }

    /** How the photo looks to a person with [type] (0 protan, 1 deutan, 2 tritan) — the Viénot simulation applied
     *  in linear light, matching iOS's "Simulate". Returns a new bitmap, or null on failure. */
    fun simulate(src: Bitmap, type: Int): Bitmap? = try {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val d = ColorTools.Deficiency.values()[type.coerceIn(0, 2)]
        val m = ColorTools.simulationMatrix(d, 1f)
        for (i in px.indices) {
            val p = px[i]
            val a = p and 0xFF000000.toInt()
            val r = lin(((p shr 16) and 0xFF) / 255f); val g = lin(((p shr 8) and 0xFF) / 255f); val b = lin((p and 0xFF) / 255f)
            val or = srgb(m[0] * r + m[1] * g + m[2] * b)
            val og = srgb(m[3] * r + m[4] * g + m[5] * b)
            val ob = srgb(m[6] * r + m[7] * g + m[8] * b)
            px[i] = a or ((or.coerceIn(0f, 1f) * 255).toInt() shl 16) or ((og.coerceIn(0f, 1f) * 255).toInt() shl 8) or (ob.coerceIn(0f, 1f) * 255).toInt()
        }
        Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    } catch (_: Throwable) { null }

    /** The same correction for the camera, quick enough for every frame: worked out once for 32,768 colours, then looked up. */
    class Live(type: Int, simulate: Boolean = false) {
        private val table = IntArray(32 * 32 * 32).also { t ->
            for (i in t.indices) t[i] = (0xFF shl 24) or (((i shr 10) and 31) * 255 / 31 shl 16) or (((i shr 5) and 31) * 255 / 31 shl 8) or ((i and 31) * 255 / 31)
            val b = Bitmap.createBitmap(t, 256, 128, Bitmap.Config.ARGB_8888)
            (if (simulate) simulate(b, type) else daltonize(b, type))?.getPixels(t, 0, 256, 0, 0, 256, 128)
        }
        fun of(src: Bitmap): Bitmap {
            val w = src.width; val h = src.height; val p = IntArray(w * h); src.getPixels(p, 0, w, 0, 0, w, h)
            for (i in p.indices) { val c = p[i]; p[i] = table[((c shr 19) and 31 shl 10) or ((c shr 11) and 31 shl 5) or ((c shr 3) and 31)] }
            return Bitmap.createBitmap(p, w, h, Bitmap.Config.ARGB_8888)
        }
    }

    /** The colour in the middle, from a small patch so one speck doesn't decide it. */
    fun middle(b: Bitmap): Int {
        val r = maxOf(1, minOf(b.width, b.height) / 40); var n = 0; var x = 0; var y = 0; var z = 0
        for (i in -r..r step maxOf(1, r / 4)) for (j in -r..r step maxOf(1, r / 4)) { val c = b.getPixel((b.width / 2 + i).coerceIn(0, b.width - 1), (b.height / 2 + j).coerceIn(0, b.height - 1)); x += (c shr 16) and 255; y += (c shr 8) and 255; z += c and 255; n++ }
        return (0xFF shl 24) or (x / n shl 16) or (y / n shl 8) or (z / n)
    }
}
