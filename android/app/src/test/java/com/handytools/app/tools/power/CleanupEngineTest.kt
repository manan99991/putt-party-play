package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Test

/** "Free 1 GB": the biggest items first until the target is covered. */
class CleanupEngineTest {
    @Test fun picksBiggestUntilTargetReached() {
        val sizes = listOf(100L, 500L, 300L, 50L, 400L)
        // sorted desc 500,400,300,100,50 → add 500 (sum 500), add 400 (sum 900 ≥ 900, stop next).
        assertEquals(listOf(500L, 400L), CleanupEngine.biggestUntil(sizes, 900L) { it })
    }

    @Test fun takesAllWhenTargetBiggerThanEverything() {
        val sizes = listOf(100L, 50L, 200L)
        assertEquals(listOf(200L, 100L, 50L), CleanupEngine.biggestUntil(sizes, 10_000L) { it })
    }

    @Test fun oneBigItemIsEnough() {
        val sizes = listOf(100L, 2_000L, 50L)
        assertEquals(listOf(2_000L), CleanupEngine.biggestUntil(sizes, 1_000L) { it })
    }
}
