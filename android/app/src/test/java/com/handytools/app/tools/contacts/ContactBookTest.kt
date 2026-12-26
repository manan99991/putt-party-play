package com.handytools.app.tools.contacts

import com.handytools.app.tools.contacts.ContactBook.Birthday
import com.handytools.app.tools.contacts.ContactBook.Filter
import com.handytools.app.tools.contacts.ContactBook.Labeled
import com.handytools.app.tools.contacts.ContactBook.Person
import com.handytools.app.tools.contacts.ContactBook.Tag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The Contacts tool's finders, search, spreadsheet, birthdays and fixes (the iPhone's ContactBook tests, on Android). */
class ContactBookTest {
    private val ann = Person("1", "Ann", "Lee", phones = listOf(Labeled("Mobile", "07700 900123")), emails = listOf(Labeled("Home", "ann@example.com")),
        birthday = Birthday(3, 14, 1996), company = "Acme")
    private val bob = Person("2", "Bob", "", phones = listOf(Labeled("Work", "+1 555 123 4567")))
    private val cat = Person("3", "", "", emails = listOf(Labeled("Other", "cat@example.com")))
    private val dan = Person("4", "Dan", "Ray", addresses = listOf(Labeled("Home", "1 High St\nTown")), socials = listOf(Labeled("Facebook", "dan.r")))
    private val all = listOf(ann, bob, cat, dan)

    @Test fun everyFilterFindsTheRightPeopleAndPairsAreOpposites() {
        fun who(f: Filter, tags: Map<String, Set<Tag>> = emptyMap()) = all.filter { ContactBook.passes(it, f, tags[it.id] ?: emptySet()) }.map { it.id }
        assertEquals(listOf("3", "4"), who(Filter.NO_PHONE))
        assertEquals(listOf("1", "2"), who(Filter.HAS_PHONE))
        assertEquals(listOf("3"), who(Filter.EMAIL_ONLY))
        assertEquals(listOf("2"), who(Filter.PHONE_ONLY))
        assertEquals(listOf("1"), who(Filter.MOBILE))
        assertEquals(listOf("1", "2"), who(Filter.WORK))
        assertEquals(listOf("1", "4"), who(Filter.HOME))
        assertEquals(listOf("4"), who(Filter.SOCIAL))
        assertEquals(listOf("1"), who(Filter.BIRTHDAY))
        assertEquals(listOf("2"), who(Filter.FAVORITE, mapOf("2" to setOf(Tag.FAVORITE))))
        // Every pair splits everyone in two.
        for ((a, b) in Filter.pairs.filter { it.first != Filter.EMAIL_ONLY }) {
            assertEquals("$a/$b", all.size, who(a).size + who(b).size)
            assertEquals(b, a.opposite); assertEquals(a, b.opposite)
        }
        assertNull(Filter.WORK.opposite)
        val counts = ContactBook.counts(all, emptyMap())
        assertEquals(2, counts[Filter.NO_PHONE]); assertEquals(Filter.values().size, counts.size)
    }

    @Test fun searchFindsNamesCompaniesEmailsAndNumberDigits() {
        assertTrue(ContactBook.matches(ann, "acme"))
        assertTrue(ContactBook.matches(ann, "ann lee"))
        assertTrue(ContactBook.matches(ann, "900 123"))
        assertTrue(ContactBook.matches(bob, "5551234"))
        assertFalse(ContactBook.matches(bob, "ann"))
        assertTrue(ContactBook.matches(dan, "dan.r"))
        assertEquals("A–Z by last name", listOf("1", "4"), ContactBook.filtered(all, "", setOf(Filter.HOME), null, null, emptyMap()).map { it.id })
        assertEquals("cat@example.com", cat.name)
        assertEquals("AL", ann.initials)
    }

    @Test fun theSpreadsheetHasOneRowEachAndQuotesCommas() {
        val csv = ContactBook.csv(listOf(ann, dan), mapOf("1" to setOf(Tag.IMPORTANT)))
        val rows = csv.trimEnd().split("\r\n")
        assertEquals(3, rows.size)
        assertEquals(ContactBook.csvHeader.joinToString(","), rows[0])
        assertTrue(rows[1].startsWith("Ann Lee,Ann,Lee,Acme,,07700 900123,,,,ann@example.com,,1996-03-14,,Important,"))
        assertTrue("an address with a comma is quoted", rows[2].contains("\"1 High St, Town\""))
        assertEquals("\"a \"\"b\"\"\"", ContactBook.csvCell("a \"b\""))
    }

    @Test fun birthdaysComeRoundAndMilestonesAreNamed() {
        val today = LocalDate.of(2026, 3, 13)
        assertEquals(LocalDate.of(2026, 3, 14), ContactBook.nextBirthday(Birthday(3, 14), today))
        assertEquals(LocalDate.of(2027, 1, 2), ContactBook.nextBirthday(Birthday(1, 2), today))
        assertEquals(LocalDate.of(2028, 2, 29), ContactBook.nextBirthday(Birthday(2, 29), today))
        assertEquals(LocalDate.of(2026, 3, 13), ContactBook.nextBirthday(Birthday(3, 13), today))
        val milestone = ann.copy(birthday = Birthday(3, 14, 1996))
        assertTrue(ContactBook.birthdayWish(milestone, LocalDate.of(2026, 3, 14)).startsWith("Happy 30th birthday, Ann!"))
        assertTrue(ContactBook.birthdayWish(milestone.copy(birthday = Birthday(3, 14, 1999)), LocalDate.of(2026, 3, 14)).startsWith("Happy birthday, Ann!"))
        assertEquals(listOf("1st", "2nd", "3rd", "11th", "12th", "21st", "112th"), listOf(1, 2, 3, 11, 12, 21, 112).map { ContactBook.ordinal(it) })
        assertEquals("Ann Lee's birthday is tomorrow — turning 30", ContactBook.birthdayMessage(ann, LocalDate.of(2026, 3, 14)).first)
        assertEquals(listOf("1"), ContactBook.upcoming(all, today).map { it.first.id })
        assertEquals(Birthday(3, 14, 1996), ContactBook.parseBirthday("1996-03-14"))
        assertEquals(Birthday(12, 25), ContactBook.parseBirthday("--12-25"))
        assertEquals(Birthday(12, 25), ContactBook.parseBirthday("--1225"))
        assertNull(ContactBook.parseBirthday("not a date"))
        assertNull(ContactBook.parseBirthday("2020-02-30"))
    }

    @Test fun aCountryCodeIsAddedOnlyWhereItsMissing() {
        assertEquals("+44 7700 900123", ContactBook.withCountryCode("07700 900123", "+44"))
        assertNull(ContactBook.withCountryCode("+1 555 123 4567", "44"))
        assertNull(ContactBook.withCountryCode("0044 7700 900123", "44"))
        assertNull("too short to be a phone number", ContactBook.withCountryCode("123", "44"))
        assertEquals("+1 555 123 4567", ContactBook.withCountryCode("1 555 123 4567", "+1"))
        assertEquals("+91 98765 43210", ContactBook.withCountryCode("98765 43210", "91"))
        assertEquals("+44", ContactBook.callingCode("gb"))
    }

    @Test fun aPlannedVisitLeavesInTimeAndTheAlertSaysWhoAndWhere() {
        val p = ContactBook.Person("1", "Ravi", "Mehta", phones = listOf(ContactBook.Labeled("Mobile", "+1 630 555 0100")),
            addresses = listOf(ContactBook.Labeled("Home", "12 Oak St\nNaperville IL")))
        val start = java.time.LocalDateTime.of(2026, 12, 15, 18, 0)
        // Leave: the start less the drive less ten minutes to park.
        assertEquals(java.time.LocalDateTime.of(2026, 12, 15, 17, 25), ContactBook.leaveBy(start, 25))
        assertNull(ContactBook.leaveBy(start, null)); assertNull(ContactBook.leaveBy(start, 0))
        val fmt = { t: java.time.LocalDateTime -> "%d:%02d".format(t.hour, t.minute) }
        val call = ContactBook.planMessage(p, ContactBook.PlanKind.CALL, start, null, "ask about the results", false, fmt)
        assertEquals("Time to call Ravi Mehta", call.first); assertEquals("ask about the results · Number: +1 630 555 0100", call.second)
        val go = ContactBook.planMessage(p, ContactBook.PlanKind.VISIT, start, 25, "", true, fmt)
        assertEquals("Leave now for Ravi Mehta — 25 min drive", go.first)
        assertEquals("You're due at 18:00. 12 Oak St, Naperville IL · +1 630 555 0100", go.second)
        assertEquals("Meeting with Ravi Mehta at 18:00", ContactBook.planMessage(p, ContactBook.PlanKind.MEETING, start, 25, "", false, fmt).first)
        // The drive estimate: winding roads at town speeds, never zero.
        assertEquals(3, ContactBook.driveMinutes(0.0))
        assertEquals(26, ContactBook.driveMinutes(10.0))
    }
}
