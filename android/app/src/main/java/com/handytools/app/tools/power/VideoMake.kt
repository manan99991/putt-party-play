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
import androidx.media3.effect.SpeedChangeEffect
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
            val why = VideoJob.run(progress) { l ->
                val b = Transformer.Builder(ctx).setMaxDelayBetweenMuxerSamplesMs(VideoJob.PATIENCE_MS).setVideoMimeType(MimeTypes.VIDEO_H264).addListener(l)
                if (bitrate != null) b.setEncoderFactory(DefaultEncoderFactory.Builder(ctx).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build()).build())
                b.build().also { it.start(item, out.absolutePath) }
            }
            if (why != null) android.util.Log.w("VideoMake", why)
            ok = why == null && out.length() > 0L
        } finally { if (!ok) out.delete() }
        return out.takeIf { ok }
    }
    private fun item(uri: Uri, effects: List<Effect> = emptyList()) = EditedMediaItem.Builder(MediaItem.fromUri(uri)).setEffects(Effects(emptyList(), effects))

    /** Under [target] bytes, or as near as this phone gets. A second, smaller try when the first lands over. */
    suspend fun shrink(ctx: Context, uri: Uri, target: Long, progress: (Float) -> Unit): File? {
        val now = MediaEngine.sizeOf(ctx, uri)
        // Already small enough: the clip as it is. Making it again could only cost quality, and once came out bigger.
        if (now in 1..target) { val same = File(ctx.cacheDir, "Tenzy-${System.nanoTime()}.mp4"); return if (runCatching { ctx.contentResolver.openInputStream(uri)!!.use { i -> same.outputStream().use { i.copyTo(it) } } }.isSuccess && same.length() > 0) same else null }
        val tall = MediaEngine.videoHeightPx(ctx, uri)
        var rate = TextTidy.videoBitrate(target, MediaEngine.videoDurationMs(ctx, uri)); var best: File? = null
        for (attempt in 0 until 2) {
            val h = TextTidy.videoHeight(rate)
            val out = export(ctx, item(uri, if (tall == 0 || tall > h) listOf(Presentation.createForHeight(h)) else emptyList()).build(), { progress(if (attempt == 0) it * 0.95f else 0.5f + it / 2) }, rate) ?: break
            val b = best; if (b == null || out.length() < b.length()) { b?.delete(); best = out } else out.delete()
            if (out.length() in 1..target || rate <= 150_000) break
            rate = (rate * 0.7).toInt().coerceAtLeast(150_000)
        }
        // Never one that is bigger than what was given.
        return best?.let { b -> if (now > 0 && b.length() >= now) { b.delete(); null } else b }
    }
    suspend fun mp4(ctx: Context, uri: Uri, progress: (Float) -> Unit) = export(ctx, item(uri).build(), progress)
    suspend fun mute(ctx: Context, uri: Uri, progress: (Float) -> Unit) = export(ctx, item(uri).setRemoveAudio(true).build(), progress)
    suspend fun trim(ctx: Context, uri: Uri, from: Long, to: Long, progress: (Float) -> Unit): File? {
        val clip = MediaItem.Builder().setUri(uri).setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(from).setEndPositionMs(to).build()).build()
        return export(ctx, EditedMediaItem.Builder(clip).build(), progress)
    }
    /** [rate] times as fast (0.5 is slow motion), without sound: at another speed it is only noise. */
    suspend fun speed(ctx: Context, uri: Uri, rate: Double, progress: (Float) -> Unit) =
        if (rate <= 0) null else export(ctx, item(uri, listOf(SpeedChangeEffect(rate.toFloat()))).setRemoveAudio(true).build(), progress)
    /** Cut to [w]:[h], or the whole picture over a blurred copy of itself. */
    suspend fun reframe(ctx: Context, uri: Uri, w: Int, h: Int, whole: Boolean, progress: (Float) -> Unit) =
        export(ctx, item(uri, listOf(if (whole) { val (a, b) = size(w, h); WholeFrame(a, b) } else Presentation.createForAspectRatio(w.toFloat() / h, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))).build(), progress)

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
