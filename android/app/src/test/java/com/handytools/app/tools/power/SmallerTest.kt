package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shrinking aims under what the file has now, whatever size was asked for. */
class SmallerTest {
    @Test fun aLooseLimitNeverRaisesTheRate() {
        val bytes = 15_200_000L; val ms = 60_000L; val now = bytes * 8.0 / 60
        for (limit in listOf(0L, 25L * 1_048_576, 50L * 1_048_576)) for (n in 0..2) assertTrue("$limit $n", Smaller.rate(limit, bytes, ms, n) + 128_000 < now)
        assertTrue(Smaller.rate(0, bytes, ms, 1) < Smaller.rate(0, bytes, ms, 0))
    }
    @Test fun aTightLimitIsKept() {
        val r = Smaller.rate(10L * 1_048_576, 200_000_000L, 120_000L, 0); assertTrue("$r", (r + 128_000) * 120.0 / 8 < 10L * 1_048_576)
        assertEquals(2_000_000, Smaller.rate(0, 0, 0, 0)); assertTrue(Smaller.rate(1_000, 15_000, 60_000, 2) >= 100_000)
    }
}
