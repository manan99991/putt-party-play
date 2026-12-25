package com.handytools.app

import android.graphics.Color
import android.graphics.PointF
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.accident.AccidentDraft
import com.handytools.app.tools.accident.AccidentKit
import com.handytools.app.tools.bin.AppBin
import com.handytools.app.tools.business.PriceList
import com.handytools.app.tools.business.PriceListStore
import com.handytools.app.tools.business.PriceSheet
import com.handytools.app.tools.fixit.FixIt
import com.handytools.app.tools.fixit.FixKept
import com.handytools.app.tools.pdf.PdfCore
import com.handytools.app.tools.subfinder.PayEvery
import com.handytools.app.tools.subfinder.SubFinder
import com.handytools.app.tools.subfinder.SubStore
import com.handytools.app.tools.terms.TermsExplainer
import com.handytools.app.tools.terms.TermsLetter
import com.handytools.app.tools.thinking.ThinkBrain
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * Group B on the phone (the iPhone's WowLifeTests), judged on the finished files: the accident report with every car, the damage
 * and the sketch; the price list PDF with its groups and the spreadsheet through a real file; subscriptions kept and recoverable;
 * fixes kept; the terms' letter to the right address; Think it through's answers from the same engine the page uses.
 */
@RunWith(AndroidJUnit4::class)
class WowLifeOnDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("WOWLIFE", "WOWLIFE|$s")
    private fun text(f: File): String { PDFBoxResourceLoader.init(ctx); return PDDocument.load(f).use { PDFTextStripper().getText(it) } }
    private fun pages(f: File): Int { PDFBoxResourceLoader.init(ctx); return PDDocument.load(f).use { it.numberOfPages } }

    @Test fun theReportHasEveryCarTheDamageAndTheSketch() {
        val sketch = AccidentKit.sketch(listOf(listOf(PointF(10f, 200f), PointF(290f, 200f))), listOf(AccidentKit.Car(80f, 120f, 45f, "Me"), AccidentKit.Car(200f, 260f, 0f, "Other")), 300, 400)
        val r = AccidentKit.Report(other = AccidentKit.Driver(name = "John Sample", damage = setOf(AccidentKit.Spot.FRONT_LEFT, AccidentKit.Spot.FRONT)),
            others = listOf(AccidentKit.Driver(name = "Mia Third", plate = "XY12345")), mine = AccidentKit.Driver(damage = setOf(AccidentKit.Spot.BACK)), sketch = sketch)
        val out = File(ctx.cacheDir, "wow-accident.pdf")
        val made = AccidentKit.write(r, out, { it }); assertNotNull("a report", made)
        assertEquals("facts, then the sketch on its own page", 2, pages(out))
        val t = text(out); for (w in listOf("John Sample", "Mia Third", "XY12345", "Front left", "Back", "Sketch")) assertTrue("$w in:\n$t", t.contains(w))
        // The road and the blue car are really on the sketch's page.
        val page = PdfCore.render(out, 1, 612)!!; var blue = 0; var black = 0
        for (y in 0 until page.height) for (x in 0 until page.width) { val c = page.getPixel(x, y); if (Color.blue(c) > 180 && Color.red(c) < 90) blue++; if (Color.red(c) < 60 && Color.green(c) < 60 && Color.blue(c) < 60) black++ }
        assertTrue("blue car: $blue", blue > 500); assertTrue("the road: $black", black > 100)
        // Kept as it stands: every car, the damage and the drawing.
        val dir = File(ctx.cacheDir, "wow-draft").also { it.deleteRecursively() }
        val draft = AccidentDraft(dir); draft.save(r, emptyList()); val back = draft.load()!!.first
        assertEquals(r.others, back.others); assertNotNull(back.sketch); assertEquals(setOf(AccidentKit.Spot.BACK), back.mine.damage); assertEquals(r.other.damage, back.other.damage)
        val mine = File(ctx.cacheDir, "wow-mine").also { it.deleteRecursively() }
        assertNull("the damage belongs to one accident", AccidentDraft.myDetails(mine, r.other)?.damage); assertEquals("John Sample", AccidentDraft.myDetails(mine)?.name)
        log("accident|pages=${pages(out)}|blue=$blue|black=$black")
    }

    @Test fun thePriceListShowsItsGroupsAndTheSpreadsheetComesBack() {
        val was = PriceListStore.load(ctx)
        try {
            val items = listOf(PriceList.Item("a", "Tap", 120.0, group = "Repairs"), PriceList.Item("b", "Visit", 65.0), PriceList.Item("c", "Boiler", 300.0, group = "Repairs"))
            val f = PriceListStore.pdf(ctx, items, "Ana", "")!!; val t = text(f)
            val order = listOf("Visit", "Repairs", "Tap", "Boiler").map { t.indexOf(it) }; assertTrue("$order in $t", order.all { it >= 0 } && order == order.sorted())
            // Out to a real file and back in, the way Excel would hand it over.
            val csv = File(ctx.cacheDir, "wow-prices.csv").also { it.writeText("\uFEFF" + PriceSheet.csv(items + PriceList.Item("d", "Logo, \"big\"", 1120.5, "each"))) }
            val r = PriceSheet.read(csv.readText()); assertEquals(0, r.left); assertEquals(listOf("Tap", "Visit", "Boiler", "Logo, \"big\""), r.items.map { it.name }); assertEquals(listOf(120.0, 65.0, 300.0, 1120.5), r.items.map { it.price })
            val joined = PriceListStore.join(items, listOf(PriceList.Item("x", "tap", 130.0), PriceList.Item("y", "Gutter", 90.0, group = "Outside")))
            assertEquals(listOf(130.0, 65.0, 300.0, 90.0), joined.map { it.price }); assertEquals("Repairs", joined[0].group)
            PriceListStore.save(ctx, joined); assertEquals(joined.map { it.group }, PriceListStore.load(ctx).map { it.group })
            log("pricelist|pdf=${f.length()}|csv=${csv.length()}")
        } finally { PriceListStore.save(ctx, was) }
    }

    @Test fun subscriptionsAreKeptAndADeletedOneComesBack() {
        val f = SubStore.file(ctx); val was = f.takeIf { it.exists() }?.readText(); f.delete()
        try {
            SubStore.put(ctx, SubFinder.Sub("Piano lessons", 60.0, false, null, 1, null, false, every = PayEvery.QUARTERLY, currency = "EUR", byHand = true))
            SubStore.take(ctx, listOf(SubFinder.Sub("Spotify", 9.99, false, LocalDate.of(2026, 11, 1), 1, null, true)))
            SubStore.take(ctx, listOf(SubFinder.Sub("Spotify", 11.99, false, LocalDate.of(2026, 12, 1), 1, null, true)))
            val again = SubStore.subs(ctx)!!
            assertEquals(setOf("Piano lessons", "Spotify"), again.map { it.name }.toSet()); assertEquals(9.99, again.first { it.name == "Spotify" }.was!!, 0.001)
            assertEquals(240.0, again.first { it.name == "Piano lessons" }.perYear, 0.001); assertEquals("EUR", again.first { it.name == "Piano lessons" }.currency)
            val piano = again.first { it.name == "Piano lessons" }; SubStore.remove(ctx, piano)
            assertFalse(SubStore.subs(ctx)!!.any { it.name == "Piano lessons" })
            val e = AppBin.all(ctx).first { it.kind == "subscription" && it.title == "Piano lessons" }; assertTrue("put back", AppBin.restore(ctx, e))
            assertEquals(PayEvery.QUARTERLY, SubStore.subs(ctx)!!.first { it.name == "Piano lessons" }.every)
            log("subs|kept=${SubStore.subs(ctx)!!.size}")
        } finally { if (was != null) f.writeText(was) else f.delete() }
    }

    @Test fun theStepsOfAFixAreKept() {
        val f = File(ctx.cacheDir, "wow-fixes.json").also { it.delete() }
        val a = FixIt.answer("stain-wine")!!; val k = FixKept(f); k.open(a); k.tick(a, 0); k.tick(a, 2); k.tick(a, 0)
        val again = FixKept(f); assertEquals(setOf(2), again.item(a)?.done); again.fixed(a); assertEquals(true, FixKept(f).item(a)?.fixed)
        again.open(a); assertEquals("the next time it starts afresh", emptySet<Int>(), again.item(a)?.done)
        val code = FixIt.codes("Whirlpool F8 E1").second.single().answer; k.open(code); assertEquals(code.id, FixKept(f).items.first().answer.id)
    }

    @Test fun theRightLetterToTheRightAddress() {
        val terms = "Acme Streaming LLC Terms. Your subscription renews automatically each month until you cancel. You must cancel at least 5 days before the next billing date by writing to billing@acmestream.com. Any dispute is decided by binding arbitration. You may opt out of arbitration within 30 days by emailing legal@acmestream.com. We may share your information with third-party partners for advertising. Fees are non-refundable. We keep viewing history for 18 months."
        val flags = TermsExplainer.flags(terms); assertEquals(listOf(TermsLetter.OPT_OUT, TermsLetter.CANCEL, TermsLetter.DELETE), TermsLetter.fitting(flags)); assertEquals(emptyList<TermsLetter>(), TermsLetter.fitting(emptyList()))
        val l = TermsLetter.OPT_OUT.text(TermsExplainer.company(terms), "Ana Reyes", "ana@home.net", flags.first { it.id == "optout" }.quote, LocalDate.of(2026, 12, 24))
        for (w in listOf("December 24, 2026", "Acme Streaming LLC", "Ana Reyes", "ana@home.net", "opt out of the arbitration agreement", "within 30 days")) assertTrue("$w in:\n$l", l.contains(w))
        assertEquals("legal@acmestream.com", TermsLetter.OPT_OUT.address(terms)); assertEquals("billing@acmestream.com", TermsLetter.CANCEL.address(terms)); assertNull(TermsLetter.CANCEL.address("Write to us."))
        val u = TermsLetter.OPT_OUT.mail(l, "legal@acmestream.com"); assertEquals("mailto", u.scheme); assertTrue(u.toString().startsWith("mailto:legal@acmestream.com?"))
        assertEquals(l, android.net.Uri.parse("http://x/?" + u.toString().substringAfter('?')).getQueryParameter("body"))
    }

    @Test fun thinkItThroughAnswersWhatIsAsked() {
        assertTrue(ThinkBrain.builtIn("How many days until Christmas?").headline.matches(Regex("\\d+ days?|That's today")))
        val loan = ThinkBrain.builtIn("What is the payment on a \$20,000 loan at 6% for 5 years?"); assertTrue(loan.headline, loan.headline.contains("386.66"))
        val note = ThinkBrain.builtIn("Help me write an apology to my sister"); assertEquals(listOf("Short", "Warm", "Firm"), note.variants.map { it.label })
        val prep = ThinkBrain.builtIn("getting ready for a job interview"); assertTrue(prep.sections.flatMap { it.bullets }.any { it.contains("CV") } && prep.steps.isNotEmpty())
        val buy = ThinkBrain.builtIn("Should I lease for \$300 a month or buy it for \$15,000 if I keep it 5 years?"); assertEquals(ThinkBrain.Kind.DECISION, buy.kind); assertTrue(buy.recommendation.isNotEmpty())
    }
}
