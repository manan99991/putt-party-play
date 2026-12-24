package com.handytools.app.tools.diary

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Monthly review of the day logs (the iPhone's MonthReview): a simple but powerful look back over all the days
 * logged in a month — the few things that mattered and how the month went overall. Pure and deterministic, so a
 * JVM test holds it sample for sample; the warm write-up is layered on top by OnDeviceAI (Gemini Nano), with
 * [plainText] as the always-works fallback. Nothing here touches the model or the network.
 *
 * Adaptive: a quiet, even month is described calmly — never invented drama — and a month with only a handful of
 * entries still gives something useful, never a dead end.
 */
object MonthReview {

    enum class Trend { TOO_FEW, QUIET, MOSTLY_GOOD, MOSTLY_HARD, BRIGHTENING, DIMMING, MIXED, STEADY }

    /** One day, reduced to what the review needs — pure, so the engine has no Android dependency. */
    data class DayLog(val key: String, val good: Boolean, val notes: List<String> = emptyList())

    /** A day that mattered — the person said why, in their own words. */
    data class Highlight(val dayKey: String, val good: Boolean, val text: String)

    data class Result(
        val year: Int,
        val month: Int,
        val daysInMonth: Int,
        val logged: Int,
        val good: Int,
        val bad: Int,
        val withNotes: Int,
        val longestGoodRun: Int,
        val trend: Trend,
        val highlights: List<Highlight>,
        val observations: List<String>,
    ) {
        val hasEnough: Boolean get() = logged >= 3
        val hasAny: Boolean get() = logged > 0
    }

    /** Build [DayLog]s from the stored days (used by the screen; the engine itself stays Android-free). */
    fun from(days: Collection<DiaryStore.Day>): List<DayLog> = days.map { d ->
        DayLog(d.key, d.mood == DayDiary.Mood.GOOD, d.notes.mapNotNull { it.transcript?.trim()?.ifEmpty { null } })
    }

    // ---- Summarise (pure, deterministic) ----

    fun summarize(days: List<DayLog>, year: Int, month: Int): Result {
        val daysInMonth = Calendar.getInstance(utc).apply { clear(); set(year, month - 1, 1) }.getActualMaximum(Calendar.DAY_OF_MONTH)
        val sorted = days.sortedBy { it.key }
        val logged = sorted.size
        val good = sorted.count { it.good }
        val bad = logged - good
        val withNotes = sorted.count { d -> d.notes.any { it.isNotBlank() } }
        val lgr = longestGoodRun(sorted)
        val trend = trend(sorted, good, bad, withNotes)
        val highlights = highlights(sorted)
        val observations = observations(sorted, trend, good, bad, logged, daysInMonth, lgr)
        return Result(year, month, daysInMonth, logged, good, bad, withNotes, lgr, trend, highlights, observations)
    }

    /** The longest run of consecutive calendar days that were all good. */
    fun longestGoodRun(sorted: List<DayLog>): Int {
        var best = 0; var run = 0; var prev: Long? = null
        for (d in sorted) {
            val t = dayMillis(d.key) ?: continue
            if (d.good) {
                run = if (prev != null && (t - prev!!) == DAY_MS) run + 1 else 1
                if (run > best) best = run
            } else run = 0
            prev = t
        }
        return best
    }

    fun trend(sorted: List<DayLog>, good: Int, bad: Int, withNotes: Int): Trend {
        val n = sorted.size
        if (n < 3) return Trend.TOO_FEW
        if (withNotes == 0 && (good == n || bad == n)) return Trend.QUIET
        val gr = good.toDouble() / n
        if (gr >= 0.8) return Trend.MOSTLY_GOOD
        if (bad.toDouble() / n >= 0.65) return Trend.MOSTLY_HARD
        if (n >= 4) {
            val split = n / 2
            val fr = ratioGood(sorted.subList(0, split))
            val sr = ratioGood(sorted.subList(split, n))
            if (sr - fr >= 0.34) return Trend.BRIGHTENING
            if (fr - sr >= 0.34) return Trend.DIMMING
        }
        if (kotlin.math.abs(good - bad) <= 1) return Trend.MIXED
        return Trend.STEADY
    }

    private fun ratioGood(days: List<DayLog>): Double = if (days.isEmpty()) 0.0 else days.count { it.good }.toDouble() / days.size

    /** Up to three days that mattered — the ones written about, longest note first, balanced across moods. */
    fun highlights(sorted: List<DayLog>): List<Highlight> {
        val candidates = ArrayList<Highlight>()
        for (d in sorted) {
            val best = d.notes.map { it.trim() }.filter { it.isNotEmpty() }.maxByOrNull { it.length }
            if (best != null) candidates.add(Highlight(d.key, d.good, snippet(best)))
        }
        if (candidates.isEmpty()) return emptyList()
        candidates.sortByDescending { it.text.length }
        val picked = candidates.take(3).toMutableList()
        if (picked.size == 3 && picked.map { it.good }.toSet().size == 1) {
            val other = candidates.firstOrNull { it.good != picked[0].good }
            if (other != null) picked[2] = other
        }
        return picked.sortedBy { it.dayKey }
    }

    /** One or two gentle, useful observations. A quiet month gets only the calm one — never invented drama. */
    fun observations(sorted: List<DayLog>, trend: Trend, good: Int, bad: Int, logged: Int, daysInMonth: Int, lgr: Int): List<String> {
        if (logged < 3) {
            return listOf(if (logged == 1) "One day logged this month — a start." else "A couple of days logged this month — a start.")
        }
        val consistency: String? = when {
            logged < 5 -> null
            logged >= Math.round(daysInMonth * 0.8).toInt() -> "You checked in almost every day."
            logged >= Math.round(daysInMonth * 0.5).toInt() -> "You checked in on about half the days."
            else -> null
        }
        val streak: String? = if (lgr >= 3) com.handytools.app.I18n.f("Your best stretch was %@ good days in a row.", lgr) else null
        val shift: String? = when (trend) {
            Trend.BRIGHTENING -> "Things lifted as the month went on."
            Trend.DIMMING -> "The back half felt heavier than the start."
            else -> null
        }
        val weekday = weekdayNote(sorted, good, bad)
        if (trend == Trend.QUIET) return listOfNotNull(consistency)
        return listOfNotNull(shift, streak, weekday, consistency).take(2)
    }

    /** A weekday that clearly leaned one way, against the month's grain — only when the signal is strong. */
    fun weekdayNote(sorted: List<DayLog>, good: Int, bad: Int): String? {
        if (good + bad == 0) return null
        val leansGood = good >= bad
        val by = HashMap<Int, IntArray>()   // weekday -> [good, total]
        for (d in sorted) {
            val t = dayMillis(d.key) ?: continue
            val w = Calendar.getInstance(utc).apply { timeInMillis = t }.get(Calendar.DAY_OF_WEEK)   // 1 = Sunday
            val e = by.getOrPut(w) { intArrayOf(0, 0) }
            e[1]++; if (d.good) e[0]++
        }
        var bestW = -1; var bestStrength = -1.0; var bestGood = false
        for ((w, e) in by) {
            if (e[1] < 3) continue
            val gr = e[0].toDouble() / e[1]
            if (gr >= 0.75 && !leansGood) {
                if (gr > bestStrength) { bestW = w; bestStrength = gr; bestGood = true }
            } else if (gr <= 0.25 && leansGood) {
                val s = 1 - gr
                if (s > bestStrength) { bestW = w; bestStrength = s; bestGood = false }
            }
        }
        if (bestW < 0) return null
        val name = weekdayNames[bestW] ?: "Some days"
        return if (bestGood) com.handytools.app.I18n.f("%@ were mostly good.", name) else com.handytools.app.I18n.f("%@ were often hard.", name)
    }

    // ---- Words (deterministic fallback + AI seed) ----

    /** The next 1st-of-the-month at [hour]:[minute], strictly after [now] — when the month-end review is sent. */
    fun nextFirstOfMonth(now: Long, hour: Int, minute: Int): Long {
        val c = Calendar.getInstance().apply {
            timeInMillis = now; set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        if (c.timeInMillis <= now) c.add(Calendar.MONTH, 1)
        return c.timeInMillis
    }

    fun monthTitle(year: Int, month: Int): String {
        val c = Calendar.getInstance().apply { clear(); set(year, month - 1, 1) }
        return java.text.SimpleDateFormat("LLLL yyyy", Locale.getDefault()).format(c.time)
    }

    fun headline(r: Result): String = when (r.trend) {
        Trend.TOO_FEW -> "A quiet start on the diary."
        Trend.QUIET -> "A calm, even month."
        Trend.MOSTLY_GOOD -> "A good month, mostly."
        Trend.MOSTLY_HARD -> "A heavy month — and you kept showing up."
        Trend.BRIGHTENING -> "It started rough and lifted."
        Trend.DIMMING -> "A bright start that got heavier."
        Trend.MIXED -> "A real mix of days."
        Trend.STEADY -> "A steady month, give or take."
    }

    /** The full review in plain, warm words — built with no model, so it always works. */
    fun plainText(r: Result): String {
        if (!r.hasAny) return com.handytools.app.I18n.t("No days logged this month yet. Tap a day Good or Bad and your review builds itself.")
        val parts = ArrayList<String>()
        parts.add(headline(r))
        if (r.hasEnough) parts.add(com.handytools.app.I18n.f("You logged %@ of %@ days — %@ good, %@ hard.", r.logged, r.daysInMonth, r.good, r.bad))
        else parts.add(com.handytools.app.I18n.f("Days logged this month: %@. Enough to start a habit.", r.logged))
        r.highlights.firstOrNull()?.let { h ->
            val more = if (r.highlights.size > 1) com.handytools.app.I18n.f(" You also wrote about %@.", dayName(r.highlights[1].dayKey)) else ""
            parts.add(com.handytools.app.I18n.f("What stood out: “%@”.%@", h.text, more))
        }
        parts.addAll(r.observations)
        return parts.joinToString(" ")
    }

    const val aiInstructions = "You write a short, warm monthly reflection for someone's private mood diary. Speak to them as \"you\", like a kind friend who has noticed how their month went. Use the facts given and nothing else — never invent events, people, numbers or feelings that aren't there. Keep it to 3–5 short sentences of plain, human language. Name the one or two things that mattered most and how the month felt overall. If the month was quiet or steady, say so gently — do not manufacture drama. No bullet points, no statistics dump, no advice unless it's a soft, obvious kindness. Warm, calm, honest."

    fun aiPrompt(r: Result): String {
        val lines = ArrayList<String>()
        lines.add("Month: ${monthTitle(r.year, r.month)}")
        lines.add("Overall feel: ${trendPhrase(r.trend)}")
        if (r.hasEnough) {
            lines.add("Days logged: ${r.logged} of ${r.daysInMonth} (${r.good} good, ${r.bad} hard)")
            if (r.longestGoodRun >= 3) lines.add("Longest run of good days: ${r.longestGoodRun}")
        } else lines.add("Days logged: ${r.logged} (only a few)")
        if (r.highlights.isEmpty()) lines.add("They didn't write any notes this month.")
        else {
            lines.add("What they wrote about:")
            for (h in r.highlights) lines.add("- (${if (h.good) "good day" else "hard day"}) \"${h.text}\"")
        }
        if (r.observations.isNotEmpty()) lines.add("Patterns noticed: " + r.observations.joinToString(" "))
        lines.add("Write the reflection now.")
        return lines.joinToString("\n")
    }

    private fun trendPhrase(t: Trend): String = when (t) {
        Trend.TOO_FEW -> "only a few days logged — just getting started"
        Trend.QUIET -> "calm and even, nothing dramatic"
        Trend.MOSTLY_GOOD -> "a mostly good month"
        Trend.MOSTLY_HARD -> "a hard month overall"
        Trend.BRIGHTENING -> "started hard, lifted toward the end"
        Trend.DIMMING -> "started bright, got heavier toward the end"
        Trend.MIXED -> "a real mix of good and hard days"
        Trend.STEADY -> "steady, leaning gently one way"
    }

    // ---- Small helpers ----

    fun snippet(s: String, limit: Int = 160): String {
        val t = s.trim()
        if (t.length <= limit) return t
        val cut = t.substring(0, limit)
        val sp = cut.lastIndexOf(' ')
        return (if (sp > 0) cut.substring(0, sp) else cut) + "\u2026"
    }

    fun dayName(key: String): String {
        val c = parse(key) ?: return "that day"
        val d = c.get(Calendar.DAY_OF_MONTH)
        return "the $d${ordinal(d)}"
    }

    private fun ordinal(n: Int): String {
        if (n % 100 in 11..13) return "th"
        return when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
    }

    private val weekdayNames = mapOf(
        1 to "Sundays", 2 to "Mondays", 3 to "Tuesdays", 4 to "Wednesdays", 5 to "Thursdays", 6 to "Fridays", 7 to "Saturdays"
    )

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    private const val DAY_MS = 86_400_000L

    private fun parse(key: String): Calendar? {
        val p = key.split("-")
        if (p.size != 3) return null
        val y = p[0].toIntOrNull() ?: return null
        val m = p[1].toIntOrNull() ?: return null
        val d = p[2].toIntOrNull() ?: return null
        return Calendar.getInstance(utc).apply { clear(); set(y, m - 1, d) }
    }

    private fun dayMillis(key: String): Long? = parse(key)?.timeInMillis
}
