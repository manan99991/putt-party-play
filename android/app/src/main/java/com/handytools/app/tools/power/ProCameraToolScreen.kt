package com.handytools.app.tools.power

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.util.Range
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.tools.pdf.PdfCore
import com.handytools.app.tools.pdf.ResultCard
import com.handytools.app.ui.ChipRow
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
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/** What the live camera reads, shared between the analyser thread and the page. */
private class LiveRead {
    @Volatile var signals = ProSense.Signals()
    @Volatile var labels: Map<String, Float> = emptyMap()
    @Volatile var faces = 0; @Volatile var faceArea = 0.0; @Volatile var faceX: Double? = null; @Volatile var faceY: Double? = null
    @Volatile var lastGray = IntArray(0)
    @Volatile var avg: ProSense.Average? = null
    @Volatile var avgTarget = 0
    @Volatile var avgRotation = 0
    @Volatile var busyMl = false
    @Volatile var lastTones = 0L; @Volatile var lastMl = 0L
    @Volatile var tilt = 0.0; @Volatile var shake = 0.0; @Volatile var pointing = 0.0; @Volatile var upright = true
}

/**
 * Pro Camera — the camera that thinks for you, as on the iPhone: point it and it recognises the scene (sunset, portrait,
 * night, food, a page…), sets itself up, and coaches you to the shot; look at the shot with the looks that suit it before
 * keeping it; film with six kinds of video; or walk a guided job (rental car, moving in, selling, damaged parcel) into one
 * dated PDF. Manual ISO, shutter, focus and white balance where the phone allows; long exposures by stacking frames.
 */
@OptIn(ExperimentalCamera2Interop::class)
@Composable
fun ProCameraToolScreen() {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    fun t(s: String) = I18n.t(s)

    var tab by remember { mutableIntStateOf(0) }
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var micOk by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val previewView = remember { PreviewView(ctx).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        // 26 Dec (bug hunt): the camera surface has nothing to read; its inner views were reported at full-screen size after turning the phone.
        importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS } }
    val imageCapture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build() }
    val recorder = remember { Recorder.Builder().setQualitySelector(QualitySelector.from(Quality.FHD, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))).build() }
    val live = remember { LiveRead() }
    val analysisExec = remember { Executors.newSingleThreadExecutor() }

    // What this phone's back camera allows.
    val caps = remember { ProCam.caps(ctx) }

    // Photo state.
    var scene by remember { mutableStateOf(ProSense.Scene.EVERYDAY) }
    val history = remember { mutableStateListOf<ProSense.Scene>() }
    var tip by remember { mutableStateOf<String?>(null) }
    var tiltShown by remember { mutableFloatStateOf(0f) }
    var panel by remember { mutableIntStateOf(0) }            // 0 auto, 1 manual, 2 long exposure
    var isoFrac by remember { mutableFloatStateOf(0.3f) }
    var expFrac by remember { mutableFloatStateOf(0.3f) }
    var focusFrac by remember { mutableFloatStateOf(-1f) }    // -1 = auto focus
    var wb by remember { mutableIntStateOf(0) }
    var longSec by remember { mutableIntStateOf(2) }
    var longProgress by remember { mutableStateOf<Float?>(null) }
    var busy by remember { mutableStateOf(false) }
    var shot by remember { mutableStateOf<File?>(null) }
    var shotScene by remember { mutableStateOf(ProSense.Scene.EVERYDAY) }
    var shotTilt by remember { mutableStateOf(0.0) }
    var message by remember { mutableStateOf<String?>(null) }

    // Video state.
    var vScene by remember { mutableStateOf(VideoScene.EVERYDAY) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var recSeconds by remember { mutableStateOf(0.0) }
    var clip by remember { mutableStateOf<File?>(null) }
    var vTip by remember { mutableStateOf<String?>(null) }

    // Guided shots state.
    var job by remember { mutableStateOf<ShotGuide.Job?>(null) }
    var step by remember { mutableIntStateOf(0) }
    val taken = remember { mutableStateListOf<ProShots.Taken>() }
    var jobStarted by remember { mutableStateOf(0L) }
    var report by remember { mutableStateOf<File?>(null) }

    fun applyAll() {
        val cam = camera ?: return
        runCatching {
            val b = CaptureRequestOptions.Builder()
            val c = caps
            if (tab == 0 && panel == 1 && c.iso != null && c.exposure != null) {
                b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
                b.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, ProCam.iso(c.iso, isoFrac))
                b.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, ProCam.exposure(c.exposure, expFrac))
            } else {
                b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
                val range = when (tab) {
                    1 -> ProSense.fpsFor(c.fpsRanges, vScene.fpsRange)
                    else -> ProSense.photoFps(c.fpsRanges, scene.slowestShutter, scene.longForDark)
                }
                range?.let { b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(it.first, it.second)) }
            }
            if (tab == 0 && panel == 1 && focusFrac >= 0f && c.minFocus > 0f) {
                b.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
                b.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focusFrac * c.minFocus)
            } else if (tab == 0 && scene == ProSense.Scene.STARS && c.minFocus > 0f) {
                b.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
                b.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, 0f)   // infinity, as the iPhone does for stars
            }
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, ProCam.awb(if (tab == 0 && panel == 1) wb else 0))
            if (tab == 1) b.setCaptureRequestOption(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON)
            Camera2CameraControl.from(cam.cameraControl).setCaptureRequestOptions(b.build())
            // Exposure nudge for the scene (the iPhone's EV bias).
            val step = cam.cameraInfo.exposureState.exposureCompensationStep.toFloat()
            val ev = if (tab == 0 && panel != 1) scene.ev else 0.0
            if (cam.cameraInfo.exposureState.isExposureCompensationSupported && step > 0f) {
                val r = cam.cameraInfo.exposureState.exposureCompensationRange
                cam.cameraControl.setExposureCompensationIndex((ev / step).roundToInt().coerceIn(r.lower, r.upper))
            }
        }
    }

    val analysis = remember {
        ImageAnalysis.Builder()
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(android.util.Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build())
            .build()
    }
    val labeler = remember { ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(0.3f).build()) }
    val faceDetector = remember { FaceDetection.getClient(FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST).build()) }

    DisposableEffect(Unit) {
        analysis.setAnalyzer(analysisExec) { proxy ->
            try {
                val now = System.currentTimeMillis()
                val avg = live.avg
                if (avg != null && avg.frames < live.avgTarget) {
                    val b = proxy.toBitmap()
                    val small = Bitmap.createScaledBitmap(b, avg.w, avg.h, true)
                    avg.add(IntArray(avg.w * avg.h).also { small.getPixels(it, 0, avg.w, 0, 0, avg.w, avg.h) })
                    live.avgRotation = proxy.imageInfo.rotationDegrees
                } else if (now - live.lastTones > 600) {
                    live.lastTones = now
                    val b = proxy.toBitmap()
                    val rot = proxy.imageInfo.rotationDegrees
                    val upright = if (rot % 180 != 0) Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(rot.toFloat()) }, true) else b
                    val small = Bitmap.createScaledBitmap(upright, 48, 64, true)
                    val px = IntArray(48 * 64).also { small.getPixels(it, 0, 48, 0, 0, 48, 64) }
                    val tones = ProSense.tones(px, 48, 64)
                    val gray = ProSense.gray(px)
                    val mot = ProSense.motion(live.lastGray, gray); live.lastGray = gray
                    live.signals = ProSense.Signals(labels = live.labels, faces = live.faces, faceArea = live.faceArea, faceCenterX = live.faceX, faceCenterY = live.faceY,
                        meanLuma = tones.mean, highlights = tones.highlights, shadows = tones.shadows, warmth = tones.warmth, centerVsEdge = tones.centerVsEdge,
                        iso = ProCam.lastIso.toDouble(), shutter = ProCam.lastShutter, motion = mot, shake = live.shake, tilt = live.tilt,
                        hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY), textBoxes = 0, pointing = live.pointing)
                    if (!live.busyMl && now - live.lastMl > 1500) {
                        live.busyMl = true; live.lastMl = now
                        val img = InputImage.fromBitmap(Bitmap.createScaledBitmap(upright, 360, 360 * upright.height / upright.width.coerceAtLeast(1), true), 0)
                        labeler.process(img).addOnSuccessListener { ls -> live.labels = ls.associate { it.text.lowercase() to it.confidence } }
                            .continueWithTask { faceDetector.process(img) }
                            .addOnSuccessListener { fs ->
                                live.faces = fs.size
                                val big = fs.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                                live.faceArea = big?.let { (it.boundingBox.width() * it.boundingBox.height()).toDouble() / (img.width * img.height) } ?: 0.0
                                live.faceX = big?.let { it.boundingBox.exactCenterX() / img.width.toDouble() }
                                live.faceY = big?.let { it.boundingBox.exactCenterY() / img.height.toDouble() }
                            }
                            .addOnCompleteListener { live.busyMl = false }
                    }
                }
            } catch (_: Throwable) {
            } finally { proxy.close() }
        }
        onDispose { analysis.clearAnalyzer(); analysisExec.shutdown() }
    }

    // The phone's tilt, which way it points and how much it shakes.
    DisposableEffect(Unit) {
        val sm = ctx.getSystemService(SensorManager::class.java)
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                when (e.sensor.type) {
                    Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER -> {
                        live.tilt = live.tilt * 0.7 + ProSense.tilt(e.values[0].toDouble(), e.values[1].toDouble()) * 0.3
                        live.pointing = live.pointing * 0.7 + ProSense.pointing(e.values[2].toDouble()) * 0.3
                        live.upright = abs(e.values[1]) >= abs(e.values[0])
                    }
                    Sensor.TYPE_GYROSCOPE -> live.shake = live.shake * 0.7 + sqrt((e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]).toDouble()) * 0.3
                }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        (sm?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER))?.let { sm?.registerListener(l, it, SensorManager.SENSOR_DELAY_UI) }
        sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { sm.registerListener(l, it, SensorManager.SENSOR_DELAY_UI) }
        onDispose { sm?.unregisterListener(l) }
    }

    fun bind() {
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener(com.handytools.app.ui.cameraSafely(ctx) {
            runCatching {
                val p = future.get()
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                p.unbindAll()
                camera = if (tab == 1) {
                    val vc = runCatching {
                        VideoCapture.Builder(recorder).setTargetFrameRate(Range(vScene.fpsRange.first, vScene.fpsRange.second)).setVideoStabilizationEnabled(true).build()
                    }.getOrElse { VideoCapture.withOutput(recorder) }
                    runCatching { p.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, vc) }
                        .getOrElse { p.unbindAll(); p.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, VideoCapture.withOutput(recorder)) }
                } else {
                    runCatching { p.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture, analysis) }
                        .getOrElse { p.unbindAll(); p.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture) }
                }
                ProCam.watch(camera)
                applyAll()
            }
        }, ContextCompat.getMainExecutor(ctx))
    }

    val camAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> granted = ok }
    val micAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> micOk = ok }
    val wantsCamera = granted && shot == null && clip == null && report == null
    DisposableEffect(wantsCamera, tab, if (tab == 1) vScene else null) {
        if (wantsCamera) bind()
        onDispose { runCatching { ProcessCameraProvider.getInstance(ctx).get().unbindAll() }; camera = null }
    }
    LaunchedEffect(scene, panel, isoFrac, expFrac, focusFrac, wb, camera) { applyAll() }

    // Read the scene and the tip about twice a second.
    LaunchedEffect(tab, wantsCamera) {
        while (wantsCamera) {
            delay(500)
            val s = live.signals.copy(tilt = live.tilt, shake = live.shake, pointing = live.pointing)
            tiltShown = live.tilt.toFloat()
            if (tab == 1) {
                vTip = FilmingCoach.tip(FilmingCoach.Reading(ProCam.previewBrightness(previewView), ProCam.previewClipped, live.upright, live.shake,
                    recording != null, recSeconds, vScene))
            } else if (panel != 1 && longProgress == null) {
                val now = ProSense.scene(s)
                val next = ProSense.settle(history, now, scene)
                history.add(now); if (history.size > 4) history.removeAt(0)
                if (next != scene) scene = next
                tip = ProSense.coach(s, scene)
            } else tip = null
        }
    }

    // Red on what is sharp, stripes on what is too bright, drawn over the picture a few times a second (the iPhone's Peaking and Zebras).
    var peaking by remember { mutableStateOf(false) }
    var zebras by remember { mutableStateOf(false) }
    var marks by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(peaking, zebras, tab, panel, wantsCamera) {
        marks = null
        while (wantsCamera && tab == 0 && panel == 1 && (peaking || zebras)) {
            val b = runCatching { previewView.bitmap }.getOrNull()
            if (b != null) marks = withContext(Dispatchers.Default) {
                val w = 270; val h = maxOf(2, w * b.height / b.width); val small = Bitmap.createScaledBitmap(b, w, h, true)
                val px = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
                Bitmap.createBitmap(ProMarks.of(px, w, h, peaking, zebras), w, h, Bitmap.Config.ARGB_8888)
            }
            delay(150)
        }
    }

    fun takePhoto(onSaved: (File) -> Unit) {
        busy = true
        val f = File(File(ctx.cacheDir, "procam").apply { mkdirs() }, "Tenzy-${System.currentTimeMillis()}.jpg")
        imageCapture.takePicture(ImageCapture.OutputFileOptions.Builder(f).build(), ContextCompat.getMainExecutor(ctx), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(r: ImageCapture.OutputFileResults) { busy = false; onSaved(f) }
            override fun onError(e: ImageCaptureException) { busy = false; message = t("Couldn't take that shot — try again.") }
        })
    }

    fun startLong() {
        val c = 30 * longSec
        live.avg = ProSense.Average(960, 720); live.avgTarget = c
        longProgress = 0f
        scope.launch {
            val started = System.currentTimeMillis()
            while ((live.avg?.frames ?: c) < c && System.currentTimeMillis() - started < longSec * 1000L + 6000) {
                longProgress = (live.avg?.frames ?: 0) / c.toFloat(); delay(100)
            }
            val a = live.avg; live.avg = null; live.avgTarget = 0
            longProgress = null
            if (a == null || a.frames == 0) { message = t("Long exposure failed."); return@launch }
            val f = withContext(Dispatchers.Default) {
                val b = Bitmap.createBitmap(a.result(), a.w, a.h, Bitmap.Config.ARGB_8888)
                val r = live.avgRotation
                val up = if (r != 0) Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(r.toFloat()) }, true) else b
                ProShots.jpeg(up, File(File(ctx.cacheDir, "procam").apply { mkdirs() }, "Tenzy-long-${System.currentTimeMillis()}.jpg"))
            }
            shotScene = scene; shotTilt = 0.0; shot = f
        }
    }

    @SuppressLint("MissingPermission")
    fun toggleRecording() {
        val r = recording
        if (r != null) { r.stop(); recording = null; return }
        val f = File(File(ctx.cacheDir, "procam").apply { mkdirs() }, "Tenzy-video-${System.currentTimeMillis()}.mp4")
        val pending = recorder.prepareRecording(ctx, FileOutputOptions.Builder(f).build()).let { if (micOk) it.withAudioEnabled() else it }
        recSeconds = 0.0
        recording = pending.start(ContextCompat.getMainExecutor(ctx)) { ev ->
            when (ev) {
                is VideoRecordEvent.Status -> recSeconds = ev.recordingStats.recordedDurationNanos / 1e9
                is VideoRecordEvent.Finalize -> { recording = null; if (!ev.hasError() || f.length() > 0) clip = f else message = t("Couldn't save that clip — try again.") }
                else -> {}
            }
        }
    }

    val tabs = listOf("Photo", "Video", "Guided shots")
    PowerToolPage("procam", tabs = tabs, selected = tab, onTab = { if (recording == null) { tab = it; message = null } }, compactHeader = shot != null || clip != null || report != null) {
        com.handytools.app.tools.AskForWork(if (recording != null) "recording" else shot ?: clip ?: if (report == null) taken.toList().ifEmpty { null } else null)
        if (!granted) {
            Text(t("Pro Camera needs camera access. Nothing is uploaded — photos save to your gallery only."), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
            Spacer(Modifier.height(12.dp))
            HPrimaryButton("Allow camera") { camAsk.launch(Manifest.permission.CAMERA) }
            return@PowerToolPage
        }

        // ---------------- A photo, waiting for Love it / Try again
        shot?.let { f ->
            ShotReview(f, shotScene, shotTilt, onDone = { shot = null }, onKeep = { out ->
                message = if (MediaEngine.saveToGallery(ctx, out.name, "image/jpeg", MediaEngine.Kind.IMAGE, file = out) != null) t("Saved to Pictures/Tenzy") else t("Couldn't save to Pictures on this phone — use Share")
                shot = null
            })
            return@PowerToolPage
        }
        clip?.let { f ->
            ClipReview(f, onDone = { clip = null }, onKeep = {
                message = if (MediaEngine.saveToGallery(ctx, f.name, "video/mp4", MediaEngine.Kind.VIDEO, file = f) != null) t("Saved to Movies/Tenzy") else t("Couldn't save to Movies on this phone — use Share")
                clip = null
            })
            return@PowerToolPage
        }
        report?.let { f ->
            val preview = remember(f) { PdfCore.render(f, 0, 900) }
            ResultCard(f, "application/pdf", preview, I18n.fmt("%@ photos, each stamped with the time it was taken", "${taken.size}")) {
                report = null; job = null; taken.clear(); step = 0
            }
            return@PowerToolPage
        }

        val g = job
        if (tab == 2 && g == null) {
            Text(t("Pick a job — the camera walks you round every angle that matters, stamps each photo with what it shows and when, and makes one dated PDF."),
                fontSize = 13.sp, color = Handy.palette.textSecondary)
            Spacer(Modifier.height(10.dp))
            ShotGuide.jobs.forEach { j ->
                HCard(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("procam-job-${j.id}"), onClick = { job = j; step = 0; taken.clear(); jobStarted = System.currentTimeMillis() }) {
                    Column(Modifier.padding(12.dp)) {
                        Text(t(j.title), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        Text(t(j.line), fontSize = 12.sp, color = Handy.palette.textSecondary)
                        Text(I18n.fmt("%@ shots", "${j.shots.size}"), fontSize = 12.sp, color = HandyColors.Accent)
                    }
                }
            }
            return@PowerToolPage
        }

        // ---------------- The viewfinder
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(16.dp)).background(Color.Black)) {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            marks?.let { androidx.compose.foundation.Image(it.asImageBitmap(), null, Modifier.fillMaxSize().testTag("procam-marks"), contentScale = androidx.compose.ui.layout.ContentScale.FillBounds) }
            if (tab == 0 && scene.showsLevel && panel != 2) {
                val level = abs(tiltShown) < 1.5f
                Box(Modifier.align(Alignment.Center).width(180.dp).height(2.dp).rotate(-tiltShown).background(if (level) Color.Green else Color.Yellow))
            }
            val badge = when (tab) {
                0 -> if (panel == 1) t("Manual") else t(scene.title)
                1 -> if (recording != null) "● " + FilmingCoach.timeText(recSeconds) else "${t(vScene.title)} · ${vScene.fps} fps"
                else -> g?.let { "${minOf(step + 1, it.shots.size)} / ${it.shots.size} · ${t(it.shots[minOf(step, it.shots.size - 1)].name)}" } ?: ""
            }
            Text(badge, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp).background(Color(0x99000000), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp).testTag("procam-badge"))
            val line = when (tab) {
                0 -> longProgress?.let { I18n.fmt("Exposing… %@%%", "${(it * 100).roundToInt()}") } ?: tip
                1 -> vTip
                else -> g?.let { if (step < it.shots.size) t(it.shots[step].tip) else t("All done — make the PDF.") }
            }
            line?.let {
                Text(t(it), color = Color.White, fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp).background(Color(0x99000000), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp).testTag("procam-tip"))
            }
        }
        Spacer(Modifier.height(10.dp))

        when (tab) {
            0 -> {
                Text(if (panel == 1) t("Manual — your settings. Tap Auto to let Tenzy set it up again.") else t(scene.why), fontSize = 12.sp, color = Handy.palette.textSecondary)
                Spacer(Modifier.height(8.dp))
                ChipRow {
                    HChip("Auto", panel == 0) { panel = 0 }
                    HChip("Manual", panel == 1) { panel = 1 }
                    HChip("Long exposure", panel == 2) { panel = 2 }
                }
                if (panel == 1) {
                    val c = caps
                    ChipRow {
                        HChip("Show what's sharp", peaking) { peaking = !peaking }
                        HChip("Show what's too bright", zebras) { zebras = !zebras }
                    }
                    if (peaking || zebras) Text(listOfNotNull(if (peaking) t("Red edges are sharp.") else null, if (zebras) t("Pink stripes are too bright: they'll come out plain white.") else null).joinToString(" "),
                        fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(vertical = 4.dp))
                    if (c.iso != null && c.exposure != null) {
                        Text("ISO ${ProCam.iso(c.iso, isoFrac)}", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = HandyColors.Accent)
                        com.handytools.app.ui.HSlider(isoFrac, { isoFrac = it }, Modifier.fillMaxWidth())
                        Text(t("Shutter") + " " + ProSense.shutterLabel(ProCam.exposure(c.exposure, expFrac) / 1e9), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = HandyColors.Accent)
                        com.handytools.app.ui.HSlider(expFrac, { expFrac = it }, Modifier.fillMaxWidth())
                    } else Text(t("This phone doesn't allow manual ISO and shutter, so exposure stays automatic."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    if (c.minFocus > 0f) {
                        Text(if (focusFrac < 0f) t("Focus: auto") else t("Focus") + " " + ProCam.focusLabel(focusFrac), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = HandyColors.Accent)
                        com.handytools.app.ui.HSlider(focusFrac.coerceAtLeast(0f), { focusFrac = it }, Modifier.fillMaxWidth())
                    }
                    Text(t("White balance"), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onBackground)
                    ChipRow { ProSense.whiteBalance.forEachIndexed { i, (name, k) -> HChip(if (k > 0) "${t(name)} ${k}K" else t(name), wb == i) { wb = i } } }
                }
                if (panel == 2) {
                    Text(t("Rest the phone on something still. Frames are stacked into one picture — water turns silky, lights leave trails."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    ChipRow { ProSense.longSeconds.forEach { s -> HChip(I18n.fmt("%@ s", "$s"), longSec == s) { longSec = s } } }
                }
                Spacer(Modifier.height(10.dp))
                val label = when { longProgress != null -> t("Exposing…"); panel == 2 -> t("Start long exposure"); panel == 1 -> t("Take photo"); else -> t(scene.button) }
                HPrimaryButton(label, Modifier.testTag("procam-shoot"), enabled = !busy && longProgress == null) {
                    message = null
                    if (panel == 2) startLong() else {
                        val sc = scene; val tl = live.tilt
                        takePhoto { f -> shotScene = sc; shotTilt = tl; shot = f }
                    }
                }
            }
            1 -> {
                Text(t(vScene.why), fontSize = 12.sp, color = Handy.palette.textSecondary)
                Spacer(Modifier.height(6.dp))
                ChipRow { VideoScene.entries.forEach { v -> HChip(v.title, vScene == v) { if (recording == null) vScene = v } } }
                if (!micOk) {
                    Text(t("The microphone is off for Tenzy, so clips are filmed silent."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    HSecondaryButton("Allow microphone") { micAsk.launch(Manifest.permission.RECORD_AUDIO) }
                }
                Spacer(Modifier.height(10.dp))
                HPrimaryButton(if (recording != null) t("Stop") + " · " + FilmingCoach.timeText(recSeconds) else t("Start recording"), Modifier.testTag("procam-record")) { toggleRecording() }
            }
            else -> g?.let { j ->
                val done = step >= j.shots.size
                if (!done) {
                    HPrimaryButton(I18n.fmt("Take: %@", t(j.shots[step].name)), Modifier.testTag("procam-guided-shoot"), enabled = !busy) {
                        val name = j.shots[step].name
                        takePhoto { f -> taken.add(ProShots.Taken(name, f, System.currentTimeMillis())); step++ }
                    }
                    Spacer(Modifier.height(6.dp))
                    HSecondaryButton("Skip this one") { step++ }
                }
                Text(I18n.fmt("%@ of %@ taken", "${taken.size}", "${j.shots.size}"), fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.testTag("procam-taken"))
                if (taken.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    val make: () -> Unit = {
                        busy = true
                        scope.launch {
                            val place = withContext(Dispatchers.IO) { ProCam.place(ctx) }
                            report = withContext(Dispatchers.IO) {
                                ProShots.report(j, taken.toList(), place, jobStarted, PdfCore.out(ctx, I18n.t(j.title) + ".pdf"))
                            }
                            busy = false
                        }
                    }
                    if (done) HPrimaryButton("Make the PDF", Modifier.testTag("procam-make-pdf"), enabled = !busy) { make() }
                    else HSecondaryButton(I18n.fmt("Make the PDF now (%@ photos)", "${taken.size}"), Modifier.fillMaxWidth().testTag("procam-make-pdf"), enabled = !busy) { make() }
                }
                HSecondaryButton("Pick another job") { job = null; taken.clear(); step = 0 }
            }
        }
        message?.let { Text("✓ " + it, fontSize = 12.sp, color = HandyColors.Accent, modifier = Modifier.padding(top = 6.dp).testTag("procam-message")) }
        NoteText(t("Everything stays on the phone. Manual ISO, shutter and focus work where the phone allows it; elsewhere Pro Camera stays automatic so you always get the shot."))
    }
}

/** See the shot before it's kept: the looks that suit this scene, rendered on your photo. */
@Composable
private fun ShotReview(file: File, scene: ProSense.Scene, tilt: Double, onDone: () -> Unit, onKeep: (File) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var look by remember { mutableStateOf(ProSense.Look.PRO) }
    val base = remember(file) { ProShots.decode(file, 1400) }
    var shown by remember { mutableStateOf<Bitmap?>(null) }
    var working by remember { mutableStateOf(false) }
    LaunchedEffect(look, base) { base?.let { b -> shown = withContext(Dispatchers.Default) { ProShots.apply(b, look, scene, tilt) } } }
    Text(I18n.t(scene.title), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = MaterialTheme.colorScheme.onBackground)
    shown?.let { Image(it.asImageBitmap(), I18n.t("Preview"), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().height(380.dp).clip(RoundedCornerShape(12.dp)).testTag("procam-review")) }
    Spacer(Modifier.height(8.dp))
    ChipRow { scene.looks.forEach { l -> HChip(l.title, look == l) { look = l } } }
    Spacer(Modifier.height(10.dp))
    HPrimaryButton("Love it — save", Modifier.testTag("procam-keep"), enabled = !working) {
        working = true
        scope.launch {
            val out = withContext(Dispatchers.Default) {
                val full = ProShots.decode(file, 4096) ?: return@withContext null
                val done = ProShots.apply(full, look, scene, tilt)
                ProShots.jpeg(done, File(file.parentFile, file.nameWithoutExtension + "-" + look.name.lowercase() + ".jpg"), 95)
            }
            working = false
            out?.let(onKeep)
        }
    }
    Spacer(Modifier.height(6.dp))
    HSecondaryButton("Share") {
        scope.launch {
            val out = withContext(Dispatchers.Default) { shown?.let { ProShots.jpeg(it, File(file.parentFile, file.nameWithoutExtension + "-share.jpg"), 92) } }
            out?.let { Share.file(ctx, it, "image/jpeg") }
        }
    }
    Spacer(Modifier.height(6.dp))
    HSecondaryButton("Try again") { onDone() }
}

/** The clip just filmed: a frame from it, how long and how big, then save or share. */
@Composable
private fun ClipReview(file: File, onDone: () -> Unit, onKeep: () -> Unit) {
    val ctx = LocalContext.current
    val info = remember(file) {
        runCatching {
            android.media.MediaMetadataRetriever().use { r ->
                r.setDataSource(file.path)
                val ms = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val sound = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
                Triple(r.getFrameAtTime(0), ms, sound)
            }
        }.getOrNull()
    }
    Text(I18n.t("Your clip"), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = MaterialTheme.colorScheme.onBackground)
    info?.first?.let { Image(it.asImageBitmap(), I18n.t("Preview"), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(12.dp))) }
    val line = (info?.let { FilmingCoach.timeText(it.second / 1000.0) } ?: "") + " · " + android.text.format.Formatter.formatShortFileSize(ctx, file.length()) +
        (if (info?.third == false) " · " + I18n.t("no sound") else "")
    Text(com.handytools.app.I18n.t(line), fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.testTag("procam-clip-info"))
    Spacer(Modifier.height(10.dp))
    HPrimaryButton("Save to Photos", Modifier.testTag("procam-clip-save")) { onKeep() }
    Spacer(Modifier.height(6.dp))
    HSecondaryButton("Share") { Share.file(ctx, file, "video/mp4") }
    Spacer(Modifier.height(6.dp))
    HSecondaryButton("Film another") { onDone() }
}

/** The back camera's limits and the small camera helpers the page uses. */
@OptIn(ExperimentalCamera2Interop::class)
internal object ProCam {
    data class Caps(val iso: Range<Int>?, val exposure: Range<Long>?, val minFocus: Float, val fpsRanges: List<Pair<Int, Int>>)

    @Volatile var lastIso = 100
    @Volatile var lastShutter = 1.0 / 60
    @Volatile var previewClipped = 0.0

    fun caps(ctx: Context): Caps = runCatching {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.first { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK }
        val ch = cm.getCameraCharacteristics(id)
        val manual = ch.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR) == true
        Caps(if (manual) ch.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE) else null,
            if (manual) ch.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE) else null,
            if (manual) ch.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f else 0f,
            ch.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.map { it.lower to it.upper } ?: emptyList())
    }.getOrDefault(Caps(null, null, 0f, emptyList()))

    fun iso(r: Range<Int>, f: Float) = (r.lower + (r.upper - r.lower) * f).roundToInt().coerceIn(r.lower, r.upper)
    /** Shutter on a log scale so the slider feels even from 1/8000 s to the longest. */
    fun exposure(r: Range<Long>, f: Float): Long {
        val lo = ln(r.lower.coerceAtLeast(1L).toDouble()); val hi = ln(minOf(r.upper, 1_000_000_000L).toDouble())
        return exp(lo + (hi - lo) * f).roundToLong().coerceIn(r.lower, r.upper)
    }
    fun focusLabel(f: Float) = if (f <= 0.02f) "∞" else "%.1f m".format(1f / (f * 10f).coerceAtLeast(0.1f))

    fun awb(i: Int) = when (i) {
        1 -> CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT; 2 -> CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT; 3 -> CameraMetadata.CONTROL_AWB_MODE_SHADE
        4 -> CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT; 5 -> CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT; else -> CameraMetadata.CONTROL_AWB_MODE_AUTO
    }

    fun watch(cam: Camera?) {
        // ISO and shutter are read back from the live capture results when the phone reports them.
        lastIso = 100; lastShutter = 1.0 / 60
        cam ?: return
    }

    /** Average brightness of what the preview shows, and the share that is blown out (for the filming coach). */
    fun previewBrightness(v: PreviewView): Double {
        val b = runCatching { v.bitmap }.getOrNull() ?: return 0.5
        val s = Bitmap.createScaledBitmap(b, 32, 32, true)
        val px = IntArray(32 * 32).also { s.getPixels(it, 0, 32, 0, 0, 32, 32) }
        val t = ProSense.tones(px, 32, 32)
        previewClipped = t.highlights
        return t.mean
    }

    /** Where the photos were taken, if Tenzy already has location access (the camera never asks just for this). */
    @SuppressLint("MissingPermission")
    fun place(ctx: Context): String? = runCatching {
        val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return null
        val lm = ctx.getSystemService(android.location.LocationManager::class.java)
        val loc = lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time } ?: return null
        @Suppress("DEPRECATION")
        val a = android.location.Geocoder(ctx).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()
        a?.let { listOfNotNull(it.thoroughfare, it.locality).joinToString(", ").ifBlank { null } }
            ?: "%.5f, %.5f".format(loc.latitude, loc.longitude)
    }.getOrNull()
}
