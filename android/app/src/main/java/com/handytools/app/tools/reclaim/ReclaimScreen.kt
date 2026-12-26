package com.handytools.app.tools.reclaim

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.handytools.app.I18n
import com.handytools.app.tools.bin.DeletedNotice
import com.handytools.app.tools.shrink.ShrinkEngine
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Free up space (bulk) — Part A. Scans photos AND videos together, pre-picks the biggest, shrinks the whole batch
 * with the frame-checked ShrinkEngine (the run lives in ReclaimJob, so it carries on if you leave and notifies when
 * it's done), previews each before->after, totals the GB reclaimed through the pure Reclaim engine, then on one tap
 * keeps the smaller copies and moves the originals to the phone's recoverable bin (30 days, never a hard delete).
 * Reachable from Shrink Videos, Shrink Photos, Converter, Fit-it and Cleanup via LocalOpenTool("reclaim").
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ReclaimScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = ReclaimJob.state
    var stage by remember {
        mutableStateOf(
            when {
                s.running -> "working"
                s.finished && s.made.isNotEmpty() -> "results"
                else -> "start"
            }
        )
    }
    val found = remember { mutableStateListOf<Pair<ShrinkEngine.Item, Boolean>>() }
    val picked = remember { mutableStateListOf<Uri>() }
    var reclaimed by remember { mutableStateOf(0L) }
    var note by remember { mutableStateOf<String?>(null) }
    var pendingKeep by remember { mutableStateOf<List<Pair<ShrinkEngine.Made, Boolean>>>(emptyList()) }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var freeNow by remember { mutableStateOf(ReclaimRun.freeBytes(ctx)) }
    var saved by remember { mutableStateOf(if (!s.running && stage == "start") ReclaimRun.load(ctx)?.takeIf { ReclaimRun.unfinished(it) } else null) }
    var comparing by remember { mutableStateOf<Pair<ShrinkEngine.Made, Boolean>?>(null) }

    // When the background run finishes (possibly while away), show the results.
    LaunchedEffect(s.finished) { if (s.finished && stage == "working") stage = "results" }

    val trash = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            reclaimed += pendingKeep.sumOf { it.first.saving }
            DeletedNotice.show(ctx, DeletedNotice.PHOTOS)
            pendingKeep.forEach { it.first.file.delete() }
            val ids = pendingKeep.map { it.first.item.uri.toString() }
            s.kept.addAll(ids)
            ReclaimRun.update(ctx) { it.copy(kept = (it.kept + ids).distinct()) }
            freeNow = ReclaimRun.freeBytes(ctx)
            // Kept while the rest are still being made: stay on the run. Everything decided: done.
            if (!s.running && s.made.none { it.first.keepNew && it.first.item.uri.toString() !in s.kept }) { ReclaimRun.clear(ctx); stage = "done" }
        } else {
            reclaimed = 0
            note = I18n.t("Your originals were kept.") + " " + I18n.t("The smaller copies are in Photos too, next to them — delete either one in Photos.")
            stage = "done"
        }
    }

    fun scan() {
        note = null
        scope.launch {
            val photos = withContext(Dispatchers.IO) { ShrinkEngine.candidates(ctx, videos = false) }
            val vids = withContext(Dispatchers.IO) { ShrinkEngine.candidates(ctx, videos = true) }
            val combined = (photos.map { it to false } + vids.map { it to true }).sortedByDescending { it.first.bytes }
            found.clear(); found.addAll(combined)
            val big = Reclaim.biggest(
                photos.map { Reclaim.Pick(it.uri.toString(), it.bytes, false) },
                vids.map { Reclaim.Pick(it.uri.toString(), it.bytes, true) }, 20
            ).map { it.id }.toSet()
            picked.clear(); picked.addAll(combined.filter { it.first.uri.toString() in big }.map { it.first.uri })
            stage = "picking"
        }
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { scan() }
    // Files too: big videos and photos from Downloads, Documents or any folder, through Android's own picker, in the same batch.
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        scope.launch {
            val add = withContext(Dispatchers.IO) { uris.mapNotNull { ReclaimFiles.item(ctx, it) } }.filter { a -> found.none { it.first.uri == a.first.uri } }
            if (add.isEmpty()) { if (uris.isNotEmpty()) note = I18n.t("Only videos, JPEG and PNG pictures can be made smaller here."); return@launch }
            val all = ReclaimRun.order(found + add) { it.first.bytes }
            found.clear(); found.addAll(all); picked.addAll(add.map { it.first.uri })
            stage = "picking"
        }
    }
    fun askAndScan() {
        val p = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
                else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        perm.launch(p)
    }

    fun pickBiggest(n: Int) { picked.clear(); picked.addAll(found.take(n).map { it.first.uri }) }

    fun run() {
        val chosen = found.filter { it.first.uri in picked }
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        ReclaimJob.start(ctx, chosen)
        stage = "working"
    }

    fun keep() {
        val all = s.made.filter { it.first.keepNew && it.first.item.uri.toString() !in s.kept }
        // Files picked from Downloads/Documents: the copy takes the file's place, the original goes to Tenzy's Recently deleted.
        val files = all.filter { ReclaimFiles.isFile(it.first.item.uri) }
        val chosen = all - files.toSet()
        if (files.isNotEmpty()) scope.launch {
            val done = withContext(Dispatchers.IO) { files.filter { ReclaimFiles.keep(ctx, it.first) } }
            val ids = done.map { it.first.item.uri.toString() }
            s.kept.addAll(ids); reclaimed += done.filter { it.first.newType == null }.sumOf { it.first.saving }
            done.firstOrNull { it.first.newType != null }?.let { note = I18n.t("Saved next to it as %@. The PNG is still there.").replace("%@", it.first.newType!!) }
            ReclaimRun.update(ctx) { it.copy(kept = (it.kept + ids).distinct()) }
            freeNow = ReclaimRun.freeBytes(ctx)
            if (done.size < files.size) note = I18n.t("Some files couldn't be replaced, so they were left as they were.")
            if (chosen.isEmpty() && !s.running && s.made.none { it.first.keepNew && it.first.item.uri.toString() !in s.kept }) { ReclaimRun.clear(ctx); stage = "done" }
        }
        if (chosen.isEmpty()) return
        if (Build.VERSION.SDK_INT < 30) { note = I18n.t("Keeping smaller copies needs Android 11 or newer."); return }
        scope.launch {
            val saved = withContext(Dispatchers.IO) { chosen.filter { ShrinkEngine.saveCopy(ctx, it.first, it.second) != null } }
            if (saved.isEmpty()) { note = I18n.t("Photos didn't take the new copies, so nothing changed. Try again."); return@launch }
            pendingKeep = saved
            val sender = MediaStore.createTrashRequest(ctx.contentResolver, saved.map { it.first.item.uri }, true).intentSender
            trash.launch(IntentSenderRequest.Builder(sender).build())
        }
    }

    PowerToolPage("reclaim", compactHeader = stage == "working" || stage == "results") {
        when (stage) {
            "start" -> {
                Text(I18n.t("Scan your phone for the biggest photos and videos, shrink a whole batch at once without losing the picture, and get the space back. You see every before and after first, and the originals go to the bin for 30 days — nothing is deleted for good."),
                     color = Handy.palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                FreeLine(freeNow)
                saved?.let { sv ->
                    HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(I18n.t("Your last run stopped part way."), fontWeight = FontWeight.SemiBold)
                            Text(I18n.t("%d ready to review, %d still to do.").replaceFirst("%d", sv.done.count { it.id !in sv.kept }.toString()).replaceFirst("%d", sv.todo.size.toString()),
                                 style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                            HPrimaryButton(I18n.t("Carry on where it stopped"), Modifier.fillMaxWidth().testTag("reclaim-resume")) {
                                if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                                saved = null; if (ReclaimJob.resume(ctx)) stage = if (s.running) "working" else "results"
                            }
                            HSecondaryButton(I18n.t("Start fresh")) { s.reset(ctx); saved = null }
                        }
                    }
                }
                HPrimaryButton(I18n.t("Find the biggest photos & videos"), Modifier.fillMaxWidth().testTag("reclaim-find")) { askAndScan() }
                HSecondaryButton(I18n.t("Add files from Downloads or Documents"), Modifier.fillMaxWidth().testTag("reclaim-add-files")) { pickFiles.launch(arrayOf("video/*", "image/jpeg", "image/png")) }
            }
            "picking" -> {
                if (found.isEmpty()) {
                    Text(I18n.t("Nothing big enough to shrink — your photos and videos are already small."))
                    HSecondaryButton(I18n.t("Look again")) { scan() }
                } else {
                    Text("${found.size} ${I18n.t("items")} · ${Reclaim.human(found.sumOf { it.first.bytes })} ${I18n.t("in all")}", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(picked.size == minOf(20, found.size), { pickBiggest(20) }, { Text(I18n.t("Biggest 20")) }, modifier = Modifier.testTag("reclaim-biggest20"))
                        FilterChip(picked.size == minOf(50, found.size), { pickBiggest(50) }, { Text(I18n.t("Biggest 50")) })
                        TextButton({ if (picked.size == found.size) picked.clear() else { picked.clear(); picked.addAll(found.map { it.first.uri }) } }) {
                            Text(I18n.t(if (picked.size == found.size) "Pick none" else "Pick all"))
                        }
                    }
                    found.forEach { pair ->
                        val it = pair.first
                        Row(Modifier.fillMaxWidth().clickable { if (it.uri in picked) picked.remove(it.uri) else picked.add(it.uri) }.testTag("reclaim-pick"),
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(it.uri in picked, onCheckedChange = null)
                            Thumb(it.uri)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(ShrinkEngine.human(it.bytes), fontWeight = FontWeight.SemiBold)
                                Text((if (ReclaimFiles.isFile(it.uri)) I18n.t("File") else if (pair.second) I18n.t("Video") else I18n.t("Photo")) + " · " + it.name, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 1)
                            }
                        }
                    }
                    HSecondaryButton(I18n.t("Add files from Downloads or Documents"), Modifier.fillMaxWidth().testTag("reclaim-add-files")) { pickFiles.launch(arrayOf("video/*", "image/jpeg", "image/png")) }
                    HPrimaryButton("${I18n.t("Shrink")} ${picked.size}", Modifier.fillMaxWidth().testTag("reclaim-run"), enabled = picked.isNotEmpty()) { run() }
                }
            }
            "working" -> {
                Text(I18n.t("%d of %d done").replaceFirst("%d", (s.made.size + s.skipped).toString()).replaceFirst("%d", s.total.toString()), fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth()) {
                    Text(s.leftLine.ifEmpty { I18n.t("Working out the time left…") }, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).testTag("reclaim-eta"))
                    Text(I18n.t("%@ of %@").replaceFirst("%@", Reclaim.human((s.progress * s.totalBytes).toLong())).replaceFirst("%@", Reclaim.human(s.totalBytes)),
                         style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                }
                Text(I18n.t("It carries on if you leave Tenzy, at the same speed, and tells you when it's done. Each finished one is saved, so nothing is lost if it stops."),
                     style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                HSecondaryButton(I18n.t("Stop")) { s.cancel(); ReclaimService.stop(ctx); stage = "results"; note = I18n.t("Stopped. Here's what was finished — tap Carry on next time to do the rest.") }
                if (s.made.isNotEmpty()) {
                    val ready = s.made.filter { it.first.keepNew && it.first.item.uri.toString() !in s.kept }
                    Text(I18n.t("Ready so far: %@ back").replace("%@", Reclaim.human(ready.sumOf { it.first.saving })), fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("reclaim-live"))
                    s.made.forEachIndexed { i, m -> ResultRow(s, i, m) { comparing = m } }
                    if (ready.isNotEmpty()) HPrimaryButton(I18n.t("Keep these %d now").replace("%d", ready.size.toString()), Modifier.fillMaxWidth().testTag("reclaim-keep-now")) { keep() }
                }
            }
            "results" -> {
                val total2 = Reclaim.summary(s.made.filter { it.first.keepNew }.map {
                    Reclaim.Outcome(it.first.item.uri.toString(), it.first.item.bytes, it.first.after, it.first.worstDb)
                })
                Text(if (s.made.isEmpty()) I18n.t("None of these could get smaller without a visible change, so they're left as they are.")
                     else I18n.t("You'll get back %@.").replace("%@", Reclaim.human(total2.reclaimed)), style = MaterialTheme.typography.titleMedium)
                if (s.skipped > 0) Text("${s.skipped} ${I18n.t("left as they are — smaller copies would have looked different or saved too little.")}",
                                      style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                s.made.forEachIndexed { i, m -> ResultRow(s, i, m) { comparing = m } }
                s.left.forEach { l ->
                    Row(Modifier.fillMaxWidth().testTag("reclaim-left"), verticalAlignment = Alignment.CenterVertically) {
                        Thumb(l.first.uri); Spacer(Modifier.width(10.dp))
                        Column {
                            Text(I18n.t("Left as it is"), fontWeight = FontWeight.SemiBold)
                            Text(I18n.t(ShrinkEngine.why[l.first.uri.toString()] ?: "A smaller copy would look different or save too little"),
                                 style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                        }
                    }
                }
                if (s.made.any { it.first.keepNew && it.first.item.uri.toString() !in s.kept }) {
                    HPrimaryButton("${I18n.t("Keep")} ${s.made.count { it.first.keepNew && it.first.item.uri.toString() !in s.kept }} ${I18n.t("smaller copies")}", Modifier.fillMaxWidth().testTag("reclaim-keep-all")) { keep() }
                    Text(I18n.t("The new copies go next to the originals with the same date. Android then asks to move the originals to the bin — they stay there 30 days."),
                         style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                }
                HSecondaryButton(I18n.t("Start over")) { s.reset(ctx); stage = "start" }
            }
            "done" -> {
                if (reclaimed > 0) {
                    Text(I18n.t("Done — %@ reclaimed.").replace("%@", Reclaim.human(reclaimed)), style = MaterialTheme.typography.titleMedium, color = HandyColors.Accent)
                    Row(Modifier.fillMaxWidth().testTag("reclaim-before-after"), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column { Text(I18n.t("Free before"), style = MaterialTheme.typography.labelSmall); Text(Reclaim.human(s.freeBefore), fontWeight = FontWeight.SemiBold) }
                        Text("→", style = MaterialTheme.typography.titleMedium)
                        Column { Text(I18n.t("Free now"), style = MaterialTheme.typography.labelSmall); Text(Reclaim.human(freeNow), fontWeight = FontWeight.SemiBold) }
                    }
                    Text(I18n.t("The originals are in the phone's bin for 30 days, so you can get them back. Space is freed when the bin is emptied."),
                         style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.testTag("reclaim-honest"))
                }
                HSecondaryButton(I18n.t("Free up more")) { s.reset(ctx); scan() }
            }
        }
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
    }
    comparing?.let { c -> SideBySide(c.first, c.second) { comparing = null } }
}

@Composable
private fun FreeLine(free: Long) {
    Text(I18n.t("Free on this phone: %@").replace("%@", Reclaim.human(free)), style = MaterialTheme.typography.bodySmall,
         fontWeight = FontWeight.SemiBold, color = Handy.palette.textSecondary, modifier = Modifier.testTag("reclaim-free"))
}

/** One result: its picture, the sizes, a side-by-side look, and keep new or keep original. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ResultRow(s: ReclaimJob.State, i: Int, m: Pair<ShrinkEngine.Made, Boolean>, compare: () -> Unit) {
    val isKept = m.first.item.uri.toString() in s.kept
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Thumb(m.first.item.uri, Modifier.clickable { compare() }.testTag("reclaim-preview"))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("${ShrinkEngine.human(m.first.item.bytes)} → ${ShrinkEngine.human(m.first.after)}", fontWeight = FontWeight.SemiBold)
                    Text(I18n.t("%@ smaller · looks the same").replace("%@", ShrinkEngine.human(m.first.saving)), color = HandyColors.Accent, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    m.first.newType?.let { t -> Text(I18n.t("Won't shrink as PNG. Pick Keep new to save it as %@.").replace("%@", t), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
                    TextButton(compare) { Text(I18n.t("Compare with the original")) }
                }
                if (isKept) Text(I18n.t("Kept"), color = HandyColors.Accent, fontWeight = FontWeight.SemiBold)
            }
            if (!isKept) SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().testTag("reclaim-keep")) {
                SegmentedButton(m.first.keepNew, { if (i < s.made.size) s.made[i] = m.first.copy(keepNew = true) to m.second }, SegmentedButtonDefaults.itemShape(0, 2)) { Text(I18n.t("Keep new")) }
                SegmentedButton(!m.first.keepNew, { if (i < s.made.size) s.made[i] = m.first.copy(keepNew = false) to m.second }, SegmentedButtonDefaults.itemShape(1, 2)) { Text(I18n.t("Keep original")) }
            }
        }
    }
}

/** The reduced copy next to the original (25 Dec, Manan): both play together, so the person sees both before keeping. */
@Composable
private fun SideBySide(m: ShrinkEngine.Made, video: Boolean, close: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = close, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        HCard(Modifier.fillMaxWidth().padding(12.dp).testTag("reclaim-compare")) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(I18n.t("Compare"), style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth().height(320.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pane(m.item.uri, video, "${I18n.t("Original")} · ${ShrinkEngine.human(m.item.bytes)}", Modifier.weight(1f))
                    Pane(Uri.fromFile(m.file), video, "${I18n.t("New")} · ${ShrinkEngine.human(m.after)}", Modifier.weight(1f))
                }
                HPrimaryButton(I18n.t("Done"), Modifier.fillMaxWidth().testTag("compare-done")) { close() }
            }
        }
    }
}

@Composable
private fun Pane(uri: Uri, video: Boolean, label: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (video) androidx.compose.ui.viewinterop.AndroidView(factory = { c ->
            android.widget.VideoView(c).apply { setVideoURI(uri); setOnPreparedListener { p -> p.isLooping = true; p.setVolume(0f, 0f); start() } }
        }, modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(10.dp)))
        else {
            val ctx = LocalContext.current
            var bmp by remember(uri) { mutableStateOf<android.graphics.Bitmap?>(null) }
            LaunchedEffect(uri) { bmp = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }) } }.getOrNull() } }
            bmp?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().weight(1f)) } ?: Spacer(Modifier.weight(1f))
        }
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun Thumb(uri: Uri, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var bmp by remember(uri) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(uri) {
        bmp = withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT >= 29) runCatching { ctx.contentResolver.loadThumbnail(uri, android.util.Size(160, 160), null) }.getOrNull() else null
        }
    }
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = modifier.size(56.dp).clip(RoundedCornerShape(10.dp)))
    else Spacer(modifier.size(56.dp))
}

private fun preview(ctx: android.content.Context, m: ShrinkEngine.Made, videos: Boolean) {
    val u = runCatching { FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", m.file) }.getOrNull() ?: return
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, if (videos) "video/mp4" else "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
}
