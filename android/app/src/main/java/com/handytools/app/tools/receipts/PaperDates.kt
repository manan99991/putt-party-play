package com.handytools.app.tools.receipts

import java.time.LocalDate
import java.time.LocalTime

/**
 * Every day written on a paper or a list, where it stands and the time beside it: "January 12,\n2027 at 2:30 PM", "12 March", "by 12/30".
 * One reader for letters, bills and planners, so a day one page understands isn't missed on another (23 Dec: a date that ran over two lines
 * was lost, and "by Dec 30" got no date). Pure, unit-tested.
 */
object PaperDates {
    data class Found(val range: IntRange, val day: LocalDate, val time: LocalTime?, /** The year was printed. */ val year: Boolean)

    private const val MON = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private val names = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val monthFirst = Regex("(?i)\\b$MON\\.?,?\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b(?!\\s*(?:%|people|persons|items|pcs))(?:,?\\s+(\\d{4})\\b)?")
    private val dayFirst = Regex("(?i)\\b(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?$MON\\b\\.?(?:,?\\s+(\\d{4})\\b)?")
    private val iso = Regex("\\b(\\d{4})-(\\d{1,2})-(\\d{1,2})\\b")
    private val numbers = Regex("\\b(\\d{1,2})([/.\\-])(\\d{1,2})\\2(\\d{4}|\\d{2})\\b")
    /** "12/30" with no year: only after a word that makes it a day, so a fraction isn't one. */
    private val short = Regex("(?i)\\b(?:by|on|due|before|until|from|starts?|date:?|(?:mon|tue|wed|thu|fri|sat|sun)[a-z]*,?)\\s+(\\d{1,2})/(\\d{1,2})\\b(?![/\\d])")
    private const val TIME = "(\\d{1,2})(?::(\\d{2}))?\\s*([ap])\\.?\\s?m\\b\\.?|\\b([01]?\\d|2[0-3]):([0-5]\\d)\\b"
    private val after = Regex("(?i)^[\\s,·|•()-]*(?:at|from|@|time:?|um|à|a las|alle|às)?\\s*(?:$TIME)")
    private val before = Regex("(?i)(?:$TIME)[\\s,·|•-]*(?:on)?\\s*(?:(?:mon|tue|wed|thu|fri|sat|sun)[a-z]*,?\\s*)?$")

    private fun time(m: MatchResult?): LocalTime? {
        val g = m?.groupValues ?: return null
        return runCatching {
            if (g[1].isNotEmpty()) { val h = g[1].toInt(); if (h !in 1..12) return null; LocalTime.of(h % 12 + (if (g[3].lowercase() == "p") 12 else 0), g[2].toIntOrNull() ?: 0) }
            else LocalTime.of(g[4].toInt(), g[5].toInt())
        }.getOrNull()
    }
    /** The first time of day written in [s]. */
    fun timeIn(s: String): LocalTime? = time(Regex("(?i)(?<![\\d:/.])(?:$TIME)").find(s))

    private val nearly = Regex("(?<![0-9A-Za-z/])([0-9OoBIlS|]{1,4})(?:\\s?([/])\\s?|([.\\-]))([0-9OoBIlS|]{1,2})(?:\\s?\\2\\s?|\\3)(2[0Oo][0-9OoBIlS|]{2}|[0-9OoBIlS|]{2})(?=\\d{1,2}:\\d\\d|[^0-9A-Za-z/]|$)")
    private val lostSlash = Regex("(?<![\\d/])(0?[1-9]|[12]\\d|3[01])(?:/([0-3]\\d)[1Il|]?|[1Il|]([0-3]\\d)/)(20[1-4]\\d)(?!\\d)")
    /**
     * The numbers of a day put right where the camera took a letter for one ("0B/11/2022", "12/l4/2026"), put air round the slashes, ran the time into
     * the year ("12/14/20265:42 PM") or missed a slash ("12/1412026"): the day was lost and today's stood in for it. Only what is shaped like a day changes.
     */
    fun mended(text: String): String {
        val a = nearly.replace(text) { m ->
            val g = m.groupValues; val all = g[1] + g[4] + g[5]
            if (all.count { it.isDigit() } < 4 || (g[3].isNotEmpty() && all.all { it.isDigit() } && text.getOrNull(m.range.last + 1)?.isDigit() != true)) return@replace m.value
            fun d(s: String) = s.map { "OoBIl|S".indexOf(it).let { i -> if (i < 0) it else "0081115"[i] } }.joinToString("").let { it }
            val sep = g[2].ifEmpty { g[3] }
            d(g[1]) + sep + d(g[4]) + sep + d(g[5]) + if (text.getOrNull(m.range.last + 1)?.isDigit() == true) " " else ""
        }
        return lostSlash.replace(a) { m -> val g = m.groupValues; g[1] + "/" + g[2].ifEmpty { g[3] } + "/" + g[4] }
    }

    /** "05/06/2026" is the day first where people write it so ([dayFirstHere]), unless it can't be. */
    fun all(text: String, today: LocalDate = LocalDate.now(), dayFirstHere: Boolean = PaperPlace.dayFirst(text)): List<Found> {
        val out = ArrayList<Found>()
        fun put(r: IntRange, y: Int?, m: Int, d: Int) {
            if (out.any { it.range.first <= r.last && r.first <= it.range.last }) return
            // No year: the one that makes it next to come. A day just gone (up to two months) is this year's, not next year's.
            val day = runCatching { if (y != null) LocalDate.of(y, m, d) else LocalDate.of(today.year, m, d).let { if (it < today.minusDays(60)) it.plusYears(1) else if (it > today.plusDays(305)) it.minusYears(1) else it } }.getOrNull() ?: return
            val t = time(after.find(text.substring(r.last + 1).take(40))) ?: time(before.find(text.substring(0, r.first).takeLast(40)))
            out += Found(r, day, t, y != null)
        }
        fun month(s: String) = names.indexOf(s.lowercase().take(3)) + 1
        fun year(s: String): Int? = s.toIntOrNull()?.takeIf { it in 1900..2200 }
        for (m in iso.findAll(text)) put(m.range, m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        for (m in numbers.findAll(text)) {
            val a = m.groupValues[1].toInt(); val b = m.groupValues[3].toInt(); val y = m.groupValues[4].toInt().let { if (it < 100) it + 2000 else it }
            if (a > 12 || (dayFirstHere && b <= 12)) put(m.range, y, b, a) else put(m.range, y, a, b)
        }
        // "may" and "march" are ordinary words too: without a year they need their capital.
        fun word(mon: String, y: Int?) = y != null || mon.lowercase() !in setOf("may", "march", "mar") || mon[0].isUpperCase()
        for (m in monthFirst.findAll(text)) { val y = year(m.groupValues[3]); if (word(m.groupValues[1], y)) put(m.range, y, month(m.groupValues[1]), m.groupValues[2].toInt()) }
        for (m in dayFirst.findAll(text)) { val y = year(m.groupValues[3]); if (word(m.groupValues[2], y)) put(m.range, y, month(m.groupValues[2]), m.groupValues[1].toInt()) }
        for (m in short.findAll(text)) { val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt(); if (a > 12 || (dayFirstHere && b <= 12)) put(m.range, null, b, a) else put(m.range, null, a, b) }
        return out.sortedBy { it.range.first }
    }

    private val wanted = Regex("(?i)\\b(appointment|appt|due|pay by|deadline|respond by|reply by|before|by|no later than|expires?|expiry|renew(al)?|scheduled|booked|booking|visit|see you|on|date:?|starts?|until)\\b")
    private val wrote = Regex("(?i)\\b(statement date|invoice date|issued|date of (issue|letter)|printed|billing period|service period|period|since|from|born|birth)\\b")

    /**
     * The day a letter is about: a day still to come, best one that has a time or stands by "appointment", "due", "on"…; the day the letter was
     * written (alone on its line, or "invoice date") only when there is no other.
     */
    fun key(text: String, today: LocalDate = LocalDate.now()): Found? {
        fun worth(f: Found): Int {
            val lead = text.substring(0, f.range.first).takeLast(60).replace('\n', ' ')
            val line = text.substring(text.lastIndexOf('\n', f.range.first).coerceAtLeast(0), text.indexOf('\n', f.range.last).let { if (it < 0) text.length else it })
            val alone = line.count { it.isLetterOrDigit() } <= text.substring(f.range).count { it.isLetterOrDigit() } + 2
            return (if (f.day >= today) 8 else 0) + (if (f.time != null) 3 else 0) + (if (wanted.containsMatchIn(lead)) 4 else 0) - (if (wrote.containsMatchIn(lead.takeLast(30))) 5 else 0) - (if (alone) 2 else 0)
        }
        return all(text, today).maxWithOrNull(compareBy<Found> { worth(it) }.thenBy { if (it.day >= today) -it.day.toEpochDay() else it.day.toEpochDay() })
    }
}
