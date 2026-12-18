package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure firing rule + message behind the Cleaner's "time to clean" reminder. */
class CleanReminderTest {
    private val day = 24 * 3_600_000L

    @Test fun firesWhenOnPastTheLimitAndNotRecentlyFired() {
        assertTrue(CleanReminder.shouldFire(on = true, count = 120, limit = 100, lastFired = 0L, now = day))
    }

    @Test fun doesNotFireWhenOff() {
        assertFalse(CleanReminder.shouldFire(on = false, count = 500, limit = 100, lastFired = 0L, now = day))
    }

    @Test fun doesNotFireBelowTheLimit() {
        assertFalse(CleanReminder.shouldFire(on = true, count = 80, limit = 100, lastFired = 0L, now = day))
    }

    @Test fun firesAtExactlyTheLimit() {
        assertTrue(CleanReminder.shouldFire(on = true, count = 100, limit = 100, lastFired = 0L, now = day))
    }

    @Test fun doesNotFireTwiceWithin20Hours() {
        val now = 100 * day
        assertFalse(CleanReminder.shouldFire(on = true, count = 300, limit = 100, lastFired = now - 10 * 3_600_000L, now = now))
        assertTrue(CleanReminder.shouldFire(on = true, count = 300, limit = 100, lastFired = now - 21 * 3_600_000L, now = now))
    }

    @Test fun messageNamesTheCountAndTheLimit() {
        val (title, body) = CleanReminder.message(240, 100)
        assertEquals("You have 240 screenshots", title)
        assertTrue(body, body.contains("100"))
    }
}
