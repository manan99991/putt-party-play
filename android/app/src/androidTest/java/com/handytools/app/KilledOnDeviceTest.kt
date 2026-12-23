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
import android.graphics.pdf.PdfDocument
import com.handytools.app.tools.KeptPages
import com.handytools.app.tools.builder.RunHistory

/** Two halves, run one after the other with Tenzy closed by Android in between (the workflow does that): what was finished is still there and opens. */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class KilledOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands
    private val pid get() = File(h.ctx.filesDir, "killed-pid.txt")
    @Before fun up() { h = Hands() }
    @After fun down() { h.close() }
    private fun asset(n: String) = File(h.room, n).also { f -> inst.context.assets.open("tools-a/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }

    @Test fun a_before() {
        RunHistory.clear(h.ctx)
        h.offer = listOf(asset("person.jpg")); h.open("media"); h.tap("Choose photo"); assertTrue(h.until(15, "What's it for?")); h.tap("Make it smaller"); h.tap("Under 500 KB")
        h.ui.findObjects(By.text("Shrink")).maxBy { it.visibleBounds.top }.click(); assertTrue(h.until(60, "Done ·")); h.ui.pressBack(); Thread.sleep(2500)
        assertEquals(1, RunHistory.all(h.ctx).size)
        // And a job that is still going when the end comes.
        val f = File(h.room, "book.pdf"); val d = PdfDocument(); for (i in 1..60) { val g = d.startPage(PdfDocument.PageInfo.Builder(612, 792, i).create()); g.canvas.drawText("Page $i", 72f, 90f, android.graphics.Paint()); d.finishPage(g) }
        f.outputStream().use { d.writeTo(it) }; d.close()
        h.offer = listOf(f); h.open("pdfconvert"); h.tap("Choose a PDF"); assertTrue(h.until(30, "60 pages")); h.tap("Turn into photos"); assertFalse(h.says("photos, one per page"))
        pid.writeText("${android.os.Process.myPid()}")
    }
    @Test fun b_after() {
        assertTrue("Tenzy was closed in between", pid.readText() != "${android.os.Process.myPid()}")
        val kept = RunHistory.all(h.ctx); assertTrue("the finished photo is kept", kept.any { r -> RunHistory.files(h.ctx, r).any { BitmapFactory.decodeFile(it.path) != null } })
        h.open("mystuff"); h.tap("result kept||results kept"); assertTrue(h.until(10, "Recent results")); h.shot("killed-results"); h.tap("Save or share"); Thread.sleep(2500)
        assertTrue("it opens", h.got.isNotEmpty() && BitmapFactory.decodeFile(h.got.last().path) != null)
        h.open("pdfconvert"); assertTrue("the page that was at work starts afresh, not stuck", h.until(10, "Choose a PDF")); assertFalse(h.says("Making the photos")); h.shot("killed-convert")
    }
}
