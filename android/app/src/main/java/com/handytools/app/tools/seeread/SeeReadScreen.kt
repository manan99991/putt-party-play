package com.handytools.app.tools.seeread

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.I18n.t
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.ai.OnDeviceAI
import com.handytools.app.tools.power.MediaEngine
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.LimitNote
import com.handytools.app.LocalOpenTool
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.Executors

/** What the phone recognises in a picture: labels, faces and text, all on the phone. */
suspend fun perceive(bmp: Bitmap): SeeLogic.Perception {
    val img = InputImage.fromBitmap(bmp, 0)
    val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
    val faces = FaceDetection.getClient()
    val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    // Each on its own: one model failing must not blank the rest.
    val labels = runCatching { labeler.process(img).await().map { it.text to it.confidence.toDouble() } }.getOrDefault(emptyList())
    val people = runCatching { faces.process(img).await().size }.getOrDefault(0)
    val text = runCatching { reader.process(img).await().textBlocks.flatMap { b -> b.lines.map { it.text } } }.getOrDefault(emptyList())
    runCatching { labeler.close() }; runCatching { faces.close() }; runCatching { reader.close() }
    return SeeLogic.perceive(labels, people, text)
}

/** Speaks a sentence, interrupting the one before, at the rate the person set (the iPhone's Speaker). */
class Speaker(ctx: Context) {
    var speaking by mutableStateOf(false)
        private set
    var rate = 1f
    private val tts: TextToSpeech = TextToSpeech(ctx.applicationContext) { }.apply {
        setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { speaking = false }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { speaking = false }
        })
    }
    fun say(s: String) {
        if (s.isBlank()) return
        tts.language = Locale.getDefault(); tts.setSpeechRate(rate)
        speaking = tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "see") == TextToSpeech.SUCCESS
    }
    fun stop() { tts.stop(); speaking = false }
    fun shutdown() { tts.stop(); tts.shutdown() }
}

/**
 * The back camera's frames as pictures, upright and about 960 px on the long side, for the magnifier's looks and the
 * describer. Only while the page is open; [camera] gives zoom and the light.
 */
@Composable
internal fun rememberFrames(onFrame: (Bitmap) -> Unit): Pair<Boolean, () -> Camera?> {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var cam by remember { mutableStateOf<Camera?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }
    DisposableEffect(granted) {
        if (!granted) return@DisposableEffect onDispose { }
        val exec = Executors.newSingleThreadExecutor()
        val future = ProcessCameraProvider.getInstance(ctx)
        var provider: ProcessCameraProvider? = null
        var analysis: ImageAnalysis? = null
        future.addListener({
            val p = runCatching { future.get() }.getOrNull() ?: return@addListener
            provider = p
            val a = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).build()
            a.setAnalyzer(exec) { proxy ->
                runCatching {
                    val raw = proxy.toBitmap()
                    val s = 960f / maxOf(raw.width, raw.height)
                    val m = Matrix().apply { postRotate(proxy.imageInfo.rotationDegrees.toFloat()); if (s < 1f) postScale(s, s) }
                    onFrame(Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true))
                }
                proxy.close()
            }
            analysis = a
            cam = runCatching { p.unbind(a); p.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, a) }.getOrNull()
        }, ContextCompat.getMainExecutor(ctx))
        onDispose {
            runCatching { cam?.cameraControl?.enableTorch(false) }
            analysis?.let { a -> runCatching { provider?.unbind(a) } }
            exec.shutdown(); cam = null
        }
    }
    return granted to { cam }
}

/**
 * See & Read (the iPhone's SeeReadView, ported 14 Dec): one door for making sense of what's in front of you — read
 * text (Lens: aloud, plain English, the gist), hear a spoken description of the scene, or magnify small print with
 * freeze-and-zoom and the high-contrast looks low-vision readers rely on.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SeeReadScreen() {
    var mode by remember { mutableIntStateOf(0) }
    PowerToolPage("seeread") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Read text", "Describe scene", "Magnify").forEachIndexed { i, n -> HChip(n, mode == i) { mode = i } }
            }
            // Only the chosen mode is mounted, so its camera starts on switch-in and stops on switch-out.
            when (mode) {
                0 -> ReadPanel()
                1 -> DescribePanel()
                else -> MagnifyPanel()
            }
        }
    }
}

@Composable
private fun ReadPanel() {
    // The reader right here, as on the iPhone's See & Read: snap or pick anything with words and hear it, without leaving the hub.
    Column(Modifier.fillMaxWidth().testTag("seeread-reader"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(t("Snap or pick anything with words — a letter, a label, a sign — and hear it read aloud, in plain English or boiled down to the gist."),
            fontSize = 13.sp, color = Handy.palette.textSecondary)
        com.handytools.app.tools.lens.LensContent()
    }
}

@Composable
private fun DescribePanel() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var latest by remember { mutableStateOf<Bitmap?>(null) }
    var description by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var continuous by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf<SeeLogic.Perception?>(null) }
    var ai by remember { mutableStateOf(false) }
    var rate by remember { mutableFloatStateOf(ctx.getSharedPreferences("seeread", 0).getFloat("rate", 1f)) }
    val speaker = remember { Speaker(ctx).also { it.rate = rate } }
    var loop by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(Unit) { onDispose { loop?.cancel(); speaker.shutdown() } }
    LaunchedEffect(Unit) { ai = runCatching { OnDeviceAI.isAvailable() }.getOrDefault(false) }
    val (granted, _) = rememberFrames { latest = it }

    suspend fun describe(img: Bitmap, speak: Boolean, onlyIfChanged: Boolean = false) {
        busy = true
        val p = withContext(Dispatchers.Default) { perceive(img) }
        if (onlyIfChanged && last?.same(p) == true) { busy = false; return }
        last = p
        val base = SeeLogic.compose(p)
        val text = if (ai) runCatching { OnDeviceAI.ask(SeeLogic.INSTRUCTIONS, SeeLogic.facts(p)) }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: base else base
        description = text; busy = false
        if (speak) speaker.say(text)
    }
    val picker = com.handytools.app.tools.rememberLinePhotos(busy = { busy }) { u: Uri? ->
        if (u != null) scope.launch { withContext(Dispatchers.IO) { SafeBitmap.decode(ctx, u, 1280) }?.let { describe(it, true) } }
    }

    Box(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black)
        .semantics { contentDescription = t("Camera view. Double tap to describe.") }
        .clickable { latest?.let { b -> scope.launch { describe(b, true) } } }) {
        latest?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (!granted) Text(t("Camera access is off. Turn it on in Settings, or pick a photo with the photo button below."), Modifier.align(Alignment.Center).padding(16.dp), color = Color.White)
        com.handytools.app.ui.ChipFlow(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HChip(if (continuous) "Stop narrating" else "Narrate continuously", continuous) {
                continuous = !continuous
                loop?.cancel()
                if (continuous) loop = scope.launch {
                    while (isActive) { latest?.let { if (!speaker.speaking) describe(it, true, onlyIfChanged = true) }; delay(3000) }
                }
            }
            HChip("Photo", false) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
    }
    HPrimaryButton(if (busy) "Looking…" else "Describe what's in front of me", Modifier.testTag("seeread-describe"), enabled = !busy && latest != null) {
        latest?.let { b -> scope.launch { describe(b, true) } }
    }
    if (description.isNotEmpty()) HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(description, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.testTag("seeread-description"))
            com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HChip("Repeat", false) { speaker.say(description) }
                HChip("Read the text", false) {
                    val b = latest ?: return@HChip
                    scope.launch {
                        val r = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                        val s = runCatching { com.handytools.app.tools.ReadingOrder.of(r.process(InputImage.fromBitmap(b, 0)).await()) }.getOrDefault("").trim(); r.close()
                        if (s.isEmpty()) speaker.say(t("I don't see any text.")) else { description = s; speaker.say(s) }
                    }
                }
                if (speaker.speaking) HChip("Stop", false) { speaker.stop() }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("🐢"); com.handytools.app.ui.HSlider(rate, { rate = it; speaker.rate = it; ctx.getSharedPreferences("seeread", 0).edit().putFloat("rate", it).apply() }, Modifier.weight(1f), valueRange = 0.6f..1.6f); Text("🐇")
    }
    Text(t(if (ai) "Uses the camera and the phone's on-device AI; nothing leaves the phone. Descriptions are best-effort — not a mobility or safety aid."
        else "Runs on the phone's vision engine; with on-device AI the sentences get more natural. Best-effort — not a mobility or safety aid."), fontSize = 12.sp, color = Handy.palette.textSecondary)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MagnifyPanel() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var look by remember { mutableStateOf(SeeLogic.Look.NATURAL) }
    var sharpen by remember { mutableStateOf(true) }
    var bright by remember { mutableFloatStateOf(0f) }
    var zoom by remember { mutableFloatStateOf(2f) }
    var frozen by remember { mutableStateOf<Bitmap?>(null) }
    var frozenZoom by remember { mutableFloatStateOf(1f) }
    var shown by remember { mutableStateOf<Bitmap?>(null) }
    var torch by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var raw by remember { mutableStateOf<Bitmap?>(null) }
    // The styling of each frame happens on the camera's own thread.
    val settings = remember { arrayOf<Any>(SeeLogic.Look.NATURAL, true, 0f) }
    settings[0] = look; settings[1] = sharpen; settings[2] = bright

    fun style(b: Bitmap, crop: Float): Bitmap {
        val c = SeeLogic.crop(b.width, b.height, crop)
        val src = if (crop > 1.001f) Bitmap.createBitmap(b, c[0], c[1], c[2], c[3]) else b
        val w = src.width; val h = src.height
        val px = IntArray(w * h); src.getPixels(px, 0, w, 0, 0, w, h)
        if (settings[1] as Boolean) SeeLogic.sharpen(px, w, h)
        SeeLogic.Styler(settings[0] as SeeLogic.Look, settings[2] as Float).apply(px)
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
    val (granted, camera) = rememberFrames { b -> raw = b; if (frozen == null) { val st = style(b, 1f); if (frozen == null) shown = st } }
    // A frozen frame is re-styled when a look, the sharpening, the brightness or its zoom change.
    LaunchedEffect(frozen, frozenZoom, look, sharpen, bright) {
        val f = frozen ?: return@LaunchedEffect
        shown = withContext(Dispatchers.Default) { style(f, frozenZoom) }
    }
    LaunchedEffect(zoom, granted) {
        delay(300)
        camera()?.let { c -> val max = c.cameraInfo.zoomState.value?.maxZoomRatio ?: 4f; c.cameraControl.setZoomRatio(zoom.coerceIn(1f, max)) }
    }

    Box(Modifier.fillMaxWidth().height(400.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black)) {
        shown?.let { Image(it.asImageBitmap(), t("Magnified view"), Modifier.fillMaxSize().testTag("seeread-magnified"), contentScale = ContentScale.Crop) }
        if (!granted) Text(t("The magnifier needs the camera. Turn it on, then come back."), Modifier.align(Alignment.Center).padding(16.dp), color = Color.White)
        if (frozen != null) Text(t("Frozen · zoom in with the slider"), Modifier.align(Alignment.TopStart).padding(12.dp)
            .background(Color(0xAA000000), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp), color = Color.White, fontSize = 12.sp)
        com.handytools.app.ui.ChipFlow(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            HChip(if (torch) "Light off" else "Light", torch) { torch = !torch; camera()?.cameraControl?.enableTorch(torch) }
            HChip("Save", false) {
                val b = shown ?: return@HChip
                scope.launch {
                    val bytes = withContext(Dispatchers.Default) { ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray() }
                    val ok = MediaEngine.saveToGallery(ctx, "Magnifier.jpg", "image/jpeg", MediaEngine.Kind.IMAGE, bytes = bytes) != null
                    note = if (ok) "Saved to Photos." else "Couldn't save the frame."
                }
            }
        }
    }
    HPrimaryButton(if (frozen != null) "Live" else "Freeze", Modifier.testTag("seeread-freeze"), enabled = frozen != null || raw != null) {
        if (frozen != null) { frozen = null; frozenZoom = 1f } else raw?.let { frozen = it }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("🔍", fontSize = 14.sp)
        if (frozen != null) com.handytools.app.ui.HSlider(frozenZoom, { frozenZoom = it }, Modifier.weight(1f), valueRange = 1f..6f)
        else com.handytools.app.ui.HSlider(zoom, { zoom = it }, Modifier.weight(1f), valueRange = 1f..12f)
        Text(String.format(Locale.US, "%.1f×", if (frozen != null) zoom * frozenZoom else zoom), fontSize = 12.sp, color = Handy.palette.textSecondary)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SeeLogic.Look.entries.forEach { l -> HChip(l.title, look == l) { look = l } }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(t("Sharpen text"), color = MaterialTheme.colorScheme.onSurface)
        Switch(sharpen, { sharpen = it })
        Text("☀︎", fontSize = 12.sp, color = Handy.palette.textSecondary)
        com.handytools.app.ui.HSlider(bright, { bright = it }, Modifier.weight(1f), valueRange = -0.3f..0.4f)
        Text("☀", fontSize = 16.sp, color = Handy.palette.textSecondary)
    }
    note?.let { Text("✓ " + t(it), fontSize = 12.sp, color = HandyColors.Accent) }
    Text(t("Tip: freeze first, then zoom — no shaky hands. Yellow-on-black and inverted are the looks low-vision readers find easiest."), fontSize = 12.sp, color = Handy.palette.textSecondary)
}
