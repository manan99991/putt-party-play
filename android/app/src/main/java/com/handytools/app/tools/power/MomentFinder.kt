package com.handytools.app.tools.power

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Reads a video on the phone for MomentPick (the iPhone's MomentFinder): samples 16–40 frames, asks ML Kit's face detector whether
 * each person smiles and has their eyes open and how well the face is shot, and measures how crisp each frame is, how much is moving
 * and how loud it is there. Nothing leaves the phone. Each clip's answer is kept for the session.
 */
object MomentFinder {
    private val memo = ConcurrentHashMap<String, List<MomentPick.Moment>>()

    /** The best moments of the clip, best first (1 to 4). Empty when the clip can't be read at all. */
    suspend fun moments(ctx: Context, uri: Uri, progress: (Double) -> Unit = {}): List<MomentPick.Moment> = withContext(Dispatchers.Default) {
        memo[uri.toString()]?.let { return@withContext it }
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(ctx, uri)
            val length = (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000.0
            if (length <= 0) return@withContext emptyList()
            val sound = withTimeoutOrNull(20_000) { withContext(Dispatchers.IO) { loudness(ctx, uri) } } ?: emptyList()
            val detector = FaceDetection.getClient(FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .setMinFaceSize(0.1f).build())
            val times = MomentPick.sampleTimes(length)
            val frames = mutableListOf<MomentPick.Frame>()
            try {
                for ((n, t) in times.withIndex()) {
                    val us = (t * 1_000_000).toLong()
                    val bmp = runCatching {
                        if (Build.VERSION.SDK_INT >= 27) mmr.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST, 480, 480)
                        else mmr.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)
                    }.getOrNull() ?: continue
                    look(bmp, t, detector)?.let { frames += it.copy(loud = MomentPick.loudness(t, sound)) }
                    bmp.recycle()
                    progress((n + 1).toDouble() / times.size)
                }
            } finally { runCatching { detector.close() } }
            if (frames.isEmpty()) return@withContext emptyList()
            val picked = MomentPick.pick(MomentPick.withMotion(frames), length)
            picked.firstOrNull()?.let { Log.i("MOMENTS", "MOMENTS| best %.2fs %s of %d".format(it.t, it.why, picked.size)) }
            memo[uri.toString()] = picked
            picked
        } catch (_: Exception) { emptyList() } finally { runCatching { mmr.release() } }
    }

    /** The best moment's frame at full size (what "Grab a still" hands over), or null when the clip can't be read that way. */
    suspend fun bestFrame(ctx: Context, uri: Uri): Bitmap? {
        val best = moments(ctx, uri).firstOrNull() ?: return null
        return frameAt(ctx, uri, best.t)
    }

    fun frameAt(ctx: Context, uri: Uri, t: Double, maxSide: Int = 0): Bitmap? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(ctx, uri)
            val us = (t * 1_000_000).toLong()
            if (maxSide > 0 && Build.VERSION.SDK_INT >= 27) mmr.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST, maxSide, maxSide)
            else mmr.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)
        } catch (_: Exception) { null } finally { runCatching { mmr.release() } }
    }

    private fun grey(bmp: Bitmap, w: Int, h: Int): IntArray {
        val s = Bitmap.createScaledBitmap(bmp, w, h, true)
        val px = IntArray(w * h); s.getPixels(px, 0, w, 0, 0, w, h); if (s !== bmp) s.recycle()
        return IntArray(w * h) { val c = px[it]; ((0.299 * ((c shr 16) and 0xff)) + 0.587 * ((c shr 8) and 0xff) + 0.114 * (c and 0xff)).toInt() }
    }

    /** What's in one frame. */
    suspend fun look(bmp: Bitmap, t: Double, detector: com.google.mlkit.vision.face.FaceDetector): MomentPick.Frame? {
        if (bmp.width < 8 || bmp.height < 8) return null
        val w = 192; val h = maxOf(4, (w.toDouble() * bmp.height / bmp.width).toInt())
        val g = grey(bmp, w, h); val thumb = grey(bmp, 32, 32)
        var f = MomentPick.Frame(t = t, crisp = MomentPick.crispness(g, w, h), luma = thumb.average(), thumb = thumb)
        val faces = runCatching { withTimeoutOrNull(8_000) { detector.process(InputImage.fromBitmap(bmp, 0)).await() } }.getOrNull().orEmpty()
        val best = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
        if (best != null) {
            val eyes = listOfNotNull(best.leftEyeOpenProbability, best.rightEyeOpenProbability).map { it.toDouble() }
            // How well the face is shot (ML Kit has no quality score): big enough in the frame and turned to the camera.
            val size = sqrt(best.boundingBox.width().toDouble() * best.boundingBox.height() / (bmp.width.toDouble() * bmp.height))
            val q = min(1.0, size / 0.35) * (1 - min(1.0, abs(best.headEulerAngleY.toDouble()) / 45))
            f = f.copy(faces = faces.size, smile = best.smilingProbability?.toDouble(), eyesOpen = if (eyes.isEmpty()) null else eyes.average(), faceQuality = q)
        }
        return f
    }

    /** The clip's loudness in 0.1 s windows (RMS of the first channel). Empty when it has no sound. */
    fun loudness(ctx: Context, uri: Uri): List<Double> {
        val ex = MediaExtractor(); var codec: MediaCodec? = null
        val out = mutableListOf<Double>()
        try {
            ex.setDataSource(ctx, uri, null)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return emptyList()
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return emptyList()
            val c = MediaCodec.createDecoderByType(mime); codec = c
            c.configure(fmt, null, null, 0); c.start()
            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE); var channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val info = MediaCodec.BufferInfo(); val carry = DoubleArray(2)
            var inputDone = false; var guard = 0
            while (guard++ < 200_000) {
                if (!inputDone) {
                    val i = c.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = c.getInputBuffer(i) ?: break
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                        else { c.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = c.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { val f = c.outputFormat; rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }
                else if (o >= 0) {
                    val ob = if (info.size > 0) c.getOutputBuffer(o) else null
                    if (ob != null) {
                        val sb = ob.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val all = ShortArray(sb.remaining()); sb.get(all)
                        val mono = ShortArray(all.size / maxOf(1, channels)) { all[it * maxOf(1, channels)] }
                        MomentPick.rmsWindows(mono, mono.size, maxOf(1, rate / 10), carry, out)
                    }
                    c.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        } catch (_: Exception) {
        } finally { runCatching { codec?.stop() }; runCatching { codec?.release() }; runCatching { ex.release() } }
        return out
    }
}
