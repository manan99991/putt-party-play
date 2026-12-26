package com.handytools.app.tools

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.Close
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import com.handytools.app.I18n
import com.handytools.app.MainActivity
import com.handytools.app.Permissions
import com.handytools.app.R
import com.handytools.app.ui.ALL_TOOLS
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HomeShelves
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * What a tool's page is holding: the picked file, the choices, the job and its result. It belongs to the app rather
 * than the page, so a long job (a video being made) carries on when the person closes the page or switches apps, and
 * opening the tool again shows it still going or done. A finished result nobody saved yet stays too ([hold]): opening the tool shows it
 * again, and a copy lies under Results in My stuff, also after the phone has closed Tenzy. With neither, closing the page forgets it.
 */
class KeptPage internal constructor(private val app: Context, val route: String) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val kept = HashMap<String, Any?>()
    // How many screens show it: opened again over itself (from a notification, or shared to), the new one comes before the old one goes, and
    // the old one leaving had stopped the page for good: nothing tapped on it did anything.
    private var screens = 0
    private val open get() = screens > 0
    private var running = 0
    internal val idle get() = !open && running == 0
    private var unseen = false
    private var began = 0L
    private var seenAt = 0L
    /** How long the page was looked at. One left at once was only passed through: its job isn't news. */
    private var stayed = Long.MAX_VALUE
    private val key = "page-$route"

    /** One thing the page remembers, by [name]. Made by [init] the first time only. */
    @Suppress("UNCHECKED_CAST")
    fun <T> keep(name: String, init: () -> T): T { if (name !in kept) kept[name] = init(); return kept[name] as T }

    val busy: Boolean get() = running > 0
    /** What they asked for is already there; what still goes on (a finer cut-out on its way) isn't worth a word outside Tenzy. */
    var calm = false

    /** What the page has made and nobody has saved yet. */
    class Made(val files: List<java.io.File>, val text: String? = null) { internal val key get() = files.joinToString("|") { it.path } + "#" + (text?.hashCode() ?: 0) }
    private var made: () -> Made? = { null }
    private var savedKey: String? = null
    private var copiedKey: String? = null
    /** Says how to find what is finished here. Null, or the same thing once [saved]: nothing to hold on to. */
    fun hold(what: () -> Made?) { made = what }
    /** The person has the result now: it needn't be held any longer. */
    fun saved() { savedKey = made()?.key }
    private fun waiting(): Made? = runCatching { made() }.getOrNull()?.takeIf { (it.files.isNotEmpty() || !it.text.isNullOrBlank()) && it.key != savedKey }
    /** Into Results in My stuff, once for each result. */
    private fun copyToResults() {
        val m = waiting() ?: return
        if (m.key == copiedKey) return
        copiedKey = m.key
        KeptPages.io.launch { com.handytools.app.tools.builder.RunHistory.add(app, KeptPages.name(route), m.files, m.text) }
    }

    /** A job that finishes even if the page is closed. Cancelling the returned job (Stop) ends it quietly. */
    fun long(work: suspend CoroutineScope.() -> Unit): Job {
        calm = false
        if (running++ == 0) { KeepGoing.begin(app, key); began = System.currentTimeMillis() }
        val job = scope.launch { work() }
        job.invokeOnCompletion { why -> scope.launch { finished(stopped = why != null) } }
        return job
    }

    private fun finished(stopped: Boolean) {
        if (--running > 0) return
        KeepGoing.end(key); going(false)
        if (!stopped && (!open || !KeepGoing.onScreen())) copyToResults()
        if (open) { if (!stopped && !KeepGoing.onScreen()) note(); return }
        if (stopped) { KeptPages.drop(this); return }
        unseen = true
        // Still in Tenzy on another page: a line at the bottom says so. Away from Tenzy: a notification does.
        if (KeepGoing.onScreen()) { if (System.currentTimeMillis() - began > 5_000 && stayed > 4_000) { KeptPages.readyAt = System.currentTimeMillis(); KeptPages.ready = route } } else note()
    }

    internal fun opened() { screens++; seenAt = System.currentTimeMillis(); unseen = false; if (KeptPages.ready == route) KeptPages.ready = null }
    /** The phone was turned: the same page is drawn anew in a moment. */
    internal fun turned() { if (screens > 0) screens-- }
    internal fun closed() { if (--screens > 0) return; screens = 0; stayed = System.currentTimeMillis() - seenAt; if (running > 0 || unseen) return
        if (waiting() == null) KeptPages.drop(this) else { copyToResults(); KeptPages.holding(this) }
    }

    /** While they're in another app: a quiet line in the notifications says it's still at it, and for how long. Gone when they come back or it ends. */
    internal fun going(show: Boolean) {
        val nm = app.getSystemService(NotificationManager::class.java) ?: return; val id = key.hashCode() + 1
        if (!show) { runCatching { nm.cancel(id) }; return }
        if (running == 0 || calm || !Permissions.canPostNotifications(app)) return
        runCatching {
            nm.createNotificationChannel(NotificationChannel("job-going", I18n.t("Jobs still going"), NotificationManager.IMPORTANCE_LOW))
            val go = Intent(app, MainActivity::class.java).putExtra("route", route).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            nm.notify(id, NotificationCompat.Builder(app, "job-going").setSmallIcon(R.drawable.ic_notif).setContentTitle(KeptPages.name(route)).setContentText(I18n.t("Still working. You'll be told when it's done."))
                .setContentIntent(PendingIntent.getActivity(app, id, go, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                .setOngoing(true).setOnlyAlertOnce(true).setProgress(0, 0, true).setWhen(began).setShowWhen(true).setUsesChronometer(true).build())
        }
    }

    private fun note() {
        if (!Permissions.canPostNotifications(app)) return
        runCatching {
            val nm = app.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(NotificationChannel("job-done", I18n.t("Finished jobs"), NotificationManager.IMPORTANCE_DEFAULT))
            val go = Intent(app, MainActivity::class.java).putExtra("route", route).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            val pi = PendingIntent.getActivity(app, key.hashCode(), go, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            com.handytools.app.tools.notice.Notices.send(app, com.handytools.app.tools.notice.Notices.Kind.JOBS, "job-done", key.hashCode(), NotificationCompat.Builder(app, "job-done").setSmallIcon(R.drawable.ic_notif)
                .setContentTitle(KeptPages.name(route)).setContentText(I18n.t("It's finished. Tap to see it.")).setContentIntent(pi).setAutoCancel(true).build())
        }
    }
}

object KeptPages {
    private val all = HashMap<String, KeptPage>()
    /** A tool whose job finished while the person was on another page of the app. */
    var ready by mutableStateOf<String?>(null)
    internal var readyAt = 0L

    /** Tenzy went to the back, or came to the front again. */
    fun left() { if (!KeepGoing.onScreen()) synchronized(all) { all.values.filter { it.busy } }.forEach { it.going(true) } }
    fun back() { synchronized(all) { all.values.toList() }.forEach { it.going(false) } }

    internal val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val held = ArrayList<KeptPage>()
    /** Closed with a result still to save. Two at most: a page can hold large pictures, and the copy in My stuff is there for the others. */
    internal fun holding(p: KeptPage) { held.remove(p); held.add(p); while (held.size > 2) { val o = held.removeAt(0); if (o.idle) drop(o) } }

    fun of(ctx: Context, route: String): KeptPage = synchronized(all) { all.getOrPut(route) { KeptPage(ctx.applicationContext, route) } }
    fun going(route: String): Boolean = synchronized(all) { all[route]?.busy == true }
    internal fun drop(p: KeptPage) { synchronized(all) { if (all[p.route] === p) all.remove(p.route) }; held.remove(p); p.scope.cancel() }
    fun name(route: String): String = I18n.t(HomeShelves.jobName(route) ?: ALL_TOOLS.firstOrNull { it.route == route }?.name ?: "Tenzy")
}

/** The page's own [KeptPage] while it's on screen. */
@Composable
fun rememberKeptPage(route: String): KeptPage {
    val ctx = LocalContext.current
    // Something was just handed to this tool: it starts with that, and what it still held is in My stuff.
    val page = remember(route) { KeptPages.of(ctx, route).let { if (!ToolInbox.empty && it.idle) { KeptPages.drop(it); KeptPages.of(ctx, route) } else it } }
    DisposableEffect(page) {
        page.opened()
        onDispose { if (hostActivity(ctx)?.isChangingConfigurations != true) page.closed() else page.turned() }
    }
    return page
}

/** "Make a GIF is finished. Open": a card on Home for a job that finished while its page was closed. It never lies over another page. */
@Composable
fun ReadyLine(modifier: Modifier = Modifier, onOpen: (String) -> Unit) {
    val r = KeptPages.ready ?: return
    // Old news isn't news: half an hour later it's gone.
    if (System.currentTimeMillis() - KeptPages.readyAt > 30 * 60_000L) { androidx.compose.runtime.SideEffect { KeptPages.ready = null }; return }
    val ink = androidx.compose.material3.MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ink.surface)
        .clickable { KeptPages.ready = null; onOpen(r) }.padding(start = 14.dp).testTag("ready-line"), verticalAlignment = Alignment.CenterVertically) {
        Text(I18n.fmt("%@ is finished", KeptPages.name(r)), Modifier.weight(1f), color = ink.onSurface, fontSize = 13.sp, maxLines = 2)
        Text(I18n.t("Open"), color = ink.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        androidx.compose.material3.IconButton({ KeptPages.ready = null }, Modifier.testTag("ready-close")) {
            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.Close, I18n.t("Close"), Modifier.size(16.dp), tint = ink.onSurface) }
    }
}

internal tailrec fun hostActivity(ctx: Context): android.app.Activity? = when (ctx) {
    is android.app.Activity -> ctx
    is android.content.ContextWrapper -> hostActivity(ctx.baseContext)
    else -> null
}
