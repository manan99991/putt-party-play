package com.handytools.app.tools.planner

import com.handytools.app.tools.planner.BoardReader.Line
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.YearMonth

/** Photo to Checklist's reader: lists with ticks, a wall calendar, and a family week (the iPhone's Understand rules). */
class BoardReaderTest {
    private val now = LocalDateTime.of(2026, 12, 14, 9, 0)   // a Monday

    @Test fun aWhiteboardOfListsKeepsSectionsAndTicks() {
        val lines = listOf(
            Line("GROCERIES", 0.05, 0.05, 0.2, 0.05), Line("☐ milk", 0.05, 0.12, 0.15, 0.03), Line("✓ eggs", 0.05, 0.17, 0.15, 0.03), Line("- bread by friday", 0.05, 0.22, 0.25, 0.03),
            Line("WORK", 0.55, 0.05, 0.15, 0.05), Line("1. send invoice", 0.55, 0.12, 0.25, 0.03), Line("2. call Sam tomorrow", 0.55, 0.17, 0.3, 0.03), Line("[x] book room", 0.55, 0.22, 0.25, 0.03))
        val b = BoardReader.parse(lines, now)
        assertEquals(BoardReader.Kind.LISTS, b.kind)
        assertEquals(listOf("GROCERIES", "WORK"), b.sections)
        assertEquals(listOf("milk", "eggs", "bread by friday", "send invoice", "call Sam tomorrow", "book room"), b.tasks.map { it.text })
        assertEquals(listOf(false, true, false, false, false, true), b.tasks.map { it.done })
        assertEquals("GROCERIES", b.tasks[0].section); assertEquals("WORK", b.tasks[3].section)
        assertEquals(LocalDateTime.of(2026, 12, 18, 0, 0), b.tasks[2].due)
        assertEquals(LocalDateTime.of(2026, 12, 15, 0, 0), b.tasks[4].due)
    }

    @Test fun aWallCalendarFindsItsMonthAndTimedEvents() {
        val lines = ArrayList<Line>()
        listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN").forEachIndexed { i, d -> lines.add(Line(d, 0.05 + i * 0.13, 0.05, 0.08, 0.03)) }
        // December 2026 starts on a Tuesday.
        for (day in 1..20) {
            val wd = (day) % 7            // Tue=1 … for 1 Dec 2026
            val row = (day + 1 - 1) / 7
            val col = (day) % 7
            lines.add(Line(day.toString(), 0.05 + col * 0.13, 0.12 + ((day + 0) / 7) * 0.15, 0.03, 0.03))
            if (wd < 0 || row < 0) continue
        }
        lines.add(Line("Dentist 3pm", 0.05 + 2 * 0.13, 0.12 + 0.15 * 0 + 0.05, 0.1, 0.025))   // under the 2nd (a Wednesday)
        val b = BoardReader.parse(lines, now)
        assertEquals(BoardReader.Kind.CALENDAR, b.kind)
        assertEquals(YearMonth.of(2026, 12), b.month)
        val e = b.events.single()
        assertEquals("Dentist", e.title)
        assertEquals(LocalDateTime.of(2026, 12, 2, 15, 0), e.date)
    }

    @Test fun timesAndDaysAreRead() {
        assertEquals(Triple(19, 30, 0..5), BoardReader.time("7:30pm swim")!!.let { Triple(it.first, it.second, it.third) })
        assertEquals(19 to 30, BoardReader.time("swim 1930")!!.let { it.first to it.second })
        assertEquals(9 to 0, BoardReader.time("9:00 standup")!!.let { it.first to it.second })
        assertNull(BoardReader.time("no time here"))
        assertEquals(3, BoardReader.weekday("Thurs")); assertEquals(0, BoardReader.weekday("Monday")); assertNull(BoardReader.weekday("Monkey"))
        assertTrue(BoardReader.isJunk("**")); assertTrue(BoardReader.isJunk("hello реранння")); assertEquals(null, BoardReader.dayNumber("32"))
    }

    @Test fun aFamilyWeekSaysWhoDoesWhatEachDay() {
        val lines = ArrayList<Line>()
        listOf("MON", "TUE", "WED", "THU", "FRI").forEachIndexed { i, d -> lines.add(Line(d, 0.25 + i * 0.15, 0.05, 0.08, 0.03)) }
        lines.add(Line("ANNA", 0.02, 0.15, 0.12, 0.03)); lines.add(Line("BEN", 0.02, 0.25, 0.12, 0.03))
        lines.add(Line("Swim", 0.25, 0.15, 0.08, 0.03)); lines.add(Line("Piano", 0.55, 0.15, 0.08, 0.03)); lines.add(Line("Football", 0.40, 0.25, 0.1, 0.03))
        val b = BoardReader.parse(lines, now)
        assertEquals(BoardReader.Kind.PEOPLE, b.kind)
        assertEquals(setOf(Triple("Anna", "Mon", "Swim"), Triple("Anna", "Wed", "Piano"), Triple("Ben", "Tue", "Football")),
            b.people.map { Triple(it.person, it.day, it.what) }.toSet())
        assertEquals(java.time.LocalDate.of(2026, 12, 16), BoardReader.nextDay("Wed", now.toLocalDate()))
    }

    @Test fun anEmptyBoxReadIntoTheWordIsABox() {
        assertEquals(Triple("milk", false, true), BoardReader.item("(omilk"))
        assertEquals(Triple("bread", false, true), BoardReader.item("[0bread"))
        assertEquals("(optional) milk", BoardReader.item("(optional) milk").first)
        assertEquals("eggs", BoardReader.item("[x] eggs").first)
    }

    // 23 Dec: ten things were added from a clear list and Today and This week stayed empty.
    private val wed = LocalDateTime.of(2026, 12, 23, 9, 0)
    private fun list(vararg t: String) = t.mapIndexed { i, x -> BoardReader.Line(x, 0.1, 0.1 + 0.08 * i, 0.02 * x.length, 0.04) }
    @Test fun daysAndTimesInAListAreRead() {
        val b = BoardReader.parse(list("Saturday", "J Buy paint - 2 cans", "J Call the plumber", "[x] Book dentist", "[J Pick up Leo at 4pm", "J Return library books by Dec 30", "[ ] Pay rent by 1/2"), wed)
        assertEquals(listOf("Buy paint - 2 cans", "Call the plumber", "Book dentist", "Pick up Leo at 4pm", "Return library books by Dec 30", "Pay rent by 1/2"), b.tasks.map { it.text })
        assertEquals("under Saturday", LocalDateTime.of(2026, 12, 26, 0, 0), b.tasks[0].due)
        assertEquals(LocalDateTime.of(2026, 12, 26, 16, 0), b.tasks[3].due); assertTrue(b.tasks[3].hasTime)
        assertEquals(LocalDateTime.of(2026, 12, 30, 0, 0), b.tasks[4].due); assertEquals(LocalDateTime.of(2027, 1, 2, 0, 0), b.tasks[5].due); assertTrue(b.tasks[2].done)
    }
    @Test fun aWeekPlanBecomesEventsAlsoWhenReadInTwoPieces() {
        val whole = BoardReader.parse(list("Week plan", "Mon Dec 28   Dentist 9:30", "Tue Dec 29   Team lunch 12:00", "Wed Dec 30   Library books due", "Thu Dec 31   Party at Ann’s 8 pm", "Fri Jan 1   Family brunch 11:00"), wed)
        assertEquals(listOf("Dentist", "Team lunch", "Library books due", "Party at Ann’s", "Family brunch"), whole.events.map { it.title })
        assertTrue("its title is no job", whole.tasks.isEmpty())
        assertEquals("one box read as a letter among real boxes", "Pick up Leo", BoardReader.parse(list("[ ] Buy paint", "[x] Book dentist", "J Pick up Leo"), wed).tasks[2].text)
        assertEquals(LocalDateTime.of(2026, 12, 28, 9, 30), whole.events[0].date); assertEquals(LocalDateTime.of(2027, 1, 1, 11, 0), whole.events[4].date); assertEquals(LocalDateTime.of(2026, 12, 31, 20, 0), whole.events[3].date)
        val two = BoardReader.parse(listOf("Mon Dec 28" to "Dentist 9:30", "Tue Dec 29" to "Team lunch 12:00").flatMapIndexed { i, (a, c) -> listOf(BoardReader.Line(a, 0.1, 0.2 + 0.1 * i, 0.2, 0.04), BoardReader.Line(c, 0.5, 0.205 + 0.1 * i, 0.3, 0.04)) }, wed)
        assertEquals(listOf("Dentist", "Team lunch"), two.events.map { it.title })
    }
    @Test fun aTickedItemIsDoneAndADashStandsOnItsOwn() {
        val t = BoardReader.parse(list("✓ Book dentist", "Buy paint -2 cans", "Fix the T-shirt"), wed).tasks
        assertEquals("Book dentist", t[0].text); assertEquals(true, t[0].done); assertEquals("Buy paint - 2 cans", t[1].text); assertEquals(false, t[1].done); assertEquals("Fix the T-shirt", t[2].text)
    }
    @Test fun oneJIsAName() = assertEquals("J Smith to call", BoardReader.parse(list("J Smith to call", "Buy milk"), wed).tasks[0].text)
}
