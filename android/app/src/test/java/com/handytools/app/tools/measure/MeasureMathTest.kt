package com.handytools.app.tools.measure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The iPhone's MeasureTests and Measure/RoomMath engine tests, on the Android port. */
class MeasureMathTest {
    private fun v(x: Number, y: Number, z: Number) = V3(x.toFloat(), y.toFloat(), z.toFloat())

    @Test fun lengthsAreasAndFormatting() {
        val a = v(0, 0, 0); val b = v(3, 0, 4)
        assertEquals(5f, MeasureMath.distance(a, b), 1e-6f)
        assertEquals(9f, MeasureMath.pathLength(listOf(a, b, v(3, 0, 0))), 0.001f)
        assertEquals(6f, MeasureMath.polygonArea(listOf(v(0, 0, 0), v(2, 0, 0), v(2, 0.01, 3), v(0, 0, 3))), 0.05f)
        assertEquals(0f, MeasureMath.polygonArea(listOf(a, b)), 0f)
        assertEquals(1.8f, MeasureMath.height(v(0, -1.2, 0), v(0.3, 0.6, 0.1)), 0.0001f)
        assertEquals("10.0 in", MeasureMath.length(0.254f, false))
        assertEquals("3′ 3.4″", MeasureMath.length(1.0f, false))
        assertEquals("42.0 cm", MeasureMath.length(0.42f, true)); assertEquals("2.50 m", MeasureMath.length(2.5f, true))
        assertEquals("10.8 sq ft", MeasureMath.area(1f, false))
    }

    @Test fun wallsFloorsAndWillItFit() {
        val r = MeasureMath.rectangle(v(0, 0, -2), v(3.2, 2.4, -2))
        assertEquals(3.2f, r.width, 0.001f); assertEquals(2.4f, r.height, 0.001f); assertEquals(7.68f, r.area, 0.001f)
        assertEquals(5f, MeasureMath.rectangle(v(0, 0, 0), v(3, 2, 4)).width, 0.001f)
        assertEquals(4, MeasureMath.rectangleCorners(v(0, 0, 0), v(3, 2, 4)).size)
        val wall = MeasureMath.surface(listOf(v(0, 0, -2), v(3, 0, -2), v(3, 2.5, -2), v(0, 2.5, -2)))
        assertEquals(7.5f, wall.area, 0.01f); assertTrue(wall.flat); assertFalse(wall.reordered)
        val bow = MeasureMath.surface(listOf(v(0, 0, 0), v(4, 0, 3), v(4, 0, 0), v(0, 0, 3)))
        assertTrue(bow.reordered); assertEquals(12f, bow.area, 0.01f); assertEquals(14f, bow.perimeter, 0.01f)
        assertFalse(MeasureMath.surface(listOf(v(0, 0, 0), v(4, 0, 0), v(4, 0.6, 3), v(0, 0, 3))).flat)
        assertTrue(MeasureMath.surface(listOf(v(0, 0, 0), v(4, 0.02, 0), v(4, 0, 3), v(0, 0.01, 3))).flat)
        assertEquals(0.1f, MeasureMath.worstGap(2.0f, null, 1.9f, null), 0.0001f)
        assertEquals(-0.2f, MeasureMath.worstGap(2.0f, 1.0f, 1.5f, 1.2f), 0.0001f)
        assertTrue(MeasureMath.worstGap(1.8f, null, 2.0f, null) < 0)
    }

    @Test fun whatToBuy() {
        val n = RoomMath.needs(20.0, 18.0, 2.4, 1, 1, 2, 0.3, true)
        assertEquals(39.8, n.wallArea, 0.001); assertEquals(7.96, n.paintLitres, 0.001); assertEquals(4, n.paintCans)
        assertEquals(22.0, n.flooring, 0.001); assertEquals(245, n.tiles)
        assertEquals(3, RoomMath.needs(20.0, 18.0, 2.4, 1, 1, metric = false).paintCans)
        val none = RoomMath.needs(0.0, 0.0, 2.4, 2, 2, metric = true)
        assertEquals(0.0, none.wallArea, 0.0); assertEquals(0, none.paintCans); assertEquals(0, none.tiles)
        assertEquals("8.0 L · 4 × 2.5 L", RoomMath.paintText(n, true))
    }

    @Test fun fromAPhotoWithACardInIt() {
        // A bank card 200 px long; a book 470 px long beside it → 0.0856 × 470 / 200 = 20.1 cm.
        val m = MeasureMath.fromPhoto(100f to 100f, 300f to 100f, 0.0856f, 50f to 400f, 50f to 870f)!!
        assertEquals(0.20116f, m, 0.0001f)
        assertNull(MeasureMath.fromPhoto(100f to 100f, 101f to 100f, 0.0856f, 0f to 0f, 10f to 0f))
    }

    @Test fun theStepsAndReadouts() {
        val J = MeasureFlow.Job.LENGTH
        assertTrue(MeasureFlow.step(J, 0, false, false).second.startsWith("Move the phone slowly"))
        assertEquals("STEP 1 OF 2", MeasureFlow.step(J, 0, true, false).first)
        assertEquals("CORNER 4", MeasureFlow.step(MeasureFlow.Job.FLOOR, 3, true, false).first)
        assertEquals("DONE", MeasureFlow.step(MeasureFlow.Job.FLOOR, 4, true, true).first)
        assertEquals("1.00 m", MeasureFlow.readout(J, listOf(v(0, 0, 0)), v(1, 0, 0), false, true))
        assertEquals("3.20 m × 2.40 m", MeasureFlow.readout(MeasureFlow.Job.WALL, listOf(v(0, 0, -2)), v(3.2, 2.4, -2), false, true))
        assertEquals("1.80 m", MeasureFlow.readout(MeasureFlow.Job.HEIGHT, listOf(v(0, 0, 0), v(0.2, 1.8, 0)), null, false, true))
        val floor = listOf(v(0, 0, 0), v(4, 0, 0), v(4, 0, 3), v(0, 0, 3))
        assertEquals("12.00 m²", MeasureFlow.readout(MeasureFlow.Job.FLOOR, floor, null, true, true))
        assertEquals("Area 12.00 m², edge all round 14.00 m", MeasureFlow.summary(MeasureFlow.Job.FLOOR, floor, true))
        assertEquals("Length: 1.00 m + 2.00 m = 3.00 m", MeasureFlow.summary(J, listOf(v(0, 0, 0), v(1, 0, 0), v(1, 0, 2)), true))
        assertTrue(MeasureFlow.closes(floor, v(0.05, 0, 0.05))); assertFalse(MeasureFlow.closes(floor.take(2), v(0, 0, 0)))
        assertTrue(MeasureFlow.done(MeasureFlow.Job.WALL, 2, false)); assertFalse(MeasureFlow.done(J, 5, false))
    }
}
