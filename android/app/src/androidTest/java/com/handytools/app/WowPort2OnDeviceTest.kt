package com.handytools.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.pdf.Mark
import com.handytools.app.tools.pdf.NRect
import com.handytools.app.tools.pdf.PageItem
import com.handytools.app.tools.pdf.PdfConvert
import com.handytools.app.tools.pdf.PdfMarkup
import com.handytools.app.tools.pdf.PdfPages
import com.handytools.app.tools.pdf.WordFile
import com.handytools.app.tools.pdf.WordRead
import com.handytools.app.tools.power.TranslateHistory
import com.handytools.app.tools.shots.ShotFinder
import com.handytools.app.tools.shots.ShotLook
import com.handytools.app.tools.zip.Zipper
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipFile

/** The iPhone's Group B upgrades on Android (24 Dec), proven on finished files: Zip, Organize Pages, Convert to Word, Annotate,
 *  Similar shots and Blurry, and Translate's kept translations. Each test opens what the tool made and checks what is in it. */
@RunWith(AndroidJUnit4::class)
class WowPort2OnDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("WOWPORT2", "WOWPORT2|$s")

    private fun pdf(name: String, pages: List<String>): File {
        PDFBoxResourceLoader.init(ctx)
        val f = File(ctx.cacheDir, name)
        PDDocument().use { d -> pages.forEach { t -> val p = PDPage(PDRectangle.LETTER); d.addPage(p)
            PDPageContentStream(d, p).use { cs -> cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 18f); cs.newLineAtOffset(72f, 680f); cs.showText(t); cs.endText() } }; d.save(f) }
        return f
    }
    private fun pageText(f: File, i: Int) = PDDocument.load(f).use { d -> PDFTextStripper().apply { startPage = i + 1; endPage = i + 1 }.getText(d).trim() }

    @Test fun zipKeepsFoldersAndTakesThePlaceOutWithoutMakingThePictureAgain() {
        val photo = File(ctx.cacheDir, "wow2-trip.jpg")
        Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).apply { for (y in 0 until 300) for (x in 0 until 400) setPixel(x, y, Color.rgb(x % 256, y % 256, (x * y) % 256)) }
            .let { b -> photo.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        ExifInterface(photo.path).apply { setLatLong(48.8584, 2.2945); saveAttributes() }
        assertTrue("the test photo says where it was taken", Zipper.hasPlace(photo))
        val note = File(ctx.cacheDir, "wow2-note.txt").apply { writeText("hello") }
        val items = listOf(Zipper.Item(Uri.fromFile(photo), "Trip/day 1/IMG_1.jpg", photo.length()), Zipper.Item(Uri.fromFile(note), "Trip/notes.txt", note.length()))
        val out = File(ctx.cacheDir, "wow2.zip"); val places = Zipper.Places()
        assertTrue(Zipper.zip(ctx, items, out, shrink = false, strip = true, places = places))
        assertEquals(1, places.removed); assertEquals(0, places.kept)
        ZipFile(out).use { z ->
            assertEquals(setOf("Trip/day 1/IMG_1.jpg", "Trip/notes.txt"), z.entries().toList().map { it.name }.toSet())
            val back = File(ctx.cacheDir, "wow2-back.jpg").apply { writeBytes(z.getInputStream(z.getEntry("Trip/day 1/IMG_1.jpg")).readBytes()) }
            assertNull("no place left in the zipped photo", ExifInterface(back.path).latLong)
            val a = android.graphics.BitmapFactory.decodeFile(photo.path); val b = android.graphics.BitmapFactory.decodeFile(back.path)
            assertTrue("the picture itself was not made again", a.sameAs(b))
            log("zip ok: ${out.length()} bytes, photo ${back.length()} vs ${photo.length()}")
        }
        // Several zips for email: every file in one of them.
        val big = (0 until 3).map { k -> File(ctx.cacheDir, "wow2-big$k.bin").apply { writeBytes(ByteArray(8_000_000) { (it * 31 + k).toByte() }) } }
        val parts = Zipper.zipParts(ctx, big.map { Zipper.Item(Uri.fromFile(it), it.name, it.length()) }, "Big", false, false)
        assertEquals(2, parts.size); assertEquals(3, parts.sumOf { p -> ZipFile(p).use { it.size() } })
    }

    @Test fun organizePagesTicksManyAddsBlankAndPhotoNumbersAndSplits() {
        val src = pdf("wow2-pages.pdf", listOf("Alpha page", "Bravo page", "Charlie page"))
        var items = PdfPages.start(3)
        items = PdfPages.moved(items, listOf(2), 0)                     // Charlie to the front
        items = PdfPages.copied(items, setOf(1))                       // Alpha twice
        items = PdfPages.turned(items, setOf(3))                       // Bravo turned
        val blank = PdfPages.blank(ctx, src, 0)!!
        val photo = File(ctx.cacheDir, "wow2-page-photo.jpg").apply { Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }.let { b -> outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } } }
        val pics = PdfPages.photos(ctx, listOf(Uri.fromFile(photo)))!!
        val sources = listOf(src, blank, pics); items = items + PageItem(1, 0) + PageItem(2, 0)
        val out = File(ctx.cacheDir, "wow2-pages-out.pdf")
        assertTrue(PdfPages.build(ctx, sources, items, out)); assertTrue(PdfPages.numbered(ctx, out, PdfPages.Numbers.OF_ALL))
        PDDocument.load(out).use { d -> assertEquals(6, d.numberOfPages); assertEquals(90, d.getPage(3).rotation) }
        // A turned page is read sideways, so its letters may come out broken over lines: compared without the breaks.
        val texts = (0 until 6).map { pageText(out, it) }; log("pages: $texts")
        val flat = texts.map { it.replace(Regex("\\s+"), "") }
        listOf("Charlie", "Alpha", "Alpha", "Bravo").forEachIndexed { i, w -> assertTrue("page ${i + 1} is $w: $texts", flat[i].contains("${w}page")) }
        texts.forEachIndexed { i, t -> assertTrue("page ${i + 1} is numbered: $texts", t.contains("${i + 1} / 6")) }
        assertEquals("the blank page has only its number: $texts", "5 / 6", texts[4])
        val split = PdfPages.split(ctx, sources, items, "Doc", 4)
        assertEquals(listOf("Doc – pages 1-4.pdf", "Doc – pages 5-6.pdf"), split.map { it.name }); assertEquals(listOf(4, 2), split.map { com.handytools.app.tools.pdf.PdfCore.pageCount(it) })
    }

    @Test fun convertMakesAWordDocumentAndOneLongPicture() {
        PDFBoxResourceLoader.init(ctx)
        val src = File(ctx.cacheDir, "wow2-word.pdf")
        PDDocument().use { d ->
            val p = PDPage(PDRectangle.LETTER); d.addPage(p)
            PDPageContentStream(d, p).use { cs ->
                fun line(t: String, f: PDType1Font, s: Float, x: Float, y: Float) { cs.beginText(); cs.setFont(f, s); cs.newLineAtOffset(x, y); cs.showText(t); cs.endText() }
                line("Quarterly Report", PDType1Font.HELVETICA_BOLD, 26f, 72f, 700f)
                line("Sales rose in every region this quarter and the new stores opened", PDType1Font.HELVETICA, 11f, 72f, 660f)
                line("on time, which helped the totals below.", PDType1Font.HELVETICA, 11f, 72f, 646f)
                listOf(listOf("Region", "Sales", "Change"), listOf("North", "120", "+4"), listOf("South", "98", "+2"), listOf("West", "77", "-1")).forEachIndexed { r, row ->
                    row.forEachIndexed { c, t -> line(t, PDType1Font.HELVETICA, 11f, 72f + c * 150f, 600f - r * 16f) } }
            }
            val p2 = PDPage(PDRectangle.LETTER); d.addPage(p2)
            PDPageContentStream(d, p2).use { cs -> cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 11f); cs.newLineAtOffset(72f, 700f); cs.showText("The second page has its own words."); cs.endText() }
            d.save(src)
        }
        val made = runBlocking { WordRead.make(ctx, src, null) }
        assertNotNull("a Word document was made", made)
        val back = WordFile.readBack(made!!.first); log("word: $back")
        assertEquals("$back", "Quarterly Report", back.first())
        assertTrue("the paragraph is one: $back", back.any { it.startsWith("Sales rose") && it.endsWith("totals below.") })
        assertTrue("$back", back.contains("North")); assertTrue("$back", back.contains("The second page has its own words."))
        val xml = java.util.zip.ZipInputStream(made.first.inputStream()).use { z -> generateSequence { z.nextEntry }.first { it.name == "word/document.xml" }; z.readBytes().toString(Charsets.UTF_8) }
        assertTrue("a heading", xml.contains("Heading1")); assertTrue("a table", xml.contains("<w:tbl>")); assertTrue("a page break", xml.contains("w:type=\"page\""))
        // Only the chosen page counts.
        val one = runBlocking { WordRead.make(ctx, src, listOf(1)) }!!
        assertFalse(WordFile.readBack(one.first).any { it.contains("Quarterly") })
        val long = PdfConvert.longPictures(ctx, src, "wow2", listOf(0, 1), 800, false)
        assertEquals(1, long.size)
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }; android.graphics.BitmapFactory.decodeFile(long[0].path, o)
        assertEquals(800, o.outWidth); assertTrue("both pages, one under the other", o.outHeight in 2000..2100)
    }

    @Test fun annotateWritesEveryKindOfMarkAndTheWordsStay() {
        val src = pdf("wow2-annot.pdf", listOf("Read this line carefully"))
        val out = File(ctx.cacheDir, "wow2-annot-out.pdf")
        val red = Color.RED
        val marks = listOf(Mark.Line(NRect(0.1f, 0.12f, 0.5f, 0.15f), false, 0.004f, red), Mark.Line(NRect(0.1f, 0.12f, 0.5f, 0.15f), true, 0.004f, red),
            Mark.Arrow(0.6f, 0.5f, 0.8f, 0.6f, 0.006f, red), Mark.Frame(NRect(0.2f, 0.7f, 0.6f, 0.85f), 0.006f, Color.BLUE), Mark.Words("Check the date", 0.1f, 0.4f, 0.03f, Color.BLACK))
        assertTrue(PdfMarkup.stamp(ctx, src, out, mapOf(0 to marks)))
        val t = pageText(out, 0); log("annot: $t")
        assertTrue("the page's own words are still words", t.contains("Read this line carefully"))
        assertTrue("typed words are real text", t.contains("Check the date"))
        val b = com.handytools.app.tools.pdf.PdfCore.render(out, 0, 612)!!
        fun near(x: Float, y: Float, c: (Int) -> Boolean): Boolean { for (dy in -4..4) for (dx in -4..4) if (c(b.getPixel((x * b.width).toInt() + dx, (y * b.height).toInt() + dy))) return true; return false }
        assertTrue("the box is drawn", near(0.4f, 0.7f) { Color.blue(it) > 180 && Color.red(it) < 80 })
        assertTrue("the arrow is drawn", near(0.7f, 0.55f) { Color.red(it) > 180 && Color.green(it) < 80 })
        assertTrue("the underline is drawn", near(0.3f, 0.15f) { Color.red(it) > 180 && Color.green(it) < 80 })
    }

    @Test fun similarAndBlurryOnRealPictures() {
        fun scene(dx: Int) = Bitmap.createBitmap(1024, 768, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).apply {
            drawColor(Color.rgb(200, 210, 230)); val p = Paint(Paint.ANTI_ALIAS_FLAG)
            for (k in 0 until 14) { p.color = Color.rgb(30 + k * 15, 90, 200 - k * 10); drawCircle(80f + k * 70f + dx, 200f + (k % 4) * 120f, 40f + k % 3 * 12, p) }
            p.color = Color.BLACK; p.strokeWidth = 6f; drawLine(0f + dx, 700f, 1024f, 600f, p) } }
        val sharp = scene(0); val moved = scene(18)
        val soft = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(sharp, 64, 48, true), 1024, 768, true)
        val (g, w, h) = ShotFinder.grey(sharp); val (gm, wm, hm) = ShotFinder.grey(moved); val (gs, ws, hs) = ShotFinder.grey(soft)
        val s1 = ShotLook.sharpness(g, w, h); val s2 = ShotLook.sharpness(gs, ws, hs); log("sharp $s1 soft $s2")
        assertFalse(ShotLook.isBlurry(s1)); assertTrue(ShotLook.isBlurry(s2))
        val alike = ShotLook.alike(ShotLook.small(g, w, h), ShotLook.small(gm, wm, hm)); log("alike $alike")
        assertTrue("a small move of the camera is the same shot", alike >= ShotLook.SIMILAR_OVER)
        val page = Bitmap.createBitmap(1000, 1300, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).apply { drawColor(Color.WHITE)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 44f }; for (k in 0 until 14) drawText("Total due on receipt line $k  12.50", 60f, 120f + k * 80f, p) } }
        assertTrue("a page of words is paper", ShotFinder.isPaper(page)); assertFalse("a scene is not", ShotFinder.isPaper(sharp))
    }

    @Test fun translateKeepsEarlierOnesAndADeleteCanBeUndone() {
        TranslateHistory.file(ctx).delete()
        TranslateHistory.add(ctx, "en", "es", "Where is the station?", "¿Dónde está la estación?")
        TranslateHistory.add(ctx, "en", "fr", "Thank you", "Merci")
        val all = TranslateHistory.all(ctx); assertEquals(listOf("Thank you", "Where is the station?"), all.map { it.text })
        TranslateHistory.toggle(ctx, all[1].id); assertEquals("Where is the station?", TranslateHistory.found(TranslateHistory.all(ctx), "").first().text)
        TranslateHistory.delete(ctx, TranslateHistory.all(ctx).first { it.text == "Thank you" })
        assertEquals(1, TranslateHistory.all(ctx).size)
        val kept = com.handytools.app.tools.bin.AppBin.all(ctx).first { it.kind == "translation" && it.title == "Thank you" }
        assertTrue(com.handytools.app.tools.bin.AppBin.restore(ctx, kept))
        assertTrue("put back from Recently deleted", TranslateHistory.all(ctx).any { it.text == "Thank you" })
    }
}
