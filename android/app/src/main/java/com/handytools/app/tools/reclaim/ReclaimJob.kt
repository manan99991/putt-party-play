package com.handytools.app.tools.reclaim

import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import com.handytools.app.I18n
import com.handytools.app.Permissions
import com.handytools.app.R
import com.handytools.app.tools.shrink.ShrinkEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The bulk Free-up-space shrink run, kept outside the screen (mirrors AudioJobs): it carries on when the person
 * leaves the page or switches apps (an app-scoped coroutine, not the screen's), its progress and results are there
 * when they come back, and a notification tells them it's done when they weren't looking — tapping it opens the
 * Reclaim page. Never notifies while they're watching it finish. A failed file is skipped, never crashes the run.
 */
object ReclaimJob {
    class State {
        var running by mutableStateOf(false); internal set
        var finished by mutableStateOf(false); internal set
        var progress by mutableFloatStateOf(0f); internal set
        var current by mutableIntStateOf(0); internal set
        var total by mutableIntStateOf(0); internal set
        var etaMs by mutableLongStateOf(0L); internal set
        var skipped by mutableIntStateOf(0); internal set
        val made = mutableStateListOf<Pair<ShrinkEngine.Made, Boolean>>()
        internal var job: Job? = null
        internal var startedAt = 0L
        fun cancel() { job?.cancel(); running = false }
        /** A fresh slate for the next run (only when nothing is running). */
        fun reset() {
            if (running) return
            made.forEach { it.first.file.delete() }
            made.clear(); skipped = 0; progress = 0f; current = 0; total = 0; etaMs = 0; finished = false
        }
    }

    val state = State()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Shrink every pick (item, isVideo) with the frame-checked ShrinkEngine, reporting progress + time-left. */
    fun start(ctx: Context, picks: List<Pair<ShrinkEngine.Item, Boolean>>) {
        val s = state
        if (s.running) return
        val app = ctx.applicationContext
        s.made.forEach { it.first.file.delete() }
        s.made.clear(); s.skipped = 0; s.progress = 0f; s.current = 0; s.total = picks.size
        s.etaMs = 0L; s.finished = false; s.running = true; s.startedAt = System.currentTimeMillis()
        val n = picks.size
        s.job = scope.launch {
            val me = this
            for ((i, pair) in picks.withIndex()) {
                if (!me.isActive) break
                s.current = i
                val r = if (pair.second) ShrinkEngine.video(app, pair.first) { p -> s.progress = (i + p) / n }
                        else ShrinkEngine.photo(app, pair.first)
                s.progress = (i + 1f) / n
                val done = i + 1
                val el = System.currentTimeMillis() - s.startedAt
                s.etaMs = if (done < n) el / done * (n - done) else 0L
                withContext(Dispatchers.Main) { if (r != null) s.made.add(r to pair.second) else s.skipped++ }
            }
            withContext(Dispatchers.Main) {
                s.running = false; s.finished = true
                val reclaimed = Reclaim.summary(s.made.filter { it.first.keepNew }.map {
                    Reclaim.Outcome(it.first.item.uri.toString(), it.first.item.bytes, it.first.after, it.first.worstDb)
                }).reclaimed
                notifyIfAway(app, I18n.t("Done — %@ reclaimed.").replace("%@", Reclaim.human(reclaimed)))
            }
        }
    }

    private fun inForeground(): Boolean = runCatching {
        val i = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(i)
        i.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }.getOrDefault(true)

    /** A "done" note only when they've left the app. Tapping opens the Reclaim page (route "reclaim"). */
    private fun notifyIfAway(ctx: Context, line: String) {
        if (inForeground() || !Permissions.canPostNotifications(ctx)) return
        runCatching {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(NotificationChannel("reclaim-done", I18n.t("Free up space"), NotificationManager.IMPORTANCE_DEFAULT))
            val open = Intent(ctx, com.handytools.app.MainActivity::class.java).putExtra("route", "reclaim")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            val pi = PendingIntent.getActivity(ctx, "reclaim".hashCode(), open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val note = NotificationCompat.Builder(ctx, "reclaim-done").setSmallIcon(R.drawable.ic_notif)
                .setContentTitle(I18n.t("Free up space")).setContentText(line).setContentIntent(pi).setAutoCancel(true).build()
            nm.notify(7200, note)
        }
    }
}
