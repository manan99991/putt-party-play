package com.handytools.app.tools.postit

import android.content.Context
import android.net.Uri
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.GaussianBlurWithFrameOverlaid
import androidx.media3.effect.Presentation
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.Transformer
import com.handytools.app.tools.KeepGoing
import com.handytools.app.tools.power.VideoJob
import java.io.File

/**
 * A wide or square video made tall for TikTok, Reels and Shorts: 1080 × 1920, the whole picture kept, a soft blurred copy
 * behind it. The size is set here: left to follow the video, a wide 1080p clip asked the phone for a 1920 × 3413 one, which
 * many can't make, and the tool gave up. If the blur can't be made on this phone, plain edges; the person always gets a video.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object TallVideo {
    const val W = 1080; const val H = 1920

    /** [shape]: width over height as shown. Null only when the video can't be read at all. */
    suspend fun make(ctx: Context, uri: Uri, shape: Float, progress: (Float) -> Unit = {}): File? {
        // The blur step makes its own picture taller (by one over its last number): it's given the clip at full width, and comes out 1080 × 1920.
        val high = (W / shape).toInt().coerceIn(2, H) / 2 * 2
        val blurred = listOf<Effect>(Presentation.createForWidthAndHeight(W, high, Presentation.LAYOUT_STRETCH_TO_FIT), GaussianBlurWithFrameOverlaid(24f, 1f, high.toFloat() / H),
            Presentation.createForWidthAndHeight(W, H, Presentation.LAYOUT_STRETCH_TO_FIT))
        val plain = listOf<Effect>(Presentation.createForWidthAndHeight(W, H, Presentation.LAYOUT_SCALE_TO_FIT))
        return export(ctx, uri, blurred, progress) ?: export(ctx, uri, plain, progress)
    }

    private suspend fun export(ctx: Context, uri: Uri, effects: List<Effect>, progress: (Float) -> Unit): File? {
        val out = File(File(ctx.cacheDir, "post").also { it.mkdirs() }, "tall-${System.nanoTime()}.mp4")
        val item = EditedMediaItem.Builder(MediaItem.fromUri(uri)).setEffects(Effects(emptyList(), effects)).build()
        var done = false
        try {
            val why = KeepGoing.during(ctx) { VideoJob.run(progress) { said ->
                Transformer.Builder(ctx).setMaxDelayBetweenMuxerSamplesMs(VideoJob.PATIENCE_MS).setVideoMimeType(MimeTypes.VIDEO_H264).addListener(said).build().also { it.start(item, out.absolutePath) } } }
            if (why != null) android.util.Log.w("TallVideo", why)
            done = why == null && out.length() > 0
            return if (done) out else null
        } finally { if (!done) out.delete() }
    }
}
