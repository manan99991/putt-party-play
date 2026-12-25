package com.handytools.app.tools.shots

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

/** Similar shots and Blurry (the iPhone's ShotLook tests, 24 Dec): made pictures with known answers. */
class ShotLookTest {
    private fun scene(w: Int, h: Int, dx: Int = 0, seed: Int = 1): IntArray = IntArray(w * h) { i ->
        val x = i % w + dx; val y = i / w
        (128 + 60 * sin(x * 0.07 * seed) * sin(y * 0.05) + (if ((x / 24 + y / 24) % 2 == 0) 50 else -50)).toInt().coerceIn(0, 255)
    }
    private fun blur(g: IntArray, w: Int, h: Int, r: Int): IntArray = IntArray(w * h) { i ->
        val x = i % w; val y = i / w; var s = 0; var n = 0
        for (yy in maxOf(0, y - r)..minOf(h - 1, y + r)) for (xx in maxOf(0, x - r)..minOf(w - 1, x + r)) { s += g[yy * w + xx]; n++ }; s / n
    }

    @Test fun sharpBlurryAndNothingToJudgeBy() {
        val w = 512; val h = 384; val g = scene(w, h)
        assertFalse(ShotLook.isBlurry(ShotLook.sharpness(g, w, h)))
        assertTrue(ShotLook.isBlurry(ShotLook.sharpness(blur(g, w, h, 6), w, h)))
        assertNull("a plain wall is never called blurry", ShotLook.sharpness(IntArray(w * h) { 120 }, w, h))
    }

    @Test fun aSmallMoveIsSimilarAnotherSceneIsNot() {
        val w = 512; val h = 384
        val a = ShotLook.small(scene(w, h), w, h); val moved = ShotLook.small(scene(w, h, dx = 12), w, h); val other = ShotLook.small(scene(w, h, seed = 5).map { 255 - it }.toIntArray(), w, h)
        assertTrue(ShotLook.alike(a, moved) >= ShotLook.SIMILAR_OVER)
        assertTrue(ShotLook.alike(a, other) < ShotLook.SIMILAR_OVER)
        val shots = listOf(ShotLook.Shot("1", 0.0, a, 1.33, 1.0), ShotLook.Shot("2", 20.0, moved, 1.33, 2.0), ShotLook.Shot("3", 300.0, a, 1.33, 1.0), ShotLook.Shot("4", 330.0, other, 1.33, 1.0))
        val sets = ShotLook.sets(shots)
        assertEquals(listOf(listOf("1", "2")), sets.map { s -> s.map { it.id } })
        assertEquals("2" to "the sharpest", ShotLook.best(sets[0]))
        assertEquals("1" to "your favourite", ShotLook.best(listOf(shots[0].copy(favourite = true), shots[1])))
        assertTrue("exact copies stay under Duplicates", ShotLook.sets(shots, copies = setOf("2")).isEmpty())
    }

    /** iPhone d92099c5a: a found page is paper only when it is a real part of the picture, not the whole frame, and has 2 lines or more. */
    @Test fun aPageIsPaperOnlyWhenItIsPartOfThePictureWithWords() {
        assertTrue(ShotLook.isPage(0.5, 3)); assertFalse("the whole frame (a beach, a street)", ShotLook.isPage(0.97, 6))
        assertFalse("a scrap", ShotLook.isPage(0.1, 5)); assertFalse("no words", ShotLook.isPage(0.5, 1))
        assertTrue(ShotLook.textShare(listOf(0.08, 0.06)) >= 0.12); assertFalse(ShotLook.textShare(listOf(0.01, 0.02, 0.01, 0.02)) >= 0.12)
    }
}
