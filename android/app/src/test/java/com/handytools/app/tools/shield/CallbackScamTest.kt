package com.handytools.app.tools.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 10 Dec (Manan's real message): a fake Apple Pay charge with a number to call must read as a likely scam. */
class CallbackScamTest {
    private val applePay = """
        Apple Pay - Unrecognized Transaction
        A recent payment made through Apple Pay may be worth checking.
        Transaction Summary
        Merchant: Online Pay (PORNHUB)
        Payment Amount: USD $129.89
        Reference ID: QU0947093
        If you did NOT make this purchase - you must call within 3 hours to stop the charge and protect your tunds. Delays may result in permanent loss and restricted account access.
        Report this transaction immediately:
        +1(888)360-9447
        - Security Team (US)
    """.trimIndent()

    @Test fun fakeApplePayChargeIsLikelyAScam() {
        val r = ScamAnalyzer.analyze(applePay)
        assertEquals(ScamAnalyzer.Verdict.LIKELY_SCAM, r.verdict)
        assertTrue(r.score >= 85)
        assertEquals("A charge you didn't make, and a number to call", r.findings.first().title)
    }

    @Test fun ordinaryCardAlertStaysCalm() {
        val r = ScamAnalyzer.analyze("Chase: Your card ending 1234 was used for $25.40 at STARBUCKS on Dec 10. Reply STOP to opt out.")
        assertNotEquals(ScamAnalyzer.Verdict.LIKELY_SCAM, r.verdict)
    }
}
