package com.handytools.app.tools.power

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.os.Build
import android.provider.MediaStore
import android.util.Range
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.handytools.app.ui.ChipRow
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import kotlin.math.ln
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Pro Camera — manual control of the sensor when the phone supports it: ISO and shutter speed, with a
 * clean live preview, falling back to full auto on devices (or in situations) that don't allow manual
 * sensor control. Photos save to Pictures/Tenzy. Everything stays on the phone.
 */
@OptIn(ExperimentalCamera2Interop::class)
@Composable
fun ProCameraToolScreen() {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current

    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    val previewView = remember { PreviewView(ctx) }
    val imageCapture = remember { ImageCapture.Builder().build() }

    // Device manual ranges (null = no manual sensor support).
    val ranges = remember {
        try {
            val cm = ctx.getSystemService(CameraManager::class.java)
            val backId = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK }
            val chars = backId?.let { cm.getCameraCharacteristics(it) }
            val caps = chars?.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            val manual = caps?.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR) == true
            if (!manual) null else {
                val iso = chars?.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
                val exp = chars?.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                if (iso != null && exp != null) iso to exp else null
            }
        } catch (_: Throwable) { null }
    }
    @Suppress("UNCHECKED_CAST")
    val isoRange = ranges?.first as? Range<Int>
    @Suppress("UNCHECKED_CAST")
    val expRange = ranges?.second as? Range<Long>

    var manual by remember { mutableStateOf(false) }
    var isoFrac by remember { mutableFloatStateOf(0.3f) }
    var expFrac by remember { mutableFloatStateOf(0.3f) }

    // After the shutter: the shot waits here with its Pro version, so you see exactly what you'll keep before it saves.
    val scope = rememberCoroutineScope()
    var shotOriginal by remember { mutableStateOf<Bitmap?>(null) }
    var shotPro by remember { mutableStateOf<Bitmap?>(null) }
    var showPro by remember { mutableStateOf(true) }
    var working by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }

    fun isoValue(): Int = isoRange?.let { (it.lower + (it.upper - it.lower) * isoFrac).roundToInt().coerceIn(it.lower, it.upper) } ?: 0
    // Exposure maps on a log scale so the slider feels even across 1/10000s .. 1s.
    fun expNanos(): Long = expRange?.let {
        val lo = ln(it.lower.coerceAtLeast(1L).toDouble()); val hi = ln(it.upper.toDouble())
        exp(lo + (hi - lo) * expFrac).roundToLong().coerceIn(it.lower, it.upper)
    } ?: 0L

    fun applyManual() {
        val cam = camera ?: return
        try {
            val c2 = Camera2CameraControl.from(cam.cameraControl)
            val b = CaptureRequestOptions.Builder()
            if (manual && isoRange != null && expRange != null) {
                b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
                b.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, isoValue())
                b.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, expNanos())
            } else {
                b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
            }
            c2.setCaptureRequestOptions(b.build())
        } catch (_: Throwable) {}
    }

    fun bind() {
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            try {
                val p = future.get(); provider = p
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                p.unbindAll()
                camera = p.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)
                applyManual()
            } catch (_: Throwable) {}
        }, ContextCompat.getMainExecutor(ctx))
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> granted = ok; if (ok) bind() }
    DisposableEffect(granted) {
        if (granted) bind()
        onDispose { try { provider?.unbindAll() } catch (_: Throwable) {} }
    }

    // Take the shot into memory, make the Pro version (the brain: exposure, contrast, colour, denoise, sharpen), and
    // hand both back so the person sees exactly what they'll keep before anything saves. A failed shot never saves.
    fun capture() {
        if (working) return
        working = true; saved = false
        imageCapture.takePicture(ContextCompat.getMainExecutor(ctx), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val rotation = image.imageInfo.rotationDegrees
                val raw = try { image.toBitmap() } catch (_: Throwable) { null }
                image.close()
                val upright = raw?.let { uprightCapped(it, rotation) }
                if (upright == null) { working = false; Toast.makeText(ctx, com.handytools.app.I18n.t("Couldn't save that shot."), Toast.LENGTH_SHORT).show(); return }
                scope.launch {
                    val pro = withContext(Dispatchers.Default) { brainEnhance(upright) }
                    shotOriginal = upright; shotPro = pro; showPro = true; working = false
                }
            }
            override fun onError(exc: ImageCaptureException) {
                working = false; Toast.makeText(ctx, com.handytools.app.I18n.t("Couldn't save that shot."), Toast.LENGTH_SHORT).show()
            }
        })
    }

    fun saveShot(bmp: Bitmap) {
        scope.launch {
            val ok = withContext(Dispatchers.Default) { saveToGallery(ctx, bmp) }
            saved = ok
            Toast.makeText(ctx, com.handytools.app.I18n.t(if (ok) "Saved to Pictures/Tenzy" else "Couldn't save that shot."), Toast.LENGTH_SHORT).show()
        }
    }

    PowerToolPage("procam") {
        if (!granted) {
            Text(com.handytools.app.I18n.t("Pro Camera needs camera access. Nothing is uploaded — photos save to your gallery only."), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
            Spacer(Modifier.height(12.dp))
            HPrimaryButton("Allow camera") { permLauncher.launch(Manifest.permission.CAMERA) }
        } else if (shotPro != null) {
            val shown = (if (showPro) shotPro else shotOriginal) ?: shotPro!!
            Text(com.handytools.app.I18n.t("Do you like it?"), style = MaterialTheme.typography.titleMedium, color = Handy.palette.textPrimary)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(16.dp))) {
                Image(shown.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(10.dp))
            ChipRow {
                HChip("Pro", showPro) { showPro = true }
                HChip("As shot", !showPro) { showPro = false }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HPrimaryButton(if (saved) "Saved" else "Save to gallery", Modifier.weight(1f), enabled = !saved) { saveShot(shown) }
                HChip("Retake", false) { shotPro = null; shotOriginal = null; saved = false }
            }
            NoteText(com.handytools.app.I18n.t("Pro is the brain's best version of your shot — brighter, cleaner and sharper. As shot is the untouched photo. Nothing saves until you tap Save."))
        } else {
            Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(16.dp))) {
                AndroidView(factory = { previewView }, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(12.dp))
            if (isoRange != null && expRange != null) {
                ChipRow {
                    HChip("Auto", !manual) { manual = false; applyManual() }
                    HChip("Manual", manual) { manual = true; applyManual() }
                }
                if (manual) {
                    Spacer(Modifier.height(10.dp))
                    Text("ISO ${isoValue()}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = HandyColors.Accent)
                    Slider(value = isoFrac, onValueChange = { isoFrac = it; applyManual() }, modifier = Modifier.fillMaxWidth())
                    val sec = expNanos() / 1e9
                    val label = if (sec >= 1) "%.1f s".format(sec) else "1/${(1 / sec).roundToInt()} s"
                    Text("Shutter $label", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = HandyColors.Accent)
                    Slider(value = expFrac, onValueChange = { expFrac = it; applyManual() }, modifier = Modifier.fillMaxWidth())
                }
            } else {
                Text(com.handytools.app.I18n.t("This phone doesn't expose manual sensor control, so Pro Camera runs in auto."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HPrimaryButton(if (working) "Working…" else "Capture", Modifier.fillMaxWidth(), enabled = !working) { capture() }
            }
        }
        NoteText(com.handytools.app.I18n.t("Manual ISO and shutter work on phones that allow it (most mid-range and up); elsewhere it falls back to auto so you always get a shot. Photos save to Pictures/Tenzy — nothing leaves the phone."))
    }
}

/// Turn the captured frame upright and cap its long edge so the brain runs fast on any phone (a share-ready photo
/// doesn't need the full sensor resolution, and the pure enhancement is linear in pixels).
private fun uprightCapped(src: Bitmap, rotationDegrees: Int, maxEdge: Int = 2048): Bitmap {
    val m = Matrix()
    if (rotationDegrees != 0) m.postRotate(rotationDegrees.toFloat())
    val longest = maxOf(src.width, src.height)
    if (longest > maxEdge) { val s = maxEdge.toFloat() / longest; m.postScale(s, s) }
    return if (m.isIdentity) src else Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
}

/// Run the photo brain over a bitmap: read it, decide the scene-aware fix, apply it. Returns a new bitmap.
private fun brainEnhance(src: Bitmap): Bitmap {
    val w = src.width; val h = src.height
    val px = IntArray(w * h)
    src.getPixels(px, 0, w, 0, 0, w, h)
    val out = PhotoBrain.enhance(px, w, h, null)
    val dst = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    dst.setPixels(out, 0, w, 0, 0, w, h)
    return dst
}

/// Write a bitmap to Pictures/Tenzy as a JPEG. Nothing leaves the phone.
private fun saveToGallery(ctx: Context, bmp: Bitmap): Boolean = try {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "Tenzy-${System.currentTimeMillis()}.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Tenzy")
    }
    val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
    uri != null && (ctx.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) } == true)
} catch (_: Throwable) { false }
