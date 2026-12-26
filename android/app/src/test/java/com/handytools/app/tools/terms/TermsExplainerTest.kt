package com.handytools.app.tools.terms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Twin of iOS TermsExplainerTests: the rules work on every phone, so they're checked on real wording. */
class TermsExplainerTest {
    private val xMoney = """
        Annual Review of X Money Terms and Policies
        X Payments LLC
        Date of notice: December 12, 2026
        Hi Manan,
        Please take a moment to review the terms and policies governing your X Money Account, including Terms of Service, Privacy Policy, Cardholder and Account Agreements, and Cashback Rewards Terms.
        We may change these terms from time to time. By continuing to use X Money after changes become effective, you agree to the updated terms.
        Review terms
        Questions? Chat with support 24/7 in the Money tab.
    """.trimIndent()

    @Test fun theXMoneyEmailIsANoticeThatPointsToTheTerms() {
        assertTrue(TermsExplainer.isJustANotice(xMoney))
        assertEquals("X Payments LLC", TermsExplainer.company(xMoney))
        val flags = TermsExplainer.flags(xMoney)
        assertEquals(listOf("continueuse"), flags.map { it.id })
        val e = TermsExplainer.fallback(flags, true, "X Payments LLC", null) { it }
        assertTrue(e.whatItIs.contains("doesn't say what's in them"))
        assertTrue(e.actions.first().contains("Open the link"))
    }

    @Test fun realTermsWordingIsFound() {
        val terms = "PLEASE READ CAREFULLY. Any dispute will be resolved by binding arbitration, and you waive any right to participate in a class action lawsuit. " +
            "You may opt out of this arbitration agreement within 30 days of accepting these Terms. Your subscription renews automatically each month until you cancel. " +
            "All payments are non-refundable. We may share your information with our advertising partners. We may use your content to train our machine learning models. " +
            "We may suspend or terminate your account at any time for any reason. These Terms are governed by the laws of the State of Texas."
        val flags = TermsExplainer.flags(terms)
        val ids = flags.map { it.id }.toSet()
        for (want in listOf("arbitration", "classaction", "optout", "autorenew", "nofund", "share", "aitraining", "terminate", "law")) {
            assertTrue("missed $want: $ids", want in ids)
        }
        assertEquals(30, flags.first { it.id == "optout" }.deadlineDays)
        assertFalse(TermsExplainer.isJustANotice(terms))
        assertTrue(flags.first().watch)
    }

    @Test fun nothingScaryInAFriendlyText() {
        assertTrue(TermsExplainer.flags("Thanks for being a customer. Have a great day.").isEmpty())
    }

    @Test fun onlyWhatChangedIsShownNextTime() {
        val (added, removed) = TermsExplainer.changes("You can cancel any time. We do not share your data.",
            "You can cancel any time. We may share your information with our partners.")
        assertEquals(listOf("We may share your information with our partners."), added)
        assertEquals(listOf("We do not share your data."), removed)
    }

    @Test fun longPoliciesKeepTheImportantSentences() {
        val text = "This paragraph explains ordinary things about the service in detail. ".repeat(400) + "Any dispute will be resolved by binding arbitration."
        val ex = TermsExplainer.excerpt(text, 2_000)
        assertTrue(ex.length <= 2_000)
        assertTrue(ex.contains("arbitration"))
    }

    @Test fun theAIsLayoutIsReadBack() {
        val p = TermsExplainer.parse("WHAT: A note from X.\nAGREE:\n- You agree by using it.\nYOU:\n- You can't sue.\nDO:\n- Read the link.")!!
        assertEquals("A note from X.", p.first)
        assertEquals(listOf("You agree by using it."), p.second[0])
        assertEquals(listOf("You can't sue."), p.second[1])
        assertEquals(listOf("Read the link."), p.second[2])
    }

    @Test fun aLetterIsNotACompanysTerms() {
        val letter = "Riverside Dental Clinic\nDear Sam Taylor,\nThis is a reminder of your appointment. Please arrive 15 minutes early and bring your insurance card."
        assertEquals(null, TermsExplainer.company(letter)); assertEquals("Acme Plus", TermsExplainer.company("Changes to your Acme Plus subscription"))
        assertEquals(false, TermsExplainer.legal(letter)); assertEquals(true, TermsExplainer.legal("By using it you agree to these terms and our privacy policy."))
    }
}
