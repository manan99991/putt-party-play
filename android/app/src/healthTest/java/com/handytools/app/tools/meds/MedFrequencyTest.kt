package com.handytools.app.tools.meds

import com.handytools.app.tools.TimeOfDay
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.Calendar
import java.util.TimeZone

/** 26 Dec: the iPhone's MedFrequencyTests, same cases — any frequency, month ends, leap years, clock changes, heads-ups,
 *  the name search, and the list link both ways (the iPhone test reads this same payload). */
class MedFrequencyTest {
    private var was: TimeZone? = null
    @Before fun zone() { was = TimeZone.getDefault(); TimeZone.setDefault(TimeZone.getTimeZone("America/Chicago")) }
    @After fun back() { TimeZone.setDefault(was) }

    private fun day(y: Int, mo: Int, d: Int, h: Int = 0, mi: Int = 0) = Calendar.getInstance().apply { clear(); set(y, mo - 1, d, h, mi, 0) }.timeInMillis
    private fun med(p: Pattern, start: Long, hour: Int = 9, every: Int? = null, dayOfMonth: Int? = null, on: Int? = null, off: Int? = null, early: Int? = null) =
        Med(name = "Skyrizi", dose = "1 injection", pattern = p, times = listOf(TimeOfDay(hour, 0)), start = MedLogic.startOfDay(start),
            every = every, dayOfMonth = dayOfMonth, daysOn = on, daysOff = off, earlyDays = early)
    private fun ymd(t: Long) = Calendar.getInstance().apply { timeInMillis = t }.let { "%04d-%02d-%02d %02d:%02d".format(it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1, it.get(Calendar.DAY_OF_MONTH), it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.MINUTE)) }
    private fun next(m: Med, after: Long, n: Int) = MedLogic.next(m, after, n).map(::ymd)

    @Test fun everyThreeMonthsFromChristmas() {
        val m = med(Pattern.EVERY_MONTHS, day(2026, 12, 25), every = 3)
        assertEquals(listOf("2027-03-25 09:00", "2027-06-25 09:00", "2027-09-25 09:00"), next(m, day(2026, 12, 25, 10), 3))
        assertEquals(listOf("2026-12-25 09:00"), next(m, day(2026, 12, 25, 8), 1))
    }
    @Test fun everyThreeMonthsFromThe31stKeepsThe31st() {
        assertEquals(listOf("2027-04-30 09:00", "2027-07-31 09:00", "2027-10-31 09:00", "2028-01-31 09:00", "2028-04-30 09:00"),
            next(med(Pattern.EVERY_MONTHS, day(2027, 1, 31), every = 3), day(2027, 1, 31, 10), 5))
    }
    @Test fun leapAndNonLeapFebruary() {
        assertEquals(listOf("2028-02-29 09:00", "2028-03-31 09:00", "2028-04-30 09:00"), next(med(Pattern.EVERY_MONTHS, day(2028, 1, 31), every = 1), day(2028, 1, 31, 10), 3))
        assertEquals(listOf("2027-02-28 09:00", "2027-03-30 09:00"), next(med(Pattern.EVERY_MONTHS, day(2027, 1, 30), every = 1), day(2027, 1, 30, 10), 2))
        assertEquals(listOf("2029-02-28 09:00", "2030-02-28 09:00"), next(med(Pattern.EVERY_MONTHS, day(2028, 2, 29), every = 12), day(2028, 2, 29, 10), 2))
    }
    @Test fun sameDateEachMonth() {
        assertEquals(listOf("2027-01-31 09:00", "2027-02-28 09:00", "2027-03-31 09:00", "2027-04-30 09:00"), next(med(Pattern.MONTH_DAY, day(2027, 1, 1), dayOfMonth = 31), day(2027, 1, 1), 4))
        assertEquals(listOf("2028-02-29 09:00", "2028-03-30 09:00"), next(med(Pattern.MONTH_DAY, day(2028, 2, 1), dayOfMonth = 30), day(2028, 2, 1), 2))
    }
    @Test fun everyEightWeeksAcrossTheClockChange() {
        val got = MedLogic.next(med(Pattern.EVERY_WEEKS, day(2027, 1, 17), every = 8), day(2027, 1, 16), 7)
        assertEquals(listOf("2027-01-17 09:00", "2027-03-14 09:00", "2027-05-09 09:00", "2027-07-04 09:00", "2027-08-29 09:00", "2027-10-24 09:00", "2027-12-19 09:00"), got.map(::ymd))
        got.zipWithNext().forEach { (a, b) -> assertEquals(56, MedLogic.daysBetween(a, b)) }
    }
    @Test fun otherTimeZones() {
        for (z in listOf("Asia/Kolkata", "Europe/London", "Australia/Sydney", "Pacific/Auckland")) {
            TimeZone.setDefault(TimeZone.getTimeZone(z))
            assertEquals(z, listOf("2027-04-30 09:00", "2027-07-31 09:00"), next(med(Pattern.EVERY_MONTHS, day(2027, 1, 31), every = 3), day(2027, 1, 31, 10), 2))
        }
    }
    @Test fun cyclesAndEveryFewDays() {
        val m = med(Pattern.CYCLE, day(2027, 3, 1), on = 21, off = 7)
        fun due(k: Int) = MedLogic.isDue(m, day(2027, 3, 1, 12) + k * MedLogic.DAY)
        assertTrue(due(0)); assertTrue(due(20)); assertFalse(due(21)); assertFalse(due(27)); assertTrue(due(28))
        assertEquals(listOf("2027-11-05 09:00", "2027-11-07 09:00", "2027-11-09 09:00"), next(med(Pattern.EVERY_DAYS, day(2027, 11, 5), every = 2), day(2027, 11, 5), 3))
    }
    @Test fun justOnce() {
        val m = med(Pattern.ONCE, day(2027, 2, 10), hour = 14)
        assertEquals(listOf("2027-02-10 14:00"), next(m, day(2027, 1, 1), 3))
        assertTrue(MedLogic.upcoming(listOf(m), day(2027, 2, 11)).isEmpty())
    }
    @Test fun farDosesAreArmedWithHeadsUps() {
        val m = med(Pattern.EVERY_MONTHS, day(2026, 12, 25), every = 3, early = 2)
        val now = day(2026, 12, 26, 10)
        assertEquals(listOf("2027-03-25 09:00", "2027-06-25 09:00", "2027-09-25 09:00"), MedLogic.upcoming(listOf(m), now).map { ymd(it.second) })
        val soon = MedLogic.headsUps(listOf(m), now)
        assertEquals(listOf("2027-03-23 09:00", "2027-06-23 09:00", "2027-09-23 09:00"), soon.map { ymd(it.second) })
        assertEquals("Skyrizi in 2 days", MedLogic.earlyTitle(m, 2))
        assertTrue(MedLogic.headsUps(listOf(m.copy(pattern = Pattern.DAILY)), now).isEmpty())
    }
    @Test fun previewAndPills() {
        val m = med(Pattern.EVERY_MONTHS, day(2026, 12, 25), every = 3)
        val line = MedLogic.preview(m, day(2026, 12, 26, 10), false)!!
        assertEquals("Next: Mar 25, 2027 at 9:00 AM", line)
        assertEquals("then Jun 25, 2027 · Sep 25, 2027", MedLogic.previewThen(m, day(2026, 12, 26, 10)))
        assertEquals("then Jun 25 · Sep 25", MedLogic.previewThen(m, day(2027, 1, 2, 10)))
        assertNull(MedLogic.preview(m.copy(end = day(2027, 1, 1)), day(2026, 12, 26, 10), false))
        assertEquals(365.0, MedLogic.daysLeft(m.copy(supply = 4, perDose = 1))!!.toDouble(), 3.0)
    }
    @Test fun caregiverLines() {
        val m = med(Pattern.EVERY_MONTHS, day(2026, 12, 25), every = 3)
        assertEquals(listOf("Took Skyrizi Dec 25, next due Mar 25."), MedLogic.medLines(listOf(m), { day(2026, 12, 25, 9) }, day(2026, 12, 26, 10)))
    }
    @Test fun calendarRule() {
        assertEquals("FREQ=MONTHLY;INTERVAL=3;BYMONTHDAY=25", MedCalendar.rule(med(Pattern.EVERY_MONTHS, day(2026, 12, 25), every = 3)))
        assertEquals("FREQ=MONTHLY;INTERVAL=3;BYMONTHDAY=-1", MedCalendar.rule(med(Pattern.EVERY_MONTHS, day(2027, 1, 31), every = 3)))
        assertNull(MedCalendar.rule(med(Pattern.CYCLE, day(2027, 1, 1), on = 21, off = 7)))
    }

    // name search: the same file the phone carries
    private val names by lazy { MedNames.parse(File("src/main/assets/med-names.json").readText()) }
    private fun top(q: String) = MedNames.search(q, names).firstOrNull()?.n
    @Test fun suggestionsAndTypos() {
        assertTrue(names.size > 1000)
        assertEquals(listOf("risankizumab"), MedNames.entry("skyrizi", names)?.other)
        for ((q, want) in listOf("sky" to "Skyrizi", "risank" to "risankizumab", "metf" to "metformin", "lipi" to "Lipitor", "ozem" to "Ozempic",
                "skyrizzi" to "Skyrizi", "skirizi" to "Skyrizi", "metfromin" to "metformin", "lisinipril" to "lisinopril", "humra" to "Humira", "atorvastatn" to "atorvastatin"))
            assertEquals(q, want, top(q))
        assertTrue(MedNames.search("glargine", names).any { it.n == "insulin glargine" })
        assertTrue(MedNames.search("s", names).isEmpty()); assertTrue(MedNames.search("qqqqzz", names).isEmpty())
    }
    @Test fun doseUnits() {
        assertEquals("injection", MedNames.unitForForm("auto-injector")); assertEquals("puff", MedNames.unitForForm("inhaler"))
        assertEquals("mL", MedNames.unitForForm("oral solution")); assertEquals("units", MedNames.unitForForm("insulin pen"))
        assertEquals("puff", MedNames.splitDose("2 puffs")?.second); assertNull(MedNames.splitDose("half in the morning"))
        assertEquals("2 puffs", MedNames.dose("2", "puff")); assertEquals("1 injection", MedNames.dose("1", "injection")); assertEquals("2 patches", MedNames.dose("2", "patch"))
    }

    // the list link, both ways, and the iPhone's own format
    @Test fun linkBothWays() {
        val a = med(Pattern.EVERY_MONTHS, day(2026, 12, 25), every = 3, early = 2).copy(strength = "150 mg/mL")
        val b = Med(name = "Metformin", dose = "1 tablet", note = "with food", start = day(2026, 12, 1))
        val link = MedCodec.shareLink(listOf(a, b))
        assertTrue(link.startsWith("https://manan99991.github.io/tenzy/m.html#")); assertFalse(link.substringAfter("#").any { it in "+/=?" })
        val back = MedCodec.imported("Your reminders:\n" + link + "\nthanks")!!
        assertEquals(listOf("Skyrizi", "Metformin"), back.map { it.name }); assertEquals(Pattern.EVERY_MONTHS, back[0].pattern); assertEquals(3, back[0].every)
        assertEquals(2, back[0].earlyDays); assertEquals("150 mg/mL", back[0].strength); assertFalse(back[0].id == a.id)
        assertNotNull(MedCodec.imported("tenzy://meds?d=" + link.substringAfter("#")))
        assertNull(MedCodec.imported("https://manan99991.github.io/tenzy/m.html#nonsense"))
    }
    @Test fun aListMadeOnAnIPhoneOpensHere() {
        val got = MedCodec.imported("tenzy://meds?d=W3siaWQiOiI2Rjk2MTlGRi04Qjg2LUQwMTEtQjQyRC0wMEMwNEZDOTY0RkYiLCJuYW1lIjoiU2t5cml6aSIsImRvc2UiOiIxIGluamVjdGlvbiIsIm5vdGUiOiIiLCJwYXR0ZXJuIjoiZXZlcnlNb250aHMiLCJldmVyeSI6MywidGltZXMiOlt7ImhvdXIiOjksIm1pbnV0ZSI6MH1dLCJ3ZWVrZGF5cyI6WzJdLCJldmVyeUhvdXJzIjo4LCJmaXJzdEhvdXIiOjgsImxhc3RIb3VyIjoyMiwic3RhcnQiOjc4ODkxODQwMCwiZm9sbG93VXBOb3RlIjoiUmVmaWxsIG9yIGNoZWNrIGluIHdpdGggeW91ciBkb2N0b3IiLCJwYXVzZWQiOmZhbHNlfSx7ImlkIjoiNkY5NjE5RkYtOEI4Ni1EMDExLUI0MkQtMDBDMDRGQzk2NEZFIiwibmFtZSI6Ik1ldGZvcm1pbiIsImRvc2UiOiIxIHRhYmxldCIsIm5vdGUiOiJ3aXRoIGZvb2QiLCJwYXR0ZXJuIjoiZGFpbHkiLCJ0aW1lcyI6W3siaG91ciI6OCwibWludXRlIjowfV0sIndlZWtkYXlzIjpbMl0sImV2ZXJ5SG91cnMiOjgsImZpcnN0SG91ciI6OCwibGFzdEhvdXIiOjIyLCJzdGFydCI6Nzg4OTE4NDAwLCJmb2xsb3dVcE5vdGUiOiJ4IiwicGF1c2VkIjpmYWxzZX1d")!!
        assertEquals(listOf("Skyrizi", "Metformin"), got.map { it.name }); assertEquals(3, got[0].every); assertEquals("with food", got[1].note)
        assertEquals(listOf("2027-03-25 09:00"), next(got[0].copy(start = MedLogic.startOfDay(day(2026, 12, 25))), day(2026, 12, 26), 1))
    }
}
