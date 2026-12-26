package com.handytools.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.Transformer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.collect.ImmutableList
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.tools.accident.AccidentKit
import com.handytools.app.tools.power.ScrubberEngine
import com.handytools.app.tools.power.VideoJob
import com.handytools.app.tools.studio.TimedOverlay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** What must never go wrong, with made-up files: a private number left readable in a "clean" video, and an accident account cut short. */
@RunWith(AndroidJUnit4::class)
@OptIn(UnstableApi::class)
class SafetyFixesOnDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("NEWWORK", "NEWWORK| $s")
    private fun read(b: Bitmap): String = runBlocking { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(b, 0)).await().text }
    private fun digits(s: String) = s.filter { it.isDigit() }
    private fun frame(f: File, t: Double): Bitmap = MediaMetadataRetriever().run { setDataSource(f.path); val b = getFrameAtTime((t * 1e6).toLong(), MediaMetadataRetriever.OPTION_CLOSEST)!!; release(); b }

    /** Twelve seconds of a plain page; a phone number is only there from 4.6 to 5.6 s, moving down the whole time. */
    private fun clip(): File = runBlocking {
        val page = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val png = File(ctx.cacheDir, "page-${System.nanoTime()}.png").also { f -> f.outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val number = Bitmap.createBitmap(800, 110, Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(Color.WHITE)
            Canvas(b).drawText("Call 312 555 0199", 20f, 80f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 76f; color = Color.BLACK }) }
        val over = TimedOverlay({ t -> if (t in 4.6..5.6) number to 1f else null }, anchorAt = { t -> 0f to (0.6 - (t - 4.6) * 0.9).toFloat() })
        val item = EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.fromFile(png)).setImageDurationMs(12_000).build()).setFrameRate(30)
            .setEffects(Effects(emptyList(), listOf(OverlayEffect(ImmutableList.of<TextureOverlay>(over))))).build()
        val out = File(ctx.cacheDir, "number-${System.nanoTime()}.mp4")
        val why = VideoJob.run(ctx, emptyList(), out, {}) { l -> Transformer.Builder(ctx).setMaxDelayBetweenMuxerSamplesMs(VideoJob.PATIENCE_MS).addListener(l).build().also { it.start(Composition.Builder(listOf(EditedMediaItemSequence(listOf(item)))).build(), out.absolutePath) } }
        assertNull(why); out
    }

    @Test fun aNumberThatShowsForASecondIsNeverReadable() {
        val made = clip()
        val times = (0..10).map { 4.65 + it * 0.09 }
        assertTrue("the test's own video has to show the number", times.count { digits(read(frame(made, it))).contains("5550199") } >= 6)
        val out = File(ctx.cacheDir, "clean-${System.nanoTime()}.mp4")
        val r = runBlocking { ScrubberEngine.scrubVideo(ctx, Uri.fromFile(made), out, faces = true, text = true) }
        assertNull(r.why, r.why); assertTrue("it says something was found", r.found)
        val left = times.filter { digits(read(frame(out, it))).length >= 4 }
        log("scrub readable at $left"); assertTrue("readable at $left", left.isEmpty())
        // Before and after, the page isn't covered for no reason.
        for (t in listOf(1.0, 9.0)) { val b = frame(out, t); assertTrue("covered at $t", Color.red(b.getPixel(b.width / 2, b.height / 2)) > 200) }
    }

    private fun faces(b: Bitmap): Int = runBlocking { com.google.mlkit.vision.face.FaceDetection.getClient().process(InputImage.fromBitmap(b, 0)).await().size }

    /** A whole face that wanders over the picture for six seconds: none may be found in the clean video, at any moment. */
    @Test fun aFaceThatMovesIsCoveredAllTheWay() {
        val whole = InstrumentationRegistry.getInstrumentation().context.assets.open("tools-a/person.jpg").use { android.graphics.BitmapFactory.decodeStream(it) }
        val face = Bitmap.createScaledBitmap(whole, 560, 560 * whole.height / whole.width, true)
        val page = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(200, 210, 220)) }
        val png = File(ctx.cacheDir, "wall-${System.nanoTime()}.png").also { f -> f.outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val over = TimedOverlay({ face to 1f }, anchorAt = { t -> (-0.5 + t / 6).toFloat() to (0.1 * kotlin.math.sin(t * 2)).toFloat() })
        val item = EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.fromFile(png)).setImageDurationMs(6_000).build()).setFrameRate(30)
            .setEffects(Effects(emptyList(), listOf(OverlayEffect(ImmutableList.of<TextureOverlay>(over))))).build()
        val made = File(ctx.cacheDir, "face-${System.nanoTime()}.mp4"); val out = File(ctx.cacheDir, "face-clean-${System.nanoTime()}.mp4")
        val times = (0..18).map { 0.05 + it * 0.31 }
        runBlocking {
            assertNull(VideoJob.run(ctx, emptyList(), made, {}) { l -> Transformer.Builder(ctx).setMaxDelayBetweenMuxerSamplesMs(VideoJob.PATIENCE_MS).addListener(l).build().also { it.start(Composition.Builder(listOf(EditedMediaItemSequence(listOf(item)))).build(), made.absolutePath) } })
        }
        assertTrue("the test's own video has to show a face", times.count { faces(frame(made, it)) > 0 } >= 14)
        // Six times over in one go, with the memory watched: the process once died here (24 Dec), in the phone's own memory cleaner.
        val used = ArrayList<Long>()
        for (go in 1..6) {
            val r = runBlocking { ScrubberEngine.scrubVideo(ctx, Uri.fromFile(made), out, faces = true, text = true) }
            assertNull(r.why, r.why); assertTrue(r.found); val m = android.os.Debug.MemoryInfo().also { android.os.Debug.getMemoryInfo(it) }
            used += m.totalPss / 1024L; log("face video $go of 6: ${m.totalPss / 1024} MB in all, Java ${(Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) shr 20} MB, native ${android.os.Debug.getNativeHeapAllocatedSize() shr 20} MB, graphics ${m.getMemoryStat("summary.graphics")} KB")
        }
        assertTrue("memory keeps growing: $used MB", used.last() < used[1] + 250)
        listOf(0.36, 3.15, 5.0).forEachIndexed { i, t -> frame(out, t).let { b -> File(File(ctx.filesDir, "shots").also { it.mkdirs() }, "scrub-face-$i.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 80, it) } } }
        val left = times.filter { faces(frame(out, it)) > 0 }
        log("faces left at $left"); assertTrue("a face can be seen at $left", left.isEmpty())
    }

    @Test fun aVideoWithNothingPrivateSaysSo() {
        val page = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(90, 150, 200)) }
        val png = File(ctx.cacheDir, "sky-${System.nanoTime()}.png").also { f -> f.outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val plain = File(ctx.cacheDir, "sky-${System.nanoTime()}.mp4"); val out = File(ctx.cacheDir, "sky-clean-${System.nanoTime()}.mp4")
        runBlocking {
            val item = EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.fromFile(png)).setImageDurationMs(2_000).build()).setFrameRate(30).build()
            assertNull(VideoJob.run(ctx, emptyList(), plain, {}) { l -> Transformer.Builder(ctx).addListener(l).build().also { it.start(Composition.Builder(listOf(EditedMediaItemSequence(listOf(item)))).build(), plain.absolutePath) } })
            val r = ScrubberEngine.scrubVideo(ctx, Uri.fromFile(plain), out, faces = true, text = true)
            assertNull(r.why, r.why); assertFalse(r.found); assertTrue(out.length() > 0)
        }
    }

    @Test fun aLongAccountIsWholeInTheReport() {
        val long = "THE VERY START. " + (1..260).joinToString(" ") { "Sentence number $it about what happened at the crossing." } + " THE VERY END"
        val photo = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(200, 60, 40)) }
        val f = File(ctx.cacheDir, "report-${System.nanoTime()}.pdf")
        AccidentKit.pdf(AccidentKit.Report(other = AccidentKit.Driver(name = "John Sample", plate = "BK74421"), notes = long, photos = listOf(photo, photo, photo)), f) { it }
        val pages = ArrayList<String>(); var pictures = 0
        ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { r ->
            for (i in 0 until r.pageCount) r.openPage(i).use { p ->
                val b = Bitmap.createBitmap(p.width * 3, p.height * 3, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT) }
                if (Color.green(b.getPixel(b.width / 2, 600)) < 100 && Color.red(b.getPixel(b.width / 2, 600)) > 150) pictures++
                pages += read(b).replace(Regex("\\s+"), " ")
            }
        } }
        val all = pages.joinToString(" ")
        log("report pages ${pages.size} photo pages $pictures")
        for (w in listOf("John Sample", "BK74421", "THE VERY START", "THE VERY END")) assertTrue("$w isn't in the report", all.contains(w))
        // No sentence is lost where one page ends and the next begins.
        val seen = Regex("number (\\d+)").findAll(all).map { it.groupValues[1].toInt() }.toSet()
        val lost = (1..260).filter { it !in seen }
        log("report sentences not read $lost")
        // The reader itself may misread a number here and there; a line that was cut off would take two in a row.
        assertTrue("lost: $lost", lost.size <= 12 && lost.zipWithNext().none { (a, b) -> b == a + 1 })
        assertTrue("photo pages: $pictures", pictures == 2)
    }
}
