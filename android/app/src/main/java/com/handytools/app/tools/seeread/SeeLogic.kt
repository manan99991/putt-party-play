package com.handytools.app.tools.seeread

/**
 * See & Read's pure parts (the iPhone's MagnifierView.style and SceneDescriber.compose, ported 14 Dec): the
 * high-contrast looks as one colour matrix, a text-sharpening pass, the freeze-and-zoom crop, and the spoken sentence
 * made from what the camera recognised.
 */
object SeeLogic {
    enum class Look(val title: String) {
        NATURAL("Natural"), HIGH_CONTRAST("High contrast"), INVERTED("Inverted"), YELLOW_BLACK("Yellow on black"), WHITE_BLUE("White on blue"), GRAYSCALE("Grayscale")
    }

    /**
     * The look, as the iPhone's Core Image chain does it: brightness, then (for the reading looks) grey at a contrast
     * around mid-grey, clamped, then mapped from a dark colour to a light one. Done as a 256-step table per channel on
     * the grey value, so it is exact and fast enough for every camera frame. Brightness is −0.3…0.4 as on the iPhone.
     */
    class Styler(val look: Look, brightness: Float = 0f) {
        private val add = (brightness * 255f).toInt()
        private val r = IntArray(256); private val g = IntArray(256); private val b = IntArray(256)
        init {
            fun contrast(v: Int, c: Float) = ((v - 128) * c + 128).toInt().coerceIn(0, 255)
            fun map(dark: FloatArray, light: FloatArray, c: Float) = (0..255).forEach { v ->
                val t = contrast(v, c) / 255f
                r[v] = ((dark[0] + (light[0] - dark[0]) * t) * 255).toInt().coerceIn(0, 255)
                g[v] = ((dark[1] + (light[1] - dark[1]) * t) * 255).toInt().coerceIn(0, 255)
                b[v] = ((dark[2] + (light[2] - dark[2]) * t) * 255).toInt().coerceIn(0, 255)
            }
            when (look) {
                Look.NATURAL -> {}
                Look.GRAYSCALE -> map(floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f), 1.1f)
                Look.HIGH_CONTRAST -> map(floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f), 2.2f)
                Look.INVERTED -> map(floatArrayOf(1f, 1f, 1f), floatArrayOf(0f, 0f, 0f), 1.6f)
                Look.YELLOW_BLACK -> map(floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 0.92f, 0.1f), 1.9f)
                Look.WHITE_BLUE -> map(floatArrayOf(0.03f, 0.08f, 0.4f), floatArrayOf(1f, 1f, 1f), 1.9f)
            }
        }
        fun pixel(argb: Int): Int {
            val rr = (((argb shr 16) and 255) + add).coerceIn(0, 255); val gg = (((argb shr 8) and 255) + add).coerceIn(0, 255); val bb = ((argb and 255) + add).coerceIn(0, 255)
            if (look == Look.NATURAL) return (argb and 0xFF000000.toInt()) or (rr shl 16) or (gg shl 8) or bb
            val y = (0.2126f * rr + 0.7152f * gg + 0.0722f * bb).toInt().coerceIn(0, 255)   // Rec. 709 luma
            return (argb and 0xFF000000.toInt()) or (r[y] shl 16) or (g[y] shl 8) or b[y]
        }
        fun apply(px: IntArray) { if (look == Look.NATURAL && add == 0) return; for (i in px.indices) px[i] = pixel(px[i]) }
    }

    fun apply(look: Look, argb: Int, brightness: Float = 0f) = Styler(look, brightness).pixel(argb)

    /** Unsharp mask for print (radius ≈ 1 px, amount 0.9): edges of letters get crisper. In place on ARGB pixels. */
    fun sharpen(px: IntArray, w: Int, h: Int, amount: Float = 0.9f) {
        if (w < 3 || h < 3) return
        val src = px.copyOf()
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            var out = src[i] and 0xFF000000.toInt()
            for (shift in intArrayOf(16, 8, 0)) {
                val c = (src[i] shr shift) and 255
                val blur = (((src[i - 1] shr shift) and 255) + ((src[i + 1] shr shift) and 255) + ((src[i - w] shr shift) and 255) + ((src[i + w] shr shift) and 255) + 4 * c) / 8f
                val v = (c + amount * (c - blur)).toInt().coerceIn(0, 255)
                out = out or (v shl shift)
            }
            px[i] = out
        }
    }

    /** The centre crop for a zoom factor (1 = the whole frame): left, top, width, height. */
    fun crop(w: Int, h: Int, factor: Float): IntArray {
        if (factor <= 1.001f) return intArrayOf(0, 0, w, h)
        val cw = (w / factor).toInt().coerceAtLeast(1); val ch = (h / factor).toInt().coerceAtLeast(1)
        return intArrayOf((w - cw) / 2, (h - ch) / 2, cw, ch)
    }

    // ---------------------------------------------------------------- describing a scene

    data class Perception(val labels: List<Pair<String, Double>> = emptyList(), val people: Int = 0, val animals: List<String> = emptyList(), val text: List<String> = emptyList()) {
        /** The same scene again (for narrating only when it changes): same people, animals, text and labels. */
        fun same(o: Perception) = people == o.people && animals == o.animals && text == o.text && labels.map { it.first } == o.labels.map { it.first }
    }

    private val generic = setOf("indoor", "outdoor", "structure", "people", "adult", "person", "text", "document", "object", "material", "equipment",
        "furniture", "no person", "art", "machine", "vehicle", "food", "animal", "plant", "clothing", "sky", "wall", "floor", "ceiling", "room")
    /** The phone's image labels that are animals (said as "a dog", "2 cats"), the iPhone's animal recogniser's job. */
    val animalLabels = setOf("dog", "cat", "bird", "horse", "cattle", "sheep", "pet", "fish", "butterfly", "insect", "duck", "goose", "rabbit", "bear", "squirrel")

    /** The phone's labels → the perception: labels over 25% (up to 8, lower case), animals out of them. */
    fun perceive(labels: List<Pair<String, Double>>, faces: Int, text: List<String>): Perception {
        val ls = labels.filter { it.second > 0.25 }.take(8).map { it.first.lowercase().replace('_', ' ') to it.second }
        val animals = ls.map { it.first }.filter { it in animalLabels && it != "pet" }
        return Perception(ls.filter { it.first !in animalLabels }, faces, animals, text.filter { it.trim().length > 1 })
    }

    private fun article(s: String) = if (s.take(1).lowercase() in setOf("a", "e", "i", "o", "u")) "an" else "a"

    /** Plain-language sentences from what was recognised — short, concrete, no hedging. */
    fun compose(p: Perception): String {
        val parts = ArrayList<String>()
        val scene = p.labels.firstOrNull { it.first !in generic }?.first
        if (scene != null) parts.add(com.handytools.app.I18n.f("Looks like %@ %@.", article(scene), scene))
        else p.labels.firstOrNull()?.first?.let { parts.add("I see $it.") }
        if (p.people == 1) parts.add(com.handytools.app.I18n.t("One person in view.")) else if (p.people > 1) parts.add(com.handytools.app.I18n.f("%@ people in view.", p.people))
        if (p.animals.isNotEmpty()) {
            val counts = p.animals.groupBy { it }.mapValues { it.value.size }.map { (k, n) -> if (n == 1) "a $k" else "$n ${k}s" }
            parts.add("Also " + counts.joinToString(" and ") + ".")
        }
        val others = p.labels.drop(1).map { it.first }.filter { it !in generic && it != scene }.take(3)
        if (others.isNotEmpty()) parts.add("Nearby: " + others.joinToString(", ") + ".")
        if (p.text.isNotEmpty()) parts.add(com.handytools.app.I18n.f("Text reads: %@.", p.text.take(4).joinToString(", ")))
        if (parts.isEmpty()) return com.handytools.app.I18n.t("Nothing I can name — try pointing at something with more light.")
        return parts.joinToString(" ")
    }

    /** What the on-device model is given to write a natural sentence from (the iPhone's polish prompt). */
    fun facts(p: Perception) = "scene labels (confidence): " + p.labels.joinToString(", ") { "${it.first} ${(it.second * 100).toInt()}%" } +
        "\npeople: ${p.people}; animals: ${p.animals.joinToString(", ")}; text: ${p.text.take(6).joinToString(" | ")}"

    const val INSTRUCTIONS = "You narrate a phone camera view for a blind or low-vision person. From the detections, write ONE or TWO short plain sentences: what the place or object is, people or animals, and any text worth reading. Be concrete and calm. Never mention confidence numbers, never guess beyond the facts, never give safety or navigation advice."
}
