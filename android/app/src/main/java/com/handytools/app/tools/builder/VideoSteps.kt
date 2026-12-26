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
    private suspend fun export(ctx: Context, item: EditedMediaItem, out: File, bitrate: Int?): Boolean = try {
        // Finished is not enough: what's handed on has to hold a picture (a damaged file could finish as an empty one).
        com.handytools.app.tools.KeepGoing.during(ctx) { exportNow(ctx, item, out, bitrate) } && com.handytools.app.tools.power.VideoRescue.usable(ctx, out)
    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { android.util.Log.w("VideoSteps", e); false }

    /** A job that failed is null; one that was stopped stays stopped. */
    private inline fun <T> tried(job: () -> T?): T? = try { job() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { null }
    /** The full re-make of a damaged file failed: everything that can be read of it, copied as it is. */
    private fun rescue(ctx: Context, uri: Uri, sound: Boolean, from: Long = 0L, to: Long = Long.MAX_VALUE): File? =
        com.handytools.app.tools.power.VideoRescue.copyOut(ctx, uri, sound, from, to)?.first

    /** 26 Dec (never-freeze): the File page's quick bytes-first + decode-a-sample check before an export that could
     *  spin on a damaged file. A non-null result means "don't run the export": a salvaged file, or null when nothing
     *  could be saved. A null return means the file looks fine — run the normal export. */
    private suspend fun guardOrNull(ctx: Context, uri: Uri, sound: Boolean, from: Long = 0L, to: Long = Long.MAX_VALUE): Pair<Boolean, File?> {
        val mime = runCatching { com.handytools.app.tools.power.FileArrivals.mimeOf(ctx, uri) }.getOrDefault("video/mp4")
        val name = runCatching { com.handytools.app.tools.power.FileViewer.displayName(ctx, uri) }.getOrDefault("")
        val fault = withContext(Dispatchers.IO) { runCatching { com.handytools.app.tools.DamagedFile.why(ctx, uri, mime, name) }.getOrNull() }
        return if (fault != null) true to rescue(ctx, uri, sound, from, to) else false to null
    }

    private suspend fun exportNow(ctx: Context, item: EditedMediaItem, out: File, bitrate: Int?): Boolean = com.handytools.app.tools.power.VideoJob.run(ctx, listOfNotNull(item.mediaItem.localConfiguration?.uri), out, {}) { l ->
        val b = com.handytools.app.tools.power.VideoJob.builder(ctx).setVideoMimeType(MimeTypes.VIDEO_H264).addListener(l)
        if (bitrate != null) b.setEncoderFactory(DefaultEncoderFactory.Builder(ctx).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build()).build())
        b.build().also { it.start(item, out.absolutePath) }
    } == null

    /** The video under [limit] bytes, and never bigger than it was: see [com.handytools.app.tools.power.Smaller]. Null only when it can't be read at all. */
    suspend fun shrink(ctx: Context, uri: Uri, limit: Long): File? = com.handytools.app.tools.power.Smaller.video(ctx, uri, limit) { _, h, rate ->
        val out = outFile(ctx, "mp4")
        val ok = export(ctx, EditedMediaItem.Builder(com.handytools.app.tools.power.Hidden.film(ctx, uri)).setEffects(Effects(emptyList(), if (h > 0) listOf(Presentation.createForHeight(h)) else emptyList())).build(), out, rate)
        if (ok && out.length() > 0L) out else { out.delete(); null }
    }?.file

    /** The videos one after another in one file, each whole and upright in the first one's shape, with their own sound. */
    suspend fun join(ctx: Context, clips: List<Uri>, progress: (Double) -> Unit = {}): File? {
        if (clips.size < 2) return null
        // Clips made the same way are joined by copying every picture as it is: none is lost, and nothing is made again.
        withContext(Dispatchers.IO) { runCatching { com.handytools.app.tools.power.VideoJoin.join(ctx, clips) }.getOrNull() }?.let { progress(1.0); return it }
        val dims = MediaEngine.videoFrame(ctx, clips[0]) ?: return null
        val k = minOf(1.0, 1920.0 / maxOf(dims.width, dims.height))
        val w = (dims.width * k).toInt() / 2 * 2; val h = (dims.height * k).toInt() / 2 * 2
        val items = clips.map { EditedMediaItem.Builder(com.handytools.app.tools.power.Hidden.film(ctx, it)).setEffects(Effects(emptyList(),
            listOf(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT)))).build() }
        val out = outFile(ctx, "mp4")
        // A clip without sound gets silence, so the ones after it keep theirs.
        val whole = Composition.Builder(listOf(androidx.media3.transformer.EditedMediaItemSequence(items))).experimentalSetForceAudioTrack(true).build()
        val ok = com.handytools.app.tools.studio.Reels.export(ctx, whole, out, progress)
        return if (ok && out.length() > 0L) out else { out.delete(); null }
    }

    /** Re-encode to a plain H.264 MP4 — the one format Windows, Android, WhatsApp and the web all play. Drops metadata. */
    suspend fun toMp4(ctx: Context, uri: Uri): File? {
        guardOrNull(ctx, uri, sound = true).let { (bad, f) -> if (bad) return f }
        val out = outFile(ctx, "mp4")
        val ok = tried { export(ctx, EditedMediaItem.Builder(com.handytools.app.tools.power.Hidden.film(ctx, uri)).build(), out, null) } ?: false
        return if (ok && out.length() > 0L) out else { out.delete(); rescue(ctx, uri, sound = true) }
    }

    /** Reshape the video to [arW]:[arH]. fill crops to the centre; fit keeps the whole picture — over a soft blurred
     *  copy of itself. */
    suspend fun reframe(ctx: Context, uri: Uri, arW: Int, arH: Int, fit: Boolean): File? {
        val out = outFile(ctx, "mp4")
        val ar = arW.toFloat() / arH
        val effects: List<androidx.media3.common.Effect> = if (!fit) {
            listOf(Presentation.createForAspectRatio(ar, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))
        } else {
            // The same frame Social Video uses, at the size this shape is posted in. (The phone library's own blur asked for a taller picture
            // than the phone can draw, and every wide clip failed.)
            val (w, h) = if (ar < 1f) 1080 to (1080 / ar).toInt() / 2 * 2 else (1080 * ar).toInt() / 2 * 2 to 1080
            listOf(com.handytools.app.tools.autoruns.ReadyToPost.TallFrame(w, h))
        }
        val ok = export(ctx, EditedMediaItem.Builder(com.handytools.app.tools.power.Hidden.film(ctx, uri)).setEffects(Effects(emptyList(), effects)).build(), out, null)
        return if (ok && out.length() > 0L) out else { out.delete(); null }
    }

    /** The same video with no sound. */
    suspend fun mute(ctx: Context, uri: Uri): File? {
        guardOrNull(ctx, uri, sound = false).let { (bad, f) -> if (bad) return f }
        val out = outFile(ctx, "mp4")
        val ok = tried { export(ctx, EditedMediaItem.Builder(com.handytools.app.tools.power.Hidden.film(ctx, uri)).setRemoveAudio(true).build(), out, null) } ?: false
        return if (ok && out.length() > 0L) out else { out.delete(); rescue(ctx, uri, sound = false) }
    }

    /** Only the part between [startMs] and [endMs]. */
    suspend fun trim(ctx: Context, uri: Uri, startMs: Long, endMs: Long): File? {
        guardOrNull(ctx, uri, sound = true, startMs, endMs).let { (bad, f) -> if (bad) return f }
        val out = outFile(ctx, "mp4")
        val ok = tried {
            val clip = MediaItem.Builder().setUri(uri)
                .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(startMs).setEndPositionMs(com.handytools.app.tools.power.Hidden.end(ctx, uri, endMs)).build()).build()
            export(ctx, EditedMediaItem.Builder(clip).build(), out, null)
        } ?: false
        return if (ok && out.length() > 0L) out else { out.delete(); rescue(ctx, uri, sound = true, startMs, endMs) }
    }

    /** The video turned by a quarter or half turn. [clockwise] is 90, 180 or 270. */
    suspend fun rotate(ctx: Context, uri: Uri, clockwise: Int): File? {
        val out = outFile(ctx, "mp4")
        // The effect counts turns the other way round (anticlockwise), so a turn to the right is a negative angle.
        val turn = androidx.media3.effect.ScaleAndRotateTransformation.Builder().setRotationDegrees(-clockwise.toFloat()).build()
        val ok = export(ctx, EditedMediaItem.Builder(com.handytools.app.tools.power.Hidden.film(ctx, uri)).setEffects(Effects(emptyList(), listOf(turn))).build(), out, null)
        return if (ok && out.length() > 0L) out else { out.delete(); null }
    }

    /** The middle of the frame at 9:16 (a phone held upright). */
    suspend fun vertical(ctx: Context, uri: Uri, blurredEdges: Boolean = false): File? {
        if (blurredEdges) return com.handytools.app.tools.postit.TallVideo.make(ctx, uri)      // the whole picture, over a blurred copy of itself
        val out = outFile(ctx, "mp4")
        val effects = listOf(Presentation.createForAspectRatio(9f / 16f, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))
        val ok = export(ctx, EditedMediaItem.Builder(com.handytools.app.tools.power.Hidden.film(ctx, uri)).setEffects(Effects(emptyList(), effects)).build(), out, null)
        return if (ok && out.length() > 0L) out else { out.delete(); null }
    }

    /** The same video played [rate] times as fast (0.5 is slow motion), as the Video page makes it: see [com.handytools.app.tools.power.Pace]. */
    suspend fun speed(ctx: Context, uri: Uri, rate: Double, progress: (Float) -> Unit = {}): File? =
        com.handytools.app.tools.KeepGoing.during(ctx) { com.handytools.app.tools.power.Pace.make(ctx, uri, rate, progress) }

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
        val sound = audio(ctx, uri) ?: return null to com.handytools.app.I18n.t("Add captions didn't find any sound in that video.")
        val m4a = outFile(ctx, "m4a").also { it.writeBytes(sound) }
        val decoded = withContext(Dispatchers.IO) { com.handytools.app.tools.power.FileTranscriber.monoPcm(m4a) }
        m4a.delete()
        val (pcm, rate) = decoded ?: return null to com.handytools.app.I18n.t("Add captions couldn't read the sound in that video.")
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
            if (cues.isEmpty()) return null to com.handytools.app.I18n.t("Add captions didn't hear anyone speaking in that video.")
            val (w, h) = com.handytools.app.tools.studio.VideoEffects.size(ctx, uri, 1920)
            val pics = withContext(Dispatchers.Default) { cues.map { captionPicture(it.text, w) } }
            val overlay = com.handytools.app.tools.studio.TimedOverlay({ t ->
                val i = cues.indexOfFirst { t >= it.start && t < it.end }
                if (i < 0) null else pics[i] to 1f
            }, { 1f }, { 0f to -0.74f })
            val effects = listOf<androidx.media3.common.Effect>(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP),
                androidx.media3.effect.OverlayEffect(com.google.common.collect.ImmutableList.of<androidx.media3.effect.TextureOverlay>(overlay)))
            val item = EditedMediaItem.Builder(com.handytools.app.tools.power.Hidden.film(ctx, uri)).setEffects(Effects(emptyList(), effects)).build()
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
