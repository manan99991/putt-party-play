package com.handytools.app.tools.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

/**
 * Put me in a scene/place on Android (StageFX.kt): the scene list and the pure placement maths, held to the same rules
 * as the iPhone and the off-device reference (tools/effects-ref/stages.py). The Canvas drawing and the real video output
 * are proven on the emulator by StudioOnDeviceTest.videoGoesIntoAScene.
 */
class StageFXTest {
    @Test fun theSceneListIsSaneAndMatchesTheChoices() {
        val ids = StageFX.scenes.map { it.id }
        assertEquals("billboard", ids.first())
        assertEquals("a scene is listed twice", ids.size, ids.toSet().size)
        assertEquals("a scene name is repeated", StageFX.scenes.size, StageFX.scenes.map { it.name }.toSet().size)
        assertTrue("the full set should be there", ids.size >= 10)
        StageFX.scenes.forEach { assertTrue("${it.id} has no name", it.name.isNotBlank()); assertTrue("${it.id} has no emoji", it.emoji.isNotBlank()) }
        assertEquals("none", VideoEffects.stages.first().id)
        assertEquals(StageFX.scenes.size + 1, VideoEffects.stages.size)
    }

    @Test fun everyPanelIsInsideTheFrame() {
        for (id in StageFX.scenes.map { it.id }) {
            val f = StageFX.panelFrac(id)
            assertTrue("$id x out of range", f[0] in 0.0..1.0 && f[2] in 0.0..1.0)
            assertTrue("$id y out of range", f[1] in 0.0..1.0 && f[3] in 0.0..1.0)
            assertTrue("$id has no width", f[2] > f[0] + 0.1)
            assertTrue("$id has no height", f[3] > f[1] + 0.1)
        }
    }

    @Test fun theClipCoversItsPanel() {
        for (id in StageFX.scenes.map { it.id }) {
            val f = StageFX.panelFrac(id)
            val t = StageFX.coverTransform(id, flip = false)
            val k = t[0]
            // cover: the uniform scale reaches at least the larger of the panel's width/height fractions, so there is no gap.
            assertEquals("$id cover scale", max(f[2] - f[0], f[3] - f[1]).toFloat(), k, 1e-5f)
            assertTrue("$id doesn't cover the panel width", k + 1e-5f >= (f[2] - f[0]).toFloat())
            assertTrue("$id doesn't cover the panel height", k + 1e-5f >= (f[3] - f[1]).toFloat())
            // the clip's centre lands on the panel's centre
            val cx = ((f[0] + f[2]) / 2).toFloat(); val cyTop = ((f[1] + f[3]) / 2).toFloat()
            assertEquals("$id x offset", cx * 2f - 1f, t[1], 1e-5f)
            assertEquals("$id y offset (NDC, y up)", 1f - 2f * cyTop, t[2], 1e-5f)
        }
    }

    @Test fun onlyTheMirrorFlipsAndOnlyTheHologramScans() {
        for (id in StageFX.scenes.map { it.id }) {
            assertEquals("$id flip", id == "mirror", StageFX.flip(id))
            assertEquals("$id scan", id == "hologram", StageFX.scan(id))
        }
        // the mirror's flip shows as a negative x-scale; nothing else flips
        assertTrue("the mirror should flip", StageFX.coverTransform("mirror", flip = true)[0] < 0)
        assertTrue("the billboard shouldn't flip", StageFX.coverTransform("billboard", flip = false)[0] > 0)
    }
}
