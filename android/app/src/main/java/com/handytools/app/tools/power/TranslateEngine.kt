package com.handytools.app.tools.power

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeoutException
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import java.util.Locale

/** One translated text block from a photo. */
data class OverlayLine(val original: String, val translated: String)

/** ML Kit on-device translation + the camera overlay. Models download once, then everything is offline. */
object TranslateEngine {
    data class Lang(val code: String, val name: String)

    /** Every language ML Kit can translate, by English display name. */
    val LANGS: List<Lang> by lazy {
        TranslateLanguage.getAllLanguages().map { Lang(it, displayName(it)) }.sortedBy { it.name }
    }

    private fun displayName(code: String): String {
        val n = Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH)
        return (if (n.isBlank()) code else n).replaceFirstChar { it.uppercase() }
    }

    fun name(code: String): String = LANGS.firstOrNull { it.code == code }?.name ?: displayName(code)

    /** A sensible regional locale for speech + TTS, since ML Kit codes are bare ("es", "pt"). */
    fun locale(code: String): Locale = Locale.forLanguageTag(
        when (code) {
            "en" -> "en-US"; "es" -> "es-ES"; "pt" -> "pt-BR"; "zh" -> "zh-CN"; "fr" -> "fr-FR"; "de" -> "de-DE"
            "it" -> "it-IT"; "ja" -> "ja-JP"; "ko" -> "ko-KR"; "hi" -> "hi-IN"; "ar" -> "ar-SA"; "ru" -> "ru-RU"
            else -> code
        }
    )

    private fun mlCode(code: String): String = TranslateLanguage.fromLanguageTag(code) ?: TranslateLanguage.ENGLISH

    /** True when the pack for [code] is on the phone. English is the pivot and never needs one. */
    suspend fun isDownloaded(code: String): Boolean {
        if (code == "en") return true
        return try {
            RemoteModelManager.getInstance().isModelDownloaded(TranslateRemoteModel.Builder(mlCode(code)).build()).await()
        } catch (e: Exception) { false }
    }

    /** Google's download waits in silence for a connection: without one that's said at once. */
    private fun connected() { if (!online()) throw java.net.UnknownHostException("no internet") }
    /** Is there internet to fetch a pack with? */
    fun online(): Boolean = runCatching { val cm = com.handytools.app.HandyApp.instance.getSystemService(android.net.ConnectivityManager::class.java)
        cm?.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true }.getOrDefault(true)
    suspend fun bothDownloaded(src: String, tgt: String): Boolean = isDownloaded(src) && isDownloaded(tgt)

    /**
     * Translate [text] from [src] to [tgt]. Downloads the packs first if needed ([onDownloading] fires once
     * so the UI can show the progress state). Throws on failure — caller decides what to tell the user.
     */
    suspend fun translate(src: String, tgt: String, text: String, onDownloading: () -> Unit = {}): String {
        val opts = TranslatorOptions.Builder().setSourceLanguage(mlCode(src)).setTargetLanguage(mlCode(tgt)).build()
        val client = Translation.getClient(opts)
        try {
            if (!bothDownloaded(src, tgt)) onDownloading()
            // Nothing waits forever: the pack download gets two minutes, each part of the text 40 seconds.
            if (!bothDownloaded(src, tgt)) connected()
            withTimeoutOrNull(DOWNLOAD_MS) { client.downloadModelIfNeeded().await(); true } ?: throw TimeoutException("download")
            val out = StringBuilder()
            var done = 0
            val parts = chunks(text); left = 0
            for (part in parts) {
                val t = withTimeoutOrNull(PART_MS) { try { client.translate(part).await() } catch (e: Exception) { null } }
                if (t != null) done++
                if (out.isNotEmpty()) out.append('\n')
                out.append(t ?: part)        // a part that didn't make it stays as written
            }
            if (done == 0) throw TimeoutException("translate")
            left = parts.size - done
            return out.toString()
        } finally {
            client.close()
        }
    }

    @Volatile private var left = 0
    /** Said once with a translation that isn't whole: a part that didn't make it stays as it was written. */
    fun kept(): String? = if (left > 0) com.handytools.app.I18n.t("Part of it couldn't be translated and is left as it was written. Try again for the rest.").also { left = 0 } else null

    /** A long text goes in parts of about 800 characters, split at line ends, so a whole menu is never one giant request. */
    fun chunks(text: String): List<String> {
        val parts = ArrayList<String>(); val cur = StringBuilder()
        for (line in text.split('\n')) {
            if (cur.isNotEmpty() && cur.length + line.length > 800) { parts.add(cur.toString()); cur.clear() }
            if (cur.isNotEmpty()) cur.append('\n')
            cur.append(line)
        }
        if (cur.isNotEmpty()) parts.add(cur.toString())
        return parts.ifEmpty { listOf(text) }
    }

    private const val DOWNLOAD_MS = 120_000L
    private const val PART_MS = 40_000L
    private const val READ_MS = 60_000L
    private const val LINE_MS = 20_000L
    private const val BUDGET_MS = 150_000L

    /** The text reader for the language of the picture: Latin script by default, or Chinese, Japanese, Korean, Hindi. */
    private fun recognizer(src: String): TextRecognizer = TextRecognition.getClient(
        when (src) {
            "zh" -> ChineseTextRecognizerOptions.Builder().build()
            "ja" -> JapaneseTextRecognizerOptions.Builder().build()
            "ko" -> KoreanTextRecognizerOptions.Builder().build()
            "hi" -> DevanagariTextRecognizerOptions.Builder().build()
            else -> TextRecognizerOptions.DEFAULT_OPTIONS
        }
    )

    /** Just fetch the packs, for the "Download for offline" button. */
    suspend fun download(src: String, tgt: String) {
        val opts = TranslatorOptions.Builder().setSourceLanguage(mlCode(src)).setTargetLanguage(mlCode(tgt)).build()
        val client = Translation.getClient(opts)
        try { if (!bothDownloaded(src, tgt)) connected(); withTimeoutOrNull(DOWNLOAD_MS) { client.downloadModelIfNeeded().await(); true } ?: throw TimeoutException("download") } finally { client.close() }
    }

    /** A piece of the photo that is translated as one: a line of a menu or a sign, or a whole paragraph. */
    private class Part(val text: String, val lines: List<Text.Line>)

    private val priced = Regex("[€$£¥]\\s?\\d|\\d[.,]\\d{2}\\s*$")

    /** Lines that run on into each other are a paragraph (a letter); a dish and its price, a heading, a sign's lines are each their own. */
    internal fun runsOn(lines: List<String>): Boolean {
        if (lines.size < 2 || lines.any { priced.containsMatchIn(it) }) return false
        val longest = lines.maxOf { it.trim().length }
        return lines.dropLast(1).all { l -> val t = l.trim(); t.length >= 24 && t.length >= longest * 0.6 && t.last() != ':' }
    }

    /** The language the words are in, when the phone is sure of it and Tenzy can translate it. */
    suspend fun language(text: String): String? = runCatching {
        val id = LanguageIdentification.getClient(LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.6f).build())
        try { id.identifyLanguage(text).await().substringBefore('-').takeIf { it != "und" && TranslateLanguage.fromLanguageTag(it) != null } } finally { id.close() }
    }.getOrNull()

    /** [from] and [to] as picked, put right by the language the words are [found] in: written in the To language, the other way round;
     *  in a third one, from that one. The third value names the language used instead of the picked one. Pure. */
    fun pick(found: String?, from: String, to: String): Triple<String, String, String?> {
        val base = found?.substringBefore('-') ?: return Triple(from, to, null)
        return when (base) { from.substringBefore('-') -> Triple(from, to, null); to.substringBefore('-') -> Triple(to, from, to); else -> Triple(base, to, base) }
    }

    /** What a photo came out as: the picture, its lines, and the language it was really translated from. */
    class Painted(val picture: Bitmap, val lines: List<OverlayLine>, val from: String)

    /**
     * Recognise the words in [bmp], translate them line by line (paragraphs whole), and write each translation where the
     * original stood: the old words painted over in the paper's own colour, the new ones as large as they were. The
     * language is taken from the words themselves when it isn't the one chosen. No lines means no readable text.
     */
    suspend fun translateImage(bmp: Bitmap, chosen: String, tgt: String, onDownloading: () -> Unit = {}): Painted {
        val reader = recognizer(chosen)
        val vt = try { withTimeoutOrNull(READ_MS) { reader.process(InputImage.fromBitmap(bmp, 0)).await() } } finally { reader.close() }
        if (vt == null) throw TimeoutException("read")
        val parts = vt.textBlocks.filter { it.boundingBox != null && it.text.isNotBlank() }.flatMap { b ->
            val ls = b.lines.filter { it.boundingBox != null && it.text.isNotBlank() }
            if (runsOn(ls.map { it.text })) listOf(Part(ls.joinToString(" ") { it.text.trim() }, ls)) else ls.map { Part(it.text.trim(), listOf(it)) }
        }
        if (parts.isEmpty()) return Painted(bmp, emptyList(), chosen)
        val src = language(parts.joinToString("\n") { it.text }) ?: chosen
        if (src == tgt) return Painted(bmp, parts.map { OverlayLine(it.text, it.text) }, src)

        val opts = TranslatorOptions.Builder().setSourceLanguage(mlCode(src)).setTargetLanguage(mlCode(tgt)).build()
        val client = Translation.getClient(opts)
        val lines = ArrayList<OverlayLine>()
        try {
            if (!bothDownloaded(src, tgt)) onDownloading()
            if (!bothDownloaded(src, tgt)) connected()
            withTimeoutOrNull(DOWNLOAD_MS) { client.downloadModelIfNeeded().await(); true } ?: throw TimeoutException("download")
            val started = System.currentTimeMillis()
            for (p in parts) {
                // WORDS IN CAPITALS come back untranslated, so they go in the way a sentence is written.
                val capitals = p.text.any { it.isLetter() } && p.text == p.text.uppercase()
                val given = if (capitals) p.text.lowercase().replaceFirstChar { it.uppercase() } else p.text
                // 20 seconds a line and 2½ minutes in all; a line that misses stays as written, never a hang.
                val made = if (System.currentTimeMillis() - started > BUDGET_MS) null
                else withTimeoutOrNull(LINE_MS) { try { client.translate(given).await() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null } }
                lines.add(OverlayLine(p.text, if (made == null) p.text else if (capitals) made.uppercase() else made))
            }
        } finally { client.close() }

        val out = bmp.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val looks = parts.map { paper(bmp, it.lines.first()) }
        // Every old word goes first, so a longer new line is never painted over by the next one's patch.
        parts.forEachIndexed { i, p -> if (lines[i].translated != lines[i].original) for (l in p.lines) patch(canvas, l, looks[i].first) }
        parts.forEachIndexed { i, p -> if (lines[i].translated != lines[i].original) write(canvas, out.width, p.lines, lines[i].translated, looks[i].second) }
        return Painted(out, lines, src)
    }

    /** The colour of the paper round a line, and dark or white, whichever reads on it. */
    private fun paper(b: Bitmap, line: Text.Line): Pair<Int, Int> {
        val r = (line.boundingBox ?: android.graphics.Rect()); val g = (r.height() / 5).coerceAtLeast(2); val seen = ArrayList<Int>()
        for (k in 0..24) { val x = (r.left + r.width() * k / 24).coerceIn(0, b.width - 1); for (y in listOf(r.top - g, r.bottom + g)) seen += b.getPixel(x, y.coerceIn(0, b.height - 1)) }
        fun mid(shift: Int) = seen.map { (it shr shift) and 255 }.sorted()[seen.size / 2]
        val red = mid(16); val green = mid(8); val blue = mid(0)
        return ((0xFF shl 24) or (red shl 16) or (green shl 8) or blue) to (if (red * 0.3 + green * 0.59 + blue * 0.11 > 128) 0xFF14141A.toInt() else 0xFFFFFFFF.toInt())
    }

    /** Paints over a line where it really stands, also when the photo is a little crooked. */
    private fun patch(c: Canvas, l: Text.Line, colour: Int) {
        val q = l.cornerPoints?.takeIf { it.size == 4 }; val r = (l.boundingBox ?: android.graphics.Rect()); val pad = r.height() * 0.08f + 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour; style = Paint.Style.FILL_AND_STROKE; strokeWidth = pad * 2; strokeJoin = Paint.Join.ROUND }
        if (q == null) c.drawRect(RectF(r), p)
        else c.drawPath(android.graphics.Path().apply { moveTo(q[0].x.toFloat(), q[0].y.toFloat()); for (k in 1..3) lineTo(q[k].x.toFloat(), q[k].y.toFloat()); close() }, p)
    }

    /** The new words as large as the old, on the same slope; a longer line may use the empty room to its right, then gets smaller. */
    private fun write(c: Canvas, width: Int, lines: List<Text.Line>, text: String, colour: Int) {
        val first = lines.first(); val q = first.cornerPoints?.takeIf { it.size == 4 }; val r = (first.boundingBox ?: android.graphics.Rect()); val one = lines.size == 1
        val x = q?.get(0)?.x?.toFloat() ?: r.left.toFloat(); val y = q?.get(0)?.y?.toFloat() ?: r.top.toFloat()
        val turn = q?.let { Math.toDegrees(kotlin.math.atan2((it[1].y - it[0].y).toDouble(), (it[1].x - it[0].x).toDouble())).toFloat() } ?: 0f
        val high = q?.let { kotlin.math.hypot((it[3].x - it[0].x).toDouble(), (it[3].y - it[0].y).toDouble()).toFloat() } ?: r.height().toFloat()
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = colour }
        val room = maxOf(lines.maxOf { (it.boundingBox ?: android.graphics.Rect()).width() }.toFloat() * 1.02f, if (one) width * 0.97f - x else 0f)
        val tall = if (one) high * 1.25f else ((lines.last().boundingBox ?: android.graphics.Rect()).bottom - r.top) * 1.04f
        var size = high * 0.8f; var lay = fitLayout(text, tp, size, room.toInt())
        while ((lay.height > tall || (one && lay.lineCount > 1)) && size > 8f) { size *= 0.94f; lay = fitLayout(text, tp, size, room.toInt()) }
        c.save(); c.translate(x, y); c.rotate(turn); if (one) c.translate(0f, (high - lay.height) / 2); lay.draw(c); c.restore()
    }

    private fun fitLayout(text: String, tp: TextPaint, size: Float, width: Int): StaticLayout {
        tp.textSize = size
        return StaticLayout.Builder.obtain(text, 0, text.length, tp, width.coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .build()
    }

    /** Decode a photo at most [maxSide] px on its long edge, EXIF-rotated so text is upright. */
    fun loadBitmap(ctx: Context, uri: Uri, maxSide: Int = 1600): Bitmap? {
        return try {
            // Robust byte-based decode (no EXIF rotation — applyOrientation below does that, incl. flips),
            // so a valid PNG/JPG/WebP/HEIC on a content stream that can't mark/reset never dead-ends.
            val decoded = com.handytools.app.SafeBitmap.decodeBytes(ctx, uri, maxSide) ?: return null
            val longest = maxOf(decoded.width, decoded.height)
            val scaled = if (longest > maxSide) {
                val f = maxSide.toFloat() / longest
                Bitmap.createScaledBitmap(decoded, (decoded.width * f).toInt().coerceAtLeast(1), (decoded.height * f).toInt().coerceAtLeast(1), true)
            } else decoded
            applyOrientation(ctx, uri, scaled)
        } catch (e: Exception) { null }
    }

    private fun applyOrientation(ctx: Context, uri: Uri, bmp: Bitmap): Bitmap {
        val orientation = runCatching {
            ctx.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            else -> return bmp
        }
        return runCatching { Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true) }.getOrDefault(bmp)
    }

    private const val PREFS = "translate_tool"
    fun savedPair(ctx: Context): Pair<String, String> {
        val p = ctx.getSharedPreferences(PREFS, 0)
        return (p.getString("from", "en") ?: "en") to (p.getString("to", "es") ?: "es")
    }
    fun savePair(ctx: Context, from: String, to: String) {
        ctx.getSharedPreferences(PREFS, 0).edit().putString("from", from).putString("to", to).apply()
    }
}
