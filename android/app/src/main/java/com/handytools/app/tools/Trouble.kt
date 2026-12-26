package com.handytools.app.tools

import android.content.Context
import android.net.Uri
import com.handytools.app.I18n
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay

/**
 * Tells a job that stands still from one that is only slow. [stuck] is asked now and then with something that changes whenever the job gets
 * anywhere (a count, a file's size). However long the whole job takes, it is stuck only after [LIMIT] with no change at all. Time in which
 * nobody asked (Tenzy was paused by the phone) doesn't count.
 */
class StillMoving(private val limit: Long = LIMIT, private val clock: () -> Long = android.os.SystemClock::uptimeMillis) {
    private var mark: Any? = null; private var quiet = 0L; private var asked = clock()
    fun stuck(now: Any?): Boolean {
        val t = clock(); val gone = (t - asked).coerceIn(0, 2_000); asked = t
        if (now != mark) { mark = now; quiet = 0 } else quiet += gone
        return quiet >= limit
    }
    companion object {
        /**
         * Ten minutes without a single step. An export stands still for some 20 seconds while it is finished off, the same for 90 seconds of film as for
         * 30 minutes (measured 24 Dec), so nothing that works comes near it. The tests make it shorter.
         */
        @Volatile var LIMIT = 600_000L
    }
}

/** What stopped the last film or recording, kept until the page that asked for it says so. The file itself is only ever read. */
object Trouble {
    @Volatile private var words: String? = null; @Volatile private var at = 0L

    /** A job on [from] stood still and was given up. */
    fun stood(ctx: Context, from: List<Uri>) {
        // Pieces Tenzy made on the way have names nobody knows.
        val theirs = from.distinct().filter { u -> u.scheme != "file" || !u.path.orEmpty().startsWith(ctx.cacheDir.path) }
        val ask = theirs.ifEmpty { picked }
        val which = if (ask.size == 1) ask[0] else ask.firstOrNull { broken(ctx, it) }
        words = if (which != null) I18n.f("“%@” looks damaged: Tenzy got stuck part of the way through it. Your original hasn't been changed. Try another copy of it.", com.handytools.app.tools.power.MediaEngine.displayName(ctx, which))
            else if (ask.isEmpty()) I18n.t("This file looks damaged: Tenzy got stuck part of the way through it. Try another one.")
            else I18n.t("One of these files looks damaged: Tenzy got stuck part of the way through it. Your originals haven't been changed.")
        at = System.currentTimeMillis(); android.util.Log.w("Trouble", "given up: $words")
    }
    /** What the person last gave a tool, for the pages that work on a copy of it. */
    @Volatile var picked: List<Uri> = emptyList()

    /** Which of several it was: pieces in it that hold nothing, or a list of pieces that ends too soon. */
    internal fun broken(ctx: Context, u: Uri): Boolean = runCatching { android.media.MediaExtractor().run { try {
        setDataSource(ctx, u, null); val t = (0 until trackCount).firstOrNull { getTrackFormat(it).getString(android.media.MediaFormat.KEY_MIME).orEmpty().startsWith("video/") } ?: return@run false
        val long = getTrackFormat(t).let { if (it.containsKey(android.media.MediaFormat.KEY_DURATION)) it.getLong(android.media.MediaFormat.KEY_DURATION) else 0L }
        selectTrack(t); val room = java.nio.ByteBuffer.allocate(8_000_000); var last = 0L; var seen = 0; var hollow = 0
        while (seen < 50_000) { val n = readSampleData(room, 0); if (n < 0) break; seen++; last = maxOf(last, sampleTime); if ((4 until minOf(n, 68)).none { room.get(it) != 0.toByte() && (it > 4 || room.get(it) != 1.toByte()) }) hollow++; if (!advance()) break }
        hollow > 0 || long > 1_000_000 && last < long * 9 / 10 } finally { release() } } }.getOrDefault(true)

    /** One is waiting to be said: another try at the same thing would only stand still again. */
    val now: Boolean get() = words != null && System.currentTimeMillis() - at < 600_000
    /** What to say instead of the usual line, once. */
    fun take(): String? = words.takeIf { now }.also { words = null }
    fun over() { words = null }

    private val away = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Runs [work], which calls its step as it gets on. Null when it stood still: then it's left behind, even if the phone's reader never comes back. */
    suspend fun <T : Any> watch(ctx: Context, from: List<Uri>, work: suspend (step: () -> Unit) -> T?): T? {
        val steps = java.util.concurrent.atomic.AtomicLong(); val still = StillMoving(); val job = away.async { work { steps.incrementAndGet() } }
        try { while (!job.isCompleted) { if (still.stuck(steps.get())) { stood(ctx, from); return null }; delay(50) }; return job.await() } finally { if (!job.isCompleted) job.cancel() }
    }
}
