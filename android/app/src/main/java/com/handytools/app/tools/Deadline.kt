package com.handytools.app.tools

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A slow or stuck step (a photo still in the cloud, a reader that never answers) is waited for so long and no longer.
 * The work runs away from the one waiting, so even a call that can't be interrupted can't hold anything up.
 */
object Deadline {
    private val away = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** What [work] gives, or null when it fails or takes longer than [ms]. */
    suspend fun <T : Any> run(ms: Long, work: () -> T?): T? {
        val job = away.async { runCatching { runInterruptible { work() } }.getOrNull() }
        return try { withTimeoutOrNull(ms) { job.await() } } finally { job.cancel() }
    }
}
