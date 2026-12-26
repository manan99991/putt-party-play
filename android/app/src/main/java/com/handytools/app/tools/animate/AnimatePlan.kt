package com.handytools.app.tools.animate

/**
 * Animate's plan — the same styles, timings and phases as the iPhone version (ios/HandyTools/Engines/Animate.swift),
 * so a video made from the same photos plays the same on both phones. Pure Kotlin: unit-tested on the JVM.
 */
object AnimatePlan {
    enum class Group(val title: String) { SMOOTH("Smooth"), PAPER("Paper & film"), THREE_D("3D"), FUN("Fun") }

    enum class Style(val id: String, val title: String, val blurb: String, val group: Group) {
        KEN_BURNS("kenBurns", "Ken Burns", "Slow cinematic pan and zoom", Group.SMOOTH),
        CROSSFADE("crossfade", "Crossfade", "Soft dissolve between photos", Group.SMOOTH),
        SLIDE("slide", "Slide", "Each photo pushes the last away", Group.SMOOTH),
        ZOOM_PULSE("zoomPulse", "Beat zoom", "Punchy zoom cuts with a flash", Group.FUN),
        POLAROID("polaroid", "Polaroid stack", "Prints drop onto a pile", Group.PAPER),
        CUBE("cube", "3D cube", "Photos turn like a spinning cube", Group.THREE_D),
        FILM_STRIP("filmStrip", "Film strip", "A strip of film rolls past", Group.PAPER),
        FLIPBOOK("flipbook", "Flipbook", "Pages riffle past with a real page curl", Group.PAPER),
        BOOMERANG("boomerang", "Boomerang", "Back-and-forth loop — great for bursts", Group.SMOOTH),
        PAGE_TURN("pageTurn", "Page turn", "Each photo is a page you turn, curl and shadow", Group.PAPER),
        FOLD("fold", "Fold", "Folds away like a paper fan", Group.PAPER),
        COPY_MACHINE("copyMachine", "Scanner", "A light bar sweeps the next photo in", Group.PAPER),
        CARD_FLIP("cardFlip", "Card flip", "Each photo flips over like a card", Group.THREE_D),
        CAROUSEL("carousel", "Carousel", "Photos ride round on a 3D carousel", Group.THREE_D),
        DOORS("doors", "Doors", "Opens like double doors onto the next photo", Group.THREE_D),
        WHOOSH("whoosh", "Whoosh", "Zooms through with motion blur", Group.SMOOTH),
        LIGHT_LEAK("lightLeak", "Light leak", "Warm film light washes between photos", Group.SMOOTH),
        RIPPLE("ripple", "Ripple", "A ripple spreads like a drop in water", Group.FUN),
        SWIRL("swirl", "Swirl", "Twists into the next photo", Group.FUN),
        PIXELATE("pixelate", "Pixelate", "Breaks into pixels and back", Group.FUN),
        GLITCH("glitch", "Glitch", "Digital glitch cuts", Group.FUN),
        IRIS("iris", "Iris", "A circle opens onto the next photo", Group.FUN),
        HEART("heart", "Heart", "A heart opens onto the next photo", Group.FUN),
        BLINDS("blinds", "Blinds", "Slats swipe across", Group.FUN),
        SHATTER("shatter", "Shatter", "Breaks into pieces", Group.FUN),
        DUST("dust", "Dust", "Crumbles away like dust", Group.FUN);

        /** Drawn as a real lit 3D scene (camera, lights, shadows, solid objects) rather than a flat transition. */
        val is3D get() = this in setOf(CUBE, FLIPBOOK, CARD_FLIP, DOORS, CAROUSEL, POLAROID, PAGE_TURN, SHATTER, FILM_STRIP, FOLD,
            PIXELATE, BLINDS, KEN_BURNS, CROSSFADE, WHOOSH, ZOOM_PULSE, SLIDE, LIGHT_LEAK, RIPPLE, SWIRL, IRIS, HEART, DUST, GLITCH, COPY_MACHINE)

        companion object { fun of(id: String) = entries.firstOrNull { it.id == id } }
    }

    enum class Pace(val title: String, val factor: Double) { RELAXED("Relaxed", 1.4), NORMAL("Normal", 1.0), QUICK("Quick", 0.65) }
    enum class Framing(val title: String) { FILL("Fill the frame"), FIT("Show whole photo") }

    data class Format(val id: String, val name: String, val width: Int, val height: Int, val ratio: String)
    val FORMATS = listOf(
        Format("reels", "Reels · TikTok · Shorts", 1080, 1920, "9:16"),
        Format("square", "Square post", 1080, 1080, "1:1"),
        Format("portrait", "Portrait post", 1080, 1350, "4:5"),
        Format("youtube", "YouTube (wide)", 1920, 1080, "16:9"),
    )
    fun format(id: String) = FORMATS.firstOrNull { it.id == id } ?: FORMATS[0]

    data class Settings(
        val style: Style = Style.KEN_BURNS,
        val format: Format = FORMATS[0],
        val framing: Framing = Framing.FILL,
        val pace: Pace = Pace.NORMAL,
        val fadeIn: Boolean = true,
        /** When a song is added and "sync to the beat" is on: the beat length in seconds. Cuts snap to whole beats. */
        val beatPeriod: Double? = null,
        /** How long each photo stays, chosen by the person; null lets the style and the number of photos decide. */
        val secondsEach: Double? = null,
        /** Words on each photo, by its place; missing or empty means none. */
        val words: List<String> = emptyList(),
    )

    /** Which of the person's photos is on at a frame, and how clear its words are (they come and go with it, never over a change). */
    fun wordsAt(frame: Int, tl: Timeline, s: Settings, photos: Int): Pair<Int, Double>? {
        if (s.words.isEmpty() || photos <= 0 || s.style == Style.BOOMERANG) return null
        val ph = phase(frame, tl) as? Phase.Hold ?: return null
        val p = ph.k % photos
        if (p !in s.words.indices || s.words[p].isBlank()) return null
        val t = ph.u * tl.hold; val soft = minOf(0.35, tl.hold * 0.25)
        val a = if (ph.k == tl.count - 1) minOf(1.0, t / soft) else minOf(1.0, t / soft, (tl.hold - t) / soft)
        return p to a.coerceIn(0.0, 1.0)
    }

    /**
     * Settings shaped to the photos (the iPhone's Animate.settings(for:style:)): the format nearest the first photo's
     * shape, and the whole photo shown when it is far from that shape. [sizes] are the photos' width and height.
     */
    fun settingsFor(sizes: List<Pair<Int, Int>>, style: Style): Settings {
        val first = sizes.firstOrNull() ?: return Settings(style = style)
        if (first.first <= 0 || first.second <= 0) return Settings(style = style)
        val r = first.second.toDouble() / first.first
        val id = if (r > 1.5) "reels" else if (r > 1.12) "portrait" else if (r > 0.85) "square" else "youtube"
        val f = format(id)
        val target = f.height.toDouble() / f.width
        return Settings(style = style, format = f, framing = if (kotlin.math.abs(r - target) / target < 0.2) Framing.FILL else Framing.FIT)
    }

    fun suggestedStyle(count: Int): Style = when {
        count <= 1 -> Style.KEN_BURNS
        count == 2 -> Style.SLIDE
        count <= 8 -> Style.KEN_BURNS
        else -> Style.ZOOM_PULSE
    }

    data class Timeline(val fps: Int, val hold: Double, val trans: Double, val count: Int, val frameCount: Int) {
        val seconds get() = frameCount.toDouble() / fps
    }

    fun timeline(count: Int, s: Settings, fps: Int = 30): Timeline {
        val n = maxOf(1, count)
        val f = s.pace.factor
        if (s.style == Style.BOOMERANG) {
            val per = maxOf(2, Math.round(4 * f).toInt())
            val cycle = maxOf(1, 2 * n - 2)
            return Timeline(fps, per.toDouble() / fps, 0.0, n, cycle * per * 3)
        }
        val baseHold = if (n == 1) 5.0 else if (n <= 3) 2.6 else if (n <= 8) 2.0 else 1.3
        var hold = (if (s.style == Style.FLIPBOOK) 0.35 else baseHold) * f
        var trans = when (s.style) {
            Style.ZOOM_PULSE, Style.GLITCH -> 0.3
            Style.FLIPBOOK, Style.WHOOSH -> 0.45
            Style.CROSSFADE, Style.KEN_BURNS, Style.CAROUSEL, Style.IRIS, Style.PIXELATE, Style.BLINDS -> 0.7
            Style.CUBE, Style.CARD_FLIP, Style.FOLD, Style.SWIRL, Style.HEART, Style.SHATTER -> 0.85
            Style.PAGE_TURN, Style.DOORS, Style.COPY_MACHINE, Style.LIGHT_LEAK, Style.RIPPLE, Style.DUST -> 1.05
            else -> 0.5
        } * f
        // The person's own time a photo covers its rest and its change; a short one makes the change quicker too.
        s.secondsEach?.let { each -> trans = minOf(trans, each * 0.45); hold = maxOf(0.1, each - (if (n > 1) trans else 0.0)) }
        // Music on the beat: make each photo last a whole number of beats, so every cut lands on the beat.
        val beat = s.beatPeriod
        if (beat != null && beat > 0.05) {
            val seg = hold + trans
            val beats = maxOf(1, Math.round(seg / beat).toInt())
            val snapped = beats * beat
            val transFrac = (if (seg > 0) trans / seg else 0.4).coerceIn(0.2, 0.6)
            trans = snapped * transFrac
            hold = snapped - trans
        }
        val total = n * hold + (n - 1) * trans
        return Timeline(fps, hold, trans, n, maxOf(1, Math.round(total * fps).toInt()))
    }

    /** Where a frame falls: resting on photo k (progress u) or moving from k to k+1 (progress v). */
    sealed class Phase { abstract val k: Int
        data class Hold(override val k: Int, val u: Double) : Phase()
        data class Move(override val k: Int, val v: Double) : Phase()
    }

    fun phase(frame: Int, tl: Timeline): Phase {
        val t = frame.toDouble() / tl.fps
        val seg = tl.hold + tl.trans
        val k = minOf(tl.count - 1, (t / maxOf(seg, 0.0001)).toInt())
        val local = t - k * seg
        if (local < tl.hold || k == tl.count - 1 || tl.trans <= 0) return Phase.Hold(k, minOf(1.0, local / maxOf(tl.hold, 0.0001)))
        return Phase.Move(k, minOf(1.0, (local - tl.hold) / tl.trans))
    }

    /** The photos in play order: a flipbook riffles round and round (ending on the first page so it loops) until it
     *  lasts ~6 s; everything else plays each photo once. Returns indexes into the picked photos. */
    fun sequence(n: Int, s: Settings): List<Int> {
        if (s.style != Style.FLIPBOOK || n < 2) return (0 until n).toList()
        val per = 0.8 * s.pace.factor
        val rounds = maxOf(1, minOf(6, Math.ceil(6 / (per * n)).toInt()))
        return (0 until rounds).flatMap { 0 until n }.take(80) + 0
    }

    /** Boomerang: which photo a frame shows (forward then back, round and round). */
    fun boomerangIndex(frame: Int, n: Int, tl: Timeline): Int {
        if (n <= 1) return 0
        val per = maxOf(1, Math.round(tl.hold * tl.fps).toInt())
        val cycle = 2 * n - 2
        val pos = (frame / per) % cycle
        return if (pos < n) pos else cycle - pos
    }

    fun ease(t: Double) = t * t * (3 - 2 * t)
    fun even(x: Int) = maxOf(2, (x / 2) * 2)
}
