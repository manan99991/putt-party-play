package com.handytools.app.tools.diary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Mood Diary's shades and what went with good days (twin of iOS WowLifeTests.testOnlyAClearPatternIsSaid). */
class DiaryMoreTest {
    private fun d(i: Int, m: DayDiary.Mood, did: List<String>) = DiaryStore.Day(String.format("2026-11-%02d", i), m, did = did)
    @Test fun onlyAClearPatternIsSaid() {
        val days = (1..6).map { d(it, DayDiary.Mood.GOOD, listOf("Outdoors", "Work")) } + (7..12).map { d(it, if (it % 2 == 0) DayDiary.Mood.GOOD else DayDiary.Mood.BAD, listOf("Work")) } +
            listOf(d(13, DayDiary.Mood.BAD, listOf("Travel")), d(14, DayDiary.Mood.BAD, emptyList()), d(15, DayDiary.Mood.GOOD, emptyList()), d(16, DayDiary.Mood.BAD, emptyList()))
        val t = DiaryMore.together(days)
        assertEquals(DiaryMore.Together("Outdoors", 6, 100, 40), t.first()); assertFalse("one day is no pattern", t.any { it.what == "Travel" })
        assertEquals(emptyList<DiaryMore.Together>(), DiaryMore.together(days.take(9)))
    }
    @Test fun shadesAndWords() {
        assertEquals(5, DiaryMore.shade(DayDiary.Mood.GOOD, true)); assertEquals(1, DiaryMore.shade(DayDiary.Mood.BAD, true)); assertEquals(2, DiaryMore.shade(DayDiary.Mood.BAD, false))
        assertEquals("A great day", DiaryMore.words(DiaryStore.Day("k", DayDiary.Mood.GOOD, level = 5))); assertEquals("A hard day", DiaryMore.words(DiaryStore.Day("k", DayDiary.Mood.BAD)))
        assertEquals(12, DiaryMore.doings.size)
    }
}
