package com.handytools.app.tools.bin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.handytools.app.I18n
import com.handytools.app.ui.HCard
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HandyTokens
import com.handytools.app.ui.ToolHeader

/** Settings › Recently deleted: everything deleted inside Tenzy in the last 30 days, one tap from coming back. */
@Composable
fun RecentlyDeletedScreen() {
    val ctx = LocalContext.current
    val tick by AppBin.changed.collectAsState()
    val entries = remember(tick) { AppBin.all(ctx) }
    var note by remember { mutableStateOf<String?>(null) }
    val asking by AppBin.needsFolder.collectAsState()
    // One only: the folder a file came from, picked again when Tenzy lost access to it.
    val folder = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { u ->
        val e = AppBin.needsFolder.value; AppBin.needsFolder.value = null
        if (u != null && e != null && com.handytools.app.tools.reclaim.FileSpace.add(ctx, u))
            note = if (AppBin.restore(ctx, e, u)) I18n.t("%@ is back.").replace("%@", e.title) else I18n.t("That one couldn't be put back. It's still here — try again.")
    }
    asking?.let { e ->
        androidx.compose.material3.AlertDialog(onDismissRequest = { AppBin.needsFolder.value = null },
            title = { Text(I18n.t("Pick its folder again")) },
            text = { Text(I18n.f("Tenzy can't reach the folder %@ came from any more. Pick that folder, or another, and it goes back there.", e.title)) },
            confirmButton = { TextButton({ folder.launch(null) }, Modifier.testTag("bin-pick-folder")) { Text(I18n.t("Pick the folder")) } },
            dismissButton = { TextButton({ AppBin.needsFolder.value = null }) { Text(I18n.t("Cancel")) } })
    }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter).testTag("recently-deleted"),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)
    ) {
        ToolHeader(I18n.t("Recently deleted"), I18n.t("Deleted things stay here for 30 days. Put one back with a tap; after 30 days it's removed for good."), art = "ui_deleted")
        note?.let { Text(com.handytools.app.I18n.t(it), color = HandyColors.Accent, style = MaterialTheme.typography.bodySmall) }
        if (entries.isEmpty()) Text(I18n.t("Nothing deleted in the last 30 days."), color = Handy.palette.textSecondary)
        entries.forEach { e ->
            HCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(HandyTokens.Space12), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        val left = e.daysLeft()
                        Text("${I18n.t(AppBin.label(e.kind))} · " + if (left == 1) I18n.t("1 day left") else I18n.t("%d days left").format(left),
                             style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 1)
                    }
                    TextButton({
                        note = if (AppBin.restore(ctx, e)) I18n.t("%@ is back.").replace("%@", e.title)
                               else I18n.t("That one couldn't be put back. It's still here — try again.")
                    }, Modifier.testTag("bin-restore")) { Text(I18n.t("Put back")) }
                }
            }
        }
    }
}
