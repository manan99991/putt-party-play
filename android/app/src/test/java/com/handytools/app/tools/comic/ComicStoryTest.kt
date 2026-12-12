package com.handytools.app.tools.comic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComicStoryTest {
    @Test fun readsATitleAndFourBubbles() {
        val s = ComicStory.parse("Title: Gym Legend\n1. Today, I lift the heavy one.\n2. It's heavier than it looks!\n3. I meant to do this.\n4. Bought the smoothie. Same thing.")
        assertEquals("Gym Legend", s!!.title)
        assertEquals(4, s.lines.size)
        assertEquals("Today, I lift the heavy one.", s.lines[0])
    }
    @Test fun refusesAnythingShort() { assertNull(ComicStory.parse("Just one line")); assertNull(ComicStory.parse(null)) }
    @Test fun neverTheSameGagTwiceInARow() {
        repeat(30) { val prev = ComicStory.gags.random().title; assertNotEquals(prev, ComicStory.canned(prev).title) }
    }
    @Test fun everyGagHasFourBubbles() { ComicStory.gags.forEach { assertEquals(it.title, 4, it.lines.size) } }
}
