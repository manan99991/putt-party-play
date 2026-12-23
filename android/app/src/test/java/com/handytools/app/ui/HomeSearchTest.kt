package com.handytools.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Home's search over tools and ready-made jobs together, on the real catalogue. */
class HomeSearchTest {
    private fun keys(q: String, n: Int = 5) = HomeSearch.find(q).take(n).map { it.key }

    @Test fun autorunsAreFound() { for (q in listOf("autorun", "auto-run", "smart autoruns", "automatic jobs")) assertEquals(q, "t-autoruns", keys(q).first()) }

    /** 21 Dec, his own words: this brought up watermark, fine print, insurance and sign-a-form, and no expense tool. */
    @Test fun expensesFromPhotosIntoExcelFindsTheExpenseJobs() {
        val top = keys("organize expenses, read from images, into Excel")
        assertTrue("an expense or table job is in the first five: $top", top.any { it in setOf("f-receipt-run", "f-receipt-to-row", "f-table-to-sheet", "t-scancsv", "t-receipts") })
        assertTrue("it leads: $top", top.first() in setOf("f-receipt-run", "f-receipt-to-row", "f-table-to-sheet", "t-scancsv", "t-receipts"))
        assertTrue("no signing or watermark: $top", top.none { it == "t-pdfsign" || it == "f-form-portal" || it == "f-id-portal" })
    }
    /** A reminder is set, not searched for: seven tools that have nothing to do with it used to be listed. */
    @Test fun aReminderBringsUpNoTools() {
        assertTrue(HomeSearch.find("remind me to call Mum at 6").isEmpty()); assertTrue(HomeSearch.find("set a reminder to pay rent on Friday").isEmpty())
        assertTrue(HomeSearch.find("paper bills").isNotEmpty())
    }
    @Test fun theParkingMeterIsFoundByItsName() = assertEquals("parked", searchTools("parking meter").first().route)
    @Test fun toolsStillLeadForOnePlainWord() {
        assertEquals("t-" + searchTools("translate").first().route, keys("translate", 1).single())
        assertTrue(keys("free up space", 3).any { it == "t-cleanup" || it == "t-reclaim" })
    }
    @Test fun nothingIsOfferedTwice() {
        for (q in listOf("sticker", "meme", "receipt", "business card", "make a pdf", "shrink video", "scam")) {
            val hits = HomeSearch.find(q)
            assertEquals(q, hits.size, hits.map { it.title.lowercase() }.toSet().size)
            assertTrue(q, hits.none { it is HomeSearch.Hit.Flow && it.chain.id in HomeSearch.coveredBy })
        }
    }
    @Test fun everyCoveringToolExists() = HomeSearch.coveredBy.values.forEach { r -> assertTrue(r, SEARCHABLE.any { it.route == r }) }

    @Test fun aToolsOwnWordsLead() {
        assertEquals("receipts", searchTools("warranty").first().route); assertEquals("zipmaker", searchTools("zip").first().route)
        assertTrue(searchTools("zip").none { it.route == "network" })
        assertTrue(searchTools("wifi").take(3).map { it.route }.toString(), searchTools("wifi").take(3).any { it.route == "network" })
        assertTrue(searchTools("wifi").take(4).any { it.route == "codes" })
    }

    /** Two tools never carry the same name on their tiles and pages. */
    @Test fun everyToolHasItsOwnName() {
        val names = SEARCHABLE.map { (HomeShelves.jobName(it.route) ?: it.name).lowercase() }
        assertEquals(emptyList<String>(), names.groupBy { it }.filter { it.value.size > 1 }.keys.toList())
    }
}
