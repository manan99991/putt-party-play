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
import com.handytools.app.tools.power.ManyPlan
import org.junit.After
import org.junit.Assert.assertEquals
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

    private class Slip(val shop: String, val date: String, val total: String, val tax: String, val items: List<Pair<String, String>>)
    private val slips = listOf(
        Slip("GREEN GROCER", "2026-12-04", "13.13", "0.98", listOf("Apples" to "4.20", "Bread" to "3.45", "Olive oil" to "4.50")),
        Slip("CITY HARDWARE", "2026-12-09", "27.54", "2.04", listOf("Hammer" to "18.00", "Nails" to "7.50")),
        Slip("BLUE CAFE", "2026-12-11", "10.80", "0.80", listOf("Latte" to "4.50", "Sandwich" to "5.50")),
        Slip("BOOK CORNER", "2026-12-15", "21.60", "1.60", listOf("Atlas" to "12.00", "Notebook" to "8.00")))
    private fun drawn(s: Slip, k: Float): Bitmap {
        val b = Bitmap.createBitmap((900 * k).toInt(), (1300 * k).toInt(), Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.rgb(250, 249, 246)); c.scale(k, k)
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
    @Suppress("DEPRECATION")
    private fun saved(b: Bitmap, name: String, f: Bitmap.CompressFormat, q: Int): File = File(File(ctx.cacheDir, "several").also { it.mkdirs() }, name).also { o -> FileOutputStream(o).use { b.compress(f, q, it) } }
    /** As they come out of a chat: a JPG, a PNG, a WebP, and small ones of 14 to 32 KB; one with a name that lies. */
    @Suppress("DEPRECATION")
    private fun receipts(): List<File> = listOf(
        saved(drawn(slips[0], 1.2f), "IMG_1.jpg", Bitmap.CompressFormat.JPEG, 85), saved(drawn(slips[1], 0.9f), "shot.png", Bitmap.CompressFormat.PNG, 100),
        saved(drawn(slips[2], 0.62f), "forwarded.webp", Bitmap.CompressFormat.WEBP, 60), saved(drawn(slips[3], 0.55f), "small.png", Bitmap.CompressFormat.JPEG, 62))
        .also { l -> android.util.Log.i("NEWWORK", "NEWWORK|receipt files " + l.joinToString { "${it.name} ${it.length() / 1024} KB" }) }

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
    private fun shot(name: String) { runCatching { rule.waitForIdle() }; Thread.sleep(700); device.takeScreenshot(File(File(ctx.filesDir, "shots").also { it.mkdirs() }, "$name.png")) }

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
            assertEquals(s.shop, r!![at["Merchant"]!!].uppercase()); assertEquals(s.total.toDouble(), r[at["Total"]!!].toDouble(), 0.001); assertEquals(s.tax.toDouble(), r[at["Tax"]!!].toDouble(), 0.001)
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
        val f = LookFirst.files.single(); assertEquals("xlsx", f.extension); check(rows(f)); shot("several-receipts-3-excel")
        rule.runOnUiThread { LookFirst.show(emptyList(), "*/*") }
        tap("receipts-to-sheet"); until { there("receipts-said") }
        assertEquals(4, com.handytools.app.tools.builder.TextTidy.sheetRows(PaperFinds.expenseSheet(ctx).readText()))
        tap("receipts-to-sheet"); assertEquals("adding twice adds nothing", 4, com.handytools.app.tools.builder.TextTidy.sheetRows(PaperFinds.expenseSheet(ctx).readText()))
        shot("several-receipts-4-added")
    }

    @Test fun oneReceiptLeadsWithItsOwnJob() {
        share(receipts().take(1), "image/jpeg")
        until(120_000) { there("receipt-row-0") }
        assertTrue("above Open", rule.onNodeWithTag("receipts-card").fetchSemanticsNode().positionInRoot.y < rule.onNodeWithTag("file-open").fetchSemanticsNode().positionInRoot.y)
        shot("one-receipt")
    }

    private fun newest(ext: String, since: Long): File? = ctx.cacheDir.listFiles()!!.filter { it.extension == ext && it.lastModified() >= since - 1000 && it.length() > 0 }.maxByOrNull { it.lastModified() }
    private fun pages(f: File) = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { d -> PdfRenderer(d).use { it.pageCount } }

    @Test fun fourPhotosBecomeOnePdf() {
        val t = System.currentTimeMillis(); share(receipts()); tap("job-onepdf")
        until(120_000) { newest("pdf", t)?.let { pages(it) == 4 } == true }; shot("several-one-pdf")
    }
    @Test fun leavingOneOutLeavesItOut() {
        val t = System.currentTimeMillis(); share(receipts()); until { there("thumb-tick-1") }; tap("thumb-tick-1"); shot("several-one-left-out"); tap("job-onepdf")
        until(120_000) { newest("pdf", t)?.let { pages(it) == 3 } == true }
    }
    @Test fun twoPdfsBecomeOne() {
        fun pdf(name: String, n: Int) = File(File(ctx.cacheDir, "several").also { it.mkdirs() }, name).also { f ->
            val d = PdfDocument(); for (i in 1..n) { val p = d.startPage(PdfDocument.PageInfo.Builder(595, 842, i).create()); p.canvas.drawText("$name page $i", 60f, 90f, Paint().apply { textSize = 24f }); d.finishPage(p) }
            FileOutputStream(f).use { d.writeTo(it) }; d.close() }
        val t = System.currentTimeMillis(); share(listOf(pdf("first.pdf", 2), pdf("second.pdf", 3))); tap("job-joinpdfs")
        until(120_000) { newest("pdf", t)?.let { pages(it) == 5 } == true }; shot("several-pdfs-joined")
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
        until { says("Name your tool") || says("Save") }; rule.onAllNodesWithText("Save").onFirst().performScrollTo().performClick()
        until(150_000) { File(ctx.cacheDir.path).listFiles()!!.any { it.extension == "xlsx" && it.length() > 0 } }
        shot("builder-four-in-one-sheet")
        check(rows(ctx.cacheDir.listFiles()!!.filter { it.extension == "xlsx" }.maxByOrNull { it.lastModified() }!!))
        assertEquals("the tool is kept", 1, ChainStore.load(ctx).size)
    }
}
