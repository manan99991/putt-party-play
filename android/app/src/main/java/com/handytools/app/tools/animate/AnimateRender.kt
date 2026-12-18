package com.handytools.app.tools.animate

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.view.Surface
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * Animate's renderer on Android: draws every frame on the GPU ([Stage3D] for the real 3D styles, [Fx2D] for the
 * others) straight into the H.264 encoder's input surface — constant memory however long the video. Everything runs
 * on the calling thread (one GL context, current only here), so call it from a background dispatcher.
 */
object AnimateRender {

    /** Decodes picked photos at a size that keeps every frame sharp without running out of memory. */
    fun load(ctx: Context, uris: List<Uri>, long: Int = 1600): List<Bitmap> = uris.mapNotNull { u ->
        runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
            var s = 1; while (max(o.outWidth, o.outHeight) / (s * 2) >= long) s *= 2
            val bmp = ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }
            bmp?.let { rotated(ctx, u, it) }
        }.getOrNull()
    }

    private fun rotated(ctx: Context, u: Uri, b: Bitmap): Bitmap {
        val deg = runCatching {
            ctx.contentResolver.openInputStream(u)?.use { androidx.exifinterface.media.ExifInterface(it).rotationDegrees } ?: 0
        }.getOrDefault(0)
        if (deg == 0) return b
        val m = android.graphics.Matrix().apply { postRotate(deg.toFloat()) }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true).also { if (it !== b) b.recycle() }
    }

    private class Egl(surface: Surface?, w: Int, h: Int) {
        val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val context: EGLContext
        val surface: EGLSurface
        init {
            val v = IntArray(2); check(EGL14.eglInitialize(display, v, 0, v, 1)) { "egl init" }
            val attrs = intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, 24, EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                EGL14.EGL_SURFACE_TYPE, if (surface != null) EGL14.EGL_WINDOW_BIT else EGL14.EGL_PBUFFER_BIT,
                EGL_RECORDABLE_ANDROID, if (surface != null) 1 else 0, EGL14.EGL_NONE)
            val cfg = arrayOfNulls<EGLConfig>(1); val num = IntArray(1)
            check(EGL14.eglChooseConfig(display, attrs, 0, cfg, 0, 1, num, 0) && num[0] > 0) { "egl config" }
            context = EGL14.eglCreateContext(display, cfg[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
            check(context != EGL14.EGL_NO_CONTEXT) { "egl context" }
            this.surface = if (surface != null) EGL14.eglCreateWindowSurface(display, cfg[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
                else EGL14.eglCreatePbufferSurface(display, cfg[0], intArrayOf(EGL14.EGL_WIDTH, w, EGL14.EGL_HEIGHT, h, EGL14.EGL_NONE), 0)
            check(this.surface != EGL14.EGL_NO_SURFACE) { "egl surface" }
            check(EGL14.eglMakeCurrent(display, this.surface, this.surface, context)) { "egl current" }
        }
        fun release() {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface); EGL14.eglDestroyContext(display, context)
            EGL14.eglReleaseThread(); EGL14.eglTerminate(display)
        }
        companion object { const val EGL_RECORDABLE_ANDROID = 0x3142 }
    }

    /** Draws one style's frames; created and used inside a current GL context. */
    private class Painter(s: AnimatePlan.Settings, photos: List<Bitmap>, w: Int, h: Int) {
        val style = s.style
        val fadeIn = s.fadeIn
        val gl = if (style.is3D) GlStage(w, h) else null
        val stage = gl?.let { Stage3D(style, photos, it) }
        val fx = if (style.is3D) null else Fx2D(style, photos, w, h, s.framing)
        fun draw(i: Int, tl: AnimatePlan.Timeline) { stage?.draw(i, tl) ?: fx?.draw(i, tl, fadeIn) }
        fun release() { gl?.release(); fx?.release() }
    }

    fun size(s: AnimatePlan.Settings, scale: Float) = Pair(AnimatePlan.even((s.format.width * scale).toInt()), AnimatePlan.even((s.format.height * scale).toInt()))

    /** One frame as a picture, at `fraction` of the way through (for the preview and tests). */
    fun still(photos: List<Bitmap>, s: AnimatePlan.Settings, fraction: Double, scale: Float = 0.4f): Bitmap? {
        if (photos.isEmpty()) return null
        val play = AnimatePlan.sequence(photos.size, s).map { photos[it] }
        val (w, h) = size(s, scale)
        val tl = AnimatePlan.timeline(play.size, s)
        val egl = runCatching { Egl(null, w, h) }.getOrNull() ?: return null
        return try {
            val p = Painter(s, play, w, h)
            p.draw(min(tl.frameCount - 1, max(0, (tl.frameCount * fraction).toInt())), tl)
            GLES30.glFinish()
            val bmp = GlStage.read(w, h)
            p.release(); bmp
        } catch (e: Throwable) { android.util.Log.e("Animate", "still failed", e); null } finally { egl.release() }
    }

    /** A printable paper flipbook: the animation sampled into still frames, laid 2×4 on A4 pages with a staple
     *  gutter, a page number and a dashed cut line round each — cut the stack, staple the left edge, riffle it.
     *  Matches the iPhone's `Animate.flipbookPDF`. Drawn on the phone (android.graphics.pdf), nothing uploaded. */
    fun flipbookPdf(photos: List<Bitmap>, s: AnimatePlan.Settings, out: File, wanted: Int = 32): Boolean {
        if (photos.isEmpty()) return false
        val tl = AnimatePlan.timeline(AnimatePlan.sequence(photos.size, s).size, s, 12)
        val count = min(max(8, wanted), tl.frameCount)
        val pageW = 595; val pageH = 842; val margin = 28f; val cols = 2; val rows = 4   // A4 points
        val cellW = (pageW - margin * 2) / cols; val cellH = (pageH - margin * 2) / rows
        val staple = cellW * 0.22f
        val frameW = cellW - staple - 10f
        val frameH = min(cellH - 14f, frameW * s.format.height / s.format.width)
        val scale = min(1f, 600f / max(s.format.width, s.format.height))
        val perPage = cols * rows
        val doc = android.graphics.pdf.PdfDocument()
        val number = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11f; color = android.graphics.Color.GRAY; isFakeBoldText = true
        }
        val cut = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE; strokeWidth = 0.5f; color = android.graphics.Color.rgb(191, 191, 191)
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(3f, 3f), 0f)
        }
        val fit = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        return try {
            var page: android.graphics.pdf.PdfDocument.Page? = null
            var canvas: android.graphics.Canvas? = null
            for (i in 0 until count) {
                val slot = i % perPage
                if (slot == 0) {
                    page?.let { doc.finishPage(it) }
                    page = doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(pageW, pageH, i / perPage + 1).create())
                    canvas = page!!.canvas
                }
                val c = canvas!!
                val cx = margin + (slot % cols) * cellW
                val cy = margin + (slot / cols) * cellH
                val frac = i.toDouble() / max(1, count - 1)
                still(photos, s, frac, scale)?.let { bmp ->
                    val top = cy + (cellH - frameH) / 2
                    c.drawBitmap(bmp, null, android.graphics.RectF(cx + staple, top, cx + staple + frameW, top + frameH), fit)
                    bmp.recycle()
                }
                c.drawText("${i + 1}", cx + 6f, cy + 16f, number)
                c.drawRect(cx, cy, cx + cellW, cy + cellH, cut)
            }
            page?.let { doc.finishPage(it) }
            out.parentFile?.mkdirs()
            out.outputStream().use { doc.writeTo(it) }
            out.length() > 0
        } catch (e: Throwable) {
            android.util.Log.e("Animate", "flipbook failed", e); false
        } finally { doc.close() }
    }

    /** A small looping GIF of a finished video (chats and email show GIFs where they won't play video): up to 8 s
     *  at 12 frames a second, 360 pixels across. Null if it couldn't be made. */
    fun gif(video: File, dir: File): File? = runCatching {
        val r = android.media.MediaMetadataRetriever()
        try {
            r.setDataSource(video.absolutePath)
            val ms = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: return null
            val span = min(ms, 8000L)
            val frames = ArrayList<Bitmap>()
            var t = 0L
            while (t < span) {
                r.getFrameAtTime(t * 1000, android.media.MediaMetadataRetriever.OPTION_CLOSEST)?.let { b ->
                    val w = 360; val h = AnimatePlan.even((360f / b.width * b.height).toInt())
                    frames += Bitmap.createScaledBitmap(b, w, h, true).also { if (it !== b) b.recycle() }
                }
                t += 1000L / 12
            }
            if (frames.isEmpty()) return null
            val bytes = com.handytools.app.tools.gifmaker.GifEncoder.encode(frames, 8)
            frames.forEach { it.recycle() }
            dir.mkdirs()
            File(dir, "animate-${System.nanoTime()}.gif").also { it.writeBytes(bytes) }
        } finally { r.release() }
    }.getOrNull()

    /** Renders the whole video to an MP4 in `dir`. Returns null if the phone's encoder couldn't make it. */
    fun render(photos: List<Bitmap>, s: AnimatePlan.Settings, dir: File, scale: Float = 1f, fps: Int = 30,
               cancelled: () -> Boolean = { false }, progress: (Double) -> Unit = {}): File? {
        if (photos.isEmpty()) return null
        val play = AnimatePlan.sequence(photos.size, s).map { photos[it] }
        val (w, h) = size(s, scale)
        val tl = AnimatePlan.timeline(play.size, s, fps)
        dir.mkdirs()
        val out = File(dir, "animate-${System.nanoTime()}.mp4")
        val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, max(1_000_000, w * h * 4))
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        }
        val codec = runCatching { MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC) }.getOrNull() ?: return null
        var muxer: MediaMuxer? = null; var egl: Egl? = null; var painter: Painter? = null
        var ok = false
        try {
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val input = codec.createInputSurface()
            codec.start()
            muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            egl = Egl(input, w, h)
            painter = Painter(s, play, w, h)
            val info = MediaCodec.BufferInfo(); var track = -1; var started = false
            fun drain(end: Boolean) {
                while (true) {
                    val i = codec.dequeueOutputBuffer(info, if (end) 10_000 else 0)
                    if (i == MediaCodec.INFO_TRY_AGAIN_LATER) { if (!end) return else continue }
                    if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = muxer!!.addTrack(codec.outputFormat); muxer!!.start(); started = true; continue }
                    if (i < 0) continue
                    val buf = codec.getOutputBuffer(i)!!
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && started) { buf.position(info.offset); buf.limit(info.offset + info.size); muxer!!.writeSampleData(track, buf, info) }
                    codec.releaseOutputBuffer(i, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
            for (i in 0 until tl.frameCount) {
                if (cancelled()) return null
                painter.draw(i, tl)
                EGLExt.eglPresentationTimeANDROID(egl.display, egl.surface, i * 1_000_000_000L / fps)
                EGL14.eglSwapBuffers(egl.display, egl.surface)
                drain(false)
                if (i % 5 == 0) progress(i.toDouble() / tl.frameCount)
            }
            codec.signalEndOfInputStream()
            drain(true)
            ok = started
        } catch (e: Throwable) {
            android.util.Log.e("Animate", "render failed", e)
        } finally {
            runCatching { painter?.release() }
            runCatching { egl?.release() }
            runCatching { codec.stop() }; runCatching { codec.release() }
            runCatching { muxer?.stop() }; runCatching { muxer?.release() }
        }
        progress(1.0)
        return if (ok && out.length() > 0) out else { out.delete(); null }
    }
}
