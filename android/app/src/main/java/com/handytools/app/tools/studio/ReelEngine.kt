package com.handytools.app.tools.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The reel engine on Android (25 Dec rebuild, the iPhone's ReelMaker + ReelRenderer): the clips are read
 * (ReelAnalyzer), the edit planned (ReelDirector, the same numbers as the iPhone) and drawn with Media3: every shot
 * reframed around its faces and moving its style's way, speed ramps and slow motion piece by piece, the style's
 * colour, a flash or a warm bloom on the cuts that have one, an animated title and a soft ending. Android's
 * single-track editor can't show two shots at once, so the two-shot transitions are drawn as their one-shot look
 * (a slide or zoom landing for whips, a warm bloom for fades) — never a black dip.
 */
@androidx.annotation.OptIn(UnstableApi::class)
object ReelEngine {
    /** Why the last reel couldn't be made, in plain words. */
    @Volatile var lastProblem: String? = null

    data class Shape(val w: Int, val h: Int)
    val TALL = Shape(1080, 1920); val SQUARE = Shape(1080, 1080); val WIDE = Shape(1920, 1080)

    private fun dir(ctx: Context) = File(ctx.cacheDir, "reels").also { it.mkdirs() }

    /** The reel, read, edited and saved. Null with the reason in [lastProblem]. */
    suspend fun make(ctx: Context, sources: List<Uri>, styleId: String, seconds: Double? = null, shape: Shape = TALL, title: String? = null,
                     take: Int = 0, read: List<ReelAnalyzer.Source>? = null, progress: (Double) -> Unit = {}): File? {
        lastProblem = null
        val srcs = read ?: ReelAnalyzer.read(ctx, sources) { p -> progress(0.3 * p) }.let { (s, skipped) ->
            if (s.isEmpty()) { lastProblem = "None of the ${sources.size} clips could be opened. Try saving them to the gallery again, then pick them."; return null }
            if (skipped > 0) lastProblem = "$skipped clip(s) couldn't be opened and were left out."
            s
        }
        val st = ReelStyle.style(ReelStyle.legacy(styleId))
        val given = srcs.sumOf { if (it.facts.photo) 2.5 else min(it.facts.length, 20.0) }
        val want = seconds ?: min(45.0, max(10.0, given * 0.75))
        val beats = ReelDirector.Beats.steady(60 / st.bpm, seconds = want + 8)
        val t = title?.trim()?.takeIf { it.isNotEmpty() }
        val plan = ReelDirector.plan(srcs.map { it.facts }, st, beats, want, take, t != null)
            ?: run { lastProblem = "The edit couldn't be planned from these clips."; return null }
        progress(0.32)
        val reelEnd = plan.shots.last().end
        val track = withContext(Dispatchers.Default) { Synth.track(st.music, reelEnd, st.bpm) }
        val music = File(dir(ctx), "music-${System.nanoTime()}.wav")
        withContext(Dispatchers.IO) { music.writeBytes(Synth.wav(fadeOut(track.samples.copyOf((plan.total * Synth.RATE).toInt()), 1.6))) }

        val items = mutableListOf<EditedMediaItem>()
        plan.shots.forEachIndexed { i, s ->
            val src = srcs[s.clip]
            var at = s.from
            var reelAt = s.start
            val pieces = s.pieces.toMutableList()
            // The last shot carries on, slowing, while the final hit rings.
            if (i == plan.shots.lastIndex) pieces += ReelDirector.Piece(min(0.7, max(0.05, src.facts.length - (s.from + s.sourceLength))), plan.total - reelEnd)
            for (p in pieces) {
                if (p.lasts <= 0.001) continue
                val len = min(p.source, max(0.05, src.facts.length - at))
                val from = min(at, max(0.0, src.facts.length - len))
                val clip = MediaItem.Builder().setUri(src.uri).setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs((from * 1000).toLong()).setEndPositionMs(((from + len) * 1000).toLong()).build()).build()
                val fx = mutableListOf<Effect>()
                val speed = len / p.lasts
                if (abs(speed - 1) > 0.01) fx += SpeedChangeEffect(speed.toFloat())
                val startInReel = reelAt
                fx += MatrixTransformation { us -> frameMatrix(s, src.facts, shape, plan, startInReel + us / 1e6) }
                fx += Presentation.createForWidthAndHeight(shape.w, shape.h, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)
                items += EditedMediaItem.Builder(clip).setRemoveAudio(true).setEffects(Effects(emptyList(), fx)).build()
                at += p.source; reelAt += p.lasts
            }
        }
        val sound = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(music))).build()
        val composition = Composition.Builder(listOf(EditedMediaItemSequence(items), EditedMediaItemSequence(listOf(sound))))
            .setEffects(Effects(emptyList(), grade(st) + overlays(st, plan, shape, t, t ?: endLine())))
            .build()
        val out = File(dir(ctx), "Tenzy reel ${System.currentTimeMillis()}.mp4")
        val ok = Reels.export(ctx, composition, out) { p -> progress(0.35 + 0.65 * p) }
        music.delete()
        progress(1.0)
        if (!ok || out.length() == 0L) { out.delete(); lastProblem = "Saving the reel stopped part-way. Tap Make again — your clips and settings are kept."; return null }
        return out
    }

    fun endLine(d: Date = Date()): String = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(d)

    fun fadeOut(x: FloatArray, seconds: Double): FloatArray {
        val n = (seconds * Synth.RATE).toInt().coerceAtMost(x.size)
        for (i in 0 until n) x[x.size - n + i] *= (1f - i.toFloat() / n)
        return x
    }

    /**
     * The shot's reframing at reel time [t], as a matrix on the clip's frame before it is cropped to the reel's shape
     * (normalised device coordinates, y up): the director's crop around the faces, its zoom and nudge, and a slide or
     * zoom landing for the transitions that need one.
     */
    fun frameMatrix(s: ReelDirector.Shot, c: ReelDirector.Clip, shape: Shape, plan: ReelDirector.Plan, t: Double): Matrix {
        val z = ReelDirector.zoom(s, t, plan.beats)
        val box = ReelDirector.crop(c.w, c.h, shape.w.toDouble(), shape.h.toDouble(), s.focusX, s.focusY, s.faces, 1.0)
        val (nx, ny) = ReelDirector.nudge(s, t)
        // What Presentation's crop would show by itself: the middle, at this share of the clip.
        val aIn = c.w / c.h; val aOut = shape.w.toDouble() / shape.h
        val shownW = min(1.0, aOut / aIn) * c.w
        var k = shownW / box.w * z
        var cx = box.midX + nx * box.w; var cy = box.midY + ny * box.h
        // Keep the zoomed window inside the picture.
        val halfW = c.w * min(1.0, aOut / aIn) / k / 2; val halfH = c.h * min(1.0, aIn / aOut) / k / 2
        cx = cx.coerceIn(halfW, c.w - halfW); cy = cy.coerceIn(halfH, c.h - halfH)
        var tx = -((cx / c.w) * 2 - 1); var ty = (cy / c.h) * 2 - 1
        // The arrival of a whip, slide or zoom blur, on the incoming shot alone.
        val dt = t - s.start
        val land = s.overlap.coerceAtLeast(0.2)
        if (dt in 0.0..land) {
            val e = 1 - ReelMath.ease(dt / land)
            when (s.transition) {
                ReelTransition.WHIP -> tx += 2.0 * e / k
                ReelTransition.SLIDE -> ty -= 2.0 * e / k
                ReelTransition.ZOOMBLUR -> k *= 1 + 0.3 * e
                else -> {}
            }
        }
        return Matrix().apply { setTranslate(tx.toFloat(), ty.toFloat()); postScale(k.toFloat(), k.toFloat()) }
    }

    /** The style's colour: saturation and contrast only ever up (never washed out), warmth by red and blue. */
    fun grade(st: ReelStyle): List<Effect> {
        val out = mutableListOf<Effect>()
        val sat = ((st.saturation - 1) * 120 + st.vibrance * 20).toFloat().coerceIn(0f, 60f)
        if (sat > 0.5f) out += HslAdjustment.Builder().adjustSaturation(sat).build()
        if (st.contrast > 1.001) out += Contrast(((st.contrast - 1) * 1.5).toFloat().coerceIn(0f, 0.5f))
        if (st.warmth != 0.0) { val k = (st.warmth / 1000 * 0.045).toFloat(); out += RgbAdjustment.Builder().setRedScale(1 + k).setGreenScale(1 + k / 4).setBlueScale(1 - k).build() }
        return out
    }

    /** The flashes and blooms on cuts, the vignette, the title and the ending. */
    fun overlays(st: ReelStyle, plan: ReelDirector.Plan, shape: Shape, title: String?, end: String): List<Effect> {
        val layers = mutableListOf<TextureOverlay>()
        val white = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val warm = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(255, 230, 190)) }
        val big = max(shape.w, shape.h) / 4f * 4f
        fun flashAt(t: Double): Pair<Bitmap, Float>? {
            for (s in plan.shots) {
                val dt = t - s.start
                when {
                    s.transition == ReelTransition.FLASH && dt in 0.0..0.28 -> return white to (0.75 * (1 - dt / 0.28)).toFloat()
                    (s.transition == ReelTransition.CROSSFADE || s.transition == ReelTransition.GLOW) && abs(dt) < s.overlap / 2 ->
                        return warm to ((if (s.transition == ReelTransition.GLOW) 0.5 else 0.3) * sin(PI * (dt / s.overlap + 0.5))).toFloat()
                    s.transition == ReelTransition.ZOOMBLUR && dt in 0.0..0.2 -> return white to (0.3 * (1 - dt / 0.2)).toFloat()
                }
                val f = s.freezeAt
                if (f != null && t >= f && t - f < 0.18) return white to (0.6 * (1 - (t - f) / 0.18)).toFloat()
            }
            return null
        }
        layers += TimedOverlay({ flashAt(it) }, { big })
        if (st.vignette > 0) layers += BitmapOverlay.createStaticBitmapOverlay(vignette(shape, st.vignette))
        // The ending: the picture softly dims a little (never to black) behind the closing words.
        val dim = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.argb(255, 10, 10, 14)) }
        layers += TimedOverlay({ t -> if (t >= plan.endFrom) dim to (0.28 * ReelMath.ease((t - plan.endFrom) / 0.9)).toFloat() else null }, { big })
        val endPic = words(end, st, min(shape.w, shape.h), false)
        layers += TimedOverlay({ t -> if (t >= plan.endFrom + 0.25) endPic to ReelMath.ease((t - plan.endFrom - 0.25) / 0.6).toFloat() else null },
            { t -> (0.94 + 0.06 * ReelMath.ease((t - plan.endFrom - 0.25) / 0.6)).toFloat() })
        if (title != null && plan.titleFrom != null && plan.titleTo != null) {
            val pic = words(title, st, min(shape.w, shape.h), true)
            val from = plan.titleFrom; val to = plan.titleTo
            val y = if ((plan.shots.firstOrNull()?.focusY ?: 0.4) > 0.55) 0.6f else -0.56f
            layers += TimedOverlay({ t ->
                if (t < from || t > to) null else {
                    val a = ReelMath.titleAlpha(st.title, t - from, to - t)
                    pic to a.toFloat()
                }
            }, { t -> ReelMath.titleScale(st.title, t - from).toFloat() }, { t -> 0f to (y + ReelMath.titleRise(st.title, t - from).toFloat()) })
        }
        return listOf(OverlayEffect(ImmutableList.copyOf(layers)))
    }

    fun vignette(shape: Shape, k: Double): Bitmap {
        val b = Bitmap.createBitmap(shape.w / 2, shape.h / 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(b.width / 2f, b.height / 2f, max(b.width, b.height) * 0.72f, intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb((150 * k).toInt(), 0, 0, 0)),
            floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, b.width.toFloat(), b.height.toFloat(), p)
        return Bitmap.createScaledBitmap(b, shape.w, shape.h, true)
    }

    /** A title in the style's colour with a soft shadow (or glow), drawn once. */
    fun words(text: String, st: ReelStyle, side: Int, big: Boolean): Bitmap {
        var size = side * if (big) 0.105f else 0.075f
        if (text.length > 18) size *= max(0.55f, 18f / text.length)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = (0xFF000000 or st.titleColor).toInt(); textSize = size
            typeface = when (st.title) { ReelTitleStyle.FADE, ReelTitleStyle.GLOW -> Typeface.create(Typeface.SERIF, Typeface.BOLD); ReelTitleStyle.TYPEWRITER -> Typeface.MONOSPACE; else -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
            if (st.title == ReelTitleStyle.GLOW) setShadowLayer(size * 0.5f, 0f, 0f, color) else setShadowLayer(size * 0.2f, 0f, size * 0.05f, Color.argb(150, 0, 0, 0))
            letterSpacing = if (st.id == "cinematic" || st.id == "travel") 0.12f else 0f
        }
        val shown = if (st.id == "travel" || st.id == "sports") text.uppercase() else text
        val maxW = (side * 0.86f).toInt()
        val layout = StaticLayout.Builder.obtain(shown, 0, shown.length, paint, maxW).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
        val pad = (size * 0.7f).toInt()
        val b = Bitmap.createBitmap(maxW + pad * 2, layout.height + pad * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.translate(pad.toFloat(), pad.toFloat()); layout.draw(c)
        return b
    }
}

/** Small pure helpers for the engine (tested). */
object ReelMath {
    fun ease(x: Double): Double { val u = x.coerceIn(0.0, 1.0); return u * u * (3 - 2 * u) }
    fun titleAlpha(s: ReelTitleStyle, dt: Double, left: Double): Double {
        val out = (left / 0.3).coerceIn(0.0, 1.0)
        val inA = when (s) { ReelTitleStyle.POP -> dt / 0.12; ReelTitleStyle.STAMP -> dt / 0.08; ReelTitleStyle.SLIDE -> ease(dt / 0.45); ReelTitleStyle.TYPEWRITER -> dt / 0.3
            ReelTitleStyle.FADE -> ease(dt / 0.6); ReelTitleStyle.GLOW -> ease(dt / 0.7) }
        return inA.coerceIn(0.0, 1.0) * out
    }
    fun titleScale(s: ReelTitleStyle, dt: Double): Double = when (s) {
        ReelTitleStyle.POP -> { val u = (dt / 0.4).coerceIn(0.0, 1.0); if (u < 1) min(1.1, 0.6 + 0.5 * sin(u * PI * 0.75) / sin(PI * 0.75)) else 1.0 }
        ReelTitleStyle.STAMP -> 1.8 - 0.8 * (dt / 0.18).coerceIn(0.0, 1.0)
        ReelTitleStyle.FADE -> 1 + 0.04 * min(1.0, dt / 3)
        ReelTitleStyle.GLOW -> 0.96 + 0.04 * ease(dt / 0.7)
        else -> 1.0
    }
    fun titleRise(s: ReelTitleStyle, dt: Double): Double = if (s == ReelTitleStyle.SLIDE) -0.12 * (1 - ease(dt / 0.45)) else 0.0
}
