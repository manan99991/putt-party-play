package com.handytools.app.tools.sticker

import com.handytools.app.tools.sticker.StickerLogic.Motion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Sticker Maker's choices and maths (the iPhone's StickerStudio / StickerMotion / StickerWords tests, on Android). */
class StickerLogicTest {
    @Test fun tenPresetsWithTheIPhoneNamesAndDifferentLooks() {
        assertEquals(listOf("Classic", "Comic", "Neon", "Holographic", "Badge", "Pop burst", "Retro", "Sketch", "Noir", "Clean"), StickerLogic.presets.map { it.name })
        assertEquals("every preset is its own design", 10, StickerLogic.presets.map { it.style }.toSet().size)
        assertEquals(10, StickerLogic.presets.map { it.id }.toSet().size)
    }

    @Test fun aPresetStaysPickedWithWordsButNotAfterFineTuning() {
        val p = StickerLogic.presets[1]
        assertTrue(StickerLogic.matches(p, p.style.copy(caption = "LOL")))
        assertFalse(StickerLogic.matches(p, p.style.copy(glow = !p.style.glow)))
    }

    @Test fun captionIsCappedAt24() {
        assertEquals(24, StickerLogic.caption("x".repeat(40)).length)
        assertEquals("Yay", StickerLogic.caption("Yay"))
    }

    @Test fun layoutLeavesRoomForEveryPart() {
        val plain = StickerLogic.layout(StickerLogic.Style(edge = StickerLogic.Edge.NONE, shadow = false), 1000f)
        assertEquals(30f, plain.margin, 0.01f)
        val all = StickerLogic.layout(StickerLogic.Style(edge = StickerLogic.Edge.DOUBLE, outline = true, glow = true, shadow = true,
            backdrop = StickerLogic.Backdrop.BURST, caption = "HI"), 1000f)
        // edge 40 + outline 12 + double 30 + glow 60 + shadow 70 + backdrop 140 + 30
        assertEquals(382f, all.margin, 0.01f)
        assertEquals(220f, all.captionH, 0.01f)
        assertEquals("blank words take no room", 0f, StickerLogic.layout(StickerLogic.Style(caption = "   "), 1000f).captionH, 0.01f)
    }

    @Test fun everyMoveLoopsWithoutASeam() {
        for (m in Motion.values()) {
            val start = StickerLogic.pose(m, 0.0)
            val end = StickerLogic.pose(m, 0.99999)
            assertEquals("$m lift", start.lift, end.lift, 0.02)
            assertEquals("$m dx", start.dx, end.dx, 0.02)
            assertEquals("$m scale", start.sx, end.sx, 0.03)
            // A flip turns one whole circle: the same pose, one turn on.
            val a = if (m == Motion.FLIP) end.angle - Math.PI * 2 else end.angle
            assertEquals("$m angle", start.angle, a, 0.03)
        }
    }

    @Test fun movesActuallyMove() {
        for (m in Motion.values()) {
            val poses = (0 until StickerLogic.FRAMES).map { StickerLogic.pose(m, it.toDouble() / StickerLogic.FRAMES) }
            val spread = poses.maxOf { abs(it.lift) + abs(it.dx) + abs(it.angle) + abs(it.sx - 1) + abs(it.skew) } -
                poses.minOf { abs(it.lift) + abs(it.dx) + abs(it.angle) + abs(it.sx - 1) + abs(it.skew) }
            assertTrue("$m doesn't move", spread > 0.02)
        }
        assertTrue("a bounce leaves the ground", (0 until 24).any { StickerLogic.pose(Motion.BOUNCE, it / 24.0).lift > 0.15 })
        assertTrue("a flip turns all the way", StickerLogic.pose(Motion.FLIP, 0.9).angle > 6.2)
    }

    @Test fun confettiAndHeartsAreTheSameEveryTime() {
        assertEquals(StickerLogic.confetti(512.0), StickerLogic.confetti(512.0))
        assertEquals(34, StickerLogic.confetti(512.0).size)
        assertEquals(7, StickerLogic.hearts(512.0).size)
        val c = StickerLogic.confetti(512.0)[3]
        assertEquals(StickerLogic.confettoY(c, 0.0, 512.0), StickerLogic.confettoY(c, 1.0, 512.0), 0.001)
    }

    @Test fun wordIdeasFitThePhoto() {
        assertEquals("Good boy!", StickerLogic.ideas(listOf("Dog", "grass"), 0)[0])
        assertEquals("Nope.", StickerLogic.ideas(listOf("cat"), 1)[0])
        assertEquals("Yum!", StickerLogic.ideas(listOf("food"), 0)[0])
        assertEquals("Squad", StickerLogic.ideas(emptyList(), 3)[0])
        assertEquals("On my way", StickerLogic.ideas(emptyList(), 1)[1])
        assertEquals(4, StickerLogic.ideas(emptyList(), 0).size)
    }

    @Test fun aSheetHoldsTwelveAndRepeatsAShortPack() {
        val one = StickerLogic.sheet(1)
        assertEquals(12, one.size)
        assertTrue(one.all { it.sticker == 0 && it.page == 0 })
        val many = StickerLogic.sheet(13)
        assertEquals(24, many.size)
        assertEquals(2, many.map { it.page }.toSet().size)
        // Every cell is on the A4 page.
        assertTrue(many.all { it.x >= 0 && it.x + it.size <= 595 && it.y >= 0 && it.y + it.size <= 842 })
        assertEquals(emptyList<StickerLogic.Cell>(), StickerLogic.sheet(0))
    }

    @Test fun aWhatsAppPackAlwaysHasThreeToThirty() {
        val one = StickerLogic.packPlan(1, 0)
        assertEquals(3, one.size)
        assertEquals(0 to -1, one[0])
        assertEquals("the extra stickers are the next styles", listOf(1, 2), one.drop(1).map { it.second })
        assertEquals(listOf(0 to -1, 1 to -1, 0 to 4), StickerLogic.packPlan(2, 3))
        assertEquals(30, StickerLogic.packPlan(40, 0).size)
        assertEquals(5, StickerLogic.packPlan(5, -1).size)
        assertEquals(emptyList<Pair<Int, Int>>(), StickerLogic.packPlan(0, 0))
        assertTrue(StickerLogic.packId(1L).matches(Regex("[a-z0-9_.\\- ]+")))
    }

    @Test fun eachStickerGetsOneToThreeEmoji() {
        assertEquals("❤️", StickerLogic.emojis("Miss you", emptyList())[0])
        assertEquals("🐶", StickerLogic.emojis("", listOf("dog"))[0])
        val e = StickerLogic.emojis("", emptyList())
        assertTrue(e.size in 1..3)
    }

    @Test fun mostlySeeThroughPixelsAreClearInTheGif() {
        assertTrue(StickerLogic.gifTransparent(0x00FFFFFF))
        assertTrue(StickerLogic.gifTransparent(0x7F000000))
        assertFalse(StickerLogic.gifTransparent(0x80000000.toInt()))
        assertFalse(StickerLogic.gifTransparent(0xFFFF0000.toInt()))
    }
}
