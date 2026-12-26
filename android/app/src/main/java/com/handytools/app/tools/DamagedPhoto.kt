package com.handytools.app.tools

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri

/**
 * A photo whose file was cut off early (a broken download, a full card). The phone still "opens" it, as an empty grey or black box, and a tool
 * then worked on nothing: Identify called one "Sky 83%" (23 Dec).
 */
object DamagedPhoto {
    const val SAY = "This photo is damaged: most of the picture is missing from the file. Try another copy of it."

    /** A JPEG with far fewer bytes than even an empty picture of its size needs. Pure. */
    fun cutOff(jpeg: Boolean, bytes: Long, w: Int, h: Int): Boolean = jpeg && bytes > 0 && w > 0 && h > 0 && w.toLong() * h > 40_000 && bytes < w.toLong() * h / 220

    fun looks(ctx: Context, uri: Uri): Boolean = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        val bytes = ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        cutOff(o.outMimeType == "image/jpeg", bytes, o.outWidth, o.outHeight)
    }.getOrDefault(false)
}
