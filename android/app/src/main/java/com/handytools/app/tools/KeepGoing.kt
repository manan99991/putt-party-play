package com.handytools.app.tools

import android.app.ActivityManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * Lets a job the person started finish after they switch to another app. Newer Android freezes an app soon after it
 * leaves the screen; while one of its scheduled jobs is running it doesn't. The job does no work itself: it stays open
 * for as long as something here is still going. Android decides how long that may be (minutes, not hours), so very long
 * jobs still do best with the app open.
 */
object KeepGoing {
    private const val JOB = 7302
    private val going = LinkedHashSet<String>()
    private var open: Pair<KeepGoingJob, JobParameters>? = null

    fun begin(ctx: Context, key: String) {
        val first = synchronized(this) { val was = going.isEmpty(); going.add(key); was && open == null }
        if (first) schedule(ctx.applicationContext)
        // Owner rule: same pace in the background and always to the end: a foreground service while anything runs.
        LongJobService.start(ctx.applicationContext)
    }

    fun end(key: String) {
        val done = synchronized(this) { going.remove(key); if (going.isEmpty()) open.also { open = null } else null }
        // The service stops itself within two seconds once nothing is going (LongJobService checks busy()).
        done ?: return
        Handler(Looper.getMainLooper()).post { runCatching { done.first.jobFinished(done.second, false) } }
    }

    /** [work] with the app kept awake for it, so a video being made doesn't freeze when they switch apps. */
    suspend fun <T> during(ctx: Context, work: suspend () -> T): T {
        val key = "work-${count.incrementAndGet()}"
        begin(ctx, key)
        return try { work() } finally { end(key) }
    }
    private val count = java.util.concurrent.atomic.AtomicInteger()

    fun busy(): Boolean = synchronized(this) { going.isNotEmpty() }
    /** True while Android is holding the app awake for us. */
    fun held(): Boolean = synchronized(this) { open != null }

    internal fun started(job: KeepGoingJob, params: JobParameters): Boolean = synchronized(this) {
        if (going.isEmpty()) false else { open = job to params; true }
    }
    internal fun stopped() = synchronized(this) { open = null }

    private fun schedule(ctx: Context) {
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        val who = ComponentName(ctx, KeepGoingJob::class.java)
        // Straight away where Android allows it; otherwise as an ordinary job.
        val now = Build.VERSION.SDK_INT >= 31 && runCatching {
            js.schedule(JobInfo.Builder(JOB, who).setExpedited(true).build()) == JobScheduler.RESULT_SUCCESS
        }.getOrDefault(false)
        if (!now) runCatching { js.schedule(JobInfo.Builder(JOB, who).setMinimumLatency(0).build()) }
    }

    /** Is one of the app's own pages on the screen? "Done" notes are only for people who left. */
    fun onScreen(): Boolean = runCatching {
        val i = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(i)
        i.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }.getOrDefault(true)
}

class KeepGoingJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean = KeepGoing.started(this, params)
    override fun onStopJob(params: JobParameters): Boolean { KeepGoing.stopped(); return false }
}
