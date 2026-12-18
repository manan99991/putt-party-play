package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Test

/** The Privacy Scrubber location card says the right thing. */
class ScrubberEngineTest {
    @Test fun locationCardWords() {
        assertEquals("This photo contains your location", ScrubberEngine.locationNote(true))
        assertEquals("No location data in this photo", ScrubberEngine.locationNote(false))
    }
}
