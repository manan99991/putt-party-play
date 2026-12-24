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
    /** How long an export may go without finishing a frame before it counts as stuck. The library's own limit is 10 seconds,
     *  which a slow or busy phone can pass on a heavy effect while still working. */
    const val PATIENCE_MS = 60_000L
    /** A damaged clip the library waits on for ever: it only watches once the first frame is written. Given up after ten minutes in which not one
     *  per cent was done. Once anything was done the export is never cut off: at the end the number can stand still for minutes while it still writes. */
    const val STUCK_MS = 600_000L
    const val STUCK = "it never got started"

    /** [start] builds and starts the export with the listener it's given. Null when it worked, otherwise why it didn't. */
    suspend fun run(progress: (Float) -> Unit, start: (Transformer.Listener) -> Transformer): String? = withContext(Dispatchers.Main) {
        coroutineScope {
            var t: Transformer? = null; var giveUp: (() -> Unit)? = null
            val ticker = launch {
                val h = ProgressHolder()
                var begun = false; var moved = android.os.SystemClock.elapsedRealtime(); var asked = moved
                while (true) { delay(300); t?.let {
                    val now = android.os.SystemClock.elapsedRealtime()
                    when (it.getProgress(h)) {
                        Transformer.PROGRESS_STATE_AVAILABLE -> { progress(h.progress / 100f); if (h.progress > 0) begun = true }
                        Transformer.PROGRESS_STATE_UNAVAILABLE -> moved = now      // it can't say how far it is: no telling whether it stands still
                    }
                    // Only time Tenzy was awake counts.
                    if (now - asked > 3_000) moved += now - asked; asked = now
                    if (!begun && now - moved > STUCK_MS) { runCatching { it.cancel() }; giveUp?.invoke() }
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
            why
        }
    }
}
