package com.handytools.app.tools.power

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.GlObjectsProvider
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.effect.PassthroughShaderProgram
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.VideoEncoderSettings
import com.handytools.app.tools.audio.AudioCore
import com.handytools.app.tools.audio.AudioMath
import com.handytools.app.tools.audio.SpeedShaper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * A video at another speed, for every place that has one: the Video page, the build step, joined videos and autoruns (24 Dec: "make it 2x, 3x, 4x, 5x and
 * 10x faster too and the same with slower, with extreme quality").
 *
 * Slower, and faster while a phone can still show every picture: the pictures aren't touched at all. The same compressed pictures are given new times, so
 * nothing can get worse, HDR stays HDR, a slow-motion clip keeps all of its pictures, and a long clip takes seconds. Faster than that: the pictures that fit
 * are picked evenly, with the last one always kept, and saved at a high data rate, in HDR when the original is. The sound is stretched or squeezed to the
 * same length with voices at their own pitch.
 */
@OptIn(UnstableApi::class)
object Pace {
    /** What a video is, as far as its speed needs it. [last]: when its last picture is shown. [plain]: its pictures can be copied as they are. */
    class Look(val seconds: Double, val fps: Double, val width: Int, val height: Int, val bitrate: Int, val mime: String, val sound: Boolean, val soundAt: Long, val hdr: Boolean, val last: Long, val plain: Boolean)
    fun look(ctx: Context, uri: Uri): Look {
        var fps = 0.0; var w = 0; var h = 0; var rate = 0; var sound = false; var soundAt = 0L; var hdr = false; var us = 0L; var last = 0L; var plain = false; var mime = ""
        runCatching { val x = MediaExtractor(); try { x.setDataSource(ctx, uri, null)
            for (i in 0 until x.trackCount) { val f = x.getTrackFormat(i); val m = f.getString(MediaFormat.KEY_MIME).orEmpty()
                if (m.startsWith("audio/") && !sound) { sound = true; x.selectTrack(i); x.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC); soundAt = x.sampleTime.coerceAtLeast(0); x.unselectTrack(i) }
                if (m.startsWith("video/") && w == 0) { mime = m; w = f.whole(MediaFormat.KEY_WIDTH); h = f.whole(MediaFormat.KEY_HEIGHT); rate = f.whole(MediaFormat.KEY_BIT_RATE); if (f.containsKey(MediaFormat.KEY_DURATION)) us = f.getLong(MediaFormat.KEY_DURATION)
                    hdr = f.whole(MediaFormat.KEY_COLOR_TRANSFER).let { it == MediaFormat.COLOR_TRANSFER_HLG || it == MediaFormat.COLOR_TRANSFER_ST2084 }
                    x.selectTrack(i); x.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC); val sync = x.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                    // Counted, not believed: a slow-motion clip can say 30 and hold 240, and start at an ordinary speed.
                    fun some(): List<Long> { val at = ArrayList<Long>(); while (at.size < 240) { val t = x.sampleTime; if (t < 0) break; at += t; if (!x.advance()) break }; return at }
                    fun each(at: List<Long>) = if (at.size > 3) (at.size - 1) * 1_000_000.0 / (at.max() - at.min()).coerceAtLeast(1) else 0.0
                    val start = some(); fps = each(start)
                    // What a trim hid lies before the first picture or on top of it: that is decoded, never copied.
                    plain = sync && start.isNotEmpty() && start[0] == start.min() && start.toSet().size == start.size
                    if (us > 8_000_000) { x.seekTo(us / 2, MediaExtractor.SEEK_TO_PREVIOUS_SYNC); fps = maxOf(fps, each(some())) }
                    x.seekTo(maxOf(us, 1), MediaExtractor.SEEK_TO_PREVIOUS_SYNC); while (true) { val t = x.sampleTime; if (t < 0) break; last = maxOf(last, t); if (!x.advance()) break }
                    x.unselectTrack(i) } }
        } finally { x.release() } }
        runCatching { MediaMetadataRetriever().run { try { setDataSource(ctx, uri); if (us <= 0) extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { us = it * 1000 }; if (rate <= 0) rate = extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0 } finally { release() } } }
        return Look(maxOf(us, last) / 1e6, if (fps > 0) fps else 30.0, w, h, rate, mime, sound, soundAt, hdr, last, plain)
    }
    private fun MediaFormat.whole(k: String) = if (containsKey(k)) runCatching { getInteger(k) }.getOrDefault(0) else 0
    private fun folder(ctx: Context) = File(ctx.cacheDir, "video-made").also { it.mkdirs() }

    /** [rate] times as fast (0.5 takes twice as long). Null only when it can't be read or this phone can't write it at all. */
    suspend fun make(ctx: Context, uri: Uri, rate: Double, progress: (Float) -> Unit = {}): File? {
        if (!Speeds.ok(rate)) return null
        val v = withContext(Dispatchers.IO) { look(ctx, uri) }; if (v.width == 0) return null
        val copies = v.plain && v.fps * rate <= Speeds.SHOWN; val part = if (copies) 0.85f else 0.25f
        var sound: File? = null
        try {
            if (v.sound && rate <= Speeds.SOUND) sound = try { sound(ctx, uri, rate) { progress(it * part) } } catch (e: AudioCore.Failure) { currentCoroutineContext().ensureActive()
                // An empty sound track is no sound. One that can't be read isn't left out in silence: nothing is made, and that's said.
                if (e.message == AudioCore.NO_AUDIO) null else return null.also { android.util.Log.w("Pace", "sound: ${e.message}") } }
            val end = (v.seconds * 1e6 / rate).toLong()
            if (copies) join(ctx, uri, rate, sound, (v.soundAt / rate).toLong(), end, v) { progress(part + it * (1 - part)) }?.let { return it }
            currentCoroutineContext().ensureActive()
            val from = part; val pictures = pictures(ctx, uri, v, rate) { progress(from + it * (0.97f - from)) }
            // A phone that can't make them again keeps them all, at the new speed: more than it can show, and nothing lost.
            if (pictures == null) { currentCoroutineContext().ensureActive(); return if (v.plain && !copies) join(ctx, uri, rate, sound, (v.soundAt / rate).toLong(), end, v) {} else null }
            try { return join(ctx, Uri.fromFile(pictures), 1.0, sound, (v.soundAt / rate).toLong(), end, null) {} } finally { pictures.delete() }
        } finally { sound?.delete() }
    }

    private suspend fun sound(ctx: Context, uri: Uri, rate: Double, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val here = this; val out = File(folder(ctx), "sound-${System.nanoTime()}.m4a"); var ok = false
        try { com.handytools.app.tools.Trouble.watch(ctx, listOf(uri)) { step -> AudioCore.render(ctx, listOf(AudioCore.Piece(uri)), out, AudioMath.Format.M4A, bitRate = 192_000, shaper = SpeedShaper(rate.toFloat()), cancelled = { !here.isActive }) { step(); progress(it) } }; ok = out.length() > 0
            if (!ok) throw AudioCore.Failure(AudioCore.CANT_READ); out } finally { if (!ok) out.delete() }
    }

    /** The pictures of [uri] exactly as they are compressed, each shown [rate] times as soon, with [sound] beside them. [check]: read back before it counts. */
    private suspend fun join(ctx: Context, uri: Uri, rate: Double, sound: File?, soundAt: Long, end: Long, check: Look?, progress: (Float) -> Unit): File? = withContext(Dispatchers.IO) {
        val here = this; val out = File(folder(ctx), "tenzy-${System.nanoTime()}.mp4"); var ok = false
        val x = MediaExtractor(); val y = sound?.let { MediaExtractor() }; var m: MediaMuxer? = null
        fun MediaExtractor.pick(kind: String): MediaFormat { for (i in 0 until trackCount) { val f = getTrackFormat(i); if (f.getString(MediaFormat.KEY_MIME).orEmpty().startsWith(kind)) { selectTrack(i); return f } }; error("no $kind") }
        try {
            x.setDataSource(ctx, uri, null); val f = x.pick("video/"); y?.setDataSource(sound.path); val g = y?.pick("audio/")
            m = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4); if (f.containsKey(MediaFormat.KEY_ROTATION)) m.setOrientationHint(((f.getInteger(MediaFormat.KEY_ROTATION) % 360) + 360) % 360)
            val a = m.addTrack(f); val b = g?.let { m.addTrack(it) } ?: -1; m.start()
            var room = ByteBuffer.allocateDirect(maxOf(f.whole(MediaFormat.KEY_MAX_INPUT_SIZE), 1 shl 20)); val info = MediaCodec.BufferInfo(); var n = 0; val first = ArrayList<Long>(); var latest = 0L
            fun put(e: MediaExtractor, track: Int, at: Long): Boolean {
                val size: Int; while (true) { size = try { room.clear(); e.readSampleData(room, 0) } catch (t: IllegalArgumentException) { if (room.capacity() >= 64 shl 20) throw t; room = ByteBuffer.allocateDirect(room.capacity() * 2); continue }; break }
                if (size < 0) return false
                info.set(0, size, at, if (e.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0); m.writeSampleData(track, room, info); VideoJob.written.incrementAndGet(); return e.advance()
            }
            var pictures = true; var sounds = y != null
            while (pictures || sounds) {
                if (!here.isActive) return@withContext null
                val p = if (pictures) (x.sampleTime / rate).toLong() else Long.MAX_VALUE; val s = if (sounds) y!!.sampleTime.coerceAtLeast(0) + soundAt else Long.MAX_VALUE
                if (pictures && p <= s) { if (first.size < 60) first += p; latest = maxOf(latest, p); pictures = put(x, a, p); if (++n % 20 == 0) progress((p.toFloat() / end.coerceAtLeast(1)).coerceIn(0f, 0.99f)) } else sounds = put(y!!, b, s)
            }
            // The last picture stays as long as it did.
            info.set(0, 0, maxOf(end, latest + 1000), MediaCodec.BUFFER_FLAG_END_OF_STREAM); room.clear(); runCatching { m.writeSampleData(a, room, info) }
            m.stop()
            ok = n > 0 && (check == null || look(ctx, Uri.fromFile(out)).let { got -> got.plain && got.width == check.width && got.hdr == check.hdr && abs((got.last - got0(ctx, out)) - (latest - first.min())) < 60_000 })
            if (!ok) android.util.Log.w("Pace", "the pictures given new times didn't read back right")
            if (ok) { progress(1f); out } else null
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("Pace", "copied at $rate: $e"); null }
        finally { runCatching { m?.release() }; x.release(); y?.release(); if (!ok) out.delete() }
    }
    private fun got0(ctx: Context, f: File): Long { val x = MediaExtractor(); try { x.setDataSource(ctx, Uri.fromFile(f), null); for (i in 0 until x.trackCount) if (x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/")) { x.selectTrack(i); return x.sampleTime }; return 0 } finally { x.release() } }

    /** Every [n]th picture, and always the last. */
    private class Evenly(private val n: Int, private val last: Long) : GlEffect {
        override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = object : PassthroughShaderProgram() {
            private var k = 0
            override fun queueInputFrame(glObjectsProvider: GlObjectsProvider, inputTexture: GlTextureInfo, presentationTimeUs: Long) {
                if (k++ % n == 0 || presentationTimeUs >= last) super.queueInputFrame(glObjectsProvider, inputTexture, presentationTimeUs)
                else { inputListener.onInputFrameProcessed(inputTexture); inputListener.onReadyToAcceptInputFrame() }
            }
            override fun signalEndOfCurrentInputStream() { super.signalEndOfCurrentInputStream(); k = 0 }
            override fun flush() { super.flush(); k = 0 }
        }
    }
    /** The pictures made again, without sound: when more would be left than a phone can show, or they can't be copied. */
    private suspend fun pictures(ctx: Context, uri: Uri, v: Look, rate: Double, progress: (Float) -> Unit): File? {
        // The best first; what a phone's encoder refuses is tried a little simpler, never smaller.
        val hevc = v.hdr || v.mime == MimeTypes.VIDEO_H265 || v.mime == MimeTypes.VIDEO_DOLBY_VISION || v.mime == MimeTypes.VIDEO_AV1
        for (way in listOfNotNull(Way(Speeds.SHOWN, true, true).takeIf { v.hdr }, Way(Speeds.SHOWN, false, true).takeIf { hevc }, Way(Speeds.SHOWN, false, false), Way(Speeds.SHOWN / 2, false, false))) {
            val out = File(folder(ctx), "pictures-${System.nanoTime()}.mp4"); var done = false
            try {
                val n = Speeds.every(v.fps, rate, way.most); val made = v.fps * rate / n
                val fx = listOfNotNull(SpeedChangeEffect(rate.toFloat()), Evenly(n, ((v.last - 1500) / rate).toLong()).takeIf { n > 1 })
                val item = EditedMediaItem.Builder(MediaItem.fromUri(uri)).setEffects(Effects(emptyList(), fx)).setRemoveAudio(true).build()
                val whole = Composition.Builder(EditedMediaItemSequence(item)).setHdrMode(if (!v.hdr || way.hdr) Composition.HDR_MODE_KEEP_HDR else Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL).build()
                val why = VideoJob.run(ctx, listOf(uri), out, progress) { l ->
                    VideoJob.builder(ctx).setVideoMimeType(if (way.hevc) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264).addListener(l)
                        .setEncoderFactory(DefaultEncoderFactory.Builder(ctx).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate(v, made, way.hevc)).build()).build())
                        .build().also { it.start(whole, out.absolutePath) } }
                done = why == null && out.length() > 0; if (done) return out
                android.util.Log.w("Pace", "at $rate, ${way.most} a second, hdr ${way.hdr}, hevc ${way.hevc}: $why"); if (why == VideoJob.STUCK) return null
            } finally { if (!done) out.delete() }
        }
        return null
    }
    private class Way(val most: Double, val hdr: Boolean, val hevc: Boolean)
    /** Half as much again as the original spent on each picture, and never less than looks clean at this size. */
    fun bitrate(v: Look, fps: Double, hevc: Boolean): Int {
        val each = if (v.bitrate > 0 && v.fps > 0) v.bitrate / v.fps else 0.0
        return (maxOf(each * 1.5, v.width.toDouble() * v.height * (if (hevc) 0.14 else 0.24)) * maxOf(10.0, fps)).coerceIn(2_000_000.0, 160_000_000.0).toInt()
    }
}
