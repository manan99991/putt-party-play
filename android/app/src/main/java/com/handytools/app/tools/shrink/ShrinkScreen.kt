package com.handytools.app.tools.shrink

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.ui.HCard
import com.handytools.app.ui.Handy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shrink Photos / Shrink Videos: the same flow as Free up space (find the big ones, shrink a batch in the background, compare
 *  each, keep new or original), for one kind of file. Shrink Videos adds the "lots of big videos" reminder. */
@Composable
fun ShrinkScreen(videos: Boolean) = com.handytools.app.tools.reclaim.BulkShrinkScreen(
    if (videos) com.handytools.app.tools.reclaim.ShrinkKind.VIDEOS else com.handytools.app.tools.reclaim.ShrinkKind.PHOTOS) { if (videos) ReminderCard() }

/** "Tell me when I have 10 / 20 / 50 / my own number of videos over 1 GB", with a test. */
@Composable
private fun ReminderCard() {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(ShrinkReminder.on(ctx)) }
    var limit by remember { mutableStateOf(ShrinkReminder.limit(ctx)) }
    var custom by remember { mutableStateOf("") }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    HCard(Modifier.padding(top = 10.dp).fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(I18n.t("When I have lots of videos over 1 GB"), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Switch(on, { v ->
                    on = v; ShrinkReminder.set(ctx, v, limit)
                    if (v && Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                }, Modifier.testTag("shrink-remind"))
            }
            if (on) {
                Text("${I18n.t("Tell me when I have")} $limit ${I18n.t("videos over 1 GB")}.")
                com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(10, 20, 50).forEach { v -> FilterChip(limit == v, { limit = v; custom = ""; ShrinkReminder.set(ctx, true, v) }, { Text("$v") }) }
                    OutlinedTextField(custom, { t -> custom = t.filter(Char::isDigit).take(4); custom.toIntOrNull()?.takeIf { it > 0 }?.let { limit = it; ShrinkReminder.set(ctx, true, it) } },
                        label = { Text(I18n.t("Other")) }, singleLine = true, modifier = Modifier.width(96.dp))
                }
                TextButton({ ShrinkReminder.post(ctx, maxOf(limit, ShrinkEngine.gigVideos(ctx)), limit, test = true) }) { Text(I18n.t("Send me a test")) }
                Text(I18n.t("Checked once a day and each time you open Shrink Videos. At most one alert a day."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            }
        }
    }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { ShrinkReminder.check(ctx) } }
}
