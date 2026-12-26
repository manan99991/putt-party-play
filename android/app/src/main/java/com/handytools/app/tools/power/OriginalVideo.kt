package com.handytools.app.tools.power

import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

/** Finds the phone's own copy of a picked video, so "save and bin the original" bins the right one or nothing at all. */
object OriginalVideo {
    /** The library number inside a picker address, or null when the address isn't one from this phone's library. Pure. */
    fun idIn(address: String): Long? {
        if (!address.startsWith("content://media/")) return null
        if ("/picker" in address && "com.android.providers.media.photopicker" !in address) return null     // a cloud photo app's
        return address.substringBefore('?').substringAfterLast('/').toLongOrNull()
    }

    /** The library's address for [picked], only when its size matches to the byte. */
    fun find(ctx: Context, picked: Uri): Uri? = runCatching {
        val id = idIn(picked.toString()) ?: return null
        val lib = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
        val size = MediaEngine.sizeOf(ctx, picked)
        ctx.contentResolver.query(lib, arrayOf(MediaStore.Video.Media.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && size > 0 && c.getLong(0) == size) lib else null
        }
    }.getOrNull()

    /** Android's own question before anything moves to its bin (kept there 30 days). */
    fun binRequest(ctx: Context, video: Uri): IntentSender? =
        if (Build.VERSION.SDK_INT >= 30) runCatching { MediaStore.createTrashRequest(ctx.contentResolver, listOf(video), true).intentSender }.getOrNull() else null
}
