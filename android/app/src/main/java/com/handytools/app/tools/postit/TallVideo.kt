package com.handytools.app.tools.postit

import android.content.Context
import android.net.Uri
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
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

    /** The first way never got started: the second would only wait as long again. */ @Volatile private var stood = false
    /** Null only when the video can't be read at all. */
    suspend fun make(ctx: Context, uri: Uri, progress: (Float) -> Unit = {}): File? {
        // The same frame the ready-to-post autorun uses: always 1080 × 1920, whatever the clip's own size.
        val blurred = listOf<Effect>(com.handytools.app.tools.autoruns.ReadyToPost.TallFrame())
        val plain = listOf<Effect>(Presentation.createForWidthAndHeight(W, H, Presentation.LAYOUT_SCALE_TO_FIT))
<<<<<<< HEAD
        return export(ctx, uri, blurred, progress) ?: if (com.handytools.app.tools.Trouble.now) null else export(ctx, uri, plain, progress)
||||||| ed110994f
        return export(ctx, uri, blurred, progress) ?: export(ctx, uri, plain, progress)
=======
        stood = false
        return export(ctx, uri, blurred, progress) ?: if (stood) null else export(ctx, uri, plain, progress)
>>>>>>> origin/tenzy-android-port-24dec
    }

    private suspend fun export(ctx: Context, uri: Uri, effects: List<Effect>, progress: (Float) -> Unit): File? {
        val out = File(File(ctx.cacheDir, "post").also { it.mkdirs() }, "tall-${System.nanoTime()}.mp4")
        val item = EditedMediaItem.Builder(MediaItem.fromUri(uri)).setEffects(Effects(emptyList(), effects)).build()
        var done = false
        try {
<<<<<<< HEAD
            val why = KeepGoing.during(ctx) { VideoJob.run(ctx, listOf(uri), out, progress) { said ->
                com.handytools.app.tools.power.VideoJob.builder(ctx).setVideoMimeType(MimeTypes.VIDEO_H264).addListener(said).build().also { it.start(item, out.absolutePath) } } }
            if (why != null) android.util.Log.w("TallVideo", why)
||||||| ed110994f
            val why = KeepGoing.during(ctx) { VideoJob.run(progress) { said ->
                Transformer.Builder(ctx).setMaxDelayBetweenMuxerSamplesMs(VideoJob.PATIENCE_MS).setVideoMimeType(MimeTypes.VIDEO_H264).addListener(said).build().also { it.start(item, out.absolutePath) } } }
            if (why != null) android.util.Log.w("TallVideo", why)
=======
            val why = KeepGoing.during(ctx) { VideoJob.run(progress) { said ->
                Transformer.Builder(ctx).setMaxDelayBetweenMuxerSamplesMs(VideoJob.PATIENCE_MS).setVideoMimeType(MimeTypes.VIDEO_H264).addListener(said).build().also { it.start(item, out.absolutePath) } } }
            if (why != null) android.util.Log.w("TallVideo", why); if (why == VideoJob.STUCK) stood = true
>>>>>>> origin/tenzy-android-port-24dec
            done = why == null && out.length() > 0
            return if (done) out else null
        } finally { if (!done) out.delete() }
    }
}
