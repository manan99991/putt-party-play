package com.handytools.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.tools.PickLine
import com.handytools.app.tools.Share
import com.handytools.app.tools.ToolInbox
import com.handytools.app.tools.bin.AppBin
import com.handytools.app.tools.inventory.HomeInventory
import com.handytools.app.tools.invoice.InvoiceLogic
import com.handytools.app.tools.invoice.buildInvoicePdf
import com.handytools.app.tools.power.CaptureClassifier
import com.handytools.app.tools.power.VoiceNotes
import com.handytools.app.tools.sticker.StickerSession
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

/**
 * What the second audit found in the photo, sound, voice, reading and home tools (docs/ANDROID-AUDIT-B.md), each done the way a
 * person does it and photographed. NASA's public-domain portrait, a CC0 cat and made-up papers only.
 */
@RunWith(AndroidJUnit4::class)
class ToolsBOnDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { shot("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private val device = UiDevice.getInstance(inst)
    private var open: ActivityScenario<*>? = null

    @Before fun clean() {
        com.handytools.app.ui.Onboarding.markSeen(ctx)
        File(ctx.filesDir, "voice_notes").deleteRecursively(); File(ctx.filesDir, "RecentlyDeleted").deleteRecursively(); File(ctx.filesDir, "inventory").deleteRecursively()
        inst.runOnMainSync { StickerSession.reset(); PickLine.clear() }
    }
    @After fun shut() { runCatching { open?.close() } }

    private fun file(name: String): File = File(File(ctx.cacheDir, "tools-b").also { it.mkdirs() }, name).also { f -> inst.context.assets.open("tools-b/$name").use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun go(route: String, vararg files: File) {
        runCatching { open?.close() }
        if (files.isNotEmpty()) inst.runOnMainSync { ToolInbox.give(ctx, route, files.map { Share.address(ctx, it) }) }
        open = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra("route", route))
        rule.waitForIdle()
    }
    private fun there(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun says(t: String) = rule.onAllNodesWithText(t, substring = true, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    /** A choice carries its name for screen readers, not as text. */
    private fun chip(t: String) = rule.onAllNodes(androidx.compose.ui.test.hasContentDescription(t))
    private fun exactly(t: String) = chip(t).fetchSemanticsNodes().isNotEmpty()
    private fun words() = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { n ->
        n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty() + listOfNotNull(n.config.getOrNull(SemanticsProperties.EditableText)?.text) }
    private fun until(ms: Long = 60_000, what: () -> Boolean) = try { rule.waitUntil(ms) { runCatching(what).getOrDefault(false) } } catch (e: Throwable) { log("waited for nothing; on the page: " + runCatching { words().joinToString(" | ") }.getOrNull()); runCatching { shot("waited-" + System.currentTimeMillis() % 10_000) }; throw e }
    private fun tap(tag: String) { until { there(tag) }; rule.onNodeWithTag(tag).let { n -> runCatching { n.performScrollTo() }; n.performClick() }; rule.waitForIdle() }
    private fun press(text: String) { until { says(text) }; rule.onAllNodesWithText(text, useUnmergedTree = false).onFirst().let { n -> runCatching { n.performScrollTo() }; n.performClick() }; rule.waitForIdle() }
    private fun type(text: String) { rule.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement(text); rule.waitForIdle() }
    private fun shot(name: String) { runCatching { rule.waitForIdle() }; Thread.sleep(700); Shots.save("b-$name") }
    private fun log(s: String) = android.util.Log.i("NEWWORK", "NEWWORK|toolsb|$s")

    // Cutting out

    @Test fun aStickerOfAPerson() {
        go("sticker", file("person.jpg")); shot("sticker-1-working")
        until(150_000) { StickerSession.subjects.isNotEmpty() || StickerSession.error != null }
        assertEquals(null, StickerSession.error)
        until { there("sticker-preview") }; Thread.sleep(1500); shot("sticker-2-person")
        val b = StickerSession.subjects.single(); val clear = (0 until b.width step 8).count { x -> (b.getPixel(x, 4) ushr 24) < 128 }
        assertTrue("the background is gone: $clear", clear > b.width / 8 / 4)
        assertTrue("the person is still there", (b.getPixel(b.width / 2, b.height * 3 / 4) ushr 24) > 200)
    }

    /** No person: either it's cut out, or the page says what is missing and offers to try again. Never "couldn't find" without having looked. */
    @Test fun aStickerOfACatOrTheTruth() {
        go("sticker", file("cat.jpg"))
        until(240_000) { StickerSession.subjects.isNotEmpty() || StickerSession.error != null }
        log("cat: ${if (StickerSession.subjects.isNotEmpty()) "cut out" else StickerSession.error}")
        if (StickerSession.subjects.isNotEmpty()) {
            until { there("sticker-preview") }; Thread.sleep(6_000); shot("sticker-3-cat")
            val b = StickerSession.subjects.single(); val solid = (0 until b.width step 6).sumOf { x -> (0 until b.height step 6).count { y -> (b.getPixel(x, y) ushr 24) > 200 } }; val all = (b.width / 6) * (b.height / 6)
            log("cat: ${b.width}x${b.height}, $solid of $all solid"); assertTrue("a whole cat: $solid of $all", solid > all / 3); assertTrue("not just the photo again: $solid of $all", solid < all * 97 / 100 || b.width < 1190)
        } else { assertTrue(says("one-time download")); assertFalse(says("Couldn't find a person")); assertTrue(says("Try again")) }
    }

    @Test fun someonePutInAScene() {
        go("scenes", file("person.jpg"))
        until(150_000) { (exactly("🚔 In jail") && !says("Cutting out")) || says("download") || says("No one stood out") }; Thread.sleep(500)
        assertFalse("nothing went wrong", says("download"))
        shot("scenes-1-choose"); chip("🚔 In jail").onFirst().let { it.performScrollTo(); it.performClick() }; until(60_000) { there("scenes-result") }; Thread.sleep(800); shot("scenes-jail")
    }

    // Recordings

    @Test fun aRecordingLeftHalfwayIsKept() {
        go("voice"); press("Record"); until(20_000) { says("· recording") }; Thread.sleep(4_000); shot("voice-1-recording")
        device.pressBack(); Thread.sleep(2_500)
        val kept = VoiceNotes.load(ctx); assertEquals("the recording is kept", 1, kept.size); assertTrue("and can be played: ${kept[0].durationMs}", kept[0].durationMs > 1500)
        go("voice"); until { says("Saved notes") }; shot("voice-2-kept")
    }

    @Test fun aRecordingIsKeptAsSoonAsItStops() {
        go("voice"); press("Record"); until(20_000) { says("· recording") }; Thread.sleep(3_000); press("Stop"); Thread.sleep(3_000); shot("voice-3-stopped")
        assertEquals("kept before Save is tapped", 1, VoiceNotes.load(ctx).size)
    }

    @Test fun aRecordingMadeInAnotherToolIsKeptToo() {
        go("audioedit"); press("Record"); until(20_000) { says("Stop and use it") }; Thread.sleep(4_000); device.pressBack(); Thread.sleep(2_500)
        assertEquals("kept as a voice note", 1, VoiceNotes.load(ctx).size)
    }

    // Reading

    @Test fun aLetterIsReadInOrder() {
        go("seeread", file("letter.jpg"))
        until(90_000) { words().any { it.contains("water bill") } }; shot("read-letter")
        val t = words().first { it.contains("water bill") }.replace(Regex("\\s+"), " "); log("letter: $t")
        assertTrue(t, t.contains("Your water bill of $84.20 is due on January 12, 2027. Pay online or by mail before the due date to avoid a $15 late fee."))
    }

    @Test fun subscriptionsKeepTheirOwnPrices() {
        go("subfinder", file("statement.png")); until(90_000) { says("Netflix") || says("Spotify") || says("No subscriptions") }; Thread.sleep(1_000); shot("subscriptions")
        val all = words().joinToString(" | "); log("subs: $all")
        for ((n, p) in listOf("Netflix" to "15.49", "Spotify" to "11.99", "Hulu" to "17.99", "Adobe" to "59.99", "Planet Fitness" to "24.99")) { assertTrue("$n: $all", all.contains(n)); assertTrue("$n $p: $all", all.contains(p)) }
    }

    @Test fun aCardKeepsItsEmail() {
        val b = BitmapFactory.decodeFile(file("businesscard.jpg").path)
        val t = runBlocking { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(b, 0)).await().text }
        log("card: ${t.replace('\n', '/')}")
        assertEquals("priya@northwindlabs.example", CaptureClassifier.classify(t).email)
    }

    @Test fun termsSayThePriceCanGoUp() {
        go("terms")
        type("We have updated our Terms of Service. By continuing to use the service you agree to binding arbitration and waive your right to a class action. Your subscription renews automatically each month at $14.99 unless you cancel at least 24 hours before renewal. We may share your data with advertising partners. We can change prices at any time.")
        press("Explain it"); until(60_000) { says("In plain words") }; rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle(); Thread.sleep(1_500); shot("terms")
        rule.onAllNodesWithText("In plain words").onFirst().assertIsDisplayed()
        assertTrue(words().joinToString(" | "), says("raise the price"))
    }

    @Test fun aScamsAnswerIsOnScreen() {
        go("safety"); type("USPS: Your package is on hold because of an unpaid fee of $1.99. Pay within 12 hours http://usps-redelivery.top/pay")
        press("Check it"); rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle(); Thread.sleep(1_500); shot("scam-answer")
        rule.onAllNodes(hasText("Likely a scam"), useUnmergedTree = true).onFirst().assertIsDisplayed()
    }

    /** An Italian menu while "English" is set: the language is seen, the dishes are in English, the prices stay. */
    @Test fun aMenuIsTranslatedFromItsOwnLanguage() {
        ctx.getSharedPreferences("translate_tool", 0).edit().putString("from", "es").putString("to", "en").commit()
        go("translate", file("menu.jpg"))
        until(240_000) { says("Translated lines") || says("Couldn't translate") || says("taking too long") }; Thread.sleep(1_000); shot("menu-translated")
        val all = words().joinToString(" | "); log("menu: $all")
        assertTrue(all, says("Italian")); assertTrue(all, all.contains("grilled", true) || all.contains("steak", true) || all.contains("mushroom", true)); assertTrue(all, all.contains("24,00") || all.contains("24.00"))
    }

    @Test fun aListOfLanguagesCanBeRead() { go("translate"); press("To"); Thread.sleep(800); shot("languages") }

    // Home inventory

    @Test fun aThingTakenOffTheListCanComeBack() {
        val photo = HomeInventory.store(ctx, BitmapFactory.decodeFile(file("cat.jpg").path))!!
        HomeInventory.save(ctx, listOf(HomeInventory.Item(room = "Living room", name = "Cat statue", value = 40.0, photo = photo)))
        go("inventory"); press("Cat statue"); shot("inventory-1-item"); press("Take it off the list"); Thread.sleep(1_000); shot("inventory-2-gone")
        assertEquals(0, HomeInventory.load(ctx).size)
        val e = AppBin.all(ctx).singleOrNull(); assertTrue("it's in Recently deleted", e != null); assertEquals("Cat statue", e!!.title)
        assertTrue(AppBin.restore(ctx, e)); assertEquals("Cat statue", HomeInventory.load(ctx).single().name); assertTrue("with its photo", HomeInventory.image(ctx, photo) != null)
        rule.waitForIdle(); until(10_000) { says("Cat statue") }; shot("inventory-3-back")
    }

    // Sound

    @Test fun aRecordingIsNotFrom1904() {
        go("audiotags", file("nodate.m4a")); until(120_000) { words().any { it.startsWith("Recordings ·") } }; shot("audio-name")
        val album = words().first { it.startsWith("Recordings ·") }; assertTrue(album, album.endsWith("20" + album.takeLast(2)) && !album.contains("1904"))
    }

    @Test fun aLongJobCanBeStopped() {
        val f = File(ctx.cacheDir, "long.wav"); val rate = 44_100; val secs = 900; val n = rate * secs * 2
        java.io.DataOutputStream(f.outputStream().buffered()).use { o ->
            fun le(v: Int) { o.write(v and 255); o.write((v shr 8) and 255); o.write((v shr 16) and 255); o.write((v shr 24) and 255) }
            o.writeBytes("RIFF"); le(36 + n); o.writeBytes("WAVEfmt "); le(16); o.write(byteArrayOf(1, 0, 1, 0)); le(rate); le(rate * 2); o.write(byteArrayOf(2, 0, 16, 0)); o.writeBytes("data"); le(n)
            val sec = ByteArray(rate * 2) { i -> if (i % 2 == 0) 0 else ((i / 2 % 100) / 4).toByte() }; repeat(secs) { o.write(sec) }
        }
        go("audioconvert", f); until(60_000) { says("Convert to") }; rule.onAllNodesWithText("Convert").onFirst().let { runCatching { it.performScrollTo() }; it.performClick() }
        until(30_000) { says("You can leave this page") }; shot("audio-1-working")
        assertTrue("a Stop beside the progress", says("Stop")); press("Stop"); until(10_000) { !says("You can leave this page") }; shot("audio-2-stopped")
        f.delete()
    }

    // Pictures

    @Test fun theComicFillsItsFrame() {
        go("comicstrip", file("person.jpg")); until(120_000) { there("comic-picture") && !says("Drawing your panels") }; Thread.sleep(1_500); shot("comic")
        val b = rule.onNodeWithTag("comic-preview").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        // The lower right panel is drawn there: it isn't white paper.
        var inked = 0; var all = 0
        for (y in b.height * 6 / 10 until b.height * 9 / 10 step 4) for (x in b.width * 6 / 10 until b.width * 9 / 10 step 4) { all++; val p = b.getPixel(x, y); if ((p shr 16 and 255) + (p shr 8 and 255) + (p and 255) < 720) inked++ }
        assertTrue("$inked of $all", inked > all / 2)
    }

    @Test fun theFaceEmojiIsWhole() {
        go("faceemoji", file("person.jpg")); until(90_000) { there("faceemoji-face") }; Thread.sleep(1_000); shot("face-emoji")
        val cut = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("emoji on the photo") { n -> generateSequence(n.parent) { it.parent }.any { it.config.getOrNull(SemanticsProperties.TestTag) == "faceemoji-face" } && n.config.getOrNull(SemanticsProperties.Text) != null }, useUnmergedTree = true)
            .fetchSemanticsNodes().mapNotNull { n -> ArrayList<TextLayoutResult>().also { n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(it) }.firstOrNull()?.let { l -> n.size.width to l } }
        assertTrue("an emoji is on the face", cut.isNotEmpty())
        for ((w, l) in cut) { log("emoji: $w wide, needs ${l.multiParagraph.intrinsics.maxIntrinsicWidth}"); assertTrue("cut off: $w of ${l.multiParagraph.intrinsics.maxIntrinsicWidth}", w + 1 >= l.multiParagraph.intrinsics.maxIntrinsicWidth) }
    }

    // Papers

    @Test fun theAccidentReportSaysWhatIsMissing() { go("accident"); until { says("Make the report") }; rule.onAllNodesWithText("Make the report").onFirst().performScrollTo(); shot("accident"); assertTrue(says("fill in the other driver")) }

    @Test fun theMilesGoOutAsExcel() {
        com.handytools.app.tools.business.MileageStore.add(ctx, com.handytools.app.tools.business.Mileage.Trip(id = "a", date = System.currentTimeMillis(), from = "Shop", to = "Oak Street", why = "Fitting", miles = 42.5, roundTrip = false, purpose = com.handytools.app.tools.business.Mileage.Purpose.BUSINESS))
        val f = com.handytools.app.tools.business.MileageStore.sheetFile(ctx, java.util.Calendar.getInstance().get(java.util.Calendar.YEAR))!!
        assertEquals("xlsx", f.extension); val x = java.util.zip.ZipFile(f).use { z -> z.getInputStream(z.getEntry("xl/worksheets/sheet1.xml")).readBytes().toString(Charsets.UTF_8) }
        assertTrue(x, x.contains("<v>42.5</v>") && x.contains("Oak Street")); go("mileage"); until { says("Your drives") }; shot("mileage")
    }

    @Test fun aVeryLargeTotalStandsClear() {
        val d = InvoiceLogic.Doc(number = "INV-0042", date = System.currentTimeMillis(), due = null, kind = InvoiceLogic.Kind.INVOICE, from = "Oak Street Joinery", to = "A Very Large Customer", currency = "$",
            lines = listOf(InvoiceLogic.Line("Fitted staircase and library", 3.0, 41_234_567.89)), taxPercent = 8.25, notes = "")
        val f = buildInvoicePdf(ctx, d)
        val page = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { r -> r.openPage(0).use { p -> Bitmap.createBitmap(p.width * 2, p.height * 2, Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(-1); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } } }
        File(File(ctx.filesDir, "shots").also { it.mkdirs() }, "b-invoice.jpg").outputStream().use { page.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        val t = runBlocking { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(page, 0)).await().text }
        log("invoice: ${t.replace('\n', '/')}")
        assertTrue(t, t.contains("133,909,259.22")); assertTrue(t, Regex("(?m)(^|\\s)Total\\b").containsMatchIn(t))
    }

    // One page for one job, and what the iPhone's tools could do

    @Test fun parkingIsOnePageAndTheSavedSpotIsKept() {
        for (p in listOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)) inst.uiAutomation.grantRuntimePermission(ctx.packageName, p)
        // A spot saved by the version before this one.
        ctx.getSharedPreferences("parked_spot", 0).edit().clear().putFloat("lat", 41.5f).putFloat("lon", -87.5f).putString("note", "Level 3, Blue").putLong("at", System.currentTimeMillis()).commit()
        try {
            go("gpsdash"); until { there("gps-walk") }; assertFalse("the meter isn't on both pages", there("gps-meter")); rule.onNodeWithTag("gps-walk").performScrollTo(); shot("parking-1-gps")
            tap("gps-walk"); until { says("Clear pin") }; assertTrue("the spot saved before is there", says("Level 3, Blue")); shot("parking-2-from-gps")
            assertTrue("the meter is on it", there("gps-meter")); rule.onNodeWithTag("gps-meter").performScrollTo(); shot("parking-3-meter")
            go("parked"); until { says("Level 3, Blue") }; shot("parking-4-from-home")
            press("Clear pin"); until { says("Save this spot") }; assertFalse(ctx.getSharedPreferences("parked_spot", 0).contains("lat"))
            go("gpsdash"); until { there("gps-park") }; tap("gps-park"); until { says("Save this spot") }
        } finally { ctx.getSharedPreferences("parked_spot", 0).edit().clear().commit() }
    }

    @Test fun milesCanBeKilometresAtYourOwnRate() {
        val s = com.handytools.app.tools.business.MileageStore; s.file(ctx).delete(); ctx.getSharedPreferences("mileage", 0).edit().clear().commit(); ctx.getSharedPreferences("pricelist", 0).edit().putString("symbol", "€").commit()
        try {
            go("mileage"); until { there("mileage-rate") }; chip("km").onFirst().performClick(); rule.waitForIdle()
            assertTrue("no estimate at someone else's rate", says("Type the rate your tax office")); shot("km-1-no-rate")
            rule.onNodeWithTag("mileage-rate").performTextReplacement("0.40"); rule.waitForIdle(); assertTrue(says("At your own rate"))
            for ((tag, v) in listOf("mileage-from" to "Workshop", "mileage-to" to "Lindenweg 4", "mileage-why" to "Fitting", "mileage-miles" to "12")) { rule.onNodeWithTag(tag).performScrollTo(); rule.onNodeWithTag(tag).performTextReplacement(v); rule.waitForIdle() }
            tap("mileage-add"); until { says("12.0 km") }; assertEquals("kept as typed", 12.0, s.load(ctx).single().km!!, 0.0); shot("km-2-logged")
            // A tap changes it, in place of deleting and typing it all again.
            tap("mileage-drive"); until { says("Change this drive") }; rule.onNodeWithTag("mileage-miles").performScrollTo(); rule.onNodeWithTag("mileage-miles").performTextReplacement("15.5"); shot("km-3-change"); tap("mileage-add"); until { says("15.5 km") }
            assertEquals(1, s.load(ctx).size); assertTrue("the estimate follows: ${words()}", says("€6.20"))
            val f = s.csvFile(ctx, java.util.Calendar.getInstance().get(java.util.Calendar.YEAR))!!.readText(); log("km sheet: $f"); assertTrue(f, f.contains("Kilometres") && f.contains("15.5,0.400,6.20"))
            tap("mileage-export"); until { there("mileage-preview") }; rule.onNodeWithTag("mileage-preview").performScrollTo(); shot("km-4-sheet")
        } finally { s.file(ctx).delete(); ctx.getSharedPreferences("mileage", 0).edit().clear().commit(); ctx.getSharedPreferences("pricelist", 0).edit().clear().commit() }
    }

    @Test fun theInvoiceCarriesYourLogo() {
        val st = com.handytools.app.tools.invoice.InvoiceStore
        val mark = Bitmap.createBitmap(1200, 500, Bitmap.Config.ARGB_8888).also { b -> val c = android.graphics.Canvas(b); val p = android.graphics.Paint(1); p.color = android.graphics.Color.rgb(200, 30, 60); c.drawRoundRect(0f, 0f, 1200f, 500f, 120f, 120f, p); p.color = -1; p.textSize = 260f; p.isFakeBoldText = true; c.drawText("OAK ST", 130f, 340f, p) }
        try {
            st.setLogo(ctx, mark); assertEquals("kept small", 900, st.logo(ctx)!!.width)
            go("invoice"); until { there("invoice-logo") }; assertTrue(says("Change logo")); rule.onNodeWithTag("invoice-logo").performScrollTo(); shot("logo-1-form")
            val d = InvoiceLogic.Doc(number = "INV-0007", date = System.currentTimeMillis(), due = null, kind = InvoiceLogic.Kind.INVOICE, from = "Oak Street Joinery", to = "Jordan Lee", currency = "$", lines = listOf(InvoiceLogic.Line("Shelf", 1.0, 120.0)), taxPercent = 0.0, notes = "")
            fun page(f: File) = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { r -> r.openPage(0).use { p -> Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(-1); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } } }
            fun red(b: Bitmap): Boolean { val c = b.getPixel(b.width - 48 - 75, 48 + 4); return android.graphics.Color.red(c) > 160 && android.graphics.Color.green(c) < 90 }
            val with = page(buildInvoicePdf(ctx, d)); File(File(ctx.filesDir, "shots").also { it.mkdirs() }, "b-logo-2-pdf.jpg").outputStream().use { with.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            assertTrue("it's at the top right of the page", red(with))
            tap("invoice-logo-remove"); until { says("Add your logo") }; assertFalse(red(page(buildInvoicePdf(ctx, d))))
        } finally { st.setLogo(ctx, null) }
    }

    @Test fun everyInstrumentTheIPhoneTunes() {
        go("audiolab"); until { exactly("Cello") }; for (n in listOf("Drop D", "Half step down", "Open G", "DADGAD", "Mandolin", "Viola", "Banjo")) assertTrue(n, exactly(n))
        chip("Cello").onFirst().let { it.performScrollTo(); it.performClick() }; until { says("String 1 of 4: C2") }; shot("tunings")
    }
}
