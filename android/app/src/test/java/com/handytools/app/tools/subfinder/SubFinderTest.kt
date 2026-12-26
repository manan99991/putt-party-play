package com.handytools.app.tools.subfinder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The iPhone's SubFinderTests, on statement lines as banks print them. */
class SubFinderTest {
    private val now = LocalDate.of(2026, 12, 11)
    private val statement = """
        12/03 NETFLIX.COM 866-579-7172 CA ${'$'}15.49
        12/01 LA FITNESS RECURRING 39.99
        11/28 APPLE.COM/BILL 866-712-7753 CA 2.99
        11/20 SHELL OIL 57442 48.20
        11/18 Spotify USA -11.99
        11/14 TRADER JOES #552 62.18
        11/01 LA FITNESS RECURRING 39.99
        11/03 NETFLIX.COM 866-579-7172 CA ${'$'}15.49
        10/30 Payment Thank You -1,250.00
    """.trimIndent()

    @Test fun amountsReadTheWayStatementsPrintThem() {
        assertEquals("a phone number isn't money", listOf(15.49), SubFinder.amounts("NETFLIX.COM 866-579-7172 CA \$15.49"))
        assertEquals(listOf(11.99), SubFinder.amounts("Spotify USA -11.99"))
        assertEquals(listOf(48.20), SubFinder.amounts("Shell 48,20 €"))
        assertEquals(listOf(1250.00), SubFinder.amounts("Payment 1,250.00"))
    }
    @Test fun knownServicesAndRepeatChargesAreFound() {
        val names = SubFinder.find(statement, now).map { it.name }.toSet()
        assertTrue(names.contains("Netflix")); assertTrue(names.contains("Spotify"))
        assertTrue(names.any { it.startsWith("Apple") })
        assertTrue("same merchant, same amount, two dates: $names", names.contains("La Fitness"))
        assertFalse("one-off shopping isn't a subscription", names.any { it.contains("Shell") || it.contains("Trader") })
        assertFalse("a card payment isn't a subscription", names.any { it.contains("Thank") })
    }
    @Test fun netflixIsCountedOnceWithItsLatestCharge() {
        val n = SubFinder.find(statement, now).first { it.name == "Netflix" }
        assertEquals(2, n.times); assertEquals(15.49, n.amount, 0.001)
        assertEquals(12, n.lastCharged!!.monthValue); assertEquals(185.88, n.perYear, 0.01)
        assertEquals(LocalDate.of(2027, 1, 3), n.next())
    }
    @Test fun appStoreSubscriptionsOpenTheStoresOwnPage() {
        val subs = SubFinder.find(statement, now)
        assertTrue(SubFinder.howToCancel(subs.first { it.name.startsWith("Apple") }).contains("apps.apple.com"))
        assertTrue(SubFinder.howToCancel(subs.first { it.name == "Spotify" }).contains("cancel"))
        val g = SubFinder.find("12/02 GOOGLE *YouTube Music 10.99\n11/02 GOOGLE *Calm 14.99", now)
        assertTrue(g.any { SubFinder.howToCancel(it).contains("play.google.com") })
    }
    @Test fun amountOnTheNextLine() {
        assertEquals(11.99, SubFinder.find("Dec 2  SPOTIFY P2A9C\n\$11.99\nDec 5 COFFEE 4.50", now).first { it.name == "Spotify" }.amount, 0.001)
    }
    @Test fun statementDatesNeverLandInTheFuture() {
        assertEquals(LocalDate.of(2026, 12, 3), SubFinder.date("12/03 NETFLIX", now))
        assertEquals(LocalDate.of(2025, 12, 20), SubFinder.date("DEC 20 HULU", now))
        assertEquals(LocalDate.of(2026, 11, 5), SubFinder.date("2026-11-05 Spotify", now))
    }

    @Test fun aChargeComingUpSoonIsStillRemindedOf() {
        val next = java.time.LocalDate.of(2026, 12, 25); fun at(d: Int, h: Int) = java.time.LocalDateTime.of(2026, 12, d, h, 0)
        org.junit.Assert.assertEquals(at(23, 9) to 2, SubFinder.reminder(next, at(20, 12))); org.junit.Assert.assertEquals("two days before has passed", at(24, 9) to 1, SubFinder.reminder(next, at(23, 10)))
        org.junit.Assert.assertEquals(at(25, 9) to 0, SubFinder.reminder(next, at(24, 10))); org.junit.Assert.assertEquals(at(25, 11) to 0, SubFinder.reminder(next, at(25, 10)))
        org.junit.Assert.assertNull("no time left", SubFinder.reminder(next, java.time.LocalDateTime.of(2026, 12, 25, 23, 30)))
    }
}
