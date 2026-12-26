package com.handytools.app.tools.memory

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.handytools.app.tools.Share
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HCompactButton
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Search My Photos — ask your own photos and videos anything. Reads them once on-device (words + what they show),
 *  then finds by plain language. */
@Composable
fun MemoryScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val perms = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
                else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    fun granted() = perms.any { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    var authorized by remember { mutableStateOf(granted()) }
    var entries by remember { mutableStateOf(MemoryEngine.loadCache(ctx)) }
    var indexing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var pending by remember { mutableStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf(TextFieldValue("")) }
    var results by remember { mutableStateOf<List<MemHit>>(emptyList()) }
    var searched by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<MemEntry?>(null) }
    var answer by remember { mutableStateOf<MemoryAnswer.Found?>(null) }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    fun look() {
        if (query.text.isBlank()) return
        searched = true; answer = null; results = MemoryEngine.search(query.text, entries)
        val q = query.text; val hits = results
        scope.launch { MemoryAnswer.answer(q, hits)?.let { if (query.text == q) answer = it } }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { authorized = granted() }

    fun reindex() {
        if (indexing) return
        indexing = true; progress = 0f; paused = false
        scope.launch {
            val before = entries.size
            entries = MemoryEngine.index(ctx) { progress = it }
            indexing = false
            pending = withContext(Dispatchers.IO) { MemoryEngine.pending(ctx) }
            paused = pending > 0   // stopped early to protect battery/heat
            if (searched && query.text.isNotBlank()) results = MemoryEngine.search(query.text, entries)
        }
    }

    LaunchedEffect(authorized) {
        if (authorized) {
            MemoryNight.schedule(ctx)      // new photos are read by themselves while the phone charges
            pending = withContext(Dispatchers.IO) { MemoryEngine.pending(ctx) }
            if (pending > 0 && !indexing) reindex()   // keep the index fresh, gently (it backs off on its own)
        }
    }

    PowerToolPage("memory") {
        if (!authorized) {
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(com.handytools.app.I18n.t("Tenzy reads your photos and videos"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.size(6.dp))
                    Text(com.handytools.app.I18n.t("It needs access to your photos and videos to find things in them. Nothing is uploaded — it stays on your phone."),
                        style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
                }
            }
            Spacer(Modifier.size(8.dp))
            HPrimaryButton("Allow access", modifier = Modifier.fillMaxWidth().testTag("memory-allow")) { permLauncher.launch(perms) }
        } else {
            HCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        BasicTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth().testTag("memory-input"),
                            singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { focus.clearFocus(); look() }),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                            decorationBox = { inner ->
                                if (query.text.isBlank()) Text(com.handytools.app.I18n.t("Search your photos — 'dog', 'receipt', 'passport'…"), color = Handy.palette.textSecondary)
                                inner()
                            })
                    }
                    Spacer(Modifier.size(10.dp))
                    HCompactButton("Search") {
                        focus.clearFocus(); look()
                    }
                }
            }

            if (indexing) {
                Spacer(Modifier.size(12.dp))
                com.handytools.app.ui.ThinBar(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.size(6.dp))
                Text(com.handytools.app.I18n.t("Reading your photos and videos…") + " ${(progress * 100).toInt()}%", color = Handy.palette.textSecondary, modifier = Modifier.testTag("memory-progress"))
            } else if (entries.isEmpty() && pending > 0) {
                Spacer(Modifier.size(12.dp))
                HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(com.handytools.app.I18n.t("Read your photos and videos once so you can search them. It happens on your phone and is cached — only slow the first time, and it eases off when your phone is hot or low on battery."),
                            style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
                        Spacer(Modifier.size(10.dp))
                        HPrimaryButton("Read my photos", modifier = Modifier.fillMaxWidth().testTag("memory-index")) { reindex() }
                    }
                }
            }

            Spacer(Modifier.size(12.dp))
            Column(Modifier.fillMaxWidth()) {
                if (searched && results.isEmpty() && !indexing)
                    Text(com.handytools.app.I18n.t("Nothing matched that. Try a simple word for what's in the photo, or read more photos below."),
                        style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                answer?.let { a ->
                    HCard(Modifier.fillMaxWidth().clickable { viewing = a.from }.testTag("memory-answer")) {
                        Column(Modifier.padding(16.dp)) {
                            Text(a.line, style = MaterialTheme.typography.titleLarge)
                            Text(com.handytools.app.I18n.fmt("From your photo of %@", MemoryAnswer.day(a.from)), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                        }
                    }
                    Spacer(Modifier.size(8.dp))
                }
                results.forEach { hit ->
                    val e = hit.entry
                    HCard(Modifier.fillMaxWidth().clickable { viewing = e }.testTag("memory-result")) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            val thumb by androidx.compose.runtime.produceState<Bitmap?>(null, e.id, e.video) { value = withContext(Dispatchers.IO) { loadThumb(ctx, e) } }
                            thumb?.let { Image(it.asImageBitmap(), com.handytools.app.I18n.t("Match"), contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp))) }
                                ?: Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)))
                            Spacer(Modifier.size(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(hit.why, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("memory-why"))
                                if (hit.line.isNotBlank() && !hit.why.startsWith("Says")) {
                                    Spacer(Modifier.size(2.dp))
                                    Text(hit.line.take(80), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                                }
                                Spacer(Modifier.size(2.dp))
                                Text(com.handytools.app.I18n.t(if (e.video) "Tap to open the video" else "Tap to open the photo"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                            }
                        }
                    }
                    Spacer(Modifier.size(8.dp))
                }
                if (entries.isNotEmpty()) {
                    val line = "${entries.size} " + com.handytools.app.I18n.t("photos & videos read") + if (pending > 0) " · $pending ${com.handytools.app.I18n.t("to go")}" else ""
                    Text(com.handytools.app.I18n.t(line), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.testTag("memory-count"))
                    Spacer(Modifier.size(6.dp))
                    if (paused && pending > 0) HPrimaryButton("Keep reading", modifier = Modifier.fillMaxWidth()) { reindex() }
                    else HSecondaryButton(if (pending > 0) "Read the rest" else "Check for new photos") { reindex() }
                }
            }
        }
        NoteText(com.handytools.app.I18n.t("Reads the words in your photos and what they show (objects, scenes), on your phone. Nothing is uploaded."))
    }

    viewing?.let { e ->
        com.handytools.app.ui.SolidDialog(onDismissRequest = { viewing = null }) {
            var looked by remember(e.id) { mutableStateOf(false) }
            val bmp by androidx.compose.runtime.produceState<Bitmap?>(null, e.id, e.video) { value = withContext(Dispatchers.IO) { loadThumb(ctx, e, full = !e.video) }; looked = true }
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
                    bmp?.let { Image(bitmap = it.asImageBitmap(), contentDescription = com.handytools.app.I18n.t(if (e.video) "Video frame" else "Photo"), modifier = Modifier.fillMaxWidth()) }
                    if (bmp == null && looked) Text(com.handytools.app.I18n.t("This item isn't on your phone anymore."), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
                    if (e.labels.isNotEmpty()) {
                        Spacer(Modifier.size(12.dp))
                        Text(com.handytools.app.I18n.t("What it shows"), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.size(2.dp))
                        Text(e.labels.joinToString(", ") { "${it.text} ${(it.conf * 100).toInt()}%" }, style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
                    }
                    if (e.text.isNotBlank()) {
                        Spacer(Modifier.size(12.dp))
                        Text(com.handytools.app.I18n.t("Words in it"), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.size(2.dp))
                        Text(e.text, style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.size(12.dp))
                    Row {
                        HSecondaryButton(com.handytools.app.I18n.t(if (e.video) "Open the video" else "Open the photo"), Modifier.weight(1f)) { openInGallery(ctx, e) }
                        Spacer(Modifier.size(8.dp))
                        HPrimaryButton("Done", Modifier.weight(1f)) { viewing = null }
                    }
                }
            }
        }
    }
}

private fun mediaUri(e: MemEntry): Uri =
    Uri.withAppendedPath(if (e.video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, e.id.toString())

/** A small (or full) preview for a hit: the photo itself, or a frame for a video. Null if it's gone. */
private fun loadThumb(ctx: Context, e: MemEntry, full: Boolean = false): Bitmap? = runCatching {
    val uri = mediaUri(e)
    if (e.video) com.handytools.app.tools.power.MediaEngine.videoFrame(ctx, uri)
    else if (full) com.handytools.app.SafeBitmap.decode(ctx, uri)
    else com.handytools.app.SafeBitmap.decode(ctx, uri, 256)
}.getOrNull()

/** Open the real photo/video in the phone's gallery. */
private fun openInGallery(ctx: Context, e: MemEntry) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(mediaUri(e), if (e.video) "video/*" else "image/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(intent)
    }
}
