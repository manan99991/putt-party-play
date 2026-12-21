package com.handytools.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.KeepGoing
import com.handytools.app.tools.Pasted
import com.handytools.app.tools.autoruns.PaperFinds
import com.handytools.app.tools.autoruns.SmartRuns
import com.handytools.app.tools.builder.ChainTemplates
import com.handytools.app.tools.builder.Payload
import com.handytools.app.tools.builder.RunSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The 21 Dec fixes, run for real on an Android emulator with made-up pictures and checked by what comes out. */
@RunWith(AndroidJUnit4::class)
class December21OnDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("DEC21", "DEC21| $s")

    private fun paper(lines: List<Pair<String, String>>): Bitmap = Bitmap.createBitmap(900, 1300, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b); c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 48f }
        lines.forEachIndexed { i, (l, r) -> c.drawText(l, 60f, 130f + i * 95f, p); if (r.isNotEmpty()) c.drawText(r, 640f, 130f + i * 95f, p) }
    }

    /** Saves a picture into the phone's gallery now, whatever day the picture itself says it was taken. */
    private fun saveToGallery(b: Bitmap, takenExif: String?): Uri {
        val f = File(ctx.cacheDir, "dec21-${System.nanoTime()}.jpg").also { it.outputStream().use { o -> b.compress(Bitmap.CompressFormat.JPEG, 95, o) } }
        if (takenExif != null) ExifInterface(f.path).apply { setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, takenExif); setAttribute(ExifInterface.TAG_DATETIME, takenExif); saveAttributes() }
        val v = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, f.name); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/TenzyTest")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: throw AssertionError("couldn't add the picture")
        ctx.contentResolver.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
        return uri
    }

    @Test fun aReceiptSavedTodayIsFoundEvenIfThePhotoSaysAnOlderDay() {
        val uri = saveToGallery(paper(listOf("CORNER CAFE" to "", "12 Main Street" to "", "Latte" to "4.50", "Croissant" to "3.25", "Sandwich" to "5.97",
            "Subtotal" to "13.72", "Tax" to "1.10", "Total" to "14.82", "Thank you" to "")), "2024:03:02 10:15:00")
        try {
            val now = System.currentTimeMillis()
            val (receipts, _) = runBlocking { PaperFinds.read(ctx, SmartRuns.openedWindow(null, now).first..(now + 60_000)) }
            val mine = receipts.firstOrNull { it.photo == uri.toString() }
            log("receipts found: ${receipts.map { it.merchant + " " + it.total }}")
            assertTrue("the receipt saved a moment ago must be found (${receipts.size} found)", mine != null)
            assertTrue("its total should be 14.82, got ${mine!!.total}", mine.total.contains("14.82"))
        } finally { ctx.contentResolver.delete(uri, null, null) }
    }

    @Test fun aCopiedScreenshotPastesItsWordsAndACopiedLinkPastesTheLink() {
        rule.setContent { Text("paste") }
        rule.waitForIdle()
        val uri = saveToGallery(paper(listOf("Dentist Tuesday" to "", "at half past two" to "")), null)
        try {
            val act = rule.activity
            val cm = act.getSystemService(ClipboardManager::class.java)
            rule.runOnUiThread { cm.setPrimaryClip(ClipData.newUri(act.contentResolver, "shot", uri)) }
            rule.waitForIdle()
            val words = runBlocking { Pasted.words(act) }
            log("pasted from a picture: $words")
            assertTrue("a copied picture pastes its words, got $words", words.orEmpty().contains("Dentist", ignoreCase = true))
            rule.runOnUiThread { cm.setPrimaryClip(ClipData.newPlainText("link", "https://example.com/recipe")) }
            rule.waitForIdle()
            assertEquals("https://example.com/recipe", runBlocking { Pasted.words(act) })
        } finally { ctx.contentResolver.delete(uri, null, null) }
    }

    @Test fun aRunKeepsGoingAfterItsPageIsClosedAndIsThereWhenYouComeBack() {
        val tool = ChainTemplates.listed.first()
        lateinit var run: RunSession
        rule.runOnUiThread {
            run = RunSession.of(ctx, tool)
            run.busy = true
            run.scope.launch { delay(2500); run.result = Payload.Words("made while away"); run.busy = false }
            run.closed()                                  // the person leaves the page straight away
        }
        assertTrue("the run is still going", RunSession.going(tool.id))
        rule.waitUntil(15_000) { KeepGoing.held() || !RunSession.going(tool.id) }
        log("held awake while running: ${KeepGoing.held()}")
        assertTrue("Android was asked to keep the app awake, and did", KeepGoing.held())
        rule.waitUntil(15_000) { !RunSession.going(tool.id) }
        rule.waitUntil(10_000) { !KeepGoing.busy() && !KeepGoing.held() }
        rule.runOnUiThread {
            val back = RunSession.of(ctx, tool)
            assertSame("coming back shows the same run", run, back)
            assertEquals("made while away", (back.result as Payload.Words).text)
            back.closed()
            assertFalse("a finished run is forgotten once seen and closed", RunSession.of(ctx, tool) === run)
            RunSession.of(ctx, tool).closed()
        }
    }

    @Test fun aLongScreenshotBecomesPdfPagesAndItsPhoneNumberIsHidden() {
        val tall = Bitmap.createBitmap(720, 3200, Bitmap.Config.ARGB_8888)
        val c = Canvas(tall); c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 40f }
        c.drawText("See you at the park", 40f, 200f, p); c.drawText("Call me on 415 555 0132", 40f, 2600f, p)
        val f = File(ctx.cacheDir, "dec21-long.pdf")
        val pages = com.handytools.app.tools.power.StitchExtras.pdf(tall, f)
        val read = android.graphics.pdf.PdfRenderer(android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY)).use { it.pageCount }
        assertEquals(4, pages); assertEquals(4, read)
        val (covered, n) = runBlocking { com.handytools.app.tools.power.StitchExtras.hidePersonal(tall) }
        val left = runBlocking { com.handytools.app.tools.pdf.PdfMarkup.ocr(Bitmap.createBitmap(covered, 0, 2400, 720, 400)) }.joinToString(" ") { it.text }
        val kept = runBlocking { com.handytools.app.tools.pdf.PdfMarkup.ocr(Bitmap.createBitmap(covered, 0, 0, 720, 400)) }.joinToString(" ") { it.text }
        log("hidden $n; bottom now reads '$left'; top still reads '$kept'")
        assertTrue("something was hidden", n >= 1)
        assertFalse("the number can't be read any more", left.contains("0132"))
        assertTrue("ordinary words stay", kept.contains("park", ignoreCase = true))
    }
}
