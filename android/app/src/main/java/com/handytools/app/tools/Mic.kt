package com.handytools.app.tools

import android.content.Context
import android.os.Build
import android.speech.SpeechRecognizer

/**
 * One place that knows who has the microphone (21 Dec, as on the iPhone): every tool that listens or records says so here
 * while it does, and everything is let go the moment the person leaves the app, so the phone's green microphone dot never
 * stays on after they've moved on. A recording is stopped and kept, not thrown away. The two listeners meant to run with
 * the screen off (Find My Phone and the Sleep Sounds night recorder) don't sign in here: they have their own notification
 * with a Stop button. Main thread.
 */
object Mic {
    private val live = LinkedHashMap<Any, () -> Unit>()

    /** [owner] has started using the microphone; [stop] lets it go (and keeps whatever was recorded). */
    fun using(owner: Any, stop: () -> Unit) { synchronized(live) { live[owner] = stop } }
    /** [owner] has let the microphone go by itself. */
    fun done(owner: Any) { synchronized(live) { live.remove(owner) } }
    val inUse: Int get() = synchronized(live) { live.size }

    /** The app went to the background: everything listening or recording stops now. */
    fun releaseAll() {
        val all = synchronized(live) { live.values.toList().also { live.clear() } }
        all.forEach { runCatching(it) }
    }
}

/**
 * Speech to text on the phone itself, or not at all. Android's ordinary recogniser may send the sound to its maker's
 * servers, even when asked to stay offline, so Tenzy never uses it: no phone recogniser, no listening.
 */
object PhoneSpeech {
    fun available(ctx: Context): Boolean =
        Build.VERSION.SDK_INT >= 31 && runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx) }.getOrDefault(false)

    /** The phone's own recogniser, or null. Main thread; the caller destroys it. */
    fun create(ctx: Context): SpeechRecognizer? =
        if (Build.VERSION.SDK_INT >= 31 && available(ctx)) runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) }.getOrNull() else null
}
