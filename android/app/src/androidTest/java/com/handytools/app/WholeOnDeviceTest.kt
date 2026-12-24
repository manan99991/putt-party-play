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

/** Nothing long is cut short in silence: every page, letter, minute, row and file goes in, or what was left out is said (24 Dec). */
@RunWith(AndroidJUnit4::class)
class WholeOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands
    private fun sh(c: String) { android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(c)).use { it.readBytes() } }
    private fun asset(n: String, to: String = n) = File(h.room, to).also { f -> inst.context.assets.open("tools-a/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun fresh(route: String) { inst.runOnMainSync { com.handytools.app.tools.KeptPages.drop(com.handytools.app.tools.KeptPages.of(h.ctx, route)) } }
    private fun log(s: String) { android.util.Log.i("NEWWORK", "NEWWORK| $s") }
    private fun open(route: String, tap: String, vararg f: File) { fresh(route); inst.runOnMainSync { com.handytools.app.tools.PickLine.clear() }; h.offer = f.toList(); h.open(route); h.tap(tap) }
    private fun sound(): File = File(h.room, "tone.wav").also { f -> val n = 44100 * 2; val b = java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(44100).putInt(88200).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2); for (i in 0 until n) b.putShort((8000 * Math.sin(i * 0.06)).toInt().toShort()); f.writeBytes(b.array()) }
    private fun m4a(): File = kotlinx.coroutines.runBlocking { File(h.room, "tone.m4a").also { o -> val e = androidx.media3.transformer.EditedMediaItem.Builder(androidx.media3.common.MediaItem.fromUri(Uri.fromFile(sound()))).build(); assertTrue(com.handytools.app.tools.studio.Reels.export(h.ctx, androidx.media3.transformer.Composition.Builder(listOf(androidx.media3.transformer.EditedMediaItemSequence(listOf(e)))).build(), o) { }) } }
    @Before fun up() { androidx.test.uiautomator.Configurator.getInstance().waitForIdleTimeout = 500; h = Hands(); inst.runOnMainSync { com.handytools.app.tools.PickLine.clear() } }
    @After fun down() { h.close() }
    /** [typed] pages with words, then [scanned] pages that are only pictures of words. */
    private fun book(name: String, typed: Int, scanned: Int): File { val f = File(h.room, name); val d = android.graphics.pdf.PdfDocument(); val ink = Paint().apply { textSize = 30f; color = Color.BLACK; isAntiAlias = true }
        for (i in 1..typed + scanned) { val g = d.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(612, 792, i).create()); val say = "This is page number $i of the book"
            if (i <= typed) g.canvas.drawText(say, 60f, 200f, ink) else { val b = Bitmap.createBitmap(1224, 600, Bitmap.Config.RGB_565); Canvas(b).apply { drawColor(Color.WHITE); drawText(say, 120f, 300f, Paint(ink).apply { textSize = 60f }) }; g.canvas.drawBitmap(b, null, android.graphics.RectF(0f, 100f, 612f, 400f), null) }; d.finishPage(g) }
        f.outputStream().use { d.writeTo(it) }; d.close(); return f }
    private fun seconds(f: File) = com.handytools.app.tools.power.VoiceAudio.durationMs(f) / 1000.0
    private fun pages(t: String) = Regex("(?i)page number (\\d+)").findAll(t).map { it.groupValues[1].toInt() }.toSet()
    /** Quiet, but for a loud last ten seconds. */
    private fun long(minutes: Double): File = File(h.room, "long.wav").also { f -> val rate = 8000; val n = (minutes * 60 * rate).toInt(); f.outputStream().buffered().use { o -> o.write(com.handytools.app.tools.builder.TextTidy.wavHeader(rate, 1, n * 2)); for (i in 0 until n) { val v = ((if (i > n - 10 * rate) 12_000 else 900) * Math.sin(i * 0.25)).toInt(); o.write(v and 255); o.write(v shr 8 and 255) } } }

    @Test fun everyPageOfAPdfIsRead() = runBlocking<Unit> {
        val mixed = book("mixed.pdf", 155, 24); val t = System.currentTimeMillis(); val got = pages(com.handytools.app.tools.builder.BuilderInputs.words(h.ctx, Uri.fromFile(mixed)).orEmpty()); log("179 pages, 24 of them scanned: ${got.size} read in ${(System.currentTimeMillis() - t) / 1000} s")
        assertEquals("missing: ${(1..179).toSet() - got}", 179, got.size)
        val step = com.handytools.app.tools.builder.ChainRunner.run(com.handytools.app.tools.builder.Chain("p", "p", listOf(com.handytools.app.tools.builder.Step(com.handytools.app.tools.builder.Block.PDF_TEXT))), com.handytools.app.tools.builder.Payload.Doc(mixed.readBytes(), "pdf"))
        assertEquals("the step", 179, pages(((step as com.handytools.app.tools.builder.Outcome.Done).value as com.handytools.app.tools.builder.Payload.Words).text).size)
        val scan = book("scan.pdf", 0, 9); val docs = com.handytools.app.tools.power.WordFinder.index(h.ctx, listOf(mixed, scan).map { com.handytools.app.tools.power.FinderSource(Uri.fromFile(it).toString(), false, it.name) }) { _, _, _ -> }
        assertTrue("search finds page 154", com.handytools.app.tools.power.WordFinder.search(docs, "number 154").isNotEmpty()); assertTrue("and a scan's last page", com.handytools.app.tools.power.WordFinder.search(docs, "number 9 of").any { "scan" in it.doc.name })
        val all = com.handytools.app.tools.builder.BuilderInputs.let { b -> listOf(mixed, scan).flatMap { b.pdfPages(h.ctx, Uri.fromFile(it)) } }; assertEquals(188, all.size); assertTrue("the first PDF's pages are still there", all.all { File(it.path!!).exists() })
    }
    @Test fun readAloudOpensAScanOf23Pages() { open("lens", "PDF", book("scan.pdf", 0, 23)); assertTrue("the last page is on the page", h.until(240, "page number 23")); h.shot("lens-23") }
    @Test fun aLongTextIsSpokenToItsEnd() = runBlocking<Unit> {
        val L = com.handytools.app.tools.LongSpeech; val one = (1..60).joinToString(" ") { "Sentence number $it is read aloud here." }; val real = L.make(h.ctx, "Good morning. This is one short text."); log("this phone's own voice: ${real?.let { seconds(it) }} s")
        // Where the phone has no voice of its own, a stand-in speaks: a second of sound for every fifteen letters.
        val heard = ArrayList<String>(); if (real == null) L.stand = { p, f -> heard += p; val n = p.length * 16_000 / 15; f.outputStream().buffered().use { o -> o.write(com.handytools.app.tools.builder.TextTidy.wavHeader(16_000, 1, n * 2)); for (i in 0 until n) { val v = (3000 * Math.sin(i * 0.2)).toInt(); o.write(v and 255); o.write(v shr 8 and 255) } }; true }
        try { val short = L.make(h.ctx, one)!!; heard.clear(); val long = List(5) { one }.joinToString(" "); val t = System.currentTimeMillis()
            val r = com.handytools.app.tools.builder.ChainRunner.run(com.handytools.app.tools.builder.Chain("a", "a", listOf(com.handytools.app.tools.builder.Step(com.handytools.app.tools.builder.Block.READ_ALOUD))), com.handytools.app.tools.builder.Payload.Words(long))
            val doc = (r as? com.handytools.app.tools.builder.Outcome.Done)?.value as? com.handytools.app.tools.builder.Payload.Doc ?: throw AssertionError((r as com.handytools.app.tools.builder.Outcome.Stopped).why); val f = File(h.room, "said.${doc.ext}").also { it.writeBytes(doc.bytes) }
            log("${one.length} letters: ${seconds(short)} s; ${long.length} letters: ${seconds(f)} s of ${doc.ext} in ${heard.size} parts, made in ${(System.currentTimeMillis() - t) / 1000} s"); assertTrue(long.length > 10_000); assertTrue("${seconds(f)} against 5 x ${seconds(short)}", seconds(f) > seconds(short) * 4.6)
            if (real == null) assertEquals("every letter was given to it", long.filter { !it.isWhitespace() }, heard.joinToString("").filter { !it.isWhitespace() })
        } finally { L.stand = null }
    }
    @Test fun aVoiceIsChangedToItsEnd() = runBlocking<Unit> {
        val src = long(12.5); val out = File(h.room, "robot.m4a"); val t = System.currentTimeMillis(); com.handytools.app.tools.audio.VoiceRender.render(h.ctx, Uri.fromFile(src), "robot", out, { false }) { }; log("12.5 minutes in a robot's voice: ${seconds(out)} s, made in ${(System.currentTimeMillis() - t) / 1000} s")
        assertEquals(750.0, seconds(out), 3.0); fun loud(from: Double) = com.handytools.app.tools.audio.AudioCore.monoAt(h.ctx, com.handytools.app.tools.audio.AudioCore.Piece(Uri.fromFile(out), from, from + 3), 8000, 3.0)!!.let { x -> kotlin.math.sqrt(x.sumOf { (it * it).toDouble() } / x.size) }
        val quiet = loud(736.0); val end = loud(743.0); log("loudness just before the loud part $quiet, at the end $end"); assertTrue("its own end is there", end > quiet * 2)
        val r = com.handytools.app.tools.builder.ChainRunner.run(com.handytools.app.tools.builder.Chain("v", "v", listOf(com.handytools.app.tools.builder.Step(com.handytools.app.tools.builder.Block.VOICE_CHANGE, mapOf("voice" to "robot")))), com.handytools.app.tools.builder.Payload.Doc(src.readBytes(), "wav"))
        val doc = (r as com.handytools.app.tools.builder.Outcome.Done).value as com.handytools.app.tools.builder.Payload.Doc; val f = File(h.room, "step.${doc.ext}").also { it.writeBytes(doc.bytes) }; log("the step: ${seconds(f)} s of ${doc.ext}"); assertEquals(750.0, seconds(f), 3.0)
    }
    @Test fun rowsLinesWordsAndCodesAreAllThere() = runBlocking<Unit> {
        val csv = File(h.room, "big.csv").also { f -> f.writeText("n,name\n" + (1..3000).joinToString("\n") { "$it,Item $it" }) }; assertEquals(3001, com.handytools.app.tools.power.FileViewer.csvRows(h.ctx, Uri.fromFile(csv)).size)
        val lines = (1..450).joinToString("\n") { "Line $it   has    gaps" }; val r = com.handytools.app.tools.builder.ChainRunner.run(com.handytools.app.tools.builder.Chain("l", "l", listOf(com.handytools.app.tools.builder.Step(com.handytools.app.tools.builder.Block.CLEAN_TEXT, each = true))), com.handytools.app.tools.builder.Payload.Words(lines))
        val said = ((r as com.handytools.app.tools.builder.Outcome.Done).value as com.handytools.app.tools.builder.Payload.Words).text.lines(); assertEquals(450, said.size); assertTrue(said.last(), "    " !in said.last())
        val words = "word ".repeat(30_000).trim(); com.handytools.app.tools.builder.RunHistory.add(h.ctx, "Whole", emptyList(), words); val kept = com.handytools.app.tools.builder.RunHistory.all(h.ctx).first { it.tool == "Whole" }; assertEquals("the kept result", words.length, kept.text!!.length)
        val codes = com.handytools.app.tools.power.CodeSheet.lines((1..300).joinToString("\n") { "code $it" }); val f = File(h.room, "codes.pdf"); assertEquals(300, com.handytools.app.tools.power.CodeSheet.pdf(codes, "square", f)); com.handytools.app.tools.pdf.PdfCore.init(h.ctx); assertEquals(25, com.handytools.app.tools.pdf.PdfCore.pageCount(f))
        com.handytools.app.tools.power.FileArrivals.give(listOf(FileProvider.getUriForFile(h.ctx, h.ctx.packageName + ".fileprovider", csv)), "text/csv"); inst.runOnMainSync { com.handytools.app.tools.power.FileArrivals.opening = FileProvider.getUriForFile(h.ctx, h.ctx.packageName + ".fileprovider", csv) }
        h.open("fileopen"); h.until(40, "Item 3"); Thread.sleep(4000); h.shot("rows-page"); val said500 = h.find("Showing the first 500 of 3000") != null; h.shot("rows-said"); assertTrue("it says how much is shown", said500)
    }
    @Test fun thirtyFiveRecordingsAreAllJoined() {
        val one = m4a(); val many = (1..35).map { i -> File(h.room, "part$i.m4a").also { one.copyTo(it, true) } }; inst.runOnMainSync { com.handytools.app.tools.audio.AudioJobs.state("audiomix").clear() }; open("audiomix", "Pick files", *many.toTypedArray()); Thread.sleep(15_000); h.tap("Join into one"); assertTrue(h.until(240, "35 clips")); h.shot("joined-35")
    }
    @Test fun wordsThatStopEarlyAreSaidToBeAPart() = runBlocking<Unit> {
        val T = com.handytools.app.tools.power.FileTranscriber; val main = android.os.Handler(android.os.Looper.getMainLooper()); fun words(s: String) = android.os.Bundle().apply { putStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(s)) }
        // Older phones' own interface doesn't know these two yet; the reader has them all the same.
        fun part(e: android.speech.RecognitionListener, s: String) { e.javaClass.getMethod("onSegmentResults", android.os.Bundle::class.java).invoke(e, words(s)) }
        fun end(e: android.speech.RecognitionListener) { e.javaClass.getMethod("onEndOfSegmentedSession").invoke(e) }
        val was = T.QUIET
        try { T.QUIET = 4_000; T.stand = { ears, _ -> main.post { part(ears, "only the beginning") } }; val a = T.transcribe(h.ctx, m4a(), 3_600_000); val said = T.stoppedEarly(); log("$a / $said"); assertEquals("only the beginning", a); assertTrue(said.orEmpty().contains("only the first part"))
            T.stand = { ears, _ -> main.post { part(ears, "the whole"); part(ears, "of it"); end(ears) } }; assertEquals("the whole of it", T.transcribe(h.ctx, m4a(), 2_000)); assertEquals(null, T.stoppedEarly())
        } finally { T.stand = null; T.QUIET = was }
    }
}
