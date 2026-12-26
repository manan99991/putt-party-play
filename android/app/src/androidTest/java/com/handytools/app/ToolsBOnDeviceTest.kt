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
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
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
        inst.runOnMainSync { StickerSession.reset(); PickLine.clear(); com.handytools.app.tools.LookFirst.show(emptyList<File>(), "*/*") }
    }
    @After fun shut() { runCatching { open?.close() } }

    private fun file(name: String): File = File(File(ctx.cacheDir, "tools-b").also { it.mkdirs() }, name).also { f -> inst.context.assets.open("tools-b/$name").use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun go(route: String, vararg files: File) {
        runCatching { open?.close() }
        if (files.isNotEmpty()) inst.runOnMainSync { ToolInbox.give(ctx, route, files.map { Share.address(ctx, it) }) }
        open = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra("route", route))
        rule.waitForIdle()
    }
    private fun thereNow(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun there(tag: String) = thereNow(tag) || run { bring(androidx.compose.ui.test.hasTestTag(tag)); thereNow(tag) }
    private fun saysNow(t: String) = rule.onAllNodesWithText(t, substring = true, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    /** On a lazy page (the accident kit) what's further down isn't built until it's scrolled to: bring it in first. */
    private fun bring(m: androidx.compose.ui.test.SemanticsMatcher) { runCatching { val l = rule.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction()); if (l.fetchSemanticsNodes().isNotEmpty()) l.onFirst().performScrollToNode(m) } }
    private fun says(t: String) = saysNow(t) || run { bring(hasText(t, substring = true, ignoreCase = true)); saysNow(t) }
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
        tap("scenes-move"); until(60_000) { !there("scenes-move") }; Thread.sleep(3_000); shot("scenes-moves"); assertFalse("the picture came along", says("Choose photos") && !says("1 "))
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
            val f = s.csvFile(ctx, java.util.Calendar.getInstance().get(java.util.Calendar.YEAR))!!.readText(); log("km sheet: $f"); assertTrue(f, f.contains("Kilometers") && f.contains("15.5,0.400,6.20"))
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

    @Test fun severalRecordingsAreNamedInOneList() {
        val a = file("nodate.m4a"); val b = File(a.parentFile, "AUD-20261203-WA0004.m4a").also { a.copyTo(it, true) }; val c = File(a.parentFile, "Kitchen quote.m4a").also { a.copyTo(it, true) }
        go("audiotags", b, c); until(120_000) { there("namer-save-all") }; assertTrue(there("namer-name-0") && there("namer-name-1")); rule.onNodeWithTag("namer-name-0").performScrollTo(); rule.onNodeWithTag("namer-name-0").performTextReplacement("Plumber on Tuesday"); shot("names-1-list")
        tap("namer-save-all"); until(120_000) { says("Saved into the files") }; assertTrue(says("Plumber on Tuesday") && says("Kitchen quote")); shot("names-2-saved")
    }

    @Test fun theAccidentReportIsKeptAndTheLastOneComesBack() {
        val dir = File(ctx.filesDir, "accident"); val before = File(ctx.filesDir, "accident-before"); dir.deleteRecursively(); before.deleteRecursively()
        fun name(v: String) { bring(hasSetTextAction().and(hasText("Name"))); val n = rule.onAllNodes(hasSetTextAction().and(hasText("Name"))).onFirst(); runCatching { n.performScrollTo() }; n.performTextReplacement(v); rule.waitForIdle() }
        try {
            go("accident", file("cat.jpg")); until { there("accident-text") }; name("John Sample"); until { File(dir, "report.json").readText().contains("John Sample") }
            go("accident"); until { says("Everything from before is still here") }; assertTrue(says("John Sample")); assertEquals("its photo too", 1, dir.listFiles()!!.count { it.name.endsWith(".jpg") }); rule.onNodeWithTag("accident-text").performScrollTo(); shot("accident-2-kept")
            press("Make the report"); until { rule.onAllNodesWithText("Send the report").fetchSemanticsNodes().isNotEmpty() }; rule.onAllNodesWithText("Send the report").onFirst().performScrollTo(); shot("accident-3-made")
            tap("accident-new"); until { says("Start a new report?") }; shot("accident-4-new"); tap("accident-new-yes"); until { there("accident-back") }; assertFalse(says("John Sample"))
            tap("accident-back"); until { says("John Sample") }; shot("accident-5-back")
        } finally { dir.deleteRecursively(); before.deleteRecursively() }
    }

    @Test fun aNearlyFullPhoneStillGetsTheFacts() {
        val k = com.handytools.app.tools.accident.AccidentKit; val f = File(ctx.cacheDir, "full.pdf"); val r = com.handytools.app.tools.accident.AccidentKit.Report(other = com.handytools.app.tools.accident.AccidentKit.Driver(name = "John Sample", plate = "BK74421"), photos = listOf(Bitmap.createBitmap(2400, 1800, Bitmap.Config.RGB_565)))
        var sides = ArrayList<Int>(); val m = k.write(r, f, { it }) { x, o -> sides += x.photos.maxOfOrNull { it.width } ?: 0; if (x.photos.isNotEmpty()) throw java.io.IOException("No space left on device"); k.pdf(x, o) { it } }
        assertTrue(m!!.withoutPhotos); assertEquals(listOf(2000, 1200, 700, 0), sides); assertTrue(k.text(r) { it }.contains("Plate: BK74421"))
    }

    @Test fun theCartIsStillThereAndTheInventoryIsASheet() {
        ctx.getSharedPreferences("pricecheck", 0).edit().clear().commit()
        go("pricecheck"); until { exactly("Cart vs budget") || says("Cart vs budget") }; runCatching { chip("Cart vs budget").onFirst().performClick() }.onFailure { press("Cart vs budget") }; until { there("cart-price-0") }
        rule.onNodeWithTag("cart-price-0").performScrollTo(); rule.onNodeWithTag("cart-price-0").performTextReplacement("3.50"); rule.waitForIdle(); tap("cart-count-0"); press("× 3"); until { says("$10.50") }
        go("pricecheck"); runCatching { chip("Cart vs budget").onFirst().performClick() }.onFailure { press("Cart vs budget") }; until { says("$10.50") }; shot("cart-1-kept")
        tap("cart-clear"); until { there("cart-back") && !says("$10.50") }; tap("cart-back"); until { says("$10.50") }; ctx.getSharedPreferences("pricecheck", 0).edit().clear().commit()
        val i = HomeInventory.Item(room = "Kitchen", name = "Kettle", value = 39.5, photo = "", serial = "K1", added = 0L); val rows = HomeInventory.rows(listOf(i, i.copy(room = "Bedroom", name = "Lamp", value = 20.0))) { it }
        assertEquals(listOf("Bedroom", "Lamp", "20", "K1"), rows[1].take(4)); assertEquals("39.50", rows[2][2]); HomeInventory.save(ctx, listOf(i)); go("inventory"); tap("inventory-sheet"); until { says("Kettle") }; Thread.sleep(1_000); shot("inventory-sheet")
    }

    @Test fun aPhotoTakenOutOfACollageGoesBack() {
        go("collage", file("cat.jpg"), file("person.jpg"), file("menu.jpg")); until { there("collage-make") }
        val three = rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Make this photo first")); until { three.fetchSemanticsNodes().size == 2 }
        three[1].performScrollTo(); three[1].performSemanticsActionLong(); until { there("collage-undo") }; assertEquals(1, three.fetchSemanticsNodes().size); shot("collage-1-out"); tap("collage-undo"); Thread.sleep(1_500); rule.waitForIdle(); log("collage: ${three.fetchSemanticsNodes().size} besides the first, undo there: ${there("collage-undo")}; " + rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("said") { it.config.getOrNull(SemanticsProperties.ContentDescription) != null }).fetchSemanticsNodes().map { it.config[SemanticsProperties.ContentDescription] }); shot("collage-2-back"); until { chip("Make this photo first").fetchSemanticsNodes().size == 2 && !there("collage-undo") }
    }
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performSemanticsActionLong() { performTouchInput { longClick() }; rule.waitForIdle() }

    // Lists that drop down, looked at: nothing of the page may show between their choices.

    @Test fun aPhotoOfAPriceListIsTypedIn() {
        val b = Bitmap.createBitmap(1500, 1500, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); val p = android.graphics.Paint(1).apply { color = 0xFF000000.toInt() }; b.eraseColor(0xFFF7F7F7.toInt()); c.rotate(1.5f, 750f, 750f)
        fun t(s: String, x: Float, y: Float, z: Float) { p.textSize = z; c.drawText(s, x, y, p) }
        t("Rivera Home Repair", 140f, 180f, 72f); t("Call (630) 555-0100", 140f, 280f, 44f)
        listOf("Faucet repair" to "$120.00", "Water heater install" to "$1,250.00", "Labour" to "$85.00/hr", "Drain cleaning" to "$149.50", "Call-out" to "$65.00").forEachIndexed { k, (n, v) -> t(n, 140f, 480f + k * 170, 58f); t(v, 1040f, 480f + k * 170, 58f) }
        val f = File(File(ctx.cacheDir, "tools-b").also { it.mkdirs() }, "prices.png"); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val store = com.handytools.app.tools.business.PriceListStore; store.save(ctx, emptyList())
        try {
            go("pricelist", f); until { there("price-read-add") }; rule.onNodeWithTag("price-read-add").performScrollTo(); shot("prices-1-read"); assertEquals("nothing before it's checked", 0, store.load(ctx).size)
            tap("price-read-add"); until { store.load(ctx).size == 5 }; shot("prices-2-added"); val l = store.load(ctx); log("prices: $l")
            assertEquals(listOf(120.0, 1250.0, 85.0, 149.5, 65.0), l.map { it.price }); assertEquals("per hour", l[2].unit); assertEquals("Water heater install", l[1].name)
        } finally { store.save(ctx, emptyList()) }
    }

    @Test fun theCameraShowsColoursPutRight() {
        inst.uiAutomation.grantRuntimePermission(ctx.packageName, android.Manifest.permission.CAMERA)
        go("colorvision"); tap("cv-camera"); val came = runCatching { rule.waitUntil(40_000) { there("cv-live") }; true }.getOrDefault(false); shot("colour-live"); log("camera frames: $came")
        if (came) { assertTrue(there("cv-live-name")); tap("cv-freeze"); assertTrue(says("Live")) }
        // The table for the camera gives what the photo job gives.
        val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888); for (x in 0 until 64) for (y in 0 until 64) b.setPixel(x, y, android.graphics.Color.rgb(x * 4, y * 4, (x + y) * 2))
        val slow = com.handytools.app.tools.power.ColorVisionEngine.daltonize(b, 1)!!; val t0 = System.nanoTime(); val quick = com.handytools.app.tools.power.ColorVisionEngine.Live(1).of(b); log("live table: ${(System.nanoTime() - t0) / 1_000_000} ms")
        var far = 0; for (x in 0 until 64) for (y in 0 until 64) for (s in listOf(16, 8, 0)) far = maxOf(far, Math.abs(((slow.getPixel(x, y) shr s) and 255) - ((quick.getPixel(x, y) shr s) and 255))); log("furthest apart: $far"); assertTrue("$far", far < 48)
    }

    /** One plain colour behind the choices: what's between the words of an open list is the same all the way down. */
    private fun solid(first: String, name: String) {
        Thread.sleep(700); shot(name)
        val row = rule.onAllNodesWithText(first, useUnmergedTree = true).fetchSemanticsNodes().last(); val o = IntArray(2); inst.runOnMainSync { (row.root as? androidx.compose.ui.platform.ViewRootForTest)?.view?.getLocationOnScreen(o) }
        val b = inst.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false); val r = row.boundsInRoot; val x = (o[0] + r.left - 8).toInt().coerceIn(0, b.width - 1)
        val seen = (0 until 60).map { b.getPixel(x, (o[1] + r.top + it * r.height / 60).toInt().coerceIn(0, b.height - 1)) }.toSet(); log("list $name: ${seen.map { Integer.toHexString(it) }}")
        assertEquals("something shows through $name", 1, seen.size)
    }

    @Test fun theListsInInvoicesAndThePriceListAreSolid() {
        val p = com.handytools.app.tools.business.PriceListStore; val inv = com.handytools.app.tools.invoice.InvoiceStore
        p.save(ctx, listOf(com.handytools.app.tools.business.PriceList.Item("1", "Labour", 85.0, "per hour"), com.handytools.app.tools.business.PriceList.Item("2", "Tap fitting", 120.0), com.handytools.app.tools.business.PriceList.Item("3", "Call-out", 45.0)))
        val d = InvoiceLogic.Doc(number = "INV-0001", date = System.currentTimeMillis(), due = null, kind = InvoiceLogic.Kind.INVOICE, from = "Oak Street Joinery", to = "Jordan Lee\n14 Maple Ave", currency = "$", lines = listOf(InvoiceLogic.Line("Shelf", 1.0, 120.0)), taxPercent = 0.0, notes = ""); inv.add(ctx, d)
        try {
            go("invoice"); press("From price list"); until { says("Tap fitting") }; solid(rule.onAllNodesWithText("Tap fitting", substring = true, useUnmergedTree = true).fetchSemanticsNodes().last().config[SemanticsProperties.Text].first().text, "list-1-prices"); device.pressBack(); rule.waitForIdle()
            tap("invoice-customers"); Thread.sleep(500); solid("Jordan Lee", "list-2-customers"); device.pressBack()
            go("pricelist"); until { says("Unit") }; press("Unit"); until { says("per visit") }; solid("per visit", "list-3-units")
        } finally { p.save(ctx, emptyList()); inv.load(ctx).filter { it.number == "INV-0001" }.forEach { inv.remove(ctx, it.id) } }
    }

    @Test fun theListInTheVaultIsSolid() {
        val v = com.handytools.app.tools.vault.VaultStore; device.executeShellCommand("locksettings set-pin 2468")
        try {
            v.add(ctx, com.handytools.app.tools.vault.VaultStore.Kind.NOTE, "Boiler", "Serial 7741, serviced in May"); v.add(ctx, com.handytools.app.tools.vault.VaultStore.Kind.NOTE, "Locker", "Row 12 by the window")
            go("vault"); until { there("vault-unlock") }; tap("vault-unlock"); Thread.sleep(2_500); if (!runCatching { there("vault-search") }.getOrDefault(false)) { device.executeShellCommand("input text 2468"); device.executeShellCommand("input keyevent 66") }; until { says("Serial 7741") }; rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("More"), useUnmergedTree = true).onFirst().let { n -> runCatching { n.performScrollTo() } }
            rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("More")).onFirst().performClick(); until { says("Change") }; solid("Change", "list-4-vault")
        } finally { v.all(ctx).forEach { v.delete(ctx, it) }; device.executeShellCommand("locksettings clear --old 2468") }
    }

    @Test fun theListsInContactsAreSolid() {
        for (p in listOf(android.Manifest.permission.READ_CONTACTS, android.Manifest.permission.WRITE_CONTACTS)) inst.uiAutomation.grantRuntimePermission(ctx.packageName, p)
        val C = android.provider.ContactsContract.Data.CONTENT_URI
        val raw = android.content.ContentUris.parseId(ctx.contentResolver.insert(android.provider.ContactsContract.RawContacts.CONTENT_URI, android.content.ContentValues())!!)
        fun put(mime: String, k: String, x: String) = ctx.contentResolver.insert(C, android.content.ContentValues().apply { put("raw_contact_id", raw); put("mimetype", mime); put(k, x) })
        put("vnd.android.cursor.item/name", "data1", "Marisel Listcheck"); put("vnd.android.cursor.item/phone_v2", "data1", "+1 555 010 0111")
        try {
            go("contacts"); until { there("contacts-search") }; tap("finder-has_phone"); until { rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Narrow it down", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Narrow it down", substring = true)).onFirst().let { it.performScrollTo(); it.performClick() }; Thread.sleep(800)
            val first = words().first { it.startsWith("No email ·") }; log("contacts' list has $first"); solid(first, "list-5-contacts")
        } finally { runCatching { ctx.contentResolver.delete(android.provider.ContactsContract.RawContacts.CONTENT_URI.buildUpon().appendQueryParameter("caller_is_syncadapter", "true").build(), "_id=?", arrayOf("$raw")) } }
    }
}
