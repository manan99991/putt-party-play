package com.handytools.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.handytools.app.tools.Share
import com.handytools.app.tools.autoruns.Autoruns
import com.handytools.app.tools.autoruns.PaperFinds
import com.handytools.app.tools.autoruns.ReceiptsRun
import com.handytools.app.tools.autoruns.ReceiptsWaiting
import com.handytools.app.tools.builder.SheetStore
import com.handytools.app.tools.builder.SheetsScreen
import com.handytools.app.ui.HandyTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch

/**
 * The receipts run and sharing, the faults the owner hit on 22 Dec, each held to what the person gets: photos that never open
 * don't hold up the rest; finds show as they're made; Stop stops; an older receipt waits until it's dealt with; the sheet gets each
 * receipt once; and what's shared is a finished copy that opens the phone's own share sheet every time.
 */
@RunWith(AndroidJUnit4::class)
class ReceiptsAndSharingOnDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val ui get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val added = ArrayList<Uri>()
    private fun log(s: String) = Log.i("NEWWORK", "NEWWORK|$s")

    @Before fun clean() {
        File(ctx.filesDir, "receipts-waiting.json").delete(); File(ctx.filesDir, "lists").deleteRecursively(); File(ctx.filesDir, "lists-before").deleteRecursively(); File(ctx.cacheDir, "sent").deleteRecursively()
        ctx.getSharedPreferences("autoruns", 0).edit().clear().commit()
    }
    @After fun away() { added.forEach { runCatching { ctx.contentResolver.delete(it, null, null) } }; clean() }

    private fun receipt(shop: String, day: String, item: String, tax: String, total: String): Bitmap {
        val b = Bitmap.createBitmap(900, 1300, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 48f; typeface = android.graphics.Typeface.MONOSPACE }
        listOf(shop to "", "12 Main Street" to "", day to "", "Sandwiches" to item, "Subtotal" to item, "Tax" to tax, "Total" to total, "Thank you" to "").forEachIndexed { i, (l, r) ->
            c.drawText(l, 60f, 140f + i * 110f, p); if (r.isNotEmpty()) c.drawText(r, 840f - p.measureText(r), 140f + i * 110f, p)
        }
        return b
    }
    private fun toGallery(b: Bitmap): Uri {
        val v = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "receipt-test-${System.nanoTime()}.jpg"); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/TenzyTest")
        }
        val u = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
        ctx.contentResolver.openOutputStream(u)!!.use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        added += u; return u
    }
    private fun text(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

    @Test fun photosThatNeverOpenDontHoldUpTheRest() = runBlocking<Unit> {
        val never = CountDownLatch(1); val t0 = System.currentTimeMillis()
        val shots = (0 until 25).map { i -> PaperFinds.Shot("$i", 0, i.toLong()) { if (i >= 21) { never.await(); null } else Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888) } }      // the four newest are stuck, as on the owner's phone
        val at = ArrayList<Long>(); val said = java.util.Collections.synchronizedList(ArrayList<Int>())
        val missed = PaperFinds.sweep(shots, PaperFinds.Limits(open = 1_500), words = { "words" }, progress = { d, n -> assertEquals(25, n); said += d }) { _, _, _ -> at += System.currentTimeMillis() - t0 }
        val all = System.currentTimeMillis() - t0
        log("25 photos, 4 stuck: first read at ${at.first()} ms, all done in $all ms")
        assertTrue("the first one is read at once, not after the stuck ones (${at.first()} ms)", at.first() < 1_200)
        assertEquals(setOf("21", "22", "23", "24"), missed.toSet()); assertEquals(21, at.size)
        assertTrue("done in the time two stuck ones take, not in minutes ($all ms)", all < 8_000)
        assertEquals("every photo moved the bar", 25, said.max())
        // A reader that's slow to start costs nobody their receipt: those photos get a second go.
        val slowFirst = java.util.concurrent.atomic.AtomicInteger(); val got = java.util.Collections.synchronizedList(ArrayList<String>())
        val lost = PaperFinds.sweep(shots.take(6), PaperFinds.Limits(read = 500), words = { if (slowFirst.getAndIncrement() < 3) Thread.sleep(1_200); "words" }) { s, _, _ -> got += s.id }
        assertEquals("none given up on", emptyList<String>(), lost); assertEquals(6, got.toSet().size); assertEquals("each told once", 6, got.size)
        // A reader that never answers is the same.
        val t1 = System.currentTimeMillis()
        val stuck = PaperFinds.sweep(shots.take(2), PaperFinds.Limits(read = 700), words = { never.await(); "" }) { _, _, _ -> }
        assertEquals(2, stuck.size); assertTrue(System.currentTimeMillis() - t1 < 4_000)
        // And the quick look at an alarm stops when its time is up, leaving the rest for next time.
        val slow = (0 until 40).map { i -> PaperFinds.Shot("$i", 0, 0) { Thread.sleep(200); Bitmap.createBitmap(9, 9, Bitmap.Config.ARGB_8888) } }
        val t2 = System.currentTimeMillis(); val rest = PaperFinds.sweep(slow, PaperFinds.Limits(all = 600), words = { "" }) { _, _, _ -> }
        assertTrue("some are left (${rest.size})", rest.size in 10..39); assertTrue(System.currentTimeMillis() - t2 < 4_000)
        never.countDown()
    }

    @Test fun aReceiptWaitsUntilItsAddedAndGoesInOnce() {
        val a = receipt("CORNER CAFE", "12/02/2026", "13.72", "1.10", "14.82")
        val first = toGallery(a); toGallery(a)                                   // saved twice
        toGallery(receipt("SHOP NAME", "12/03/2026", "41.95", "58.50", "100.45"))   // a form's own words, and a tax that can't be
        rule.setContent { HandyTheme { ReceiptsRun({}) } }
        fun rows() = rule.onAllNodesWithTag("receipt-row").fetchSemanticsNodes().size
        fun looking() = rule.onAllNodesWithTag("autorun-stop").fetchSemanticsNodes().isNotEmpty()
        val wait = runCatching { rule.waitUntil(120_000) { rows() >= 2 && !looking() } }
        if (wait.isFailure) fail("${wait.exceptionOrNull()}; rows ${rows()}, still looking ${looking()}, missed ${rule.onAllNodesWithTag("receipts-missed").fetchSemanticsNodes().size}, none ${rule.onAllNodesWithTag("receipts-none").fetchSemanticsNodes().size}, waiting ${ReceiptsWaiting.load(ctx).waiting}")
        val w = ReceiptsWaiting.load(ctx).waiting
        log("waiting: ${w.map { listOf(it.merchant, it.total, it.tax, it.taxOdd, it.dated) }}")
        assertEquals("the one saved twice waits once", 2, w.size)
        val cafe = w.single { it.total == "14.82" }; assertEquals("1.10", cafe.tax); assertTrue(cafe.merchant, cafe.merchant.contains("CORNER", true)); assertTrue(cafe.saved > 0)
        val odd = w.single { it.total == "100.45" }; assertEquals("no shop can be read, and none is made up", "", odd.merchant); assertTrue(odd.taxOdd); assertEquals("", odd.tax)
        rule.onAllNodesWithTag("receipt-tax-odd", useUnmergedTree = true).onFirst().performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithTag("receipt-saved", useUnmergedTree = true).onFirst().performScrollTo().assertIsDisplayed()
        // The day's reminder: said once, whatever time it's asked again, and again the next day while any wait.
        assertEquals("2 receipts waiting to go into your expense sheet.", Autoruns.receiptsNews(ctx, 2, 0, "2026-12-23"))
        assertNull(Autoruns.receiptsNews(ctx, 2, 0, "2026-12-23")); assertTrue(Autoruns.receiptsNews(ctx, 1, 0, "2026-12-24")!!.startsWith("1 receipt waiting"))
        assertNull("none waiting, nothing said", Autoruns.receiptsNews(ctx, 0, 0, "2026-12-25"))

        // One is skipped, the other added.
        rule.onAllNodesWithTag("receipt-skip").let { all -> all[w.indexOf(odd)] }.performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithTag("receipts-add").performScrollTo().performClick(); rule.waitForIdle()
        val sheet = PaperFinds.expenseSheet(ctx).readText(); log("sheet: " + sheet.replace("\n", " / "))
        val rows = sheet.lines(); assertEquals(sheet, 2, rows.size)
        assertTrue(sheet, Regex("""2026-(12-02|02-12),.*CORNER.*,14\.82,1\.10,""", RegexOption.IGNORE_CASE).matches(rows[1]))
        assertTrue(ReceiptsWaiting.load(ctx).waiting.isEmpty())
        // Looked for again, with one more copy of the photo in the gallery: neither comes back.
        toGallery(a)
        runBlocking { PaperFinds.gatherReceipts(ctx) }
        assertEquals("added and skipped ones never come back", emptyList<PaperFinds.Receipt>(), ReceiptsWaiting.load(ctx).waiting)
        val again = PaperFinds.addToSheet(ctx, listOf(cafe.copy(merchant = "Hotel")))
        assertEquals("the sheet itself refuses it under another name", 0, again.rows); assertEquals(1, again.already)
        assertNotEquals("", first.toString())
    }

    @Test fun findsShowWhileItLooksAndStopStops() {
        val found = PaperFinds.Receipt("content://x/1", "Blue Door", "9.00", 1_790_000_000_000L, dated = true, saved = 1_795_000_000_000L)
        rule.setContent { HandyTheme { ReceiptsRun({}, gather = { c, progress, tell ->
            progress(0, 25); delay(300); ReceiptsWaiting.update(c) { it.offered(found) }; progress(1, 25); tell(); delay(600_000); 0
        }) } }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("receipt-row").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("still looking, and it says how far", "Looking at photo 2 of 25", text("receipts-stage"))
        rule.onNodeWithTag("autorun-progress").assertExists()
        rule.onNodeWithTag("autorun-stop").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("receipts-stage").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText("Stopped. What was found is kept.").assertExists(); rule.onNodeWithTag("receipts-again").assertExists()
        assertEquals("what was found is kept", 1, rule.onAllNodesWithTag("receipt-row").fetchSemanticsNodes().size)
        assertNull("a stopped look isn't counted as a finished one", Autoruns.lastRun(ctx, com.handytools.app.tools.autoruns.SmartRuns.Kind.RECEIPTS))
    }

    @Test fun whatsSharedIsACopyMadeAtTheTap() {
        val f = File(File(ctx.filesDir, "lists").also { it.mkdirs() }, "Expenses 2026-12.csv"); f.writeText("Date,Merchant,Total,Tax,Currency\n2026-12-20,Hotel,100.45,,")
        val was = f.readText(); val sent = Share.steady(ctx, f)
        f.appendText("\n2026-12-21,Cafe,4.50,,"); f.delete()
        assertEquals("a row added, or the sheet deleted, after the tap doesn't change what was sent", was, sent.readText()); assertEquals("Expenses 2026-12.csv", sent.name)
        assertEquals("another app can read it", was, ctx.contentResolver.openInputStream(Share.address(ctx, sent))!!.use { it.readBytes().decodeToString() })
        // A big one is copied too, away from the screen, and outlives the working file it came from.
        val big = File(ctx.cacheDir, "big-share-test.mp4"); java.io.RandomAccessFile(big, "rw").use { it.setLength(60_000_000L) }
        val t = System.nanoTime(); val link = Share.steady(ctx, big, big = true); val ms = (System.nanoTime() - t) / 1_000_000; big.delete()
        log("60 MB ready to share in $ms ms"); assertEquals(60_000_000L, link.length())
    }

    @Test fun theSheetsSendButtonOpensThePhonesShareSheetEveryTime() {
        val f = File(File(ctx.filesDir, "lists").also { it.mkdirs() }, "Expenses 2026-12.csv")
        f.writeText("Date,Merchant,Total,Tax,Currency\n2026-12-20,Hotel,100.45,58.50,\n,Shop Name,100.45,58.50,\n,Hotel,100.45,58.50,")
        rule.setContent { HandyTheme { SheetsScreen {} } }
        repeat(3) { n ->
            rule.onNodeWithTag("sheet-send").performScrollTo().performClick(); if (n == 1) runCatching { rule.onNodeWithTag("sheet-send").performClick() }     // a second tap while it's coming up
            val end = System.currentTimeMillis() + 15_000
            fun up() = ui.hasObject(By.pkg("android").depth(0)) || ui.hasObject(By.pkg("com.android.intentresolver").depth(0))
            while (!up() && System.currentTimeMillis() < end) Thread.sleep(200)
            assertTrue("time ${n + 1}: the share sheet comes up (on screen: ${ui.currentPackageName})", up())
            ui.pressBack(); assertTrue("and one Back leaves it", ui.wait(Until.hasObject(By.text("My sheets").pkg(ctx.packageName)), 10_000) == true)
            Thread.sleep(800)
        }
        // What went was a real Excel file: opened again by the app's own reader, every row and number is there.
        val sent = File(ctx.cacheDir, "sent").walkTopDown().filter { it.isFile }.toList(); assertTrue(sent.joinToString { it.name }, sent.isNotEmpty() && sent.all { it.name == "Expenses 2026-12.xlsx" })
        val back = com.handytools.app.tools.builder.BuilderInputs.richDocumentText(ctx, Uri.fromFile(sent.last()), sent.last().name).orEmpty(); assertTrue(back, back.contains("Merchant") && back.contains("Hotel") && back.contains("100.45"))
        // The rows that repeat a receipt come out, and go back in.
        rule.onNodeWithText("Expenses 2026-12", useUnmergedTree = true).performScrollTo().performClick(); rule.waitForIdle()
        assertEquals("2 rows look like receipts that are already in this sheet.", text("sheet-repeats"))
        rule.onNodeWithTag("sheet-remove-repeats").performScrollTo().performClick(); rule.waitForIdle()
        assertEquals(listOf("Date,Merchant,Total,Tax,Currency", "2026-12-20,Hotel,100.45,58.50,"), f.readLines())
        assertTrue(SheetStore.canPutBack(ctx, SheetStore.all(ctx).single()))
        rule.onNodeWithTag("sheet-put-back").performScrollTo().performClick(); rule.waitForIdle(); assertEquals(4, f.readLines().size)
    }
}
