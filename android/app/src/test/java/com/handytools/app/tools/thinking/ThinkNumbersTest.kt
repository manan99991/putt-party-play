package com.handytools.app.tools.thinking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The decision arithmetic, held to the iPhone's output on made-up numbers (ThinkNumbers.swift twin). */
class ThinkNumbersTest {

    @Test fun monthlyAgainstOneOffIsAddedUp() {
        val lines = ThinkNumbers.compare("buy a used Civic for \$14000 or lease a new one for \$299 a month")
        assertTrue("expected a comparison", lines != null && lines.size >= 3)
        assertTrue(lines!![0], lines[0].contains("a month adds up to"))
        // The one-off price is named as paid up front, the monthly as the smaller start — never the other way round.
        assertTrue(lines.any { it.contains("is paid up front") })
        assertTrue(lines.any { it.contains("Over 3 years") })
    }

    @Test fun aLoanIsNotTreatedAsPaidUpFront() {
        assertNull(ThinkNumbers.compare("a \$20000 car loan at 6% or lease for \$300 a month"))
    }

    @Test fun milesAndPercentsAreNotMoney() {
        val a = ThinkNumbers.amounts("drive 15000 miles a year, 20% apr, pay \$299 a month")
        assertTrue("monthly amount read", a.any { it.monthly && it.value == 299.0 })
        assertFalse("miles not money", a.any { it.value == 15000.0 })
        assertFalse("percent not money", a.any { it.value == 20.0 })
    }

    @Test fun aWrongUpfrontProIsCaught() {
        val caught = ThinkNumbers.wrongUpfront(
            "It's the lower upfront cost",
            option = "Buy the used Civic for \$14000",
            others = listOf("Lease a new one for \$299 a month")
        )
        assertTrue("a \$14,000 one-off is not the lower upfront cost beside \$299/mo", caught)
    }

    @Test fun yearlyMilesFromAMonthlyFigure() {
        assertEquals(14400, ThinkNumbers.yearlyMiles("about 1,200 miles a month"))
        assertEquals(15000, ThinkNumbers.yearlyMiles("15k miles a year"))
    }
}
