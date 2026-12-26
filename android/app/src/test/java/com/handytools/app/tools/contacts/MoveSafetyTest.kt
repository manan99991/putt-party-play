package com.handytools.app.tools.contacts

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A card is only removed when everything on it is on the other one (the iPhone's rule). */
class MoveSafetyTest {
    private val phone = "vnd.android.cursor.item/phone_v2"; private val mail = "vnd.android.cursor.item/email_v2"; private val note = "vnd.android.cursor.item/note"
    private fun card(vararg p: Pair<String, String>) = p.map { ContactsTransfer.mark(it.first, it.second) }.toSet()
    @Test fun onlyACardThatIsFullyOnTheOtherSideGoes() {
        val there = card(phone to "+1 (312) 555-0100", mail to "priya@work.com")
        assertTrue(ContactsTransfer.covered(card(phone to "312-555-0100", mail to "PRIYA@work.com "), there))
        assertFalse("her second number is only here", ContactsTransfer.covered(card(phone to "3125550100", phone to "3125550177"), there))
        assertFalse("her home email is only here", ContactsTransfer.covered(card(phone to "3125550100", mail to "priya@home.com"), there))
        assertFalse("so is the note", ContactsTransfer.covered(card(phone to "3125550100", note to "Allergic to nuts"), there))
        assertFalse("a short number isn't mistaken for another", ContactsTransfer.covered(card(phone to "911"), card(phone to "912")))
    }
}
