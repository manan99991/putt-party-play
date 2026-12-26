package com.handytools.app.tools.crash

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.handytools.app.BuildConfig
import com.handytools.app.I18n
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Crashes and freezes (25 Dec, Manan: bug reports should reach the developer without him ferrying them). Android keeps
 * why each of Tenzy's last runs ended (ApplicationExitInfo, Android 11+): a crash, a native crash or "not responding".
 * Read on the phone only; nothing leaves it until the person taps "Send to developer", which opens an email they can
 * read first (Data safety stays "no data collected").
 */
object ExitReports {
    data class Entry(val kind: String, val time: Long, val detail: String)

    /** Pure: which exits count, and how they read. Reason codes are ApplicationExitInfo's. */
    fun kindOf(reason: Int): String? = when (reason) {
        4 -> "crash"            // REASON_CRASH
        5 -> "crash"            // REASON_CRASH_NATIVE
        6 -> "hang"             // REASON_ANR
        else -> null
    }
    fun summary(list: List<Entry>): String {
        val c = list.count { it.kind == "crash" }; val h = list.count { it.kind == "hang" }
        if (c == 0 && h == 0) return I18n.t("No crashes or freezes reported. All good.")
        return I18n.t("%d crashes and %d freezes in the last reports.").replaceFirst("%d", c.toString()).replaceFirst("%d", h.toString())
    }
    fun emailBody(list: List<Entry>, device: String, os: String, version: String): String {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US)
        return (listOf("Tenzy $version · $device · Android $os", "") + list.map { "${f.format(Date(it.time))}  ${it.kind}  ${it.detail}" }).joinToString("\n")
    }

    fun read(ctx: Context): List<Entry> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        val am = ctx.getSystemService(ActivityManager::class.java) ?: return emptyList()
        return runCatching {
            am.getHistoricalProcessExitReasons(null, 0, 30).mapNotNull { e: ApplicationExitInfo ->
                kindOf(e.reason)?.let { Entry(it, e.timestamp, (e.description ?: "").take(120).ifEmpty { "reason ${e.reason}" }) }
            }
        }.getOrDefault(emptyList())
    }

    fun send(ctx: Context, list: List<Entry>) {
        val body = emailBody(list, Build.MODEL, Build.VERSION.RELEASE, BuildConfig.VERSION_NAME)
        val uri = Uri.parse("mailto:" + com.handytools.app.ui.SUPPORT_EMAIL + "?subject=" + Uri.encode("Tenzy Android ${BuildConfig.VERSION_NAME} crashes and freezes") + "&body=" + Uri.encode(body))
        runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, uri)) }
    }
}

/** Settings › Help › Crashes and freezes. */
@Composable
fun ExitReportsDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val list = remember { ExitReports.read(ctx) }
    val f = remember { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT) }
    AlertDialog(onDismissRequest = onDismiss, modifier = Modifier.testTag("crash-dialog"),
        title = { Text(I18n.t("Crashes and freezes")) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(ExitReports.summary(list), style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("crash-summary"))
                Text(I18n.t("Android keeps why Tenzy last stopped. It stays on this phone. Send it to the developer and it gets fixed in the next update."),
                     style = MaterialTheme.typography.bodySmall)
                list.forEach { e -> Text("${f.format(Date(e.time))} · ${I18n.t(if (e.kind == "crash") "Crash" else "Freeze")} · ${e.detail}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) }
            }
        },
        confirmButton = { TextButton({ ExitReports.send(ctx, list) }, Modifier.testTag("crash-send")) { Text(I18n.t("Send to developer")) } },
        dismissButton = { TextButton(onDismiss) { Text(I18n.t("Close")) } })
}
