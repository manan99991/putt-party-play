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

    /** [start] builds and starts the export with the listener it's given. Null when it worked, otherwise why it didn't. */
    suspend fun run(progress: (Float) -> Unit, start: (Transformer.Listener) -> Transformer): String? = withContext(Dispatchers.Main) {
        coroutineScope {
            var t: Transformer? = null
            val ticker = launch {
                val h = ProgressHolder()
                while (true) { delay(300); t?.let { if (it.getProgress(h) == Transformer.PROGRESS_STATE_AVAILABLE) progress(h.progress / 100f) } }
            }
            val why = suspendCancellableCoroutine<String?> { cont ->
                val listener = object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (cont.isActive) cont.resume(null) }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        if (cont.isActive) cont.resume(exportException.message?.take(90) ?: "the phone's video codec refused it")
                    }
                }
                try { t = start(listener) } catch (e: Exception) { if (cont.isActive) cont.resume(e.message?.take(90) ?: "couldn't start") }
                cont.invokeOnCancellation { runCatching { t?.cancel() } }
            }
            ticker.cancel()
            why
        }
    }
}
