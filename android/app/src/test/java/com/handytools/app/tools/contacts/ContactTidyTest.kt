package com.handytools.app.tools.contacts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The iPhone's WowEverydayTests for Contacts, on Android: what Tidy finds, and the card a merge makes. */
class ContactTidyTest {
    private fun fix(c: ContactTidy.Card) = ContactTidy.fixes(c, "US").map { "${it.kind.name.lowercase()}: ${it.now}" }

    @Test fun namesNumbersAndAddressesAreTidied() {
        assertEquals(listOf("name: Mary-Anne O'Brien"), fix(ContactTidy.Card(given = "MARY-ANNE", family = "O'BRIEN")))
        assertEquals(listOf("name: Jan van der Berg"), fix(ContactTidy.Card(given = "jan", family = "van der berg")))
        assertEquals("Ronald McDonald III", ContactTidy.nice("RONALD MCDONALD III"))
        assertEquals(listOf("name: John Smith"), fix(ContactTidy.Card(given = "Smith, John")))
        assertEquals("a company isn't a person", emptyList<String>(), fix(ContactTidy.Card(given = "Acme, Inc")))
        assertEquals(emptyList<String>(), fix(ContactTidy.Card(given = "AJ")))
        assertEquals(emptyList<String>(), fix(ContactTidy.Card(given = "李", family = "小龍")))
        assertEquals(listOf("email: ana.ruiz@gmail.com"), fix(ContactTidy.Card(given = "Ana", family = "Ruiz", emails = listOf("ana.ruiz@gmial.com", "ana@work.org"))))
        assertEquals(listOf("name: John Smith"), fix(ContactTidy.Card(emails = listOf("john.smith@example.com"))))
        assertEquals(emptyList<String>(), fix(ContactTidy.Card(emails = listOf("info@example.com"))))
        assertEquals(listOf("number: +1 630 555 0100"), fix(ContactTidy.Card(given = "Ana", numbers = listOf("(630) 555-0100", "+1 630 555 0100"))))
        assertEquals("the country code is offered", 1, fix(ContactTidy.Card(given = "Ana", numbers = listOf("(630) 555-0100"))).size)
        assertEquals(emptyList<String>(), fix(ContactTidy.Card(given = "Bank", numbers = listOf("22000", "+44 20 7946 0000"))))
        assertFalse(ContactTidy.same("630 555 0100", "630 555 0100,4")); assertFalse(ContactTidy.same("630 555 0100", "312 555 0100")); assertTrue(ContactTidy.same("07700 900123", "+44 7700 900123"))
    }

    @Test fun countryCodesStartUnticked() {
        val f = ContactTidy.fixes(ContactTidy.Card("1", given = "WOWTEST", family = "MCGREGOR", numbers = listOf("630-555-0177")), "US")
        assertEquals(setOf(ContactTidy.Kind.NAME, ContactTidy.Kind.CODE), f.map { it.kind }.toSet())
        assertEquals(setOf("1-name-0"), ContactTidy.ticked(f))
        val both = ContactTidy.merged(f, ContactTidy.Card("1", given = "WOWTEST", family = "MCGREGOR", numbers = listOf("630-555-0177")))
        assertEquals("McGregor", both.family); assertTrue(both.numbers[0].startsWith("+1"))
    }

    @Test fun theMergedCardIsShownAsItWillBe() {
        val a = ContactBook.Person("1", "JOHN", "SMITH", phones = listOf(ContactBook.Labeled("Mobile", "630-555-0100")), emails = listOf(ContactBook.Labeled("Home", "John@example.com")))
        val b = ContactBook.Person("2", "John", "Smith", company = "Acme", phones = listOf(ContactBook.Labeled("Work", "+1 (630) 555-0100"), ContactBook.Labeled("Work", "312-555-0111")), emails = listOf(ContactBook.Labeled("Work", "john@example.com")))
        val j = MergeLook.joined(listOf(a, b))
        assertEquals(listOf("John Smith", "JOHN SMITH"), j.names)
        assertEquals("Acme", j.company)
        assertEquals(listOf("☎︎ +1 (630) 555-0100", "☎︎ 312-555-0111", "✉︎ John@example.com"), j.lines)
    }
}
