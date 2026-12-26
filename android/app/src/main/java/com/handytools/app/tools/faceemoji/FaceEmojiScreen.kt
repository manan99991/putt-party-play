package com.handytools.app.tools.faceemoji

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n.t
import com.handytools.app.tools.Share
import com.handytools.app.tools.power.CodesEngine
import com.handytools.app.tools.power.ScrubberEngine
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.SliderRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/**
 * Face Emoji (the iPhone's FaceEmojiView, ported 12 Dec): Tenzy finds the faces; tap to choose which get an emoji
 * (cover just the kids, or everyone but you), pick a different emoji per face, make them bigger, or tap to add one where
 * the phone missed a face. The saved photo is a fresh copy with no location or camera details. On the phone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FaceEmojiScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var covers by remember { mutableStateOf<List<FaceCover>>(emptyList()) }
    var current by remember { mutableStateOf(FaceEmoji.palette[0]) }
    var focused by remember { mutableStateOf<String?>(null) }
    var scale by remember { mutableFloatStateOf(1.15f) }
    var addMode by remember { mutableStateOf(false) }
    var finding by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<Bitmap, File>?>(null) }
    var note by remember { mutableStateOf<String?>(null) }

    fun onPicked(uri: Uri?) {
        if (uri == null) return
        note = null; result = null; covers = emptyList(); finding = true
        scope.launch {
            val b = withContext(Dispatchers.IO) { ScrubberEngine.loadBitmap(ctx, uri, 3000) }
            if (b == null) { finding = false; note = t("Couldn't open that photo."); return@launch }
            photo = b
            val found = runCatching { ScrubberEngine.detectFaces(b) }.getOrDefault(emptyList())
            covers = found.map { r ->
                val padX = r.width() * 0.08f; val padY = r.height() * 0.1f
                FaceCover((r.left - padX) / b.width, (r.top - padY) / b.height, (r.width() + 2 * padX) / b.width, (r.height() + 2 * padY) / b.height, current)
            }
            addMode = covers.isEmpty(); finding = false
        }
    }
    val picker = com.handytools.app.tools.rememberLinePhotos(busy = { finding || working }) { onPicked(it) }

    PowerToolPage("faceemoji", compactHeader = photo != null) {
        com.handytools.app.tools.AskForWork(covers.ifEmpty { null })
        val img = photo
        if (img == null) {
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("🙈", fontSize = 52.sp)
                    HPrimaryButton("Choose a photo", Modifier.fillMaxWidth().testTag("faceemoji-pick")) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    com.handytools.app.tools.power.SuggestedPhotos(com.handytools.app.tools.power.PhotoKinds.Kind.PEOPLE) { onPicked(it) }
                    if (finding) NoteText(t("Finding faces…"))
                    note?.let { Text(com.handytools.app.I18n.t(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            }
            return@PowerToolPage
        }

        // The photo with a tappable emoji on every face.
        val shown = result?.first ?: img
        BoxWithConstraints(Modifier.fillMaxWidth().heightIn(max = 420.dp).aspectRatio(img.width.toFloat() / max(img.height, 1))
            .clip(RoundedCornerShape(14.dp)).testTag("faceemoji-photo")
            .pointerInput(addMode, current, covers) {
                detectTapGestures { o ->
                    if (!addMode) return@detectTapGestures
                    covers = FaceEmoji.add(covers, o.x / size.width, o.y / size.height, img.width.toFloat() / img.height, current); result = null
                }
            }) {
            Image(shown.asImageBitmap(), t("Your photo"), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            if (result == null) {
                val d = LocalDensity.current
                val bw = constraints.maxWidth.toFloat(); val bh = constraints.maxHeight.toFloat()
                covers.forEach { c ->
                    val w = c.w * bw; val h = c.h * bh; val side = max(w, h) * 1.25f * scale
                    val cx = (c.x + c.w / 2) * bw; val cy = (c.y + c.h / 2) * bh
                    val box = max(side, with(d) { 44.dp.toPx() })
                    Box(Modifier.offset(with(d) { (cx - box / 2).toDp() }, with(d) { (cy - box / 2).toDp() }).size(with(d) { box.toDp() })
                        .clickable { covers = FaceEmoji.tap(covers, c.id, current); focused = covers.firstOrNull { it.id == c.id && it.emoji != null }?.id; result = null }
                        .testTag("faceemoji-face"), contentAlignment = Alignment.Center) {
                        if (c.emoji != null) {
                            // As wide as it is: held inside the tap area its right and lower edge were cut off.
                            Text(c.emoji, fontSize = with(d) { (max(w, h) * 1.2f * scale).toSp() }, style = androidx.compose.ui.text.TextStyle(), softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Visible,
                                modifier = Modifier.wrapContentSize(unbounded = true).testTag("faceemoji-emoji"))
                            if (focused == c.id) Box(Modifier.size(with(d) { side.toDp() }).border(3.dp, MaterialTheme.colorScheme.primary, CircleShape))
                        } else Box(Modifier.size(with(d) { w.toDp() }, with(d) { h.toDp() }).border(2.dp, Color.White, RoundedCornerShape(6.dp)))
                    }
                }
            }
        }
        val showing = covers.count { it.emoji == null }
        NoteText(when {
            finding -> t("Finding faces…")
            covers.isEmpty() -> t("No faces found — turn on 'Add by tapping' and tap where a face is.")
            else -> "${covers.size - showing} ${t("covered")} · $showing ${t("showing")} — ${t(if (focused == null) "an emoji changes all" else "an emoji changes this face")}"
        })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FaceEmoji.palette.forEach { e ->
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (current == e) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else Color.Transparent)
                    .border(2.dp, if (current == e) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(10.dp))
                    .clickable { current = e; covers = FaceEmoji.choose(covers, focused, e); result = null }, contentAlignment = Alignment.Center) {
                    Text(e, fontSize = 26.sp)
                }
            }
        }
        SliderRow(t("Size"), "", scale, { scale = it; result = null }, 0.9f..1.9f)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ covers = covers.map { it.copy(emoji = it.emoji ?: current) }; result = null }) { Text(t("Cover all")) }
            OutlinedButton({ focused = null; covers = covers.map { if (it.emoji != null) it.copy(emoji = current) else it }; result = null }) { Text(t("Same emoji on all")) }
            FilterChip(addMode, { addMode = !addMode }, label = { Text(t("Add by tapping")) }, modifier = Modifier.testTag("faceemoji-add"))
        }
        note?.let { Text(com.handytools.app.I18n.t(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        val r = result
        if (r != null) {
            Text(t("Your photo is ready"), style = MaterialTheme.typography.titleSmall, color = HandyColors.Success)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HPrimaryButton("Save to Photos", Modifier.weight(1f).testTag("faceemoji-save")) {
                    val ok = CodesEngine.saveJpegToGallery(ctx, r.first, "Tenzy face emoji ${System.currentTimeMillis()}.jpg")
                    android.widget.Toast.makeText(ctx, t(if (ok) "Saved to Photos" else "Couldn't save to your photos — try Share instead."), android.widget.Toast.LENGTH_SHORT).show()
                }
                HSecondaryButton("Share", Modifier.weight(1f).testTag("faceemoji-share")) { Share.file(ctx, r.second, "image/jpeg") }
            }
            TextButton({ result = null }, Modifier.fillMaxWidth()) { Text(t("Keep changing it")) }
        } else {
            HPrimaryButton(if (working) "Making…" else "Done — make the photo", Modifier.fillMaxWidth().testTag("faceemoji-make"),
                enabled = !working && covers.any { it.emoji != null }) {
                working = true
                val cs = covers; val sc = scale
                scope.launch {
                    // A fresh bitmap carries no location or camera details.
                    val out = withContext(Dispatchers.Default) {
                        runCatching {
                            val b = FaceEmoji.render(img, cs, sc)
                            val f = File(ctx.cacheDir, "Tenzy face emoji.jpg"); f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                            b to f
                        }.getOrNull()
                    }
                    working = false
                    if (out == null) note = t("Couldn't save the photo — try again.") else result = out
                }
            }
        }
        TextButton({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth()) { Text(t("Choose a different photo")) }
        NoteText(t("The phone can't tell ages, so you choose which faces to cover. Saved as a fresh copy with no location data."))
    }
}
