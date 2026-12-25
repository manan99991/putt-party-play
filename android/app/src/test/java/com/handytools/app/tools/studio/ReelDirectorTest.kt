package com.handytools.app.tools.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The reel engine's editor, the same checks as the iPhone's ReelEngineTests (25 Dec rebuild). */
class ReelDirectorTest {
    private fun clip(length: Double, faces: Boolean = true, darkUntil: Double = 0.0, blurFrom: Double = 99.0, cheerAt: Double = -9.0): ReelDirector.Clip {
        val looks = generateSequence(0.1) { it + 0.25 }.takeWhile { it < length }.map { t ->
            ReelDirector.Look(t, sharp = if (t >= blurFrom && t < blurFrom + 1) 0.05 else 0.7, bright = if (t < darkUntil) 0.05 else 0.5, motion = 0.3,
                shake = if (t >= blurFrom && t < blurFrom + 1) 0.8 else 0.0, faces = if (faces) listOf(Box(0.6, 0.2, 0.2, 0.25)) else emptyList(),
                smile = if (abs(t - cheerAt) < 0.5) 1.0 else 0.0, loud = if (abs(t - cheerAt) < 0.5) 1.0 else 0.0)
        }.toList()
        return ReelDirector.Clip(length, 1280.0, 720.0, looks)
    }

    @Test fun everyStyleIsItsOwnAndNeverWashesOut() {
        val all = ReelStyle.all
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.size, all.map { it.name }.toSet().size)
        all.forEach { assertTrue(it.id, it.saturation >= 1 && it.contrast >= 1) }
        for (i in all.indices) for (j in i + 1 until all.size) {
            val a = all[i]; val b = all[j]
            assertFalse("${a.id}/${b.id}", a.transitions == b.transitions && a.motion == b.motion && a.title == b.title && a.beatsPerShot == b.beatsPerShot)
        }
        assertEquals("travel", ReelStyle.legacy("upbeat"))
    }

    @Test fun everyCutLandsOnABeatAndTheBestMomentIsOnTheDrop() {
        val clips = listOf(clip(8.0, darkUntil = 1.5, blurFrom = 4.5, cheerAt = 3.0), clip(6.0, faces = false), clip(12.0))
        for (st in ReelStyle.all) {
            val beats = ReelDirector.Beats.steady(60 / st.bpm, seconds = 40.0)
            val p = ReelDirector.plan(clips, st, beats, 20.0)!!
            assertEquals(0.0, p.shots.first().start, 1e-4)
            p.shots.zipWithNext().forEach { (a, b) -> assertEquals(st.id, a.end, b.start, 1e-4) }
            for (s in p.shots) {
                assertTrue("${st.id} off beat ${s.start}", beats.times.any { abs(it - s.start) < 0.001 })
                assertTrue(st.id, s.from + s.sourceLength <= clips[s.clip].length + 0.001)
                if (s.clip == 0) assertTrue("${st.id} used the dark start", s.from + 0.13 >= 1.25)
            }
            assertEquals(setOf(0, 1, 2), p.shots.map { it.clip }.toSet())
            val hero = p.shots.first { it.hero }
            assertEquals(beats.drop!!, hero.start, 0.001)
            assertEquals("${st.id}: cheer on the drop", 0, hero.clip)
            if (st.slowOnDrop) assertTrue(st.id, hero.slow)
            assertEquals(p, ReelDirector.plan(clips, st, beats, 20.0))
            assertNotEquals(st.id, p.shots.map { it.from }, ReelDirector.plan(clips, st, beats, 20.0, take = 3)!!.shots.map { it.from })
        }
    }

    @Test fun oneClipOnePhotoAndALongClipFillTheReel() {
        val st = ReelStyle.style("party"); val beats = ReelDirector.Beats.steady(60 / st.bpm, seconds = 70.0)
        for (clips in listOf(listOf(clip(3.0)), listOf(ReelDirector.Clip(3.0, 800.0, 1000.0, listOf(ReelDirector.Look(1.5)), photo = true)), listOf(clip(120.0)))) {
            val p = ReelDirector.plan(clips, st, beats, 30.0)!!
            assertEquals(30.0, p.shots.last().end, 1.0)
            p.shots.forEach { assertTrue(it.from + it.sourceLength <= clips[0].length + 0.001) }
        }
        assertNull(ReelDirector.plan(emptyList(), st, beats, 10.0))
    }

    @Test fun facesAreNeverCroppedOut() {
        val r = SeededRandom(7)
        repeat(400) {
            val w = r.next(300.0, 4000.0); val h = r.next(300.0, 4000.0)
            val fw = r.next(0.03, 0.3); val fh = r.next(0.03, 0.3)
            val face = Box(r.next(0.0, 1 - fw), r.next(0.0, 1 - fh), fw, fh)
            for ((ow, oh) in listOf(1080.0 to 1920.0, 1080.0 to 1080.0, 1920.0 to 1080.0)) for (z in listOf(1.0, 1.15, 1.4)) {
                val c = ReelDirector.crop(w, h, ow, oh, face.midX, face.midY, face, z)
                assertTrue(c.x >= -0.5 && c.y >= -0.5 && c.maxX <= w + 0.5 && c.maxY <= h + 0.5)
                assertEquals(ow / oh, c.w / c.h, 0.01)
                val f = Box(face.x * w, face.y * h, face.w * w, face.h * h)
                if (f.w <= c.w && f.h <= c.h) assertTrue("face cut", Box(c.x - 1, c.y - 1, c.w + 2, c.h + 2).contains(f))
            }
        }
    }

    @Test fun theirSongsDropIsFound() {
        val rate = 86.0
        val energy = FloatArray((30 * rate).toInt()) { i -> val t = i / rate; val k = if (t % 0.5 < 0.08) 1.0 else 0.3; ((if (t < 8) 0.15 else 1.0) * k).toFloat() }
        val b = ReelDirector.songBeats(energy, rate, 0.5, 0.0, 20.0)
        assertNotNull(b.drop); assertEquals(8.0, b.drop!!, 0.01)
    }
}
