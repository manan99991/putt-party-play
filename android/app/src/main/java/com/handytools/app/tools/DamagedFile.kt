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
    /** 26 Dec (bug hunt): a whole, readable file of a kind this phone has no reader for. Never "damaged": that is only said after a real read fails. */
    const val PHOTO_KIND = "This phone can't show this kind of photo. Open it in another app, or convert it to JPG there."
    const val VIDEO_KIND = "This phone can't play this kind of video. Open it in another app, or convert it to MP4 there."
    const val SOUND_KIND = "This phone can't play this kind of recording. Open it in another app, or convert it to MP3 there."
    val KINDS = setOf(PHOTO_KIND, VIDEO_KIND, SOUND_KIND)

    /** Kinds the phone's own readers know: one of these that won't read is damaged. Any other kind that won't read is one the phone can't play. */
    private val PHONE_READS = setOf("image/jpeg", "image/png", "image/gif", "image/webp", "image/bmp", "image/heic", "image/heif", "image/avif",
        "video/mp4", "video/quicktime", "video/3gpp", "video/webm", "video/x-matroska", "audio/mp4", "audio/mpeg", "audio/aac", "audio/flac",
        "audio/ogg", "audio/opus", "audio/wav", "audio/x-wav", "audio/amr", "audio/3gpp", "audio/webm", "audio/x-matroska")

    /** What the first bytes say it is (null: they don't say; then a failed read means damaged). */
    private fun sniffed(ctx: Context, u: Uri): String? = runCatching { ctx.contentResolver.openInputStream(u)?.use { s -> val b = ByteArray(com.handytools.app.tools.power.FileSniff.HEAD); var n = 0
        while (n < b.size) { val r = s.read(b, n, b.size - n); if (r < 0) break; n += r }; val h = b.copyOf(n)
        com.handytools.app.tools.power.FileSniff.mime(h) ?: if (com.handytools.app.tools.power.FileSniff.isMp4(h)) "video/mp4" else null } }.getOrNull()

    /** A file that won't read: damaged when the phone reads its kind (or the bytes say nothing), else "this phone can't play this kind". */
    private fun unread(ctx: Context, u: Uri, mime: String, name: String, damaged: String, kind: String): String {
        val real = sniffed(ctx, u) ?: return damaged
        val family = mime.substringBefore('/')
        if (real.substringBefore('/') != family && !(family == "audio" && real.startsWith("video/"))) return damaged
        val ext = name.substringAfterLast('.', "").lowercase()
        if (family == "image" && ext in RAW && real == "image/tiff") return kind      // a camera RAW: a TIFF the phone's reader didn't take
        return if (real in PHONE_READS) damaged else kind
    }
    private val RAW = setOf("dng", "nef", "cr2", "arw", "orf", "rw2", "pef", "srw", "raf", "3fr", "erf", "kdc", "mrw", "nrw", "rwl", "sr2", "srf", "x3f")
    private val ZIPPED = setOf("xlsx", "docx", "pptx", "zip", "epub", "ods", "odt")

    /** What is wrong with [u], in words for the page; null when it can be used. */
    fun why(ctx: Context, u: Uri, mime: String, name: String): String? = when {
        mime == "image/svg+xml" -> null
        // formats-100: a Photoshop picture is read by Tenzy's own reader; JPEG XL isn't damaged, just a kind this phone can't draw.
        mime == "image/jxl" -> null
        mime.startsWith("image/") -> if (com.handytools.app.SafeBitmap.decode(ctx, u, 64) == null && com.handytools.app.tools.power.FileViewer.psdBitmap(ctx, u) == null) unread(ctx, u, mime, name, PHOTO, PHOTO_KIND) else if (DamagedPhoto.looks(ctx, u)) DamagedPhoto.SAY else null
        mime == "application/pdf" -> pdf(ctx, u) ?: if (endsWhole(ctx, u)) null else CUT
        mime.startsWith("video/") -> if (com.handytools.app.tools.power.LegacyVideo.looksOld(ctx, u) || plays(ctx, u)) stops(ctx, u, mime) else unread(ctx, u, mime, name, VIDEO, VIDEO_KIND)
        mime.startsWith("audio/") && "mid" !in mime -> if (com.handytools.app.tools.power.LegacyVideo.looksOld(ctx, u) || com.handytools.app.tools.power.LegacyVideo.soundToConvert(ctx, u) || plays(ctx, u)) stops(ctx, u, mime) else unread(ctx, u, mime, name, SOUND, SOUND_KIND)
        name.substringAfterLast('.', "").lowercase() in ZIPPED -> if (opens(ctx, u)) null else FILE
        else -> null
    }

    private fun pdf(ctx: Context, u: Uri): String? = try { (ctx.contentResolver.openFileDescriptor(u, "r") ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { PdfRenderer(it).close() }; null }
        catch (_: SecurityException) { LOCKED }
        catch (_: Throwable) {
            // The tools read a PDF their own way too, which mends small faults the phone's reader stops at.
            com.handytools.app.tools.pdf.PdfCore.init(ctx)
            try { if ((ctx.contentResolver.openInputStream(u) ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { s -> com.tom_roush.pdfbox.pdmodel.PDDocument.load(s).use { it.numberOfPages } } > 0) null else PDF }
            catch (_: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) { LOCKED } catch (_: Throwable) { PDF }
        }

    /** Every whole PDF says where it ends, close to the end. A little may come after it. */
    private fun endsWhole(ctx: Context, u: Uri): Boolean = runCatching { (ctx.contentResolver.openFileDescriptor(u, "r") ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { d ->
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
            (ctx.contentResolver.openInputStream(u) ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { i -> f.outputStream().use { i.copyTo(it) } }; ZipFile(f).close(); true
        } catch (_: Throwable) { false } finally { f.delete() }
    }
}
