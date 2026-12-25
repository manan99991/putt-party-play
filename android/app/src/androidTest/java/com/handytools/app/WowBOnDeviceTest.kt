package com.handytools.app

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.ask.AskText
import com.handytools.app.tools.audio.NoteLine
import com.handytools.app.tools.audio.SpokenTimes
import com.handytools.app.tools.pdf.PdfMarkup
import com.handytools.app.tools.pdf.PdfSecure
import com.handytools.app.tools.pdf.PdfSecureRules
import com.handytools.app.tools.planner.PlannerLogic
import com.handytools.app.tools.shield.ScamAnalyzer
import com.handytools.app.tools.shield.ScamTalk
import com.handytools.app.tools.sorted.BillMoney
import com.handytools.app.tools.sorted.BillRepeats
import com.handytools.app.tools.sorted.Letter
import com.handytools.app.tools.sorted.LetterStore
import com.handytools.app.tools.sorted.SortedEngine
import com.handytools.app.tools.untangle.DayPlan
import com.handytools.app.tools.untangle.PlanKept
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/** The iPhone's Group B upgrades (docs/WOW-B.md) on Android, judged on what each one finishes with: the answer, the list, the file read back. */
@RunWith(AndroidJUnit4::class)
class WowBOnDeviceTest {
    @get:org.junit.Rule val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private fun asset(path: String): File = File(ctx.cacheDir, "wowb-" + path.substringAfterLast('/')).also { f ->
        InstrumentationRegistry.getInstrumentation().context.assets.open(path).use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun log(s: String) = Log.i("WOWB", "WOWB|$s")
    private fun day(y: Int, m: Int, d: Int, h: Int = 9, min: Int = 0) = LocalDateTime.of(y, m, d, h, min)
    private fun parts(d: LocalDateTime?) = d?.let { listOf(it.year, it.monthValue, it.dayOfMonth, it.hour, it.minute) } ?: emptyList()

    // ---------------------------------------------------------------- Ask about it (notes, meetings)

    private val meeting = listOf("Welcome everyone, thanks for joining on such short notice.", "The budget for the launch is 40,000 dollars, not a cent more.", "Priya will book the venue by next Friday.",
        "I think the blue logo looks better than the green one.", "We decided to move the launch to March 12 because the printers are late.", "Tom is on holiday until Monday, so Sam covers support.",
        "Let's talk about lunch.", "The website still needs photos of the team.")

    @Test fun aQuestionIsAnsweredWithTheRightLineAndWhatIsntThereIsMissing() {
        for ((q, want) in listOf("How much money do we have?" to 1, "What's the budget?" to 1, "Who books the venue?" to 2, "When is the launch?" to 4, "Who covers support?" to 5, "Which logo looks better?" to 3, "Does the website need pictures?" to 7)) {
            val got = AskText.find(q, meeting); log("ask $q -> $got"); assertEquals(q, want, got.firstOrNull())
        }
        for (q in listOf("What is the wifi password?", "Who won the football match?", "How do I bake bread?", "When does the airport close?")) assertEquals(q, emptyList<Int>(), AskText.find(q, meeting))
    }

    // ---------------------------------------------------------------- Voice → Notes, Meeting Notes

    @Test fun everyLineKnowsWhenItWasSaidAndKeepsItWhenChanged() {
        val t = SpokenTimes(); val committed = mutableListOf<String>()
        t.saw("Call", 0, 2.0); t.saw("Call Anna", 0, 3.0); committed += "Call Anna today."; t.saw("", 1, 4.0)
        t.saw("Then", 1, 9.0); committed += "Then buy milk."; t.saw("", 2, 11.0); committed += "And bread."; t.saw("", 3, 12.0, exact = 11.4)
        val l = t.lines(committed)
        assertEquals(listOf(NoteLine(2.0, "Call Anna today."), NoteLine(9.0, "Then buy milk."), NoteLine(11.4, "And bread.")), l)
        assertEquals(1, NoteLine.playing(l, 10.0)); assertNull(NoteLine.playing(l, 1.0))

        val old = listOf(NoteLine(0.0, "We meet on friday at tree", "Sam"), NoteLine(8.0, "Bring the plans"), NoteLine(15.0, "Thanks everyone"))
        val new = NoteLine.rejoined(old, "We meet on Friday at three\nIn the big room\nBring the plans\n\nThanks everyone")
        assertEquals(listOf(0.0, 0.0, 8.0, 15.0), new.map { it.at }); assertEquals(listOf("Sam", "Sam", null, null), new.map { it.who })
        assertEquals("[0:00] Sam: We meet on Friday at three", NoteLine.script(listOf(new[0])))
        assertEquals(listOf(2), NoteLine.matching(new, "PLANS")); assertEquals(2, NoteLine.matching(new, "sam").size)

        // Turns split where the talking pauses more than 1.2 seconds; a name is put on the ones picked, never guessed.
        val words = listOf(Triple("Hello", 0.0, 0.4), Triple("all", 0.5, 0.8), Triple("Thanks", 2.5, 2.9), Triple("Sam", 3.0, 3.3))
        val turns = NoteLine.turns(words); assertEquals(listOf("Hello all", "Thanks Sam"), turns.map { it.text }); assertEquals(listOf(0.0, 2.5), turns.map { it.at })
        assertEquals(listOf(null, "Priya"), NoteLine.named(turns, setOf(1), "Priya").map { it.who })
    }

    @Test fun wordsReadFromAFileGetMomentsInOrderAndALongStretchIsCut() {
        val l = NoteLine.spread("Hello there. We start at nine! Bring the plans?", 30.0)
        assertEquals(listOf("Hello there.", "We start at nine!", "Bring the plans?"), l.map { it.text })
        assertEquals(0.0, l[0].at!!, 0.01); assertTrue(l.zipWithNext().all { (a, b) -> a.at!! < b.at!! }); assertTrue(l.last().at!! < 30.0)
        val long = NoteLine.spread((1..40).joinToString(" ") { "word$it" }, 20.0)
        assertEquals(listOf(18, 18, 4), long.map { it.text.split(" ").size })
        // Each line's moment is where it starts in the words, by letters: the words before it over all the words.
        val total = long.sumOf { it.text.length }.toDouble(); var before = 0
        assertEquals(long.map { l -> (Math.round(20.0 * before / total * 10) / 10.0).also { before += l.text.length } }, long.map { it.at })
        assertEquals(listOf(null), NoteLine.spread("No length here", 0.0).map { it.at })
    }

    /** A kept note: its sound, its timed lines and names come back after closing; the sound plays from a line at 2× and is sent as an .m4a. */
    @Test fun aKeptNoteKeepsItsSoundLinesAndNamesAndPlaysFromALine() {
        val src = asset("tools-b/nodate.m4a"); val ms = com.handytools.app.tools.power.VoiceAudio.durationMs(src); assertTrue("test sound has a length", ms > 1500)
        val lines = listOf(NoteLine(0.0, "Call Anna today."), NoteLine(ms / 2000.0, "Then buy milk.", "Sam"))
        val n = com.handytools.app.tools.power.VoiceNotes.add(ctx, src, "Call Anna today. Then buy milk.", ms, lines = lines)
        try {
            val back = com.handytools.app.tools.power.VoiceNotes.load(ctx).first { it.id == n.id }
            assertEquals(lines, back.lines); assertEquals("voice", back.kind); assertTrue(back.file.exists() && back.file.extension == "m4a")
            assertTrue(com.handytools.app.tools.power.VoiceNotes.of(ctx, "voice").any { it.id == n.id }); assertFalse(com.handytools.app.tools.power.VoiceNotes.of(ctx, "meeting").any { it.id == n.id })
            com.handytools.app.tools.power.VoiceNotes.put(ctx, back.copy(title = "Shopping", lines = NoteLine.named(back.lines, setOf(0), "Priya")))
            val again = com.handytools.app.tools.power.VoiceNotes.load(ctx).first { it.id == n.id }
            assertEquals("Shopping", again.title); assertEquals(listOf("Priya", "Sam"), again.lines.map { it.who })

            // Played from the second line at 2×: it starts there and runs about twice as fast.
            val p = com.handytools.app.tools.audio.LinePlayer(); val from = lines[1].at!!
            InstrumentationRegistry.getInstrumentation().runOnMainSync { p.load(again.file.absolutePath); p.pick(2f); p.play(from = from) }
            assertTrue(p.length > 1.0); assertTrue("starts at the line, not the top", p.now >= from - 0.05)
            // The emulator's sound takes a moment to start: the speed is measured over one second once it runs.
            Thread.sleep(500); InstrumentationRegistry.getInstrumentation().runOnMainSync { p.tick() }; val a = p.now
            Thread.sleep(1000); InstrumentationRegistry.getInstrumentation().runOnMainSync { p.tick() }; val moved = p.now - a
            log("played from $from at 2x: +$moved s in 1 s"); assertTrue("starts at the line, not the top: $a", a >= from - 0.05)
            assertTrue("plays faster than 1×: $moved", moved > 1.3)
            InstrumentationRegistry.getInstrumentation().runOnMainSync { p.jump(-10.0); p.tick() }; assertTrue(p.now < from)
            InstrumentationRegistry.getInstrumentation().runOnMainSync { p.close() }
        } finally { com.handytools.app.tools.power.VoiceNotes.load(ctx).firstOrNull { it.id == n.id }?.let { com.handytools.app.tools.power.VoiceNotes.delete(ctx, it) } }
        assertFalse(com.handytools.app.tools.power.VoiceNotes.load(ctx).any { it.id == n.id })
    }

    /** "Keep the sound with the words" off: the words stay, the recording goes to Recently deleted (never gone for good) and comes back when put back. */
    @Test fun withoutTheSoundTheRecordingIsInRecentlyDeleted() {
        val src = asset("tools-b/nodate.m4a"); val ms = com.handytools.app.tools.power.VoiceAudio.durationMs(src); val bytes = src.length()
        val n = com.handytools.app.tools.power.VoiceNotes.add(ctx, src, "Call Anna today.", ms, "Anna")
        val path = n.file.absolutePath
        try {
            com.handytools.app.tools.power.VoiceNotes.dropSound(ctx, n.id)
            assertFalse("not on the note any more", File(path).exists())
            val kept = com.handytools.app.tools.power.VoiceNotes.load(ctx).firstOrNull { it.id == n.id }
            assertNotNull("the words stay", kept); assertEquals("Call Anna today.", kept!!.transcript)
            val e = com.handytools.app.tools.bin.AppBin.all(ctx).firstOrNull { it.kind == "voiceSound" && it.title == "Anna" }
            assertNotNull("in Recently deleted", e)
            assertTrue(com.handytools.app.tools.bin.AppBin.restore(ctx, e!!))
            assertTrue("put back where it was", File(path).exists()); assertEquals(bytes, File(path).length())
            // A note with no words keeps its sound all the same.
            val quiet = com.handytools.app.tools.power.VoiceNotes.add(ctx, asset("tools-b/nodate.m4a"), "", ms, "Quiet")
            com.handytools.app.tools.power.VoiceNotes.dropSound(ctx, quiet.id); assertTrue(quiet.file.exists())
            com.handytools.app.tools.power.VoiceNotes.delete(ctx, quiet)
        } finally { com.handytools.app.tools.power.VoiceNotes.load(ctx).firstOrNull { it.id == n.id }?.let { com.handytools.app.tools.power.VoiceNotes.delete(ctx, it) } }
    }

    /** The note's page: tap a line to hear it, change the words (moments kept), and it's all there when the page is opened again. */
    @Test fun theNotePageChangesTheWordsAndKeepsThem() {
        val src = asset("tools-b/nodate.m4a"); val ms = com.handytools.app.tools.power.VoiceAudio.durationMs(src)
        val n = com.handytools.app.tools.power.VoiceNotes.add(ctx, src, "We meet on friday at tree.\nBring the plans.", ms, "Team", kind = "meeting",
            lines = listOf(NoteLine(0.0, "We meet on friday at tree.", "Sam"), NoteLine(1.0, "Bring the plans.")))
        try {
            var open by androidx.compose.runtime.mutableStateOf(true)
            rule.setContent { com.handytools.app.ui.HandyTheme { if (open) com.handytools.app.tools.audio.NotePageBody(n, { open = false }) } }
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("note-edit", true).fetchSemanticsNodes().isNotEmpty() }
            val bar = runCatching { rule.waitUntil(10_000) { rule.onAllNodesWithTag("note-play", true).fetchSemanticsNodes().isNotEmpty() } }.isSuccess
            if (!bar) {   // what the page shows and why the player didn't open, in the failure itself (CI keeps no logcat or pictures)
                val pic = runCatching { rule.onRoot().captureToImage().asAndroidBitmap().let { b -> File(ctx.getExternalFilesDir(null), "note-page-fail.png").also { f -> f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) } } } }.getOrNull()
                org.junit.Assert.fail("the play bar never showed; player: ready=${com.handytools.app.tools.audio.LinePlayer.last?.ready} why=${com.handytools.app.tools.audio.LinePlayer.last?.why} file=${n.file.exists()} picture=$pic\n" + rule.onRoot(true).printToString(30))
            }
            // A tap on the second line's time plays from that moment.
            rule.onNodeWithTag("line-play-1", true).performScrollTo().performClick(); rule.waitForIdle()
            val p = com.handytools.app.tools.audio.LinePlayer.last!!
            Thread.sleep(300); InstrumentationRegistry.getInstrumentation().runOnMainSync { p.tick() }
            assertTrue("playing after the line was tapped", p.playing); assertTrue("from the line's moment (1.0 s): ${p.now}", p.now >= 0.95 && p.now < 3.0)
            InstrumentationRegistry.getInstrumentation().runOnMainSync { p.pause() }
            rule.onNodeWithTag("note-edit", true).performScrollTo().performClick(); rule.waitForIdle()
            rule.onNodeWithTag("note-editor", true).performTextReplacement("We meet on Friday at three.\nBring the plans.")
            rule.onNodeWithTag("note-keep", true).performScrollTo().performClick(); rule.waitForIdle()
            rule.onNodeWithTag("note-done", true).performClick(); rule.waitForIdle()
            val kept = com.handytools.app.tools.power.VoiceNotes.load(ctx).first { it.id == n.id }
            assertEquals(listOf("We meet on Friday at three.", "Bring the plans."), kept.lines.map { it.text }); assertEquals(listOf(0.0, 1.0), kept.lines.map { it.at })
            assertEquals("Sam", kept.lines[0].who); assertEquals("meeting", kept.kind)
            assertTrue(com.handytools.app.tools.power.VoiceNotes.of(ctx, null).take(5).any { it.id == n.id })
        } finally { com.handytools.app.tools.power.VoiceNotes.load(ctx).firstOrNull { it.id == n.id }?.let { com.handytools.app.tools.power.VoiceNotes.delete(ctx, it) } }
    }

    /** A meeting from a video or any sound is kept in Past meetings with only its sound, as an .m4a, and its lines spread over it. */
    @Test fun aMeetingIsKeptWithItsSound() {
        val src = asset("files/sound.mp3"); val secs = com.handytools.app.tools.power.VoiceAudio.durationMs(src) / 1000.0
        val text = "Welcome everyone. The budget is forty thousand. Priya books the venue by Friday."
        val n = com.handytools.app.tools.audio.keepMeeting(ctx, android.net.Uri.fromFile(src), text, secs, "Launch meeting")
        assertNotNull(n); n!!
        try {
            assertEquals("meeting", n.kind); assertEquals("m4a", n.file.extension); assertTrue(n.file.length() > 500)
            val kept = com.handytools.app.tools.power.VoiceAudio.durationMs(n.file) / 1000.0; log("meeting sound $secs s -> kept $kept s")
            assertEquals(secs, kept, 0.6)
            assertEquals(3, n.lines.size); assertTrue(n.lines.zipWithNext().all { (a, b) -> a.at!! < b.at!! })
            assertTrue(com.handytools.app.tools.power.VoiceNotes.of(ctx, "meeting").any { it.id == n.id })
        } finally { com.handytools.app.tools.power.VoiceNotes.delete(ctx, n) }
    }

    // ---------------------------------------------------------------- Scam Check

    @Test fun severalScreenshotsReadAsOneTalk() {
        val a = listOf("Hi Mum", "I lost my phone", "This is my new number"); val b = listOf("I lost my phone", "This is my new number", "Can you send me $300 today?", "OK"); val c = listOf("OK", "Thank you")
        val all = ScamTalk.joined(listOf(a, b, c))
        assertEquals("Hi Mum\nI lost my phone\nThis is my new number\nCan you send me $300 today?\nOK\nOK\nThank you", all)
        assertEquals(ScamAnalyzer.Verdict.LIKELY_SCAM, ScamAnalyzer.analyze(all).verdict)
        assertNotEquals("alone the first picture says nothing", ScamAnalyzer.Verdict.LIKELY_SCAM, ScamAnalyzer.analyze(a[0]).verdict)
    }

    @Test fun addressesAndNumbersAreLookedAt() {
        fun bad(s: String, claims: Boolean = true, region: String = "US") = ScamTalk.senders(s, claims, region).map { it.bad }
        assertEquals(listOf(true), bad("Write to apple.support77@gmail.com")); assertEquals(listOf(false), bad("Lunch? anna@gmail.com", false))
        assertEquals(listOf(true), bad("no-reply@paypal-billing.com")); assertEquals(listOf(false), bad("service@paypal.com")); assertEquals(listOf(false), bad("auto@mail.amazon.com")); assertEquals(listOf(false), bad("info@mybakery.com"))
        assertEquals(listOf(true), bad("Call +1 876 555 0142")); assertEquals(listOf(true), bad("Call 1-900-555-0199")); assertEquals(listOf(false), bad("Call (312) 555-0142"))
        assertEquals(listOf(true), bad("Call +63 2 8123 4567")); assertEquals(listOf(false), bad("Call +63 2 8123 4567", false)); assertEquals(listOf(false), bad("Call +44 20 7946 0958", true, "GB"))
        assertEquals("amazon.co.uk", ScamTalk.owner("mail.amazon.co.uk"))
        val r = ScamAnalyzer.analyze("Your Apple ID is locked. Verify your account within 24 hours: write to apple.support77@gmail.com")
        log("apple: ${r.score} ${r.findings.map { it.title }}"); assertEquals(ScamAnalyzer.Verdict.LIKELY_SCAM, r.verdict)
        assertTrue(r.senders.any { it.bad && it.isEmail })
    }

    @Test fun afterAScamTheFirstStepsComeFirstInEveryLanguage() {
        val s = ScamTalk.after(listOf(ScamTalk.Already.LINK, ScamTalk.Already.CARD)); assertTrue(s[0], s[0].startsWith("Call the number on the back of your card"))
        assertEquals(emptyList<String>(), ScamTalk.after(emptyList()))
        val table = JSONObject(ctx.assets.open("translations.json").bufferedReader().readText())
        for (a in ScamTalk.Already.entries) for (line in ScamTalk.after(listOf(a)) + a.title) {
            val row = table.optJSONObject(line); assertNotNull("no translation: $line", row)
            for (lang in listOf("es", "fr", "de", "it", "pt", "hi", "ja", "zh")) assertTrue("$lang: $line", row!!.optString(lang).isNotBlank())
        }
    }

    // ---------------------------------------------------------------- Photo to Checklist

    @Test fun typedLinesGetTheirDayTimeAndRepeat() {
        val now = day(2026, 12, 23)    // a Wednesday
        val e = PlannerLogic.typed("Call the dentist Friday 3pm\nWater the plants every Sunday\n- Milk\nPay rent monthly\nGym every day at 7am\nPassport by Jan 15", "My list", now)
        assertEquals(listOf("Call the dentist Friday 3pm", "Water the plants every Sunday", "Milk", "Pay rent monthly", "Gym every day at 7am", "Passport by Jan 15"), e.map { it.text })
        assertEquals(listOf(2026, 12, 25, 15, 0), parts(e[0].due)); assertTrue(e[0].hasTime); assertEquals(true, e[0].reminds)
        assertEquals(listOf(2026, 12, 27, 0, 0), parts(e[1].due)); assertEquals(PlannerLogic.Repeats.WEEKLY, e[1].repeats); assertNull(e[2].due); assertNull(e[2].repeats)
        assertEquals(PlannerLogic.Repeats.MONTHLY, e[3].repeats); assertEquals(PlannerLogic.Repeats.DAILY, e[4].repeats); assertEquals(listOf(2026, 12, 24, 7, 0), parts(e[4].due))
        assertEquals(listOf(2027, 1, 15, 0, 0), parts(e[5].due))
    }

    @Test fun tickingARepeatMovesItOnAndTheOrderIsKept() {
        var rent = PlannerLogic.Entry(text = "Rent", list = "Home", due = day(2027, 1, 31, 8), hasTime = true, repeats = PlannerLogic.Repeats.MONTHLY)
        val milk = PlannerLogic.Entry(text = "Milk", list = "Home"); val bins = PlannerLogic.Entry(text = "Bins", list = "Home", due = day(2026, 12, 25), repeats = PlannerLogic.Repeats.WEEKDAYS)
        PlannerLogic.ticked(rent, day(2027, 1, 31)).let { (n, next) -> assertEquals(listOf(2027, 2, 28, 8, 0), parts(next)); assertFalse(n.done); rent = n }
        assertEquals("back on the 31st", listOf(2027, 3, 31, 8, 0), parts(PlannerLogic.ticked(rent, day(2027, 2, 28)).second))
        PlannerLogic.ticked(milk, day(2026, 12, 23)).let { (n, next) -> assertNull(next); assertTrue(n.done) }
        assertEquals("Friday goes on to Monday", listOf(2026, 12, 28, 9, 0), parts(PlannerLogic.ticked(bins, day(2026, 12, 25)).second))
        val all = listOf(rent, milk.copy(done = true), bins)
        assertEquals(listOf("Bins", "Rent", "Milk"), PlannerLogic.reorder(all, listOf(bins.id, rent.id, milk.id)).map { it.text })
        val w = PlannerLogic.words(PlannerLogic.reorder(all, listOf(bins.id, rent.id, milk.id)), "Home")
        assertTrue(w, w.startsWith("Home\n☐ Bins · ")); assertTrue(w, w.endsWith("☑ Milk"))
    }

    @Test fun onlyComingTimesRing() {
        val now = day(2026, 12, 23)
        fun e(d: LocalDateTime, r: Boolean? = true, done: Boolean = false) = PlannerLogic.Entry(text = "x", list = "l", done = done, due = d, hasTime = true, reminds = r)
        assertEquals(listOf(24, 25), PlannerLogic.ringing(listOf(e(day(2026, 12, 25)), e(day(2026, 12, 24)), e(day(2026, 12, 22)), e(day(2026, 12, 24), null), e(day(2026, 12, 24), done = true)), now).map { it.due!!.dayOfMonth })
        assertEquals(20, PlannerLogic.ringing((0 until 50).map { e(now.plusMinutes(it + 1L)) }, now).size)
    }

    // ---------------------------------------------------------------- Plan My Day

    @Test fun lengthsAreReadAndCanBeSet() {
        for ((s, m) in listOf("Study for 2 hours" to 120, "Write report 45 min" to 45, "Run 1h 30m" to 90, "Clean half an hour" to 30, "Read 1.5 hours" to 90, "Dentist at 3pm" to null,
            "Leave in 20 minutes" to null, "Buy 2 melons" to null, "Call mum an hour" to 60)) assertEquals(s, m, DayPlan.length(s))
        val start = day(2026, 12, 23, 9)
        var p = DayPlan.make("Write report 45 min\nStudy for 2 hours\nDentist at 3pm", energyOverride = DayPlan.Energy.NORMAL, start = start)
        val report = p.steps.first { it.title.contains("report") }; val study = p.steps.first { it.title.contains("Study") }
        assertEquals(45, report.minutes); assertEquals(120, study.minutes)
        p = DayPlan.setLength(p, report.id, 60)
        assertEquals(60, p.steps.first { it.id == report.id }.minutes)
        val flex = p.steps.filter { it.fixedAt == null }.sortedBy { it.start }
        log("plan: " + p.steps.joinToString { "${it.title}@${it.start.toLocalTime()}+${it.totalMinutes}" })
        assertEquals(start, flex[0].start); assertEquals(flex[0].totalMinutes.toLong(), Duration.between(flex[0].start, flex[1].start).toMinutes())
        val d = p.steps.first { it.fixedAt != null }
        assertEquals(Duration.between(flex.last().end, d.start).toMinutes().toInt(), DayPlan.free(d, p))
        val ev = DayPlan.events(p).sortedBy { it.second.first }; assertEquals(3, ev.size)
        for ((a, b) in ev.zip(ev.drop(1))) assertFalse(a.second.second.isAfter(b.second.first))
        assertEquals(10, DayPlan.nudge(5, true)); assertEquals(75, DayPlan.nudge(60, true)); assertEquals(60, DayPlan.nudge(75, false))
        assertEquals("never under 5 minutes", 5, DayPlan.setLength(p, report.id, 1).steps.first { it.id == report.id }.minutes)
    }

    /** Drag to order: a step moves the places it was dragged; one at its own time stays at that time. */
    @Test fun stepsAreDraggedIntoOrderAndAFixedOneStays() {
        val start = day(2026, 12, 23, 9)
        val p = DayPlan.make("Write report 45 min\nStudy for 2 hours\nEmails 20 min\nDentist at 3pm", energyOverride = DayPlan.Energy.NORMAL, start = start)
        val fixed = p.steps.first { it.fixedAt != null }
        fun order(q: DayPlan.Plan) = q.steps.filter { !it.isRest && it.fixedAt == null }.map { it.title }
        val first = p.steps.first { !it.isRest && it.fixedAt == null }
        val down = DayPlan.drag(p, first.id, 2, start); log("drag: ${order(p)} -> ${order(down)}")
        assertNotEquals(order(p).first(), order(down).first())
        assertEquals(order(p).toSet(), order(down).toSet())
        assertEquals(fixed.start, down.steps.first { it.id == fixed.id }.start)
        assertEquals("the fixed one can't be dragged", down, DayPlan.drag(down, fixed.id, -1, start))
        val up = DayPlan.drag(down, first.id, -2, start); assertEquals(order(p), order(up))
    }

    @Test fun thePlanIsThereAgainUntilItsOver() {
        val now = day(2026, 12, 23, 9)
        var p = DayPlan.make("Laundry\nEmails", start = now); p = DayPlan.markDone(p, p.steps[0].id, now)
        val kept = PlanKept.write("Laundry\nEmails", p)
        val (words, again) = PlanKept.read(kept, now.toLocalDate()); assertEquals("Laundry\nEmails", words); assertEquals(p, again)
        assertNull(PlanKept.read(kept, now.toLocalDate().plusDays(2)).second)
    }

    // ---------------------------------------------------------------- Receipts & Bills

    /** The letter's photo is kept with the bill as a PDF, opens as a picture, and goes with it to Recently deleted. */
    @Test fun theLettersPhotoIsKeptWithTheBill() {
        val photo = android.graphics.BitmapFactory.decodeFile(asset("receipts/us_thermal.jpg").absolutePath); assertNotNull(photo)
        val name = com.handytools.app.tools.sorted.LetterPages.keep(ctx, listOf(photo)); assertNotNull(name)
        val file = com.handytools.app.tools.sorted.LetterPages.file(ctx, name!!); assertTrue(file.length() > 1000)
        assertEquals("%PDF", file.readBytes().take(4).map { it.toInt().toChar() }.joinToString(""))
        val pic = com.handytools.app.tools.sorted.LetterPages.picture(ctx, name, 700); assertNotNull(pic)
        assertEquals(photo.height.toDouble() / photo.width, pic!!.height.toDouble() / pic.width, 0.02)
        val l = Letter(kind = "Bill", title = "City Water", amount = "$40.00", due = LocalDate.now().plusDays(9), page = name)
        LetterStore.save(ctx, l)
        assertEquals(name, LetterStore.load(ctx).first { it.id == l.id }.page)
        LetterStore.delete(ctx, l)
        assertFalse(LetterStore.load(ctx).any { it.id == l.id })
    }

    @Test fun moneyIsReadTheWayItsPrinted() {
        for ((t, s, v) in listOf(Triple("$84.20", "$", 84.2), Triple("1.234,56 €", "€", 1234.56), Triple("€ 1.234,56", "€", 1234.56), Triple("R$ 89,90", "R$", 89.9), Triple("CHF 1'250.00", "CHF", 1250.0),
            Triple("₹1,29,999", "₹", 129_999.0), Triple("1 299,99 €", "€", 1299.99), Triple("¥12,000", "¥", 12000.0), Triple("£45", "£", 45.0))) {
            val found = BillMoney.all("Total: $t by Friday"); assertEquals("$t: $found", 1, found.size)
            val m = BillMoney.split(found[0]); assertEquals(t, s, m?.first); assertEquals(t, v, m?.second ?: 0.0, 0.001)
        }
        assertTrue(BillMoney.all("Room 214, 12 March 2026, tel 630 555 0100").isEmpty())
        assertEquals("1.234,56 € + $100.00", BillMoney.total(listOf("$84.20", "$15.80", "1.234,56 €"))); assertEquals("€42", BillMoney.total(listOf("€40", "€2")))
        val de = SortedEngine.parse("Stadtwerke Köln\nRechnung Nr. 88123\nRechnungsbetrag: 1.234,56 €\nZahlbar bis 15.01.2027", LocalDate.of(2026, 12, 23))
        log("de: ${de.amount} ${de.due}"); assertEquals(1234.56, de.amount?.let { BillMoney.split(it)?.second } ?: 0.0, 0.001)
    }

    @Test fun aBillThatComesBackPutsTheNextOneInTheList() {
        val feb = BillRepeats.MONTHLY.next(LocalDate.of(2027, 1, 31), 31); assertEquals(LocalDate.of(2027, 2, 28), feb)
        assertEquals("the 31st comes back", LocalDate.of(2027, 3, 31), BillRepeats.MONTHLY.next(feb, 31))
        assertEquals(LocalDate.of(2029, 2, 28), BillRepeats.YEARLY.next(LocalDate.of(2028, 2, 29), 29)); assertEquals(LocalDate.of(2027, 1, 4), BillRepeats.WEEKLY.next(LocalDate.of(2026, 12, 28), 28))
        assertEquals(BillRepeats.MONTHLY, BillRepeats.rhythm("Your monthly statement")); assertEquals(BillRepeats.QUARTERLY, BillRepeats.rhythm("Billed quarterly")); assertNull(BillRepeats.rhythm("Your appointment on Monday"))

        // On the phone's own list: ticked, the next one is there; unticked by mistake, it goes again.
        val title = "WowB rent " + System.nanoTime(); val due = LocalDate.now().plusDays(3)
        LetterStore.save(ctx, Letter(kind = "Bill", title = title, amount = "$950", due = due, remindDays = 1, repeats = BillRepeats.MONTHLY))
        val first = LetterStore.load(ctx).first { it.title == title }
        LetterStore.toggleDone(ctx, first)
        var mine = LetterStore.load(ctx).filter { it.title == title }; assertEquals(2, mine.size)
        val next = mine.first { !it.done }; assertEquals("$950", next.amount); assertEquals(1, next.remindDays); assertEquals(BillRepeats.MONTHLY.next(due, due.dayOfMonth), next.due)
        LetterStore.toggleDone(ctx, mine.first { it.done })
        mine = LetterStore.load(ctx).filter { it.title == title }; assertEquals("ticked by mistake: the next one goes again", 1, mine.size); assertFalse(mine[0].done)
        mine.forEach { LetterStore.delete(ctx, it) }
    }

    // ---------------------------------------------------------------- Protect, Make Searchable (real files)

    private fun pdf(name: String, words: List<String>): File {
        val f = File(ctx.cacheDir, name)
        PDDocument().use { d ->
            for (w in words) { val p = PDPage(PDRectangle.LETTER); d.addPage(p)
                if (w.isNotEmpty()) PDPageContentStream(d, p).use { cs -> var y = 700f; for (line in w.chunked(60)) { cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, y); cs.showText(line); cs.endText(); y -= 18f } } }
            d.save(f)
        }
        return f
    }

    @Test fun severalPDFsGetTheSameLock() {
        PDFBoxResourceLoader.init(ctx)
        val broken = File(ctx.cacheDir, "wowb-broken.pdf").apply { writeText("no") }
        val p = PdfSecureRules.Protection(watermark = "", openPassword = "Maple-4827", allowPrinting = false)
        val out = PdfSecure.same(ctx, listOf("Lease" to pdf("wowb-lease.pdf", listOf("lease 1", "lease 2")), "Payslip" to pdf("wowb-pay.pdf", listOf("pay 1", "pay 2")), "Broken" to broken), p)
        assertEquals("a file that couldn't be protected must not look protected", listOf(false, false, true), out.map { it.second == null })
        for ((_, f) in out.take(2)) {
            try { PDDocument.load(f!!).close(); throw AssertionError("opened without a password") } catch (_: InvalidPasswordException) {}
            try { PDDocument.load(f, "maple-4827").close(); throw AssertionError("opened with the wrong case") } catch (_: InvalidPasswordException) {}
            PDDocument.load(f, "Maple-4827").use { d -> assertEquals(2, d.numberOfPages); assertFalse(d.currentAccessPermission.canPrint()) }
        }
    }

    @Test fun aTypedPageIsLeftAloneAndCounted() {
        PDFBoxResourceLoader.init(ctx)
        val typed = "The quarterly report shows revenue grew in every region this year and costs stayed flat. ".repeat(4)
        val src = pdf("wowb-typed.pdf", listOf(typed, "")); val out = File(ctx.cacheDir, "wowb-typed-out.pdf")
        var left = -1
        val added = runBlocking { PdfMarkup.searchable(ctx, src, out, every = false, left = { left = it }) { _, _ -> } }
        log("searchable added=$added left=$left"); assertNotNull(added)
        assertEquals("the typed page is left and counted", 1, left)
        PDDocument.load(out).use { d -> assertEquals(2, d.numberOfPages); assertTrue(PDFTextStripper().apply { startPage = 1; endPage = 1 }.getText(d).contains("quarterly report")) }
        assertEquals("the page text appears once", PDDocument.load(src).use { PDFTextStripper().getText(it).length }, PDDocument.load(out).use { PDFTextStripper().getText(it).length })
    }
}
