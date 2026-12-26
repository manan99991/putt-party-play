package com.handytools.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.receipts.ReceiptStore
import com.handytools.app.tools.scancsv.DataGrab
import com.handytools.app.tools.scancsv.DataGrabSession
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Photographed papers through the pages a person opens (made-up shops, people and sums, printed and photographed at an angle): what each one is
 * taken for, and what is kept from it. Every case here came out wrong on 23 Dec.
 */
@RunWith(AndroidJUnit4::class)
class PapersOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private lateinit var h: Hands
    @Before fun up() { h = Hands(); File(h.ctx.filesDir, "receipts.json").delete(); DataGrabSession.text = "" }
    @After fun down() { h.close() }
    private fun photo(n: String) = File(h.room, n).also { f -> InstrumentationRegistry.getInstrumentation().context.assets.open("tools-a/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun shows(vararg t: String) { for (s in t) assertTrue("on the page: $s", h.find(s) != null) }

    @Test fun aBillInCapture() {
        h.offer = listOf(photo("bill.jpg")); h.open("docs"); h.tap("Library"); assertTrue(h.until(60, "Detected"))
        shows("Bill", "142.67", "2027"); shows("Add the due date to my calendar"); h.shot("capture-bill")
        assertFalse("no warranty on a bill", h.says("warranty"))
    }
    @Test fun aReceiptInCaptureIsKeptAsPrinted() {
        h.offer = listOf(photo("receipt1.jpg")); h.open("docs"); h.tap("Library"); assertTrue(h.until(60, "Detected")); shows("28.36"); h.shot("capture-receipt")
        val before = ReceiptStore.load(h.ctx).size; h.tap("Save receipt + total"); Thread.sleep(1500)
        val r = ReceiptStore.load(h.ctx).also { assertEquals(before + 1, it.size) }.last(); assertEquals("28.36", r.total); assertEquals("the day in: ${r.rawText}", java.time.LocalDate.of(2026, 12, 14), java.time.Instant.ofEpochMilli(r.purchaseMs).atZone(java.time.ZoneId.systemDefault()).toLocalDate()); assertEquals("nothing is made up", 0, r.warrantyMonths)
    }
    @Test fun twoReceiptsInOnePhoto() {
        h.offer = listOf(photo("two-receipts.jpg")); h.open("docs"); h.tap("Library"); assertTrue(h.until(60, "Detected")); h.shot("capture-two")
        shows("1. ", "2. ")
    }
    @Test fun aWarrantyAndAReturnWindowAreReadOffTheReceipt() {
        h.offer = listOf(photo("warranty.jpg")); h.open("receipts"); h.tap("From Photos"); assertTrue(h.until(60, "Save receipt"))
        shows("784.28", "2-year warranty", "30-day returns"); h.shot("warranty-draft"); h.tap("Save"); Thread.sleep(1500)
        ReceiptStore.load(h.ctx).maxByOrNull { it.id }!!.let { assertEquals(24, it.warrantyMonths); assertEquals(30, it.returnDays); assertEquals("784.28", it.total); assertFalse("" + it.items, it.items.any { i -> i.contains("Avenue") || i.contains("WARRANTY") }) }
    }
    @Test fun anAppointmentLetter() {
        h.offer = listOf(photo("letter.jpg")); h.open("sorted"); h.tap("Photo"); assertTrue(h.until(60, "Check it and fix anything")); shows("Appointment", "Jan 12, 2027"); h.shot("letter-appointment")
        assertFalse(h.says("That moment has passed"))
    }
    @Test fun aTableIsATable() {
        h.offer = listOf(photo("table.jpg")); h.open("scancsv"); h.tap("Choose a photo or screenshot"); assertTrue(h.until(60, "Different photo||Desk lamp")); h.shot("table")
        assertEquals(DataGrabSession.text, DataGrab.Kind.TABLE, DataGrab.detect(DataGrabSession.text)); assertTrue(DataGrabSession.text, DataGrab.tableRows(DataGrabSession.text).first.any { it.size == 4 && it[0] == "Desk lamp" && it[3] == "98.00" })
    }
    @Test fun threeCardsInOnePhotoAreThreePeople() {
        h.offer = listOf(photo("cards-together.jpg")); h.open("cards"); h.tap("Choose card photos"); assertTrue(h.until(60, "Maria Lopez")); h.shot("cards-together"); shows("Brightwave Solar", "James Okafor", "Priya Nair")
    }
    @Test fun aListAndAWeekPlan() {
        h.offer = listOf(photo("board.jpg")); h.open("planner"); h.tap("Read a photo"); assertTrue(h.until(60, "Pick up Leo")); h.shot("board"); shows("Return library books")
        h.offer = listOf(photo("week.jpg")); h.open("planner"); h.tap("Read a photo||Another photo"); assertTrue(h.until(60, "Dentist")); h.shot("week"); shows("Events", "Team lunch", "9:30")
    }
    @Test fun aMenuIsShown() {
        h.offer = listOf(photo("menu.jpg")); h.open("menu"); h.tap("Choose menu photos"); assertTrue("shown after one look", h.until(90, "dishes")); shows("bourguignon", "21"); h.shot("menu")
    }
}
