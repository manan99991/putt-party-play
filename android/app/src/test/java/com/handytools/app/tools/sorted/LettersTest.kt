package com.handytools.app.tools.sorted

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LettersTest {
    private val today = LocalDate.of(2026, 12, 21)
    private val water = Letter(id = "w", kind = "Bill", title = "City Water", amount = "\$84.20", due = LocalDate.of(2026, 12, 30), remindDays = 3)

    @Test fun remindersComeBeforeAndOnTheDay() {
        val at = Letters.remindAt(water, today.atTime(12, 0))
        assertEquals(listOf(LocalDate.of(2026, 12, 27).atTime(9, 0), LocalDate.of(2026, 12, 30).atTime(9, 0)), at)
        assertEquals("only the one still to come", 1, Letters.remindAt(water, LocalDate.of(2026, 12, 28).atTime(8, 0)).size)
        assertTrue(Letters.remindAt(water.copy(done = true), today.atTime(12, 0)).isEmpty())
        assertTrue(Letters.remindAt(water.copy(remindDays = null), today.atTime(12, 0)).isEmpty())
        assertEquals(1, Letters.remindAt(water.copy(alsoOnDay = false), today.atTime(12, 0)).size)
    }

    @Test fun theListPutsWhatsDueFirstAndFinishedLast() {
        val none = water.copy(id = "n", due = null); val early = water.copy(id = "e", due = today); val done = water.copy(id = "d", done = true)
        assertEquals(listOf("e", "w", "n", "d"), Letters.ordered(listOf(done, none, water, early)).map { it.id })
        val m = Letters.months(listOf(water, early.copy(amount = "\$1,010.80"), done, none))
        assertEquals(1, m.size); assertEquals(2, m[0].second); assertEquals(1095.0, m[0].third, 0.001)
    }

    @Test fun theWordsSayWhenItsDue() {
        assertEquals("City Water: due in 9 days · \$84.20", Letters.words(water, today))
        assertEquals("City Water: due tomorrow · \$84.20", Letters.words(water, water.due!!.minusDays(1)))
        assertEquals("City Water: due today · \$84.20", Letters.words(water, water.due!!))
    }

    @Test fun theWaysToActAreReadOffTheLetter() {
        val t = "City Water Utility\nAccount 55-2910\nQuestions? Call (415) 555-0132 or Billing@citywater.example\nAccount Holder: Sam\nDue 12/30/2026"
        assertEquals("55-2910", Letters.reference(t)); assertEquals(listOf("billing@citywater.example"), Letters.emails(t))
        assertEquals(listOf("4155550132"), Letters.phones(t).map { it.filter(Char::isDigit) })
        assertNull(Letters.reference("Account Holder: Sam"))
    }
}
