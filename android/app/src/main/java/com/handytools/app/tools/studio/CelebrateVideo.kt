package com.handytools.app.tools.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.google.common.collect.ImmutableList
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.handytools.app.tools.power.MediaEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A video dressed up for a celebration (the iPhone's Celebrate.export): the theme's decorations drawn on every
 * frame by [CelebratePainter], the light (fireworks, glows, bokeh, embers, sparkle) with a soft halo so it lights
 * the picture, and the words placed where they won't cover a face. The video keeps its sound. Drawn on the phone.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object CelebrateVideo {
    /** The words on the video: text, letter height as a share of the width, and where its middle sits (0…1 across and down). */
    data class Caption(val text: String, val font: String = "bold", val color: Int = 0xFFFFFF, val scale: Float = 0.085f,
                       val x: Float = 0.5f, val y: Float = 0.16f)

    val fonts = listOf("bold" to "Bold", "elegant" to "Elegant", "script" to "Script", "hand" to "Handwritten", "neon" to "Neon", "classic" to "Classic")

    private fun typeface(font: String): Typeface = when (font) {
        "elegant", "classic" -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
        "script" -> Typeface.create("cursive", Typeface.BOLD)
        "hand" -> Typeface.create("casual", Typeface.BOLD)
        else -> Typeface.create("sans-serif-black", Typeface.BOLD)
    }

    /**
     * The words drawn the way they'll appear on a [frameW]-wide video: no box over the picture, a soft dark outline
     * and shadow keep them readable on any background (Neon glows in its colour). Transparent around the letters.
     */
    fun captionImage(c: Caption, frameW: Int): Bitmap? {
        val text = c.text.trim()
        if (text.isEmpty() || frameW <= 0) return null
        val size = max(10f, frameW * c.scale)
        val fill = c.color or (0xFF shl 24)
        val dark = c.color == 0x212121
        val neon = c.font == "neon"
        val maxW = (frameW * 0.88f).roundToInt()
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; typeface = typeface(c.font) }
        val probe = StaticLayout.Builder.obtain(text, 0, text.length, tp, maxW).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
        var widest = 0f
        for (i in 0 until probe.lineCount) widest = max(widest, probe.getLineWidth(i))
        val pad = size * 0.6f
        val boxW = ceil(min(maxW.toFloat(), widest)).toInt().coerceAtLeast(1)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, tp, boxW).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
        val out = Bitmap.createBitmap((boxW + pad * 2).roundToInt(), (layout.height + pad * 2).roundToInt(), Bitmap.Config.ARGB_8888)
        val cv = Canvas(out)
        cv.translate(pad, pad)
        // The outline (and Neon's coloured glow) first, then the letters on top.
        tp.style = Paint.Style.STROKE
        tp.strokeJoin = Paint.Join.ROUND
        tp.strokeWidth = size * (if (neon) 0.05f else 0.06f)
        tp.color = if (neon) fill else Color.argb(153, if (dark) 255 else 0, if (dark) 255 else 0, if (dark) 255 else 0)
        if (neon) tp.setShadowLayer(size * 0.45f, 0f, 0f, fill)
        else tp.setShadowLayer(size * 0.18f, 0f, size * 0.04f, Color.argb(140, if (dark) 255 else 0, if (dark) 255 else 0, if (dark) 255 else 0))
        layout.draw(cv)
        tp.style = Paint.Style.FILL
        tp.clearShadowLayer()
        tp.color = if (neon) Color.WHITE else fill
        layout.draw(cv)
        return out
    }

    /** Faces in the frame at about a second in, as boxes 0…1 (left, top, right, bottom), for placing the words clear of them. */
    suspend fun faces(ctx: Context, uri: Uri): List<FloatArray> = withContext(Dispatchers.Default) {
        val frame = runCatching {
            MediaMetadataRetriever().run {
                setDataSource(ctx, uri)
                val f = getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: getFrameAtTime(0L)
                release(); f
            }
        }.getOrNull() ?: return@withContext emptyList()
        val k = min(1f, 640f / max(frame.width, frame.height))
        val small = if (k < 1f) Bitmap.createScaledBitmap(frame, max(1, (frame.width * k).roundToInt()), max(1, (frame.height * k).roundToInt()), true) else frame
        val det = FaceDetection.getClient(FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST).build())
        try {
            det.process(InputImage.fromBitmap(small, 0)).await().map { f ->
                val b = f.boundingBox
                floatArrayOf(b.left / small.width.toFloat(), b.top / small.height.toFloat(), b.right / small.width.toFloat(), b.bottom / small.height.toFloat())
            }
        } catch (_: Throwable) { emptyList() } finally { runCatching { det.close() } }
    }

    /** The decoration size for a frame: at most 1280 on the long side (the iPhone's), scaled up softly on the video. */
    fun paintSize(w: Int, h: Int): Pair<Int, Int> {
        val k = min(1.0, 1280.0 / max(w, h))
        return max(2, (w * k).roundToInt()) to max(2, (h * k).roundToInt())
    }

    /**
     * One frame's decorations as a single picture: a soft halo of the light, the light itself, then everything that
     * sits on top. Reuses [into] and the halo buffer so a whole video draws without new pictures every frame.
     */
    class Frames(theme: CelebrateThemes.Theme, w: Int, h: Int, amount: Double) {
        val painter = CelebratePainter(theme, w, h, amount)
        private val light = Bitmap.createBitmap(painter.width, painter.height, Bitmap.Config.ARGB_8888)
        private val halo = Bitmap.createBitmap(max(2, painter.width / 8), max(2, painter.height / 8), Bitmap.Config.ARGB_8888)
        private val soft = Paint(Paint.FILTER_BITMAP_FLAG)
        private val bufs = arrayOf(Bitmap.createBitmap(painter.width, painter.height, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(painter.width, painter.height, Bitmap.Config.ARGB_8888))
        private var next = 0

        fun draw(t: Double): Bitmap {
            val out = bufs[next]; next = 1 - next
            out.eraseColor(Color.TRANSPARENT)
            val c = Canvas(out)
            if (painter.hasLight) {
                painter.draw(light, t, true)
                // The halo: the light drawn small and stretched back up, so it spreads softly round each light.
                halo.eraseColor(Color.TRANSPARENT)
                Canvas(halo).drawBitmap(light, null, android.graphics.Rect(0, 0, halo.width, halo.height), soft)
                soft.alpha = 200
                c.drawBitmap(halo, null, android.graphics.Rect(0, 0, out.width, out.height), soft)
                soft.alpha = 255
                c.drawBitmap(light, 0f, 0f, null)
            }
            val solid = Canvas(out)
            // The rest on top, straight into the same picture.
            val tmp = light
            painter.draw(tmp, t, false)
            solid.drawBitmap(tmp, 0f, 0f, null)
            return out
        }
    }

    /** The decorations laid over a video frame-for-frame (Media3 asks for the picture at each frame's time). */
    class DecorOverlay(theme: CelebrateThemes.Theme, frameW: Int, frameH: Int, amount: Double) : BitmapOverlay() {
        private val size = paintSize(frameW, frameH)
        private val frames = Frames(theme, size.first, size.second, amount)
        private val k = frameW / size.first.toFloat()
        private var lastUs = Long.MIN_VALUE
        private var last: Bitmap? = null
        override fun getBitmap(presentationTimeUs: Long): Bitmap {
            if (presentationTimeUs == lastUs) last?.let { return it }
            val b = frames.draw(presentationTimeUs / 1e6)
            lastUs = presentationTimeUs; last = b
            return b
        }
        override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings = OverlaySettings.Builder().setScale(k, k).build()
    }

    /** A frame of the video at [t] with the decorations and words on it, the way the saved video will look (for checks and previews). */
    fun still(base: Bitmap, theme: CelebrateThemes.Theme, t: Double, caption: Caption?, amount: Double = 1.0): Bitmap {
        val out = base.copy(Bitmap.Config.ARGB_8888, true)
        val (pw, ph) = paintSize(out.width, out.height)
        val decor = Frames(theme, pw, ph, amount).draw(t)
        val c = Canvas(out)
        c.drawBitmap(decor, null, android.graphics.Rect(0, 0, out.width, out.height), Paint(Paint.FILTER_BITMAP_FLAG))
        caption?.let { cap ->
            captionImage(cap, out.width)?.let { img ->
                val a = ((t - 0.15) / 0.6).coerceIn(0.0, 1.0)
                c.drawBitmap(img, cap.x * out.width - img.width / 2f, cap.y * out.height - img.height / 2f, Paint().apply { alpha = (a * 255).roundToInt() })
            }
        }
        return out
    }

    /**
     * Saves [uri] decorated for [theme] (sound kept), with live progress 0…1. [caption] null leaves the words off.
     * Null if the phone couldn't make it.
     */
    suspend fun make(ctx: Context, uri: Uri, theme: CelebrateThemes.Theme, amount: Double = 1.0, caption: Caption?,
                     progress: (Double) -> Unit = {}): File? {
        val duration = MediaEngine.videoDurationMs(ctx, uri) / 1000.0
        if (duration <= 0.05) return null
        val (w, h) = VideoEffects.size(ctx, uri, 1920)
        val layers = mutableListOf<TextureOverlay>(DecorOverlay(theme, w, h, amount))
        caption?.let { cap ->
            withContext(Dispatchers.Default) { captionImage(cap, w) }?.let { img ->
                // Fades in over the first moment, then stays.
                layers += TimedOverlay({ t -> img to ((t - 0.15) / 0.6).coerceIn(0.0, 1.0).toFloat() }, { 1f },
                    { (cap.x * 2 - 1) to (1 - cap.y * 2) }, w to h)
            }
        }
        val video = listOf<Effect>(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP), OverlayEffect(ImmutableList.copyOf(layers)))
        val edited = EditedMediaItem.Builder(com.handytools.app.tools.power.Hidden.film(ctx, uri)).setEffects(Effects(emptyList(), video)).build()
        val out = File(File(ctx.cacheDir, "celebrate").also { it.mkdirs() }, "Tenzy celebration ${System.currentTimeMillis()}.mp4")
        val ok = Reels.export(ctx, Composition.Builder(listOf(EditedMediaItemSequence(listOf(edited)))).build(), out, progress)
        return if (ok && out.length() > 0) out else { out.delete(); null }
    }

    /** The builder's "Decorate it for a celebration" step: [picked] theme id or typed words (empty = the next one coming up), [words] on top (empty = the greeting). */
    suspend fun forStep(ctx: Context, uri: Uri, picked: String?, words: String?, showWords: Boolean, greeting: (String) -> String,
                        progress: (Double) -> Unit = {}): File? {
        val theme = CelebrateThemes.forSetting(picked)
        val text = words.orEmpty().trim().ifEmpty { greeting(theme.greeting) }
        val (x, y) = CelebrateThemes.clearSpot(faces(ctx, uri))
        val cap = if (showWords) Caption(text, x = x, y = y) else null
        return make(ctx, uri, theme, 1.0, cap, progress)
    }
}
