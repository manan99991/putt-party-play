package com.handytools.app.tools.subfinder

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** How often something is paid (twin of iOS `PayEvery`). */
enum class PayEvery(val title: String, val perYear: Double) {
    WEEKLY("Every week", 52.0), MONTHLY("Every month", 12.0), QUARTERLY("Every 3 months", 4.0), HALF_YEARLY("Every 6 months", 2.0), YEARLY("Every year", 1.0);

    fun after(d: LocalDate): LocalDate = when (this) {
        WEEKLY -> d.plusDays(7); MONTHLY -> d.plusMonths(1); QUARTERLY -> d.plusMonths(3); HALF_YEARLY -> d.plusMonths(6); YEARLY -> d.plusYears(1)
    }
    fun before(next: LocalDate): LocalDate = when (this) {
        WEEKLY -> next.minusDays(7); MONTHLY -> next.minusMonths(1); QUARTERLY -> next.minusMonths(3); HALF_YEARLY -> next.minusMonths(6); YEARLY -> next.minusYears(1)
    }

    companion object {
        /** From the days it was really charged; null when they show no rhythm. Pure. */
        fun rhythm(dates: List<LocalDate>): PayEvery? {
            val d = dates.toSet().sorted(); if (d.size < 2) return null
            val gaps = d.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toInt() }.sorted(); val mid = gaps[gaps.size / 2]
            if (!gaps.all { kotlin.math.abs(it - mid) <= maxOf(4, mid / 8) }) return null
            return when (mid) { in 6..8 -> WEEKLY; in 26..35 -> MONTHLY; in 82..100 -> QUARTERLY; in 170..195 -> HALF_YEARLY; in 350..380 -> YEARLY; else -> null }
        }
    }
}
