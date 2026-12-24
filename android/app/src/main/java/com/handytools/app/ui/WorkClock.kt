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
