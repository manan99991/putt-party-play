package com.handytools.app.tools.planner

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/** The planner's pure parts (the iPhone's PlannerStore views), so a JVM test holds them. */
object PlannerLogic {
    data class Entry(val id: String = UUID.randomUUID().toString(), val text: String, val list: String, val done: Boolean = false,
                     val due: LocalDateTime? = null, val hasTime: Boolean = false, val person: String? = null, val place: String = "",
                     val isEvent: Boolean = false, val source: String = "")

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
