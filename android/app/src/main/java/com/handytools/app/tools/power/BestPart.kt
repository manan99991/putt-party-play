package com.handytools.app.tools.power

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.handytools.app.tools.studio.FunnyMaker
import com.handytools.app.tools.studio.FunnyPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * "Find the best part" for Trim (the iPhone's BestPart): how much the picture moves and how loud it is, slice by slice,
 * then the stretch of the chosen length where the most happens. Read on the phone; the choosing is plain maths and tested.
 */
object BestPart {
    /** Where the best [length] seconds start, given activity (0…1) for each [step]-second slice. */
    fun bestStart(motion: List<Double>, loud: List<Double>, step: Double, length: Double): Double {
        val n = max(motion.size, loud.size)
        val w = max(1, (length / step).roundToInt())
        if (n <= w) return 0.0
        val score = (0 until n).map { 0.6 * (motion.getOrNull(it) ?: 0.0) + 0.4 * (loud.getOrNull(it) ?: 0.0) }
        var sum = score.take(w).sum(); var best = sum; var at = 0
        for (i in 1..(n - w)) {
            sum += score[i + w - 1] - score[i - 1]
            if (sum > best + 1e-9) { best = sum; at = i }        // a tie goes to the earlier one: openings set the scene
        }
        return at * step
    }

    fun normalised(a: List<Double>): List<Double> {
        val hi = a.maxOrNull() ?: return a; val lo = a.min()
        return if (hi - lo > 1e-9) a.map { (it - lo) / (hi - lo) } else a.map { 0.0 }
    }

    /** The best [length] seconds as start and end, or null when the video can't be read. */
    suspend fun find(ctx: Context, uri: Uri, length: Double): Pair<Double, Double>? = withContext(Dispatchers.Default) {
        val dur = MediaEngine.videoDurationMs(ctx, uri) / 1000.0
        if (dur <= 0) return@withContext null
        if (dur <= length + 0.5) return@withContext 0.0 to dur
        val step = max(0.5, dur / 120)                              // at most 120 looks, however long the video
        val moves = motion(ctx, uri, dur, step)
        val loud = runCatching { FunnyMaker.local(ctx, uri)?.let { FunnyMaker.sound(it) }?.let { FunnyPlan.loudness(it.first, it.second, step) } }.getOrNull().orEmpty()
        val s = bestStart(normalised(moves), normalised(loud), step, length)
        s to min(dur, s + length)
    }

    /** How different each slice's picture is from the one before. */
    private fun motion(ctx: Context, uri: Uri, dur: Double, step: Double): List<Double> {
        val out = ArrayList<Double>(); var prev: IntArray? = null
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, uri)
            var t = 0.0
            while (t < dur) {
                val f = r.getScaledFrameAtTimeOr(t)
                val g = f?.let { b ->
                    val s = Bitmap.createScaledBitmap(b, 24, 24, true); val px = IntArray(576); s.getPixels(px, 0, 24, 0, 0, 24, 24)
                    IntArray(576) { (Color.red(px[it]) * 299 + Color.green(px[it]) * 587 + Color.blue(px[it]) * 114) / 1000 }
                }
                val p = prev
                out += if (g != null && p != null) g.indices.sumOf { abs(g[it] - p[it]) } / 576.0 else 0.0
                if (g != null) prev = g
                t += step
            }
        } catch (_: Throwable) { } finally { runCatching { r.release() } }
        return out
    }

    private fun MediaMetadataRetriever.getScaledFrameAtTimeOr(t: Double): Bitmap? {
        val us = (t * 1e6).toLong()
        return if (android.os.Build.VERSION.SDK_INT >= 27) getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 48, 48) else getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
    }

    /** [n] small pictures spread along the video, for the strip under the trim handles. */
    suspend fun strip(ctx: Context, uri: Uri, n: Int = 8): List<Bitmap> = withContext(Dispatchers.IO) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, uri)
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: return@withContext emptyList()
            (0 until n).mapNotNull { i ->
                val us = dur * 1000 * (2 * i + 1) / (2 * n)
                val b = if (android.os.Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 160) else r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                b?.let { if (it.width > 200) Bitmap.createScaledBitmap(it, 160, 160 * it.height / it.width, true) else it }
            }
        } catch (_: Throwable) { emptyList() } finally { runCatching { r.release() } }
    }
}
