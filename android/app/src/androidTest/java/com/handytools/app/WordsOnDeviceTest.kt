package com.handytools.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Typed into the thinking and writing tools as a person would (23 Dec: no plan for a trip, and "shorter" lost the request). */
@RunWith(AndroidJUnit4::class)
class WordsOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private lateinit var h: Hands
    @Before fun up() { h = Hands(); h.ctx.getSharedPreferences("textstudio", 0).edit().clear().commit() }
    @After fun down() { h.close() }

    /** The button, not the page's own name above it: they are the same words. */
    private fun go() { h.ui.findObjects(androidx.test.uiautomator.By.text("Think it through")).maxBy { it.visibleBounds.top }.click(); Thread.sleep(700) }
    @Test fun aTripGetsAPlan() {
        h.open("thinking"); h.type(0, "Plan a 3 day trip to Boston with two kids"); go(); assertTrue(h.until(15, "3 days in Boston")); h.shot("think-trip")
        assertTrue(h.find("Day 3") != null); assertTrue(h.find("Small first steps") != null); assertFalse(h.says("AI model")); h.shot("think-trip-steps")
    }
    @Test fun aLandlordGetsAMessageToSend() { h.open("thinking"); h.type(0, "my landlord won't fix the heating, what do I do"); go(); assertTrue(h.until(15, "Get it in writing")); h.shot("think-landlord"); assertTrue(h.find("Ready to send") != null) }
    @Test fun shorterKeepsTheRequest() {
        h.open("textstudio"); h.type(0, "Hi Sam, hope you had a good weekend. The team has been working on the new layout and it is coming along nicely. Can you send me the budget file by Friday? I also wanted to say the photos from the trip look great.")
        h.tap("Shorten"); h.tap("Make it shorter"); assertTrue(h.until(20, "Kept what you ask for")); h.shot("text-shorter"); assertTrue(h.says("send me the budget file by Friday?"))
        h.open("textstudio"); assertTrue("the draft is still there", h.until(10, "budget file"))
    }
}
