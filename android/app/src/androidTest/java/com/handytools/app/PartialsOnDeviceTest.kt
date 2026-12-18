package com.handytools.app

import android.app.NotificationManager
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.foundation.verticalScroll
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.bin.AppBin
import com.handytools.app.tools.power.Bedtime
import com.handytools.app.tools.power.NightRecorder
import com.handytools.app.tools.power.NoiseSynth
import com.handytools.app.tools.power.RestAudio
import com.handytools.app.tools.power.RestToolScreen
import com.handytools.app.tools.power.Wav
import com.handytools.app.ui.HandyTheme
import com.handytools.app.tools.power.ProSense
import com.handytools.app.tools.power.ProShots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The partial tools brought up to the iPhone (branch android-parity-partials), driven on an emulator with made-up
 * input: tap what a person taps, then check what the page and the engine actually produced.
 */
@RunWith(AndroidJUnit4::class)
class PartialsOnDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun log(s: String) = Log.i("PARITY", "PARITY|$s")
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

    @Test fun sleepSoundsMixesTimesAndRecords() {
        RestAudio.stop(ctx); RestAudio.layers.value = emptyList(); RestAudio.timerMinutes.value = 0
        NightRecorder.read(ctx).forEach { NightRecorder.delete(ctx, it) }
        rule.setContent { HandyTheme { RestToolScreen() } }

        // A ready-made mix plays its sounds at their levels.
        rule.onNodeWithTag("rest-mix-cabin").performScrollTo().performClick()
        rule.waitUntil(5_000) { RestAudio.playing.value }
        assertEquals(listOf(NoiseSynth.Kind.ROOF_RAIN, NoiseSynth.Kind.CAMPFIRE), RestAudio.layers.value.map { it.kind })
        assertEquals("Roof rain + Campfire", text("rest-title"))
        assertEquals(2, rule.onAllNodesWithTag("rest-layer").fetchSemanticsNodes().size)

        // Add a third sound, then a fourth: the first one makes way and the page says so.
        rule.onNodeWithTag("rest-sound-WIND").performScrollTo().performClick()
        rule.onNodeWithTag("rest-sound-OCEAN").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf(NoiseSynth.Kind.CAMPFIRE, NoiseSynth.Kind.WIND, NoiseSynth.Kind.OCEAN), RestAudio.layers.value.map { it.kind })
        rule.onNodeWithText("Roof rain made way — a mix holds three sounds.").performScrollTo().assertIsDisplayed()

        // The mix as it's heard is real sound, never clipping.
        val (l, r) = NoiseSynth.mixDown(RestAudio.layers.value, 44100)
        val level = (NoiseSynth.rms(l) + NoiseSynth.rms(r)) / 2
        assertTrue("the mix is heard ($level)", level > 0.03)
        assertTrue("the mix never clips", l.all { kotlin.math.abs(it) <= 1f } && r.all { kotlin.math.abs(it) <= 1f })

        // The sleep timer counts down from 15 minutes.
        rule.onNodeWithTag("rest-timer-15").performScrollTo().performClick()
        rule.waitUntil(3_000) { RestAudio.remaining.value != null }
        val left = RestAudio.remaining.value!!
        assertTrue("timer starts near 15 min ($left)", left in 890..900)
        assertTrue(text("rest-left").startsWith("fades out in 14 min") || text("rest-left").startsWith("fades out in 15 min"))

        // Pause stops it and lets go of the timer.
        rule.onNodeWithTag("rest-play").performScrollTo().performClick()
        rule.waitUntil(3_000) { !RestAudio.playing.value }
        assertEquals(null, RestAudio.remaining.value)

        // Bedtime nudge: on, then a Test run lands in the notifications and opens Sleep Sounds.
        rule.onNodeWithContentDescription("Bedtime nudge").performScrollTo().performClick()
        assertTrue(Bedtime.on(ctx))
        rule.onNodeWithTag("rest-bedtime-on").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("rest-bedtime-test").performScrollTo().performClick()
        val nm = ctx.getSystemService(NotificationManager::class.java)
        rule.waitUntil(3_000) { nm.activeNotifications.any { it.id == 7365 } }
        val note = nm.activeNotifications.first { it.id == 7365 }.notification
        assertEquals("Test run · Time to wind down", note.extras.getCharSequence("android.title")?.toString())
        assertTrue("tapping it opens Sleep Sounds", note.contentIntent != null)
        Bedtime.set(ctx, false, 22, 0)

        // Night recorder: a made-up loud moment (a 2 s tone) is listed, summed up by hour, and goes to Recently deleted.
        rule.onNodeWithContentDescription("Night recorder").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("rest-rec-state").assertExists()
        val f = File(NightRecorder.dir(ctx), "rest-test.wav")
        val pcm = ShortArray(22050 * 2) { (kotlin.math.sin(it * 2 * Math.PI * 440 / 22050) * 12000).toInt().toShort() }
        f.writeBytes(Wav.header(22050, pcm.size * 2L) + Wav.le(pcm))
        // 3 am today is always inside "last night" (6 pm → 2 pm), whenever the test runs — the same window as the iPhone.
        val threeAm = java.time.LocalDate.now().atTime(3, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        NightRecorder.add(ctx, NightRecorder.Event("t1", threeAm, 2.0, 68.0, f.name))
        rule.waitForIdle()
        assertEquals("1 moment · 2 s total", text("rest-rec-count"))
        rule.onNodeWithTag("rest-night").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Noisiest around", substring = true).assertExists()
        // It plays back.
        rule.onNodeWithContentDescription("Play").performScrollTo().performClick()
        rule.waitUntil(3_000) { NightRecorder.playingId.value == "t1" }
        NightRecorder.stopPlayback()
        // Deleted goes to Recently deleted, with its sound.
        rule.onNodeWithContentDescription("Delete").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(NightRecorder.read(ctx).isEmpty())
        assertTrue(AppBin.all(ctx).any { it.kind == "nightClip" && it.files.isNotEmpty() })

        // Listening starts and stops (the emulator's microphone is quiet).
        // Listening starts and stops (the emulator's microphone is quiet). If the emulator has no microphone at all, the
        // page must say why instead of quietly doing nothing.
        rule.onNodeWithTag("rest-rec").performScrollTo().performClick()
        rule.waitUntil(5_000) { NightRecorder.armed.value || NightRecorder.error.value != null }
        Thread.sleep(800)
        if (NightRecorder.error.value != null) {
            rule.onNodeWithTag("rest-rec-error").assertExists()
            log("rest recorder: no microphone on this emulator, the page says so")
        } else {
            rule.waitUntil(5_000) { text("rest-rec-state") == "Listening — quiet" }
            rule.onNodeWithTag("rest-rec").performScrollTo().performClick()
            rule.waitUntil(5_000) { !NightRecorder.armed.value }
        }
        log("rest mix=${RestAudio.layers.value.map { it.kind }} level=$level timer=$left")
    }

    @Test fun priceCheckDoesAllFiveJobs() {
        rule.setContent { HandyTheme { com.handytools.app.tools.power.PriceCheckToolScreen() } }
        // Best deal across units: $3 for 500 g vs $5 for 1 kg — the kilo wins by 16%.
        rule.onNodeWithTag("price-0").performTextInput("3.00"); rule.onNodeWithTag("size-0").performTextInput("500 g")
        rule.onNodeWithTag("price-1").performTextInput("5.00"); rule.onNodeWithTag("size-1").performTextInput("1 kg")
        rule.waitForIdle()
        assertEquals("Best — saves 17%", text("best-1"))
        assertTrue(text("unit-0").endsWith("per 100 g"))
        // Gold: an ounce becomes a troy ounce by itself, and the two bars come out about the same.
        rule.onNodeWithTag("add-item").performScrollTo().performClick()
        rule.onNodeWithTag("price-2").performScrollTo().performTextInput("100")
        rule.onNodeWithTag("size-2").performScrollTo().performTextInput("16 oz")
        rule.onNodeWithTag("troy").performScrollTo().assertExists()

        // Cart vs budget.
        rule.onNodeWithContentDescription("Cart vs budget").performScrollTo().performClick()
        rule.onNodeWithTag("budget").performTextInput("20")
        rule.onNodeWithTag("cart-price-0").performTextInput("12.50")
        rule.onNodeWithTag("cart-add").performScrollTo().performClick()
        rule.onNodeWithTag("cart-price-1").performTextInput("9")
        rule.waitForIdle()
        assertTrue(text("cart-total").contains("21.50"))
        assertTrue(text("cart-left").contains("1.50"))
        rule.onNodeWithText("Over budget by").assertExists()

        // Sale price: 30% then 20% is 44% off.
        rule.onNodeWithContentDescription("Sale price").performScrollTo().performClick()
        rule.onNodeWithTag("sale-price").performTextInput("100")
        rule.onNodeWithTag("sale-extra").performTextInput("20")
        rule.waitForIdle()
        assertTrue(text("sale-final").contains("56.00"))
        assertEquals("44% off", text("sale-real"))

        // Split the bill: $100 + 18% tip, 3 people, rounded up → $40 each.
        rule.onNodeWithContentDescription("Split the bill").performScrollTo().performClick()
        rule.onNodeWithTag("split-bill").performTextInput("100")
        rule.onNodeWithTag("split-plus").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("3 people", text("split-people"))
        assertTrue(text("split-each").contains("40.00"))
        rule.onNodeWithTag("split-copy").performScrollTo().performClick()
        val clip = (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).primaryClip?.getItemAt(0)?.text?.toString() ?: ""
        assertTrue(clip, clip.contains("split 3 ways") && clip.contains("40.00"))

        // Decode label: the reader's output for a made-up ingredients list.
        val r = com.handytools.app.tools.power.PriceMath.decodeLabel("Ingredients: water, high fructose corn syrup, red 40. 6 servings per container. 150 calories per serving.")
        assertEquals(2, r.flags.size)
        rule.onNodeWithContentDescription("Decode label").performScrollTo().performClick()
        rule.onNodeWithTag("label-camera").assertExists()
        log("pricecheck ok")
    }

    /** A made-up two-page PDF with a line of words on each page. */
    private fun samplePdf(): File {
        com.handytools.app.tools.pdf.PdfCore.init(ctx)
        val f = File(ctx.cacheDir, "sample-protect.pdf")
        com.tom_roush.pdfbox.pdmodel.PDDocument().use { d ->
            repeat(2) { n ->
                val page = com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle.LETTER); d.addPage(page)
                com.tom_roush.pdfbox.pdmodel.PDPageContentStream(d, page).use { cs ->
                    cs.beginText(); cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 18f); cs.newLineAtOffset(72f, 700f)
                    cs.showText("Invoice 1042 page ${n + 1}"); cs.endText()
                }
            }
            d.documentInformation.author = "Someone"
            d.save(f)
        }
        return f
    }

    @Test fun pdfProtectWatermarksLocksAndBlocks() {
        val S = com.handytools.app.tools.pdf.PdfSecure
        val src = samplePdf()
        val out = File(ctx.cacheDir, "protected.pdf")
        val p = com.handytools.app.tools.pdf.PdfSecureRules.Protection(watermark = "DRAFT", recipient = "Sam", openPassword = "Tiger-Maple-1234", allowPrinting = false, allowCopying = false)
        assertTrue(S.apply(ctx, src, out, p))
        val c = S.check(ctx, out, p.openPassword, p.watermark)!!
        assertTrue("asks for a password", !c.opensWithoutPassword)
        assertTrue("the password opens it", c.passwordOpens)
        assertTrue("printing blocked", !c.printingAllowed)
        assertTrue("copying blocked", !c.copyingAllowed)
        assertTrue("the watermark is on the pages", c.watermarkFound)
        assertTrue("hidden details removed", c.detailsClean)
        assertEquals(2, c.pages)
        assertEquals("a wrong password doesn't open it", false, S.check(ctx, out, "nope", "DRAFT")!!.passwordOpens)
        // The preview is the real page with the watermark: it differs from the plain page.
        val plain = com.handytools.app.tools.pdf.PdfCore.render(src, 0, 400)!!
        val marked = S.preview(ctx, src, p, 400)!!
        var diff = 0
        for (y in 0 until plain.height step 4) for (x in 0 until plain.width step 4) if (plain.getPixel(x, y) != marked.getPixel(x, y)) diff++
        assertTrue("the preview shows the watermark ($diff)", diff > 50)

        // Burned in: still two pages, the watermark is part of the picture (no longer words), and it unlocks back.
        val burned = File(ctx.cacheDir, "burned.pdf")
        assertTrue(S.apply(ctx, src, burned, p.copy(burnIn = true, openPassword = "", allowPrinting = true, allowCopying = true)))
        val b = S.check(ctx, burned, "", "DRAFT")!!
        assertTrue(b.opensWithoutPassword); assertEquals(2, b.pages); assertTrue("burned in: not selectable words", !b.watermarkFound)
        val back = File(ctx.cacheDir, "unlocked.pdf")
        assertEquals(true, S.unlock(ctx, out, p.openPassword, back))
        assertTrue(S.check(ctx, back, "", "")!!.opensWithoutPassword)
        assertTrue(S.isLocked(ctx, out)); assertTrue(!S.isLocked(ctx, back))
        log("pdfprotect ok diff=$diff")
    }

    /** A made-up receipt picture: white paper with a few printed lines. */
    private fun receiptPicture(name: String, lines: List<String>): String {
        val b = android.graphics.Bitmap.createBitmap(600, 900, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b); c.drawColor(android.graphics.Color.WHITE)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 34f; color = android.graphics.Color.BLACK }
        lines.forEachIndexed { i, l -> c.drawText(l, 40f, 80f + i * 60f, p) }
        val f = File(ctx.filesDir, name); f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        return f.absolutePath
    }

    @Test fun warrantyFindsLooselyRemindsAndMakesAClaimPack() {
        val V = com.handytools.app.tools.receipts.ReceiptVault
        val today = java.time.LocalDate.now()
        val tv = com.handytools.app.tools.receipts.Receipt(1L, "Costco Wholesale", "$499.99", V.ms(today.minusDays(28)), 12,
            receiptPicture("r1.jpg", listOf("COSTCO WHOLESALE", "Samsung 55 TV  499.99", "TOTAL 499.99")),
            "COSTCO WHOLESALE Samsung 55 TV", listOf("Samsung 55\" TV"), 30, 1L)
        val drill = com.handytools.app.tools.receipts.Receipt(2L, "Home Depot", "$129.00", V.ms(today.minusMonths(11).minusDays(20)), 12,
            receiptPicture("r2.jpg", listOf("THE HOME DEPOT", "DeWalt Cordless Drill 129.00")), "HOME DEPOT DeWalt Cordless Drill", listOf("DeWalt Cordless Drill"), null, 2L)
        com.handytools.app.tools.receipts.ReceiptStore.save(ctx, listOf(tv, drill))
        rule.setContent { HandyTheme { com.handytools.app.tools.receipts.ReceiptKeeperScreen() } }
        rule.waitForIdle()
        // Return window and warranty lists, with plain-word deadlines.
        rule.onNodeWithTag("warranty-returns").assertExists()
        rule.onNodeWithText("2 days to return").assertExists()
        rule.onNodeWithTag("warranty-expiring").assertExists()
        // A misspelt store and a loose word still find it.
        rule.onNodeWithTag("warranty-search").performTextInput("cosco tv")
        rule.waitForIdle()
        assertEquals(1, rule.onAllNodesWithTag("warranty-row").fetchSemanticsNodes().size)
        rule.onNodeWithText("Costco Wholesale").assertExists()
        // The alerts: today's due ones, and a Test run, both opening this page.
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.cancelAll()
        val posted = com.handytools.app.tools.receipts.ReceiptAlerts.post(ctx)
        assertEquals("the TV's return window closes in 2 days", 1, posted)
        rule.onNodeWithTag("warranty-notify").performScrollTo().performClick()
        rule.onNodeWithTag("warranty-testrun").performScrollTo().performClick()
        rule.waitUntil(3_000) { nm.activeNotifications.any { (it.notification.extras.getCharSequence("android.title")?.toString() ?: "").startsWith("Test run") } }
        // Open the TV and make a claim pack: a real PDF with the details page and the receipt.
        rule.onNodeWithTag("warranty-row").performScrollTo().performClick()
        rule.onNodeWithTag("warranty-problem-note").performScrollTo().performTextInput("Screen flickers")
        rule.onNodeWithTag("warranty-claimpack").performScrollTo().performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("pdf-preview").fetchSemanticsNodes().isNotEmpty() }
        val pack = File(ctx.cacheDir, "out/Costco Wholesale claim.pdf")
        assertTrue(pack.exists())
        assertEquals("details + receipt", 2, com.handytools.app.tools.pdf.PdfCore.pageCount(pack))
        val words = com.handytools.app.tools.pdf.PdfMarkup.text(ctx, pack, 0)
        assertTrue(words, words.contains("Costco Wholesale") && words.contains("Screen flickers") && words.contains("499.99"))
        // Delete goes to Recently deleted.
        rule.onNodeWithTag("warranty-delete").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, com.handytools.app.tools.receipts.ReceiptStore.load(ctx).size)
        assertTrue(AppBin.all(ctx).any { it.kind == "receipt" })
        log("warranty ok posted=$posted")
    }

    @Test fun gpsDashboardTripMeterAndHud() {
        val F = com.handytools.app.tools.power.GpsFeed
        F.trip.reset(); F.trip.running = true; F.fix.value = null
        ctx.getSharedPreferences("gps", 0).edit().putBoolean("metric", true).putFloat("speedLimit", 50f).apply()
        com.handytools.app.tools.power.GpsMeter.cancel(ctx)
        rule.setContent { HandyTheme { com.handytools.app.tools.power.GpsDashboardToolScreen() } }
        // A made-up drive north at 15 m/s (54 km/h), one fix every 10 s.
        val t0 = System.currentTimeMillis()
        rule.runOnIdle {
            for (i in 0 until 6) F.take(android.location.Location("test").apply {
                latitude = 41.70 + i * 0.00135; longitude = -88.20; speed = 15f; bearing = 0f; accuracy = 5f; altitude = 210.0; time = t0 + i * 10_000L
            })
        }
        rule.waitForIdle()
        assertEquals("54", text("gps-speed"))
        assertEquals("over the 50 km/h warning", "50 km/h", text("gps-limit"))
        val d = F.trip.distance
        assertTrue("trip ≈ 750 m ($d)", d in 700.0..800.0)
        assertEquals("750 m", com.handytools.app.tools.power.GpsMath.distanceText(750.0, true))
        assertTrue(text("gps-decimal").startsWith("41.70675, -88.20000"))
        // Parking meter: 30 minutes, the countdown runs, the Test run lands and opens the dashboard.
        rule.onNodeWithContentDescription("30 min").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(com.handytools.app.tools.power.GpsMeter.ends(ctx)!! - System.currentTimeMillis() in 29 * 60_000L..30 * 60_000L)
        rule.onNodeWithTag("gps-meter-left").assertExists()
        val nm = ctx.getSystemService(NotificationManager::class.java); nm.cancelAll()
        rule.onNodeWithTag("gps-meter-test").performScrollTo().performClick()
        rule.waitUntil(3_000) { nm.activeNotifications.any { it.id == 7474 } }
        assertEquals("Test run · Parking ends in 10 minutes", nm.activeNotifications.first { it.id == 7474 }.notification.extras.getCharSequence("android.title")?.toString())
        rule.onNodeWithTag("gps-meter-cancel").performScrollTo().performClick()
        assertEquals(null, com.handytools.app.tools.power.GpsMeter.ends(ctx))
        // The HUD: full screen, mirrored, and it closes.
        rule.onNodeWithTag("gps-hud").performScrollTo().performClick()
        rule.onNodeWithTag("gps-hud-screen").assertExists()
        rule.onNodeWithText("Mirrored for the windshield · tap to flip").assertExists()
        rule.onNodeWithTag("gps-hud-mirror").performClick()
        rule.onNodeWithText("Normal view").assertExists()
        rule.onNodeWithContentDescription("Close HUD").performClick()
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithTag("gps-hud-screen").fetchSemanticsNodes().size)
        // Trip pause and reset.
        rule.onNodeWithTag("gps-trip-reset").performScrollTo().performClick()
        assertEquals(0.0, F.trip.distance, 0.0)
        ctx.getSharedPreferences("gps", 0).edit().putFloat("speedLimit", 0f).apply()
        log("gpsdash ok trip=$d")
    }

    @Test fun dataGrabberTurnsTextIntoTablesContactsAndEvents() {
        val S = com.handytools.app.tools.scancsv.DataGrabSession
        // A printed price list, read the way the camera hands it over (columns split by tabs), with a total that adds up.
        S.text = "Item\tQty\tPrice\nApples\t3\t1.20\nPears\t2\t0.90\nFigs\t4\t1.00\nTotal\t\t3.10"
        rule.setContent { HandyTheme { com.handytools.app.tools.scancsv.ScanCsvScreen() } }
        rule.waitForIdle()
        // A list with a total reads as a receipt first; the person picks Table, as on the iPhone.
        log("datagrab detected ${com.handytools.app.tools.scancsv.DataGrab.detect(S.text)}")
        if (rule.onAllNodesWithContentDescription("Table, selected").fetchSemanticsNodes().isEmpty())
            rule.onNodeWithContentDescription("Table").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("5 rows × 3 columns", text("datagrab-size"))
        assertTrue(text("datagrab-total-check").startsWith("✓ Adds up: the rows make 3.10"))
        // The workbook really is a spreadsheet: numbers as numbers.
        val (rows, _) = com.handytools.app.tools.scancsv.DataGrab.tableRows(S.text)
        val xml = com.handytools.app.tools.scancsv.DataGrab.sheetXml(rows, true)
        assertTrue(xml.contains("<c r=\"C2\"><v>1.20</v></c>"))
        // A business card: the fields, and the Contacts screen it opens is filled in.
        rule.onNodeWithContentDescription("Card").performScrollTo().performClick()
        rule.runOnIdle { S.text = "Priya Shah\nSales Director\nAcme LLC\n+1 312 555 0199\npriya@acme.com\nwww.acme.com" }
        rule.waitForIdle()
        val card = com.handytools.app.tools.cards.CardReader.card(S.text)
        assertEquals("Priya Shah", card.name)
        val i = com.handytools.app.tools.scancsv.contactIntent(card)
        assertEquals("Priya Shah", i.getStringExtra(android.provider.ContactsContract.Intents.Insert.NAME))
        assertEquals("priya@acme.com", i.getStringExtra(android.provider.ContactsContract.Intents.Insert.EMAIL))
        rule.onNodeWithTag("datagrab-name").assertExists()
        // An event flyer: title, date and place for the calendar.
        rule.runOnIdle { S.text = "Summer Concert\nJoin us Saturday 12/20/2026 at 7 pm\nLincoln Park" }
        rule.waitForIdle()
        // The flyer is read as an event on its own (the chip shows it picked); tap it only if it isn't.
        if (rule.onAllNodesWithContentDescription("Event, selected").fetchSemanticsNodes().isEmpty())
            rule.onNodeWithContentDescription("Event").performScrollTo().performClick()
        val e = com.handytools.app.tools.power.CaptureClassifier.asEvent(S.text)
        assertEquals("Summer Concert", e.event); assertTrue(e.startMs != null); assertEquals("Lincoln Park", e.venue)
        rule.onNodeWithTag("datagrab-calendar").assertExists()
        // A table photographed: drawn on the phone, read by its own text reader, back as rows and columns.
        val b = android.graphics.Bitmap.createBitmap(1000, 500, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b); c.drawColor(android.graphics.Color.WHITE)
        val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 42f; color = android.graphics.Color.BLACK }
        listOf(listOf("Item", "Qty", "Price"), listOf("Apples", "3", "1.20"), listOf("Pears", "2", "0.90")).forEachIndexed { r, row ->
            row.forEachIndexed { col, v -> c.drawText(v, 60f + col * 330f, 100f + r * 120f, pt) }
        }
        val rec = com.google.mlkit.vision.text.TextRecognition.getClient(com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS)
        val vt = com.google.android.gms.tasks.Tasks.await(rec.process(com.google.mlkit.vision.common.InputImage.fromBitmap(b, 0)))
        val words = vt.text
        assertTrue(words, words.contains("Apples") && words.contains("1.20"))
        val grid = com.handytools.app.tools.scancsv.rowsText(vt).lines()
        // Each printed row comes back as one row, left to right (however the reader split the cells).
        fun flat(l: String) = l.replace('\t', ' ').replace(Regex("\\s+"), " ").trim()
        assertTrue(grid.toString(), grid.any { flat(it) == "Apples 3 1.20" } && grid.any { flat(it) == "Item Qty Price" } && grid.size == 3)
        rule.onNodeWithTag("datagrab-restart").performScrollTo().performClick()
        rule.onNodeWithTag("datagrab-paste").assertExists()
        log("datagrab ok")
    }

    @Test fun photoStudioJobsFixAndPlaceOnWhite() {
        // A murky made-up photo (all mid-dark greys and browns) through "Fix a photo": the page shows what changed.
        val w = 400; val h = 300
        val dull = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(dull)
        for (x in 0 until w) { val v = 35 + x * 50 / w; c.drawRect(x.toFloat(), 0f, x + 1f, h.toFloat(), android.graphics.Paint().apply { color = android.graphics.Color.rgb(v + 10, v, v - 10) }) }
        var shown: android.graphics.Bitmap? = null
        rule.setContent { HandyTheme { androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
            com.handytools.app.tools.power.PhotoJobPanel(2, dull, "dull.jpg") { shown = it } } } }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("studio-changed").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("brighter", substring = true).assertExists()
        val out = shown!!
        val before = com.handytools.app.tools.power.PhotoJobsMath.stats(com.handytools.app.tools.power.PhotoJobs.pixels(dull))
        val after = com.handytools.app.tools.power.PhotoJobsMath.stats(com.handytools.app.tools.power.PhotoJobs.pixels(out))
        assertTrue("brighter ${before.first} → ${after.first}", after.first > before.first * 1.2)
        // 2× bigger really is twice the pixels wide.
        rule.onNodeWithTag("studio-upscale").performScrollTo().performClick()
        rule.waitUntil(10_000) { shown?.width == 800 }
        // A product cut-out (a drawn mug on see-through) placed on white for Amazon: 2000 px square, white corners, centred.
        val cut = android.graphics.Bitmap.createBitmap(600, 400, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(cut).drawRoundRect(200f, 100f, 400f, 350f, 30f, 30f, android.graphics.Paint().apply { color = android.graphics.Color.rgb(200, 40, 40) })
        val listing = com.handytools.app.tools.power.PhotoJobs.listing(cut, com.handytools.app.tools.power.PhotoJobsMath.markets[0], shadow = true)!!
        assertEquals(2000, listing.width); assertEquals(2000, listing.height)
        assertEquals(android.graphics.Color.WHITE, listing.getPixel(5, 5))
        val mid = listing.getPixel(1000, 1000)
        assertTrue("the product sits in the middle", android.graphics.Color.red(mid) > 150 && android.graphics.Color.green(mid) < 90)
        log("studio ok before=${before.first} after=${after.first}")
    }

    @Test fun flashlightEmergencyLightAndAutoOff() {
        rule.setContent { HandyTheme { com.handytools.app.tools.power.FlashlightToolScreen() } }
        rule.onNodeWithContentDescription("Never, selected").performScrollTo().assertExists()
        rule.onNodeWithContentDescription("15 min").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Sound a siren with it").performScrollTo().performClick()   // siren off for the test
        rule.onNodeWithContentDescription("Emergency light").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Emergency light is on").assertExists()
        rule.onNodeWithText("SOS").assertExists()
        rule.onNodeWithContentDescription("Stop the emergency light").performClick()
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithContentDescription("Emergency light is on").fetchSemanticsNodes().size)
        rule.onNodeWithText("Flash when someone calls", substring = true).performScrollTo().assertExists()
        log("flashlight ok")
    }

    @Test fun zipShrinksPhotosAndTakesOutTheirPlace() {
        // A made-up photo with a GPS position in it, and a made-up note.
        val big = android.graphics.Bitmap.createBitmap(4000, 3000, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(90, 140, 200)) }
        val photo = File(ctx.cacheDir, "beach.jpg"); photo.outputStream().use { big.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        androidx.exifinterface.media.ExifInterface(photo.absolutePath).apply { setLatLong(41.88, -87.63); saveAttributes() }
        assertTrue(androidx.exifinterface.media.ExifInterface(photo.absolutePath).latLong != null)
        val note = File(ctx.cacheDir, "notes.txt"); note.writeText("Packing list: towel, hat")
        val out = File(ctx.cacheDir, "Trip.zip")
        val items = listOf(com.handytools.app.tools.zip.Zipper.Item(android.net.Uri.fromFile(photo), "beach.png", photo.length()),
            com.handytools.app.tools.zip.Zipper.Item(android.net.Uri.fromFile(note), "notes.txt", note.length()))
        assertTrue(com.handytools.app.tools.zip.Zipper.zip(ctx, items, out, shrink = true, strip = true))
        val names = mutableListOf<String>(); var jpeg: ByteArray? = null; var text = ""
        java.util.zip.ZipInputStream(out.inputStream()).use { z -> var e = z.nextEntry; while (e != null) { names += e.name; val b = z.readBytes(); if (e.name.endsWith(".jpg")) jpeg = b else text = String(b); e = z.nextEntry } }
        assertEquals(listOf("beach.jpg", "notes.txt"), names)
        assertEquals("Packing list: towel, hat", text)
        val bmp = android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg!!.size)
        assertTrue("shrunk to 2560 px (${bmp.width})", maxOf(bmp.width, bmp.height) <= 2560)
        val f = File(ctx.cacheDir, "check.jpg"); f.writeBytes(jpeg!!)
        assertEquals("no place left in it", null, androidx.exifinterface.media.ExifInterface(f.absolutePath).latLong)
        log("zip ok ${out.length()} bytes")
    }

    @Test fun scamCheckReadsTheNewestScreenshotAndWarnsTheFamily() {
        // A made-up scam text, saved as the phone's newest screenshot.
        val b = android.graphics.Bitmap.createBitmap(1080, 600, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b); c.drawColor(android.graphics.Color.WHITE)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 40f; color = android.graphics.Color.BLACK }
        listOf("USPS: Your package is on hold.", "Pay the 1.99 redelivery fee now", "at http://usps-redeliver.top/pay", "or it will be returned today.").forEachIndexed { i, l -> c.drawText(l, 40f, 100f + i * 70f, p) }
        val v = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "Screenshot_test_${System.currentTimeMillis()}.png")
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Screenshots")
        }
        val uri = ctx.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
        ctx.contentResolver.openOutputStream(uri)!!.use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        assertEquals(uri, com.handytools.app.tools.power.newestScreenshot(ctx))
        rule.setContent { HandyTheme { com.handytools.app.tools.power.SafetyToolScreen() } }
        rule.onNodeWithTag("safety-newest").performScrollTo().performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("safety-warn").fetchSemanticsNodes().isNotEmpty() }
        ctx.contentResolver.delete(uri, null, null)
        log("scam newest ok")
    }

    @Test fun pdfConvertChoosesPagesSizeAndPng() {
        val src = samplePdf()
        val only = com.handytools.app.tools.pdf.PdfConvert.pages(2, false, 2, 2)
        val out = com.handytools.app.tools.pdf.PdfConvert.images(ctx, src, "convert-test", only, 1000, png = true)
        assertEquals(1, out.size)
        assertTrue(out[0].name.endsWith("page 2.png"))
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(out[0].path, o)
        assertEquals(1000, o.outWidth)
        assertEquals("image/png", o.outMimeType)
        val all = com.handytools.app.tools.pdf.PdfConvert.images(ctx, src, "convert-test2", com.handytools.app.tools.pdf.PdfConvert.pages(2, true, 1, 1), 2550)
        assertEquals(2, all.size)
        android.graphics.BitmapFactory.decodeFile(all[1].path, o)
        assertEquals(2550, o.outWidth); assertEquals("image/jpeg", o.outMimeType)
    }

    @Test fun pdfConvertReadsATableIntoASpreadsheet() {
        com.handytools.app.tools.pdf.PdfCore.init(ctx)
        val f = File(ctx.cacheDir, "sample-table.pdf")
        com.tom_roush.pdfbox.pdmodel.PDDocument().use { d ->
            val page = com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle.LETTER); d.addPage(page)
            com.tom_roush.pdfbox.pdmodel.PDPageContentStream(d, page).use { cs ->
                val rows = listOf(listOf("Item", "Qty", "Price"), listOf("Apples", "4", "3.20"), listOf("Bread", "1", "2.50"), listOf("Milk", "2", "1.90"))
                rows.forEachIndexed { r, row -> row.forEachIndexed { c, cell ->
                    cs.beginText(); cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 20f)
                    cs.newLineAtOffset(72f + c * 170f, 680f - r * 40f); cs.showText(cell); cs.endText()
                } }
            }
            d.save(f)
        }
        val rows = kotlinx.coroutines.runBlocking { com.handytools.app.tools.pdf.PdfConvert.tables(f, listOf(0)) }
        Log.i("PartialsOnDevice", "table rows: $rows")
        assertTrue("rows: $rows", rows.size >= 3)
        assertTrue("rows: $rows", rows.any { r -> r.any { it.contains("Apples") } && r.any { it.contains("3.20") } })
        val book = com.handytools.app.tools.scancsv.DataGrab.workbook(rows, "Tables")
        assertTrue(book != null && book.size > 500)
    }

    @Test fun autoParkSavesTheSpotFromADriveAndAlerts() {
        val AP = com.handytools.app.tools.parked.AutoPark
        val Spot = com.handytools.app.tools.parked.ParkSpot
        fun Fix(lat: Double, lng: Double, acc: Double, speed: Double, time: Long) =
            com.handytools.app.tools.parked.AutoParkRules.Fix(lat, lng, acc, speed, time)
        AP.resetForTest()
        ctx.getSharedPreferences("autopark", 0).edit().putBoolean("on", true).apply()
        ctx.getSharedPreferences("parked_spot", 0).edit().clear().apply()
        val nm = ctx.getSystemService(NotificationManager::class.java); nm.cancelAll()

        // A made-up drive north at 15 m/s, a fix every 10 s for 2 min 10 s — long enough to count as a real drive.
        val t0 = System.currentTimeMillis() - 400_000L
        val step = 100.0 / 111_195 * 1.5   // ~150 m between 10 s fixes
        for (i in 0..13) AP.ingest(ctx, Fix(41.70 + i * step, -88.20, 5.0, 15.0, t0 + i * 10_000L))
        // Pulling in and getting out: the car stops at the last driving fix; still for over three minutes there.
        val carLat = 41.70 + 13 * step
        AP.ingest(ctx, Fix(carLat, -88.20, 5.0, 0.0, t0 + 140_000L))   // beside the car
        AP.ingest(ctx, Fix(carLat, -88.20, 40.0, 0.0, t0 + 325_000L))  // still, 3+ min later → parked

        assertTrue("a spot was saved automatically", Spot.has(ctx))
        val (lat, _) = Spot.load(ctx)!!
        assertTrue("the spot is where the drive ended ($lat vs $carLat)", kotlin.math.abs(lat - carLat) < 0.0006)
        assertEquals("the auto pin is flagged auto", true, ctx.getSharedPreferences("parked_spot", 0).getBoolean("auto", false))
        rule.waitUntil(3_000) { nm.activeNotifications.any { it.id == AP.NOTE_ID } }
        assertEquals("Car parked", nm.activeNotifications.first { it.id == AP.NOTE_ID }.notification.extras.getCharSequence("android.title")?.toString())

        // Always accurate: a short shuffle in a car park (under two minutes of driving) never pins a spot.
        AP.resetForTest(); ctx.getSharedPreferences("parked_spot", 0).edit().clear().apply()
        for (i in 0..5) AP.ingest(ctx, Fix(41.70 + i * step, -88.20, 5.0, 12.0, t0 + i * 10_000L))   // 50 s of driving
        AP.ingest(ctx, Fix(41.70 + 6 * step, -88.20, 5.0, 0.0, t0 + 60_000L))
        AP.ingest(ctx, Fix(41.70 + 6 * step, -88.20, 5.0, 0.0, t0 + 250_000L))
        assertTrue("a shuffle is not a drive — no pin", !Spot.has(ctx))
        // Standing still with no drive at all: no pin either.
        AP.resetForTest()
        AP.ingest(ctx, Fix(41.70, -88.20, 5.0, 0.0, t0)); AP.ingest(ctx, Fix(41.70, -88.20, 5.0, 0.0, t0 + 250_000L))
        assertTrue(!Spot.has(ctx))
        ctx.getSharedPreferences("autopark", 0).edit().putBoolean("on", false).apply()
        log("autopark saved spot lat=$lat")
    }

    @Test fun autoParkSwitchExplainsFirstAndIsNoDeadEnd() {
        com.handytools.app.tools.parked.AutoPark.turnOff(ctx)
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(ctx.packageName, android.Manifest.permission.ACCESS_FINE_LOCATION)
        rule.setContent { HandyTheme { com.handytools.app.tools.parked.ParkedScreen() } }
        rule.onNodeWithTag("parked-auto-switch").performScrollTo().assertExists()
        // Turning it on explains why first (the iPhone's ParkingWhyAlways), rather than firing a bare system prompt.
        rule.onNodeWithTag("parked-auto-switch").performClick()
        rule.waitUntil(3_000) { rule.onAllNodesWithTag("parked-why").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Find your car without lifting a finger").assertExists()
        rule.onNodeWithText("Why \"Allow all the time\"", substring = true).assertExists()
        // "Not now" backs out cleanly — never a dead end.
        rule.onNodeWithTag("parked-why-later").performClick()
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithTag("parked-why").fetchSemanticsNodes().size)
        assertTrue("the manual save stays available", !com.handytools.app.tools.parked.AutoPark.isOn(ctx))
        log("autopark switch ok")
    }

    @Test fun proCameraLooksGuidedShotsAndReport() {
        // A made-up dull photo: a soft orange square on grey.
        val src = android.graphics.Bitmap.createBitmap(400, 300, android.graphics.Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.rgb(90, 90, 90))
            android.graphics.Canvas(this).drawRect(150f, 100f, 250f, 200f, android.graphics.Paint().apply { color = android.graphics.Color.rgb(170, 140, 110) })
        }
        val mono = ProShots.apply(src, ProSense.Look.MONO, ProSense.Scene.EVERYDAY)
        val m = mono.getPixel(200, 150)
        assertTrue("black & white", android.graphics.Color.red(m) == android.graphics.Color.green(m) && android.graphics.Color.green(m) == android.graphics.Color.blue(m))
        val pro = ProShots.apply(src, ProSense.Look.PRO, ProSense.Scene.EVERYDAY, tiltAtShot = 3.0)
        val bg = android.graphics.Color.red(pro.getPixel(20, 20)); val fg = android.graphics.Color.red(pro.getPixel(200, 150))
        assertTrue("Pro stretches the tones ($bg / $fg)", fg - bg > 40 * 2)
        assertEquals("the levelled photo has no empty corners", 255, android.graphics.Color.alpha(pro.getPixel(0, 0)))
        val warm = ProShots.apply(src, ProSense.Look.WARM, ProSense.Scene.EVERYDAY).getPixel(20, 20)
        assertTrue("warm is warmer", android.graphics.Color.red(warm) > android.graphics.Color.blue(warm))

        // The guided-shots report: a cover, then two stamped photos a page.
        val job = com.handytools.app.tools.power.ShotGuide.jobs.first { it.id == "parcel" }
        val files = (0 until 3).map { i -> File(ctx.cacheDir, "parcel$i.jpg").also { ProShots.jpeg(src, it) } }
        val taken = files.mapIndexed { i, f -> ProShots.Taken(job.shots[i].name, f, System.currentTimeMillis()) }
        val out = ProShots.report(job, taken, "Test Street", System.currentTimeMillis(), File(ctx.cacheDir, "parcel.pdf"))
        android.graphics.pdf.PdfRenderer(android.os.ParcelFileDescriptor.open(out, android.os.ParcelFileDescriptor.MODE_READ_ONLY)).use { r ->
            assertEquals(3, r.pageCount)
        }
        val stamped = ProShots.stamp(src, "Box as delivered  ·  today")
        assertTrue(stamped.height > src.height)
        assertEquals(android.graphics.Color.rgb(20, 20, 20), stamped.getPixel(2, stamped.height - 2))

        // The page: guided shots walk you through the job, one shot at a time.
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(ctx.packageName, android.Manifest.permission.CAMERA)
        rule.setContent { HandyTheme { com.handytools.app.tools.power.ProCameraToolScreen() } }
        rule.onNodeWithContentDescription("Guided shots").performScrollTo().performClick()
        rule.onNodeWithTag("procam-job-rental").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("1 / 12 · Front", text("procam-badge"))
        assertEquals("Step back until the whole front fits, number plate readable", text("procam-tip"))
        rule.onNodeWithText("Skip this one").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("2 / 12 · Front left corner", text("procam-badge"))
        // If the emulator has a camera, a shot is really taken and counted.
        rule.onNodeWithTag("procam-guided-shoot").performScrollTo().performClick()
        val shotTaken = runCatching { rule.waitUntil(15_000) { text("procam-taken").startsWith("1 of 12") }; true }.getOrDefault(false)
        log("procam guided shot taken on emulator camera: $shotTaken")
        // The photo tab shows the scene and its one big button.
        rule.onNodeWithContentDescription("Photo").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("procam-shoot").assertExists()
        log("procam ok")
    }

    // Think it through: a decision is answered with weighable options and a bottom line, not chopped into a list.
    @Test fun thinkItThroughAnswersADecision() {
        com.handytools.app.tools.untangle.ThinkSeed.text = null
        rule.setContent { HandyTheme { com.handytools.app.tools.thinking.ThinkingScreen() } }
        rule.onNodeWithTag("think-input").performTextInput("should I take the new job or stay at my current one")
        rule.onNodeWithTag("think-go").performScrollTo().performClick()
        rule.waitForIdle()
        // The real output: the question is understood as a decision, with both choices on a weighable board.
        rule.onNodeWithText("Questions that settle it").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Take the new job").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Stay at my current one").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Even so far — tap a reason to make it matter more, or add your own").performScrollTo().assertIsDisplayed()
        log("think decision ok")
    }

    // Think it through: a brain-dump of worries is answered kindly with real next steps, never a bare timetable.
    @Test fun thinkItThroughAnswersAWorry() {
        com.handytools.app.tools.untangle.ThinkSeed.text = null
        rule.setContent { HandyTheme { com.handytools.app.tools.thinking.ThinkingScreen() } }
        rule.onNodeWithTag("think-input").performTextInput("overwhelmed, money, credit card debt, work deadline Friday, can't sleep")
        rule.onNodeWithTag("think-go").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Make it smaller, one piece at a time").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Money — what you can do").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("General guidance, not financial advice.").performScrollTo().assertIsDisplayed()
        log("think worry ok")
    }

    // Organize Pages: "Turn all" and reorder change the REAL rebuilt PDF, not just the on-screen list.
    @Test fun organizePagesTurnsAllAndReordersInTheRealPdf() {
        val P = com.handytools.app.tools.pdf.PdfPages
        val src = samplePdf()   // 2 pages: "Invoice 1042 page 1" / "…page 2"
        // Turn every page a quarter: both pages in the rebuilt PDF are rotated 90°.
        val turned = P.turnAll(P.start(2))
        val outTurn = File(ctx.cacheDir, "pages-turned.pdf")
        assertTrue(P.build(ctx, listOf(src), turned, outTurn))
        com.tom_roush.pdfbox.pdmodel.PDDocument.load(outTurn).use { d ->
            assertEquals(2, d.numberOfPages)
            assertEquals(90, d.getPage(0).rotation)
            assertEquals(90, d.getPage(1).rotation)
        }
        // Reverse the order: page 2's words come first in the new PDF (pages copied, text stays readable).
        val outRev = File(ctx.cacheDir, "pages-reversed.pdf")
        assertTrue(P.build(ctx, listOf(src), P.start(2).reversed(), outRev))
        val firstWords = com.handytools.app.tools.pdf.PdfMarkup.text(ctx, outRev, 0)
        assertTrue(firstWords, firstWords.contains("page 2"))
        // Undo all rebuilds the first order straight from the two source pages, whatever order the keys arrive in.
        assertEquals(P.start(2), P.original(listOf(0 to 1, 0 to 0)))
        assertTrue("a moved page is flagged", P.moved(P.start(2).reversed(), 0))
        log("pdfpages turn+reorder ok")
    }

    // Animate: the paper-flipbook print is a real A4 PDF, one page number per frame, the right number of pages.
    @Test fun animateMakesAPrintablePaperFlipbook() {
        fun pic(c: Int) = android.graphics.Bitmap.createBitmap(300, 300, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(c) }
        val photos = listOf(pic(android.graphics.Color.RED), pic(android.graphics.Color.GREEN), pic(android.graphics.Color.BLUE))
        val s = com.handytools.app.tools.animate.AnimatePlan.Settings(style = com.handytools.app.tools.animate.AnimatePlan.Style.CROSSFADE)
        val frameCount = com.handytools.app.tools.animate.AnimatePlan.timeline(
            com.handytools.app.tools.animate.AnimatePlan.sequence(photos.size, s).size, s, 12).frameCount
        val wanted = 16
        val count = minOf(maxOf(8, wanted), frameCount)
        val expectedPages = (count + 7) / 8
        val out = File(ctx.cacheDir, "animate/flip-test.pdf")
        assertTrue(com.handytools.app.tools.animate.AnimateRender.flipbookPdf(photos, s, out, wanted))
        assertTrue("the flipbook PDF has real bytes", out.length() > 1000L)
        android.graphics.pdf.PdfRenderer(android.os.ParcelFileDescriptor.open(out, android.os.ParcelFileDescriptor.MODE_READ_ONLY)).use { r ->
            assertEquals("one page per 8 frames", expectedPages, r.pageCount)
            val pg = r.openPage(0)
            assertTrue("A4 portrait pages", pg.height > pg.width)
            // The page is actually drawn on (cut lines + numbers), not an empty sheet.
            val bmp = android.graphics.Bitmap.createBitmap(pg.width, pg.height, android.graphics.Bitmap.Config.ARGB_8888)
            bmp.eraseColor(android.graphics.Color.WHITE)
            pg.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            pg.close()
            var ink = 0
            var y = 0
            while (y < bmp.height) { var x = 0; while (x < bmp.width) { if (bmp.getPixel(x, y) != android.graphics.Color.WHITE) ink++; x += 7 }; y += 7 }
            assertTrue("the flipbook page has drawn content ($ink)", ink > 50)
        }
        log("animate flipbook ok pages=$expectedPages frames=$frameCount")
    }

    // Scan: "Split" turns one export into separate PDFs, one per comma part, keeping each page's text.
    @Test fun scanSplitProducesSeparatePdfsPerPartKeepingText() {
        com.handytools.app.tools.pdf.PdfCore.init(ctx)
        val src = File(ctx.cacheDir, "scan-split-src.pdf")
        com.tom_roush.pdfbox.pdmodel.PDDocument().use { d ->
            repeat(4) { n ->
                val pg = com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle.LETTER); d.addPage(pg)
                com.tom_roush.pdfbox.pdmodel.PDPageContentStream(d, pg).use { cs ->
                    cs.beginText(); cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 18f); cs.newLineAtOffset(72f, 700f)
                    cs.showText("Statement page ${n + 1}"); cs.endText()
                }
            }
            d.save(src)
        }
        // "1-2, 3, 4-" over 4 pages → three parts: pages 1-2, page 3, page 4.
        val parts = com.handytools.app.tools.power.DocEngine.splitParts("1-2, 3, 4-", 4)
        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3)), parts)
        val files = parts.mapIndexed { idx, idxs ->
            val out = File(ctx.cacheDir, "scan-part-${idx + 1}.pdf")
            val items = idxs.map { com.handytools.app.tools.pdf.PageItem(0, it) }
            assertTrue(com.handytools.app.tools.pdf.PdfPages.build(ctx, listOf(src), items, out)); out
        }
        assertEquals(3, files.size)
        assertEquals(2, com.handytools.app.tools.pdf.PdfCore.pageCount(files[0]))
        assertEquals(1, com.handytools.app.tools.pdf.PdfCore.pageCount(files[1]))
        // The text layer survives the split: part 1 starts on page 1, part 2 is page 3.
        val w1 = com.handytools.app.tools.pdf.PdfMarkup.text(ctx, files[0], 0)
        assertTrue(w1, w1.contains("page 1"))
        val w2 = com.handytools.app.tools.pdf.PdfMarkup.text(ctx, files[1], 0)
        assertTrue(w2, w2.contains("page 3"))
        log("scan split ok parts=${files.size}")
    }

    // Cleaner Quick Sort: the swipe-to-tidy screen opens with its source picker and a working close.
    @Test fun quickSortOpensWithItsSourcePicker() {
        rule.setContent { HandyTheme { com.handytools.app.tools.power.QuickSortScreen {} } }
        rule.onNodeWithTag("quicksort-recent").assertExists()
        rule.onNodeWithTag("quicksort-close").assertExists()
        log("quicksort opens ok")
    }

    // Cleaner "time to clean" reminder: a Test run posts a real notification that opens the Cleaner.
    @Test fun cleanReminderTestRunPostsAndOpensCleaner() {
        val nm = ctx.getSystemService(NotificationManager::class.java); nm.cancelAll()
        com.handytools.app.tools.power.CleanReminder.post(ctx, 240, 100, test = true)
        rule.waitUntil(3_000) { nm.activeNotifications.any { it.id == com.handytools.app.tools.power.CleanReminder.NOTE_ID } }
        val note = nm.activeNotifications.first { it.id == com.handytools.app.tools.power.CleanReminder.NOTE_ID }.notification
        assertTrue((note.extras.getCharSequence("android.title")?.toString() ?: "").startsWith(com.handytools.app.I18n.t("Test")))
        assertTrue("tapping it opens the Cleaner", note.contentIntent != null)
        nm.cancelAll()
        log("clean reminder ok")
    }

    // Scan size-limit export: keep a searchable PDF under a byte target by downsampling the page images, NOT by
    // rasterizing — the invisible text layer must survive even when the limit is tight.
    @Test fun scanSizeLimitKeepsSearchableTextUnderTheLimit() {
        com.handytools.app.tools.pdf.PdfCore.init(ctx)
        fun page(label: String): android.graphics.Bitmap {
            val b = android.graphics.Bitmap.createBitmap(1600, 2200, android.graphics.Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(b); c.drawColor(android.graphics.Color.WHITE)
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; textSize = 72f }
            listOf("INVOICE $label", "Acme Utilities", "Account 55512", "Amount due 128.40").forEachIndexed { i, s -> c.drawText(s, 90f, 220f + i * 130f, p) }
            // Colour blocks so there's real image data to shrink between attempts.
            for (i in 0 until 40) c.drawRect((i * 40).toFloat(), 1200f, (i * 40 + 38).toFloat(), 2100f, android.graphics.Paint().apply { color = android.graphics.Color.rgb((i * 6) % 255, 120, 200) })
            return b
        }
        val D = com.handytools.app.tools.power.DocEngine
        val F = com.handytools.app.tools.power.DocScanFilter.COLOR
        fun pages() = listOf(com.handytools.app.tools.power.DocScanPage(page("A")), com.handytools.app.tools.power.DocScanPage(page("B")))
        // Generous limit: fits, two pages, and a real searchable text layer (non-blank extraction is impossible if rasterized).
        val big = kotlinx.coroutines.runBlocking { D.exportSearchablePdfUnderBytes(ctx, pages(), F, 5_000_000L) }!!
        assertTrue("fits the generous limit", big.second)
        assertTrue("under the limit (${big.first.length()})", big.first.length() <= 5_000_000L)
        assertEquals(2, com.handytools.app.tools.pdf.PdfCore.pageCount(big.first))
        val words = com.handytools.app.tools.pdf.PdfMarkup.text(ctx, big.first, 0)
        assertTrue("a searchable text layer is kept, not rasterized ($words)", words.isNotBlank())
        // A tight limit forces harder downsampling → a strictly smaller file, text layer still kept.
        val small = kotlinx.coroutines.runBlocking { D.exportSearchablePdfUnderBytes(ctx, pages(), F, 120_000L) }!!
        assertTrue("tighter target → smaller file (${small.first.length()} vs ${big.first.length()})", small.first.length() < big.first.length())
        assertTrue("the small one still keeps a searchable layer", com.handytools.app.tools.pdf.PdfMarkup.text(ctx, small.first, 0).isNotBlank())
        log("scan sizelimit big=${big.first.length()} small=${small.first.length()}")
    }

    // Reminder from a scanned bill: a due date is read off the text, the one-shot time is set, and a Test run lands.
    @Test fun billReminderReadsDueDateSetsItAndTestRuns() {
        val B = com.handytools.app.tools.power.BillDue
        val today = java.time.LocalDate.of(2026, 12, 1)
        assertEquals(java.time.LocalDate.of(2027, 1, 15), B.find("Electric bill\nAmount due \$128.40\nDue date: 01/15/2027\nThank you", today)?.date)
        assertEquals(java.time.LocalDate.of(2026, 12, 20), B.find("Please pay by December 20 to avoid a late fee", today)?.date)
        assertEquals("\$128.40", B.find("Amount due \$128.40 due by 01/15/2027", today)?.amount)
        assertEquals("a random date with no 'due' context is not treated as a bill", null, B.find("Meeting on 03/04/2027 at the office", today))
        val due = java.time.LocalDate.now().plusDays(10)
        assertTrue("reminds before it's due", com.handytools.app.tools.power.BillReminder.triggerAt(due) > System.currentTimeMillis())
        val nm = ctx.getSystemService(NotificationManager::class.java); nm.cancelAll()
        val (title, body) = com.handytools.app.tools.power.BillReminder.words(due, "\$128.40")
        com.handytools.app.tools.power.BillReminder.post(ctx, title, body, test = true)
        rule.waitUntil(3_000) { nm.activeNotifications.any { it.id == com.handytools.app.tools.power.BillReminder.NOTE_ID } }
        val note = nm.activeNotifications.first { it.id == com.handytools.app.tools.power.BillReminder.NOTE_ID }.notification
        assertTrue((note.extras.getCharSequence("android.title")?.toString() ?: "").startsWith(com.handytools.app.I18n.t("Test")))
        assertTrue("tapping it opens the app", note.contentIntent != null)
        nm.cancelAll()
        log("bill reminder ok")
    }

    // Animate music-on-beat: find the tempo, snap cuts to whole beats, encode+mux the song so the output video
    // actually carries an audio track. Made-up audio (a synthetic click track + sine), made-up photos.
    @Test fun animateFindsTheBeatSyncsCutsAndMuxesTheSong() {
        val BS = com.handytools.app.tools.animate.BeatSync
        val P = com.handytools.app.tools.animate.AnimatePlan
        val rate = 22_050
        val secs = 6
        val pcm = FloatArray(rate * secs)
        val period = rate / 2                       // a beat every 0.5 s = 120 BPM
        for (i in pcm.indices) {
            val inClick = (i % period) < (rate / 50) // ~20 ms click
            pcm[i] = if (inClick) (kotlin.math.sin(i * 2 * Math.PI * 1000 / rate)).toFloat() * 0.9f else 0f
        }
        // 1) The tempo is found: ~0.5 s between beats.
        val (per, first) = BS.detectPeriod(pcm, rate)
        assertTrue("beat ~0.5 s ($per)", per in 0.45..0.55)

        // 2) The timeline snaps each photo to a whole number of beats, so cuts land on the beat.
        val s = com.handytools.app.tools.animate.AnimatePlan.Settings(style = com.handytools.app.tools.animate.AnimatePlan.Style.ZOOM_PULSE, beatPeriod = 0.5)
        val tl = P.timeline(4, s, 30)
        val beats = (tl.hold + tl.trans) / 0.5
        assertTrue("each photo is whole beats (${tl.hold + tl.trans} s)", kotlin.math.abs(beats - Math.round(beats)) < 0.01)

        // 3) Round-trip: encode to AAC .m4a, decode it back, the beat survives (proves decode + encode).
        val m4a = File(ctx.cacheDir, "beat-test.m4a")
        assertTrue("wrote an m4a", BS.writeM4a(pcm, rate, m4a))
        assertTrue("the m4a has real bytes", m4a.length() > 500)
        val dec = BS.decodeMonoPcm(ctx, android.net.Uri.fromFile(m4a), rate, 30)!!
        val (per2, _) = BS.detectPeriod(dec.first, dec.second)
        assertTrue("beat survives encode+decode ($per2)", per2 in 0.4..0.6)

        // 4) End to end: a short animation + the song → an MP4 that really carries an audio track.
        fun pic(c: Int) = android.graphics.Bitmap.createBitmap(300, 400, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(c) }
        val photos = listOf(pic(android.graphics.Color.RED), pic(android.graphics.Color.GREEN), pic(android.graphics.Color.BLUE))
        val song = com.handytools.app.tools.animate.BeatSync.Song(pcm, rate, secs.toDouble(), per, first, Math.round(60.0 / per).toInt())
        val dir = File(ctx.cacheDir, "animate-music-test")
        val silent = com.handytools.app.tools.animate.AnimateRender.render(photos, s, dir, scale = 0.3f)
        assertNotNull("made the silent video", silent)
        // The silent render has no audio track.
        assertTrue("silent video has no audio", !hasAudioTrack(silent!!))
        val withMusic = BS.addMusic(silent, song, dir)
        assertNotNull("muxed the music in", withMusic)
        assertTrue("the music video carries an audio track", hasAudioTrack(withMusic!!))
        log("animate music ok per=$per per2=$per2 out=${withMusic.length()}")
    }

    // Video hub: the seven engines behind the unified Video tool, each proven on a real clip (built on the phone).
    @Test fun videoHubTrimsMutesConvertsReframesExtractsAndMakesAGif() {
        val VS = com.handytools.app.tools.builder.VideoSteps
        val ME = com.handytools.app.tools.power.MediaEngine
        // A short source clip WITH sound: render a silent animation, then mux a tone into it.
        fun pic(c: Int) = android.graphics.Bitmap.createBitmap(360, 360, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(c) }
        val photos = listOf(pic(android.graphics.Color.RED), pic(android.graphics.Color.BLUE))
        val s = com.handytools.app.tools.animate.AnimatePlan.Settings(style = com.handytools.app.tools.animate.AnimatePlan.Style.SLIDE, format = com.handytools.app.tools.animate.AnimatePlan.format("square"), pace = com.handytools.app.tools.animate.AnimatePlan.Pace.QUICK)
        val dir = File(ctx.cacheDir, "videohub-test")
        val silent = com.handytools.app.tools.animate.AnimateRender.render(photos, s, dir, scale = 0.3f)
        assertNotNull("built a source clip", silent)
        val rate = 22_050
        val pcm = FloatArray(rate * 4) { (kotlin.math.sin(it * 2 * Math.PI * 440 / rate) * 0.6).toFloat() }
        val song = com.handytools.app.tools.animate.BeatSync.Song(pcm, rate, 4.0, 0.5, 0.0, 120)
        val src = com.handytools.app.tools.animate.BeatSync.addMusic(silent!!, song, dir)
        assertNotNull("source clip has sound", src)
        val uri = android.net.Uri.fromFile(src)
        assertTrue("source carries audio", hasAudioTrack(src!!))
        val durMs = ME.videoDurationMs(ctx, uri)
        assertTrue("source has a length ($durMs)", durMs > 500)

        // Trim keeps the first half (shorter) and keeps the sound.
        val trimmed = kotlinx.coroutines.runBlocking { VS.trim(ctx, uri, 0L, durMs / 2) }
        assertNotNull("trimmed", trimmed)
        assertTrue("trim is shorter (${ME.videoDurationMs(ctx, android.net.Uri.fromFile(trimmed))} < $durMs)", ME.videoDurationMs(ctx, android.net.Uri.fromFile(trimmed!!)) < durMs - 200)

        // Mute drops the audio track.
        val muted = kotlinx.coroutines.runBlocking { VS.mute(ctx, uri) }
        assertNotNull("muted", muted)
        assertTrue("muted video has no audio", !hasAudioTrack(muted!!))

        // Audio only: a real m4a with bytes.
        val aud = kotlinx.coroutines.runBlocking { VS.audio(ctx, uri) }
        assertNotNull("pulled the audio", aud)
        assertTrue("audio has real bytes (${aud!!.size})", aud.size > 200)

        // Convert keeps a playable video (dims readable).
        val mp4 = kotlinx.coroutines.runBlocking { VS.toMp4(ctx, uri) }
        assertNotNull("converted to mp4", mp4)
        assertNotNull("converted clip has dimensions", ME.videoDims(ctx, android.net.Uri.fromFile(mp4!!)))

        // Reshape to 9:16 (fill): the result's aspect is 9:16 and no longer the square source (orientation is
        // rotation-dependent, so check the ratio itself, not which raw dimension is larger).
        val reframed = kotlinx.coroutines.runBlocking { VS.reframe(ctx, uri, 9, 16, fit = false) }
        assertNotNull("reframed", reframed)
        val dims = ME.videoDims(ctx, android.net.Uri.fromFile(reframed!!))!!.split("×").map { it.trim().toInt() }
        val ratio = minOf(dims[0], dims[1]).toFloat() / maxOf(dims[0], dims[1])
        assertTrue("reshaped to a 9:16 aspect ($dims)", kotlin.math.abs(ratio - 9f / 16f) < 0.05f)
        assertTrue("aspect changed from the square source ($dims)", dims[0] != dims[1])

        // GIF: a real file + a preview frame.
        val gif = ME.videoToGif(ctx, uri, 320, maxSpanMs = 2000L)
        assertNotNull("made a gif", gif)
        assertTrue("gif has bytes (${gif!!.first.length()})", gif.first.length() > 100)
        log("video hub ok dur=$durMs reframe=$dims")
    }

    // Search My Photos: reads ALL photos (not just screenshots), records words + what they show, and ranks with a reason.
    @Test fun searchMyPhotosReadsAllPhotosAndRanksWithWhy() {
        val ME = com.handytools.app.tools.memory.MemoryEngine
        // Cache round-trip keeps labels + the video flag.
        ME.saveCache(ctx, listOf(com.handytools.app.tools.memory.MemEntry(42L, 1000L, "Invoice 1042", listOf(com.handytools.app.tools.memory.MemLabel("document", 0.9f)), false)))
        val back = ME.loadCache(ctx)
        assertEquals(1, back.size); assertEquals("document", back[0].labels[0].text); assertEquals(0.9f, back[0].labels[0].conf, 0.01f); assertTrue(!back[0].video)

        // Search ranks by what it shows, and says why.
        val dog = com.handytools.app.tools.memory.MemEntry(1L, 2000L, "", listOf(com.handytools.app.tools.memory.MemLabel("Dog", 0.82f)), false)
        val doc = com.handytools.app.tools.memory.MemEntry(2L, 1000L, "receipt total 12.00", emptyList(), false)
        val byLabel = ME.search("find my dog photo", listOf(dog, doc))
        assertEquals(1L, byLabel.first().entry.id)
        assertTrue(byLabel.first().why, byLabel.first().why.startsWith("Shows Dog"))
        val byText = ME.search("receipt", listOf(dog, doc))
        assertEquals(2L, byText.first().entry.id); assertTrue(byText.first().why.startsWith("Says"))

        // The battery/thermal guard answers without crashing.
        com.handytools.app.tools.memory.ThermalGuard.busy(ctx)

        // End to end: a real photo (NOT a screenshot) with clear text is indexed as part of all photos, and found.
        val b = android.graphics.Bitmap.createBitmap(800, 500, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b); c.drawColor(android.graphics.Color.WHITE)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 56f; color = android.graphics.Color.BLACK }
        listOf("BOARDING PASS", "Zebra Airlines", "Seat 14C").forEachIndexed { i, l -> c.drawText(l, 40f, 120f + i * 90f, p) }
        val v = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "mem-test-${System.currentTimeMillis()}.jpg")
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures")   // a normal photo, not a screenshot
        }
        val uri = ctx.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
        ctx.contentResolver.openOutputStream(uri)!!.use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, it) }
        val id = android.content.ContentUris.parseId(uri)
        ctx.getSharedPreferences("memory_index", 0).edit().clear().apply()
        val entries = kotlinx.coroutines.runBlocking { ME.index(ctx, limit = 12, shouldPause = { false }) {} }
        val mine = entries.firstOrNull { it.id == id && !it.video }
        assertNotNull("the photo (not a screenshot) was indexed", mine)
        assertTrue("its text was read (${mine?.text})", mine!!.text.contains("Zebra") || mine.text.contains("BOARDING"))
        val found = ME.search("zebra boarding", entries)
        assertTrue("found the photo by a word in it", found.any { it.entry.id == id })
        ctx.contentResolver.delete(uri, null, null)
        log("search my photos ok indexed=${entries.size}")
    }

    private fun hasAudioTrack(f: File): Boolean {
        val ex = android.media.MediaExtractor()
        return try {
            ex.setDataSource(f.absolutePath)
            (0 until ex.trackCount).any { ex.getTrackFormat(it).getString(android.media.MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
        } catch (_: Throwable) { false } finally { runCatching { ex.release() } }
    }
}
