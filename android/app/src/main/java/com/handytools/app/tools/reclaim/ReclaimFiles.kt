package com.handytools.app.tools.reclaim

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.handytools.app.tools.bin.AppBin
import com.handytools.app.tools.shrink.ShrinkEngine
import java.io.File

/**
 * Free up gigabytes, files too (26 Dec, Manan: shrink many videos and images in one go, not only what's in the Gallery).
 * Big videos and JPEG photos picked from Downloads, Documents or any folder through Android's own file picker join the
 * same batch: same order, live results, compare and Keep. Keeping one puts the smaller copy in the file's own place
 * (same name, same folder) and the original in Tenzy's Recently deleted for 30 days, so nothing is lost for good.
 * Videos and photos that Android lists in the Gallery (Downloads and Documents included) are already found by the scan.
 */
object ReclaimFiles {
    /** Picked through the file picker, not the Gallery. */
    fun isFile(uri: Uri) = uri.authority != MediaStore.AUTHORITY

    /** A picked document as a batch item, with read and write kept across restarts (for resume). Null if it can't be read. */
    fun item(ctx: Context, uri: Uri): Pair<ShrinkEngine.Item, Boolean>? = runCatching {
        runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        val mime = ctx.contentResolver.getType(uri) ?: ""
        var name = ""; var size = 0L
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) { name = c.getString(0) ?: ""; size = c.getLong(1) }
        }
        val video = mime.startsWith("video/")
        if (!video && mime != "image/jpeg" && mime != "image/png") return null
        var dur = 0L; var w = 0; var h = 0
        if (video) runCatching {
            val r = android.media.MediaMetadataRetriever()
            try {
                r.setDataSource(ctx, uri)
                dur = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
                w = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                h = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            } finally { runCatching { r.release() } }
        }
        ShrinkEngine.Item(uri, size, name, 0, dur, w, h, null, mime) to video
    }.getOrNull()

    private fun saveBeside(ctx: Context, m: ShrinkEngine.Made): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 29) return false
        val v = android.content.ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, m.item.name.substringBeforeLast('.') + "." + m.file.extension)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg"); put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/")
        }
        val u = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return false
        ctx.contentResolver.openOutputStream(u)?.use { o -> m.file.inputStream().use { it.copyTo(o) } } ?: return false
        m.file.delete(); return true
    }

    /** Keeps one: the original goes to Tenzy's Recently deleted, the smaller copy takes its place. True when done. */
    fun keep(ctx: Context, m: ShrinkEngine.Made): Boolean = runCatching {
        // A different type can't go in the file's own place (a .png holding JPEG): the converted copy is saved beside it in
        // Downloads, and the PNG stays where it is (the person chose this; nothing is replaced).
        if (m.newType != null) return saveBeside(ctx, m)
        val staging = File(ctx.filesDir, "Reclaimed").also { it.mkdirs() }
        val orig = File(staging, m.item.name.ifBlank { "file" }.replace('/', '_'))
        (ctx.contentResolver.openInputStream(m.item.uri) ?: return false).use { i -> orig.outputStream().use { i.copyTo(it) } }
        if (orig.length() != m.item.bytes && m.item.bytes > 0) { orig.delete(); return false }
        (ctx.contentResolver.openOutputStream(m.item.uri, "wt") ?: return false).use { o -> m.file.inputStream().use { it.copyTo(o) } }
        AppBin.keep(ctx, "result", m.item.name, null, files = listOf(orig))
        m.file.delete()
        true
    }.getOrDefault(false)
}
