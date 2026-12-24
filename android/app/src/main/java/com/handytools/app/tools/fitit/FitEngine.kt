package com.handytools.app.tools.fitit

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.handytools.app.tools.power.MediaEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt

/** Photo and video ([PdfShrink] does PDFs) brought just under a size limit, on the phone. Always off the main thread. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object FitEngine {
    data class Photo(val bytes: ByteArray, val width: Int, val height: Int, val quality: Int)
    data class Video(val file: File, val fits: Boolean)

    private fun jpeg(b: Bitmap, q: Int): ByteArray = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray()

    private fun scaled(src: Bitmap, side: Int): Bitmap {
        val longest = max(src.width, src.height)
        if (side >= longest) return src
        val k = side.toFloat() / longest
        return Bitmap.createScaledBitmap(src, (src.width * k).roundToInt().coerceAtLeast(1), (src.height * k).roundToInt().coerceAtLeast(1), true)
    }

    /**
     * Quality first: keep the full size at the best quality that fits; only when that would need a blocky JPEG (under
     * 70) step the size down, gently and only as far as it must. A very small limit accepts a lower quality rather than
     * fail. Every result is measured in real bytes.
     */
    fun photo(src: Bitmap, target: Long, progress: (Float) -> Unit = {}): Photo? {
        var tries = 0      // how many are needed isn't known beforehand: the bar moves with each, and slower the longer it takes
        val limit = FitPlan.budget(target)
        val cache = HashMap<Pair<Int, Int>, ByteArray>()
        fun fit(b: Bitmap, floor: Int): Photo? {
            val enc = { q: Int -> cache.getOrPut(b.width to q) { progress(1f - 1f / (1f + ++tries / 5f)); jpeg(b, q) } }
            val q = FitPlan.bestQuality(limit, floor) { enc(it).size.toLong() } ?: return null
            return Photo(enc(q), b.width, b.height, q)
        }
        fit(src, 70)?.let { return it }
        val original = max(src.width, src.height)
        var side = FitPlan.startSide(original, limit, jpeg(src, 80).size.toLong())
        for (k in 0 until 8) {
            val cur = scaled(src, max(320, side))
            fit(cur, 70)?.let { return it }
            if (side <= 320) break
            side = (side * 0.88).toInt()
        }
        var cur = scaled(src, max(240, minOf(side, 1200)))
        for (k in 0 until 8) {
            fit(cur, 30)?.let { return it }
            val longest = max(cur.width, cur.height)
            if (longest < 160) break
            cur = scaled(cur, (longest * 0.75).toInt())
        }
        return null
    }

    /**
     * A video brought under the limit: the bitrate the limit allows for its length, the frame size that bitrate
     * carries, and up to two tighter tries. Best effort — the smallest result comes back even if it's still over.
     * [progress] runs 0…1 across the tries.
     */
    suspend fun video(ctx: Context, uri: Uri, target: Long, progress: (Float) -> Unit): Video? {
        val ms = MediaEngine.videoDurationMs(ctx, uri)
        val srcH = MediaEngine.videoHeightPx(ctx, uri)
        // Small enough as it is, and nothing hidden in it that a trim left behind.
        if (MediaEngine.sizeOf(ctx, uri) in 1..target && com.handytools.app.tools.power.Hidden.of(ctx, uri) == null) {
            val f = File(dir(ctx), "fitted-${System.currentTimeMillis()}.mp4")
            ctx.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { i.copyTo(it) } }
            if (f.length() > 0) return Video(f, true)
        }
        var bitrate = FitPlan.videoBitrate(target, ms / 1000.0)
        var best: File? = null
        val tries = 3
        for (attempt in 0 until tries) {
            val h = FitPlan.videoHeight(bitrate, srcH)
            val out = File(dir(ctx), "fitted-${System.currentTimeMillis()}.mp4")
            val effects = if (srcH == 0 || srcH > h) Effects(emptyList(), listOf(Presentation.createForHeight(h))) else Effects(emptyList(), emptyList())
            val ok = export(ctx, EditedMediaItem.Builder(com.handytools.app.tools.power.Hidden.film(ctx, uri)).setRemoveAudio(false).setEffects(effects).build(), out, bitrate) { p ->
                progress(if (attempt == 0) p * 0.8f else 0.8f + 0.2f * (attempt - 1 + p) / (tries - 1))
            }
            if (!ok || out.length() == 0L) { out.delete(); if (attempt == 0) return null else break }
            if (best == null || out.length() < best.length()) { best?.delete(); best = out } else out.delete()
            if (out.exists() && out.length() <= target) return Video(out, true)
            bitrate = (bitrate * 0.7).toInt().coerceAtLeast(100_000)
        }
        val b = best ?: return null
        return Video(b, b.length() <= target)
    }

    private fun dir(ctx: Context) = File(ctx.cacheDir, "fitit").also { it.mkdirs() }

    private suspend fun export(ctx: Context, item: EditedMediaItem, out: File, bitrate: Int, progress: (Float) -> Unit): Boolean =
        com.handytools.app.tools.KeepGoing.during(ctx) { exportNow(ctx, item, out, bitrate, progress) }

    private suspend fun exportNow(ctx: Context, item: EditedMediaItem, out: File, bitrate: Int, progress: (Float) -> Unit): Boolean = com.handytools.app.tools.power.VideoJob.run(ctx, listOfNotNull(item.mediaItem.localConfiguration?.uri), out, progress) { l ->
            com.handytools.app.tools.power.VideoJob.builder(ctx).setVideoMimeType(MimeTypes.VIDEO_H264).addListener(l)
                .setEncoderFactory(DefaultEncoderFactory.Builder(ctx).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build()).build())
                .build().also { it.start(item, out.absolutePath) }
        } == null
}
