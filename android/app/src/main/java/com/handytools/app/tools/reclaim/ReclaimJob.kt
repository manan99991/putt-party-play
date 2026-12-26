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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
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
        var leftLine by mutableStateOf(""); internal set
        var totalBytes by mutableLongStateOf(0L); internal set
        var skipped by mutableIntStateOf(0); internal set
        var freeBefore by mutableLongStateOf(0L); internal set
        val made = mutableStateListOf<Pair<ShrinkEngine.Made, Boolean>>()
        /** Ids already kept (put in the gallery, originals to the bin). */
        val kept = mutableStateListOf<String>()
        /** Items that got no smaller copy (their reason is in ShrinkEngine.why). */
        val left = mutableStateListOf<Pair<ShrinkEngine.Item, Boolean>>()
        internal var job: Job? = null
        internal var startedAt = 0L
        fun cancel() { job?.cancel(); running = false }
        /** A fresh slate for the next run (only when nothing is running). */
        fun reset(ctx: Context? = null) {
            if (running) return
            made.filter { it.first.item.uri.toString() !in kept }.forEach { it.first.file.delete() }
            made.clear(); kept.clear(); left.clear(); skipped = 0; progress = 0f; current = 0; total = 0; etaMs = 0; leftLine = ""; finished = false
            ctx?.let { ReclaimRun.clear(it) }
        }
    }

    val state = State()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** A new run over these picks: saved first, then made biggest first, two or three at once. */
    fun start(ctx: Context, picks: List<Pair<ShrinkEngine.Item, Boolean>>) {
        if (state.running) return
        val app = ctx.applicationContext
        state.made.forEach { it.first.file.delete() }
        state.made.clear(); state.kept.clear(); state.left.clear(); state.skipped = 0
        val ordered = ReclaimRun.order(picks) { it.first.bytes }
        ReclaimRun.save(app, ReclaimRun.State(ordered.map { ReclaimRun.Todo(it.first, it.second) }, emptyList(), emptyList()))
        state.freeBefore = ReclaimRun.freeBytes(app)
        go(app, ordered)
    }

    /** Picks a stopped run up again (the app was closed or the phone stopped it): finished ones come back, only the rest are made. */
    fun resume(ctx: Context): Boolean {
        if (state.running) return false
        val app = ctx.applicationContext
        val saved = ReclaimRun.load(app) ?: return false
        state.made.clear(); state.kept.clear(); state.kept.addAll(saved.kept)
        saved.done.filter { it.id !in saved.kept && File(it.file).exists() }.forEach { d ->
            state.made.add(ShrinkEngine.Made(d.item, File(d.file), d.after, d.worstDb) to d.isVideo)
        }
        state.skipped = saved.skipped.size
        state.freeBefore = ReclaimRun.freeBytes(app)
        val rest = saved.todo.map { it.item to it.isVideo }
        if (rest.isEmpty()) { state.finished = true; return true }
        go(app, rest)
        return true
    }

    private fun go(app: Context, picks: List<Pair<ShrinkEngine.Item, Boolean>>) {
        val s = state
        s.progress = 0f; s.current = 0; s.total = picks.size + s.made.size + s.skipped
        s.etaMs = 0L; s.leftLine = ""; s.finished = false; s.running = true; s.startedAt = System.currentTimeMillis()
        s.totalBytes = picks.sumOf { it.first.bytes }
        val total = maxOf(1L, s.totalBytes).toDouble()
        val parts = DoubleArray(picks.size)
        val pm = app.getSystemService(android.os.PowerManager::class.java)
        val hot = (pm?.currentThermalStatus ?: 0) >= android.os.PowerManager.THERMAL_STATUS_SEVERE
        val lanes = ReclaimRun.atOnce(pm?.isPowerSaveMode == true, hot, Runtime.getRuntime().availableProcessors())
        ReclaimService.start(app)
        fun tick() {
            val done = picks.indices.sumOf { parts[it] * picks[it].first.bytes }
            s.progress = maxOf(s.progress, (done / total).toFloat())
            val left = ReclaimRun.msLeft(done, total, System.currentTimeMillis() - s.startedAt)
            s.etaMs = left ?: 0L; s.leftLine = ReclaimRun.leftLine(left)
        }
        s.job = scope.launch {
            val gate = Semaphore(lanes)
            val work = picks.mapIndexed { i, pair ->
                launch {
                    gate.withPermit {
                        if (!isActive) return@withPermit
                        val r = runCatching {
                            if (pair.second) ShrinkEngine.video(app, pair.first) { p -> parts[i] = p.toDouble().coerceIn(0.0, 0.99); tick() }
                            else ShrinkEngine.photo(app, pair.first)
                        }.getOrNull()
                        parts[i] = 1.0; tick()
                        val id = pair.first.uri.toString()
                        // Saved at once, so a stopped run carries on from here; shown at once, so it can be kept now.
                        ReclaimRun.update(app) { ReclaimRun.finish(it, id, r?.let { m -> ReclaimRun.Done(id, m.file.path, m.after, m.worstDb, pair.second, pair.first) }) }
                        withContext(Dispatchers.Main) { s.current++; if (r != null) s.made.add(r to pair.second) else { s.skipped++; s.left.add(pair) } }
                    }
                }
            }
            work.forEach { it.join() }
            withContext(Dispatchers.Main) {
                s.running = false; s.finished = true; s.progress = 1f
                ReclaimService.stop(app)
                val reclaimed = Reclaim.summary(s.made.filter { it.first.keepNew }.map {
                    Reclaim.Outcome(it.first.item.uri.toString(), it.first.item.bytes, it.first.after, it.first.worstDb)
                }).reclaimed
                notifyIfAway(app, I18n.t("%@ ready to save — tap to choose what to keep.").replace("%@", Reclaim.human(reclaimed)))
            }
        }
        s.job?.invokeOnCompletion { if (it != null) { ReclaimService.stop(app); s.running = false } }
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
