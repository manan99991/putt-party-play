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

/** Work isn't thrown away without a word, a damaged file is called damaged, and Start again starts again: on every page that has them (24 Dec). */
@RunWith(AndroidJUnit4::class)
class LeavingAndDamagedOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands; private val added = ArrayList<Uri>()
    @Before fun up() { androidx.test.uiautomator.Configurator.getInstance().waitForIdleTimeout = 500; h = Hands(); com.handytools.app.tools.pdf.PdfCore.init(h.ctx); inst.runOnMainSync { com.handytools.app.tools.PickLine.clear() }; h.ctx.getSharedPreferences("untangle", 0) }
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
    private fun open(route: String, tap: String, vararg f: File) { fresh(route); inst.runOnMainSync { com.handytools.app.tools.PickLine.clear() }; h.offer = f.toList(); h.open(route); h.tap(tap) }
    private val asked = ArrayList<String>(); private val wrong = ArrayList<String>()
    /** Back asks; Keep editing keeps it ([still] is there); Back again and Leave goes. */
    private fun asks(page: String, still: String, make: () -> Unit) {
        try { make(); h.ui.pressBack(); if (!h.until(6, "Leave without saving?")) { h.shot("noask-$page"); wrong += "$page: Back didn't ask"; return }; h.shot("ask-$page")
            h.tap("Keep editing"); Thread.sleep(500); if (still.split("||").none { h.find(it) != null }) { h.shot("gone-$page"); wrong += "$page: '$still' is gone after Keep editing"; return }
            h.ui.pressBack(); if (!h.until(6, "Leave without saving?")) { wrong += "$page: the second Back didn't ask"; return }; h.tap("Leave"); Thread.sleep(900); if (h.says("Leave without saving?") || still.split("||").all { h.says(it) }) wrong += "$page: Leave didn't leave" else asked += page
        } catch (e: Throwable) { h.shot("broke-$page"); wrong += "$page: ${e.message}" }
    }
    private fun done() { log("asks before leaving: $asked"); assertEquals(emptyList<String>(), wrong) }
    private fun typeIn(n: Int, s: String) { h.type(n, s); if (h.ui.executeShellCommand("dumpsys input_method").contains("mInputShown=true")) { h.ui.pressBack(); Thread.sleep(700) } }

    @Test fun papersReadInAskFirst() {
        val f = com.handytools.app.tools.receipts.ReceiptStore.file(h.ctx); val was = if (f.exists()) f.readBytes() else null
        try { f.delete(); asks("receipts", "Return window") { open("receipts", "From Photos", asset("receipt1.jpg")); assertTrue(h.until(60, "Return window")) }; if (!h.says("From Photos")) wrong += "receipts: leaving the receipt left the tool"
            open("receipts", "From Photos", asset("receipt1.jpg")); assertTrue(h.until(60, "Return window")); h.tap("Save"); Thread.sleep(1000); if (com.handytools.app.tools.receipts.ReceiptStore.load(h.ctx).size != 1) wrong += "receipts: not saved"; h.ui.pressBack(); Thread.sleep(800); if (h.says("Leave without saving?")) wrong += "receipts: asks after saving"
        } finally { if (was != null) f.writeBytes(was) else f.delete() }
        asks("capture", "Library") { fresh("docs"); h.offer = listOf(asset("receipt1.jpg")); h.open("docs"); h.tap("Capture"); h.tap("Library"); assertTrue(h.until(60, "GREEN||Green")) }
        asks("sorted", "Check it and fix anything") { open("sorted", "Photo", asset("letter.jpg")); assertTrue(h.until(60, "Check it and fix anything")) }
        asks("cards", "Brightwave Solar") { open("cards", "Choose card photos", asset("card1.jpg")); assertTrue(h.until(60, "Brightwave Solar")) }
        asks("planner", "From your photo") { open("planner", "Read a photo||Another photo", asset("board.jpg")); assertTrue(h.until(60, "From your photo")) }
        asks("billsplit", "BANANAS") { open("billsplit", "From Photos", asset("receipt1.jpg")); assertTrue(h.until(60, "BANANAS")) }
        done()
    }
    @Test fun picturesWorkedOnAskFirst() {
        val three = arrayOf(asset("person.jpg"), asset("letter.jpg"), asset("receipt1.jpg"))
        asks("scrubber", "Hiding ") { open("scrubber", "Pick photos", asset("person.jpg")); assertTrue(h.until(60, "Hiding ")) }
        open("scrubber", "Pick photos", asset("person.jpg")); assertTrue(h.until(60, "Hiding ")); h.tap("Save"); assertTrue(h.until(30, "Saved to Photos")); Thread.sleep(500); h.ui.pressBack(); Thread.sleep(900); if (h.says("Leave without saving?")) wrong += "scrubber: asks after saving"
        asks("media", "Black it out") { open("media", "Choose photo", asset("letter.jpg")); assertTrue(h.until(15, "What's it for?")); h.tap("Black out text"); h.tap("Find numbers & emails"); assertTrue(h.until(40, "Boxed")) }
        asks("collage", "Add a caption||Caption||Portrait||Mosaic") { open("collage", "Choose photos", *three); Thread.sleep(9000) }
        asks("comicstrip", "Title||Choose||Share||Save||Make") { open("comicstrip", "Choose photos", asset("person.jpg")); Thread.sleep(12_000) }
        asks("meme", "WHEN IT WORKS") { open("meme", "Choose a photo", asset("person.jpg")); Thread.sleep(4000); typeIn(0, "WHEN IT WORKS") }
        asks("faceemoji", "Save||Share||Done||Make||Size||Tap") { open("faceemoji", "Choose a photo||Choose photo", asset("person.jpg")); Thread.sleep(8000) }
        asks("stitch", "Start over") { open("stitch", "Pick screenshots", asset("chat1.png"), asset("chat2.png")); assertTrue(h.until(60, "Start over")); Thread.sleep(6000) }
        done()
    }
    @Test fun typedWorkAsksFirst() {
        asks("mileage", "Oak Street") { h.open("mileage"); val y = h.find("From")!!.visibleBounds; val b = h.ui.findObjects(By.clazz("android.widget.EditText")).minBy { kotlin.math.abs(it.visibleBounds.centerY() - y.centerY()) + kotlin.math.abs(it.visibleBounds.centerX() - y.centerX()) }; b.text = "Oak Street"; Thread.sleep(700); h.shot("mileage-typed") }
        asks("pricelist", "Lawn mowing") { h.open("pricelist"); typeIn(0, "Lawn mowing") }
        asks("thinking", "moving") { fresh("thinking"); h.open("thinking"); typeIn(0, "I am worried about moving to a new city"); h.shot("thinking-typed") }
        asks("trailer", "The Long Way") { fresh("trailer"); h.offer = listOf(asset("person.jpg"), asset("letter.jpg")); h.open("trailer"); h.tap("Choose"); assertTrue(h.until(90, "The film's name")); typeIn(0, "The Long Way") }
        done()
    }
    @Test fun aFinishedFileAsksUntilItIsSaved() {
        asks("zip", "Ready") { open("zipmaker", "Add files", asset("letter.jpg"), asset("receipt1.jpg")); assertTrue(h.until(15, "2 files")); h.tap("Make zip"); assertTrue(h.until(40, "Save to my files")) }
        asks("pdfpages", "Start again") { open("pdfpages", "Choose a PDF", pdf("three.pdf", 3)); assertTrue(h.until(30, "3 pages")); h.tap("Reverse the order"); h.tap("Make the new PDF"); assertTrue(h.until(60, "Save to my files")) }
        open("pdfpages", "Choose a PDF", pdf("three.pdf", 3)); assertTrue(h.until(30, "3 pages")); h.tap("Reverse the order"); h.tap("Make the new PDF"); assertTrue(h.until(60, "Save to my files")); h.tap("Save to my files"); assertTrue(h.until(20, "Saved.")); h.ui.pressBack(); Thread.sleep(900); if (h.says("Leave without saving?")) wrong += "pdfpages: asks after saving"
        done()
    }
    @Test fun aPileSwipedAwayAsksFirst() {
        repeat(4) { i -> val u = h.ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "pile$i.jpg"); put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg"); put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Leftovers") })!!; h.ctx.contentResolver.openOutputStream(u)!!.use { o -> asset("person.jpg").inputStream().use { it.copyTo(o) } }; added += u }; Thread.sleep(2000)
        h.open("cleanup"); h.tap("Quick Sort"); Thread.sleep(1500); h.shot("pile-source"); h.tap("Recent||All photos||Photos||Newest||Everything"); Thread.sleep(4000); h.shot("pile-first"); h.tap("Delete"); Thread.sleep(1500); h.tap("Close"); assertTrue("Close asks too", h.until(6, "Leave without saving?")); h.shot("pile-asks"); h.tap("Leave"); Thread.sleep(900); assertTrue("back in the cleaner", h.says("Free up space"))
    }

    // ---- damaged and empty files, shared in
    private fun share(vararg f: File, mime: String) {
        val u = ArrayList(f.map { FileProvider.getUriForFile(h.ctx, h.ctx.packageName + ".fileprovider", it) }); val i = Intent(if (u.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).setClass(h.ctx, MainActivity::class.java).setType(mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (u.size > 1) i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, u) else i.putExtra(Intent.EXTRA_STREAM, u[0]); h.ctx.startActivity(i); Thread.sleep(6000)
    }
    private fun cut(f: File, to: String, part: Double = 0.4) = File(h.room, to).also { o -> val b = f.readBytes(); o.writeBytes(b.copyOf((b.size * part).toInt())) }
    private fun sound(): File = File(h.room, "tone.wav").also { f -> val n = 44100 * 2; val b = java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(44100).putInt(88200).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2); for (i in 0 until n) b.putShort((8000 * Math.sin(i * 0.06)).toInt().toShort()); f.writeBytes(b.array()) }
    private fun m4a(): File = kotlinx.coroutines.runBlocking { File(h.room, "tone.m4a").also { o -> val e = androidx.media3.transformer.EditedMediaItem.Builder(androidx.media3.common.MediaItem.fromUri(Uri.fromFile(sound()))).build(); assertTrue(com.handytools.app.tools.studio.Reels.export(h.ctx, androidx.media3.transformer.Composition.Builder(listOf(androidx.media3.transformer.EditedMediaItemSequence(listOf(e)))).build(), o) { }) } }
    private fun sheet(): File = File(h.room, "sheet.xlsx").also { it.writeBytes(com.handytools.app.tools.scancsv.DataGrab.workbook(List(40) { r -> listOf("row $r", "$r", "${r * 7}") }, "Sheet")!!) }
    @Test fun aDamagedFileOfAnyKindIsSaidAndOffersNoTools() {
        val out = ArrayList<String>()
        for ((f, mime) in listOf(damaged() to "image/jpeg", cut(pdf("cut.pdf", 2), "cut.pdf", 0.3) to "application/pdf", cut(asset("located.mp4"), "cut.mp4") to "video/mp4", cut(m4a(), "cut.m4a", 0.3) to "audio/mp4", cut(sheet(), "cut.xlsx") to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) {
            share(f, mime = mime); h.shot("damaged-${f.name}"); val whole = f.name == "cut.pdf" || f.name == "cut.mp4" || f.name == "cut.m4a"; if (!h.says("damaged") || whole && !h.says("part of it is missing") && !h.says("can't be")) out += "${f.name}: not said"; if (!h.says(f.nameWithoutExtension)) out += "${f.name}: not named"; for (w in listOf("Tools for", "Quick jobs", "My tools")) if (h.find(w) != null) out += "${f.name}: offers '$w'" }
        for ((n, mime) in listOf("empty.jpg" to "image/jpeg", "empty.pdf" to "application/pdf", "empty.mp4" to "video/mp4", "empty.m4a" to "audio/mp4", "empty.csv" to "text/csv")) { share(File(h.room, n).also { it.writeBytes(ByteArray(0)) }, mime = mime); if (!h.says("empty")) { out += "$n: not said"; h.shot("empty-$n") }; if (h.find("Tools for") != null) out += "$n: offers tools" }
        assertEquals(emptyList<String>(), out)
    }
    @Test fun aGoodFileIsNotCalledDamaged() {
        val out = ArrayList<String>(); for ((f, mime) in listOf(asset("person.jpg") to "image/jpeg", pdf("good.pdf", 2) to "application/pdf", asset("located.mp4") to "video/mp4", sound() to "audio/wav", m4a() to "audio/mp4", sheet() to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { share(f, mime = mime); if (h.says("damaged")) { out += f.name; h.shot("wrongly-${f.name}") }; if (!h.says("Open")) out += "${f.name}: no Open" }
        assertEquals(emptyList<String>(), out)
    }
    @Test fun oneDamagedAmongSeveralIsLeftOut() { share(asset("person.jpg"), damaged(), asset("letter.jpg"), mime = "image/jpeg"); assertTrue("said", h.until(30, "1 file is damaged or empty, so it's left out")); assertTrue("which one", h.says("broken.jpg")); assertTrue("two are left", h.says("2 photos")); h.shot("damaged-among") }

    @Test fun startAgainStartsAgainEverywhere() {
        val out = ArrayList<String>(); fun again(page: String, start: String, make: () -> Unit) { try { make(); h.tap("Start again"); Thread.sleep(1200); h.shot("again-$page"); if (h.find(start) == null || h.find("Start again") != null) out += page } catch (e: Throwable) { h.shot("again-broke-$page"); out += "$page: ${e.message}" } }
        again("pages", "Choose a PDF") { open("pdfpages", "Choose a PDF", pdf("three.pdf", 3)); assertTrue(h.until(30, "3 pages")); h.tap("Reverse the order"); h.tap("Make the new PDF"); assertTrue(h.until(60, "Save to my files")) }
        again("redact", "Choose a PDF") { open("pdfredact", "Choose a PDF", pdf("letter.pdf", 1)); h.tap("Find personal details"); Thread.sleep(6000); h.tap("Redact & preview"); assertTrue(h.until(60, "Save to my files")) }
        again("protect", "Choose a PDF") { open("pdfprotect", "Choose a PDF", pdf("lock.pdf", 1)); assertTrue(h.until(30, "Password to open")); h.tap("Make a strong one for me"); h.tap("Protect"); assertTrue(h.until(60, "Save to my files")) }
        again("photos", "Choose a PDF") { open("pdfconvert", "Choose a PDF", pdf("three.pdf", 3)); assertTrue(h.until(30, "3 pages")); h.tap("Turn into photos"); assertTrue(h.until(60, "3 photos")) }
        again("text", "Choose a PDF") { open("pdfconvert", "Choose a PDF", pdf("three.pdf", 3)); assertTrue(h.until(30, "3 pages")); h.tap("Turn into text"); assertTrue(h.until(60, "Page 1. Call Maria")) }
        again("searchable", "Choose a PDF") { open("pdfsearchable", "Choose a PDF", pdf("three.pdf", 3)); assertTrue(h.until(40, "3 pages")); h.tap("Make it searchable"); assertTrue(h.until(120, "Save to my files")) }
        again("zip", "Add files") { open("zipmaker", "Add files", asset("letter.jpg"), asset("receipt1.jpg")); assertTrue(h.until(15, "2 files")); h.tap("Make zip"); assertTrue(h.until(40, "Save to my files")) }
        assertEquals(emptyList<String>(), out)
    }
    /** Most of its middle is gone, so an export waits for a frame that never comes: it is given up and said, and another can be chosen. */
    @Test fun aVideoThatNeverFinishesIsGivenUp() {
        fresh("post"); h.ctx.getSharedPreferences("post", 0).edit().clear().commit(); val bad = File(h.room, "holes.mp4").also { f -> val b = asset("located.mp4").readBytes(); for (i in b.size / 6 until b.size * 5 / 6) b[i] = 0; f.writeBytes(b) }
        h.offer = listOf(bad); h.open("post"); h.tap("Choose a video"); val said = h.until(1200, "couldn't be made"); h.shot("holes"); assertTrue("it says it couldn't", said); assertTrue("another can be chosen", h.find("Choose a different video") != null)
    }
}
