package com.handytools.app.tools.autoruns

import com.handytools.app.tools.autoruns.PaperFinds.Receipt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A receipt waits until it's added or skipped, however many days that takes, and then never comes back. */
class ReceiptsWaitingTest {
    private val day = 86_400_000L
    private val now = 1_798_000_000_000L
    private fun r(photo: String, shop: String = "Hotel", total: String = "100.45", at: Long = now, dated: Boolean = true, looks: Long = 0L, tax: String = "") = Receipt(photo, shop, total, if (dated) at else null, tax, dated = dated, looks = looks, taken = at)

    @Test fun itWaitsForDaysAndIsStillThere() {
        var s = ReceiptsWaiting.State().started(now).offered(r("a"))
        s = ReceiptsWaiting.fromJson(ReceiptsWaiting.toJson(s))
        assertEquals("nine days later it still waits", listOf("a"), s.waiting.map { it.photo })
        assertEquals("and the look still starts a week before the first one", now - 7 * day, s.window(now + 9 * day).first)
        assertEquals("a month back at most", now + 60 * day - 31 * day, s.window(now + 60 * day).first)
    }
    @Test fun addedOrSkippedNeverComesBack() {
        var s = ReceiptsWaiting.State().offered(r("a", looks = 0xF0F0F0F0L)).offered(r("b", "Cafe", "9.00"))
        s = s.dealt(listOf(s.waiting[0]))
        assertEquals(listOf("b"), s.waiting.map { it.photo })
        assertEquals("the same photo", s, s.offered(r("a")))
        assertEquals("another copy of the picture, read differently", s, s.offered(r("c", "Shop", looks = 0xF0F0F0F1L)))
        s = s.putBack(r("a", looks = 0xF0F0F0F0L)); assertEquals("a slip can be undone", listOf("b", "a"), s.waiting.map { it.photo }); assertFalse(s.knows(r("a")))
    }
    @Test fun oneReceiptPhotographedTwiceWaitsOnceAndTheBetterReadingStays() {
        val s = ReceiptsWaiting.State().offered(r("a", "", dated = false)).offered(r("b", "Hotel"))
        assertEquals(1, s.waiting.size); assertEquals("Hotel", s.waiting[0].merchant)
        assertEquals("a worse reading doesn't replace it", s, s.offered(r("c", "", dated = false)))
        val two = ReceiptsWaiting.State().offered(r("a", "Cafe", "4.50", now, dated = false)).offered(r("b", "Cafe", "4.50", now + day, dated = false))
        assertEquals("undated coffees on two days are two", 2, two.waiting.size)
    }
    @Test fun everythingSurvivesBeingSaved() {
        val s = ReceiptsWaiting.State(listOf(r("a", "Café \"Ü\"", tax = "8.00", looks = Long.MIN_VALUE + 5).copy(taxOdd = true, saved = 9L), r("b").copy(dateMs = null)), setOf("x"), listOf(ReceiptsWaiting.Look(-3L, "1.00")), setOf("p", "q"), 77L)
        assertEquals(s, ReceiptsWaiting.fromJson(ReceiptsWaiting.toJson(s)))
        assertTrue(ReceiptsWaiting.State().looked(listOf("p")).read.contains("p"))
    }
    @Test fun noAutorunSaysTodayAboutWhatMayBeOlder() {
        val said = Autoruns.available.flatMap { listOf(it.title, Autoruns.line(it)) }.filter { Regex("\\btoday|24 hours", RegexOption.IGNORE_CASE).containsMatchIn(it) }
        assertEquals(emptyList<String>(), said)
    }
}
