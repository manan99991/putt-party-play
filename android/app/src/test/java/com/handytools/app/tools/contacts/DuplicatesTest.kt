package com.handytools.app.tools.contacts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicatesTest {
    private var next = 0L
    private fun who(name: String, vararg numbers: String, emails: List<String> = emptyList()) = ContactRec(++next, mutableListOf(next), name, numbers.toMutableSet(), emails.toMutableSet())
    private fun names(vararg all: ContactRec) = ContactsEngine.duplicates(all.toList()).map { g -> g.map { it.name }.toSet() }

    @Test fun aFamilyOnOneLandlineStaysSeparatePeople() {
        assertTrue(names(who("Ana Rivera", "415 555 0100"), who("Luis Rivera", "(415) 555-0100"), who("Mia Rivera", "+1 415 555 0100")).isEmpty())
        assertTrue("a shared office line too", names(who("Joe Park", "4155550100"), who("Dana Cole", "4155550100")).isEmpty())
        assertTrue("the house itself isn't a person's duplicate", names(who("Rivera", "4155550100"), who("Ana Rivera", "4155550100")).isEmpty())
    }

    @Test fun theSamePersonOnThatLandlineIsStillFound() {
        assertEquals(listOf(setOf("Ana Rivera", "Ana")), names(who("Ana Rivera", "4155550100"), who("Luis Rivera", "4155550100"), who("Ana", "4155550100")))
        assertEquals(listOf(setOf("Sam Lee", "Samuel Lee")), names(who("Sam Lee", "4155550101"), who("Samuel Lee", "4155550101")))
    }

    @Test fun aNumberWithNoNameJoinsOnlyWhenOnePersonHasIt() {
        assertEquals(1, names(who("Ana Rivera", "4155550100"), who("", "4155550100")).size)
        assertTrue(names(who("Ana Rivera", "4155550100"), who("Luis Rivera", "4155550100"), who("", "4155550100")).isEmpty())
    }

    @Test fun mergeAllOnlyTakesTheSureOnes() {
        assertTrue(ContactsEngine.sure(listOf(who("Ana Rivera", "4155550100"), who("ana rivera", "+14155550100"))))
        assertTrue("nothing disagrees", ContactsEngine.sure(listOf(who("Ana Rivera", "4155550100"), who("Ana Rivera"))))
        assertTrue(ContactsEngine.sure(listOf(who("Ana Rivera", "4155550100", emails = listOf("a@x.example")), who("Ana Rivera", "4155550199", emails = listOf("A@x.example")))))
        assertFalse("two people called John Smith", ContactsEngine.sure(listOf(who("John Smith", "4155550100"), who("John Smith", "2125550199"))))
    }
}
