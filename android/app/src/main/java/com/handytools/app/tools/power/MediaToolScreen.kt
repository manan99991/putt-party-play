package com.handytools.app.tools.power

import com.handytools.app.tools.cutout.Cutout
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.Limits
import com.handytools.app.Usage
import com.handytools.app.tools.Share
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HandyHaptics
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.Pill
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.PreviewBox
import com.handytools.app.ui.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

private val TABS = listOf("Shrink", "Remove bg", "Redact", "Passport", "Strip location", "Convert", "Product photo", "Profile picture", "Fix a photo", "Crop")
/** "What's it for?", asked of a photo first, in the iPhone's words: the job, what comes of it, and the tab that does it. */
private val PHOTO_JOBS = listOf(
    Triple("Product photo for a listing", "On pure white, centered, square — sized for Amazon, eBay, Etsy or Marketplace", 6),
    Triple("Profile picture", "Your face centered for the round crop every app uses", 7),
    Triple("Fix a dark or dull photo", "Brighter, clearer, sharper — see exactly what changed", 8),
    Triple("Crop, turn or straighten", "Any shape, level, full quality", 9),
    Triple("Passport or ID photo", "Measured to your country's rules, ready to print", 3),
    Triple("Cut out the subject", "The background removed, or a new one behind", 1),
    Triple("Make it smaller", "Under the size you choose, still sharp", 0),
    Triple("Black out text", "Black out text so it's truly gone", 2),
    Triple("Remove the location", "A copy that's safe to post", 4),
    Triple("Change its format", "A JPG that opens anywhere", 5),
)
private val SHRINK_TARGETS = listOf("Under 500 KB", "Under 1 MB", "Under 2 MB", "Under 5 MB", "1080p", "720p")
private val SHRINK_KB = listOf(500L, 1000L, 2000L, 5000L, 0L, 0L)
private val SHRINK_PX = listOf(0, 0, 0, 0, 1080, 720)
// Video shrink targets. Like iOS: offer true file-size budgets (we hit them by computing a
// bitrate from the clip's duration) as well as plain resolution caps. Triple = (label, max height
// in px, byte budget — 0 means "resolution only, keep quality"). The 480p entry stays LAST so the
// "Try 480p" fallback can point at it by index.
private val VIDEO_TARGETS = listOf(
    Triple(com.handytools.app.I18n.t("Keep 4K / original"), 0, 0L),   // height 0 = no downscale, keep full resolution
    Triple("Under 10 MB", 1080, 10_000_000L),
    Triple("Under 25 MB", 1080, 25_000_000L),
    Triple("Under 50 MB", 1080, 50_000_000L),
    Triple("1080p", 1080, 0L),
    Triple("720p", 720, 0L),
    Triple("480p", 480, 0L),
)
private val VID_480P_INDEX = VIDEO_TARGETS.indexOfFirst { it.second == 480 }
private val BG_MODES = listOf("Transparent", "White", "Blur", "Color", "Your photo")
private val BG_COLOURS = listOf(0xFF1F5EFF, 0xFFE53935, 0xFF2E7D32, 0xFFFFC107, 0xFF8E24AA, 0xFF111111)
private data class PassportSpec(val label: String, val w: Int, val h: Int, val dims: String)
private val PASSPORT = listOf(
    PassportSpec("US 2×2 in", 600, 600, "2×2 in @300dpi"),
    PassportSpec("EU 35×45 mm", 413, 531, "35×45 mm @300dpi"),
    PassportSpec("India 2×2", 600, 600, "51×51 mm @300dpi"),
    PassportSpec("UK 35×45", 413, 531, "35×45 mm @300dpi"),
)
private val CONVERSIONS = listOf("HEIC → JPG", "PNG → JPG", "MOV → MP4", "Video → GIF", "Video → Audio")

/** Something made and ready to keep: shown first, saved or shared only when the person says so. */
private data class Ready(val file: File, val mime: String, val kind: MediaEngine.Kind)

/** Media Studio — shrink, remove bg, redact, passport, strip location, convert. All on the phone. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun MediaToolScreen() {
    val ctx = LocalContext.current
    // Kept by the app, so a job carries on when this page is closed.
    val page = com.handytools.app.tools.rememberKeptPage("media")
    val scope = page.scope

    var tab by page.keep("tab") { mutableIntStateOf(0) }
    var job by page.keep("job") { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var asked by page.keep("asked") { mutableStateOf(false) }      // the job for this photo is chosen
    var photo by page.keep("photo") { mutableStateOf<MediaEngine.LoadedImage?>(null) }
    var photoUri by page.keep("photoUri") { mutableStateOf<Uri?>(null) }
    var video by page.keep("video") { mutableStateOf<Uri?>(null) }
    var videoBytes by page.keep("videoBytes") { mutableLongStateOf(0L) }
    var videoDims by page.keep("videoDims") { mutableStateOf<String?>(null) }
    var result by page.keep("result") { mutableStateOf<Bitmap?>(null) }
    var resultTransparent by page.keep("resultTransparent") { mutableStateOf(false) }
    var resultBytes by page.keep("resultBytes") { mutableLongStateOf(0L) }
    var resultDims by page.keep("resultDims") { mutableStateOf<String?>(null) }
    var working by page.keep("working") { mutableStateOf(false) }
    var progress by page.keep("progress") { mutableStateOf<Float?>(null) }
    var status by page.keep("status") { mutableStateOf<String?>(null) }
    var statusIsError by page.keep("statusIsError") { mutableStateOf(false) }
    val ready = page.keep("ready") { mutableStateListOf<Ready>() }
    var kept by page.keep("kept") { mutableStateOf<String?>(null) }

    // Batch queue: pick several videos, shrink them one after another with the same target.
    val queue = page.keep("queue") { mutableStateListOf<Uri>() }
    var batchRun by page.keep("batchRun") { mutableStateOf(false) }
    var batchIdx by page.keep("batchIdx") { mutableIntStateOf(1) }
    var batchTotal by page.keep("batchTotal") { mutableIntStateOf(1) }
    var shrinkSel by page.keep("shrinkSel") { mutableIntStateOf(1) }
    var vidSel by page.keep("vidSel") { mutableIntStateOf(2) }
    var bgSel by page.keep("bgSel") { mutableIntStateOf(0) }
    var backdrop by page.keep("backdrop") { mutableStateOf<Bitmap?>(null) }
    var bgColour by page.keep("bgColour") { mutableIntStateOf(0) }
    var modelMissing by page.keep("modelMissing") { mutableStateOf(false) }
    var coming by page.keep("coming") { mutableStateOf(false) }

    val boxes = page.keep("boxes") { mutableStateListOf<Rect>() }
    var passportSel by page.keep("passportSel") { mutableIntStateOf(0) }
    var passportResult by page.keep("passportResult") { mutableStateOf<Bitmap?>(null) }
    var passportChecks by page.keep("passportChecks") { mutableStateOf<List<PassportCheck.Item>>(emptyList()) }
    var copiesSel by page.keep("copiesSel") { mutableIntStateOf(6) }
    var exif by page.keep("exif") { mutableStateOf<MediaEngine.ExifRows?>(null) }
    var stripped by page.keep("stripped") { mutableStateOf(false) }
    var convSel by page.keep("convSel") { mutableIntStateOf(0) }

    val imgRoom = Usage.hasRoom(ctx, "media_img", Limits.FREE_CONVERT_PER_DAY)
    val vidRoom = Usage.hasRoom(ctx, "media_vid", Limits.FREE_VIDEO_PER_DAY)
    val bgRoom = Usage.hasRoom(ctx, "bgremove", Limits.FREE_BG_REMOVE_PER_DAY)

    page.hold { if (kept?.startsWith("Saved") != true && ready.isNotEmpty()) com.handytools.app.tools.KeptPage.Made(ready.map { it.file }) else null }

    fun clearResult() { result = null; resultBytes = 0L; resultDims = null; resultTransparent = false; ready.clear(); kept = null; status = null; statusIsError = false; passportResult = null }

    fun info(msg: String) { status = msg; statusIsError = false }
    fun fail(msg: String) { status = msg; statusIsError = true; HandyHaptics.light(ctx) }

    fun loadPhoto(uri: Uri) {
        working = true; clearResult(); boxes.clear(); stripped = false; exif = null; video = null; videoDims = null; queue.clear(); batchRun = false
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { MediaEngine.loadImage(ctx, uri) }
            val rows = withContext(Dispatchers.IO) { MediaEngine.readExif(ctx, uri) }
            working = false
            if (loaded == null) { fail("Couldn't open that photo. Try another one or pick it from a different album."); return@launch }
            if (withContext(Dispatchers.IO) { com.handytools.app.tools.DamagedPhoto.looks(ctx, uri) }) { fail(com.handytools.app.tools.DamagedPhoto.SAY); return@launch }
            photo = loaded; photoUri = uri; exif = rows
            val m = loaded.mime
            convSel = when { m.contains("heic") || m.contains("heif") -> 0; m.contains("png") -> 1; else -> 0 }
        }
    }

    fun loadVideo(uri: Uri) {
        clearResult(); boxes.clear(); photo = null; photoUri = null; exif = null
        video = uri; videoBytes = MediaEngine.sizeOf(ctx, uri)
        val m = MediaEngine.mimeOf(ctx, uri)
        convSel = if (m.contains("quicktime")) 2 else 3
        scope.launch { videoDims = withContext(Dispatchers.IO) { MediaEngine.videoDims(ctx, uri) } }
    }

    val camera = com.handytools.app.ui.rememberCamera { loadPhoto(it) }
    val photoPicker = com.handytools.app.tools.rememberLinePhotos(busy = { working }) { u -> if (u != null) loadPhoto(u) }
    val openRoute = com.handytools.app.LocalOpenTool.current
    val videoPicker = com.handytools.app.tools.rememberManyPhotos(10, setOf(com.handytools.app.tools.builder.Kind.VIDEO)) { list ->
        if (list.size == 1 && LegacyVideo.sendIfOld(ctx, list[0], openRoute)) return@rememberManyPhotos
        if (list.isNotEmpty()) {
            loadVideo(list.first())
            queue.clear(); queue.addAll(list.drop(1)); batchRun = false; batchIdx = 1; batchTotal = list.size
        }
    }

    // One only: a cut-out goes on one backdrop.
    val backdropPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) scope.launch { backdrop = withContext(Dispatchers.IO) { com.handytools.app.SafeBitmap.decode(ctx, u, 3000) }; bgSel = 4; result = null }
    }

    /** Common tail for every photo made: shown on the page with Save and Share, counted only now it worked. */
    suspend fun finishImage(bytes: ByteArray, name: String, mime: String, preview: Bitmap, dims: String, transparent: Boolean, /** Null when it was counted already. */ usage: String?, limit: Int) {
        val f = withContext(Dispatchers.IO) { MediaEngine.cacheFile(ctx, name, bytes) }
        working = false
        result = preview; resultTransparent = transparent; resultBytes = bytes.size.toLong(); resultDims = dims
        ready.clear(); ready += Ready(f, mime, MediaEngine.Kind.IMAGE); kept = null
        if (usage != null) Usage.use(ctx, usage, limit)
        info("Done · ${MediaEngine.human(bytes.size.toLong())}")
        HandyHaptics.success(ctx)
    }

    /** One export for shrink, remux and audio. True when it worked; [onFail] says why not. */
    suspend fun export(edited: EditedMediaItem, configure: (Transformer.Builder) -> Transformer.Builder, outName: String, mime: String, kind: MediaEngine.Kind, /** Looks at what was made before it counts; false throws it away. */ keep: (File) -> Boolean = { true }, onFail: (String) -> Unit): Boolean {
        val out = File(ctx.cacheDir, outName)
        working = true; progress = 0f; status = null; statusIsError = false; kept = null
        val why = VideoJob.run(ctx, listOfNotNull(edited.mediaItem.localConfiguration?.uri), out, { progress = it }) { l -> configure(com.handytools.app.tools.power.VideoJob.builder(ctx)).addListener(l).build().also { it.start(edited, out.absolutePath) } }
        working = false; progress = null
        if (why != null) { val stuck = com.handytools.app.tools.Trouble.take(); if (stuck != null) fail(stuck) else onFail(why); return false }
        if (!keep(out)) { out.delete(); return false }
        resultBytes = out.length(); resultDims = withContext(Dispatchers.IO) { if (kind == MediaEngine.Kind.VIDEO) MediaEngine.videoDims(ctx, Uri.fromFile(out)) else "audio" }
        ready += Ready(out, mime, kind)
        Usage.use(ctx, "media_vid", Limits.FREE_VIDEO_PER_DAY)
        info("Done · ${MediaEngine.human(out.length())}")
        HandyHaptics.success(ctx)
        return true
    }
    fun runVideo(edited: EditedMediaItem, configure: (Transformer.Builder) -> Transformer.Builder, outName: String, mime: String, kind: MediaEngine.Kind, onFail: (String) -> Unit) {
        ready.clear()
        job = page.long { export(edited, configure, outName, mime, kind, onFail = onFail) }
    }

    suspend fun shrinkOne(v: Uri): Boolean {
        val target = VIDEO_TARGETS[vidSel]
        val targetH = target.second
        val budget = target.third
        // Only downscale when a cap is set AND the source is genuinely taller — never upscale, and
        // keep full resolution (incl. 4K) when "Keep 4K / original" (targetH 0) is chosen.
        val srcH = MediaEngine.videoHeightPx(ctx, v)
        val videoEffects: List<Effect> =
            if (targetH > 0 && (srcH == 0 || srcH > targetH)) listOf(Presentation.createForHeight(targetH)) else emptyList()
        val edited = EditedMediaItem.Builder(com.handytools.app.tools.power.Hidden.film(ctx, v)).setEffects(Effects(emptyList(), videoEffects)).build()
        // For a file-size target, aim the encoder at a bitrate that lands under the budget:
        // bits = budget × 8, kept to ~88% so the container + audio track still fit, divided by the
        // clip's length in seconds. Clamp so a very short clip doesn't balloon and a long one stays
        // watchable. A resolution-only target (budget 0) keeps the encoder's own quality.
        // Left to itself the phone's encoder made a 15.2 MB video 20.3 MB, so the bitrate is always set, under what the video has now.
        val had = MediaEngine.sizeOf(ctx, v); val durMs = MediaEngine.videoDurationMs(ctx, v)
        fun configure(attempt: Int): (Transformer.Builder) -> Transformer.Builder = { b ->
            b.setVideoMimeType(MimeTypes.VIDEO_H264).setEncoderFactory(DefaultEncoderFactory.Builder(ctx)
                .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(Smaller.rate(budget, had, durMs, attempt)).build()).build())
        }
        val tag = if (budget > 0L) "${budget / 1_000_000}MB" else if (targetH > 0) "${targetH}p" else "4K"
        for (attempt in 0 until 3) {
            var bigger = false
            val ok = export(edited, configure(attempt), "Tenzy-$tag-${System.currentTimeMillis()}.mp4", "video/mp4", MediaEngine.Kind.VIDEO, keep = { f -> ((had <= 0L || f.length() < had) && (budget <= 0L || f.length() <= budget || attempt == 2)).also { bigger = !it } }) { why -> fail(com.handytools.app.tools.PhoneRoom.why(ctx, com.handytools.app.I18n.f("Couldn't shrink this video (%@).", why))) }
            if (ok) { if (budget in 1 until resultBytes) info(com.handytools.app.I18n.f("%@ is as small as it gets. That's over the %@ you asked for.", MediaEngine.human(resultBytes), MediaEngine.human(budget))); return true }
            if (!bigger) return false
        }
        info("This video is already as small as it gets without spoiling it. Your original is unchanged.")
        return false
    }

    fun shrink() {
        val p = photo
        if (p != null) {
            working = true; status = null; ready.clear(); kept = null
            job = page.long {
                val enc = withContext(Dispatchers.IO) {
                    if (SHRINK_PX[shrinkSel] > 0) MediaEngine.shrinkToPx(p.bitmap, SHRINK_PX[shrinkSel]).let { e -> if (p.bytes > 0 && e.bytes.size >= p.bytes) Smaller.photo(p.bitmap, p.bytes, p.bytes) else e }
                    else Smaller.photo(p.bitmap, SHRINK_KB[shrinkSel] * 1000, p.bytes)
                }
                val preview = withContext(Dispatchers.IO) { android.graphics.BitmapFactory.decodeByteArray(enc.bytes, 0, enc.bytes.size) } ?: p.bitmap
                val hit = SHRINK_KB[shrinkSel] == 0L || enc.bytes.size <= SHRINK_KB[shrinkSel] * 1000
                finishImage(enc.bytes, "${MediaEngine.baseName(p.name)}-small.jpg", "image/jpeg", preview, "${enc.width}×${enc.height}", false, "media_img", Limits.FREE_CONVERT_PER_DAY)
                if (!hit) info(com.handytools.app.I18n.f("%@ is as small as it gets. That's over the %@ you asked for.", MediaEngine.human(enc.bytes.size.toLong()), MediaEngine.human(SHRINK_KB[shrinkSel] * 1000)))
                else if (SHRINK_KB[shrinkSel] > 0 && p.bytes in 1..SHRINK_KB[shrinkSel] * 1000) info(com.handytools.app.I18n.f("Already small enough: %@", MediaEngine.human(p.bytes)))
            }
            return
        }
        val first = video ?: return
        ready.clear(); kept = null
        job = page.long {
            var v = first; var made = 0
            while (true) {
                val ok = shrinkOne(v)
                if (ok) made++
                if (!batchRun) break
                val next = queue.firstOrNull()
                if (next == null || !Usage.hasRoom(ctx, "media_vid", Limits.FREE_VIDEO_PER_DAY)) {
                    batchRun = false
                    if (next != null) info(com.handytools.app.I18n.f("Shrunk %@ of %@ — today's free video limit is used up. Pro has no limit.", made, batchTotal))
                    else if (made == batchTotal) info(com.handytools.app.I18n.f("All %@ videos shrunk", batchTotal)) else info(com.handytools.app.I18n.f("Shrunk %@ of %@. The others couldn't be made smaller.", made, batchTotal))
                    break
                }
                queue.removeAt(0); batchIdx += 1; v = next; video = next; videoBytes = MediaEngine.sizeOf(ctx, next)
            }
        }
    }

    fun removeBackground() {
        val p = photo ?: return
        working = true; status = null; ready.clear(); kept = null; modelMissing = false
        suspend fun show(got: Cutout.Result.Cut, count: Boolean) {
            val fg = got.bitmap
            val composed = withContext(Dispatchers.IO) {
                when (bgSel) {
                    0 -> fg
                    1 -> MediaEngine.onColor(fg, android.graphics.Color.WHITE)
                    2 -> MediaEngine.onBlur(p.bitmap, fg)
                    4 -> backdrop?.let { MediaEngine.onPhoto(fg, it) } ?: fg
                    else -> MediaEngine.onColor(fg, BG_COLOURS[bgColour].toInt())
                }
            }
            val transparent = bgSel == 0 || (bgSel == 4 && backdrop == null)
            val bytes = withContext(Dispatchers.IO) { if (transparent) MediaEngine.png(composed) else MediaEngine.jpeg(composed, 92) }
            finishImage(bytes, "${MediaEngine.baseName(p.name)}-cutout.${if (transparent) "png" else "jpg"}", if (transparent) "image/png" else "image/jpeg",
                composed, "${composed.width}×${composed.height}", transparent, "bgremove".takeIf { count }, Limits.FREE_BG_REMOVE_PER_DAY)
            if (got.rough) info(Cutout.ROUGH)
        }
        job = page.long {
            // Nobody waits for Google's one-time download: what the phone can do is shown at once, and the finer one takes its place.
            val got = Cutout.first(ctx, p.bitmap, whole = true)
            if (got is Cutout.Result.Cut) { show(got, count = true); if (!got.rough) return@long }
            else if (got != null) { working = false; fail(Cutout.message(got) ?: Cutout.FAILED); return@long }
            else working = false
            val shown = result; val look = Triple(bgSel, bgColour, backdrop)
            fun same() = !working && photo === p && result === shown && look == Triple(bgSel, bgColour, backdrop)
            coming = true; page.calm = true
            val came = try { Cutout.wait(ctx) } finally { coming = false }
            if (!same()) return@long
            val better = if (came) Cutout.of(ctx, p.bitmap, whole = true) else Cutout.Result.NotDownloaded
            if (!same()) return@long
            if (better is Cutout.Result.Cut && !better.rough) show(better, count = got == null)
            else if (got == null) { modelMissing = better == Cutout.Result.NotDownloaded; fail(Cutout.message(better) ?: Cutout.FAILED) }
        }
    }

    fun findSensitiveText() {
        val p = photo ?: return
        working = true; status = null
        job = page.long {
            val found = withContext(Dispatchers.IO) {
                try {
                    val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                    val vt = try { rec.process(InputImage.fromBitmap(p.bitmap, 0)).await() } finally { rec.close() }
                    val list = ArrayList<Rect>()
                    for (b in vt.textBlocks) for (l in b.lines) for (i in PersonalText.hits(l.elements.map { it.text })) l.elements[i].boundingBox?.let { r ->
                        // A little wider than the reader's own box: it ran through the first digit and left half of it showing.
                        val m = maxOf(4, r.height() * 3 / 10); list.add(Rect(maxOf(0, r.left - m), maxOf(0, r.top - m / 2), minOf(p.bitmap.width, r.right + m), minOf(p.bitmap.height, r.bottom + m / 2)))
                    }
                    list
                } catch (e: Exception) { null }
            }
            working = false
            if (found == null) fail("Couldn't read text in this photo — drag boxes by hand instead.")
            else { boxes.addAll(found); info(if (found.isEmpty()) com.handytools.app.I18n.t("No numbers or emails spotted — drag to black out anything else.") else com.handytools.app.I18n.f("Boxed numbers/emails: %@ · drag more, or tap Black it out", found.size)) }
        }
    }

    fun saveRedacted() {
        val p = photo ?: return
        working = true; status = null
        job = page.long {
            val flat = withContext(Dispatchers.IO) { MediaEngine.redacted(p.bitmap, boxes.toList()) }
            val bytes = withContext(Dispatchers.IO) { MediaEngine.jpeg(flat, 92) }
            finishImage(bytes, "${MediaEngine.baseName(p.name)}-redacted.jpg", "image/jpeg", flat, "${flat.width}×${flat.height}", false, "media_img", Limits.FREE_CONVERT_PER_DAY)
        }
    }

    fun cropPassport() {
        val p = photo ?: return
        val spec = PASSPORT[passportSel]
        working = true; status = null; ready.clear(); kept = null
        job = page.long {
            // At once, with what is here (people are cut out by Tenzy itself). Google's finer one takes its place if it comes.
            suspend fun show(got: Cutout.Result?, count: Boolean) {
                val fg = (got as? Cutout.Result.Cut)?.bitmap
                val out = withContext(Dispatchers.IO) { if (fg != null) MediaEngine.composeIdPhoto(fg, spec.w, spec.h) else MediaEngine.centreCrop(p.bitmap, spec.w, spec.h) }
                passportResult = out
                passportChecks = runCatching { PassportCheck.run(p.bitmap, out) }.getOrDefault(emptyList())
                val bytes = withContext(Dispatchers.IO) { MediaEngine.jpeg(out, 95) }
                finishImage(bytes, "${MediaEngine.baseName(p.name)}-passport.jpg", "image/jpeg", out, spec.dims, false, "media_img".takeIf { count }, Limits.FREE_CONVERT_PER_DAY)
                if (fg == null) info("Couldn't cut the person out cleanly, so this is a centered crop at the right ratio.")
                else if ((got as? Cutout.Result.Cut)?.rough == true) info(Cutout.ROUGH)
            }
            val got = Cutout.first(ctx, p.bitmap, whole = true); show(got, count = true)
            if (got != null && (got as? Cutout.Result.Cut)?.rough != true) return@long
            val shown = passportResult
            fun same() = !working && photo === p && passportResult === shown && passportSel == PASSPORT.indexOf(spec)
            coming = true; page.calm = true
            val came = try { Cutout.wait(ctx) } finally { coming = false }
            if (!came || !same()) return@long
            val better = Cutout.of(ctx, p.bitmap, whole = true)
            if (better is Cutout.Result.Cut && !better.rough && same()) show(better, count = false)
        }
    }

    fun printSheet() {
        val pp = passportResult ?: return
        working = true; status = null
        job = page.long {
            val sheet = withContext(Dispatchers.IO) { MediaEngine.printSheet(pp, copiesSel) }
            val bytes = withContext(Dispatchers.IO) { MediaEngine.jpeg(sheet, 95) }
            finishImage(bytes, "Tenzy-passport-sheet-${copiesSel}.jpg", "image/jpeg", sheet, "4×6 in · $copiesSel copies", false, "media_img", Limits.FREE_CONVERT_PER_DAY)
        }
    }

    fun stripMetadata() {
        val p = photo ?: return
        working = true; status = null
        job = page.long {
            val bytes = withContext(Dispatchers.IO) { MediaEngine.jpeg(p.bitmap, 95) }
            finishImage(bytes, "${MediaEngine.baseName(p.name)}-clean.jpg", "image/jpeg", p.bitmap, "${p.bitmap.width}×${p.bitmap.height}", false, "media_img", Limits.FREE_CONVERT_PER_DAY)
            stripped = true
        }
    }

    fun convert() {
        val p = photo
        val v = video
        when (convSel) {
            0, 1 -> {
                if (p == null) { fail("Pick a photo for this one."); return }
                working = true; status = null
                job = page.long {
                    val bytes = withContext(Dispatchers.IO) { MediaEngine.jpeg(p.bitmap, 92) }
                    finishImage(bytes, "${MediaEngine.baseName(p.name)}.jpg", "image/jpeg", p.bitmap, "${p.bitmap.width}×${p.bitmap.height}", false, "media_img", Limits.FREE_CONVERT_PER_DAY)
                }
            }
            2 -> {
                if (v == null) { fail("Pick a video for this one."); return }
                val edited = EditedMediaItem.Builder(com.handytools.app.tools.power.Hidden.film(ctx, v)).build()
                runVideo(edited, { it }, "Tenzy-${System.currentTimeMillis()}.mp4", "video/mp4", MediaEngine.Kind.VIDEO) { why -> fail(com.handytools.app.tools.PhoneRoom.why(ctx, com.handytools.app.I18n.f("Couldn't convert this clip (%@). Try Shrink at 720p instead — that always re-encodes.", why))) }
            }
            3 -> {
                if (v == null) { fail("Pick a video for this one."); return }
                working = true; status = null; ready.clear(); kept = null
                job = page.long {
                    val out = com.handytools.app.tools.Trouble.watch(ctx, listOf(v)) { MediaEngine.videoToGif(ctx, v, 320, step = it) }
                    if (out == null) { working = false; fail("Couldn't read frames from that video. Try a short MP4."); return@long }
                    val missing = withContext(Dispatchers.IO) { com.handytools.app.tools.Hollow.say(ctx, listOf(com.handytools.app.tools.Hollow.Used(v, 0, 4_000)), sound = false) }
                    working = false
                    result = out.second; resultTransparent = false; resultBytes = out.first.length(); resultDims = "${out.second.width}×${out.second.height}"
                    ready += Ready(out.first, "image/gif", MediaEngine.Kind.IMAGE)
                    Usage.use(ctx, "media_vid", Limits.FREE_VIDEO_PER_DAY)
                    info(listOfNotNull("GIF ready · ${MediaEngine.human(out.first.length())}", missing).joinToString("\n")); HandyHaptics.success(ctx)
                }
            }
            else -> {
                if (v == null) { fail("Pick a video for this one."); return }
                working = true; status = null; ready.clear(); kept = null
                job = page.long {
                    val out = File(ctx.cacheDir, "Tenzy-audio-${System.currentTimeMillis()}.m4a")
                    val ok = withContext(Dispatchers.IO) { runCatching { MediaEngine.extractAudio(ctx, v, out) }.isSuccess && out.length() > 0 }
                    if (ok) {
                        val missing = withContext(Dispatchers.IO) { com.handytools.app.tools.Hollow.say(ctx, listOf(com.handytools.app.tools.Hollow.Used(v)), sound = true) }
                        working = false
                        resultBytes = out.length(); resultDims = "audio only"
                        ready += Ready(out, "audio/mp4", MediaEngine.Kind.AUDIO)
                        Usage.use(ctx, "media_vid", Limits.FREE_VIDEO_PER_DAY)
                        info(listOfNotNull("Done · ${MediaEngine.human(out.length())}", missing).joinToString("\n")); HandyHaptics.success(ctx)
                    } else {
                        // Not AAC (e.g. WebM/Opus) — re-encode the sound to AAC with the transcoder instead.
                        val edited = EditedMediaItem.Builder(com.handytools.app.tools.power.Hidden.film(ctx, v)).setRemoveVideo(true).build()
                        export(edited, { it.setAudioMimeType(MimeTypes.AUDIO_AAC) }, "Tenzy-audio-${System.currentTimeMillis()}.m4a", "audio/mp4", MediaEngine.Kind.AUDIO) { why -> fail(com.handytools.app.I18n.f("Couldn't pull the audio out (%@).", why)) }
                    }
                }
            }
        }
    }

    // ----------------------------------------------------------------------------------------- UI
    val tabTints = listOf(
        Color(0xFF8B5CF6), // Shrink
        Color(0xFFEC4899), // Remove bg
        Color(0xFF64748B), // Redact
        Color(0xFF3B82F6), // Passport
        Color(0xFF10B981), // Strip location
        Color(0xFF06B6D4), // Convert
        Color(0xFFF59E0B), // Product photo
        Color(0xFF14B8A6), // Profile picture
        Color(0xFFEAB308), // Fix a photo
    )
    // The question comes first, as on the iPhone; the row of jobs only once there is an answer (or a video, which has jobs of its own).
    val choosing = photo != null && !asked
    PowerToolPage("media", tabs = if (asked && photo != null || video != null) TABS else emptyList(), selected = tab, compactHeader = photo != null || video != null, onTab = { if (it != tab && !working) { clearResult(); stripped = false }; tab = it }, accent = tabTints.getOrNull(tab)) {
        com.handytools.app.tools.AskForWork(if (boxes.isEmpty() || ready.isNotEmpty()) null else boxes.toList())
        val shown = result ?: photo?.bitmap
        val vid = video
        // A finished GIF moves here, as it will where it's sent; the first frame alone says nothing about it.
        val moving = ready.singleOrNull()?.takeIf { it.mime == "image/gif" && result != null && !working }
        if (moving != null) com.handytools.app.tools.builder.GifView(remember(moving.file.path) { moving.file.readBytes() }, Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(RoundedCornerShape(16.dp)).testTag("media-gif"))
        else if (shown != null) {
            PhotoCanvas(shown, transparent = resultTransparent, redact = !choosing && tab == 2 && result == null, guide = !choosing && tab == 3 && passportResult == null, boxes = boxes)
        } else if (vid != null) {
            key(vid) {
                AndroidView(
                    factory = { c ->
                        VideoView(c).apply {
                            setVideoURI(vid)
                            setOnPreparedListener { mp -> mp.isLooping = true; seekTo(1) }
                            setOnClickListener { if (isPlaying) pause() else start() }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black)
                )
            }
            Text(com.handytools.app.I18n.t("Tap the video to play or pause"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 6.dp))
        } else {
            PreviewBox(minHeight = 170.dp) {
                Text(com.handytools.app.I18n.t("Pick a photo or video to get it ready to send, post or print."), style = MaterialTheme.typography.bodyMedium,
                    color = Handy.palette.textSecondary, modifier = Modifier.padding(horizontal = 24.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        // The button for the media type you've actually loaded is the highlighted (primary) one, so
        // with a video open "Video" is emphasised — not "Choose photo".
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (video != null) {
                HSecondaryButton("Choose photo", Modifier.weight(1.2f), enabled = !working) { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                HPrimaryButton("Video", Modifier.weight(0.8f), enabled = !working) { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
            } else {
                HPrimaryButton("Choose photo", Modifier.weight(1.2f), enabled = !working) { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                HSecondaryButton("Video", Modifier.weight(0.8f), enabled = !working) { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
            }
        }
        if (video == null) HSecondaryButton("Take a photo", Modifier.fillMaxWidth().padding(top = 8.dp).testTag("tool-camera"), enabled = !working) { camera() }
        if (choosing) {
            SectionLabel("What's it for?")
            PHOTO_JOBS.forEach { (name, line, to) ->
                OptionRow(null, name, line, Modifier.padding(bottom = 8.dp).testTag("media-job-$to")) { if (to != tab) { clearResult(); stripped = false }; tab = to; asked = true }
            }
        }
        if (photo != null && !choosing || vid != null) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(MediaEngine.human(photo?.bytes ?: videoBytes), "original", Modifier.weight(1f))
                Stat(if (resultBytes > 0) MediaEngine.human(resultBytes) else "—", "result", Modifier.weight(1f))
                Stat(resultDims ?: photo?.let { "${it.bitmap.width}×${it.bitmap.height}" } ?: videoDims ?: "video", "size", Modifier.weight(1f))
            }
        }

        val hasPhoto = photo != null
        val hasVideo = vid != null
        if (hasPhoto && !choosing || hasVideo) when (tab) {
            0 -> {
                SectionLabel("Target")
                if (hasVideo) ChipRowScroll { VIDEO_TARGETS.forEachIndexed { i, t -> HChip(t.first, vidSel == i) { vidSel = i } } }
                else ChipRowScroll { SHRINK_TARGETS.forEachIndexed { i, l -> HChip(l, shrinkSel == i) { shrinkSel = i } } }
                val room = if (hasVideo) vidRoom else imgRoom
                QuotaNote(room, if (hasVideo) "videos" else "photos")
                Spacer(Modifier.height(12.dp))
                if (working && hasVideo) Going("Shrinking…", progress) { job?.cancel(); working = false; batchRun = false; progress = null }
                if (hasVideo && (queue.isNotEmpty() || batchRun)) {
                    Text(if (working) com.handytools.app.I18n.f("Video %@ of %@", batchIdx, batchTotal) else com.handytools.app.I18n.f("%@ videos queued — they'll be shrunk one after another with the target above.", queue.size + 1),
                        style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(bottom = 8.dp))
                }
                HPrimaryButton(if (working) "Shrinking…" else if (queue.isNotEmpty()) com.handytools.app.I18n.f("Shrink %@ videos", queue.size + 1) else "Shrink", enabled = (hasPhoto || hasVideo) && !working && room) { batchRun = queue.isNotEmpty(); batchIdx = 1; shrink() }
                if (statusIsError && hasVideo && vidSel != VID_480P_INDEX) {
                    Spacer(Modifier.height(8.dp))
                    HSecondaryButton("Try 480p", enabled = !working) { vidSel = VID_480P_INDEX; shrink() }
                }
            }
            1 -> {
                Spacer(Modifier.height(10.dp))
                Pill("Works on your phone")
                ChipRowScroll { BG_MODES.forEachIndexed { i, l -> HChip(l, bgSel == i) {
                    if (i == 4) backdropPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) else bgSel = i } } }
                if (bgSel == 4) backdrop?.let { b ->
                    Spacer(Modifier.height(10.dp))
                    Image(b.asImageBitmap(), com.handytools.app.I18n.t("Your background"), Modifier.size(84.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                }
                if (bgSel == 3) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BG_COLOURS.forEachIndexed { i, c ->
                            Box(Modifier.size(32.dp).clip(CircleShape).background(Color(c))
                                .border(if (bgColour == i) 3.dp else 1.dp, if (bgColour == i) HandyColors.Accent else Handy.palette.border, CircleShape)
                                .clickable { bgColour = i }
                                // Colour swatches are icon-less interactive nodes — name each one and its state.
                                .semantics { contentDescription = com.handytools.app.I18n.f("Background color %@", i + 1) + if (bgColour == i) ", selected" else "" })
                        }
                    }
                }
                QuotaNote(bgRoom, "backgrounds")
                Spacer(Modifier.height(12.dp))
                HPrimaryButton(if (working) "Cutting out…" else "Remove background", enabled = hasPhoto && !working && bgRoom) { removeBackground() }
                if (hasVideo) NoteText(com.handytools.app.I18n.t("Background removal works on photos — choose a photo above."))
                if (coming) com.handytools.app.tools.cutout.CutoutComingCard(rough = result != null, modifier = Modifier.padding(top = 8.dp))
                if (modelMissing) {
                    Spacer(Modifier.height(8.dp))
                    com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { HChip("Go to Shrink", false) { tab = 0 }; HChip("Go to Redact", false) { tab = 2 } }
                }
            }
            2 -> {
                NoteText(com.handytools.app.I18n.t("Drag on the photo to black out faces, names, card numbers. Numbers and emails can be auto-found on the phone."))
                Spacer(Modifier.height(10.dp))
                com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HChip("Find numbers & emails", false) { if (hasPhoto && !working) findSensitiveText() }
                    if (boxes.isNotEmpty()) HChip("${boxes.size} box${if (boxes.size == 1) "" else "es"}", true) {}
                }
                QuotaNote(imgRoom, "photos")
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HSecondaryButton("Undo", Modifier.weight(1f), enabled = boxes.isNotEmpty() && !working) { boxes.removeAt(boxes.size - 1); result = null }
                    HPrimaryButton(if (working) "Saving…" else "Black it out", Modifier.weight(1.4f), enabled = hasPhoto && boxes.isNotEmpty() && !working && imgRoom) { saveRedacted() }
                }
                if (hasVideo) NoteText(com.handytools.app.I18n.t("Redact works on photos — choose a photo above."))
            }
            3 -> {
                Spacer(Modifier.height(10.dp))
                ChipRowScroll { PASSPORT.forEachIndexed { i, s -> HChip(s.label, passportSel == i) { passportSel = i; passportResult = null; result = null } } }
                QuotaNote(imgRoom, "photos")
                Spacer(Modifier.height(12.dp))
                HPrimaryButton(if (working) "Cropping…" else "Crop to passport size", enabled = hasPhoto && !working && imgRoom) { cropPassport() }
                if (coming) com.handytools.app.tools.cutout.CutoutComingCard(rough = result != null, modifier = Modifier.padding(top = 8.dp))
                if (passportResult != null) {
                    if (passportChecks.isNotEmpty()) {
                        SectionLabel(com.handytools.app.I18n.t("Quick check"))
                        passportChecks.sortedBy { it.pass }.forEach { c ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).testTag("passport-check-${c.id}"), verticalAlignment = Alignment.Top) {
                                Text(if (c.pass) "✓" else "✗", Modifier.width(24.dp), color = if (c.pass) HandyColors.Success else MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                                Column {
                                    Text(com.handytools.app.I18n.t(c.title), style = MaterialTheme.typography.bodyMedium)
                                    if (!c.pass) Text(com.handytools.app.I18n.t(c.fix), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                                }
                            }
                        }
                        NoteText(com.handytools.app.I18n.t("A helper, not an official check."))
                    }
                    SectionLabel("Print sheet · 4×6 in")
                    com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { HChip("4 copies", copiesSel == 4) { copiesSel = 4 }; HChip("6 copies", copiesSel == 6) { copiesSel = 6 } }
                    Spacer(Modifier.height(10.dp))
                    HSecondaryButton(if (working) "Building…" else "Make print sheet", enabled = !working && imgRoom) { printSheet() }
                }
                NoteText(com.handytools.app.I18n.t("Centers the face and crops to the exact ratio at 300 dpi; prints 4 or 6 on a 4×6 sheet. Always check your authority's exact rules before printing."))
                if (hasVideo) NoteText(com.handytools.app.I18n.t("Passport photos come from photos — choose a photo above."))
            }
            4 -> {
                Spacer(Modifier.height(10.dp))
                val rows = exif
                HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        ExifRow("GPS location", if (stripped) null else rows?.gps, rows, stripped, hasPhoto)
                        ExifRow(com.handytools.app.I18n.t("Camera / device"), if (stripped) null else rows?.device, rows, stripped, hasPhoto)
                        ExifRow(com.handytools.app.I18n.t("Date taken"), if (stripped) null else rows?.date, rows, stripped, hasPhoto)
                    }
                }
                QuotaNote(imgRoom, "photos")
                Spacer(Modifier.height(12.dp))
                HPrimaryButton(if (working) "Saving…" else if (stripped) "Removed ✓" else "Remove hidden details", enabled = hasPhoto && !working && !stripped && imgRoom) { stripMetadata() }
                NoteText(com.handytools.app.I18n.t("The copy forgets where and when it was taken."))
                if (hasVideo) NoteText(com.handytools.app.I18n.t("This is for photos. Choose one above."))
            }
            in 6..9 -> {
                // Photo Studio's jobs (the iPhone's): before → after with what changed, then Save or Share.
                PhotoJobPanel(tab - 6, photo?.bitmap, photo?.name ?: "photo", photoUri) { result = it; resultTransparent = false; resultDims = it?.let { b -> "${b.width}×${b.height}" } }
                if (hasVideo && !hasPhoto) NoteText(com.handytools.app.I18n.t("That one needs a photo — tap Choose photo above."))
            }
            else -> {
                Spacer(Modifier.height(10.dp))
                ChipRowScroll { CONVERSIONS.forEachIndexed { i, l -> HChip(l, convSel == i) { convSel = i } } }
                val needsVideo = convSel >= 2
                val room = if (needsVideo) vidRoom else imgRoom
                QuotaNote(room, if (needsVideo) "videos" else "photos")
                Spacer(Modifier.height(12.dp))
                if (working && needsVideo) Going("Converting…", progress) { job?.cancel(); working = false; progress = null }
                HPrimaryButton(if (working) "Converting…" else "Convert", enabled = !working && room && (if (needsVideo) hasVideo else hasPhoto)) { convert() }
                if (needsVideo && !hasVideo && hasPhoto) NoteText(com.handytools.app.I18n.t("That one needs a video — tap Video above."))
                if (!needsVideo && !hasPhoto && hasVideo) NoteText(com.handytools.app.I18n.t("That one needs a photo — tap Choose photo above."))
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) { Pill("Works on your phone") }
                NoteText(if (convSel == 4) "Pulls the soundtrack out losslessly as M4A (phones can't write MP3 natively; M4A plays everywhere)." else "HEIC and video conversion use the phone's own codecs. Nothing is uploaded.")
            }
        }

        status?.let {
            Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodyMedium, color = if (statusIsError) HandyColors.Danger else Handy.palette.textSecondary, modifier = Modifier.padding(top = 12.dp))
        }
        if (ready.isNotEmpty() && !working) {
            Spacer(Modifier.height(12.dp))
            HCard(Modifier.fillMaxWidth().testTag("media-ready")) {
                Column(Modifier.padding(14.dp)) {
                    // Watch or hear it before keeping it; a photo is already shown at the top of the page.
                    ready.forEach { o ->
                        when (o.kind) {
                            MediaEngine.Kind.VIDEO -> key(o.file.path) { com.handytools.app.tools.studio.ResultPlayer(o.file, "media-video") }
                            MediaEngine.Kind.AUDIO -> com.handytools.app.tools.audio.PlayRow(o.file)
                            else -> {}
                        }
                        Text("${o.file.name} · ${MediaEngine.human(o.file.length())}", style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(vertical = 6.dp))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HPrimaryButton(if (ready.size > 1) "Save all" else "Save", Modifier.weight(1f).testTag("media-save"), enabled = kept == null) {
                            scope.launch {
                                val n = withContext(Dispatchers.IO) { ready.count { MediaEngine.saveToGallery(ctx, it.file.name, it.mime, it.kind, file = it.file) != null } }
                                kept = if (n == ready.size) "Saved to your phone." else "Couldn't save it here. Use Share instead."
                            }
                        }
                        HSecondaryButton("Share", Modifier.weight(1f)) { if (ready.size == 1) Share.file(ctx, ready[0].file, ready[0].mime) else Share.files(ctx, ready.map { it.file }, ready[0].mime) }
                    }
                    kept?.let { NoteText(com.handytools.app.I18n.t(it)) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------- pieces

/** How far a video job is, how long still, and a way to stop it. */
@Composable
private fun Going(words: String, part: Float?, onStop: () -> Unit) {
    val began = remember { System.currentTimeMillis() }
    com.handytools.app.ui.WorkProgress(words, ((part ?: 0f) * 10_000).toInt(), if ((part ?: 0f) > 0f) 10_000 else 0, began)
    com.handytools.app.ui.HTextButton(com.handytools.app.I18n.t("Stop"), Modifier.fillMaxWidth().testTag("media-stop")) { onStop() }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ChipRowScroll(content: @Composable () -> Unit) {
    // Wrap onto as many rows as needed so every option is visible — no horizontal scroll hiding chips
    // (the TARGET sizes used to run off the right edge).
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) { content() }
}

@Composable
private fun QuotaNote(room: Boolean, what: String) {
    if (!room) Text(com.handytools.app.I18n.t("You've used today's free goes. Go Pro for unlimited."), style = MaterialTheme.typography.bodySmall, color = HandyColors.Accent, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text(com.handytools.app.I18n.t(label), style = MaterialTheme.typography.labelSmall, color = Handy.palette.textSecondary)
    }
}

@Composable
private fun ExifRow(label: String, value: String?, rows: MediaEngine.ExifRows?, stripped: Boolean, hasPhoto: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(com.handytools.app.I18n.t(label), color = Handy.palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
        val (text, tint) = when {
            stripped -> "Removed" to HandyColors.Success
            !hasPhoto -> "—" to Handy.palette.textSecondary
            rows == null -> "…" to Handy.palette.textSecondary
            !rows.readOk -> com.handytools.app.I18n.t("Couldn't read") to HandyColors.Amber
            value == null -> "None" to Handy.palette.textSecondary
            else -> value to HandyColors.Amber
        }
        Text(text, color = tint, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** The big preview: checkerboard under transparent results, drag-to-redact boxes, passport guide. */
@Composable
private fun PhotoCanvas(bmp: Bitmap, transparent: Boolean, redact: Boolean, guide: Boolean, boxes: androidx.compose.runtime.snapshots.SnapshotStateList<Rect>) {
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragNow by remember { mutableStateOf<Offset?>(null) }
    val checker = Handy.palette.border
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.heightIn(max = 360.dp).aspectRatio(bmp.width.toFloat() / bmp.height.coerceAtLeast(1))
                .clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface)
                .onSizeChanged { boxSize = it }
                .pointerInput(redact, bmp) {
                    if (!redact) return@pointerInput
                    detectDragGestures(
                        onDragStart = { dragStart = it; dragNow = it },
                        onDrag = { change, _ -> dragNow = change.position; change.consume() },
                        onDragEnd = {
                            val s = dragStart; val e = dragNow
                            if (s != null && e != null && boxSize.width > 0) {
                                val sx = bmp.width.toFloat() / boxSize.width
                                val sy = bmp.height.toFloat() / boxSize.height
                                val r = Rect((minOf(s.x, e.x) * sx).toInt(), (minOf(s.y, e.y) * sy).toInt(), (maxOf(s.x, e.x) * sx).toInt(), (maxOf(s.y, e.y) * sy).toInt())
                                if (r.width() > 4 && r.height() > 4) boxes.add(r)
                            }
                            dragStart = null; dragNow = null
                        },
                        onDragCancel = { dragStart = null; dragNow = null }
                    )
                }
        ) {
            if (transparent) Canvas(Modifier.matchParentSize()) {
                val sq = 12.dp.toPx()
                var y = 0f; var row = 0
                while (y < size.height) {
                    var x = 0f; var col = 0
                    while (x < size.width) {
                        if ((row + col) % 2 == 0) drawRect(checker, topLeft = Offset(x, y), size = Size(sq, sq))
                        x += sq; col++
                    }
                    y += sq; row++
                }
            }
            Image(bmp.asImageBitmap(), contentDescription = "Preview", modifier = Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
            Canvas(Modifier.matchParentSize()) {
                if (boxSize.width == 0) return@Canvas
                val sx = size.width / bmp.width
                val sy = size.height / bmp.height
                if (redact) {
                    boxes.forEach { r -> drawRect(Color.Black, topLeft = Offset(r.left * sx, r.top * sy), size = Size(r.width() * sx, r.height() * sy)) }
                    val s = dragStart; val e = dragNow
                    if (s != null && e != null) drawRect(Color.Black.copy(alpha = 0.7f), topLeft = Offset(minOf(s.x, e.x), minOf(s.y, e.y)), size = Size(kotlin.math.abs(e.x - s.x), kotlin.math.abs(e.y - s.y)))
                }
                if (guide) {
                    val w = size.width; val h = size.height
                    val ovalW = w * 0.42f; val ovalH = h * 0.56f
                    drawOval(HandyColors.Accent, topLeft = Offset((w - ovalW) / 2, h * 0.12f), size = Size(ovalW, ovalH), style = Stroke(width = 2.dp.toPx()))
                    drawLine(HandyColors.Accent.copy(alpha = 0.5f), Offset(w / 2, 0f), Offset(w / 2, h), strokeWidth = 1.dp.toPx())
                }
            }
        }
    }
    if (guide) Text(com.handytools.app.I18n.t("Line the head up inside the oval — it's cut out and centered for you."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 6.dp))
    if (redact) Text(com.handytools.app.I18n.t("Drag a box over anything to hide it. Undo removes the last one."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 6.dp))
}
