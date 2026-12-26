package com.handytools.app.tools.animate

import com.handytools.app.tools.animate.AnimatePlan.Phase
import com.handytools.app.tools.animate.AnimatePlan.Settings
import com.handytools.app.tools.animate.AnimatePlan.Style
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Animate's plan plays the same as the iPhone's: the same lengths, phases and flipbook loop. */
class AnimatePlanTest {
    @Test fun timingsMatchTheIphone() {
        // 6 photos, Ken Burns, normal pace: 6 × 2.0 s rests + 5 × 0.7 s moves = 15.5 s → 465 frames at 30 fps.
        val tl = AnimatePlan.timeline(6, Settings(style = Style.KEN_BURNS))
        assertEquals(465, tl.frameCount)
        // The cube's move is 0.85 s; a single photo rests 5 s.
        assertEquals(0.85, AnimatePlan.timeline(4, Settings(style = Style.CUBE)).trans, 1e-9)
        assertEquals(150, AnimatePlan.timeline(1, Settings(style = Style.CUBE)).frameCount)
    }

    @Test fun phasesRestThenMove() {
        val tl = AnimatePlan.timeline(3, Settings(style = Style.CUBE))   // rest 2.6 s, move 0.85 s
        assertEquals(Phase.Hold(0, 0.0), AnimatePlan.phase(0, tl))
        val m = AnimatePlan.phase((2.6 * 30 + 13).toInt(), tl)
        assertTrue(m is Phase.Move && m.k == 0 && m.v > 0.4 && m.v < 0.6)
        assertTrue(AnimatePlan.phase(tl.frameCount - 1, tl) is Phase.Hold)
    }

    @Test fun theFlipbookLoopsBackToTheFirstPage() {
        val seq = AnimatePlan.sequence(5, Settings(style = Style.FLIPBOOK))
        assertEquals(0, seq.last())
        assertTrue(seq.size > 5 && seq.size <= 81)
        assertEquals((0 until 4).toList(), AnimatePlan.sequence(4, Settings(style = Style.CUBE)))
    }

    @Test fun boomerangGoesThereAndBack() {
        val tl = AnimatePlan.timeline(3, Settings(style = Style.BOOMERANG))
        val per = Math.round(tl.hold * tl.fps).toInt()
        assertEquals(listOf(0, 1, 2, 1, 0), (0 until 5).map { AnimatePlan.boomerangIndex(it * per, 3, tl) })
    }

    @Test fun everyStyleHasAnIdTheIphoneKnows() {
        val ios = listOf("kenBurns", "crossfade", "slide", "zoomPulse", "polaroid", "cube", "filmStrip", "flipbook", "boomerang",
            "pageTurn", "fold", "copyMachine", "cardFlip", "carousel", "doors", "whoosh", "lightLeak",
            "ripple", "swirl", "pixelate", "glitch", "iris", "heart", "blinds", "shatter", "dust")
        assertEquals(ios.toSet(), Style.entries.map { it.id }.toSet())
    }
}

/** Animate's own seconds a photo and words on photos (the iPhone's 21 Dec upgrade). */
class AnimateWordsTest {
    private val s = AnimatePlan.Settings(style = AnimatePlan.Style.CROSSFADE)

    @Test fun secondsAPhotoSetsTheLength() {
        val tl = AnimatePlan.timeline(4, s.copy(secondsEach = 3.0))
        org.junit.Assert.assertEquals(3.0, tl.hold + tl.trans, 1e-6)
        org.junit.Assert.assertTrue(tl.trans <= 3.0 * 0.45 + 1e-9)
        // A very short time makes the change quicker too, never a negative rest.
        val q = AnimatePlan.timeline(4, s.copy(secondsEach = 0.5))
        org.junit.Assert.assertTrue(q.hold >= 0.1 && q.trans <= 0.225 + 1e-9)
    }

    @Test fun wordsShowOnlyOnTheirPhotoAndNeverOverAChange() {
        val w = s.copy(words = listOf("Happy birthday", "", "Love you"), secondsEach = 2.0)
        val tl = AnimatePlan.timeline(3, w)
        var seen = mutableSetOf<Int>()
        for (f in 0 until tl.frameCount) {
            val at = AnimatePlan.wordsAt(f, tl, w, 3) ?: continue
            org.junit.Assert.assertTrue(AnimatePlan.phase(f, tl) is AnimatePlan.Phase.Hold)
            org.junit.Assert.assertTrue(at.second in 0.0..1.0)
            seen += at.first
        }
        org.junit.Assert.assertEquals(setOf(0, 2), seen)
        // Fully clear in the middle of a rest.
        val mid = (tl.hold / 2 * tl.fps).toInt()
        org.junit.Assert.assertEquals(1.0, AnimatePlan.wordsAt(mid, tl, w, 3)!!.second, 1e-6)
        org.junit.Assert.assertNull(AnimatePlan.wordsAt(mid, tl, s, 3))
    }
}
