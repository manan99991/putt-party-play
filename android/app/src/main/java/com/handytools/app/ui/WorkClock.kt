package com.handytools.app.ui

/** The time maths behind [WorkProgress]: pure, so a JVM test holds it. */
object WorkClock {
    /** Seconds left, from how long [done] of [total] steps took. Null until one step is done (no guess before that). */
    fun secondsLeft(done: Int, total: Int, elapsedMs: Long): Long? {
        if (done <= 0 || total <= 0 || done >= total) return null
        val per = elapsedMs.toDouble() / done
        return Math.round(per * (total - done) / 1000.0).coerceAtLeast(1)
    }

    /** [secondsLeft], once there is enough behind it to go by: a hundredth of a long job. */
    fun soonLeft(done: Int, total: Int, elapsedMs: Long): Long? = if (total > 100 && done.toLong() * 100 < total) null else secondsLeft(done, total, elapsedMs)

    /** What is left of a guess of [seconds] made [ago] ms ago. Null once it has run out: "a second left" for minutes is worse than no guess. */
    fun counted(seconds: Long, ago: Long): Long? = (seconds - ago.coerceAtLeast(0) / 1000).takeIf { it > 0 }

    /** "1:05" style clock for an elapsed or remaining time. */
    fun clock(seconds: Long): String = "%d:%02d".format(seconds / 60, seconds % 60)
}

/**
 * How far a job of two parts is, when each goes at its own pace: a film is looked through, then written again. The first part's time shows as it
 * runs; the second's is worked out from [film] (seconds of it) and [pace] (seconds of writing for each, from the last time on this phone). What is
 * unknown is taken on the long side, so the time left isn't shorter than it will be.
 */
class TwoParts(private val film: Double, private val pace: Float, private val clock: () -> Long = { android.os.SystemClock.elapsedRealtime() }) {
    private val began = clock(); private var turned = 0L; private var said = 0f
    private val guess = (END + pace * film) * 1.1
    /** The first part is at [part] of itself (0–1): how far the whole job is. */
    fun looked(part: Float): Float { val gone = (clock() - began) / 1000.0; return if (part <= 0f) said else tell(gone / (gone / part + guess)) }
    /** The second part is at [part] of itself. */
    fun written(part: Float): Float {
        val now = clock(); if (turned == 0L) turned = now
        val look = (turned - began) / 1000.0; val gone = (now - turned) / 1000.0
        val all = if (part >= 0.1f) gone / part + END else maxOf(guess, gone * 1.2 + END)
        return tell((look + gone) / (look + all))
    }
    private fun tell(f: Double): Float { if (!f.isNaN()) said = maxOf(said, f.toFloat().coerceIn(0f, 0.999f)); return said }
    /** Seconds of writing for each second of film this time, once it is done. */
    fun learned(): Float? = if (turned == 0L || film < 1) null else ((clock() - turned) / 1000.0 / film).coerceIn(0.1, 20.0).toFloat()
    companion object { /** The ending stands still for about this long, however long the film is. */ const val END = 20.0
        /** Before the first film: as slow as the slowest phone tried. */ const val UNKNOWN = 1.3f }
}
