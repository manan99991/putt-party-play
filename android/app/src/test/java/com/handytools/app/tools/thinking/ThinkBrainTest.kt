package com.handytools.app.tools.thinking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Think it through's built-in engine, held to the iPhone's answers on made-up input — asserts the real OUTPUT
 * (what the person reads), not just that a screen opened. Twin of iOS ThinkBrain.
 */
class ThinkBrainTest {

    @Test fun aLoadOfWorriesBecomesAKindAnswerWithRealSteps() {
        val a = ThinkBrain.builtIn("overwhelmed, money, credit card debt, work deadline Friday, can't sleep")
        assertEquals(ThinkBrain.Kind.WORRY, a.kind)
        assertFalse("not faking a model", a.needsModel)
        // It names what's weighing on them (money + work), and leads with money guidance.
        assertTrue(a.sections.any { it.title.contains("Money") })
        assertTrue(a.sections.any { it.title.contains("Work") })
        assertTrue("real next steps", a.steps.size >= 3)
        assertEquals("General guidance, not financial advice.", a.caution)
        assertTrue(a.recommendation.contains("money picture"))
    }

    @Test fun aDecisionGivesWeighableOptionsAndALean() {
        val a = ThinkBrain.builtIn("should I take the new job or stay at my current one")
        assertEquals(ThinkBrain.Kind.DECISION, a.kind)
        assertEquals(2, a.options.size)
        assertTrue(a.options.first().name.contains("new job", ignoreCase = true))
        // Empty to start, so the person weighs their own reasons; the lean moves as they tap weights.
        assertEquals(null, ThinkBrain.lean(a.options))
        val weighed = listOf(
            ThinkBrain.Option("Take the new job", mutableListOf(ThinkBrain.Point("more pay", 3)), mutableListOf()),
            ThinkBrain.Option("Stay", mutableListOf(ThinkBrain.Point("safe", 1)), mutableListOf())
        )
        assertEquals("Take the new job", ThinkBrain.lean(weighed)?.first?.name)
        assertEquals(2, ThinkBrain.lean(weighed)?.second)
    }

    @Test fun aDecisionWithNumbersGetsTheArithmetic() {
        val asked = "should I buy a used Civic for \$14000 or lease a new one for \$299 a month"
        val a = ThinkBrain.checked(ThinkBrain.builtIn(asked), asked)
        assertEquals(ThinkBrain.Kind.DECISION, a.kind)
        assertTrue("the numbers are worked out", a.sections.any { it.title == "The numbers" })
    }

    @Test fun howAMessageComesAcross() {
        val a = ThinkBrain.builtIn("my boss wrote: as per my last email, this is unacceptable")
        assertEquals(ThinkBrain.Kind.JUDGE, a.kind)
        assertTrue(a.sections.first().bullets.any { it.startsWith("Pointed") })
        assertTrue(a.sections.first().bullets.any { it.startsWith("Upset") })
        assertTrue("offers a calm reply", a.rewrite.isNotEmpty())
        assertEquals(3, a.variants.size)
    }

    @Test fun placesAreTheirOwnKindNotAToDoList() {
        val a = ThinkBrain.builtIn("find a nice restaurant and a park near me")
        assertEquals(ThinkBrain.Kind.PLACES, a.kind)
        assertTrue(a.places?.contains("Restaurant") == true)
        assertTrue(a.places?.contains("Park") == true)
    }

    @Test fun arealListStaysAList() {
        val a = ThinkBrain.builtIn("call the dentist, pay rent, buy milk")
        assertEquals(ThinkBrain.Kind.TASKS, a.kind)
        assertEquals(3, a.steps.size)
        assertTrue(a.steps.first().text.startsWith("Call", ignoreCase = true))
    }

    @Test fun painGetsHelpFirst() {
        val a = ThinkBrain.builtIn("I don't want to be here anymore", region = "US")
        assertEquals("You don't have to carry this alone", a.headline)
        assertEquals("988", a.support?.call)
    }

    @Test fun aPlanningAskThatNeedsAModelSaysSoHonestly() {
        val a = ThinkBrain.builtIn("explain how compound interest works")
        assertEquals(ThinkBrain.Kind.QUESTION, a.kind)
        assertTrue(a.needsModel)
        assertTrue("doesn't dead-end", a.recommendation.isNotEmpty()); assertEquals("explain how compound interest works", a.web)
    }

    /** 23 Dec: these three ended in "needs an AI model" and nothing else. Every one now gets steps to start with. */
    @Test fun aTripAPartyAndADisputeGetAPlan() {
        val trip = ThinkBrain.builtIn("Plan a 3 day trip to Boston with two kids")
        assertEquals("You're planning 3 days in Boston with children.", trip.understood); assertFalse(trip.needsModel)
        assertEquals(4, trip.sections[0].bullets.size); assertTrue(trip.sections[0].bullets[2].startsWith("Day 3")); assertTrue(trip.steps.size >= 3)
        val party = ThinkBrain.builtIn("plan a birthday party"); assertTrue(party.steps.isNotEmpty() && party.sections.size == 3)
        val home = ThinkBrain.builtIn("my landlord won't fix the heating, what do I do")
        assertTrue(home.understood, home.rewrite.contains("[address]")); assertTrue(home.steps.isNotEmpty())
        for (q in listOf("what should I do about my noisy neighbour", "getting ready for a job interview", "write a message to my boss that I'm ill today", "what can I cook with eggs and rice", "how long will it take to paint a room",
            "I have an idea for a dog walking app", "shop won't refund my broken kettle", "my son is being bullied at school what can I do", "plan a weekend in Rome", "plan my vacation"))
            ThinkBrain.builtIn(q).let { a -> assertFalse(q, a.needsModel); assertTrue(q, a.sections.isNotEmpty() && a.recommendation.isNotEmpty()) }
    }
    @Test fun daysInATrip() { assertEquals(3, ThinkStarts.days("2 nights in Paris")); assertEquals(2, ThinkStarts.days("a weekend away")); assertEquals(3, ThinkStarts.days("three-day trip")); assertEquals(null, ThinkStarts.days("a trip")) }

    @Test fun theRestOfTheStoryIsNotPartOfAChoice() {
        val o = ThinkBrain.decisionOptions("Should I move to Denver or Chicago? My lease ends in March."); assertEquals(listOf("Denver", "Chicago"), o.map { it.name })
        ThinkBrain.builtIn("Should I move to Denver or Chicago? My lease ends in March.").let { assertEquals("You're choosing between Denver and Chicago.", it.understood); assertEquals(listOf("My lease ends in March."), it.sections[0].bullets) }
        assertEquals(listOf("Take the new job", "Stay as you are"), ThinkBrain.decisionOptions("I'm tired of commuting. Should I take the new job?").map { it.name })
    }

    @Test fun breakingDownAStep() {
        val small = ThinkBrain.breakDown(ThinkBrain.Step("Clean the kitchen", 30), ThinkBrain.Detail.TINY)
        assertTrue(small.size >= 5)
        val splitByAnd = ThinkBrain.breakDown(ThinkBrain.Step("wash up and take out the bins", 20))
        assertEquals(2, splitByAnd.size)
    }

    @Test fun shareTextReadsLikeTheAnswer() {
        val a = ThinkBrain.builtIn("should I take the new job or stay")
        val text = ThinkBrain.plain(a)
        assertTrue(text.startsWith(a.headline))
        assertTrue(text.contains("New job", ignoreCase = true))
    }
}
