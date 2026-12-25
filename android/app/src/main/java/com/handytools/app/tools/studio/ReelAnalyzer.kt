package com.handytools.app.tools.studio

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Reads the clips for the reel (the iPhone's ReelAnalyzer): about four looks a second at each clip — how sharp, bright
 * and lively it is, the faces and whether they smile — so the editor can put the best moments on the drop and keep
 * faces in frame. Frames come upright from the phone's own retriever; faces from ML Kit, on the phone.
 */
object ReelAnalyzer {
    data class Source(val uri: Uri, val facts: ReelDirector.Clip)

    suspend fun read(ctx: Context, uris: List<Uri>, progress: (Double) -> Unit = {}): Pair<List<Source>, Int> = withContext(Dispatchers.Default) {
        val finder = FaceDetection.getClient(FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL).setMinFaceSize(0.06f).build())
        val out = mutableListOf<Source>(); var skipped = 0
        try {
            uris.forEachIndexed { i, u ->
                ensureActive()
                val s = readOne(ctx, u, finder) { p -> progress((i + p) / uris.size) }
                if (s != null) out += s else skipped++
            }
        } finally { runCatching { finder.close() } }
        out to skipped
    }

    private suspend fun readOne(ctx: Context, uri: Uri, finder: com.google.mlkit.vision.face.FaceDetector, progress: (Double) -> Unit): Source? {
        val r = MediaMetadataRetriever()
        try { r.setDataSource(ctx, uri) } catch (_: Exception) { r.release(); return null }
        try {
            val d = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000.0
            if (d <= 0.15) return null
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toDoubleOrNull() ?: 1080.0
            var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toDoubleOrNull() ?: 1920.0
            if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
            val frames = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull() ?: 0
            val fps = if (frames > 0) frames / d else 30.0
            val photo = uri.lastPathSegment?.startsWith("photo-") == true
            val step = if (photo) d else max(0.25, d / 120)
            val looks = mutableListOf<ReelDirector.Look>()
            var prev: DoubleArray? = null
            var t = if (photo) d / 2 else min(0.1, d / 2)
            var k = 0
            while (t < d) {
                // getScaledFrameAtTime returns the frame turned upright.
                val bmp = (if (Build.VERSION.SDK_INT >= 27) runCatching { r.getScaledFrameAtTime((t * 1e6).toLong(), MediaMetadataRetriever.OPTION_CLOSEST, 360, 360) }.getOrNull()
                           else runCatching { r.getFrameAtTime((t * 1e6).toLong(), MediaMetadataRetriever.OPTION_CLOSEST) }.getOrNull()) ?: break
                val px = gray(bmp, 96)
                val gh = px.size / 96
                val bright = px.average()
                val sharp = sharpness(px, 96, gh)
                val motion = prev?.let { p -> if (p.size == px.size) min(1.0, p.indices.sumOf { abs(p[it] - px[it]) } / px.size * 9) else 0.2 } ?: 0.2
                prev = px
                val found = runCatching { Tasks.await(finder.process(InputImage.fromBitmap(bmp, 0))) }.getOrNull().orEmpty()
                val bw = bmp.width.toDouble(); val bh = bmp.height.toDouble()
                val faces = found.map { f -> val b = f.boundingBox; Box(b.left / bw, b.top / bh, b.width() / bw, b.height() / bh) }
                val smile = found.maxOfOrNull { (it.smilingProbability ?: 0f).toDouble() } ?: 0.0
                looks += ReelDirector.Look(t, sharp, bright, motion, min(1.0, max(0.0, motion * 1.4 - sharp * 0.8)), faces, if (smile > 0.6) 1.0 else 0.0)
                bmp.recycle()
                if (k++ % 4 == 0) progress(t / d)
                if (photo) break
                t += step
            }
            return Source(uri, ReelDirector.Clip(d, w, h, looks, photo, fps))
        } finally { runCatching { r.release() } }
    }

    fun gray(b: Bitmap, w: Int): DoubleArray {
        val h = max(1, (w.toDouble() * b.height / max(1, b.width)).roundToInt())
        val s = Bitmap.createScaledBitmap(b, w, h, true)
        val px = IntArray(w * h); s.getPixels(px, 0, w, 0, 0, w, h)
        if (s !== b) s.recycle()
        return DoubleArray(px.size) { i -> val c = px[i]; (0.299 * ((c shr 16) and 255) + 0.587 * ((c shr 8) and 255) + 0.114 * (c and 255)) / 255 }
    }

    /** How crisp a grey picture is, 0…1 (the spread of its edges), the iPhone's numbers. */
    fun sharpness(px: DoubleArray, w: Int, h: Int): Double {
        if (w <= 2 || h <= 2) return 0.5
        var sum = 0.0; var sum2 = 0.0; var n = 0.0
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val c = px[y * w + x]
            val lap = 4 * c - px[y * w + x - 1] - px[y * w + x + 1] - px[(y - 1) * w + x] - px[(y + 1) * w + x]
            sum += lap; sum2 += lap * lap; n += 1
        }
        val v = sum2 / n - (sum / n) * (sum / n)
        return ((log10(max(1e-6, v)) + 3.6) / 1.6).coerceIn(0.0, 1.0)
    }
}
