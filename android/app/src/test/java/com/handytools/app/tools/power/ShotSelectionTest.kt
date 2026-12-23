package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShotSelectionTest {
    private val shots = (1..10).toList() // newest first
    private val people = mapOf(1 to true, 2 to false, 3 to false, 4 to true, 5 to false) // 6..10 not checked yet

    @Test fun allShowsEverythingIncludingUnchecked() = assertEquals(shots, ShotSelection.shown(shots, ShotView.ALL) { people[it] })
    @Test fun noPeopleOnlyConfirmedWithoutFaces() = assertEquals(listOf(2, 3, 5), ShotSelection.shown(shots, ShotView.NO_PEOPLE) { people[it] })
    @Test fun peopleOnlyConfirmedWithFaces() = assertEquals(listOf(1, 4), ShotSelection.shown(shots, ShotView.PEOPLE) { people[it] })

    @Test fun keepsNewestAndSelectsOlder() = assertEquals(listOf(4, 5, 6, 7, 8, 9, 10), ShotSelection.olderThanNewest(shots, 3))
    @Test fun keepMoreThanThereAreSelectsNothing() = assertEquals(emptyList<Int>(), ShotSelection.olderThanNewest(shots, 500))
    @Test fun keepZeroSelectsAll() = assertEquals(shots, ShotSelection.olderThanNewest(shots, 0))
    @Test fun negativeKeepIsZero() = assertEquals(shots, ShotSelection.olderThanNewest(shots, -4))
    @Test fun tabsRespectTheKeepCount() {
        val noPeople = ShotSelection.shown(shots, ShotView.NO_PEOPLE) { people[it] }
        assertEquals(listOf(5), ShotSelection.olderThanNewest(noPeople, 2))
    }

    @Test fun parsesCustomNumber() {
        assertEquals(250, ShotSelection.parseKeep(" 250 "))
        assertNull(ShotSelection.parseKeep(""))
        assertNull(ShotSelection.parseKeep("12a"))
        assertNull(ShotSelection.parseKeep("123456"))
    }

    @Test fun aPictureThatCouldntBeOpenedIsNeverTicked() {
        val seen = mapOf(1 to false, 2 to true, 4 to false)
        org.junit.Assert.assertEquals(listOf(2, 4), ShotSelection.looked(ShotSelection.olderThanNewest(listOf(1, 2, 3, 4), 1)) { seen[it] })
    }
}
