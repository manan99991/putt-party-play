package com.handytools.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.KeptPages
import com.handytools.app.tools.builder.RunHistory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** A job goes on when its page is closed, and what it made waits until it is saved: on the tool's own page, and under Results in My stuff. */
@RunWith(AndroidJUnit4::class)
class JobsKeepOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private lateinit var h: Hands
    @Before fun up() { h = Hands(); fresh(); RunHistory.clear(h.ctx) }
    @After fun down() { h.close() }
    private fun fresh() = InstrumentationRegistry.getInstrumentation().runOnMainSync { for (r in listOf("pdfconvert", "pdfsearchable", "media", "video")) KeptPages.drop(KeptPages.of(h.ctx, r)) }
    /** The lowest one of that name: the button, where a tab above it has the same word. */
    private fun last(t: String) { h.ui.findObjects(androidx.test.uiautomator.By.text(t)).maxBy { it.visibleBounds.top }.click(); Thread.sleep(500) }
    private fun leave() { h.ui.pressBack(); Thread.sleep(1500) }
    private fun results(secs: Int, ok: (List<File>, String?) -> Boolean): Boolean {
        val end = System.currentTimeMillis() + secs * 1000L
        while (System.currentTimeMillis() < end) { if (RunHistory.all(h.ctx).any { ok(RunHistory.files(h.ctx, it), it.text) }) return true; Thread.sleep(500) }
        return false
    }
    private fun book(n: Int) = File(h.room, "book.pdf").also { f ->
        val d = PdfDocument(); val p = Paint().apply { textSize = 30f }
        for (i in 1..n) { val g = d.startPage(PdfDocument.PageInfo.Builder(612, 792, i).create()); g.canvas.drawText("Chapter $i of the long book", 72f, 90f, p); d.finishPage(g) }
        f.outputStream().use { d.writeTo(it) }; d.close()
    }
    private fun photo() = File(h.room, "lake.jpg").also { f ->
        val b = Bitmap.createBitmap(2400, 1800, Bitmap.Config.ARGB_8888); val r = java.util.Random(4)
        Canvas(b).let { c -> repeat(3000) { c.drawCircle(r.nextInt(2400).toFloat(), r.nextInt(1800).toFloat(), 40f, Paint().apply { color = 0xFF000000.toInt() or r.nextInt(0xFFFFFF) }) } }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 98, it) }
    }

    @Test fun convertGoesOnWhenItsPageIsClosed() {
        h.offer = listOf(book(40)); h.open("pdfconvert"); h.tap("Choose a PDF"); assertTrue(h.until(30, "40 pages")); h.tap("Turn into photos")
        assertTrue("it says how far it is", h.until(10, "Making the photos")); h.shot("convert-working")
        assertFalse("still at work when the page closes", h.says("photos, one per page")); leave()
        assertTrue("all 40 pages in My stuff", results(180) { f, _ -> f.size == 40 && f.all { it.length() > 0 } })
        h.open("pdfconvert"); assertTrue("and still on the page", h.until(20, "40 photos, one per page")); h.shot("convert-back")
        assertEquals("kept once", 1, RunHistory.all(h.ctx).size)
        leave(); h.open("pdfconvert"); assertTrue("until it is cleared", h.until(20, "40 photos, one per page"))
    }
    @Test fun aFinishedPhotoWaitsUntilItIsSaved() {
        h.offer = listOf(photo()); h.open("media"); h.tap("Choose photo||Photo"); Thread.sleep(3000); h.tap("Make it smaller"); h.tap("Under 500 KB"); last("Shrink")
        assertTrue(h.until(60, "Done ·")); leave()
        assertTrue("in My stuff", results(20) { f, _ -> f.size == 1 && f[0].length() in 1..512_000 })
        h.open("media"); assertTrue("still there", h.find("Done ·") != null); h.shot("photo-back"); h.tap("Save"); assertTrue(h.until(20, "Saved to your phone")); h.shot("photo-saved"); leave()
        h.open("media"); assertFalse("saved, so the page starts afresh", h.says("460 KB") || h.says("Under 500 KB"))
    }
    @Test fun aFinishedVideoWaitsToo() {
        h.offer = listOf(clip()); h.open("video"); h.tap("Choose a video"); Thread.sleep(3000); h.tap("Mute"); h.tap("Remove the sound")
        leave(); assertTrue("made with the page closed", results(120) { f, _ -> f.size == 1 && f[0].extension == "mp4" && f[0].length() > 1000 })
        h.open("video"); assertTrue("still there", h.find("Save and trash the original") != null); h.shot("video-back")
    }
    private fun clip(): File = kotlinx.coroutines.runBlocking {
        val item = androidx.media3.common.MediaItem.Builder().setUri(android.net.Uri.fromFile(photo())).setImageDurationMs(6000).build()
        val e = androidx.media3.transformer.EditedMediaItem.Builder(item).setFrameRate(30).setEffects(androidx.media3.transformer.Effects(emptyList(), listOf(
            androidx.media3.effect.Presentation.createForWidthAndHeight(1280, 720, androidx.media3.effect.Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)))).build()
        File(h.room, "clip.mp4").also { out -> assertTrue(com.handytools.app.tools.studio.Reels.export(h.ctx, androidx.media3.transformer.Composition.Builder(listOf(androidx.media3.transformer.EditedMediaItemSequence(listOf(e)))).build(), out) { }) }
    }
}
