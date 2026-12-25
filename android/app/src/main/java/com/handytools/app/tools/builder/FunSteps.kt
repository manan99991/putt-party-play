package com.handytools.app.tools.builder

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.google.mlkit.vision.common.InputImage
import com.handytools.app.HandyApp
import com.handytools.app.tools.gifmaker.GifEncoder
import com.handytools.app.tools.power.MediaEngine
import com.handytools.app.tools.power.ScrubberEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * The playful steps of Build your own: a sticker, emojis over faces, meme text, an emoji mosaic, a boomerang GIF and
 * a video played slower or faster. Everything is drawn on the phone.
 */
object FunSteps {
    /**
     * Null when [step] is not one of these steps.
     * @param dryRun true while the builder previews a tool, so a meme with no words yet shows where they will go.
     */
    suspend fun apply(step: Step, input: Payload, dryRun: Boolean = false): Outcome? {
        val b = step.block
        val ctx: Context = HandyApp.instance
        fun stop(why: String): Outcome = Outcome.Stopped(why)
        fun fail(): Outcome = Outcome.Stopped(com.handytools.app.I18n.f("%@ couldn't finish. Try again.", b.title))
        return when {
            b == Block.STICKER && input is Payload.Pic -> {
                when (val r = com.handytools.app.tools.cutout.Cutout.now(ctx, input.bmp)) {
                    // Saved as a PNG so the see-through background survives being shared.
                    is com.handytools.app.tools.cutout.Cutout.Result.Cut -> sticker(r.bitmap)?.let { Outcome.Done(Payload.Doc(MediaEngine.png(it), "png")) } ?: fail()
                    else -> stop(com.handytools.app.tools.cutout.Cutout.message(r) ?: "The photo couldn't be cut out. Try again.")
                }
            }

            b == Block.EMOJI_FACES && input is Payload.Pic -> {
                val faces = ScrubberEngine.detectFaces(input.bmp)
                if (faces.isEmpty()) stop(com.handytools.app.I18n.t("Emoji over faces didn't find a face in that photo. Try one where the face is clear and turned to the camera."))
                else Outcome.Done(Payload.Pic(emojiOver(input.bmp, faces, TextTidy.faceEmoji(step.settings["emoji"]))))
            }

            b == Block.MEME && input is Payload.Pic -> {
                var top = TextTidy.memeText(step.settings["top"].orEmpty()); var bottom = TextTidy.memeText(step.settings["bottom"].orEmpty())
                if (dryRun && top.isEmpty() && bottom.isEmpty()) { top = "TOP LINE"; bottom = "BOTTOM LINE" }
                if (top.isEmpty() && bottom.isEmpty()) stop(com.handytools.app.I18n.t("Add meme text needs some words. Type a top or a bottom line, then run it again."))
                else Outcome.Done(Payload.Pic(meme(input.bmp, top, bottom, step.settings["style"])))
            }

            b == Block.ART_FILTER && input is Payload.Pic -> Outcome.Done(Payload.Pic(art(input.bmp, PixelArt.style(step.settings["style"]))))

            b == Block.VOICE_CHANGE && input is Payload.Doc -> {
                val src = java.io.File(java.io.File(ctx.cacheDir, "extra-steps").also { it.mkdirs() }, "voice-${System.nanoTime()}.${input.ext.lowercase().ifEmpty { "m4a" }}").also { it.writeBytes(input.bytes) }
                try {
                    val voice = step.settings["voice"] ?: "chipmunk"
                    val wav = withContext(Dispatchers.Default) { if (com.handytools.app.tools.power.VoiceAudio.durationMs(src) > 600_000) long(ctx, src, voice) else (revoiceIn(src, voice) ?: revoice(src, TextTidy.voiceRate(voice)))?.let { Payload.Doc(it, "wav") } }
                    if (wav == null) stop(com.handytools.app.I18n.t("Change the voice couldn't read that recording. Try another one.")) else Outcome.Done(wav, damaged = withContext(Dispatchers.IO) { com.handytools.app.tools.Hollow.say(ctx, listOf(com.handytools.app.tools.Hollow.Used(android.net.Uri.fromFile(src))), sound = true) })
                } finally { src.delete() }
            }

            b == Block.EMOJI_MOSAIC && input is Payload.Pic -> mosaic(input.bmp, step.settings["style"])?.let { Outcome.Done(Payload.Pic(it)) } ?: fail()

            b == Block.VIDEO_SPEED && input is Payload.Clip ->
                if (dryRun) Outcome.Done(input) else {
                    RunProgress.begin()
                    try { VideoSteps.speed(ctx, input.uri, TextTidy.speedRate(step.settings["speed"])) { RunProgress.set(it.toDouble()) } } finally { RunProgress.end() }?.let { Outcome.Done(Payload.Clip(Uri.fromFile(it)), damaged = withContext(Dispatchers.IO) { com.handytools.app.tools.power.Pace.silent(ctx, input.uri, TextTidy.speedRate(step.settings["speed"])) }) } ?: fail()
                }

            // The same decorations and words as the iPhone's Celebrate; an empty choice means the next festival coming up.
            b == Block.VIDEO_CELEBRATE && input is Payload.Clip -> {
                if (dryRun) Outcome.Done(input) else {
                    RunProgress.begin()
                    val made: java.io.File? = try {
                        com.handytools.app.tools.studio.CelebrateVideo.forStep(ctx, input.uri, step.settings["theme"], step.settings["text"], step.settings["words"] != "0",
                            { com.handytools.app.I18n.t(it) }) { p -> RunProgress.set(p) }
                    } finally { RunProgress.end() }
                    if (made != null) Outcome.Done(Payload.Clip(Uri.fromFile(made))) else fail()
                }
            }

            // The video goes on as it is: the finish is Post it's own card, which makes it ready for the platform and opens the app.
            b == Block.POST_TO && input is Payload.Clip -> Outcome.Done(input)

            b == Block.VIDEO_LOOP && input is Payload.Clip ->
                withContext(Dispatchers.IO) { loopGif(ctx, input.uri, step.settings["style"]) }?.let { Outcome.Done(Payload.Doc(it, "gif")) } ?: fail()

            else -> null
        }
    }

    // ------------------------------------------------------------------ sticker

    /** A cut-out with the empty space trimmed away and a white edge drawn round it, like a printed sticker. Null when the cut-out holds nothing. */
    fun sticker(cut: Bitmap, side: Int = 1024): Bitmap? {
        val box = solidBounds(cut) ?: return null
        val piece = Bitmap.createBitmap(cut, box.left, box.top, box.width(), box.height())
        val fit = minOf(2f, side * 0.9f / maxOf(box.width(), box.height()))
        val w = maxOf(1, Math.round(box.width() * fit)); val h = maxOf(1, Math.round(box.height() * fit))
        val subject = if (w != piece.width || h != piece.height) Bitmap.createScaledBitmap(piece, w, h, true) else piece
        val edge = maxOf(6f, maxOf(w, h) * 0.022f)
        val pad = Math.round(edge * 2)
        val out = Bitmap.createBitmap(w + pad * 2, h + pad * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        // The same shape, all white: stamped in a ring it becomes the sticker's edge.
        val shape = subject.extractAlpha()
        val white = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = Color.WHITE }
        for (i in 0 until 24) {
            val a = i / 24.0 * 2 * Math.PI
            c.drawBitmap(shape, pad + (Math.cos(a) * edge).toFloat(), pad + (Math.sin(a) * edge).toFloat(), white)
        }
        c.drawBitmap(subject, pad.toFloat(), pad.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /** The smallest box holding every pixel that isn't see-through. Null when all of it is. */
    fun solidBounds(bmp: Bitmap): Rect? {
        val k = minOf(1f, 256f / maxOf(bmp.width, bmp.height, 1))
        val w = maxOf(1, (bmp.width * k).toInt()); val h = maxOf(1, (bmp.height * k).toInt())
        val small = if (w != bmp.width || h != bmp.height) Bitmap.createScaledBitmap(bmp, w, h, true) else bmp
        val px = IntArray(w * h); small.getPixels(px, 0, w, 0, 0, w, h)
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        for (y in 0 until h) for (x in 0 until w) if ((px[y * w + x] ushr 24) > 24) {
            if (x < minX) minX = x; if (x > maxX) maxX = x; if (y < minY) minY = y; if (y > maxY) maxY = y
        }
        if (maxX < minX || maxY < minY) return null
        val left = (((minX - 1) / k).toInt()).coerceIn(0, bmp.width - 1); val top = (((minY - 1) / k).toInt()).coerceIn(0, bmp.height - 1)
        val right = (Math.ceil(((maxX + 2) / k).toDouble()).toInt()).coerceIn(left + 1, bmp.width); val bottom = (Math.ceil(((maxY + 2) / k).toDouble()).toInt()).coerceIn(top + 1, bmp.height)
        return Rect(left, top, right, bottom)
    }

    // ------------------------------------------------------------------ emoji over faces

    /** The emoji drawn over each face, a little bigger than the face so none of it shows round the edge. */
    fun emojiOver(src: Bitmap, faces: List<Rect>, emoji: String): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (f in faces) {
            paint.textSize = maxOf(f.width(), f.height()) * 1.05f
            val m = paint.fontMetrics
            c.drawText(emoji, f.exactCenterX() - paint.measureText(emoji) / 2f, f.exactCenterY() - (m.ascent + m.descent) / 2f, paint)
        }
        return out
    }

    // ------------------------------------------------------------------ meme text

    /**
     * The words on the photo, in one of four looks. Classic: big white capitals with a black edge, across the top and
     * the bottom. Caption: a white band above the photo with black words. Bars: black bands above and below with white
     * words, the photo untouched. Pop: thick-edged yellow capitals. The words shrink until each block fits.
     */
    fun meme(src: Bitmap, top: String, bottom: String, style: String? = null): Bitmap {
        val face = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        val width = (src.width * 0.94f).toInt().coerceAtLeast(1); val short = minOf(src.width, src.height).toFloat()
        /** The words laid out to fit [room]: the edge (if any) and the fill. */
        fun fit(words: String, room: Float, ink: Int, edge: Int?, edgeK: Float, start: Float): Pair<StaticLayout?, StaticLayout> {
            var size = maxOf(16f, start)
            fun layout(stroke: Boolean): StaticLayout {
                val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = face; textSize = size; color = if (stroke) (edge ?: Color.BLACK) else ink
                    if (stroke) { this.style = Paint.Style.STROKE; strokeWidth = size * edgeK; strokeJoin = Paint.Join.ROUND }
                }
                return StaticLayout.Builder.obtain(words, 0, words.length, p, width).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
            }
            var fill = layout(false)
            while (fill.height > room && size > 12f) { size *= 0.9f; fill = layout(false) }
            return (if (edge != null) layout(true) else null) to fill
        }
        fun Canvas.put(l: Pair<StaticLayout?, StaticLayout>, x: Float, y: Float) { save(); translate(x, y); l.first?.draw(this); l.second.draw(this); restore() }
        return when (style) {
            "caption" -> {
                val words = listOf(top, bottom).filter { it.isNotEmpty() }.joinToString(" ")
                val l = fit(words, src.height * 0.4f, Color.BLACK, null, 0f, short / 11f)
                val pad = short * 0.05f; val band = (l.second.height + pad * 2).toInt()
                Bitmap.createBitmap(src.width, src.height + band, Bitmap.Config.ARGB_8888).also { out ->
                    val c = Canvas(out); c.drawColor(Color.WHITE)
                    c.put(l, (src.width - width) / 2f, pad); c.drawBitmap(src, 0f, band.toFloat(), null)
                }
            }
            "bars" -> {
                val pad = short * 0.04f
                val t = top.takeIf { it.isNotEmpty() }?.let { fit(it, src.height * 0.22f, Color.WHITE, null, 0f, short / 9f) }
                val b = bottom.takeIf { it.isNotEmpty() }?.let { fit(it, src.height * 0.22f, Color.WHITE, null, 0f, short / 9f) }
                val topBand = t?.let { (it.second.height + pad * 2).toInt() } ?: 0; val bottomBand = b?.let { (it.second.height + pad * 2).toInt() } ?: 0
                Bitmap.createBitmap(src.width, src.height + topBand + bottomBand, Bitmap.Config.ARGB_8888).also { out ->
                    val c = Canvas(out); c.drawColor(Color.BLACK)
                    c.drawBitmap(src, 0f, topBand.toFloat(), null)
                    t?.let { c.put(it, (src.width - width) / 2f, pad) }
                    b?.let { c.put(it, (src.width - width) / 2f, topBand + src.height + pad) }
                }
            }
            else -> {
                val pop = style == "pop"
                val out = src.copy(Bitmap.Config.ARGB_8888, true); val c = Canvas(out)
                val gap = out.height * 0.025f
                for ((words, atTop) in listOf(top to true, bottom to false)) {
                    if (words.isEmpty()) continue
                    val l = fit(words, out.height * 0.3f, if (pop) Color.rgb(255, 222, 26) else Color.WHITE, Color.BLACK, if (pop) 0.2f else 0.12f, short / 7f)
                    c.put(l, (out.width - width) / 2f, if (atTop) gap else out.height - l.second.height - gap)
                }
                out
            }
        }
    }

    // ------------------------------------------------------------------ sketch, comic, pop art

    /** The photo redrawn in a style. Worked out at up to 1600 pixels on the long side, which is plenty to share. */
    fun art(src: Bitmap, style: String, long: Int = 1600): Bitmap {
        val k = minOf(1f, long.toFloat() / maxOf(src.width, src.height, 1))
        val w = maxOf(1, (src.width * k).toInt()); val h = maxOf(1, (src.height * k).toInt())
        val small = if (w != src.width || h != src.height) Bitmap.createScaledBitmap(src, w, h, true) else src
        val px = IntArray(w * h); small.getPixels(px, 0, w, 0, 0, w, h)
        val made = PixelArt.apply(px, w, h, style)
        for (i in made.indices) made[i] = made[i] or (0xFF shl 24)
        return Bitmap.createBitmap(made, w, h, Bitmap.Config.ARGB_8888)
    }

    // ------------------------------------------------------------------ voices

    /** More than ten minutes: made stretch by stretch into an .m4a, all of it (as a .wav it wouldn't fit in the phone's memory). */
    private fun long(ctx: android.content.Context, src: java.io.File, voice: String): Payload.Doc? {
        val out = java.io.File(src.path + ".m4a")
        return try {
            if (com.handytools.app.tools.studio.Voices.characters[voice] != null) com.handytools.app.tools.audio.VoiceRender.render(ctx, android.net.Uri.fromFile(src), voice, out, { false }) { }
            else { val (pcm, rate) = com.handytools.app.tools.power.FileTranscriber.monoPcm(src) ?: return null; val wav = java.io.File(src.path + ".wav")
                try { wav.outputStream().use { o -> o.write(TextTidy.wavHeader(Math.round(rate * TextTidy.voiceRate(voice)).toInt(), 1, pcm.length().coerceAtMost(Int.MAX_VALUE - 100L).toInt())); pcm.inputStream().use { it.copyTo(o) } }
                    com.handytools.app.tools.audio.AudioCore.render(ctx, listOf(com.handytools.app.tools.audio.AudioCore.Piece(android.net.Uri.fromFile(wav))), out, com.handytools.app.tools.audio.AudioMath.Format.M4A) } finally { pcm.delete(); wav.delete() } }
            Payload.Doc(out.readBytes(), "m4a")
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { null } finally { out.delete() }
    }

    /**
     * The recording in one of the nineteen voices (pitch moved, words kept at their pace, the voice's room and
     * character), as the bytes of a .wav file. Up to ten minutes; [long] does more. Null if it can't be read or rendered,
     * so the caller falls back to plain faster-or-slower playback.
     */
    fun revoiceIn(src: java.io.File, voice: String): ByteArray? {
        if (com.handytools.app.tools.studio.Voices.characters[voice] == null) return null
        val (pcm, sampleRate) = com.handytools.app.tools.power.FileTranscriber.monoPcm(src) ?: return null
        return try {
            val keep = minOf(pcm.length(), sampleRate.toLong() * 2L * 600L).toInt() / 2 * 2
            if (keep <= 0) return null
            val raw = ByteArray(keep)
            pcm.inputStream().use { ins -> var at = 0; while (at < keep) { val n = ins.read(raw, at, keep - at); if (n < 0) break; at += n } }
            val bb = java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            val x = FloatArray(keep / 2) { bb.getShort(it * 2) / 32768f }
            val y = com.handytools.app.tools.studio.Voices.render(voice, x, sampleRate.toDouble())
            com.handytools.app.tools.studio.Dsp.wav(y, sampleRate)
        } catch (_: Throwable) { null } finally { pcm.delete() }
    }

    /** The recording played faster (higher, like a chipmunk) or slower (deeper), as the bytes of a .wav file. Up to ten minutes; [long] does more. */
    fun revoice(src: java.io.File, rate: Double): ByteArray? {
        if (rate <= 0.0) return null
        val (pcm, sampleRate) = com.handytools.app.tools.power.FileTranscriber.monoPcm(src) ?: return null
        return try {
            val keep = minOf(pcm.length(), sampleRate.toLong() * 2L * 600L).toInt() / 2 * 2
            if (keep <= 0) null else {
                val sound = ByteArray(keep)
                pcm.inputStream().use { ins -> var at = 0; while (at < keep) { val n = ins.read(sound, at, keep - at); if (n < 0) break; at += n } }
                TextTidy.wavHeader(Math.round(sampleRate * rate).toInt(), 1, keep) + sound
            }
        } catch (_: Throwable) { null } finally { pcm.delete() }
    }

    // ------------------------------------------------------------------ before and after

    /**
     * Before and after as one picture, in a look from TextTidy.REVEAL_STYLES: side by side (tall tiles), one above the
     * other (wide tiles), or half and half (the left of the before joined to the right of the after).
     */
    fun beforeAfter(before: Bitmap, after: Bitmap, style: String?): Bitmap = when (style) {
        "stack" -> beforeAfterStacked(before, after)
        "half" -> beforeAfterHalf(before, after)
        else -> beforeAfter(before, after)
    }

    private fun tag(c: Canvas, label: String, left: Float, top: Float) {
        val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 44f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); letterSpacing = 0.05f }
        val plate = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(158, 0, 0, 0) }
        val m = words.fontMetrics
        val box = RectF(left, top, left + words.measureText(label) + 44f, top + (m.descent - m.ascent) + 24f)
        c.drawRoundRect(box, box.height() / 2f, box.height() / 2f, plate)
        c.drawText(label, box.left + 22f, box.top + 12f - m.ascent, words)
    }
    private fun fillInto(c: Canvas, bmp: Bitmap, l: Float, t: Float, w: Float, h: Float) {
        val s = maxOf(w / bmp.width, h / bmp.height); val bw = bmp.width * s; val bh = bmp.height * s
        c.save(); c.clipRect(l, t, l + w, t + h)
        c.drawBitmap(bmp, null, RectF(l + (w - bw) / 2f, t + (h - bh) / 2f, l + (w + bw) / 2f, t + (h + bh) / 2f), Paint(Paint.FILTER_BITMAP_FLAG))
        c.restore()
    }
    private fun beforeAfterStacked(before: Bitmap, after: Bitmap, tileW: Int = 1200, tileH: Int = 800, gap: Int = 12): Bitmap {
        val out = Bitmap.createBitmap(tileW + gap * 2, tileH * 2 + gap * 3, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); c.drawColor(Color.WHITE)
        listOf(before to "BEFORE", after to "AFTER").forEachIndexed { i, (bmp, label) ->
            val top = gap + i * (tileH + gap).toFloat()
            fillInto(c, bmp, gap.toFloat(), top, tileW.toFloat(), tileH.toFloat()); tag(c, label, gap + 28f, top + 28f)
        }
        return out
    }
    private fun beforeAfterHalf(before: Bitmap, after: Bitmap, w: Int = 1080, h: Int = 1350): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        fillInto(c, after, 0f, 0f, w.toFloat(), h.toFloat())
        c.save(); c.clipRect(0f, 0f, w / 2f, h.toFloat()); fillInto(c, before, 0f, 0f, w.toFloat(), h.toFloat()); c.restore()
        c.drawRect(w / 2f - 3f, 0f, w / 2f + 3f, h.toFloat(), Paint().apply { color = Color.WHITE })
        tag(c, "BEFORE", 28f, h - 110f)
        val p = Paint().apply { textSize = 44f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); letterSpacing = 0.05f }
        tag(c, "AFTER", w - 28f - p.measureText("AFTER") - 44f, h - 110f)
        return out
    }

    /**
     * A cut-out item as a listing photo, as the iPhone: trimmed to the item, centred at 80% of a [w] by [h] frame on a
     * backdrop from TextTidy.BACKDROPS. Null for an ordinary photo (nothing see-through around it).
     */
    fun productShot(src: Bitmap, w: Int, h: Int, backdrop: String): Bitmap? {
        if (!src.hasAlpha()) return null
        val k = minOf(1f, 256f / maxOf(src.width, src.height))
        val sw = maxOf(1, (src.width * k).toInt()); val sh = maxOf(1, (src.height * k).toInt())
        val small = Bitmap.createScaledBitmap(src, sw, sh, false)
        val px = IntArray(sw * sh); small.getPixels(px, 0, sw, 0, 0, sw, sh)
        var minX = sw; var minY = sh; var maxX = -1; var maxY = -1; var clear = 0
        for (y in 0 until sh) for (x in 0 until sw) {
            if ((px[y * sw + x] ushr 24) > 24) { minX = minOf(minX, x); maxX = maxOf(maxX, x); minY = minOf(minY, y); maxY = maxOf(maxY, y) } else clear++
        }
        if (maxX < minX || clear <= sw * sh / 50) return null
        val box = android.graphics.Rect((minX / k).toInt(), (minY / k).toInt(), minOf(src.width, ((maxX + 1) / k).toInt()), minOf(src.height, ((maxY + 1) / k).toInt()))
        val s = minOf(w * 0.8f / box.width(), h * 0.8f / box.height())
        val iw = box.width() * s; val ih = box.height() * s
        val lift = if (backdrop == "shadow") h * 0.03f else 0f
        val spot = RectF((w - iw) / 2f, (h - ih) / 2f - lift, (w + iw) / 2f, (h + ih) / 2f - lift)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        when (backdrop) {
            "grey" -> c.drawColor(Color.rgb(237, 237, 240))
            "studio" -> c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply {
                shader = android.graphics.RadialGradient(w / 2f, h * 0.45f, maxOf(w, h) * 0.75f, Color.WHITE, Color.rgb(214, 219, 230), android.graphics.Shader.TileMode.CLAMP)
            })
            else -> c.drawColor(Color.WHITE)
        }
        if (backdrop == "shadow") {
            val floor = RectF(spot.centerX() - iw * 0.42f, spot.bottom - ih * 0.03f, spot.centerX() + iw * 0.42f, spot.bottom - ih * 0.03f + maxOf(8f, ih * 0.07f))
            c.drawOval(floor, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(70, 0, 0, 0)
                maskFilter = android.graphics.BlurMaskFilter(maxOf(12f, iw * 0.05f), android.graphics.BlurMaskFilter.Blur.NORMAL)
            })
        }
        c.drawBitmap(src, box, spot, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /** Two pictures side by side, each filling a tall tile, with BEFORE and AFTER written on them. */
    fun beforeAfter(before: Bitmap, after: Bitmap, tileW: Int = 900, tileH: Int = 1200, gap: Int = 12): Bitmap {
        val out = Bitmap.createBitmap(tileW * 2 + gap * 3, tileH + gap * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 44f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); letterSpacing = 0.05f }
        val plate = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(158, 0, 0, 0) }
        listOf(before to "BEFORE", after to "AFTER").forEachIndexed { i, (bmp, label) ->
            val left = gap + i * (tileW + gap); val top = gap
            val s = maxOf(tileW.toFloat() / bmp.width, tileH.toFloat() / bmp.height)
            val bw = bmp.width * s; val bh = bmp.height * s
            c.save()
            c.clipRect(left, top, left + tileW, top + tileH)
            c.drawBitmap(bmp, null, RectF(left + (tileW - bw) / 2f, top + (tileH - bh) / 2f, left + (tileW + bw) / 2f, top + (tileH + bh) / 2f), paint)
            c.restore()
            val m = words.fontMetrics
            val box = RectF(left + 28f, top + 28f, left + 28f + words.measureText(label) + 44f, top + 28f + (m.descent - m.ascent) + 24f)
            c.drawRoundRect(box, box.height() / 2f, box.height() / 2f, plate)
            c.drawText(label, box.left + 22f, box.top + 12f - m.ascent, words)
        }
        return out
    }

    // ------------------------------------------------------------------ emoji mosaic

    /** One emoji drawn at [side] pixels on a see-through square. */
    private fun tile(emoji: String, side: Int): Bitmap {
        val b = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = side * 0.78f }
        val m = p.fontMetrics
        Canvas(b).drawText(emoji, side / 2f - p.measureText(emoji) / 2f, side / 2f - (m.ascent + m.descent) / 2f, p)
        return b
    }

    /** What colour each emoji is on the whole, on white, measured from how this phone draws it (once per set). */
    private val palettes = java.util.concurrent.ConcurrentHashMap<String, List<IntArray>>()
    private fun palette(emojis: List<String>): List<IntArray> = palettes.getOrPut(emojis.joinToString("")) {
        emojis.map { e ->
            val t = tile(e, 24)
            val px = IntArray(24 * 24); t.getPixels(px, 0, 24, 0, 0, 24, 24)
            var r = 0L; var g = 0L; var b = 0L
            for (v in px) {
                val a = v ushr 24
                r += ((v shr 16 and 0xFF) * a + 255 * (255 - a)) / 255; g += ((v shr 8 and 0xFF) * a + 255 * (255 - a)) / 255; b += ((v and 0xFF) * a + 255 * (255 - a)) / 255
            }
            intArrayOf((r / px.size).toInt(), (g / px.size).toInt(), (b / px.size).toInt())
        }
    }

    /**
     * The photo rebuilt from emojis in one of the looks ([TextTidy.MOSAIC_STYLES]): each small square becomes the emoji
     * closest to its colour, on a square of that colour so from a step back it still reads as the photo, or on its own
     * (slightly larger, touching) for a wall of emoji.
     */
    fun mosaic(src: Bitmap, style: String? = null, cell: Int = 28): Bitmap? {
        // An emoji this phone can't draw would be an empty box in the picture.
        val look = TextTidy.mosaicLook(style).let { l -> l.copy(emojis = l.emojis.filter { com.handytools.app.ui.OldEmoji.has(it) }) }
        val (cols, rows) = TextTidy.mosaicGrid(src.width.toDouble(), src.height.toDouble(), look.long)
        if (cols <= 0 || rows <= 0) return null
        val pal = palette(look.emojis)
        val side = maxOf(18, Math.round(cell * 56f / look.long))
        val small = Bitmap.createScaledBitmap(src, cols, rows, true)
        val px = IntArray(cols * rows); small.getPixels(px, 0, cols, 0, 0, cols, rows)
        val out = Bitmap.createBitmap(cols * side, rows * side, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (!look.backed) c.drawColor(Color.WHITE)
        val ground = Paint()
        val tiles = HashMap<Int, Bitmap>()
        val drawSide = if (look.backed) side else Math.round(side * 1.18f)
        val off = (drawSide - side) / 2f
        for (i in px.indices) {
            val v = px[i]; val r = v shr 16 and 0xFF; val g = v shr 8 and 0xFF; val b = v and 0xFF
            val x = (i % cols) * side; val y = (i / cols) * side
            if (look.backed) { ground.color = Color.rgb(r, g, b); c.drawRect(x.toFloat(), y.toFloat(), (x + side).toFloat(), (y + side).toFloat(), ground) }
            val pick = TextTidy.nearestColor(r, g, b, pal)
            if (pick >= 0) c.drawBitmap(tiles.getOrPut(pick) { tile(look.emojis[pick], drawSide) }, x - off, y - off, null)
        }
        return out
    }

    // ------------------------------------------------------------------ GIFs

    /** The first two and a half seconds of a video as a GIF that plays forwards then back (or just backwards), for ever. */
    fun loopGif(ctx: Context, uri: Uri, style: String?, width: Int = 360): ByteArray? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(ctx, uri)
            val length = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (length <= 0L) return null
            val span = minOf(length, 2500L)
            val count = 20
            val frames = ArrayList<Bitmap>()
            var tw = 0; var th = 0
            for (i in 0 until count) {
                // The exact moment, not the nearest key frame: a couple of seconds may hold only two or three of those.
                val raw = mmr.getFrameAtTime(span * i / count * 1000, MediaMetadataRetriever.OPTION_CLOSEST) ?: continue
                if (tw == 0) { tw = (width / 2) * 2; th = ((width.toFloat() / raw.width * raw.height).toInt() / 2 * 2).coerceAtLeast(2) }
                val scaled = Bitmap.createScaledBitmap(raw, tw, th, true)
                if (scaled != raw) raw.recycle()
                frames.add(scaled)
            }
            if (frames.isEmpty()) return null
            val played = TextTidy.loopOrder(frames.size, style).map { frames[it] }
            val bytes = GifEncoder.encode(played, ((span / count) / 10).toInt().coerceIn(4, 25))
            frames.forEach { it.recycle() }
            bytes
        } catch (_: Throwable) { null } finally { runCatching { mmr.release() } }
    }

    /** Several pictures played one after another as a GIF, for ever. Every picture fills the shape of the first one. */
    fun photosGif(pictures: List<Bitmap>, long: Int = 480, look: String = "normal"): ByteArray? {
        val first = pictures.firstOrNull() ?: return null
        val k = long.toFloat() / maxOf(first.width, first.height)
        val w = maxOf(2, Math.round(first.width * k)); val h = maxOf(2, Math.round(first.height * k))
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val frames = pictures.map { bmp ->
            val f = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val s = maxOf(w.toFloat() / bmp.width, h.toFloat() / bmp.height)
            val bw = bmp.width * s; val bh = bmp.height * s
            Canvas(f).apply { drawColor(Color.WHITE); drawBitmap(bmp, null, RectF((w - bw) / 2f, (h - bh) / 2f, (w + bw) / 2f, (h + bh) / 2f), paint) }
            f
        }
        val plan = TextTidy.gifTimeline(frames.size, look)
        val blended = mutableListOf<Bitmap>()
        return try {
            val shots = plan.map { p ->
                if (p.mix <= 0f || p.from == p.to) frames[p.from] else Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { out ->
                    Canvas(out).apply {
                        drawBitmap(frames[p.from], 0f, 0f, null)
                        drawBitmap(frames[p.to], 0f, 0f, Paint().apply { alpha = (p.mix * 255).toInt().coerceIn(0, 255) })
                    }
                    blended += out
                }
            }
            GifEncoder.encode(shots, plan.map { it.delayCs })
        } catch (_: Throwable) { null } finally { frames.forEach { it.recycle() }; blended.forEach { it.recycle() } }
    }
}
