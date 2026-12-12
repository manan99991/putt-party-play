package com.handytools.app.tools.collage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The collage geometry, as on the iPhone: every frame inside the canvas, no overlaps, even gaps, nothing lost. */
class CollageLayoutTest {
    private fun overlap(a: Box, b: Box) = a.x < b.right - 0.01f && b.x < a.right - 0.01f && a.y < b.bottom - 0.01f && b.y < a.bottom - 0.01f

    @Test fun everyLayoutGivesOneFrameEachInsideTheCanvasWithoutOverlap() {
        for (l in CollageLayout.entries) for (f in CollageFormat.entries) for (n in 1..12) {
            val gap = 16f
            val frames = l.frames(n, f.w.toFloat(), f.h.toFloat(), gap)
            assertEquals("$l $f $n", n, frames.size)
            frames.forEach { b ->
                assertTrue("$l $f $n inside", b.x >= gap - 0.5f && b.y >= gap - 0.5f && b.right <= f.w - gap + 0.5f && b.bottom <= f.h - gap + 0.5f)
                assertTrue("$l $f $n has size", b.w > 0f && b.h > 0f)
            }
            for (i in frames.indices) for (j in i + 1 until frames.size) assertTrue("$l $f $n $i/$j overlap", !overlap(frames[i], frames[j]))
        }
    }

    @Test fun heroPutsTheFirstPhotoBigAcrossTheTop() {
        val f = CollageLayout.HERO.frames(4, 1080f, 1350f, 10f)
        assertTrue(f[0].w > f[1].w && f[0].h > f[1].h)
        assertEquals(f[0].y, 10f, 0.01f)
    }

    @Test fun mosaicAlternatesTwoThenThree() {
        val f = CollageLayout.MOSAIC.frames(5, 1080f, 1350f, 0f)
        assertEquals(2, f.count { it.y == f[0].y })
        assertEquals(3, f.count { it.y == f[2].y })
    }

    @Test fun suitedLayoutMatchesTheIphone() {
        assertEquals(CollageLayout.GRID, CollageLayout.suited(2))
        assertEquals(CollageLayout.HERO, CollageLayout.suited(3))
        assertEquals(CollageLayout.GRID, CollageLayout.suited(4))
        assertEquals(CollageLayout.MOSAIC, CollageLayout.suited(5))
    }

    @Test fun aFaceStaysInFrameButNeverLeavesAGap() {
        val frame = Box(0f, 0f, 100f, 100f)
        // A wide photo filled to 300x100 with the face near the right edge: shifted right, but not past the edge.
        val p = CollageLayout.placed(300f, 100f, frame, Focus(0.9f, 0.5f))
        assertTrue(p.x <= 0f && p.right >= 100f)
        assertTrue(p.x < -100f)   // further right than centred (-100)
    }
}
