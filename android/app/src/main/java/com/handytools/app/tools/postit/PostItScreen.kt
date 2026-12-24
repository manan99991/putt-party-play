package com.handytools.app.tools.postit

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.tools.comeIntoView
import com.handytools.app.tools.studio.ResultPlayer
import com.handytools.app.ui.*
import kotlinx.coroutines.launch
import java.io.File

/**
 * Social Video (6 Dec, the iPhone's merged "Post a Video" + "Make a social video"): pick every app you post on once
 * (it's remembered), pick or record a video, and it's made ready for all of them at once — apps that need the same
 * work share one version. Then, per app: watch it, add a caption, and "Post on TikTok" opens that app on the video.
 * An app that isn't on the phone says so, and offers to get it or keep the video in your videos instead.
 */
@Composable
fun PostItScreen() {
    val ctx = LocalContext.current
    // Kept by the app, so a job carries on when this page is closed.
    val page = com.handytools.app.tools.rememberKeptPage("post")
    val scope = page.scope
    val prefs = remember { ctx.getSharedPreferences("post", Context.MODE_PRIVATE) }
    var chosenIds by page.keep("chosenIds") { mutableStateOf(PostIt.chosen(prefs.getString("platforms", "tiktok") ?: "tiktok").map { it.id }) }
    var source by page.keep("source") { mutableStateOf<Uri?>(null) }
    var made by page.keep("made") { mutableStateOf<Map<String, List<File>>>(emptyMap()) }
    page.hold { com.handytools.app.tools.KeptPage.Made(made.values.flatten().distinct()) }
    var showing by page.keep("showing") { mutableStateOf<String?>(null) }
    var working by page.keep("working") { mutableStateOf(false) }
    var step by page.keep("step") { mutableStateOf("") }
    var part by page.keep("part") { mutableStateOf(0f) }
    var started by page.keep("started") { mutableStateOf(0L) }
    var job by page.keep("job") { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var problem by page.keep("problem") { mutableStateOf<String?>(null) }
    var caption by page.keep("caption") { mutableStateOf("") }
    var note by page.keep("note") { mutableStateOf<String?>(null) }
    var installedTick by page.keep("installedTick") { mutableStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { installedTick++ }   // they may have just installed the app

    // Captions of what's said, written along the bottom once and used for every app. Off unless asked for; needs the phone's own listener.
    val canCaption = remember { com.handytools.app.tools.builder.ExtraSteps.unavailable(ctx, com.handytools.app.tools.builder.Block.VIDEO_CAPTIONS) == null }
    var captionsOn by page.keep("captionsOn") { mutableStateOf(canCaption && prefs.getBoolean("captions", false)) }
    var captioned by page.keep("captioned") { mutableStateOf<Uri?>(null) }

    // The cover: which picture along the video it opens on (null: as filmed). [plain] keeps each version without one.
    var cover by page.keep("cover") { mutableStateOf<Int?>(null) }
    var frames by page.keep("frames") { mutableStateOf<List<android.graphics.Bitmap>>(emptyList()) }
    var plain by page.keep("plain") { mutableStateOf<Map<String, List<File>>>(emptyMap()) }
    fun setCover(i: Int?) {
        if (working || i == cover) return
        if (i == null) { made = plain; cover = null; return }
        working = true; step = com.handytools.app.I18n.t("Putting the cover on…"); problem = null
        job = page.long {
            val done = HashMap<File, File?>()                       // versions shared by several apps are made once
            val next = HashMap<String, List<File>>()
            for ((id, parts) in plain) {
                val first = parts.first()
                if (first !in done) done[first] = PostIt.withCover(ctx, first, i)
                next[id] = listOf(done[first] ?: first) + parts.drop(1)
            }
            working = false; job = null
            if (done.values.all { it == null }) problem = "The cover couldn't be put on. The video is still ready to post." else { made = next; cover = i }
        }
    }

    val chosen = chosenIds.mapNotNull { PostIt.platform(it) }

    fun makeAll() {
        val u = source ?: return
        if (working) return
        val f = PostIt.facts(ctx, u) ?: run { problem = "That video couldn't be read — try another."; return }
        working = true; problem = null; note = null; step = ""; part = 0f; started = System.currentTimeMillis()
        job = page.long {
            val out = HashMap(plain)
            if (captionsOn && captioned == null) {
                step = "Writing the captions…"
                when (val o = runCatching { com.handytools.app.tools.builder.ExtraSteps.apply(com.handytools.app.tools.builder.Step(com.handytools.app.tools.builder.Block.VIDEO_CAPTIONS),
                    com.handytools.app.tools.builder.Payload.Clip(u), false) }.getOrNull()) {
                    is com.handytools.app.tools.builder.Outcome.Done -> captioned = (o.value as? com.handytools.app.tools.builder.Payload.Clip)?.uri
                    is com.handytools.app.tools.builder.Outcome.Stopped -> note = o.why
                    else -> note = "The captions couldn't be written, so the video is ready without them."
                }
            }
            val from = if (captionsOn) captioned ?: u else u
            val ff = PostIt.facts(ctx, from) ?: f
            val todo = chosen.filter { it.id !in out }
            for (g in PostIt.groups(todo, ff.seconds, ff.bytes, ff.width, ff.height)) {
                val parts = runCatching { PostIt.prepare(ctx, from, g[0], { part = it }) { step = it; part = 0f; started = System.currentTimeMillis() } }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrDefault(emptyList())
                if (parts.isNotEmpty()) g.forEach { out[it.id] = parts }
            }
            made = out; plain = out; cover = null
            out.values.firstOrNull()?.firstOrNull()?.let { frames = PostIt.frames(it) }
            working = false; job = null
            if (chosen.none { it.id in out }) problem = com.handytools.app.tools.PhoneRoom.why(ctx, "That couldn't be made from this video — try another.")
            if (showing == null || showing !in out) showing = chosen.firstOrNull { it.id in out }?.id
        }
    }

    fun use(u: Uri) { source = u; captioned = null; made = emptyMap(); plain = emptyMap(); cover = null; frames = emptyList(); showing = null; makeAll() }

    val openRoute = com.handytools.app.LocalOpenTool.current
    val pick = com.handytools.app.tools.rememberLinePhotos(setOf(com.handytools.app.tools.builder.Kind.VIDEO), busy = { working }) { u -> if (u != null && !com.handytools.app.tools.power.LegacyVideo.sendIfOld(ctx, u, openRoute)) use(u) }
    val camera = rememberCamera(video = true) { use(it) }

    fun toggle(id: String) {
        val next = if (id in chosenIds) chosenIds - id else chosenIds + id
        if (next.isEmpty()) return                     // always at least one
        chosenIds = next
        prefs.edit().putString("platforms", next.joinToString(",")).apply()
        if (source != null && id in next && id !in made) makeAll()
        if (showing !in next) showing = next.firstOrNull { it in made }
    }

    PowerToolPage("post", compactHeader = source != null) {
        if (source == null) {
            Text(I18n.t("Pick or record a video. Tenzy makes it the right shape, length and size for every app you picked, then opens the app with it ready to post."),
                style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
            Spacer(Modifier.height(HandyTokens.Space12))
            HPrimaryButton(I18n.t("Choose a video"), Modifier.testTag("post-pick")) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
            Spacer(Modifier.height(8.dp))
            HSecondaryButton(I18n.t("Record one now"), Modifier.testTag("post-record")) { camera() }
            problem?.let { Spacer(Modifier.height(8.dp)); Text(I18n.t(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.height(HandyTokens.Space16))
        }
        Text(I18n.t("Where do you post? Pick every app — it's remembered."), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(HandyTokens.Space8))
        PostIt.platforms.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { p ->
                    val on = p.id in chosenIds
                    Box(Modifier.weight(1f)) {
                        Column(
                            Modifier.fillMaxWidth().heightIn(min = if (source == null) 92.dp else 74.dp).clip(RoundedCornerShape(14.dp))
                                .background(if (on) Handy.palette.accentSoft else MaterialTheme.colorScheme.surface)
                                .border(BorderStroke(if (on) 2.dp else 1.dp, if (on) Handy.palette.accent else Handy.palette.border), RoundedCornerShape(14.dp))
                                .clickable(enabled = !working) { toggle(p.id) }
                                .testTag("post-${p.id}").semantics { selected = on; contentDescription = p.name }
                                .padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                        ) {
                            Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(Color(p.tint)), contentAlignment = Alignment.Center) {
                                Text(p.name.first().toString(), color = Color.White, fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { 16.dp.toSp() })
                            }
                            Spacer(Modifier.height(4.dp))
                            com.handytools.app.ui.WholeWords(I18n.t(p.name), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2)
                        }
                        if (on) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(18.dp).clip(CircleShape).background(Handy.palette.accent), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Check, null, tint = com.handytools.app.ui.HandyColors.OnAccent, modifier = Modifier.size(12.dp))
                        }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(HandyTokens.Space8))

        if (canCaption) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(I18n.t("Write what's said on the video"), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                androidx.compose.material3.Switch(captionsOn, { on ->
                    captionsOn = on; prefs.edit().putBoolean("captions", on).apply()
                    if (source != null) { made = emptyMap(); plain = emptyMap(); showing = null; makeAll() }
                }, Modifier.testTag("post-captions"), enabled = !working)
            }
            Spacer(Modifier.height(HandyTokens.Space8))
        }

        if (source == null) return@PowerToolPage

        if (working) {
            Text(I18n.t("Getting it ready for every app you picked"), Modifier.comeIntoView(started, 160), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            com.handytools.app.ui.WorkProgress(step.ifEmpty { "Getting it ready…" }, (part * 10_000).toInt(), if (part > 0f) 10_000 else 0, started)
            job?.let { j -> HTextButton(I18n.t("Stop"), Modifier.fillMaxWidth().testTag("post-stop")) { j.cancel(); job = null; working = false; if (made.isEmpty()) source = null } }
            Spacer(Modifier.height(12.dp))
        }
        problem?.let {
            Text(I18n.t(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            if (!working) {
                HSecondaryButton(I18n.t("Try again"), Modifier.testTag("post-again")) { makeAll() }
                if (made.isEmpty()) { Spacer(Modifier.height(8.dp)); HPrimaryButton(I18n.t("Choose a different video"), Modifier.testTag("post-other")) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) } }
            }
        }

        val p = chosen.firstOrNull { it.id == showing }
        val parts = p?.let { made[it.id] }.orEmpty()
        if (p != null && parts.isNotEmpty()) {
            // One chip per app that's ready; tap to see (and post) that app's version.
            com.handytools.app.ui.ChipFlow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                chosen.filter { it.id in made }.take(4).forEach { q -> Box(Modifier.testTag("post-show-${q.id}")) { HChip(I18n.t(q.name), q.id == p.id) { showing = q.id; note = null } } }
            }
            if (chosen.count { it.id in made } > 4) com.handytools.app.ui.ChipFlow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                chosen.filter { it.id in made }.drop(4).take(4).forEach { q -> Box(Modifier.testTag("post-show-${q.id}")) { HChip(I18n.t(q.name), q.id == p.id) { showing = q.id; note = null } } }
            }
            Spacer(Modifier.height(HandyTokens.Space8))
            // Done is said large, over the video, with the caption and the button to post under it: all on one screen, nothing to look for.
            Row(Modifier.fillMaxWidth().comeIntoView(parts[0].path, 560).testTag("post-ready"), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, null, tint = Handy.palette.accent, modifier = Modifier.size(28.dp)); Spacer(Modifier.width(10.dp))
                Text("${I18n.t("Ready for")} ${I18n.t(p.name)} · ${p.ratio}" + if (parts.size > 1) " · ${parts.size} ${I18n.t("parts, in order")}" else "", style = MaterialTheme.typography.titleLarge, color = Handy.palette.accent)
            }
            Spacer(Modifier.height(HandyTokens.Space8))
            key(parts[0].path) { ResultPlayer(parts[0], "post-preview", 260.dp) }
            Spacer(Modifier.height(HandyTokens.Space12))
            OutlinedTextField(caption, { caption = it }, Modifier.fillMaxWidth().testTag("post-caption"), minLines = 1, maxLines = 4,
                label = { Text(I18n.t("Caption (copied for you)")) }, placeholder = { Text(I18n.t("Say something about it…")) })
            if (p.tags.isNotEmpty()) Text("${I18n.t("Adds")} ${p.tags.joinToString(" ")}", style = MaterialTheme.typography.labelSmall, color = Handy.palette.textSecondary)
            Spacer(Modifier.height(HandyTokens.Space12))
            val installed = remember(p.id, installedTick) { PostIt.installed(ctx, p) }
            if (installed) {
                HPrimaryButton("${I18n.t("Post on")} ${I18n.t(p.name)}", Modifier.testTag("post-open")) {
                    val words = PostIt.copyCaption(ctx, caption, p)
                    note = when (PostIt.send(ctx, parts, p, words)) {
                        PostIt.Sent.OPENED -> if (words.isEmpty()) "Opened — pick the video if it asks." else "Caption copied — paste it in, then tap Post."
                        else -> "That app didn't open — share it from the button below instead."
                    }
                }
            } else {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface)
                    .border(BorderStroke(1.dp, Handy.palette.border), RoundedCornerShape(14.dp)).padding(14.dp).testTag("post-missing")) {
                    Text("${I18n.t(p.name)} ${I18n.t("isn't on this phone.")}", style = MaterialTheme.typography.titleSmall)
                    Text(I18n.t("Get the app and come back — your video stays ready. Or keep the video in your videos and post it later."),
                        style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                    Spacer(Modifier.height(10.dp))
                    HPrimaryButton("${I18n.t("Get")} ${I18n.t(p.name)}", Modifier.testTag("post-getapp")) { PostIt.getApp(ctx, p) }
                    Spacer(Modifier.height(6.dp))
                    HSecondaryButton(I18n.t("Keep it in my videos"), Modifier.testTag("post-keep")) {
                        val n = PostIt.keep(ctx, parts, p)
                        note = if (n == parts.size) "Saved to your videos (Movies/Tenzy)." else "Couldn't save it. Try sharing it instead."
                    }
                }
            }
            note?.let { Spacer(Modifier.height(6.dp)); Text(I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
            Spacer(Modifier.height(4.dp))
            HSecondaryButton(I18n.t("Share another way"), Modifier.testTag("post-share")) { Share.files(ctx, parts, "video/mp4") }
            Spacer(Modifier.height(HandyTokens.Space12))
            if (frames.isNotEmpty()) {
                Text(I18n.t("Cover"), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val edge = { on: Boolean -> BorderStroke(if (on) 3.dp else 1.dp, if (on) HandyColors.Accent else HandyColors.Accent.copy(alpha = 0.25f)) }
                    Box(Modifier.weight(1f).height(72.dp).clip(RoundedCornerShape(8.dp)).border(edge(cover == null), RoundedCornerShape(8.dp)).clickable(enabled = !working) { setCover(null) }.testTag("post-cover-none"), contentAlignment = Alignment.Center) {
                        Text(I18n.t("As filmed"), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                    }
                    frames.forEachIndexed { i, b ->
                        androidx.compose.foundation.Image(androidx.compose.runtime.remember(b) { b.asImageBitmap() }, "${I18n.t("Cover")} ${i + 1}", Modifier.weight(1f).height(72.dp).clip(RoundedCornerShape(8.dp))
                            .border(edge(cover == i), RoundedCornerShape(8.dp)).clickable(enabled = !working) { setCover(i) }.testTag("post-cover-$i"), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    }
                }
                Spacer(Modifier.height(HandyTokens.Space12))
            }
            HTextButton(I18n.t("Choose a different video"), Modifier.fillMaxWidth()) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
        }
    }
}
