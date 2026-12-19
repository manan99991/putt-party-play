package com.handytools.app.tools.sticker

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * The sticker studio's choices and maths, kept free of Android so a plain JVM test holds them (the iPhone's
 * StickerStudio / StickerMotion / StickerWords, ported 14 Dec). Drawing lives in [StickerStudio] and [StickerMotion].
 */
object StickerLogic {
    enum class Look(val title: String) { ORIGINAL("Original"), POP("Pop"), CARTOON("Cartoon"), PENCIL("Pencil"), NOIR("Noir"), RETRO("Retro") }
    enum class Edge(val title: String) { NONE("None"), THIN("Thin"), THICK("Die-cut"), DOUBLE("Double") }

    /** Edge and backdrop colours, as 0xAARRGGBB. Rainbow draws a colour sweep (a backdrop can't be rainbow: yellow). */
    enum class EdgeColor(val title: String, val argb: Long) {
        WHITE("White", 0xFFFFFFFF), BLACK("Black", 0xFF141414), YELLOW("Yellow", 0xFFFFD61A), PINK("Pink", 0xFFFF5C9E),
        SKY("Sky", 0xFF339EFF), MINT("Mint", 0xFF33DB9E), RAINBOW("Rainbow", 0xFFFFFFFF)
    }
    enum class Backdrop(val title: String) { NONE("None"), CIRCLE("Circle"), TILE("Tile"), BURST("Burst") }

    data class Style(
        val look: Look = Look.ORIGINAL,
        val edge: Edge = Edge.THICK,
        val edgeColor: EdgeColor = EdgeColor.WHITE,
        val outline: Boolean = false,
        val glow: Boolean = false,
        val shadow: Boolean = true,
        val backdrop: Backdrop = Backdrop.NONE,
        val backdropColor: EdgeColor = EdgeColor.YELLOW,
        val caption: String = "",
        val sparkles: Boolean = false,
    )

    data class Preset(val id: String, val name: String, val style: Style)

    /** The ten finished designs, the same as the iPhone's. */
    val presets: List<Preset> = listOf(
        Preset("classic", "Classic", Style(edge = Edge.THICK, edgeColor = EdgeColor.WHITE, shadow = true)),
        Preset("comic", "Comic", Style(look = Look.CARTOON, edge = Edge.THICK, edgeColor = EdgeColor.WHITE, outline = true, shadow = false)),
        Preset("neon", "Neon", Style(look = Look.POP, edge = Edge.THIN, edgeColor = EdgeColor.PINK, glow = true, shadow = false)),
        Preset("holo", "Holographic", Style(edge = Edge.THICK, edgeColor = EdgeColor.RAINBOW, shadow = true, sparkles = true)),
        Preset("badge", "Badge", Style(edge = Edge.THIN, edgeColor = EdgeColor.WHITE, shadow = true, backdrop = Backdrop.CIRCLE, backdropColor = EdgeColor.SKY)),
        Preset("burst", "Pop burst", Style(look = Look.POP, edge = Edge.THICK, edgeColor = EdgeColor.WHITE, outline = true, shadow = false, backdrop = Backdrop.BURST, backdropColor = EdgeColor.YELLOW)),
        Preset("retro", "Retro", Style(look = Look.RETRO, edge = Edge.DOUBLE, edgeColor = EdgeColor.YELLOW, shadow = true)),
        Preset("sketch", "Sketch", Style(look = Look.PENCIL, edge = Edge.THICK, edgeColor = EdgeColor.WHITE, outline = true, shadow = true)),
        Preset("noir", "Noir", Style(look = Look.NOIR, edge = Edge.THICK, edgeColor = EdgeColor.BLACK, shadow = false, backdrop = Backdrop.TILE, backdropColor = EdgeColor.WHITE)),
        Preset("clean", "Clean", Style(edge = Edge.NONE, shadow = true)),
    )

    /** A caption is at most 24 characters, like the iPhone. */
    const val MAX_CAPTION = 24
    fun caption(raw: String): String = raw.take(MAX_CAPTION)

    /** A preset stays picked only while the style still matches it (fine-tuning un-picks it). The caption doesn't count. */
    fun matches(p: Preset, s: Style): Boolean = p.style.copy(caption = s.caption) == s

    /** Sizes of every part of a sticker whose subject's long side is [side] px. */
    data class Layout(val edge: Float, val outline: Float, val double: Float, val glow: Float, val shadow: Float,
                      val captionH: Float, val backPad: Float, val margin: Float)

    fun layout(s: Style, side: Float): Layout {
        val edge = if (s.edge == Edge.NONE) 0f else side * (if (s.edge == Edge.THIN) 0.018f else 0.04f)
        val outline = if (s.outline) side * 0.012f else 0f
        val dbl = if (s.edge == Edge.DOUBLE) side * 0.03f else 0f
        val glow = if (s.glow) side * 0.06f else 0f
        val shadow = if (s.shadow) side * 0.035f else 0f
        val cap = if (s.caption.isBlank()) 0f else side * 0.22f
        val back = if (s.backdrop == Backdrop.NONE) 0f else side * 0.14f
        val margin = edge + outline + dbl + glow + shadow * 2 + back + side * 0.03f
        return Layout(edge, outline, dbl, glow, shadow, cap, back, margin)
    }

    // ---------------------------------------------------------------- moves

    enum class Motion(val title: String) {
        BOUNCE("Bounce"), JELLY("Jelly"), POP("Pop"), LOVE("Love"), LOL("LOL"), FLIP("Flip"), FLOAT("Float"), PARTY("Party"), DISCO("Disco");
        val id: String get() = name.lowercase()
    }

    /** The square chat apps show stickers at, and one loop: 24 frames at 16 a second (1.5 s). */
    const val CANVAS = 512
    const val FRAMES = 24
    const val DELAY_CS = 6           // 1/16 s, rounded to the 1/100 s a GIF can hold

    /** Where the sticker is at moment [p] (0 until 1) of the loop. Lift and dx are parts of the canvas side. */
    data class Pose(val dx: Double = 0.0, val lift: Double = 0.0, val angle: Double = 0.0, val sx: Double = 1.0, val sy: Double = 1.0, val skew: Double = 0.0)

    fun pose(m: Motion, p: Double): Pose {
        val tau = PI * 2
        return when (m) {
            Motion.BOUNCE -> {
                val q = (p * 2) % 1.0
                val u = sin(PI * q)
                val land = max(0.0, 0.22 - u) / 0.22
                val rise = cos(PI * q)
                Pose(lift = 0.17 * u.coerceAtLeast(0.0).pow(0.85), sx = 1 + 0.16 * land - 0.05 * u * abs(rise), sy = 1 - 0.16 * land + 0.07 * u * abs(rise))
            }
            Motion.JELLY -> {
                val w = sin(tau * p * 2)
                Pose(angle = 0.07 * sin(tau * p), skew = 0.14 * w, sx = 1 + 0.06 * sin(tau * p * 2 + PI / 2), sy = 1 - 0.06 * sin(tau * p * 2 + PI / 2))
            }
            Motion.POP -> {
                val s = when {
                    p < 0.42 -> { val t = p / 0.42; 1 - exp(-5.5 * t) * cos(13 * t) * 0.78 }
                    p < 0.86 -> 1 + 0.025 * sin(tau * (p - 0.42) / 0.44)
                    else -> { val t = (p - 0.86) / 0.14; 1 - 0.78 * t * t }
                }
                Pose(sx = s, sy = s, angle = if (p < 0.42) 0.10 * exp(-5 * p / 0.42) * sin(16 * p / 0.42) else 0.0)
            }
            Motion.LOVE -> {
                val q = (p * 2) % 1.0
                val beat = 0.09 * exp(-((q - 0.12) / 0.06).pow(2)) + 0.06 * exp(-((q - 0.32) / 0.06).pow(2))
                Pose(sx = 1 + beat, sy = 1 + beat, angle = 0.03 * sin(tau * p))
            }
            Motion.LOL -> {
                val env = if (p < 0.6) sin(PI * p / 0.6) else 0.0
                Pose(dx = 0.035 * env * sin(tau * p * 9),
                    angle = 0.09 * env * sin(tau * p * 9 + 0.6) + (if (p >= 0.6) -0.04 * sin(PI * (p - 0.6) / 0.4) else 0.0),
                    sx = 1 + 0.03 * env, sy = 1 - 0.03 * env)
            }
            Motion.FLIP -> {
                val air = ((p - 0.14) / 0.72).coerceIn(0.0, 1.0)
                val u = sin(PI * air)
                val e = air * air * (3 - 2 * air)
                val ground = if (air == 0.0 || air == 1.0) 1.0 else max(0.0, 0.18 - u) / 0.18
                val crouch = if (p < 0.14) sin(PI * p / 0.14) else if (p > 0.86) sin(PI * (p - 0.86) / 0.14) else 0.0
                Pose(lift = 0.22 * u, angle = tau * e, sx = 1 + 0.14 * crouch * ground, sy = 1 - 0.14 * crouch * ground)
            }
            Motion.FLOAT -> Pose(lift = 0.035 * sin(tau * p), angle = 0.035 * sin(tau * p + PI / 3))
            Motion.PARTY -> {
                val q = (p * 2) % 1.0
                Pose(lift = 0.045 * sin(PI * q), angle = 0.06 * sin(tau * p), sx = 1 + 0.03 * sin(tau * p * 2), sy = 1 - 0.03 * sin(tau * p * 2))
            }
            Motion.DISCO -> Pose(angle = 0.07 * sin(tau * p * 2), dx = 0.02 * sin(tau * p))
        }
    }

    /** Moves that hop off the ground (they need headroom and a shadow under them). */
    fun hops(m: Motion): Boolean = m == Motion.BOUNCE || m == Motion.FLIP

    /** How much of the canvas the sticker's long side takes for each move (a flip turns a whole circle, so it's smaller). */
    fun box(m: Motion): Double = when {
        m == Motion.FLIP -> 0.52
        hops(m) -> 0.64
        m == Motion.PARTY || m == Motion.LOVE -> 0.68
        else -> 0.72
    }

    /** A tiny repeatable random, so confetti and hearts fall the same way every time (the iPhone's Seeded). */
    class Seeded(seed: Long) {
        private var s: Long = seed
        fun next(): Double {
            s = s * 6364136223846793005L + 1442695040888963407L
            return ((s ushr 33) % 10_000L).toDouble() / 10_000.0
        }
    }

    data class Confetto(val x: Double, val phase: Double, val speed: Double, val spin: Double, val w: Double, val color: Long, val front: Boolean, val sway: Double)
    private val confettiColors = longArrayOf(0xFFFF2D55, 0xFFFFCC00, 0xFF30B0C7, 0xFFAF52DE, 0xFFFF9500, 0xFF34C759, 0xFF007AFF)

    fun confetti(side: Double): List<Confetto> {
        val r = Seeded(42)
        return (0 until 34).map { k ->
            Confetto(r.next(), r.next(), if (r.next() < 0.5) 1.0 else 2.0, if (r.next() < 0.5) 1.0 else -2.0,
                side * (0.018 + 0.016 * r.next()), confettiColors[k % confettiColors.size], k % 4 == 0, r.next())
        }
    }

    /** Where a confetto is at [p]: it falls a whole number of screens a loop, so the loop has no seam. */
    fun confettoY(c: Confetto, p: Double, side: Double): Double = ((p * c.speed + c.phase) % 1.0) * side * 1.15 - side * 0.08

    data class Heart(val x: Double, val phase: Double, val size: Double, val color: Long, val front: Boolean, val sway: Double)
    fun hearts(side: Double): List<Heart> {
        val r = Seeded(7)
        val colors = longArrayOf(0xFFFF3B6B, 0xFFFF739E, 0xFFED1C4D)
        val xs = doubleArrayOf(0.1, 0.24, 0.78, 0.9, 0.16, 0.84, 0.5)
        return xs.mapIndexed { k, x ->
            Heart(x, k.toDouble() / xs.size + r.next() * 0.05, side * (0.06 + 0.04 * r.next()), colors[k % colors.size], k % 3 == 1, r.next())
        }
    }

    // ---------------------------------------------------------------- words

    /** Sticker words that fit what's in the photo (the phone's own labeller names it). Same choices as the iPhone. */
    fun ideas(labels: List<String>, faces: Int): List<String> {
        val ls = labels.map { it.lowercase() }
        fun has(w: List<String>) = ls.any { l -> w.any { l.contains(it) } }
        return when {
            has(listOf("dog", "puppy")) -> listOf("Good boy!", "Walkies?", "Treat please", "Best friend")
            has(listOf("cat", "kitten")) -> listOf("Nope.", "Feed me", "Not today", "Purrfect")
            has(listOf("food", "dish", "meal", "dessert", "cake", "pizza", "fruit", "drink", "coffee")) -> listOf("Yum!", "Dinner's ready", "Feed me", "Chef's kiss")
            has(listOf("flower", "plant", "beach", "mountain", "sky", "sunset", "tree")) -> listOf("Wish you were here", "Vibes", "Happy place", "Wow")
            faces > 1 -> listOf("Squad", "Miss you all", "Yay!", "Love you")
            faces == 1 -> listOf("LOL", "On my way", "Thank you!", "Miss you")
            else -> listOf("LOL", "Yay!", "Wow", "Thank you!")
        }
    }

    // ---------------------------------------------------------------- printable sheet

    /** A4 at 72 dpi, 12 stickers of about 6 cm, 3 across. A short pack repeats to fill the page; a big one runs on. */
    const val SHEET_PER_PAGE = 12
    data class Cell(val page: Int, val x: Float, val y: Float, val size: Float, val sticker: Int)

    fun sheet(count: Int): List<Cell> {
        if (count <= 0) return emptyList()
        val pw = 595f; val ph = 842f; val margin = 32f; val gap = 18f; val cols = 3; val footer = 22f
        val cell = (pw - margin * 2 - gap * (cols - 1)) / cols
        val rows = SHEET_PER_PAGE / cols
        val top = margin + max(0f, (ph - footer - margin * 2 - (cell * rows + gap * (rows - 1))) / 2)
        val slots = ((count + SHEET_PER_PAGE - 1) / SHEET_PER_PAGE) * SHEET_PER_PAGE
        return (0 until slots).map { i ->
            val slot = i % SHEET_PER_PAGE
            Cell(i / SHEET_PER_PAGE, margin + (slot % cols) * (cell + gap), top + (slot / cols) * (cell + gap), cell, i % count)
        }
    }

    // ---------------------------------------------------------------- WhatsApp pack

    /** WhatsApp takes a pack of 3 to 30 stickers. */
    const val PACK_MIN = 3
    const val PACK_MAX = 30
    const val STATIC_LIMIT = 100 * 1024
    const val ANIMATED_LIMIT = 500 * 1024

    /**
     * Which preset each slot of a WhatsApp pack is drawn in, so even one sticker makes a full pack: the person's own
     * style first for every sticker, then (only when there are fewer than three) the same stickers in the next styles.
     * Pairs of (subject index, preset index or -1 for the person's own style).
     */
    fun packPlan(subjects: Int, chosenPreset: Int): List<Pair<Int, Int>> {
        if (subjects <= 0) return emptyList()
        val out = ArrayList<Pair<Int, Int>>()
        for (i in 0 until min(subjects, PACK_MAX)) out.add(i to -1)
        var k = 1
        while (out.size < PACK_MIN) {
            val preset = Math.floorMod((if (chosenPreset < 0) 0 else chosenPreset) + k, presets.size)
            out.add((out.size % subjects) to preset)
            k++
        }
        return out
    }

    /** A pack id WhatsApp accepts: letters, digits, _ - . and spaces only. */
    fun packId(nowMillis: Long): String = "tenzy_$nowMillis"

    /** One to three emoji for each sticker (WhatsApp asks for them), picked from the words or the photo. */
    fun emojis(caption: String, labels: List<String>): List<String> {
        val c = caption.lowercase(); val ls = labels.map { it.lowercase() }
        fun any(vararg w: String) = w.any { c.contains(it) || ls.any { l -> l.contains(it) } }
        return when {
            any("love", "miss") -> listOf("❤️", "😍")
            any("lol", "ha", "funny") -> listOf("😂", "🤣")
            any("dog", "puppy", "good boy") -> listOf("🐶", "❤️")
            any("cat", "kitten", "purr") -> listOf("🐱", "😼")
            any("yum", "food", "cake", "pizza", "dinner") -> listOf("😋", "🍕")
            any("thank") -> listOf("🙏", "😊")
            any("yay", "party", "wow") -> listOf("🎉", "😮")
            else -> listOf("😀", "👍")
        }
    }

    // ---------------------------------------------------------------- GIF with a see-through background

    /** Alpha below this is see-through in a GIF (a GIF has no half-see-through, so the soft edge becomes a hard one). */
    const val GIF_ALPHA_CUT = 128
    fun gifTransparent(argb: Int): Boolean = (argb ushr 24) < GIF_ALPHA_CUT
}
