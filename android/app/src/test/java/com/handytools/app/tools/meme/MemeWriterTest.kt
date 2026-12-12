package com.handytools.app.tools.meme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The meme writer's parsing and fallbacks, as on the iPhone (10 Dec: the model once copied "TOP | BOTTOM"). */
class MemeWriterTest {
    @Test fun readsThreeLinesFromTheModel() {
        val l = MemeWriter.parse("1. Me at 9 am | technically present\n- \"Monday\" | I was not consulted\nWhen the wifi drops | for one second")
        assertEquals(3, l.size)
        assertEquals("ME AT 9 AM", l[0].top); assertEquals("TECHNICALLY PRESENT", l[0].bottom)
        assertEquals("MONDAY", l[1].top)
    }
    @Test fun dropsPlaceholdersAndJunk() {
        assertTrue(MemeWriter.parse("TOP | BOTTOM\nset-up | punchline\njust some words\nSAME | SAME").isEmpty())
        assertTrue(MemeWriter.parse(null).isEmpty())
    }
    @Test fun cannedLinesFitThePhoto() {
        assertEquals(MemeWriter.food, MemeWriter.cannedFor(listOf("Pizza", "Table")))
        assertEquals(MemeWriter.pets, MemeWriter.cannedFor(listOf("Dog")))
        assertEquals(MemeWriter.outdoors, MemeWriter.cannedFor(listOf("Sunset")))
        assertEquals(MemeWriter.canned, MemeWriter.cannedFor(emptyList()))
    }
}
