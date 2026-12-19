package com.handytools.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Business tab (18 Dec fix): when "I run a small business" is on, the Business shelf is in the tab set AND in All
 * helpers (it used to be hidden there by an explicit filter); when off, it's excluded. HomeTabsScreen/AllHelpersScreen
 * now read this live, and both drive their lists off HomeShelves.tabs(business) — so this proves the data both screens
 * show. The instant on/off update is a reactive-pref behaviour exercised in the app.
 */
class HomeBusinessTabTest {
    @Test fun businessTabPresentWhenOn() {
        val ids = HomeShelves.tabs(true).map { it.id }
        assertTrue("Business tab must appear when the toggle is on", "business" in ids)
    }

    @Test fun businessTabAbsentWhenOff() {
        val ids = HomeShelves.tabs(false).map { it.id }
        assertFalse("Business tab must not appear when the toggle is off", "business" in ids)
    }

    @Test fun businessShelfIsTheOnlyDifference() {
        val on = HomeShelves.tabs(true).map { it.id }
        val off = HomeShelves.tabs(false).map { it.id }
        // Turning it on adds exactly Business and changes nothing else (so All helpers gains Business, nothing is lost).
        assertTrue(off.all { it in on })
        assertTrue((on - off.toSet()) == listOf("business"))
    }
}
