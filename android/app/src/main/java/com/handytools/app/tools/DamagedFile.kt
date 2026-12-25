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
}
