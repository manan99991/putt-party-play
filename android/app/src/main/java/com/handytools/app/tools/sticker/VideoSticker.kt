package com.handytools.app.tools.sticker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.handytools.app.tools.builder.FunSteps
import com.handytools.app.tools.cutout.Cutout
import kotlin.math.max
import kotlin.math.min

/**
 * A sticker that moves because its subject does (as on the iPhone): two seconds of a video, the person or pet cut out of every
 * frame, played forwards and back so the loop has no jump. The chosen style (edge, colours, words) goes on every frame the same way.
 */
object VideoSticker {
    const val SECONDS = 2.0
    const val SHOTS = 12
    /** 0.09 s a frame, in the GIF's hundredths. */
    const val DELAY_CS = 9
    const val NONE = "Couldn't find a person, pet or thing to cut out. Try a video where it stands clear of the background."

    /** Where the two seconds start, kept inside the video. */
    fun start(wanted: Double, length: Double): Double { val len = min(SECONDS, length); return max(0.0, min(wanted, length - len)) }

    /** The moments the frames are taken at: the middle of each twelfth. */
    fun times(at: Double, length: Double): List<Double> { val len = min(SECONDS, length); return List(SHOTS) { at + len * (it + 0.5) / SHOTS } }

    /** A frame where nothing was found borrows the one before it (the first borrows the first found); null when most had none. */
    fun <T> fill(got: List<T?>): List<T>? {
        val found = got.filterNotNull()
        if (found.size * 2 <= got.size) return null
        var last = found.first()
        return got.map { g -> if (g != null) last = g; last }
    }

    /** Forwards then back, without doubling the turning frames. */
    fun <T> pingPong(on: List<T>): List<T> = if (on.size < 3) on else on + on.drop(1).dropLast(1).reversed()

    /** The box that holds what's visible in every picture. */
    fun union(boxes: List<Rect>): Rect? {
        if (boxes.isEmpty()) return null
        val r = Rect(boxes[0]); boxes.drop(1).forEach { r.union(it) }; return r
    }

    /** Every picture cut to the one box that holds what's visible in any of them, so nothing jumps. */
    fun together(all: List<Bitmap>): List<Bitmap>? {
        if (all.isEmpty()) return null
        val box = union(all.mapNotNull { FunSteps.solidBounds(it) }) ?: return null
        val out = all.map { b ->
            val r = Rect(box.left.coerceIn(0, b.width - 1), box.top.coerceIn(0, b.height - 1), box.right.coerceIn(1, b.width), box.bottom.coerceIn(1, b.height))
            if (r.width() <= 0 || r.height() <= 0) return null
            Bitmap.createBitmap(b, r.left, r.top, r.width(), r.height())
        }
        return out
    }

    /** How long the video is, in seconds (0 when it can't be read). */
    fun length(ctx: Context, uri: Uri): Double = runCatching {
        val m = MediaMetadataRetriever()
        try { m.setDataSource(ctx, uri); (m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000.0 } finally { m.release() }
    }.getOrDefault(0.0)

    /** The two seconds where most changes from frame to frame, so the sticker starts on the action. */
    fun busiest(ctx: Context, uri: Uri, length: Double): Double {
        if (length <= SECONDS + 0.2) return 0.0
        return runCatching {
            val m = MediaMetadataRetriever()
            try {
                m.setDataSource(ctx, uri)
                val n = 16; val step = length / n
                val grey = (0 until n).map { i -> m.getScaledFrameAtTime((step * (i + 0.5) * 1_000_000).toLong(), MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 48, 48)?.let { tiny(it) } }
                val change = (1 until n).map { i -> val a = grey[i - 1]; val b = grey[i]; if (a == null || b == null) 0.0 else a.indices.sumOf { kotlin.math.abs(a[it] - b[it]).toDouble() } }
                val per = max(1, (SECONDS / step).toInt())
                var best = 0; var bestSum = -1.0
                for (s in 0..max(0, change.size - per)) { val sum = change.subList(s, min(change.size, s + per)).sum(); if (sum > bestSum) { bestSum = sum; best = s } }
                start(step * best, length)
            } finally { m.release() }
        }.getOrDefault(0.0)
    }

    private fun tiny(b: Bitmap): IntArray {
        val s = Bitmap.createScaledBitmap(b, 16, 16, true); val px = IntArray(256); s.getPixels(px, 0, 16, 0, 0, 16, 16)
        return IntArray(256) { val c = px[it]; ((c shr 16 and 255) + (c shr 8 and 255) + (c and 255)) / 3 }
    }

    /** The subject out of every frame of the two seconds from [from]. [cut] is swapped in tests. Null when most frames had nothing. */
    suspend fun cuts(ctx: Context, uri: Uri, from: Double, cut: suspend (Bitmap) -> Bitmap? = { f -> (Cutout.now(ctx, f) as? Cutout.Result.Cut)?.bitmap },
                     progress: (Float) -> Unit = {}): List<Bitmap>? {
        val d = length(ctx, uri)
        if (d <= 0.3) return null
        val at = start(from, d)
        val m = MediaMetadataRetriever()
        val got = ArrayList<Bitmap?>()
        try {
            m.setDataSource(ctx, uri)
            for ((i, t) in times(at, d).withIndex()) {
                kotlinx.coroutines.yield()
                val f = frame(m, t)
                got += f?.let { cut(it) }
                progress((i + 1f) / SHOTS)
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { return null } finally { m.release() }
        return fill(got)?.let { together(it) }
    }

    private fun frame(m: MediaMetadataRetriever, t: Double): Bitmap? {
        val us = (t * 1_000_000).toLong()
        val f = (if (android.os.Build.VERSION.SDK_INT >= 27) m.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST, 720, 720) else m.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)) ?: return null
        return if (f.config == Bitmap.Config.ARGB_8888) f else f.copy(Bitmap.Config.ARGB_8888, false)
    }

    /** One loop, styled, on a see-through square: every frame drawn the same way, then forwards and back. */
    fun frames(cuts: List<Bitmap>, style: StickerLogic.Style, side: Int = 420): List<Bitmap> {
        val art = together(cuts.mapNotNull { StickerStudio.render(it, style, side) }) ?: return emptyList()
        val one = art.first()
        val k = side.toFloat() / max(one.width, one.height)
        val w = one.width * k; val h = one.height * k
        val dst = RectF((side - w) / 2, (side - h) / 2, (side + w) / 2, (side + h) / 2)
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val on = art.map { a -> Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { Canvas(it).drawBitmap(a, null, dst, p) } }
        return pingPong(on)
    }

    fun gif(frames: List<Bitmap>): ByteArray? = if (frames.isEmpty()) null else
        runCatching { com.handytools.app.tools.gifmaker.GifEncoder.encodeClear(frames, DELAY_CS) }.getOrNull()
}
