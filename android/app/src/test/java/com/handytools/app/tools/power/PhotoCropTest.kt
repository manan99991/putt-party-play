package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Photo Studio's crop sum (the iPhone's StudioCrop tests): the shape asked for, and never an empty corner whatever the turn, tilt or move. */
class PhotoCropTest {
    private fun inside(c: PhotoCrop, w: Int, h: Int): Boolean {
        val f = c.frame(w, h); val wq = if (c.turns % 2 == 0) w else h; val hq = if (c.turns % 2 == 0) h else w
        val a = -c.angle * Math.PI / 180
        return listOf(-1 to -1, 1 to -1, 1 to 1, -1 to 1).all { (sx, sy) ->
            val px = sx * f.w / 2; val py = sy * f.h / 2
            val x = px * cos(a) - py * sin(a) + f.offX; val y = px * sin(a) + py * cos(a) + f.offY
            abs(x) <= wq / 2.0 + 0.5 && abs(y) <= hq / 2.0 + 0.5
        }
    }
    @Test fun theShapeAskedFor() {
        val f = PhotoCrop(PhotoCrop.Shape.SQUARE).frame(4000, 3000); assertEquals(3000.0, f.w, 0.5); assertEquals(3000.0, f.h, 0.5)
        val s = PhotoCrop(PhotoCrop.Shape.STORY).frame(4000, 3000); assertEquals(9.0 / 16, s.w / s.h, 1e-6)
        val a = PhotoCrop().frame(4000, 3000); assertEquals(4000.0, a.w, 0.5)
        val t = PhotoCrop(turns = 1).frame(4000, 3000); assertEquals(3000.0, t.w, 0.5); assertEquals(4000.0, t.h, 0.5)
    }
    @Test fun neverAnEmptyCorner() {
        for (shape in PhotoCrop.Shape.entries) for (turns in 0..3) for (angle in listOf(-45.0, -12.5, -3.0, 0.0, 4.0, 30.0)) for (x in listOf(-1.0, 0.0, 1.0)) for (zoom in listOf(1.0, 2.5)) {
            val c = PhotoCrop(shape, turns, angle = angle, zoom = zoom, x = x, y = -x)
            assertTrue("$c", inside(c, 4032, 3024)); assertTrue("$c", inside(c, 1080, 1920))
        }
    }
    @Test fun aDragMovesWithinTheRoomThereIs() {
        val c = PhotoCrop(PhotoCrop.Shape.SQUARE)
        val m = c.moved(-10.0, 0.0, c, 4000, 3000)
        assertEquals(1.0, m.x, 1e-9)
        assertTrue(inside(m, 4000, 3000))
    }
}
