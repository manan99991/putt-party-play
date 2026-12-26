package com.handytools.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.Share
import com.handytools.app.tools.builder.Block
import com.handytools.app.tools.builder.BuilderScreen
import com.handytools.app.tools.builder.Chain
import com.handytools.app.tools.builder.ChainRunner
import com.handytools.app.tools.builder.ChainStore
import com.handytools.app.tools.builder.Kind
import com.handytools.app.tools.builder.Outcome
import com.handytools.app.tools.builder.Payload
import com.handytools.app.tools.builder.ShowOnceWork
import com.handytools.app.tools.builder.Step
import com.handytools.app.tools.builder.StepChecks
import com.handytools.app.tools.builder.StepRule
import com.handytools.app.tools.pdf.PdfCore
import com.handytools.app.tools.pdf.PdfMarkup
import com.handytools.app.ui.HandyTheme
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Random

/** Own tools: steps with a condition, going on from where a run stopped, and "Show it once", judged by the files that come out. */
@RunWith(AndroidJUnit4::class)
class OwnTools25OnDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("NEWWORK", "NEWWORK| $s")
    @Before @After fun clean() { ChainStore.save(ctx, emptyList()) }

    private fun tool(vararg s: Step) = Chain("t-${System.nanoTime()}", "T", s.toList())
    private fun busy(w: Int, h: Int, block: Int = 6): Bitmap {
        val r = Random(7); val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint()
        for (y in 0 until h step block) for (x in 0 until w step block) { p.color = Color.rgb(r.nextInt(256), r.nextInt(256), r.nextInt(256)); c.drawRect(x.toFloat(), y.toFloat(), (x + block).toFloat(), (y + block).toFloat(), p) }
        return b
    }
    private fun jpg(b: Bitmap, q: Int) = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray()
    private fun png(b: Bitmap) = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    private fun file(name: String, b: ByteArray) = File(ctx.cacheDir, name).also { it.writeBytes(b) }
    private fun pdf(vararg pages: String): ByteArray {
        PdfCore.init(ctx)
        return PDDocument().use { doc ->
            for (t in pages) { val p = PDPage(PDRectangle(612f, 792f)); doc.addPage(p); PDPageContentStream(doc, p).use { cs -> t.lines().forEachIndexed { i, l -> cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 26f); cs.newLineAtOffset(50f, 700f - i * 44); cs.showText(l); cs.endText() } } }
            ByteArrayOutputStream().also { doc.save(it) }.toByteArray()
        }
    }
    private fun words(d: ByteArray, page: Int? = null) = PdfMarkup.text(ctx, file("w.pdf", d), page)
    private fun seen(d: ByteArray, page: Int) = runBlocking { PdfMarkup.ocr(PdfCore.render(file("s.pdf", d), page, 1700)!!) }.joinToString(" ") { it.text }
    private fun marks(r: ChainRunner.Report) = r.lines.map { it.mark::class.java.simpleName }
    private fun run(c: Chain, p: Payload, from: ChainRunner.Checkpoint? = null) = runBlocking { ChainRunner.report(c, p, from) }

    // ---------------------------------------------------------------- only if, unless, every page, every line

    @Test fun aStepRunsOnlyWhenItsRuleHolds() {
        val big = jpg(busy(2400, 1800), 100); val small = jpg(busy(600, 400, 200), 80); assertTrue("${big.size}", big.size > 1_000_000)
        val c = tool(Step(Block.SHRINK, mapOf("mb" to "1"), StepRule(StepRule.Test.OVER_MB, "1")))
        val a = run(c, Payload.Doc(big, "jpg")); assertEquals(listOf("Ran"), marks(a)); assertTrue((a.result as Payload.Doc).bytes.size <= 1_048_576)
        val b = run(c, Payload.Doc(small, "jpg")); assertEquals(listOf("NotNeeded"), marks(b)); assertTrue("left exactly as it was", (b.result as Payload.Doc).bytes.contentEquals(small))
        // Picked on the page, a photo is opened first: its file's own size is what counts, and the file itself comes back.
        for ((bytes, want) in listOf(big to "Ran", small to "NotNeeded")) {
            val u = Uri.fromFile(file("picked.jpg", bytes)); val pic = Payload.Pic(com.handytools.app.SafeBitmap.decode(ctx, u, 4096)!!, u, bytes.size.toLong())
            val r = run(c, pic); assertEquals(listOf(want), marks(r)); if (want == "NotNeeded") assertTrue((r.result as Payload.Doc).bytes.contentEquals(small))
        }
    }
    @Test fun rulesReadPhotosPdfsAndSound() = runBlocking<Unit> {
        val doc = Payload.Doc(pdf("Rent receipt", "Total paid 900"), "pdf"); val R = StepRule.Test.SAYS
        assertTrue(StepChecks.holds(StepRule(R, "receipt"), doc)); assertFalse(StepChecks.holds(StepRule(R, "invoice"), doc)); assertTrue(StepChecks.holds(StepRule(R, "invoice", true), doc))
        assertTrue(StepChecks.holds(StepRule(StepRule.Test.OVER_PAGES, "1"), doc)); assertFalse(StepChecks.holds(StepRule(StepRule.Test.OVER_PAGES, "2"), doc))
        val page = Payload.Pic(PdfCore.render(file("r.pdf", doc.bytes), 0, 1400)!!)
        assertTrue("read off a picture", StepChecks.holds(StepRule(R, "receipt"), page)); assertTrue(StepChecks.holds(StepRule(StepRule.Test.TALL), page)); assertFalse(StepChecks.holds(StepRule(StepRule.Test.TALL, not = true), page))
        val f = File(ctx.cacheDir, "three.wav"); com.handytools.app.tools.audio.AudioCore.WavSink(f, 16_000, 1).run { write(FloatArray(48_000) { 0.1f }, 48_000); finish() }
        assertTrue(StepChecks.holds(StepRule(StepRule.Test.OVER_SECONDS, "2"), Payload.Doc(f.readBytes(), "wav"))); assertFalse(StepChecks.holds(StepRule(StepRule.Test.OVER_SECONDS, "4"), Payload.Doc(f.readBytes(), "wav")))
    }
    @Test fun aPhotoStepOnEveryPageOfAPdf() {
        val r = run(tool(Step(Block.WATERMARK, mapOf("text" to "SPECIMEN"), each = true)), Payload.Doc(pdf("Monday report", "Tuesday report", "Friday report"), "pdf"))
        val d = (r.result as Payload.Doc).bytes; assertEquals(3, PdfCore.pageCount(file("m.pdf", d)))
        listOf("Monday", "Tuesday", "Friday").forEachIndexed { i, w -> assertTrue("page ${i + 1} keeps its words", words(d, i).contains("$w report")); assertTrue("page ${i + 1} is marked: ${seen(d, i)}", seen(d, i).uppercase().contains("SPECIMEN")) }
    }
    @Test fun hidingOnEveryPageHidesTheWordsTooAndSaysWhenThereWereNone() {
        val each = tool(Step(Block.HIDE_SENSITIVE, each = true))
        val r = run(each, Payload.Doc(pdf("Minutes of the meeting", "Call Ana\n\n312 555 0199 1234"), "pdf")); val d = (r.result as Payload.Doc).bytes
        assertNull(r.caution); assertTrue("the page with nothing private is untouched", words(d, 0).contains("Minutes of the meeting")); assertFalse("still in the file: ${words(d)}", words(d).contains("0199")); assertFalse(seen(d, 1).contains("0199"))
        val none = run(each, Payload.Doc(pdf("Minutes", "Agenda"), "pdf")); assertEquals(listOf("Bare"), marks(none)); assertNotNull(none.caution)
        assertNotNull("one photo is the same", run(tool(Step(Block.HIDE_SENSITIVE, mapOf("what" to "numbers"))), Payload.Pic(PdfCore.render(file("g.pdf", pdf("Garden party")), 0, 1000)!!)).caution)
    }
    @Test fun lineByLineKeepsTheLines() {
        val t = (run(tool(Step(Block.CLEAN_LINKS, each = true)), Payload.Words("https://shop.example/a?utm_source=x\n\nNo link on this line\nhttps://shop.example/b?utm_medium=y")).result as Payload.Words).text
        assertEquals(t, 4, t.lines().size); assertFalse(t, t.contains("utm_")); assertEquals("No link on this line", t.lines()[2])
    }

    // ---------------------------------------------------------------- going on

    private val note = "Please send the budget to Ana by Thursday. Call the vendor about the late order. The office moves in May and everyone should pack their own desk."
    @Test fun itGoesOnFromTheStepThatFailedWithoutRedoingTheOthers() {
        // The lock has no password yet, so the second step stops the run.
        val c = tool(Step(Block.TEXT_PDF), Step(Block.PDF_LOCK, mapOf("password" to ""))); val first = run(c, Payload.Words(note)); assertFalse(first.completed)
        val at = first.checkpoint!!; assertEquals(1, at.next); assertEquals(listOf(Block.TEXT_PDF), at.lines.map { it.block })
        // Given a different text: if the first step ran again, its words would be in the file.
        val rest = run(c.copy(steps = listOf(c.steps[0], Step(Block.PDF_LOCK, mapOf("password" to "open")))), Payload.Words("SOMETHING ELSE ENTIRELY"), at)
        assertTrue(rest.completed); assertEquals(listOf(Block.TEXT_PDF, Block.PDF_LOCK), rest.lines.map { it.block })
        val locked = file("l.pdf", (rest.result as Payload.Doc).bytes); assertTrue(runCatching { PDDocument.load(locked).close() }.isFailure)
        val t = PDDocument.load(locked, "open").use { com.tom_roush.pdfbox.text.PDFTextStripper().getText(it) }; assertTrue(t, t.contains("budget") && !t.contains("SOMETHING"))
        // A checkpoint of a tool that was changed since isn't used.
        val stale = ChainRunner.Checkpoint(1, Payload.Doc(byteArrayOf(1), "pdf"), emptyList(), 0); val again = run(tool(Step(Block.CLEAN_TEXT), Step(Block.SUMMARIZE)), Payload.Words(note), stale); assertTrue(again.completed); assertEquals(2, again.lines.size)
    }
    @Test fun aStoppedRunKeepsWhatIsDone() = runBlocking<Unit> {
        val c = tool(Step(Block.CLEAN_TEXT), Step(Block.TEXT_PDF), Step(Block.PDF_TEXT)); var at: ChainRunner.Checkpoint? = null; var job: kotlinx.coroutines.Job? = null; var ended = false
        job = launch(kotlinx.coroutines.Dispatchers.Default) { ChainRunner.report(c, Payload.Words(note)) { at = it; if (it.next == 2) job?.cancel() }; ended = true }
        job.join(); assertFalse("it stopped", ended); assertEquals(2, at!!.next)
        val rest = ChainRunner.report(c, Payload.Words("nothing"), at); assertTrue(rest.completed); assertTrue((rest.result as Payload.Words).text.contains("budget")); assertEquals(3, rest.lines.size)
    }
    @Test fun aFindingStepThatFindsNothingIsSkipped() {
        val r = run(tool(Step(Block.PULL_DETAILS), Step(Block.TEXT_PDF)), Payload.Words("The office moves in May and everyone should pack.")); assertTrue(r.completed); assertEquals(listOf("Skipped", "Ran"), marks(r)); assertEquals(Kind.PDF, r.result!!.kind)
        assertTrue("and everywhere else a tool runs", runBlocking { ChainRunner.run(tool(Step(Block.PULL_DETAILS), Step(Block.TEXT_PDF)), Payload.Words("Nothing to find.")) } is Outcome.Done)
    }

    // ---------------------------------------------------------------- Show it once

    private fun once(a: Payload, b: Payload): ShowOnceWork.Answer { val f = runBlocking { ShowOnceWork.work(ctx, a, b) }; return f.answer ?: throw AssertionError(f.why) }
    @Test fun aPhotoMadeSmallerIsWorkedOut() {
        val a = once(Payload.Doc(jpg(busy(2400, 1800), 100), "jpg"), Payload.Doc(jpg(busy(1200, 900), 40), "jpg")); assertEquals(listOf(Block.SHRINK), a.chain.steps.map { it.block })
        val made = a.made as Payload.Doc; assertTrue(made.bytes.size <= a.chain.steps[0].settings["mb"]!!.toDouble() * 1_048_576); assertTrue(a.agrees); log("show once: ${a.chain.steps} -> ${made.bytes.size}")
    }
    @Test fun aPngSomePagesWordsAndATidiedLinkAreWorkedOut() {
        val p = once(Payload.Doc(jpg(busy(600, 400), 90), "jpg"), Payload.Doc(png(busy(600, 400)), "png")); assertEquals(listOf(Block.CONVERT), p.chain.steps.map { it.block }); assertEquals("png", (p.made as Payload.Doc).ext); assertEquals(0x50, p.made.bytes[1].toInt()); assertTrue(p.agrees)
        val d = once(Payload.Doc(pdf("Monday report", "Tuesday report", "Wednesday report", "Thursday report"), "pdf"), Payload.Doc(pdf("Monday report", "Tuesday report", "Thursday report"), "pdf"))
        assertEquals(Block.PDF_PAGES, d.chain.steps[0].block); assertEquals("1-2, 4", d.chain.steps[0].settings["pages"]); val out = (d.made as Payload.Doc).bytes; assertEquals(3, PdfCore.pageCount(file("o.pdf", out))); assertTrue(words(out, 2).contains("Thursday")); assertTrue(d.agrees)
        val pic = PdfCore.render(file("t.pdf", pdf("The school trip is on Friday morning.\nBring lunch and a warm coat.")), 0, 1400)!!
        val w = once(Payload.Pic(pic), Payload.Words("The school trip is on Friday morning. Bring lunch and a warm coat.")); assertEquals(listOf(Block.READ_TEXT), w.chain.steps.map { it.block }); assertTrue((w.made as Payload.Words).text.contains("Friday morning")); assertTrue(w.agrees)
        val l = once(Payload.Words("See https://shop.example.com/lamp?utm_source=mail&fbclid=abc today"), Payload.Words("See https://shop.example.com/lamp today")); assertEquals(listOf(Block.CLEAN_LINKS), l.chain.steps.map { it.block }); assertFalse((l.made as Payload.Words).text.contains("utm_"))
        assertNotNull("what can't be done is said", runBlocking { ShowOnceWork.work(ctx, Payload.Words("hi there"), Payload.Clip(Uri.fromFile(File(ctx.cacheDir, "none.mp4")))) }.why)
    }

    // ---------------------------------------------------------------- tapped through

    private fun says(t: String) = rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun there(t: String) = rule.onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun until(ms: Long = 30_000, what: () -> Boolean) = try { rule.waitUntil(ms) { what() } } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
        throw AssertionError("still waiting; on the page: " + rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("words") { it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Text) }, true).fetchSemanticsNodes().joinToString(" | ") { n -> n.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text } }, e) }
    private fun tap(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }
    private fun tapText(t: String) { rule.onAllNodesWithText(t, useUnmergedTree = true).onFirst().let { n -> runCatching { n.performScrollTo() }; n.performClick() }; rule.waitForIdle() }

    @Test fun aDescribedConditionIsShownChangedSavedAndObeyed() {
        rule.setContent { HandyTheme { BuilderScreen() } }
        rule.onNodeWithTag("describe-field").performScrollTo().performTextInput("tidy up my text and summarise it only if it's longer than 100 words"); tapText("Build it for me")
        until { there("plan-page") }; assertTrue("the condition is in the plan", says("100 words")); tap("plan-no"); tap("plan-else-change"); until { says("Only if it's over 100 words") }; assertTrue(says("Always runs"))
        rule.onNodeWithTag("step-when-value").performScrollTo().performTextReplacement("20"); until { says("Only if it's over 20 words") }
        tapText("Save"); until { says("My tools · 1") }; val saved = ChainStore.load(ctx).single(); assertEquals(StepRule(StepRule.Test.OVER_WORDS, "20"), saved.steps[1].only)
        tapText("My tools · 1"); until { says("Run") }; tapText("Run"); until { says("Your text") }
        fun give(t: String) { rule.onNode(hasSetTextAction() and hasText("Your text")).performScrollTo().performTextReplacement(t); tapText("Run"); until { there("run-steplog") } }
        give("Bring   the keys."); assertTrue(says("Not needed this time: only if it's over 20 words.")); assertTrue(says("Bring the keys.")); assertFalse(there("run-continue"))
        give("$note $note"); until { !says("Not needed this time") }
    }
    @Test fun aRunThatStoppedOffersToGoOn() {
        ChainStore.save(ctx, listOf(Chain("going-on", "Chat with them", listOf(Step(Block.CLEAN_TEXT), Step(Block.CHAT_LINK, mapOf("cc" to "1"))))))
        rule.setContent { HandyTheme { BuilderScreen() } }
        tapText("My tools · 1"); until { says("Chat with them") }; tapText("Run"); until { says("Your text") }
        rule.onNode(hasSetTextAction() and hasText("Your text")).performScrollTo().performTextReplacement("No number   in here"); tapText("Run")
        until { there("run-continue") }; assertTrue(says("The finished steps are kept, so only the rest is done.")); assertTrue(says("✓  Tidy text")); assertTrue(says("✗  WhatsApp link for a number"))
        tap("run-continue"); until { there("run-continue") }; assertTrue("both steps are still told of", says("✓  Tidy text"))
    }
    @Test fun showItOnceFromThePageToTheEditor() {
        val files = ArrayDeque(listOf(file("once-a.jpg", jpg(busy(2400, 1800), 100)), file("once-b.jpg", jpg(busy(1200, 900), 40))))
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) { dispatchResult(requestCode, Share.address(ctx, files.removeFirst())) }
        } }
        rule.setContent { HandyTheme { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { BuilderScreen() } } }
        tap("show-once"); until { there("once-before-file") }; tap("once-before-file"); until { there("once-before-clear") }; tap("once-after-file")
        until(120_000) { there("once-use") }; assertTrue(says("1. Shrink to size · Under")); assertTrue("Tenzy's own go at it is shown and matches", there("once-agrees")); tap("once-use")
        until { says("Name your tool") && says("1. Shrink to size") }
    }
}
