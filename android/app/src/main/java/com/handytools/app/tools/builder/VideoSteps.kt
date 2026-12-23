package com.handytools.app.tools.builder

import android.content.Context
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
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.handytools.app.tools.power.MediaEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

/**
 * The video steps of Build your own. Each one re-saves the video with Android's own encoder and waits for it to
 * finish, so a step can sit in a chain like any other. A re-saved video carries no location or camera details.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object VideoSteps {
    private fun outFile(ctx: Context, ext: String): File =
        File(File(ctx.cacheDir, "video-steps").also { it.mkdirs() }, "tenzy-${System.currentTimeMillis()}.$ext")

    /** Runs one export to the end. False if the phone's encoder refuses it or it takes longer than 15 minutes. */
    private suspend fun export(ctx: Context, item: EditedMediaItem, out: File, bitrate: Int?): Boolean =
        com.handytools.app.tools.KeepGoing.during(ctx) { exportNow(ctx, item, out, bitrate) }

    private suspend fun exportNow(ctx: Context, item: EditedMediaItem, out: File, bitrate: Int?): Boolean = withContext(Dispatchers.Main) {
        withTimeoutOrNull(15 * 60_000L) {
            suspendCancellableCoroutine<Boolean> { cont ->
                val listener = object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (cont.isActive) cont.resume(true) }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { if (cont.isActive) cont.resume(false) }
                }
                try {
                    val b = Transformer.Builder(ctx).setMaxDelayBetweenMuxerSamplesMs(com.handytools.app.tools.power.VideoJob.PATIENCE_MS).setVideoMimeType(MimeTypes.VIDEO_H264).addListener(listener)
                    if (bitrate != null) b.setEncoderFactory(
                        DefaultEncoderFactory.Builder(ctx).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build()).build())
                    val t = b.build()
                    cont.invokeOnCancellation { runCatching { t.cancel() } }
                    t.start(item, out.absolutePath)
                } catch (_: Throwable) { if (cont.isActive) cont.resume(false) }
            }
        } ?: false
    }

    /**
     * The video under [limitMb]. A video already under the limit is still re-saved, so its location is left behind.
     * If the first try lands over the limit it goes once more, smaller. Best effort: the smallest result is returned
     * even if a very long video can't be brought all the way down. Null only when the video can't be read at all.
     */
    suspend fun shrink(ctx: Context, uri: Uri, limitMb: Int): File? {
        val target = limitMb.toLong() * 1_048_576L
        val duration = MediaEngine.videoDurationMs(ctx, uri)
        val srcHeight = MediaEngine.videoHeightPx(ctx, uri)
        var bitrate = TextTidy.videoBitrate(target, duration)
        var best: File? = null
        for (attempt in 0 until 2) {
            val wanted = TextTidy.videoHeight(bitrate)
            val effects = if (srcHeight == 0 || srcHeight > wanted) Effects(emptyList(), listOf(Presentation.createForHeight(wanted))) else Effects(emptyList(), emptyList())
            val out = outFile(ctx, "mp4")
            val ok = export(ctx, EditedMediaItem.Builder(MediaItem.fromUri(uri)).setEffects(effects).build(), out, bitrate)
            if (!ok || out.length() == 0L) { out.delete(); break }
            if (best == null || out.length() < (best?.length() ?: Long.MAX_VALUE)) { best?.delete(); best = out } else out.delete()
            if (out.length() <= target) break
            bitrate = (bitrate * 0.7).toInt().coerceAtLeast(150_000)
        }
        return best
    }

    /** The videos one after another in one file, each whole and upright in the first one's shape, with their own sound. */
    suspend fun join(ctx: Context, clips: List<Uri>, progress: (Double) -> Unit = {}): File? {
        if (clips.size < 2) return null
        val dims = MediaEngine.videoFrame(ctx, clips[0]) ?: return null
        val k = minOf(1.0, 1920.0 / maxOf(dims.width, dims.height))
        val w = (dims.width * k).toInt() / 2 * 2; val h = (dims.height * k).toInt() / 2 * 2
        val items = clips.map { EditedMediaItem.Builder(MediaItem.fromUri(it)).setEffects(Effects(emptyList(),
            listOf(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT)))).build() }
        val out = outFile(ctx, "mp4")
        // A clip without sound gets silence, so the ones after it keep theirs.
        val whole = Composition.Builder(listOf(androidx.media3.transformer.EditedMediaItemSequence(items))).experimentalSetForceAudioTrack(true).build()
        val ok = com.handytools.app.tools.studio.Reels.export(ctx, whole, out, progress)
        return if (ok && out.length() > 0L) out else { out.delete(); null }
    }

    /** Re-encode to a plain H.264 MP4 — the one format Windows, Android, WhatsApp and the web all play. Drops metadata. */
    suspend fun toMp4(ctx: Context, uri: Uri): File? {
        val out = outFile(ctx, "mp4")
        val ok = export(ctx, EditedMediaItem.Builder(MediaItem.fromUri(uri)).build(), out, null)
        return if (ok && out.length() > 0L) out else { out.delete(); null }
    }

    /** Reshape the video to [arW]:[arH]. fill crops to the centre; fit keeps the whole picture — over a soft blurred
     *  copy of itself when the source is wider than the target (as "vertical" does), otherwise scaled to fit. */
    suspend fun reframe(ctx: Context, uri: Uri, arW: Int, arH: Int, fit: Boolean): File? {
        val out = outFile(ctx, "mp4")
        val ar = arW.toFloat() / arH
        val effects: List<androidx.media3.common.Effect> = if (!fit) {
            listOf(Presentation.createForAspectRatio(ar, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))
        } else {
            val src = displayAspect(ctx, uri)
            if (src != null && src > ar) listOf(
                Presentation.createForAspectRatio(ar, Presentation.LAYOUT_STRETCH_TO_FIT),
                androidx.media3.effect.GaussianBlurWithFrameOverlaid(24f, 1f, ar / src))
            else listOf(Presentation.createForAspectRatio(ar, Presentation.LAYOUT_SCALE_TO_FIT))
        }
        val ok = export(ctx, EditedMediaItem.Builder(MediaItem.fromUri(uri)).setEffects(Effects(emptyList(), effects)).build(), out, null)
        return if (ok && out.length() > 0L) out else { out.delete(); null }
    }

    /** The same video with no sound. */
    suspend fun mute(ctx: Context, uri: Uri): File? {
        val out = outFile(ctx, "mp4")
        val ok = export(ctx, EditedMediaItem.Builder(MediaItem.fromUri(uri)).setRemoveAudio(true).build(), out, null)
        return if (ok && out.length() > 0L) out else { out.delete(); null }
    }

    /** Only the part between [startMs] and [endMs]. */
    suspend fun trim(ctx: Context, uri: Uri, startMs: Long, endMs: Long): File? {
        val out = outFile(ctx, "mp4")
        val clip = MediaItem.Builder().setUri(uri)
            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(startMs).setEndPositionMs(endMs).build()).build()
        val ok = export(ctx, EditedMediaItem.Builder(clip).build(), out, null)
        return if (ok && out.length() > 0L) out else { out.delete(); null }
    }

    /** The video turned by a quarter or half turn. [clockwise] is 90, 180 or 270. */
    suspend fun rotate(ctx: Context, uri: Uri, clockwise: Int): File? {
        val out = outFile(ctx, "mp4")
        // The effect counts turns the other way round (anticlockwise), so a turn to the right is a negative angle.
        val turn = androidx.media3.effect.ScaleAndRotateTransformation.Builder().setRotationDegrees(-clockwise.toFloat()).build()
        val ok = export(ctx, EditedMediaItem.Builder(MediaItem.fromUri(uri)).setEffects(Effects(emptyList(), listOf(turn))).build(), out, null)
        return if (ok && out.length() > 0L) out else { out.delete(); null }
    }

    /** The middle of the frame at 9:16 (a phone held upright). */
    suspend fun vertical(ctx: Context, uri: Uri, blurredEdges: Boolean = false): File? {
        val out = outFile(ctx, "mp4")
        val aspect = if (blurredEdges) displayAspect(ctx, uri) else null
        val effects = if (aspect != null && aspect > 9f / 16f) {
            // The whole picture kept, full width, over a blurred copy of itself filling the tall screen: squeeze the
            // frame into 9:16, blur that, then lay the sharp frame on top at its true shape.
            listOf(Presentation.createForAspectRatio(9f / 16f, Presentation.LAYOUT_STRETCH_TO_FIT),
                androidx.media3.effect.GaussianBlurWithFrameOverlaid(24f, 1f, (9f / 16f) / aspect))
        } else listOf(Presentation.createForAspectRatio(9f / 16f, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))
        val ok = export(ctx, EditedMediaItem.Builder(MediaItem.fromUri(uri)).setEffects(Effects(emptyList(), effects)).build(), out, null)
        return if (ok && out.length() > 0L) out else { out.delete(); null }
    }

    /** Width over height as the video is shown (its rotation applied); null if it can't be read. */
    private fun displayAspect(ctx: Context, uri: Uri): Float? {
        val mmr = android.media.MediaMetadataRetriever()
        return try {
            mmr.setDataSource(ctx, uri)
            val w = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloatOrNull() ?: return null
            val h = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloatOrNull() ?: return null
            val rot = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (w <= 0f || h <= 0f) null else if (rot % 180 != 0) h / w else w / h
        } catch (_: Throwable) { null } finally { runCatching { mmr.release() } }
    }

    /** The same video played [rate] times as fast (0.5 is slow motion). It comes out without sound, since sound at another speed is only noise. */
    suspend fun speed(ctx: Context, uri: Uri, rate: Double): File? {
        if (rate <= 0.0) return null
        val out = outFile(ctx, "mp4")
        val pace = androidx.media3.effect.SpeedChangeEffect(rate.toFloat())
        val ok = export(ctx, EditedMediaItem.Builder(MediaItem.fromUri(uri)).setRemoveAudio(true).setEffects(Effects(emptyList(), listOf(pace))).build(), out, null)
        return if (ok && out.length() > 0L) out else { out.delete(); null }
    }

    /** Just the sound, as the bytes of an .m4a file. Null when the video has no sound. */
    suspend fun audio(ctx: Context, uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        val out = outFile(ctx, "m4a")
        try {
            MediaEngine.extractAudio(ctx, uri, out)
            if (out.length() > 0L) out.readBytes() else null
        } catch (_: Throwable) { null } finally { out.delete() }
    }

    /**
     * "Add captions" (the iPhone's videoCaptions): what is said, written along the bottom as it is said. The phone's
     * own recogniser writes out each short stretch of the sound (CaptionPlan), then the words are burned in for that
     * stretch. [progress] goes 0…1. Null when the video has no sound or nothing was heard; the step says which.
     */
    suspend fun captions(ctx: Context, uri: Uri, lang: String?, progress: (Double) -> Unit = {}): Pair<File?, String?> {
        val sound = audio(ctx, uri) ?: return null to "Add captions didn't find any sound in that video."
        val m4a = outFile(ctx, "m4a").also { it.writeBytes(sound) }
        val decoded = withContext(Dispatchers.IO) { com.handytools.app.tools.power.FileTranscriber.monoPcm(m4a) }
        m4a.delete()
        val (pcm, rate) = decoded ?: return null to "Add captions couldn't read the sound in that video."
        try {
            val bytes = withContext(Dispatchers.IO) { pcm.readBytes() }
            val samples = ShortArray(bytes.size / 2) { i -> ((bytes[2 * i].toInt() and 255) or (bytes[2 * i + 1].toInt() shl 8)).toShort() }
            val windows = CaptionPlan.windows(samples, rate)
            val texts = ArrayList<String?>()
            windows.forEachIndexed { i, (a, b) ->
                val piece = outFile(ctx, "pcm")
                val from = (a * rate).toInt() * 2; val to = minOf(bytes.size, (b * rate).toInt() * 2)
                withContext(Dispatchers.IO) { piece.writeBytes(bytes.copyOfRange(from, maxOf(from, to))) }
                texts += try { com.handytools.app.tools.power.FileTranscriber.recognisePcm(ctx, piece, rate, lang) } finally { piece.delete() }
                progress(0.6 * (i + 1) / windows.size)
            }
            val cues = CaptionPlan.cues(windows, texts)
            if (cues.isEmpty()) return null to "Add captions didn't hear anyone speaking in that video."
            val (w, h) = com.handytools.app.tools.studio.VideoEffects.size(ctx, uri, 1920)
            val pics = withContext(Dispatchers.Default) { cues.map { captionPicture(it.text, w) } }
            val overlay = com.handytools.app.tools.studio.TimedOverlay({ t ->
                val i = cues.indexOfFirst { t >= it.start && t < it.end }
                if (i < 0) null else pics[i] to 1f
            }, { 1f }, { 0f to -0.74f })
            val effects = listOf<androidx.media3.common.Effect>(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP),
                androidx.media3.effect.OverlayEffect(com.google.common.collect.ImmutableList.of<androidx.media3.effect.TextureOverlay>(overlay)))
            val item = EditedMediaItem.Builder(MediaItem.fromUri(uri)).setEffects(Effects(emptyList(), effects)).build()
            val out = outFile(ctx, "mp4")
            val ok = com.handytools.app.tools.studio.Reels.export(ctx, Composition.Builder(listOf(androidx.media3.transformer.EditedMediaItemSequence(listOf(item)))).build(), out) { p -> progress(0.6 + 0.4 * p) }
            return if (ok && out.length() > 0) out to null else { out.delete(); null to null }
        } finally { pcm.delete() }
    }

    /** One caption: white bold words on a soft dark box, readable on any picture, centred. */
    fun captionPicture(text: String, frameW: Int): android.graphics.Bitmap {
        val size = frameW * 0.045f
        val tp = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = size; color = android.graphics.Color.WHITE; typeface = android.graphics.Typeface.DEFAULT_BOLD }
        val maxW = (frameW * 0.86f).toInt()
        val layout = android.text.StaticLayout.Builder.obtain(text, 0, text.length, tp, maxW).setAlignment(android.text.Layout.Alignment.ALIGN_CENTER).build()
        var widest = 0f
        for (i in 0 until layout.lineCount) widest = maxOf(widest, layout.getLineWidth(i))
        val pad = size * 0.45f
        val out = android.graphics.Bitmap.createBitmap((widest + pad * 2).toInt().coerceAtLeast(2), (layout.height + pad * 2).toInt().coerceAtLeast(2), android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        c.drawRoundRect(android.graphics.RectF(0f, 0f, out.width.toFloat(), out.height.toFloat()), size * 0.35f, size * 0.35f,
            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.argb(170, 0, 0, 0) })
        c.translate(pad - (maxW - widest) / 2f, pad)
        layout.draw(c)
        return out
    }
}
