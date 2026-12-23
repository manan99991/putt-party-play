package com.handytools.app.tools.untangle

import com.handytools.app.tools.health.HealthTools
import com.handytools.app.tools.untangle.DayPlan.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** The iPhone's UntanglePlan tests (EngineTests + UntangleFixedTimeTests), on the Android port. */
class DayPlanTest {
    private val care = if (HealthTools.ON) Kind.CARE else null
    private fun at(day: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, day, h, m)

    @Test fun readsTimes() {
        val now = at(10, 23, 21)
        assertEquals(at(11, 14), DayPlan.clock("Dentist at 2pm", now))
        assertEquals(at(11, 9, 15), DayPlan.clock("standup 9:15am", at(11, 8)))
        assertEquals(at(11, 14, 30), DayPlan.clock("meet at 14:30", at(11, 8)))
        assertEquals(at(11, 12), DayPlan.clock("lunch at noon", at(11, 8)))
        assertNull(DayPlan.clock("pick up kid at 3", now))
        assertNull(DayPlan.clock("groceries", now))
    }

    @Test fun theDentistIsAtTwo() {
        val p = DayPlan.make("Dentist at 2pm, groceries, finish report, call mom, gym, tired today", start = at(11, 8))
        val dentist = p.steps.first { it.title.lowercase().contains("dentist") }
        assertEquals(at(11, 14), dentist.start.plusMinutes((dentist.tripMinutes / 2).toLong()))
        p.steps.zipWithNext().forEach { (a, b) ->
            assertFalse("${a.title} runs into ${b.title}", a.end.isAfter(b.start))
            assertFalse(a.isRest && b.isRest)
        }
    }

    @Test fun aTimeIsNotAListColon() {
        val p = DayPlan.make("call bank at 1:30 pm, laundry, email Sam", start = at(11, 13))
        assertEquals(3, p.steps.count { !it.isRest })
    }

    @Test fun plansAroundHowYouFeel() {
        val nine = LocalDateTime.of(2026, 11, 18, 9, 0)
        val p = DayPlan.make("Shower, groceries, office work, not feeling well,", start = nine)
        assertEquals(HealthTools.ON, p.situation.unwell); assertEquals(DayPlan.Energy.LOW, p.energy)
        val real = p.steps.filter { !it.isRest }
        assertFalse("a feeling isn't a task", real.any { it.title.lowercase().contains("feeling") })
        assertEquals(listOfNotNull(Kind.GET_UP, care, Kind.HYGIENE, Kind.GROCERIES, Kind.WORK), real.map { it.kind })
        assertTrue(p.steps.any { it.isRest })
        val g = real.first { it.kind == Kind.GROCERIES }
        assertEquals(30, g.tripMinutes)
        assertEquals(HealthTools.ON, g.items.any { it.contains("pharmacy") })
        assertEquals(HealthTools.ON, p.careNote != null); assertTrue(p.encouragement.isNotEmpty())
        p.steps.zipWithNext().forEach { (a, b) -> assertEquals(a.end, b.start) }
        assertEquals(nine.plusMinutes(p.totalMinutes.toLong()), p.finishAt)
        assertTrue(p.steps.all { it.why.isNotEmpty() && it.feel.isNotEmpty() })

        var q = DayPlan.markDone(p, p.steps[0].id, nine)
        assertEquals(nine, q.steps[1].start)
        val before = q.finishAt
        q = DayPlan.extend(q, q.steps[1].id, 10, nine)
        assertEquals(before.plusMinutes(10), q.finishAt)
        val work = q.steps.first { it.kind == Kind.WORK }
        q = DayPlan.skip(q, work.id, nine)
        assertTrue(q.finishAt.isBefore(before))
        assertTrue(q.progress > 0)

        val quick = DayPlan.make("groceries: milk, eggs, bread\nclean the kitchen", DayPlan.Detail.QUICK, start = nine)
        assertEquals(DayPlan.Energy.NORMAL, quick.energy)
        assertFalse(quick.steps.any { it.kind == Kind.GET_UP || it.isRest || it.kind == Kind.CARE })
        assertEquals(listOf("milk", "eggs", "bread"), quick.steps.first { it.kind == Kind.GROCERIES }.items)
        assertTrue(quick.steps.all { it.substeps.isEmpty() })
        assertTrue(DayPlan.make("clean the kitchen", DayPlan.Detail.DETAILED, start = nine).steps[0].substeps.size > 1)
        assertFalse(DayPlan.situation("follow up with Sam, buy a pillow").unwell)
        assertFalse(DayPlan.situation("follow up with Sam").lowEnergy)
        assertEquals(Kind.GET_UP, DayPlan.make("can't get out of bed, laundry", start = nine).steps.first().kind)
        assertEquals(Kind.WORK, DayPlan.kind("great report"))
        assertTrue(DayPlan.text(p).contains("done by"))
    }

    @Test fun splitsADumpIntoJobs() {
        assertEquals(listOf("pay rent", "call mum", "book dentist"), DayPlan.split("I need to pay rent and call mum, then book dentist"))
        assertTrue(DayPlan.split("ugh, so much to do").isEmpty())
        val p = DayPlan.make("laundry, call mum", start = at(11, 9))
        val moved = DayPlan.move(p, p.steps[1].id, up = true, now = at(11, 9))
        assertEquals(listOf(Kind.CHORES, Kind.CALL), moved.steps.map { it.kind })
        assertEquals(at(11, 9), moved.steps[0].start)
    }
    @Test fun wordingTomorrowAndCalendar() {
        assertEquals("45 min", DayPlan.cardDuration(45)); assertEquals("2 h", DayPlan.cardDuration(120)); assertEquals("1 h 35 min", DayPlan.cardDuration(95))
        assertEquals("45 min", DayPlan.duration(45)); assertEquals("2h", DayPlan.duration(120)); assertEquals("1h 35m", DayPlan.duration(95))
        assertTrue(DayPlan.isLate(at(10, 23, 21))); assertTrue(DayPlan.isLate(at(11, 1))); assertFalse(DayPlan.isLate(at(11, 9)))
        assertEquals(at(11, 8), DayPlan.startDate(DayPlan.TOMORROW, at(10, 23, 21)))
        assertEquals("after midnight, tomorrow morning is this morning", at(11, 8), DayPlan.startDate(DayPlan.TOMORROW, at(11, 1)))
        assertEquals(at(11, 9, 30), DayPlan.startDate(30, at(11, 9)))
        val p = DayPlan.make("groceries: milk, eggs\ncall mum", start = at(11, 9))
        val ics = DayPlan.ics(p, at(11, 9))
        assertEquals(2, Regex("BEGIN:VEVENT").findAll(ics).count())
        assertEquals(2, Regex("TRIGGER:PT0M").findAll(ics).count())
        assertTrue(ics.contains("SUMMARY:Groceries: milk\\, eggs: milk\\, eggs"))
        assertTrue(ics.contains("DTSTART:20261211T090000"))
    }

    @Test fun theScreenTestsDump() {
        val p = DayPlan.make("Shower\ngroceries: milk, eggs, bread\noffice work, not feeling well", start = at(11, 9))
        assertEquals(listOfNotNull(Kind.GET_UP, care, Kind.HYGIENE, Kind.GROCERIES, Kind.WORK), p.steps.filter { !it.isRest }.map { it.kind })
        assertEquals("Groceries: milk, eggs, bread", p.steps.first { it.kind == Kind.GROCERIES }.title)
        val q = DayPlan.markDone(p, p.steps[0].id, at(11, 9))
        assertEquals(if (HealthTools.ON) 0.2 else 0.25, q.progress, 0.001)
    }
}
