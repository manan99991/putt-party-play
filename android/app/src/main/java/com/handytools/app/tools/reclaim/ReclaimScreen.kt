package com.handytools.app.tools.reclaim

import android.Manifest
import android.app.Activity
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import com.handytools.app.I18n
import com.handytools.app.tools.bin.DeletedNotice
import com.handytools.app.tools.shrink.ShrinkEngine
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.dragSelectArea
import com.handytools.app.ui.dragSelectRow
import com.handytools.app.ui.rememberDragSelect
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
@Composable
fun ReclaimScreen() = BulkShrinkScreen(ShrinkKind.BOTH)

/** Which page this is: Free up space (photos and videos together), Shrink Videos or Shrink Photos. One flow behind all three. */
enum class ShrinkKind(val route: String, val tag: String, val photos: Boolean, val videos: Boolean, val job: ShrinkRun) {
    BOTH("reclaim", "reclaim", true, true, ReclaimJob),
    VIDEOS("shrinkvideos", "shrink", false, true, ShrinkVideosJob),
    PHOTOS("shrinkphotos", "shrink", true, false, ShrinkPhotosJob),
}

/** A tapped reminder about big videos: the page opens already looking for them. */
object ShrinkOpen { var find by androidx.compose.runtime.mutableStateOf(false) }

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun BulkShrinkScreen(kind: ShrinkKind, footer: @Composable () -> Unit = {}) {
    val ctx = LocalContext.current
    val job = kind.job
    val openTool = com.handytools.app.LocalOpenTool.current
    val scope = rememberCoroutineScope()
    val s = job.state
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
    var strength by remember { mutableStateOf(com.handytools.app.tools.shrink.VideoStrength.SAME) }
    var reclaimed by remember { mutableStateOf(0L) }
    var note by remember { mutableStateOf<String?>(null) }
    var pendingKeep by remember { mutableStateOf<List<Pair<ShrinkEngine.Made, Boolean>>>(emptyList()) }
    /** The copies saved for the question being asked. */
    var added by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var looking by remember { mutableStateOf<ShrinkEngine.Made?>(null) }; var lookingVideo by remember { mutableStateOf(false) }
    val drag = rememberDragSelect({ id -> picked.any { it.toString() == id } }) { id, on ->
        val u = Uri.parse(id); if (on) { if (u !in picked) picked.add(u) } else picked.remove(u)
    }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    // 26 Dec: free space before and after, a stopped run carried on, results as they land, files too, side by side.
    var freeNow by remember { mutableStateOf(ReclaimRun.freeBytes(ctx)) }
    var saved by remember { mutableStateOf(if (!s.running && stage == "start") ReclaimRun.load(ctx, kind.route)?.takeIf { ReclaimRun.unfinished(it) } else null) }
    var sideBySide by remember { mutableStateOf<ShrinkEngine.Made?>(null) }

    // When the background run finishes (possibly while away), show the results.
    LaunchedEffect(s.finished) { if (s.finished && stage == "working") stage = "results" }

    val trash = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            reclaimed += pendingKeep.sumOf { it.first.saving }
            DeletedNotice.show(ctx, DeletedNotice.PHOTOS)
            pendingKeep.forEach { it.first.file.delete() }
            val ids = pendingKeep.map { it.first.item.uri.toString() }
            s.kept.addAll(ids); ReclaimRun.update(ctx, kind.route) { it.copy(kept = (it.kept + ids).distinct()) }
            freeNow = ReclaimRun.freeBytes(ctx)
            // Kept while the rest are still being made: stay on the run. Everything decided: done.
            if (!s.running && s.made.none { it.first.keepNew && it.first.item.uri.toString() !in s.kept }) { ReclaimRun.clear(ctx, kind.route); stage = "done" }
        } else {
            // They said no: the copies just added go again, or the phone would hold more than before. The choices stay, to try once more.
            val back = added; added = emptyList()
            scope.launch(Dispatchers.IO) { back.forEach { u -> runCatching { ctx.contentResolver.delete(u, null, null) } } }
            reclaimed = 0
            note = I18n.t("Nothing was changed: your originals are as they were. Tap Keep to try again.")
        }
    }

    // Android ends the app when a permission is changed in Settings: where they were is kept, and brought back on return (25 Dec).
    val memo = remember { ctx.getSharedPreferences("resume", 0) }; val memoKey = "reclaim." + kind.route
    fun keepPlace(st: String) { if (st == "picking") memo.edit().putString(memoKey, Resume.write(Resume.Was(st, ticked = picked.map { it.toString() }, at = System.currentTimeMillis()))).apply() else if (st != "start") memo.edit().remove(memoKey).apply() }
    var restore by remember { mutableStateOf<List<String>?>(null) }

    fun scan() {
        note = null
        scope.launch {
            val photos = withContext(Dispatchers.IO) { if (kind.photos) ShrinkEngine.candidates(ctx, videos = false) else emptyList() }
            val vids = withContext(Dispatchers.IO) { if (kind.videos) ShrinkEngine.candidates(ctx, videos = true) else emptyList() }
            val combined = (photos.map { it to false } + vids.map { it to true }).sortedByDescending { it.first.bytes }
            found.clear(); found.addAll(combined)
            val big = Reclaim.biggest(
                photos.map { Reclaim.Pick(it.uri.toString(), it.bytes, false) },
                vids.map { Reclaim.Pick(it.uri.toString(), it.bytes, true) }, 20
            ).map { it.id }.toSet()
            picked.clear(); picked.addAll(combined.filter { it.first.uri.toString() in big }.map { it.first.uri })
            restore?.let { kept -> restore = null; picked.clear(); picked.addAll(Resume.ticks(kept, combined.map { it.first.uri.toString() }).map(Uri::parse)) }
            stage = "picking"
        }
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { scan() }
    // Files too: big videos and pictures from Downloads, Documents or any folder, through Android's own picker, in the same batch.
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
        val p = if (Build.VERSION.SDK_INT >= 33) listOfNotNull(Manifest.permission.READ_MEDIA_IMAGES.takeIf { kind.photos }, Manifest.permission.READ_MEDIA_VIDEO.takeIf { kind.videos }, Manifest.permission.ACCESS_MEDIA_LOCATION).toTypedArray()
                else listOfNotNull(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.ACCESS_MEDIA_LOCATION.takeIf { Build.VERSION.SDK_INT >= 29 }).toTypedArray()
        perm.launch(p)
    }

    fun pickBiggest(n: Int) { picked.clear(); picked.addAll(found.take(n).map { it.first.uri }) }

    fun run() {
        val chosen = found.filter { it.first.uri in picked }
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        job.start(ctx, chosen, strength)
        stage = "working"
    }

    fun keep() {
        val all = s.made.filter { it.first.keepNew && it.first.item.uri.toString() !in s.kept }
        // Files picked from Downloads/Documents: the copy takes the file's place (or, as another type, goes beside it in
        // Downloads), the original goes to Tenzy's Recently deleted.
        val files = all.filter { ReclaimFiles.isFile(it.first.item.uri) }
        val chosen = all - files.toSet()
        if (files.isNotEmpty()) scope.launch {
            val done = withContext(Dispatchers.IO) { files.filter { ReclaimFiles.keep(ctx, it.first) } }
            val ids = done.map { it.first.item.uri.toString() }
            s.kept.addAll(ids); reclaimed += done.filter { it.first.newType == null }.sumOf { it.first.saving }
            ReclaimRun.update(ctx, kind.route) { it.copy(kept = (it.kept + ids).distinct()) }
            freeNow = ReclaimRun.freeBytes(ctx)
            done.firstNotNullOfOrNull { it.first.newType }?.let { t -> note = I18n.t("Saved next to it as %@. The PNG is still there.").replace("%@", t) }
            if (done.size < files.size) note = I18n.t("Some files couldn't be replaced, so they were left as they were.")
            if (chosen.isEmpty() && !s.running && s.made.none { it.first.keepNew && it.first.item.uri.toString() !in s.kept }) { ReclaimRun.clear(ctx, kind.route); stage = "done" }
        }
        if (chosen.isEmpty()) return
        scope.launch {
            note = null
            val pairs = withContext(Dispatchers.IO) { chosen.mapNotNull { m -> ShrinkEngine.saveCopy(ctx, m.first, m.second)?.let { m to it } } }
            val saved = pairs.map { it.first }; added = pairs.map { it.second }
            if (saved.isEmpty()) { note = I18n.t("Photos didn't take the new copies, so nothing changed. Try again."); return@launch }
            if (Build.VERSION.SDK_INT < 30) {
                // Before Android 11 an app can't ask the phone to bin someone's photos: the new copies are saved and nothing is deleted.
                saved.forEach { it.first.file.delete() }
                note = I18n.t("Saved. The originals are still there: delete them in your gallery when you're happy."); reclaimed = 0; stage = "done"
                return@launch
            }
            pendingKeep = saved
            val sender = MediaStore.createTrashRequest(ctx.contentResolver, saved.map { it.first.item.uri }, true).intentSender
            trash.launch(IntentSenderRequest.Builder(sender).build())
        }
    }

    // Back after Android ended the app: the same step, with the same ticks, once the photos are read again.
    LaunchedEffect(Unit) { if (stage == "start" && !s.running) Resume.read(memo.getString(memoKey, null), System.currentTimeMillis())?.takeIf { it.stage == "picking" }?.let { restore = it.ticked; askAndScan() } }
    LaunchedEffect(stage, picked.size) { keepPlace(stage) }
    LaunchedEffect(ShrinkOpen.find) { if (ShrinkOpen.find && kind.videos && stage == "start") { ShrinkOpen.find = false; askAndScan() } }
    PowerToolPage(kind.route, compactHeader = stage == "working" || stage == "results") {
        when (stage) {
            "start" -> {
                Text(I18n.t(when (kind) {
                    ShrinkKind.BOTH -> "You see every before and after first. The originals stay in the trash for 30 days."
                    ShrinkKind.VIDEOS -> "About half the size, checked frame by frame. You see each one before you keep it."
                    ShrinkKind.PHOTOS -> "Smaller copies that look the same, with their date and place kept. You see each one before you keep it."
                }),
                     color = Handy.palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(14.dp))
                Text(I18n.t("Free on this phone: %@").replace("%@", Reclaim.human(freeNow)), style = MaterialTheme.typography.bodySmall,
                     fontWeight = FontWeight.SemiBold, color = Handy.palette.textSecondary, modifier = Modifier.testTag("reclaim-free"))
                saved?.let { sv ->
                    Spacer(Modifier.height(8.dp))
                    HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(I18n.t("Your last run stopped part way."), fontWeight = FontWeight.SemiBold)
                            Text(I18n.t("%d ready to review, %d still to do.").replaceFirst("%d", sv.done.count { it.id !in sv.kept }.toString()).replaceFirst("%d", sv.todo.size.toString()),
                                 style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                            HPrimaryButton(I18n.t("Carry on where it stopped"), Modifier.fillMaxWidth().testTag("reclaim-resume")) {
                                if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                                saved = null; if (job.resume(ctx)) stage = if (s.running) "working" else "results"
                            }
                            HSecondaryButton(I18n.t("Start fresh")) { s.reset(ctx); saved = null }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                HPrimaryButton(I18n.t(when (kind) { ShrinkKind.BOTH -> "Find the biggest photos & videos"; ShrinkKind.VIDEOS -> "Find big videos"; ShrinkKind.PHOTOS -> "Find big photos" }),
                    Modifier.fillMaxWidth().testTag("${kind.tag}-find")) { askAndScan() }
                Spacer(Modifier.height(8.dp))
                HSecondaryButton(I18n.t("Add files from Downloads or Documents"), Modifier.fillMaxWidth().testTag("reclaim-add-files")) { pickFiles.launch(arrayOf("video/*", "image/jpeg", "image/png")) }
                if (kind == ShrinkKind.BOTH) {
                    var files by remember { mutableStateOf(false) }
                    Spacer(Modifier.height(8.dp))
                    HSecondaryButton(I18n.t("Files too: PDFs, recordings, videos in folders"), Modifier.fillMaxWidth().testTag("reclaim-files")) { files = true }
                    if (files) FileSpacePage { files = false }
                }
                if (kind != ShrinkKind.BOTH) Spacer(Modifier.height(8.dp))
                if (kind != ShrinkKind.BOTH) HSecondaryButton(I18n.t("Free up space in bulk (photos + videos)"), Modifier.fillMaxWidth()) { openTool?.invoke("reclaim") }
            }
            "picking" -> {
                if (found.isEmpty()) {
                    Text(I18n.t("Nothing big enough to shrink — your photos and videos are already small."))
                    HSecondaryButton(I18n.t("Look again")) { scan() }
                } else {
                    Text(I18n.t(if (found.size == 1) "1 photo or video" else "%@ photos and videos").replace("%@", "${found.size}") + " · ${Reclaim.human(found.sumOf { it.first.bytes })} ${I18n.t("in all")}", fontWeight = FontWeight.SemiBold)
                    com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (found.size > 20) FilterChip(picked.size == 20, { pickBiggest(20) }, { Text(I18n.t("Biggest 20")) }, modifier = Modifier.testTag("${kind.tag}-biggest20"))
                        if (found.size > 50) FilterChip(picked.size == 50, { pickBiggest(50) }, { Text(I18n.t("Biggest 50")) })
                        TextButton({ if (picked.size == found.size) picked.clear() else { picked.clear(); picked.addAll(found.map { it.first.uri }) } }) {
                            Text(I18n.t(if (picked.size == found.size) "Pick none" else "Pick all"))
                        }
                    }
                    Column(Modifier.fillMaxWidth().dragSelectArea(drag)) { found.forEach { pair ->
                        val it = pair.first
                        Row(Modifier.fillMaxWidth().dragSelectRow(drag, it.uri.toString()).clickable { if (it.uri in picked) picked.remove(it.uri) else picked.add(it.uri) }.padding(vertical = 4.dp).testTag("${kind.tag}-pick"),
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(it.uri in picked, onCheckedChange = null)
                            Spacer(Modifier.width(10.dp))
                            Thumb(it.uri)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(ShrinkEngine.human(it.bytes), fontWeight = FontWeight.SemiBold)
                                Text((if (ReclaimFiles.isFile(it.uri)) I18n.t("File") else if (pair.second) I18n.t("Video") else I18n.t("Photo")) + " · " + it.name, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 1)
                            }
                        }
                    } }
                    // How much smaller, for videos: three strengths, what each means, and about how big they'll be (the iPhone's StrengthPicker).
                    val pickedVideos = found.filter { it.second && it.first.uri in picked }
                    if (pickedVideos.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(I18n.t("How much smaller"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().testTag("shrink-strength")) {
                            val all = com.handytools.app.tools.shrink.VideoStrength.entries
                            all.forEachIndexed { k, v -> SegmentedButton(strength == v, { strength = v }, SegmentedButtonDefaults.itemShape(k, all.size)) { Text(I18n.t(v.title), maxLines = 1) } }
                        }
                        val b = pickedVideos.sumOf { it.first.bytes }
                        Text("${I18n.t(strength.line)} ${ShrinkEngine.human(b)} → ${I18n.t("about")} ${ShrinkEngine.human(strength.about(b))}",
                            style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                    }
                    Spacer(Modifier.height(10.dp))
                    HSecondaryButton(I18n.t("Add files from Downloads or Documents"), Modifier.fillMaxWidth().testTag("reclaim-add-files")) { pickFiles.launch(arrayOf("video/*", "image/jpeg", "image/png")) }
                    HPrimaryButton("${I18n.t("Shrink")} ${picked.size}", Modifier.fillMaxWidth().testTag("${kind.tag}-run"), enabled = picked.isNotEmpty()) { run() }
                }
            }
            "working" -> {
                Text(I18n.t("%d of %d done").replaceFirst("%d", (s.made.size + s.skipped).toString()).replaceFirst("%d", s.total.toString()), fontWeight = FontWeight.SemiBold)
                com.handytools.app.ui.ThinBar(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth()) {
                    Text(s.leftLine.ifEmpty { I18n.t("Working out the time left…") }, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).testTag("reclaim-eta"))
                    Text(I18n.t("%@ of %@").replaceFirst("%@", Reclaim.human((s.progress * s.totalBytes).toLong())).replaceFirst("%@", Reclaim.human(s.totalBytes)),
                         style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                }
                Text(I18n.t("It carries on if you leave Tenzy, at the same speed, and tells you when it's done. Each finished one is saved, so nothing is lost if it stops."),
                     style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                HSecondaryButton(I18n.t("Stop")) { s.cancel(); stage = "results"; note = I18n.t("Stopped. Here's what was finished — tap Carry on next time to do the rest.") }
                if (s.made.isNotEmpty()) {
                    val ready = s.made.filter { it.first.keepNew && it.first.item.uri.toString() !in s.kept }
                    Spacer(Modifier.height(10.dp))
                    Text(I18n.t("Ready so far: %@ back").replace("%@", Reclaim.human(ready.sumOf { it.first.saving })), fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("reclaim-live"))
                    s.made.forEach { m ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Thumb(m.first.item.uri, Modifier.clickable { if (m.second) sideBySide = m.first else { lookingVideo = false; looking = m.first } }.testTag("${kind.tag}-preview"))
                            Spacer(Modifier.width(10.dp))
                            Text("${ShrinkEngine.human(m.first.item.bytes)} → ${ShrinkEngine.human(m.first.after)}" + if (m.first.item.uri.toString() in s.kept) " · " + I18n.t("Kept") else "", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (ready.isNotEmpty()) HPrimaryButton(I18n.t("Keep these %d now").replace("%d", ready.size.toString()), Modifier.fillMaxWidth().testTag("reclaim-keep-now")) { keep() }
                }
            }
            "results" -> {
                val total2 = Reclaim.summary(s.made.filter { it.first.keepNew }.map {
                    Reclaim.Outcome(it.first.item.uri.toString(), it.first.item.bytes, it.first.after, it.first.worstDb, it.second)
                })
                Text(if (s.made.isEmpty() && (s.couldnt > 0 || s.left.isNotEmpty())) I18n.t("Nothing was made smaller.") else if (s.made.isEmpty()) I18n.t("None of these could get smaller without a visible change, so they're left as they are.")
                     else I18n.t("You'll get back %@.").replace("%@", Reclaim.human(total2.reclaimed)), style = MaterialTheme.typography.titleMedium)
                if (s.couldnt > 0) Text("${s.couldnt} ${I18n.t("left as they are — this phone couldn't make or check a smaller copy.")}",
                                      style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                if (s.skipped > s.couldnt + s.left.size) Text("${s.skipped - s.couldnt - s.left.size} ${I18n.t("left as they are — smaller copies would have looked different or saved too little.")}",
                                      style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                // Each reason once, with the ones it's about.
                s.left.groupBy({ it.second }, { it.first }).forEach { (why, names) ->
                    Text(I18n.t(why) + " " + I18n.t("Left as it is:") + " " + names.take(4).joinToString(", ") + if (names.size > 4) " +${names.size - 4}" else "", Modifier.padding(top = 6.dp).testTag("${kind.tag}-left"), style = MaterialTheme.typography.bodyMedium)
                }
                s.made.forEachIndexed { i, m ->
                    Spacer(Modifier.height(10.dp))
                    HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Thumb(m.first.item.uri, Modifier.clickable { if (m.second) sideBySide = m.first else { lookingVideo = false; looking = m.first } }.testTag("${kind.tag}-preview"))
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("${ShrinkEngine.human(m.first.item.bytes)} → ${ShrinkEngine.human(m.first.after)}", fontWeight = FontWeight.SemiBold)
                                    val same = ShrinkEngine.looksTheSame(m.first.worstDb)
                                    Text(I18n.t(if (same) "%@ smaller · looks the same" else "%@ smaller · a touch softer").replace("%@", ShrinkEngine.human(m.first.saving)),
                                        color = if (same) HandyColors.Accent else HandyColors.Amber, style = MaterialTheme.typography.bodySmall)
                                    m.first.newType?.let { t -> Text(I18n.t("Won't shrink as PNG. Pick Keep new to save it as %@.").replace("%@", t), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
                                    TextButton({ if (m.second) sideBySide = m.first else { lookingVideo = false; looking = m.first } }) { Text(I18n.t("Compare with the original")) }
                                }
                            }
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().testTag("${kind.tag}-keep")) {
                                SegmentedButton(m.first.keepNew, { s.made[i] = m.first.copy(keepNew = true) to m.second }, SegmentedButtonDefaults.itemShape(0, 2)) { Text(I18n.t("Keep new")) }
                                SegmentedButton(!m.first.keepNew, { s.made[i] = m.first.copy(keepNew = false) to m.second }, SegmentedButtonDefaults.itemShape(1, 2)) { Text(I18n.t("Keep original")) }
                            }
                        }
                    }
                }
                if (s.made.any { it.first.keepNew && it.first.item.uri.toString() !in s.kept }) {
                    Spacer(Modifier.height(12.dp))
                    HPrimaryButton(s.made.count { it.first.keepNew && it.first.item.uri.toString() !in s.kept }.let { n -> if (n == 1) I18n.t("Keep the smaller copy") else "${I18n.t("Keep")} $n ${I18n.t("smaller copies")}" }, Modifier.fillMaxWidth().testTag("${kind.tag}-keep-all")) { keep() }
                    Text(I18n.t("The new copies go next to the originals with the same date. Android then asks to move the originals to the trash — they stay there 30 days."),
                         style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                }
                Spacer(Modifier.height(10.dp))
                HSecondaryButton(I18n.t("Start over")) { s.reset(ctx); stage = "start"; memo.edit().remove(memoKey).apply() }
            }
            "done" -> {
                if (reclaimed > 0) {
                    Text(I18n.t("Done — %@ reclaimed.").replace("%@", Reclaim.human(reclaimed)), style = MaterialTheme.typography.titleMedium, color = HandyColors.Accent)
                    Row(Modifier.fillMaxWidth().testTag("reclaim-before-after"), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column { Text(I18n.t("Free before"), style = MaterialTheme.typography.labelSmall); Text(Reclaim.human(s.freeBefore), fontWeight = FontWeight.SemiBold) }
                        Text("→", style = MaterialTheme.typography.titleMedium)
                        Column { Text(I18n.t("Free now"), style = MaterialTheme.typography.labelSmall); Text(Reclaim.human(freeNow), fontWeight = FontWeight.SemiBold) }
                    }
                    Text(I18n.t("The originals are in the phone's trash for 30 days, so you can get them back. Space is freed when the trash is emptied."),
                         style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.testTag("reclaim-honest"))
                }
                Spacer(Modifier.height(10.dp))
                HSecondaryButton(I18n.t("Free up more")) { s.reset(ctx); scan() }
            }
        }
        note?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
        if (stage == "start" || stage == "done") { Spacer(Modifier.height(10.dp)); footer() }
    }
    looking?.let { CompareSheet(it, lookingVideo) { looking = null } }
    sideBySide?.let { SideBySide(it) { sideBySide = null } }
}

/** A reduced video next to its original, both playing together (25 Dec, Manan: see both before the new one replaces it). */
@Composable
private fun SideBySide(m: ShrinkEngine.Made, close: () -> Unit) {
    com.handytools.app.ui.SolidDialog(onDismissRequest = close, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        HCard(Modifier.fillMaxWidth().padding(12.dp).testTag("reclaim-compare")) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(I18n.t("Compare"), style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth().height(320.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((u, label) in listOf(m.item.uri to "${I18n.t("Original")} · ${ShrinkEngine.human(m.item.bytes)}", Uri.fromFile(m.file) to "${I18n.t("New")} · ${ShrinkEngine.human(m.after)}")) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            androidx.compose.ui.viewinterop.AndroidView(factory = { c ->
                                android.widget.VideoView(c).apply { setVideoURI(u); setOnPreparedListener { p -> p.isLooping = true; p.setVolume(0f, 0f); start() } }
                            }, modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(10.dp)))
                            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
                HPrimaryButton(I18n.t("Done"), Modifier.fillMaxWidth().testTag("compare-done")) { close() }
            }
        }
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

/** The original and the new copy, full width, one tap apart, inside Tenzy (it used to open another app). */
@Composable
fun CompareSheet(m: ShrinkEngine.Made, video: Boolean, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var showNew by remember { mutableStateOf(true) }
    com.handytools.app.ui.SolidDialog(onClose, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false), full = false) {
        androidx.compose.material3.Surface(Modifier.fillMaxWidth().padding(12.dp).testTag("shrink-compare"), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WhichCopy(showNew) { showNew = it }
                Text(ShrinkEngine.human(if (showNew) m.after else m.item.bytes), fontWeight = FontWeight.SemiBold)
                androidx.compose.runtime.key(showNew) {
                    val uri = if (showNew) Uri.fromFile(m.file) else m.item.uri
                    if (video) androidx.compose.ui.viewinterop.AndroidView(
                        factory = { c -> android.widget.VideoView(c).apply { setVideoURI(uri); setOnPreparedListener { it.isLooping = true; start() }; setOnErrorListener { _, _, _ -> true } } },
                        onRelease = { it.stopPlayback() },
                        modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp).aspectRatio((m.item.width.coerceAtLeast(1).toFloat() / m.item.height.coerceAtLeast(1)).coerceIn(0.5f, 2.4f)).testTag("compare-video"))
                    else {
                        var bmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
                        LaunchedEffect(uri) { bmp = withContext(Dispatchers.IO) { com.handytools.app.SafeBitmap.decode(ctx, uri, 1600) } }
                        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 460.dp).testTag("compare-photo"), contentScale = ContentScale.Fit) }
                    }
                }
                HSecondaryButton(I18n.t("Close"), Modifier.fillMaxWidth().testTag("compare-close")) { onClose() }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun WhichCopy(showNew: Boolean, pick: (Boolean) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SegmentedButton(!showNew, { pick(false) }, SegmentedButtonDefaults.itemShape(0, 2)) { Text(I18n.t("The original")) }
        SegmentedButton(showNew, { pick(true) }, SegmentedButtonDefaults.itemShape(1, 2)) { Text(I18n.t("The new copy")) }
    }
}
