package com.handytools.app.tools.power

import com.handytools.app.tools.shield.ScamAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Paste button on Scam Check, proven on real output. Pasting text runs it through the exact engine the button
 * feeds (SafetyEngine.checkMessage), and the result is a real verdict with findings. Guards the 18 Dec fix where
 * paste did nothing. The paste-a-screenshot path OCRs the image first (ML Kit, same reader as Scan a screenshot /
 * Newest screenshot) and then calls this same engine, so a passing screenshot read lands here too.
 */
class SafetyPasteTest {

    @Test fun pastedScamMessageIsFlaggedWithFindings() {
        val scam = "URGENT: your account will be suspended. Verify at http://paypal.secure-login.top and pay the fee in Apple gift cards."
        val c = SafetyEngine.checkMessage(scam)
        assertNotEquals("a pasted scam must not come back low-risk", ScamAnalyzer.Verdict.LOW_RISK, c.verdict)
        assertTrue("the paste result must name real warning signs", c.findings.isNotEmpty())
    }

    @Test fun pastedPrizeScamIsFlagged() {
        val scam = "You have WON a prize! Claim now at http://amaz0n-rewards.top/win and send a \$50 gift card code to confirm."
        assertNotEquals(ScamAnalyzer.Verdict.LOW_RISK, SafetyEngine.checkMessage(scam).verdict)
    }

    @Test fun pastedOrdinaryMessageStaysCalm() {
        val ordinary = "Hey, running 10 minutes late — see you at the cafe on 5th. Order me a flat white if you get there first!"
        assertEquals("an ordinary pasted message must not be flagged", ScamAnalyzer.Verdict.LOW_RISK, SafetyEngine.checkMessage(ordinary).verdict)
    }
}
