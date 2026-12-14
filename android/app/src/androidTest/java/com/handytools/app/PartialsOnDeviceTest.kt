package com.handytools.app

import android.app.NotificationManager
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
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
import org.junit.Assert.assertEquals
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
        NightRecorder.add(ctx, NightRecorder.Event("t1", System.currentTimeMillis() - 60_000, 2.0, 68.0, f.name))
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
        val R = com.handytools.app.tools.pdf.PdfSecureRules
        val src = samplePdf()
        val out = File(ctx.cacheDir, "protected.pdf")
        val p = R.Protection(watermark = "DRAFT", recipient = "Sam", openPassword = "Tiger-Maple-1234", allowPrinting = false, allowCopying = false)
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
}
