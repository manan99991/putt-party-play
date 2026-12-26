package com.handytools.app.tools.untangle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Plan My Day knows a to-do list from a worry, a decision or a question (the iPhone's ThinkBrain.kind). */
class ThinkKindTest {
    @Test fun aWorryOrADecisionIsntChoppedIntoTasks() {
        assertEquals(ThinkKind.Kind.WORRY, ThinkKind.kind("life, overwhelming, money, debts"))
        assertEquals(ThinkKind.Kind.DECISION, ThinkKind.kind("should I take the new job or stay"))
        assertEquals(ThinkKind.Kind.QUESTION, ThinkKind.kind("why does my phone get hot when charging?"))
        assertEquals(ThinkKind.Kind.MESSAGE, ThinkKind.kind("reply to my landlord about the broken heater"))
        for (k in listOf("life, overwhelming, money, debts", "should I take the new job or stay")) assertTrue(k, ThinkKind.forThinking(ThinkKind.kind(k)))
    }

    @Test fun aRealListStaysAPlan() {
        assertEquals(ThinkKind.Kind.TASKS, ThinkKind.kind("Shower\ngroceries: milk, eggs, bread\noffice work, not feeling well"))
        assertEquals(ThinkKind.Kind.TASKS, ThinkKind.kind("call the dentist, pay rent, buy milk"))
        assertEquals(ThinkKind.Kind.TASKS, ThinkKind.kind("Dentist at 2pm, groceries, finish report, call mom, gym, tired today"))
        assertFalse(ThinkKind.forThinking(ThinkKind.kind("call the dentist, pay rent, buy milk")))
        assertEquals("seed", ThinkSeed.apply { text = "seed" }.take()); assertEquals(null, ThinkSeed.take())
    }
}
