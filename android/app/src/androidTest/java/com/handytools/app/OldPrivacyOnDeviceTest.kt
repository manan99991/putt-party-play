package com.handytools.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.tools.power.ScrubberEngine
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The checks of today (ReadFixesOnDeviceTest) on 1.0.24's own code: a failure here means the fault was real. */
@RunWith(AndroidJUnit4::class)
class OldPrivacyOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands
    @Before fun up() { h = Hands() }
    @After fun down() { h.close() }
    private fun log(s: String) = android.util.Log.i("NEWWORK", "NEWWORK| 1.0.24 $s")
    private fun read(b: Bitmap): String = runBlocking { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(b, 0)).await().text }
    private fun faces(b: Bitmap): List<Rect> = runBlocking { com.google.mlkit.vision.face.FaceDetection.getClient().process(InputImage.fromBitmap(b, 0)).await().map { it.boundingBox } }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 64f; color = Color.BLACK }
    /** Through the page as a person goes, and the picture that comes out. */
    private fun redacted(name: String, vararg lines: String): Bitmap {
        val f = File(h.room, "$name.jpg"); val b = Bitmap.createBitmap(1400, 900, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.WHITE); lines.forEachIndexed { i, s -> c.drawText(s, 90f, 160f + 170 * i, p) }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        h.offer = listOf(f); h.open("media"); h.tap("Redact"); h.tap("Choose photo"); Thread.sleep(3500); h.tap("Find numbers & emails"); assertTrue(h.until(40, "Boxed||No numbers")); h.shot("old-$name-boxes"); h.tap("Black it out"); assertTrue(h.until(40, "Done ·")); h.shot("old-$name")
        return BitmapFactory.decodeFile(h.ctx.cacheDir.walkTopDown().filter { it.name.endsWith("-redacted.jpg") }.maxBy { it.lastModified() }.path)
    }
    @Test fun aCardNumberInFoursIsBlackedOut() { val said = read(redacted("fours", "Meeting notes for Tuesday", "Card 4111 1111 1111 1111", "Call (630) 555-0188 after lunch", "Mail sam@example.com")); log("can still be read: ${said.replace('\n', '/')}"); assertFalse("digits left: $said", Regex("\\d{3}").containsMatchIn(said)) }
    @Test fun noEdgeOfADigitIsLeft() {
        val out = redacted("edge", "Meeting notes for Tuesday", "Card 4111111111111111", "Bring the blue folder", "Mail sam@example.com"); val x0 = (90 + p.measureText("Card ")).toInt(); val x1 = (90 + p.measureText("Card 4111111111111111")).toInt(); val y = 160 + 170 - 22
        val bad = (x0 - 3..x1 + 3).filter { x -> val col = (-20..20).map { Color.red(out.getPixel(x, y + it)) }; col.max() - col.min() >= 70 }; log("columns with a digit's edge: $bad"); assertTrue("a digit shows at $bad", bad.isEmpty())
    }
    @Test fun aPixelatedFaceIsNobody() {
        val f = File(h.room, "person.jpg"); inst.context.assets.open("tools-a/person.jpg").use { i -> f.outputStream().use { i.copyTo(it) } }; val b = BitmapFactory.decodeFile(f.path); val found = runBlocking { ScrubberEngine.detectFaces(b) }; assertTrue("the test's photo has a face", found.isNotEmpty())
        val out = ScrubberEngine.scrub(b, found, ScrubberEngine.HideStyle.PIXELATE); out.compress(Bitmap.CompressFormat.JPEG, 85, File(File(h.ctx.filesDir, "shots").also { it.mkdirs() }, "old-pixelated.jpg").outputStream())
        val still = faces(out) + runBlocking { ScrubberEngine.detectFaces(out) }; log("faces found in the pixelated photo: ${still.size}"); assertTrue("a face can still be found", still.isEmpty())
    }
}
