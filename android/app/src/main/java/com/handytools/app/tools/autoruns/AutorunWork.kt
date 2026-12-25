package com.handytools.app.tools.autoruns

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

/**
 * An autorun's work, done with no page open. It tells the person only when what it made is there; if it can't finish after a few tries,
 * it says what was found instead, as before, so nothing is ever left untold.
 */
class AutorunWork(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val k = inputData.getString("kind")?.let { SmartRuns.Kind.of(it) } ?: return Result.failure()
        val said = inputData.getString("said").orEmpty()
        val made = runCatching { AutorunMade.make(applicationContext, k) }.getOrElse { e ->
            if (e is kotlinx.coroutines.CancellationException) throw e
            return if (runAttemptCount < 2) Result.retry() else { if (said.isNotBlank()) Autoruns.notify(applicationContext, k, said); Result.failure() }
        }
        val now = System.currentTimeMillis()
        Autoruns.markRun(applicationContext, k, now); Autoruns.clearReady(applicationContext, k)
        if (made != null) Autoruns.ready(applicationContext, k, made) else AutorunMade.clear(applicationContext, k)
        return Result.success()
    }

    companion object {
        /** The autoruns that make something, so their notification waits for it. */
        val makes = setOf(SmartRuns.Kind.DAY_COLLAGE, SmartRuns.Kind.WEEK_FILM, SmartRuns.Kind.READY_TO_POST, SmartRuns.Kind.HEAVY_VIDEOS, SmartRuns.Kind.PAPER_PDFS,
            SmartRuns.Kind.BUSINESS_CARDS, SmartRuns.Kind.VOICE_NOTES, SmartRuns.Kind.TIDY_PHOTOS, SmartRuns.Kind.RECEIPTS)

        fun start(ctx: Context, k: SmartRuns.Kind, said: String) {
            // Heavy work waits for a battery that isn't low; it never drains a nearly empty phone.
            val heavy = k == SmartRuns.Kind.HEAVY_VIDEOS || k == SmartRuns.Kind.WEEK_FILM || k == SmartRuns.Kind.READY_TO_POST
            val req = OneTimeWorkRequestBuilder<AutorunWork>().setInputData(workDataOf("kind" to k.id, "said" to said))
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(heavy).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES).build()
            WorkManager.getInstance(ctx).enqueueUniqueWork("autorun." + k.id, ExistingWorkPolicy.KEEP, req)
        }
    }
}
