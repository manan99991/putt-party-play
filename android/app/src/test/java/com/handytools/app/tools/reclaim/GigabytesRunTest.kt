package com.handytools.app.tools.reclaim

import com.handytools.app.tools.crash.ExitReports
import com.handytools.app.ui.HomeShelves
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 25 Dec batch: Free up gigabytes (order, lanes, time left from bytes), crash reasons, Most loved by real use. */
class GigabytesRunTest {
    @Test fun biggestFirst() {
        val o = ReclaimRun.order(listOf("a" to 10L, "b" to 4_000L, "c" to 300L, "d" to 4_000L)) { it.second }
        assertEquals(listOf("b", "d", "c", "a"), o.map { it.first })
    }
    @Test fun lanes() {
        assertEquals(3, ReclaimRun.atOnce(powerSave = false, hot = false, cores = 8))
        assertEquals(2, ReclaimRun.atOnce(powerSave = false, hot = false, cores = 4))
        assertEquals(1, ReclaimRun.atOnce(powerSave = true, hot = false, cores = 8))
        assertEquals(1, ReclaimRun.atOnce(powerSave = false, hot = true, cores = 8))
    }
    /** The owner saw the estimate climb; from bytes at a steady rate it only falls. */
    @Test fun timeLeftFromBytesOnlyFalls() {
        val total = 10_000_000_000.0; val perMs = 20_000.0
        assertNull(ReclaimRun.msLeft(perMs * 3_000, total, 3_000))
        var last = Long.MAX_VALUE
        for (t in 10_000L..490_000L step 20_000L) {
            val left = ReclaimRun.msLeft(perMs * t, total, t)!!
            assertEquals((total / perMs - t).toLong().toDouble(), left.toDouble(), 2.0)
            assertTrue(left < last); last = left
        }
    }
    @Test fun crashReasons() {
        assertEquals("crash", ExitReports.kindOf(4)); assertEquals("crash", ExitReports.kindOf(5)); assertEquals("hang", ExitReports.kindOf(6))
        assertNull(ExitReports.kindOf(10)); assertNull(ExitReports.kindOf(1))
        val mail = ExitReports.emailBody(listOf(ExitReports.Entry("hang", 0, "Input dispatching timed out")), "Pixel", "16", "1.2.73")
        assertTrue(mail.startsWith("Tenzy 1.2.73") && mail.contains("hang"))
    }
    @Test fun mostLovedDefaultsUntilUsed() {
        val r = HomeShelves.rankLoved(mapOf("rest" to 1), { null })
        assertEquals(listOf("voice", "reclaim", "contacts"), r.take(3).map { it.route })
        assertEquals(6, r.map { it.route }.toSet().size)
    }
    @Test fun mostLovedGoesByRealUse() {
        val r = HomeShelves.rankLoved(mapOf("rest" to 5, "docs" to 2, "contacts" to 3, "collage" to 1), { HomeShelves.Loved(it, it, "", 0) })
        assertEquals(listOf("rest", "contacts", "docs"), r.take(3).map { it.route })
        assertFalse(r.any { it.route == "collage" })
        assertEquals(6, r.map { it.route }.toSet().size)
    }
}
