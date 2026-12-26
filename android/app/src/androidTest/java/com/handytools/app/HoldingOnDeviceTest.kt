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
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.handytools.app.tools.KeptPages
import com.handytools.app.tools.builder.RunHistory

/** Six more tools whose page is closed the moment the work begins: it goes on, a copy lands under Results in My stuff, and the page still shows it. */
@RunWith(AndroidJUnit4::class)
class HoldingOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands
    @Before fun up() { h = Hands(); inst.runOnMainSync { for (r in listOf("pdfsearchable", "fitit", "scrubber", "gifmaker", "post", "animate")) KeptPages.drop(KeptPages.of(h.ctx, r)) }; RunHistory.clear(h.ctx) }
    @After fun down() { h.close() }
    private fun asset(n: String) = File(h.room, n).also { f -> inst.context.assets.open("tools-a/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun last(t: String) { h.ui.findObjects(By.text(t)).maxBy { it.visibleBounds.top }.click(); Thread.sleep(300) }
    private fun cut(secs: Int): File { asset("long.mp4"); return File(h.room, "part.mp4").also { o -> kotlinx.coroutines.runBlocking { com.handytools.app.tools.builder.VideoSteps.trim(h.ctx, Uri.fromFile(File(h.room, "long.mp4")), 0, secs * 1000L)!!.copyTo(o, true) } } }
    /** A film big enough to take a while: made by the workflow, the fixture itself when it isn't there. */
    private fun film(): File { val o = File(h.room, "film.mp4"); android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand("cat /data/local/tmp/audit/fixtures/film1080.mp4")).use { i -> o.outputStream().use { i.copyTo(it) } }; return if (o.length() > 1_000_000) o else asset("long.mp4") }
    /** Closed at once; [going] when it was still at work then. */
    private fun leaves(route: String, done: String, secs: Int, back: String, ok: (List<File>) -> Boolean) {
        val going = !h.says(done); h.ui.pressBack(); Thread.sleep(1500); android.util.Log.i("NEWWORK", "NEWWORK| $route closed while ${if (going) "at work" else "ALREADY DONE"}"); assertTrue("$route was still at work when it was closed", going)
        val end = System.currentTimeMillis() + secs * 1000L; var got = false
        while (!got && System.currentTimeMillis() < end) { got = RunHistory.all(h.ctx).any { ok(RunHistory.files(h.ctx, it)) }; Thread.sleep(700) }
        android.util.Log.i("NEWWORK", "NEWWORK| $route took ${secs - (end - System.currentTimeMillis()) / 1000} s after it was closed"); assertTrue("$route: a copy in My stuff", got); h.open(route); assertTrue("$route: still on its page", h.find(back) != null); h.shot("held-$route"); assertEquals("once", 1, RunHistory.all(h.ctx).size)
    }
    @Test fun makeSearchable() {
        val f = File(h.room, "scan.pdf"); val d = PdfDocument()
        for (i in 1..12) { val b = Bitmap.createBitmap(1240, 1600, Bitmap.Config.ARGB_8888); Canvas(b).apply { drawColor(Color.WHITE); val p = Paint().apply { textSize = 44f }; for (k in 0..18) drawText("Line $k of page $i about the garden and the house", 90f, 150f + 70 * k, p) }
            val g = d.startPage(PdfDocument.PageInfo.Builder(620, 800, i).create()); g.canvas.drawBitmap(b, null, android.graphics.Rect(0, 0, 620, 800), null); d.finishPage(g) }
        f.outputStream().use { d.writeTo(it) }; d.close()
        h.offer = listOf(f); h.open("pdfsearchable"); h.tap("Choose a PDF"); assertTrue(h.until(40, "12 pages")); h.tap("Make it searchable")
        leaves("pdfsearchable", "Searchable now", 240, "Searchable now") { it.size == 1 && it[0].extension == "pdf" && com.handytools.app.tools.pdf.PdfMarkup.text(h.ctx, it[0]).contains("garden") }
    }
    @Test fun fitUnderALimit() {
        h.offer = listOf(film()); h.open("fitit"); h.tap("From Photos"); assertTrue(h.until(30, "Where is it going?")); h.tap("1 MB"); h.tap("Fit under 1 MB")
        leaves("fitit", "Down from", 240, "Down from") { it.size == 1 && it[0].extension == "mp4" && it[0].length() > 1000 }
    }
    @Test fun scrubberVideo() {
        h.offer = listOf(asset("located.mp4")); h.open("scrubber"); h.tap("Video"); Thread.sleep(2000); h.tap("Scrub video")
        leaves("scrubber", "Watch it through", 240, "Watch it through") { it.size == 1 && it[0].extension == "mp4" && it[0].length() > 1000 }
    }
    @Test fun gifMaker() {
        h.offer = listOf(cut(12)); h.open("gifmaker"); h.tap("8 s"); h.tap("Choose a video")
        leaves("gifmaker", "GIF ready", 240, "GIF ready") { it.size == 1 && it[0].extension == "gif" && BitmapFactory.decodeFile(it[0].path) != null }
    }
    /** 20 seconds: the 90 of the film took this emulator, which draws without video hardware, over ten minutes. */
    @Test fun socialVideo() {
        h.offer = listOf(cut(20)); h.open("post"); h.tap("Choose a video")
        leaves("post", "Caption (copied", 600, "Caption (copied") { it.isNotEmpty() && it.all { f -> f.extension == "mp4" && f.length() > 1000 } }
    }
    @Test fun animate() {
        h.offer = listOf("person.jpg", "receipt1.jpg", "menu.jpg").map(::asset); h.open("animate"); h.tap("Choose photos"); Thread.sleep(3000); h.tap("Make the video"); Thread.sleep(1000)
        leaves("animate", "Save to Photos", 900, "Save to Photos") { it.isNotEmpty() && it[0].extension == "mp4" && it[0].length() > 1000 }
    }
}
