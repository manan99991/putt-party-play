package com.handytools.app.tools.power

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.Limits
import com.handytools.app.Usage
import com.handytools.app.tools.Share
import com.handytools.app.tools.builder.VideoSteps
import com.handytools.app.tools.studio.ResultPlayer
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyHaptics
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Video — one clip in, the things people hunt across six apps for: shrink to a size limit, trim, convert to MP4, mute,
 * pull the audio out, make a GIF, or reshape it for TikTok/Reels/Shorts. Every job runs on the phone through the
 * proven media3 engines (VideoSteps / MediaEngine); results preview in-app before Save or Share, and a failed job
 * never costs a free run and never dead-ends — it says what it could do and keeps the clip.
 */
private enum class VMode(val title: String) {
    SHRINK("Shrink"), TRIM("Trim"), CONVERT("To MP4"), MUTE("Mute"), AUDIO("Audio only"), GIF("GIF"), SOCIAL("For social")
}

private data class VResult(val file: File, val mime: String, val kind: MediaEngine.Kind, val gif: Bitmap? = null, val note: String? = null)

private val SIZE_PRESETS = listOf(100 to "100 MB", 25 to "25 MB", 16 to "16 MB", 10 to "10 MB", 8 to "8 MB", 5 to "5 MB", 2 to "2 MB")
private val SOCIAL_FORMATS = listOf(
    Triple(9 to 16, "Reels · TikTok · Shorts", "9:16"),
    Triple(1 to 1, "Square", "1:1"),
    Triple(4 to 5, "Portrait", "4:5"),
    Triple(16 to 9, "YouTube", "16:9"),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoHubScreen(initialUri: Uri? = null) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var source by remember { mutableStateOf<Uri?>(null) }
    var thumb by remember { mutableStateOf<Bitmap?>(null) }
    var durationMs by remember { mutableStateOf(0L) }
    var sourceBytes by remember { mutableStateOf(0L) }
    var dims by remember { mutableStateOf<String?>(null) }
    var mode by remember { mutableStateOf(VMode.SHRINK) }
    var working by remember { mutableStateOf(false) }
    var elapsed by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<VResult?>(null) }

    // mode options
    var sizeIdx by remember { mutableStateOf(1) }                 // 25 MB
    var trimStart by remember { mutableStateOf(0f) }              // seconds
    var trimEnd by remember { mutableStateOf(0f) }
    var gifWidthIdx by remember { mutableStateOf(1) }
    val gifWidths = listOf(320 to "Small", 480 to "Medium", 640 to "Large")
    var gifSecs by remember { mutableStateOf(3f) }
    var socialIdx by remember { mutableStateOf(0) }
    var socialFill by remember { mutableStateOf(true) }

    fun load(uri: Uri) {
        source = uri; result = null; status = null
        scope.launch {
            val d = withContext(Dispatchers.IO) { MediaEngine.videoDurationMs(ctx, uri) }
            val t = withContext(Dispatchers.IO) { MediaEngine.videoFrame(ctx, uri) }
            durationMs = d; sourceBytes = MediaEngine.sizeOf(ctx, uri); dims = withContext(Dispatchers.IO) { MediaEngine.videoDims(ctx, uri) }
            thumb = t; trimStart = 0f; trimEnd = (d / 1000f)
            gifSecs = minOf(3f, maxOf(0.5f, d / 1000f))
        }
    }

    LaunchedEffect(initialUri) { if (initialUri != null && source == null) load(initialUri) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) load(uri)
    }

    // A running elapsed timer so the user always sees it working (export has no measurable % here).
    LaunchedEffect(working) { elapsed = 0; while (working) { delay(1000); elapsed++ } }

    val hasRoom = Usage.hasRoom(ctx, "video", Limits.FREE_VIDEO_PER_DAY)

    fun run() {
        val v = source ?: return
        if (!hasRoom) return
        working = true; status = null; result = null
        scope.launch {
            val m = mode
            val r: VResult? = withContext(Dispatchers.IO) {
                when (m) {
                    VMode.SHRINK -> VideoSteps.shrink(ctx, v, SIZE_PRESETS[sizeIdx].first)?.let {
                        val fits = it.length() <= SIZE_PRESETS[sizeIdx].first.toLong() * 1_048_576L
                        VResult(it, "video/mp4", MediaEngine.Kind.VIDEO, note = if (fits) null else "Smallest we could make it on this phone.")
                    }
                    VMode.TRIM -> VideoSteps.trim(ctx, v, (trimStart * 1000).toLong(), (trimEnd * 1000).toLong())?.let { VResult(it, "video/mp4", MediaEngine.Kind.VIDEO) }
                    VMode.CONVERT -> VideoSteps.toMp4(ctx, v)?.let { VResult(it, "video/mp4", MediaEngine.Kind.VIDEO) }
                    VMode.MUTE -> VideoSteps.mute(ctx, v)?.let { VResult(it, "video/mp4", MediaEngine.Kind.VIDEO) }
                    VMode.AUDIO -> VideoSteps.audio(ctx, v)?.let {
                        val out = File(ctx.cacheDir, "Tenzy-audio-${System.currentTimeMillis()}.m4a"); out.writeBytes(it)
                        VResult(out, "audio/mp4", MediaEngine.Kind.AUDIO)
                    }
                    VMode.GIF -> MediaEngine.videoToGif(ctx, v, gifWidths[gifWidthIdx].first, maxSpanMs = (gifSecs * 1000).toLong())?.let { (f, b) -> VResult(f, "image/gif", MediaEngine.Kind.IMAGE, gif = b) }
                    VMode.SOCIAL -> { val fmt = SOCIAL_FORMATS[socialIdx].first; VideoSteps.reframe(ctx, v, fmt.first, fmt.second, !socialFill)?.let { VResult(it, "video/mp4", MediaEngine.Kind.VIDEO) } }
                }
            }
            working = false
            if (r == null) { status = failText(m); return@launch }
            Usage.use(ctx, "video", Limits.FREE_VIDEO_PER_DAY)
            // Keep a copy in the gallery too (best-effort), then let the person preview + share.
            withContext(Dispatchers.IO) {
                val name = "Tenzy-${m.name.lowercase()}-${System.currentTimeMillis()}." + if (r.kind == MediaEngine.Kind.AUDIO) "m4a" else if (r.kind == MediaEngine.Kind.IMAGE) "gif" else "mp4"
                MediaEngine.saveToGallery(ctx, name, r.mime, r.kind, file = r.file)
            }
            result = r; status = r.note
            HandyHaptics.success(ctx)
        }
    }

    PowerToolPage("video") {
        if (source == null) {
            Text(I18n.t("Pick a clip, then choose one thing to do — trim, shrink to a size, convert, mute, pull the audio, make a GIF, or reshape it for social."),
                color = Handy.palette.textSecondary, fontSize = 14.sp)
            Spacer(Modifier.size(14.dp))
            HPrimaryButton(I18n.t("Choose a video"), Modifier.fillMaxWidth().testTag("video-pick")) {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
            }
            status?.let { Spacer(Modifier.size(10.dp)); Text(I18n.t(it), color = Handy.palette.textSecondary, fontSize = 13.sp) }
            return@PowerToolPage
        }

        // Source card.
        Row(verticalAlignment = Alignment.CenterVertically) {
            thumb?.let { Image(it.asImageBitmap(), I18n.t("Your video"), contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp))) }
            Spacer(Modifier.size(12.dp))
            Column {
                Text(I18n.t("Your video"), fontSize = 15.sp)
                Text("${clock(durationMs)} · ${MediaEngine.human(sourceBytes)}${dims?.let { " · $it" } ?: ""}", color = Handy.palette.textSecondary, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.size(12.dp))
        Text(I18n.t("Do one thing to it"), color = Handy.palette.textSecondary, fontSize = 13.sp)
        Spacer(Modifier.size(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            VMode.values().forEach { m -> Box(Modifier.testTag("video-mode-${m.name.lowercase()}")) { HChip(I18n.t(m.title), m == mode) { mode = m; result = null; status = null } } }
        }

        Spacer(Modifier.size(12.dp))
        when (mode) {
            VMode.SHRINK -> {
                Text(I18n.t("Must be under"), color = Handy.palette.textSecondary, fontSize = 13.sp)
                Spacer(Modifier.size(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SIZE_PRESETS.forEachIndexed { i, (_, lbl) -> HChip(lbl, i == sizeIdx) { sizeIdx = i } }
                }
            }
            VMode.TRIM -> {
                Text("${I18n.t("Keep")} ${clock(((trimEnd - trimStart) * 1000).toLong())}  (${timed(trimStart)} – ${timed(trimEnd)})", fontSize = 13.sp)
                val dur = maxOf(0.5f, durationMs / 1000f)
                RangeSlider(value = trimStart..trimEnd, onValueChange = { trimStart = it.start; trimEnd = it.endInclusive }, valueRange = 0f..dur, modifier = Modifier.testTag("video-trim"))
                Text(I18n.t("Drag the ends to choose what stays."), color = Handy.palette.textSecondary, fontSize = 12.sp)
            }
            VMode.CONVERT -> note(I18n.t("Re-encodes as an H.264 MP4 — the one format Windows, Android, WhatsApp and the web all play. Location and device details are dropped."))
            VMode.MUTE -> note(I18n.t("Keeps the picture, removes every sound track. Handy before posting something recorded in a loud room."))
            VMode.AUDIO -> note(I18n.t("Saves just the sound as an M4A you can send, transcribe or set as a ringtone source."))
            VMode.GIF -> {
                Text("${I18n.t("First")} ${"%.0f".format(gifSecs)} s · ${gifWidths[gifWidthIdx].second}", fontSize = 13.sp)
                Slider(value = gifSecs, onValueChange = { gifSecs = it }, valueRange = 0.5f..minOf(8f, maxOf(1f, durationMs / 1000f)), modifier = Modifier.testTag("video-gif-secs"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    gifWidths.forEachIndexed { i, (_, lbl) -> HChip(lbl, i == gifWidthIdx) { gifWidthIdx = i } }
                }
            }
            VMode.SOCIAL -> {
                Text(I18n.t("Where will you post it?"), color = Handy.palette.textSecondary, fontSize = 13.sp)
                Spacer(Modifier.size(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SOCIAL_FORMATS.forEachIndexed { i, (_, name, ratio) -> HChip("${I18n.t(name)} · $ratio", i == socialIdx) { socialIdx = i } }
                }
                Spacer(Modifier.size(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HChip(I18n.t("Fill the frame"), socialFill) { socialFill = true }
                    HChip(I18n.t("Show the whole video"), !socialFill) { socialFill = false }
                }
            }
        }

        Spacer(Modifier.size(16.dp))
        if (working) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.size(6.dp))
            Text("${I18n.t("Working…")} ${elapsed}s · ${I18n.t("you can switch apps — it keeps going")}", color = Handy.palette.textSecondary, fontSize = 12.sp, modifier = Modifier.testTag("video-progress"))
        } else {
            HPrimaryButton(I18n.t(actionLabel(mode, SIZE_PRESETS[sizeIdx].second)), Modifier.fillMaxWidth().testTag("video-run"), enabled = hasRoom && canRun(mode, trimStart, trimEnd, durationMs)) { run() }
            Spacer(Modifier.size(8.dp))
            HSecondaryButton(I18n.t("Choose a different video")) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
        }
        if (!hasRoom) Text(I18n.t("You've used today's free video jobs. Go Pro for unlimited."), color = Handy.palette.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        status?.let { Spacer(Modifier.size(8.dp)); Text(I18n.t(it), color = Handy.palette.textSecondary, fontSize = 13.sp) }

        result?.let { r ->
            Spacer(Modifier.size(16.dp))
            when (r.kind) {
                MediaEngine.Kind.VIDEO -> ResultPlayer(r.file, "video-result")
                MediaEngine.Kind.IMAGE -> r.gif?.let { Image(it.asImageBitmap(), I18n.t("GIF preview"), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp).clip(RoundedCornerShape(12.dp)).testTag("video-result")) }
                MediaEngine.Kind.AUDIO -> Text("♪ ${I18n.t("Audio saved")} · ${MediaEngine.human(r.file.length())}", modifier = Modifier.testTag("video-result"))
            }
            Spacer(Modifier.size(10.dp))
            HPrimaryButton(I18n.t("Share or send"), Modifier.fillMaxWidth().testTag("video-share")) { Share.file(ctx, r.file, r.mime) }
        }
        Spacer(Modifier.size(14.dp))
        Text(I18n.t("Made on your phone — nothing is uploaded."), color = Handy.palette.textSecondary, fontSize = 12.sp)
    }
}

@Composable private fun note(s: String) = Text(s, color = Handy.palette.textSecondary, fontSize = 12.sp)

private fun canRun(mode: VMode, start: Float, end: Float, durMs: Long): Boolean = when (mode) {
    VMode.TRIM -> end - start >= 0.5f && (start > 0.05f || end < durMs / 1000f - 0.05f)
    else -> true
}

private fun actionLabel(mode: VMode, sizeLbl: String): String = when (mode) {
    VMode.SHRINK -> "Shrink under $sizeLbl"
    VMode.TRIM -> "Trim it"
    VMode.CONVERT -> "Convert to MP4"
    VMode.MUTE -> "Remove the sound"
    VMode.AUDIO -> "Save the audio"
    VMode.GIF -> "Make a GIF"
    VMode.SOCIAL -> "Reshape it"
}

private fun failText(mode: VMode): String = when (mode) {
    VMode.SHRINK -> "Couldn't shrink this clip on this phone. Try a larger size, or trim it shorter first."
    VMode.TRIM -> "Couldn't trim this clip. Try a slightly different range."
    VMode.CONVERT -> "Couldn't convert this video. It may be protected or damaged."
    VMode.MUTE -> "Couldn't remove the sound from this clip."
    VMode.AUDIO -> "This clip has no sound to save."
    VMode.GIF -> "Couldn't read frames from this video. Try a shorter part."
    VMode.SOCIAL -> "Couldn't reshape this clip. It may be protected or damaged."
}

private fun clock(ms: Long): String { val t = (ms / 1000).toInt(); return if (t >= 3600) "%d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60) else "%d:%02d".format(t / 60, t % 60) }
private fun timed(s: Float): String { val t = s.toInt(); return "%d:%02d".format(t / 60, t % 60) }
