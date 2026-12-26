package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** "Pick a moment" (25 Dec): the same cases as the iPhone's MomentTableRuleTests, on the same rule. */
class MomentPickTest {
    private fun frame(t: Double, crisp: Double = 0.45, luma: Double = 120.0, faces: Int = 0, smile: Double? = null, eyes: Double? = null, loud: Double = 0.01, thumb: Int = 100) =
        MomentPick.Frame(t = t, crisp = crisp, luma = luma, faces = faces, smile = smile, eyesOpen = eyes, loud = loud, thumb = IntArray(16) { thumb })

    @Test fun aSharpSmileWithOpenEyesBeatsClosedEyesABlurAndAFade() {
        val f = listOf(frame(0.2, luma = 10.0, faces = 1, smile = 1.0, eyes = 1.0, thumb = 10), frame(1.0, faces = 1, smile = 0.0, eyes = 0.0, thumb = 60),
            frame(2.0, crisp = 0.12, faces = 1, smile = 1.0, eyes = 1.0, thumb = 120), frame(3.0, faces = 1, smile = 1.0, eyes = 1.0, thumb = 180),
            frame(4.0, faces = 1, smile = 0.0, eyes = 1.0, thumb = 240))
        val m = MomentPick.pick(f, 5.0)
        assertEquals(3.0, m.first().t, 0.0); assertEquals("Big smile · Eyes open", m.first().why)
        assertFalse(m.any { it.t == 0.2 || it.t == 2.0 })
    }

    @Test fun withoutPeopleTheActionAndTheLoudestInstantWin() {
        val f = (0 until 20).map { frame(it * 0.25) }.toMutableList()
        for (i in 9..10) f[i] = f[i].copy(thumb = IntArray(16) { 100 + 60 * (i - 8) }, loud = 0.5)
        val m = MomentPick.pick(MomentPick.withMotion(f), 5.0)
        assertTrue(m.first().t in listOf(2.25, 2.5))
        assertTrue(m.first().why, m.first().why.contains("Loudest moment") || m.first().why.contains("Most action"))
    }

    @Test fun theOthersOfferedAreApartDifferentAndWorthALook() {
        val f = (0 until 20).map { frame(it * 0.25, faces = 1, smile = if (it < 4 || it in 13..14) 1.0 else 0.0, eyes = 1.0, thumb = if (it < 10) 50 else 200) }
        val m = MomentPick.pick(f, 5.0)
        assertTrue(m.size >= 2)
        for (a in m) for (b in m) if (a != b) assertTrue(abs(a.t - b.t) >= 0.5)
        assertTrue(m.all { it.score >= 0.55 * m[0].score })
    }

    @Test fun crispnessTellsABlurFromASharpPicture() {
        val w = 64; val h = 64; var seed = 7L
        val sharp = IntArray(w * h) { seed = (seed * 1664525 + 1013904223) and 0xffffffffL; (seed ushr 24).toInt() }
        var blur = sharp
        repeat(3) { val src = blur; blur = IntArray(w * h) { i -> val x = i % w; val y = i / w; var s = 0; var n = 0
            for (dy in -2..2) for (dx in -2..2) { val xx = x + dx; val yy = y + dy; if (xx in 0 until w && yy in 0 until h) { s += src[yy * w + xx]; n++ } }; s / n } }
        assertTrue(MomentPick.crispness(sharp, w, h) > 0.6)
        assertTrue(MomentPick.crispness(blur, w, h) < 0.3)
        assertEquals(40, MomentPick.sampleTimes(10.0).size); assertEquals(16, MomentPick.sampleTimes(2.0).size)
    }

    @Test fun loudnessWindows() {
        val out = mutableListOf<Double>(); val carry = DoubleArray(2)
        MomentPick.rmsWindows(ShortArray(1600) { if (it < 800) 0 else 16384 }, 1600, 800, carry, out)
        assertEquals(2, out.size); assertEquals(0.0, out[0], 1e-9); assertEquals(0.5, out[1], 1e-6)
        assertEquals(0.5, MomentPick.loudness(0.1, out), 1e-9)
    }
}
