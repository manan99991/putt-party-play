package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Test

/** The pure split-spec parser behind Scan's "Split" — no Android, runs in the JVM suite. */
class DocSplitTest {

    @Test fun blankSpecSplitsEveryPage() =
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), DocEngine.splitParts("", 3))

    @Test fun eachCommaPartBecomesItsOwnGroup() =
        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3, 4, 5)), DocEngine.splitParts("1-2, 3, 4-", 6))

    @Test fun openEndedRangeRunsToTheLastPage() =
        assertEquals(listOf(listOf(2, 3, 4)), DocEngine.splitParts("3-", 5))

    @Test fun outOfRangePagesAreDroppedNotCrashed() =
        assertEquals(listOf(listOf(0), listOf(1)), DocEngine.splitParts("1, 2, 9", 2))

    @Test fun reversedRangeStillWorks() =
        assertEquals(listOf(listOf(1, 2, 3)), DocEngine.splitParts("4-2", 4))

    @Test fun garbageFallsBackToEveryPage() =
        assertEquals(listOf(listOf(0), listOf(1)), DocEngine.splitParts("abc", 2))

    @Test fun semicolonsAndSpacesSeparateToo() =
        assertEquals(listOf(listOf(0), listOf(2, 3)), DocEngine.splitParts("1; 3-4", 4))
}
