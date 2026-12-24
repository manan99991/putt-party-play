package com.handytools.app

import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.handytools.app.tools.Share
import com.handytools.app.tools.billsplit.BillSplit
import com.handytools.app.tools.billsplit.BillSplitScreen
import com.handytools.app.tools.builder.OwnReminders
import com.handytools.app.tools.fitit.FitItScreen
import com.handytools.app.tools.fitit.PdfShrink
import com.handytools.app.tools.pdf.PdfCore
import com.handytools.app.tools.power.CleanupToolScreen
import com.handytools.app.tools.power.DocEngine
import com.handytools.app.tools.power.DocScanFilter
import com.handytools.app.tools.power.DocScanPage
import com.handytools.app.tools.power.DocsCaptureToolScreen
import com.handytools.app.tools.power.DocsOpenTab
import com.handytools.app.tools.power.ScanDraft
import com.handytools.app.tools.subfinder.SubFinderScreen
import com.handytools.app.tools.vault.VaultScreen
import com.handytools.app.tools.vault.VaultStore
import com.handytools.app.ui.HandyTheme
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.util.Random
import kotlin.math.abs

/** The 24 Dec ports from the iPhone (PDFs that keep their words, the kept scan, the bill put right by hand) and pages from the
 *  23 Dec batch, tapped through as a person would and judged by what comes out. */
@RunWith(AndroidJUnit4::class)
class Upgrades25OnDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val ui get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val added = ArrayList<Uri>()
    private fun log(s: String) = Log.i("NEWWORK", "NEWWORK| $s")
    @After fun away() { added.forEach { runCatching { ctx.contentResolver.delete(it, null, null) } } }

    // ---------------------------------------------------------------- hands

    /** Answers any picker on the page with [files], and any screen it opens for an answer with "done". */
    private fun picks(vararg files: File) = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                val kind = contract.javaClass.simpleName; log("the phone was asked for $kind"); val all = files.map { Share.address(ctx, it) }
                when {
                    kind.contains("StartActivityForResult") -> dispatchResult(requestCode, ActivityResult(android.app.Activity.RESULT_OK, null))
                    kind.contains("RequestPermission") -> dispatchResult(requestCode, true)
                    kind.contains("Multiple") || kind == "UpTo" -> dispatchResult(requestCode, all)          // PickLine's own picker of several
                    else -> dispatchResult(requestCode, all.first())
                }
            }
        }
    }
    private val sent = ArrayList<String>()
    /** The page, with what it sends to other apps kept here instead of opening them. */
    private fun show(owner: ActivityResultRegistryOwner = picks(), page: @Composable () -> Unit) = rule.setContent {
        val real = LocalContext.current
        val watched = object : ContextWrapper(real) {
            override fun startActivity(intent: Intent) {
                @Suppress("DEPRECATION") val inner = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: intent
                sent += inner.getStringExtra(Intent.EXTRA_TEXT) ?: inner.dataString ?: inner.action.orEmpty()
            }
        }
        HandyTheme { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner, LocalContext provides watched) { page() } }
    }
    private fun there(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun says(t: String) = rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun onPage() = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("words") { it.config.contains(SemanticsProperties.Text) }, useUnmergedTree = true).fetchSemanticsNodes().joinToString(" | ") { n -> n.config[SemanticsProperties.Text].joinToString { it.text } }
    private fun until(ms: Long = 20_000, what: () -> Boolean) = try { rule.waitUntil(ms) { what() } } catch (e: androidx.compose.ui.test.ComposeTimeoutException) { throw AssertionError("still waiting; on the page: " + onPage(), e) }
    private fun tap(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }
    private fun tapText(t: String) { rule.onAllNodesWithText(t, useUnmergedTree = true).onFirst().performScrollTo().performClick(); rule.waitForIdle() }
    private fun type(tag: String, t: String) { rule.onNodeWithTag(tag).performScrollTo().performTextReplacement(t); rule.waitForIdle() }
    private fun read(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

    private fun paper(vararg lines: String, size: Float = 44f): Bitmap = Bitmap.createBitmap(1000, 1400, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b); c.drawColor(Color.WHITE); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = size; typeface = android.graphics.Typeface.MONOSPACE }
        lines.forEachIndexed { i, l -> c.drawText(l, 50f, 140f + i * 96f, p) }
    }
    private fun save(b: Bitmap): File = File(ctx.cacheDir, "up25-${System.nanoTime()}.png").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    // ---------------------------------------------------------------- Fit Under a Limit

    private val photoBlue = Color.rgb(40, 90, 200)
    /** Three pages of print with a big photo on each; the second is stored turned, as most scanners do. */
    private fun heavy(): File {
        PdfCore.init(ctx)
        val r = Random(7); val w = 1400; val h = 1000
        val px = IntArray(w * h) { val n = r.nextInt(50); Color.rgb(20 + n, 70 + n, 180 + n) }
        val photo = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true).also { it.setHasAlpha(false) }
        return File(ctx.cacheDir, "Lease ${System.nanoTime()}.pdf").also { f ->
            PDDocument().use { doc ->
                for (n in 1..3) {
                    val page = PDPage(PDRectangle(612f, 792f)); doc.addPage(page); if (n == 2) page.rotation = 90
                    val img = JPEGFactory.createFromImage(doc, photo, 0.95f)
                    PDPageContentStream(doc, page).use { cs ->
                        fun say(t: String, x: Float, y: Float, s: Float) { cs.beginText(); cs.setFont(PDType1Font.HELVETICA, s); cs.newLineAtOffset(x, y); cs.showText(t); cs.endText() }
                        say("Lease page $n signed in Leeds", 60f, 710f, 24f); cs.drawImage(img, 60f, 240f, 490f, 350f); say("Last words $n", 60f, 50f, 18f)
                    }
                }
                doc.save(f)
            }
        }
    }
    private class Spot(val text: String, val x: Float, val y: Float)
    /** The words of page [n] and where they stand on it as shown, as fractions of the page. */
    private fun spots(f: File, n: Int): List<Spot> = PDDocument.load(f).use { doc ->
        val out = ArrayList<Spot>(); val p = doc.getPage(n - 1); val turned = p.rotation % 180 != 0
        val w = if (turned) p.cropBox.height else p.cropBox.width; val h = if (turned) p.cropBox.width else p.cropBox.height
        object : PDFTextStripper() { override fun writeString(text: String, at: MutableList<TextPosition>) { out += Spot(text.trim(), at[0].x / w, at[0].y / h) } }
            .apply { sortByPosition = true; startPage = n; endPage = n }.getText(doc)
        out
    }
    private fun shape(f: File, n: Int): Boolean = PdfCore.render(f, n - 1, 400)!!.let { it.width > it.height }
    /** How much of the page is the photo's blue: a page that lost its picture has none. */
    private fun blue(f: File, n: Int): Double = PdfCore.render(f, n - 1, 200)!!.let { b ->
        var k = 0; for (y in 0 until b.height) for (x in 0 until b.width) { val c = b.getPixel(x, y); if (Color.blue(c) > Color.red(c) + 60 && Color.blue(c) > 120) k++ }; k.toDouble() / (b.width * b.height)
    }
    private fun sameWords(a: File, b: File) {
        for (n in 1..3) {
            val was = spots(a, n); val now = spots(b, n)
            assertEquals("page $n's words", was.map { it.text }.sorted(), now.map { it.text }.sorted())
            for (w in was) assertTrue("page $n: \"${w.text}\" isn't where it's printed", now.any { it.text == w.text && abs(it.x - w.x) < 0.02 && abs(it.y - w.y) < 0.02 })
            assertEquals("page $n changed shape", n == 2, shape(b, n)); assertEquals("page $n's photo", blue(a, n), blue(b, n), 0.03)
        }
    }

    @Test fun aSmallerPdfKeepsItsWordsAndItsTurnedPages() {
        val src = heavy(); val target = minOf(900_000L, src.length() * 2 / 3); val out = File(ctx.cacheDir, "fit-a.pdf")
        assertEquals(PdfShrink.How.PICTURES, PdfShrink.fit(ctx, src, target, out))
        log("PDF ${src.length()} -> ${out.length()} (pictures only)"); assertTrue("${out.length()} over $target", out.length() <= target)
        sameWords(src, out)
    }
    @Test fun pagesThatMustBeDrawnKeepTheirWordsWhereTheyArePrinted() {
        // 900 points of drawing that no smaller picture can help: only redrawing the pages gets under.
        val src = File(ctx.cacheDir, "drawn-src.pdf"); val r = Random(3)
        PdfCore.init(ctx)
        PDDocument.load(heavy()).use { doc ->
            for (p in doc.pages) PDPageContentStream(doc, p, PDPageContentStream.AppendMode.APPEND, false).use { cs ->
                repeat(9_000) { cs.moveTo(60f + r.nextFloat() * 480f, 610f + r.nextFloat() * 80f); cs.lineTo(60f + r.nextFloat() * 480f, 610f + r.nextFloat() * 80f) }; cs.setLineWidth(0.1f); cs.stroke()
            }
            doc.save(src)
        }
        val out = File(ctx.cacheDir, "fit-b.pdf"); val how = PdfShrink.fit(ctx, src, 300_000, out)
        log("PDF ${src.length()} -> ${out.length()} ($how)"); assertEquals(PdfShrink.How.DRAWN_WITH_WORDS, how); assertTrue(out.length() <= 300_000)
        sameWords(src, out)
    }
    @Test fun aPdfThatFitsIsLeftAloneAndOneThatCantFitIsRefused() {
        val src = heavy(); val out = File(ctx.cacheDir, "fit-c.pdf")
        assertEquals(PdfShrink.How.AS_IT_WAS, PdfShrink.fit(ctx, src, src.length(), out)); assertTrue(src.readBytes().contentEquals(out.readBytes()))
        assertNull(PdfShrink.fit(ctx, src, 2_000, out)); assertTrue("nothing half made is left", !out.exists())
        val junk = File(ctx.cacheDir, "junk.pdf").also { it.writeText("no".repeat(5_000)) }; assertNull(PdfShrink.fit(ctx, junk, 1_000, out))
    }
    @Test fun fitUnderALimitPageMakesAPdfThatCanStillBeSearched() {
        val src = heavy(); show(picks(src)) { FitItScreen() }
        tap("fitit-pdf"); until { there("fitit-go") }
        rule.onNode(hasSetTextAction() and hasText("Custom")).performScrollTo().performTextInput("700"); tapText("KB")
        tap("fitit-go"); until(120_000) { there("fitit-result") }
        assertTrue("it says the words are as they were", says("The words are as they were."))
        val made = File(ctx.cacheDir, "fitit").listFiles()!!.filter { it.name.endsWith("(fitted).pdf") }.maxByOrNull { it.lastModified() }!!
        assertTrue("${made.length()}", made.length() <= 700_000); sameWords(src, made)
    }

    // ---------------------------------------------------------------- Scan

    private fun dark(b: Bitmap): Double { val s = Bitmap.createScaledBitmap(b, 60, 60, true); var k = 0; for (y in 0 until 60) for (x in 0 until 60) if (Color.green(s.getPixel(x, y)) < 160) k++; return k / 3600.0 }

    @Test fun aScanLeftHalfwayComesBackAsItWas() {
        ScanDraft.clear(ctx); assertNull(ScanDraft.waiting(ctx))
        val a = DocScanPage(paper("PAGE ONE", "Rent 900"), 90); val b = DocScanPage(paper("PAGE TWO", "Total 45.20"))
        assertTrue(ScanDraft.save(ctx, listOf(a, b), DocScanFilter.GRAY)); assertEquals(2, ScanDraft.waiting(ctx)!!.pages)
        val back = ScanDraft.load(ctx)!!
        assertEquals(DocScanFilter.GRAY, back.filter); assertEquals(listOf(90, 0), back.pages.map { it.rotation }); assertEquals(listOf(a.id, b.id), back.pages.map { it.id })
        assertEquals(1000, back.pages[0].source.width); assertEquals(dark(a.source), dark(back.pages[0].source), 0.01)
        val pdf = runBlocking { DocEngine.exportSearchablePdf(ctx, back.pages, back.filter) }!!; assertEquals("a scan brought back can be exported", 2, PdfCore.pageCount(pdf))
        // Only the page taken out goes; the other isn't written again.
        val file = File(ScanDraft.folder(ctx), b.id + ".jpg"); val at = file.lastModified()
        ScanDraft.save(ctx, listOf(b), DocScanFilter.GRAY); assertEquals(1, ScanDraft.waiting(ctx)!!.pages); assertEquals(at, file.lastModified())
        assertEquals(setOf("scan.json", b.id + ".jpg"), ScanDraft.folder(ctx).list()!!.toSet())
        assertTrue("no pages: what was kept stays", !ScanDraft.save(ctx, emptyList(), DocScanFilter.COLOR) && ScanDraft.waiting(ctx) != null)
        ScanDraft.save(ctx, listOf(b), DocScanFilter.GRAY, now = System.currentTimeMillis() - 31L * 86_400_000); assertNull(ScanDraft.waiting(ctx)); assertNull(ScanDraft.load(ctx))
    }
    @Test fun scannedPagesAreThereAfterLeavingThePage() {
        ScanDraft.clear(ctx)
        var open by mutableStateOf(true); DocsOpenTab.tab = 1
        show(picks(save(paper("PAGE ONE")), save(paper("PAGE TWO")))) { if (open) DocsCaptureToolScreen() }
        until { says("Library") }; tapText("Library"); until { says("Page 2 added") }
        tapText("↻ Rotate"); tapText("Remove page"); until { says("Put the page back") }; tapText("Put the page back")
        until { ScanDraft.waiting(ctx)?.pages == 2 }
        rule.runOnUiThread { open = false }; rule.waitForIdle(); DocsOpenTab.tab = 1; rule.runOnUiThread { open = true }
        until { there("scan-resume") }; assertTrue(says("Go on with your last scan") && says("2 pages"))
        tap("scan-resume"); until { !there("scan-resume") && says("Add page") }
        val kept = ScanDraft.load(ctx)!!; assertEquals("the turned page went back in its place, still turned", listOf(0, 90), kept.pages.map { it.rotation })
        ScanDraft.clear(ctx)
    }

    // ---------------------------------------------------------------- Split the Bill

    @Test fun aBillTypedInPutRightAndSentToTheGroup() {
        show { BillSplitScreen() }
        tap("billsplit-type"); rule.onNodeWithTag("billsplit-keep").assertIsNotEnabled()
        type("billsplit-name", "Soup"); type("billsplit-price", "12"); tap("billsplit-keep")
        tap("billsplit-add"); type("billsplit-name", "Tea"); type("billsplit-price", "80"); tap("billsplit-keep")
        // The tea was typed wrong: put right on its own line. A third is added, then taken off.
        tap("billsplit-fix-1"); type("billsplit-price", "8"); tap("billsplit-keep")
        tap("billsplit-add"); type("billsplit-name", "Cake"); type("billsplit-price", "5"); tap("billsplit-keep")
        tap("billsplit-fix-2"); tap("billsplit-remove"); assertTrue(!there("billsplit-item-2"))
        type("billsplit-tax", "2"); assertEquals(BillSplit.money(22.0), read("billsplit-total"))
        // Me had the soup; the tea is shared.
        tap("billsplit-item-0"); assertEquals(BillSplit.money(17.60), read("billsplit-owes-0")); assertEquals(BillSplit.money(4.40), read("billsplit-owes-1"))
        type("billsplit-person", "Cleo"); tapText("Add"); assertEquals(BillSplit.money(22.0), read("billsplit-total"))
        tap("billsplit-item-1"); assertEquals("Cleo pays for her tea and its tax", BillSplit.money(8.80), read("billsplit-owes-2"))
        tap("billsplit-group")
        val msg = sent.single(); log(msg.replace("\n", " / ")); assertEquals(5, msg.lines().size); assertEquals("The bill, split:", msg.lines().first())
        assertTrue(msg, msg.contains("Me: " + BillSplit.money(13.20)) && msg.contains("Friend: " + BillSplit.money(0.0)) && msg.contains("Cleo: " + BillSplit.money(8.80)) && msg.endsWith("Total: " + BillSplit.money(22.0)))
        // Cleo leaves: her tea is everyone's again.
        tap("billsplit-drop"); assertTrue(!there("billsplit-owes-2")); assertEquals(BillSplit.money(17.60), read("billsplit-owes-0"))
    }
    @Test fun aDiscountOnThePhotographedReceiptIsShared() {
        val receipt = paper("CORNER CAFE", "Burger          12.00", "Salad           10.00", "Tax              1.80", "Discount        -3.00", "Total           20.80")
        show(picks(save(receipt))) { BillSplitScreen() }
        tapText("From Photos"); until(60_000) { there("billsplit-other") }
        val seen = runBlocking { com.google.mlkit.vision.text.TextRecognition.getClient(com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS).process(com.google.mlkit.vision.common.InputImage.fromBitmap(receipt, 0)).await().text }
        log("receipt read: " + seen.replace("\n", " / ") + " -> " + com.handytools.app.tools.receipts.ReceiptRules.read(seen))
        assertEquals(BillSplit.money(-3.0), read("billsplit-other")); assertTrue(says("Discount on the receipt")); assertEquals(BillSplit.money(20.80), read("billsplit-total"))
        // A price read wrong and put right: the discount is worked out again from the receipt's own total.
        tap("billsplit-fix-0"); type("billsplit-price", "11"); tap("billsplit-keep")
        assertEquals(BillSplit.money(-2.0), read("billsplit-other")); assertEquals(BillSplit.money(20.80), read("billsplit-total"))
    }

    // ---------------------------------------------------------------- Fill a Form

    private val printed = listOf("Membership application", "First name: ______________________", "Last name:", "Email: _________________   Phone: ______________",
        "Address: ________________________________________", "Please fill in every line and return it to the office.", "Fee: 20 dollars", "Signature: ____________________")
    /** A printed form with no fields; [scan]: only a picture of it, as from a scanner. */
    private fun flat(scan: Boolean): File {
        PdfCore.init(ctx)
        val f = File(ctx.cacheDir, "form-$scan.pdf"); val font = PDType1Font.HELVETICA
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle(612f, 792f)); doc.addPage(page)
            PDPageContentStream(doc, page).use { cs -> printed.forEachIndexed { i, l -> cs.beginText(); cs.setFont(font, 14f); cs.newLineAtOffset(60f, 720f - i * 48); cs.showText(l); cs.endText() } }
            doc.save(f)
        }
        if (!scan) return f
        val pic = PdfCore.render(f, 0, 1700)!!; val g = File(ctx.cacheDir, "form-scanned.pdf")
        PDDocument().use { doc -> val page = PDPage(PDRectangle(612f, 792f)); doc.addPage(page); val img = JPEGFactory.createFromImage(doc, pic, 0.9f); PDPageContentStream(doc, page).use { it.drawImage(img, 0f, 0f, 612f, 792f) }; doc.save(g) }
        return g
    }
    private fun fills(scan: Boolean) {
        val form = flat(scan); assertTrue("the test's form must have no real fields", com.handytools.app.tools.pdf.PdfMarkup.fields(ctx, form).isEmpty())
        show(picks(form)) { com.handytools.app.tools.pdf.PdfFormScreen() }
        tapText("Choose a PDF"); log("tapped"); try { until(90_000) { there("form-go") } } catch (e: Throwable) { Shots.save("form-stands"); Thread.getAllStackTraces().filter { "Dispatcher" in it.key.name }.forEach { (t, s) -> log("${t.name}: ${s.take(12).joinToString(" < ") { it.className.substringAfterLast('.') + "." + it.methodName + ":" + it.lineNumber }}") }; throw e }
        val blanks = runBlocking { com.handytools.app.tools.pdf.FormBlanks.read(form) }; val names = blanks.map { it.label.lowercase() }; log("blanks (scan $scan): $names")
        val me = mapOf("first name" to "Maria", "last name" to "Lindgren", "email" to "maria@example.com", "phone" to "312 555 0142", "address" to "48 Harbour Street")
        for (w in me.keys) assertTrue("$w wasn't found: $names", w in names)
        assertTrue("not blanks: $names", names.none { it.contains("fee") || it.contains("sign") || it.contains("please") })
        blanks.forEachIndexed { i, b -> me[b.label.lowercase()]?.let { type("form-blank-$i", it) } }
        tap("form-go"); until(60_000) { says("The answers are typed onto the page.") }
        val out = File(ctx.cacheDir, "out").listFiles()!!.filter { it.name.endsWith("(filled).pdf") }.maxByOrNull { it.lastModified() }!!
        val lines = runBlocking { com.handytools.app.tools.pdf.PdfMarkup.ocr(PdfCore.render(out, 0, 1700)!!) }
        fun row(w: String) = lines.firstOrNull { it.text.lowercase().replace(" @", "@").contains(w) }?.box?.cy ?: throw AssertionError("$w isn't on the page: ${lines.map { it.text }}")
        for ((label, answer) in listOf("first name" to "maria", "last name" to "lindgren", "email" to "maria@", "phone" to "0142", "address" to "harbour")) assertEquals("$answer isn't on the $label line", row(label), row(answer), 0.02f)
        assertTrue("typed as words, not a picture", com.handytools.app.tools.pdf.PdfMarkup.text(ctx, out).contains("48 Harbour Street"))
    }
    @Test fun aPrintedFormIsFilledOnItsOwnLines() = fills(false)
    @Test fun aScannedFormIsFilledOnItsOwnLines() = fills(true)
    @Test fun scannedAgain01() = fills(true)
    @Test fun scannedAgain02() = fills(true)
    @Test fun scannedAgain03() = fills(true)
    @Test fun scannedAgain04() = fills(true)
    @Test fun scannedAgain05() = fills(true)
    @Test fun scannedAgain06() = fills(true)
    @Test fun scannedAgain07() = fills(true)
    @Test fun scannedAgain08() = fills(true)
    @Test fun scannedAgain09() = fills(true)
    @Test fun scannedAgain10() = fills(true)
    @Test fun scannedAgain11() = fills(true)
    @Test fun scannedAgain12() = fills(true)
    @Test fun anAnswerInAnotherAlphabetIsWrittenToo() {
        val form = flat(false); val b = runBlocking { com.handytools.app.tools.pdf.FormBlanks.read(form) }; val out = File(ctx.cacheDir, "form-ja.pdf")
        assertTrue(com.handytools.app.tools.pdf.FormBlanks.type(ctx, form, out, b, b.map { if (it.label.startsWith("Address", true)) "東京都港区芝公園" else "" }))
        val box = b.first { it.label.startsWith("Address", true) }.box
        fun ink(f: File): Int { val p = PdfCore.render(f, 0, 1200)!!; var k = 0; for (y in (box.t * p.height).toInt() until (box.b * p.height).toInt()) for (x in (box.l * p.width).toInt() until (box.r * p.width).toInt()) { val c = p.getPixel(x, y); if (Color.blue(c) > Color.red(c) + 40) k++ }; return k }
        assertEquals(0, ink(form)); assertTrue("${ink(out)}", ink(out) > 200)
    }

    // ---------------------------------------------------------------- the 23 Dec batch, tapped through

    @Test fun aSubscriptionsReminderIsSetFromItsButton() {
        val was = OwnReminders.load(ctx); was.filter { it.id.startsWith("sub-") }.forEach { OwnReminders.remove(ctx, it.id) }
        fun line(d: LocalDate, what: String) = "%02d/%02d %s".format(d.monthValue, d.dayOfMonth, what)
        val today = LocalDate.now(); val soon = today.plusDays(12).minusMonths(1)
        show(picks(save(paper("CARD STATEMENT", line(soon, "NETFLIX.COM  15.49"), line(soon.minusDays(2), "SHELL OIL  48.20"))))) { SubFinderScreen() }
        tapText("Pick statement screenshots"); until(60_000) { there("subfinder-remind") }
        tap("subfinder-remind"); until { says("Reminder set") }
        val r = OwnReminders.load(ctx).single { it.id == "sub-Netflix" }; log("reminder: ${r.text} at ${r.onceAtMs}")
        assertTrue(r.text, r.text.contains("Netflix renews in 2 days") && r.text.contains("15.49")); assertEquals("subfinder", r.route)
        val day = java.time.Instant.ofEpochMilli(r.onceAtMs!!).atZone(java.time.ZoneId.systemDefault()); assertEquals(soon.plusMonths(1).minusDays(2), day.toLocalDate()); assertEquals(9, day.hour)
        rule.onNodeWithTag("subfinder-remind").assertIsNotEnabled(); OwnReminders.remove(ctx, r.id)
    }

    @Test fun vaultNotesAreFoundAndChanged() {
        ui.executeShellCommand("locksettings set-pin 2468")
        try {
            VaultStore.all(ctx).forEach { VaultStore.delete(ctx, it) }
            for ((t, b) in listOf("Boiler" to "Serial 7741, serviced in May", "Holiday ideas" to "Lisbon or Porto", "Locker" to "Row 12 by the window")) VaultStore.add(ctx, VaultStore.Kind.NOTE, t, b)
            VaultStore.add(ctx, VaultStore.Kind.SECRET, "Garage code", "lisbon-9931")
            show { VaultScreen() }
            until { there("vault-unlock") }; tap("vault-unlock"); until { there("vault-search") }
            type("vault-search", "lisbon"); until { !says("Boiler") }
            assertTrue("a note is found by its words", says("Holiday ideas")); assertTrue("a secret never is", !says("Garage code"))
            type("vault-search", "garage"); until { says("Garage code") }; assertTrue(!says("lisbon-9931"))
            type("vault-search", "nothing like this"); until { says("Nothing in the Vault matches.") }
            type("vault-search", "porto"); until { says("Holiday ideas") }; tapText("Holiday ideas"); until { there("vault-note-text") }
            rule.onNodeWithTag("vault-note-title").performTextReplacement("Summer"); rule.onNodeWithTag("vault-note-text").performTextReplacement("Porto it is"); rule.onNodeWithTag("vault-note-done").performClick()
            until { says("Summer") }; assertTrue(!says("Holiday ideas"))
            val kept = VaultStore.all(ctx); assertEquals(4, kept.size); assertEquals("what's kept in the locked store", "Porto it is", kept.single { it.title == "Summer" }.text)
            assertEquals("Serial 7741, serviced in May", kept.single { it.title == "Boiler" }.text)
        } finally {
            VaultStore.all(ctx).forEach { VaultStore.delete(ctx, it) }; ui.executeShellCommand("locksettings clear --old 2468")
        }
    }

    private fun screenshot(name: String, bytes: ByteArray) {
        val v = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name); put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Screenshots")
        }
        val u = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!; added += u
        ctx.contentResolver.openOutputStream(u)!!.use { it.write(bytes) }
    }
    @Test fun theCleanerTicksOnlyScreenshotsItCouldLookAt() {
        val run = System.nanoTime().toString().takeLast(6)
        for (i in 1..4) screenshot("Screenshot_${run}_$i.png", java.io.ByteArrayOutputStream().also { paper("Screen $i of $run", "$i$i$i").compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray())
        screenshot("Screenshot_${run}_bad.png", ByteArray(40_000) { (it * 7).toByte() })
        show { CleanupToolScreen() }
        tapText("Scan photos & videos"); until(120_000) { says("Rescan") }
        val card = rule.onAllNodesWithText("Review", useUnmergedTree = true); val order = listOf("Duplicate copies", "Large videos", "Screenshots", "Blurry & dark shots").filter { says(it) }
        card[order.indexOf("Screenshots")].performScrollTo().performClick()
        until(120_000) { says("Or type a number") && !says("Checking for people") }
        fun ticked(n: String) = rule.onAllNodesWithContentDescription("Screenshot_${run}_$n.png, selected").fetchSemanticsNodes().isNotEmpty()
        fun shown(n: String) = rule.onAllNodesWithContentDescription("Screenshot_${run}_$n.png", substring = true).fetchSemanticsNodes().isNotEmpty()
        tapText("None"); until { ticked("1") }
        for (i in 1..4) assertTrue("screenshot $i is ticked", ticked("$i"))
        if (shown("bad")) { assertTrue("one that couldn't be opened isn't", !ticked("bad")); assertTrue(says("couldn't be opened, so they aren't selected.")) } else log("the damaged screenshot isn't listed at all")
        tapText("Keep all"); until { !ticked("1") }; assertTrue(says("Nothing selected"))
        rule.onNodeWithContentDescription("Screenshot_${run}_3.png").performScrollTo().performClick(); until { ticked("3") }
        assertTrue("only the one tapped goes", says("Move 1 to Trash") && !ticked("2"))
        log("cleaner ticks: ok")
    }
}
