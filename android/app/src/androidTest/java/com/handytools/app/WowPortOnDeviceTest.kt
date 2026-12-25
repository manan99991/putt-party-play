package com.handytools.app

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.animate.AnimatePlan
import com.handytools.app.tools.animate.AnimateRender
import com.handytools.app.tools.pdf.NRect
import com.handytools.app.tools.pdf.PdfMarkup
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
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

/** The iPhone's 21 Dec Wow upgrades on Android, proven on finished files: Redact, Animate's words, and the Smallest video keeping its sound. */
@RunWith(AndroidJUnit4::class)
class WowPortOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private fun log(s: String) = Log.i("WOWPORT", "WOWPORT|$s")

    @Test fun redactRemovesTheHiddenTextAndTheFilesOwnDetails() {
        PDFBoxResourceLoader.init(ctx)
        val src = File(ctx.cacheDir, "wow-redact-src.pdf"); val out = File(ctx.cacheDir, "wow-redact-out.pdf")
        PDDocument().use { d ->
            d.documentInformation = PDDocumentInformation().apply { author = "Sam Taylor"; title = "Lease for Sam Taylor"; subject = "4111222233334444" }
            for (k in 0 until 2) {
                val p = PDPage(PDRectangle.LETTER); d.addPage(p)
                PDPageContentStream(d, p).use { cs ->
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 28f); cs.newLineAtOffset(72f, 650f); cs.showText(if (k == 0) "Tenant Zebulon 4111222233334444" else "Nothing hidden on this page"); cs.endText()
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 28f); cs.newLineAtOffset(72f, 120f); cs.showText("Visible footer page ${k + 1}"); cs.endText()
                }
            }
            d.save(src)
        }
        // The line with the name and number, page 1 only (the shown page: fractions from the top-left).
        val box = NRect(0.08f, 1 - 690f / 792f, 0.95f, 1 - 630f / 792f)
        val ok = runBlocking { PdfMarkup.redact(ctx, src, out, mapOf(0 to listOf(box)), listOf("zebulon", "4111222233334444")) }
        assertTrue("made", ok)
        PDDocument.load(out).use { d ->
            assertEquals(2, d.numberOfPages)
            val all = PDFTextStripper().getText(d); log("text: ${all.replace('\n', '|')}")
            val p1 = PDFTextStripper().apply { startPage = 1; endPage = 1 }.getText(d)
            assertFalse("the name is gone from page 1", p1.contains("Zebulon", true))
            assertFalse("the number is gone from page 1", p1.replace(" ", "").contains("4111222233334444"))
            val info = d.documentInformation
            assertNull("no author", info.author); assertNull("no title", info.title); assertNull("no subject", info.subject)
            assertNull("no file description", d.documentCatalog.metadata)
            assertTrue("page 2 is left as it was", PDFTextStripper().apply { startPage = 2; endPage = 2 }.getText(d).contains("Visible footer page 2"))
            log("page 1 written back: ${p1.trim()}")
            assertTrue("what can still be seen is searchable again: $p1", p1.contains("footer", true))
            // Everything stored in the file: no string or (non-picture) stream anywhere holds a hidden word.
            for (o in d.document.objects) {
                val b = o.`object`
                val said = when (b) {
                    is com.tom_roush.pdfbox.cos.COSString -> b.string
                    is com.tom_roush.pdfbox.cos.COSStream -> if (b.getCOSName(com.tom_roush.pdfbox.cos.COSName.SUBTYPE) == com.tom_roush.pdfbox.cos.COSName.IMAGE) "" else runCatching { b.createInputStream().use { String(it.readBytes(), Charsets.ISO_8859_1) } }.getOrDefault("")
                    is com.tom_roush.pdfbox.cos.COSDictionary -> b.entrySet().joinToString(" ") { (it.value as? com.tom_roush.pdfbox.cos.COSString)?.string.orEmpty() }
                    else -> ""
                }
                assertFalse("hidden name stored in ${o.objectNumber}", said.contains("Zebulon", true))
                assertFalse("hidden number stored in ${o.objectNumber}", said.contains("4111222233334444"))
            }
        }
        // The finished page really is black where the box was.
        val shown = com.handytools.app.tools.pdf.PdfCore.render(out, 0, 800)!!
        val px = shown.getPixel((shown.width * 0.5f).toInt(), (shown.height * (box.t + box.b) / 2).toInt())
        assertTrue("black under the box", Color.red(px) < 40 && Color.green(px) < 40 && Color.blue(px) < 40)
        shown.recycle()
    }

    @Test fun animateWritesTheWordsOnTheirPhotoOnly() {
        fun photo(c: Int) = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }
        val photos = listOf(photo(Color.rgb(30, 60, 160)), photo(Color.rgb(20, 120, 40)))
        val s = AnimatePlan.Settings(style = AnimatePlan.Style.CROSSFADE, format = AnimatePlan.format("reels"), secondsEach = 2.0, words = listOf("HAPPY BIRTHDAY", ""), fadeIn = false)
        val tl = AnimatePlan.timeline(2, s)
        val midFirst = (tl.hold / 2) / tl.seconds; val midSecond = (tl.hold + tl.trans + tl.hold / 2) / tl.seconds
        fun whiteLow(b: Bitmap): Int { var n = 0; for (y in (b.height * 0.6).toInt() until (b.height * 0.82).toInt() step 2) for (x in 0 until b.width step 2) { val p = b.getPixel(x, y); if (Color.red(p) > 230 && Color.green(p) > 230 && Color.blue(p) > 230) n++ }; return n }
        val a = AnimateRender.still(photos, s, midFirst, 0.5f); val b = AnimateRender.still(photos, s, midSecond, 0.5f)
        assertNotNull(a); assertNotNull(b)
        val wa = whiteLow(a!!); val wb = whiteLow(b!!); log("white low: first $wa, second $wb")
        assertTrue("words on photo 1", wa > 200); assertEquals("none on photo 2", 0, wb)
        // And the finished video is as long as two photos of two seconds.
        val v = AnimateRender.render(photos, s, File(ctx.cacheDir, "wow-animate"), scale = 0.5f)
        assertNotNull("video made", v)
        val ms = MediaMetadataRetriever().run { try { setDataSource(v!!.path); extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() } finally { release() } }
        val want = (tl.seconds * 1000).toLong(); log("animate $ms ms of $want"); assertTrue("as long as the timeline: $ms of $want", kotlin.math.abs(ms - want) <= 300)
    }

    @Test fun aSmallerFrameKeepsItsSound() {
        val f = File(ctx.cacheDir, "wow-located.mp4"); inst.context.assets.open("tools-a/located.mp4").use { i -> f.outputStream().use { i.copyTo(it) } }
        val u = Uri.fromFile(f)
        val before = com.handytools.app.tools.power.Pace.look(ctx, u)
        val made = runBlocking { com.handytools.app.tools.autoruns.HeavyVideos.encode(ctx, u, 800_000, "video/avc", scale = 0.5f) }
        assertNotNull("made", made)
        fun dims(p: String) = MediaMetadataRetriever().run { try { setDataSource(p); extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)!!.toInt() to extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)!!.toInt() } finally { release() } }
        val (w0, h0) = dims(f.path); val (w1, h1) = dims(made!!.path); log("frame ${w0}x$h0 -> ${w1}x$h1, sound before ${before.sound}")
        assertTrue("half the size", kotlin.math.abs(w1 - w0 / 2) <= 2 && kotlin.math.abs(h1 - h0 / 2) <= 2)
        if (before.sound) assertTrue("sound kept", com.handytools.app.tools.power.Pace.look(ctx, Uri.fromFile(made)).sound)
    }
}
