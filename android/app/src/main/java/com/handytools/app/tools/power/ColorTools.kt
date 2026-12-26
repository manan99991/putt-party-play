package com.handytools.app.tools.power

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The pure colour engine behind Color Vision — the twin of iOS `ColorVision` + `ColorVisionCheck`: naming a
 * colour, "do these match?" (CIE Lab ΔE in words), and a "which type am I?" check built from the same
 * dichromat simulation the app uses (a helper, not a diagnosis). All deterministic maths on sRGB triples, so a
 * JVM test holds it to the iPhone's output. Nothing here touches a Bitmap or the camera.
 */
object ColorTools {

    enum class Deficiency(val title: String, val short: String) {
        PROTAN("Red-weak (protan)", "Red-weak"),
        DEUTAN("Green-weak (deutan)", "Green-weak"),
        TRITAN("Blue-weak (tritan)", "Blue-weak"),
    }

    // --- tiny 3-vector / 3x3 helpers (row-major 9-arrays) ---
    private fun matVec(m: FloatArray, v: FloatArray) = floatArrayOf(
        m[0] * v[0] + m[1] * v[1] + m[2] * v[2],
        m[3] * v[0] + m[4] * v[1] + m[5] * v[2],
        m[6] * v[0] + m[7] * v[1] + m[8] * v[2],
    )
    private fun cross(a: FloatArray, b: FloatArray) = floatArrayOf(
        a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
    private fun len(v: FloatArray) = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
    private fun norm(v: FloatArray): FloatArray { val l = len(v); return if (l < 1e-6f) v else floatArrayOf(v[0] / l, v[1] / l, v[2] / l) }

    private val IDENT = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)

    /** How each kind of eye really sees, in linear light (rows = output R,G,B): Machado, Oliveira and Fernandes (2009) for red-
     *  and green-weak eyes at full strength, Viénot, Brettel and Mollon (1999) for blue-weak. 22 Dec: these were rough numbers
     *  that left red and green clearly apart, so the type check used pairs a colour-blind person CAN tell apart. */
    private fun sim(d: Deficiency): FloatArray = when (d) {
        Deficiency.PROTAN -> floatArrayOf(0.152286f, 1.052583f, -0.204868f, 0.114503f, 0.786281f, 0.099216f, -0.003882f, -0.048116f, 1.051998f)
        Deficiency.DEUTAN -> floatArrayOf(0.367322f, 0.860646f, -0.227968f, 0.280085f, 0.672501f, 0.047413f, -0.011820f, 0.042940f, 0.968881f)
        Deficiency.TRITAN -> floatArrayOf(1f, 0.14461f, -0.14461f, 0f, 0.85924f, 0.14076f, 0f, 0.85924f, 0.14076f)
    }

    /** How a person with [d] at [severity] 0..1 sees colour (identity blended toward the dichromat matrix). */
    fun simulationMatrix(d: Deficiency, severity: Float): FloatArray {
        val s = severity.coerceIn(0f, 1f)
        val m = sim(d)
        return FloatArray(9) { IDENT[it] * (1 - s) + m[it] * s }
    }

    /** How [c] (sRGB 0..1) looks to a person with [d] — the simulation applied in linear light. */
    fun simulateColor(d: Deficiency, c: FloatArray): FloatArray = srgb(matVec(simulationMatrix(d, 1f), linear(c)))

    /** The colour direction a deficiency can't see: its simulation squashes it to (almost) nothing. */
    fun confusionDirection(d: Deficiency): FloatArray {
        val m = simulationMatrix(d, 1f)
        // The right null space of the simulation (orthogonal to its rows): M · v ≈ 0, so the pair collapses
        // to the same colour once simulated. (Matches iOS, which crosses the rows of the simulation matrix.)
        val r0 = floatArrayOf(m[0], m[1], m[2]); val r1 = floatArrayOf(m[3], m[4], m[5]); val r2 = floatArrayOf(m[6], m[7], m[8])
        val rows = listOf(r0, r1, r2)
        var best = floatArrayOf(0f, 0f, 0f)
        for ((i, j) in listOf(0 to 1, 0 to 2, 1 to 2)) {
            val c = cross(rows[i], rows[j])
            if (len(c) > len(best)) best = c
        }
        return norm(best)
    }

    fun linear(c: FloatArray): FloatArray {
        fun f(v: Float) = if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
        return floatArrayOf(f(c[0]), f(c[1]), f(c[2]))
    }
    fun srgb(c: FloatArray): FloatArray {
        fun f(v0: Float): Float { val x = v0.coerceIn(0f, 1f); return if (x <= 0.0031308f) x * 12.92f else 1.055f * x.pow(1 / 2.4f) - 0.055f }
        return floatArrayOf(f(c[0]), f(c[1]), f(c[2]))
    }

    /** Mid-tone bases that keep both colours of a pair inside what a screen can show. */
    val bases = listOf(
        floatArrayOf(0.55f, 0.5f, 0.35f), floatArrayOf(0.45f, 0.55f, 0.5f),
        floatArrayOf(0.6f, 0.45f, 0.5f), floatArrayOf(0.5f, 0.5f, 0.55f),
    )

    /** Two screen colours that differ only along [d]'s blind direction (built in linear light). */
    fun pair(d: Deficiency, base: FloatArray, step: Float = 0.3f): Pair<FloatArray, FloatArray> {
        val v = confusionDirection(d)
        val b = linear(base)
        fun inGamut(c: FloatArray) = c.min() >= 0.02f && c.max() <= 0.95f
        var k = step
        while (k > 0.05f && !(inGamut(floatArrayOf(b[0] + v[0] * (k / 2), b[1] + v[1] * (k / 2), b[2] + v[2] * (k / 2))) &&
                    inGamut(floatArrayOf(b[0] - v[0] * (k / 2), b[1] - v[1] * (k / 2), b[2] - v[2] * (k / 2))))) k -= 0.02f
        val lo = floatArrayOf(b[0] - v[0] * (k / 2), b[1] - v[1] * (k / 2), b[2] - v[2] * (k / 2))
        val hi = floatArrayOf(b[0] + v[0] * (k / 2), b[1] + v[1] * (k / 2), b[2] + v[2] * (k / 2))
        return srgb(lo) to srgb(hi)
    }

    /** One round of the check: a grid of one colour with a single odd tile only [deficiency] confuses. */
    data class Round(val deficiency: Deficiency, val oddIndex: Int, val tiles: List<FloatArray>)

    fun rounds(tiles: Int = 9, seed: Long = (System.nanoTime() or 1L)): List<Round> {
        val rng = SeededRng(seed)
        val plan = (Deficiency.values().toList() + Deficiency.values().toList()).toMutableList()
        // Fisher–Yates with the seeded source.
        for (i in plan.indices.reversed()) { val j = rng.nextInt(i + 1); val t = plan[i]; plan[i] = plan[j]; plan[j] = t }
        return plan.mapIndexed { n, d ->
            val (a, b) = pair(d, bases[n % bases.size])
            val odd = rng.nextInt(tiles)
            val list = (0 until tiles).map { i ->
                val jit = rng.nextFloat() * 0.07f - 0.035f
                val c = if (i == odd) b else a
                floatArrayOf((c[0] + jit).coerceIn(0f, 1f), (c[1] + jit).coerceIn(0f, 1f), (c[2] + jit).coerceIn(0f, 1f))
            }
            Round(d, odd, list)
        }
    }

    /** The result from which rounds were missed. First = the likely type (null = typical), second = the line. */
    fun result(missed: List<Deficiency>): Pair<Deficiency?, String> {
        if (missed.isEmpty()) return null to "You spotted every odd one out — your color vision looks typical on this check."
        val count = HashMap<Deficiency, Int>()
        for (d in missed) count[d] = (count[d] ?: 0) + 1
        val top = count.maxWith(compareBy({ it.value }, { -it.key.ordinal }))
        val tied = count.values.count { it == top.value } > 1
        return if (tied || missed.size >= 5)
            top.key to com.handytools.app.I18n.f("Several colors were hard to tell apart. Try %@ first, and compare with the others.", top.key.short)
        else
            top.key to com.handytools.app.I18n.f("The pairs you missed are the ones %@ eyes mix up. Tap Use this to set Color Vision to %@.", top.key.short.lowercase(), top.key.short)
    }

    // --- Do these match? ---

    fun lab(c: FloatArray): FloatArray {
        val l = linear(c); val r = l[0]; val g = l[1]; val b = l[2]
        val x = (0.4124f * r + 0.3576f * g + 0.1805f * b) / 0.95047f
        val y = 0.2126f * r + 0.7152f * g + 0.0722f * b
        val z = (0.0193f * r + 0.1192f * g + 0.9505f * b) / 1.08883f
        fun f(t: Float) = if (t > 0.008856f) t.pow(1f / 3f) else 7.787f * t + 16f / 116f
        return floatArrayOf(116 * f(y) - 16, 500 * (f(x) - f(y)), 200 * (f(y) - f(z)))
    }
    fun difference(a: FloatArray, b: FloatArray): Float {
        val la = lab(a); val lb = lab(b)
        val d0 = la[0] - lb[0]; val d1 = la[1] - lb[1]; val d2 = la[2] - lb[2]
        return sqrt(d0 * d0 + d1 * d1 + d2 * d2)
    }
    fun matchWords(a: FloatArray, b: FloatArray): String {
        val d = difference(a, b)
        return when {
            d < 5f -> "Same color"
            d < 12f -> "Very close — most people would call them the same"
            d < 25f -> "Similar, but you can see the difference side by side"
            else -> "Different colors"
        }
    }

    // --- naming ---

    private val names: List<Pair<String, FloatArray>> = listOf(
        "Black" to floatArrayOf(0f, 0f, 0f), "Dark gray" to floatArrayOf(.25f, .25f, .25f), "Gray" to floatArrayOf(.5f, .5f, .5f),
        "Light gray" to floatArrayOf(.75f, .75f, .75f), "White" to floatArrayOf(1f, 1f, 1f),
        "Red" to floatArrayOf(.9f, .1f, .1f), "Dark red" to floatArrayOf(.5f, .05f, .05f), "Pink" to floatArrayOf(1f, .6f, .75f),
        "Hot pink" to floatArrayOf(1f, .3f, .6f), "Coral" to floatArrayOf(1f, .5f, .4f),
        "Orange" to floatArrayOf(1f, .55f, .1f), "Brown" to floatArrayOf(.45f, .28f, .12f), "Tan" to floatArrayOf(.8f, .65f, .45f),
        "Beige" to floatArrayOf(.93f, .87f, .75f), "Gold" to floatArrayOf(.9f, .75f, .15f),
        "Yellow" to floatArrayOf(1f, .95f, .15f), "Lime" to floatArrayOf(.7f, .95f, .2f), "Green" to floatArrayOf(.15f, .65f, .2f),
        "Dark green" to floatArrayOf(.05f, .35f, .1f), "Olive" to floatArrayOf(.45f, .5f, .15f),
        "Mint" to floatArrayOf(.6f, .95f, .75f), "Teal" to floatArrayOf(.1f, .55f, .55f), "Cyan" to floatArrayOf(.2f, .9f, .95f),
        "Sky blue" to floatArrayOf(.5f, .75f, 1f), "Blue" to floatArrayOf(.15f, .35f, .9f),
        "Navy" to floatArrayOf(.05f, .1f, .4f), "Purple" to floatArrayOf(.5f, .2f, .7f), "Violet" to floatArrayOf(.6f, .4f, .95f),
        "Lavender" to floatArrayOf(.8f, .7f, .95f), "Magenta" to floatArrayOf(.9f, .15f, .8f),
    )

    /** Nearest everyday colour name (weighted RGB distance) plus the hex code. [r],[g],[b] are 0..1. */
    fun name(r: Float, g: Float, b: Float): Pair<String, String> {
        var best = names[0].first; var bestD = Float.MAX_VALUE
        for ((nm, c) in names) {
            val dr = c[0] - r; val dg = c[1] - g; val db = c[2] - b
            val rm = (c[0] + r) / 2
            val dist = (2 + rm) * dr * dr + 4 * dg * dg + (3 - rm) * db * db
            if (dist < bestD) { bestD = dist; best = nm }
        }
        val hex = "#%02X%02X%02X".format((r.coerceIn(0f, 1f) * 255).toInt(), (g.coerceIn(0f, 1f) * 255).toInt(), (b.coerceIn(0f, 1f) * 255).toInt())
        return best to hex
    }
}

/** A small repeatable random source (SplitMix64) so a check can be replayed in tests. Twin of iOS SeededRNG. */
class SeededRng(seed: Long) {
    private var state: Long = if (seed == 0L) 0x9E3779B97F4A7C15uL.toLong() else seed
    fun nextLong(): Long {
        state += 0x9E3779B97F4A7C15uL.toLong()
        var z = state
        z = (z xor (z ushr 30)) * 0xBF58476D1CE4E5B9uL.toLong()
        z = (z xor (z ushr 27)) * 0x94D049BB133111EBuL.toLong()
        return z xor (z ushr 31)
    }
    /** 0 until bound. */
    fun nextInt(bound: Int): Int { if (bound <= 0) return 0; val v = nextLong() ushr 1; return (v % bound).toInt() }
    /** 0f..1f. */
    fun nextFloat(): Float = ((nextLong() ushr 11).toDouble() / (1L shl 53).toDouble()).toFloat()
}
