package com.handytools.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.handytools.app.tools.pdf.PdfCore
import com.handytools.app.tools.pdf.PdfMarkup
import com.handytools.app.tools.pdf.PdfSecure
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The PDF tools, tapped as a person would, with PDFs made here; the files that come out are opened and read. */
@RunWith(AndroidJUnit4::class)
class PdfFixesOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private lateinit var h: Hands
    @Before fun up() { h = Hands(); PdfCore.init(h.ctx) }
    @After fun down() { h.close() }

    private fun pages(name: String, n: Int, last: String = "", password: String? = null): File {
        val f = File(h.room, name)
        PDDocument().use { d ->
            for (i in 1..n) { val p = PDPage(PDRectangle.LETTER); d.addPage(p)
                PDPageContentStream(d, p).use { c -> fun line(s: String, y: Float, size: Float = 14f) { c.beginText(); c.setFont(PDType1Font.HELVETICA, size); c.newLineAtOffset(72f, y); c.showText(s); c.endText() }
                    line("Rental agreement, page $i", 720f, 20f); line("The word for this page is WORD$i and the rent is due monthly.", 680f)
                    if (last.isNotEmpty() && i == n) line(last, 120f) } }
            password?.let { d.protect(StandardProtectionPolicy("owner", it, AccessPermission())) }
            d.save(f)
        }
        return f
    }
    private fun form(): File {
        val f = File(h.room, "club.pdf")
        PDDocument().use { d ->
            val p = PDPage(PDRectangle.LETTER); d.addPage(p)
            val form = PDAcroForm(d); d.documentCatalog.acroForm = form
            form.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }; form.defaultAppearance = "/Helv 14 Tf 0 g"
            val t = PDTextField(form).apply { partialName = "Full name"; defaultAppearance = "/Helv 14 Tf 0 g" }; form.fields.add(t)
            t.widgets[0].apply { rectangle = PDRectangle(150f, 600f, 300f, 30f); page = p; isPrinted = true }; p.annotations.add(t.widgets[0])
            PDPageContentStream(d, p).use { c -> c.beginText(); c.setFont(PDType1Font.HELVETICA, 14f); c.newLineAtOffset(72f, 610f); c.showText("Name"); c.endText() }
            d.save(f)
        }
        return f
    }
    private fun textOf(f: File) = PDDocument.load(f).use { PDFTextStripper().getText(it) }
    /** How much dark ink stands where the answer goes. */
    private fun ink(b: Bitmap): Int { var n = 0; for (y in (b.height * (792 - 630) / 792)..(b.height * (792 - 600) / 792)) for (x in (b.width * 152 / 612)..(b.width * 300 / 612)) if (Color.green(b.getPixel(x, y)) < 120) n++; return n }

    @Test fun aLockedPdfIsAskedForItsPasswordAndTurnedIntoPictures() {
        h.offer = listOf(pages("locked.pdf", 2, password = "lake1234")); h.open("pdfconvert"); h.tap("Choose a PDF")
        assertTrue("asks for the password", h.until(20, "This PDF is locked")); h.shot("pdf-locked")
        h.type(0, "0000"); h.tap("Open it"); assertTrue(h.until(20, "didn't open it"))
        h.type(0, "lake1234"); h.tap("Open it"); assertTrue("opened", h.until(20, "locked.pdf · 2 pages"))
        h.tap("Turn into photos"); assertTrue(h.until(60, "Share all 2")); h.shot("pdf-pictures")
        h.tap("Share all 2"); Thread.sleep(2000)
        assertEquals("both pages go", 2, h.got.size); assertTrue(h.got.all { BitmapFactory.decodeFile(it.path) != null })
        h.tap("Save all 2 to Photos"); assertTrue(h.until(15, "Saved to Photos"))
        h.tap("Start again"); assertTrue(h.until(10, "Choose a PDF"))
    }
    @Test fun aDamagedPdfSaysSo() {
        h.offer = listOf(File(h.room, "bad.pdf").also { it.writeText("%PDF-1.4 not really") }); h.open("pdfredact"); h.tap("Choose a PDF")
        assertTrue(h.until(20, "can't be opened")); assertFalse("no page to work on", h.says("Redact & preview"))
    }
    @Test fun wordsComeFromTheChosenPagesOnly() = kotlinx.coroutines.runBlocking<Unit> {
        val f = pages("three.pdf", 3); val said = com.handytools.app.tools.pdf.PdfConvert.text(h.ctx, f, listOf(1))
        assertTrue(said, "WORD2" in said); assertFalse(said, "WORD1" in said || "WORD3" in said)
    }
    @Test fun aFilledFormIsShownFilled() {
        h.offer = listOf(form()); h.open("pdfform"); h.tap("Choose a PDF"); assertTrue(h.until(20, "Fill & preview"))
        h.type(0, "Sam Taylor"); h.tap("Fill & preview"); assertTrue(h.until(40, "Ready")); h.shot("form-filled")
        h.tap("Share"); Thread.sleep(1500); val out = h.got.single()
        assertEquals("Sam Taylor", PdfMarkup.fields(h.ctx, out).single().value)
        val empty = ink(PdfCore.render(form(), 0, 900)!!); val shown = ink(PdfCore.render(PdfMarkup.drawn(h.ctx, out), 0, 900)!!)
        assertTrue("the answer is drawn: $shown against $empty", shown > empty + 100)
    }
    @Test fun redactAndMarkUpHaveTheirButtonInReach() {
        h.offer = listOf(pages("lease.pdf", 2)); h.open("pdfredact"); h.tap("Choose a PDF"); assertTrue(h.until(20, "Find personal details")); Thread.sleep(1500)
        assertTrue("without scrolling", h.says("Redact & preview")); h.shot("redact-in-reach")
        h.open("pdfannotate"); h.tap("Choose a PDF"); assertTrue(h.until(20, "Highlight")); Thread.sleep(1500)
        assertTrue("without scrolling", h.says("Apply & preview")); h.shot("markup-in-reach")
    }
    @Test fun signingWhereItAsksLeavesNoSpareSignature() {
        File(h.ctx.filesDir, "signature.png").delete()
        h.offer = listOf(pages("lease.pdf", 1, last = "Signature: ______________________    Date: ______________")); h.open("pdfsign"); h.tap("Choose a PDF")
        assertTrue(h.until(20, "Draw your signature")); h.tap("Draw your signature"); Thread.sleep(800)
        val pad = h.find("Sign here with your finger")!!.visibleBounds; assertTrue("the pad and its button are both in view", h.says("Use this signature")); h.shot("sign-pad")
        h.ui.swipe(pad.centerX() - 200, pad.centerY() + 40, pad.centerX() + 200, pad.centerY() - 40, 20)
        h.tap("Use this signature"); h.tap("Sign where it asks"); assertTrue(h.until(60, "Signed 1 places")); h.shot("sign-placed")
        h.tap("Sign & preview"); assertTrue(h.until(40, "2 placed")); h.shot("sign-done")
        h.tap("Share"); Thread.sleep(1500); assertTrue(textOf(h.got.single()).contains("Signature"))
    }
    @Test fun protectStillOpensALockedFileItself() {
        assertTrue(PdfSecure.isLocked(h.ctx, pages("l.pdf", 1, password = "abcd")))
        h.offer = listOf(pages("l.pdf", 1, password = "abcd")); h.open("pdfprotect"); h.tap("Choose a PDF"); assertTrue(h.until(20, "Remove password"))
    }
}
