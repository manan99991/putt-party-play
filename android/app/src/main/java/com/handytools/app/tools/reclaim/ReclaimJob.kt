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
        var leftLine by mutableStateOf(""); internal set
        var totalBytes by mutableLongStateOf(0L); internal set
        var freeBefore by mutableLongStateOf(0L); internal set
        /** Ids already kept (put in place, originals to the bin). */
        val kept = mutableStateListOf<String>()
        /** Of the skipped, those this phone couldn't make or check: nothing to do with how they'd look. */
        var couldnt by mutableIntStateOf(0); internal set
        val made = mutableStateListOf<Pair<ShrinkEngine.Made, Boolean>>()
        /** Left alone because a copy would lose something: the name and why. Counted in the skipped too. */
        val left = mutableStateListOf<Pair<String, String>>()
        internal var job: Job? = null
        internal var startedAt = 0L
        fun cancel() { job?.cancel(); running = false }
        /** A fresh slate for the next run (only when nothing is running). */
        internal var key = "reclaim"
        fun reset(ctx: Context? = null) {
            if (running) return
            made.filter { it.first.item.uri.toString() !in kept }.forEach { it.first.file.delete() }
            made.clear(); left.clear(); kept.clear(); skipped = 0; couldnt = 0; progress = 0f; current = 0; total = 0; etaMs = 0; leftLine = ""; finished = false
            ctx?.let { ReclaimRun.clear(it, key) }
        }
    }

    val state = State()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** A new run: saved first, then made biggest first, two or three at once (25 Dec, Manan: 40+ minutes, a rising
     *  estimate, nothing until the end). Each result shows and is saved the moment it lands. */
    fun start(ctx: Context, picks: List<Pair<ShrinkEngine.Item, Boolean>>, strength: com.handytools.app.tools.shrink.VideoStrength = com.handytools.app.tools.shrink.VideoStrength.SAME) {
        val s = state
        if (s.running) return
        val app = ctx.applicationContext
        s.key = route
        s.made.forEach { it.first.file.delete() }
        s.made.clear(); s.kept.clear()
        val ordered = ReclaimRun.order(picks) { it.first.bytes }
        ReclaimRun.save(app, ReclaimRun.State(ordered.map { ReclaimRun.Todo(it.first, it.second) }, emptyList(), emptyList()), route)
        s.freeBefore = ReclaimRun.freeBytes(app)
        go(app, ordered, strength, fresh = true)
    }

    /** Picks a stopped run up again: finished ones come back, only the rest are made. False when nothing was saved. */
    fun resume(ctx: Context): Boolean {
        val s = state
        if (s.running) return false
        val app = ctx.applicationContext
        s.key = route
        val saved = ReclaimRun.load(app, route) ?: return false
        s.made.clear(); s.kept.clear(); s.kept.addAll(saved.kept)
        saved.done.filter { it.id !in saved.kept && File(it.file).exists() }.forEach { d -> s.made.add(ShrinkEngine.Made(d.item, File(d.file), d.after, d.worstDb) to d.isVideo) }
        s.freeBefore = ReclaimRun.freeBytes(app)
        val rest = saved.todo.map { it.item to it.isVideo }
        if (rest.isEmpty()) { s.finished = true; return true }
        s.skipped = saved.skipped.size
        go(app, rest, com.handytools.app.tools.shrink.VideoStrength.SAME, fresh = false)
        return true
    }

    private fun go(app: Context, picks: List<Pair<ShrinkEngine.Item, Boolean>>, strength: com.handytools.app.tools.shrink.VideoStrength, fresh: Boolean) {
        val s = state
        if (fresh) { s.left.clear(); s.skipped = 0; s.couldnt = 0 }
        s.progress = 0f; s.current = 0; s.total = picks.size + s.made.size + s.skipped
        s.etaMs = 0L; s.leftLine = ""; s.finished = false; s.running = true; s.startedAt = System.currentTimeMillis()
        s.totalBytes = picks.sumOf { it.first.bytes }
        val total = maxOf(1L, s.totalBytes).toDouble()
        val parts = DoubleArray(picks.size)
        val pm = app.getSystemService(android.os.PowerManager::class.java)
        val hot = (pm?.currentThermalStatus ?: 0) >= android.os.PowerManager.THERMAL_STATUS_SEVERE
        val lanes = ReclaimRun.atOnce(pm?.isPowerSaveMode == true, hot, Runtime.getRuntime().availableProcessors())
        fun tick() {
            val done = picks.indices.sumOf { parts[it] * picks[it].first.bytes }
            s.progress = maxOf(s.progress, (done / total).toFloat())
            val left = ReclaimRun.msLeft(done, total, System.currentTimeMillis() - s.startedAt)
            s.etaMs = left ?: 0L; s.leftLine = ReclaimRun.leftLine(left)
        }
        com.handytools.app.tools.KeepGoing.begin(app, route)
        s.job = scope.launch {
            val gate = Semaphore(lanes)
            picks.mapIndexed { i, pair ->
                launch {
                    gate.withPermit {
                        if (!isActive) return@withPermit
                        var couldnt = false; var why: String? = null
                        val r = runCatching {
                            if (pair.second) ShrinkEngine.video(app, pair.first, { couldnt = true }, { why = it }, strength) { p -> parts[i] = p.toDouble().coerceIn(0.0, 0.99); tick() }
                            else ShrinkEngine.photo(app, pair.first) { why = it }
                        }.getOrNull()
                        parts[i] = 1.0; tick()
                        val id = pair.first.uri.toString()
                        ReclaimRun.update(app, route) { ReclaimRun.finish(it, id, r?.let { m -> ReclaimRun.Done(id, m.file.path, m.after, m.worstDb, pair.second, pair.first) }) }
                        val w = why
                        withContext(Dispatchers.Main) {
                            s.current++
                            if (r != null) s.made.add(r to pair.second) else { s.skipped++; if (w != null) s.left.add(pair.first.name to w) else if (couldnt) s.couldnt++ }
                        }
                    }
                }
            }.forEach { it.join() }
            withContext(Dispatchers.Main) {
                s.running = false; s.finished = true; s.progress = 1f
                val reclaimed = Reclaim.summary(s.made.filter { it.first.keepNew }.map {
                    Reclaim.Outcome(it.first.item.uri.toString(), it.first.item.bytes, it.first.after, it.first.worstDb, it.second)
                }).reclaimed
                notifyIfAway(app, I18n.t("Done — %@ reclaimed.").replace("%@", Reclaim.human(reclaimed)))
            }
        }.also { it.invokeOnCompletion { e -> com.handytools.app.tools.KeepGoing.end(route); if (e != null) s.running = false } }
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
