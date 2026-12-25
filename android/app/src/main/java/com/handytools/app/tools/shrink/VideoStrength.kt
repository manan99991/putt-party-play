package com.handytools.app.tools.shrink

import kotlin.math.max
import kotlin.math.roundToInt

/** How much smaller a video is made (the iPhone's VideoStrength): the same three choices in Shrink Videos and Free up space. */
enum class VideoStrength(val title: String, val line: String) {
    SAME("Same picture", "Same size, colours and smoothness."),
    SMALLER("Smaller", "Same size, a touch softer up close."),
    SMALLEST("Smallest", "Full HD at most. Best for sharing.");

    /** The share of the original's data kept. H.264 needs about twice the data of HEVC for the same picture. */
    fun share(hevc: Boolean): Double = when (this) { SAME -> if (hevc) 0.62 else 0.5; SMALLER -> if (hevc) 0.45 else 0.35; SMALLEST -> if (hevc) 0.28 else 0.2 }

    /** The longest side of the copy, or null to keep the frame size. */
    val longest: Int? get() = if (this == SMALLEST) 1920 else null

    /** The worst frame must match the original at least this well (dB), or the video is left alone. */
    val floor: Double get() = if (this == SAME) 34.0 else com.handytools.app.tools.autoruns.SmartRuns.VIDEO_FLOOR_DB

    /** The picture bitrates to try, best first: the strength's share of the whole file's rate less its sound, then a little less. */
    fun bitrates(bytes: Long, seconds: Double, sourceHevc: Boolean, soundBps: Int = 128_000): List<Int> {
        if (bytes <= 0 || seconds <= 0) return emptyList()
        val total = bytes * 8.0 / seconds
        val first = max(300_000.0, total * share(sourceHevc) - soundBps)
        return listOf(first, first * 0.8).map { it.roundToInt() }.filter { it < total * 0.8 }.distinct()
    }

    /** The copy's height for a picture of [w]×[h] as shown, kept even; null when it stays the same size. */
    fun height(w: Int, h: Int): Int? {
        val l = longest ?: return null
        val big = max(w, h); if (big <= l || h <= 0) return null
        return max(2, (h * l.toDouble() / big / 2).toInt() * 2)
    }

    /** About how big the chosen videos will be. */
    fun about(bytes: Long, hevc: Boolean = true): Long = (bytes * share(hevc)).toLong()

    companion object {
        /** "%@ smaller · looks the same", or "a touch softer" when the worst frame is below the same-picture mark. */
        fun savingLine(saving: String, worstDb: Double): String =
            com.handytools.app.I18n.t(if (worstDb >= ShrinkEngine.SAME_PICTURE_DB) "%@ smaller · looks the same" else "%@ smaller · a touch softer").replace("%@", saving)
    }
}
