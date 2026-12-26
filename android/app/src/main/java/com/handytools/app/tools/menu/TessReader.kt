package com.handytools.app.tools.menu

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

/**
 * Thai and Russian (Cyrillic) menus: Google's on-phone text reader has no model for either script, so a small Tesseract
 * reader (the "fast" models, about 1 MB for Thai and 4 MB for Russian, shipped in assets/tessdata) reads them. 26 Dec:
 * every Thai and Russian menu came back as Latin scraps. On-device; nothing is sent anywhere.
 */
object TessReader {
    val SCRIPTS = listOf("tha", "rus", "eng")

    /** Copies the models out of the app's assets once, so Tesseract can open them as files. */
    private fun dataDir(ctx: Context): File? = runCatching {
        val root = File(ctx.noBackupFilesDir, "tesseract"); val dir = File(root, "tessdata"); dir.mkdirs()
        for (l in SCRIPTS) {
            val f = File(dir, "$l.traineddata")
            if (!f.exists() || f.length() == 0L) ctx.assets.open("tessdata/$l.traineddata").use { i -> f.outputStream().use { i.copyTo(it) } }
        }
        root
    }.getOrNull()

    /** Lines read in [lang] as placed boxes on the page (0…1). Empty when the model can't be opened. */
    fun read(ctx: Context, bmp: Bitmap, lang: String): List<MenuReader.Box> {
        val root = dataDir(ctx) ?: return emptyList()
        val api = TessBaseAPI()
        return try {
            if (!api.init(root.absolutePath, lang)) { android.util.Log.w("MENULANG", "MENU| tess $lang: can't open the model"); return emptyList() }
            api.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
            api.setImage(bmp)
            api.utF8Text   // runs the recognition
            val out = ArrayList<MenuReader.Box>()
            val it = api.resultIterator ?: return emptyList()
            val level = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE
            it.begin()
            do {
                val text = it.getUTF8Text(level)?.trim().orEmpty()
                val r = it.getBoundingRect(level)
                if (text.isNotEmpty() && r != null && r.width() > 0) {
                    out.add(MenuReader.Box(text, MenuReader.R(r.left.toDouble() / bmp.width, r.top.toDouble() / bmp.height,
                        r.width().toDouble() / bmp.width, r.height().toDouble() / bmp.height), (it.confidence(level) / 100f).coerceIn(0f, 1f), 0.0))
                }
            } while (it.next(level))
            it.delete()
            android.util.Log.i("MENULANG", "MENU| tess $lang: ${out.size} lines, share ${"%.2f".format(scriptShare(out, lang))}, sure ${"%.2f".format(out.map { b -> b.confidence }.average())}")
            out
        } catch (t: Throwable) { android.util.Log.w("MENULANG", "MENU| tess $lang failed: $t"); emptyList() } finally { runCatching { api.recycle() } }
    }

    /** Share of the letters that are in [lang]'s own script — a Latin page read as "Thai" is noise, not Thai. */
    fun scriptShare(boxes: List<MenuReader.Box>, lang: String): Double {
        val letters = boxes.joinToString("") { it.text }.filter { it.isLetter() || MenuReader.isMark(it) }
        if (letters.isEmpty()) return 0.0
        val mine = letters.count { c -> val v = c.code; when (lang) { "tha" -> v in 0x0E00..0x0E7F; "rus" -> v in 0x0400..0x04FF; else -> v < 0x250 } }
        return mine.toDouble() / letters.length
    }
}
