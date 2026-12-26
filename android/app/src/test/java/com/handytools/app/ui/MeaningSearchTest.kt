package com.handytools.app.ui

import com.handytools.app.RatingAsk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 10 Dec (Manan): search finds the tool by meaning, through typos, with no part-word false hits — same as the iPhone.
 *  Also the rating milestones (1st, 10th, 20th… result). */
class MeaningSearchTest {
    private val docs = listOf(
        MeaningSearch.Doc("listen", MeaningSearch.Kind.FLOW, "Read it aloud, listen later", "Reads any text aloud and saves it as audio", emptyList()),
        MeaningSearch.Doc("seeread", MeaningSearch.Kind.TOOL, "See & Read", "Magnify and read small print aloud", listOf("read aloud", "magnifier")),
        MeaningSearch.Doc("tuner", MeaningSearch.Kind.TOOL, "Tune an instrument", "Tune an instrument, test speakers", listOf("loud", "speaker")),
        MeaningSearch.Doc("shrink", MeaningSearch.Kind.TOOL, "Shrink photos", "Make photos smaller to send", listOf("compress", "smaller")),
        MeaningSearch.Doc("car", MeaningSearch.Kind.TOOL, "Find my car", "Save where you parked", listOf("parking", "parked")),
    )
    private fun top(q: String) = MeaningSearch.rank(q, docs, MeaningSearch::synonyms).map { it.id }

    @Test fun readAloudFindsBothReadAloudTools() = assertEquals(listOf("listen", "seeread"), top("Read aloud").take(2).sorted())
    @Test fun partOfAWordIsNotAMatch() = assertFalse(top("Read aloud").contains("tuner"))
    @Test fun typosStillFind() {
        assertTrue(top("raed alowd").first() in setOf("listen", "seeread"))
        assertEquals("shrink", top("shrnk my pictres").first())
        assertEquals("car", top("fnd my car").first())
    }
    @Test fun everydayWording() {
        assertEquals("shrink", top("make my photo smaller").first())
        assertTrue(top("read this out loud to me").contains("listen"))
        assertEquals("car", top("where did I park").first())
    }
    @Test fun stems() {
        assertEquals("photo", MeaningSearch.stem("photos")); assertEquals("read", MeaningSearch.stem("reading"))
        assertEquals("crop", MeaningSearch.stem("cropped")); assertEquals(1, MeaningSearch.distance("raed", "read"))
    }
    @Test fun ratingMilestones() {
        assertTrue(RatingAsk.shouldAsk(1, 0)); assertTrue(RatingAsk.shouldAsk(10, 1)); assertTrue(RatingAsk.shouldAsk(20, 10))
        for (m in listOf(2, 9, 11, 19, 21)) assertFalse(RatingAsk.shouldAsk(m, 1))
        assertFalse(RatingAsk.shouldAsk(10, 10))
    }
    @Test fun realCatalogReadAloudSkipsTheTuner() {
        assertFalse(searchTools("Read aloud").take(3).any { it.route == "instruments" })
    }
    @Test fun freeUpFindsTheSpaceTools() {   // test report TZ-08
        assertTrue(searchTools("free up").first().route in setOf("cleanup", "storage", "reclaim"))
        assertTrue(searchTools("free up space").take(2).any { it.route == "cleanup" })
    }
}
