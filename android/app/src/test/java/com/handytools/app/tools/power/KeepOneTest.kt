package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** One of each set of copies stays, whatever is chosen (23 Dec: Review opened with every copy ticked, and one tap binned them all). */
class KeepOneTest {
    private data class P(val id: String, val size: Long)
    private val cat = listOf(P("cat new", 5), P("cat old", 5)); private val bike = listOf(P("bike small", 3), P("bike big", 9), P("bike small 2", 3))
    private val sets = listOf(cat, bike)

    @Test fun suggestsAllButTheBestOfEach() {
        assertEquals(listOf("cat new", "bike small", "bike small 2"), KeepOne.extras(sets) { it.size }.map { it.id })
        for (s in sets) assertEquals(s.size - 1, KeepOne.extras(listOf(s)) { it.size }.size)
    }
    @Test fun whatIsSuggestedNeverWipesASet() = assertTrue(KeepOne.wiped(sets, KeepOne.extras(sets) { it.size }).isEmpty())
    @Test fun knowsWhenEveryCopyIsTicked() {
        assertEquals(listOf(cat), KeepOne.wiped(sets, cat + bike.take(2)))
        assertEquals(2, KeepOne.wiped(sets, cat + bike).size)
    }
    @Test fun givesOneBackFromEachWipedSet() {
        val other = P("alone", 1)
        assertEquals(listOf("cat new", "bike small", "bike small 2", "alone"), KeepOne.spare(sets, cat + bike + other) { it.size }.map { it.id })
        assertEquals("a choice that keeps one is left as it is", listOf("cat old"), KeepOne.spare(sets, listOf(cat[1])) { it.size }.map { it.id })
    }
}
