package com.handytools.app.tools.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.common.Effect
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.TextureOverlay
import com.handytools.app.I18n
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Time Machine on Android (the iPhone's Engines/TimeMachine.swift): the video as if it was filmed in another time —
 * a 1920s silent film, the Wild West, 1950s Technicolor, a 1970s home movie, a 1980s VHS tape, Breaking News or a
 * documentary. Its colour is graded on the GPU (Media3); its film (flicker, scratches, grain, tracking lines, the home
 * projector's rounded gate) and its cards (title card, WANTED poster, PLAY and the date, the news banner and ticker,
 * the name on screen) are pictures drawn once and laid over the video by time. The timings are the iPhone's, and
 * unit-tested to match.
 */
@androidx.annotation.OptIn(UnstableApi::class)
object TimeMachine {
    data class Era(val id: String, val name: String, val emoji: String, val words: String, val fallback: String)

    val eras = listOf(
        Era("none", "Today", "⚪️", "", ""),
        Era("silent", "1920s silent film", "🎩", "The title card", "A Picture in One Reel"),
        Era("western", "Wild West", "🤠", "The name on the WANTED poster", "The Kid"),
        Era("technicolor", "1950s Technicolor", "🍭", "", ""),
        Era("homemovie", "1970s home movie", "📽️", "", ""),
        Era("vhs", "1980s VHS", "📼", "", ""),
        Era("news", "Breaking News", "📺", "The news ticker", "Local legend does it again"),
        Era("doc", "Documentary", "🎥", "The name on screen", "A remarkable life"),
    )

    fun era(id: String?): Era? = eras.firstOrNull { it.id == (id ?: "none") && it.id != "none" }

    /** Silent films ran fast. */
    fun speed(id: String?): Double = if (id == "silent") 1.35 else 1.0

    /** A silent film is silent: the video's own sound goes (music the person picks stays). */
    fun music(id: String?, music: String): String = if (id == "silent" && music == "original") "none" else music

    /** The words that go on the video for this era: the person's, or the era's own when they gave none. "" for none. */
    fun text(id: String?, given: String?, translate: (String) -> String = { it }): String {
        val e = era(id) ?: return ""
        if (e.words.isEmpty()) return ""
        val t = given?.trim().orEmpty()
        return t.ifEmpty { translate(e.fallback) }
    }

    fun note(id: String?): String = when (id ?: "none") {
        "silent" -> "Black and white, a flickering projector, scratches and dust. It plays faster and silent, like the real thing — add music if you like. Starts with your title card."
        "western" -> "An old sepia print with worn edges. The last moment freezes into a WANTED poster."
        "technicolor" -> "The rich, candy colours of a 1950s picture."
        "homemovie" -> "Faded warm colours, the rounded corners of a home projector, and light leaking in."
        "vhs" -> "Tracking lines, colours bleeding, PLAY ▶ and a date stamp, like a tape from 1987."
        "news" -> "A red BREAKING NEWS banner, your words on the ticker and a LIVE sign."
        "doc" -> "A film grade, wide-screen bars and your name on screen."
        else -> "Send your video back in time. Pick an era."
    }

    // MARK: pure timings (the iPhone's)

    fun noise(n: Int): Double { val x = sin(n * 12.9898 + 78.233) * 43758.5453; return (x - floor(x)) * 2 - 1 }
    fun filmFrame(t: Double): Int = floor(t * 18).toInt()
    fun titleCard(t: Double, duration: Double): Double = when {
        duration < 3 -> 0.0
        t < 1.2 -> 1.0
        else -> max(0.0, 1 - (t - 1.2) / 0.4)
    }
    fun freezeAt(duration: Double): Double? = if (duration >= 4) duration - 2.2 else null
    fun tickerShift(t: Double, width: Double, speed: Double): Double {
        if (width <= 1) return 0.0
        val d = max(0.0, t) * speed
        return d - floor(d / width) * width
    }
    fun lowerThird(duration: Double): Pair<Double, Double> {
        val start = min(1.0, duration * 0.15)
        return start to min(start + 5, max(start + 1, duration - 0.4))
    }
    fun vhsStamp(cal: Calendar): String {
        val months = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
        return "${months[cal.get(Calendar.MONTH)]} ${cal.get(Calendar.DAY_OF_MONTH)} 1987"
    }

    // MARK: colour

    fun colour(id: String?, amount: Float): List<Effect> {
        val a = amount.coerceIn(0f, 1f)
        return when (id) {
            "silent" -> listOf(RgbFilter.createGrayscaleFilter(), Contrast(0.3f + 0.15f * a), RgbAdjustment.Builder().setGreenScale(0.985f).setBlueScale(0.94f).build())
            "western" -> listOf(RgbFilter.createGrayscaleFilter(), RgbAdjustment.Builder().setRedScale(1.14f).setGreenScale(0.93f).setBlueScale(0.64f).build(), Contrast(0.15f + 0.1f * a))
            "technicolor" -> listOf(HslAdjustment.Builder().adjustSaturation(35f + 25f * a).build(), RgbAdjustment.Builder().setRedScale(1.06f).setGreenScale(0.98f).setBlueScale(1.03f).build(), Contrast(0.15f))
            "homemovie" -> listOf(HslAdjustment.Builder().adjustSaturation(-28f).build(), RgbAdjustment.Builder().setRedScale(1.05f).setBlueScale(0.84f).build(), Contrast(-0.18f))
            "vhs" -> listOf(HslAdjustment.Builder().adjustSaturation(22f).build(), RgbAdjustment.Builder().setBlueScale(1.06f).build(), Contrast(0.08f))
            "news" -> listOf(HslAdjustment.Builder().adjustSaturation(8f).build(), Contrast(0.08f))
            "doc" -> listOf(HslAdjustment.Builder().adjustSaturation(-18f).build(), RgbAdjustment.Builder().setRedScale(1.03f).setBlueScale(0.95f).build(), Contrast(0.15f))
            else -> emptyList()
        }
    }

    // MARK: the pictures laid over the video

    /** The era's film (under the person's words) and its cards (over everything), for a [w]×[h] video [d] seconds long. */
    class Layers(val film: List<TextureOverlay>, val cards: List<TextureOverlay>)

    fun layers(ctx: Context, source: android.net.Uri, id: String?, given: String?, amount: Float, w: Int, h: Int, d: Double): Layers {
        val e = era(id) ?: return Layers(emptyList(), emptyList())
        val a = amount.coerceIn(0f, 1f).toDouble()
        val text = text(e.id, given) { I18n.t(it) }
        val film = mutableListOf<TextureOverlay>()
        val cards = mutableListOf<TextureOverlay>()
        val hw = max(2, w / 2); val hh = max(2, h / 2)
        fun cycle(frames: List<Bitmap>, perSecond: Double) = TimedOverlay({ t -> frames[(floor(t * perSecond).toInt()).mod(frames.size)] to 1f }, { 2f })
        fun still(b: Bitmap) = BitmapOverlay.createStaticBitmapOverlay(b)
        when (e.id) {
            "silent" -> {
                film += cycle((0 until 6).map { filmPicture(hw, hh, it, a, scratches = 3, dust = 7, flicker = 0.09 * a, grainAlpha = 34) }, 18.0)
                film += still(vignette(w, h, 170))
                val card = titleCardPicture(text, w, h)
                cards += TimedOverlay({ t -> titleCard(t, d).takeIf { it > 0 }?.let { card to it.toFloat() } })
            }
            "western" -> {
                film += cycle((0 until 6).map { filmPicture(hw, hh, it + 400, a * 0.7, scratches = 2, dust = 5, flicker = 0.05 * a, grainAlpha = 48) }, 18.0)
                film += still(wornEdges(w, h))
                freezeAt(d)?.let { at ->
                    val frame = grab(ctx, source, at, w, h)
                    if (frame != null) {
                        val poster = wantedPoster(sepia(frame), text, w, h)
                        cards += TimedOverlay({ t -> if (t < at) null else poster to (1 - (1 - min(1.0, (t - at) / 0.35)).pow(3)).toFloat() })
                    }
                }
            }
            "technicolor" -> {
                film += still(glow(w, h, a))
                film += cycle((0 until 4).map { grain(hw, hh, 20L + it, 14) }, 24.0)
            }
            "homemovie" -> {
                film += still(milky(w, h))
                film += cycle((0 until 4).map { grain(hw, hh, 40L + it, 30) }, 24.0)
                val leak = leakPicture(w, h)
                film += TimedOverlay({ t -> leak to ((0.45 + 0.4 * a) * (0.6 + 0.4 * abs(sin(t * 0.9)))).toFloat().coerceIn(0f, 1f) })
                film += still(roundedGate(w, h))
            }
            "vhs" -> {
                film += still(scanLines(w, h, a))
                val band = trackingBand(w, max(4, (h * 0.07).toInt()), a)
                film += TimedOverlay(
                    { t -> val p = (t % 4.5) / 1.4; if (p < 1) band to 1f else null },
                    { 1f },
                    { t -> val p = (t % 4.5) / 1.4; 0f to (-1 + 2 * (p * 1.1 - 0.035)).toFloat() },
                    w to h,
                )
                val strip = (0 until 4).map { trackingBand(w, max(2, (h * 0.012).toInt()), 1.0, seed = 90 + it) }
                film += TimedOverlay({ t -> strip[floor(t * 30).toInt().mod(4)] to 1f }, { 1f }, { _ -> 0f to (-1 + 0.012).toFloat() }, w to h)
                val play = osd("PLAY ▶", w, h, right = false)
                cards += TimedOverlay({ t -> if (t < 4 && (t < 2 || floor(t * 2).toInt() % 2 == 0)) play to 1f else null })
                cards += still(osd(vhsStamp(Calendar.getInstance()), w, h, right = true))
            }
            "news" -> {
                val on = liveBug(w, h, true); val off = liveBug(w, h, false)
                cards += TimedOverlay({ t -> (if (floor(t * 1.6).toInt() % 2 == 0) on else off) to 1f })
                val banner = newsBanner(w, h)
                fun slide(t: Double): Double { val p = ((t - 0.3) / 0.5).coerceIn(0.0, 1.0); return 1 - (1 - p).pow(3) }
                cards += TimedOverlay({ t -> if (slide(t) > 0) banner to 1f else null }, { 1f }, { t -> (-2 * (1 - slide(t))).toFloat() to 0f }, w to h)
                val strip = tickerRect(w, h)
                val words = tickerWords(text, strip.height())
                val tw = words.width
                val row = Bitmap.createBitmap(tw * (w / tw + 2), words.height, Bitmap.Config.ARGB_8888).also { b ->
                    val c = Canvas(b); var x = 0; while (x < b.width) { c.drawBitmap(words, x.toFloat(), 0f, null); x += tw }
                }
                val short = min(w, h).toDouble()
                val yNdc = (-1 + 2 * (strip.centerY().toDouble() / h)).toFloat()
                cards += TimedOverlay({ t -> if (slide(t) > 0) row to 1f else null }, { 1f }, { t ->
                    val left = w * 0.02 - tickerShift(t, tw.toDouble(), short * 0.28) - w * (1 - slide(t))
                    val centre = left + row.width / 2.0
                    (-1 + 2 * centre / w).toFloat() to yNdc
                }, w to h)
            }
            "doc" -> {
                film += cycle((0 until 4).map { grain(hw, hh, 60L + it, 16) }, 24.0)
                film += still(vignette(w, h, 90))
                film += still(letterbox(w, h))
                val name = nameCard(text, w, h)
                val (start, end) = lowerThird(d)
                cards += TimedOverlay({ t ->
                    if (t < start || t > end) null else {
                        val k = min(min(1.0, (t - start) / 0.45), min(1.0, (end - t) / 0.45))
                        name to (1 - (1 - k).pow(3)).toFloat()
                    }
                })
            }
        }
        return Layers(film, cards)
    }

    /** Where the ticker runs, in pixels from the bottom (as the iPhone's). */
    fun tickerRect(w: Int, h: Int): RectF {
        val short = min(w, h).toFloat()
        val th = short * 0.065f
        val bottom = if (h > w) h * 0.11f else short * 0.04f
        return RectF(0f, bottom, w.toFloat(), bottom + th)
    }

    // MARK: drawing

    private fun bitmap(w: Int, h: Int, draw: (Canvas, Paint) -> Unit): Bitmap =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { draw(Canvas(it), Paint(Paint.ANTI_ALIAS_FLAG)) }

    /** One frame of old film: the lamp's flicker, scratches, dust and grain. */
    fun filmPicture(w: Int, h: Int, n: Int, a: Double, scratches: Int, dust: Int, flicker: Double, grainAlpha: Int): Bitmap = bitmap(w, h) { c, p ->
        c.drawBitmap(grain(w, h, 1000L + n, grainAlpha), 0f, 0f, null)
        val f = noise(n)
        p.color = if (f > 0) Color.argb((255 * flicker * f).toInt().coerceIn(0, 255), 255, 255, 255) else Color.argb((255 * flicker * -f).toInt().coerceIn(0, 255), 0, 0, 0)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        for (i in 0 until scratches) {
            if (noise(n * 13 + i * 31) <= 0.15) continue
            val x = w * (0.5 + 0.48 * noise(n * 17 + i * 7)).toFloat()
            val sw = max(1f, w * (0.0015f + 0.0015f * abs(noise(n * 5 + i)).toFloat()))
            val light = noise(n * 3 + i * 11) > 0
            p.color = Color.argb((255 * (0.25 + 0.35 * a)).toInt(), if (light) 255 else 0, if (light) 255 else 0, if (light) 240 else 0)
            val top = h * (0.5 * abs(noise(n * 19 + i))).toFloat()
            c.drawRect(x, top, x + sw, h.toFloat(), p)
        }
        for (i in 0 until dust) {
            if (noise(n * 29 + i * 3) <= -0.1) continue
            val cx = w * (0.5 + 0.5 * noise(n * 37 + i * 13)).toFloat(); val cy = h * (0.5 + 0.5 * noise(n * 41 + i * 17)).toFloat()
            val rr = min(w, h) * (0.003 + 0.006 * abs(noise(n * 43 + i))).toFloat()
            val v = if (noise(n * 47 + i) > -0.4) 0 else 255
            p.color = Color.argb((255 * (0.55 + 0.35 * a)).toInt(), v, v, v)
            c.drawOval(cx - rr, cy - rr * 0.8f, cx + rr, cy + rr * 0.8f, p)
        }
    }

    private fun grain(w: Int, h: Int, seed: Long, alpha: Int): Bitmap {
        val r = SeededRandom(seed)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        b.setPixels(IntArray(w * h) { val v = (r.next() * 255).toInt(); Color.argb(alpha, v, v, v) }, 0, w, 0, 0, w, h)
        return b
    }

    private fun vignette(w: Int, h: Int, edge: Int): Bitmap = bitmap(w, h) { c, p ->
        p.shader = RadialGradient(w / 2f, h / 2f, max(w, h) * 0.62f, intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(edge, 0, 0, 0)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    }

    private fun wornEdges(w: Int, h: Int): Bitmap = bitmap(w, h) { c, p ->
        p.shader = RadialGradient(w / 2f, h / 2f, max(w, h) * 0.72f, intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(200, 70, 40, 15)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null
        val s = min(w, h).toFloat()
        for (i in 0 until 60) {
            val along = (0.5 + 0.5 * noise(i * 7 + 3)).toFloat(); val depth = abs(noise(i * 13 + 5)).toFloat() * s * 0.05f
            val r = s * (0.01f + 0.03f * abs(noise(i * 19 + 1)).toFloat())
            val (x, y) = when (i % 4) { 0 -> along * w to depth; 1 -> along * w to h - depth; 2 -> depth to along * h; else -> w - depth to along * h }
            p.color = Color.argb((255 * (0.25 + 0.35 * abs(noise(i * 23)))).toInt(), 75, 42, 15)
            c.drawOval(x - r, y - r * 0.8f, x + r, y + r * 0.8f, p)
        }
    }

    private fun glow(w: Int, h: Int, a: Double): Bitmap = bitmap(w, h) { c, p ->
        p.shader = RadialGradient(w / 2f, h * 0.42f, max(w, h) * 0.7f, intArrayOf(Color.argb((40 + 40 * a).toInt(), 255, 236, 215), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    }

    /** Faded film has no true black: a warm, milky veil. */
    private fun milky(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.argb(34, 150, 122, 95)) }

    private fun leakPicture(w: Int, h: Int): Bitmap = bitmap(w, h) { c, p ->
        p.shader = RadialGradient(w * 0.15f, h * 0.1f, max(w, h) * 0.55f, intArrayOf(Color.argb(160, 255, 115, 40), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = RadialGradient(w * 0.92f, h * 0.55f, max(w, h) * 0.4f, intArrayOf(Color.argb(110, 255, 160, 75), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    }

    /** Black outside the home projector's rounded gate. */
    fun roundedGate(w: Int, h: Int): Bitmap = bitmap(w, h) { c, p ->
        val s = min(w, h).toFloat()
        val path = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW)
            addRoundRect(RectF(s * 0.035f, s * 0.035f, w - s * 0.035f, h - s * 0.035f), s * 0.09f, s * 0.09f, Path.Direction.CW)
        }
        p.color = Color.BLACK
        c.drawPath(path, p)
    }

    private fun scanLines(w: Int, h: Int, a: Double): Bitmap = bitmap(w, h) { c, p ->
        p.color = Color.argb((30 + 40 * a).toInt(), 0, 0, 0)
        val step = max(3f, min(w, h) / 130f)
        var y = 0f
        while (y < h) { c.drawRect(0f, y, w.toFloat(), y + step / 2, p); y += step }
    }

    /** A strip of fizzing white specks and slipped lines. */
    private fun trackingBand(w: Int, h: Int, a: Double, seed: Int = 7): Bitmap {
        val r = SeededRandom(seed.toLong())
        val px = IntArray(w * h) { val v = r.next(); if (v > 0.78) Color.argb((255 * (0.3 + 0.5 * a)).toInt(), 255, 255, 255) else Color.argb(40, 0, 0, 0) }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.setPixels(px, 0, w, 0, 0, w, h) }
    }

    private fun letterbox(w: Int, h: Int): Bitmap = bitmap(w, h) { c, p ->
        p.color = Color.BLACK
        val bar = if (h > w) h * 0.1f else max(0f, (h - w / 2.39f) / 2)
        c.drawRect(0f, 0f, w.toFloat(), bar, p); c.drawRect(0f, h - bar, w.toFloat(), h.toFloat(), p)
    }

    private fun serif(bold: Boolean = true) = Typeface.create(Typeface.SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)

    /** Text in a box, shrunk to fit, centred vertically. */
    private fun drawText(c: Canvas, text: String, box: RectF, paint: TextPaint, start: Float, align: Layout.Alignment = Layout.Alignment.ALIGN_CENTER) {
        var size = start
        var l: StaticLayout
        do {
            paint.textSize = size
            l = StaticLayout.Builder.obtain(text, 0, text.length, paint, max(1, box.width().toInt())).setAlignment(align).build()
            size *= 0.9f
        } while (l.height > box.height() && size > 8f)
        c.save(); c.translate(box.left, box.centerY() - l.height / 2f); l.draw(c); c.restore()
    }

    fun titleCardPicture(text: String, w: Int, h: Int): Bitmap = bitmap(w, h) { c, p ->
        val s = min(w, h).toFloat()
        c.drawColor(Color.rgb(10, 10, 10))
        p.style = Paint.Style.STROKE; p.color = Color.rgb(235, 235, 235)
        val outer = RectF(s * 0.07f, s * 0.07f, w - s * 0.07f, h - s * 0.07f)
        p.strokeWidth = max(2f, s * 0.008f); c.drawRect(outer, p)
        p.strokeWidth = max(1f, s * 0.003f); c.drawRect(RectF(outer.left + s * 0.022f, outer.top + s * 0.022f, outer.right - s * 0.022f, outer.bottom - s * 0.022f), p)
        p.style = Paint.Style.FILL
        for ((x, y) in listOf(outer.left to outer.top, outer.right to outer.top, outer.left to outer.bottom, outer.right to outer.bottom)) {
            val d = s * 0.022f
            c.drawPath(Path().apply { moveTo(x, y - d); lineTo(x + d, y); lineTo(x, y + d); lineTo(x - d, y); close() }, p)
        }
        val box = RectF(outer.left + s * 0.09f, outer.top + s * 0.12f, outer.right - s * 0.09f, outer.bottom - s * 0.12f)
        drawText(c, text, box, TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = serif(); color = Color.rgb(242, 242, 242) }, s * 0.11f)
        c.drawRect(w / 2f - s * 0.12f, box.bottom - s * 0.02f, w / 2f + s * 0.12f, box.bottom - s * 0.02f + max(1f, s * 0.003f), p)
    }

    /** A frame of the source at [t] seconds, cropped to fill [w]×[h]. */
    private fun grab(ctx: Context, source: Uri, t: Double, w: Int, h: Int): Bitmap? = runCatching {
        val m = MediaMetadataRetriever()
        try {
            m.setDataSource(ctx, source)
            val f = m.getFrameAtTime((t * 1e6).toLong(), MediaMetadataRetriever.OPTION_CLOSEST) ?: return@runCatching null
            val k = max(w.toFloat() / f.width, h.toFloat() / f.height)
            val sw = (w / k).toInt().coerceAtMost(f.width); val sh = (h / k).toInt().coerceAtMost(f.height)
            val src = Rect((f.width - sw) / 2, (f.height - sh) / 2, (f.width - sw) / 2 + sw, (f.height - sh) / 2 + sh)
            bitmap(w, h) { c, p -> p.isFilterBitmap = true; c.drawBitmap(f, src, Rect(0, 0, w, h), p) }
        } finally { m.release() }
    }.getOrNull()

    private fun sepia(b: Bitmap): Bitmap = bitmap(b.width, b.height) { c, p ->
        val m = ColorMatrix().apply { setSaturation(0f) }
        m.postConcat(ColorMatrix(floatArrayOf(1.12f, 0f, 0f, 0f, 14f, 0f, 0.92f, 0f, 0f, 8f, 0f, 0f, 0.64f, 0f, 2f, 0f, 0f, 0f, 1f, 0f)))
        p.colorFilter = ColorMatrixColorFilter(m)
        c.drawBitmap(b, 0f, 0f, p)
    }

    fun wantedPoster(photo: Bitmap, name: String, w: Int, h: Int): Bitmap = bitmap(w, h) { c, p ->
        val s = min(w, h).toFloat(); val tall = h > w
        c.drawColor(Color.rgb(230, 207, 158))
        p.shader = RadialGradient(w / 2f, h / 2f, max(w, h) * 0.72f, intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(180, 115, 72, 26)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p); p.shader = null
        for (i in 0 until 220) {
            val x = w * (0.5 + 0.5 * noise(i * 3 + 1)).toFloat(); val y = h * (0.5 + 0.5 * noise(i * 5 + 2)).toFloat()
            val r = s * (0.001f + 0.003f * abs(noise(i * 7)).toFloat())
            p.color = Color.argb((255 * (0.15 + 0.3 * abs(noise(i * 11)))).toInt(), 102, 64, 26); c.drawCircle(x, y, r, p)
        }
        val ink = Color.rgb(51, 31, 15)
        val m = s * 0.06f
        val top = if (tall) h * 0.08f else m
        val wanted = RectF(m, top, w - m, top + s * (if (tall) 0.2f else 0.17f))
        drawText(c, "WANTED", wanted, TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = serif(); color = ink; letterSpacing = 0.08f }, s * 0.22f)
        val doa = RectF(m, wanted.bottom, w - m, wanted.bottom + s * 0.07f)
        drawText(c, "DEAD OR ALIVE", doa, TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = serif(); color = ink; letterSpacing = 0.06f }, s * 0.06f)
        val bottomBlock = s * (if (tall) 0.3f else 0.24f)
        val area = RectF(m * 1.5f, doa.bottom + s * 0.03f, w - m * 1.5f, h - bottomBlock - (if (tall) h * 0.05f else m * 0.5f))
        val k = min(area.width() / photo.width, area.height() / photo.height)
        val pr = RectF(area.centerX() - photo.width * k / 2, area.centerY() - photo.height * k / 2, area.centerX() + photo.width * k / 2, area.centerY() + photo.height * k / 2)
        c.drawBitmap(photo, null, pr, Paint(Paint.FILTER_BITMAP_FLAG))
        p.style = Paint.Style.STROKE; p.color = ink; p.strokeWidth = max(2f, s * 0.012f)
        c.drawRect(pr.left - s * 0.008f, pr.top - s * 0.008f, pr.right + s * 0.008f, pr.bottom + s * 0.008f, p); p.style = Paint.Style.FILL
        val nameR = RectF(m, pr.bottom + s * 0.03f, w - m, pr.bottom + s * 0.14f)
        drawText(c, name.uppercase(), nameR, TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = serif(); color = ink }, s * 0.09f)
        val reward = RectF(m, nameR.bottom + s * 0.005f, w - m, nameR.bottom + s * 0.085f)
        drawText(c, "REWARD $5,000", reward, TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = serif(); color = Color.rgb(140, 26, 13); letterSpacing = 0.04f }, s * 0.065f)
    }

    fun osd(text: String, w: Int, h: Int, right: Boolean): Bitmap = bitmap(w, h) { c, _ ->
        val s = min(w, h).toFloat()
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); color = Color.argb(242, 247, 247, 247)
            setShadowLayer(s * 0.006f, s * 0.004f, s * 0.004f, Color.argb(190, 0, 0, 0)); letterSpacing = 0.05f
        }
        val box = if (right) RectF(w * 0.3f, h - s * 0.17f, w * 0.95f, h - s * 0.08f) else RectF(w * 0.06f, s * 0.07f, w * 0.66f, s * 0.16f)
        drawText(c, text, box, tp, s * 0.055f, if (right) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
    }

    fun liveBug(w: Int, h: Int, dot: Boolean): Bitmap = bitmap(w, h) { c, p ->
        val s = min(w, h).toFloat()
        val box = RectF(s * 0.05f, s * 0.06f, s * 0.25f, s * 0.13f)
        p.color = Color.rgb(217, 18, 26); c.drawRoundRect(box, s * 0.012f, s * 0.012f, p)
        if (dot) { p.color = Color.WHITE; val d = s * 0.022f; c.drawOval(box.left + s * 0.022f, box.centerY() - d / 2, box.left + s * 0.022f + d, box.centerY() + d / 2, p) }
        drawText(c, "LIVE", RectF(box.left + s * 0.05f, box.top, box.right - s * 0.01f, box.bottom),
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); color = Color.WHITE; letterSpacing = 0.06f }, s * 0.042f)
        // 8 Dec (Manan: yes): the video says plainly it's a joke, so nobody takes it for real news.
        drawText(c, PARODY_TAG, RectF(box.left, box.bottom + s * 0.008f, box.right, box.bottom + s * 0.048f),
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); color = Color.WHITE; letterSpacing = 0.1f
                setShadowLayer(s * 0.005f, s * 0.003f, s * 0.003f, Color.argb(205, 0, 0, 0)) }, s * 0.028f)
    }

    /** The words under LIVE that mark a Breaking News video as a joke. */
    const val PARODY_TAG = "PARODY"

    fun newsBanner(w: Int, h: Int): Bitmap = bitmap(w, h) { c, p ->
        val s = min(w, h).toFloat()
        val strip = tickerRect(w, h)
        val ui = RectF(0f, h - strip.bottom, w.toFloat(), h - strip.top)
        p.color = Color.argb(235, 15, 23, 51); c.drawRect(ui, p)
        val red = RectF(0f, ui.top - s * 0.1f, w * 0.94f, ui.top)
        p.color = Color.rgb(209, 13, 20); c.drawRect(red, p)
        p.color = Color.WHITE; c.drawRect(0f, red.top, w * 0.94f, red.top + max(1f, s * 0.004f), p)
        drawText(c, "BREAKING NEWS", RectF(red.left + s * 0.04f, red.top + s * 0.01f, red.right - s * 0.04f, red.bottom - s * 0.01f),
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); color = Color.WHITE }, s * 0.07f, Layout.Alignment.ALIGN_NORMAL)
    }

    fun tickerWords(text: String, height: Float): Bitmap {
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textSize = height * 0.55f; color = Color.WHITE }
        val line = text.uppercase() + "   •   "
        val tw = max(2, tp.measureText(line).toInt() + 1)
        return Bitmap.createBitmap(tw, max(2, height.toInt()), Bitmap.Config.ARGB_8888).also { b ->
            val fm = tp.fontMetrics
            Canvas(b).drawText(line, 0f, b.height / 2f - (fm.ascent + fm.descent) / 2, tp)
        }
    }

    fun nameCard(text: String, w: Int, h: Int): Bitmap = bitmap(w, h) { c, p ->
        val s = min(w, h).toFloat()
        val bar = if (h > w) h * 0.1f else max(0f, (h - w / 2.39f) / 2)
        val box = RectF(w * 0.07f, h - bar - s * 0.2f, w * 0.87f, h - bar - s * 0.09f)
        p.color = Color.rgb(245, 189, 64); c.drawRect(box.left, box.top + s * 0.01f, box.left + max(2f, s * 0.008f), box.bottom - s * 0.01f, p)
        drawText(c, text, RectF(box.left + s * 0.03f, box.top, box.right - s * 0.03f, box.bottom),
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); color = Color.WHITE; setShadowLayer(s * 0.01f, 0f, 0f, Color.argb(150, 0, 0, 0)) },
            s * 0.06f, Layout.Alignment.ALIGN_NORMAL)
    }
}
