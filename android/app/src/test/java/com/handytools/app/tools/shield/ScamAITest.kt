package com.handytools.app.tools.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The on-device model's answer, read the iPhone's way: it can raise the verdict, never lower it. */
class ScamAITest {
    @Test fun readsTheVerdictLine() {
        assertEquals(ScamAnalyzer.Verdict.LIKELY_SCAM, ScamAI.verdict("VERDICT: scam\nWHY: Fake Apple Pay charge with a number to call.\nDO: Don't call."))
        assertEquals(ScamAnalyzer.Verdict.SUSPICIOUS, ScamAI.verdict("VERDICT: suspicious\nWHY: Unknown sender."))
        assertEquals(ScamAnalyzer.Verdict.LOW_RISK, ScamAI.verdict("VERDICT: ordinary\nWHY: A dentist reminder."))
        assertEquals(ScamAnalyzer.Verdict.LOW_RISK, ScamAI.verdict("VERDICT: not a scam"))
        assertNull(ScamAI.verdict("Sorry, I can't help with that."))
        assertEquals("Fake Apple Pay charge with a number to call. Don't call.", ScamAI.readable("VERDICT: scam\nWHY: Fake Apple Pay charge with a number to call.\nDO: Don't call."))
    }

    @Test fun onlyEverStricter() {
        assertEquals(ScamAnalyzer.Verdict.LIKELY_SCAM, ScamAI.stricter(ScamAnalyzer.Verdict.LOW_RISK, ScamAnalyzer.Verdict.LIKELY_SCAM))
        assertEquals(ScamAnalyzer.Verdict.LIKELY_SCAM, ScamAI.stricter(ScamAnalyzer.Verdict.LIKELY_SCAM, ScamAnalyzer.Verdict.LOW_RISK))
        assertEquals(ScamAnalyzer.Verdict.SUSPICIOUS, ScamAI.stricter(ScamAnalyzer.Verdict.SUSPICIOUS, null))
        assertEquals(75, ScamAI.score(30, ScamAnalyzer.Verdict.LIKELY_SCAM))
        assertEquals(80, ScamAI.score(80, ScamAnalyzer.Verdict.LIKELY_SCAM))
    }
}
