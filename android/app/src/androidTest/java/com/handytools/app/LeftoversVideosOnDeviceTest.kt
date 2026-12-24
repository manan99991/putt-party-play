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

/** Faults whose repair had only been read: the pages that make a video. Saved means a new video in the phone, not only the word. */
@RunWith(AndroidJUnit4::class)
class LeftoversVideosOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands; private val added = ArrayList<Uri>()
    @Before fun up() { androidx.test.uiautomator.Configurator.getInstance().waitForIdleTimeout = 400; h = Hands(); com.handytools.app.tools.pdf.PdfCore.init(h.ctx); inst.runOnMainSync { com.handytools.app.tools.PickLine.clear() } }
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

    private fun videos(): Int = h.ctx.contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, arrayOf("_id"), null, null, null)!!.use { it.count }
    /** At work: words, a time and Stop in sight without moving the page. */
    private fun working(words: String, name: String) { assertTrue("$words in sight", run { val end = System.currentTimeMillis() + 12_000; var ok = false; while (!ok && System.currentTimeMillis() < end) { ok = inSight(words) && inSight("Stop"); Thread.sleep(150) }; ok }); h.shot("$name-working") }
    private fun savedByHand(name: String) { val n = videos(); h.tap("Save to Photos"); val said = h.until(60, "Saved to your videos") || h.find("Saved to your videos") != null; h.shot("$name-saving"); assertTrue("it says so", said); assertEquals("a new video on the phone", n + 1, videos()); h.shot("$name-saved") }
    @Test fun theReelIsInSightWhileMadeAndCanBeSaved() { fresh("beatreel"); h.offer = listOf(asset("located.mp4"), asset("person.jpg"), asset("letter.jpg")); h.open("beatreel"); h.tap("Choose"); Thread.sleep(6000); h.tap("15 s"); h.tap("Make my reel"); working("Cutting to the beat", "reel"); assertTrue("made", h.until(1500, "Post it||Save to Photos")); savedByHand("reel") }
    @Test fun theTrailerIsInSightWhileMadeAndCanBeSaved() { fresh("trailer"); h.offer = listOf(asset("located.mp4"), asset("person.jpg"), asset("letter.jpg")); h.open("trailer"); h.tap("Choose"); Thread.sleep(6000); h.tap("Make my trailer"); working("Making your trailer", "trailer"); val t0 = System.currentTimeMillis(); assertTrue("made", h.until(1400, "Save to Photos")); log("the trailer took ${(System.currentTimeMillis() - t0) / 1000} s"); savedByHand("trailer") }
    @Test fun theFunnyVideoCanBeSaved() { fresh("funny"); h.offer = listOf(asset("located.mp4")); h.open("funny"); h.tap("Choose a video"); assertTrue(h.until(40, "Which joke?")); h.tap("Make it"); assertTrue(h.until(400, "Save to Photos")); savedByHand("funny") }
    @Test fun animateSaysWhatItDoesAndHowLong() { fresh("animate"); h.offer = listOf(asset("person.jpg"), asset("letter.jpg"), asset("receipt1.jpg")); h.open("animate"); h.tap("Choose photos"); assertTrue(h.until(30, "3 photos")); h.tap("Make the video"); working("Making your video", "animate"); assertTrue("a time is shown", h.ui.findObjects(By.text(java.util.regex.Pattern.compile("About .* left|\\d+:\\d\\d"))).isNotEmpty() || h.until(20, "About ")); val end = System.currentTimeMillis() + 600_000; while (h.says("Making your video") && System.currentTimeMillis() < end) Thread.sleep(1000); Thread.sleep(2500); h.shot("animate-made"); val go = h.ui.findObjects(By.text("Make the video")).firstOrNull()?.visibleBounds; assertTrue("the page moved to the video: $go", go == null || go.bottom < h.ui.displayHeight * 0.6); assertTrue(h.find("Save to Photos") != null) }
    @Test fun aVideoIsShownWithItsLengthAndItsResultInSight() {
        fresh("video"); h.offer = listOf(asset("located.mp4")); h.open("video"); h.tap("Choose a video"); val bad = ArrayList<String>(); repeat(25) { h.ui.findObjects(By.textContains(" · ")).mapNotNull { runCatching { it.text }.getOrNull() }.filter { it.startsWith("0:00 · -") }.let { bad += it }; Thread.sleep(120) }; assertEquals("never 0:00 and a dash", emptyList<String>(), bad)
        h.tap("Speed"); h.tap("2×"); h.tap("Change the speed"); assertTrue(h.until(150, "Use this as the source")); Thread.sleep(1500); h.shot("video-result"); assertTrue("the result is in sight", inSight("Save") || inSight("Ready") || inSight("Use this as the source"))
    }
    @Test fun videoStudioShowsTheChosenVideo() {
        fresh("videofx"); h.offer = listOf(asset("located.mp4")); h.open("videofx"); h.tap("Choose a video||Choose video||Choose"); Thread.sleep(5000); h.shot("fx-chosen"); assertTrue("no slider before there is something to set", h.ui.findObjects(By.textContains("How much")).isEmpty())
        val b = inst.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false); val seen = HashSet<Int>(); for (y in b.height / 8 until b.height / 2 step 14) for (x in b.width / 5 until b.width * 4 / 5 step 14) { val p = b.getPixel(x, y); seen += (Color.red(p) / 24 shl 16) or (Color.green(p) / 24 shl 8) or (Color.blue(p) / 24) }; log("colours where the video should be: ${seen.size}"); assertTrue("a picture is shown (${seen.size} colours)", seen.size > 40)
    }
    @Test fun afterAVideoThatFailsAnotherCanBeChosen() {
        fresh("post"); h.ctx.getSharedPreferences("post", 0).edit().clear().apply(); val bad = File(h.room, "bad.mp4").also { f -> val b = asset("located.mp4").readBytes(); for (i in b.size / 6 until b.size * 5 / 6) b[i] = 0; f.writeBytes(b) }; h.offer = listOf(bad); h.open("post"); h.tap("Choose a video"); assertTrue("it says it failed", h.until(900, "couldn't be made")); h.shot("post-failed")
        val other = h.find("Choose a different video") ?: h.find("Choose a video"); assertTrue("another can be chosen", other != null)
        inst.runOnMainSync { com.handytools.app.tools.PickLine.clear() }; h.offer = listOf("a", "b", "c").map { asset("located.mp4", "$it.mp4") }; h.tap("Choose a different video||Choose a video"); assertTrue("three at once", h.until(60, "1 of 3")); h.shot("post-three")
    }
}
