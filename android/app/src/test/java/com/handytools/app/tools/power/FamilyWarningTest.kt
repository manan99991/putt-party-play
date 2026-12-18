package com.handytools.app.tools.power

import org.junit.Assert.assertTrue
import org.junit.Test

/** "Warn my family" (the iPhone's ShieldView.warning). */
class FamilyWarningTest {
    @Test fun quotesTheMessageAndSaysHowToSpotIt() {
        val long = "Your parcel is held. Pay the 1.99 fee at http://bit.ly/x today or it goes back. " .repeat(4)
        val w = SafetyEngine.familyWarning(long, listOf("A shortened link", "Asks for a small payment", "Rushes you", "Extra"))
        assertTrue(w.startsWith("Heads up — this scam is going round."))
        assertTrue("quoted, cut at 160", w.contains("“" + long.trim().take(160) + "…”"))
        assertTrue(w.contains("How to spot it: A shortened link; Asks for a small payment; Rushes you."))
        assertTrue(!w.contains("Extra"))
    }
}
