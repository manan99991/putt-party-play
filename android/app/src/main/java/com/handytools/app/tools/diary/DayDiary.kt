package com.handytools.app.tools.diary

import java.util.Calendar
import java.util.Locale

/**
 * Mood Diary's rules (the iPhone's DayDiary): which day a mood belongs to, the calendar grid, the month's tally, the
 * streak, and what makes a PIN too easy. Pure, so a JVM test holds them.
 */
object DayDiary {
    enum class Mood { GOOD, BAD }

    /** Before 4 in the morning it's still last night (Manan's iPhone at 12:52 AM was asked about a day barely begun). */
    fun diaryDay(now: Long): Long {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        if (c.get(Calendar.HOUR_OF_DAY) < 4) c.add(Calendar.DAY_OF_MONTH, -1)
        return c.timeInMillis
    }

    fun key(t: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = t }
        return String.format(Locale.US, "%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    /** The weeks of a month for a calendar grid: null is a blank cell before the 1st or after the last day. */
    fun monthGrid(year: Int, month: Int, firstDayOfWeek: Int = Calendar.getInstance().firstDayOfWeek): List<List<Int?>> {
        val c = Calendar.getInstance().apply { clear(); set(year, month - 1, 1) }
        val days = c.getActualMaximum(Calendar.DAY_OF_MONTH)
        val lead = (c.get(Calendar.DAY_OF_WEEK) - firstDayOfWeek + 7) % 7
        val cells = MutableList<Int?>(lead) { null } + (1..days).map { it }
        val padded = cells + List((7 - cells.size % 7) % 7) { null }
        return padded.chunked(7)
    }

    /** Good and bad days among [moods]. */
    fun tally(moods: Collection<Mood>): Pair<Int, Int> = moods.count { it == Mood.GOOD } to moods.count { it == Mood.BAD }

    /** Days in a row (ending today or yesterday) that were logged at all. */
    fun streak(keys: Set<String>, today: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = today }
        if (key(c.timeInMillis) !in keys) c.add(Calendar.DAY_OF_MONTH, -1)
        var n = 0
        while (key(c.timeInMillis) in keys) { n++; c.add(Calendar.DAY_OF_MONTH, -1) }
        return n
    }

    fun message(m: Mood) = if (m == Mood.GOOD) "Saved. We hope tomorrow is just as beautiful." else "Saved. We hope tomorrow is kinder to you."

    /** A PIN people can remember but not one a stranger guesses first. Null when it's fine. */
    fun pinProblem(pin: String): String? {
        if (pin.length !in 4..8 || !pin.all { it.isDigit() }) return "Use 4 to 8 numbers."
        if (pin.toSet().size == 1) return "Too easy to guess — avoid one digit repeated."
        val d = pin.map { it - '0' }
        val up = d.zipWithNext().all { (a, b) -> b == a + 1 }
        val down = d.zipWithNext().all { (a, b) -> b == a - 1 }
        if (up || down) return "Too easy to guess — avoid 1234-style runs."
        return null
    }

    /** Answers are compared without capitals, spaces at the ends or accents. */
    fun normal(answer: String): String = java.text.Normalizer.normalize(answer.trim().lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")

    val questions = listOf(
        "The street you grew up on", "Your first pet's name", "Your childhood best friend's first name",
        "The city where your parents met", "Your favourite teacher's last name", "A food you hated as a child",
    )

    /** The next evening reminder at [hour]:[minute] after [now]. */
    fun nextAt(now: Long, hour: Int, minute: Int): Long {
        val c = Calendar.getInstance().apply { timeInMillis = now; set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        if (c.timeInMillis <= now) c.add(Calendar.DAY_OF_MONTH, 1)
        return c.timeInMillis
    }
}
