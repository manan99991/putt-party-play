package com.handytools.app.tools

import com.handytools.app.tools.ReadingOrder.Piece
import com.handytools.app.tools.audio.AudioMath
import com.handytools.app.tools.business.Mileage
import com.handytools.app.tools.comic.ComicStrip
import com.handytools.app.tools.invoice.invoiceLabelEnd
import com.handytools.app.tools.power.FileTranscriber
import com.handytools.app.tools.power.TranslateEngine
import com.handytools.app.tools.power.VoiceText
import com.handytools.app.tools.terms.TermsExplainer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

/** The rules behind what the second audit found (docs/ANDROID-AUDIT-B.md). */
class ToolsBTest {
    private fun p(t: String, x: Int, y: Int, w: Int = t.length * 16) = Piece(t, x.toFloat(), (x + w).toFloat(), y.toFloat(), 30f)

    @Test fun aLineInTwoPiecesIsOneLine() = assertEquals("Dear Resident,\nYour water bill of $84.20 is due on January 12, 2027.\nPay online or by mail before the due date to avoid\na $15 late fee.",
        ReadingOrder.read(listOf(p("Dear Resident,", 0, 0), p("Your water bill of", 0, 80), p("Pay online or by", 0, 130), p("a $15 late fee.", 0, 180), p("$84.20 is due on January 12, 2027.", 300, 78), p("mail before the due date to avoid", 270, 129))))
    @Test fun aNameStaysWithItsPrice() = assertEquals("11/22 NETFLIX.COM $15.49\n11/25 SPOTIFY USA $11.99",
        ReadingOrder.read(listOf(p("11/22 NETFLIX.COM", 0, 0), p("11/25 SPOTIFY USA", 0, 50), p("$15.49", 700, 1), p("$11.99", 700, 52))))
    @Test fun twoColumnsOfRunningTextStayTwo() {
        fun col(x: Int, w: String) = (0..4).map { p("$w line number $it goes on and on", x, it * 50) }
        val t = ReadingOrder.read(col(0, "Left") + col(900, "Right")).lines()
        assertTrue(t.take(5).all { it.startsWith("Left") } && t.drop(5).all { it.startsWith("Right") }); assertEquals(10, t.size)
    }

    @Test fun anEmailTheReaderToreApart() {
        for (s in listOf("priya@northwindlabs.example", "priya @northwindlabs.example", "priya@northwindlabs. example", "priya@ northwindlabs .example", "priya©northwindlabs.example")) assertEquals(s, listOf("priya@northwindlabs.example"), Emails.find("Priya Raman\n$s\n(630) 555-0173"))
        assertEquals(emptyList<String>(), Emails.find("Meet @ noon. Bring coffee.\n© 2026 Oak Street"))
        assertEquals("Mail jo.lee@site.co.uk", Emails.mended("Mail jo.lee@site.co.uk")); assertEquals("a@b.com", Emails.mended("a @b.com"))
    }

    private val day = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    @Test fun aFileWithNoDateHasNone() {
        assertNull(AudioMath.madeOn("19040101T000000.000Z")); assertNull(AudioMath.madeOn("19700101T000000.000Z")); assertNull(AudioMath.madeOn("yesterday")); assertNull(AudioMath.madeOn("20990101T000000", day.parse("2026-12-23")!!))
        assertEquals("2026-12-20", day.format(AudioMath.madeOn("20261220T101500.000Z", day.parse("2026-12-23")!!)!!))
    }
    @Test fun onlyLevelsThatMakeItSmaller() {
        assertFalse(AudioMath.Level.HIGH in AudioMath.levelsFor(422_000, 26.0)); assertTrue(AudioMath.Level.BALANCED in AudioMath.levelsFor(422_000, 26.0))
        assertEquals(listOf(AudioMath.Level.SMALLEST), AudioMath.levelsFor(40_000, 26.0)); assertEquals(4, AudioMath.levelsFor(0, 0.0).size); assertEquals(4, AudioMath.levelsFor(9_000_000, 26.0).size)
    }

    @Test fun thePriceCanGoUp() {
        fun ids(s: String) = TermsExplainer.flags(s).map { it.id }
        for (s in listOf("We can change prices at any time.", "We may increase the subscription fee with 30 days' notice.", "Prices may change without notice.", "Company reserves the right to adjust pricing.")) assertTrue(s, "price" in ids(s))
        assertEquals("one thing, said once", listOf("price"), ids("We may change our fees at any time.").filter { it == "price" || it == "fees" })
        assertFalse("price" in ids("You can change your address at any time. The price is $5."))
        val e = TermsExplainer.fallback(TermsExplainer.flags("By continuing to use the service you agree to binding arbitration and waive your right to a class action. Your subscription renews automatically each month at $14.99 unless you cancel at least 24 hours before renewal. We may share your data with advertising partners. We can change prices at any time."), false, null, null) { it }
        assertTrue(e.agreeing.toString(), "They can raise the price" in e.agreeing); assertTrue(e.forYou.toString(), e.forYou.any { it.startsWith("What you pay") })
    }

    private val lease = "RESIDENTIAL LEASE\nLandlord: Oak Street Properties LLC\nTenant: Jordan Avery\nRent: $1,850 per month, due on the 1st. Late fee: $75 after 5 days. This lease renews automatically for 12 months\nunless either party gives 60 days written notice. Any dispute goes to binding arbitration. Account number 4417 2210 9987 1123\nEmail jordan.avery@example.com\nPETS AND PARKING\nOne cat allowed. One parking space is included with the apartment. The tenant pays for electricity and gas. Smoking is not allowed anywhere in the building."
    @Test fun aPageIsSummedUpInSentences() {
        val s = VoiceText.sumUp(lease, 3); assertEquals(s.toString(), 3, s.size)
        assertTrue(s.toString(), s.none { it.contains("RESIDENTIAL") || it.startsWith("Landlord") || it.startsWith("Tenant:") || it.contains("PETS") })
        val all = VoiceText.sumUp(lease, 9); assertTrue("a sentence cut by the paper's edge is whole: $all", all.any { it.contains("12 months unless either party gives 60 days written notice") })
        assertEquals(listOf("Milk", "Eggs"), VoiceText.sumUp("Milk\nEggs", 3))
    }

    @Test fun whyThereAreNoWords() {
        assertNull(FileTranscriber.reason(0)); assertNull(FileTranscriber.reason(7)); assertNull(FileTranscriber.reason(6))
        assertTrue(FileTranscriber.reason(13)!!.contains("language")); assertTrue(FileTranscriber.reason(5)!!.contains("recording is fine"))
    }

    @Test fun aMenuIsLinesAndALetterIsParagraphs() {
        assertFalse(TranslateEngine.runsOn(listOf("Bruschetta al pomodoro € 7,50", "Prosciutto e melone € 11,00"))); assertFalse(TranslateEngine.runsOn(listOf("NO", "PARKING")))
        assertTrue(TranslateEngine.runsOn(listOf("Le informamos que su factura de agua vence", "el próximo mes y que puede pagarla por", "internet."))); assertFalse(TranslateEngine.runsOn(listOf("Una sola línea")))
    }

    @Test fun aNameStandsClearOfItsAmount() { assertEquals(400f, invoiceLabelEnd(400f, 500f, 60f), 0f); assertEquals(336f, invoiceLabelEnd(400f, 500f, 150f), 0f) }

    @Test fun milesAreWrittenPlainly() { assertEquals("42.5", com.handytools.app.tools.business.Mileage.plain(42.5)); assertEquals("12", com.handytools.app.tools.business.Mileage.plain(12.0)); assertEquals("100", com.handytools.app.tools.business.Mileage.plain(100.0)) }

    @Test fun aCropKeepsTheHead() {
        assertEquals("already in", 25f, ComicStrip.start(100f, 50f, 25f, 30f, 60f), 0f); assertEquals("moved up to the head", 5f, ComicStrip.start(100f, 50f, 25f, 5f, 40f), 0f)
        assertEquals("never past the edge", 50f, ComicStrip.start(100f, 50f, 80f, 70f, 95f), 0f); assertEquals("too big to fit: its middle", 20f, ComicStrip.start(100f, 50f, 0f, 5f, 85f), 0f)
    }

    // Kilometres and the person's own rate, as on the iPhone

    @Test fun kilometresAreKeptAsTyped() {
        val day = java.util.GregorianCalendar(2026, 2, 2, 12, 0).timeInMillis
        val t = Mileage.Trip("a", day, "Shop", "Client", "Visit", 12 / Mileage.PER_MILE, true, km = 12.0)
        assertEquals(24.0, t.distance(true), 0.0); assertEquals(14.9, t.distance(false), 0.0); assertEquals("12", t.typed(true)); assertEquals("7.5", t.typed(false))
        val own = Mileage.Rule(true, 0.4, "€"); assertEquals(9.6, Mileage.totals(listOf(t), java.util.Calendar.YEAR, day, own).estimate, 0.0)
        assertEquals("no rate, no estimate", 0.0, Mileage.totals(listOf(t), java.util.Calendar.YEAR, day, Mileage.Rule(true)).estimate, 0.0)
        assertTrue(Mileage.csv(listOf(t), own).startsWith("Date,From,To,Purpose,Why,Round trip,Kilometers,Rate (€/km),Estimate (€)\n2026-03-02,Shop,Client,Business,Visit,Yes,24.0,0.400,9.60"))
        assertTrue(Mileage.Rule.usual("DE")); assertFalse(Mileage.Rule.usual("US")); assertFalse(Mileage.Rule.usual("GB"))
        assertEquals(listOf(2026, 2024), Mileage.years(listOf(t.copy(date = java.util.GregorianCalendar(2024, 5, 1).timeInMillis)), day))
    }

    @Test fun aBassGuitarsLowEIsHeard() {
        val rate = 44100.0; val x = FloatArray(4096) { (0.4 * kotlin.math.sin(2 * Math.PI * 41.2 * it / rate) + 0.2 * kotlin.math.sin(4 * Math.PI * 41.2 * it / rate)).toFloat() }
        assertEquals(41.2, com.handytools.app.tools.audiolab.Pitch.detect(x, rate)!!.first, 0.5)
        assertEquals("the iPhone's thirteen", 13, com.handytools.app.tools.audiolab.TuneGuide.presets.size)
    }

    /** Bug 19: with no goods read, the sheet has no address, card number or "thank you" as things bought. */
    @Test fun aReceiptsSheetHasOnlyWhatWasBought() {
        val r = com.handytools.app.tools.power.CaptureClassifier.classify("GREENLEAF MARKET\n12 Oak Street\n12/20/2026 14:02\nMilk 2L 3.49\nBread 2.99\nSUBTOTAL 6.48\nTAX 0.52\nTOTAL 7.00\nVISA **** 4821\nTHANK YOU")
        val csv = com.handytools.app.tools.power.CaptureClassifier.csv(r); println("NEWWORK|receipt|" + csv.replace('\n', '/'))
        for (no in listOf("Oak Street", "VISA", "THANK YOU", "14:02")) assertFalse(csv, csv.contains(no))
        assertTrue(csv, csv.contains("7.00")); assertTrue(csv, csv.contains("Milk"))
        val none = com.handytools.app.tools.power.CaptureClassifier.csv(r.copy(items = emptyList())); assertFalse(none, none.contains("THANK YOU")); assertTrue(none, none.contains("Total,7.00"))
    }

    /** Bug 40, looked at rather than judged: what each search gives, printed. */
    @Test fun whatSearchGives() = listOf("remove background", "fix blurry photo", "remind me to call Mum at 6").forEach { q -> println("NEWWORK|search|$q|" + com.handytools.app.ui.HomeSearch.find(q).take(7).map { it.key }) }

    // A meeting's to-dos as reminders

    @Test fun aToDoIsRemindedOnItsDay() {
        val now = java.time.LocalDateTime.of(2026, 12, 23, 15, 0); val m = com.handytools.app.tools.audio.MeetingReminders      // a Wednesday
        assertEquals(java.time.LocalDateTime.of(2026, 12, 25, 9, 0), m.at("Friday", now)); assertEquals(java.time.LocalDateTime.of(2026, 12, 24, 9, 0), m.at("tomorrow", now))
        assertEquals("no day said: tomorrow morning", java.time.LocalDateTime.of(2026, 12, 24, 9, 0), m.at(null, now)); assertEquals("today at nine has gone", java.time.LocalDateTime.of(2026, 12, 24, 9, 0), m.at("today", now))
        val a = com.handytools.app.tools.audio.MeetingDigest.Action("send the budget", "Priya", "Friday")
        val r = m.of(listOf(a, a, a.copy(task = "book the room", owner = "Me")), now); assertEquals(listOf("Priya: send the budget", "book the room"), r.map { it.text }); assertTrue(r.all { it.once && it.route == "mystuff" })
    }

    /** How long is left is only said once there's something to work it out from. */
    @Test fun theDownloadsTimeIsHonest() {
        val c = com.handytools.app.tools.cutout.CutoutComing
        assertEquals("0:12 so far. Usually one to two minutes.", c.words(12_000, 0f, 0)); assertEquals("About 0:10 left", c.words(30_000, 0.5f, 10_000)); assertEquals("2:40 so far. Slower than usual; it carries on.", c.words(160_000, 0f, 0))
    }
}
