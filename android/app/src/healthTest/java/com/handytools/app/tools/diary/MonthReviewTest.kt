package com.handytools.app.tools.diary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Monthly review on Android: the iPhone's MonthReview, proven off-device with made-up months (never real diary
 * data). Asserts the overall trend, the highlights, and that a quiet month stays calm. Deterministic — no model.
 */
class MonthReviewTest {
    private fun day(key: String, good: Boolean, note: String? = null) =
        MonthReview.DayLog(key, good, if (note != null) listOf(note) else emptyList())

    private fun days(year: Int, month: Int, items: List<Triple<Int, Boolean, String?>>) =
        items.map { day(String.format("%04d-%02d-%02d", year, month, it.first), it.second, it.third) }

    private val G = true; private val B = false

    @Test fun mostlyGoodMonthNamesTheHighlightAndStreak() {
        val d = days(2026, 10, listOf(
            Triple(1, G, null), Triple(2, G, "Lunch with Sam, felt light again after a long week"), Triple(3, G, null),
            Triple(4, G, null), Triple(5, G, null), Triple(6, B, "Work pile-up, tense call with the team"),
            Triple(7, G, null), Triple(8, G, null), Triple(9, G, null), Triple(10, G, null), Triple(12, G, null),
            Triple(14, G, null), Triple(16, G, null), Triple(18, G, null), Triple(20, G, null), Triple(22, B, null),
            Triple(24, G, null), Triple(26, G, null)))
        val r = MonthReview.summarize(d, 2026, 10)
        assertEquals(MonthReview.Trend.MOSTLY_GOOD, r.trend)
        assertTrue(r.longestGoodRun >= 5)
        assertTrue(r.highlights.any { it.text.contains("Sam") })
        assertTrue(r.highlights.size <= 3)
        assertTrue(r.observations.any { it.contains("good days in a row") })
        assertTrue(MonthReview.plainText(r).contains("Sam"))
        assertTrue(MonthReview.aiPrompt(r).contains("Sam"))
    }

    @Test fun quietMonthStaysCalm() {
        val d = days(2026, 2, (1..7).map { Triple(it, G, null) })
        val r = MonthReview.summarize(d, 2026, 2)
        assertEquals(MonthReview.Trend.QUIET, r.trend)
        assertTrue(r.highlights.isEmpty())
        assertTrue(r.observations.size <= 1)
        assertFalse(r.observations.any { it.contains("heavier") || it.contains("lifted") })
    }

    @Test fun brighteningSpansBothMoods() {
        val d = days(2026, 11, listOf(
            Triple(1, B, null), Triple(2, B, null), Triple(3, B, "Rough start, couldn't sleep"), Triple(4, B, null),
            Triple(5, B, null), Triple(6, B, null), Triple(7, B, null), Triple(8, B, null),
            Triple(20, G, null), Triple(21, G, null), Triple(22, G, "Things turning a corner, good news at last"),
            Triple(23, G, null), Triple(24, G, null), Triple(25, G, null), Triple(26, G, null), Triple(27, G, null)))
        val r = MonthReview.summarize(d, 2026, 11)
        assertEquals(MonthReview.Trend.BRIGHTENING, r.trend)
        assertTrue(r.observations.any { it.contains("lifted") })
        assertEquals(2, r.highlights.map { it.good }.toSet().size)
    }

    @Test fun dimmingHardFinish() {
        val d = days(2026, 9, (1..8).map { Triple(it, G, null as String?) } + (20..27).map { Triple(it, B, null as String?) })
        val r = MonthReview.summarize(d, 2026, 9)
        assertEquals(MonthReview.Trend.DIMMING, r.trend)
        assertTrue(r.observations.any { it.contains("heavier") })
    }

    @Test fun mostlyHardAndMixed() {
        val hard = days(2026, 3, (1..7).map { Triple(it, B, null as String?) } + listOf(Triple(10, G, null), Triple(12, G, null), Triple(14, B, "Long day")))
        assertEquals(MonthReview.Trend.MOSTLY_HARD, MonthReview.summarize(hard, 2026, 3).trend)
        val mixed = days(2026, 4, listOf(Triple(1, G, null), Triple(2, B, null), Triple(3, G, null), Triple(4, B, null), Triple(5, G, null), Triple(6, B, null)))
        assertEquals(MonthReview.Trend.MIXED, MonthReview.summarize(mixed, 2026, 4).trend)
    }

    @Test fun tooFewAndEmptyDegradeGracefully() {
        val few = days(2026, 5, listOf(Triple(3, G, "First entry")))
        val r = MonthReview.summarize(few, 2026, 5)
        assertEquals(MonthReview.Trend.TOO_FEW, r.trend)
        assertEquals(1, r.observations.size)
        assertEquals(1, r.highlights.size)
        assertTrue(MonthReview.plainText(r).isNotEmpty())

        val empty = MonthReview.summarize(emptyList(), 2026, 6)
        assertEquals(0, empty.logged)
        assertEquals(MonthReview.Trend.TOO_FEW, empty.trend)
        assertFalse(empty.hasAny)
        assertTrue(MonthReview.plainText(empty).isNotEmpty())
    }

    @Test fun weekdayPatternSurfaces() {
        // 2026-06: four Mondays bad, the rest good.
        val mondays = (1..30).filter { java.time.LocalDate.of(2026, 6, it).dayOfWeek == java.time.DayOfWeek.MONDAY }.take(4)
        val others = (1..30).filter { it !in mondays }.take(16)
        val d = days(2026, 6, mondays.map { Triple(it, B, null as String?) } + others.map { Triple(it, G, null as String?) })
        val r = MonthReview.summarize(d, 2026, 6)
        assertTrue(r.observations.toString(), r.observations.any { it.contains("Mondays were often hard") })
    }

    @Test fun nextFirstOfMonthIsAlwaysTheFirstInTheFuture() {
        val now = java.util.GregorianCalendar(2026, 11, 14, 10, 0).timeInMillis   // 14 Dec 2026
        val next = MonthReview.nextFirstOfMonth(now, 10, 0)
        val c = java.util.Calendar.getInstance().apply { timeInMillis = next }
        assertTrue(next > now)
        assertEquals(1, c.get(java.util.Calendar.DAY_OF_MONTH))
        assertEquals(10, c.get(java.util.Calendar.HOUR_OF_DAY))
        // On the 1st before the time, it's that same day; after, it's next month.
        val onFirstEarly = java.util.GregorianCalendar(2026, 11, 1, 8, 0).timeInMillis
        val n2 = java.util.Calendar.getInstance().apply { timeInMillis = MonthReview.nextFirstOfMonth(onFirstEarly, 10, 0) }
        assertEquals(1, n2.get(java.util.Calendar.DAY_OF_MONTH)); assertEquals(11, n2.get(java.util.Calendar.MONTH))
    }

    @Test fun snippetTrimsOnWordBoundary() {
        val long = "word ".repeat(60)
        val s = MonthReview.snippet(long)
        assertTrue(s.length <= 161)
        assertTrue(s.endsWith("\u2026"))
    }
}
