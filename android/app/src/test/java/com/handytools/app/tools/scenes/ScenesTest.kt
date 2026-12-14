package com.handytools.app.tools.scenes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Put Me In… on Android: every scene is reachable, unique and places the person inside the picture. */
class ScenesTest {
    @Test fun everySceneIsOnceInAGroup() {
        assertEquals(Scenes.all.size, Scenes.all.map { it.id }.toSet().size)
        assertEquals(Scenes.all.size, Scenes.all.map { it.name }.toSet().size)
        Scenes.all.forEach { s -> assertTrue("${s.id} has no group", Scenes.groups.any { it.id == s.group }) }
        Scenes.groups.forEach { g -> assertTrue("${g.title} is empty", Scenes.inGroup(g.id).isNotEmpty()) }
    }

    @Test fun thePersonStandsInsideTheScene() {
        Scenes.all.forEach { s ->
            val b = Scenes.place(s.spot, 1080, 1350, 600, 900)
            assertTrue("${s.id} too wide", b[2] <= 1080 * 0.8 + 1)
            assertTrue("${s.id} off the bottom", b[1] + b[3] <= 1350 + 1)
            assertTrue("${s.id} off the top", b[1] >= -1350 * 0.1)
            assertEquals(600.0 / 900, b[2].toDouble() / b[3], 0.02)
        }
        // A very wide cut-out is capped at 80% of the width.
        val wide = Scenes.place(Scenes.Spot(0.5f, 1f, 0.9f), 1000, 1000, 3000, 1000)
        assertEquals(800, wide[2])
    }

    @Test fun surpriseNeverRepeatsTheLastScene() {
        repeat(30) { k -> assertNotEquals("jail", Scenes.surprise("jail") { k % it }.id) }
    }

    @Test fun cutOutBoundsAndCartoonColours() {
        val a = IntArray(10 * 10); for (y in 3..6) for (x in 2..4) a[y * 10 + x] = 255
        assertEquals(listOf(2, 3, 3, 4), Scenes.alphaBounds(a, 10, 10)!!.toList())
        assertNull(Scenes.alphaBounds(IntArray(100), 10, 10))
        assertEquals(0xFF000000.toInt() or (255 shl 16) or (153 shl 8) or 0, Scenes.posterize(0xFFF8A010.toInt()))
        assertEquals(255, Scenes.luma(0xFFFFFFFF.toInt())); assertEquals(0, Scenes.luma(0xFF000000.toInt()))
    }
}
