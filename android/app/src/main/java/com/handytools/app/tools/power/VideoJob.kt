package com.handytools.app.tools.power

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/** One video or sound export, run to its end. Stopping the job that waits for it stops the export too. */
@OptIn(UnstableApi::class)
object VideoJob {
    /** The library gives up by itself after 10 seconds without a finished frame, which a slow or busy phone passes on a heavy effect while still
     *  working. It is told to wait longer than [com.handytools.app.tools.StillMoving] does, so that one rule decides, and can say which file it was. */
    const val PATIENCE_MS = 600_000L
    const val STUCK = "it stopped part of the way"
    /** The films and sounds an export reads. */
    fun sources(c: Composition): List<android.net.Uri> = c.sequences.flatMap { q -> q.editedMediaItems }.mapNotNull { it.mediaItem.localConfiguration?.uri }

    /** [start] builds and starts the export with the listener it's given. Null when it worked, otherwise why it didn't. */
    suspend fun run(ctx: android.content.Context, /** What it reads, to say which is damaged. */ from: List<android.net.Uri>, /** Where it writes: a file that grows is a job that moves. */ out: java.io.File, progress: (Float) -> Unit, start: (Transformer.Listener) -> Transformer): String? = withContext(Dispatchers.Main) {
        coroutineScope {
            var t: Transformer? = null; var giveUp: (() -> Unit)? = null
            val ticker = launch {
                val h = ProgressHolder()
                val still = com.handytools.app.tools.StillMoving()
                while (true) { delay(300); t?.let {
                    if (it.getProgress(h) == Transformer.PROGRESS_STATE_AVAILABLE) progress(h.progress / 100f)
                    // Never by how long it takes: a long film on a slow phone goes on as long as it gets anywhere.
                    if (still.stuck(h.progress to out.length())) { runCatching { it.cancel() }; giveUp?.invoke() }
                } }
            }
            val why = suspendCancellableCoroutine<String?> { cont ->
                val listener = object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (cont.isActive) cont.resume(null) }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        if (cont.isActive) cont.resume(exportException.message?.take(90) ?: "the phone's video codec refused it")
                    }
                }
                giveUp = { if (cont.isActive) cont.resume(STUCK) }
                try { t = start(listener) } catch (e: Exception) { if (cont.isActive) cont.resume(e.message?.take(90) ?: "couldn't start") }
                cont.invokeOnCancellation { runCatching { t?.cancel() } }
            }
            ticker.cancel()
            if (why == null) com.handytools.app.tools.Trouble.over() else if (why == STUCK) withContext(Dispatchers.IO) { com.handytools.app.tools.Trouble.stood(ctx, from) }
            why
        }
    }
}
