package com.handytools.app.tools.textstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Text Studio's marked changes, put back, the facts a version lost, and the slips a spell checker can't see (the iPhone's tests). */
class TextCompareTest {
    @Test fun changesAreFoundAndEachCanBePutBack() {
        val old = "Hi Jon, the meeting is at 3pm tomorow.\nSee you"
        val new = "Hi John, the meeting is at 3pm tomorrow.\nSee you"
        val p = TextCompare.pieces(old, new)
        assertEquals(new, TextCompare.text(p))
        val changed = p.filter { it.changed }
        assertEquals(listOf("Jon," to "John,", "tomorow." to "tomorrow."), changed.map { it.was.trim() to it.now.trim() })
        val back = TextCompare.putBack(p, changed[0].id)
        assertEquals("Hi Jon, the meeting is at 3pm tomorrow.\nSee you", TextCompare.text(back))
    }
    @Test fun whatAShorterVersionLostIsSaid() {
        val lost = TextCompare.lost("Pay $1,200 by Friday at 3 pm to Ms Rivera, see https://x.org/a", "Pay 1200 soon.")
        assertTrue(lost.toString(), lost.contains("Friday")); assertTrue(lost.toString(), lost.any { it.startsWith("3") })
        assertTrue(lost.toString(), lost.any { it.contains("Rivera") }); assertTrue(lost.toString(), lost.contains("https://x.org/a"))
        assertTrue("1,200 is still there as 1200", lost.none { it.contains("1,200") })
    }
    @Test fun slipsASpellCheckerMisses() {
        assertEquals("I could have come, a lot of the time." to 3, TextCompare.slipsFixed("I could of come, alot of the the time."))
        assertEquals("You're welcome, it's been an hour.", TextCompare.slipsFixed("Your welcome, its been a hour.").first)
        assertEquals("It is better than that.", TextCompare.slipsFixed("It is better then that.").first)
        assertEquals("that that stays", TextCompare.slipsFixed("that that stays").first)
    }
    @Test fun yourWayWithoutAiPicksTheNearestTone() {
        assertEquals("More formal", TextCompare.toneFor("for my landlord, firm but polite"))
        assertEquals("Clearer", TextCompare.toneFor("make it pop"))
    }
}
