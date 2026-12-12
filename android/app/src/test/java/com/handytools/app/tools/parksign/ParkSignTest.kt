package com.handytools.app.tools.parksign

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDateTime

/** The iPhone's ParkSignTests, on real sign wording. 2026-12-14 is a Monday. */
class ParkSignTest {
    private fun at(weekday: String, h: Int, m: Int = 0): LocalDateTime {
        val off = mapOf("Mon" to 0, "Tue" to 1, "Wed" to 2, "Thu" to 3, "Fri" to 4, "Sat" to 5, "Sun" to 6)[weekday]!!
        return LocalDateTime.of(2026, 12, 14 + off, h, m)
    }

    @Test fun timesAndDaysAreRead() {
        assertEquals(420, ParkSign.hours("7AM-9AM")?.first)
        assertEquals(720 to 900, ParkSign.hours("STREET CLEANING TUES 12-3PM"))
        assertEquals(570 to 1050, ParkSign.hours("9:30AM-5:30PM"))
        assertEquals(1320 to 360, ParkSign.hours("10PM-6AM"))
        assertEquals((2..6).toSet(), ParkSign.days("MON-FRI"))
        assertEquals((2..6).toSet(), ParkSign.days("MONDAY THRU FRIDAY"))
        assertEquals((2..7).toSet(), ParkSign.days("EXCEPT SUNDAY"))
        assertEquals(setOf(1, 7), ParkSign.days("SAT & SUN"))
        assertEquals((2..6).toSet(), ParkSign.days("SCHOOL DAYS"))
    }
    @Test fun noParkingDuringItsHours() {
        val sign = "NO PARKING\n7AM-9AM\nMON-FRI"
        assertEquals(ParkSign.Verdict.No, ParkSign.answer(sign, at("Tue", 8)).verdict)
        assertEquals("weekend", ParkSign.Verdict.Yes, ParkSign.answer(sign, at("Sat", 8)).verdict)
        val v = ParkSign.answer(sign, at("Mon", 6)).verdict
        if (v is ParkSign.Verdict.YesUntil) assertEquals(7, v.at.hour) else fail("6 AM Monday: yes until 7, got $v")
    }
    @Test fun timeLimitGivesUntil() {
        val sign = "2 HOUR PARKING\n8AM - 6PM\nEXCEPT SUNDAY"
        val a = ParkSign.answer(sign, at("Wed", 10))
        assertEquals(120, a.limitMinutes)
        val v = a.verdict
        if (v is ParkSign.Verdict.YesUntil) assertEquals(12, v.at.hour) else fail("$v")
        assertEquals("no limit on Sunday", ParkSign.Verdict.Yes, ParkSign.answer(sign, at("Sun", 10)).verdict)
    }
    @Test fun stackedSignsTheStrictestWins() {
        val sign = "TOW-AWAY\nNO STOPPING\n4PM-7PM\nMON-FRI\n1 HR PARKING\n9AM-4PM\nMON-SAT"
        assertEquals("tow-away and no stopping are one rule", 2, ParkSign.rules(sign).size)
        assertEquals(ParkSign.Verdict.No, ParkSign.answer(sign, at("Thu", 17)).verdict)
        assertEquals(60, ParkSign.answer(sign, at("Thu", 10)).limitMinutes)
        assertTrue(ParkSign.answer(sign, at("Thu", 2)).headline.startsWith("Yes"))
    }
    @Test fun overnightBanReachesIntoTheMorning() {
        val sign = "NO PARKING 10PM-6AM"
        assertEquals(ParkSign.Verdict.No, ParkSign.answer(sign, at("Mon", 23)).verdict)
        assertEquals("after midnight", ParkSign.Verdict.No, ParkSign.answer(sign, at("Tue", 3)).verdict)
        assertNotEquals(ParkSign.Verdict.No, ParkSign.answer(sign, at("Tue", 12)).verdict)
    }
    @Test fun permitAndLoading() {
        assertEquals(ParkSign.Verdict.PermitOnly, ParkSign.answer("PERMIT PARKING ONLY ZONE 3 8AM-6PM MON-FRI", at("Mon", 9)).verdict)
        assertEquals(ParkSign.Verdict.LoadingOnly, ParkSign.answer("LOADING ZONE 7AM-4PM", at("Mon", 9)).verdict)
    }
    @Test fun streetCleaningOnItsDayOnly() {
        val sign = "STREET CLEANING TUES 12-3PM"
        assertEquals(ParkSign.Verdict.No, ParkSign.answer(sign, at("Tue", 13)).verdict)
        assertNotEquals(ParkSign.Verdict.No, ParkSign.answer(sign, at("Wed", 13)).verdict)
    }
    @Test fun noSignWordsSaySo() = assertEquals(ParkSign.Verdict.Unknown, ParkSign.answer("WELCOME TO MAPLE STREET", at("Mon", 9)).verdict)
}
