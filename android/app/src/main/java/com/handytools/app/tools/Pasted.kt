package com.handytools.app.tools

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.SafeBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * What a Paste button hands over, the same on every page (21 Dec): copied words or a copied link go in as they are, and a
 * copied screenshot or photo is read for its words. Before, only Scam Check read pictures; everywhere else a copied
 * screenshot pasted its own address ("content://media/…") or nothing at all. Read on the phone, nothing sent.
 */
sealed class Pasted {
    data class Words(val text: String) : Pasted()
    data class Picture(val uri: Uri) : Pasted()
    object Nothing : Pasted()

    companion object {
        enum class Is { WORDS, PICTURE, NOTHING }

        /** Which it is, from what the clipboard says. Pure. [text] is the clip's own words, [address] its link or file address. */
        fun kind(imageType: Boolean, text: String?, address: String?): Is {
            val file = address != null && (address.startsWith("content:", true) || address.startsWith("file:", true))
            return when {
                file && imageType -> Is.PICTURE
                !text.isNullOrBlank() && !text.trim().startsWith("content://") -> Is.WORDS
                address != null && !file && address.isNotBlank() -> Is.WORDS       // a link some browsers copy as an address
                file -> Is.PICTURE                                                  // no type given: try to read it
                else -> Is.NOTHING
            }
        }

        fun read(ctx: Context): Pasted {
            val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return Nothing
            val clip = runCatching { cm.primaryClip }.getOrNull()?.takeIf { it.itemCount > 0 } ?: return Nothing
            val item = clip.getItemAt(0)
            val text = (item.text ?: item.htmlText?.let { android.text.Html.fromHtml(it, android.text.Html.FROM_HTML_MODE_COMPACT) })?.toString()
            return when (kind(clip.description?.hasMimeType("image/*") == true, text, item.uri?.toString())) {
                Is.WORDS -> Words((text?.takeIf { it.isNotBlank() } ?: item.uri.toString()).trim())
                // A copied text file still gives its words.
                Is.PICTURE -> if (clip.description?.hasMimeType("text/*") == true && clip.description?.hasMimeType("image/*") != true)
                    item.coerceToText(ctx)?.toString()?.takeIf { it.isNotBlank() && !it.startsWith("content://") }?.let { Words(it.trim()) } ?: Picture(item.uri) else Picture(item.uri)
                Is.NOTHING -> Nothing
            }
        }

        /** The words on a picture, read on the phone. Empty when there are none or it can't be opened. */
        suspend fun wordsIn(ctx: Context, picture: Uri): String = withContext(Dispatchers.IO) {
            val bmp = SafeBitmap.decode(ctx, picture, 2560) ?: return@withContext ""
            val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try { ReadingOrder.of(reader.process(InputImage.fromBitmap(bmp, 0)).await()).trim() } catch (_: Throwable) { "" } finally { reader.close(); bmp.recycle() }
        }

        /** Everything a Paste button needs: the words, whatever was copied. Null when nothing was copied; "" when a copied picture has no words. */
        suspend fun words(ctx: Context): String? = when (val p = read(ctx)) {
            is Words -> p.text
            is Picture -> wordsIn(ctx, p.uri)
            Nothing -> null
        }

        const val EMPTY = "Nothing to paste yet. Copy some text, a link or a screenshot first."
        const val NO_WORDS = "No words found in that picture. Try a sharper one."
    }
}
