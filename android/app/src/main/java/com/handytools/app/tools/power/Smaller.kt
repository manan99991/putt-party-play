package com.handytools.app.tools.power

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import java.io.File

/**
 * Shrinking never hands back a bigger file (23 Dec: a 15.2 MB video came back as 20.3 MB). The aim is set under what the file already
 * uses, a miss is tried again lower, and when nothing smaller comes out the person's own file is what they get, and they're told so.
 */
object Smaller {
    const val ALREADY = "It's already as small as it gets without spoiling it. This is your original."

    /** The picture's bits a second for a try: what the limit allows, but always under what the video has now. Pure, tested. [limit] 0 = no size asked for. */
    fun rate(limit: Long, bytes: Long, ms: Long, attempt: Int): Int {
        val seconds = ms / 1000.0
        val allowed = if (limit <= 0L || seconds <= 0) Double.MAX_VALUE else limit * 8.0 * 0.88 / seconds - SOUND
        val now = if (bytes <= 0L || seconds <= 0) Double.MAX_VALUE else (bytes * 8.0 / seconds - SOUND).coerceAtLeast(120_000.0) * 0.75
        val aim = minOf(allowed, now).let { if (it == Double.MAX_VALUE) 2_000_000.0 else it }
        return (aim * Math.pow(0.65, attempt.toDouble())).toInt().coerceIn(100_000, 12_000_000)
    }
    private const val SOUND = 128_000.0

    /** A made video, or the original when none came out smaller ([same]). */
    class Video(val file: File, val same: Boolean)

    /** Up to three tries with [make] (height, bits a second). Null only when the video can't be read at all. */
    suspend fun video(ctx: Context, uri: Uri, limit: Long, make: suspend (attempt: Int, height: Int, rate: Int) -> File?): Video? {
        val had = MediaEngine.sizeOf(ctx, uri); val ms = MediaEngine.videoDurationMs(ctx, uri); val tall = MediaEngine.videoHeightPx(ctx, uri)
        var best: File? = null
        for (attempt in 0 until 3) {
            val rate = rate(limit, had, ms, attempt)
            val h = com.handytools.app.tools.builder.TextTidy.videoHeight(rate)
            val out = make(attempt, if (tall == 0 || tall > h) h else 0, rate)?.takeIf { it.length() > 0L } ?: break
            val b = best; if (b == null || out.length() < b.length()) { b?.delete(); best = out } else out.delete()
            val now = best!!.length()
            if ((had <= 0L || now < had) && (limit <= 0L || now <= limit)) break
        }
        val b = best ?: return null
        // The original isn't handed on when it carries a part that a trim only hid.
        if (had <= 0L || b.length() < had || Hidden.of(ctx, uri) != null) return Video(b, false)
        b.delete(); return copy(ctx, uri)?.let { Video(it, true) }
    }

    private fun copy(ctx: Context, uri: Uri): File? = runCatching {
        val ext = MediaEngine.displayName(ctx, uri).substringAfterLast('.', "").lowercase().takeIf { it in setOf("mp4", "mov", "m4v", "3gp", "webm", "mkv") } ?: "mp4"
        File(File(ctx.cacheDir, "video-made").also { it.mkdirs() }, "tenzy-${System.nanoTime()}.$ext").also { f -> (ctx.contentResolver.openInputStream(uri) ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { i -> f.outputStream().use { i.copyTo(it) } } }
    }.getOrNull()?.takeIf { it.length() > 0L }

    /** A JPEG of [src] under [limit] and under the [had] bytes it came in with (0 = not known). */
    internal fun photo(src: Bitmap, limit: Long, had: Long): MediaEngine.Encoded = MediaEngine.shrinkToBytes(src, if (had > 0L) minOf(limit, had - 1) else limit)
}
