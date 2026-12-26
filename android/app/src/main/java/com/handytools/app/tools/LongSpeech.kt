package com.handytools.app.tools

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.handytools.app.tools.audio.AudioCore
import com.handytools.app.tools.audio.AudioMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

/** A text of any length into one sound file. The phone's voice takes some 4,000 letters at a time: a longer text is spoken in parts and joined, never cut. */
object LongSpeech {
    /** [text] in pieces of at most [most] letters, broken between sentences, else between words. Nothing is left out. Pure. */
    fun parts(text: String, most: Int): List<String> {
        val out = ArrayList<String>(); var rest = text.trim()
        while (rest.length > most) {
            val head = rest.substring(0, most); val least = most / 2
            val at = listOf(Regex("\\n+"), Regex("[.!?。！？…][\"”’)]*\\s"), Regex("[,;:]\\s"), Regex("\\s")).firstNotNullOfOrNull { r -> r.findAll(head).lastOrNull { it.range.last >= least }?.let { it.range.last + 1 } }
                ?: (if (Character.isHighSurrogate(head.last())) most - 1 else most)
            out += rest.substring(0, at).trim(); rest = rest.substring(at).trim()
        }
        if (rest.isNotEmpty()) out += rest
        return out.filter { it.isNotEmpty() }
    }

    /** A stand-in for the phone's voice, for the tests: speaks one part into the file. */
    internal var stand: ((String, File) -> Boolean)? = null

    /** A .wav when it is one part, an .m4a when there were several (hours of .wav would fill the phone). Null when the phone has no voice, or any part didn't come. */
    suspend fun make(ctx: Context, text: String, rate: Float = 1f, name: String = "Tenzy", most: Int = (runCatching { TextToSpeech.getMaxSpeechInputLength() }.getOrDefault(4000) - 100).coerceAtLeast(500), done: (Int, Int) -> Unit = { _, _ -> }): File? {
        val pieces = parts(text, most); if (pieces.isEmpty()) return null
        val made = ArrayList<File>(); var voice: TextToSpeech? = null; val stamp = System.nanoTime()
        try {
            val fake = stand
            if (fake == null) voice = withContext(Dispatchers.Main) { withTimeoutOrNull(30_000L) { suspendCancellableCoroutine<TextToSpeech?> { c -> var t: TextToSpeech? = null; t = TextToSpeech(ctx.applicationContext) { s -> if (c.isActive) c.resume(t.takeIf { s == TextToSpeech.SUCCESS }) } } } } ?: return null.also { android.util.Log.w("LongSpeech", "no voice") }
            runCatching { voice?.setSpeechRate(rate) }
            for ((i, p) in pieces.withIndex()) {
                val f = File(ctx.cacheDir, "speech-$stamp-$i.wav"); made += f
                val speaker = voice; val ok = if (fake != null) fake(p, f) else if (speaker == null) false else withTimeoutOrNull(180_000L) { suspendCancellableCoroutine<Boolean> { c ->
                    speaker.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}
                        override fun onDone(id: String?) { if (id == "p$i" && c.isActive) c.resume(true) }
                        @Deprecated("Deprecated in Java") override fun onError(id: String?) { if (id == "p$i" && c.isActive) c.resume(false) }
                        override fun onError(id: String?, code: Int) { if (id == "p$i" && c.isActive) c.resume(false) }
                    })
                    if (speaker.synthesizeToFile(p, Bundle(), f, "p$i") != TextToSpeech.SUCCESS && c.isActive) c.resume(false)
                } } ?: false
                if (!ok || f.length() <= 44) { android.util.Log.w("LongSpeech", "part ${i + 1} of ${pieces.size}: $ok, ${f.length()} bytes"); return null }
                done(i + 1, pieces.size)
            }
            if (made.size == 1) return File(ctx.cacheDir, "$name-$stamp.wav").also { made[0].copyTo(it, overwrite = true) }
            return withContext(Dispatchers.Default) { AudioCore.render(ctx, made.map { AudioCore.Piece(Uri.fromFile(it)) }, File(ctx.cacheDir, "$name-$stamp.m4a"), AudioMath.Format.M4A, bitRate = 64_000, channels = 1) }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { return null } finally { made.forEach { it.delete() }; runCatching { voice?.shutdown() } }
    }
}
