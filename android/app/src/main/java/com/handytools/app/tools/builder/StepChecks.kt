package com.handytools.app.tools.builder

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.handytools.app.HandyApp
import com.handytools.app.tools.fitit.PdfShrink
import com.handytools.app.tools.pdf.PdfCore
import com.handytools.app.tools.pdf.PdfMarkup
import com.handytools.app.tools.power.MediaEngine
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/** What an "only if" looks at just before its step runs, and a step done on every page or line (the iPhone's holds and perform). */
internal object StepChecks {
    private val ctx: Context get() = HandyApp.instance

    /** How big the thing that was handed over is; 0 when that isn't known. */
    fun bytes(p: Payload): Long = when (p) {
        is Payload.Doc -> p.bytes.size.toLong()
        is Payload.Clip -> MediaEngine.sizeOf(ctx, p.uri)
        is Payload.Pic -> p.size
        is Payload.Words -> p.text.toByteArray().size.toLong()
    }
    /** A photo that no step had to touch goes back as the file it was, not as a new picture of it. */
    suspend fun asGiven(p: Payload): Payload {
        val u = (p as? Payload.Pic)?.from ?: return p
        return withContext(Dispatchers.IO) {
            val ext = when (ctx.contentResolver.getType(u) ?: MediaEngine.displayName(ctx, u).substringAfterLast('.', "").lowercase()) { "image/jpeg", "jpg", "jpeg" -> "jpg"; "image/png", "png" -> "png"; else -> return@withContext p }
            BuilderInputs.bytes(ctx, u)?.let { Payload.Doc(it, ext) } ?: p
        }
    }

    /** Whether a step's "only if" is true of what it's about to be given. [size]: how big the file was, when it's still the one given. */
    suspend fun holds(r: StepRule, p: Payload, size: Long = 0): Boolean = withContext(Dispatchers.Default) {
        fun picture(): Bitmap? = when { p is Payload.Pic -> p.bmp; p is Payload.Doc && p.kind == Kind.PHOTO_FILE -> BitmapFactory.decodeByteArray(p.bytes, 0, p.bytes.size); else -> null }
        suspend fun words(): String = when {
            p is Payload.Words -> p.text
            p is Payload.Doc && p.kind == Kind.PDF -> onFile(p.bytes, "pdf") { f ->
                val own = PdfMarkup.text(ctx, f)
                // A scan: its first pages are read.
                if (own.any { it.isLetter() }) own else (0 until minOf(3, PdfCore.pageCount(f))).mapNotNull { PdfCore.render(f, it, 1600) }.map { b -> PdfMarkup.ocr(b).joinToString("\n") { it.text } }.joinToString("\n")
            }
            else -> picture()?.let { b -> PdfMarkup.ocr(b).joinToString("\n") { it.text } }.orEmpty()
        }
        val yes = when (r.test) {
            StepRule.Test.SAYS -> StepRule.says(words(), r.value)
            StepRule.Test.OVER_MB -> (size.takeIf { it > 0 } ?: bytes(p).takeIf { it > 0 } ?: picture()?.let { MediaEngine.jpeg(it, 90).size.toLong() } ?: 0) > r.number * 1_000_000
            StepRule.Test.OVER_PAGES -> p is Payload.Doc && p.kind == Kind.PDF && onFile(p.bytes, "pdf") { PdfCore.pageCount(it) } > r.number
            StepRule.Test.OVER_WORDS -> words().split(Regex("\\s+")).count { it.isNotEmpty() } > r.number
            StepRule.Test.OVER_SECONDS -> when (p) { is Payload.Clip -> seconds(p.uri); is Payload.Doc -> onFile(p.bytes, p.ext) { seconds(Uri.fromFile(it)) }; else -> 0.0 } > r.number
            StepRule.Test.TALL -> picture()?.let { it.height > it.width } ?: false
        }
        yes != r.not
    }
    fun seconds(u: Uri): Double {
        val m = MediaMetadataRetriever()
        return try { m.setDataSource(ctx, u); (m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000.0 } catch (_: Exception) { 0.0 } finally { runCatching { m.release() } }
    }
    suspend fun <T> onFile(bytes: ByteArray, ext: String, use: suspend (File) -> T): T {
        val f = File.createTempFile("step-", ".$ext", ctx.cacheDir)
        return try { f.writeBytes(bytes); use(f) } finally { f.delete() }
    }

    /** A line the step has nothing to do on stays as it is. */
    suspend fun onLines(step: Step, text: String, dryRun: Boolean): Outcome {
        val out = ArrayList<String>(); var did = 0; var last: Outcome.Stopped? = null
        for (l in text.lines()) {
            kotlin.coroutines.coroutineContext.ensureActive()
            if (l.none { it.isLetterOrDigit() } || did >= 400) { out += l; continue }
            when (val r = ChainRunner.apply(step, Payload.Words(l), dryRun)) {
                is Outcome.Done -> { out += (r.value as? Payload.Words)?.text ?: return Outcome.Stopped(com.handytools.app.I18n.f("%@ couldn't finish. Try again.", step.block.title)); did++ }
                is Outcome.Stopped -> { out += l; last = r }
            }
        }
        return if (did == 0) last ?: Outcome.Stopped(com.handytools.app.I18n.f("%@ didn't find anything in that text.", step.block.title), empty = true) else Outcome.Done(Payload.Words(out.joinToString("\n")))
    }

    /** Each page is drawn, the step done on it, and its words kept findable. A page with nothing to change is kept exactly as it is, and
     *  nothing but the pages comes along: a form's answers or notes could hold what was just covered. */
    suspend fun onPages(step: Step, bytes: ByteArray, dryRun: Boolean): Outcome = withContext(Dispatchers.Default) {
        fun failed() = Outcome.Stopped(com.handytools.app.I18n.f("%@ couldn't finish. Try again.", step.block.title))
        onFile(bytes, "pdf") { src ->
            val out = File.createTempFile("pages-", ".pdf", ctx.cacheDir)
            try {
                PdfMarkup.open(ctx, src).use { doc ->
                    val own = PdfShrink.words(doc); var did = 0; var looked = 0; var last: Outcome.Stopped? = null
                    PDDocument().use { made ->
                        for (i in 0 until doc.numberOfPages) {
                            kotlin.coroutines.coroutineContext.ensureActive()
                            val page = doc.getPage(i); val shown = PdfCore.render(src, i, 1700) ?: return@onFile failed()
                            val r = ChainRunner.apply(step, Payload.Pic(shown), dryRun)
                            if (r is Outcome.Stopped && !r.empty) return@onFile r
                            if (r is Outcome.Stopped) last = r
                            if (r is Outcome.Done) looked++
                            if (r is Outcome.Stopped || (r as Outcome.Done).bare) { made.importPage(page); continue }
                            val img = when (val v = r.value) { is Payload.Pic -> v.bmp; is Payload.Doc -> BitmapFactory.decodeByteArray(v.bytes, 0, v.bytes.size); else -> null } ?: return@onFile failed()
                            val (w, h0, _) = PdfMarkup.shown(page); val same = abs(img.width.toFloat() / img.height - w / h0) < 0.01f; val h = if (same) h0 else w * img.height / img.width
                            val np = PDPage(PDRectangle(w, h)); made.addPage(np)
                            // The words are read from the changed page, so what was hidden stays hidden. A watermark hides nothing: the page's own go under it.
                            val words = if (own[i].isEmpty()) emptyList() else if (step.block == Block.WATERMARK && same) own[i]
                                else PdfMarkup.ocr(img).map { l -> PdfShrink.Word(l.text, l.box.l * w, (l.box.b - l.box.height * 0.2f) * h, 0, l.box.width * w, l.box.height * h * 0.85f) }
                            PDPageContentStream(made, np).use { cs -> cs.drawImage(JPEGFactory.createFromImage(made, img, 0.88f), 0f, 0f, w, h); if (words.isNotEmpty()) PdfShrink.lay(cs, words, h) }
                            did++
                        }
                        if (did == 0) return@onFile if (looked > 0) Outcome.Done(Payload.Doc(bytes, "pdf"), bare = true) else last ?: failed()
                        made.save(out)
                    }
                    Outcome.Done(Payload.Doc(out.readBytes(), "pdf"))
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { failed() } finally { out.delete() }
        }
    }
}
