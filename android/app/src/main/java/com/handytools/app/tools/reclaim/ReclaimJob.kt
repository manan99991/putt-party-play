package com.handytools.app.tools.reclaim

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
/** Shrink Videos and Shrink Photos run the same way, each with its own results and its own page to come back to. */
object ShrinkVideosJob : ShrinkRun("shrinkvideos", "Shrink Videos", 7201)
object ShrinkPhotosJob : ShrinkRun("shrinkphotos", "Shrink Photos", 7202)
object ReclaimJob : ShrinkRun("reclaim", "Free up space", 7200)

open class ShrinkRun(private val route: String, private val title: String, private val noteId: Int) {
    class State {
        var running by mutableStateOf(false); internal set
        var finished by mutableStateOf(false); internal set
        var progress by mutableFloatStateOf(0f); internal set
        var current by mutableIntStateOf(0); internal set
        var total by mutableIntStateOf(0); internal set
        var etaMs by mutableLongStateOf(0L); internal set
        var skipped by mutableIntStateOf(0); internal set
        /** Of the skipped, those this phone couldn't make or check: nothing to do with how they'd look. */
        var couldnt by mutableIntStateOf(0); internal set
        val made = mutableStateListOf<Pair<ShrinkEngine.Made, Boolean>>()
        /** Left alone because a copy would lose something: the name and why. Counted in the skipped too. */
        val left = mutableStateListOf<Pair<String, String>>()
        internal var job: Job? = null
        internal var startedAt = 0L
        fun cancel() { job?.cancel(); running = false }
        /** A fresh slate for the next run (only when nothing is running). */
        fun reset() {
            if (running) return
            made.forEach { it.first.file.delete() }
            made.clear(); left.clear(); skipped = 0; couldnt = 0; progress = 0f; current = 0; total = 0; etaMs = 0; finished = false
        }
    }

    val state = State()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Shrink every pick (item, isVideo) with the frame-checked ShrinkEngine, reporting progress + time-left. */
    fun start(ctx: Context, picks: List<Pair<ShrinkEngine.Item, Boolean>>, strength: com.handytools.app.tools.shrink.VideoStrength = com.handytools.app.tools.shrink.VideoStrength.SAME) {
        val s = state
        if (s.running) return
        val app = ctx.applicationContext
        s.made.forEach { it.first.file.delete() }
        s.made.clear(); s.left.clear(); s.skipped = 0; s.couldnt = 0; s.progress = 0f; s.current = 0; s.total = picks.size
        s.etaMs = 0L; s.finished = false; s.running = true; s.startedAt = System.currentTimeMillis()
        val n = picks.size
        com.handytools.app.tools.KeepGoing.begin(app, route)
        s.job = scope.launch {
            val me = this
            for ((i, pair) in picks.withIndex()) {
                if (!me.isActive) break
                s.current = i
                // Time left moves with the work inside each video too, not only when one finishes.
                fun moved(share: Float) {
                    s.progress = share
                    val el = System.currentTimeMillis() - s.startedAt
                    if (share > 0.02f && el > 3_000) s.etaMs = (el / share * (1f - share)).toLong()
                }
                var couldnt = false; var why: String? = null
                val r = if (pair.second) ShrinkEngine.video(app, pair.first, { couldnt = true }, { why = it }, strength) { p -> moved((i + p) / n) } else ShrinkEngine.photo(app, pair.first) { why = it }
                s.progress = (i + 1f) / n
                moved(s.progress)
                withContext(Dispatchers.Main) { if (r != null) s.made.add(r to pair.second) else { s.skipped++; if (why != null) s.left.add(pair.first.name to why!!) else if (couldnt) s.couldnt++ } }
            }
            withContext(Dispatchers.Main) {
                s.running = false; s.finished = true
                val reclaimed = Reclaim.summary(s.made.filter { it.first.keepNew }.map {
                    Reclaim.Outcome(it.first.item.uri.toString(), it.first.item.bytes, it.first.after, it.first.worstDb, it.second)
                }).reclaimed
                notifyIfAway(app, I18n.t("Done — %@ reclaimed.").replace("%@", Reclaim.human(reclaimed)))
            }
        }.also { it.invokeOnCompletion { com.handytools.app.tools.KeepGoing.end(route) } }
    }

    /** A "done" note only when they've left the app. Tapping opens the page that ran it. */
    private fun notifyIfAway(ctx: Context, line: String) {
        if (com.handytools.app.tools.KeepGoing.onScreen() || !Permissions.canPostNotifications(ctx)) return
        runCatching {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(NotificationChannel("reclaim-done", I18n.t("Free up space"), NotificationManager.IMPORTANCE_DEFAULT))
            val open = Intent(ctx, com.handytools.app.MainActivity::class.java).putExtra("route", route)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            val pi = PendingIntent.getActivity(ctx, route.hashCode(), open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val note = NotificationCompat.Builder(ctx, "reclaim-done").setSmallIcon(R.drawable.ic_notif)
                .setContentTitle(I18n.t(title)).setContentText(line).setContentIntent(pi).setAutoCancel(true).build()
            com.handytools.app.tools.notice.Notices.send(ctx, com.handytools.app.tools.notice.Notices.Kind.JOBS, "reclaim-done", noteId, note)
        }
    }
}
