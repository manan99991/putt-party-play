package com.handytools.app.tools.comic

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n.t
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.Share
import com.handytools.app.tools.collage.CollageFormat
import com.handytools.app.tools.power.CodesEngine
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Comic Strip (the iPhone's ComicStripView, ported 12 Dec): pick 1 to 4 photos; each becomes an inked comic panel with a
 * speech bubble you type, framed like a newspaper strip, with an optional title. One photo makes a funny four-panel
 * story starring that person. Square, Portrait or Story sized. On the phone. (The iPhone can also draw the people as
 * Apple cartoon characters; Android uses Tenzy's comic ink, which works on every phone.)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ComicScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val photos = remember { mutableStateListOf<Bitmap>() }
    val panels = remember { mutableStateListOf<Bitmap>() }
    val words = remember { mutableStateListOf<String>() }
    var focus by remember { mutableStateOf<List<ComicStrip.Spot?>>(emptyList()) }
    var title by remember { mutableStateOf("") }
    var storyMode by remember { mutableStateOf(true) }
    var story by remember { mutableStateOf<ComicStory.Story?>(null) }
    var format by remember { mutableStateOf(CollageFormat.PORTRAIT) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var inking by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<Bitmap, File>?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val formats = listOf(CollageFormat.SQUARE, CollageFormat.PORTRAIT, CollageFormat.STORY)

    fun ink(src: List<Bitmap>) {
        if (src.isEmpty()) return
        inking = true; result = null; note = null
        scope.launch {
            val single = src.size == 1 && storyMode
            val s = if (single) ComicStory.write(story?.title) else null
            val inked = withContext(Dispatchers.Default) {
                val base = if (single) ComicStrip.storyCrops(src[0], ComicStrip.faces(src[0])) else src
                base.map { ComicStrip.ink(it) to ComicStrip.faces(it) }
            }
            panels.clear(); panels.addAll(inked.map { it.first }); focus = inked.map { it.second }
            words.clear()
            if (s != null) { story = s; title = s.title; words.addAll(s.lines) } else { story = null; repeat(inked.size) { words.add("") } }
            inking = false
        }
    }

    val picker = com.handytools.app.tools.rememberManyPhotos(4) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberManyPhotos
        scope.launch {
            val imgs = withContext(Dispatchers.IO) { uris.take(4).mapNotNull { SafeBitmap.decode(ctx, it, 1400) } }
            if (imgs.isEmpty()) { note = t("Couldn't open those photos — try others."); return@launch }
            photos.clear(); photos.addAll(imgs); ink(imgs)
        }
    }

    // A quick redraw for the live preview whenever the words, title, panels or size change.
    LaunchedEffect(panels.toList(), words.toList(), title, format) {
        if (panels.isEmpty()) { preview = null; return@LaunchedEffect }
        delay(200)
        val p = panels.toList(); val w = words.toList(); val ti = title; val f = format
        preview = withContext(Dispatchers.Default) { ComicStrip.render(p, w, ti, f.w / 2, f.h / 2, focus) }
    }

    PowerToolPage("comicstrip") {
        if (panels.isEmpty()) {
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("💥", fontSize = 52.sp)
                    Text(t("Pick 1 to 4 photos. Each becomes a comic panel and you add what everyone's saying. One photo makes a funny four-panel story."),
                        style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
                    HPrimaryButton("Choose photos", Modifier.fillMaxWidth().testTag("comic-pick")) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    if (inking) NoteText(t("Drawing your panels…"))
                    note?.let { Text(com.handytools.app.I18n.t(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            }
            return@PowerToolPage
        }
        Box(Modifier.fillMaxWidth().heightIn(max = 420.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.aspectRatio(format.w.toFloat() / format.h).clip(RoundedCornerShape(12.dp)).background(Color.White).testTag("comic-preview")) {
                (result?.first ?: preview)?.let { Image(it.asImageBitmap(), t("Your comic"), Modifier.fillMaxSize().testTag("comic-picture"), contentScale = ContentScale.Fit) }
                // Not a white sheet while the first drawing is on its way.
                if (preview == null || inking) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(color = Color(0xFF4C1D95)) }
            }
        }
        if (inking || preview == null) NoteText(t("Drawing your panels…"))
        if (photos.size == 1) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HChip(t("Funny story · 4 panels"), storyMode) { storyMode = !storyMode; ink(photos.toList()) }
                if (storyMode) HChip(t("New story"), false) { ink(photos.toList()) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            formats.forEach { f -> HChip("${t(f.title)} · ${f.ratio}", f == format) { format = f; result = null } }
        }
        OutlinedTextField(title, { title = it.take(40); result = null }, Modifier.fillMaxWidth().testTag("comic-title"), label = { Text(t("Title (optional)")) }, singleLine = true)
        words.indices.forEach { i ->
            OutlinedTextField(words[i], { words[i] = it.take(90); result = null }, Modifier.fillMaxWidth().testTag("comic-words-$i"),
                label = { Text("${t("Panel")} ${i + 1} — ${t("what are they saying?")}") })
        }
        note?.let { Text(com.handytools.app.I18n.t(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        val r = result
        if (r != null) {
            Text(t("Your comic is ready"), style = MaterialTheme.typography.titleSmall, color = HandyColors.Success)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HPrimaryButton("Save to Photos", Modifier.weight(1f).testTag("comic-save")) {
                    val ok = CodesEngine.saveJpegToGallery(ctx, r.first, "Tenzy comic ${System.currentTimeMillis()}.jpg")
                    android.widget.Toast.makeText(ctx, t(if (ok) "Saved to Photos" else "Couldn't save to your photos — try Share instead."), android.widget.Toast.LENGTH_SHORT).show()
                }
                HSecondaryButton("Share", Modifier.weight(1f).testTag("comic-share")) { Share.file(ctx, r.second, "image/jpeg") }
            }
        } else {
            HPrimaryButton(if (working) "Making…" else "Make comic", Modifier.fillMaxWidth().testTag("comic-make"), enabled = !working && !inking) {
                working = true
                val p = panels.toList(); val w = words.toList(); val ti = title; val f = format
                scope.launch {
                    val out = withContext(Dispatchers.Default) {
                        runCatching {
                            val b = ComicStrip.render(p, w, ti, f.w, f.h, focus)
                            val file = File(ctx.cacheDir, "Tenzy comic.jpg"); file.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                            b to file
                        }.getOrNull()
                    }
                    working = false
                    if (out == null) note = t("Couldn't save the comic — try again.") else result = out
                }
            }
        }
        TextButton({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth()) { Text(t("Choose different photos")) }
    }
}
