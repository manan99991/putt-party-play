package com.handytools.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.builder.Block
import com.handytools.app.tools.builder.Chain
import com.handytools.app.tools.builder.ChainRunner
import com.handytools.app.tools.builder.Outcome
import com.handytools.app.tools.builder.Payload
import com.handytools.app.tools.builder.Step
import com.handytools.app.tools.cards.CardReader
import com.handytools.app.tools.cards.cardsIn
import com.handytools.app.tools.pdf.PdfConvert
import com.handytools.app.tools.pdf.PdfSecure
import com.handytools.app.tools.scancsv.DataGrab
import com.handytools.app.tools.scancsv.photoText
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** A tool built from steps gives the same file as Tenzy's own tool for that job: the finished files are compared, not the screens (24 Dec: a table's prices stood under Qty). */
@RunWith(AndroidJUnit4::class)
class StepsLikeToolsOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx get() = inst.targetContext
    private fun log(s: String) = android.util.Log.i("NEWWORK", "NEWWORK|same|$s")
    private fun asset(n: String): Bitmap = inst.context.assets.open(n).use { BitmapFactory.decodeStream(it) }
    private fun run(steps: List<Step>, given: Payload): Payload = runBlocking { ChainRunner.run(Chain("t", "t", steps), given) }.let { (it as? Outcome.Done)?.value ?: throw AssertionError("stopped: ${(it as Outcome.Stopped).why}") }
    private fun file(p: Payload) = (p as Payload.Doc).bytes

    private val head = listOf("Order", "Customer", "City", "Qty", "Amount")
    private val orders = listOf(listOf("1041", "Maria Gonzalez-Hernandez", "Aurora", "3", "\$1,204.50"), listOf("1042", "Lee & Sons", "Joliet", "12", "\$88.00"), listOf("1043", "A. Okonkwo", "Naperville", "1", "\$15.99"),
        listOf("1044", "Wrzesniewski Plumbing", "Chicago", "40", "\$3,310.00"), listOf("1045", "Bright Kids Daycare", "Lisle", "7", "\$245.75"), listOf("1046", "J. Smith", "Aurora", "2", "\$60.00"))
    /** The screenshot that went wrong, drawn again: the phone's clock, the page's name, five columns, and two quantities of one figure. */
    private fun screenshot(): Bitmap = Bitmap.createBitmap(1080, 1100, Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 28f }; c.drawText("9:41", 42f, 52f, p); p.textSize = 40f; p.isFakeBoldText = true; c.drawText("Orders - November", 42f, 120f, p)
        val x = listOf(30f, 170f, 600f, 811f, 900f); p.textSize = 28f; head.forEachIndexed { i, s -> c.drawText(s, x[i], 247f, p) }; p.isFakeBoldText = false
        orders.forEachIndexed { r, row -> row.forEachIndexed { i, s -> c.drawText(s, x[i], 357f + 110 * r, p) } } }

    private fun cells(l: String): List<String> { val out = arrayListOf(""); var q = false; for (c in l) if (c == '"') q = !q else if (c == ',' && !q) out += "" else out[out.size - 1] += c.toString(); return out }

    @Test fun aTableIsTheSameSheetEitherWay() {
        val shot = screenshot(); val own = DataGrab.tableCSV(DataGrab.tableRows(photoText(shot)).first); log("table, own tool: " + own.replace("\n", " / "))
        val ready = com.handytools.app.tools.builder.ChainTemplates.all.first { it.id == "table-to-sheet" }.steps; val built = String(file(run(ready, Payload.Pic(shot)))); log("table, steps: " + built.replace("\n", " / "))
        assertEquals("the same file", own, built)
        val rows = built.lines().map { l -> cells(l) }
        assertEquals("the clock is no heading", head, rows.first()); assertEquals(6, rows.size - 1)
        rows.drop(1).forEachIndexed { i, r -> assertEquals("price of ${orders[i][0]}", orders[i][4], r.last()); assertFalse("a price under Qty: $r", r[3].contains("$") || r[3].contains(".")); assertTrue("its own quantity or a blank: $r", r[3] == orders[i][3] || r[3].isEmpty()) }
        // A photo of printed paper too.
        val paper = asset("tools-a/table.jpg"); assertEquals(DataGrab.tableCSV(DataGrab.tableRows(photoText(paper)).first), String(file(run(ready, Payload.Pic(paper)))))
    }
    @Test fun aTableInAPdfIsTheSameSheetEitherWay() {
        val f = File(ctx.cacheDir, "table.pdf"); val d = android.graphics.pdf.PdfDocument(); val g = d.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(1080, 1100, 1).create()); g.canvas.drawBitmap(screenshot(), 0f, 0f, null); d.finishPage(g); f.outputStream().use { d.writeTo(it) }; d.close()
        val own = DataGrab.tableCSV(DataGrab.tableRows(DataGrab.tabs(runBlocking { PdfConvert.tables(f, listOf(0)) })).first); val built = String(file(run(listOf(Step(Block.PDF_TEXT), Step(Block.MAKE_TABLE)), Payload.Doc(f.readBytes(), "pdf")))); log("pdf table: " + built.replace("\n", " / "))
        assertEquals(own, built); assertTrue(built, built.contains("\$3,310.00") && built.lines().size == 7)
    }
    @Test fun everyNumberOnACardComesAlong() {
        for (n in listOf("tools-a/card1.jpg", "tools-b/businesscard.jpg")) { val b = asset(n); val own = com.handytools.app.tools.power.CaptureClassifier.contact(runBlocking { cardsIn(com.handytools.app.tools.receipts.ReceiptRows.readable(b)) }.first().second)
            val made = String(file(run(listOf(Step(Block.READ_TEXT), Step(Block.BUSINESS_CARD)), Payload.Pic(b)))); log("$n: " + made.replace("\r\n", " / ")); assertEquals(CardReader.vcard(own).trim(), made.trim()) }
        val two = "Maria Lopez\nSales Manager\nBrightwave Solar\n(630) 555-0188\n(312) 555-0142\nmaria@brightwave.example\noffice@brightwave.example"
        val made = String(file(run(listOf(Step(Block.BUSINESS_CARD)), Payload.Words(two)))); for (s in listOf("555-0188", "555-0142", "maria@", "office@")) assertTrue("$s is missing: $made", s in made)
    }
    @Test fun whatALockShouldStopIsStopped() {
        val f = File(ctx.cacheDir, "plain.pdf"); val d = android.graphics.pdf.PdfDocument(); val g = d.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(612, 792, 1).create()); g.canvas.drawText("Rental agreement", 72f, 100f, Paint().apply { textSize = 26f }); d.finishPage(g); f.outputStream().use { d.writeTo(it) }; d.close()
        fun lock(vararg s: Pair<String, String>) = File(ctx.cacheDir, "locked.pdf").also { it.writeBytes(file(run(listOf(Step(Block.PDF_LOCK, mapOf(*s))), Payload.Doc(f.readBytes(), "pdf")))) }
        PdfSecure.check(ctx, lock("password" to "sesame7"), "sesame7", "")!!.let { assertFalse(it.opensWithoutPassword); assertTrue(it.passwordOpens) }
        PdfSecure.check(ctx, lock("open" to "0", "nocopy" to "1", "password" to ""), "", "")!!.let { assertTrue("it still opens", it.opensWithoutPassword); assertFalse("copying is blocked", it.copyingAllowed); assertTrue(it.printingAllowed) }
        PdfSecure.check(ctx, lock("open" to "0", "noprint" to "1", "password" to "", "mark" to "DRAFT"), "", "DRAFT")!!.let { assertFalse("printing is blocked", it.printingAllowed); assertTrue("the mark is on it", it.watermarkFound) }
    }
    /** A page with typed words and a scanned one: both are read, as PDF to text does. */
    @Test fun aScannedPageBetweenTypedOnesIsRead() {
        val f = File(ctx.cacheDir, "mixed.pdf"); val d = android.graphics.pdf.PdfDocument(); val p = Paint().apply { textSize = 26f }
        for (i in 1..2) { val g = d.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(612, 792, i).create()); if (i == 1) g.canvas.drawText("The first page has typed words on it", 72f, 100f, p)
            else g.canvas.drawBitmap(Bitmap.createBitmap(1224, 600, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).apply { drawColor(Color.WHITE); drawText("Garden shed delivery on Monday", 80f, 200f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 52f }) } }, null, android.graphics.Rect(0, 0, 612, 300), null); d.finishPage(g) }
        f.outputStream().use { d.writeTo(it) }; d.close()
        val said = (run(listOf(Step(Block.PDF_TEXT)), Payload.Doc(f.readBytes(), "pdf")) as Payload.Words).text; assertTrue(said, said.contains("typed words") && said.contains("Garden shed"))
    }
    /** The event step's own file, line by line: what it's called, the day, the hours and the place; from a poster's photo and from typed words, and the same as Copy a table's event. */
    @Test fun anEventHasItsNameDayHoursAndPlace() {
        val lines = listOf("Harvest Concert", "Saturday, March 13, 2027", "7:30 PM - 9:00 PM", "Riverside Hall, 120 Main Street"); val typed = lines.joinToString("\n")
        val poster = Bitmap.createBitmap(1200, 1000, Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); c.drawColor(Color.WHITE); lines.forEachIndexed { i, s -> c.drawText(s, 90f, 180f + 190 * i, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = if (i == 0) 96f else 60f }) } }
        val utc = java.text.SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        fun at(h: Int, m: Int) = utc.format(java.util.GregorianCalendar(2027, 2, 13, h, m).time)
        for ((from, made) in listOf("words" to run(listOf(Step(Block.CALENDAR_EVENT)), Payload.Words(typed)), "photo" to run(listOf(Step(Block.READ_TEXT), Step(Block.CALENDAR_EVENT)), Payload.Pic(poster)))) {
            val f = made as Payload.Doc; val t = String(f.bytes); log("event from $from: " + t.replace(Regex("\r?\n"), " / ")); assertEquals("ics", f.ext); fun field(k: String) = t.lines().map { it.trim() }.first { it.startsWith("$k:") }.substringAfter(":").replace("\\,", ",")
            assertEquals("name, from $from", "Harvest Concert", field("SUMMARY")); assertEquals("starts, from $from", at(19, 30), field("DTSTART")); assertEquals("ends, from $from", at(21, 0), field("DTEND")); assertEquals("place, from $from", "Riverside Hall, 120 Main Street", field("LOCATION"))
        }
        val own = com.handytools.app.tools.power.CaptureClassifier.asEvent(photoText(poster)); assertEquals("Harvest Concert", own.event); assertEquals(at(19, 30), utc.format(java.util.Date(own.startMs!!)))
        // One hour said, no end: it still has the right day and hour.
        val one = String(file(run(listOf(Step(Block.CALENDAR_EVENT)), Payload.Words("Dentist appointment\nTuesday, April 6, 2027 at 3:15 PM\nLake Street Dental Clinic")))); log("event, one time: " + one.replace("\n", " / ")); assertTrue(one, "DTSTART:" + utc.format(java.util.GregorianCalendar(2027, 3, 6, 15, 15).time) in one)
    }
    /** A named speed is the speed it plays at: 1.5 times faster is two thirds as long. Its sound comes with it. */
    @Test fun aVideoPlaysAtTheSpeedThatWasNamed() {
        val f = File(ctx.cacheDir, "speed.mp4"); inst.context.assets.open("tools-a/located.mp4").use { i -> f.outputStream().use { i.copyTo(it) } }
        fun look(u: android.net.Uri, k: Int): String? = android.media.MediaMetadataRetriever().run { try { setDataSource(ctx, u); extractMetadata(k) } finally { release() } }
        fun long(u: android.net.Uri): Long { return (look(u, android.media.MediaMetadataRetriever.METADATA_KEY_DURATION) ?: "0").toLong() }
        val was = long(android.net.Uri.fromFile(f))
        assertTrue("$was", was > 1_000)
        for ((ask, x) in listOf("speed my video up 1.5 times" to 1.5, "make my video 3 times faster" to 3.0, "play my video at 0.75 speed" to 0.75, "make my video 3 times slower" to 1 / 3.0)) {
            val plan = com.handytools.app.tools.builder.Describe.read(ask) as com.handytools.app.tools.builder.Describe.Said.Plan; assertEquals(ask, emptyList<String>(), plan.not)
            val made = run(plan.chain.steps, Payload.Clip(android.net.Uri.fromFile(f))) as Payload.Clip; val now = long(made.uri); val sound = look(made.uri, android.media.MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
            log("$ask: $was ms became $now ms, sound: $sound, picture: ${look(made.uri, android.media.MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)}")
            assertEquals("$ask: $was to $now", was / x, now.toDouble(), was / x * 0.12 + 80); assertEquals("with its sound", "yes", sound); assertTrue("it has pictures", android.media.MediaMetadataRetriever().run { try { setDataSource(ctx, made.uri); getFrameAtTime(now * 700) != null } finally { release() } }) }
    }
    /** The same printed table photographed straight, one degree and two degrees crooked: the same seven rows each time, by Copy a table and by the steps. Its missing price stays missing. */
    @Test fun aCrookedTableIsReadStraight() {
        val truth = listOf("Item,Supplier,Units,Price,Total", "Oak plank,\"Hartley, Moss & Co\",4,18.50,74.00", "Screws 40mm,Fixit,200,0.06,12.00", "Door hinge,Fixit,6,,31.20", "Varnish,Peel Paints,2,24.99,49.98", "Sandpaper,\"Hartley, Moss & Co\",15,0.80,12.00", "Glue,Peel Paints,1,7.35,7.35").joinToString("\n")
        val ready = com.handytools.app.tools.builder.ChainTemplates.all.first { it.id == "table-to-sheet" }.steps; val wrong = ArrayList<String>()
        for (n in listOf("materials-straight.jpg", "materials-one-degree.jpg", "materials.jpg")) { val b = asset("tools-a/$n"); val words = photoText(b); val own = DataGrab.tableCSV(DataGrab.tableRows(words).first); val built = String(file(run(ready, Payload.Pic(b))))
            log("$n: " + own.replace("\n", " / ")); if (DataGrab.detect(words) != DataGrab.Kind.TABLE) wrong += "$n opens as ${DataGrab.detect(words)}"; if (own != truth) wrong += "$n: $own"; if (built != own) wrong += "$n, steps: $built" }
        assertEquals(emptyList<String>(), wrong)
    }
    /** One to five degrees crooked, either way: the same rows, nothing doubled, or the cells that can't be trusted are named with the sheet. */
    @Test fun upToFiveDegreesCrookedIsTheSameTable() {
        val straight = asset("tools-a/materials-straight.jpg"); val truth = DataGrab.tableRows(photoText(straight)).first; val wrong = ArrayList<String>(); val steps = com.handytools.app.tools.builder.ChainTemplates.all.first { it.id == "table-to-sheet" }.steps
        for (d in listOf(-5f, -4f, -3f, -2f, -1f, 1f, 2f, 3f, 4f, 5f)) {
            val m = android.graphics.Matrix().apply { postRotate(d) }; val turned = Bitmap.createBitmap(straight, 0, 0, straight.width, straight.height, m, true); val b = Bitmap.createBitmap(turned.width, turned.height, Bitmap.Config.ARGB_8888); Canvas(b).apply { drawColor(Color.rgb(235, 233, 228)); drawBitmap(turned, 0f, 0f, null) }
            val rows = DataGrab.tableRows(photoText(b)).first; val off = if (rows.size != truth.size) listOf("${rows.size} rows") else truth.indices.flatMap { r -> truth[r].indices.filter { c -> rows[r].getOrNull(c) != truth[r][c] }.map { c -> "$r,$c '${rows[r].getOrNull(c)}'" } }
            val out = runBlocking { ChainRunner.report(Chain("t", "t", steps), Payload.Pic(b)) }; log("table at $d degrees: ${if (off.isEmpty()) "the same" else off.toString()}; said with it: ${out.caution}")
            if (rows.size != truth.size || off.size > 2 || off.isNotEmpty() && out.caution == null) wrong += "$d: $off, ${out.caution}" }
        assertEquals(emptyList<String>(), wrong)
    }
}
