package com.handytools.app.tools.autoruns

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.tools.builder.ChainStore
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** What one of the person's own tools made on its own: each result shown before it's kept (Save, or Skip so it never comes back), or where it was saved. */
@Composable
fun CustomRunReview(toolId: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val tool = remember { ChainStore.load(ctx).firstOrNull { it.id == toolId } }
    val all = remember(tick) { CustomRuns.results(ctx).filter { it.tool == toolId && File(it.file).exists() } }
    val waiting = all.filter { !it.saved }; val saved = all.filter { it.saved }.take(12)
    remember(toolId) { CustomRuns.seen(ctx, toolId); 0 }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = HandyTokens.Gutter).testTag("customrun-page"),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
        TextButton(onClose, Modifier.testTag("customrun-close")) { Text("‹ " + I18n.t("Back")) }
        Text(tool?.name ?: I18n.t("My tool"), style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        tool?.schedule?.let { s ->
            Text(I18n.t(if (tool.ownRun?.auto == true) "Runs on its own and saves each result" else "Runs on its own; you look first") + " · " + s.label(android.text.format.DateFormat.is24HourFormat(ctx)),
                style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
        if (waiting.isNotEmpty()) HPrimaryButton(if (waiting.size == 1) I18n.t("Save it") else I18n.f("Save all %@", waiting.size.toString()), Modifier.fillMaxWidth().testTag("customrun-saveall"), enabled = !busy) {
            scope.launch { busy = true; var n = 0; var w: String? = null
                withContext(Dispatchers.IO) { waiting.forEach { r -> CustomRuns.saveOne(ctx, r.id)?.let { n++; w = it } } }
                note = if (n == 0) I18n.t("Couldn't save these. Check that Tenzy may save to your phone in Settings.") else I18n.f("%1\$@ saved to %2\$@ ✓", n.toString(), w ?: ""); busy = false; tick++ }
        }
        note?.let { Text(it, Modifier.testTag("customrun-note"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
        waiting.forEach { r -> ResultRow(r, onSave = { scope.launch { busy = true; val w = withContext(Dispatchers.IO) { CustomRuns.saveOne(ctx, r.id) }
            note = w?.let { I18n.f("Saved to %@ ✓", it) } ?: I18n.t("Couldn't save it. Check that Tenzy may save to your phone in Settings."); busy = false; tick++ } },
            onSkip = { CustomRuns.skip(ctx, r.id); tick++ }, busy = busy) }
        if (waiting.isEmpty()) Text(I18n.t(if (saved.isEmpty()) "Nothing new yet. When it runs and finds something new, it's here." else "You've looked at everything this tool made."),
            style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
        if (saved.isNotEmpty()) {
            Text(I18n.t("Saved"), Modifier.padding(top = HandyTokens.Space12), style = MaterialTheme.typography.titleSmall, color = Handy.palette.textSecondary)
            saved.forEach { r -> ResultRow(r, null, null, busy) }
        }
        Spacer(Modifier.height(HandyTokens.Space24))
    }
}

@Composable
private fun ResultRow(r: CustomRuns.Result, onSave: (() -> Unit)?, onSkip: (() -> Unit)?, busy: Boolean) {
    val ctx = LocalContext.current
    val thumb by produceState<Bitmap?>(null, r.file) { value = withContext(Dispatchers.IO) { thumbnail(File(r.file)) } }
    HCard(Modifier.fillMaxWidth().testTag("customrun-result")) {
        Row(Modifier.padding(HandyTokens.Space12), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable { open(ctx, File(r.file)) }, contentAlignment = Alignment.Center) {
                thumb?.let { Image(it.asImageBitmap(), I18n.t("Look at it"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: Text(File(r.file).extension.uppercase())
            }
            Spacer(Modifier.width(HandyTokens.Space12))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(r.made)), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                if (r.saved) Text(I18n.f("Saved to %@", r.where ?: I18n.t("your photos")), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 2)
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    onSave?.let { HSecondaryButton(I18n.t("Save"), Modifier.weight(1f).testTag("customrun-save"), enabled = !busy, onClick = it) }
                    onSkip?.let { HSecondaryButton(I18n.t("Skip"), Modifier.weight(1f).testTag("customrun-skip"), onClick = it) }
                }
            }
        }
    }
}

private fun thumbnail(f: File): Bitmap? = when (f.extension.lowercase()) {
    "jpg", "jpeg", "png", "webp", "gif" -> runCatching { android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }) }.getOrNull()
    "mp4", "mov", "m4v", "webm" -> runCatching { MediaMetadataRetriever().let { m -> try { m.setDataSource(f.path); m.getFrameAtTime(500_000) } finally { m.release() } } }.getOrNull()
    else -> null
}

/** The result opened as it is, in the app for it, before it's kept. */
private fun open(ctx: android.content.Context, f: File) {
    runCatching {
        val u = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
        val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
        ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(u, mime).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
