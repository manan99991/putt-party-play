package com.handytools.app.tools.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VibesTest {
    @Test fun everyVibeUsesChoicesThatExist() {
        for (v in VideoEffects.vibes) {
            val r = v.recipe
            assertTrue(v.id, VideoEffects.looks.any { it.id == r.look } && VideoEffects.lights.any { it.id == r.light } && VideoEffects.motions.any { it.id == r.motion })
            assertTrue(v.id, VideoEffects.textures.any { it.id == r.texture } && VideoEffects.sparkles.any { it.id == r.sparkle } && VideoEffects.stages.any { it.id == r.stage })
        }
        assertEquals(11, VideoEffects.vibes.size)
    }

    @Test fun aVibeKeepsFacesMusicAndWords() {
        val mine = VideoEffects.Recipe(funny = "bighead", words = "Hi", music = "none")
        val party = VideoEffects.withVibe(mine, VideoEffects.vibes.first { it.id == "party" })
        assertEquals("bighead", party.funny); assertEquals("Hi", party.words); assertEquals("none", party.music); assertEquals("confetti", party.sparkle)
        assertEquals("party", VideoEffects.vibeOf(party)?.id)
        assertNull(VideoEffects.vibeOf(party.copy(look = "sepia")))
    }

    @Test fun everySparkleAndCelebrationDrawsSomething() {
        for (c in VideoEffects.sparkles.filter { it.id != "none" }) assertTrue(c.id, VideoEffects.sparkleTheme(c.id)!!.layers.isNotEmpty())
        for (t in CelebrateThemes.themes) assertNotNull(t.id, VideoEffects.sparkleTheme("fest:${t.id}"))
        assertNull(VideoEffects.sparkleTheme("none"))
        assertFalse(VideoEffects.Recipe(sparkle = "snow").isPlain)
    }

    @Test fun takingOneThingOffLeavesTheRest() {
        val r = VideoEffects.Recipe(look = "noir", sparkle = "fest:christmas", stage = "billboard")
        val on = VideoEffects.applied(r)
        assertEquals(listOf("billboard", "noir", "fest:christmas"), on.map { it.first.id })
        assertEquals(r.copy(sparkle = "none"), on.last().second)
    }
}
