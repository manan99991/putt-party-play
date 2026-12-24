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
import android.media.MediaMetadataRetriever
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.tools.KeptPages
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await

/** Privacy Scrubber: what leaves the page says nothing of where it was made, and a clip of a minute and a half is covered from end to end. */
@RunWith(AndroidJUnit4::class)
class ScrubLongOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands
    @Before fun up() { h = Hands(); inst.runOnMainSync { KeptPages.drop(KeptPages.of(h.ctx, "scrubber")) } }
    @After fun down() { h.close() }
    private fun asset(n: String) = File(h.room, n).also { f -> inst.context.assets.open("tools-a/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun faces(b: Bitmap): Int = runBlocking { com.google.mlkit.vision.face.FaceDetection.getClient().process(InputImage.fromBitmap(b, 0)).await().size }
    private fun digits(b: Bitmap): Int = runBlocking { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(b, 0)).await().text }.count { it.isDigit() }
    private fun place(f: File) = MediaMetadataRetriever().run { setDataSource(f.path); extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION).also { release() } }
    private fun <T> frames(f: File, times: List<Double>, see: (Bitmap) -> T): List<Pair<Double, T>> = MediaMetadataRetriever().run { setDataSource(f.path); times.map { t -> t to see(getFrameAtTime((t * 1e6).toLong(), MediaMetadataRetriever.OPTION_CLOSEST)!!) }.also { release() } }

    /** Stop goes when it ends; what it made stands further down the page. */
    private fun ends(secs: Int): Boolean { val end = System.currentTimeMillis() + secs * 1000L; while (System.currentTimeMillis() < end) { if (!h.says("Stop")) { Thread.sleep(1500); if (!h.says("Stop")) return h.find("Watch it through") != null }; Thread.sleep(1000) }; return false }

    @Test fun thePhotoForgetsWhereItWasTaken() {
        val f = asset("person.jpg")
        ExifInterface(f.path).apply { setLatLong(41.7853, -88.1473); setAttribute(ExifInterface.TAG_MAKE, "Google"); setAttribute(ExifInterface.TAG_MODEL, "Pixel 9"); setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:12:20 10:11:12"); saveAttributes() }
        assertTrue("the test's photo knows where it was", ExifInterface(f.path).latLong != null)
        fun nothing(e: ExifInterface, what: String) { assertTrue("$what: a place", e.latLong == null)
            for (t in listOf(ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_DATESTAMP, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_DATETIME_ORIGINAL)) assertEquals("$what: $t", null, e.getAttribute(t)) }
        h.offer = listOf(f); h.open("scrubber"); h.tap("Pick photos"); assertTrue("it says the photo carries a place", h.until(30, "This photo contains your location")); h.shot("scrub-place")
        h.tap("Save"); assertTrue(h.until(30, "Saved to Photos"))
        val q = h.ctx.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf("_id", "_data"), "_display_name LIKE 'Scrubbed-%'", null, "_id DESC")!!.use { c -> assertTrue("in the gallery", c.moveToFirst()); c.getString(1) }
        nothing(ExifInterface(q), "saved"); assertFalse("nor anywhere in the file", String(File(q).readBytes(), Charsets.ISO_8859_1).contains("Pixel 9"))
        h.tap("Share"); Thread.sleep(3000); nothing(ExifInterface(h.got.last().path), "shared")
    }
    @Test fun theVideoForgetsWhereItWasFilmed() {
        val f = asset("located.mp4"); assertTrue("the test's clip knows where it was: ${place(f)}", place(f).orEmpty().startsWith("+41.78"))
        h.offer = listOf(f); h.open("scrubber"); h.tap("Video"); Thread.sleep(2000); h.tap("Scrub video"); assertTrue(ends(400)); h.shot("scrub-video-place"); h.tap("Share"); Thread.sleep(3000)
        val out = h.got.last(); assertEquals(null, place(out)); assertFalse(String(out.readBytes(), Charsets.ISO_8859_1).contains("41.78"))
    }
    /** A face that wanders and goes away twice, a phone number that comes and goes, for ninety seconds. */
    @Test fun aLongClipIsCoveredToTheEnd() {
        val f = asset("long.mp4"); val times = (0..44).map { 0.6 + it * 2.0 }
        val before = frames(f, times) { faces(it) to digits(it) }; assertTrue("faces in the test's clip", before.count { it.second.first > 0 } >= 30); assertTrue("numbers in it", before.count { it.second.second >= 7 } >= 15)
        h.offer = listOf(f); h.open("scrubber"); h.tap("Video"); Thread.sleep(2000); assertTrue("said before it starts", h.find("A long clip takes a while") != null); val began = System.currentTimeMillis(); h.tap("Scrub video"); assertTrue("says how far it is", h.until(30, "left||Scrubbing video")); h.shot("long-working")
        // The time left is there, and it changes as the work goes on.
        fun left() = h.ui.findObject(androidx.test.uiautomator.By.textStartsWith("About "))?.text
        val told = LinkedHashSet<String>()
        val until = System.currentTimeMillis() + 180_000; while (told.size < 5 && System.currentTimeMillis() < until && h.says("Stop")) { left()?.let { told += it }; Thread.sleep(4000) }
        android.util.Log.i("NEWWORK", "NEWWORK| time left as shown: $told"); assertTrue("the time left moves: $told", told.size >= 3); h.shot("long-left")
        val said = told.map { it.removePrefix("About ").substringBefore(" ").split(":").let { p -> p[0].toLong() * 60 + p[1].toLong() } }; val at = (System.currentTimeMillis() - began) / 1000
        assertTrue("finished", ends(3000)); val took = (System.currentTimeMillis() - began) / 1000; android.util.Log.i("NEWWORK", "NEWWORK| long clip took $took s; after $at s it said ${said.last()} s left")
        assertTrue("it said ${said.last()} s left when ${took - at} were", said.last() < (took - at) * 13 / 10 && said.last() > (took - at) * 95 / 100); h.shot("long-done"); h.tap("Share"); Thread.sleep(3000)
        val out = h.got.last(); val len = MediaMetadataRetriever().run { setDataSource(out.path); extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong().also { release() } }; assertTrue("all of it is there: $len", len > 89_000)
        val left = frames(out, times) { b -> if (b.width > 0) faces(b) to digits(b) else 0 to 0 }.filter { it.second.first > 0 || it.second.second >= 4 }
        assertTrue("still to be seen at $left", left.isEmpty())
        frames(out, listOf(20.6, 50.6, 88.6)) { b -> b.compress(Bitmap.CompressFormat.JPEG, 80, File(File(h.ctx.filesDir, "shots").also { it.mkdirs() }, "long-${b.hashCode()}.jpg").outputStream()) }
    }
}
