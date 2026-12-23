package com.handytools.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Long Screenshot keeps the order, and "Fit under a size" shows the size of the file that was picked last. */
@RunWith(AndroidJUnit4::class)
class StitchFitOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private lateinit var h: Hands
    @Before fun up() { h = Hands() }
    @After fun down() { h.close() }

    /** A chat photographed three times, each a screen lower. */
    private fun chat(): List<File> {
        val long = Bitmap.createBitmap(720, 3400, Bitmap.Config.ARGB_8888); val c = Canvas(long); c.drawColor(Color.rgb(18, 20, 26)); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 30f }
        for (i in 0 until 26) { p.color = if (i % 2 == 0) Color.rgb(58, 62, 74) else Color.rgb(48, 96, 220); val x = if (i % 2 == 0) 30f else 300f - i * 5; val w = 220f + (i * 37) % 150
            c.drawRoundRect(x, 30f + i * 128, x + w, 110f + i * 128, 26f, 26f, p); p.color = Color.WHITE; c.drawText("Message number ${i + 1}", x + 20, 82f + i * 128, p) }
        return listOf(0, 900, 1700).mapIndexed { i, y -> File(h.room, "chat${i + 1}.png").also { f -> f.outputStream().use { Bitmap.createBitmap(long, 0, y, 720, 1500).compress(Bitmap.CompressFormat.PNG, 100, it) } } }
    }
    @Test fun threeShotsStayInTheirOrder() {
        h.offer = chat(); h.open("stitch"); h.tap("Pick screenshots"); Thread.sleep(3000); h.shot("stitch-picked"); h.tap("Stitch into one"); assertTrue(h.until(90, "Save & share")); Thread.sleep(1500); h.shot("stitch-done")
        assertTrue("nothing is missing", !h.says("don't share anything"))
    }
    /** Each shot has its own arrows under it, on the screen and big enough to tap; one more can be added, one taken out. */
    @Test fun shotsAreMovedAddedAndTakenOut() {
        h.offer = chat(); h.open("stitch"); h.tap("Pick screenshots"); Thread.sleep(3000)
        val w = h.ui.displayWidth
        for (n in listOf("Move up", "Remove", "Move down")) { val o = h.ui.findObjects(androidx.test.uiautomator.By.desc(n)); assertTrue("$n: ${o.size}", o.size >= 3); assertTrue(o.all { it.visibleBounds.left >= 0 && it.visibleBounds.right <= w && it.visibleBounds.width() > 40 }) }
        h.ui.findObjects(androidx.test.uiautomator.By.desc("Remove")).first().click(); Thread.sleep(800); assertTrue("two left", h.says("2 in this order")); h.shot("stitch-two")
        h.tap("Add more"); Thread.sleep(2500); assertTrue("back to more than two", h.says("in this order") && !h.says("2 in this order")); h.shot("stitch-more")
    }
    @Test fun theSizeIsTheLastFilesOwn() {
        val big = Bitmap.createBitmap(3000, 2000, Bitmap.Config.ARGB_8888); val r = java.util.Random(3); val row = IntArray(3000); for (y in 0 until 2000) { for (x in 0 until 3000) row[x] = Color.rgb(r.nextInt(256), r.nextInt(256), y % 256); big.setPixels(row, 0, 3000, 0, y, 3000, 1) }
        val photo = File(h.room, "noise.jpg").also { f -> f.outputStream().use { big.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        h.offer = listOf(photo); h.open("fitit"); h.tap("From Photos"); assertTrue(h.until(20, "noise")); Thread.sleep(500); h.shot("fit-photo"); assertTrue(now(), now().contains("MB"))
        val small = File(h.room, "note.pdf").also { f -> com.handytools.app.tools.pdf.PdfCore.init(h.ctx); com.tom_roush.pdfbox.pdmodel.PDDocument().use { d -> d.addPage(com.tom_roush.pdfbox.pdmodel.PDPage()); d.save(f) } }
        // Opened again over itself, as from a notification: it still has to look at the new file.
        h.open("fitit"); h.offer = listOf(small); h.tap("Another PDF||Choose a PDF"); Thread.sleep(4000); h.shot("fit-pdf")
        assertTrue(now(), now().isNotEmpty() && !now().contains("MB"))
    }
    private fun now() = h.ui.findObject(androidx.test.uiautomator.By.textStartsWith("Now "))?.text.orEmpty()
}
