package com.handytools.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.handytools.app.tools.LookFirst
import com.handytools.app.tools.PickLine
import com.handytools.app.tools.Share
import com.handytools.app.tools.ToolInbox
import com.handytools.app.tools.autoruns.PaperFinds
import com.handytools.app.tools.builder.ChainStore
import com.handytools.app.tools.builder.Kind
import com.handytools.app.tools.power.FileArrivals
import com.handytools.app.tools.power.ManyPlan
import org.junit.After
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile

/**
 * Several files shared to Tenzy, the whole way: real files in, the page a person sees, the job tapped, and the file that
 * comes out opened and read. Made-up receipts and pictures only.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SeveralFilesOnDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    /** What was on screen when a check failed. */
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { shot("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private val device = UiDevice.getInstance(inst)
    private var open: ActivityScenario<*>? = null

    @Before fun clean() { ctx.cacheDir.listFiles()?.filter { it.extension in listOf("xlsx", "pdf") }?.forEach { it.delete() }; File(ctx.filesDir, "lists").deleteRecursively(); ChainStore.save(ctx, emptyList()); LookFirst.show(emptyList(), "*/*"); Onboard.done(ctx) }
    @After fun shut() { runCatching { open?.close() }; LookFirst.show(emptyList(), "*/*") }
    private object Onboard { fun done(c: Context) = com.handytools.app.ui.Onboarding.markSeen(c) }

    private class Slip(val shop: String, val date: String, val total: String, val tax: String, val items: List<Pair<String, String>> = emptyList())
    private val slips = listOf(
        Slip("HARBOUR CAFE", "2026-12-14", "8.93", "0.68"), Slip("PINE HARDWARE", "2026-12-16", "22.44", "1.71"),
        Slip("LAKESIDE BOOKS", "2026-12-18", "21.43", "1.63"), Slip("CORNER MARKET", "2026-12-19", "14.16", "0.41"))
    private val made = listOf(
        Slip("GREEN GROCER", "2026-12-04", "13.13", "0.98", listOf("Apples" to "4.20", "Bread" to "3.45", "Olive oil" to "4.50")),
        Slip("CITY TOOLS SHOP", "2026-12-09", "27.54", "2.04", listOf("Hammer" to "18.00", "Nails" to "7.50")))
    private fun drawn(s: Slip, k: Float): Bitmap = drawnOn(s, 1300, k)
    private fun drawnOn(s: Slip, tall: Int, k: Float = 1f): Bitmap {
        val b = Bitmap.createBitmap((900 * k).toInt(), (tall * k).toInt(), Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.rgb(250, 249, 246)); c.scale(k, k)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(25, 25, 30); textSize = 60f; isFakeBoldText = true }
        c.drawText(s.shop, 120f, 130f, p); p.isFakeBoldText = false; p.textSize = 46f
        c.drawText("Date: " + s.date, 80f, 240f, p)
        var y = 360f
        fun row(a: String, v: String) { c.drawText(a, 80f, y, p); c.drawText(v, 640f, y, p); y += 90f }
        s.items.forEach { row(it.first, it.second) }
        row("Subtotal", "%.2f".format(s.items.sumOf { it.second.toDouble() })); row("Tax", s.tax); p.isFakeBoldText = true; row("TOTAL", "$" + s.total)
        p.isFakeBoldText = false; c.drawText("Thank you for shopping", 80f, y + 60, p)
        return b
    }
    private fun saved(b: Bitmap, name: String, f: Bitmap.CompressFormat, q: Int): File = File(File(ctx.cacheDir, "several").also { it.mkdirs() }, name).also { o -> FileOutputStream(o).use { b.compress(f, q, it) } }
    /** The iPhone's own four (docs/RECEIPTS-JOURNEY.md): a JPG, a PNG and two WebP, 15 to 21 KB each, as they come out of a chat. */
    private fun receipts(): List<File> = listOf("harbour-cafe.jpg", "pine-hardware.png", "lakeside-books.webp", "corner-market.webp").map { n ->
        File(File(ctx.cacheDir, "several").also { it.mkdirs() }, n).also { f -> inst.context.assets.open("receipts/$n").use { i -> f.outputStream().use { i.copyTo(it) } } } }

    private fun share(files: List<File>, mime: String = "*/*") {
        val uris = ArrayList(files.map { Share.address(ctx, it) })
        val i = Intent(if (uris.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).setClass(ctx, MainActivity::class.java).setType(mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        if (uris.size > 1) i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris) else i.putExtra(Intent.EXTRA_STREAM, uris[0])
        open = ActivityScenario.launch<MainActivity>(i)
    }
    private fun there(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun says(t: String) = rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun until(ms: Long = 60_000, what: () -> Boolean) = rule.waitUntil(ms) { runCatching(what).getOrDefault(false) }
    private fun tap(tag: String) { until { there(tag) }; rule.onNodeWithTag(tag).let { n -> runCatching { n.performScrollTo() }; n.performClick() }; rule.waitForIdle() }
    private fun shot(name: String) { runCatching { rule.waitForIdle() }; Thread.sleep(700); Shots.save(name) }

    private fun rows(f: File): List<List<String>> = ZipFile(f).use { z ->
        val x = z.getInputStream(z.getEntry("xl/worksheets/sheet1.xml")).readBytes().toString(Charsets.UTF_8)
        Regex("<row[^>]*>(.*?)</row>", RegexOption.DOT_MATCHES_ALL).findAll(x).map { r -> Regex("<c [^>]*?(?:/>|>(.*?)</c>)", RegexOption.DOT_MATCHES_ALL).findAll(r.groupValues[1]).map { it.groupValues[1].replace(Regex("<[^>]+>"), "") }.toList() }.toList()
    }
    private fun check(rows: List<List<String>>) {
        android.util.Log.i("NEWWORK", "NEWWORK|sheet " + rows.joinToString(" / ") { it.joinToString(",") })
        assertEquals("a heading and a row for each receipt: $rows", 5, rows.size)
        val at = rows[0].withIndex().associate { it.value to it.index }
        for (s in slips) {
            val r = rows.drop(1).firstOrNull { it[at["Date"]!!] == s.date }; assertTrue("${s.shop} is there: $rows", r != null)
            assertEquals(s.shop, r!![at["Merchant"]!!].uppercase()); assertTrue("a category", at["Category"]?.let { r[it].isNotBlank() } ?: true); assertEquals(s.total.toDouble(), r[at["Total"]!!].toDouble(), 0.001); assertEquals(s.tax.toDouble(), r[at["Tax"]!!].toDouble(), 0.001)
        }
    }

    @Test fun fourReceiptsBecomeAnExcelFileAndAnExpenseSheet() {
        share(receipts(), "image/*")
        until { there("receipts-card") || there("pile-reading") }; shot("several-receipts-1-reading")
        until(120_000) { (0..3).all { there("receipt-row-$it") } && !there("pile-reading") }
        val card = rule.onNodeWithTag("receipts-card").fetchSemanticsNode().boundsInRoot
        val firstJob = rule.onAllNodesWithTag("job-onepdf").onFirst().fetchSemanticsNode().positionInRoot.y
        assertTrue("reading the receipts comes before any other job", card.top < firstJob)
        shot("several-receipts-2-found")
        tap("receipts-to-excel"); until { LookFirst.files.isNotEmpty() }
        val f = LookFirst.files.single(); assertEquals("xlsx", f.extension); check(rows(f))
        until { there("table-view") && says("HARBOUR CAFE") && says("22.44") && says("Merchant") }; assertFalse("the sheet itself is shown", says("no readable text")); solid(); shot("several-receipts-3-excel")
        rule.runOnUiThread { LookFirst.show(emptyList(), "*/*") }
        tap("receipts-to-sheet"); until { there("receipts-said") }
        assertEquals(4, com.handytools.app.tools.builder.TextTidy.sheetRows(PaperFinds.expenseSheet(ctx).readText()))
        assertTrue(says("4 receipts added to")); assertTrue("the sheet can be opened from here", there("receipts-open-sheet")); assertEquals("My stuff counts it", 1, com.handytools.app.ui.MyStuffCounts.now(ctx).sheets)
        assertEquals("adding twice adds nothing", 0, PaperFinds.addToSheet(ctx, slips.map { PaperFinds.Receipt("x" + it.shop, it.shop, it.total, java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(it.date)!!.time, it.tax, dated = true) }).rows)
        shot("several-receipts-4-added")
    }

    /** One picture with a dark table around it, so where the paper ends matters. */
    private fun scene(w: Int, h: Int, ground: Int, draw: (Canvas) -> Unit): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { val c = Canvas(it); c.drawColor(ground); draw(c) }
    /** The iPhone read one line of a receipt because the photo was cut to its last quarter first. Here the whole picture is read. */
    @Test fun hardPhotosAreReadWhole() {
        val long = Slip("GREEN GROCER", "2026-12-04", "81.35", "1.35", (1..16).map { "Item $it" to "5.00" })
        val tall = scene(1100, 2700, Color.rgb(70, 52, 40)) { c -> c.drawBitmap(Bitmap.createBitmap(900, 2300, Bitmap.Config.ARGB_8888).also { b -> val k = Canvas(b); k.drawColor(Color.WHITE); k.drawBitmap(drawnOn(long, 2300), 0f, 0f, null) }, 100f, 200f, null)
            c.drawRect(100f, 1720f, 1000f, 1752f, Paint().apply { color = Color.argb(150, 20, 18, 16) }) }                       // a fold with a dark band above its last quarter
        val white = scene(1500, 1900, Color.rgb(247, 246, 243)) { it.drawBitmap(drawn(made[1], 1f), 300f, 300f, null) }
        val both = scene(2100, 1500, Color.rgb(60, 48, 40)) { it.drawBitmap(drawn(made[0], 1f), 80f, 100f, null); it.drawBitmap(drawn(made[1], 1f), 1120f, 100f, null) }
        val got = HashMap<Uri, PaperFinds.Seen>()
        val files = listOf(tall, white, both).mapIndexed { i, b -> Share.address(ctx, saved(b, "hard-$i.jpg", Bitmap.CompressFormat.JPEG, 80)) }
        kotlinx.coroutines.runBlocking { PaperFinds.readThese(ctx, files.associateWith { false }, { _, _ -> }) { u, s -> synchronized(got) { got[u] = s } } }
        files.forEach { f -> val w = got[f]?.words.orEmpty(); w.split("\u000C").forEach { android.util.Log.i("NEWWORK", "NEWWORK|words ${com.handytools.app.tools.power.CaptureClassifier.classify(it).run { "$kind $total" }} not=${com.handytools.app.tools.receipts.ReceiptRules.notReceipt(it)}: " + it.replace("\n", " / ")) } }
        fun said(i: Int) = got[files[i]]!!.receipts.map { "${it.merchant.uppercase()} ${it.total} ${it.tax}" }
        android.util.Log.i("NEWWORK", "NEWWORK|hard photos: ${files.indices.map(::said)}")
        assertEquals("a long one with a fold", listOf("GREEN GROCER 81.35 1.35"), said(0)); assertEquals("on a white table", listOf("CITY TOOLS SHOP 27.54 2.04"), said(1))
        assertEquals("two in one photo", listOf("GREEN GROCER 13.13 0.98", "CITY TOOLS SHOP 27.54 2.04"), said(2))
    }
    @Test fun aHolidayPhotoAndTheSameReceiptTwiceAreSaid() {
        val r = receipts(); val sea = saved(scene(900, 700, Color.rgb(90, 160, 220)) { it.drawCircle(600f, 200f, 80f, Paint().apply { color = Color.YELLOW }) }, "sea.jpg", Bitmap.CompressFormat.JPEG, 80)
        val again = File(r[0].parentFile, "again.jpg").also { r[0].copyTo(it, true) }
        share(listOf(r[0], r[1], sea, again)); until(120_000) { there("receipts-twice") && there("receipts-unread") }
        assertTrue(says("1 photo is the same receipt again. It counts once.")); assertTrue(says("1 photo isn't a receipt, so it's left out.")); assertTrue(says("Read 2 receipts"))
        tap("receipt-out-1"); assertTrue(says("Send 1 as Excel")); tap("receipts-undo"); assertTrue(says("Send 2 as Excel")); shot("several-receipts-5-notes")
    }

    /** The owner's first job: seconds, never a minute. The emulator needs 3 s for even an empty picture; 5 s each is its limit. */
    @Test fun readingIsQuick() {
        val files = receipts(); val at = System.nanoTime()
        kotlinx.coroutines.runBlocking { PaperFinds.readThese(ctx, files.associate { Share.address(ctx, it) to false }, { _, _ -> }) { _, _ -> } }
        val each = (System.nanoTime() - at) / 1e9 / files.size
        android.util.Log.i("NEWWORK", "NEWWORK|speed: %.1f s a photo".format(each)); assertTrue("%.1f s a photo".format(each), each < 5.0)
    }
    /** One photo, one PDF, one video: every tool for it is there, and the tool it opens has it. */
    @Test fun oneFileOffersEveryTool() {
        share(receipts().take(1), "image/jpeg"); until { there("job-scrubber") }
        for (r in listOf("scrubber", "fitit", "media", "sticker", "collage", "faceemoji", "meme", "menu", "cards", "scancsv", "receipts", "billsplit", "translate", "identify", "planner", "sorted")) assertTrue("$r for a photo", there("job-$r"))
        assertTrue("its name and picture", there("file-head")); shot("one-photo-page")
        tap("job-meme"); until { ToolInbox.empty }; until { there("tool-meme") || says("Make a meme") }; shot("one-photo-in-meme")
    }
    @Test fun onePdfOffersEveryTool() {
        val f = File(File(ctx.cacheDir, "several").also { it.mkdirs() }, "lease.pdf"); val d = PdfDocument(); val p = d.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create()); p.canvas.drawText("Lease", 60f, 90f, Paint().apply { textSize = 44f }); d.finishPage(p); FileOutputStream(f).use { d.writeTo(it) }; d.close()
        share(listOf(f), "application/pdf"); until { there("job-pdfsign") }
        for (r in listOf("pdfsign", "pdfform", "pdfannotate", "pdfredact", "pdfpages", "pdfconvert", "pdfsearchable", "pdfprotect", "fitit")) assertTrue("$r for a PDF", there("job-$r"))
        shot("one-pdf-page"); tap("job-pdfsign"); until { ToolInbox.empty }; drawn("pdf-page"); shot("one-pdf-in-sign")
    }
    /** The phone closed Tenzy in the background: the photos picked are still there, though the right to read them has ended. */
    @Test fun pickedFilesComeBackAfterThePhoneClosesTenzy() {
        val was = receipts().take(2); val from = was.map { Uri.fromFile(it.copyTo(File(it.parentFile, "gone-" + it.name), true)) }
        FileArrivals.give(from); until { from.all { com.handytools.app.tools.power.ArrivalsKept.copied(it) } }
        from.forEach { File(it.path!!).delete() }; FileArrivals.forget(); assertTrue(FileArrivals.uris.isEmpty())
        FileArrivals.restore(ctx); assertEquals(2, FileArrivals.uris.size)
        FileArrivals.uris.forEachIndexed { i, u -> assertEquals(was[i].length(), ctx.contentResolver.openInputStream(u)!!.use { it.readBytes().size }.toLong()) }
        com.handytools.app.tools.power.ArrivalsKept.clear(ctx)
    }

    @Test fun oneReceiptLeadsWithItsOwnJob() {
        share(receipts().take(1), "image/jpeg")
        until(120_000) { there("receipt-row-0") }
        assertTrue("above Open", rule.onNodeWithTag("receipts-card").fetchSemanticsNode().positionInRoot.y < rule.onNodeWithTag("file-open").fetchSemanticsNode().positionInRoot.y)
        shot("one-receipt")
    }

    /** The page behind can't be seen through what's over it: the ground is painted, whole. */
    private fun solid() { until { there("solid") }; Thread.sleep(900)
        // It reaches the top of the screen: no strip of the page behind it under the clock.
        val b = inst.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false); val x = b.width / 2
        fun far(a: Int, c: Int) = kotlin.math.abs(Color.red(a) - Color.red(c)) + kotlin.math.abs(Color.green(a) - Color.green(c)) + kotlin.math.abs(Color.blue(a) - Color.blue(c))
        val jump = (4..110).maxOf { far(b.getPixel(x, it), b.getPixel(x, it + 2)) }
        assertTrue("one page from the top of the screen, a step of $jump under the clock", jump < 40) }
    /** A picture that is really there: it has light and dark in it, not one flat colour with a dot. */
    private fun drawn(tag: String) {
        until(30_000) { there(tag) }; val b = rule.onNodeWithTag(tag).captureToImage().asAndroidBitmap(); var light = 0; var dark = 0; var n = 0
        for (x in 0 until b.width step 5) for (y in 0 until b.height step 5) { val c = b.getPixel(x, y); val l = (Color.red(c) + Color.green(c) + Color.blue(c)) / 3; n++; if (l > 220) light++; if (l < 110) dark++ }
        assertTrue("$tag shows a page: $light light, $dark dark of $n", light > n / 4 && dark > n / 1000)
    }
    /** Word, PowerPoint, Excel as others make it (shared words, a date, a gap) and CSV: their own words are on the page before saving. */
    @Test fun documentsAreShownBeforeTheyAreSaved() {
        fun zip(name: String, vararg parts: Pair<String, String>) = File(File(ctx.cacheDir, "several").also { it.mkdirs() }, name).also { f -> java.util.zip.ZipOutputStream(FileOutputStream(f)).use { z -> parts.forEach { (n, x) -> z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(x.toByteArray()); z.closeEntry() } } }
        val types = "[Content_Types].xml" to "<Types/>"
        val files = listOf(
            zip("letter.docx", types, "word/document.xml" to "<w:document><w:body><w:p><w:r><w:t>Dear neighbour</w:t></w:r></w:p></w:body></w:document>") to "Dear neighbour",
            zip("talk.pptx", types, "ppt/slides/slide1.xml" to "<p:sld><a:p><a:r><a:t>Garden plans</a:t></a:r></a:p></p:sld>") to "Garden plans",
            zip("budget.xlsx", types, "xl/sharedStrings.xml" to "<sst><si><t>Rent</t></si><si><t>Due</t></si></sst>", "xl/styles.xml" to "<styleSheet><cellXfs><xf numFmtId=\"0\"/><xf numFmtId=\"14\"/></cellXfs></styleSheet>",
                "xl/worksheets/sheet1.xml" to "<worksheet><sheetData><row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"C1\" t=\"s\"><v>1</v></c></row><row r=\"2\"><c r=\"A2\"><v>1450.5</v></c><c r=\"C2\" s=\"1\"><v>46023</v></c></row></sheetData></worksheet>") to "2026-01-01",
            File(File(ctx.cacheDir, "several"), "list.csv").also { it.writeText("Name,Town\nMaya,Springfield\n") } to "Springfield")
        open = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra("route", "home"))
        for ((f, words) in files) {
            rule.runOnUiThread { LookFirst.show(f, "*/*") }; until { there("look-first") && says(words) }; assertFalse(f.name, says("no readable text")); solid(); shot("look-first-${f.extension}")
            rule.runOnUiThread { LookFirst.show(emptyList(), "*/*") }; rule.waitForIdle()
        }
    }

    private fun newest(ext: String, since: Long): File? = ctx.cacheDir.listFiles()!!.filter { it.extension == ext && it.lastModified() >= since - 1000 && it.length() > 0 }.maxByOrNull { it.lastModified() }
    private fun pages(f: File) = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { d -> PdfRenderer(d).use { it.pageCount } }

    @Test fun fourPhotosBecomeOnePdf() {
        val t = System.currentTimeMillis(); share(receipts()); tap("job-onepdf")
        until(120_000) { newest("pdf", t)?.let { pages(it) == 4 } == true }; assertTrue(newest("pdf", t)!!.name, Regex("(Receipts|Photos) \\d+ \\w+ \\d{4}\\.pdf").matches(newest("pdf", t)!!.name)); drawn("pdf-page"); shot("several-one-pdf")
    }
    @Test fun leavingOneOutLeavesItOut() {
        val t = System.currentTimeMillis(); share(receipts()); until { there("thumb-tick-1") }; tap("thumb-tick-1"); shot("several-one-left-out"); tap("job-onepdf")
        until(120_000) { newest("pdf", t)?.let { pages(it) == 3 } == true }
    }
    @Test fun twoPdfsBecomeOne() {
        fun pdf(name: String, n: Int) = File(File(ctx.cacheDir, "several").also { it.mkdirs() }, name).also { f ->
            val d = PdfDocument(); for (i in 1..n) { val p = d.startPage(PdfDocument.PageInfo.Builder(595, 842, i).create()); p.canvas.drawText("$name page $i", 60f, 90f, Paint().apply { textSize = 44f }); d.finishPage(p) }
            FileOutputStream(f).use { d.writeTo(it) }; d.close() }
        val t = System.currentTimeMillis(); share(listOf(pdf("first.pdf", 2), pdf("second.pdf", 3))); until { says("first.pdf") && says("second.pdf") }; Thread.sleep(2_000); shot("several-pdfs"); tap("job-joinpdfs")
        until(120_000) { newest("pdf", t)?.let { pages(it) == 5 } == true }; assertEquals("first and second.pdf", newest("pdf", t)!!.name); drawn("pdf-page"); shot("several-pdfs-joined")
    }
    @Test fun fourPhotosBecomeACollage() {
        share(receipts()); until(120_000) { there("receipt-row-3") && !there("pile-reading") }; tap("job-collage"); until(90_000) { there("collage-make") || there("collage-save") }
        assertTrue("the collage has them all", ToolInbox.empty); shot("several-collage")
    }

    /** Every tool that says it takes several gets them, for every kind it says: the page opens and its picker has taken them. */
    @Test fun everyToolGetsTheFiles() {
        val photos = receipts().take(3).map { Share.address(ctx, it) }
        fun fixture(n: String) = File(File(ctx.cacheDir, "several").also { it.mkdirs() }, n).also { f -> inst.context.assets.open("files/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
        fun two(n: String) = fixture(n).let { a -> val b = File(a.parentFile, "2-" + a.name); a.copyTo(b, true); listOf(Share.address(ctx, a), Share.address(ctx, b)) }
        val files = mapOf(Kind.IMAGE to photos, Kind.VIDEO to two("clip.mov"), Kind.AUDIO to two("sound.m4a"), Kind.PDF to two("letter.pdf"))
        var n = 0; val lost = ArrayList<String>()
        for ((kind, uris) in files) for (j in ManyPlan.tools(kind)) {
            PickLine.clear(); ToolInbox.give(ctx, j.route!!, uris)
            runCatching { open?.close() }
            open = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra("route", j.route))
            val got = runCatching { rule.waitUntil(15_000) { ToolInbox.empty } }.isSuccess; n++
            if (!got) lost += "${j.route}/$kind"
            else if (j.inTurn) { if (runCatching { rule.waitUntil(8_000) { there("pick-line") } }.isFailure) lost += "${j.route}/$kind (no line)" else if (j.route == "meme") shot("in-turn-meme") }
        }
        android.util.Log.i("NEWWORK", "NEWWORK|tools handed several files: $n, lost: $lost"); assertEquals(emptyList<String>(), lost)
    }

    @Test fun theBuilderReadsFourReceiptsIntoOneSheet() {
        val given = receipts().map { Share.address(ctx, it) }
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) { dispatchResult(requestCode, given) } } }
        val s = ActivityScenario.launch(androidx.activity.ComponentActivity::class.java); open = s
        s.onActivity { a -> a.setContentView(androidx.compose.ui.platform.ComposeView(a).also { v -> v.setContent { com.handytools.app.ui.HandyTheme { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
            com.handytools.app.tools.builder.BuilderScreen() } } } }) }
        rule.waitForIdle(); rule.onAllNodesWithText("Photo").onFirst().performScrollTo().performClick(); until { there("these-count") }; assertTrue(says("4 photos"))
        rule.onNodeWithTag("describe-field").performTextInput("read my receipts into Excel"); shot("builder-four-picked"); tap("these-build")
        until { there("plan-page") }; assertEquals("nothing is kept before it's agreed to", 0, ChainStore.load(ctx).size); shot("builder-four-plan"); tap("plan-build")
        until(150_000) { File(ctx.cacheDir.path).listFiles()!!.any { it.extension == "xlsx" && it.length() > 0 } }
        until { there("table-view") && says("CORNER MARKET") }; shot("builder-four-in-one-sheet"); assertTrue("named for what it is", ctx.cacheDir.listFiles()!!.any { it.name.matches(Regex("Receipts \\d{4}-\\d{2}-\\d{2}\\.xlsx")) })
        check(rows(ctx.cacheDir.listFiles()!!.filter { it.extension == "xlsx" }.maxByOrNull { it.lastModified() }!!))
        assertEquals("the tool is kept", 1, ChainStore.load(ctx).size)
    }
}
