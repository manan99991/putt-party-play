package com.handytools.app.tools.power

import java.nio.ByteBuffer

/**
 * The pure, phone-free parts of the direct old-video player (18 Dec): the colour maths that turns one decoded picture
 * (I420, straight from the FFmpeg reader) into the pixels a screen draws, and the clock that decides when each picture is
 * due so sound and picture stay together. Kept apart from the screen so both can be unit-tested off the phone.
 *
 * Why this exists: opening an old video used to make the WHOLE file into an MP4 before a single frame showed — minutes on a
 * DVD VOB, a "converting…" wait that looked stuck. The player decodes and shows pictures as they come, so Open plays at
 * once; converting to an MP4 only happens when the person saves or shares.
 */
object Yuv420 {
    /**
     * One I420 picture (Y plane w×h, then U and V each (w/2)×(h/2), tightly packed — exactly what [LegacyNative.next]
     * writes) into ARGB_8888 pixels in [out]. BT.601 limited range, integer maths, no allocation. [out] must hold w*h ints.
     */
    fun i420ToArgb(src: ByteBuffer, w: Int, h: Int, out: IntArray) {
        val ySize = w * h
        val cw = w / 2
        val cSize = cw * (h / 2)
        val uBase = ySize
        val vBase = ySize + cSize
        var p = 0
        for (y in 0 until h) {
            val yRow = y * w
            val cRow = (y / 2) * cw
            for (x in 0 until w) {
                val Y = (src.get(yRow + x).toInt() and 0xFF) - 16
                val cx = cRow + (x / 2)
                val U = (src.get(uBase + cx).toInt() and 0xFF) - 128
                val V = (src.get(vBase + cx).toInt() and 0xFF) - 128
                val c298 = 298 * Y
                val r = clamp8((c298 + 409 * V + 128) shr 8)
                val g = clamp8((c298 - 100 * U - 208 * V + 128) shr 8)
                val b = clamp8((c298 + 516 * U + 128) shr 8)
                out[p++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    private fun clamp8(v: Int): Int = if (v < 0) 0 else if (v > 255) 255 else v
}

/**
 * Keeps picture with sound. When there's sound, the sound card's own playback position is the clock (sound never stutters,
 * the picture follows it); with no sound, a wall clock started on the first picture is the clock. Decides, for a picture due
 * at [frameUs], whether to show it now, wait a moment, or drop it because it's already late — so a slow phone keeps the
 * sound smooth and only the picture thins out, never the other way round.
 */
class PlaybackClock(
    /** A picture this far ahead of the clock (µs) waits; nearer than this shows now. */
    private val leadUs: Long = 10_000,
    /** A picture later than the clock by more than this (µs) is dropped so we catch up. */
    private val lateUs: Long = 120_000,
) {
    enum class Action { SHOW, WAIT, DROP }

    /** The sound clock: how far playback has reached (µs) from how many stereo frames the sound card has actually played. */
    fun audioClockUs(framesPlayed: Long, sampleRate: Int): Long =
        if (sampleRate <= 0) 0 else framesPlayed * 1_000_000L / sampleRate

    /** For a picture due at [frameUs] against the clock now at [clockUs]: show it, wait (returns µs to wait), or drop it. */
    fun decide(frameUs: Long, clockUs: Long): Pair<Action, Long> {
        val diff = frameUs - clockUs
        return when {
            diff > leadUs -> Action.WAIT to diff
            diff < -lateUs -> Action.DROP to 0L
            else -> Action.SHOW to 0L
        }
    }
}
