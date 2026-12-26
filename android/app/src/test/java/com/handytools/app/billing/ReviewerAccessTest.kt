package com.handytools.app.billing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The reviewers' way in, with a made-up code and its own hash. The real code is not in this repo, and neither code opens the other's lock. */
class ReviewerAccessTest {
    private val code = "TEST-ONLY-NOT-THE-REAL-ONE"
    private val secret = ReviewerAccess.Secret("d2034da734c66d2b52fa664f4bd994cc", "9f781f9ea2f1dd79f8ee332c6447e75900d5c3506ef7d435e5340e16d291aa64", 1_000)
    private val file = File.createTempFile("reviewer", ".txt").also { it.delete(); it.deleteOnExit() }
    private var t = 1_800_000_000_000L
    private fun access() = ReviewerAccess(file, secret) { t }

    @Test fun nothingIsOpenUntilTheCodeIsTyped() {
        val a = access(); assertFalse(a.isOpen); assertEquals(0L, a.until.value)
        assertFalse("the app itself, as shipped", ReviewerAccess(file).isOpen)
        for (w in listOf("", "x", "tenzy pro 2026")) assertEquals(ReviewerAccess.Answer.Wrong, a.enter(w))
        assertFalse(a.isOpen)
    }
    @Test fun theCodeOpensItForFourteenDaysAndNoLonger() {
        val a = access(); val end = t + 14 * 86_400_000L
        assertEquals(ReviewerAccess.Answer.Opened(end), a.enter(" test only-not the real one "))
        assertTrue(a.isOpen); assertEquals(end, a.until.value)
        assertTrue("after the app is closed", access().isOpen)
        t = end - 1; assertTrue(a.isOpen)
        t = end; assertFalse(a.isOpen); assertFalse(access().isOpen); assertEquals(0L, access().until.value)
    }
    @Test fun turningTheClockBackDoesNotKeepItOpen() {
        val a = access(); a.enter(code); t -= 86_400_000L; assertFalse(a.isOpen)
    }
    @Test fun itCanBeTurnedOff() {
        val a = access(); a.enter(code); a.turnOff()
        assertFalse(a.isOpen); assertEquals(0L, a.until.value); assertFalse(access().isOpen)
    }
    @Test fun fiveWrongTriesMeanAnHoursWaitEvenForTheRightCode() {
        val a = access()
        repeat(4) { assertEquals(ReviewerAccess.Answer.Wrong, a.enter("WRONG-CODE-$it")) }
        assertEquals(ReviewerAccess.Answer.Wait(60), a.enter("WRONG-CODE-5"))
        assertEquals("closing the app doesn't help", ReviewerAccess.Answer.Wait(60), access().enter(code)); assertFalse(access().isOpen)
        t += 3_600_000L; assertTrue(access().enter(code) is ReviewerAccess.Answer.Opened)
    }
    @Test fun aDamagedOrForgedFileOpensNothing() {
        for (s in listOf("", "hello", "1 2", "0 9999999999999 0 0", "$t ${t + 400 * 86_400_000L} 0 0")) { file.writeText(s); assertFalse(s, access().isOpen) }
    }
    @Test fun theShippedLockIsARealOneAndNotTheTestOne() {
        val s = ReviewerAccess.SHIPPED
        assertTrue(s.rounds >= 600_000); assertTrue(Regex("[0-9a-f]{64}").matches(s.hash)); assertTrue(Regex("[0-9a-f]{32}").matches(s.salt))
        assertNotEquals(secret.hash, s.hash); assertNotEquals(secret.salt, s.salt)
        assertEquals("the test code doesn't open the shipped app", ReviewerAccess.Answer.Wrong, ReviewerAccess(file) { t }.enter(code))
    }
    /** A subscription is only ever set by Google Play's answer: this file doesn't know billing, and nothing in it writes Pro. */
    @Test fun theSubscriptionIsNeverTouched() {
        val src = File("src/main/java/com/handytools/app/billing/ReviewerAccess.kt").readText().lines().filterNot { it.trim().startsWith("*") || it.trim().startsWith("/*") || it.trim().startsWith("//") }.joinToString("\n")
        for (w in listOf("PremiumCache", "setPremium", "isPremium", "BillingClient", "getSharedPreferences")) assertFalse(w, src.contains(w))
        val billing = File("src/main/java/com/handytools/app/billing/BillingManager.kt").readText(); assertFalse(billing.contains("ReviewerAccess"))
        // The buying page shows the real subscription, and only that.
        assertFalse(File("src/main/java/com/handytools/app/ui/PaywallScreen.kt").readText().contains("reviewer", ignoreCase = true))
    }
}
