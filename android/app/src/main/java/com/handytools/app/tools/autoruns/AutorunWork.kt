package com.handytools.app.tools.autoruns

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.PersistableBundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * An autorun's work, done with no page open, by Android's own job scheduler (no extra permission, no library). It tells the person only
 * when what it made is there; if Android stops it twice or it fails, it says what was found instead, as before, so nothing is left untold.
 */
class AutorunWork : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val running = HashMap<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val k = params.extras.getString("kind")?.let { SmartRuns.Kind.of(it) } ?: return false
        val said = params.extras.getString("said").orEmpty()
        val app = applicationContext
        running[params.jobId] = scope.launch {
            val made = runCatching { AutorunMade.make(app, k) }
            made.onSuccess { m ->
                Autoruns.markRun(app, k, System.currentTimeMillis()); Autoruns.clearReady(app, k)
                if (m != null) Autoruns.ready(app, k, m) else AutorunMade.clear(app, k)
                tries(app, k, 0)
            }.onFailure { e -> if (e !is kotlinx.coroutines.CancellationException) { if (said.isNotBlank()) Autoruns.notify(app, k, said); tries(app, k, 0) } }
            jobFinished(params, false)
        }
        return true
    }

    /** Android stopped it (the battery got low, or it took too long): it's tried again later, twice at most, then told as before. */
    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.cancel()
        val k = params.extras.getString("kind")?.let { SmartRuns.Kind.of(it) } ?: return false
        val n = tries(applicationContext, k) + 1; tries(applicationContext, k, n)
        if (n > 2) { params.extras.getString("said")?.takeIf { it.isNotBlank() }?.let { Autoruns.notify(applicationContext, k, it) }; tries(applicationContext, k, 0); return false }
        return true
    }

    companion object {
        private fun tries(ctx: Context, k: SmartRuns.Kind) = ctx.getSharedPreferences("autorun_made", 0).getInt("tries." + k.id, 0)
        private fun tries(ctx: Context, k: SmartRuns.Kind, n: Int) { ctx.getSharedPreferences("autorun_made", 0).edit().putInt("tries." + k.id, n).apply() }

        /** The autoruns that make something, so their notification waits for it. */
        val makes = setOf(SmartRuns.Kind.DAY_COLLAGE, SmartRuns.Kind.WEEK_FILM, SmartRuns.Kind.READY_TO_POST, SmartRuns.Kind.HEAVY_VIDEOS, SmartRuns.Kind.PAPER_PDFS,
            SmartRuns.Kind.BUSINESS_CARDS, SmartRuns.Kind.VOICE_NOTES, SmartRuns.Kind.TIDY_PHOTOS, SmartRuns.Kind.RECEIPTS)

        fun start(ctx: Context, k: SmartRuns.Kind, said: String) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return Autoruns.notify(ctx, k, said)
            // Heavy work waits for a battery that isn't low; it never drains a nearly empty phone.
            val heavy = k == SmartRuns.Kind.HEAVY_VIDEOS || k == SmartRuns.Kind.WEEK_FILM || k == SmartRuns.Kind.READY_TO_POST
            val id = 7900 + SmartRuns.Kind.entries.indexOf(k)
            if (js.getPendingJob(id) != null) return   // already on its way: one at a time
            val extras = PersistableBundle().apply { putString("kind", k.id); putString("said", said) }
            val job = JobInfo.Builder(id, ComponentName(ctx, AutorunWork::class.java)).setExtras(extras)
                .setRequiresBatteryNotLow(heavy).setOverrideDeadline(if (heavy) 6 * 3600_000L else 60_000L)
                .setBackoffCriteria(5 * 60_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL).build()
            if (runCatching { js.schedule(job) }.getOrDefault(JobScheduler.RESULT_FAILURE) != JobScheduler.RESULT_SUCCESS) Autoruns.notify(ctx, k, said)
        }
    }
}
