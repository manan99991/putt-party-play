package com.handytools.app.tools.builder

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.tools.Pasted
import com.handytools.app.tools.fitit.FitPlan
import com.handytools.app.tools.pdf.PdfCore
import com.handytools.app.tools.power.MediaEngine
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.WorkProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Show it once" (Build): one thing as it was, the same thing as you want it, and Tenzy works out the steps and shows its own go at it. */
@Composable
internal fun ShowOnceScreen(onClose: () -> Unit, use: (Chain, String?) -> Unit) {
    val ctx = LocalContext.current
    var before by remember { mutableStateOf<Payload?>(null) }
    var after by remember { mutableStateOf<Payload?>(null) }
    var found by remember { mutableStateOf<ShowOnceWork.Found?>(null) }
    LaunchedEffect(before, after) {
        found = null
        val a = before; val b = after
        if (a != null && b != null) found = ShowOnceWork.work(ctx, a, b)
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClose) { Text(I18n.t("‹ Back")) }
        Text(I18n.t("Show it once"), style = MaterialTheme.typography.headlineSmall)
        Text(I18n.t("Give Tenzy one thing before and after. It works out the steps, so the next one takes a tap."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        ExampleSlot("before", "Before", "The photo, video, file or words you start with", before) { before = it }
        ExampleSlot("after", "After", "The same one, the way you want it", after) { after = it }
        if (before != null && after != null && found == null) WorkProgress("Working out what changed…")
        found?.why?.let { Text(I18n.t(it), Modifier.testTag("once-none"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        found?.answer?.let { a ->
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(I18n.t("The steps"), style = MaterialTheme.typography.titleSmall)
                    a.chain.steps.forEachIndexed { i, s ->
                        Text("${i + 1}. " + I18n.t(s.block.title) + (choice(s)?.let { " · $it" } ?: ""), Modifier.testTag("once-step-$i"), style = MaterialTheme.typography.bodyMedium)
                    }
                    a.unsure?.let { Text(I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
                    a.made?.let { m ->
                        Text(I18n.t("What Tenzy made from your example"), style = MaterialTheme.typography.titleSmall)
                        Glance(m)
                        Text(I18n.t(if (a.agrees) "It matches your example." else "It's close, but not the same. Change a step before you save."), Modifier.testTag(if (a.agrees) "once-agrees" else "once-differs"),
                            style = MaterialTheme.typography.bodySmall, color = if (a.agrees) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color(0xFFF59E0B))
                    }
                    HPrimaryButton("Use these steps", Modifier.testTag("once-use")) { use(a.chain, a.unsure) }
                }
            }
        }
    }
}

/** The choice inside a step, as the editor has it: "2 MB", "Spanish", "1-3". */
private fun choice(s: Step): String? = when {
    s.settings["mb"] != null -> I18n.t("Under") + " " + s.settings["mb"]!!.toDoubleOrNull()?.let { TextTidy.limitLabel(it) }
    s.block == Block.TRANSLATE -> TextTidy.languageName(TextTidy.languageCode(s.settings["to"]))
    !s.settings["pages"].isNullOrEmpty() -> I18n.t("Pages") + " " + s.settings["pages"]
    s.settings["secs"] != null -> s.settings["secs"] + " " + I18n.t("seconds")
    else -> s.settings["size"] ?: s.settings["format"]?.takeIf { it != "bullets" }
}

/** One side of the example, and the ways to hand it over. */
@Composable
private fun ExampleSlot(id: String, title: String, hint: String, given: Payload?, put: (Payload?) -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    fun load(u: android.net.Uri?) {
        if (u == null) return
        loading = true; problem = null
        scope.launch { val p = runCatching { ShowOnceWork.open(ctx, u) }.getOrNull(); loading = false; if (p == null) problem = "Tenzy can't read that kind of file." else put(p) }
    }
    // One only: an example is one thing before and the same thing after.
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { load(it) }
    // One only: an example is one thing before and the same thing after.
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { load(it) }
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(I18n.t(title), style = MaterialTheme.typography.titleSmall)
            if (given != null) { Glance(given); TextButton({ put(null) }, Modifier.testTag("once-$id-clear")) { Text(I18n.t("Clear")) } }
            else {
                Text(I18n.t(hint), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                if (loading) WorkProgress("Getting it ready…")
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton({ photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }, Modifier.testTag("once-$id-photo")) { Text(I18n.t("Photos")) }
                    TextButton({ files.launch(arrayOf("*/*")) }, Modifier.testTag("once-$id-file")) { Text(I18n.t("Files")) }
                    TextButton({
                        when (val p = Pasted.read(ctx)) {
                            is Pasted.Words -> if (p.text.isBlank()) problem = "There are no words to paste." else { problem = null; put(Payload.Words(p.text)) }
                            is Pasted.Picture -> load(p.uri)
                            Pasted.Nothing -> problem = Pasted.EMPTY
                        }
                    }, Modifier.testTag("once-$id-paste")) { Text(I18n.t("Paste")) }
                }
            }
            problem?.let { Text(I18n.t(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
    }
}

/** A look at anything a tool takes or makes. */
@Composable
private fun Glance(p: Payload) {
    val ctx = LocalContext.current
    val pic by produceState<android.graphics.Bitmap?>(null, p) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                when (p) {
                    is Payload.Pic -> p.bmp
                    is Payload.Clip -> MediaEngine.videoFrame(ctx, p.uri)
                    is Payload.Doc -> when (p.kind) {
                        Kind.PHOTO_FILE -> android.graphics.BitmapFactory.decodeByteArray(p.bytes, 0, p.bytes.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 })
                        Kind.PDF -> StepChecks.onFile(p.bytes, "pdf") { PdfCore.render(it, 0, 500) }
                        else -> null
                    }
                    is Payload.Words -> null
                }
            }.getOrNull()
        }
    }
    if (p is Payload.Words) Text(p.text, maxLines = 6, style = MaterialTheme.typography.bodySmall)
    pic?.let { Image(it.asImageBitmap(), null, Modifier.heightIn(max = 150.dp)) }
    if (p is Payload.Doc) Text((if (pic == null) p.ext.uppercase() + ", " else "") + FitPlan.format(p.bytes.size.toLong()), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
}
