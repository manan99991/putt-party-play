package com.handytools.app.tools.postit

import com.handytools.app.tools.postit.PostIt.Shape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Post a Video does for each place a video can go. Same rules as the iPhone's Post it. */
class PostItTest {
    private fun p(id: String) = PostIt.platform(id)!!

    @Test fun everyDestinationIsThereOnceWithItsOwnApp() {
        val ids = PostIt.platforms.map { it.id }
        assertEquals(14, ids.size); assertEquals(ids.size, ids.toSet().size)
        listOf("tiktok", "reels", "stories", "igpost", "shorts", "youtube", "facebook", "fbpost", "snapchat", "x", "whatsapp", "threads", "linkedin", "pinterest")
            .forEach { assertNotNull("$it missing", PostIt.platform(it)) }
        PostIt.platforms.forEach { assertTrue("${it.id} has no app to open", it.pkg.contains('.')) }
        // The same names as the iPhone, so the two phones offer the same places.
        assertEquals("Instagram Reels", p("reels").name); assertEquals("WhatsApp Status", p("whatsapp").name)
    }

    @Test fun aSidewaysVideoForATallPlaceIsMadeTallWithNothingCutOff() {
        val plan = PostIt.plan(p("tiktok"), seconds = 30.0, bytes = 20_000_000, width = 1920, height = 1080)
        assertTrue(plan.makeTall); assertNull(plan.keepSeconds); assertNull(plan.parts)
        assertTrue(plan.steps.first().contains("nothing cut off"))
    }

    @Test fun anAlreadyTallVideoIsLeftAlone() {
        val plan = PostIt.plan(p("reels"), seconds = 20.0, bytes = 10_000_000, width = 1080, height = 1920)
        assertTrue(plan.nothingToChange); assertEquals(1, plan.steps.size); assertTrue(plan.steps[0].startsWith("Already the right"))
    }

    @Test fun aWidePlaceNeverMakesItTall() {
        assertFalse(PostIt.plan(p("youtube"), 600.0, 50_000_000, 1920, 1080).makeTall)
        assertFalse(PostIt.plan(p("igpost"), 60.0, 5_000_000, 1920, 1080).makeTall)   // feed posts are 4:5 canvases, not tall
    }

    @Test fun tooLongKeepsTheFirstPartWhereAStoryTakesItInPieces() {
        val reel = PostIt.plan(p("reels"), seconds = 300.0, bytes = 1_000_000, width = 1080, height = 1920)
        assertEquals(178.0, reel.keepSeconds!!, 0.001); assertNull(reel.parts)
        val story = PostIt.plan(p("stories"), seconds = 150.0, bytes = 1_000_000, width = 1080, height = 1920)
        assertNull(story.keepSeconds)
        val parts = story.parts!!
        assertEquals(3, parts.size)                               // 150 s over 59 s → 3 pieces of 50 s
        assertEquals(0.0, parts.first().first, 0.001); assertEquals(150.0, parts.last().second, 0.001)
        parts.zipWithNext().forEach { (a, b) -> assertEquals("pieces run on from each other", a.second, b.first, 0.001) }
        parts.forEach { assertTrue(it.second - it.first <= 59.0) }
    }

    @Test fun aSizeLimitShrinksOnlyWhenThePieceWouldStillBeOver() {
        // WhatsApp Status: 16 MB. A 30 s, 40 MB clip needs shrinking; a 30 s, 5 MB clip doesn't.
        val big = PostIt.plan(p("whatsapp"), seconds = 30.0, bytes = 40_000_000, width = 1080, height = 1920)
        assertNotNull(big.underBytes); assertTrue(big.underBytes!! < 16_000_000L)
        assertNull(PostIt.plan(p("whatsapp"), 30.0, 5_000_000, 1080, 1920).underBytes)
        // Cutting a long clip into pieces first can already bring each piece under the limit.
        assertNull(PostIt.plan(p("whatsapp"), seconds = 180.0, bytes = 40_000_000, width = 1080, height = 1920).underBytes)
    }

    @Test fun theCaptionGetsThePlatformsTagsOnlyOnce() {
        assertEquals("Look at this\n\n#fyp #foryou", PostIt.caption("  Look at this ", p("tiktok")))
        assertEquals("Fun #fyp\n\n#foryou", PostIt.caption("Fun #fyp", p("tiktok")))
        assertEquals("#fyp #foryou", PostIt.caption("", p("tiktok")))
        assertEquals("Just words", PostIt.caption("Just words", p("x")))   // no tags for X
        assertEquals("", PostIt.caption("  ", p("linkedin")))
    }

    @Test fun eachPlaceSaysItsShape() {
        assertEquals("9:16", p("tiktok").ratio); assertEquals("16:9", p("youtube").ratio)
        assertEquals("4:5", p("igpost").ratio); assertEquals("4:5", p("x").ratio)
        assertEquals(Shape.TALL, p("stories").shape)
    }

    @Test fun clockReadsPlainly() {
        assertEquals("45 s", PostIt.clock(45.0)); assertEquals("1:05", PostIt.clock(65.0)); assertEquals("9:55", PostIt.clock(595.0))
    }

    @Test fun appsWithTheSameNeedsShareOneVersion() {
        // A 4-minute landscape clip: all three tall apps make it tall; Shorts and Reels also cut it to 3 min (one version).
        val ps = listOf("tiktok", "shorts", "reels", "youtube").map { PostIt.platform(it)!! }
        val g = PostIt.groups(ps, 240.0, 50_000_000L, 1920, 1080).map { grp -> grp.map { it.id } }
        org.junit.Assert.assertEquals(listOf(listOf("tiktok"), listOf("shorts", "reels"), listOf("youtube")), g)
        // A short tall clip needs nothing for any tall app: one version for all.
        val g2 = PostIt.groups(listOf("tiktok", "reels", "shorts").map { PostIt.platform(it)!! }, 20.0, 5_000_000L, 1080, 1920)
        org.junit.Assert.assertEquals(1, g2.size)
    }

    @Test fun theChosenAppsAreCleanAndNeverEmpty() {
        org.junit.Assert.assertEquals(listOf("tiktok", "stories"), PostIt.chosen("tiktok, stories,tiktok,nope").map { it.id })
        org.junit.Assert.assertEquals(listOf("tiktok"), PostIt.chosen("").map { it.id })
    }
}
