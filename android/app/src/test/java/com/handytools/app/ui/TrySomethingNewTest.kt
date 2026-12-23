package com.handytools.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Home's "Try something new": only tools they haven't used, never a Most loved one, a different one day to day. */
class TrySomethingNewTest {
    @Test fun neverSuggestsAToolAlreadyUsed() {
        val used = setOf("subfinder", "brief")
        repeat(30) { d -> assertTrue(HomeShelves.suggestion(used, d)!!.route !in used) }
    }
    @Test fun changesFromDayToDay() {
        assertNotEquals(HomeShelves.suggestion(emptySet(), 1)!!.route, HomeShelves.suggestion(emptySet(), 2)!!.route)
    }
    @Test fun nothingLeftMeansNoCard() {
        assertNull(HomeShelves.suggestion(HomeShelves.tryNext.map { it.route }.toSet(), 5))
    }
    @Test fun everySuggestionIsARealToolOnHome() {
        val routes = HomeShelves.all.flatMap { it.tools }.toSet()
        HomeShelves.tryNext.forEach { assertTrue("${it.route} isn't a tool on Home", it.route in routes) }
        assertEquals(HomeShelves.tryNext.size, HomeShelves.tryNext.map { it.route }.toSet().size)
    }
    @Test fun neverSuggestsWhatTodayForYouAlreadyShows() {
        repeat(30) { d -> assertTrue(HomeShelves.suggestion(emptySet(), d)!!.route !in setOf("medreminder", "parked", "gpsdash", "untangle")) }
    }
}
