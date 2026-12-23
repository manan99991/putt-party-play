package com.handytools.app.tools

import com.handytools.app.tools.builder.Block
import com.handytools.app.tools.builder.ChainPlanner
import com.handytools.app.tools.builder.Kind
import com.handytools.app.tools.power.FileSniff
import com.handytools.app.tools.power.ManyPlan
import com.handytools.app.tools.power.PileKind
import com.handytools.app.tools.receipts.ReceiptExtras
import com.handytools.app.tools.receipts.ReceiptRows
import com.handytools.app.tools.receipts.ReceiptRules
import com.handytools.app.ui.ALL_TOOLS
import com.handytools.app.ui.several
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every picker takes several, every tool that does is on the several-files page, and the job for what they are leads. */
class PickersTest {
    private val roots = listOf("src/main/java", "src/health/java", "src/nohealth/java").map(::File)
    private val sources = roots.filter { it.exists() }.flatMap { r -> r.walkTopDown().filter { it.extension == "kt" }.toList() }
    private val single = Regex("rememberLauncherForActivityResult\\(\\s*(?:androidx\\.activity\\.result\\.contract\\.)?ActivityResultContracts\\.(GetContent|OpenDocument|PickVisualMedia)\\(")

    @Test fun aPickerForOneThingSaysWhy() {
        assertTrue("the app's own code is here to read", sources.size > 200)
        val bare = sources.flatMap { f -> val lines = f.readLines(); lines.indices.filter { single.containsMatchIn(lines[it]) && !lines[it - 1].trim().startsWith("// One only: ") }.map { "${f.name}:${it + 1}" } }
        assertEquals("a picker that takes one thing: use rememberLinePhotos / rememberLineFiles (or the Many ones), or write \"// One only: <why>\" above it", emptyList<String>(), bare)
    }

    /** Pages whose pickers aren't a tool of their own: the ways in, and lists that aren't about photos, clips, sounds or PDFs. */
    private val notTools = setOf("builder", "home", "fileviewer", "contacts", "have", "fileoptions", "fileone", "sharetool", "fileopen", "fileopenall", "autoruns", "settings")

    @Test fun everyToolThatTakesSeveralSaysSoAndIsOffered() {
        val main = File("src/main/java/com/handytools/app/MainActivity.kt").readText()
        val pages = Regex("composable\\(\"([a-z0-9]+)\"\\) \\{ (?:[a-z.A-Z]*\\.)?([A-Z][A-Za-z]+)\\(").findAll(main).associate { it.groupValues[1] to it.groupValues[2] }
        assertTrue(pages.size > 80)
        val where = HashMap<String, String>()
        sources.forEach { f -> val t = f.readText(); Regex("fun ([A-Z][A-Za-z]+)\\(").findAll(t).forEach { m -> where.putIfAbsent(m.groupValues[1], t) } }
        val picks = Regex("remember(Line|Many)(Photos|Files)\\(|PdfPicker\\(|SoundPickCard\\(|rememberSoundPicker\\(|ClipPicker")
        val silent = pages.filter { (route, page) -> route !in notTools && where[page]?.let { picks.containsMatchIn(it) } == true && ALL_TOOLS.firstOrNull { it.route == route }?.let { it.several == null } == true }.keys
        assertEquals("tools with a picker that don't say how they take several (ui/Several.kt)", emptySet<String>(), silent)
        for (t in ALL_TOOLS) for (k in t.several?.let { it.together + it.inTurn }.orEmpty())
            assertTrue("${t.route} isn't offered for several ${k.name}", ManyPlan.tools(k).any { it.route == t.route })
        for (k in listOf(Kind.IMAGE, Kind.VIDEO, Kind.AUDIO, Kind.PDF)) {
            val all = ManyPlan.jobs(k, "en") + ManyPlan.tools(k)
            assertEquals("nothing twice for $k", all.size, all.map { it.title }.toSet().size)
            assertTrue(all.all { it.id == "receipts" || it.chain != null || it.route != null })
            ManyPlan.jobs(k, "en").mapNotNull { it.chain }.filter { it.steps.isNotEmpty() }.forEach { assertNull(it.name, it.problem(k)) }
        }
    }

    @Test fun whatMostOfThemAreLeads() {
        val r = PileKind.RECEIPT; val o = PileKind.OTHER
        assertEquals(r, ManyPlan.lead(listOf(r, r, r, r), 4)); assertEquals(r, ManyPlan.lead(listOf(r, r, o), 4))
        assertNull("one receipt among holiday photos isn't a pile of receipts", ManyPlan.lead(listOf(r, o, o, o), 4))
        assertNull(ManyPlan.lead(listOf(o, o), 2)); assertNull(ManyPlan.lead(emptyList(), 4))
        assertEquals(PileKind.PRIVATE, ManyPlan.kindOf("PASSPORT  No 123", receipt = false, card = false))
        assertEquals(PileKind.PRIVATE, ManyPlan.kindOf("4111 1111 1111 1111", receipt = false, card = false))
        assertEquals(PileKind.PAGE, ManyPlan.kindOf("word ".repeat(60), receipt = false, card = false))
        assertEquals(PileKind.OTHER, ManyPlan.kindOf("EXIT", receipt = false, card = false))
    }

    @Test fun nothingShowsThroughADialog() {
        val bare = sources.filter { it.name != "SolidDialog.kt" }.flatMap { f -> f.readLines().withIndex().filter { !it.value.trimStart().startsWith("*") && !it.value.trimStart().startsWith("//") && Regex("(?<![A-Za-z.])Dialog\\(|window\\.Dialog\\(").containsMatchIn(it.value) }.map { "${f.name}:${it.index + 1}" } }
        assertEquals("use ui/SolidDialog.kt", emptyList<String>(), bare)
        val bars = sources.filter { it.name != "SolidDialog.kt" && it.readText().contains(Regex("LinearProgressIndicator\\(\\s*progress")) }.map { it.name }; assertEquals("use ThinBar", emptyList<String>(), bars)
    }
    @Test fun aSpreadsheetIsReadAsAPersonSeesIt() {
        val styles = "<styleSheet><numFmts><numFmt numFmtId=\"170\" formatCode=\"[$-409]d mmm yyyy\"/></numFmts><cellXfs count=\"3\"><xf numFmtId=\"0\"/><xf numFmtId=\"14\"/><xf numFmtId=\"170\"/></cellXfs></styleSheet>"
        val shared = "<sst><si><t>Rent &amp; bills</t></si><si><r><t>Two </t></r><r><t>parts</t></r></si></sst>"
        val sheet = "<sheetData><row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"C1\" t=\"s\"><v>1</v></c></row><row/><row r=\"3\"><c r=\"A3\"><v>0.30000000000000004</v></c><c r=\"B3\" s=\"1\"><v>46023</v></c><c r=\"C3\" s=\"2\"><v>46024.5</v></c><c r=\"D3\" t=\"b\"><v>1</v></c><c r=\"E3\" t=\"inlineStr\"><is><t>here</t></is></c></row></sheetData>"
        assertEquals(listOf(listOf("Rent & bills", "", "Two parts"), emptyList(), listOf("0.3", "2026-01-01", "2026-01-02", "TRUE", "here")), com.handytools.app.tools.power.SheetXml.rows(sheet, shared, styles))
    }

    @Test fun twoReceiptsInOnePhotoAreTwo() {
        fun slip(x: Int, y: Int, shop: String, day: String, total: String) = listOf(shop to x, "Date: $day" to x, "Milk" to x, "Subtotal" to x, "TOTAL" to x).mapIndexed { i, (t, l) -> ReceiptRows.Spot(t, l, y + i * 60, l + 200, y + i * 60 + 40) } +
            listOf(ReceiptRows.Spot("4.00", x + 400, y + 120, x + 480, y + 160), ReceiptRows.Spot(total, x + 400, y + 240, x + 480, y + 280))
        val one = slip(0, 0, "A SHOP", "2026-12-01", "4.20"); assertEquals("names and prices of one stay together", 1, ReceiptRows.apart(one).size)
        assertEquals(2, ReceiptRows.apart(one + slip(900, 10, "B SHOP", "2026-12-02", "5.10")).size)
        val under = one.map { it.copy(text = it.text.replace("TOTAL", "TOTAL 4.20")) }; val below = slip(0, 700, "B SHOP", "2026-12-02", "5.10").map { it.copy(text = it.text.replace("TOTAL", "TOTAL 5.10")) }
        assertEquals("one above the other", 2, ReceiptRows.apart(under + below).size)
        assertEquals("a card slip under its own receipt is the same one", 1, ReceiptRows.apart(under + slip(0, 700, "VISA", "2026-12-01", "4.20").map { it.copy(text = it.text.replace("TOTAL", "TOTAL 4.20")) }).size)
    }
    /** The iPhone's list for each kind (ToolHandoff.tools), under Android's names. */
    @Test fun oneFileGetsEveryToolForItsKind() {
        fun routes(k: Kind) = com.handytools.app.tools.power.ManyPlan.forOne(k).map { it.route }
        assertEquals(emptyList<String>(), listOf("pdfsign", "pdfform", "pdfannotate", "pdfredact", "pdfpages", "pdfconvert", "pdfsearchable", "pdfprotect", "fitit", "zipmaker") - routes(Kind.PDF).toSet())
        assertEquals(emptyList<String>(), listOf("scrubber", "fitit", "converter", "media", "sticker", "animate", "collage", "faceemoji", "comicstrip", "scenes", "meme", "menu", "cards", "identify", "vault", "docs") - routes(Kind.IMAGE).toSet())
        assertEquals(emptyList<String>(), listOf("meetingnotes", "audioclean", "audioedit", "audiocompress", "audiomix", "audiotags", "audioconvert", "zipmaker") - routes(Kind.AUDIO).toSet())
        assertEquals(emptyList<String>(), listOf("video", "post", "beatreel", "trailer", "funny", "fitit", "converter", "audiomix", "audioconvert", "ringtone", "audioclean", "audioedit", "audiocompress", "meetingnotes", "videofx", "gifmaker") - routes(Kind.VIDEO).toSet())
        assertEquals("pdfsign", routes(Kind.PDF).first()); assertEquals("video", routes(Kind.VIDEO).first())
        assertFalse("nothing private about a PDF called a photo", com.handytools.app.tools.power.ManyPlan.forOne(Kind.PDF).any { "photo" in it.title && it.route == "vault" })
    }
    @Test fun aTableFitsOrBecomesCards() {
        val narrow = listOf(listOf("Date", "Merchant", "Total"), listOf("2026-12-14", "HARBOUR CAFE", "8.93"))
        assertTrue(com.handytools.app.tools.power.tableFit(narrow, 320f)!!.sum() < 321f)
        val words = listOf(listOf("Name", "What it is"), listOf("Lamp", "A very long description of a lamp that goes on and on for quite a while"))
        assertTrue(com.handytools.app.tools.power.tableFit(words, 320f)!!.sum() < 321f)
        assertEquals("nine columns are cards", null, com.handytools.app.tools.power.tableFit(listOf(List(9) { "Heading $it" }, List(9) { "2026-12-1$it" }), 320f))
    }
    @Test fun resultsAreNamedForWhatTheyAre() {
        val m = com.handytools.app.tools.power.ManyPlan; val pdf = m.jobs(Kind.PDF).first { it.id == "joinpdfs" }.chain!!
        assertEquals("first and second", m.resultName(pdf, null, listOf("first.pdf", "second.pdf"), Kind.PDF)); assertEquals("Lease + 2", m.resultName(pdf, null, listOf("Lease.pdf", "b.pdf", "c.pdf"), Kind.PDF))
        assertEquals("Receipts {day}", m.resultName(m.ONE_PDF, com.handytools.app.tools.power.PileKind.RECEIPT, listOf("IMG_1.jpg", "IMG_2.jpg"), Kind.IMAGE))
        assertEquals("All in one PDF, in this order", pdf.line)
    }
    @Test fun openWithTakesFilesOnly() {
        val s = java.io.File("src/main/AndroidManifest.xml").readText(); val views = Regex("<intent-filter>.*?</intent-filter>", RegexOption.DOT_MATCHES_ALL).findAll(s).map { it.value }.filter { "action.VIEW" in it && "\"content\"" in it }.toList()
        assertTrue(views.isNotEmpty()); views.forEach { assertTrue("a tapped date or contact must not open Tenzy", "mimeType" in it && "\"*/*\"" !in it) }
    }
    @Test fun businessHasItsTools() { assertEquals(8, com.handytools.app.ui.HomeShelves.business.tools.size); assertEquals("Log an expense", com.handytools.app.ui.HomeShelves.titleOn("business", "receipts")) }

    @Test fun whatTheyWantHelpWithComesFirstOnHome() {
        val h = com.handytools.app.ui.HomeShelves; assertEquals(h.mostLoved.take(3), h.lovedFor(null))
        assertEquals(listOf("pdfsign", "pdfredact"), h.lovedFor("pdf").take(2).map { it.route }); assertEquals(3, h.lovedFor("pdf").size); assertEquals("Send an invoice", h.lovedFor("business").first().title)
    }
    @Test fun theBackgroundToolIsFoundFirst() {
        fun first(q: String) = com.handytools.app.ui.HomeSearch.find(q).take(3).mapNotNull { (it as? com.handytools.app.ui.HomeSearch.Hit.Tool)?.tool?.route }
        assertTrue(first("remove background").toString(), first("remove background").first() == "media"); assertTrue(first("fix blurry photo").toString(), "media" in first("fix blurry photo"))
    }
    @Test fun aNoughtInsideAWordIsAnO() { val f = com.handytools.app.tools.autoruns.PaperFinds; assertEquals("LAKESIDE BOOKS", f.letters("LAKESIDE B0OKS")); assertEquals("WALMART", f.letters("WA1MART")); assertEquals("CITY TOOLS", f.letters("C1TY TOOLS")); assertEquals("Fresh Basket", f.letters("Fre5h Basket")); assertEquals("Store 1905", f.letters("Store 1905")); assertEquals("7-Eleven 20", f.letters("7-Eleven 20")) }
    @Test fun theShopIsTheTopOfThePaper() {
        fun shop(t: String) = com.handytools.app.tools.power.CaptureClassifier.classify(t).merchant
        // As the reader gave it: names as one column first, the heading after them.
        val plain = "Bread\nCheese\nApples\nSubtotal\nTax\nTOTAL\nCORNER MARKET\n77 Oak Avenue\n12/19/2026 18:22\n3.20\n6.45\n4.10\n13.75\n0.41\n14.16"
        val rows = "CORNER MARKET\n77 Oak Avenue\n12/19/2026 18:22\nBread  3.20\nCheese  6.45\nApples  4.10\nSubtotal  13.75\nTax  0.41\nTOTAL  14.16"
        assertEquals("CORNER MARKET", shop(ReceiptRules.best(plain, rows))); assertEquals("Portillo's", shop("Portillo's\nHOT DOG  4.29\nFries  3.10\nTax  0.60\nTotal  7.99"))
        assertEquals("Best Buy", shop("Welcome to\nReceipt\nBest Buy\nUSB-C CABLE  12.99\nTax  1.10\nTotal  14.09"))
    }
    @Test fun aStatementAndAMenuAreNotReceipts() {
        assertTrue(ReceiptRules.notReceipt("First Bank\n12/01 Netflix 15.49\n12/03 Spotify 11.99\n12/04 Hulu 7.99\n12/09 Gym 25.00\nTotal 60.47"))
        assertTrue(ReceiptRules.notReceipt("LUNCH\nSoup 6.00\nSalad 9.50\nPasta 14.00\nFish 19.00\nCake 7.00"))
        // Prices as a column of their own, and things that begin like a month.
        assertFalse(ReceiptRules.notReceipt("GREEN GROCER\n2 Marmalade\n1 Decaf\n3 Mayonnaise\n1 Mars\n5.00\n5.00\n5.00\n5.00\n5.00\nTOTAL\n25.00"))
        assertFalse(ReceiptRules.notReceipt("CORNER MARKET\n12/19/2026\nBread 3.20\nCheese 6.45\nApples 4.10\nTax 0.41\nTOTAL 14.16"))
    }
    @Test fun theOtherColumns() {
        val t = "HARBOUR CAFE\nReceipt #A-10482\nTotal $8.93\nVISA **** 4417"
        assertEquals("USD", ReceiptExtras.currency(t)); assertEquals("Visa 4417", ReceiptExtras.payment(t)); assertEquals("A-10482", ReceiptExtras.number(t)); assertEquals("Meals", ReceiptExtras.category(t))
        assertEquals("Other", ReceiptExtras.category("Dinner drinks")); assertEquals("", ReceiptExtras.number("Date: 2026-12-04"))
    }

    @Test fun aFileIsWhatIsInIt() {
        fun h(vararg v: Any) = v.flatMap { if (it is String) it.map { c -> c.code.toByte() } else listOf((it as Int).toByte()) }.toByteArray()
        assertEquals("image/webp", FileSniff.mime(h("RIFF", 1, 2, 3, 4, "WEBPVP8 ")))
        assertEquals("image/avif", FileSniff.mime(h(0, 0, 0, 32, "ftypavif"))); assertEquals("image/avif", FileSniff.mime(h(0, 0, 0, 32, "ftypmif1", 0, 0, 0, 0, "mif1avif")))
        assertEquals("image/heic", FileSniff.mime(h(0, 0, 0, 32, "ftypheic"))); assertEquals("image/jpeg", FileSniff.mime(h(0xFF, 0xD8, 0xFF, 0xE0)))
        assertEquals("image/png", FileSniff.mime(h(0x89, "PNG"))); assertEquals("application/pdf", FileSniff.mime(h("%PDF-1.7")))
        assertEquals("audio/wav", FileSniff.mime(h("RIFF", 0, 0, 0, 0, "WAVE"))); assertNull(FileSniff.mime(h("hello there")))
        assertTrue(FileSniff.isMp4(h(0, 0, 0, 24, "ftypisom")))
    }

    @Test fun receiptsIntoExcelIsARowForEach() {
        val want = listOf(Block.READ_TEXT, Block.EXPENSE_ROW, Block.ADD_TO_LIST)
        for (s in listOf("read my receipts into Excel", "put these receipts in a spreadsheet", "receipts to an excel sheet")) assertEquals(s, want, ChainPlanner.plan(s)!!.steps.map { it.block })
    }

    /** The computer's own picture reader, which the Android build can't see by name. */
    private class Pic(private val p: Any) {
        private val at = p.javaClass.getMethod("getRGB", Int::class.java, Int::class.java)
        val width = p.javaClass.getMethod("getWidth").invoke(p) as Int; val height = p.javaClass.getMethod("getHeight").invoke(p) as Int
        fun getRGB(x: Int, y: Int): Int = at.invoke(p, x, y) as Int
    }
    private fun picture(f: File) = Pic(Class.forName("javax.imageio.ImageIO").getMethod("read", File::class.java).invoke(null, f)!!)

    /** The old mark was a white t with a star on blue. */
    @Test fun theIconIsTheNeonBolt() {
        val res = File("src/main/res"); val densities = listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")
        for (d in densities) {
            val dir = File(res, "mipmap-$d"); fun read(n: String) = picture(File(dir, "ic_launcher_$n.png"))
            val back = read("background"); val front = read("foreground"); val mono = read("monochrome")
            for (x in 0 until back.width step 3) for (y in 0 until back.height step 3) {
                val b = back.getRGB(x, y); val r = b shr 16 and 255; val g = b shr 8 and 255; val u = b and 255
                assertTrue("$d background is near-black and green at $x,$y", g >= u && g >= r && u < 60)
                val f = front.getRGB(x, y); if (f ushr 24 > 200) assertTrue("$d mark is yellow-lime at $x,$y", (f shr 8 and 255) > 180 && (f and 255) < 130)
            }
            val solid = (0 until mono.width).flatMap { x -> (0 until mono.height).map { y -> x to y } }.filter { (x, y) -> mono.getRGB(x, y) ushr 24 > 128 }
            val c = mono.width / 2.0; val far = solid.maxOf { (x, y) -> Math.hypot(x + .5 - c, y + .5 - c) }
            assertTrue("$d mark is inside the 66 dp safe circle", far <= mono.width * 33.0 / 108); assertTrue(solid.size > mono.width * mono.height / 40)
        }
        val store = picture(File("../fastlane/metadata/android/en-US/images/icon.png")); assertEquals(512, store.width)
        val corner = store.getRGB(8, 8); assertTrue("store icon isn't blue", (corner and 255) < 60)
        val fg = picture(File("../fastlane/metadata/android/en-US/images/featureGraphic.png")); assertEquals(1024 to 500, fg.width to fg.height)
        assertTrue("HandyTools" !in File(res, "values/strings.xml").readText())
    }
}
