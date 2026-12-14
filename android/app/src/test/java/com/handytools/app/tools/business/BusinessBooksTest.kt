package com.handytools.app.tools.business

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.GregorianCalendar

/** Business Miles and Price List on Android: the iPhone's BusinessBooks numbers. */
class BusinessBooksTest {
    private fun d(y: Int, m: Int, day: Int) = GregorianCalendar(y, m - 1, day, 12, 0).timeInMillis
    private fun trip(id: String, date: Long, miles: Double, round: Boolean = false, p: Mileage.Purpose = Mileage.Purpose.BUSINESS, to: String = "Client", why: String = "Visit") =
        Mileage.Trip(id, date, "Shop", to, why, miles, round, p)

    @Test fun ratesFollowTheDayOfTheDrive() {
        assertEquals(0.70, Mileage.rate(Mileage.Purpose.BUSINESS, d(2025, 6, 1)), 0.0)
        assertEquals(0.725, Mileage.rate(Mileage.Purpose.BUSINESS, d(2026, 6, 30)), 0.0)
        assertEquals(0.76, Mileage.rate(Mileage.Purpose.BUSINESS, d(2026, 7, 1)), 0.0)
        assertEquals(0.14, Mileage.rate(Mileage.Purpose.CHARITY, d(2026, 8, 1)), 0.0)
        assertEquals(0.76 to 2026, Mileage.rate(Mileage.Purpose.BUSINESS, 2028))
        assertTrue(Mileage.changedMidYear(2026)); assertFalse(Mileage.changedMidYear(2025))
    }

    @Test fun roundTripsCountBothWaysAndTotalsAddUp() {
        val trips = listOf(trip("a", d(2026, 3, 2), 12.4, round = true), trip("b", d(2026, 8, 5), 10.0), trip("c", d(2026, 8, 6), 5.0, p = Mileage.Purpose.MEDICAL), trip("x", d(2025, 8, 6), 99.0))
        assertEquals(24.8, trips[0].counted, 0.0)
        val y = Mileage.totals(trips, Calendar.YEAR, d(2026, 12, 1))
        assertEquals(3, y.trips); assertEquals(39.8, y.total, 0.0)
        // 24.8 × 0.725 + 10 × 0.76 + 5 × 0.235
        assertEquals(Mileage.round2(24.8 * 0.725 + 10 * 0.76 + 5 * 0.235), y.estimate, 0.0)
        val aug = Mileage.totals(trips, Calendar.MONTH, d(2026, 8, 20))
        assertEquals(2, aug.trips); assertEquals(15.0, aug.total, 0.0)
    }

    @Test fun usualTripsAreTheMostUsed() {
        val trips = listOf(trip("1", d(2026, 1, 1), 3.0, to = "Bank"), trip("2", d(2026, 1, 2), 8.0, to = "Supplier"), trip("3", d(2026, 1, 3), 8.0, to = "Supplier"))
        assertEquals("Supplier", Mileage.usual(trips).first().to)
        assertEquals(2, Mileage.usual(trips).size)
        assertEquals(12.4, Mileage.number("12,4"), 0.0); assertEquals(1234.5, Mileage.number("1,234.5 mi"), 0.0); assertEquals(0.0, Mileage.number("abc"), 0.0)
    }

    @Test fun theSpreadsheetHasARowEachAndTotals() {
        val csv = Mileage.csv(listOf(trip("b", d(2026, 8, 5), 10.0, why = "Fix tap, kitchen"), trip("a", d(2026, 3, 2), 2.0, round = true)))
        val rows = csv.trim().lines()
        assertEquals("Date,From,To,Purpose,Why,Round trip,Miles,Rate ($/mile),Estimate ($)", rows[0])
        assertTrue(rows[1].startsWith("2026-03-02,Shop,Client,Business,Visit,Yes,4.0,0.725,2.90"))
        assertTrue("a comma in the words is quoted", rows[2].contains("\"Fix tap, kitchen\""))
        assertEquals("Total,,,,,,14.0,,10.50", rows[3])
        assertEquals("Mileage 2026.csv", Mileage.fileName(2026))
    }

    @Test fun priceListLabelsAndInvoiceLines() {
        val i = PriceList.Item("1", "Labour", 85.0, "per hour")
        assertEquals("Labour (per hour)", i.label)
        assertEquals("Faucet repair", PriceList.Item("2", "Faucet repair", 120.0).label)
        assertEquals("$1,250.00", PriceList.money(1250.0, "$"))
        assertEquals(Triple("Labour (per hour)", "1", "85.00"), PriceList.invoiceLine(i))
        assertEquals(PriceList.units.size, PriceList.units.toSet().size)
    }
}
