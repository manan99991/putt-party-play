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

/** What was built on 23 and 24 December without a tap: Stop, Back and Start again on the pages that were left (24 Dec). */
@RunWith(AndroidJUnit4::class)
class TapsOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands
    private fun sh(c: String) { android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(c)).use { it.readBytes() } }
    private fun asset(n: String, to: String = n) = File(h.room, to).also { f -> inst.context.assets.open("tools-a/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun fresh(route: String) { inst.runOnMainSync { com.handytools.app.tools.KeptPages.drop(com.handytools.app.tools.KeptPages.of(h.ctx, route)) } }
    private fun log(s: String) { android.util.Log.i("NEWWORK", "NEWWORK| $s") }
    private fun open(route: String, tap: String, vararg f: File) { fresh(route); inst.runOnMainSync { com.handytools.app.tools.PickLine.clear() }; h.offer = f.toList(); h.open(route); h.tap(tap) }
    private fun sound(): File = File(h.room, "tone.wav").also { f -> val n = 44100 * 2; val b = java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(44100).putInt(88200).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2); for (i in 0 until n) b.putShort((8000 * Math.sin(i * 0.06)).toInt().toShort()); f.writeBytes(b.array()) }
    private fun m4a(): File = kotlinx.coroutines.runBlocking { File(h.room, "tone.m4a").also { o -> val e = androidx.media3.transformer.EditedMediaItem.Builder(androidx.media3.common.MediaItem.fromUri(Uri.fromFile(sound()))).build(); assertTrue(com.handytools.app.tools.studio.Reels.export(h.ctx, androidx.media3.transformer.Composition.Builder(listOf(androidx.media3.transformer.EditedMediaItemSequence(listOf(e)))).build(), o) { }) } }
    @Before fun up() { androidx.test.uiautomator.Configurator.getInstance().waitForIdleTimeout = 400; h = Hands(); com.handytools.app.tools.pdf.PdfCore.init(h.ctx); inst.runOnMainSync { com.handytools.app.tools.PickLine.clear() }
        for (p in listOf(android.Manifest.permission.CAMERA, android.Manifest.permission.RECORD_AUDIO)) inst.uiAutomation.grantRuntimePermission(h.ctx.packageName, p) }
    @After fun down() { h.close() }
    private fun pdf(name: String, n: Int): File { val f = File(h.room, name); val d = android.graphics.pdf.PdfDocument(); for (i in 1..n) { val g = d.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(612, 792, i).create()); g.canvas.drawText("Page $i. Call Maria on 630 555 0148 or write to maria@example.com", 72f, 120f, Paint().apply { textSize = 14f }); d.finishPage(g) }; f.outputStream().use { d.writeTo(it) }; d.close(); return f }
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


    /** Taps [t] as soon as it is there, without waiting for the page to be quiet. */
    private fun quick(t: String, secs: Int = 20) { val end = System.currentTimeMillis() + secs * 1000L; while (System.currentTimeMillis() < end) { h.ui.findObject(By.text(t))?.let { o -> runCatching { o.visibleBounds }.getOrNull()?.let { b -> h.ui.click(b.centerX(), b.centerY()); return } }; Thread.sleep(80) }; h.shot("noquick"); throw AssertionError("$t never came") }

    // ---- Stop
    @Test fun stopInTheGifMaker() {
        fresh("gifmaker"); h.offer = listOf(asset("film30.mp4")); h.open("gifmaker"); h.tap("HD"); h.tap("15 s"); h.tap("Smoothest"); h.tap("Choose a video"); quick("Stop"); Thread.sleep(1500); h.shot("gif-stopped")
        assertEquals("it's no longer at work", null, h.ui.findObject(By.text("Building GIF…"))); Thread.sleep(8000); assertFalse("nothing comes after all", h.says("GIF ready")); assertFalse(h.says("Couldn't read"))
        h.offer = listOf(asset("located.mp4")); h.tap("Small"); h.tap("4 s"); Thread.sleep(1000); if (h.says("Stop")) h.tap("Stop"); h.tap("Choose a video"); assertTrue("and it can be used again", h.until(120, "GIF ready")); h.shot("gif-after-stop")
    }
    @Test fun stopInMakeItTall() {
        fresh("videofx"); h.offer = listOf(asset("located.mp4")); h.open("videofx"); h.tap("Choose a video or photo"); Thread.sleep(5000); h.tap("Golden hour"); h.tap("Save the video"); assertTrue("the effect is on", h.until(300, "Make it tall")); h.tap("Make it tall for TikTok, Reels, Shorts")
        quick("Stop"); Thread.sleep(1500); h.shot("tall-stopped"); assertEquals(null, h.ui.findObject(By.text("Stop"))); Thread.sleep(20_000); assertTrue("nothing comes after all", h.find("Tall 9:16") == null); assertTrue("the video with its effect is still there", h.find("Share") != null); assertFalse(h.says("Couldn't make it tall"))
        h.tap("Make it tall for TikTok, Reels, Shorts"); val end = System.currentTimeMillis() + 300_000; while (System.currentTimeMillis() < end && h.find("Tall 9:16") == null) Thread.sleep(1000); assertTrue("and it can be made after all", h.find("Tall 9:16") != null); h.shot("tall-done")
    }
    @Test fun stopInTheReadyToPostCard() {
        val C = com.handytools.app.tools.builder.ChainStore; val was = C.load(h.ctx); try {
            C.save(h.ctx, listOf(com.handytools.app.tools.builder.Chain("taps-post", "Post my clip", listOf(com.handytools.app.tools.builder.Step(com.handytools.app.tools.builder.Block.POST_TO, mapOf("platform" to "tiktok"))))))
            h.offer = listOf(asset("located.mp4")); h.open("builder"); h.tap("My tools"); assertTrue("the saved tool is there", h.find("Post my clip") != null); h.tap("Run"); h.tap("Choose videos"); quick("Stop", 60); Thread.sleep(1000); h.shot("ready-stopped")
            assertTrue("Try again", h.find("Try again") != null); Thread.sleep(15_000); assertFalse("nothing comes after all", h.says("Get TikTok") || h.says("Open TikTok")); h.tap("Try again"); assertTrue("and then it is made", h.until(300, "Get TikTok||Open TikTok")); h.shot("ready-done")
        } finally { C.save(h.ctx, was) }
    }
    @Test fun stopWhilePuttingOnACover() {
        h.ctx.getSharedPreferences("post", 0).edit().clear().commit(); fresh("post"); h.offer = listOf(asset("located.mp4")); h.open("post"); h.tap("Choose a video"); assertTrue(h.until(400, "Post on||Get ")); assertTrue("the covers", h.find("Cover 3") != null); h.tap("Cover 3"); quick("Stop"); Thread.sleep(1500); h.shot("cover-stopped")
        assertEquals(null, h.ui.findObject(By.text("Stop"))); assertTrue("the video is still ready", h.find("Share another way") != null); Thread.sleep(8000); assertFalse(h.says("The cover couldn't be put on")); h.tap("Cover 2"); Thread.sleep(2000); val end = System.currentTimeMillis() + 200_000; while (System.currentTimeMillis() < end && h.says("Getting it ready")) Thread.sleep(500)
        assertFalse("the second cover goes on", h.says("The cover couldn't be put on")); assertTrue(h.find("Share another way") != null); h.shot("cover-on")
    }

    // ---- Back
    private fun point(y: Double, x: Double = 0.5) { h.ui.click((h.ui.displayWidth * x).toInt(), (h.ui.displayHeight * y).toInt()); Thread.sleep(700) }
    @Test fun recordingsAskFirst() {
        asks("voice", "Save note") { open("voice", "Import", m4a()); assertTrue(h.until(40, "Save note")) }
        asks("audiomix", "Join into one||2 clips||tone") { open("audiomix", "Pick files", m4a(), sound()); Thread.sleep(4000); assertTrue(h.find("Join into one") != null) }
        asks("audioedit", "Make the clip") { open("audioedit", "Pick a file", m4a()); assertTrue(h.until(90, "Cut this part out")); h.tap("Cut this part out"); Thread.sleep(800) }
        asks("audiotags", "My own song") { open("audiotags", "Pick a file||Pick files", m4a()); assertTrue(h.until(120, "Artist")); Thread.sleep(3000); typeIn(0, "My own song") }
        asks("meetingnotes", "Follow-up email") { h.open("meetingnotes"); Thread.sleep(1500); val said = "The cabinets arrived on Tuesday but two doors are scratched. Sam will call the supplier by Friday. We agreed to push the countertop to next week."; val d = com.handytools.app.tools.audio.MeetingDigest.builtIn(said); val (a, b) = com.handytools.app.tools.audio.MeetingDigest.email(d, com.handytools.app.tools.audio.MeetingDigest.people(d), "our meeting")
            inst.runOnMainSync { com.handytools.app.tools.audio.AudioJobs.state("meetingnotes").result = com.handytools.app.tools.audio.AudioJobs.Result(emptyList(), "text/plain", d.headline, extra = com.handytools.app.tools.audio.MeetingOut("Team call", said, d, a, b)) }; assertTrue(h.until(20, "Summary||To-dos")) }
        done()
    }
    @Test fun picturesAndVideosAskFirst() {
        asks("procam", "Love it") { fresh("procam"); h.open("procam"); Thread.sleep(5000); h.tap("Photo"); Thread.sleep(3000); h.shot("cam"); h.tap("Take the best||Take the clearest||Freeze the action"); assertTrue("a photo was taken", h.until(40, "Love it")) }
        asks("measure", "Now tap||Tap its other end") { h.offer = listOf(asset("letter.jpg")); h.open("measure"); h.tap("From a photo"); h.tap("Pick a photo"); Thread.sleep(3000); assertTrue(h.find("Tap one end of the card") != null); val y = h.find("Tap one end of the card")!!.visibleBounds.bottom; h.ui.click(h.ui.displayWidth / 2, y + 300); Thread.sleep(900) }
        asks("videofx", "Save the video") { open("videofx", "Choose a video or photo", asset("located.mp4")); Thread.sleep(5000); h.tap("Golden hour"); Thread.sleep(1500) }
        done()
    }
    @Test fun listsAndPapersAskFirst() {
        asks("pricecheck", "4.50") { h.open("pricecheck"); Thread.sleep(1000); typeIn(1, "4.50"); typeIn(4, "3.20") }
        asks("pricewatch", "example.com") { h.open("pricewatch"); h.tap("Watch a page"); typeIn(0, "https://example.com/kettle") }
        asks("wallet", "Library card") { h.open("wallet"); h.tap("Add a card"); Thread.sleep(900); typeIn(0, "Library card") }
        val f = com.handytools.app.tools.receipts.ReceiptStore.file(h.ctx); val was = if (f.exists()) f.readBytes() else null
        try { f.delete(); open("receipts", "From Photos", asset("receipt1.jpg")); assertTrue(h.until(60, "Return window")); h.tap("Save"); Thread.sleep(2500)
            asks("claimpack", "It leaks at the seam") { fresh("receipts"); h.open("receipts"); val shop = com.handytools.app.tools.receipts.ReceiptStore.load(h.ctx).single().merchant; h.tap(shop); Thread.sleep(1500); assertTrue("the note", h.find("What's wrong") != null); typeIn(0, "It leaks at the seam") }
        } finally { if (was != null) f.writeBytes(was) else f.delete() }
        asks("shared receipts", "Check them, then add") { val u = arrayListOf(asset("receipt1.jpg"), asset("receipt1.jpg", "receipt2.jpg").also { x -> val b = BitmapFactory.decodeFile(x.path).copy(Bitmap.Config.ARGB_8888, true); Canvas(b).drawRect(0f, 0f, 40f, 40f, Paint().apply { color = Color.BLUE }); x.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } }).mapTo(ArrayList()) { FileProvider.getUriForFile(h.ctx, h.ctx.packageName + ".fileprovider", it) }
            h.ctx.startActivity(Intent(Intent.ACTION_SEND_MULTIPLE).setClass(h.ctx, MainActivity::class.java).setType("image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK).putParcelableArrayListExtra(Intent.EXTRA_STREAM, u)); assertTrue(h.until(120, "Read 1 receipt||Read 2 receipts")); val end = System.currentTimeMillis() + 150_000; while (System.currentTimeMillis() < end && h.says("Reading photo")) Thread.sleep(500); Thread.sleep(3000) }
        done()
    }
    @Test fun theVaultAsksFirst() {
        val v = com.handytools.app.tools.vault.VaultStore; val had = v.all(h.ctx).map { it.id }.toSet(); sh("locksettings set-pin 2468")
        try { asks("vault", "Locker code") { fresh("vault"); h.open("vault"); h.tap("Unlock"); Thread.sleep(2500); if (h.ui.findObject(By.text("Note")) == null) { sh("input text 2468"); sh("input keyevent 66"); Thread.sleep(2500) }; h.shot("vault-open"); h.tap("Note"); Thread.sleep(700); typeIn(0, "Locker code") }; done()
        } finally { v.all(h.ctx).filter { it.id !in had }.forEach { v.delete(h.ctx, it) }; sh("locksettings clear --old 2468") }
    }

    // ---- Start again
    @Test fun startAgainOnSignFormAndMarkUp() {
        val out = ArrayList<String>(); fun again(page: String, make: () -> Unit) { try { make(); h.tap("Start again"); Thread.sleep(1200); h.shot("again-$page"); if (h.find("Choose a PDF") == null || h.find("Start again") != null) out += page } catch (e: Throwable) { h.shot("again-broke-$page"); out += "$page: ${e.message}" } }
        val sig = File(h.ctx.filesDir, "signature.png"); val was = if (sig.exists()) sig.readBytes() else null
        try { again("sign") { sig.delete(); val f = File(h.room, "lease.pdf"); val d = android.graphics.pdf.PdfDocument(); val g = d.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(612, 792, 1).create()); g.canvas.drawText("Signature: ______________________    Date: ______________", 72f, 600f, Paint().apply { textSize = 14f }); d.finishPage(g); f.outputStream().use { d.writeTo(it) }; d.close()
            open("pdfsign", "Choose a PDF", f); assertTrue(h.until(20, "Draw your signature")); h.tap("Draw your signature"); Thread.sleep(800); val pad = h.find("Sign here with your finger")!!.visibleBounds; h.ui.swipe(pad.centerX() - 200, pad.centerY() + 40, pad.centerX() + 200, pad.centerY() - 40, 20); h.tap("Use this signature"); h.tap("Sign where it asks"); assertTrue(h.until(60, "Signed 1 places")); h.tap("Sign & preview"); assertTrue(h.until(60, "Save to my files")) }
        } finally { if (was != null) sig.writeBytes(was) else sig.delete() }
        again("form") { val f = File(h.room, "club.pdf"); com.tom_roush.pdfbox.pdmodel.PDDocument().use { d -> val p = com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle.LETTER); d.addPage(p); val form = com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm(d); d.documentCatalog.acroForm = form
                form.defaultResources = com.tom_roush.pdfbox.pdmodel.PDResources().apply { put(com.tom_roush.pdfbox.cos.COSName.getPDFName("Helv"), com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA) }; form.defaultAppearance = "/Helv 14 Tf 0 g"; val t = com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField(form).apply { partialName = "Full name"; defaultAppearance = "/Helv 14 Tf 0 g" }; form.fields.add(t)
                t.widgets[0].apply { rectangle = com.tom_roush.pdfbox.pdmodel.common.PDRectangle(150f, 600f, 300f, 30f); page = p; isPrinted = true }; p.annotations.add(t.widgets[0]); d.save(f) }
            open("pdfform", "Choose a PDF", f); assertTrue(h.until(20, "Fill & preview")); h.type(0, "Sam Taylor"); h.tap("Fill & preview"); assertTrue(h.until(60, "Save to my files")) }
        again("markup") { open("pdfannotate", "Choose a PDF", pdf("lease2.pdf", 1)); assertTrue(h.until(20, "Highlight")); Thread.sleep(2500); val b = h.find("Drag along the words")!!.visibleBounds; val y = b.top - 300; h.ui.swipe(300, y, 800, y + 40, 25); Thread.sleep(900); h.shot("markup-drawn"); h.tap("Apply & preview"); assertTrue(h.until(60, "Save to my files")) }
        assertEquals(emptyList<String>(), out)
    }
}
