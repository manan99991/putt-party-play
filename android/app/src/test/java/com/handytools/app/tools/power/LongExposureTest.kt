package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A long exposure keeps the scene as bright as it was and leaves a trail behind a moving light (the iPhone's came out white, 22 Dec). */
class LongExposureTest {
    @Test fun eightSecondsOfFramesStayAsBrightAsOne() {
        val a = ProSense.Average(8, 1)
        repeat(240) { k -> a.add(IntArray(8) { x -> if (x == k % 8) -1 else (0xFF shl 24) or 0x808080 }) }
        val out = a.result()
        for (p in out) {
            val v = p and 255
            assertEquals("solid", 0xFF, p ushr 24); assertTrue("a trail, not white: $v", v in 138..150)
        }
        val still = ProSense.Average(1, 1); repeat(240) { still.add(intArrayOf((0xFF shl 24) or 0x80A0C0)) }
        assertEquals((0xFF shl 24) or 0x80A0C0, still.result()[0])
    }
}
