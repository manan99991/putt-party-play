package com.handytools.app.tools.diary

import java.text.DateFormat
import java.util.Calendar

/** How good or how hard a day was, what was in it, and what went with good days (twin of iOS `DiaryMore.swift`). Pure. */
object DiaryMore {
    /** How good, or how hard: asked after the one tap, never instead of it. */
    fun shade(mood: DayDiary.Mood, strong: Boolean): Int = if (mood == DayDiary.Mood.GOOD) (if (strong) 5 else 4) else (if (strong) 1 else 2)
    fun words(d: DiaryStore.Day): String = when (d.level) { 5 -> "A great day"; 1 -> "A very hard day"; else -> if (d.mood == DayDiary.Mood.GOOD) "A good day" else "A hard day" }
    val doings = listOf("Family", "Friends", "Work", "Exercise", "Outdoors", "Rest", "Slept well", "Good food", "Music", "Reading", "Travel", "Chores")

    /** Something that was there on many more good days than usual, or many fewer. Counted, not explained. good, usual: percent. */
    data class Together(val what: String, val days: Int, val good: Int, val usual: Int)
    fun together(days: List<DiaryStore.Day>, least: Int = 4): List<Together> {
        if (days.size < 10) return emptyList()
        fun pct(d: List<DiaryStore.Day>) = if (d.isEmpty()) 0 else Math.round(d.count { it.mood == DayDiary.Mood.GOOD }.toDouble() / d.size * 100).toInt()
        val out = ArrayList<Together>()
        for (w in days.flatMap { it.did ?: emptyList() }.toSet()) {
            val with = days.filter { it.did?.contains(w) == true }; val without = days.filter { it.did?.contains(w) != true }
            if (with.size < least || without.size < least) continue
            val t = Together(w, with.size, pct(with), pct(without))
            if (kotlin.math.abs(t.good - t.usual) >= 20) out += t
        }
        return out.sortedWith(compareByDescending<Together> { kotlin.math.abs(it.good - it.usual) }.thenBy { it.what })
    }

    /** The whole diary as text to keep or print, oldest first. [say] translates. */
    fun text(days: List<DiaryStore.Day>, say: (String) -> String = { it }): String = days.sortedBy { it.key }.joinToString("\n\n") { d ->
        val parts = d.key.split("-").mapNotNull { it.toIntOrNull() }
        val day = if (parts.size == 3) DateFormat.getDateInstance(DateFormat.FULL).format(Calendar.getInstance().apply { clear(); set(parts[0], parts[1] - 1, parts[2]) }.time) else d.key
        val b = StringBuilder(day).append('\n').append(say(words(d)))
        d.did?.takeIf { it.isNotEmpty() }?.let { b.append('\n').append(it.joinToString(", ") { w -> say(w) }) }
        for (n in d.notes) b.append('\n').append(DateFormat.getTimeInstance(DateFormat.SHORT).format(java.util.Date(n.at))).append("  ").append(n.transcript ?: say("Voice note"))
        b.toString()
    } + "\n"
}
