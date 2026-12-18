package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The Android photo brain must make a shot measurably better than the stock frame — brighter when dark, more contrast
 * when flat, sharper when soft — and not wreck an already-good photo. Pure maths on ARGB arrays, the JVM twin of the
 * iOS PhotoBrainTests and tools' Python proof. No real photos; made-up scenes only.
 */
class PhotoBrainTest {

    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    /** A gradient sky + textured subject block with fine detail; multipliers degrade it into a test scene. */
    private fun base(w: Int = 96, h: Int = 96, scale: Double = 1.0, subjectMul: Double = 1.0): IntArray {
        val px = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val fy = y.toDouble() / h
            var r = 0.55 - 0.15 * fy; var g = 0.6 - 0.1 * fy; var b = 0.68 - 0.05 * fy
            if (y in (h * 35 / 100)..(h * 78 / 100) && x in (w * 27 / 100)..(w * 74 / 100)) {
                r = 0.42 * subjectMul; g = 0.38 * subjectMul; b = 0.33 * subjectMul
                if (y % 3 == 0) { r *= 0.6; g *= 0.6; b *= 0.6 }
            }
            fun c(v: Double) = (v * scale * 255).toInt().coerceIn(0, 255)
            px[y * w + x] = argb(c(r), c(g), c(b))
        }
        return px
    }

    private fun lum(px: IntArray): DoubleArray = DoubleArray(px.size) {
        (0.299 * ((px[it] shr 16) and 0xFF) + 0.587 * ((px[it] shr 8) and 0xFF) + 0.114 * (px[it] and 0xFF)) / 255
    }
    private fun mean(px: IntArray) = lum(px).average()
    private fun dynRange(px: IntArray): Double {
        val s = lum(px).sorted(); return s[(0.99 * (s.size - 1)).toInt()] - s[(0.01 * (s.size - 1)).toInt()]
    }
    private fun sharpness(px: IntArray, w: Int, h: Int): Double {
        val l = lum(px); val lap = ArrayList<Double>()
        for (y in 1 until h - 1) for (x in 1 until w - 1)
            lap.add(-4 * l[y*w+x] + l[(y-1)*w+x] + l[(y+1)*w+x] + l[y*w+x-1] + l[y*w+x+1])
        val m = lap.average(); return lap.sumOf { (it - m) * (it - m) } / lap.size
    }
    private fun blur(px: IntArray, w: Int, h: Int): IntArray {
        val out = px.copyOf()
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            var r = 0; var g = 0; var b = 0
            for (dy in -1..1) for (dx in -1..1) { val p = px[(y+dy)*w+(x+dx)]; r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF }
            out[y*w+x] = argb(r/9, g/9, b/9)
        }
        return out
    }

    @Test fun darkNightShotComesBackBrighter() {
        val dark = base(scale = 0.16)
        val out = PhotoBrain.enhance(dark, 96, 96, PhotoBrain.Scene.NIGHT)
        assertTrue("dark shot must brighten (${mean(dark)} -> ${mean(out)})", mean(out) > mean(dark) + 0.12)
    }

    @Test fun flatShotGainsContrast() {
        val w = 96; val h = 96; val px = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) { val v = (0.42 + (x.toDouble()/w - 0.5) * 0.18); val c = (v*255).toInt().coerceIn(0,255); px[y*w+x] = argb(c, c, (c+5).coerceAtMost(255)) }
        val out = PhotoBrain.enhance(px, w, h, PhotoBrain.Scene.LANDSCAPE)
        assertTrue("flat shot must gain dynamic range (${dynRange(px)} -> ${dynRange(out)})", dynRange(out) > dynRange(px) + 0.12)
    }

    @Test fun softShotComesBackSharper() {
        val soft = blur(base(), 96, 96)
        val out = PhotoBrain.enhance(soft, 96, 96, PhotoBrain.Scene.CLOSEUP)
        assertTrue("soft shot must sharpen (${sharpness(soft,96,96)} -> ${sharpness(out,96,96)})", sharpness(out, 96, 96) > sharpness(soft, 96, 96) * 1.1)
    }

    @Test fun alreadyGoodShotIsNotWrecked() {
        val w = 96; val h = 96; val px = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var v = y.toDouble() / h
            if (x in 24..72 && y in 24..72) v = if (y % 2 == 0) 0.2 else 0.75
            val c = (v * 255).toInt().coerceIn(0, 255); px[y*w+x] = argb(c, c, c)
        }
        val out = PhotoBrain.enhance(px, w, h, PhotoBrain.Scene.EVERYDAY)
        assertTrue("good shot keeps its range", dynRange(out) > dynRange(px) - 0.05)
        assertTrue("good shot's exposure barely moves", abs(mean(out) - mean(px)) < 0.2)
    }

    @Test fun decideLiftsShadowsWhenDarkAndLeavesFullRangeAlone() {
        val dark = PhotoBrain.Stats(0.0, 0.35, 0.08, 0.1, 0.0, 0.05, 0.1, 0.1, 0.1)
        val dp = PhotoBrain.decide(dark, PhotoBrain.Scene.NIGHT)
        assertTrue("dark curve lifts shadows", dp.curve[1] > 0.25)
        assertTrue("dark shot denoises", dp.denoise > 0.3)
        val full = PhotoBrain.Stats(0.01, 0.99, 0.5, 0.0, 0.0, 0.3, 0.5, 0.5, 0.5)
        val fp = PhotoBrain.decide(full, PhotoBrain.Scene.EVERYDAY)
        assertEquals("full range not stretched", 0.0, fp.levBlack, 1e-9)
        assertEquals("full range not stretched", 1.0, fp.levWhite, 1e-9)
    }

    @Test fun decideNeutralisesAColourCast() {
        val warm = PhotoBrain.Stats(0.05, 0.9, 0.5, 0.0, 0.0, 0.2, 0.6, 0.5, 0.38)
        val p = PhotoBrain.decide(warm, PhotoBrain.Scene.EVERYDAY)
        assertTrue("warm cast pulls red down", p.wbR < 1.0)
        assertTrue("warm cast pushes blue up", p.wbB > 1.0)
    }
}
