package com.handytools.app.tools.scenes

import kotlin.math.max
import kotlin.math.min

/**
 * Put Me In… on Android (the iPhone draws a brand-new cartoon with Apple's on-device image model, which Android
 * doesn't have). Here the person is cut out of their own photo on the phone and dropped into a drawn scene — jail
 * bars, a bull chase, a wanted poster, outer space — as a cartoon or as themselves, with the scene's props in front
 * and behind. Nothing is uploaded and no face is changed. The catalogue and the placement maths are pure.
 */
object Scenes {
    /** Where the person stands in the scene: centre x and the bottom of their picture, as fractions; and how tall. */
    data class Spot(val cx: Float, val bottom: Float, val height: Float, val tilt: Float = 0f)
    data class Scene(val id: String, val emoji: String, val name: String, val group: String, val spot: Spot, val caption: String = "")
    data class Group(val id: String, val title: String)

    val groups = listOf(Group("funny", "Funny"), Group("action", "Action"), Group("love", "Romantic"), Group("scary", "Scary"), Group("fame", "Famous"))

    val all = listOf(
        Scene("toilet", "🚽", "On the toilet", "funny", Spot(0.5f, 0.78f, 0.62f), "Occupied!"),
        Scene("jail", "🚔", "In jail", "funny", Spot(0.5f, 0.92f, 0.78f), "Tenzy County Jail · 0451"),
        Scene("bull", "🐂", "Chased by a bull", "funny", Spot(0.3f, 0.95f, 0.62f, -6f), "RUN!"),
        Scene("wanted", "🤠", "Wanted poster", "funny", Spot(0.5f, 0.74f, 0.48f), "For eating the last cookie"),
        Scene("pilot", "✈️", "Flying a plane", "action", Spot(0.5f, 0.82f, 0.6f), "Your captain speaking…"),
        Scene("fire", "🔥", "This is fine", "action", Spot(0.42f, 0.95f, 0.66f), "This is fine."),
        Scene("shark", "🦈", "Shark chase", "action", Spot(0.38f, 0.62f, 0.5f, -8f), "Swim faster!"),
        Scene("dino", "🦖", "Dinosaur run", "action", Spot(0.3f, 0.96f, 0.6f, -5f), "Don't look back!"),
        Scene("hero", "🦸", "Superhero", "action", Spot(0.52f, 0.7f, 0.55f, -18f), "Up, up and away!"),
        Scene("space", "🚀", "In space", "action", Spot(0.5f, 0.78f, 0.5f, 14f), "One small step…"),
        Scene("dinner", "🕯️", "Candlelit dinner", "love", Spot(0.5f, 0.74f, 0.6f), "Table for two"),
        Scene("paris", "🗼", "In Paris", "love", Spot(0.36f, 0.96f, 0.62f), "Bonjour, Paris!"),
        Scene("proposal", "💍", "The proposal", "love", Spot(0.42f, 0.95f, 0.66f), "Will you…?"),
        Scene("haunted", "👻", "Haunted house", "scary", Spot(0.45f, 0.96f, 0.64f), "Did you hear that?"),
        Scene("zombie", "🧟", "Zombie", "scary", Spot(0.5f, 0.96f, 0.66f), "Braaains…"),
        Scene("vampire", "🧛", "Vampire", "scary", Spot(0.5f, 0.96f, 0.68f), "I vant to be alone"),
        Scene("carpet", "📸", "Red carpet", "fame", Spot(0.5f, 0.96f, 0.72f), "A star is born"),
        Scene("rock", "🎸", "Rock star", "fame", Spot(0.5f, 0.92f, 0.66f), "Encore!"),
        Scene("lottery", "💰", "Won the lottery", "fame", Spot(0.5f, 0.94f, 0.66f), "JACKPOT!"),
        Scene("island", "🏝️", "Desert island", "fame", Spot(0.5f, 0.7f, 0.42f), "Help!"),
    )

    fun inGroup(g: String) = all.filter { it.group == g }

    /** A different scene from the last one, for "Surprise me". */
    fun surprise(current: String?, pick: (Int) -> Int): Scene {
        val pool = all.filter { it.id != current }
        return pool[pick(pool.size).coerceIn(0, pool.size - 1)]
    }

    /**
     * Where the cut-out person goes on a [w] x [h] scene: scaled to the spot's height (never wider than 80% of the
     * scene), centred on the spot, standing on its bottom line. Returns left, top, width, height in pixels.
     */
    fun place(spot: Spot, w: Int, h: Int, personW: Int, personH: Int): IntArray {
        if (personW <= 0 || personH <= 0) return intArrayOf(0, 0, 0, 0)
        var ph = spot.height * h
        var pw = ph * personW / personH
        if (pw > w * 0.8f) { pw = w * 0.8f; ph = pw * personH / personW }
        val left = spot.cx * w - pw / 2
        val top = spot.bottom * h - ph
        return intArrayOf(left.toInt(), top.toInt(), pw.toInt(), ph.toInt())
    }

    /** The tight box around the person in a cut-out (alpha above [threshold]); null if nobody's there. */
    fun alphaBounds(alpha: IntArray, w: Int, h: Int, threshold: Int = 40): IntArray? {
        var l = w; var t = h; var r = -1; var b = -1
        for (y in 0 until h) for (x in 0 until w) if (alpha[y * w + x] > threshold) { l = min(l, x); r = max(r, x); t = min(t, y); b = max(b, y) }
        return if (r < l || b < t) null else intArrayOf(l, t, r - l + 1, b - t + 1)
    }

    /** Cartoon colours: each channel rounded to [levels] flat steps, so skin and clothes read as painted. */
    fun posterize(argb: Int, levels: Int = 6): Int {
        val step = 255f / (levels - 1)
        fun q(c: Int) = (Math.round(c / step) * step).toInt().coerceIn(0, 255)
        return (argb and 0xFF000000.toInt()) or (q((argb shr 16) and 0xFF) shl 16) or (q((argb shr 8) and 0xFF) shl 8) or q(argb and 0xFF)
    }

    /** How bright a pixel is (0–255), for the ink outline. */
    fun luma(argb: Int): Int = (((argb shr 16) and 0xFF) * 299 + ((argb shr 8) and 0xFF) * 587 + (argb and 0xFF) * 114) / 1000
}
