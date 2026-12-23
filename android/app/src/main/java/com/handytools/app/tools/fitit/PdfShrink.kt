package com.handytools.app.tools.fitit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.handytools.app.tools.pdf.PdfCore
import com.handytools.app.tools.pdf.PdfMarkup
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.util.IdentityHashMap
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A PDF brought under a limit without losing its words (the iPhone's SizeTarget.pdfSync). Until 23 Dec every page became a
 * picture, so a contract sent through a portal could no longer be searched or copied from. Now the pictures inside are made
 * smaller first and everything else is left as it was; only when that isn't enough are the pages drawn, with their words laid
 * invisibly where they stand; and only as a last resort without them. A file with a page missing is never handed over.
 */
object PdfShrink {
    enum class How { AS_IT_WAS, PICTURES, DRAWN_WITH_WORDS, DRAWN }

    /** Longest side and JPEG quality for the pictures inside, best first. */
    private val pictures = listOf(2000 to 75, 1500 to 68, 1100 to 60, 800 to 50, 600 to 40)
    /** How many of the drawing steps are tried with words before going without: words take room too. */
    private const val WORDED = 6

    internal class Word(val text: String, val x: Float, val y: Float, val angle: Int, val width: Float, val size: Float)
    private class Slot(val home: PDResources, val name: COSName, val old: PDImageXObject)

    /** Null when even the smallest is over the limit, or the file can't be read. */
    fun fit(ctx: Context, src: File, target: Long, out: File, step: (Int, Int) -> Unit = { _, _ -> }): How? {
        if (src.length() <= target) { src.copyTo(out, overwrite = true); return How.AS_IT_WAS }
        PdfCore.init(ctx)
        val n = pictures.size + FitPlan.pdfLadder.size
        if (runCatching { smallerPictures(ctx, src, target, out) { step(it, n) } }.getOrDefault(false)) return How.PICTURES
        val sizes = runCatching {
            ParcelFileDescriptor.open(src, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { r -> (0 until r.pageCount).map { i -> r.openPage(i).use { it.width to it.height } } }
            }
        }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        val words = runCatching { words(ctx, src) }.getOrDefault(emptyList())
        // Words the built-in letters can't write would come back as gaps: then it is honest to say they were left out.
        val font = PDType1Font.HELVETICA
        val every = words.sumOf { it.size }
        val kept = every > 0 && words.sumOf { p -> p.count { PdfMarkup.encodable(font, it.text).length == it.text.trim().length } } >= every * 0.95
        FitPlan.pdfLadder.forEachIndexed { k, (scale, q) ->
            step(pictures.size + k, n)
            if (kept && k < WORDED && drawn(src, sizes, words, scale, q, out) && out.length() in 1..target) return How.DRAWN_WITH_WORDS
            if ((!kept || k >= WORDED) && drawn(src, sizes, null, scale, q, out) && out.length() in 1..target) return How.DRAWN
        }
        out.delete()
        return null
    }

    // ---------------------------------------------------------------- the pictures inside

    private fun smallerPictures(ctx: Context, src: File, target: Long, out: File, step: (Int) -> Unit): Boolean = PdfMarkup.open(ctx, src).use { doc ->
        val slots = ArrayList<Slot>()
        val seen = IdentityHashMap<COSBase, Boolean>()
        for (p in doc.pages) p.resources?.let { gather(it, slots, seen) }
        // Without its pictures the file would still be too big: no need to try each size.
        val inside = IdentityHashMap<COSBase, Long>().also { m -> slots.forEach { m[it.old.cosObject] = it.old.cosObject.length } }.values.sum()
        if (slots.isEmpty() || src.length() - inside > target) return false
        for ((k, s) in pictures.withIndex()) {
            step(k)
            val made = IdentityHashMap<COSBase, PDImageXObject>()
            for (slot in slots) slot.home.put(slot.name, made.getOrPut(slot.old.cosObject) { smaller(doc, slot.old, s.first, s.second) })
            doc.save(out)
            if (out.length() in 1..target) return true
        }
        false
    }

    /**
     * Android's PDF maker stores each picture unpacked, about ten times its size as a photo (23 Dec: 55 MB for 5.6 MB of photos). The same file with
     * its pictures as JPEGs, no longer than [side]; words stay words. The file is left as it was when that saves nothing or can't be done.
     */
    fun light(src: File, out: File = src, side: Int = 2400, quality: Int = 85): Boolean = runCatching {
        val ctx = com.handytools.app.HandyApp.instance; PdfCore.init(ctx)
        val made = File(ctx.cacheDir, "light-${System.nanoTime()}.pdf")
        try {
            PdfMarkup.open(ctx, src).use { doc ->
                val slots = ArrayList<Slot>(); val seen = IdentityHashMap<COSBase, Boolean>()
                for (p in doc.pages) p.resources?.let { gather(it, slots, seen) }
                if (slots.isEmpty()) return false
                val done = IdentityHashMap<COSBase, PDImageXObject>()
                for (slot in slots) slot.home.put(slot.name, done.getOrPut(slot.old.cosObject) { smaller(doc, slot.old, side, quality) })
                doc.save(made)
            }
            if (made.length() !in 1 until src.length()) return false
            made.copyTo(out, overwrite = true); true
        } finally { made.delete() }
    }.getOrDefault(false)

    /** Every picture a page shows, also those inside its stamps and letterheads. */
    private fun gather(r: PDResources, into: MutableList<Slot>, seen: IdentityHashMap<COSBase, Boolean>) {
        if (seen.put(r.cosObject, true) != null) return
        for (name in r.xObjectNames.toList()) when (val x = runCatching { r.getXObject(name) }.getOrNull()) {
            is PDImageXObject -> if (!x.isStencil && x.cosObject.getDictionaryObject(COSName.MASK) !is COSArray) into += Slot(r, name, x)
            is PDFormXObject -> x.resources?.let { gather(it, into, seen) }
            else -> {}
        }
    }

    /** The picture again, no bigger than [side]; the one it was when that saves nothing. What makes it see-through is kept. */
    private fun smaller(doc: PDDocument, old: PDImageXObject, side: Int, quality: Int): PDImageXObject = try {
        val whole = old.opaqueImage
        val k = side.toFloat() / max(whole.width, whole.height)
        val b = if (k >= 1f) whole else Bitmap.createScaledBitmap(whole, (whole.width * k).roundToInt().coerceAtLeast(1), (whole.height * k).roundToInt().coerceAtLeast(1), true)
        b.setHasAlpha(false)
        val new = JPEGFactory.createFromImage(doc, b, quality / 100f)
        for (key in listOf(COSName.SMASK, COSName.MASK)) (old.cosObject.getDictionaryObject(key) as? COSStream)?.let { new.cosObject.setItem(key, it) }
        if (new.cosObject.length < old.cosObject.length) new else old
    } catch (_: Throwable) { old }

    // ---------------------------------------------------------------- pages drawn, their words kept

    /** Every word of every page and where it stands on the page as shown, from the top left, in points. */
    private fun words(ctx: Context, src: File): List<List<Word>> = PdfMarkup.open(ctx, src).use(::words)
    internal fun words(doc: PDDocument): List<List<Word>> =
        (1..doc.numberOfPages).map { n ->
            val list = ArrayList<Word>()
            object : PDFTextStripper() {
                override fun writeString(text: String, at: MutableList<TextPosition>) {
                    val a = at.firstOrNull() ?: return; val z = at.last()
                    if (text.isBlank()) return
                    val turned = (((a.dir.roundToInt() - currentPage.rotation) % 360) + 360) % 360
                    list += Word(text, a.x, a.y, turned, hypot(z.x - a.x, z.y - a.y) + z.widthDirAdj, a.fontSizeInPt.takeIf { it > 0 } ?: a.heightDir)
                }
            }.apply { sortByPosition = true; startPage = n; endPage = n }.getText(doc)
            list
        }

    private fun drawn(src: File, sizes: List<Pair<Int, Int>>, words: List<List<Word>>?, scale: Float, q: Int, out: File): Boolean = runCatching {
        PDDocument().use { doc ->
            sizes.forEachIndexed { i, (w, h) ->
                val b = PdfCore.render(src, i, (w * scale).toInt().coerceAtLeast(64)) ?: return@runCatching false
                val page = PDPage(PDRectangle(w.toFloat(), h.toFloat()))
                doc.addPage(page)
                val img = JPEGFactory.createFromImage(doc, b, q / 100f)
                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(img, 0f, 0f, w.toFloat(), h.toFloat())
                    val said = words?.getOrNull(i).orEmpty()
                    if (said.isNotEmpty()) lay(cs, said, h.toFloat())
                }
                b.recycle()
            }
            doc.save(out)
        }
        true
    }.getOrDefault(false)

    internal fun lay(cs: PDPageContentStream, words: List<Word>, height: Float) {
        val font = PDType1Font.HELVETICA
        cs.beginText()
        cs.setRenderingMode(RenderingMode.NEITHER)
        for (w in words) {
            val text = PdfMarkup.encodable(font, w.text)
            if (text.isBlank()) continue
            val size = w.size.coerceIn(1f, 300f)
            cs.setFont(font, size)
            val natural = font.getStringWidth(text) / 1000f * size
            if (natural > 0f && w.width > 0f) cs.setHorizontalScaling((w.width / natural * 100f).coerceIn(20f, 400f))
            cs.setTextMatrix(Matrix.getRotateInstance(Math.toRadians(w.angle.toDouble()), w.x, height - w.y))
            cs.showText(text)
        }
        cs.endText()
    }
}
