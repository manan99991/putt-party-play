package com.handytools.app.tools.postit

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.tools.studio.ResultPlayer
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyTokens
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.launch
import java.io.File

/** Post a Video: pick where it's going, see exactly what will be done, watch the result, then one tap into that app. */
@Composable
fun PostItScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf<Uri?>(null) }
    var facts by remember { mutableStateOf<PostIt.Facts?>(null) }
    var platformId by rememberSaveable { mutableStateOf("tiktok") }
    var parts by remember { mutableStateOf<List<File>>(emptyList()) }
    var working by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    var caption by rememberSaveable { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    val platform = PostIt.platform(platformId) ?: PostIt.platforms[0]

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) {
            source = u; facts = PostIt.facts(ctx, u); parts = emptyList(); problem = null; note = null
            if (facts == null) problem = "That video couldn't be read — try another."
        }
    }

    fun make() {
        val u = source ?: return
        if (working) return
        working = true; problem = null; step = ""; note = null
        scope.launch {
            val out = runCatching { PostIt.prepare(ctx, u, platform) { step = it } }.getOrDefault(emptyList())
            working = false
            if (out.isEmpty()) problem = "That couldn't be made from this video — try another." else parts = out
        }
    }

    PowerToolPage("post") {
        // Where it's going: every place laid out at once, three to a row, no sideways scrolling.
        Text(I18n.t("Where will you post it?"), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(HandyTokens.Space8))
        PostIt.platforms.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { p ->
                    val on = p.id == platformId
                    Column(
                        Modifier.weight(1f).height(92.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (on) Handy.palette.accentSoft else MaterialTheme.colorScheme.surface)
                            .border(BorderStroke(if (on) 2.dp else 1.dp, if (on) Handy.palette.accent else Handy.palette.border), RoundedCornerShape(14.dp))
                            .clickable(enabled = !working) { if (platformId != p.id) { platformId = p.id; parts = emptyList(); problem = null; note = null } }
                            .testTag("post-${p.id}").semantics { selected = on; contentDescription = p.name }
                            .padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(Color(p.tint)), contentAlignment = Alignment.Center) {
                            Text(p.name.first().toString(), color = Color.White, fontSize = 18.sp)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(I18n.t(p.name), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(HandyTokens.Space8))

        val src = source
        if (src == null) {
            Text(I18n.t("Pick a video. Tenzy makes it the right shape, length and size for where it's going, then opens the app with it ready to post."),
                style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
            Spacer(Modifier.height(HandyTokens.Space12))
            HPrimaryButton(I18n.t("Choose a video"), Modifier.testTag("post-pick")) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
            problem?.let { Spacer(Modifier.height(8.dp)); Text(I18n.t(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            return@PowerToolPage
        }

        // What it will do, in plain words, before anything is made.
        val f = facts
        if (f != null && parts.isEmpty() && !working) {
            val plan = PostIt.plan(platform, f.seconds, f.bytes, f.width, f.height)
            Column(Modifier.fillMaxWidth().testTag("post-plan")) {
                Text("${I18n.t(platform.name)} · ${platform.ratio}", style = MaterialTheme.typography.titleSmall)
                plan.steps.forEach { Text("• ${planLine(it)}", style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
            }
            Spacer(Modifier.height(HandyTokens.Space12))
            HPrimaryButton("${I18n.t("Get it ready for")} ${I18n.t(platform.name)}", Modifier.testTag("post-make")) { make() }
            HTextButton(I18n.t("Choose a different video"), Modifier.fillMaxWidth()) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
        }
        if (working) {
            Text("${I18n.t("Getting it ready for")} ${I18n.t(platform.name)}", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(I18n.t(step.ifEmpty { "Getting it ready…" }), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
        problem?.let {
            Spacer(Modifier.height(8.dp))
            Text(I18n.t(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            if (!working && parts.isEmpty() && facts != null) HSecondaryButton(I18n.t("Try again")) { make() }
        }

        // Ready: watch it, add a caption, one tap into the app.
        if (parts.isNotEmpty()) {
            Text("${I18n.t("Ready for")} ${I18n.t(platform.name)}" + if (parts.size > 1) " · ${parts.size} ${I18n.t("parts, in order")}" else "",
                style = MaterialTheme.typography.titleSmall, color = Handy.palette.accent)
            Spacer(Modifier.height(HandyTokens.Space8))
            ResultPlayer(parts[0], "post-preview")
            Spacer(Modifier.height(HandyTokens.Space12))
            OutlinedTextField(caption, { caption = it }, Modifier.fillMaxWidth().testTag("post-caption"), minLines = 1, maxLines = 4,
                label = { Text(I18n.t("Caption (copied for you)")) }, placeholder = { Text(I18n.t("Say something about it…")) })
            if (platform.tags.isNotEmpty()) Text("${I18n.t("Adds")} ${platform.tags.joinToString(" ")}", style = MaterialTheme.typography.labelSmall, color = Handy.palette.textSecondary)
            Spacer(Modifier.height(HandyTokens.Space12))
            HPrimaryButton("${I18n.t("Open")} ${I18n.t(platform.name)}", Modifier.testTag("post-open")) {
                val words = PostIt.copyCaption(ctx, caption, platform)
                note = when (PostIt.send(ctx, parts, platform, words)) {
                    PostIt.Sent.OPENED -> if (words.isEmpty()) "Opened — pick the video if it asks." else "Caption copied — paste it in, then tap Post."
                    PostIt.Sent.STORE -> "${platform.name} isn't on this phone, so its Play Store page opens. Your video is ready when you're back."
                    PostIt.Sent.FAILED -> "That app didn't open — share it from the button below instead."
                }
            }
            note?.let { Spacer(Modifier.height(6.dp)); Text(I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
            Spacer(Modifier.height(4.dp))
            Text(I18n.t(if (parts.size > 1) "Opens the app with every part, in order — add them one after another, paste the caption, tap Post."
                else "Opens the app with your video, copies your caption — pick the video if it asks, paste the caption, tap Post."),
                style = MaterialTheme.typography.labelSmall, color = Handy.palette.textSecondary)
            HSecondaryButton(I18n.t("Share another way"), Modifier.testTag("post-share")) { Share.files(ctx, parts, "video/mp4") }
            HTextButton(I18n.t("Post it somewhere else"), Modifier.fillMaxWidth()) { parts = emptyList(); note = null }
        }
    }
}

/** A plan line from the engine (English, with the platform name and numbers filled in) in the person's language. */
private fun planLine(s: String): String = I18n.t(s)
