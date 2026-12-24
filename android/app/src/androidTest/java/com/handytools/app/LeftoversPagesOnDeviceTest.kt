package com.handytools.app

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Faults whose repair had only been read: PDFs, receipts, search, plans and files. */
@RunWith(AndroidJUnit4::class)
class LeftoversPagesOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands; private val added = ArrayList<Uri>()
    @Before fun up() { h = Hands(); com.handytools.app.tools.pdf.PdfCore.init(h.ctx); inst.runOnMainSync { com.handytools.app.tools.PickLine.clear() } }
    @After fun down() { sh("settings put system font_scale 1.0"); added.forEach { runCatching { h.ctx.contentResolver.delete(it, null, null) } }; h.close() }
    private fun sh(c: String) { android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(c)).use { it.readBytes() } }
    private fun asset(n: String, to: String = n) = File(h.room, to).also { f -> inst.context.assets.open("tools-a/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
    /** A photo whose file stops soon after its start, as a broken download leaves it. */
    private fun damaged() = File(h.room, "broken.jpg").also { f -> val b = asset("person.jpg").readBytes(); f.writeBytes(b.copyOf(minOf(3000, b.size / 20))) }
    private fun ocr(): String { Thread.sleep(900); val b = inst.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false); return runBlocking { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(b, 0)).await().text } }
    private fun fresh(route: String) { inst.runOnMainSync { com.handytools.app.tools.KeptPages.drop(com.handytools.app.tools.KeptPages.of(h.ctx, route)) } }
    /** Seen without moving the page, and above the bottom edge. */
    private fun inSight(t: String): Boolean = h.ui.findObjects(By.textContains(t)).any { it.visibleBounds.height() > 8 && it.visibleBounds.bottom < h.ui.displayHeight * 0.94 }
    private fun log(s: String) { android.util.Log.i("NEWWORK", "NEWWORK| $s") }

    private fun pdf(name: String, n: Int): File { val f = File(h.room, name); val d = android.graphics.pdf.PdfDocument(); for (i in 1..n) { val g = d.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(612, 792, i).create()); g.canvas.drawText("Page $i. Call Maria on 630 555 0148 or write to maria@example.com", 72f, 120f, Paint().apply { textSize = 14f }); d.finishPage(g) }; f.outputStream().use { d.writeTo(it) }; d.close(); return f }
    private fun open(route: String, f: File, wait: String) { fresh(route); h.offer = listOf(f); h.open(route); h.tap("Choose a PDF"); assertTrue(h.until(30, wait)) }
    @Test fun leavingARedactionAsksFirst() {
        open("pdfredact", pdf("letter.pdf", 1), "Find personal details"); h.tap("Find personal details"); Thread.sleep(6000); h.find("Redact & preview"); h.ui.pressBack(); assertTrue("it asks", h.until(8, "Leave without saving?")); h.shot("redact-asks")
        h.tap("Keep editing"); assertTrue("and the boxes are still there", h.find("Clear this page") != null)
    }
    @Test fun leavingANewPageOrderAsksFirst() { open("pdfpages", pdf("three.pdf", 3), "3 pages"); h.tap("Reverse the order"); h.ui.pressBack(); assertTrue("it asks", h.until(8, "Leave without saving?")); h.shot("pages-asks") }
    @Test fun aFinishedPdfSaysSavedAndStartAgainStartsAgain() {
        open("pdfredact", pdf("letter.pdf", 1), "Find personal details"); h.tap("Find personal details"); Thread.sleep(6000); h.tap("Redact & preview"); assertTrue(h.until(60, "Save to my files")); h.tap("Save to my files"); assertTrue("it says so", h.until(20, "Saved.")); assertTrue(h.got.last().length() > 500); h.shot("pdf-saved")
        assertTrue("editing has its own button", h.find("Edit the redactions") != null); h.tap("Start again"); assertTrue("back to choosing a file", h.until(10, "Choose a PDF")); h.shot("pdf-again")
        open("pdfpages", pdf("three.pdf", 3), "3 pages"); h.tap("Reverse the order"); h.tap("Make the new PDF"); assertTrue(h.until(60, "Save to my files")); h.tap("Start again"); assertTrue("Organize too", h.until(10, "Choose a PDF"))
    }
    @Test fun protectStartsWithNothingOnAndSaysWhatIsMissing() {
        open("pdfprotect", pdf("plain.pdf", 1), "Password to open"); val on = h.ui.findObjects(By.checked(true)).filter { it.isCheckable }; h.shot("protect-start"); assertEquals("only the lock is on, never the stamp", listOf("Password to open"), on.map { it.contentDescription })
        assertTrue("it says why it can't go on", h.until(8, "Type a password, or switch it off")); h.shot("protect-need")
    }
    @Test fun seeThemAllIsSolid() {
        open("pdfconvert", pdf("three.pdf", 3), "3 pages"); h.tap("Turn into photos"); assertTrue(h.until(60, "3 photos")); h.tap("See them all"); assertTrue(h.until(15, "3 files")); val said = ocr(); h.shot("see-all"); assertTrue(said, said.contains("3 files")); for (w in listOf("Turn into", "one per page", "See them all")) assertFalse("'$w' shows through: $said", said.contains(w)); h.ui.pressBack()
        fresh("converter"); h.offer = listOf(asset("person.jpg"), asset("letter.jpg"), asset("receipt1.jpg")); h.open("converter"); h.tap("Choose several photos or videos"); Thread.sleep(4000); h.shot("format-chosen"); h.tap("PNG"); h.tap("Convert||Convert 3||Convert all"); assertTrue(h.until(60, "Converted")); h.tap("See them all"); assertTrue(h.until(15, "3 files")); val two = ocr(); h.shot("format-see-all"); for (w in listOf("See them all", "Choose a file")) assertFalse("'$w' shows through: $two", two.contains(w))
    }
    @Test fun aTableIsShownBeforeItIsSaved() {
        h.offer = listOf(asset("table.jpg")); fresh("scancsv"); h.open("scancsv"); h.tap("Choose a photo or screenshot"); assertTrue(h.until(60, "Save as Excel") || h.find("Save as Excel") != null)
        for ((b, end) in listOf("Save as Excel" to "xlsx", "Save CSV" to "csv")) { val n = h.got.size; h.tap(b); assertTrue("$b shows it first", h.until(20, "Have a look first")); assertEquals("nothing left the phone yet", n, h.got.size); h.shot("table-$end"); h.tap("Save"); assertTrue("saved", h.until(20, "Saved.")); assertTrue(h.got.last().name.endsWith(end) && h.got.last().length() > 30); h.tap("Close") }
    }
    @Test fun backFromAReceiptStaysInTheTool() {
        val f = com.handytools.app.tools.receipts.ReceiptStore.file(h.ctx); val was = if (f.exists()) f.readBytes() else null
        try { f.delete(); fresh("receipts"); h.offer = listOf(asset("receipt1.jpg")); h.open("receipts"); h.tap("From Photos"); assertTrue(h.until(60, "Save")); Thread.sleep(1500); h.shot("receipt-unsaved"); h.ui.pressBack(); Thread.sleep(1500); h.shot("receipt-after-back")
            assertTrue("the tool is still open", h.says("From Photos") || h.says("Leave") || h.says("Save")); val lost = !h.says("Leave without saving?") && !h.says("Save it") && com.handytools.app.tools.receipts.ReceiptStore.load(h.ctx).isEmpty(); log("an unsaved receipt after Back: ${if (lost) "GONE WITHOUT A WORD" else "kept or asked about"}"); assertFalse("an unsaved receipt is gone without a word", lost)
        } finally { if (was != null) f.writeBytes(was) else f.delete() }
    }
    @Test fun theKeyboardsTickSearches() {
        h.open("memory"); assertTrue(h.until(15, "Search")); val u = h.ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "ticklook.jpg"); put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg"); put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Leftovers") })!!
        h.ctx.contentResolver.openOutputStream(u)!!.use { o -> asset("letter.jpg").inputStream().use { it.copyTo(o) } }; added += u; Thread.sleep(2000); h.open("memory"); h.tap("Read my photos||Check for new photos||Read the rest||Keep reading"); assertTrue(h.until(200, "photos & videos read")); Thread.sleep(3000); h.find("Search")
        h.ui.wait(androidx.test.uiautomator.Until.findObject(By.clazz("android.widget.EditText")), 8000).let { it.click(); Thread.sleep(800); it.text = "zebraquartz" }; Thread.sleep(500); h.shot("memory-typed"); val q = java.util.regex.Pattern.compile("(?i)search|done|enter"); val key = h.ui.findObjects(By.pkg(java.util.regex.Pattern.compile(".*inputmethod.*")).desc(q)).firstOrNull(); log("the keyboard's own key: ${key?.contentDescription}"); if (key != null) key.click() else h.ui.pressEnter(); val ok = h.until(15, "Nothing matched that"); h.shot("memory-tick"); assertTrue("the tick searched", ok)
    }
    @Test fun todaysPlanIsThereAfterTenzyWasClosed() {
        val s = com.handytools.app.tools.untangle.UntangleSession; val p = h.ctx.getSharedPreferences("untangle", 0); fun forget() = inst.runOnMainSync { s.input = ""; s.plan = null; s.think = null }
        p.edit().clear().commit(); forget(); h.open("untangle"); h.type(0, "Shower, groceries, call the bank"); h.tap("Make my plan"); assertTrue(h.until(15, "Done by")); Thread.sleep(1200); val kept = p.getString("day", ""); h.ui.pressBack(); Thread.sleep(1000)
        // What closing the app does: nothing is left in memory, only what was written down.
        forget(); Thread.sleep(800); p.edit().putString("day", kept).commit(); h.open("untangle"); assertTrue("the plan is back", h.until(10, "Done by")); assertTrue(h.find("roceries") != null); h.shot("plan-back"); p.edit().clear().commit(); forget()
    }
    @Test fun aZipSaysItIsSaved() { h.offer = listOf(asset("letter.jpg"), asset("receipt1.jpg")); h.open("zipmaker"); h.tap("Add files"); assertTrue(h.until(15, "2 files")); h.tap("Make zip"); assertTrue(h.until(40, "Save to my files")); h.tap("Save to my files"); assertTrue("it says so", h.until(20, "Saved.")); h.shot("zip-saved"); assertEquals(2, java.util.zip.ZipFile(h.got.last()).use { it.size() }) }
}
