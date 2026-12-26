package com.handytools.app.tools.notice

/**
 * Places on the phone's alarm list (25 Dec: "How was your day" and "Get ready for sleep" were on and never came). Android keeps at most
 * 500 waiting alarms for an app and refuses the next one with an error, so whatever is booked last can be the one left out. The daily
 * ones that come once — the diary question, the monthly review, the bedtime nudge — are booked first at every launch, and the medicines,
 * the only ones that come in dozens, get a share that always leaves room for them and for every autorun and tool reminder. Pure.
 */
object Booking {
    /** Android's own limit for one app. */
    const val LIMIT = 500
    /** What is booked first, in this order, each as a pair (a window alarm and its twin that may ring on a phone lying still). */
    val FIRST = listOf("diary", "diary-month", "bedtime")
    /** Kept free for everything that isn't a medicine: the daily ones above, every autorun, tool reminders, bills, price watches, letters… */
    const val KEPT_FOR_OTHERS = 200
    /** The most medicine alarms booked at once (each dose is two). */
    const val MEDICINES = LIMIT - KEPT_FOR_OTHERS

    /** The alarms that fit in [room] places when each takes [each]: the soonest first, and before any second one, each medicine's next ([of]). */
    fun <T> fit(alarms: List<T>, room: Int, each: Int = 2, due: (T) -> Long, of: (T) -> String): List<T> {
        val n = (room / each).coerceAtLeast(0)
        if (alarms.size <= n) return alarms
        val sorted = alarms.sortedBy(due)
        val firsts = sorted.groupBy(of).values.map { it.first() }.sortedBy(due).take(n)
        val rest = sorted.filter { it !in firsts }.take(n - firsts.size)
        return (firsts + rest).sortedBy(due)
    }

    /** A twin that rings after its pair already did is not a second notification. */
    fun fresh(last: Long, now: Long, gap: Long = 60 * 60_000L): Boolean = last <= 0L || now - last >= gap || now < last
}
