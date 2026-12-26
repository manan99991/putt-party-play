package com.handytools.app.tools.power

/**
 * Joining clips without losing a picture (25 Dec: the joined film was short of pictures). Clips made the same way — the same kind of
 * picture at the same size with the same settings, and the same kind of sound or none in all — are put one after another by copying
 * every piece as it is, so each picture of each clip is there, in order, the last one too. Each clip starts right after the previous
 * one's last picture has had its time. Pure: what the phone read is passed in.
 */
object JoinPlan {
    /** What a track is, as far as joining is concerned: two tracks can follow one another when these are the same. */
    data class Track(val mime: String, val width: Int = 0, val height: Int = 0, val rate: Int = 0, val channels: Int = 0, val setup: List<String> = emptyList(), val turn: Int = 0)
    data class Clip(val picture: Track?, val sound: Track?, /** The time of its last picture and of its last sound, from its start. */ val lastPictureUs: Long, val lastSoundUs: Long, val frameUs: Long)

    /** True when every clip can follow the first as it is. */
    fun copyable(clips: List<Clip>): Boolean {
        if (clips.size < 2) return false
        val a = clips[0]; if (a.picture == null) return false
        return clips.all { it.picture == a.picture && (it.sound == null) == (a.sound == null) && (it.sound == null || it.sound == a.sound) }
    }

    /** Where each clip starts in the joined film: after the one before has shown its last picture and played its last sound. */
    fun starts(clips: List<Clip>): List<Long> {
        val out = ArrayList<Long>(); var at = 0L
        for (c in clips) { out += at; at += maxOf(c.lastPictureUs + c.frameUs.coerceIn(1_000L, 200_000L), c.lastSoundUs + 23_220L) }
        return out
    }

    /** The usual time between two pictures, from the times of the first few. */
    fun frame(times: List<Long>): Long {
        val gaps = times.sorted().zipWithNext { a, b -> b - a }.filter { it > 0 }
        return if (gaps.isEmpty()) 33_333L else gaps.sorted()[gaps.size / 2]
    }
}
