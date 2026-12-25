package com.handytools.app.tools.builder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.tools.audio.AudioMath
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import kotlinx.coroutines.delay

/**
 * How far a long step of a built tool has got (the iPhone's RunProgress): a video being decorated, a flipbook being
 * turned. Steps that can measure their work report 0…1 here; the run screen shows the bar and the time left, and
 * a running clock for everything else, so it never looks frozen.
 */
object RunProgress {
    var fraction by mutableStateOf<Double?>(null); private set
    var startedAt by mutableLongStateOf(0L); private set

    fun begin() { startedAt = System.currentTimeMillis(); fraction = 0.0 }
    fun set(p: Double) { if (fraction == null) begin(); fraction = p.coerceIn(0.0, 1.0) }
    fun end() { fraction = null }

    /** What the line under the bar says: the time left once it can be judged, otherwise how long so far. */
    fun words(fraction: Double?, elapsedMs: Long): String {
        val left = fraction?.let { AudioMath.timeLeft(it.toFloat(), elapsedMs) }
        return if (left != null) I18n.t("About") + " " + AudioMath.clock(left / 1000.0 + 1) + " " + I18n.t("left")
        else I18n.t("Working") + " · " + AudioMath.clock(elapsedMs / 1000.0)
    }
}

/** The run screen's "working" line: a bar with the time left when the step measures itself, a running clock otherwise. */
@Composable
fun RunProgressLine(label: String, since: Long) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(500) } }
    val f = RunProgress.fraction
    val start = if (f != null) RunProgress.startedAt else since
    Column(Modifier.fillMaxWidth().testTag("run-progress"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(I18n.t(label) + (f?.let { " ${(it * 100).toInt()}%" } ?: ""), color = Handy.palette.textSecondary)
        if (f != null) com.handytools.app.ui.ThinBar(progress = { f.toFloat() }, Modifier.fillMaxWidth().height(6.dp), color = HandyColors.Accent)
        Text(RunProgress.words(f, (now - start).coerceAtLeast(0)), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        // Long enough to leave for: offered once it is, never asked as a job starts.
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var may by remember { mutableStateOf(com.handytools.app.Permissions.canPostNotifications(ctx)) }; var asked by remember { mutableStateOf(false) }
        val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { may = it; asked = true }
        if (!may && !asked && now - since > 8_000 && android.os.Build.VERSION.SDK_INT >= 33)
            com.handytools.app.ui.HTextButton("Tell me when it's done", Modifier.testTag("run-tell-me")) { ask.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
        else if (asked && may) Text(I18n.t("You can leave. Tenzy will tell you when it's done."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
    }
}
