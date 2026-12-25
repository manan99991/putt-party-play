package com.handytools.app.tools.power

/**
 * A damaged video, saved as far as it can be read (25 Dec: trim, mute and To MP4 on a broken file crashed or gave an empty file). The
 * pieces are copied as they are, no new picture is made, until the file stops making sense: a piece that can't be read, a time that goes
 * backwards or leaps ahead, a size that can't be. What comes out always starts on a whole picture, keeps every piece in its time, and is
 * only kept when it holds a picture; otherwise the person is told the video can't be read. Pure: the phone's reader and writer are passed in.
 */
object Salvage {
    data class Piece(val track: Int, val us: Long, val size: Int, val whole: Boolean)
    /** [pictures]: pieces of picture written; [lastUs]: how far in it reached; [damaged]: it stopped before the end. */
    data class Saved(val pieces: Int, val pictures: Int, val firstUs: Long, val lastUs: Long, val damaged: Boolean) {
        val usable: Boolean get() = pictures > 0
        val seconds: Double get() = (lastUs - firstUs).coerceAtLeast(0) / 1e6
    }
    /** A leap this long between two pieces of one track is a broken index, not a pause. */
    const val LEAP_US = 30_000_000L
    const val BIGGEST = 64 * 1024 * 1024

    /**
     * Reads pieces with [read] (null at the end; an exception where it's damaged) and passes the kept ones to [write] with their new time.
     * [picture]: whether a track is the picture. Only the part from [fromUs] up to [toUs] is kept.
     */
    fun copy(read: () -> Piece?, write: (Piece, Long) -> Unit, picture: (Int) -> Boolean, fromUs: Long = 0L, toUs: Long = Long.MAX_VALUE): Saved {
        var pieces = 0; var pictures = 0; var first = -1L; var last = 0L; var damaged = false; var started = false
        val lastOf = HashMap<Int, Long>()
        while (true) {
            val p = try { read() } catch (_: Throwable) { damaged = true; null } ?: break
            if (p.size <= 0 || p.size > BIGGEST || p.us < 0) { damaged = true; break }
            val before = lastOf[p.track]
            if (before != null && (p.us + 1_000_000L < before || p.us - before > LEAP_US)) { damaged = true; break }
            lastOf[p.track] = maxOf(before ?: p.us, p.us)
            if (p.us >= toUs) { if (picture(p.track)) break else continue }
            // It starts on a whole picture, so the first thing seen is never a smear.
            if (!started) { if (!picture(p.track) || !p.whole || p.us + 10_000_000L < fromUs) continue; started = true; first = p.us }
            if (p.us < first) continue
            try { write(p, p.us - first) } catch (_: Throwable) { damaged = true; break }
            pieces++; if (picture(p.track)) pictures++; last = maxOf(last, p.us)
        }
        return Saved(pieces, pictures, maxOf(first, 0L), last, damaged)
    }
}
