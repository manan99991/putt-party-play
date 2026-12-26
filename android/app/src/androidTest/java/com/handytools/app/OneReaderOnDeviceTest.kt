package com.handytools.app

import android.content.ContentValues
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.KeptPages
import com.handytools.app.tools.autoruns.PaperFinds
import com.handytools.app.tools.autoruns.ReceiptsWaiting
import com.handytools.app.tools.builder.Block
import com.handytools.app.tools.builder.Chain
import com.handytools.app.tools.builder.ChainRunner
import com.handytools.app.tools.builder.Outcome
import com.handytools.app.tools.builder.Payload
import com.handytools.app.tools.builder.Step
import com.handytools.app.tools.receipts.ReceiptRules
import com.handytools.app.tools.receipts.ReceiptVault
import com.handytools.app.tools.scancsv.photoText
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The same photo through every way a receipt can come in gives the same shop, day and total; and one too blurred to read is never filed with a wrong total. */
@RunWith(AndroidJUnit4::class)
class OneReaderOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands; private val added = ArrayList<Uri>()
    @Before fun up() { h = Hands(); inst.runOnMainSync { for (r in listOf("docs", "receipts", "scancsv", "billsplit")) KeptPages.drop(KeptPages.of(h.ctx, r)) } }
    @After fun down() { added.forEach { runCatching { h.ctx.contentResolver.delete(it, null, null) } }; File(h.ctx.filesDir, "receipts-waiting.json").delete(); h.close() }
    private fun asset(n: String) = File(h.room, n).also { f -> inst.context.assets.open("receipts/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun uri(f: File) = FileProvider.getUriForFile(h.ctx, h.ctx.packageName + ".fileprovider", f)
    private fun day(ms: Long?) = ms?.let { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it)) }
    /** What each way made of [n]: day and total. */
    private fun ways(n: String): Map<String, String> = runBlocking {
        val f = asset(n); val out = LinkedHashMap<String, String>(); val u = uri(f)
        val words = photoText(BitmapFactory.decodeFile(f.path)); ReceiptRules.read(words).let { out["copy a table"] = "${ReceiptVault.guessDate(words)} ${it.total?.let { v -> "%.2f".format(Locale.US, v) }.orEmpty()}${if (it.check) " ?" else ""}" }
        fun said(r: PaperFinds.Receipt?) = if (r == null) "not a receipt" else "${if (r.dated) day(r.dateMs) else null} ${r.total}${if (r.check) " ?" else ""}"
        PaperFinds.readThese(h.ctx, mapOf(u to false), { _, _ -> }) { _, s -> out["one shared photo"] = said(s.receipts.firstOrNull()) }
        val other = uri(asset(if (n == "ft_2042.jpg") "ft_2041.jpg" else "ft_2042.jpg")); PaperFinds.readThese(h.ctx, mapOf(other to false, u to false), { _, _ -> }) { x, s -> if (x == u) out["several photos"] = said(s.receipts.firstOrNull()) }
        val g = h.ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "one-$n"); put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg"); put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/OneReader") })!!
        added += g; h.ctx.contentResolver.openOutputStream(g)!!.use { o -> f.inputStream().use { it.copyTo(o) } }; File(h.ctx.filesDir, "receipts-waiting.json").delete()
        PaperFinds.gatherReceipts(h.ctx); out["autoruns"] = said(ReceiptsWaiting.load(h.ctx).waiting.firstOrNull { it.photo.substringAfterLast('/') == g.lastPathSegment })
        val row = ChainRunner.run(Chain("row", "Row", listOf(Step(Block.READ_TEXT), Step(Block.EXPENSE_ROW))), Payload.Pic(BitmapFactory.decodeFile(f.path)))
        out["a built tool"] = ((row as? Outcome.Done)?.value as? Payload.Words)?.text?.lines()?.last()?.let { l -> com.handytools.app.tools.receipts.ExpenseCheck.fields(l).let { "${it[0].takeIf { d -> d != "Check the date" }} ${it[2].takeIf { x -> x != "Check this total" } ?: " ?"}" } } ?: "nothing: ${(row as? Outcome.Stopped)?.why}"
        val c = com.handytools.app.tools.receipts.ReceiptRows.papers(com.handytools.app.tools.receipts.ReceiptEyes.read(com.handytools.app.tools.receipts.ReceiptRows.readable(com.handytools.app.tools.power.CaptureImages.load(h.ctx, u)!!))).first().let { com.handytools.app.tools.power.CaptureClassifier.classify(it) }
        out["scan a document"] = "${day(c.purchaseMs)} ${c.total}${if (c.check) " ?" else ""}"
        android.util.Log.i("NEWWORK", "NEWWORK| $n $out"); out
    }
    @Test fun theSameAnswerEveryWay() {
        for ((n, want) in listOf("ft_2042.jpg" to "2026-12-03 16.55", "ft_2041.jpg" to "2026-11-28 186.38", "ft_2043.jpg" to "2026-12-05 1065.76")) { val w = ways(n); assertEquals("$n $w", setOf(want), w.values.toSet()) }
    }
    /** 186.38 can still be seen by a person; the phone may or may not. It reads that, or leaves the total to be put in. */
    @Test fun tooBlurredIsNeverFiledWrong() {
        for ((how, got) in ways("blurry.jpg")) assertTrue("$how: $got", got == "not a receipt" || got.startsWith("nothing") || got.endsWith("186.38") || got.endsWith("?"))
        h.offer = listOf(asset("blurry.jpg")); h.open("receipts"); h.tap("From Photos"); assertTrue(h.until(90, "Save receipt")); h.shot("blurry-kept"); assertTrue(!h.says("3.25")); assertTrue(h.find("Check this total") != null)
    }
    @Test fun onThePages() {
        for ((n, total) in listOf("ft_2042.jpg" to "16.55", "ft_2041.jpg" to "186.38")) {
            h.offer = listOf(asset(n)); inst.runOnMainSync { KeptPages.drop(KeptPages.of(h.ctx, "docs")) }; h.open("docs"); h.tap("Capture"); h.tap("Library"); assertTrue(h.until(90, "Detected")); assertTrue("$n scanned: $total", h.find(total) != null); h.shot("scan-$total")
        }
        val two = listOf("ft_2042.jpg", "ft_2041.jpg").map { uri(asset(it)) }; com.handytools.app.ui.Onboarding.markSeen(h.ctx)
        h.ctx.startActivity(Intent(Intent.ACTION_SEND_MULTIPLE).setClass(h.ctx, MainActivity::class.java).setType("image/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(two)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .apply { clipData = android.content.ClipData.newRawUri("", two[0]).also { c -> c.addItem(android.content.ClipData.Item(two[1])) } })
        assertTrue(h.until(120, "Read 2 receipts")); assertTrue(h.find("16.55") != null && h.find("186.38") != null); h.shot("shared-two")
    }
    /** Edit a video, Shrink: a limit above the clip's own size once made it bigger. */
    @Test fun aClipIsNeverMadeBigger() {
        val f = File(h.room, "located.mp4").also { o -> inst.context.assets.open("tools-a/located.mp4").use { i -> o.outputStream().use { i.copyTo(it) } } }
        val same = runBlocking { com.handytools.app.tools.power.VideoMake.shrink(h.ctx, uri(f), 25L * 1_048_576) {} }!!.file; assertEquals("already under it: as it was", f.length(), same.length())
        inst.runOnMainSync { KeptPages.drop(KeptPages.of(h.ctx, "video")) }; h.offer = listOf(f); h.open("video"); h.tap("Choose a video"); assertTrue(h.until(30, "Do one thing to it")); h.tap("Shrink"); Thread.sleep(1500); h.shot("shrink-limit"); assertTrue("the limit starts below its size", h.find("Shrink under 25 MB") == null && (Regex("Shrink under ([0-9.]+) MB").find(h.ui.findObject(androidx.test.uiautomator.By.textStartsWith("Shrink under"))?.text ?: "")?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0).let { it > 0 && it * 1_000_000 < f.length() } && h.find("Your own limit") != null)
        assertTrue(com.handytools.app.tools.PhoneRoom.full(3L * 1_048_576)); assertTrue(!com.handytools.app.tools.PhoneRoom.full(500L * 1_048_576))
    }
    /** A receipt with no day on it: every way says so, none puts today's. */
    @Test fun noDayIsNeverToday() {
        val w = ways("nodate.jpg"); assertEquals("$w", setOf("null 16.55"), w.values.toSet())
        h.offer = listOf(asset("nodate.jpg")); h.open("receipts"); h.tap("From Photos"); assertTrue(h.until(90, "Save receipt")); assertTrue(h.find("Date: —") != null); assertTrue(h.find("Check the date") != null); h.shot("nodate-keep")
        h.tap("1 year"); assertTrue("a warranty needs the day", h.find("Choose the date first") != null); h.shot("nodate-warranty"); h.tap("Save"); assertTrue("not saved without it", h.says("Save receipt") || h.find("Save receipt") != null)
        h.tap("No warranty"); h.tap("Save"); Thread.sleep(1500); val kept = com.handytools.app.tools.receipts.ReceiptStore.load(h.ctx).maxBy { it.addedMs }; assertEquals(0L, kept.purchaseMs); assertEquals("16.55", kept.total); assertTrue(h.find("Check the date") != null); h.shot("nodate-list")
        inst.runOnMainSync { KeptPages.drop(KeptPages.of(h.ctx, "docs")) }; h.offer = listOf(asset("nodate.jpg")); h.open("docs"); h.tap("Capture"); h.tap("Library"); assertTrue(h.until(90, "Detected")); assertTrue(h.find("Check the date") != null); h.shot("nodate-scan")
        // Waiting from an autorun: held back until the day is put in.
        assertTrue(ReceiptsWaiting.load(h.ctx).waiting.none { it.dateMs != null })
    }
    /** The Excel file, opened and read cell by cell: rupees are INR, and a day that's missing says so. */
    @Test fun theExcelFileSaysRupeesAndWhatIsMissing() = runBlocking {
        val slips = ArrayList<com.handytools.app.tools.power.Slip>()
        for (n in listOf("ft_2043.jpg", "nodate.jpg", "ft_2041.jpg")) { val u = uri(asset(n)); PaperFinds.readThese(h.ctx, mapOf(u to false), { _, _ -> }) { x, s -> slips += com.handytools.app.tools.power.Slip(x, s.receipts.single(), s.texts.single()) } }
        val f = com.handytools.app.tools.power.ReceiptSheet.excel(h.ctx, slips)!!
        val xml = java.util.zip.ZipFile(f).use { z -> z.getInputStream(z.getEntry("xl/worksheets/sheet1.xml")).bufferedReader().readText() }
        fun cell(at: String) = Regex("<c r=\"$at\"[^>]*>(.*?)</c>").find(xml)?.groupValues?.get(1)?.replace(Regex("<[^>]+>"), "").orEmpty()
        android.util.Log.i("NEWWORK", "NEWWORK| excel " + (1..4).map { r -> ('A'..'E').map { cell("$it$r") } })
        assertEquals(listOf("Date", "Merchant", "Total", "Tax", "Currency"), ('A'..'E').map { cell("${it}1") })
        assertEquals(listOf("2026-12-05", "1065.76", "INR"), listOf("A2", "C2", "E2").map(::cell)); assertTrue("the total is a number", Regex("<c r=\"C2\"><v>1065.76</v>").containsMatchIn(xml))
        assertEquals(listOf("Check the date", "16.55", "EUR"), listOf("A3", "C3", "E3").map(::cell)); assertEquals(listOf("2026-11-28", "186.38", "USD"), listOf("A4", "C4", "E4").map(::cell))
    }
}
