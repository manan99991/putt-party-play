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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Free up space (bulk) — Part A. One screen that scans photos AND videos together, pre-picks the biggest, shrinks the
 * whole batch with the existing frame-checked ShrinkEngine, shows each before→after with a preview, totals the GB
 * reclaimed through the pure Reclaim engine, then — on one tap — keeps the smaller copies and moves the originals to
 * the phone's recoverable bin (30 days, never a hard delete). Reachable from Shrink Videos, Shrink Photos, Converter,
 * Fit-it and Cleanup via LocalOpenTool("reclaim").
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ReclaimScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var stage by remember { mutableStateOf("start") }
    // Combined candidates, biggest first: (item, isVideo).
    val found = remember { mutableStateListOf<Pair<ShrinkEngine.Item, Boolean>>() }
    val picked = remember { mutableStateListOf<Uri>() }
    val made = remember { mutableStateListOf<Pair<ShrinkEngine.Made, Boolean>>() }
    var progress by remember { mutableStateOf(0f) }
    var current by remember { mutableStateOf(0) }
    var total by remember { mutableStateOf(0) }
    var etaMs by remember { mutableStateOf(0L) }
    var startMs by remember { mutableStateOf(0L) }
    var skipped by remember { mutableStateOf(0) }
    var reclaimed by remember { mutableStateOf(0L) }
    var note by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var pendingKeep by remember { mutableStateOf<List<Pair<ShrinkEngine.Made, Boolean>>>(emptyList()) }

    val trash = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            reclaimed = pendingKeep.sumOf { it.first.saving }
            DeletedNotice.show(ctx, DeletedNotice.PHOTOS)
            pendingKeep.forEach { it.first.file.delete() }
            stage = "done"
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
            // Smart default: the biggest 20 across both, picked for you.
            val big = Reclaim.biggest(
                photos.map { Reclaim.Pick(it.uri.toString(), it.bytes, false) },
                vids.map { Reclaim.Pick(it.uri.toString(), it.bytes, true) }, 20
            ).map { it.id }.toSet()
            picked.clear(); picked.addAll(combined.filter { it.first.uri.toString() in big }.map { it.first.uri })
            stage = "picking"
        }
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { scan() }
    fun askAndScan() {
        val p = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
                else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        perm.launch(p)
    }

    fun pickBiggest(n: Int) { picked.clear(); picked.addAll(found.take(n).map { it.first.uri }) }

    fun run() {
        val chosen = found.filter { it.first.uri in picked }
        made.clear(); skipped = 0; progress = 0f; current = 0; total = chosen.size; etaMs = 0; startMs = System.currentTimeMillis(); stage = "working"
        job = scope.launch {
            for ((i, pair) in chosen.withIndex()) {
                current = i
                val item = pair.first; val isVid = pair.second
                val r = if (isVid) ShrinkEngine.video(ctx, item) { p -> progress = (i + p) / chosen.size } else ShrinkEngine.photo(ctx, item)
                progress = (i + 1f) / chosen.size
                val done = i + 1
                val elapsed = System.currentTimeMillis() - startMs
                etaMs = if (done > 0 && done < chosen.size) elapsed / done * (chosen.size - done) else 0L
                if (r != null) made += (r to isVid) else skipped++
            }
            stage = "results"
        }
    }

    fun keep() {
        if (Build.VERSION.SDK_INT < 30) { note = I18n.t("Keeping smaller copies needs Android 11 or newer."); return }
        val chosen = made.filter { it.first.keepNew }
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
                HPrimaryButton(I18n.t("Find the biggest photos & videos"), Modifier.fillMaxWidth().testTag("reclaim-find")) { askAndScan() }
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
                                Text((if (pair.second) I18n.t("Video") else I18n.t("Photo")) + " · " + it.name, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 1)
                            }
                        }
                    }
                    HPrimaryButton("${I18n.t("Shrink")} ${picked.size}", Modifier.fillMaxWidth().testTag("reclaim-run"), enabled = picked.isNotEmpty()) { run() }
                }
            }
            "working" -> {
                Text("${I18n.t("Item")} ${current + 1} ${I18n.t("of")} $total", fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Text("${(progress * 100).toInt()}%" + (if (etaMs > 0) " · " + timeLeft(etaMs) else ""), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                HSecondaryButton(I18n.t("Stop")) { job?.cancel(); stage = "results"; note = I18n.t("Stopped. Here's what was finished.") }
            }
            "results" -> {
                val total2 = Reclaim.summary(made.filter { it.first.keepNew }.map {
                    Reclaim.Outcome(it.first.item.uri.toString(), it.first.item.bytes, it.first.after, it.first.worstDb)
                })
                Text(if (made.isEmpty()) I18n.t("None of these could get smaller without a visible change, so they're left as they are.")
                     else I18n.t("You'll get back %@.").replace("%@", Reclaim.human(total2.reclaimed)), style = MaterialTheme.typography.titleMedium)
                if (skipped > 0) Text("$skipped ${I18n.t("left as they are — smaller copies would have looked different or saved too little.")}",
                                      style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                made.forEachIndexed { i, m ->
                    HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Thumb(m.first.item.uri, Modifier.clickable { preview(ctx, m.first, m.second) }.testTag("reclaim-preview"))
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("${ShrinkEngine.human(m.first.item.bytes)} → ${ShrinkEngine.human(m.first.after)}", fontWeight = FontWeight.SemiBold)
                                    Text(I18n.t("%@ smaller · looks the same").replace("%@", ShrinkEngine.human(m.first.saving)), color = HandyColors.Accent, style = MaterialTheme.typography.bodySmall)
                                    TextButton({ preview(ctx, m.first, m.second) }) { Text(I18n.t("Preview the new copy")) }
                                }
                            }
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().testTag("reclaim-keep")) {
                                SegmentedButton(m.first.keepNew, { made[i] = m.first.copy(keepNew = true) to m.second }, SegmentedButtonDefaults.itemShape(0, 2)) { Text(I18n.t("Keep new")) }
                                SegmentedButton(!m.first.keepNew, { made[i] = m.first.copy(keepNew = false) to m.second }, SegmentedButtonDefaults.itemShape(1, 2)) { Text(I18n.t("Keep original")) }
                            }
                        }
                    }
                }
                if (made.any { it.first.keepNew }) {
                    HPrimaryButton("${I18n.t("Keep")} ${made.count { it.first.keepNew }} ${I18n.t("smaller copies")}", Modifier.fillMaxWidth().testTag("reclaim-keep-all")) { keep() }
                    Text(I18n.t("The new copies go next to the originals with the same date. Android then asks to move the originals to the bin — they stay there 30 days."),
                         style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                }
                HSecondaryButton(I18n.t("Start over")) { made.forEach { it.first.file.delete() }; made.clear(); stage = "start" }
            }
            "done" -> {
                if (reclaimed > 0) {
                    Text(I18n.t("Done — %@ reclaimed.").replace("%@", Reclaim.human(reclaimed)), style = MaterialTheme.typography.titleMedium, color = HandyColors.Accent)
                    Text(I18n.t("The originals are in the phone's bin for 30 days, so you can get them back."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                }
                HSecondaryButton(I18n.t("Free up more")) { made.clear(); scan() }
            }
        }
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
    }
}

private fun timeLeft(ms: Long): String {
    val s = (ms / 1000).toInt()
    return if (s >= 60) "about ${s / 60} min left" else "about $s sec left"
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
