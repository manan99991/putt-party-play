package com.handytools.app.tools.reclaim

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.tools.shrink.ShrinkEngine
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.WorkProgress
import com.handytools.app.ui.dragSelectRow
import com.handytools.app.ui.rememberDragSelect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun t(s: String) = I18n.t(s)
private fun kindName(k: FileRules.Kind) = t(when (k) { FileRules.Kind.VIDEO -> "Video"; FileRules.Kind.PDF -> "PDF"; FileRules.Kind.AUDIO -> "Recording"; FileRules.Kind.OLD -> "Not opened for 90 days" })

/**
 * Free up space › Files (the iPhone's FileSpaceView): big videos, PDFs and recordings in Tenzy's files and in folders the person adds;
 * checked smaller copies, each seen before anything changes; the originals to Recently deleted for 30 days.
 */
@Composable
fun FileSpacePage(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var folders by remember { mutableStateOf(FileSpace.folders(ctx)) }
    var found by remember { mutableStateOf<List<FileSpace.Item>?>(null) }
    val picked = remember { mutableStateListOf<Uri>() }
    var looking by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(0) }; var total by remember { mutableStateOf(0) }; var started by remember { mutableStateOf(0L) }
    val made = remember { mutableStateListOf<FileSpace.Made>() }
    val left = remember { mutableStateListOf<Pair<String, String>>() }
    var confirm by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    // One only: a folder is picked with the system's own folder picker, kept with its permission so it is asked once.
    val addFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u -> if (u != null && FileSpace.add(ctx, u)) { folders = FileSpace.folders(ctx); found = null } }
    val drag = rememberDragSelect({ id -> picked.any { it.toString() == id } }) { id, on -> found?.firstOrNull { it.uri.toString() == id }?.let { if (on && it.uri !in picked) picked.add(it.uri) else if (!on) picked.remove(it.uri) } }

    fun look() { looking = true; result = null; scope.launch { found = withContext(Dispatchers.IO) { FileSpace.scan(ctx) }; picked.clear(); looking = false } }
    fun make() {
        val chosen = found.orEmpty().filter { it.uri in picked && it.kind != FileRules.Kind.OLD }
        working = true; done = 0; total = chosen.size; started = System.currentTimeMillis(); made.clear(); left.clear()
        job = scope.launch {
            for (it in chosen) {
                val m = withContext(Dispatchers.Default) { FileSpace.shrink(ctx, it) }
                if (m != null) made += m else left += it.name to FileSpace.why
                done++
            }
            working = false
            com.handytools.app.ui.DoneNotice.finished(ctx, "reclaim", "Free up space", I18n.fmt("%d smaller copies ready to look at.", made.size))
        }
    }
    fun open(u: Uri, mime: String) = runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }
    fun mime(k: FileRules.Kind) = when (k) { FileRules.Kind.PDF -> "application/pdf"; FileRules.Kind.AUDIO -> "audio/*"; else -> "video/*" }

    com.handytools.app.ui.SolidDialog(onDismissRequest = { job?.cancel(); onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().testTag("filespace-page"), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Files"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    TextButton(onClick = { job?.cancel(); onClose() }, modifier = Modifier.testTag("filespace-close")) { Text(t("Close")) }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(t("Tenzy can only look in folders you add."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    folders.forEach { f ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("📁 " + FileSpace.folderName(ctx, f), Modifier.weight(1f), maxLines = 1)
                            TextButton({ FileSpace.remove(ctx, f); folders = FileSpace.folders(ctx); found = null }) { Text(t("Remove"), fontSize = 12.sp) }
                        }
                    }
                    HSecondaryButton("Add a folder", Modifier.fillMaxWidth().testTag("filespace-add"), enabled = !working) { addFolder.launch(null) }
                    if (found == null) HPrimaryButton("Find big files", Modifier.fillMaxWidth().testTag("filespace-find"), enabled = !looking) { look() }
                    if (looking) WorkProgress("Looking through your files…")

                    val f = found
                    if (f != null && made.isEmpty() && !working) {
                        if (f.isEmpty()) Text(t("Nothing big found. Add another folder, or look again later."), color = Handy.palette.textSecondary, modifier = Modifier.testTag("filespace-none"))
                        f.forEach { it ->
                            val on = it.uri in picked
                            Row(Modifier.fillMaxWidth().dragSelectRow(drag, it.uri.toString()).clickable { if (on) picked.remove(it.uri) else picked.add(it.uri) }.testTag("filespace-item"), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(on, { c -> if (c) picked.add(it.uri) else picked.remove(it.uri) })
                                Column(Modifier.weight(1f)) {
                                    Text(it.name, maxLines = 1, fontWeight = FontWeight.SemiBold)
                                    Text(kindName(it.kind) + " · " + ShrinkEngine.human(it.bytes), fontSize = 12.sp, color = Handy.palette.textSecondary)
                                }
                            }
                        }
                        if (f.any { it.kind == FileRules.Kind.OLD }) Text(t("Nothing is ticked for you. Old files are only shown: tick one to put it in Recently Deleted."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                        if (picked.isNotEmpty()) HPrimaryButton(t("Make smaller"), Modifier.fillMaxWidth().testTag("filespace-make"),
                            enabled = f.any { it.uri in picked && it.kind != FileRules.Kind.OLD }) { make() }
                        val old = f.filter { it.uri in picked && it.kind == FileRules.Kind.OLD }
                        if (old.isNotEmpty()) HSecondaryButton(t("Goes to Recently Deleted"), Modifier.fillMaxWidth().testTag("filespace-old")) {
                            made.clear(); made.addAll(old.map { o -> FileSpace.Made(o, java.io.File(ctx.cacheDir, "none"), 0L, "") }); confirm = true
                        }
                    }
                    if (working) {
                        WorkProgress("Making checked copies…", done, total, started)
                        HSecondaryButton("Stop", Modifier.fillMaxWidth()) { job?.cancel(); working = false }
                    }
                    if (made.isNotEmpty() && !working && !confirm) {
                        Text(I18n.fmt("%d smaller copies ready to look at.", made.size) + " · " + ShrinkEngine.human(made.sumOf { it.saving }), fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("filespace-saving"))
                        made.toList().forEachIndexed { i, m ->
                            HCard(Modifier.fillMaxWidth().testTag("filespace-made")) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(m.keep, { c -> made[i] = m.copy(keep = c) })
                                        Column(Modifier.weight(1f)) {
                                            Text(m.item.name, maxLines = 1, fontWeight = FontWeight.SemiBold)
                                            Text(ShrinkEngine.human(m.item.bytes) + " → " + ShrinkEngine.human(m.after) + " · " + I18n.t(m.note), fontSize = 12.sp, color = Handy.palette.textSecondary)
                                        }
                                    }
                                    // Both seen before anything changes.
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        HSecondaryButton("Open the original", Modifier.weight(1f)) { open(m.item.uri, mime(m.item.kind)) }
                                        HSecondaryButton("Open the copy", Modifier.weight(1f).testTag("filespace-open-copy")) { open(Share.address(ctx, Share.steady(ctx, m.copy)), mime(m.item.kind)) }
                                    }
                                }
                            }
                        }
                        HPrimaryButton(I18n.fmt("Keep %d smaller copies", made.count { it.keep }), Modifier.fillMaxWidth().testTag("filespace-keep"), enabled = made.any { it.keep }) { confirm = true }
                    }
                    if (left.isNotEmpty() && !working) Text(t("Left as it is:") + " " + left.take(4).joinToString(", ") { "${it.first} (${t(it.second)})" }, fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.testTag("filespace-left"))
                    result?.let { Text(it, color = HandyColors.Accent, modifier = Modifier.testTag("filespace-result")) }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    if (confirm) androidx.compose.material3.AlertDialog(onDismissRequest = { confirm = false },
        title = { Text(I18n.fmt("Keep %d smaller copies", made.count { it.keep })) },
        text = { Text(t("Big videos, PDFs and recordings, made smaller in one go.") + " " + t("The originals go to Recently Deleted for 30 days.")) },
        confirmButton = { TextButton({
            confirm = false; working = true
            scope.launch {
                val old = made.filter { it.after == 0L }
                val k = withContext(Dispatchers.IO) { FileSpace.keep(ctx, made.filter { it.after > 0L }) }
                val o = withContext(Dispatchers.IO) { old.count { m -> FileSpace.bin(ctx, m.item) } }
                working = false; made.clear(); found = null
                result = I18n.f("%@ freed.", ShrinkEngine.human(k.freed + old.sumOf { it.item.bytes })) + if (k.failed > 0) " " + I18n.fmt("%d stayed as they were: their copy couldn't be put next to them.", k.failed) else ""
                com.handytools.app.tools.bin.DeletedNotice.show(ctx, com.handytools.app.tools.bin.DeletedNotice.APP)
                if (k.kept + o == 0) result = t("The copy couldn't be saved.")
            }
        }, Modifier.testTag("filespace-keep-yes")) { Text(t("Keep")) } },
        dismissButton = { TextButton({ confirm = false; if (made.any { it.after == 0L }) made.clear() }) { Text(t("Cancel")) } })
}
