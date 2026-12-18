package com.handytools.app.tools.seeread

import com.handytools.app.tools.seeread.SeeLogic.Look
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeeLogicTest {
    private fun rgb(c: Int) = Triple((c shr 16) and 255, (c shr 8) and 255, c and 255)
    private val black = 0xFF000000.toInt(); private val white = 0xFFFFFFFF.toInt(); private val grey = 0xFF808080.toInt()

    @Test fun looksMakeInkAndPaperTheRightColours() {
        assertEquals(rgb(0xFF336699.toInt()), rgb(SeeLogic.apply(Look.NATURAL, 0xFF336699.toInt())))
        // Yellow on black: black ink → black, white paper → yellow.
        assertEquals(Triple(0, 0, 0), rgb(SeeLogic.apply(Look.YELLOW_BLACK, black)))
        val y = rgb(SeeLogic.apply(Look.YELLOW_BLACK, white))
        assertTrue("$y", y.first == 255 && y.second in 230..235 && y.third in 24..27)
        // White on blue: dark → deep blue, light → white.
        val blue = rgb(SeeLogic.apply(Look.WHITE_BLUE, black))
        assertTrue("$blue", blue.third > 90 && blue.first < 15)
        assertEquals(Triple(255, 255, 255), rgb(SeeLogic.apply(Look.WHITE_BLUE, white)))
        // Inverted: white paper turns black, black ink turns white.
        assertEquals(Triple(0, 0, 0), rgb(SeeLogic.apply(Look.INVERTED, white)))
        assertEquals(Triple(255, 255, 255), rgb(SeeLogic.apply(Look.INVERTED, black)))
        // High contrast pushes a light grey to white and a dark grey to black; mid grey stays mid.
        assertEquals(255, rgb(SeeLogic.apply(Look.HIGH_CONTRAST, 0xFFD0D0D0.toInt())).first)
        assertEquals(0, rgb(SeeLogic.apply(Look.HIGH_CONTRAST, 0xFF303030.toInt())).first)
        assertEquals(128, rgb(SeeLogic.apply(Look.HIGH_CONTRAST, grey)).first, 1)
        // Colour is gone in grayscale; brightness lifts.
        val g = rgb(SeeLogic.apply(Look.GRAYSCALE, 0xFFFF0000.toInt()))
        assertTrue(g.first == g.second && g.second == g.third)
        assertTrue(rgb(SeeLogic.apply(Look.NATURAL, grey, 0.2f)).first > 170)
    }

    private fun assertEquals(e: Int, a: Int, tol: Int) = assertTrue("$a vs $e", kotlin.math.abs(e - a) <= tol)

    @Test fun sharpenMakesEdgesCrisperAndCropCentres() {
        val w = 5; val h = 3
        val px = IntArray(w * h) { i -> if (i % w < 2) 0xFF404040.toInt() else 0xFFC0C0C0.toInt() }
        SeeLogic.sharpen(px, w, h)
        assertTrue("dark side of the edge gets darker", rgb(px[1 * w + 1]).first < 0x40)
        assertTrue("light side gets lighter", rgb(px[1 * w + 2]).first > 0xC0)
        assertEquals(listOf(0, 0, 100, 80), SeeLogic.crop(100, 80, 1f).toList())
        assertEquals(listOf(25, 20, 50, 40), SeeLogic.crop(100, 80, 2f).toList())
    }

    @Test fun aSceneBecomesPlainSentences() {
        val p = SeeLogic.perceive(listOf("Dog" to 0.9, "Sofa" to 0.8, "Room" to 0.7, "Lamp" to 0.6, "Cushion" to 0.4, "Table" to 0.2), 1, listOf("EXIT", "a"))
        assertEquals(listOf("dog"), p.animals)
        assertEquals("Looks like a sofa. One person in view. Also a dog. Nearby: lamp, cushion. Text reads: EXIT.", SeeLogic.compose(p))
        assertEquals("Looks like an umbrella. 3 people in view. Also 2 cats.",
            SeeLogic.compose(SeeLogic.Perception(listOf("umbrella" to 0.9), 3, listOf("cat", "cat"))))
        assertEquals("I see indoor.", SeeLogic.compose(SeeLogic.Perception(listOf("indoor" to 0.9))))
        assertTrue(SeeLogic.compose(SeeLogic.Perception()).startsWith("Nothing I can name"))
        assertTrue(p.same(SeeLogic.perceive(listOf("Dog" to 0.7, "Sofa" to 0.9, "Room" to 0.6, "Lamp" to 0.6, "Cushion" to 0.4), 1, listOf("EXIT"))))
        assertTrue(SeeLogic.facts(p).contains("people: 1"))
    }
}
