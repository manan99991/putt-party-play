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

/** Faults whose repair had only been read, privacy and lost work first: the scrubber, the photo page, shared files and the cleaner. */
@RunWith(AndroidJUnit4::class)
class LeftoversPhotosOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands; private val added = ArrayList<Uri>()
    @Before fun up() { androidx.test.uiautomator.Configurator.getInstance().waitForIdleTimeout = 500; h = Hands(); com.handytools.app.tools.pdf.PdfCore.init(h.ctx); inst.runOnMainSync { com.handytools.app.tools.PickLine.clear() } }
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

    private fun located(n: String) = asset("person.jpg", n).also { f -> ExifInterface(f.path).apply { setLatLong(41.78, -88.15); setAttribute(ExifInterface.TAG_MAKE, "TestPhone"); saveAttributes() }; assertTrue("the test's photo has a place", ExifInterface(f.path).latLong != null) }
    private fun pick(route: String, button: String, vararg f: File) { fresh(route); h.offer = f.toList(); h.open(route); h.tap(button); Thread.sleep(2500) }

    /** Was: a switch for it that changed nothing. The copy never carries the place now, and there is no switch that says otherwise. */
    @Test fun aScrubbedPhotoNeverCarriesItsPlace() {
        pick("scrubber", "Pick photos", located("place.jpg")); assertTrue("it warns", h.until(40, "This photo contains your location")); h.shot("scrub-place")
        assertTrue("no switch", h.ui.findObjects(By.textContains("Strip location")).isEmpty())
        h.tap("Share"); Thread.sleep(4000); val out = h.got.last(); assertTrue(BitmapFactory.decodeFile(out.path) != null)
        assertEquals("the place", null, ExifInterface(out.path).latLong); assertEquals("the phone's name", null, ExifInterface(out.path).getAttribute(ExifInterface.TAG_MAKE))
    }
    private fun kept(): Int = h.ctx.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf("_id"), null, null, null)!!.use { it.count }
    @Test fun saveKeepsEveryPhotoLikeShareAll() {
        pick("scrubber", "Pick photos", located("one.jpg"), asset("receipt1.jpg", "two.jpg")); assertTrue(h.until(60, "Photo 2")); val n = kept()
        h.tap("Save all"); assertTrue(h.until(40, "Saved to Photos")); assertEquals("both are in Photos", n + 2, kept()); h.shot("scrub-save-all")
        h.tap("Share all"); Thread.sleep(5000); assertEquals("both are shared", 2, h.got.size)
    }
    @Test fun aFingerOnThePhotoScrollsAndPaintsNothing() {
        pick("scrubber", "Pick photos", asset("person.jpg")); assertTrue(h.until(40, "Hiding ")); h.shot("scrub-ready")
        assertTrue("the photo's own lines are in sight after choosing", h.ui.findObjects(By.descContains("Scrubbed preview")).any { it.visibleBounds.height() > 300 })
        fun areas() = h.ui.findObjects(By.textContains("Hiding ")).firstOrNull()?.text
        h.find("Hiding "); val was = areas()
        val p = h.ui.findObject(By.descContains("Scrubbed preview")).visibleBounds; h.ui.swipe(p.centerX(), p.centerY() + p.height() / 5, p.centerX(), p.centerY() - p.height() / 5, 20); Thread.sleep(1200)
        val moved = h.ui.findObject(By.descContains("Scrubbed preview"))?.visibleBounds; h.find("Hiding "); assertEquals("nothing painted", was, areas()); assertTrue("the page moved: $p to $moved", moved != p); assertFalse(h.says("Clear my brush strokes"))
        h.tap("Hide more with your finger"); h.find("Brush on"); val q = h.ui.findObject(By.descContains("Scrubbed preview")).visibleBounds; h.ui.swipe(q.left + 60, q.centerY(), q.left + 200, q.centerY(), 20); assertTrue("with the brush it does", h.find("Clear my brush strokes") != null)
    }
    @Test fun aDamagedPhotoIsSaidOnTheScrubber() {
        pick("scrubber", "Pick photos", asset("person.jpg"), damaged()); assertTrue("one of two", h.until(60, "One photo couldn't be opened")); assertFalse("not taken as a photo", h.says("Photo 2")); h.shot("scrub-damaged")
        pick("scrubber", "Pick photos", damaged()); assertTrue("on its own", h.until(40, "Couldn't open")); h.shot("scrub-damaged-alone")
    }
    @Test fun aVideoOffersNoStyles() { h.offer = listOf(asset("located.mp4")); fresh("scrubber"); h.open("scrubber"); h.tap("Video"); assertTrue(h.until(20, "Video ready to scrub")); assertTrue(h.find("Hide faces") != null); for (w in listOf("Pixelate", "Emoji", "Style")) assertTrue("$w is offered", h.find(w) == null); h.shot("scrub-video-nostyle") }

    @Test fun aDamagedPhotoIsSaidEverywhere() {
        pick("media", "Choose photo", damaged()); assertTrue("Photo Studio", h.until(30, "This photo is damaged")); h.shot("damaged-media")
        pick("identify", "Choose a photo", damaged()); assertTrue("Identify", h.until(30, "This photo is damaged")); assertFalse(h.says("Sky")); h.shot("damaged-identify")
        val junk = File(h.room, "junk.jpg").also { it.writeText("not a picture") }; pick("sorted", "Photo", junk); assertTrue("Receipts & Bills", h.until(30, "Couldn't open that image")); h.shot("damaged-sorted")
    }
    @Test fun theResultOfOneJobIsNotLeftForTheNext() {
        pick("media", "Choose photo", asset("person.jpg")); assertTrue(h.until(15, "What's it for?")); h.tap("Make it smaller"); h.tap("720p"); h.ui.findObjects(By.text("Shrink")).maxBy { it.visibleBounds.top }.click(); assertTrue(h.until(60, "Done ·"))
        for (t in listOf("Black out text", "Redact")) if (h.find(t) != null) { h.tap(t); break }; Thread.sleep(1200); h.shot("media-next-job"); assertTrue("Done stays", h.find("Done ·") == null); assertTrue("the result's Save stays", h.find("Share") == null)
    }
    @Test fun theSizeBoxIsWhole() {
        pick("media", "Choose photo", asset("person.jpg")); assertTrue(h.until(15, "What's it for?")); h.tap("Passport or ID photo"); h.tap("Crop to passport size"); assertTrue(h.until(150, "QUICK CHECK||Quick check||Done ·")); assertTrue(h.find("@300dpi") != null)
        val said = ocr(); h.shot("size-box"); assertTrue("2x2 in @300dpi is cut: $said", said.replace(" ", "").contains("300dpi")); h.tap("Make print sheet"); assertTrue(h.until(60, "copies")); for (k in 0 until 6) { val o = h.ui.findObjects(By.textContains("copies")).firstOrNull { it.text.startsWith("4×6") }; if (o != null && o.visibleBounds.top > 500) break; h.swipe(false) }; val two = ocr(); h.shot("size-box-sheet"); assertTrue("copies is cut: $two", two.lines().count { it.contains("copies") } >= 1)
    }
    @Test fun theGifPlays() {
        fresh("media"); h.offer = listOf(asset("long.mp4")); h.open("media"); h.tap("Video"); Thread.sleep(3000); h.tap("Convert"); h.tap("Video → GIF"); Thread.sleep(1000); h.shot("gif-before"); h.find("Convert"); Thread.sleep(1000); h.ui.findObjects(By.text("Convert")).maxBy { it.visibleBounds.top }.click(); val end = System.currentTimeMillis() + 400_000; while (h.says("Converting") && System.currentTimeMillis() < end) Thread.sleep(1000); val made = h.find("GIF ready") != null; h.shot("gif-after"); assertTrue("made", made); h.find("Choose photo"); Thread.sleep(1500)
        fun look(): IntArray { val b = inst.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false); return IntArray(40 * 40) { b.getPixel(b.width / 5 + (it % 40) * b.width * 3 / 200, b.height / 8 + (it / 40) * b.height / 100) } }
        val a = look(); var most = 0; repeat(8) { Thread.sleep(350); val b = look(); most = maxOf(most, a.indices.count { a[it] != b[it] }) }; h.shot("gif-plays"); assertTrue("the picture stands still ($most of ${a.size} points changed)", most > 20)
    }
    /** Every word of these buttons is really drawn, at the usual size and at the largest. */
    @Test fun buttonWordsAreWhole() {
        val out = ArrayList<String>()
        for (scale in listOf("1.0", "2.0")) { sh("settings put system font_scale $scale"); Thread.sleep(2500)
            for ((route, words) in listOf("scrubber" to listOf("Pick photos", "Camera", "Video"), "media" to listOf("Choose photo", "Video", "Take a photo"), "cards" to listOf("Choose card photos"), "scancsv" to listOf("Choose a photo or screenshot"), "docs" to listOf("Capture"), "identify" to listOf("Choose a photo"))) {
                fresh(route); h.open(route); if (h.find(words[0]) == null) { out += "$route $scale: no ${words[0]}"; continue }; val said = ocr().lowercase(); h.shot("buttons-$route-$scale")
                for (w in words) if (h.ui.findObjects(By.text(w)).any { it.visibleBounds.bottom < h.ui.displayHeight * 0.95 }) for (x in w.lowercase().split(" ")) if (x.length > 2 && !said.contains(x)) out += "$route $scale: '$x' of '$w'" } }
        assertEquals(emptyList<String>(), out)
    }
    @Test fun sharingAFileSpeaksPlainAndroid() {
        fresh("share"); h.offer = listOf(asset("letter.jpg")); h.open("share"); h.tap("Photo"); assertTrue(h.until(30, "Send another way")); Thread.sleep(6000); h.find("Send another way"); val r = h.ui.findObjects(By.text("Send another way")).first().visibleBounds; Thread.sleep(800); val shot = inst.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false); val part = Bitmap.createBitmap(shot, 0, (r.top - 30).coerceAtLeast(0), shot.width, r.height() + 60); val said = runBlocking { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(part, 0)).await().text }; h.shot("share-other-way"); assertTrue("the button is whole: $said", Regex("(?i)send\\s*another\\s*way").containsMatchIn(said)); assertTrue("AirDrop is Apple's", h.find("AirDrop") == null)
        h.ui.findObjects(By.text("Send another way")).first().click(); Thread.sleep(2500); assertTrue("it hands the file on", h.got.isNotEmpty())
    }

    // ---- a file shared into Tenzy
    private fun share(f: File, mime: String) { h.ctx.startActivity(Intent(Intent.ACTION_SEND).setClass(h.ctx, MainActivity::class.java).setType(mime).putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(h.ctx, h.ctx.packageName + ".fileprovider", f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); Thread.sleep(5000) }
    private fun contract(): File { val f = File(h.room, "contract.pdf"); val d = android.graphics.pdf.PdfDocument(); for (n in 1..2) { val g = d.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(612, 792, n).create()); g.canvas.drawText("Rental contract, page $n. The rent is due on the first of the month.", 72f, 90f, Paint().apply { textSize = 14f }); d.finishPage(g) }; f.outputStream().use { d.writeTo(it) }; d.close(); return f }
    @Test fun aJobsNameRunsItAndTheResultHasARealName() {
        val c = com.handytools.app.tools.builder.ChainTemplates.all.first { it.start == com.handytools.app.tools.builder.Kind.PDF && it.steps.any { s -> s.block == com.handytools.app.tools.builder.Block.WATERMARK || s.block.name.contains("PDF") } && !it.combine && it.steps.none { s -> s.block.name.contains("TEXT") || s.block.name.contains("SUM") } }; log("job: ${c.name}")
        share(contract(), "application/pdf"); assertTrue("what was shared is named", h.until(30, "contract")); h.shot("shared-pdf"); h.tap(c.name); assertTrue("a tap on the name runs it", h.until(90, "Save or share")); h.shot("shared-pdf-ran")
        h.tap("Save or share"); Thread.sleep(2500); val n = h.got.last().name.substringAfter("-"); log("result is called: $n"); assertFalse("called $n", n.contains("Tenzy-result"))
    }
    @Test fun eachReadyJobSaysWhatItDoes() {
        val all = com.handytools.app.tools.builder.ChainTemplates.all; fun line(id: String) = all.first { it.id == id }.line
        assertEquals("All of them in one picture", line("photo-collage")); assertEquals("One moving picture", line("photos-gif")); assertEquals("All in one PDF, in this order", line("pdf-join")); assertEquals("Both on one page", all.first { it.onePage }.line)
    }
    @Test fun aDamagedPhotoSharedInIsSaid() { share(damaged(), "image/jpeg"); h.shot("shared-damaged"); assertTrue("it says so", h.says("This photo is damaged") && h.find("Tools for a photo") == null) }
    @Test fun aPersonIsNotAReceipt() { share(asset("person.jpg"), "image/jpeg"); assertTrue("the photo's name", h.until(20, "person")); h.shot("shared-person"); assertFalse(h.says("Read this receipt") || h.says("Keep this receipt")) }

    // ---- the cleaner
    private fun add(name: String, folder: String, bytes: ByteArray, video: Boolean = false) {
        val to = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val u = h.ctx.contentResolver.insert(to, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, if (video) "video/mp4" else "image/jpeg"); put(MediaStore.MediaColumns.RELATIVE_PATH, folder) })!!
        h.ctx.contentResolver.openOutputStream(u)!!.use { o -> o.write(bytes); if (video) { val none = ByteArray(1_000_000); repeat(110) { o.write(none) } } }; added += u
    }
    private fun picture(n: Int): ByteArray { val b = Bitmap.createBitmap(500, 700, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.rgb(50 * n, 120, 220 - 40 * n)); c.drawText("$n", 60f + 90 * n, 400f, Paint().apply { color = Color.WHITE; textSize = 260f }); return java.io.ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray() }
    @Test fun cleanerCountsPhotosNotStorageAndPicksNothingUnasked() {
        repeat(3) { add("shot$it.jpg", "Pictures/Screenshots", picture(it + 1)) }; val clip = asset("long.mp4").readBytes(); add("big.mp4", "Movies/Leftovers", clip, true); Thread.sleep(4000)
        h.open("cleanup"); h.tap("Scan photos"); assertTrue(h.until(120, "Checked all")); h.shot("clean-counts"); assertTrue("photos and videos counted", h.ui.findObjects(By.textContains("Checked all")).any { Regex("Checked all \\d+ photos and [1-9]\\d* videos").containsMatchIn(it.text) }); assertFalse("no storage called photos", h.says("scanned"))
        assertTrue("screenshots are listed", h.find("Screenshots") != null); fun review(t: String) { h.find(t); Thread.sleep(1500); val y = h.ui.findObject(By.text(t)).visibleBounds.centerY(); h.ui.findObjects(By.desc("Review")).minBy { kotlin.math.abs(it.visibleBounds.centerY() - y) }.click(); Thread.sleep(2500) }
        review("Screenshots"); assertTrue(h.until(60, "Nothing selected")); assertFalse("three are few: none is ticked, and it doesn't say so", h.says("already selected")); h.shot("clean-shots"); h.ui.pressBack(); Thread.sleep(1000); h.open("cleanup"); h.tap("Scan photos"); assertTrue(h.until(120, "Checked all"))
        if (h.find("Large videos") != null) { review("Large videos"); assertTrue("no video is ticked", h.until(20, "Nothing selected")); h.shot("clean-videos") } else org.junit.Assert.fail("the big video isn't listed")
    }
    @Test fun quickSortKeepsClearOfTheBarsAndBackStaysInCleaner() {
        h.open("cleanup"); h.tap("Quick Sort"); Thread.sleep(1500); h.shot("quicksort-bars"); val t = h.ui.findObjects(By.text("Quick Sort")).first().visibleBounds; val r = h.ctx.resources; val bar = r.getDimensionPixelSize(r.getIdentifier("status_bar_height", "dimen", "android")); val nav = r.getDimensionPixelSize(r.getIdentifier("navigation_bar_height", "dimen", "android"))
        assertTrue("title at ${t.top}, clock ends at $bar", t.top >= bar); val full = inst.uiAutomation.takeScreenshot().height; for (c in h.ui.findObjects(By.text("Close"))) assertTrue("Close at ${c.visibleBounds.bottom} of $full, bar $nav", c.visibleBounds.bottom <= full - nav)
        h.ui.pressBack(); Thread.sleep(1200); assertTrue("still in the cleaner", h.says("Free up space"))
    }
    /** Android itself says when a file is read on the screen's own thread: opening a paper, and the pictures of a search, never is. */
    @Test fun picturesAreNotOpenedOnTheScreensThread() {
        val seen = java.util.Collections.synchronizedList(ArrayList<String>()); val run = java.util.concurrent.Executors.newSingleThreadExecutor()
        inst.runOnMainSync { android.os.StrictMode.setThreadPolicy(android.os.StrictMode.ThreadPolicy.Builder().detectDiskReads().penaltyListener(run) { v -> seen += android.util.Log.getStackTraceString(v) }.build()) }
        fun ours() = seen.filter { t -> Regex("SafeBitmap|loadThumb|MemoryEngine").containsMatchIn(t) }
        try { val p = asset("letter.jpg"); inst.runOnMainSync { com.handytools.app.SafeBitmap.decode(h.ctx, Uri.fromFile(p)) }; Thread.sleep(1000); assertTrue("the check itself sees one that is", ours().isNotEmpty()); seen.clear()
            pick("sorted", "Photo", asset("letter.jpg")); assertTrue(h.until(60, "Check it and fix anything")); Thread.sleep(1000); assertEquals("Receipts & Bills", emptyList<String>(), ours().map { it.take(1500) }); seen.clear()
            add("night.jpg", "Pictures/Leftovers", asset("letter.jpg").readBytes()); add("paper.jpg", "Pictures/Leftovers", asset("receipt1.jpg").readBytes()); Thread.sleep(2000); h.open("memory"); h.tap("Read my photos||Check for new photos||Read the rest||Keep reading"); assertTrue(h.until(200, "photos & videos read")); Thread.sleep(3000)
            h.find("Search"); h.type(0, "total"); h.tap("Search"); assertTrue(h.until(20, "Tap to open the photo")); Thread.sleep(2000); h.shot("memory-found"); val m = ours().filter { it.contains("loadThumb") || it.contains("BitmapFactory") }; assertEquals("Search My Photos", emptyList<String>(), m.map { it.take(1500) })
        } finally { inst.runOnMainSync { android.os.StrictMode.setThreadPolicy(android.os.StrictMode.ThreadPolicy.LAX) }; run.shutdown() }
    }
}
