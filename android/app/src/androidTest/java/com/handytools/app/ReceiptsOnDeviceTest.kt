package com.handytools.app

import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.KeptPages
import com.handytools.app.tools.power.CaptureClassifier
import com.handytools.app.tools.power.CaptureKind
import com.handytools.app.tools.receipts.ExpenseCheck
import com.handytools.app.tools.receipts.PaperPlace
import com.handytools.app.tools.receipts.ReceiptEyes
import com.handytools.app.tools.receipts.ReceiptRows
import com.handytools.app.tools.receipts.ReceiptRules
import com.handytools.app.tools.receipts.ReceiptVault
import com.handytools.app.tools.scancsv.DataGrab
import com.handytools.app.tools.scancsv.photoText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** Receipts from fifteen countries as photos (crooked, dark, faded thermal paper): shop, day, money and total, each exactly; then the pages that use them. */
@RunWith(AndroidJUnit4::class)
class ReceiptsOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands
    @Before fun up() { h = Hands(); inst.runOnMainSync { for (r in listOf("scancsv", "receipts", "billsplit")) KeptPages.drop(KeptPages.of(h.ctx, r)); com.handytools.app.tools.scancsv.DataGrabSession.text = "" } }
    @After fun down() { h.close() }
    private fun bmp(n: String) = inst.context.assets.open("receipts/$n").use { BitmapFactory.decodeStream(it)!! }
    private fun asset(n: String) = File(h.room, n).also { f -> inst.context.assets.open("receipts/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }

    @Test fun everyPhotoIsReadExactly() {
        val want = org.json.JSONArray(inst.context.assets.open("receipts/answers.json").bufferedReader().readText()); val wrong = ArrayList<String>()
        for (k in 0 until want.length()) {
            val w = want.getJSONObject(k); val n = w.getString("file"); val text = ReceiptRows.parts(ReceiptEyes.read(bmp(n))).single(); val c = CaptureClassifier.classify(text); val r = ReceiptRules.read(text)
            fun two(v: Double?) = v?.let { "%.2f".format(Locale.US, it) }.orEmpty()
            val got = listOf(c.purchaseMs?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().toString() }.orEmpty(), PaperPlace.of(text).currency, two(r.total), two(r.tax))
            val shop = ReceiptVault.levenshtein(ExpenseCheck.plain(c.merchant), ExpenseCheck.plain(w.getString("shop"))) <= 1
            val ok = shop && got == listOf("date", "currency", "total", "tax").map(w::getString) && c.kind == CaptureKind.RECEIPT && !ReceiptRules.notReceipt(text) && !r.check && c.total == w.getString("total")
            android.util.Log.i("NEWWORK", "NEWWORK| ${if (ok) "RIGHT" else "WRONG"} $n ${c.merchant} $got${if (r.check) " to be checked" else ""}")
            if (!ok) { wrong += "$n: ${c.kind} ${c.merchant} $got check=${r.check}"; android.util.Log.i("NEWWORK", "NEWWORK| " + text.replace("\n", "⏎")) }
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }
    @Test fun aTableKeepsItsColumns() {
        val rows = DataGrab.tableRows(photoText(bmp("table.png"))).first; android.util.Log.i("NEWWORK", "NEWWORK| table $rows")
        assertEquals(listOf(listOf("Order", "Customer", "City", "Qty", "Amount"), listOf("1041", "Maria Gonzalez-Hernandez", "Aurora", "3", "$1,204.50"), listOf("1042", "Lee & Sons", "Joliet", "12", "$88.00"), listOf("1043", "A. Okonkwo", "Naperville", "1", "$15.99"),
            listOf("1044", "Wrzesniewski Plumbing", "Chicago", "40", "$3,310.00"), listOf("1045", "Bright Kids Daycare", "Lisle", "7", "$245.75"), listOf("1046", "J. Smith", "Aurora", "2", "$60.00")), rows)
        h.offer = listOf(asset("table.png")); h.open("scancsv"); h.tap("Choose a photo or screenshot"); assertTrue(h.until(240, "7 rows")); h.shot("table"); assertFalse("the clock", h.says("9:41")); assertTrue(h.says("Amount: 4924.24")); assertFalse("order numbers aren't added up", h.says("6261"))
    }
    @Test fun keptAsAReceipt() {
        h.offer = listOf(asset("ft_2042.jpg")); h.open("receipts"); h.tap("From Photos"); assertTrue(h.until(60, "Save receipt")); assertTrue(h.find("16.55") != null); h.shot("keep-german"); assertTrue(h.until(5, "Dec 3, 2026||3 Dec 2026||December 3, 2026")); assertFalse(h.says("Check this total"))
    }
    @Test fun splitInEuros() {
        h.offer = listOf(asset("ft_2042.jpg")); h.open("billsplit"); h.tap("From Photos"); assertTrue(h.until(60, "Who's paying?")); h.shot("split-german"); assertTrue(h.find("€3.80") != null); assertFalse(h.says("MwSt")); assertFalse(h.says("SUMME")); assertFalse(h.says("$3.80")); assertTrue("the till's tax letter isn't part of a name", h.says("Käsekuchen Stück") && !h.says("Stück A")); assertFalse("its tax is in the prices", h.says("Discount on the receipt"))
        assertTrue("the whole bill", h.find("€16.55") != null); h.shot("split-german-total")
    }
    @Test fun aTotalToBeChecked() {
        inst.runOnMainSync { com.handytools.app.tools.scancsv.DataGrabSession.text = "Harbour Cafe\nFlat white  4.50\nAlmond bun  3.75\nTax  0.60\nTotal  89.30\nVISA" }
        h.open("scancsv"); assertTrue(h.find("Check this total") != null); h.shot("check-total")
    }
    /** Three shots of a scrolled chat, each sharing 350 rows with the next, a changing clock in the bar: joined with nothing twice. */
    @Test fun chatShotsJoin() {
        fun shot(k: Int) = inst.context.assets.open("tools-a/chat$k.png").use { BitmapFactory.decodeStream(it)!! }
        for (o in listOf(listOf(1, 2, 3), listOf(3, 1, 2))) { val j = com.handytools.app.tools.power.StitchEngine.join(o.map(::shot))!!; assertEquals("$o has a gap", emptyList<Int>(), j.gaps); assertEquals(5840, j.image.height)
            java.io.File(File(h.ctx.filesDir, "shots").also { it.mkdirs() }, "joined-${o.first()}.jpg").outputStream().use { x -> android.graphics.Bitmap.createScaledBitmap(j.image, 540, 2920, true).compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, x) } }
    }
}
