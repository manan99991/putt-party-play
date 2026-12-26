package com.handytools.app.tools.audio

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

/**
 * Trim & Fade's and Ringtone's shaping as audio streams through: the fades over the whole output, one volume change
 * (with a soft limit so a boost never clips), and a few-millisecond ramp at every join so a cut pause never clicks.
 */
class EditShaper(private val length: Double, private val fadeIn: Double, private val fadeOut: Double, private val gain: Float = 1f,
                 private val pieceLens: List<Double> = emptyList(), private val edgeRamp: Double = 0.0) : AudioCore.Shaper {
    private var frames = 0L
    private var pieceFrames = 0L
    private var lastPiece = -1
    override fun shape(x: FloatArray, n: Int, ch: Int, rate: Int, piece: Int, atSec: Double): FloatArray {
        if (piece != lastPiece) { lastPiece = piece; pieceFrames = 0 }
        val fr = n / ch
        val plen = pieceLens.getOrNull(piece) ?: 0.0
        for (f in 0 until fr) {
            val t = (frames + f).toDouble() / rate
            var g = AudioMath.fadeGain(t, length, fadeIn, fadeOut) * gain
            if (edgeRamp > 0 && plen > 0) {
                val pt = (pieceFrames + f).toDouble() / rate
                g *= min(1.0, max(0.0, min(pt / edgeRamp, (plen - pt) / edgeRamp))).toFloat()
            }
            for (c in 0 until ch) {
                val i = f * ch + c
                val v = x[i] * g
                x[i] = if (gain > 1f) AudioMath.softLimit(v) else v
            }
        }
        frames += fr; pieceFrames += fr
        return x
    }
}

/**
 * Join & Speed's joining: every clip at its own [gains] (so a whispered memo after a loud song doesn't need the volume knob), and
 * with [blend] seconds each fading into the next. The end of a clip waits here to be mixed with the start of the one after.
 */
class JoinShaper(private val gains: List<Float>, private val lengths: List<Double>, private val blend: Double) : AudioCore.Shaper {
    private var on = -1
    private var tail = FloatArray(0); private var held = FloatArray(0); private var at = 0; private var fade = 0
    override fun shape(x: FloatArray, n: Int, ch: Int, rate: Int, piece: Int, atSec: Double): FloatArray {
        if (piece != on) {
            if (at < tail.size) held += tail.copyOfRange(at, tail.size)          // shorter than the blend: the rest of the one before
            on = piece; tail = held; held = FloatArray(0); at = 0
            // Never more than a third of the shorter clip, so a short one is still heard by itself.
            val next = lengths.getOrNull(piece + 1)
            fade = if (next == null || blend <= 0) 0 else (min(blend, min(lengths[piece], next) / 3) * rate).toInt() * ch
        }
        val g = if (atSec < 0) 1f else gains.getOrElse(piece) { 1f }; val lead = tail.size / ch
        val all = held.copyOf(held.size + n); var o = held.size
        for (i in 0 until n) {
            var y = x[i] * g; if (g > 1f) y = AudioMath.softLimit(y)
            if (at < tail.size) {                                                // coming in over the end of the clip before
                val t = (at / ch).toFloat() / max(1, lead) * (Math.PI.toFloat() / 2)
                y = AudioMath.softLimit(y * kotlin.math.sin(t) + tail[at] * kotlin.math.cos(t)); at++
            }
            all[o++] = y
        }
        val give = max(0, all.size - fade)
        held = all.copyOfRange(give, all.size)
        return if (give == all.size) all else all.copyOf(give)
    }
    override fun flush(ch: Int, rate: Int): FloatArray = if (at < tail.size) held + tail.copyOfRange(at, tail.size) else held
}

/**
 * Speed without the chipmunk effect: Media3's Sonic time-stretcher (the same one ExoPlayer uses for playback speed),
 * fed our float chunks as 16-bit PCM. Pitch stays natural.
 */
@OptIn(UnstableApi::class)
class SpeedShaper(private val speed: Float) : AudioCore.Shaper {
    private var sonic: SonicAudioProcessor? = null
    private var inBuf: ByteBuffer = ByteBuffer.allocateDirect(0)

    private fun ready(ch: Int, rate: Int): SonicAudioProcessor {
        sonic?.let { return it }
        val s = SonicAudioProcessor()
        s.setSpeed(speed); s.setPitch(1f)
        s.configure(AudioProcessor.AudioFormat(rate, ch, C.ENCODING_PCM_16BIT))
        s.flush()
        sonic = s
        return s
    }

    private fun drain(s: SonicAudioProcessor, into: ArrayList<FloatArray>) {
        while (true) {
            val out = s.output
            if (!out.hasRemaining()) break
            out.order(ByteOrder.LITTLE_ENDIAN)
            val sb = out.asShortBuffer()
            val a = FloatArray(sb.remaining()) { sb.get(it) / 32768f }
            out.position(out.limit())
            into.add(a)
        }
    }

    private fun join(parts: List<FloatArray>): FloatArray {
        val total = parts.sumOf { it.size }
        val r = FloatArray(total); var o = 0
        for (p in parts) { System.arraycopy(p, 0, r, o, p.size); o += p.size }
        return r
    }

    override fun shape(x: FloatArray, n: Int, ch: Int, rate: Int, piece: Int, atSec: Double): FloatArray {
        if (speed == 1f) return x
        val s = ready(ch, rate)
        if (inBuf.capacity() < n * 2) inBuf = ByteBuffer.allocateDirect(n * 2).order(ByteOrder.LITTLE_ENDIAN)
        inBuf.clear()
        for (i in 0 until n) inBuf.putShort((x[i].coerceIn(-1f, 1f) * 32767).toInt().toShort())
        inBuf.flip()
        val parts = ArrayList<FloatArray>()
        while (inBuf.hasRemaining()) {
            s.queueInput(inBuf)
            drain(s, parts)
        }
        return join(parts)
    }

    override fun flush(ch: Int, rate: Int): FloatArray {
        val s = sonic ?: return FloatArray(0)
        s.queueEndOfStream()
        val parts = ArrayList<FloatArray>()
        var guard = 0
        while (!s.isEnded && guard++ < 1000) drain(s, parts)
        drain(s, parts)
        s.reset()
        return join(parts)
    }
}

/** Ringtones, alert tones and alarms go where the phone's sound settings list them. */
object Tones {
    enum class Kind(val title: String, val folder: String, val column: String) {
        RINGTONE("Ringtone", Environment.DIRECTORY_RINGTONES, MediaStore.Audio.AudioColumns.IS_RINGTONE),
        ALERT("Notification sound", Environment.DIRECTORY_NOTIFICATIONS, MediaStore.Audio.AudioColumns.IS_NOTIFICATION),
        ALARM("Alarm sound", Environment.DIRECTORY_ALARMS, MediaStore.Audio.AudioColumns.IS_ALARM),
    }

    /** Puts [file] in the phone's own Ringtones (or Notifications / Alarms) list. Null when the phone refused. */
    fun install(ctx: Context, file: File, kind: Kind, title: String): Uri? {
        val cr = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.TITLE, title)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeFor(file))
            put(kind.column, true)
            put(MediaStore.Audio.AudioColumns.IS_MUSIC, false)
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, kind.folder + "/Tenzy")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(kind.folder), "Tenzy").apply { mkdirs() }
                @Suppress("DEPRECATION") put(MediaStore.MediaColumns.DATA, File(dir, file.name).absolutePath)
            }
        }
        val uri = runCatching { cr.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) }.getOrNull() ?: return null
        return try {
            cr.openOutputStream(uri)?.use { o -> file.inputStream().use { it.copyTo(o) } } ?: throw java.io.IOException()
            if (Build.VERSION.SDK_INT >= 29) cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            com.handytools.app.RatingAsk.keptSomething(ctx)
            uri
        } catch (_: Exception) { runCatching { cr.delete(uri, null, null) }; null }
    }
}
