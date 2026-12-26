package com.handytools.app.tools.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MemoryAnswerTest {
    private fun hits(vararg text: String) = text.mapIndexed { i, t -> MemHit(MemEntry(i.toLong(), 0, t), 1.0, "", "") }

    @Test fun howMuchFindsTheTotalNotTheSubtotal() =
        assertEquals("14.82", MemoryAnswer.byRules("how much was the cafe", hits("CORNER CAFE\nLatte 4.50\nSubtotal 13.72\nTax 1.10\nTotal 14.82\nThank you"))?.line)

    @Test fun whenFindsTheDateOnTheMatchingLine() =
        assertEquals("03/04/2031", MemoryAnswer.byRules("when does my passport expire", hits("PASSPORT\nIssued 03/04/2021\nExpire 03/04/2031"))?.line)

    @Test fun phoneAndPassword() {
        assertEquals("415 555 0132", MemoryAnswer.byRules("what's the plumber's phone", hits("Joe Plumbing\nCall 415 555 0132"))?.line)
        assertEquals("sunny-day-42", MemoryAnswer.byRules("wifi password", hits("Guest network\nPassword: sunny-day-42"))?.line)
    }

    @Test fun nothingIsGuessed() {
        assertNull(MemoryAnswer.byRules("how much was the hotel", hits("A sign: Welcome to the beach")))
        assertNull(MemoryAnswer.byRules("dog", hits("Total 14.82")))
    }
}
