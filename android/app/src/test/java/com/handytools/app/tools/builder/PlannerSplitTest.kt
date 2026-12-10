package com.handytools.app.tools.builder

import org.junit.Assert.assertEquals
import org.junit.Test

/** The iPhone's PlannerSplitTests: brain dumps the way people type them. */
class PlannerSplitTest {
    @Test fun splitsTheWayPeopleType() {
        assertEquals(listOf("taxes", "renew passport", "return the amazon package", "fix the leaky tap", "text the plumber"),
            ThinkingEngine.split("so much to do. taxes. renew passport. return the amazon package. fix the leaky tap. text the plumber"))
        assertEquals(listOf("get groceries", "reply to Sarah's email", "pay the electric bill"),
            ThinkingEngine.split("I still need to get groceries and reply to Sarah's email and pay the electric bill"))
        assertEquals(listOf("buy milk and eggs"), ThinkingEngine.split("buy milk and eggs"))
        assertEquals(listOf("shower", "eat something"), ThinkingEngine.split("should shower. should eat something"))
        assertEquals(listOf("call Dr. Lee about the 3.5 mg dose"), ThinkingEngine.split("call Dr. Lee about the 3.5 mg dose"))
        assertEquals(listOf("finish the deck", "send it to Ana"), ThinkingEngine.split("finish the deck then send it to Ana"))
        assertEquals(listOf("call vendor", "buy milk"), ThinkingEngine.split("call vendor, buy milk"))
    }
}
