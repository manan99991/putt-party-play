package com.handytools.app.tools.power

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pro Camera's thinking, ported from the iPhone's SceneSense, VideoScene, FilmingCoach and ShotGuide: read what the
 * lens sees (labels, faces, brightness, highlights, warmth, motion, how the phone is held), decide the scene, give the
 * one most useful tip, and walk a guided job shot by shot. All pure, so every rule is unit-tested.
 */
object ProSense {
    data class Signals(
        val labels: Map<String, Float> = emptyMap(),
        val faces: Int = 0,
        val faceArea: Double = 0.0,
        val faceCenterX: Double? = null, val faceCenterY: Double? = null,
        val meanLuma: Double = 0.5,
        val highlights: Double = 0.0,
        val shadows: Double = 0.0,
        val warmth: Double = 0.0,
        val centerVsEdge: Double = 0.0,
        val iso: Double = 100.0,
        val shutter: Double = 1.0 / 60,
        val motion: Double = 0.0,
        val shake: Double = 0.0,
        val tilt: Double = 0.0,
        val hour: Int = 12,
        val textBoxes: Int = 0,
        val sunHeight: Double? = null,
        val pointing: Double = 0.0,
    )

    enum class Look(val title: String) {
        PRO("Pro"), NATURAL("As shot"), GOLDEN("Golden"), WARM("Warm"), COOL("Cool"), VIVID("Vivid"), DRAMATIC("Dramatic"),
        SOFT("Soft glow"), MONO("Black & white"), SILHOUETTE("Silhouette"), CRISP("Crisp")
    }

    enum class Scene(val title: String, val button: String, val why: String) {
        SUNSET("Sunset spotted", "Take the best sunset shot", "Warmer colour and a slightly darker exposure so the sky keeps its glow."),
        STARS("Night sky spotted", "Take the best night-sky shot", "Long exposure and focus set to the far distance."),
        NIGHT("It's dark — night mode", "Take the best night photo", "Brighter exposure; the phone stacks frames to keep it clean."),
        PORTRAIT("Portrait spotted", "Take the best portrait", "Focus and exposure follow the face."),
        GROUP("Group photo spotted", "Take the best group photo", "Fast enough to catch everyone, exposure balanced across faces."),
        PET("Pet spotted", "Take the best pet photo", "Faster shutter so a moving pet stays sharp."),
        FOOD("Food spotted", "Take the best food photo", "A touch brighter and warmer, so it looks as good as it tastes."),
        DOCUMENT("Page spotted", "Take the clearest page photo", "Sharp, even exposure so every word reads."),
        SNOW_BEACH("Bright snow or beach", "Take the best bright-scene shot", "Brighter exposure so white looks white, not grey."),
        BACKLIT("Strong light behind", "Take the best shot into the light", "Exposure lifted so your subject isn't a dark shape."),
        ACTION("Movement spotted", "Freeze the action", "Shutter never slower than 1/500 s — motion freezes."),
        LANDSCAPE("Landscape spotted", "Take the best landscape", "Slightly darker exposure to keep detail in the sky."),
        CLOSEUP("Close-up spotted", "Take the best close-up", "Focus on the nearest detail."),
        INDOOR("Indoor light", "Take the best indoor photo", "Exposure and colour balanced for indoor light."),
        EVERYDAY("Ready", "Take the best photo", "The camera's own best automatic settings.");

        val looks: List<Look> get() = when (this) {
            SUNSET -> listOf(Look.PRO, Look.NATURAL, Look.GOLDEN, Look.DRAMATIC, Look.SILHOUETTE)
            PORTRAIT, GROUP -> listOf(Look.PRO, Look.NATURAL, Look.SOFT, Look.WARM, Look.MONO)
            FOOD -> listOf(Look.PRO, Look.NATURAL, Look.WARM, Look.VIVID)
            LANDSCAPE, SNOW_BEACH -> listOf(Look.PRO, Look.NATURAL, Look.VIVID, Look.DRAMATIC, Look.MONO)
            NIGHT, STARS -> listOf(Look.PRO, Look.NATURAL, Look.COOL, Look.DRAMATIC)
            DOCUMENT -> listOf(Look.PRO, Look.NATURAL, Look.CRISP)
            else -> listOf(Look.PRO, Look.NATURAL, Look.VIVID, Look.WARM, Look.MONO)
        }

        /** How the camera is set for this scene: exposure nudge (EV), the slowest shutter allowed (s, null = the
         *  camera's own), and whether to let it go long for the dark. Same choices as the iPhone's applyScene. */
        val ev: Double get() = when (this) {
            SUNSET -> -0.3; LANDSCAPE -> -0.3; NIGHT, INDOOR -> 0.3; STARS -> 0.7; FOOD -> 0.3; SNOW_BEACH, BACKLIT -> 0.7; else -> 0.0
        }
        val slowestShutter: Double? get() = when (this) {
            ACTION -> 1.0 / 500; GROUP, PET -> 1.0 / 250; DOCUMENT -> 1.0 / 125; else -> null
        }
        val longForDark: Boolean get() = this == NIGHT || this == STARS || this == INDOOR
        val showsLevel: Boolean get() = this in setOf(SUNSET, LANDSCAPE, SNOW_BEACH, STARS, EVERYDAY, DOCUMENT, BACKLIT)
    }

    /** Which scene this is. Order matters: the more specific reading wins. */
    fun scene(s: Signals): Scene {
        fun lab(keys: List<String>, min: Float = 0.3f) = s.labels.any { (k, v) -> v >= min && keys.any { k.lowercase().contains(it) } }
        if (s.textBoxes >= 4 && (lab(listOf("document", "text", "paper", "receipt", "handwriting", "whiteboard", "poster", "menu"), 0.3f) || s.textBoxes >= 10)) return Scene.DOCUMENT
        if (s.faces >= 2) return Scene.GROUP
        if (s.faces == 1 && s.faceArea >= 0.02) return Scene.PORTRAIT
        if (lab(listOf("dog", "cat", "puppy", "kitten", "pet", "animal"), 0.35f)) return Scene.PET
        if (lab(listOf("food", "meal", "dish", "dessert", "cake", "pizza", "salad", "sushi", "burger", "fruit", "bread", "cuisine"), 0.35f)) return Scene.FOOD
        val golden = s.sunHeight?.let { it in -4.0..10.0 } ?: (s.hour in 16..20 || s.hour in 5..8)
        if (lab(listOf("sunset", "sunrise"), 0.25f) || (golden && s.warmth > 0.12 && s.meanLuma in 0.15..0.75 && lab(listOf("sky", "cloud", "outdoor", "sea", "ocean", "horizon"), 0.2f))) return Scene.SUNSET
        val dark = s.meanLuma < 0.18 || (s.iso >= 1000 && s.shutter >= 1.0 / 30)
        if (dark && s.meanLuma < 0.1 && s.motion < 0.03 &&
            (lab(listOf("sky", "night", "star", "outdoor", "moon"), 0.2f) || ((s.hour >= 20 || s.hour <= 4) && s.iso >= 1600))) return Scene.STARS
        if (dark) return Scene.NIGHT
        if (lab(listOf("snow", "beach", "sand", "ski"), 0.3f) || (s.meanLuma > 0.75 && s.highlights > 0.1)) return Scene.SNOW_BEACH
        if (s.centerVsEdge < -0.2 && s.highlights > 0.08) return Scene.BACKLIT
        if (s.motion > 0.08) return Scene.ACTION
        if (lab(listOf("flower", "plant", "leaf", "insect", "macro", "petal"), 0.35f)) return Scene.CLOSEUP
        if (lab(listOf("sky", "mountain", "landscape", "outdoor", "tree", "forest", "water", "lake", "sea", "ocean", "field", "building", "city", "bridge"), 0.3f)) return Scene.LANDSCAPE
        if (s.iso >= 400) return Scene.INDOOR
        return Scene.EVERYDAY
    }

    /** The one most useful thing to tell the person right now, or null when the shot is good to go. */
    fun coach(s: Signals, scene: Scene): String? {
        val slow = s.shutter >= 1.0 / 30 || scene == Scene.NIGHT || scene == Scene.STARS
        if (s.shake > 0.6 && slow) return "Hold still — brace your elbows or lean on something."
        if (abs(s.tilt) > 2.5 && scene.showsLevel)
            return if (s.tilt > 0) "Tilt left a little — the horizon is crooked." else "Tilt right a little — the horizon is crooked."
        return when (scene) {
            Scene.PORTRAIT -> when {
                s.faceArea > 0.35 -> "Step back a little — you're very close to their face."
                s.faceCenterX != null && (s.faceCenterX < 0.15 || s.faceCenterX > 0.85 || (s.faceCenterY ?: 0.5) < 0.08) -> "Move so their face isn't at the edge of the frame."
                s.centerVsEdge < -0.2 -> "Light is behind them — I've brightened their face. Turning them toward the light is even better."
                else -> "Tap their face to lock focus, then shoot."
            }
            Scene.GROUP -> "Everyone in? Leave a little room around the edges."
            Scene.SUNSET -> if (s.highlights > 0.15) "The sun is very bright — I've darkened it to keep the colours." else "Put the horizon on the lower line for more sky."
            Scene.STARS -> "Rest the phone on something still — this one takes a few seconds."
            Scene.NIGHT -> "Hold still for a moment after you tap."
            Scene.PET -> "Get down to their eye level for the best shot."
            Scene.FOOD -> if (s.pointing < -0.8) "Straight from above — keep the phone flat so the plate stays round." else "Try straight from above, or a 45° angle near a window."
            Scene.DOCUMENT -> "Hold the phone flat above the page, filling the frame."
            Scene.ACTION -> "Follow the movement and tap — the shutter is set to freeze it."
            Scene.SNOW_BEACH -> "Bright scene — I've lifted the exposure so white stays white."
            Scene.BACKLIT -> "Strong light behind — I've lifted the exposure. Moving so the light is beside you helps too."
            Scene.LANDSCAPE -> when {
                s.pointing > 0.35 -> "Looking up — keep the phone upright so buildings don't lean."
                s.sunHeight != null && s.sunHeight > 0 && s.sunHeight < 12 -> "The sun is low — the best light of the day. Shoot now."
                else -> "Put the horizon on a line, not across the middle."
            }
            Scene.CLOSEUP -> "Get close and tap the detail you want sharp."
            Scene.INDOOR -> "Near a window is the best light indoors."
            Scene.EVERYDAY -> null
        }
    }

    /** A scene has to be seen twice running before the camera switches to it, so it doesn't flicker. */
    fun settle(history: List<Scene>, now: Scene, current: Scene): Scene =
        if (history.takeLast(2).let { it.size == 2 && it.all { s -> s == now } }) now else current

    /** The sun's height above the horizon, degrees (NOAA approximation), at a place and moment (ms since 1970). */
    fun sunHeight(latitude: Double, longitude: Double, atMs: Long): Double {
        val rad = Math.PI / 180
        val jd = atMs / 1000.0 / 86400 + 2440587.5
        val n = jd - 2451545.0
        val l = (280.46 + 0.9856474 * n) % 360
        val g = ((357.528 + 0.9856003 * n) % 360) * rad
        val lambda = (l + 1.915 * sin(g) + 0.02 * sin(2 * g)) * rad
        val eps = (23.439 - 0.0000004 * n) * rad
        val dec = asin(sin(eps) * sin(lambda))
        val ra = atan2(cos(eps) * sin(lambda), cos(lambda))
        val gmst = (18.697374558 + 24.06570982441908 * n) % 24
        val ha = gmst * 15 * rad + longitude * rad - ra
        val lat = latitude * rad
        return asin(sin(lat) * sin(dec) + cos(lat) * cos(dec) * cos(ha)) / rad
    }

    /** Which way the camera points, from gravity along the screen's axis (m/s²): −1 down, +1 up, 0 level. On Android
     *  the back camera looks along −Z, so a phone lying screen-up (camera down) reads z = +9.8. */
    fun pointing(gravityZ: Double): Double = (-gravityZ / 9.81).coerceIn(-1.0, 1.0)

    /** Degrees off level, however the phone is held (0 = level, + = turned clockwise). Android gravity: x, y in m/s². */
    fun tilt(gravityX: Double, gravityY: Double): Double {
        if (abs(gravityX) + abs(gravityY) < 3.0) return 0.0   // lying flat: no horizon to level
        val a = Math.toDegrees(atan2(-gravityX, gravityY))
        return a - (a / 90).roundToInt() * 90
    }

    data class Tones(val mean: Double, val highlights: Double, val shadows: Double, val warmth: Double, val centerVsEdge: Double)

    /** Brightness, highlights, shadows, warmth and centre-vs-edge from small ARGB pixels (row by row). */
    fun tones(argb: IntArray, w: Int, h: Int): Tones {
        if (w <= 0 || h <= 0 || argb.size < w * h) return Tones(0.5, 0.0, 0.0, 0.0, 0.0)
        var sum = 0.0; var hi = 0; var lo = 0; var warm = 0.0; var cSum = 0.0; var cN = 0; var eSum = 0.0; var eN = 0
        for (y in 0 until h) for (x in 0 until w) {
            val p = argb[y * w + x]
            val r = ((p shr 16) and 255) / 255.0; val g = ((p shr 8) and 255) / 255.0; val b = (p and 255) / 255.0
            val l = 0.299 * r + 0.587 * g + 0.114 * b
            sum += l; warm += r - b
            if (l > 0.97) hi++; if (l < 0.04) lo++
            val cx = abs(x.toDouble() / w - 0.5); val cy = abs(y.toDouble() / h - 0.5)
            if (cx < 0.2 && cy < 0.2) { cSum += l; cN++ } else if (cx > 0.35 || cy > 0.35) { eSum += l; eN++ }
        }
        val n = (w * h).toDouble()
        return Tones(sum / n, hi / n, lo / n, warm / n, (if (cN > 0) cSum / cN else 0.0) - (if (eN > 0) eSum / eN else 0.0))
    }

    /** Gray values (0…255) of small ARGB pixels. */
    fun gray(argb: IntArray): IntArray = IntArray(argb.size) { i ->
        val p = argb[i]; ((((p shr 16) and 255) * 299 + ((p shr 8) and 255) * 587 + (p and 255) * 114) / 1000)
    }

    /** How much two small gray copies differ, 0…1. */
    fun motion(a: IntArray, b: IntArray): Double {
        if (a.isEmpty() || a.size != b.size) return 0.0
        var d = 0L
        for (i in a.indices) d += abs(a[i] - b[i])
        return d.toDouble() / (a.size * 255.0)
    }

    fun shutterLabel(s: Double): String = when {
        !s.isFinite() || s <= 0 -> "—"
        s >= 1 -> "%.0f s".format(s)
        s >= 0.1 -> "%.1f s".format(s)
        else -> "1/${(1 / s).roundToInt()}"
    }

    /** A frame-averaged long exposure: running sums per channel, averaged at the end. Pure. */
    class Average(val w: Int, val h: Int) {
        private val r = LongArray(w * h); private val g = LongArray(w * h); private val b = LongArray(w * h)
        var frames = 0; private set
        fun add(argb: IntArray) {
            if (argb.size < w * h) return
            for (i in 0 until w * h) { val p = argb[i]; r[i] += ((p shr 16) and 255).toLong(); g[i] += ((p shr 8) and 255).toLong(); b[i] += (p and 255).toLong() }
            frames++
        }
        fun result(): IntArray {
            val n = frames.coerceAtLeast(1)
            return IntArray(w * h) { i -> (0xFF shl 24) or ((r[i] / n).toInt() shl 16) or ((g[i] / n).toInt() shl 8) or (b[i] / n).toInt() }
        }
    }

    /** White balance the camera can lock on Android (Camera2 presets — the closest real match to the iPhone's
     *  Kelvin slider), with the colour temperature each one stands for. */
    val whiteBalance = listOf("Auto" to 0, "Daylight" to 5500, "Cloudy" to 6500, "Shade" to 7500, "Tungsten" to 3200, "Fluorescent" to 4000)

    /** The frame-rate range that comes closest to what a video kind wants. Pure. */
    fun fpsFor(ranges: List<Pair<Int, Int>>, want: Pair<Int, Int>): Pair<Int, Int>? =
        ranges.minByOrNull { abs(it.first - want.first) * 2 + abs(it.second - want.second) }

    /** For photos: Android's auto-exposure can't be given a slowest shutter, but holding the frame rate up does the
     *  same job (30 fps = never slower than 1/30 s), and letting it fall lets dark scenes gather light. Pure. */
    fun photoFps(ranges: List<Pair<Int, Int>>, slowest: Double?, longForDark: Boolean): Pair<Int, Int>? = when {
        ranges.isEmpty() -> null
        slowest != null -> ranges.maxWith(compareBy<Pair<Int, Int>> { it.first }.thenBy { it.second })
        longForDark -> ranges.minWith(compareBy<Pair<Int, Int>> { it.first }.thenByDescending { it.second })
        else -> null
    }

    /** Long exposure lengths the iPhone offers (seconds). */
    val longSeconds = listOf(1, 2, 4, 8)
}

/** Filming kinds, as on the iPhone: frame rate, slowest shutter and steadying. */
enum class VideoScene(val title: String, val fps: Int, val why: String) {
    EVERYDAY("Everyday", 30, "30 frames a second, steadied, exposure and focus follow what's in the middle."),
    ACTION("Sports & kids", 60, "60 frames a second and a fast shutter, so running kids and a ball stay sharp — and slow-mo looks smooth."),
    NIGHT("Low light", 30, "Lets each frame gather as much light as it can and turns on low-light boost. Keep the phone still."),
    INTERVIEW("Interview", 30, "Focus and exposure stay on the face in the middle; steady and quiet. Get close to the person talking."),
    VLOG("Walk & talk", 30, "Strongest steadying for walking. Hold the phone at chest height and walk smoothly."),
    CINEMATIC("Cinematic", 24, "24 frames a second with a 1/48 shutter — the film look, with natural motion blur.");

    val maxShutter: Double get() = when (this) { ACTION -> 1.0 / 250; CINEMATIC -> 1.0 / 48; NIGHT -> 1.0 / fps; else -> 1.0 / 60 }
    val steadied: Boolean get() = true
    /** The frame-rate range to ask for: fixed for a look, allowed to drop in the dark so frames gather light. */
    val fpsRange: Pair<Int, Int> get() = when (this) { NIGHT -> 15 to 30; else -> fps to fps }
}

/** One tip at a time while filming, most important first. Pure. */
object FilmingCoach {
    data class Reading(val brightness: Double, val clipped: Double, val upright: Boolean, val shake: Double,
                       val recording: Boolean, val seconds: Double, val scene: VideoScene)

    fun tip(r: Reading): String? {
        if (r.shake > 1.6) return if (r.scene == VideoScene.VLOG) "Slow down — smooth steps keep it watchable." else "Hold steady — move the phone slower."
        if (r.brightness < 0.12) return if (r.scene == VideoScene.NIGHT) "Very dark — rest the phone on something steady." else "Too dark — find more light or switch to Low light."
        if (r.clipped > 0.12) return "The bright part is blown out — tap it to expose for it."
        if (r.upright && !r.recording && r.scene != VideoScene.VLOG) return "Turn the phone sideways for a video that fills TVs and YouTube."
        if (r.recording && r.seconds > 0 && r.seconds < 3) return "Keep going — clips under 3 seconds feel too short."
        if (r.scene == VideoScene.INTERVIEW && !r.recording) return "Get close: the mic is on the phone, so 1 metre from the speaker sounds best."
        return null
    }

    fun timeText(s: Double): String { val t = maxOf(0, s.toInt()); return "%d:%02d".format(t / 60, t % 60) }
}

/** Guided shots for a job, as on the iPhone: every angle that matters, stamped, into one dated PDF. */
object ShotGuide {
    data class Shot(val name: String, val tip: String)
    data class Job(val id: String, val title: String, val line: String, val shots: List<Shot>)

    val jobs = listOf(
        Job("rental", "Rental car check", "Every side, the wheels, mileage and fuel — before you drive off", listOf(
            Shot("Front", "Step back until the whole front fits, number plate readable"),
            Shot("Front left corner", "Stand at an angle so the bumper and wing are in"),
            Shot("Driver side", "Step back until the whole side fits"),
            Shot("Rear left corner", "Bumper and wing at an angle"),
            Shot("Back", "Whole back, number plate readable"),
            Shot("Rear right corner", "Bumper and wing at an angle"),
            Shot("Passenger side", "Step back until the whole side fits"),
            Shot("Front right corner", "Bumper and wing at an angle"),
            Shot("Wheels and tyres", "Close up on any scuffed rim"),
            Shot("Dashboard: mileage and fuel", "Engine on, so the numbers show"),
            Shot("Inside: seats and floor", "Any stains or tears"),
            Shot("Any damage close up", "Fill the frame with the scratch or dent"))),
        Job("movein", "Moving in or out", "Room by room, so the deposit comes back", listOf(
            Shot("Front door and hallway", "Walls and floor in one shot"),
            Shot("Living room", "From the doorway, then any marks close up"),
            Shot("Kitchen", "Worktops, cupboards and the hob"),
            Shot("Appliances inside", "Open the oven and fridge"),
            Shot("Bathroom", "Bath or shower, sink, tiles and grout"),
            Shot("Bedroom", "From the doorway"),
            Shot("Windows and blinds", "Any cracks or broken slats"),
            Shot("Carpets and floors", "Stains or burns close up"),
            Shot("Meter readings", "Electricity, gas and water — numbers readable"),
            Shot("Keys handed over", "All keys laid out together"))),
        Job("sell", "Something to sell", "Every angle buyers ask for, and any flaws shown honestly", listOf(
            Shot("Front", "Plain background, good light, fill the frame"),
            Shot("Back", "Same light and background"),
            Shot("Sides", "Both sides if they differ"),
            Shot("Label, model or serial number", "Close enough to read"),
            Shot("Any wear or damage", "Close up — buyers trust honest photos"),
            Shot("Working or in use", "Switched on, or with everything it comes with"))),
        Job("parcel", "Parcel arrived damaged", "Proof for the seller or courier", listOf(
            Shot("Box as delivered", "Before opening, all sides if you can"),
            Shot("Shipping label", "Tracking number readable"),
            Shot("Damage to the box", "Close up on dents, tears or wet patches"),
            Shot("Inside, as opened", "Packing and contents as they arrived"),
            Shot("Damage to the item", "Close up"))),
    )

    /** What the stamp says: the shot, when, and where (if known). Names are already translated by the caller. */
    fun stampText(name: String, whenText: String, place: String?): String =
        listOf(name, whenText, place).filter { !it.isNullOrBlank() }.joinToString("  ·  ")

    /** Pages in the report: a cover (with the list, more pages if it's long), then two photos a page. */
    fun pageCount(photos: Int): Int = 1 + (maxOf(0, photos - 24) + 29) / 30 + (photos + 1) / 2
}
