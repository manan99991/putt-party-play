package com.handytools.app.tools.lens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadAloudTest {
    @Test fun textIsReadASentenceAtATime() {
        val s = LensEngine.sentences("Take one a day. Do not drive!\nKeep cool.\n\nQuestions? Ask us")
        assertEquals(listOf("Take one a day.", "Do not drive!", "Keep cool.", "Questions?", "Ask us"), s)
        assertEquals("nothing is lost", 1000, LensEngine.sentences("x".repeat(1000)).sumOf { it.length })
        assertTrue(LensEngine.sentences(" \n . ").isEmpty())
    }

    @Test fun timeLeftGoesDownAsItReads() {
        val s = List(10) { "one two three four five six seven eight nine ten eleven" }
        assertEquals(40, LensEngine.secondsLeft(s, 0)); assertEquals(20, LensEngine.secondsLeft(s, 5)); assertEquals(0, LensEngine.secondsLeft(s, 10))
    }
}
