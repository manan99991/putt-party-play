package com.handytools.app.tools

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import androidx.core.content.FileProvider
import java.io.File

/**
 * Copy, for a text of any length (25 Dec: Copy did nothing on a long result). Android hands the clipboard over in one message of at most
 * 1 MB, and a longer text is refused with an error that was swallowed, so nothing was copied. A text that fits goes as it is; a longer
 * one is written to a file Tenzy keeps and copied as that file, which every text box reads back in full when it pastes (Android reads a
 * text file on the clipboard as its text). Either way the whole of it is copied, and the person is told so.
 */
object LongCopy {
    /** Characters that always fit in the clipboard's one message (two bytes each, with room to spare for the rest of it). */
    const val FITS = 100_000

    enum class Way { TEXT, FILE }
    fun way(text: String): Way = if (text.length <= FITS) Way.TEXT else Way.FILE

    /** Where a long text is kept for pasting: one file, replaced by the next long copy. */
    fun write(dir: File, text: String): File { dir.mkdirs(); val f = File(dir, "copied.txt"); f.writeText(text, Charsets.UTF_8); return f }

    /** Copies [text] whole. True when it's on the clipboard. */
    fun copy(ctx: Context, label: CharSequence?, text: CharSequence?): Boolean {
        val s = text?.toString().orEmpty(); val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return false
        if (way(s) == Way.TEXT && runCatching { cm.setPrimaryClip(ClipData.newPlainText(label, s)) }.isSuccess) return true
        return runCatching {
            val f = write(File(ctx.cacheDir, "copy"), s)
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
            cm.setPrimaryClip(ClipData(ClipDescription(label, arrayOf(ClipDescription.MIMETYPE_TEXT_PLAIN)), ClipData.Item(uri)))
        }.isSuccess
    }
}
