package com.handytools.app.tools.builder

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n.t
import com.handytools.app.tools.postit.PostIt
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.WorkProgress
import java.io.File

/**
 * The finish of a tool that ends with "Get it ready to post" (the iPhone's PostReadyCard): the video is made ready for
 * the platform (shape, length or story pieces, size) as Post it does, what changed is listed, then one tap opens the
 * app with the video and the caption.
 */
@Composable
fun PostReadyCard(source: Uri, p: PostIt.Platform) {
    val ctx = LocalContext.current
    var parts by remember(source, p.id) { mutableStateOf<List<File>?>(null) }
    var step by remember { mutableStateOf("") }
    var plan by remember { mutableStateOf<PostIt.Plan?>(null) }
    var failed by remember { mutableStateOf(false) }
    var caption by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    val started = remember(source, p.id) { System.currentTimeMillis() }
    var stopped by remember(source, p.id) { mutableStateOf(false) }
    LaunchedEffect(source, p.id, stopped) {
        if (stopped) return@LaunchedEffect
        failed = false
        val f = PostIt.facts(ctx, source)
        plan = f?.let { PostIt.plan(p, it.seconds, it.bytes, it.width, it.height) }
        val made = runCatching { PostIt.prepare(ctx, source, p) { step = it } }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrDefault(emptyList())
        if (made.isEmpty()) failed = true else parts = made
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(t("Ready for") + " " + p.name, style = MaterialTheme.typography.titleSmall)
        plan?.let { pl ->
            if (pl.nothingToChange) Text("✓ " + t("Already the right shape, length and size."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            pl.steps.forEach { Text("✓ " + t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
        }
        val made = parts
        when {
            failed -> Text(t("That video couldn't be made ready — try another, or use Post it."), color = MaterialTheme.colorScheme.error)
            stopped -> HSecondaryButton("Try again", Modifier.testTag("ready-again")) { stopped = false }
            made == null -> { WorkProgress(step.ifEmpty { "Getting it ready…" }, startedAt = started)
                com.handytools.app.ui.HTextButton(t("Stop"), Modifier.fillMaxWidth().testTag("ready-stop")) { stopped = true } }
            else -> {
                // Watch it before it leaves the app (the first part, when it was cut into several).
                com.handytools.app.tools.studio.ResultPlayer(made[0], "post-preview")
                if (made.size > 1) Text("${made.size} " + t("parts, in order"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                OutlinedTextField(caption, { caption = it }, Modifier.testTag("post-caption"), label = { Text(t("Caption (optional)")) })
                HPrimaryButton(if (PostIt.installed(ctx, p)) t("Open") + " " + p.name else t("Get") + " " + p.name, Modifier.testTag("post-open")) {
                    val words = PostIt.copyCaption(ctx, caption, p)
                    note = when (PostIt.send(ctx, made, p, words)) {
                        PostIt.Sent.OPENED -> if (words.isNotEmpty()) "The caption is copied — paste it in." else null
                        PostIt.Sent.STORE -> "Install the app, then tap again."
                        PostIt.Sent.FAILED -> "The app didn't open. Save the video and post it from the app."
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HSecondaryButton("Save to my videos", Modifier.weight(1f)) {
                        val n = PostIt.keep(ctx, made, p)
                        note = if (n > 0) "Saved to your videos." else "Couldn't save the video."
                    }
                }
            }
        }
        note?.let { Text(t(it), style = MaterialTheme.typography.bodySmall, color = HandyColors.Accent) }
    }
}
