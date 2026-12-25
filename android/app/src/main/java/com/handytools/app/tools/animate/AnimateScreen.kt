package com.handytools.app.tools.animate

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.tools.animate.AnimatePlan.Settings
import com.handytools.app.tools.autoruns.ReadyToPost
import com.handytools.app.tools.comeIntoView
import com.handytools.app.tools.studio.ResultPlayer
import com.handytools.app.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Animate: pick photos, pick a style, get a video. The 3D styles are real lit scenes drawn on the phone's GPU (a
 * turning cube, a flipbook on a table, cards, doors, a carousel, Polaroids dropping on a table); the others are
 * GPU transitions. Everything is made on the phone; nothing is uploaded.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnimateScreen() {
    val ctx = LocalContext.current
    // Kept by the app, so a job carries on when this page is closed.
    val page = com.handytools.app.tools.rememberKeptPage("animate")
    val scope = page.scope
    var photos by page.keep("photos") { mutableStateOf<List<Bitmap>>(emptyList()) }
    var settings by page.keep("settings") { mutableStateOf(Settings()) }
    var preview by page.keep("preview") { mutableStateOf<Bitmap?>(null) }
    var progress by page.keep("progress") { mutableStateOf<Double?>(null) }
    var video by page.keep("video") { mutableStateOf<File?>(null) }
    var status by page.keep("status") { mutableStateOf<String?>(null) }
    var cancel by page.keep("cancel") { mutableStateOf(false) }
    var gif by page.keep("gif") { mutableStateOf<File?>(null) }
    var makingGif by page.keep("makingGif") { mutableStateOf(false) }
    var flipbook by page.keep("flipbook") { mutableStateOf<File?>(null) }
    page.hold { com.handytools.app.tools.KeptPage.Made(listOfNotNull(video, gif, flipbook)) }
    var flipPreview by page.keep("flipPreview") { mutableStateOf<Bitmap?>(null) }
    var makingFlip by page.keep("makingFlip") { mutableStateOf(false) }
    var song by page.keep("song") { mutableStateOf<BeatSync.Song?>(null) }
    var songName by page.keep("songName") { mutableStateOf<String?>(null) }
    var analyzingMusic by page.keep("analyzingMusic") { mutableStateOf(false) }
    var syncBeat by page.keep("syncBeat") { mutableStateOf(true) }

    // One only: one song plays under the whole video.
    val musicPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        analyzingMusic = true; status = null; video = null
        songName = com.handytools.app.tools.power.MediaEngine.displayName(ctx, uri)
        scope.launch {
            val s = withContext(Dispatchers.IO) { BeatSync.analyze(ctx, uri) }
            analyzingMusic = false
            if (s == null) { song = null; songName = null; status = "Couldn't read that song. Try another file." }
            else { song = s; settings = settings.copy(beatPeriod = if (syncBeat) s.periodSec else null) }
        }
    }

    val picker = com.handytools.app.tools.rememberManyPhotos(80) { uris: List<Uri> ->
        if (uris.isNotEmpty()) scope.launch {
            status = null; video = null
            val loaded = withContext(Dispatchers.IO) { AnimateRender.load(ctx, uris) }
            if (loaded.isEmpty()) { status = "Couldn't open those photos."; return@launch }
            photos = loaded
            settings = settings.copy(style = AnimatePlan.suggestedStyle(loaded.size))
        }
    }

    // A live still of the chosen look, redrawn shortly after anything changes.
    LaunchedEffect(photos, settings) {
        if (photos.isEmpty()) return@LaunchedEffect
        delay(150)
        preview = withContext(Dispatchers.Default) { AnimateRender.still(photos, settings, if (settings.style.is3D) 0.3 else 0.12, scale = 0.35f) }
    }

    fun make() {
        video = null; gif = null; flipbook = null; flipPreview = null; status = null; cancel = false; progress = 0.0
        page.long {
            val dir = File(ctx.cacheDir, "animate")
            val silent = withContext(Dispatchers.Default) {
                AnimateRender.render(photos, settings, dir, cancelled = { cancel }) { p -> progress = p }
            }
            if (silent == null) { progress = null; status = if (cancel) null else com.handytools.app.tools.PhoneRoom.why(ctx, "Couldn't make the video on this phone. Try fewer photos or a smaller shape."); return@long }
            val s = song
            if (s != null) {
                progress = null; status = "Adding your music…"
                val withMusic = withContext(Dispatchers.Default) { BeatSync.addMusic(silent, s, dir) }
                video = withMusic ?: silent
                status = if (withMusic == null) "Here's your video. The music couldn't be added on this phone, so it's silent." else null
            } else { video = silent }
            progress = null
            HandyHaptics.success(ctx)
        }
    }

    PowerToolPage("animate") {
        if (photos.isEmpty()) {
            Spacer(Modifier.size(14.dp))
            HPrimaryButton(I18n.t("Choose photos"), Modifier.fillMaxWidth().testTag("animate-pick")) {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            status?.let { Spacer(Modifier.size(10.dp)); Text(I18n.t(it), color = Handy.palette.textSecondary, fontSize = 13.sp) }
            return@PowerToolPage
        }

        preview?.let {
            Image(it.asImageBitmap(), I18n.t("Preview"), contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp).clip(RoundedCornerShape(14.dp)).testTag("animate-preview"))
            Spacer(Modifier.size(6.dp))
        }
        val tl = AnimatePlan.timeline(AnimatePlan.sequence(photos.size, settings).size, settings)
        Text("${photos.size} ${I18n.t(if (photos.size == 1) "photo" else "photos")} · ${"%.0f".format(tl.seconds)} s",
            color = Handy.palette.textSecondary, fontSize = 12.sp)

        for (g in AnimatePlan.Group.entries) {
            Spacer(Modifier.size(12.dp))
            Text(I18n.t(g.title), color = Handy.palette.textSecondary, fontSize = 13.sp)
            Spacer(Modifier.size(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AnimatePlan.Style.entries.filter { it.group == g }.forEach { s ->
                    Box(Modifier.testTag("animate-style-${s.id}")) {
                        HChip(I18n.t(s.title), s == settings.style) { settings = settings.copy(style = s); video = null }
                    }
                }
            }
        }
        Text(I18n.t(settings.style.blurb), color = Handy.palette.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))

        Spacer(Modifier.size(12.dp))
        Text(I18n.t("Shape"), color = Handy.palette.textSecondary, fontSize = 13.sp)
        Spacer(Modifier.size(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AnimatePlan.FORMATS.forEach { f -> HChip("${I18n.t(f.name)} · ${f.ratio}", f == settings.format) { settings = settings.copy(format = f); video = null } }
        }
        Spacer(Modifier.size(12.dp))
        Text(I18n.t("Pace"), color = Handy.palette.textSecondary, fontSize = 13.sp)
        Spacer(Modifier.size(6.dp))
        com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AnimatePlan.Pace.entries.forEach { p -> HChip(I18n.t(p.title), p == settings.pace) { settings = settings.copy(pace = p); video = null } }
        }
        if (!settings.style.is3D) {
            Spacer(Modifier.size(12.dp))
            com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AnimatePlan.Framing.entries.forEach { f -> HChip(I18n.t(f.title), f == settings.framing) { settings = settings.copy(framing = f); video = null } }
            }
        }

        // Add your own music — cuts land on the beat.
        Spacer(Modifier.size(12.dp))
        Text(I18n.t("Music (optional)"), color = Handy.palette.textSecondary, fontSize = 13.sp)
        Spacer(Modifier.size(6.dp))
        val sng = song
        if (sng == null) {
            HSecondaryButton(I18n.t(if (analyzingMusic) "Finding the beat…" else "Add a song"), Modifier.fillMaxWidth().testTag("animate-music"), enabled = !analyzingMusic) {
                musicPicker.launch("audio/*")
            }
        } else {
            Text("♪ ${songName ?: I18n.t("Your song")} · ${sng.bpm} ${I18n.t("BPM")}", color = Handy.palette.textSecondary, fontSize = 12.sp, modifier = Modifier.testTag("animate-music-info"))
            Spacer(Modifier.size(6.dp))
            com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HChip(I18n.t("Sync cuts to the beat"), syncBeat) {
                    syncBeat = !syncBeat; settings = settings.copy(beatPeriod = if (syncBeat) sng.periodSec else null); video = null
                }
                HChip(I18n.t("Change song"), false) { musicPicker.launch("audio/*") }
                HChip(I18n.t("Remove"), false) { song = null; songName = null; settings = settings.copy(beatPeriod = null); video = null }
            }
        }

        Spacer(Modifier.size(16.dp))
        val p = progress
        if (p != null) {
            com.handytools.app.tools.studio.MakingVideo("Making your video…", p) { cancel = true }
        } else {
            HPrimaryButton(I18n.t("Make the video"), Modifier.fillMaxWidth().testTag("animate-make")) { make() }
            Spacer(Modifier.size(8.dp))
            HSecondaryButton(I18n.t("Choose different photos")) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        status?.let { Spacer(Modifier.size(10.dp)); Text(I18n.t(it), color = Handy.palette.textSecondary, fontSize = 13.sp) }

        video?.let { f ->
            Spacer(Modifier.fillMaxWidth().comeIntoView(f.path, 420).size(16.dp))
            ResultPlayer(f, "animate-result")
            Spacer(Modifier.size(10.dp))
            HPrimaryButton(I18n.t("Save to Photos"), Modifier.fillMaxWidth().testTag("animate-save")) {
                val ok = ReadyToPost.saveVideo(ctx, f, "Tenzy ${settings.style.title} ${System.currentTimeMillis() / 1000}.mp4", System.currentTimeMillis()) != null
                if (ok) page.saved(); status = if (ok) "Saved to your videos (Movies/Tenzy)." else "Couldn't save it. Try Share instead."
                if (ok) HandyHaptics.success(ctx)
            }
            Spacer(Modifier.size(8.dp))
            HSecondaryButton(I18n.t("Share or post")) { Share.file(ctx, f, "video/mp4") }
            Spacer(Modifier.size(8.dp))
            val g = gif
            if (g != null && g.exists()) {
                com.handytools.app.tools.builder.GifView(remember(g.path) { g.readBytes() }, Modifier.fillMaxWidth().heightIn(max = 300.dp).testTag("animate-gif-moving"))
                Spacer(Modifier.size(8.dp))
                HSecondaryButton(I18n.t("Share the GIF"), Modifier.testTag("animate-gif-share")) { Share.file(ctx, g, "image/gif") }
            } else {
                HSecondaryButton(I18n.t(if (makingGif) "Making GIF…" else "Also make a GIF (for chats)"), Modifier.testTag("animate-gif"), enabled = !makingGif) {
                    makingGif = true
                    page.long {
                        gif = withContext(Dispatchers.IO) { AnimateRender.gif(f, File(ctx.cacheDir, "animate")) }
                        makingGif = false
                        if (gif == null) status = "Couldn't make the GIF. The video is still ready to share."
                    }
                }
            }
            Spacer(Modifier.size(8.dp))
            val fb = flipbook
            if (fb != null && fb.exists()) {
                flipPreview?.let {
                    Image(it.asImageBitmap(), I18n.t("Flipbook preview"), contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp).clip(RoundedCornerShape(10.dp)).testTag("animate-flip-preview"))
                    Spacer(Modifier.size(8.dp))
                }
                HSecondaryButton(I18n.t("Save or print the flipbook"), Modifier.testTag("animate-flip-share")) { Share.file(ctx, fb, "application/pdf") }
            } else {
                HSecondaryButton(I18n.t(if (makingFlip) "Making the flipbook…" else "Print it as a paper flipbook"), Modifier.testTag("animate-flip"), enabled = !makingFlip) {
                    makingFlip = true
                    page.long {
                        val outFile = File(ctx.cacheDir, "animate/Tenzy flipbook to print.pdf")
                        val ok = withContext(Dispatchers.Default) { AnimateRender.flipbookPdf(photos, settings, outFile) }
                        val prev = if (ok) withContext(Dispatchers.IO) { com.handytools.app.tools.pdf.PdfCore.init(ctx); com.handytools.app.tools.pdf.PdfCore.render(outFile, 0, 900) } else null
                        makingFlip = false
                        if (ok) { flipbook = outFile; flipPreview = prev } else status = "Couldn't make the printable flipbook."
                    }
                }
            }
        }
        Spacer(Modifier.size(16.dp))
        Text(I18n.t("Made on your phone — nothing is uploaded."), color = Handy.palette.textSecondary, fontSize = 12.sp)
    }
}
