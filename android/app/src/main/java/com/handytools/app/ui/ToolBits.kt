package com.handytools.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import kotlinx.coroutines.delay

/**
 * Small pieces the newer tool pages share (glass design, 13 Dec): the example that fills the page before a first run,
 * and a progress bar that always says it's working — a real time-left estimate when the work can be counted, an
 * elapsed timer when it can't. Pure time maths lives in [WorkClock] so a JVM test can hold it.
 */

/**
 * A long job finished while the person was in another app: one quiet notification that opens the page it came from.
 * Nothing is shown while Tenzy is on screen (they can see it finish).
 */
object DoneNotice {
    fun away(): Boolean = runCatching {
        val info = android.app.ActivityManager.RunningAppProcessInfo()
        android.app.ActivityManager.getMyMemoryState(info)
        info.importance > android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }.getOrDefault(false)

    fun finished(ctx: android.content.Context, route: String, title: String, text: String) {
        if (!away() || !com.handytools.app.Permissions.canPostNotifications(ctx)) return
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java) ?: return
        val open = android.app.PendingIntent.getActivity(ctx, route.hashCode(),
            android.content.Intent(ctx, com.handytools.app.MainActivity::class.java).putExtra("route", route)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching {
            nm.notify(route.hashCode(), androidx.core.app.NotificationCompat.Builder(ctx, com.handytools.app.HandyApp.CH_TOOLS)
                .setSmallIcon(com.handytools.app.R.drawable.ic_notif).setContentTitle(I18n.t(title)).setContentText(I18n.t(text))
                .setContentIntent(open).setAutoCancel(true).build())
        }
    }
}

/** "Example" — what this tool makes, shown in the empty space before the first run, so the page explains itself. */
@Composable
fun ExampleCard(caption: String, content: @Composable () -> Unit) {
    HCard(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(I18n.t("Example"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Handy.palette.textSecondary)
            Spacer(Modifier.height(6.dp))
            content()
            Spacer(Modifier.height(6.dp))
            Text(I18n.t(caption), fontSize = 12.sp, color = Handy.palette.textSecondary)
        }
    }
}

/**
 * The working bar. With [total] > 0 it fills by [done] and shows the time left once a step is done; without it, it runs
 * an elapsed timer so a long wait never looks frozen.
 */
@Composable
fun WorkProgress(label: String, done: Int = 0, total: Int = 0, startedAt: Long = remember { System.currentTimeMillis() }) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startedAt) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val elapsed = (now - startedAt).coerceAtLeast(0)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("work-progress")) {
        if (total > 0) com.handytools.app.ui.ThinBar(progress = { (done.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        else LinearProgressIndicator(Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Row {
            Text(I18n.t(label), fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            // Worked out when a step is done, then counted down: between two steps it used to climb, to three times the real wait for a long video.
            val told = remember(done, total, startedAt) { System.currentTimeMillis().let { at -> WorkClock.soonLeft(done, total, (at - startedAt).coerceAtLeast(0))?.let { it to at } } }
            val left = told?.let { (s, at) -> (s - (now - at).coerceAtLeast(0) / 1000).coerceAtLeast(1) }
            Text(if (left != null) I18n.f("About %@ left", WorkClock.clock(left)) else WorkClock.clock(elapsed / 1000),
                fontSize = 13.sp, color = Handy.palette.textSecondary)
        }
    }
}
