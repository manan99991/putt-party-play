package com.handytools.app.tools.menu

import android.content.Context
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SpellCheckerSession
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import android.view.textservice.TextServicesManager
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Which words the phone's own dictionary knows (Gboard's, Samsung's…), so Menu Assistant never "fixes" a real word
 * into a menu word (the iPhone's UITextChecker check). Null when the phone has no spell checker: the menu reader then
 * keeps to one-letter slips.
 */
object PhoneDictionary {
    suspend fun known(ctx: Context, words: List<String>, locale: Locale = Locale.getDefault()): Set<String>? {
        if (words.isEmpty()) return emptySet()
        val tsm = ctx.getSystemService(TextServicesManager::class.java) ?: return null
        val text = words.take(400).joinToString(" ")
        return withTimeoutOrNull(5_000) {
            suspendCancellableCoroutine { cont ->
                var session: SpellCheckerSession? = null
                val listener = object : SpellCheckerSession.SpellCheckerSessionListener {
                    override fun onGetSuggestions(results: Array<out SuggestionsInfo>?) {}
                    override fun onGetSentenceSuggestions(results: Array<out SentenceSuggestionsInfo>?) {
                        val typos = HashSet<String>()
                        results?.filterNotNull()?.forEach { r ->
                            for (i in 0 until r.suggestionsCount) {
                                val s = r.getSuggestionsInfoAt(i) ?: continue
                                val at = r.getOffsetAt(i); val len = r.getLengthAt(i)
                                if (at < 0 || len <= 0 || at + len > text.length) continue
                                if ((s.suggestionsAttributes and SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO) != 0) typos += text.substring(at, at + len).lowercase()
                            }
                        }
                        runCatching { session?.close() }
                        if (cont.isActive) cont.resume(words.map { it.lowercase() }.filter { it !in typos }.toSet())
                    }
                }
                val made = runCatching { tsm.newSpellCheckerSession(null, locale, listener, true) }.getOrNull()
                session = made
                if (made == null) { if (cont.isActive) cont.resume(null) }
                else runCatching { made.getSentenceSuggestions(arrayOf(TextInfo(text)), 1) }.onFailure { if (cont.isActive) cont.resume(null) }
                cont.invokeOnCancellation { runCatching { session?.close() } }
            }
        }
    }
}
