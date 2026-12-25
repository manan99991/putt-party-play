package com.handytools.app.tools.textstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Text Studio's engines that work on every phone: fix, shorten, bullets, summary, stats (the iPhone's TextTools). */
class TextWorkTest {
    private val sample = "teh meeting is tomorow at 3 , i think we shoud prepare the slides before then. also remember to send the invoice by friday."

    @Test fun fixPutsTyposSpacingAndCapitalsRight() {
        val (fixed, n) = TextWork.fixTypos(sample)
        assertEquals(3, n)
        val out = TextWork.mechanics(fixed, english = true)
        assertEquals("The meeting is tomorrow at 3, I think we should prepare the slides before then. Also remember to send the invoice by friday.", out)
        assertEquals("Dont", "Don't", TextWork.fixTypos("Dont").first)
        assertEquals("a lone i is a word in Italian", "e i cani", TextWork.mechanics("e i cani", english = false).lowercase())
    }

    @Test fun sentencesBulletsAndStats() {
        assertEquals(2, TextWork.sentences(sample).size)
        assertEquals(listOf("Buy milk", "Call Sam"), TextWork.sentences("Buy milk\nCall Sam"))
        assertEquals("• Buy milk\n• Call Sam", TextWork.bullets("Buy milk\nCall Sam"))
        val s = TextWork.stats("The cat sat on the mat. It was happy.")
        assertEquals(9, s.words); assertEquals(2, s.sentences)
        assertTrue(s.grade < 3)
        assertEquals(3, TextWork.syllables("beautiful"))
        assertEquals(1, TextWork.syllables("cake"))
    }

    @Test fun aSummaryPicksRealSentencesNotFiller() {
        val talk = "Right. Okay. Um, so the budget for the new office is forty thousand dollars this year. Right? " +
            "We agreed the move happens in March after the lease ends. Yeah. The movers need the floor plan by the end of January. " +
            "Okay, you know. Sam will book the movers and send the floor plan to the landlord. Right. Thanks everyone."
        val s = TextWork.summarize(talk, 3)
        assertEquals(3, s.size)
        assertTrue(s.none { it.length < 15 })
        assertTrue("only full sentences", s.all { it.split(" ").size >= 8 })
        assertTrue("never two that say the same", s.toSet().size == 3)
        assertFalse(s.any { it.startsWith("Um") })
        assertEquals(listOf("One.", "Two."), TextWork.summarize("One. Two.", 3))
    }

    @Test fun everyActionHasItsWordsAndTheReplyFollowsTheAnswer() {
        TextWork.Action.values().forEach { assertTrue(TextWork.label(it, "Clearer").isNotEmpty()); assertTrue(TextWork.instructions(it, "Clearer", "").isNotEmpty()) }
        assertTrue(TextWork.instructions(TextWork.Action.REPLY, "Friendlier", "No, sorry").contains("polite no"))
        assertTrue(TextWork.instructions(TextWork.Action.REWRITE, "More formal", "").contains("more formal"))
        assertEquals("Draft a friendlier reply", TextWork.label(TextWork.Action.REPLY, "Friendlier"))
        assertEquals(listOf(TextWork.Action.REWRITE, TextWork.Action.EXPAND, TextWork.Action.REPLY, TextWork.Action.SUBJECT, TextWork.Action.YOURS), TextWork.Action.values().filter { it.needsAI })
    }

    @Test fun addressesAreNeverFixed() {
        fun fix(t: String) = TextWork.mechanics(TextWork.fixTypos(t).first, true)
        org.junit.Assert.assertEquals("See https://dont.com/teh?im=i and write to im.recieve@site.co.uk, or @teh_im.", fix("see https://dont.com/teh?im=i and write to im.recieve@site.co.uk, or @teh_im."))
        org.junit.Assert.assertEquals("I'm on example.com now. The file is notes.pdf", fix("im on example.com now. teh file is notes.pdf"))
        org.junit.Assert.assertEquals("two sentences run together are still two", "See you later.Thanks", fix("see you later.thanks"))
        org.junit.Assert.assertEquals("the same address twice", "A@b.com and a@b.com", fix("A@b.com and a@b.com"))
    }
}
