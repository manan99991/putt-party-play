package com.handytools.app.tools.planner

import com.handytools.app.tools.planner.PlannerLogic.Entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** The planner's Today / This week / Lists, the calendar file and the checklist (the iPhone's PlannerStore). */
class PlannerLogicTest {
    private val now = LocalDateTime.of(2026, 12, 14, 9, 0)

    @Test fun aBoardBecomesEntriesAndTheViewsSortThem() {
        val board = BoardReader.Board(BoardReader.Kind.LISTS, tasks = listOf(
            BoardReader.Item("milk", "GROCERIES"), BoardReader.Item("skip me", "X", include = false),
            BoardReader.Item("send invoice", "WORK", due = now.plusDays(1).toLocalDate().atStartOfDay()),
            BoardReader.Item("old thing", "WORK", due = now.minusDays(2))),
            events = listOf(BoardReader.Event("Dentist", now.withHour(15), true)),
            people = listOf(BoardReader.PersonDay("Anna", "Wed", "Swim")))
        val e = PlannerLogic.fromBoard(board, "Photo", LocalDate.of(2026, 12, 14))
        assertEquals(listOf("milk", "send invoice", "old thing", "Dentist", "Anna: Swim"), e.map { it.text })
        assertEquals("Events", e[3].list); assertTrue(e[3].isEvent)
        assertEquals(LocalDate.of(2026, 12, 16).atStartOfDay(), e[4].due)
        assertEquals("overdue and not done shows today, in time order", listOf("old thing", "Dentist"), PlannerLogic.today(e, now).map { it.text })
        assertEquals(listOf(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 16)), PlannerLogic.week(e, now).map { it.first })
        assertEquals(listOf("GROCERIES", "WORK", "Anna"), PlannerLogic.lists(e).map { it.first })
    }

    @Test fun eventsBecomeOneCalendarFileAndTasksAChecklist() {
        val items = listOf(Entry(text = "Dentist", list = "Events", due = now.withHour(15), hasTime = true, isEvent = true, place = "High St, 2"),
            Entry(text = "Fair", list = "Events", due = now, isEvent = true), Entry(text = "milk", list = "G"), Entry(text = "eggs", list = "G", done = true))
        val ics = PlannerLogic.ics(items, now)
        assertTrue(ics.startsWith("BEGIN:VCALENDAR") && ics.trimEnd().endsWith("END:VCALENDAR"))
        assertEquals(2, Regex("BEGIN:VEVENT").findAll(ics).count())
        assertTrue(ics.contains("DTSTART:20261214T150000") && ics.contains("DTSTART;VALUE=DATE:20261214") && ics.contains("LOCATION:High St\\, 2"))
        assertEquals("☐ milk\n☑ eggs", PlannerLogic.checklist(items))
    }

    @Test fun whatCanStillBeRemindedOf() {
        val at = java.time.LocalDateTime.of(2026, 12, 23, 14, 0); val day = at.toLocalDate()
        fun e(t: String, due: java.time.LocalDateTime?, timed: Boolean = false, done: Boolean = false) = PlannerLogic.Entry(text = t, list = "x", due = due, hasTime = timed, done = done)
        val r = PlannerLogic.toRemind(listOf(e("no day", null), e("gone", at.minusHours(1), true), e("done", at.plusDays(1), true, true), e("at four", at.plusHours(2), true),
            e("tomorrow", day.plusDays(1).atStartOfDay()), e("today", day.atStartOfDay()), e("yesterday", day.minusDays(1).atStartOfDay())), at)
        org.junit.Assert.assertEquals(listOf("at four" to at.plusHours(2), "tomorrow" to day.plusDays(1).atTime(9, 0), "today" to at.plusHours(1)), r.map { it.first.text to it.second })
    }
}
