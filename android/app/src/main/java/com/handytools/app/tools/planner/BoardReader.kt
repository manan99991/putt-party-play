package com.handytools.app.tools.planner

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import com.handytools.app.tools.receipts.PaperDates
import kotlin.math.abs
import kotlin.math.max

/**
 * Reads a photo of real-world planning (the iPhone's Understand rules, ported 14 Dec): a whiteboard of lists, a wall
 * calendar with notes, a people-by-day schedule, a fridge to-do list — sections, tasks (and which are already ticked),
 * events on dates with times, and who does what on which day. Works on the text the camera read and where it sits.
 * Pure, so a JVM test holds it.
 */
object BoardReader {
    enum class Kind { LISTS, CALENDAR, PEOPLE, OTHER }

    /** A piece of text on the photo; the box is 0…1 with the top-left origin. */
    data class Line(val text: String, val x: Double, val y: Double, val w: Double, val h: Double) {
        val minX get() = x; val maxX get() = x + w; val minY get() = y; val maxY get() = y + h; val midX get() = x + w / 2; val midY get() = y + h / 2
    }

    data class Item(val text: String, val section: String = "", val done: Boolean = false, val person: String? = null, val due: LocalDateTime? = null, val include: Boolean = true, val hasTime: Boolean = false)
    data class Event(val title: String, val date: LocalDateTime?, val hasTime: Boolean = false, val place: String = "", val include: Boolean = true)
    data class PersonDay(val person: String, val day: String, val what: String)

    data class Board(
        val kind: Kind = Kind.OTHER, val sections: List<String> = emptyList(), val tasks: List<Item> = emptyList(), val events: List<Event> = emptyList(),
        val people: List<PersonDay> = emptyList(), val month: YearMonth? = null, val notes: List<String> = emptyList(),
    ) { val isEmpty get() = tasks.isEmpty() && events.isEmpty() && people.isEmpty() }

    val weekdays = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")

    fun weekday(s: String): Int? {
        val t = s.uppercase().trim { !it.isLetter() }
        if (t.length < 3) return null
        val full = listOf("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY")
        val i = weekdays.indexOf(t.take(3))
        if (i >= 0 && (t.length <= 4 || full[i] == t)) return i
        if (t == "TUES") return 1
        if (t == "THUR" || t == "THURS") return 3
        return null
    }

    fun parse(lines: List<Line>, now: LocalDateTime): Board {
        val clean = lines.filter { !isJunk(it.text) }
        val heads = clean.filter { weekday(it.text) != null }
        val distinct = heads.mapNotNull { weekday(it.text) }.toSet()
        if (distinct.size >= 4) {
            val dayNumbers = clean.filter { dayNumber(it.text) != null }
            if (dayNumbers.size >= 6) return calendar(clean, heads, now)
            return people(clean, heads, now)
        }
        return lists(clean, now)
    }

    fun isJunk(s: String): Boolean {
        val t = s.trim()
        if (t.length < 2) return dayNumber(t) == null
        val letters = t.count { it.isLetterOrDigit() }
        if (letters.toDouble() / t.length < 0.4) return true
        if (Regex("[A-Za-z]").containsMatchIn(t) && Regex("[\\p{IsCyrillic}\\p{IsHangul}]").containsMatchIn(t)) return true
        val low = t.lowercase()
        return listOf("shutterstock", "www.nipic", "expo", "quartet").any { low.contains(it) }
    }

    fun dayNumber(s: String): Int? {
        val t = s.trim()
        if (t.length > 2) return null
        val n = t.toIntOrNull() ?: return null
        return if (n in 1..31) n else null
    }

    private val doneMarks = setOf('✓', '✔', '☑', '☒', '✅', '√')
    private val boxMarks = setOf('☐', '□', '◻', '▢', '○', '◯', '•', '·', '-', '–', '—', '*', '■', '▪')

    /** One item's text without its checkbox, bullet or number, and whether it was ticked. */
    fun item(raw: String): Triple<String, Boolean, Boolean> {
        var s = raw.trim(); var done = false; var boxed = false
        if (s.lowercase().startsWith("[x]") || s.lowercase().startsWith("[✓]")) { done = true; boxed = true; s = s.drop(3) }
        else if (s.startsWith("[ ]") || s.startsWith("[]")) { boxed = true; s = s.dropWhile { it == '[' || it == ']' || it == ' ' } }
        while (s.isNotEmpty() && (s[0] in doneMarks || s[0] in boxMarks)) {
            if (s[0] in doneMarks) done = true
            boxed = true; s = s.drop(1).trim()
        }
        // An empty "[ ]" the phone read as "J", "[J", "[1" or "L]" in front of the words (23 Dec: "J Buy paint").
        Regex("""^(?:[\[({|][^\w\s]?[JLIl1|]?[\])}|]?|[JL][\])|])\s+(?=[\p{L}\d])""").find(s)?.let { if (s.length > it.value.length + 2) { boxed = true; s = s.substring(it.value.length) } }
        if (s.length > 3 && "oO0D".contains(s[0]) && s[1] == ' ') { boxed = true; s = s.drop(2) }
        // An empty box read as "(o" / "[0" run into the word ("(omilk"): on the phone's text recognition a drawn "[ ]"
        // often comes back so. Only when no closing bracket follows in that word, so "(optional) milk" stays.
        Regex("""^[(\[{][oO0]?(?=\S)""").find(s)?.let { m ->
            val word = s.takeWhile { !it.isWhitespace() }
            if (word.none { it == ')' || it == ']' || it == '}' } && s.length > m.value.length + 2) { boxed = true; s = s.substring(m.value.length) }
        }
        Regex("""^\(?\d{1,2}[.)]\s+""").find(s)?.let { s = s.substring(it.range.last + 1); boxed = true }
        if (s.isNotEmpty() && s.last() in doneMarks) { done = true; s = s.dropLast(1) }
        // "paint -2 cans": the dash between words stands on its own.
        s = s.replace(Regex("(?<=\\p{L}) [-–—](?=\\d+ \\p{L})"), " - ")
        return Triple(s.trim { it.isWhitespace() || it == ':' }, done, boxed)
    }

    fun isHeading(raw: String, height: Double, median: Double): Boolean {
        val t = raw.trim()
        val letters = t.filter { it.isLetter() }
        if (weekday(t) != null) return true
        if (letters.length < 3 || t.split(' ').filter { it.isNotEmpty() }.size > 5) return false
        if (t.isNotEmpty() && (t[0] in doneMarks || t[0] in boxMarks)) return false
        val caps = letters == letters.uppercase() && letters != letters.lowercase()
        return caps || t.endsWith(":") || (t.endsWith("!") && caps) || height > median * 1.6
    }

    fun columns(lines: List<Line>): List<List<Line>> {
        var cols = ArrayList<MutableList<Line>>()
        for (l in lines.sortedBy { it.minX }) {
            val i = cols.indexOfFirst { c -> c.any { abs(it.minX - l.minX) < 0.06 } }
            if (i >= 0) cols[i].add(l) else cols.add(arrayListOf(l))
        }
        val real = cols.filter { it.size >= 3 }
        if (real.isNotEmpty()) {
            for (c in cols.filter { it.size < 3 }) for (l in c) {
                val best = real.minByOrNull { abs(it[0].minX - l.minX) }!!
                best.add(l)
            }
            cols = ArrayList(cols.filter { it.size >= 3 })
        }
        return cols.sortedBy { c -> c.minOf { it.minX } }.map { c -> c.sortedBy { it.minY } }
    }

    /** Rows that start with a day ("Mon Dec 28   Dentist 9:30"), read as one piece or as two side by side: events, and the lines that are left. */
    private fun agenda(lines: List<Line>, now: LocalDateTime): Pair<List<Event>, List<Line>> {
        val events = ArrayList<Event>(); val used = HashSet<Line>()
        for (l in lines.sortedBy { it.minY }) {
            if (l in used) continue
            val row = lines.filter { it !in used && it.minX >= l.minX && abs(it.midY - l.midY) < 0.6 * max(l.h, it.h) }.sortedBy { it.minX }
            if (row.firstOrNull() !== l) continue
            val all = row.joinToString("  ") { it.text.trim() }
            val d = PaperDates.all(all, now.toLocalDate()).firstOrNull() ?: continue
            val head = all.substring(0, d.range.first).trim().trim(',', '.')
            if (head.isNotEmpty() && weekday(head) == null) continue
            var title = all.substring(d.range.last + 1).trim()
            if (title.count { it.isLetter() } < 2) continue
            val t = time(title)?.takeIf { x -> title.substring(x.third).any { it == ':' || it.isLetter() } }
            if (t != null) title = title.removeRange(t.third)
            title = title.trim { it.isWhitespace() || it in "@-–—,:|•" }.removeSuffix(" at").trim()
            events += Event(title.ifEmpty { all }, if (t != null) d.day.atTime(t.first, t.second) else d.day.atStartOfDay(), hasTime = t != null)
            used += row
        }
        // One such row in a list of jobs is a job with a date; two or more are a plan for the week.
        return if (events.size < 2) emptyList<Event>() to lines else { val top = used.minOf { it.minY }; events to lines.filter { it !in used && (it.midY > top || item(it.text).third) } }   // a title over the plan isn't a job
    }

    fun lists(all: List<Line>, now: LocalDateTime): Board {
        // A bare "J" or "L" in front of two or more lines is their boxes, not two people called J.
        val bare = Regex("^[JL]\\s+(?=\\p{L})"); val boxes = all.any { bare.containsMatchIn(it.text.trim()) } && all.count { bare.containsMatchIn(it.text.trim()) || item(it.text).third } >= 2
        val (events, lines) = agenda(if (boxes) all.map { it.copy(text = it.text.trim().replace(bare, "☐ ")) } else all, now)
        val heights = lines.map { it.h }.sorted()
        val median = if (heights.isEmpty()) 0.0 else heights[heights.size / 2]
        val sections = ArrayList<String>(); val tasks = ArrayList<Item>()
        for (col in columns(lines)) {
            var section = ""; var day: LocalDate? = null
            for (l in col) {
                // Jobs written under "Saturday" are for that Saturday.
                if (isHeading(l.text, l.h, median)) { section = l.text.trim { it == ':' || it == ' ' }; sections.add(section); day = weekday(section)?.let { nextDay(weekdays[it], now.toLocalDate()) }; continue }
                val (text, done, _) = item(l.text)
                if (text.count { it.isLetter() } < 2) continue
                val (d, timed) = whenIn(text, now, day)
                tasks.add(Item(text, section, done, due = d, hasTime = timed))
            }
        }
        return Board(Kind.LISTS, sections, tasks, events)
    }

    /** When a job is for, and whether it has a time: the day in its own words, else [under] (the day it's written under), else today for a time still to come. */
    fun whenIn(s: String, now: LocalDateTime, under: LocalDate? = null): Pair<LocalDateTime?, Boolean> {
        val t = PaperDates.timeIn(s)
        val day = due(s, now)?.toLocalDate() ?: under ?: t?.let { now.toLocalDate().takeIf { d -> d.atTime(t).isAfter(now) } } ?: return null to false
        return (if (t != null) day.atTime(t) else day.atStartOfDay()) to (t != null)
    }

    /** "by Friday", "tomorrow", "today", "by Dec 30", "12/30" in a task: the day it's due. */
    fun due(s: String, now: LocalDateTime): LocalDateTime? {
        val low = s.lowercase()
        val today = now.toLocalDate()
        if (low.contains("tomorrow")) return today.plusDays(1).atStartOfDay()
        if (low.contains("today")) return today.atStartOfDay()
        val names = listOf("sun", "mon", "tue", "wed", "thu", "fri", "sat")
        val days = listOf(DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY)
        names.forEachIndexed { i, n ->
            if (Regex("\\b$n[a-z]*\\b").containsMatchIn(low) && Regex("\\b(by|on|due|before)\\s+$n").containsMatchIn(low))
                return today.with(TemporalAdjusters.next(days[i])).atStartOfDay()
        }
        return PaperDates.all(s, today).firstOrNull()?.day?.atStartOfDay()
    }

    /** Which month a calendar shows: the one where the day numbers sit under the right weekdays (Mon = 0). */
    fun month(placed: List<Pair<Int, Int>>, now: LocalDateTime): YearMonth? {
        if (placed.isEmpty()) return null
        var best: YearMonth? = null; var bestHits = 0
        for (offset in listOf(0L, 1L, -1L, 2L)) {
            val ym = YearMonth.from(now).plusMonths(offset)
            val hits = placed.count { (day, wd) -> day <= ym.lengthOfMonth() && ym.atDay(day).dayOfWeek.value - 1 == wd }
            if (hits > bestHits) { best = ym; bestHits = hits }
        }
        return if (best != null && bestHits >= placed.size * 0.6) best else null
    }

    /** A time written on a calendar: "1930", "900", "7:30pm", "7pm", "19:30". (hour, minute, the text's range) */
    fun time(s: String): Triple<Int, Int, IntRange>? {
        Regex("""\b(\d{1,2})(?::(\d{2}))?\s?(am|pm|a\.m\.|p\.m\.)""", RegexOption.IGNORE_CASE).find(s)?.let { m ->
            val t = m.value.lowercase()
            val nums = t.split(Regex("\\D+")).filter { it.isNotEmpty() }.map { it.toInt() }
            var h = nums.firstOrNull() ?: return null
            if (h > 12) return null
            val mi = if (nums.size > 1) nums[1] else 0
            if (t.contains("p") && h < 12) h += 12
            if (t.contains("a") && h == 12) h = 0
            return Triple(h, mi, m.range)
        }
        Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""").find(s)?.let { m -> val p = m.value.split(':').map { it.toInt() }; return Triple(p[0], p[1], m.range) }
        Regex("""\b([01]?\d|2[0-3])([0-5]0|[0-5]5|15|45)\b""").find(s)?.let { m -> val n = m.value.toInt(); return Triple(n / 100, n % 100, m.range) }
        return null
    }

    fun calendar(lines: List<Line>, heads: List<Line>, now: LocalDateTime): Board {
        val centre = HashMap<Int, Double>()
        for (h in heads) weekday(h.text)?.let { w -> if (!centre.containsKey(w)) centre[w] = h.midX }
        val headBottom = heads.maxOfOrNull { it.maxY } ?: 0.0
        fun column(x: Double): Int? = centre.minByOrNull { abs(it.value - x) }?.key
        data class Num(val day: Int, val col: Int, val y: Double)
        val numbers = lines.mapNotNull { l -> val d = dayNumber(l.text); val c = column(l.midX); if (d != null && l.minY > headBottom && c != null) Num(d, c, l.minY) else null }
        val month = month(numbers.map { it.day to it.col }, now)
        val rowHeight = max(0.06, (numbers.maxOfOrNull { it.y } ?: 1.0) / max(1, numbers.map { it.day }.toSet().size / 7 + 1))
        var section = ""
        val sections = ArrayList<String>(); val tasks = ArrayList<Item>(); val events = ArrayList<Event>(); val notes = ArrayList<String>()
        for (l in lines.sortedBy { it.minY }) {
            if (weekday(l.text) != null || dayNumber(l.text) != null) continue
            val col = column(l.midX)
            val cell = numbers.filter { it.col == col && it.y <= l.midY + 0.02 && l.midY - it.y < rowHeight * 1.4 }.maxByOrNull { it.y }
            val text = l.text.trim()
            if (cell != null && l.minY > headBottom) {
                val date: LocalDate? = month?.let { if (cell.day <= it.lengthOfMonth()) it.atDay(cell.day) else null }
                val tm = time(text)
                if (tm != null) {
                    val title = text.removeRange(tm.third).trim { it.isWhitespace() || it in "@-–," }
                    events.add(Event(title.ifEmpty { text }, date?.atTime(tm.first, tm.second), hasTime = date != null))
                } else tasks.add(Item(text, date?.let { java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).format(it) } ?: "Day ${cell.day}", due = date?.atStartOfDay()))
            } else if (isHeading(text, l.h, 0.02)) { section = text.trim { it == ':' || it == ' ' }; sections.add(section) }
            else if (l.minY > headBottom) { val (t, done, _) = item(text); tasks.add(Item(t, section.ifEmpty { "Notes" }, done)) }
        }
        if (month == null) notes.add("Couldn't tell which month this is — check the dates before adding them.")
        return Board(Kind.CALENDAR, sections, tasks, events, month = month, notes = notes)
    }

    fun people(lines: List<Line>, heads: List<Line>, now: LocalDateTime): Board {
        val centre = HashMap<Int, Double>()
        for (h in heads) weekday(h.text)?.let { w -> if (!centre.containsKey(w)) centre[w] = h.midX }
        val firstDayX = heads.minOfOrNull { it.minX } ?: 0.2
        val headBottom = heads.maxOfOrNull { it.maxY } ?: 0.0
        val names = lines.filter { it.maxX < firstDayX + 0.01 && it.minY > headBottom && it.text.count { c -> c.isLetter() } >= 3 && weekday(it.text) == null }
        if (names.isEmpty()) return lists(lines, now)
        val out = ArrayList<PersonDay>()
        for (l in lines) {
            if (l.minX < firstDayX - 0.01 || l.minY <= headBottom || weekday(l.text) != null) continue
            val row = names.minByOrNull { abs(it.midY - l.midY) } ?: continue
            if (abs(row.midY - l.midY) >= max(0.02, row.h)) continue
            val day = centre.minByOrNull { abs(it.value - l.midX) }?.key ?: continue
            out.add(PersonDay(titled(row.text), weekdays[day].lowercase().replaceFirstChar { it.uppercase() }, l.text.trim()))
        }
        return Board(Kind.PEOPLE, people = out, notes = listOf("Arrows and ditto marks that carry a job across days can't be read from text alone — check the week."))
    }

    fun titled(s: String) = s.lowercase().split(' ').filter { it.isNotEmpty() }.joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }

    /** The next date (today counts) that falls on weekday "Mon"… for a person's day. */
    fun nextDay(day: String, today: LocalDate): LocalDate? {
        val i = weekdays.indexOf(day.uppercase().take(3)); if (i < 0) return null
        return today.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(i + 1)))
    }
}
