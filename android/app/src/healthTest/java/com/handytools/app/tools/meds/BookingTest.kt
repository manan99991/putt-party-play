package com.handytools.app.tools.meds

import com.handytools.app.tools.TimeOfDay
import com.handytools.app.tools.autoruns.Autoruns
import com.handytools.app.tools.notice.Booking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** 25 Dec: "How was your day" and "Get ready for sleep" were on and didn't come. Everything switched on at once — 30 medicines, follow-ups,
 *  every autorun — must still leave the diary and the bedtime nudge their place on the phone's alarm list, and they're booked first. */
class BookingTest {
    private val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 25, 9, 30, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    private val start = MedLogic.startOfDay(now) - 30 * MedLogic.DAY

    /** 30 medicines, each the busiest way there is: every hour from 6 to 23, every day, plus weekly and twice-daily ones. */
    private val thirty: List<Med> = (1..30).map { i ->
        when (i % 3) {
            0 -> Med(id = "m$i", name = "Medicine $i", pattern = Pattern.EVERY_HOURS, everyHours = 1, firstHour = 6, lastHour = 23, start = start)
            1 -> Med(id = "m$i", name = "Medicine $i", times = (6..23).map { TimeOfDay(it, 15) }, start = start)
            else -> Med(id = "m$i", name = "Medicine $i", times = listOf(TimeOfDay(8, 0), TimeOfDay(20, 0)), start = start)
        }
    }

    /** What the medicines would ask for, as MedAlarms.sync builds it (each is set twice on the phone). */
    private fun asked(followUp: Int = 30): List<MedLogic.Alarm> =
        MedLogic.upcoming(thirty, now).map { (m, at) -> MedLogic.Alarm(MedAlarms.ACTION_DOSE, m.id, at, at) } +
            MedLogic.followUps(thirty, { _, _ -> false }, followUp, now).map { (m, dose, at) -> MedLogic.Alarm(MedAlarms.ACTION_FOLLOW, m.id, dose, at) }

    @Test fun theDiaryAndBedtimeAreBookedFirst() {
        assertEquals(listOf("diary", "diary-month", "bedtime"), Booking.FIRST)
    }

    @Test fun everythingOnStillLeavesThemRoom() {
        val booked = Booking.fit(asked(), Booking.MEDICINES, due = { it.due }, of = { it.med })
        val medicines = booked.size * 2
        val daily = Booking.FIRST.size * 2            // each with its twin
        val autoruns = Autoruns.available.size * 2    // twice a day at most
        assertTrue("medicines take $medicines of ${Booking.MEDICINES}", medicines <= Booking.MEDICINES)
        assertTrue("all of it: ${medicines + daily + autoruns}", medicines + daily + autoruns <= Booking.LIMIT - 100)   // and 100 left for tool reminders, bills, watches…
        assertEquals("every medicine has its next dose booked", thirty.map { it.id }.toSet(), booked.map { it.med }.toSet())
    }

    /** However many there are, the medicines never take the places of the others, and the soonest of each medicine stays. */
    @Test fun tooManyAreCutToTheirShareSoonestFirst() {
        val many = (1..30).flatMap { i -> (0 until 40).map { n -> MedLogic.Alarm(MedAlarms.ACTION_DOSE, "m$i", now + (n * 30 + i) * 60_000L, now + (n * 30 + i) * 60_000L) } }
        val booked = Booking.fit(many, Booking.MEDICINES, due = { it.due }, of = { it.med })
        assertEquals(Booking.MEDICINES / 2, booked.size)
        assertEquals((1..30).map { "m$it" }.toSet(), booked.map { it.med }.toSet())
        many.groupBy { it.med }.forEach { (m, l) -> assertTrue("next of $m", l.minBy { it.due } in booked) }
        assertEquals("in time order", booked.sortedBy { it.due }, booked)
        assertEquals("within the share, nothing is left out", asked().toSet(), Booking.fit(asked(), Booking.MEDICINES, due = { it.due }, of = { it.med }).toSet())
    }

    /** The twin rings too: one notification, not two; the next evening's comes. */
    @Test fun aTwinIsNeverASecondNotification() {
        assertTrue(Booking.fresh(0L, now))
        assertFalse(Booking.fresh(now - 60_000L, now))
        assertTrue(Booking.fresh(now - 23 * 60 * 60_000L, now))
        assertTrue("a clock set back never silences it", Booking.fresh(now + 60 * 60_000L, now))
    }
}
