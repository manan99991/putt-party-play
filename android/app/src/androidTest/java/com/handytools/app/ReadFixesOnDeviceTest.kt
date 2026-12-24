package com.handytools.app

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.tools.KeptPages
import com.handytools.app.tools.builder.RunHistory
import com.handytools.app.tools.power.ScrubberEngine
import com.handytools.app.tools.pricewatch.PageWatcher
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

/** Fixes that had only been read in the code, tapped through on a phone; and the two space pages to their very end, Android's own question answered. */
@RunWith(AndroidJUnit4::class)
class ReadFixesOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation()
    private lateinit var h: Hands
    private val added = ArrayList<Uri>()
    @Before fun up() { h = Hands(); inst.runOnMainSync { KeptPages.drop(KeptPages.of(h.ctx, "media")) }; RunHistory.clear(h.ctx) }
    @After fun down() { h.close(); added.forEach { u -> runCatching { h.ctx.contentResolver.delete(u, null, null) } } }
    private fun asset(n: String) = File(h.room, n).also { f -> inst.context.assets.open("tools-a/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun read(b: Bitmap): String = runBlocking { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(b, 0)).await().text }
    private fun faces(b: Bitmap): List<Rect> = runBlocking<List<Rect>> { com.google.mlkit.vision.face.FaceDetection.getClient().process(InputImage.fromBitmap(b, 0)).await().map { it.boundingBox } }

    @Test fun aCardNumberInFoursAndAWholePhoneNumberAreBlackedOut() {
        val f = File(h.room, "note.jpg"); val b = Bitmap.createBitmap(1400, 900, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 64f; color = Color.BLACK }
        listOf("Meeting notes for Tuesday", "Card 4111 1111 1111 1111", "Call (630) 555-0188 after lunch", "Bring the blue folder").forEachIndexed { i, s -> c.drawText(s, 90f, 160f + 170 * i, p) }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        h.offer = listOf(f); h.open("media"); h.tap("Choose photo"); assertTrue(h.until(15, "What's it for?")); h.shot("studio-question"); h.tap("Black out text"); h.tap("Find numbers & emails")
        assertTrue(h.until(40, "Boxed")); h.tap("Black it out"); assertTrue(h.until(40, "Done ·")); h.shot("redacted"); h.ui.pressBack(); Thread.sleep(2500)
        val out = RunHistory.files(h.ctx, RunHistory.all(h.ctx).first()).single(); val done = BitmapFactory.decodeFile(out.path); val said = read(done)
        // Not even the edge of a digit: down each column beside and through a number it is all paper or all black. A digit's edge would change on the way down.
        fun clean(row: Int, words: String, number: String) { val x0 = (90 + p.measureText(words)).toInt(); val x1 = (90 + p.measureText(words + number)).toInt(); val y = 160 + 170 * row - 22
            for (x in x0 - 3..x1 + 3) { val col = (-20..20).map { Color.red(done.getPixel(x, y + it)) }; assertTrue("$number shows at $x: $col", col.max() - col.min() < 70) }
            assertTrue("$number is covered", (x0 + 4..x1 - 4 step 3).count { Color.red(done.getPixel(it, y)) < 60 } > (x1 - x0) / 3 * 6 / 10) }
        clean(1, "Card ", "4111 1111 1111 1111"); clean(2, "Call ", "(630) 555-0188")
        assertTrue(said, said.contains("Tuesday") && said.contains("folder")); assertFalse("digits left: $said", Regex("\\d{3}").containsMatchIn(said))
    }
    @Test fun thePassportSheetIsGoneWhenAnotherJobIsChosen() {
        h.offer = listOf(asset("person.jpg")); h.open("media"); h.tap("Choose photo"); assertTrue(h.until(15, "What's it for?")); h.tap("Passport or ID photo"); h.tap("Crop to passport size")
        assertTrue(h.until(150, "QUICK CHECK||Quick check||Done ·")); assertTrue(h.find("passport.jpg") != null); h.shot("passport-done"); h.tap("Fix a photo"); Thread.sleep(1000)
        assertFalse("the passport's Save stays behind", h.says("passport.jpg")); h.shot("passport-then-fix")
    }
    @Test fun aPixelatedFaceIsNobody() {
        val b = BitmapFactory.decodeFile(asset("person.jpg").path); val f = runBlocking { ScrubberEngine.detectFaces(b) }; assertTrue("the test's photo has a face", f.isNotEmpty())
        val out = ScrubberEngine.scrub(b, f, ScrubberEngine.HideStyle.PIXELATE); assertTrue("a face can still be found", faces(out).isEmpty() && runBlocking { ScrubberEngine.detectFaces(out) }.isEmpty())
        out.compress(Bitmap.CompressFormat.JPEG, 85, File(File(h.ctx.filesDir, "shots").also { it.mkdirs() }, "pixelated.jpg").outputStream())
    }
    @Test fun oneCardIsThePersonNotTheCompany() {
        h.offer = listOf(asset("card1.jpg")); h.open("scancsv"); h.tap("Choose a photo or screenshot"); assertTrue(h.until(60, "Maria Lopez")); h.shot("card-datagrab")
        assertTrue(h.ui.findObjects(By.clazz("android.widget.EditText")).first().text.contains("Maria Lopez"))
        h.offer = listOf(asset("card1.jpg")); h.open("cards"); h.tap("Choose card photos"); assertTrue(h.until(60, "Maria Lopez")); assertTrue(h.says("Brightwave Solar")); h.shot("card-cards")
    }
    @Test fun aPageWithNoPriceIsNotWatched() {
        val before = PageWatcher.load(h.ctx).size
        h.open("pricewatch"); h.tap("Watch a page"); h.type(0, "https://example.com"); h.tap("changes at all"); h.tap("Start watching"); h.ui.wait(Until.findObject(By.text("Allow")), 3000)?.click()
        assertTrue("it says so", h.until(40, "No number found||No price||couldn't")); h.shot("pricewatch-none"); assertEquals(before, PageWatcher.load(h.ctx).size)
    }
    /** Upside down, a page is found and turned; the ones the right way up are left alone. */
    @Test fun onlyTheUpsideDownPageIsTurned() {
        val f = File(h.room, "mixed.pdf"); val d = android.graphics.pdf.PdfDocument(); val p = Paint().apply { textSize = 26f }
        for (i in 1..3) { val g = d.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(612, 792, i).create()); if (i == 2) g.canvas.rotate(180f, 306f, 396f)
            listOf("Rental agreement for the apartment", "The rent is due monthly on the first", "Please keep this letter with your papers", "Signed by both parties in December").forEachIndexed { k, s -> g.canvas.drawText(s, 72f, 100f + 60 * k, p) }; d.finishPage(g) }
        f.outputStream().use { d.writeTo(it) }; d.close()
        h.offer = listOf(f); h.open("pdfpages"); h.tap("Choose a PDF"); assertTrue(h.until(30, "3 pages")); h.tap("Fix upside-down pages"); assertTrue(h.until(60, "Turned 1 page")); h.shot("pages-turned")
    }
    /** The corners by hand: dragged in, the page is cut to them. A PDF comes in as pages, and pages go out as pictures. */
    @Test fun aScanCutByHand() {
        h.offer = listOf(asset("receipt1.jpg")); h.open("docs"); h.tap("Scan"); h.tap("Library"); Thread.sleep(8000); h.tap("Fix the edges"); assertTrue(h.until(20, "Drag the corners")); h.shot("scan-corners")
        h.find("Top left corner")!!.let { o -> val b = o.visibleBounds; h.ui.swipe(b.centerX(), b.centerY(), b.centerX() + 120, b.centerY() + 120, 20) }; Thread.sleep(500); h.shot("scan-corners-moved")
        h.tap("Use these edges"); Thread.sleep(2000); assertTrue(h.find("Use the whole photo") != null); h.shot("scan-cut"); h.tap("Pages as JPGs instead"); assertTrue(h.until(40, "Scan page 1")); h.shot("scan-jpgs"); h.tap("Close")
    }

    // ---- Shrink Videos, Shrink Photos and Free up space, to the end
    private fun inGallery(u: Uri): Boolean = h.ctx.contentResolver.query(u, arrayOf("_id"), null, null, null)?.use { it.count > 0 } ?: false
    private fun inBin(u: Uri, table: Uri): Boolean = h.ctx.contentResolver.query(table, arrayOf("_id"), Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY) }, null)
        ?.use { c -> var y = false; while (c.moveToNext()) if (c.getLong(0) == android.content.ContentUris.parseId(u)) y = true; y } ?: false
    private fun add(f: File, mime: String, table: Uri): Uri {
        val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, f.name); put(MediaStore.MediaColumns.MIME_TYPE, mime); put(MediaStore.MediaColumns.RELATIVE_PATH, if (mime.startsWith("video")) "Movies/Heavy" else "Pictures/Heavy") }
        val u = h.ctx.contentResolver.insert(table, v)!!; h.ctx.contentResolver.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) } }; added += u; Thread.sleep(3000); return u
    }
    private fun shrink(route: String, find: String, u: Uri, table: Uri, name: String) {
        h.open(route); h.tap(find); h.ui.wait(Until.findObject(By.textStartsWith("Allow all")), 3000)?.click()
        assertTrue("found", h.until(40, name)); h.shot("$route-found"); h.tap("Shrink 1||Shrink 2||Shrink 3"); h.ui.wait(Until.findObject(By.text("Allow")), 4000)?.click()
        assertTrue("made", h.until(300, "You'll get back")); h.shot("$route-made"); assertTrue("the original waits for the answer", inGallery(u))
        h.tap("Keep the smaller copy||smaller copies"); val yes = h.ui.wait(Until.findObject(By.text("Allow")), 20_000); assertTrue("Android asks", yes != null); h.shot("$route-android-asks"); yes.click()
        assertTrue("done", h.until(20, "reclaimed")); h.shot("$route-done"); assertTrue("the original is in the bin, not gone", inBin(u, table))
    }
    private fun heavyPhoto() = File(h.room, "heavy.jpg").also { f ->
        val b = Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888); val r = java.util.Random(7); val c = Canvas(b)
        c.drawPaint(Paint().apply { shader = android.graphics.LinearGradient(0f, 0f, 4000f, 3000f, Color.rgb(40, 90, 160), Color.rgb(240, 180, 90), android.graphics.Shader.TileMode.CLAMP) })
        repeat(9000) { c.drawCircle(r.nextInt(4000).toFloat(), r.nextInt(3000).toFloat(), 8f + r.nextInt(30), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(90, r.nextInt(255), r.nextInt(255), r.nextInt(255)) }) }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 100, it) }
    }
    @Test fun shrinkPhotosToTheEnd() { val f = heavyPhoto(); shrink("shrinkphotos", "Find big photos", add(f, "image/jpeg", MediaStore.Images.Media.EXTERNAL_CONTENT_URI), MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "heavy") }
    @Test fun freeUpSpaceToTheEnd() { val f = heavyPhoto(); shrink("reclaim", "Find the biggest", add(f, "image/jpeg", MediaStore.Images.Media.EXTERNAL_CONTENT_URI), MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "heavy") }
    @Test fun shrinkVideosToTheEnd() {
        val pic = heavyPhoto(); val f = File(h.room, "heavy.mp4")
        runBlocking {
            val item = androidx.media3.common.MediaItem.Builder().setUri(Uri.fromFile(pic)).setImageDurationMs(6_000).build()
            val e = androidx.media3.transformer.EditedMediaItem.Builder(item).setFrameRate(30).setEffects(androidx.media3.transformer.Effects(emptyList(), listOf(
                androidx.media3.effect.Presentation.createForWidthAndHeight(1280, 720, androidx.media3.effect.Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)))).build()
            val why = com.handytools.app.tools.power.VideoJob.run(h.ctx, emptyList(), f, {}) { l -> androidx.media3.transformer.Transformer.Builder(h.ctx).setMaxDelayBetweenMuxerSamplesMs(60_000).addListener(l).build().also { it.start(
                androidx.media3.transformer.Composition.Builder(listOf(androidx.media3.transformer.EditedMediaItemSequence(listOf(e)))).build(), f.absolutePath) } }
            assertEquals(null, why)
        }
        // The page looks for 25 MB and more, which an emulator can't film: an empty box, allowed in every MP4, fills it up.
        val pad = 27_000_000 - f.length().toInt(); java.io.FileOutputStream(f, true).use { o -> o.write(java.nio.ByteBuffer.allocate(8).putInt(pad).put("free".toByteArray()).array()); val z = ByteArray(1 shl 16); var n = pad - 8; while (n > 0) { val k = minOf(n, z.size); o.write(z, 0, k); n -= k } }
        android.util.Log.i("NEWWORK", "NEWWORK| heavy video ${f.length()}")
        shrink("shrinkvideos", "Find big videos", add(f, "video/mp4", MediaStore.Video.Media.EXTERNAL_CONTENT_URI), MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "heavy")
    }
}
