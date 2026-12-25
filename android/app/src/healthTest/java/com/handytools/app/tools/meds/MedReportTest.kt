package com.handytools.app.tools.meds

import com.handytools.app.tools.TimeOfDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** The iPhone's WowEverydayTests for Medicine Reminders: as needed, skip, taken at another time, the history and its limits. */
class MedReportTest {
    private val day = Calendar.getInstance().apply { set(2026, 11, 10, 0, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    private fun at(h: Int, m: Int = 0, d: Int = 0) = day + d * MedLogic.DAY + h * 3_600_000L + m * 60_000L
    private val daily = Med(id = "a", name = "Metformin", times = listOf(TimeOfDay(8, 0), TimeOfDay(20, 0)), start = day - 30 * MedLogic.DAY)
    private val prn = Med(id = "b", name = "Ibuprofen", pattern = Pattern.AS_NEEDED, gapHours = 6, maxADay = 3, start = day - 30 * MedLogic.DAY)

    @Test fun asNeededHasNoAlerts() {
        assertTrue(MedLogic.doses(prn, day).isEmpty())
        assertTrue(MedLogic.upcoming(listOf(prn), day).isEmpty())
    }
    @Test fun aDayShowsTakenSkippedOpenAndAsNeeded() {
        val log = listOf(DoseLog("a", at(8), at(9, 30)), DoseLog("a", at(20), null, skipped = true), DoseLog("b", at(13), at(13)))
        val x = MedReport.day(day, listOf(daily, prn), log, now = at(23))
        assertEquals(3, x.size)
        assertEquals(MedReport.State.Taken(at(9, 30)), x[0].state)
        assertEquals("b", x[1].med.id)
        assertEquals(MedReport.State.Skipped, x[2].state)
        val open = MedReport.day(day, listOf(daily), emptyList(), now = at(23))
        assertTrue(open.all { it.state == MedReport.State.Open })
    }
    @Test fun skippedIsNotCountedAsDue() {
        val log = listOf(DoseLog("a", at(8), at(8)), DoseLog("a", at(20), null, skipped = true))
        val s = MedReport.sum(daily, log, 1, now = at(23))
        assertEquals(MedReport.Line(taken = 1, due = 1, skipped = 1), s)
    }
    @Test fun tooEarlySaysWhy() {
        assertNotNull("gap", MedReport.early(prn, listOf(at(10)), now = at(13)) { "t" })
        assertNull(MedReport.early(prn, listOf(at(10)), now = at(16, 1)) { "t" })
        assertNotNull("most in a day", MedReport.early(prn.copy(gapHours = null), listOf(at(1), at(8), at(15)), now = at(20)) { "t" })
    }
    @Test fun changedTimesCountFromNow() {
        val moved = daily.copy(times = listOf(TimeOfDay(9, 0), TimeOfDay(20, 0)))
        assertEquals(at(12), MedStore.saved(daily, moved, now = at(12)).start)
        assertEquals("a new note isn't a new plan", daily.start, MedStore.saved(daily, daily.copy(note = "with food"), now = at(12)).start)
    }
    @Test fun theLabelsAsNeededKeepsItsLimits() {
        val r = RxLabel.read("IBUPROFEN 800 MG TABLET\nTAKE 1 TABLET BY MOUTH EVERY 8 HOURS AS NEEDED FOR PAIN. DO NOT EXCEED 3 TABLETS IN 24 HOURS\nQTY 20")!!
        val m = RxLabel.med(r, day)
        assertEquals(Pattern.AS_NEEDED, m.pattern); assertEquals(false, m.paused); assertEquals(8, m.gapHours); assertEquals(3, m.maxADay)
    }
    @Test fun sinceReadsShort() { assertEquals("2h 10m", MedReport.since(0, 130 * 60_000L)) }
}
