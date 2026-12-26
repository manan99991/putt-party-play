package com.handytools.app

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.LookFirst
import com.handytools.app.tools.Share
import com.handytools.app.tools.autoruns.PaperFinds
import com.handytools.app.tools.builder.ChainPlanner
import com.handytools.app.tools.builder.ChainRunScreen
import com.handytools.app.tools.builder.ChainTemplates
import com.handytools.app.tools.builder.Chain
import com.handytools.app.tools.builder.OwnReminders
import com.handytools.app.tools.builder.Block
import com.handytools.app.tools.builder.BuilderHandoff
import com.handytools.app.tools.builder.Step
import com.handytools.app.tools.cutout.Cutout
import com.handytools.app.tools.cutout.CutoutComing
import kotlinx.coroutines.delay
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The faults left when the two repair branches were joined, each held to what the person gets. */
@RunWith(AndroidJUnit4::class)
class JoinedFaultsOnDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx get() = inst.targetContext
    private var open: ActivityScenario<*>? = null

    @Before fun clean() {
        com.handytools.app.tools.builder.ChainStore.save(ctx, emptyList())
        com.handytools.app.ui.Onboarding.markSeen(ctx); File(ctx.filesDir, "lists").deleteRecursively(); LookFirst.files = emptyList(); OwnReminders.load(ctx).forEach { OwnReminders.remove(ctx, it.id) }
        if (android.os.Build.VERSION.SDK_INT >= 33) runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, android.Manifest.permission.POST_NOTIFICATIONS) }
    }
    @After fun shut() { runCatching { open?.close() }; Cutout.stand = null; PaperFinds.standIn = null; PaperFinds.patience = 180_000L; LookFirst.files = emptyList(); File(ctx.filesDir, "lists").deleteRecursively(); OwnReminders.load(ctx).forEach { OwnReminders.remove(ctx, it.id) } }

    private fun file(path: String): File = File(File(ctx.cacheDir, "joined").also { it.mkdirs() }, path.substringAfterLast('/')).also { f -> inst.context.assets.open(path).use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun sh(c: String): String = android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(c)).bufferedReader().use { it.readText() }
    private fun tag(t: String) = rule.onAllNodes(hasTestTag(t), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun says(t: String) = rule.onAllNodes(hasText(t, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun until(ms: Long = 40_000, what: () -> Boolean) = try { rule.waitUntil(ms) { runCatching(what).getOrDefault(false) } } catch (e: Throwable) { Shots.save("joined-waited")
        // What was on the page, and whether it could be read at all.
        throw AssertionError("still waiting; " + runCatching { what() }.fold({ "the last look said $it" }, { "the page couldn't be read: ${it.javaClass.simpleName} ${it.message?.take(200)}" }) + "; on the page: " +
            runCatching { rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Text), true).fetchSemanticsNodes().joinToString(" | ") { n -> n.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text } } }.getOrDefault("?"), e) }
    private fun page(route: String) { open = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra("route", route)); rule.waitForIdle() }
    private fun runs(c: Chain, photo: File) {
        val s = ActivityScenario.launch(androidx.activity.ComponentActivity::class.java); open = s
        s.onActivity { a -> a.setContentView(androidx.compose.ui.platform.ComposeView(a).also { v -> v.setContent { com.handytools.app.ui.HandyTheme { ChainRunScreen(c, initial = Share.address(ctx, photo)) {} } } }) }
    }
    private fun sheet() = PaperFinds.expenseSheet(ctx).takeIf { it.exists() }?.readText().orEmpty()

    // A photo of a receipt to a row in this month's sheet

    @Test fun theReadyJobPutsTheReceiptInTheExpenseSheet() {
        val job = ChainTemplates.all.first { it.id == "receipt-run" }; assertEquals("Read a receipt into your expenses", job.name)
        runs(job, file("receipts/harbour-cafe.jpg")); until(90_000) { sheet().isNotEmpty() }
        val rows = sheet().trim().lines(); android.util.Log.i("NEWWORK", "NEWWORK|job sheet|" + rows.joinToString(" / "))
        assertEquals("a heading and one row", 2, rows.size); assertEquals("Date,Merchant,Total,Tax,Currency", rows[0]); assertTrue(rows[1], rows[1].contains("HARBOUR", true) && Regex("\\d+\\.\\d{2}").containsMatchIn(rows[1]))
        until { says("HARBOUR") || says("Harbour") }; Shots.save("joined-receipt-row")
        // The same receipt again isn't a second expense.
        open?.close(); runs(job.copy(id = "again"), file("receipts/harbour-cafe.jpg")); Thread.sleep(12_000); assertEquals(2, sheet().trim().lines().size)
    }

    @Test fun aBuiltToolPutsTheReceiptInTheExpenseSheet() {
        val c = ChainPlanner.answer("read a receipt photo and add it to my expenses").chain!!
        assertEquals(listOf(Block.READ_TEXT, Block.EXPENSE_ROW, Block.ADD_TO_LIST), c.steps.map { it.block })
        runs(c.copy(id = "built-receipt"), file("receipts/pine-hardware.png")); until(90_000) { sheet().isNotEmpty() }
        val rows = sheet().trim().lines(); assertEquals(2, rows.size); assertTrue(rows[1], rows[1].contains("PINE", true) && Regex("\\d+\\.\\d{2}").containsMatchIn(rows[1]))
    }

    // Reminders asked for in a search box

    @Test fun remindMeIsAReminderAndNotAListOfTools() {
        page("home"); until { tag("home-search") }
        rule.onNode(hasTestTag("home-search")).performTextInput("remind me to call Mum at 6"); until { says("Set this reminder") }
        assertTrue("no tools under it", com.handytools.app.ui.HomeSearch.find("remind me to call Mum at 6").isEmpty()); assertFalse(says("No tool does that yet.")); Shots.save("joined-remind")
        rule.onNode(hasTestTag("home-build")).performClick(); until { tag("reminder-set-text") }
        val r = OwnReminders.load(ctx).single(); assertEquals("Call Mum", r.text); assertEquals(18, java.time.Instant.ofEpochMilli(r.onceAtMs!!).atZone(java.time.ZoneId.systemDefault()).hour); rule.waitForIdle(); Thread.sleep(800); Shots.save("joined-remind-set")
        open?.close(); OwnReminders.remove(ctx, r.id); page("alltools"); until { tag("allhelpers-search") }
        rule.onNode(hasTestTag("allhelpers-search")).performTextInput("remind me to call Mum at 6"); until { tag("allhelpers-remind") }
        rule.onNode(hasTestTag("allhelpers-remind")).performClick(); until { tag("reminder-set-text") }; assertEquals("Call Mum", OwnReminders.load(ctx).single().text)
    }

    // A page opened from outside while "Have a look first" is up

    @Test fun aPageFromANotificationIsOnTopAndThePreviewComesBack() {
        page("docs"); until { says("Scan a document") }; val f = file("files/letter.pdf")
        inst.runOnMainSync { LookFirst.show(f, "application/pdf") }; until { tag("look-first") }
        ctx.startActivity(Intent(ctx, MainActivity::class.java).putExtra("route", "parked").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        until { says("Find my car") && !tag("look-first") }; Thread.sleep(1_500); assertFalse("it doesn't come back over the new page", tag("look-first")); Shots.save("joined-notice-on-top")
        androidx.test.uiautomator.UiDevice.getInstance(inst).pressBack(); until { tag("look-first") }; assertEquals("the same file", listOf(f), LookFirst.files)
        // Asked for the very page it's on: nothing is in the way, and the file is in Results.
        ctx.startActivity(Intent(ctx, MainActivity::class.java).putExtra("route", "docs").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        until { !tag("look-first") && says("Scan a document") }
        until { com.handytools.app.tools.builder.RunHistory.all(ctx).any { "letter" in it.toString() } }
    }

    // Google's cut-out never holds a page up

    private class Slow : Cutout.Parts {
        @Volatile var go = false; private var there = false
        private fun blob(p: Bitmap, c: Int) = Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888).also { b -> android.graphics.Canvas(b).drawOval(p.width * .2f, p.height * .1f, p.width * .8f, p.height * .9f, android.graphics.Paint().apply { color = c }) }
        override suspend fun here() = there
        override suspend fun fetch(progress: (Float) -> Unit): Boolean { while (!go) delay(200); there = true; return true }
        override suspend fun subject(photo: Bitmap): Bitmap? = blob(photo, 0xFF2040E0.toInt())
        override suspend fun person(photo: Bitmap): Bitmap? = null
        override suspend fun rough(photo: Bitmap): Bitmap? = blob(photo, 0xFFE08020.toInt())
    }
    private fun slow() = Slow().also { Cutout.stand = it; inst.runOnMainSync { CutoutComing.forget() } }
    /** How much of the screen is the rough one's orange and the finer one's blue. */
    private fun seen(): Pair<Int, Int> { val b = inst.uiAutomation.takeScreenshot(); var o = 0; var u = 0
        for (y in 0 until b.height step 12) for (x in 0 until b.width step 12) { val p = b.getPixel(x, y); val r = p shr 16 and 255; val g = p shr 8 and 255; val l = p and 255
            if (r in 205..240 && g in 110..145 && l in 15..60) o++; if (r in 15..50 && g in 45..85 && l in 205..240) u++ }
        return o to u }
    private fun swaps(name: String, g: Slow, show: () -> Unit = {}) {
        until(60_000) { tag("cutout-coming") }; show(); until { seen().first > 40 }; Shots.save("joined-$name-rough"); g.go = true
        until { !tag("cutout-coming") }; show(); until { seen().let { it.second > 40 && it.first < 10 } }; Shots.save("joined-$name-better")
    }

    @Test fun builtToolsShowTheRoughCutOutAndSwapIt() { val g = slow(); runs(Chain("cut-now", "Cut it out", listOf(Step(Block.CUTOUT))), file("tools-b/cat.jpg")); swaps("built", g) }

    @Test fun mediaStudioShowsTheRoughCutOutAndSwapsIt() {
        val g = slow(); inst.runOnMainSync { com.handytools.app.tools.ToolInbox.give(ctx, "media", listOf(Share.address(ctx, file("tools-b/cat.jpg")))) }; page("media")
        until { tag("media-job-1") }; rule.onNode(hasTestTag("media-job-1")).performScrollTo().performClick(); until { says("Remove background") }
        rule.onNode(androidx.compose.ui.test.hasContentDescription("Remove background")).performScrollTo().performClick(); swaps("media", g)
    }

    @Test fun theProductPhotoShowsTheRoughCutOutAndSwapsIt() {
        val g = slow(); inst.runOnMainSync { com.handytools.app.tools.ToolInbox.give(ctx, "media", listOf(Share.address(ctx, file("tools-b/cat.jpg")))) }; page("media")
        until { tag("media-job-6") }; rule.onNode(hasTestTag("media-job-6")).performScrollTo().performClick(); swaps("product", g)
    }

    @Test fun thePassportPhotoShowsTheRoughCutOutAndSwapsIt() {
        val g = slow(); inst.runOnMainSync { com.handytools.app.tools.ToolInbox.give(ctx, "media", listOf(Share.address(ctx, file("tools-b/cat.jpg")))) }; page("media")
        until { tag("media-job-3") }; rule.onNode(hasTestTag("media-job-3")).performScrollTo().performClick()
        until { says("Crop to passport size") }; rule.onNode(androidx.compose.ui.test.hasContentDescription("Crop to passport size")).performScrollTo().performClick(); swaps("passport", g)
    }

    // The Pro page with a free trial on offer, and without one

    @Test fun theProPageSaysTheTrialItsLengthAndTheFirstCharge() {
        val b = HandyApp.instance.billing; val was = b.isPremium.value; b.setPreviewPremium(false); b.setPreviewTrial(7)
        try {
            page("paywall"); until { says("7 days free, then \$29.99 a year") }
            assertTrue(says("7 days free, then \$2.99 a month")); assertTrue(says("Try Pro free for 7 days"))
            val day = java.time.LocalDate.now().plusDays(7).format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.LONG))
            assertTrue(day, says("Your first payment is on $day")); assertTrue(says("Cancel before the trial ends")); Thread.sleep(800); Shots.save("joined-pro-trial")
            b.setPreviewTrial(null); until { says("Go Pro") }
            assertFalse("no trial is promised", says("days free") || says("trial")); assertFalse(says("first payment")); assertTrue(says("Renews yearly")); Thread.sleep(800); Shots.save("joined-pro-no-trial")
        } finally { b.setPreviewTrial(null); b.setPreviewPremium(was) }
    }

    // A slow phone, a locked PDF, an empty file, and what needs Pro

    private fun send(vararg files: File, type: String = "*/*") {
        val u = ArrayList(files.map { Share.address(ctx, it) })
        val i = Intent(if (u.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).setClass(ctx, MainActivity::class.java).setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        if (u.size > 1) i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, u) else i.putExtra(Intent.EXTRA_STREAM, u[0])
        open = ActivityScenario.launch<MainActivity>(i); rule.waitForIdle()
    }
    private fun four() = arrayOf("harbour-cafe.jpg", "pine-hardware.png", "lakeside-books.webp", "corner-market.webp").map { file("receipts/$it") }.toTypedArray()
    private val slip = "CORNER CAFE\n12/02/2026\nCoffee 13.72\nTax 1.10\nTOTAL 14.82\nVISA 1042\nThank you"

    @Test fun aSlowReaderIsWaitedForAndTheCountIsShown() {
        val n = java.util.concurrent.atomic.AtomicInteger()
        PaperFinds.standIn = { Thread.sleep(12_000); val i = n.incrementAndGet(); slip.replace("14.82", "1$i.82").replace("13.72", "1${i - 1}.72").replace("12/02", "12/0$i") }
        send(*four(), type = "image/*"); until { says("of 4") }; Shots.save("joined-slow-reading")
        until(150_000) { (0..3).all { tag("receipt-row-$it") } && tag("receipts-to-sheet") }; assertEquals("each read once, none given up on", 4, n.get()); Shots.save("joined-slow-read")
    }

    @Test fun aReaderThatNeverAnswersSaysWhichAndCanBeTriedAgain() {
        PaperFinds.patience = 1_500; PaperFinds.standIn = { Thread.sleep(60_000); null }
        send(*four(), type = "image/*"); until(60_000) { tag("pile-unread") }; assertTrue(says("4 of 4 couldn't be read")); assertTrue("which ones", tag("thumbs")); Shots.save("joined-unread")
        PaperFinds.standIn = null; PaperFinds.patience = 180_000
        rule.onNode(hasTestTag("pile-try")).performScrollTo().performClick(); until(150_000) { (0..3).all { tag("receipt-row-$it") } }
    }

    /** The crash of 24 Dec ("performMeasureAndLayout called during measure layout"): one thread draws the page while another measures it. Which one that is, is said here. */
    @org.junit.Before fun whoElseWasMeasuring() {
        val before = Thread.getDefaultUncaughtExceptionHandler(); if (before is Tell) return
        Thread.setDefaultUncaughtExceptionHandler(Tell(before))
    }
    private class Tell(val then: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            Thread.getAllStackTraces().filter { (_, s) -> s.any { "easureAndLayout" in it.methodName || "androidx.compose.ui.test" in it.className } }
                .forEach { (at, s) -> android.util.Log.i("NEWWORK", "NEWWORK|crash on ${t.name}|also busy: ${at.name}: " + s.filter { "compose" in it.className }.take(14).joinToString(" < ") { it.className.substringAfterLast('.') + "." + it.methodName }) }
            then?.uncaughtException(t, e)
        }
    }
    @Test fun aLockedPdfAsksForItsPasswordAndOpens() {
        // Five times over: it came and went, as the keyboard was up in time or not. Who else measures the screen meanwhile is written down.
        OffMain().use { eye -> try {
        for (go in 1..5) {
        open?.close(); File(ctx.cacheDir, "unlocked").deleteRecursively()
        val shut = File(File(ctx.cacheDir, "joined").also { it.mkdirs() }, "locked$go.pdf")
        assertTrue(com.handytools.app.tools.pdf.PdfSecure.apply(ctx, file("files/letter.pdf"), shut, com.handytools.app.tools.pdf.PdfSecureRules.Protection(watermark = "", openPassword = "maple7")))
        send(shut, type = "application/pdf"); until { says("locked with a password") && tag("file-open") }
        rule.onNode(hasTestTag("file-open")).performScrollTo().performClick(); until { tag("pdf-password") }; Shots.save("joined-locked")
        // Typed with keys, once the keyboard is up, as a person would.
        rule.onNode(hasTestTag("pdf-password")).performScrollTo().performClick(); until { sh("dumpsys input_method").contains("mInputShown=true") }; rule.waitForIdle()
        fun typed(n: Int) = until { rule.onNode(hasTestTag("pdf-password")).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text.length == n }
        sh("input text wrong"); typed(5); rule.onNode(hasTestTag("pdf-unlock")).assertIsDisplayed().performClick(); until { tag("pdf-pick-note") }
        sh("input keyevent 67 67 67 67 67"); typed(0); sh("input text maple7"); typed(6); rule.waitForIdle(); Shots.save("joined-keyboard"); rule.onNode(hasTestTag("pdf-unlock")).assertIsDisplayed()
        // The button and the keyboard's tick, turn about.
        if (go % 2 == 0) rule.onNode(hasTestTag("pdf-unlock")).performClick() else sh("input keyevent 66")
        until { tag("pdf-page") }; Shots.save("joined-unlocked")
        }
        } finally { eye.said("with Compose's test tool") } }
    }

    // One file out of many, and what's done to it afterwards

    private fun runsAll(c: Chain, files: List<File>, kind: com.handytools.app.tools.builder.Kind) {
        ctx.cacheDir.listFiles()!!.filter { it.extension == "pdf" }.forEach { it.delete() }
        val s = ActivityScenario.launch(androidx.activity.ComponentActivity::class.java); open = s; val u = files.map { Share.address(ctx, it) }
        s.onActivity { a -> a.setContentView(androidx.compose.ui.platform.ComposeView(a).also { v -> v.setContent { com.handytools.app.ui.HandyTheme { ChainRunScreen(c, initialKind = kind, initialMany = u) {} } } }) }
    }
    private fun thePdf() = ctx.cacheDir.listFiles()!!.filter { it.extension == "pdf" && it.length() > 0 }
    private fun pageCount(f: File) = android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { d -> android.graphics.pdf.PdfRenderer(d).use { it.pageCount } }

    @Test fun thirtyPhotosBecomeOnePdfSmallEnoughToSend() {
        val four = four(); val dir = File(ctx.cacheDir, "joined"); val thirty = (0 until 30).map { i -> four[i % 4].copyTo(File(dir, "p$i." + four[i % 4].extension), true) }
        runsAll(com.handytools.app.tools.power.ManyPlan.ONE_PDF, thirty, com.handytools.app.tools.builder.Kind.IMAGE)
        until(240_000) { thePdf().singleOrNull()?.let { pageCount(it) == 30 } == true }; val given = thirty.sumOf { it.length() }; val made = thePdf()[0].length()
        android.util.Log.i("NEWWORK", "NEWWORK|thirty photos|$given bytes in, $made bytes in the PDF"); assertTrue("$made bytes from $given", made < 30 * 700_000L)
        until { tag("run-preview") }; rule.onNode(hasText("Save or share")).assertIsDisplayed(); assertFalse("no photos listed under the PDF", tag("batch-1") || tag("batch-more")); Shots.save("joined-thirty-pdf")
    }

    /** Six photos for a comic of four: which two stay out is the person's to say. */
    @Test fun morePhotosThanAToolHoldsAreChosenFrom() {
        val four = four(); val dir = File(ctx.cacheDir, "joined"); val six = (0 until 6).map { i -> four[i % 4].copyTo(File(dir, "six$i." + four[i % 4].extension), true) }
        inst.runOnMainSync { com.handytools.app.tools.ToolInbox.give(ctx, "comicstrip", six.map { Share.address(ctx, it) }) }; page("comicstrip"); until { tag("too-many") }; Shots.save("joined-too-many")
        assertTrue(says("This takes 4 at a time")); rule.onNode(hasTestTag("thumb-tick-4")).performScrollTo().performClick(); until { says("1 too many") }; rule.onNode(hasTestTag("too-many-go")).assertIsNotEnabled()
        rule.onNode(hasTestTag("thumb-tick-0")).performScrollTo().performClick(); until { !tag("too-many-over") }; rule.onNode(hasTestTag("too-many-go")).performScrollTo().assertIsEnabled().performClick(); until { !tag("too-many") }; Shots.save("joined-four-of-six")
    }

    @Test fun whatComesAfterTheJoinIsDoneToTheOnePdf() {
        fun shut(f: File) = try { pageCount(f); false } catch (_: SecurityException) { true }
        val lock = Step(Block.PDF_LOCK, mapOf("password" to "maple7"))
        runsAll(Chain("photos-lock", "Photos in one locked PDF", listOf(Step(Block.PHOTO_PDF), lock), combine = true), four().toList(), com.handytools.app.tools.builder.Kind.IMAGE)
        until(120_000) { thePdf().singleOrNull()?.let { shut(it) } == true }
        val letter = file("files/letter.pdf"); val two = letter.copyTo(File(letter.parentFile, "two.pdf"), true); open?.close(); val said = ChainPlanner.answer("join my pdfs into one and lock it with a password").chain!!
        runsAll(said.copy(id = "pdfs-lock", steps = said.steps.map { if (it.block == Block.PDF_LOCK) lock else it }), listOf(letter, two), com.handytools.app.tools.builder.Kind.PDF)
        until(120_000) { thePdf().singleOrNull()?.let { shut(it) } == true }; Shots.save("joined-lock-after")
    }

    /** A shrink never hands back a bigger file, however often it is asked and however loose the limit. */
    @Test fun aShrinkNeverGrowsAFile() = kotlinx.coroutines.runBlocking<Unit> {
        var v = file("files/clip.mov"); val said = StringBuilder()
        for (i in 1..3) { val out = com.handytools.app.tools.builder.VideoSteps.shrink(ctx, android.net.Uri.fromFile(v), 50_000_000L)!!; said.append("${v.length()} > ${out.length()}; "); assertTrue(said.toString(), out.length() <= v.length()); v = out }
        val made = com.handytools.app.tools.power.VideoMake.shrink(ctx, android.net.Uri.fromFile(v), 50_000_000L) { }!!; said.append("video page ${v.length()} > ${made.file.length()}; "); assertTrue(said.toString(), made.file.length() <= v.length())
        var p = file("receipts/harbour-cafe.jpg")
        for (i in 1..3) { val b = com.handytools.app.tools.power.MediaEngine.loadImage(ctx, android.net.Uri.fromFile(p))!!; val e = com.handytools.app.tools.power.Smaller.photo(b.bitmap, 2L * 1_048_576, p.length()).bytes
            said.append("photo ${p.length()} > ${e.size}; "); assertTrue(said.toString(), e.size <= p.length()); p = File(p.parentFile, "again-$i.jpg").also { it.writeBytes(e) } }
        val pdf = file("files/letter.pdf"); val small = com.handytools.app.tools.power.DocEngine.compress(ctx, android.net.Uri.fromFile(pdf)); said.append("pdf ${pdf.length()} > ${small?.length()}"); assertTrue(said.toString(), small == null || small.length() < pdf.length())
        android.util.Log.i("NEWWORK", "NEWWORK|shrinks|$said")
    }

    /** "Under 200 KB" is 200,000 bytes and never one more, wherever a size is promised; what can't get there says so. */
    @Test fun aPromisedSizeIsKeptToTheByte() = kotlinx.coroutines.runBlocking<Unit> {
        val r = java.util.Random(7); val said = StringBuilder(); fun ok(what: String, bytes: Long, limit: Long) { said.append("$what $bytes/$limit; "); assertTrue(said.toString(), bytes in 1..limit) }
        // As grainy as a photo in poor light: hard to make small.
        val noisy = Bitmap.createBitmap(2400, 1800, Bitmap.Config.ARGB_8888).also { b -> val row = IntArray(2400); for (y in 0 until 1800) { for (x in row.indices) row[x] = android.graphics.Color.rgb(90 + x / 24 + r.nextInt(50), 80 + y / 18 + r.nextInt(50), 120 + r.nextInt(50)); b.setPixels(row, 0, 2400, 0, y, 2400, 1) } }
        val B = com.handytools.app.tools.builder.ChainRunner
        fun bytes(o: com.handytools.app.tools.builder.Outcome) = ((o as com.handytools.app.tools.builder.Outcome.Done).value as com.handytools.app.tools.builder.Payload.Doc).bytes.size.toLong()
        for (mb in listOf("0.05", "0.1", "0.2", "0.24", "0.5", "1")) ok("photo $mb", bytes(B.run(Chain("s", "s", listOf(Step(Block.ART_FILTER, mapOf("style" to "noir")), Step(Block.SHRINK, mapOf("mb" to mb)))), com.handytools.app.tools.builder.Payload.Pic(noisy))), com.handytools.app.tools.Bytes.of(mb.toDouble()))
        ok("photo page", com.handytools.app.tools.power.Smaller.photo(noisy, 500_000L, 0L).bytes.size.toLong(), 500_000L)
        val pdf = com.handytools.app.tools.builder.JpegPdf.make((1..4).map { com.handytools.app.tools.builder.JpegPdf.page(noisy) }); assertTrue("something to shrink: ${pdf.size}", pdf.size > 2_000_000)
        for (mb in listOf("0.5", "1", "2")) ok("pdf $mb", bytes(B.run(Chain("p", "p", listOf(Step(Block.PDF_SHRINK, mapOf("mb" to mb)))), com.handytools.app.tools.builder.Payload.Doc(pdf, "pdf"))), com.handytools.app.tools.Bytes.of(mb.toDouble()))
        val clip = com.handytools.app.tools.builder.VideoSteps.trim(ctx, android.net.Uri.fromFile(file("tools-a/long.mp4")), 0, 20_000L)!!
        for (mb in listOf("0.5", "0.3")) { val o = B.run(Chain("v", "v", listOf(Step(Block.VIDEO_SHRINK, mapOf("mb" to mb)))), com.handytools.app.tools.builder.Payload.Clip(android.net.Uri.fromFile(clip))) as com.handytools.app.tools.builder.Outcome.Done
            ok("video $mb of ${clip.length()}", com.handytools.app.tools.power.MediaEngine.sizeOf(ctx, (o.value as com.handytools.app.tools.builder.Payload.Clip).uri), com.handytools.app.tools.Bytes.of(mb.toDouble())) }
        ok("video page", com.handytools.app.tools.power.VideoMake.shrink(ctx, android.net.Uri.fromFile(clip), 400_000L) { }!!.file.length(), 400_000L)
        // Fit, for each limit it offers a photo, and a PDF and a video at theirs.
        for (t in listOf(2_000_000L, 1_000_000L, 500_000L, 240_000L, 200_000L, 100_000L, 50_000L)) ok("fit photo", com.handytools.app.tools.fitit.FitEngine.photo(noisy, t)!!.bytes.size.toLong(), t)
        val heavy = File(File(ctx.cacheDir, "joined"), "heavy.pdf").also { it.writeBytes(pdf) }; for (t in listOf(2_000_000L, 1_000_000L, 500_000L)) { val o = File(heavy.parentFile, "fit-$t.pdf"); assertTrue("$said pdf $t", com.handytools.app.tools.fitit.PdfShrink.fit(ctx, heavy, t, o) != null); ok("fit pdf", o.length(), t) }
        ok("fit video", com.handytools.app.tools.fitit.FitEngine.video(ctx, android.net.Uri.fromFile(clip), 1_000_000L) { }!!.file.length(), 1_000_000L)
        // The apps with a stated size: the clip is made to weigh more than each takes, by padding that a player skips.
        for (p in com.handytools.app.tools.postit.PostIt.platforms.filter { it.maxBytes != null }) {
            val over = File(heavy.parentFile, "over-${p.id}.mp4"); clip.copyTo(over, true)
            java.io.RandomAccessFile(over, "rw").use { f -> val pad = p.maxBytes!! + 5_000_000L - f.length(); f.seek(f.length()); f.writeInt(pad.toInt()); f.write("free".toByteArray()); f.setLength(f.length() + pad - 8) }
            val made = com.handytools.app.tools.postit.PostIt.prepare(ctx, android.net.Uri.fromFile(over), p); assertTrue("${p.id}: something came out", made.isNotEmpty()); made.forEach { ok(p.id + " from ${over.length()}", it.length(), p.maxBytes!!) }; over.delete()
        }
        android.util.Log.i("NEWWORK", "NEWWORK|sizes kept|$said")
    }

    /** A photo of a table leads with the table; a photo of a cat doesn't. */
    @Test fun aSharedTableLeadsWithCopyingIt() {
        send(file("receipts/table.png"), type = "image/png"); until(90_000) { tag("lead-table") }; Shots.save("joined-lead-table"); rule.onNode(hasTestTag("lead-table-go")).performScrollTo().performClick(); until(90_000) { says("Save as Excel") }
        open?.close(); send(file("tools-b/cat.jpg"), type = "image/jpeg"); until { says("Tools for a photo") }; until(60_000) { !tag("pile-reading") }; Thread.sleep(6_000); rule.waitForIdle(); assertFalse(tag("lead-table"))
    }

    /** What was left out and a step does is one tap away, before anything is built. */
    @Test fun aPartLeftOutIsAddedWithOneTap() {
        inst.runOnMainSync { BuilderHandoff.ask = "take where and when out of my photo and turn it into a pdf" }; page("builder"); until { tag("plan-page") && tag("plan-add-0") }; Shots.save("joined-plan-add")
        rule.onNode(hasTestTag("plan-add-0")).performScrollTo().performClick(); until { !tag("plan-add-0") && says("1. Take out where and when it was taken") && says("2. Make a PDF") }
    }

    /** A tool is named for its steps and says in one line what it will do; when nothing can be built, the nearest tools are there to tap. */
    @Test fun whatItWillDoIsSaidAndTheNearestIsOffered() {
        inst.runOnMainSync { BuilderHandoff.ask = "make my photo black and white and shrink it" }; page("builder"); until { tag("plan-page") }
        assertTrue(says("1. Change the look: Black and white") && says("2. Make the photo smaller than 2 MB")); assertEquals("nothing is saved before Build it", 0, com.handytools.app.tools.builder.ChainStore.load(ctx).size); rule.waitForIdle(); Thread.sleep(400); rule.waitForIdle(); Shots.save("joined-plan")
        rule.onNode(hasTestTag("plan-change-0")).performScrollTo().performClick(); until { tag("plan-swap-0") }; Shots.save("joined-plan-change")
        rule.onNode(hasTestTag("plan-remove-1")).performScrollTo().performClick(); until { !tag("plan-line-1") }; rule.onNode(hasTestTag("plan-no")).performScrollTo().assertIsDisplayed()
        rule.onNode(hasTestTag("plan-build")).performScrollTo().performClick(); until { !tag("plan-page") && com.handytools.app.tools.builder.ChainStore.load(ctx).size == 1 }
        assertEquals(listOf(Block.ART_FILTER), com.handytools.app.tools.builder.ChainStore.load(ctx).single().steps.map { it.block }); Shots.save("joined-plan-built")
        open?.close(); inst.runOnMainSync { BuilderHandoff.ask = "add rain sounds to my video" }; page("builder"); until { tag("builder-near-0") }; Shots.save("joined-nearest")
        assertTrue("why, in words", says("add rain sounds to my video")); rule.onNode(hasTestTag("builder-near-0")).performScrollTo().performClick(); until { !tag("builder-near-0") }
    }

    /** Words that don't say which way round get one question with two buttons; the answer is a plan, still not a tool. */
    @Test fun anUnclearRequestIsAskedAboutFirst() {
        inst.runOnMainSync { BuilderHandoff.ask = "split pdf pages 3-5" }; page("builder"); until { tag("which-way") }; assertTrue(says("What should happen to page 3-5?")); rule.waitForIdle(); Thread.sleep(400); rule.waitForIdle(); Shots.save("joined-which-way")
        rule.onNode(hasTestTag("which-first")).performScrollTo().performClick(); until { tag("plan-page") }; assertTrue(says("1. Keep only these pages: 3-5")); assertEquals(0, com.handytools.app.tools.builder.ChainStore.load(ctx).size)
        open?.close(); inst.runOnMainSync { BuilderHandoff.ask = "lock my pdf with a password" }; page("builder"); until { tag("plan-page") }; rule.onNode(hasTestTag("plan-build")).assertIsNotEnabled(); rule.waitForIdle(); Thread.sleep(400); rule.waitForIdle(); Shots.save("joined-plan-password")
        rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("maple7"); until { runCatching { rule.onNode(hasTestTag("plan-build")).assertIsEnabled() }.isSuccess }
    }

    /** Someone who only wants a password doesn't send out a contract stamped CONFIDENTIAL. */
    @Test fun lockingAPdfStampsNothingUnlessAsked() {
        inst.runOnMainSync { com.handytools.app.tools.ToolInbox.give(ctx, "pdfprotect", listOf(Share.address(ctx, file("files/letter.pdf")))) }; page("pdfprotect"); until { tag("protect-mark") }
        assertFalse("off until it's wanted", tag("protect-mark-text")); Shots.save("joined-lock-no-stamp")
    }

    /** The built step hides what the Hide faces and location page hides: the same letter, nothing left to read in either. */
    @Test fun theSameLetterIsHiddenTheSameBothWays() = kotlinx.coroutines.runBlocking<Unit> {
        val e = com.handytools.app.tools.power.ScrubberEngine; val b = e.loadBitmap(ctx, android.net.Uri.fromFile(file("tools-a/letter.jpg")))!!
        val page = e.scrub(b, e.detectFaces(b) + e.detectText(b), com.handytools.app.tools.power.ScrubberEngine.HideStyle.BLOCK)
        suspend fun built(set: Map<String, String>): Bitmap { val r = com.handytools.app.tools.builder.ChainRunner.run(Chain("hide", "Hide", listOf(Step(Block.HIDE_SENSITIVE, set))), com.handytools.app.tools.builder.Payload.Pic(b)) as com.handytools.app.tools.builder.Outcome.Done
            val d = (r.value as com.handytools.app.tools.builder.Payload.Doc).bytes; return android.graphics.BitmapFactory.decodeByteArray(d, 0, d.size) }
        suspend fun left(x: Bitmap) = e.detectText(x).size
        val before = left(b); val a1 = left(page); val made = built(emptyMap()); val a2 = left(made); android.util.Log.i("NEWWORK", "NEWWORK|the letter|$before pieces of writing, page leaves $a1, built step leaves $a2")
        assertTrue("there was something to hide", before >= 5); assertEquals("nothing readable on the page's copy", 0, a1); assertEquals("nor on the built one", 0, a2)
        var differ = 0; for (x in 0 until b.width step 7) for (y in 0 until b.height step 7) if ((android.graphics.Color.red(page.getPixel(x, y)) < 12) != (android.graphics.Color.red(made.getPixel(x, y)) < 12)) differ++
        assertTrue("the same places are covered: $differ", differ < (b.width / 7) * (b.height / 7) / 200); assertTrue("only faces leaves the writing", left(built(mapOf("what" to "faces"))) >= before - 1)
    }

    /** "Take the password off a pdf and shrink it": the tool asks for it and goes on by itself. */
    @Test fun aBuiltToolAsksForALockedPdfsPassword() {
        val a = ChainPlanner.answer("take the password off a pdf and shrink it"); assertTrue(a.unlocks); assertEquals(emptyList<String>(), a.cannot); assertEquals(listOf(Block.PDF_SHRINK), a.chain!!.steps.map { it.block })
        val shut = File(File(ctx.cacheDir, "joined").also { it.mkdirs() }, "shut.pdf"); assertTrue(com.handytools.app.tools.pdf.PdfSecure.apply(ctx, file("files/letter.pdf"), shut, com.handytools.app.tools.pdf.PdfSecureRules.Protection(watermark = "", openPassword = "maple7")))
        runsAll(a.chain!!.copy(id = "off-and-small"), listOf(shut), com.handytools.app.tools.builder.Kind.PDF); until { tag("run-locked") && tag("pdf-password") }; Shots.save("joined-asks-password")
        rule.onNode(hasTestTag("pdf-password")).performTextInput("maple7"); rule.onNode(hasTestTag("pdf-unlock")).performClick()
        until(90_000) { thePdf().singleOrNull()?.let { f -> runCatching { pageCount(f) > 0 }.getOrDefault(false) } == true }; Shots.save("joined-password-off")
    }

    // Describe it: what can't be done is said at the top, before anything is built

    @Test fun whatAToolCantDoIsSaidBeforeItIsBuilt() {
        inst.runOnMainSync { BuilderHandoff.ask = "take the password off a pdf and shrink it" }; page("builder"); until { tag("plan-hint") }
        assertTrue(says("It asks for your PDF's password")); assertFalse(says("Lock with a password")); rule.waitForIdle(); Thread.sleep(400); rule.waitForIdle(); Shots.save("joined-said-first")
        open?.close(); inst.runOnMainSync { BuilderHandoff.ask = "remove the background from my photo and put me on a beach and shrink it" }; page("builder"); until { tag("plan-not") || tag("built-in-not") }; assertTrue(says("Not included:")); rule.waitForIdle(); Thread.sleep(400); rule.waitForIdle(); Shots.save("joined-beach")
        open?.close(); inst.runOnMainSync { BuilderHandoff.ask = "call mum at 6" }; page("builder"); until { tag("builder-remind-offer") && says("No tool does that, but Tenzy can remind you.") }; Shots.save("joined-remind-offer")
        rule.onNode(hasTestTag("builder-remind-set")).performScrollTo().performClick(); until { tag("reminder-set-text") }
    }

    @Test fun anEmptyFileIsCalledEmptyAndOfferedNothing() {
        val none = File(File(ctx.cacheDir, "joined").also { it.mkdirs() }, "report.pdf").also { it.writeBytes(ByteArray(0)) }
        send(none, type = "application/pdf"); until { tag("file-empty") }; assertTrue(says("This file is empty")); assertFalse("no tools for it", says("Tools for a PDF") || says("Quick jobs") || tag("file-open")); Shots.save("joined-empty")
        open?.close(); inst.runOnMainSync { com.handytools.app.tools.ToolInbox.give(ctx, "fileviewer", listOf(Share.address(ctx, none))) }; page("fileviewer"); until { says("This file is empty") }; assertFalse(says("Hex"))
    }

    /** A file is what its first bytes say, not its name: an MP4 called .webm or .bin is a video, a JPEG called .pdf is a photo, an MP3 called .dat is sound. No hex on the page. */
    @Test fun mislabelledFilesOpenAsWhatTheyAre() {
        val room = File(ctx.cacheDir, "joined").also { it.mkdirs() }
        fun copy(asset: String, to: String) = File(room, to).also { f -> inst.context.assets.open("tools-a/$asset").use { i -> f.outputStream().use { i.copyTo(it) } } }
        val webm = copy("dated.mp4", "clip.webm"); val bin = copy("dated.mp4", "clip.bin"); val pdf = copy("menu.jpg", "menu.pdf")
        val mp3 = File(room, "song.dat").also { it.writeBytes(byteArrayOf(0x49, 0x44, 0x33, 4, 0, 0, 0, 0, 0, 0) + ByteArray(64)) }
        val said = listOf(webm, bin, pdf, mp3).map { f -> com.handytools.app.tools.power.FileArrivals.mimeOf(ctx, Share.address(ctx, f)) }
        assertEquals("by content, not the name", listOf("video/mp4", "video/mp4", "image/jpeg", "audio/mpeg"), said)
        inst.runOnMainSync { com.handytools.app.tools.ToolInbox.give(ctx, "fileviewer", listOf(Share.address(ctx, bin))) }; page("fileviewer"); until { says("MP4 video") }
        assertFalse("no hex on the page", says("Hex") || tag("viewer-unknown")); Shots.save("joined-mislabelled-video")
        open?.close(); inst.runOnMainSync { com.handytools.app.tools.ToolInbox.give(ctx, "fileviewer", listOf(Share.address(ctx, pdf))) }; page("fileviewer"); until { says("JPEG image") }; Shots.save("joined-mislabelled-photo")
        open?.close(); send(webm, type = "video/webm"); until { says("Play it here") }; Shots.save("joined-mislabelled-share")
    }

    /** Home as someone without Pro sees it: no word on it is broken in two, with the Pro mark on ("Medi / cines"). */
    @Test fun homeKeepsItsWordsWholeWithoutPro() {
        val b = HandyApp.instance.billing; val was = b.isPremium.value; b.setPreviewPremium(false)
        try {
            open = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java)); until { tag("today-car") }; rule.waitForIdle(); Shots.save("joined-home-free")
            val split = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult), true).fetchSemanticsNodes().mapNotNull { n ->
                val l = ArrayList<androidx.compose.ui.text.TextLayoutResult>(); n.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(l); l.firstOrNull()?.takeIf { com.handytools.app.ui.splitsAWord(it) }?.layoutInput?.text?.text }
            assertEquals(emptyList<String>(), split); assertTrue("the mark is still there", tag("pro-mark"))
        } finally { b.setPreviewPremium(was) }
    }

    @Test fun toolsThatNeedProSayItInEveryList() {
        val b = HandyApp.instance.billing; val was = b.isPremium.value; b.setPreviewPremium(false)
        fun marks() = rule.onAllNodes(hasTestTag("pro-mark"), useUnmergedTree = true).fetchSemanticsNodes().size
        try {
            send(file("tools-b/cat.jpg"), type = "image/jpeg"); until { says("Tools for a photo") }; until { marks() > 3 }; Shots.save("joined-pro-marks")
            open?.close(); page("alltools"); until { tag("allhelpers-search") }; rule.onNode(hasTestTag("allhelpers-search")).performTextInput("collage"); until { marks() >= 1 }
            open?.close(); inst.runOnMainSync { BuilderHandoff.ask = "make my photo black and white and shrink it" }; page("builder"); until { tag("plan-page") && marks() == 2 }; Shots.save("joined-plan-pro")
            b.setPreviewPremium(true); until { marks() == 0 }
        } finally { b.setPreviewPremium(was) }
    }
}
