package com.handytools.app.tools.builder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThinkingPlacesTest {
    @Test fun lookingForPlacesIsNotAToDoList() {
        val ask = "I need some help today to find live games that I can take my son out and the nice restaurant aswell"
        assertTrue(ThinkingPlaces.isPlaces(ask))
        assertEquals(listOf("Sports bar", "Stadium", "Restaurant", "Family fun"), ThinkingPlaces.queries(ask))
        val second = "I need to take my son out for a live event today. I want you to give me some good recommendation options for games that are happening tonight, and also a nice vegetarian restaurant close by."
        assertTrue(ThinkingPlaces.isPlaces(second))
        assertEquals(listOf("Sports bar", "Stadium", "Vegetarian restaurant", "Family fun"), ThinkingPlaces.queries(second))
        assertFalse(ThinkingPlaces.isPlaces("Call mom, buy groceries and pay rent today"))
    }

    @Test fun dictationLosesFillersAndStumbles() {
        assertEquals("the pictures I've taken, the tool can scan them and push it into the sheet",
            SpeechTidy.tidy("the pictures I've taken, um, the tool can scan them and push it into, into the sheet"))
        assertEquals("I had had enough. Bye bye.", SpeechTidy.tidy("Um I had had enough. Bye bye."))
    }
}
