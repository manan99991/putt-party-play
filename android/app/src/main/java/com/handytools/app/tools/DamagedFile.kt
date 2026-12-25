package com.handytools.app.tools

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.media.MediaExtractor
import android.net.Uri
import java.io.File
import java.util.zip.ZipFile

/** A file of any kind that can't be used: a download that broke off, a card that failed. Said on the share page, where no tool that needs it is offered. */
object DamagedFile {
    const val PHOTO = "This photo is damaged and can't be opened."
    const val PDF = "This PDF is damaged and can't be opened."
    const val VIDEO = "This video is damaged and can't be played."
    const val SOUND = "This recording is damaged and can't be played."
    const val FILE = "This file is damaged and can't be opened."
    /** It opens, but it stops part of the way: a download that broke off. */ const val CUT = "This file is damaged: part of it is missing. Try another copy of it."
    const val LOCKED = "This PDF is locked with a password."
    /** 25 Dec: noise inside the pictures passes every quick look; only decoding them through finds it. */
    const val INSIDE = "This video is damaged inside its pictures, so nothing could be saved from it. Try another copy of it."
    const val FROM = "This video is damaged from %@ on. Here's what could be saved: everything before it."
    /** Said when nothing at all could be made: never promise a saved part that isn't there. */
    const val FROM_NONE = "This video is damaged from %@ on, so nothing could be made from it. Try another copy of it."
    private val ZIPPED = setOf("xlsx", "docx", "pptx", "zip", "epub", "ods", "odt")

    /** What is wrong with [u], in words for the page; null when it can be used. */
    fun why(ctx: Context, u: Uri, mime: String, name: String): String? = when {
        mime == "image/svg+xml" -> null
        mime.startsWith("image/") -> if (com.handytools.app.SafeBitmap.decode(ctx, u, 64) == null) PHOTO else if (DamagedPhoto.looks(ctx, u)) DamagedPhoto.SAY else null
        mime == "application/pdf" -> pdf(ctx, u) ?: if (endsWhole(ctx, u)) null else CUT
        mime.startsWith("video/") -> if (com.handytools.app.tools.power.LegacyVideo.looksOld(ctx, u) || plays(ctx, u)) stops(ctx, u, mime) else VIDEO
        mime.startsWith("audio/") && "mid" !in mime -> if (com.handytools.app.tools.power.LegacyVideo.looksOld(ctx, u) || plays(ctx, u)) stops(ctx, u, mime) else SOUND
        name.substringAfterLast('.', "").lowercase() in ZIPPED -> if (opens(ctx, u)) null else FILE
        else -> null
    }

    private fun pdf(ctx: Context, u: Uri): String? = try { ctx.contentResolver.openFileDescriptor(u, "r")!!.use { PdfRenderer(it).close() }; null }
        catch (_: SecurityException) { LOCKED }
        catch (_: Throwable) {
            // The tools read a PDF their own way too, which mends small faults the phone's reader stops at.
            com.handytools.app.tools.pdf.PdfCore.init(ctx)
            try { if (ctx.contentResolver.openInputStream(u)!!.use { s -> com.tom_roush.pdfbox.pdmodel.PDDocument.load(s).use { it.numberOfPages } } > 0) null else PDF }
            catch (_: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) { LOCKED } catch (_: Throwable) { PDF }
        }

    /** Every whole PDF says where it ends, close to the end. A little may come after it. */
    private fun endsWhole(ctx: Context, u: Uri): Boolean = runCatching { ctx.contentResolver.openFileDescriptor(u, "r")!!.use { d ->
        val c = java.io.FileInputStream(d.fileDescriptor).channel; val n = minOf(16_384L, c.size()).toInt(); val b = java.nio.ByteBuffer.allocate(n); c.position(c.size() - n); while (b.hasRemaining() && c.read(b) > 0) { }
        String(b.array(), Charsets.ISO_8859_1).let { "%%EOF" in it || "startxref" in it } } }.getOrDefault(true)

    /** An MP4, MOV or M4A lists every piece it should have; the last one is looked for. */
    private fun stops(ctx: Context, u: Uri, mime: String): String? {
        if (listOf("mp4", "quicktime", "3gpp", "m4a", "m4v").none { it in mime }) return null
        val x = MediaExtractor()
        return try { x.setDataSource(ctx, u, null); val room = java.nio.ByteBuffer.allocate(4_000_000)
            val missing = (0 until x.trackCount).any { t -> val f = x.getTrackFormat(t); val long = if (f.containsKey(android.media.MediaFormat.KEY_DURATION)) f.getLong(android.media.MediaFormat.KEY_DURATION) else 0L
                val kind = f.getString(android.media.MediaFormat.KEY_MIME).orEmpty(); if (long < 500_000 || !kind.startsWith("video/") && !kind.startsWith("audio/")) return@any false
                x.selectTrack(t); x.seekTo(long, MediaExtractor.SEEK_TO_PREVIOUS_SYNC); val n = runCatching { x.readSampleData(room, 0) }.getOrElse { if (it is IllegalArgumentException) 1 else -1 }; x.unselectTrack(t); n < 0 }
            if (missing) CUT else null
        } catch (_: Throwable) { null } finally { x.release() }
    }

    /** There is a track in it, and the first piece of one can be read. A sound the extractor doesn't know may still play, so the player is asked last. */
    private fun plays(ctx: Context, u: Uri): Boolean {
        val x = MediaExtractor()
        val read = try { x.setDataSource(ctx, u, null)
            val room = java.nio.ByteBuffer.allocate(4_000_000)
            (0 until x.trackCount).any { t -> x.selectTrack(t); val n = runCatching { x.readSampleData(room, 0) }.getOrElse { if (it is IllegalArgumentException) 1 else -1 }; x.unselectTrack(t); n > 0 }
        } catch (_: Throwable) { false } finally { x.release() }
        if (read) return true
        val p = android.media.MediaPlayer()
        return try { p.setDataSource(ctx, u); p.prepare(); p.duration > 0 } catch (_: Throwable) { false } finally { p.release() }
    }

    private fun opens(ctx: Context, u: Uri): Boolean {
        val f = File(ctx.cacheDir, "look-${System.nanoTime()}.zip")
        return try {
            val size = ctx.contentResolver.openAssetFileDescriptor(u, "r")?.use { it.length } ?: -1L
            if (size > 200_000_000L || size > ctx.cacheDir.usableSpace / 2) return true      // too big to look through; opening it will tell
            ctx.contentResolver.openInputStream(u)!!.use { i -> f.outputStream().use { i.copyTo(it) } }; ZipFile(f).close(); true
        } catch (_: Throwable) { false } finally { f.delete() }
    }

    /** After a video job made nothing: what's wrong in plain words — the quick look first, then the pictures decoded through. Null: nothing wrong found. */
    fun afterFail(ctx: Context, u: Uri, mime: String): String? {
        why(ctx, u, mime, "")?.let { return it }
        if (!mime.startsWith("video/")) return null
        val at = breaksAt(ctx, u) ?: return null
        return if (at >= 1_000L) com.handytools.app.I18n.f(FROM_NONE, clock(at)) else com.handytools.app.I18n.t(INSIDE)
    }

    fun clock(ms: Long): String { val t = ms / 1000; return if (t >= 3600) "%d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60) else "%d:%02d".format(t / 60, t % 60) }

    /**
     * Decodes the picture through (for at most [budgetMs]) and says where it stops decoding, in ms from the start; null when every picture
     * decodes (or there's no time to find out). A stretch of noise inside the pictures makes the decoder fail or drop the pictures after it.
     */
    fun breaksAt(ctx: Context, u: Uri, budgetMs: Long = 25_000L): Long? {
        val x = MediaExtractor(); var codec: android.media.MediaCodec? = null
        var first = 0L; var lastGood = 0L; var started = false
        try {
            x.setDataSource(ctx, u, null)
            val t = (0 until x.trackCount).firstOrNull { x.getTrackFormat(it).getString(android.media.MediaFormat.KEY_MIME).orEmpty().startsWith("video/") } ?: return null
            val f = x.getTrackFormat(t); x.selectTrack(t)
            first = x.sampleTime.coerceAtLeast(0L); lastGood = first
            val c = android.media.MediaCodec.createDecoderByType(f.getString(android.media.MediaFormat.KEY_MIME)!!); codec = c
            c.configure(f, null, null, 0); c.start(); started = true
            val info = android.media.MediaCodec.BufferInfo(); val end = System.currentTimeMillis() + budgetMs
            var fed = 0; var out = 0; var inputDone = false; var lastFed = first
            while (System.currentTimeMillis() < end) {
                if (!inputDone) {
                    val i = c.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = c.getInputBuffer(i)!!
                        val n = try { x.readSampleData(buf, 0) } catch (_: Throwable) { return (lastGood - first) / 1000 }
                        if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                        else { lastFed = x.sampleTime; c.queueInputBuffer(i, 0, n, x.sampleTime, 0); fed++; x.advance() }
                    }
                }
                val o = c.dequeueOutputBuffer(info, 10_000)
                if (o >= 0) {
                    if (info.size > 0) { out++; lastGood = maxOf(lastGood, info.presentationTimeUs) }
                    c.releaseOutputBuffer(o, false)
                    if (info.flags and android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        // Every picture fed came out, but for the few a decoder may hold back or merge.
                        return if (fed > 10 && out < fed * 9 / 10) (lastGood - first) / 1000 else null
                    }
                }
                // Fed far ahead with nothing coming back: the decoder has given up on what it was given.
                if (fed - out > 120 && lastFed - lastGood > 4_000_000L) return (lastGood - first) / 1000
            }
            return null
        } catch (_: android.media.MediaCodec.CodecException) { return if (started) (lastGood - first) / 1000 else null
        } catch (_: IllegalStateException) { return if (started) (lastGood - first) / 1000 else null
        } catch (_: Throwable) { return null
        } finally { runCatching { codec?.stop() }; runCatching { codec?.release() }; x.release() }
    }
}
