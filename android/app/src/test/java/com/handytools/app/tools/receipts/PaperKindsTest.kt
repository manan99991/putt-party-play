package com.handytools.app.tools.receipts

import com.handytools.app.tools.cards.CardReader
import com.handytools.app.tools.power.CaptureClassifier
import com.handytools.app.tools.power.CaptureKind
import com.handytools.app.tools.scancsv.DataGrab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** 23 Dec, the tester's own papers: what each one is, what is owed, bought or promised, and by when. Same cases as the iPhone's SameFaultTests. */
class PaperKindsTest {
    private val today = LocalDate.of(2026, 12, 23)
    private val power = "NORTHERN POWER & LIGHT\nPO Box 9921, Chicago IL 60601\nELECTRICITY BILL\nAccount number: 7731-20998\nBilling period: Nov 15 - Dec 14, 2026\nPrevious balance  $118.20\nPayment received  -$118.20\nNew charges  $142.67\nAMOUNT DUE  $142.67\nDUE DATE  January 8, 2027\nPay online at www.northernpl.example or call 1-800-555-0142.\nA late fee of $5.00 applies after the due date."
    private val letter = "Riverside Dental Clinic\n310 River Road, Suite 4 (630) 555-0188\nDecember 10, 2026\nDear Sam Taylor,\nThis is a reminder of your appointment on Tuesday, January 12,\n2027 at 2:30 PM with Dr. Patel. Please arrive 15 minutes early and bring your insurance card.\nTo reschedule call (630) 555-0188 or write to desk@riverside.example.\nKind regards,\nRiverside Dental Clinic"
    private val tv = "BRIGHT ELECTRONICS\n88 Mall Avenue\nChicago, IL\n11/28/2026 13:20\nSAMSUNG 55\" QLED TV  699.99\nHDMI CABLE 2M  12.99\nSUBTOTAL  712.98\nTAX  71.30\nTOTAL  $784.28\nVISA **** 4417  784.28\nS/N QN55Q60D-88213\n2 YEAR MANUFACTURER WARRANTY\nRETURN WITHIN 30 DAYS\nTHANK YOU!"

    @Test fun anElectricityBillIsABillDueOnItsDueDate() {
        val b = BillRules.read(power, today)!!
        assertEquals("NORTHERN POWER & LIGHT", b.from); assertEquals(142.67, b.amount!!, 0.001); assertEquals(LocalDate.of(2027, 1, 8), b.due); assertEquals("7731-20998", b.account)
        val r = CaptureClassifier.classify(power)
        assertEquals("never a receipt", CaptureKind.DOCUMENT, r.kind); assertTrue(r.bill); assertEquals("142.67", r.total); assertNotNull(r.dueMs); assertTrue(r.fields.any { it.first == "Due date" && it.second.contains("2027") })
        val p = com.handytools.app.tools.sorted.SortedEngine.parse(power, today); assertEquals("Bill", p.kind); assertEquals("$142.67", p.amount)
    }
    @Test fun labelsAndAmountsInTwoColumns() { assertEquals(64.20, BillRules.read("City Water Services\nAccount number 55821\nAmount due:\nPayment due date:\n$64.20\n14 April 2027", today)!!.amount!!, 0.001) }
    @Test fun aReceiptIsNotABill() {
        for (s in listOf(tv, "THE CORNER BISTRO\nBurger 14.00\nTax 1.12\nAMOUNT DUE 15.12\nVISA 4417 15.12\nCHANGE 0.00", "GREEN LEAF MARKET\n12/14/2026\nMILK 4.19\nTOTAL $4.19\nVISA **** 4417 4.19")) { assertNull(s, BillRules.read(s, today)); assertEquals(s, CaptureKind.RECEIPT, CaptureClassifier.classify(s).kind) }
    }
    @Test fun theWarrantyAndTheReturnWindowAreRead() {
        assertEquals(784.28, ReceiptRules.read(tv).total!!, 0.001); assertEquals(24, ReceiptVault.guessWarrantyMonths(tv)); assertEquals(30, ReceiptVault.guessReturnDays(tv, null))
        assertEquals("only what was bought", listOf("SAMSUNG 55\" QLED TV", "HDMI CABLE 2M"), ReceiptVault.items(tv))
        assertEquals(3, ReceiptVault.guessWarrantyMonths("Limited warranty: 90 days")); assertEquals(12, ReceiptVault.guessWarrantyMonths("one-year limited warranty")); assertNull(ReceiptVault.guessWarrantyMonths("Milk 3.49\nReturns within 30 days"))
    }
    @Test fun anAppointmentLetterGetsTheAppointmentsDay() {
        val f = PaperDates.key(letter, today)!!; assertEquals(LocalDate.of(2027, 1, 12), f.day); assertEquals(LocalTime.of(14, 30), f.time)
        assertEquals("a letter is not a card", CaptureKind.DOCUMENT, CaptureClassifier.classify(letter).kind)
        assertEquals(LocalDate.of(2027, 1, 12), PaperDates.key("December 10, 2026\nAppointment reminder\nDate: January 12, 2027\nTime: 2:30 PM", today)!!.day)
    }
    @Test fun daysAsPeopleWriteThem() {
        fun one(s: String) = PaperDates.all(s, today).single()
        assertEquals(LocalDate.of(2026, 12, 30), one("Return library books by Dec 30").day); assertEquals(LocalDate.of(2027, 1, 2), one("Pay rent by 1/2").day)
        assertEquals(LocalDate.of(2027, 3, 12), one("12 MARCH").day); assertEquals(LocalTime.of(20, 0), one("Thu Dec 31  Party at 8 pm".replace("Party ", "")).time)
        assertTrue(PaperDates.all("Add 1/2 cup of milk. You may 10 times. Market 5", today).isEmpty())
        assertEquals(LocalDate.of(2026, 12, 25), PaperDates.all("25/12/2026", today).single().day)
    }
    @Test fun aPlainTableIsATable() {
        val t = "Supplies order - December\nItem\tQty\tPrice\tTotal\nDesk lamp\t4\t24.50\t98.00\nOffice chair\t2\t149.00\t298.00\nNotebook A5\t30\t3.20\t96.00"
        assertEquals(DataGrab.Kind.TABLE, DataGrab.detect(t)); assertFalse(CaptureClassifier.classify(t).kind == CaptureKind.RECEIPT)
        assertEquals(DataGrab.Kind.RECEIPT, DataGrab.detect("CORNER MARKET\nItem  Qty  Price\nBread  1  3.20\nCheese  1  6.45\nSubtotal  9.65\nTax  0.41\nTotal  10.06\nVISA 5520"))
    }
    @Test fun aBusinessCardIsThePersonNotTheCompany() {
        for (s in listOf("Brightwave Solar\nMaria Lopez\nHead of Sales\n+1 (312) 555-0147\nmaria.lopez@brightwave.example\nwww.brightwave.example", "Maria Lopez\nHead of Sales\nBrightwave Solar\n+1 (312) 555-0147\nmaria.lopez@brightwave.example")) {
            val c = CardReader.card(s); assertEquals(s, "Maria Lopez", c.name); assertEquals("Brightwave Solar", c.company); assertEquals("Head of Sales", c.title)
            assertEquals("Capture reads it the same way", "Maria Lopez", CaptureClassifier.classify(s).name)
        }
        assertEquals("www.brightwave.example", CardReader.card("Maria Lopez\nwww.brightwave.example").website)
        CardReader.card("Okafor & Lind\nJames Okafor\nArchitect\n+1 (773) 555-0110\njames@okaforlind.example\nokaforlind.example").let { assertEquals("James Okafor", it.name); assertEquals("Okafor & Lind", it.company) }
        CardReader.card("Studio Nair\nPriya Nair\nPhotographer\n(630) 555-0172\nhello@studionair.example\n@studionair").let { assertEquals("Priya Nair", it.name); assertEquals("Studio Nair", it.company) }
        assertEquals("a slogan and a handle are nobody", "Sarah Cole", CardReader.card("We make homes happy!\n@sarahcole\nSarah Cole\nRealtor\nsarah@homes.example").name)
    }
}

/** The order words are read in: rows across, columns of text down. */
class ReadingOrderTest {
    private fun bit(s: String, left: Float, y: Float) = ReceiptRows.Bit(s, left + s.length * 5f, y, 20f, s.length * 10f)
    @Test fun aLineWithAGapStaysOneLine() = assertEquals("Your water bill of $84.20 is due on January 12.\nPay online or by phone to avoid a $15 late fee.",
        ReceiptRows.page(listOf(bit("Your water bill of", 0f, 10f), bit("Pay online or by phone to avoid", 0f, 50f), bit("a $15 late fee.", 330f, 51f), bit("$84.20 is due on January 12.", 200f, 11f)), " "))
    @Test fun aStatementKeepsEachPriceByItsName() = assertEquals("11/03 NETFLIX.COM  15.49\n11/05 SPOTIFY USA  11.99", ReceiptRows.page(listOf(bit("11/03 NETFLIX.COM", 0f, 10f), bit("11/05 SPOTIFY USA", 0f, 50f), bit("15.49", 400f, 12f), bit("11.99", 400f, 49f)), "  "))
    @Test fun twoColumnsOfTextAreReadDown() {
        val l = (0..3).map { bit("left column sentence number $it", 0f, 40f * it) }; val r = (0..3).map { bit("right column sentence number $it", 500f, 40f * it) }
        assertEquals((l + r).joinToString("\n") { it.text }, ReceiptRows.page(l + r, " "))
    }
}
