package com.handytools.app.tools.builder

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.handytools.app.tools.pdf.PdfMarkup
import com.handytools.app.tools.power.MediaEngine
import com.handytools.app.tools.power.ScrubberEngine
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.UUID

/** Measuring each side of a "Show it once" example, and really doing it to the first (the iPhone's ShowOnceFacts). All on the phone. */
internal object ShowOnceWork {
    class Answer(val chain: Chain, val unsure: String?, val made: Payload?, val agrees: Boolean)
    /** [answer], or [why] there is none. */
    class Found(val answer: Answer? = null, val why: String? = null)

    /** Anything a tool takes, from a picked file; null when it can't be read. */
    suspend fun open(ctx: Context, u: Uri): Payload? = withContext(Dispatchers.IO) {
        val name = MediaEngine.displayName(ctx, u); val ext = name.substringAfterLast('.', "").lowercase()
        val mime = ctx.contentResolver.getType(u) ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: ""
        fun bytes() = BuilderInputs.bytes(ctx, u)
        when {
            mime == "image/gif" -> bytes()?.let { Payload.Doc(it, "gif") }
            mime == "image/jpeg" || mime == "image/png" -> bytes()?.let { Payload.Doc(it, if (mime == "image/png") "png" else "jpg") }
            mime.startsWith("image/") -> com.handytools.app.SafeBitmap.decode(ctx, u, 4096)?.let { Payload.Pic(it, u, MediaEngine.sizeOf(ctx, u)) }
            mime.startsWith("video/") -> Payload.Clip(u)
            mime.startsWith("audio/") -> bytes()?.let { Payload.Doc(it, BuilderInputs.audioExt(ctx, u)) }
            mime == "application/pdf" -> bytes()?.let { Payload.Doc(it, "pdf") }
            ext == "csv" || ext == "tsv" || mime == "text/csv" || mime == "text/comma-separated-values" -> bytes()?.let { Payload.Doc(it, "csv") }
            mime.startsWith("text/") -> bytes()?.let { Payload.Words(it.decodeToString()) }
            else -> BuilderInputs.richDocumentText(ctx, u, name)?.takeIf { it.isNotBlank() }?.let { Payload.Words(it) }
        }
    }

    suspend fun facts(ctx: Context, p: Payload): ShowOnce.Facts = withContext(Dispatchers.Default) {
        when (p) {
            is Payload.Words -> ShowOnce.Facts(Kind.TEXT, text = p.text, lang = language(p.text))
            is Payload.Clip -> film(ctx, p.uri)
            is Payload.Pic -> {
                val f = ShowOnce.Facts(Kind.IMAGE, bytes = p.size, width = p.bmp.width, height = p.bmp.height, ext = p.from?.let { MediaEngine.displayName(ctx, it).substringAfterLast('.', "").lowercase() }.orEmpty())
                look(p.bmp, p.from?.let { u -> BuilderInputs.bytes(ctx, u) }?.let { f.copy(hasPlace = place(it)) } ?: f)
            }
            is Payload.Doc -> {
                val f = ShowOnce.Facts(p.kind, p.ext.lowercase(), p.bytes.size.toLong())
                when (p.kind) {
                    Kind.PHOTO_FILE -> {
                        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(p.bytes, 0, p.bytes.size, o)
                        val side = runCatching { ExifInterface(p.bytes.inputStream()).rotationDegrees % 180 != 0 }.getOrDefault(false)      // as it's seen, not as it's stored
                        var n = 1; while (maxOf(o.outWidth, o.outHeight) / (n * 2) >= 1600) n *= 2
                        val g = f.copy(width = if (side) o.outHeight else o.outWidth, height = if (side) o.outWidth else o.outHeight, hasPlace = place(p.bytes))
                        BitmapFactory.decodeByteArray(p.bytes, 0, p.bytes.size, BitmapFactory.Options().apply { inSampleSize = n })?.let { look(it, g) } ?: g
                    }
                    Kind.PDF -> StepChecks.onFile(p.bytes, "pdf") { file ->
                        try {
                            PdfMarkup.open(ctx, file).use { doc ->
                                val pages = (1..minOf(doc.numberOfPages, 300)).map { i -> PDFTextStripper().apply { startPage = i; endPage = i }.getText(doc) }
                                val t = pages.joinToString("\n").take(60_000); f.copy(pages = pages, text = t, lang = language(t))
                            }
                        } catch (_: PdfMarkup.Locked) { f.copy(locked = true) } catch (_: Exception) { f }
                    }
                    Kind.AUDIO -> f.copy(seconds = StepChecks.onFile(p.bytes, p.ext) { StepChecks.seconds(Uri.fromFile(it)) }, sound = true)
                    else -> if (p.ext.lowercase() in listOf("csv", "tsv", "txt")) f.copy(text = p.bytes.decodeToString().take(40_000)) else f
                }
            }
        }
    }
    private fun place(b: ByteArray) = runCatching { ExifInterface(b.inputStream()).latLong != null }.getOrDefault(false)
    private suspend fun language(t: String): String? = if (t.split(Regex("[^\\p{L}]+")).count { it.isNotEmpty() } < 4 && t.none { it.code > 0x2E80 }) null
        else runCatching { LanguageIdentification.getClient().identifyLanguage(t.take(2_000)).await() }.getOrNull()?.takeIf { it != "und" }
    /** Faces, words and see-through parts. Small: enough to tell the two sides apart. */
    private suspend fun look(b: Bitmap, f: ShowOnce.Facts): ShowOnce.Facts {
        val t = PdfMarkup.ocr(b).joinToString("\n") { it.text }
        return f.copy(faces = runCatching { ScrubberEngine.detectFaces(b).size }.getOrDefault(0), seeThrough = clear(b), text = t, lang = language(t))
    }
    /** At least a twentieth of the picture can be seen through. Having room for it (every PNG does) isn't enough. */
    fun clear(b: Bitmap): Boolean {
        if (!b.hasAlpha()) return false
        val n = 48; val s = Bitmap.createScaledBitmap(b, n, n, true); var k = 0
        for (y in 0 until n) for (x in 0 until n) if (Color.alpha(s.getPixel(x, y)) < 128) k++
        return k > n * n / 20
    }
    private fun film(ctx: Context, u: Uri): ShowOnce.Facts {
        val f = ShowOnce.Facts(Kind.VIDEO, "mp4", MediaEngine.sizeOf(ctx, u)); val m = MediaMetadataRetriever()
        return try {
            m.setDataSource(ctx, u)
            fun n(k: Int) = m.extractMetadata(k)?.toIntOrNull() ?: 0
            val w = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH); val h = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT); val side = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0
            f.copy(width = if (side) h else w, height = if (side) w else h, seconds = n(MediaMetadataRetriever.METADATA_KEY_DURATION) / 1000.0, sound = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != null)
        } catch (_: Exception) { f } finally { runCatching { m.release() } }
    }

    /** The whole of it: what changed, the steps, and those steps run on the "before" (nothing kept, nothing sent, no list added to). */
    suspend fun work(ctx: Context, before: Payload, after: Payload): Found {
        val a = facts(ctx, before); val b = facts(ctx, after); val r = ShowOnce.read(a, b)
        if (r.steps.isEmpty()) return Found(why = r.unsure ?: ShowOnce.NONE)
        val c = Chain(UUID.randomUUID().toString(), "", r.steps).let { it.copy(name = ChainPlanner.autoName(it)) }
        if (c.problem(before.kind) != null) return Found(why = ShowOnce.NONE)
        // A password has to be typed first; there is nothing to try yet.
        if (r.steps.any { it.block == Block.PDF_LOCK }) return Found(Answer(c, r.unsure, null, false))
        val run = ChainRunner.report(c, before, dryRun = true); val made = run.result?.takeIf { run.completed } ?: return Found(Answer(c, r.unsure, null, false))
        return Found(Answer(c, r.unsure, made, ShowOnce.agrees(facts(ctx, made), b, a)))
    }
}
