package com.handytools.app.ui

import androidx.compose.material.icons.filled.Check
import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.handytools.app.I18n
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Tenzy's own grid for picking SEVERAL photos or videos (26 Dec, Manan: on the phone's picker sliding a finger doesn't pick several,
 * so he had to tap each one). Slide a finger sideways from a thumbnail and every item from there to the finger is ticked — slide back
 * to untick — and near the top or bottom edge the grid scrolls on by itself. "Suggested for this tool" on top when the tool says what
 * it needs, filters (Photos, Videos, Screenshots, Largest), a count and the limit. The phone's own picker is used only when photo
 * access is refused. The iPhone's TenzyMediaPicker.
 *
 * `rememberTenzyPicker(max) { uris -> }` replaces `rememberLauncherForActivityResult(PickMultipleVisualMedia(max)) { uris -> }`:
 * it has the same `launch(PickVisualMediaRequest(...))`, so every tool's code stays as it is.
 */
class TenzyPicker internal constructor(private val open: (PickVisualMediaRequest) -> Unit) {
    fun launch(request: PickVisualMediaRequest) = open(request)
}

data class MediaItem(val uri: Uri, val video: Boolean, val screenshot: Boolean, val bytes: Long, val seconds: Long)

enum class MediaFilter(val label: String) { ALL("All"), PHOTOS("Photos"), VIDEOS("Videos"), SCREENSHOTS("Screenshots"), LARGEST("Largest") }

private fun hasMedia(ctx: Context): Boolean = if (Build.VERSION.SDK_INT >= 33)
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED ||
        (Build.VERSION.SDK_INT >= 34 && ContextCompat.checkSelfPermission(ctx, "android.permission.READ_MEDIA_VISUAL_USER_SELECTED") == PackageManager.PERMISSION_GRANTED)
else ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

/** Only the photos the person shared with Tenzy (Android 14's "Select photos"): the grid offers "Add more photos". */
private fun partial(ctx: Context) = Build.VERSION.SDK_INT >= 34 &&
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED &&
    ContextCompat.checkSelfPermission(ctx, "android.permission.READ_MEDIA_VISUAL_USER_SELECTED") == PackageManager.PERMISSION_GRANTED

private fun askFor(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, "android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

fun loadMedia(ctx: Context, photos: Boolean, videos: Boolean, limit: Int = 3000): List<MediaItem> {
    val out = mutableListOf<MediaItem>()
    val files = MediaStore.Files.getContentUri("external")
    val types = listOfNotNull(if (photos) MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE else null, if (videos) MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO else null)
    if (types.isEmpty()) return out
    val cols = arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.MEDIA_TYPE, MediaStore.Files.FileColumns.SIZE,
        MediaStore.Files.FileColumns.DISPLAY_NAME, MediaStore.Video.VideoColumns.DURATION)
    runCatching {
        ctx.contentResolver.query(files, cols, "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (${types.joinToString(",")})", null,
            "${MediaStore.Files.FileColumns.DATE_ADDED} DESC")?.use { c ->
            while (c.moveToNext() && out.size < limit) {
                val id = c.getLong(0); val video = c.getInt(1) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                out += MediaItem(ContentUris.withAppendedId(base, id), video, c.getString(3).orEmpty().lowercase().startsWith("screenshot"), c.getLong(2), c.getLong(4) / 1000)
            }
        }
    }
    return out
}

@Composable
fun rememberTenzyPicker(max: Int = 100, kind: com.handytools.app.tools.power.PhotoKinds.Kind? = null, picked: (List<Uri>) -> Unit): TenzyPicker {
    val ctx = LocalContext.current
    val onPicked by rememberUpdatedState(picked)
    var request by remember { mutableStateOf<PickVisualMediaRequest?>(null) }
    var showing by remember { mutableStateOf<PickVisualMediaRequest?>(null) }
    // The phone's own picker: only when photo access is refused.
    val system = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(max.coerceAtLeast(2))) { onPicked(it) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val r = request ?: return@rememberLauncherForActivityResult
        if (hasMedia(ctx)) showing = r else system.launch(r)
    }
    showing?.let { r ->
        val type = r.mediaType
        val photos = type !is ActivityResultContracts.PickVisualMedia.VideoOnly
        val videos = type !is ActivityResultContracts.PickVisualMedia.ImageOnly
        SolidDialog(onDismissRequest = { showing = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                TenzyMediaScreen(max, photos, videos, kind, partial(ctx), onAddMore = { ask.launch(askFor()) }, onCancel = { showing = null }) { uris ->
                    showing = null; onPicked(uris)
                }
            }
        }
    }
    return remember { TenzyPicker { r -> request = r; if (hasMedia(ctx)) showing = r else ask.launch(askFor()) } }
}

@Composable
fun TenzyMediaScreen(max: Int, photos: Boolean, videos: Boolean, kind: com.handytools.app.tools.power.PhotoKinds.Kind?, partial: Boolean,
                     onAddMore: () -> Unit, onCancel: () -> Unit, done: (List<Uri>) -> Unit) {
    val ctx = LocalContext.current
    var items by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    LaunchedEffect(photos, videos) { items = withContext(Dispatchers.IO) { loadMedia(ctx, photos, videos) } }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(I18n.t(if (videos && !photos) "Choose videos" else "Choose photos"), fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.weight(1f))
            TextButton(onCancel, Modifier.testTag("media-cancel")) { Text(I18n.t("Cancel")) }
        }
        if (partial) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(I18n.t("Tenzy can only see the photos you've shared with it."), fontSize = 12.sp, color = Handy.palette.textSecondary)
            HSecondaryButton("Add more photos", Modifier.fillMaxWidth().testTag("media-add-more")) { onAddMore() }
        }
        if (kind != null && kind != com.handytools.app.tools.power.PhotoKinds.Kind.PHOTO) com.handytools.app.tools.power.SuggestedPhotos(kind) { done(listOf(it)) }
        MediaGrid(items, max, photos, videos, Modifier.weight(1f), done)
    }
}

/** The grid itself (separate so it's tested with any items). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaGrid(items: List<MediaItem>, max: Int, photos: Boolean, videos: Boolean, modifier: Modifier = Modifier, done: (List<Uri>) -> Unit) {
    val ctx = LocalContext.current
    var filter by remember { mutableStateOf(MediaFilter.ALL) }
    val picked = remember { mutableStateListOf<Uri>() }
    val thumbs = remember { mutableStateMapOf<Uri, Bitmap>() }
    val filters = buildList { add(MediaFilter.ALL); if (photos && videos) { add(MediaFilter.PHOTOS); add(MediaFilter.VIDEOS) }; if (photos) add(MediaFilter.SCREENSHOTS); add(MediaFilter.LARGEST) }
    val shown = when (filter) {
        MediaFilter.ALL -> items
        MediaFilter.PHOTOS -> items.filter { !it.video && !it.screenshot }
        MediaFilter.VIDEOS -> items.filter { it.video }
        MediaFilter.SCREENSHOTS -> items.filter { it.screenshot }
        MediaFilter.LARGEST -> items.sortedByDescending { it.bytes }
    }
    val state = rememberLazyGridState()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(I18n.t(if (max > 1) "Tap, or slide a finger across to pick several at once. Slide back to unpick." else "Tap one to use it."), fontSize = 12.sp, color = Handy.palette.textSecondary)
        // The filters laid out on the page (never a sideways scroller).
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            filters.forEach { f -> HChip(I18n.t(f.label), filter == f) { filter = f } }
        }
        val list by rememberUpdatedState(shown)
        LazyVerticalGrid(GridCells.Fixed(4), state = state, modifier = Modifier.weight(1f).testTag("media-grid")
            .slideToPick(state, max > 1, { i -> list.getOrNull(i)?.uri }, picked, max), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(shown, key = { _, it -> it.uri.toString() }) { i, it ->
                val on = it.uri in picked
                LaunchedEffect(it.uri) {
                    if (thumbs[it.uri] == null) withContext(Dispatchers.IO) { runCatching {
                        if (Build.VERSION.SDK_INT >= 29) ctx.contentResolver.loadThumbnail(it.uri, Size(256, 256), null) else null
                    }.getOrNull() }?.let { b -> thumbs[it.uri] = b }
                }
                Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(8.dp)).background(Handy.palette.surfaceRaised)
                    .border(3.dp, if (on) HandyColors.Accent else Color.Transparent, RoundedCornerShape(8.dp))
                    .testTag("media-cell").semantics { contentDescription = if (on) "picked" else "not picked" }
                    .clickable {
                        if (max == 1) { done(listOf(it.uri)); return@clickable }
                        if (on) picked.remove(it.uri) else if (picked.size < max) picked.add(it.uri)
                    }) {
                    thumbs[it.uri]?.let { b -> Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        ?: Box(Modifier.fillMaxSize().background(Color(android.graphics.Color.HSVToColor(floatArrayOf((i * 29 % 360).toFloat(), 0.5f, 0.85f)))))
                    if (it.video) Text("%d:%02d".format(it.seconds / 60, it.seconds % 60), color = Color.White, fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomStart).padding(4.dp))
                    if (max > 1) Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(22.dp).clip(CircleShape).background(if (on) HandyColors.Accent else Color.White.copy(alpha = 0.55f))
                        .border(1.5.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
                        if (on) androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Check, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        val noun = if (photos && videos) "items" else if (videos) "videos" else "photos"
        Text("${picked.size} ${I18n.t("of")} ${if (max >= 999) I18n.t("any number") else max.toString()} ${I18n.t(noun)} ${I18n.t("picked")}",
            fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.testTag("media-count").semantics { contentDescription = "${picked.size}" })
        if (max > 1) HPrimaryButton("${I18n.t("Use")} ${picked.size}", Modifier.fillMaxWidth().testTag("media-use"), enabled = picked.isNotEmpty()) { done(picked.toList()) }
    }
}

/**
 * Slide to pick: a drag that starts sideways on a cell picks (or, starting on a picked cell, unpicks) every cell from there to the
 * finger, in reading order; up-and-down drags scroll the grid as normal. Near the top or bottom edge it scrolls by itself.
 */
fun Modifier.slideToPick(state: LazyGridState, enabled: Boolean, at: (Int) -> Uri?, picked: MutableList<Uri>, max: Int): Modifier = if (!enabled) this else
    this.pointerInput(state) {
        var height = size.height.toFloat()
        fun index(p: Offset): Int? = state.layoutInfo.visibleItemsInfo.firstOrNull { i ->
            p.x >= i.offset.x && p.x < i.offset.x + i.size.width && p.y >= i.offset.y && p.y < i.offset.y + i.size.height }?.index
        awaitEachGesture {
            height = size.height.toFloat()
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = index(down.position) ?: return@awaitEachGesture
            // Wait to see which way it goes.
            var total = Offset.Zero; var pos = down.position
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                val c = e.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                if (!c.pressed) return@awaitEachGesture
                total += c.positionChange(); pos = c.position
                if (abs(total.x) > viewConfiguration.touchSlop || abs(total.y) > viewConfiguration.touchSlop) {
                    if (abs(total.x) <= abs(total.y)) return@awaitEachGesture      // up and down: the grid scrolls
                    c.consume(); break
                }
            }
            val base = picked.toList(); val adding = at(start)?.let { it !in base } ?: true
            fun pick(to: Int) {
                val span = (min(start, to)..max(start, to)).mapNotNull(at)
                val next = if (adding) base.toMutableList().also { l -> for (u in span) if (u !in l && l.size < max) l += u } else base.filter { it !in span }
                if (next != picked.toList()) { picked.clear(); picked.addAll(next) }
            }
            index(pos)?.let(::pick)
            var edge: Job? = null
            val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main)
            try {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val c = e.changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) { index(c.position)?.let(::pick); break }
                    c.consume(); pos = c.position
                    index(pos)?.let(::pick)
                    val step = when { pos.y > height - 80 -> 24f; pos.y < 80 -> -24f; else -> 0f }
                    if (step == 0f) { edge?.cancel(); edge = null }
                    else if (edge == null) edge = scope.launch {
                        while (isActive) { state.scrollBy(step); index(pos)?.let(::pick); delay(16) }
                    }
                }
            } finally { edge?.cancel() }
        }
    }
