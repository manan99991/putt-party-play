package com.handytools.app.tools.power

import android.content.Context
import android.net.Uri
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.effect.Presentation
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.handytools.app.tools.builder.TextTidy
import java.io.File

/** The Video page's jobs, each telling how far it is and ending at once when it's stopped. A re-saved video carries no location or camera details. */
@OptIn(UnstableApi::class)
object VideoMake {
    private suspend fun export(ctx: Context, item: EditedMediaItem, progress: (Float) -> Unit, bitrate: Int? = null): File? {
        val out = File(File(ctx.cacheDir, "video-made").also { it.mkdirs() }, "tenzy-${System.nanoTime()}.mp4")
        var ok = false
        try {
            val why = VideoJob.run(ctx, listOfNotNull(item.mediaItem.localConfiguration?.uri), out, progress) { l ->
                val b = com.handytools.app.tools.power.VideoJob.builder(ctx).setVideoMimeType(MimeTypes.VIDEO_H264).addListener(l)
                if (bitrate != null) b.setEncoderFactory(DefaultEncoderFactory.Builder(ctx).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build()).build())
                b.build().also { it.start(item, out.absolutePath) }
            }
            if (why != null) android.util.Log.w("VideoMake", why)
            // Finished is not enough: it has to hold a picture (a damaged file could "finish" as an empty one).
            ok = why == null && VideoRescue.usable(ctx, out)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Throwable) { android.util.Log.w("VideoMake", e) } finally { if (!ok) out.delete() }
        return out.takeIf { ok }
    }
    /** A job that failed is null; one that was stopped stays stopped (nothing else is tried). */
    private inline fun <T> tried(job: () -> T?): T? = try { job() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { null }
    /** What the last job wants said along with its result (a damaged file saved in part). Read once. */
    @Volatile private var said: String? = null
    fun takeNote(): String? = said.also { said = null }
    const val TOO_LONG = "This is taking too long on this phone. Here's everything that could be saved."

    /** 26 Dec (never-freeze): before an export that could spin for minutes on a damaged file, the same quick
     *  bytes-first + decode-a-sample check the File page uses. A file that can't be read at all is caught in
     *  seconds and salvaged, not ground on. Returns a built file, or null when the normal export should run. */
    private suspend fun guard(ctx: Context, uri: Uri, sound: Boolean, from: Long = 0L, to: Long = Long.MAX_VALUE): File? {
        said = null
        val mime = runCatching { FileArrivals.mimeOf(ctx, uri) }.getOrDefault("video/mp4")
        val name = runCatching { FileViewer.displayName(ctx, uri) }.getOrDefault("")
        val fault = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.handytools.app.tools.DamagedFile.why(ctx, uri, mime, name) }.getOrNull() }
        // Damaged or only part-there: skip the transformer (it would spin), salvage the readable part straight away.
        if (fault != null) { val r = rescue(ctx, uri, sound, from, to); if (r == null) said = fault; return r ?: EMPTY_MARK }
        return null
    }
    /** A stand-in "nothing could be made" so the caller returns null (and the saved message) without trying the transformer. */
    private val EMPTY_MARK = File("")
    private fun done(f: File?): File? = f?.takeIf { it !== EMPTY_MARK && it.path.isNotEmpty() }

    /** An export with a hard per-tool backstop: generous (8× the film's length, at least 2 minutes) so real work
     *  is never cut, but a damaged file that slips the quick check can't spin for the full no-progress window. */
    private class TimedOut : Exception()
    private suspend fun capped(ctx: Context, uri: Uri, job: suspend () -> File?): File? {
        val ms = maxOf(120_000L, 8L * videoDurationMs(ctx, uri))
        return try { kotlinx.coroutines.withTimeout(ms) { job() } } catch (_: kotlinx.coroutines.TimeoutCancellationException) { throw TimedOut() }
    }
    private fun videoDurationMs(ctx: Context, uri: Uri): Long = runCatching {
        val r = android.media.MediaMetadataRetriever(); try { r.setDataSource(ctx, uri); r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L } finally { r.release() }
    }.getOrDefault(0L)
    /** The full re-make failed: everything that can be read is copied out as it is. */
    private fun rescue(ctx: Context, uri: Uri, sound: Boolean, from: Long = 0L, to: Long = Long.MAX_VALUE): File? =
        VideoRescue.copyOut(ctx, uri, sound, from, to)?.let { (f, s) -> said = VideoRescue.note(s); f }
    private fun item(ctx: Context, uri: Uri, effects: List<Effect> = emptyList()) = EditedMediaItem.Builder(Hidden.film(ctx, uri)).setEffects(Effects(emptyList(), effects))

    /** Under [target] bytes, or as near as this phone gets, and never bigger than it was. */
    suspend fun shrink(ctx: Context, uri: Uri, target: Long, progress: (Float) -> Unit): Smaller.Video? = Smaller.video(ctx, uri, target) { n, h, rate ->
        export(ctx, item(ctx, uri, if (h > 0) listOf(Presentation.createForHeight(h)) else emptyList()).build(), { progress(if (n == 0) it * 0.9f else 0.9f + 0.05f * (n - 1 + it)) }, rate)
    }
    /** Share tail for the re-make jobs: the damaged check first, then the export under a backstop, then salvage;
     *  if the backstop fires and nothing could be salvaged either, the "taking too long" message is shown. */
    private suspend fun make(ctx: Context, uri: Uri, sound: Boolean, from: Long = 0L, to: Long = Long.MAX_VALUE, export: suspend () -> File?): File? {
        guard(ctx, uri, sound, from, to)?.let { return done(it) }
        var timedOut = false
        val made = try { capped(ctx, uri) { export() } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: TimedOut) { timedOut = true; null } catch (_: Throwable) { null }
        if (made != null) return made
        val salvaged = rescue(ctx, uri, sound, from, to)
        if (salvaged == null && timedOut && said == null) said = TOO_LONG
        return salvaged
    }
    suspend fun mp4(ctx: Context, uri: Uri, progress: (Float) -> Unit): File? =
        make(ctx, uri, sound = true) { export(ctx, item(ctx, uri).build(), progress) }
    suspend fun mute(ctx: Context, uri: Uri, progress: (Float) -> Unit): File? =
        make(ctx, uri, sound = false) { export(ctx, item(ctx, uri).setRemoveAudio(true).build(), progress) }
    suspend fun trim(ctx: Context, uri: Uri, from: Long, to: Long, progress: (Float) -> Unit): File? =
        make(ctx, uri, sound = true, from, to) {
            val clip = MediaItem.Builder().setUri(uri).setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(from).setEndPositionMs(Hidden.end(ctx, uri, to)).build()).build()
            export(ctx, EditedMediaItem.Builder(clip).build(), progress)
        }
    /** [rate] times as fast (0.5 is slow motion): see [Pace]. */
    suspend fun speed(ctx: Context, uri: Uri, rate: Double, progress: (Float) -> Unit) = Pace.make(ctx, uri, rate, progress)
    /** Cut to [w]:[h], or the whole picture over a blurred copy of itself. */
    suspend fun reframe(ctx: Context, uri: Uri, w: Int, h: Int, whole: Boolean, progress: (Float) -> Unit) =
        export(ctx, item(ctx, uri, listOf(if (whole) { val (a, b) = size(w, h); WholeFrame(a, b) } else Presentation.createForAspectRatio(w.toFloat() / h, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))).build(), progress)

    /** 1080 on the short side, even numbers. */
    fun size(w: Int, h: Int): Pair<Int, Int> = if (w <= h) 1080 to 1080 * h / w / 2 * 2 else 1080 * w / h / 2 * 2 to 1080

    /** The whole picture in the middle of [w] × [h], the room around it filled with a blurred, darker copy. The library's own blur makes frames larger than some phones can draw. */
    class WholeFrame(private val w: Int, private val h: Int) : GlEffect {
        override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = object : BaseGlShaderProgram(useHdr, 1) {
            private val p: GlProgram = try { GlProgram(VERTEX, FRAGMENT).apply { setBufferAttribute("aPos", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE) } } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) }
            private var iw = 1; private var ih = 1
            override fun configure(inputWidth: Int, inputHeight: Int): Size { iw = inputWidth; ih = inputHeight; return Size(w, h) }
            override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
                try {
                    p.use(); p.setSamplerTexIdUniform("uTex", inputTexId, 0)
                    p.setFloatsUniform("uIn", floatArrayOf(iw.toFloat(), ih.toFloat())); p.setFloatsUniform("uOut", floatArrayOf(w.toFloat(), h.toFloat()))
                    p.bindAttributesAndUniforms(); GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4); GlUtil.checkGlError()
                } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e, presentationTimeUs) }
            }
            override fun release() { super.release(); try { p.delete() } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) } }
        }
        private companion object {
            const val VERTEX = "attribute vec4 aPos;\nvarying vec2 vAt;\nvoid main() { gl_Position = aPos; vAt = aPos.xy * 0.5 + 0.5; }\n"
            const val FRAGMENT = """
precision highp float;
uniform sampler2D uTex;
uniform vec2 uIn;
uniform vec2 uOut;
varying vec2 vAt;
vec2 place(float k) { vec2 s = uIn * k; return (vAt * uOut - (uOut - s) * 0.5) / s; }
void main() {
  vec2 q = place(min(uOut.x / uIn.x, uOut.y / uIn.y));
  if (q.x >= 0.0 && q.x <= 1.0 && q.y >= 0.0 && q.y <= 1.0) { gl_FragColor = texture2D(uTex, q); return; }
  vec2 f = place(max(uOut.x / uIn.x, uOut.y / uIn.y));
  vec3 sum = vec3(0.0);
  for (int i = 0; i < 24; i++) {
    float n = float(i);
    vec2 d = vec2(cos(n * 2.39996), sin(n * 2.39996) * uIn.x / uIn.y) * 0.045 * sqrt((n + 0.5) / 24.0);
    sum += texture2D(uTex, clamp(f + d, 0.0, 1.0)).rgb;
  }
  gl_FragColor = vec4(sum / 24.0 * 0.8, 1.0);
}
"""
        }
    }
}
