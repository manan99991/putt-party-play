package com.handytools.app.tools.audio

import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import com.handytools.app.I18n
import com.handytools.app.Permissions
import com.handytools.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * One running piece of audio work per tool, kept outside the screen: it carries on when the person leaves the page or
 * switches apps (the process keeps it), its progress and result are there when they come back, and a notification says
 * it's done when they weren't looking (tapping it opens that tool's page). A failed run hands back a plain message and
 * never counts against anything.
 */
object AudioJobs {
    /** What a finished run made. [files] are ready to play, save and share; [text] is for the notes tools. */
    data class Result(val files: List<File>, val mime: String, val headline: String, val facts: List<String> = emptyList(),
                      val text: String? = null, val extra: Any? = null,
                      /** What of the person's own files went into it, so a damaged stretch is told; [damaged] is what is said about it. */
                      val used: List<AudioCore.Piece> = emptyList(), val damaged: String? = null)

    class State(val tool: String) {
        var running by mutableStateOf(false); internal set
        var progress by mutableFloatStateOf(0f); internal set
        var startedAt by mutableLongStateOf(0L); internal set
        var label by mutableStateOf(""); internal set
        var result by mutableStateOf<Result?>(null)
        var error by mutableStateOf<String?>(null)
        internal var job: Job? = null
        /** Clear the last result or error (a fresh slate for the next run). */
        fun clear() { if (!running) { result = null; error = null; progress = 0f } }
        fun cancel() { job?.cancel(); running = false; progress = 0f }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val states = HashMap<String, State>()

    fun state(tool: String): State = synchronized(states) { states.getOrPut(tool) { State(tool) } }

    /**
     * Runs [work] off the main thread for [tool]. [work] reports 0…1 through its argument and returns the [Result], or
     * throws [AudioCore.Failure] with a message for the person.
     */
    fun start(ctx: Context, tool: String, label: String, title: String, route: String = tool, work: suspend ((Float) -> Unit, () -> Boolean) -> Result) {
        val s = state(tool)
        if (s.running) return
        val app = ctx.applicationContext
        s.result = null; s.error = null; s.progress = 0f; s.label = label
        s.startedAt = System.currentTimeMillis(); s.running = true
        var lastTick = 0L
        com.handytools.app.tools.KeepGoing.begin(app, "audio-$tool")
        s.job = scope.launch {
            val me = this
            val cancelled = { !me.isActive }
            val outcome = runCatching {
                work({ p ->
                    // At most 5 updates a second, so the page never drowns in redraws.
                    val now = System.currentTimeMillis()
                    if (now - lastTick > 200 || p >= 1f) { lastTick = now; s.progress = p }
                }, cancelled).let { r -> if (r.used.isEmpty()) r else r.copy(damaged = listOfNotNull(r.damaged, com.handytools.app.tools.Hollow.say(app, r.used.map { com.handytools.app.tools.Hollow.Used(it.uri, (it.startSec * 1000).toLong(), (it.endSec * 1000).toLong()) }, sound = true)).joinToString(" ").ifEmpty { null }) }
            }
            withContext(Dispatchers.Main) {
                s.running = false
                outcome.onSuccess { com.handytools.app.tools.Trouble.over(); s.result = it; s.progress = 1f; notifyIfAway(app, route, title, it.headline) }
                outcome.onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) { s.progress = 0f; return@onFailure }
                    s.error = com.handytools.app.tools.Trouble.take() ?: (e as? AudioCore.Failure)?.userMessage ?: AudioCore.CANT_WRITE
                    s.progress = 0f
                    notifyIfAway(app, route, title, I18n.t("Didn't finish. Open it to see why."))
                }
            }
        }.also { it.invokeOnCompletion { com.handytools.app.tools.KeepGoing.end("audio-$tool") } }
    }

    private fun inForeground(): Boolean = runCatching {
        val i = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(i)
        i.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }.getOrDefault(true)

    /** A "done" note only when they've left the app (never while they're watching it finish). Tapping opens the tool. */
    private fun notifyIfAway(ctx: Context, tool: String, title: String, line: String) {
        if (inForeground() || !Permissions.canPostNotifications(ctx)) return
        runCatching {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(NotificationChannel("audio-done", I18n.t("Finished audio"), NotificationManager.IMPORTANCE_DEFAULT))
            val open = Intent(ctx, com.handytools.app.MainActivity::class.java).putExtra("route", tool)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            val pi = PendingIntent.getActivity(ctx, tool.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(ctx, "audio-done").setSmallIcon(R.drawable.ic_notif)
                .setContentTitle(I18n.t(title)).setContentText(line).setContentIntent(pi).setAutoCancel(true).build()
            com.handytools.app.tools.notice.Notices.send(ctx, com.handytools.app.tools.notice.Notices.Kind.JOBS, "audio-done", 7100 + (tool.hashCode() and 0xFF), n)
        }
    }
}
