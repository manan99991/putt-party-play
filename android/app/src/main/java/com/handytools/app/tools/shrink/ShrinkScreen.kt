package com.handytools.app.tools.shrink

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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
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

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
/** Shrink Photos / Shrink Videos: find the big ones, shrink a batch, see each, keep new or original, see the space saved. */
@Composable
fun ShrinkScreen(videos: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val openReclaim = com.handytools.app.LocalOpenTool.current
    val noun = if (videos) "videos" else "photos"
    var stage by remember { mutableStateOf("start") }
    val found = remember { mutableStateListOf<ShrinkEngine.Item>() }
    val picked = remember { mutableStateListOf<Uri>() }
    val made = remember { mutableStateListOf<ShrinkEngine.Made>() }
    var progress by remember { mutableStateOf(0f) }
    var current by remember { mutableStateOf(0) }
    var skipped by remember { mutableStateOf(0) }
    var freed by remember { mutableStateOf(0L) }
    var note by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var pendingKeep by remember { mutableStateOf<List<ShrinkEngine.Made>>(emptyList()) }

    val trash = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            freed = pendingKeep.sumOf { it.saving }
            DeletedNotice.show(ctx, DeletedNotice.PHOTOS)
            pendingKeep.forEach { it.file.delete() }
            stage = "done"
        } else {
            freed = 0; note = I18n.t("Your originals were kept.") + " " + I18n.t("The smaller copies are in Photos too, next to them — delete either one in Photos.")
            stage = "done"
        }
    }

    fun find() {
        note = null
        scope.launch {
            val list = withContext(Dispatchers.IO) { ShrinkEngine.candidates(ctx, videos) }
            found.clear(); found.addAll(list); picked.clear(); picked.addAll(list.map { it.uri }); stage = "picking"
        }
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { find() }
    fun askAndFind() {
        val p = if (Build.VERSION.SDK_INT >= 33) arrayOf(if (videos) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_MEDIA_IMAGES)
                else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        perm.launch(p)
    }

    fun run() {
        val chosen = found.filter { it.uri in picked }
        made.clear(); skipped = 0; progress = 0f; current = 0; stage = "working"
        job = scope.launch {
            for ((i, it) in chosen.withIndex()) {
                current = i
                val r = if (videos) ShrinkEngine.video(ctx, it) { p -> progress = (i + p) / chosen.size } else ShrinkEngine.photo(ctx, it)
                progress = (i + 1f) / chosen.size
                if (r != null) made += r else skipped++
            }
            stage = "results"
        }
    }

    fun keep() {
        val chosen = made.filter { it.keepNew }
        if (Build.VERSION.SDK_INT < 30) { note = I18n.t("Keeping smaller copies needs Android 11 or newer."); return }
        scope.launch {
            val saved = withContext(Dispatchers.IO) { chosen.filter { ShrinkEngine.saveCopy(ctx, it, videos) != null } }
            if (saved.isEmpty()) { note = I18n.t("Photos didn't take the new copies, so nothing changed. Try again."); return@launch }
            pendingKeep = saved
            val sender = MediaStore.createTrashRequest(ctx.contentResolver, saved.map { it.item.uri }, true).intentSender
            trash.launch(IntentSenderRequest.Builder(sender).build())
        }
    }

    PowerToolPage(if (videos) "shrinkvideos" else "shrinkphotos") {
        when (stage) {
            "start" -> {
                Text(I18n.t(if (videos) "Each video is saved again in HEVC at its own size, then checked frame by frame. Only copies that look the same and save real space are offered."
                            else "JPEG photos are saved again with all their details (date, place, camera), then checked over the whole picture. Only copies that look the same and save real space are offered."),
                     color = Handy.palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                HPrimaryButton(I18n.t(if (videos) "Find big videos" else "Find big photos"), Modifier.fillMaxWidth().testTag("shrink-find")) { askAndFind() }
                HSecondaryButton(I18n.t("Free up space in bulk (photos + videos)"), Modifier.fillMaxWidth()) { openReclaim?.invoke("reclaim") }
            }
            "picking" -> {
                if (found.isEmpty()) {
                    Text(I18n.t(if (videos) "No videos big enough to shrink — they're already small." else "No JPEG or PNG photos big enough to shrink — your photos are already small."))
                    HSecondaryButton(I18n.t("Look again")) { find() }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${found.size} ${I18n.t(noun)} · ${ShrinkEngine.human(found.sumOf { it.bytes })}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton({ if (picked.size == found.size) picked.clear() else { picked.clear(); picked.addAll(found.map { it.uri }) } }) {
                            Text(I18n.t(if (picked.size == found.size) "Pick none" else "Pick all"))
                        }
                    }
                    found.forEach { it ->
                        Row(Modifier.fillMaxWidth().clickable { if (it.uri in picked) picked.remove(it.uri) else picked.add(it.uri) }.testTag("shrink-pick"),
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(it.uri in picked, onCheckedChange = null)
                            Thumb(it.uri)
                            Spacer(Modifier.width(10.dp))
                            Column { Text(ShrinkEngine.human(it.bytes), fontWeight = FontWeight.SemiBold); Text(it.name, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 1) }
                        }
                    }
                    HPrimaryButton("${I18n.t("Shrink")} ${picked.size} ${I18n.t(noun)}", Modifier.fillMaxWidth().testTag("shrink-run"), enabled = picked.isNotEmpty()) { run() }
                }
            }
            "working" -> {
                Text("${I18n.t(if (videos) "Video" else "Photo")} ${current + 1} ${I18n.t("of")} ${picked.size}", fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                HSecondaryButton(I18n.t("Stop")) { job?.cancel(); stage = "results"; note = I18n.t("Stopped. Here's what was finished.") }
            }
            "results" -> {
                val saving = made.filter { it.keepNew }.sumOf { it.saving }
                Text(if (made.isEmpty()) I18n.t("None of these could get smaller without a visible change, so they're left as they are.")
                     else I18n.t("You'll get back %@.").replace("%@", ShrinkEngine.human(saving)), style = MaterialTheme.typography.titleMedium)
                if (skipped > 0) Text("$skipped ${I18n.t(noun)} ${I18n.t("left as they are — smaller copies would have looked different or saved too little.")}",
                                      style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                made.forEachIndexed { i, m ->
                    HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Thumb(m.item.uri, Modifier.clickable { preview(ctx, m, videos) }.testTag("shrink-preview"))
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("${ShrinkEngine.human(m.item.bytes)} → ${ShrinkEngine.human(m.after)}", fontWeight = FontWeight.SemiBold)
                                    Text(I18n.t("%@ smaller · looks the same").replace("%@", ShrinkEngine.human(m.saving)), color = HandyColors.Accent, style = MaterialTheme.typography.bodySmall)
                                    TextButton({ preview(ctx, m, videos) }) { Text(I18n.t("Preview the new copy")) }
                                }
                            }
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().testTag("shrink-keep")) {
                                SegmentedButton(m.keepNew, { made[i] = m.copy(keepNew = true) }, SegmentedButtonDefaults.itemShape(0, 2)) { Text(I18n.t("Keep new")) }
                                SegmentedButton(!m.keepNew, { made[i] = m.copy(keepNew = false) }, SegmentedButtonDefaults.itemShape(1, 2)) { Text(I18n.t("Keep original")) }
                            }
                        }
                    }
                }
                if (made.any { it.keepNew }) {
                    HPrimaryButton("${I18n.t("Keep")} ${made.count { it.keepNew }} ${I18n.t("smaller copies")}", Modifier.fillMaxWidth().testTag("shrink-keep-all")) { keep() }
                    Text(I18n.t("The new copies go next to the originals with the same date. Android then asks to move the originals to the bin — they stay there 30 days."),
                         style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                }
                HSecondaryButton(I18n.t("Start over")) { made.forEach { it.file.delete() }; made.clear(); stage = "start" }
            }
            "done" -> {
                if (freed > 0) {
                    Text(I18n.t("Done — %@ saved.").replace("%@", ShrinkEngine.human(freed)), style = MaterialTheme.typography.titleMedium, color = HandyColors.Accent)
                    Text(I18n.t("The originals are in the phone's bin for 30 days, so you can get them back."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                }
                HSecondaryButton(I18n.t("Shrink more")) { made.clear(); find() }
            }
        }
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
        if (videos && (stage == "start" || stage == "done")) ReminderCard()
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

/** "Tell me when I have 10 / 20 / 50 / my own number of videos over 1 GB", with a test. */
@Composable
private fun ReminderCard() {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(ShrinkReminder.on(ctx)) }
    var limit by remember { mutableStateOf(ShrinkReminder.limit(ctx)) }
    var custom by remember { mutableStateOf("") }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    HCard(Modifier.fillMaxWidth()) {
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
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
