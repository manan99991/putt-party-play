package com.handytools.app

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.tools.KeptPages
import com.handytools.app.tools.PickLine
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await

/** One sweep over fixes that had only been read: every page that took one thing takes several, nothing shows through a page that lies over another, and no words run under their switch. */
@RunWith(AndroidJUnit4::class)
class SweepOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands
    @Before fun up() { h = Hands() }
    @After fun down() { sh("settings put system font_scale 1.0"); h.close() }
    private fun sh(c: String) { android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(c)).use { it.readBytes() } }
    private fun asset(n: String, to: String = n) = File(h.room, to).also { f -> inst.context.assets.open("tools-a/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun pdf(n: String) = File(h.room, n).also { f -> val d = android.graphics.pdf.PdfDocument(); val g = d.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(612, 792, 1).create()); g.canvas.drawText(n, 72f, 90f, android.graphics.Paint()); d.finishPage(g); f.outputStream().use { d.writeTo(it) }; d.close() }
    private fun ocr(): String { Thread.sleep(900); val b = inst.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false); return runBlocking { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(b, 0)).await().text } }

    /** Three picked together: "1 of 3" shows, and Next one brings the second. */
    @Test fun everyPickerTakesSeveral() {
        val out = ArrayList<String>(); val seen = ArrayList<String>(); val card = { listOf("a", "b", "c").map { asset("receipt1.jpg", "$it.jpg").also { f -> f.appendBytes(byteArrayOf(it[0].code.toByte())) } } }
        val clips = { listOf("a", "b", "c").map { asset("located.mp4", "$it.mp4") } }
        data class One(val route: String, val first: String?, val pick: String, val files: () -> List<File>)
        for (o in listOf(One("media", null, "Choose photo", card), One("video", null, "Choose a video", clips), One("fitit", null, "From Photos", card), One("identify", null, "Choose a photo", card), One("codes", null, "Scan from image", card),
            One("docs", "Capture", "Library", card), One("scancsv", null, "Choose a photo or screenshot", card), One("sorted", null, "Photo", card), One("receipts", null, "From Photos", card), One("planner", null, "Read a photo||Another photo", card),
            One("share", null, "Photo", card), One("converter", null, "Choose a file", clips))) runCatching {
            inst.runOnMainSync { PickLine.clear(); KeptPages.drop(KeptPages.of(h.ctx, o.route)); com.handytools.app.tools.scancsv.DataGrabSession.text = "" }
            h.offer = o.files(); h.open(o.route); o.first?.let { h.tap(it) }; h.tap(o.pick)
            assertTrue("no '1 of 3'", h.until(30, "1 of 3"))
            // The planner says what it read in a window over its page: closed first, or the line under it can't be seen.
            fun count(): String { if (o.route == "planner") h.ui.findObject(By.text("Cancel"))?.let { it.click(); Thread.sleep(800) }
                return h.ui.findObject(By.res("pick-line-count"))?.text ?: h.ui.findObjects(By.textContains("of 3")).firstOrNull()?.text ?: "?" }
            // A person's fast double press: two taps on the same spot, a tenth of a second apart. It may move by one, never by two, and never lose the rest.
            fun twice(what: () -> androidx.test.uiautomator.UiObject2?) { val c = what()?.visibleCenter ?: return; h.ui.click(c.x, c.y); Thread.sleep(100); h.ui.click(c.x, c.y) }
            val trail = arrayListOf("1 of 3")
            for ((press, to) in listOf("Next one" to "2 of 3", "Next one" to "3 of 3", "The one before" to "2 of 3", "The one before" to "1 of 3")) {
                val from = trail.last(); var at = count(); val end = System.currentTimeMillis() + 90_000
                while (at == from && System.currentTimeMillis() < end) { twice { h.ui.findObject(if (press == "Next one") By.text(press) else By.desc(press)) }; Thread.sleep(2500); at = count() }
                trail += at; if (at != to) break
            }
            android.util.Log.i("NEWWORK", "NEWWORK|next one|${o.route}: $trail")
            assertEquals("two quick presses move by one", listOf("1 of 3", "2 of 3", "3 of 3", "2 of 3", "1 of 3"), trail.toList()); seen += o.route
            if (o.route == "media") { h.shot("pick-line"); sh("settings put system font_scale 2.0"); Thread.sleep(3000); h.shot("pick-line-largest"); sh("settings put system font_scale 1.0"); Thread.sleep(2500) }
        }.onFailure { e -> Shots.save("sweep-${o.route}"); out += "${o.route}: ${e.message}" }
        android.util.Log.i("NEWWORK", "NEWWORK| takes several: $seen; not: $out"); assertEquals(emptyList<String>(), out)
    }
    @Test fun severalPdfsAreAddedTogether() {
        h.offer = listOf(pdf("one.pdf")); h.open("pdfpages"); h.tap("Choose a PDF"); assertTrue(h.until(30, "1 pages||1 page")); h.offer = listOf(pdf("two.pdf"), pdf("three.pdf")); h.tap("Add another PDF"); assertTrue("both came", h.until(30, "3 pages")); h.shot("pdf-several")
    }
    /** What the reader sees on the screen: only the page on top, none of the words of the page under it. */
    @Test fun nothingShowsThroughThePageOnTop() {
        h.offer = listOf(asset("receipt1.jpg")); h.open("docs"); h.tap("Scan"); h.tap("Library"); Thread.sleep(8000); h.tap("Pages as JPGs instead"); assertTrue(h.until(40, "Have a look first")); h.shot("solid-look"); val look = ocr()
        assertTrue(look, look.contains("Have a look first")); for (w in listOf("Add page", "Grayscale", "Watermark", "searchable")) assertFalse("'$w' shows through: $look", look.contains(w)); h.tap("Close")
        h.open("daydiary"); assertTrue("the page itself: ", ocr().contains("Good day")); h.tap("Review my days"); assertTrue(h.until(10, "Your diary is locked")); h.shot("solid-pin"); val pin = ocr()
        for (w in listOf("Good day", "Bad day", "Ask me every evening", "Look back on the month")) assertFalse("'$w' shows through: $pin", pin.contains(w)); assertFalse("the page's own name", pin.contains("My Day"))
    }
    /** The scan left on its page is offered again, and a page taken out can be put back. */
    @Test fun aScanIsKeptAndAPageComesBack() {
        h.offer = listOf(asset("receipt1.jpg"), asset("letter.jpg")); h.open("docs"); h.tap("Scan"); h.tap("Library"); Thread.sleep(10_000); h.tap("Remove page"); assertTrue(h.find("Put the page back") != null); h.tap("Put the page back"); Thread.sleep(800); assertTrue(h.find("Export PDF (2 pages, searchable)") != null)
        h.ui.pressBack(); Thread.sleep(1500); h.open("docs"); h.tap("Scan"); assertTrue("offered again", h.until(15, "Go on with your last scan")); assertTrue(h.says("2 pages")); h.shot("scan-again"); h.tap("Go on with your last scan"); assertTrue(h.find("Export PDF (2 pages, searchable)") != null)
    }
    @Test fun noWordsUnderTheirSwitch() {
        val out = ArrayList<String>(); inst.runOnMainSync { com.handytools.app.tools.planner.PlannerStore.add(h.ctx, listOf(com.handytools.app.tools.planner.PlannerLogic.Entry(text = "Bring the blue folder", list = "Home"))) }
        for (scale in listOf("1.0", "1.3", "2.0")) { sh("settings put system font_scale $scale"); Thread.sleep(2500)
            for ((route, words) in listOf("planner" to "A note at 8:00", "cards" to "My cards have a back side")) { h.open(route); h.find(words); val t = h.ui.findObjects(By.textStartsWith(words)).firstOrNull { !it.isCheckable }; if (t == null) { out += "$route $scale: not there"; continue }
                val a = t.visibleBounds; val sw = h.ui.findObjects(By.checkable(true)).map { it.visibleBounds }.filter { it.centerY() in a.top - 60..a.bottom + 60 }; h.shot("switch-$route-$scale")
                if (sw.isEmpty()) out += "$route $scale: no switch"; for (s in sw) if (android.graphics.Rect.intersects(a, s)) out += "$route $scale: words $a, switch $s"; if (sw.any { it.right > h.ui.displayWidth }) out += "$route $scale: off the edge" } }
        assertEquals(emptyList<String>(), out)
    }
}
