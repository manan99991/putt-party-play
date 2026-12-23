package com.handytools.app.tools.diary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.GregorianCalendar

/** Mood Diary on Android: the iPhone's DayDiary rules. */
class DayDiaryTest {
    private fun at(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0) = GregorianCalendar(y, m - 1, d, h, min).timeInMillis

    @Test fun justAfterMidnightIsStillLastNight() {
        assertEquals("2026-12-11", DayDiary.key(DayDiary.diaryDay(at(2026, 12, 12, 0, 52))))
        assertEquals("2026-12-12", DayDiary.key(DayDiary.diaryDay(at(2026, 12, 12, 4, 0))))
    }

    @Test fun theMonthGridHasBlanksBeforeTheFirst() {
        // December 2026 starts on a Tuesday; with Monday first there's one blank, with Sunday first two.
        val mon = DayDiary.monthGrid(2026, 12, Calendar.MONDAY)
        assertEquals(listOf(null, 1, 2, 3, 4, 5, 6), mon[0])
        assertEquals(2, DayDiary.monthGrid(2026, 12, Calendar.SUNDAY)[0].count { it == null })
        assertTrue(mon.all { it.size == 7 })
        assertEquals(31, mon.flatten().count { it != null })
    }

    @Test fun streakAndTally() {
        val keys = setOf("2026-12-10", "2026-12-11", "2026-12-12")
        assertEquals(3, DayDiary.streak(keys, at(2026, 12, 12)))
        assertEquals(3, DayDiary.streak(keys, at(2026, 12, 13)))   // today not logged yet: counts to yesterday
        assertEquals(0, DayDiary.streak(keys, at(2026, 12, 15)))
        assertEquals(2 to 1, DayDiary.tally(listOf(DayDiary.Mood.GOOD, DayDiary.Mood.BAD, DayDiary.Mood.GOOD)))
    }

    @Test fun easyPinsAreTurnedAway() {
        assertEquals("Use 4 to 8 numbers.", DayDiary.pinProblem("12a4"))
        assertEquals("Use 4 to 8 numbers.", DayDiary.pinProblem("123"))
        assertTrue(DayDiary.pinProblem("1111")!!.contains("repeated"))
        assertTrue(DayDiary.pinProblem("1234")!!.contains("runs"))
        assertTrue(DayDiary.pinProblem("9876")!!.contains("runs"))
        assertNull(DayDiary.pinProblem("2580"))
        assertEquals("cafe", DayDiary.normal("  Café "))
    }

    @Test fun theEveningQuestionComesNextEvening() {
        val now = at(2026, 12, 14, 22, 0)
        assertEquals(at(2026, 12, 15, 21, 0), DayDiary.nextAt(now, 21, 0))
        assertEquals(at(2026, 12, 14, 23, 30), DayDiary.nextAt(now, 23, 30))
    }
}
