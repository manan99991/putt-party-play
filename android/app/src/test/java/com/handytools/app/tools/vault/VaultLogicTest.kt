package com.handytools.app.tools.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.GregorianCalendar

/** Vault on Android: expiry reading, reminders and the travel pack, as the iPhone's VaultExpiryTests. */
class VaultLogicTest {
    private fun d(y: Int, m: Int, day: Int) = GregorianCalendar(y, m - 1, day, 12, 0).timeInMillis
    private fun ymd(t: Long) = Calendar.getInstance().apply { timeInMillis = t }.let { Triple(it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1, it.get(Calendar.DAY_OF_MONTH)) }
    private val now = d(2026, 12, 14)

    @Test fun expiryComesFromTheLabelledLine() {
        val (name, exp) = VaultLogic.read("UNITED KINGDOM PASSPORT\nDate of issue 03 Feb 2021\nDate of expiry\n03 Feb 2031", now)
        assertEquals("Passport", name)
        assertEquals(Triple(2031, 2, 3), ymd(exp!!))
    }

    @Test fun americanCardsPutTheMonthFirst() {
        val (name, exp) = VaultLogic.read("USA DRIVER LICENSE\nDL 12345678\nEXP 05/06/2028", now)
        assertEquals("Driving licence", name)
        assertEquals(Triple(2028, 5, 6), ymd(exp!!))
        assertEquals(Triple(2028, 6, 5), ymd(VaultLogic.read("Residence permit\nValid until 05/06/2028", now).second!!))
    }

    @Test fun cardsWithOnlyMonthAndYearRunToTheMonthsEnd() {
        assertEquals(Triple(2029, 8, 31), ymd(VaultLogic.read("Health insurance card\nEXP 08/29", now).second!!))
    }

    @Test fun passportLinesAreReadExactly() {
        val mrz = "P<GBRSAMPLE<<ALEX<<<<<<<<<<<<<<<<<<<<<<<<<<<\n1234567897GBR9001014M3102035<<<<<<<<<<<<<<02"
        assertEquals(Triple(2031, 2, 3), ymd(VaultLogic.mrzExpiry(mrz)!!))
        assertNull(VaultLogic.mrzExpiry("no machine lines here"))
    }

    @Test fun noLabelTakesTheLatestFutureDate() {
        assertEquals(Triple(2030, 1, 9), ymd(VaultLogic.read("Membership\nJoined 2019-03-01\nRenewal 2030-01-09", now).second!!))
        assertNull(VaultLogic.read("A receipt from 2019-03-01", now).second)
    }

    @Test fun remindersOnlyAhead() {
        val r = VaultLogic.reminders(d(2027, 9, 1), now)
        assertEquals(listOf(6, 1), r.map { it.first })
        assertEquals(Triple(2027, 3, 1), ymd(r[0].second))
        assertEquals(listOf(1), VaultLogic.reminders(d(2027, 3, 1), now).map { it.first })
        assertTrue(VaultLogic.reminders(d(2026, 12, 20), now).isEmpty())
    }

    @Test fun travelPackAndWarnings() {
        assertTrue(VaultLogic.travel("Passport", null))
        assertTrue(VaultLogic.travel("Flight booking to Rome", null))
        assertFalse(VaultLogic.travel("Wi-Fi at home", null))
        assertFalse(VaultLogic.travel("Passport", false))
        assertEquals("Expired — renew it before you travel.", VaultLogic.warning("Visa", d(2026, 1, 1), now))
        assertTrue(VaultLogic.warning("Passport", d(2027, 3, 1), now)!!.startsWith("Under 6 months"))
        assertNull(VaultLogic.warning("Passport", d(2029, 3, 1), now))
        assertNull(VaultLogic.warning("Passport", null, now))
    }

    @Test fun namesAndMasks() {
        assertEquals("Tax return", VaultLogic.niceTitle("Tax return", "pdf", "today"))
        assertEquals("PDF · today", VaultLogic.niceTitle("8BD61237-6442-4A1C-9C2B-1D2E3F4A5B6C", "pdf", "today"))
        assertEquals("Video · today", VaultLogic.niceTitle("VID_20261214_093011", "mp4", "today"))
        assertEquals(6, VaultLogic.mask("1234").length)
        assertEquals(14, VaultLogic.mask("a-very-long-wifi-password-indeed").length)
    }

    @Test fun searchFindsNotesButNeverGivesASecretAway() {
        val all = listOf(Triple("Wi-Fi", "hunter2", true), Triple("Door codes", "Garage 4471", false), Triple("Café list", "beans", false))
        fun find(q: String) = VaultLogic.found(all, q, { it.first }) { if (it.third) "" else it.second }.map { it.first }
        org.junit.Assert.assertEquals(listOf("Door codes"), find("garage 4471")); org.junit.Assert.assertEquals(emptyList<String>(), find("hunter")); org.junit.Assert.assertEquals(listOf("Wi-Fi"), find("wi-fi"))
        org.junit.Assert.assertEquals(listOf("Café list"), find("cafe")); org.junit.Assert.assertEquals(3, find("  ").size)
    }
}
