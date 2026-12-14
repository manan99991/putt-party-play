package com.handytools.app.tools.fitit

import kotlin.math.sqrt

/**
 * Fit Under a Limit's rules (the iPhone's SizeTarget): the limits people meet, named by where the file is going, and
 * the search that keeps a photo as big and as sharp as the limit allows. Pure, so a JVM test holds it.
 */
object FitPlan {
    data class Place(val name: String, val bytes: Long)

    val presets: List<Pair<String, Long>> = listOf(
        "10 MB" to 10_000_000L, "5 MB" to 5_000_000L, "2 MB" to 2_000_000L, "1 MB" to 1_000_000L,
        "500 KB" to 500_000L, "200 KB" to 200_000L, "50 KB" to 50_000L,
    )

    /** "Where is it going?" — tap the place, the right limit is set. */
    val places: List<Place> = listOf(
        Place("Email (Gmail, Outlook, Yahoo)", 25_000_000L),
        Place("WhatsApp video", 16_000_000L),
        Place("Discord", 10_000_000L),
        Place("Job application", 5_000_000L),
        Place("Most website forms", 2_000_000L),
        Place("US visa photo (DS-160)", 240_000L),
        Place("Small photo upload", 100_000L),
        Place("Signature upload", 50_000L),
    )

    /** A video can never reach the tiny photo limits, so those aren't offered for one. */
    fun forVideo(bytes: Long) = bytes >= 1_000_000L

    /** "2.4 MB", "180 KB" — decimal units, the way upload forms count. */
    fun format(bytes: Long): String = when {
        bytes >= 1_000_000L -> {
            val mb = bytes / 1_000_000.0
            if (mb >= 10 || mb == Math.floor(mb)) "%.0f MB".format(mb) else "%.1f MB".format(mb)
        }
        bytes >= 1_000L -> "%.0f KB".format(bytes / 1_000.0)
        else -> "$bytes B"
    }

    /** A typed limit ("1.5", "1,5") in MB or KB → bytes, or null. */
    fun custom(text: String, megabytes: Boolean): Long? {
        val v = text.trim().replace(',', '.').toDoubleOrNull() ?: return null
        if (v <= 0) return null
        return (v * if (megabytes) 1_000_000 else 1_000).toLong()
    }

    /** The bytes a result must come under: a hair below the limit, so a site's own counting never tips it over. */
    fun budget(target: Long): Long = (target * 0.985).toLong()

    /**
     * The highest JPEG quality between [floor] and 92 whose size fits [limit], using [size] (quality → bytes). Six
     * halvings find it to within a point or two. Null when even [floor] is too big.
     */
    fun bestQuality(limit: Long, floor: Int, size: (Int) -> Long): Int? {
        if (size(92) <= limit) return 92
        if (size(floor) > limit) return null
        var lo = floor; var hi = 92
        repeat(6) {
            val q = (lo + hi) / 2
            if (size(q) <= limit) lo = q else hi = q
        }
        return lo
    }

    /** Where to start shrinking a photo: close to the size the budget can hold at good quality, from one measurement. */
    fun startSide(original: Int, limit: Long, probeBytes: Long): Int =
        minOf(original.toDouble(), original * sqrt(limit.toDouble() / probeBytes.coerceAtLeast(1)) * 1.02).toInt()

    /** PDF ladder: pixels per point and JPEG quality, sharpest first; ends near 36 dpi, still readable on screen. */
    val pdfLadder: List<Pair<Float, Int>> = listOf(2.0f to 80, 1.6f to 70, 1.3f to 60, 1.0f to 55, 0.8f to 50, 0.65f to 45, 0.5f to 40, 0.4f to 35, 0.33f to 30)

    /** Video: the bitrate that lands a clip of [seconds] under [target] bytes with room for sound. */
    fun videoBitrate(target: Long, seconds: Double): Int =
        if (seconds <= 0) 2_000_000 else ((target * 8.0 * 0.9) / seconds - 96_000).toInt().coerceIn(120_000, 12_000_000)

    /** The tallest picture a bitrate carries well — never above the clip's own height. */
    fun videoHeight(bitrate: Int, source: Int): Int {
        val h = when { bitrate < 400_000 -> 240; bitrate < 900_000 -> 360; bitrate < 1_800_000 -> 480; bitrate < 4_000_000 -> 720; else -> 1080 }
        return if (source in 1 until h) source else h
    }

    /** How much smaller, in whole percent. */
    fun saved(before: Long, after: Long): Int = if (before <= 0) 0 else ((1 - after.toDouble() / before) * 100).toInt().coerceAtLeast(0)
}
