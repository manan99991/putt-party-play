package com.handytools.app.tools.planner

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/** The planner's pure parts (the iPhone's PlannerStore views), so a JVM test holds them. */
object PlannerLogic {
    data class Entry(val id: String = UUID.randomUUID().toString(), val text: String, val list: String, val done: Boolean = false,
                     val due: LocalDateTime? = null, val hasTime: Boolean = false, val person: String? = null, val place: String = "",
                     val isEvent: Boolean = false, val source: String = "",
                     val repeats: Repeats? = null, /** An alert at its time. */ val reminds: Boolean? = null,
                     /** The day of the month it's meant for (a 31st that had to be the 30th once). */ val dayOfMonth: Int? = null)

    enum class Repeats(val title: String) {
        DAILY("Every day"), WEEKDAYS("Weekdays"), WEEKLY("Every week"), MONTHLY("Every month"), YEARLY("Every year");
        private fun weekend(t: LocalDateTime) = t.dayOfWeek == java.time.DayOfWeek.SATURDAY || t.dayOfWeek == java.time.DayOfWeek.SUNDAY
        /** The next time after the one just done, never one that has passed already. A bill on the 31st stays on the 31st, or the last day of a short month. */
        fun next(after: LocalDateTime, now: LocalDateTime = LocalDateTime.now(), day: Int? = null): LocalDateTime {
            var t = after; var n = 0L
            do {
                n++
                t = when (this) {
                    DAILY -> after.plusDays(n)
                    WEEKDAYS -> { var x = t.plusDays(1); while (weekend(x)) x = x.plusDays(1); x }
                    WEEKLY -> after.plusWeeks(n)
                    MONTHLY -> after.plusMonths(n).let { m -> if (day != null) m.withDayOfMonth(minOf(day, java.time.YearMonth.from(m).lengthOfMonth())) else m }
                    YEARLY -> after.plusYears(n)
                }
            } while (t.isBefore(now.toLocalDate().atStartOfDay()) && n < 5000)
            return t
        }
        fun isWeekend(t: LocalDateTime) = weekend(t)
    }

    /** "Call the dentist Friday 3pm", "water the plants every Sunday", one a line: what to do, when, and how often. The words stay as typed. Pure. */
    fun typed(text: String, list: String, now: LocalDateTime): List<Entry> = text.split('\n', '\r').map { it.trim { c -> c in "•-*☐ \t" } }.filter { it.isNotEmpty() }.map { line ->
        val low = line.lowercase()
        fun has(p: String) = Regex(p).containsMatchIn(low)
        val names = listOf("sun", "mon", "tue", "wed", "thu", "fri", "sat")
        val day = names.indexOfFirst { has("\\b$it(day|s|rs|sday|nesday|rsday|urday|days?|sdays|nesdays|rsdays|urdays)?\\b") && !(it == "sun" && has("\\b(the sun|sun ?screen)\\b")) && !(it == "sat" && has("\\bsat (down|on)\\b")) }.takeIf { it >= 0 }
        val repeats = when {
            has("\\bevery (day|morning|evening|night)\\b|\\bdaily\\b") -> Repeats.DAILY
            has("\\b(every weekday|on weekdays|weekdays)\\b") -> Repeats.WEEKDAYS
            has("\\b(every week|weekly)\\b") || (day != null && has("\\bevery (sun|mon|tue|wed|thu|fri|sat)")) -> Repeats.WEEKLY
            has("\\b(every month|monthly)\\b") -> Repeats.MONTHLY
            has("\\b(every year|yearly|annually)\\b") -> Repeats.YEARLY
            else -> null
        }
        var due: LocalDateTime? = BoardReader.due(line, now)
        if (due == null && day != null) { val dow = java.time.DayOfWeek.of(if (day == 0) 7 else day); due = now.toLocalDate().with(java.time.temporal.TemporalAdjusters.nextOrSame(dow)).atStartOfDay() }
        var hasTime = false
        val clock = com.handytools.app.tools.untangle.DayPlan.clock(line, due?.let { if (it.toLocalDate() == now.toLocalDate()) now else it.toLocalDate().atStartOfDay() } ?: now)
        if (clock != null) { due = clock; hasTime = true } else due = due?.toLocalDate()?.atStartOfDay()
        if (due == null && repeats != null) { val d0 = now.toLocalDate().atStartOfDay(); due = if (repeats == Repeats.WEEKDAYS && repeats.isWeekend(now)) repeats.next(d0, now) else d0 }
        Entry(text = line, list = list, source = list, due = due, hasTime = hasTime, repeats = repeats, reminds = if (hasTime) true else null)
    }

    /** Ticked: one that repeats moves on to its next day instead of being done; that day is returned to be said. */
    fun ticked(e: Entry, now: LocalDateTime): Pair<Entry, LocalDateTime?> {
        val r = e.repeats; val d = e.due
        if (r == null || e.done || d == null) return e.copy(done = !e.done) to null
        val day = e.dayOfMonth ?: d.dayOfMonth
        val next = r.next(d, now, if (r == Repeats.MONTHLY) day else null)
        return e.copy(due = next, dayOfMonth = if (r == Repeats.MONTHLY) day else e.dayOfMonth) to next
    }

    /** The ones with a time that ring by themselves, soonest first; 20 at most, so medicines and others keep room for theirs. */
    fun ringing(all: List<Entry>, now: LocalDateTime): List<Entry> = all.filter { !it.done && it.hasTime && it.reminds == true && (it.due?.isAfter(now) == true) }.sortedBy { it.due }.take(20)

    /** To send to someone: a list they can read and tick off anywhere. */
    fun words(items: List<Entry>, title: String? = null, t: (String) -> String = { it }): String {
        val rows = items.map { e ->
            val whenSaid = e.due?.let { if (e.hasTime) DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM, java.time.format.FormatStyle.SHORT).format(it) else DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).format(it) }
            (if (e.done) "☑ " else "☐ ") + e.text + listOfNotNull(whenSaid, e.repeats?.let { t(it.title) }, if (e.person == e.list) null else e.person, e.place.ifEmpty { null }).joinToString("") { " · $it" }
        }
        return (listOfNotNull(title) + rows).joinToString("\n")
    }

    /** A list in the order it was dragged into; everything else stays where it was. */
    fun reorder(all: List<Entry>, ids: List<String>): List<Entry> {
        val at = all.indices.filter { all[it].id in ids }; val moved = ids.mapNotNull { id -> all.firstOrNull { it.id == id } }
        if (at.size != moved.size) return all
        val out = all.toMutableList(); for ((i, e) in at.zip(moved)) out[i] = e
        return out
    }

    /** What can still be reminded of, and when: at its time, or at nine that morning when only the day is known. Today with no time and nine gone by: an hour from now. */
    fun toRemind(items: List<Entry>, now: LocalDateTime): List<Pair<Entry, LocalDateTime>> = items.filter { !it.done && it.due != null }.mapNotNull { e ->
        val d = e.due!!; val at = if (e.hasTime) d else d.toLocalDate().atTime(9, 0).let { if (it <= now && d.toLocalDate() == now.toLocalDate()) now.plusHours(1).withMinute(0).withSecond(0).withNano(0) else it }
        if (at > now) e to at else null
    }

    /** Everything included on a board, as planner entries; each person's day is an entry named for them. Pure. */
    fun fromBoard(b: BoardReader.Board, source: String, today: LocalDate): List<Entry> {
        val out = ArrayList<Entry>()
        b.tasks.filter { it.include && it.text.isNotEmpty() }.forEach { out.add(Entry(text = it.text, list = it.section.ifEmpty { source }, done = it.done, due = it.due, hasTime = it.hasTime, person = it.person, source = source)) }
        b.events.filter { it.include }.forEach { out.add(Entry(text = it.title, list = "Events", due = it.date, hasTime = it.hasTime, place = it.place, isEvent = true, source = source)) }
        b.people.forEach { p -> out.add(Entry(text = "${p.person}: ${p.what}", list = p.person, due = BoardReader.nextDay(p.day, today)?.atStartOfDay(), person = p.person, source = source)) }
        return out
    }

    /** Due today (and anything overdue and not done), in time order. Pure. */
    fun today(all: List<Entry>, now: LocalDateTime): List<Entry> = all.filter { e ->
        val d = e.due ?: return@filter false
        d.toLocalDate() == now.toLocalDate() || (d.toLocalDate().isBefore(now.toLocalDate()) && !e.done)
    }.sortedBy { it.due }
    fun week(all: List<Entry>, now: LocalDateTime): List<Pair<LocalDate, List<Entry>>> = (0L until 7L).mapNotNull { i ->
        val day = now.toLocalDate().plusDays(i)
        val items = all.filter { it.due?.toLocalDate() == day }
        if (items.isEmpty()) null else day to items
    }
    fun lists(all: List<Entry>): List<Pair<String, List<Entry>>> =
        all.filter { !it.isEvent }.map { it.list }.distinct().map { n -> n to all.filter { it.list == n && !it.isEvent } }

    /** Dated events as one calendar file: any calendar app takes them all in one go. Pure. */
    fun ics(events: List<Entry>, stamp: LocalDateTime): String {
        val f = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss"); val d = DateTimeFormatter.ofPattern("yyyyMMdd")
        val sb = StringBuilder("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Tenzy//Planner//EN\r\n")
        for (e in events.filter { it.isEvent && it.due != null }) {
            val due = e.due!!
            sb.append("BEGIN:VEVENT\r\nUID:${e.id}@tenzy\r\nDTSTAMP:${f.format(stamp)}\r\n")
            if (e.hasTime) sb.append("DTSTART:${f.format(due)}\r\nDTEND:${f.format(due.plusHours(1))}\r\n")
            else sb.append("DTSTART;VALUE=DATE:${d.format(due)}\r\nDTEND;VALUE=DATE:${d.format(due.plusDays(1))}\r\n")
            sb.append("SUMMARY:${e.text.replace(",", "\\,").replace(";", "\\;")}\r\n")
            if (e.place.isNotEmpty()) sb.append("LOCATION:${e.place.replace(",", "\\,")}\r\n")
            sb.append("END:VEVENT\r\n")
        }
        return sb.append("END:VCALENDAR\r\n").toString()
    }

    /** A checklist that pastes cleanly into Google Keep, Tasks or a message. Pure. */
    fun checklist(items: List<Entry>): String = items.filter { !it.isEvent }.joinToString("\n") { (if (it.done) "☑ " else "☐ ") + it.text }

}
