package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Test

/** "Find numbers & emails" on a photo: the whole line is read, so a card in fours and an area code are found. */
class PersonalTextTest {
    private fun hidden(s: String): String { val w = s.split(' '); val h = PersonalText.hits(w); return w.filterIndexed { i, _ -> i in h }.joinToString(" ") }
    @Test fun aCardNumberPrintedInFours() = assertEquals("4111 1111 1111 1111", hidden("Card 4111 1111 1111 1111"))
    @Test fun aPhoneWithItsAreaCode() { assertEquals("(630) 555-0188", hidden("Phone (630) 555-0188")); assertEquals("+1 (312) 555-0147", hidden("+1 (312) 555-0147")) }
    @Test fun anEmailAndAnAccount() { assertEquals("sam.taylor@example.com", hidden("write to sam.taylor@example.com today")); assertEquals("7731-20998", hidden("Account number: 7731-20998")) }
    @Test fun ordinaryNumbersStay() { for (s in listOf("Page 2 of 14", "482 Oak Street", "TOTAL 28.36 4.19", "Sam Taylor", "Room 101")) assertEquals(s, "", hidden(s)) }
}
