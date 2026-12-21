package com.handytools.app.tools.reclaim

import kotlin.math.ln
import kotlin.math.pow

/**
 * Reclaim — the pure, device-independent core of the bulk "Free up space" flow (Part A).
 *
 * The UI layers (ReclaimScreen, and the Biggest-20 quick pick reachable from Shrink Videos / Shrink Photos /
 * Converter / Fit-it / Cleanup) hand this object plain numbers: the candidate photos and videos the user could
 * shrink, and — after the existing frame-checked [com.handytools.app.tools.shrink.ShrinkEngine] has done the
 * actual encode — the before/after/quality of each result. This object never touches MediaStore, Context or any
 * Android type, so it is unit-testable on a plain JVM and the numbers the user sees ("N files, X GB reclaimed")
 * are provably correct off-device.
 *
 * The quality floors are ShrinkEngine's own (38 dB "same picture" for photos, 30 dB for videos), so a clearly worse copy is
 * never counted as reclaimed space and never offered to keep.
 */
object Reclaim {
    const val SAME_PICTURE_DB = 38.0
    /** Videos are made smaller by design, so they may be a touch softer (ShrinkEngine.video); the same floor is used here, or the total would leave them out. */
    const val VIDEO_FLOOR_DB = 30.0

    /** One candidate the user could shrink. id is stable (the MediaStore uri string in the app). */
    data class Pick(val id: String, val bytes: Long, val isVideo: Boolean)

    /** The result of shrinking one Pick. qualityDb is the worst frame/whole-picture PSNR from ShrinkEngine. */
    data class Outcome(val id: String, val before: Long, val after: Long, val qualityDb: Double, val isVideo: Boolean = false) {
        val saving: Long get() = maxOf(0L, before - after)
        /** Keep the new copy only if it actually saved space AND stayed visually the same. */
        val worthKeeping: Boolean get() = after in 1 until before && qualityDb >= (if (isVideo) VIDEO_FLOOR_DB else SAME_PICTURE_DB)
    }

    /** Totals the user sees; [reclaimed] is the headline "GB reclaimed". */
    data class Summary(val count: Int, val before: Long, val after: Long) {
        val reclaimed: Long get() = maxOf(0L, before - after)
    }

    /**
     * The "Biggest N" one-tap pick: merge the photo and video candidates and take the N largest overall,
     * biggest first. Ties keep input order (photos before videos) so the pick is deterministic.
     */
    fun biggest(photos: List<Pick>, videos: List<Pick>, n: Int): List<Pick> =
        (photos + videos)
            .sortedWith(compareByDescending<Pick> { it.bytes })
            .take(n.coerceAtLeast(0))

    /** Only the outcomes that passed the quality floor and actually saved space — the ones we offer to keep. */
    fun kept(outcomes: List<Outcome>): List<Outcome> = outcomes.filter { it.worthKeeping }

    /** Totals over the KEPT outcomes only (what the user genuinely reclaims if they keep every new copy). */
    fun summary(outcomes: List<Outcome>): Summary {
        val k = kept(outcomes)
        return Summary(k.size, k.sumOf { it.before }, k.sumOf { it.after })
    }

    /**
     * The originals to move to the phone's recoverable bin once the user keeps the new copies — only for
     * outcomes worth keeping. Never a hard delete; the caller routes these through the system trash intent
     * (30-day Recently Deleted), per the standing "never delete permanently" rule.
     */
    fun originalsToTrash(outcomes: List<Outcome>): List<String> = kept(outcomes).map { it.id }

    /** Pure byte formatter (no android.text.format.Formatter) so totals render identically in tests and app. */
    fun human(bytes: Long): String {
        if (bytes < 1000) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        val exp = (ln(bytes.toDouble()) / ln(1000.0)).toInt().coerceIn(1, units.size)
        val value = bytes / 1000.0.pow(exp)
        val rounded = if (value >= 100 || value == value.toLong().toDouble()) "%.0f".format(value) else "%.1f".format(value)
        return "$rounded ${units[exp - 1]}"
    }
}
