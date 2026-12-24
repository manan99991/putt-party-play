package com.handytools.app.tools

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A job is given up when it gets nowhere at all, never because it is slow. */
class StillMovingTest {
    private var t = 0L
    private fun watch() = StillMoving(180_000) { t }
    @Test fun aStandstillIsGivenUpAfterThreeMinutes() {
        val w = watch(); assertFalse(w.stuck(1)); while (t < 179_000) { t += 300; assertFalse("at $t", w.stuck(1)) }
        t += 1_500; assertTrue(w.stuck(1))
    }
    @Test fun aSlowJobGoesOnForHours() {
        // A step every two and a half minutes, for ten hours: a long film on a slow phone.
        val w = watch(); while (t < 36_000_000) { t += 300; assertFalse("at $t", w.stuck(t / 150_000)) }
    }
    @Test fun aFileThatGrowsCountsWhileTheNumberStandsStill() { val w = watch(); while (t < 3_600_000) { t += 300; assertFalse(w.stuck(7 to t / 60_000)) } }
    @Test fun timeTenzyWasPausedDoesNotCount() { val w = watch(); w.stuck(1); t += 3_600_000; assertFalse(w.stuck(1)); t += 300; assertFalse(w.stuck(1)) }
}
