package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pro Camera's scene reading, coaching, filming tips and guided jobs — the iPhone's rules on made-up readings. */
class ProSenseTest {
    private val S = ProSense.Signals()

    @Test fun readsTheScene() {
        assertEquals(ProSense.Scene.DOCUMENT, ProSense.scene(S.copy(textBoxes = 12)))
        assertEquals(ProSense.Scene.EVERYDAY, ProSense.scene(S.copy(textBoxes = 2, labels = mapOf("paper" to 0.9f))))
        assertEquals(ProSense.Scene.GROUP, ProSense.scene(S.copy(faces = 3)))
        assertEquals(ProSense.Scene.PORTRAIT, ProSense.scene(S.copy(faces = 1, faceArea = 0.1)))
        assertEquals(ProSense.Scene.PET, ProSense.scene(S.copy(labels = mapOf("dog" to 0.8f))))
        assertEquals(ProSense.Scene.FOOD, ProSense.scene(S.copy(labels = mapOf("food" to 0.7f))))
        assertEquals(ProSense.Scene.SUNSET, ProSense.scene(S.copy(labels = mapOf("sky" to 0.5f), sunHeight = 3.0, warmth = 0.2, meanLuma = 0.4)))
        assertEquals(ProSense.Scene.STARS, ProSense.scene(S.copy(meanLuma = 0.05, labels = mapOf("sky" to 0.4f))))
        assertEquals(ProSense.Scene.NIGHT, ProSense.scene(S.copy(meanLuma = 0.15)))
        assertEquals(ProSense.Scene.SNOW_BEACH, ProSense.scene(S.copy(meanLuma = 0.85, highlights = 0.2)))
        assertEquals(ProSense.Scene.BACKLIT, ProSense.scene(S.copy(centerVsEdge = -0.3, highlights = 0.1)))
        assertEquals(ProSense.Scene.ACTION, ProSense.scene(S.copy(motion = 0.2)))
        assertEquals(ProSense.Scene.LANDSCAPE, ProSense.scene(S.copy(labels = mapOf("mountain" to 0.6f))))
        assertEquals(ProSense.Scene.INDOOR, ProSense.scene(S.copy(iso = 800.0)))
    }

    @Test fun coachesOneThingAtATime() {
        assertEquals("Hold still — brace your elbows or lean on something.", ProSense.coach(S.copy(shake = 1.0), ProSense.Scene.NIGHT))
        assertEquals("Tilt left a little — the horizon is crooked.", ProSense.coach(S.copy(tilt = 4.0), ProSense.Scene.LANDSCAPE))
        assertEquals("Step back a little — you're very close to their face.", ProSense.coach(S.copy(faceArea = 0.5), ProSense.Scene.PORTRAIT))
        assertEquals("Straight from above — keep the phone flat so the plate stays round.", ProSense.coach(S.copy(pointing = -0.9), ProSense.Scene.FOOD))
        assertNull(ProSense.coach(S, ProSense.Scene.EVERYDAY))
        // A scene must be seen twice running before the camera switches.
        assertEquals(ProSense.Scene.EVERYDAY, ProSense.settle(listOf(ProSense.Scene.FOOD), ProSense.Scene.FOOD, ProSense.Scene.EVERYDAY))
        assertEquals(ProSense.Scene.FOOD, ProSense.settle(listOf(ProSense.Scene.FOOD, ProSense.Scene.FOOD), ProSense.Scene.FOOD, ProSense.Scene.EVERYDAY))
    }

    @Test fun phoneHeldAndTheSun() {
        assertEquals(0.0, ProSense.tilt(0.0, 9.81), 0.01)
        // Turned 5° clockwise: gravity leans to the phone's left (negative x).
        val x = -9.81 * Math.sin(Math.toRadians(5.0)); val y = 9.81 * Math.cos(Math.toRadians(5.0))
        assertEquals(5.0, ProSense.tilt(x, y), 0.05)
        // On its side and level reads level.
        assertEquals(0.0, ProSense.tilt(9.81, 0.0), 0.01)
        assertEquals(-1.0, ProSense.pointing(9.81), 0.01)   // lying screen-up: the camera looks at the floor
        // Noon in London in June: the sun is high; midnight: below the horizon.
        val noon = java.time.ZonedDateTime.of(2026, 6, 21, 12, 0, 0, 0, java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        assertTrue(ProSense.sunHeight(51.5, 0.0, noon) in 60.0..63.0)
        assertTrue(ProSense.sunHeight(51.5, 0.0, noon + 12 * 3_600_000L) < 0)
    }

    @Test fun tonesMotionAndStacking() {
        val white = IntArray(48 * 64) { 0xFFFFFFFF.toInt() }
        val t = ProSense.tones(white, 48, 64)
        assertEquals(1.0, t.mean, 0.001); assertEquals(1.0, t.highlights, 0.001)
        val warm = ProSense.tones(IntArray(4) { 0xFFFF0000.toInt() }, 2, 2)
        assertEquals(1.0, warm.warmth, 0.001)
        val black = IntArray(48 * 64) { 0xFF000000.toInt() }
        assertEquals(1.0, ProSense.motion(ProSense.gray(white), ProSense.gray(black)), 0.001)
        val a = ProSense.Average(2, 1)
        a.add(intArrayOf(0xFF000000.toInt(), 0xFFC8C8C8.toInt())); a.add(intArrayOf(0xFF646464.toInt(), 0xFFC8C8C8.toInt()))
        assertEquals(2, a.frames)
        assertEquals(0xFF323232.toInt(), a.result()[0]); assertEquals(0xFFC8C8C8.toInt(), a.result()[1])
        assertEquals("1/250", ProSense.shutterLabel(1.0 / 250)); assertEquals("—", ProSense.shutterLabel(0.0))
    }

    @Test fun filmingAndGuidedJobs() {
        val r = FilmingCoach.Reading(0.5, 0.0, false, 0.0, false, 0.0, VideoScene.EVERYDAY)
        assertNull(FilmingCoach.tip(r))
        assertEquals("Too dark — find more light or switch to Low light.", FilmingCoach.tip(r.copy(brightness = 0.05)))
        assertEquals("Turn the phone sideways for a video that fills TVs and YouTube.", FilmingCoach.tip(r.copy(upright = true)))
        assertEquals("Keep going — clips under 3 seconds feel too short.", FilmingCoach.tip(r.copy(recording = true, seconds = 1.5)))
        assertEquals("1:05", FilmingCoach.timeText(65.4))
        assertEquals(listOf(30, 60, 30, 30, 30, 24), VideoScene.entries.map { it.fps })
        assertEquals(listOf(12, 10, 6, 5), ShotGuide.jobs.map { it.shots.size })
        assertEquals("Front  ·  14 Dec 2026, 09:00", ShotGuide.stampText("Front", "14 Dec 2026, 09:00", null))
        assertEquals(30 to 30, ProSense.fpsFor(listOf(15 to 30, 30 to 30, 7 to 30), 30 to 30))
        assertEquals(30 to 30, ProSense.photoFps(listOf(15 to 30, 30 to 30, 7 to 30), 1.0 / 500, false))
        assertEquals(7 to 30, ProSense.photoFps(listOf(15 to 30, 30 to 30, 7 to 30), null, true))
        assertNull(ProSense.photoFps(listOf(15 to 30), null, false))
    }
}
