package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtrasDec21Test {
    @Test fun oneScrollingRunStopsAtALongGap() {
        val now = 1_000_000_000L
        assertEquals(3, StitchExtras.burstCount(listOf(now, now - 5_000, now - 60_000, now - 400_000)))
        assertEquals(1, StitchExtras.burstCount(listOf(now, now - 400_000)))
        assertEquals(0, StitchExtras.burstCount(emptyList()))
        assertEquals(12, StitchExtras.burstCount(List(30) { now - it * 1000L }))
    }

    @Test fun pagesCoverTheWholeTallPictureOnce() {
        val s = StitchExtras.pageSlices(5000, 1414)
        assertEquals(4, s.size)
        assertEquals(5000, s.sumOf { it.second })
        s.zipWithNext().forEach { (a, b) -> assertEquals(a.first + a.second, b.first) }
        assertEquals(758, s.last().second)
    }

    private val good = PassportCheck.Seen(1, 2f, 1f, 3f, 0.97f, 0.05f, 220.0, 600, 0.62, 0.6, 0.98, 0.01)
    private fun failed(s: PassportCheck.Seen) = PassportCheck.judge(s).filter { !it.pass }.map { it.id }

    @Test fun aGoodPassportPhotoPassesEverything() { assertEquals(8, PassportCheck.judge(good).size); assertTrue(failed(good).isEmpty()) }

    @Test fun eachFaultIsNamedOnItsOwn() {
        assertEquals(listOf("one"), failed(PassportCheck.Seen(0)))
        assertEquals(listOf("one"), failed(good.copy(faces = 2)))
        assertEquals(listOf("straight"), failed(good.copy(yaw = -25f)))
        assertEquals(listOf("eyes"), failed(good.copy(eyesOpen = 0.1f)))
        assertEquals(listOf("mouth"), failed(good.copy(smile = 0.95f)))
        assertEquals(listOf("sharp"), failed(good.copy(detail = 6.0)))
        assertEquals(listOf("resolution"), failed(good.copy(facePx = 120)))
        assertEquals(listOf("light"), failed(good.copy(left = 0.7, right = 0.4)))
        assertEquals(listOf("background"), failed(good.copy(backMean = 0.3)))
    }

    @Test fun whatThePhoneCantTellIsLeftOutNotGuessed() =
        assertFalse(PassportCheck.judge(good.copy(eyesOpen = null, smile = null)).any { it.id == "eyes" || it.id == "mouth" })

    @Test fun blurLosesDetail() {
        val w = 60; val h = 60
        val sharp = IntArray(w * h) { if ((it % w / 6 + it / w / 6) % 2 == 0) 40 else 210 }
        val soft = IntArray(w * h) { i ->
            val x = i % w; val y = i / w; var s = 0; var n = 0
            for (dy in -5..5) for (dx in -5..5) { val a = x + dx; val b = y + dy; if (a in 0 until w && b in 0 until h) { s += sharp[b * w + a]; n++ } }
            s / n
        }
        assertTrue(PassportCheck.detail(sharp, w, h) >= 40.0)
        assertTrue(PassportCheck.detail(soft, w, h) < 40.0)
    }
}
