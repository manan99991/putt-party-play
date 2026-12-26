package com.handytools.app.tools.menu

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Reads a menu photo into placed pieces of text (the iPhone's MenuReader.read, on Google's on-device text reader): the
 * whole page first in the script that reads it best (Latin, Chinese, Japanese or Korean), then — when the print is
 * small — again in overlapping sections enlarged to a close-up's size, the pieces put back on one page.
 */
object MenuOcr {
    private fun reader(script: String): TextRecognizer = TextRecognition.getClient(when (script) {
        "zh" -> ChineseTextRecognizerOptions.Builder().build()
        "ja" -> JapaneseTextRecognizerOptions.Builder().build()
        "ko" -> KoreanTextRecognizerOptions.Builder().build()
        "hi" -> DevanagariTextRecognizerOptions.Builder().build()
        else -> TextRecognizerOptions.DEFAULT_OPTIONS
    })

    private suspend fun pass(bmp: Bitmap, script: String): Text? {
        val r = reader(script)
        return try { r.process(InputImage.fromBitmap(bmp, 0)).await() } catch (_: Throwable) { null } finally { r.close() }
    }

    /** The lines read in a [tile] (in page pixels) of a page [pw] × [ph], as boxes on the page (0…1). */
    private fun boxes(t: Text?, tileX: Int, tileY: Int, scale: Float, pw: Int, ph: Int): List<MenuReader.Box> {
        if (t == null) return emptyList()
        val out = ArrayList<MenuReader.Box>()
        for (block in t.textBlocks) for (line in block.lines) {
            val bb = line.boundingBox ?: continue
            val cp = line.cornerPoints
            val slope = if (cp != null && cp.size >= 2 && abs(cp[1].x - cp[0].x) > 0) (cp[1].y - cp[0].y).toDouble() / (cp[1].x - cp[0].x) * (pw.toDouble() / ph) else 0.0
            val x = (tileX + bb.left / scale) / pw; val y = (tileY + bb.top / scale) / ph
            val w = bb.width() / scale / pw; val h = bb.height() / scale / ph
            out.add(MenuReader.Box(line.text, MenuReader.R(x.toDouble(), y.toDouble(), w.toDouble(), h.toDouble()), 0.9f, slope))
        }
        return out
    }

    private fun score(b: List<MenuReader.Box>) = b.sumOf { x -> x.confidence.toDouble() * x.text.count { it.isLetterOrDigit() } }

    /** Every piece of text on [photo], placed on the page. [first] hears what one look at the whole page gave, before the small print is read
     *  again closer up; that second look stops at [until] with what it has (23 Dec: a clear menu was thrown away because twelve close looks
     *  together took over a minute). */
    suspend fun read(photo: Bitmap, tiles: Boolean = true, until: Long = Long.MAX_VALUE, ctx: Context? = null, first: suspend (List<MenuReader.Box>) -> Unit = {}): List<MenuReader.Box> {
        var page = scaled(photo, 2400)
        var turned = false
        var best = boxes(pass(page, "latin"), 0, 0, 1f, page.width, page.height)
        // A photo a few degrees off is turned straight FIRST, from the lean of the Latin read's long lines, so every
        // reader (Google's and Tesseract's) sees a level page — on a slant a dish and its far-right price sit a whole
        // line apart and never pair (26 Dec, emulator: tilted Japanese, Thai, Russian and Traditional Chinese read 0-2/10).
        val tilt0 = tiltDegrees(best, page.width, page.height)
        if (abs(tilt0) in 0.6..12.0) {
            page = deskew(page, tilt0); best = boxes(pass(page, "latin"), 0, 0, 1f, page.width, page.height); turned = true
        }
        var script = "latin"
        // Every reader is tried and the one that reads the most wins (26 Dec, emulator: a Chinese, Japanese or Hindi menu
        // whose Latin read was only prices like "127t" counted as "plainly Latin" and never met its own reader).
        for (s in listOf("zh", "ja", "ko", "hi")) {
            val next = boxes(pass(page, s), 0, 0, 1f, page.width, page.height)
            if (score(next) > score(best) * 1.15) { best = next; script = s }
        }
        // Thai and Russian have no Google reader: Tesseract's wins when most of its letters are really in that script,
        // it is reasonably sure, and it reads about as much as the best so far. Google's reader turns Cyrillic and Thai
        // into Latin look-alikes ("Bopщ"), so plain letter counts can't decide it.
        // A Latin page with its own accents (Vietnamese, Spanish) is read right already; Tesseract's Thai or Russian
        // would only be noise there (26 Dec: a Vietnamese menu was taken as "Thai").
        val readText = best.joinToString(" ") { it.text }
        val accentSet = "áàảãạăắằẳẵặâấầẩẫậéèẻẽẹêếềểễệíìỉĩịóòỏõọôốồổỗộơớờởỡợúùủũụưứừửữựýỳỷỹỵđñüçëïœ"
        val accented = readText.lowercase().let { t -> val l = t.count { it.isLetter() }; l > 0 && t.count { it in accentSet }.toDouble() / l > 0.04 }
        // A Korean or Japanese reader can "win" on a Thai page with a few made-up letters (26 Dec: "planeiwi11월"):
        // a read with little of its own script counts as no native read at all.
        val native = readText.filter { it.isLetter() }.let { t -> if (t.isEmpty()) 0.0 else t.count { c -> val v = c.code
            when (script) { "ko" -> v in 0xAC00..0xD7AF; "hi" -> v in 0x0900..0x097F; "zh", "ja" -> isCjk(v); else -> true } }.toDouble() / t.length }
        // Thai and Russian have no Google reader. Google's Latin reader leaves its own marks on them, and those decide
        // which Tesseract model reads the page (26 Dec, emulator: Tesseract's own sureness was high for its Thai model on
        // any page, even a Spanish one):
        //  - Russian comes out as look-alikes with capitals inside words ("CoIAHKa", "IleTbMeHH") and "350 P" prices;
        //  - Thai comes out as words opening with an accented capital ("Šnmannslng", "Äalng") and "60 nn" prices.
        val words = readText.split(' ').filter { w -> w.count { it.isLetter() } >= 3 }
        val cyr = words.count { w -> w.drop(1).any { it.isUpperCase() } && w.any { it.isLowerCase() } } >= maxOf(3, words.size / 5) ||
            Regex("""\b\d{2,4}\s?[PР]\b""").findAll(readText).count() >= 3
        val thai = words.count { w -> w.first() in "ŠÄŐÖÜÁÉÍÓÚÅŇŘŽČ" } >= 2 ||
            Regex("""\b\d{2,4}\s+(?:[0-9]?[nNuUvVhH1][nNmM1]{1,3})\b""").findAll(readText).count() >= 3
        val tries = listOfNotNull(if (thai) "tha" else null, if (cyr) "rus" else null)
        if (ctx != null && !accented && (script == "latin" || native < 0.3) && tries.isNotEmpty()) {
            for (l in tries) {
                val next = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { TessReader.read(ctx, page, l) }
                if (TessReader.scriptShare(next, l) > 0.6 && next.size >= 3) { best = next; script = "tess-$l"; break }
            }
        }
        android.util.Log.i("MENULANG", "MENU| reader $script (thai $thai, cyrillic $cyr, accented $accented)")
        first(best)
        if (script.startsWith("tess-")) return best
        val heights = best.map { MenuReader.lineHeight(it) }.sorted()
        val median = if (heights.isEmpty()) 1.0 else heights[heights.size / 2]
        val full = if (turned) page else scaled(photo, 4800)
        val W = full.width.toFloat(); val H = full.height.toFloat()
        // Chinese, Japanese, Korean and Hindi letters are dense: they're read again enlarged, like small print (26 Dec).
        if (!tiles || !(best.size >= 30 || median < 0.02 || best.isEmpty() || script != "latin") || max(W, H) <= 1200) return best
        val side = min(max(max(W, H) / 3, 700f), 1400f)
        val cols = max(1, ceil(W / side).toInt()); val rows = max(1, ceil(H / side).toInt())
        val pad = side * 0.22f
        val found = ArrayList<Pair<MenuReader.Box, Boolean>>()
        for (r in 0 until rows) for (c in 0 until cols) {
            if (System.currentTimeMillis() > until) break
            val x0 = max(0f, W * c / cols - pad); val x1 = min(W, W * (c + 1) / cols + pad)
            val y0 = max(0f, H * r / rows - pad); val y1 = min(H, H * (r + 1) / rows + pad)
            val tw = (x1 - x0).toInt(); val th = (y1 - y0).toInt()
            if (tw < 10 || th < 10) continue
            val crop = Bitmap.createBitmap(full, x0.toInt(), y0.toInt(), tw, th)
            val scale = min(2.5f, max(1f, 2000f / max(tw, th)))
            val input = if (scale > 1.05f) Bitmap.createScaledBitmap(crop, (tw * scale).toInt(), (th * scale).toInt(), true) else crop
            val k = if (scale > 1.05f) scale else 1f
            val t = pass(input, script) ?: continue
            for (b in boxes(t, x0.toInt(), y0.toInt(), k, full.width, full.height)) {
                val inX = (b.rect.minX * W - x0) / tw; val inX2 = (b.rect.maxX * W - x0) / tw
                val inY = (b.rect.minY * H - y0) / th; val inY2 = (b.rect.maxY * H - y0) / th
                val cut = (inX < 0.01 && x0 > 0) || (inX2 > 0.99 && x1 < W - 1) || (inY < 0.01 && y0 > 0) || (inY2 > 0.99 && y1 < H - 1)
                found.add(b to cut)
            }
        }
        fun quality(b: MenuReader.Box) = b.confidence.toDouble() * b.text.count { it.isLetterOrDigit() }
        val ranked = found.filter { !it.second }.map { it.first }.sortedByDescending { quality(it) } +
            best.sortedByDescending { quality(it) } + found.filter { it.second }.map { it.first }.sortedByDescending { quality(it) }
        val kept = ArrayList<MenuReader.Box>()
        for (b in ranked) {
            if (b.text.isBlank()) continue
            val a = b.rect.w * b.rect.h
            val covered = kept.any { k -> val i = k.rect.intersect(b.rect); i != null && i.w * i.h > 0.5 * min(a, k.rect.w * k.rect.h) }
            if (!covered) kept.add(b)
        }
        return if (kept.size >= best.size / 2) kept else best
    }

    private fun isCjk(v: Int) = v in 0x3040..0x30FF || v in 0x3400..0x9FFF || v in 0xF900..0xFAFF

    fun tiltDegrees(b: List<MenuReader.Box>, pw: Int, ph: Int): Double {
        val long = b.filter { it.rect.w > 0.15 && it.slope != 0.0 }.map { Math.toDegrees(kotlin.math.atan(it.slope * ph / pw)) }.sorted()
        return if (long.size < 3) 0.0 else long[long.size / 2]
    }

    /** The page turned straight, on a white ground so OCR never sees the black corners rotation leaves (26 Dec: a
     *  rotated Russian photo gave Tesseract zero lines). */
    private fun deskew(src: Bitmap, degrees: Double): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); c.drawColor(Color.WHITE)
        c.rotate(-degrees.toFloat(), src.width / 2f, src.height / 2f)
        c.drawBitmap(src, 0f, 0f, null)
        return out
    }

    private fun scaled(b: Bitmap, maxEdge: Int): Bitmap {
        val m = max(b.width, b.height)
        if (m <= maxEdge) return b
        val k = maxEdge.toFloat() / m
        return Bitmap.createScaledBitmap(b, max(1, (b.width * k).toInt()), max(1, (b.height * k).toInt()), true)
    }

    /** The pages of a restaurant's PDF menu, as pictures (up to six). */
    fun pdfPages(ctx: Context, uri: Uri, from: Int = 0, most: Int = 1): List<Bitmap> = runCatching {
        (ctx.contentResolver.openFileDescriptor(uri, "r") ?: throw java.io.FileNotFoundException("this file can\\'t be opened")).use { fd ->
            PdfRenderer(fd).use { r ->
                (from until min(from + most, r.pageCount)).map { i ->
                    r.openPage(i).use { p ->
                        val k = 2400f / max(p.width, p.height)
                        val b = Bitmap.createBitmap(max(1, (p.width * k).toInt()), max(1, (p.height * k).toInt()), Bitmap.Config.ARGB_8888)
                        Canvas(b).drawColor(Color.WHITE)
                        p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        b
                    }
                }
            }
        }
    }.getOrDefault(emptyList())
}
