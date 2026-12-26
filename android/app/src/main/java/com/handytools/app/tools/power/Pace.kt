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
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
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
                    plain = sync && start.isNotEmpty() && start[0] >= 0 && start[0] == start.min() && start.toSet().size == start.size
                    if (us > 8_000_000) { x.seekTo(us / 2, MediaExtractor.SEEK_TO_PREVIOUS_SYNC); fps = maxOf(fps, each(some())) }
                    x.seekTo(maxOf(us, 1), MediaExtractor.SEEK_TO_PREVIOUS_SYNC); while (true) { val t = x.sampleTime; if (t < 0) break; last = maxOf(last, t); if (!x.advance()) break }
                    x.unselectTrack(i) } }
        } finally { x.release() } }
        runCatching { MediaMetadataRetriever().run { try { setDataSource(ctx, uri); if (us <= 0) extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { us = it * 1000 }; if (rate <= 0) rate = extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0 } finally { release() } } }
        // What a trim hid is neither shown nor counted, and its pictures are never copied.
        Hidden.of(ctx, uri)?.let { h -> plain = false; us = h.us; last = minOf(last, h.us) }
        return Look(maxOf(us, last) / 1e6, if (fps > 0) fps else 30.0, w, h, rate, mime, sound, soundAt, hdr, last, plain)
    }
    private fun MediaFormat.whole(k: String) = if (containsKey(k)) runCatching { getInteger(k) }.getOrDefault(0) else 0
    private fun folder(ctx: Context) = File(ctx.cacheDir, "video-made").also { it.mkdirs() }

    /** Why the last one took another way, or wasn't made: in the log too, so a cause is read there and not guessed. */
    @Volatile internal var story = ""; private set
    private fun note(s: String) { story = (story + "\n" + s).trim(); android.util.Log.w("Pace", s) }
    /** The last one is whole by its pictures and its length, but this phone can't open its kind of film, so nobody looked at it: that's said with it. */
    @Volatile internal var unseen = false; private set
    /** For the tests: a phone whose encoder takes nothing. */
    @Volatile internal var cannot = false

    /**
     * [rate] times as fast (0.5 takes twice as long). Null when nothing good could be made. A film with a hole in it, or one that stops too soon, is told before
     * any work, and named; and what was made is looked at before it counts, whichever way it was made. Damage never ends in a finished video.
     */
    suspend fun make(ctx: Context, uri: Uri, rate: Double, progress: (Float) -> Unit = {}): File? {
        story = ""; unseen = false; if (!Speeds.ok(rate)) return null
        val v = withContext(Dispatchers.IO) { look(ctx, uri) }; if (v.width == 0) { note("it can't be read"); return null }
        val src = through(ctx, uri).let { r -> withContext(Dispatchers.IO) { Hidden.of(ctx, uri) }?.let { h -> Read(r.all, r.times.filter { it < h.us - 1_000 }, h.us, r.why) } ?: r }; src.why?.let { return damaged(ctx, uri, it) }
        // The film itself is opened at five moments before any work: a hole inside one big picture shows in no list, and what leans on it stands still for ten minutes.
        moments(ctx, uri, src.times.ifEmpty { listOf(0L) })?.let { bad -> if (bad.damage || bad.none && !v.hdr && withContext(Dispatchers.IO) { opener(ctx, uri) }) return damaged(ctx, uri, bad.why) }
        val loud = v.sound && rate <= Speeds.SOUND && v.seconds / rate > 0.06        // shorter than one piece of sound: there's nothing to hear
        var soundFrom = v.soundAt
        val copies = v.plain && v.fps * rate <= Speeds.SHOWN; val part = if (copies) 0.85f else 0.25f
        var sound: File? = null
        try {
            if (loud) sound = try { sound(ctx, uri, rate) { progress(it * part) }?.let { (f, at) -> soundFrom = maxOf(at, soundFrom); f } } catch (e: AudioCore.Failure) { currentCoroutineContext().ensureActive()
                // An empty sound track is no sound. One that can't be read isn't left out in silence: nothing is made, and that's said.
                if (e.message == AudioCore.NO_AUDIO) null else return null.also { note("sound: ${e.message}") } }
            val end = (v.seconds * 1e6 / rate).toLong(); val soundAt = (soundFrom / rate).toLong()
            /** The compressed pictures as they are, at new times. [Wrong.damage]: some of them don't open. */
            suspend fun copied(told: (Float) -> Unit): Pair<File?, Wrong?> {
                val f = join(ctx, uri, rate, sound, soundAt, end, v, progress = told) ?: return null to Wrong("they couldn't be copied", false)
                val bad = checked(f) { wrong(ctx, f, src.all, 0, end, 1 / (v.fps * rate), true, v.hdr) }
                return if (bad == null) f to null else null to bad
            }
            if (copies) { val (f, bad) = copied { progress(part + it * (1 - part)) }; if (f != null) { com.handytools.app.tools.Trouble.over(); return f }
                if (bad!!.damage) return damaged(ctx, uri, bad.why); note("at $rate, copied: ${bad.why}. Its pictures are made again instead") }
            currentCoroutineContext().ensureActive()
            // The best first; what a phone's encoder refuses is tried a little simpler, never smaller.
            val hevc = v.hdr || v.mime == MimeTypes.VIDEO_H265 || v.mime == MimeTypes.VIDEO_DOLBY_VISION || v.mime == MimeTypes.VIDEO_AV1; var phone = true
            for (way in listOfNotNull(Way(Speeds.SHOWN, true, true).takeIf { v.hdr }, Way(Speeds.SHOWN, false, true).takeIf { hevc }, Way(Speeds.SHOWN, false, false), Way(Speeds.SHOWN / 2, false, false))) {
                val n = Speeds.every(v.fps, rate, way.most); val name = "at $rate, ${way.most} a second, hdr ${way.hdr}, hevc ${way.hevc}"
                val got = pictures(ctx, uri, v, src.times.last() - src.times.first(), rate, n, way) { progress(part + it * (0.97f - part)) }; currentCoroutineContext().ensureActive()
                // It stood still: that's a damaged film, and [VideoJob] has kept what to say.
                if (got.why == VideoJob.STUCK) { note("$name: ${got.why}, so nothing is made"); return null }
                if (got.file == null) { if (got.code !in PHONE) phone = false; note("$name: ${got.why} (${got.code})"); continue }
                val f = try { join(ctx, Uri.fromFile(got.file), 1.0, sound, soundAt, end, null, (src.times.first() / rate).toLong()) {} } finally { got.file.delete() }
                val bad = if (f == null) Wrong("it couldn't be put together", false) else checked(f) { wrong(ctx, f, (src.times.size + n - 1) / n, 2 + src.all - src.times.size, end, n / (v.fps * rate)) }
                if (bad == null) { com.handytools.app.tools.Trouble.over(); return f }
                phone = false; note("$name: made, but ${bad.why}")
            }
            // Only a phone that can't make them again keeps them all, at the new speed: more than it can show, and nothing lost. Never for any other reason.
            if (!phone || !v.plain || copies) { note("nothing is made"); return null }
            note("this phone can't make the pictures again: all of them are copied")
            val (f, bad) = copied {}; if (bad != null) { if (bad.damage) return damaged(ctx, uri, bad.why); note("copied: ${bad.why}. Nothing is made") }; return f
        } finally { sound?.delete() }
    }
    /** What the phone itself couldn't do: no decoder or encoder for it, or not at this size. A film that can't be decoded to its end isn't one of them. */
    private val PHONE = setOf(ExportException.ERROR_CODE_DECODER_INIT_FAILED, ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, ExportException.ERROR_CODE_ENCODER_INIT_FAILED,
        ExportException.ERROR_CODE_ENCODING_FAILED, ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED, ExportException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED)
    private suspend fun damaged(ctx: Context, uri: Uri, why: String): File? { note("damaged: $why, so nothing is made"); withContext(Dispatchers.IO) { com.handytools.app.tools.Trouble.stood(ctx, listOf(uri)) }; return null }
    /** [f] is thrown away when it isn't good, or when the job is stopped meanwhile. */
    private suspend fun checked(f: File, look: suspend () -> Wrong?): Wrong? { var good = false; try { return look().also { good = it == null } } finally { if (!good) f.delete() } }

    /** What to say with a finished video when a stretch of the original's sound held nothing. */
    fun silent(ctx: Context, uri: Uri, rate: Double): String? = listOfNotNull(if (rate > Speeds.SOUND) null else com.handytools.app.tools.Hollow.say(ctx, listOf(com.handytools.app.tools.Hollow.Used(uri, 0, Hidden.of(ctx, uri)?.let { it.us / 1000 } ?: 0)), sound = true),
        if (unseen) com.handytools.app.I18n.t("This phone can't open HDR videos, so Tenzy couldn't check the result. Keep the original until you've seen the new one play.") else null).joinToString(" ").ifEmpty { null }

    // ------------------------------------------------------------------ is it whole

    /** A film's pictures read from the first to the last, as they are compressed. [times]: when they're shown, without what a trim hid. [why]: what's wrong with it. */
    internal class Read(val all: Int, val times: List<Long>, val us: Long, val why: String?)
    internal suspend fun through(ctx: Context, uri: Uri): Read = withContext(Dispatchers.IO) {
        val x = MediaExtractor(); val times = ArrayList<Long>(); var all = 0; var us = 0L; var hid = 0L; var why: String? = null
        try {
            x.setDataSource(ctx, uri, null); val f = (0 until x.trackCount).firstOrNull { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/") }?.let { x.selectTrack(it); x.getTrackFormat(it) } ?: return@withContext Read(0, times, 0, "it has no pictures")
            if (f.containsKey(MediaFormat.KEY_DURATION)) us = f.getLong(MediaFormat.KEY_DURATION)
            var room = ByteBuffer.allocateDirect(maxOf(f.whole(MediaFormat.KEY_MAX_INPUT_SIZE), 1 shl 20))
            while (x.sampleTrackIndex >= 0) {
                if (all % 64 == 0) currentCoroutineContext().ensureActive()
                val at = x.sampleTime; if (all == 0) hid = at.coerceAtMost(0)
                val n: Int; while (true) { n = try { room.clear(); x.readSampleData(room, 0) } catch (t: IllegalArgumentException) { if (room.capacity() >= 64 shl 20) throw t; room = ByteBuffer.allocateDirect(room.capacity() * 2); continue }; break }
                // An empty piece comes as one of no length, or as zeros behind the few bytes the phone puts in front.
                if (n <= 0 || n > 8 && (5 until minOf(n, 4_096)).none { room.get(it) != 0.toByte() }) { why = "nothing in it at ${at / 1000} ms"; break }
                all++; if (at >= 0) times += at; if (!x.advance()) break
            }
            if (why == null) { val told = count(ctx, uri); val last = times.maxOrNull() ?: 0L
                if (told > all + 2) why = "it stops after $all of $told pictures"
                else if (told <= 0 && us + hid - last > maxOf(us / 10, 3_000_000L)) why = "its last picture is at ${last / 1000} ms of ${us / 1000}" }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { why = "it can't be read to its end: $e" } finally { x.release() }
        Read(all, times.distinct().sorted(), us, why)
    }
    /** How many pictures the film's own list has; 0 when it doesn't say, or before Android 9. */
    private fun count(ctx: Context, uri: Uri): Int = if (android.os.Build.VERSION.SDK_INT < 28) 0 else runCatching { MediaMetadataRetriever().run { try { setDataSource(ctx, uri); extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull() ?: 0 } finally { release() } } }.getOrDefault(0)

    private class Wrong(val why: String, val damage: Boolean, /** None of the moments opened. */ val none: Boolean = false)
    /** What was made, looked at: [want] pictures give or take [give], [end] long with [gap] seconds between two, and five moments of it that open. Null when it's good. */
    private suspend fun wrong(ctx: Context, f: File, want: Int, give: Int, end: Long, gap: Double, /** Copied, not made again. */ copied: Boolean = false, hdr: Boolean = false): Wrong? {
        val uri = Uri.fromFile(f); val r = through(ctx, uri); r.why?.let { return Wrong(it, false) }
        if (abs(r.all - want) > give || r.times.isEmpty()) return Wrong("it has ${r.all} pictures, not $want", false)
        if (abs(r.us - end) > maxOf(300_000.0, gap * 1_500_000) + r.times[0]) return Wrong("it's ${r.us / 1000} ms long, not ${end / 1000}", false)
        val bad = moments(ctx, uri, r.times) ?: return null
        // Bright (HDR) films need a reader not every phone has. Their pictures were copied as they are, all of them, and at the right times.
        if (copied && bad.none && hdr) { unseen = true; note("${bad.why}, and it's HDR: copied as it was, and said"); return null }
        return bad
    }
    /** Whether this phone says it has a reader for that kind of film. If it has and nothing opens, it's the film. */
    private fun opener(ctx: Context, uri: Uri): Boolean = runCatching { val x = MediaExtractor(); try { x.setDataSource(ctx, uri, null); val f = (0 until x.trackCount).map { x.getTrackFormat(it) }.first { it.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/") }; android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).findDecoderForFormat(f) != null } finally { x.release() } }.getOrDefault(false)
    private suspend fun moments(ctx: Context, uri: Uri, times: List<Long>): Wrong? {
        var shut = 0; var unknown = 0; val at = (0..4).map { times[(times.size - 1) * it / 4] }.distinct()
        for (t in at) { currentCoroutineContext().ensureActive(); when (withContext(Dispatchers.IO) { opens(ctx, uri, t) ?: opens(ctx, uri, t) }) { true -> {}; false -> shut++; null -> unknown++ } }
        // None at all says something about this phone, not about the film: it can't tell, so it isn't shown as good either.
        return if (shut > 0 && shut < at.size) Wrong("$shut of ${at.size} moments don't open", true) else if (shut + unknown > 0) Wrong("this phone couldn't open ${shut + unknown} of ${at.size} moments of it", false, shut + unknown == at.size) else null
    }
    /** Read from its first picture to its last, and opened at five moments. What's wrong, or null. */
    internal suspend fun faulty(ctx: Context, uri: Uri, r: Read? = null): String? { val all = r ?: through(ctx, uri); return all.why ?: if (all.times.isEmpty()) "it has no pictures" else moments(ctx, uri, all.times)?.why }
    /** The pictures up to [at] from the whole one before it, decoded and thrown away. True when they come out, false when they don't, null when this phone has nothing to open them with. */
    private fun opens(ctx: Context, uri: Uri, at: Long): Boolean? {
        val x = MediaExtractor(); var c: MediaCodec? = null; var room: android.media.ImageReader? = null
        try {
            x.setDataSource(ctx, uri, null); val f = (0 until x.trackCount).first { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/") }.let { x.selectTrack(it); x.getTrackFormat(it) }
            x.seekTo(at, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            try {
                // Dolby Vision opens as the HEVC it's built on where a phone has nothing better.
                val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                c = try { MediaCodec.createDecoderByType(mime) } catch (e: Exception) { if (mime != MimeTypes.VIDEO_DOLBY_VISION) throw e; f.setString(MediaFormat.KEY_MIME, MimeTypes.VIDEO_H265); MediaCodec.createDecoderByType(MimeTypes.VIDEO_H265) }
                room = android.media.ImageReader.newInstance(f.whole(MediaFormat.KEY_WIDTH), f.whole(MediaFormat.KEY_HEIGHT), android.graphics.ImageFormat.PRIVATE, 2)
                c!!.configure(f, room!!.surface, null, 0); c!!.start()
            } catch (e: Exception) { android.util.Log.w("Pace", "nothing to open it with: $e"); return null }
            val d = c!!
            val info = MediaCodec.BufferInfo(); var fed = 0; var got = 0; var all = false; var moved = android.os.SystemClock.uptimeMillis()
            while (true) {
                if (!all) { val i = d.dequeueInputBuffer(5_000); if (i >= 0) { val b = d.getInputBuffer(i) ?: throw java.io.IOException("the media decoder gave no buffer"); val t = x.sampleTime; val n = if (fed >= 300 || x.sampleTrackIndex < 0 || fed > 0 && t > at + 1) -1 else x.readSampleData(b, 0)
                    if (n < 0) { d.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); all = true } else { d.queueInputBuffer(i, 0, n, t.coerceAtLeast(0), 0); fed++; x.advance() }; moved = android.os.SystemClock.uptimeMillis() } }
                val o = d.dequeueOutputBuffer(info, 5_000)
                if (o >= 0) { val last = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0; if (!last || info.size > 0) got++; d.releaseOutputBuffer(o, false); moved = android.os.SystemClock.uptimeMillis(); if (last) break }
                if (android.os.SystemClock.uptimeMillis() - moved > 8_000) { android.util.Log.w("Pace", "at ${at / 1000} ms nothing more comes: $got of $fed"); return false }
            }
            // A film may start on pictures that lean on ones before them, and those are left out; more than that missing is a damaged stretch.
            return (fed > 0 && got * 2 >= fed).also { if (!it) android.util.Log.w("Pace", "at ${at / 1000} ms $got of $fed pictures come out") }
        } catch (e: Exception) { android.util.Log.w("Pace", "at ${at / 1000} ms: $e"); return false } finally { runCatching { c?.release() }; runCatching { room?.close() }; x.release() }
    }

    /** The sound at its new speed and when its first bit is heard in the original; null when there is none. A stretch where there's no sound stays as long as it should, silent, so what comes after it stays beside its picture. */
    private suspend fun sound(ctx: Context, uri: Uri, rate: Double, progress: (Float) -> Unit): Pair<File, Long>? = withContext(Dispatchers.IO) {
        val here = this; val out = File(folder(ctx), "sound-${System.nanoTime()}.m4a"); var ok = false; var clean: File? = null; var from = 0L
        try {
            // Pieces that hold nothing stop some phones' readers: they're left out first, and their time stays.
            if (com.handytools.app.tools.Hollow.missing(ctx, uri, sound = true).isNotEmpty()) { note("part of its sound holds nothing: that stretch is silent"); solid(ctx, uri)?.let { (f, at) -> clean = f; from = at } }
            val use = clean?.let { Uri.fromFile(it) } ?: uri
            val whole = com.handytools.app.tools.Trouble.watch(ctx, listOf(uri)) { step -> AudioCore.render(ctx, listOf(AudioCore.Piece(use, 0.0, Hidden.of(ctx, use)?.let { it.us / 1e6 } ?: 0.0)), out, AudioMath.Format.M4A, bitRate = 192_000, shaper = Gaps(SpeedShaper(rate.toFloat())), cancelled = { !here.isActive }) { step(); progress(it) } }; ok = whole != null && out.length() > 0        // given up half way isn't sound
            if (!ok) throw AudioCore.Failure(AudioCore.CANT_READ); out to from } finally { if (!ok) out.delete(); clean?.delete() }
    }
    /** Where the original has no sound for a while, silence of that length goes in. */
    private class Gaps(private val then: AudioCore.Shaper) : AudioCore.Shaper {
        private var next = -1.0
        override fun shape(x: FloatArray, n: Int, ch: Int, rate: Int, piece: Int, atSec: Double): FloatArray {
            val out = ArrayList<FloatArray>()
            if (next >= 0 && atSec - next > 0.04) { var left = ((atSec - next) * rate).toInt(); while (left > 0) { val k = minOf(left, rate); out += then.shape(FloatArray(k * ch), k * ch, ch, rate, piece, next); left -= k } }
            next = atSec + n.toDouble() / ch / rate; out += then.shape(x, n, ch, rate, piece, atSec)
            if (out.size == 1) return out[0]
            val all = FloatArray(out.sumOf { it.size }); var o = 0; for (p in out) { p.copyInto(all, o); o += p.size }; return all
        }
        override fun flush(ch: Int, rate: Int) = then.flush(ch, rate)
    }
    /** The sound without the pieces that hold nothing, each of the others at its own time, and when the first is heard. Null when it can't be copied. */
    private fun solid(ctx: Context, uri: Uri): Pair<File, Long>? {
        val out = File(folder(ctx), "solid-${System.nanoTime()}.m4a"); val x = MediaExtractor(); var m: MediaMuxer? = null; var first = -1L; var ok = false
        try {
            x.setDataSource(ctx, uri, null); val f = (0 until x.trackCount).first { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }.let { x.selectTrack(it); x.getTrackFormat(it) }
            m = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4); val t = m.addTrack(f); m.start(); val room = ByteBuffer.allocateDirect(1 shl 20); val info = MediaCodec.BufferInfo()
            while (x.sampleTrackIndex >= 0) { room.clear(); val n = x.readSampleData(room, 0); val at = x.sampleTime.coerceAtLeast(0)
                if (n > 0 && (0 until minOf(n, 4_096)).any { room.get(it) != 0.toByte() }) { if (first < 0) first = at; info.set(0, n, at, MediaCodec.BUFFER_FLAG_KEY_FRAME); m.writeSampleData(t, room, info) }
                if (n < 0 || !x.advance()) break }
            m.stop(); ok = first >= 0
        } catch (e: Exception) { android.util.Log.w("Pace", "its sound couldn't be copied: $e") } finally { runCatching { m?.release() }; x.release(); if (!ok) out.delete() }
        return if (ok) out to first else null
    }

    /** The pictures of [uri] exactly as they are compressed, each shown [rate] times as soon, with [sound] beside them. [check]: read back before it counts. */
    private suspend fun join(ctx: Context, uri: Uri, rate: Double, sound: File?, soundAt: Long, end: Long, check: Look?, /** When the first picture is shown; -1: as it is. */ firstAt: Long = -1, progress: (Float) -> Unit): File? = withContext(Dispatchers.IO) {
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
            var pictures = true; var sounds = y != null; val shift = if (firstAt < 0) 0L else firstAt - x.sampleTime
            while (pictures || sounds) {
                if (!here.isActive) return@withContext null
                val p = if (pictures) (x.sampleTime / rate).toLong() + shift else Long.MAX_VALUE; val s = if (sounds) y!!.sampleTime.coerceAtLeast(0) + soundAt else Long.MAX_VALUE
                if (pictures && p <= s) { if (first.size < 60) first += p; latest = maxOf(latest, p); pictures = put(x, a, p); if (++n % 20 == 0) progress((p.toFloat() / end.coerceAtLeast(1)).coerceIn(0f, 0.99f)) } else sounds = put(y!!, b, s)
            }
            // The last picture stays as long as it did.
            info.set(0, 0, maxOf(end, latest + 1000), MediaCodec.BUFFER_FLAG_END_OF_STREAM); room.clear(); runCatching { m.writeSampleData(a, room, info) }
            m.stop()
            ok = n > 0 && (check == null || look(ctx, Uri.fromFile(out)).let { got -> got.plain && got.width == check.width && got.hdr == check.hdr && abs((got.last - got0(ctx, out)) - (latest - first.min())) < 60_000 })
            if (!ok) note("the pictures given new times didn't read back right")
            if (ok) { progress(1f); out } else null
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { note("copied at $rate: $e"); null }
        finally { runCatching { m?.release() }; x.release(); y?.release(); if (!ok) out.delete() }
    }
    private fun got0(ctx: Context, f: File): Long { val x = MediaExtractor(); try { x.setDataSource(ctx, Uri.fromFile(f), null); for (i in 0 until x.trackCount) if (x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/")) { x.selectTrack(i); return x.sampleTime }; return 0 } finally { x.release() } }

    /** Every [n]th picture, and always the last. */
    private class Evenly(private val n: Int, private val span: Long) : GlEffect {
        override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = object : PassthroughShaderProgram() {
            private var k = 0; private var first = 0L
            override fun queueInputFrame(glObjectsProvider: GlObjectsProvider, inputTexture: GlTextureInfo, presentationTimeUs: Long) {
                if (k == 0) first = presentationTimeUs
                if (k++ % n == 0 || presentationTimeUs - first >= span) super.queueInputFrame(glObjectsProvider, inputTexture, presentationTimeUs)
                else { inputListener.onInputFrameProcessed(inputTexture); inputListener.onReadyToAcceptInputFrame() }
            }
            override fun signalEndOfCurrentInputStream() { super.signalEndOfCurrentInputStream(); k = 0 }
            override fun flush() { super.flush(); k = 0 }
        }
    }
    /** Made again: the file, or why not, with the library's number for it. */
    private class Again(val file: File?, val why: String?, val code: Int)
    /** Every [n]th picture made again, without sound: when more would be left than a phone can show, or they can't be copied. */
    private suspend fun pictures(ctx: Context, uri: Uri, v: Look, /** From the first picture to the last. */ span: Long, rate: Double, n: Int, way: Way, progress: (Float) -> Unit): Again {
        if (cannot) return Again(null, "a test's phone", ExportException.ERROR_CODE_ENCODER_INIT_FAILED)
        val out = File(folder(ctx), "pictures-${System.nanoTime()}.mp4"); var done = false; var code = 0
        try {
            val made = v.fps * rate / n
            val fx = listOfNotNull(SpeedChangeEffect(rate.toFloat()), Evenly(n, ((span - 1500) / rate).toLong()).takeIf { n > 1 })
            val item = EditedMediaItem.Builder(com.handytools.app.tools.power.Hidden.film(ctx, uri)).setEffects(Effects(emptyList(), fx)).setRemoveAudio(true).build()
            val whole = Composition.Builder(EditedMediaItemSequence(item)).setHdrMode(if (!v.hdr || way.hdr) Composition.HDR_MODE_KEEP_HDR else Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL).build()
            val number = object : Transformer.Listener { override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { code = exportException.errorCode } }
            val why = VideoJob.run(ctx, listOf(uri), out, progress) { l ->
                VideoJob.builder(ctx).setVideoMimeType(if (way.hevc) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264).addListener(number).addListener(l)
                    .setEncoderFactory(DefaultEncoderFactory.Builder(ctx).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate(v, made, way.hevc)).build()).build())
                    .build().also { it.start(whole, out.absolutePath) } }
            done = why == null && out.length() > 0
            return if (done) Again(out, null, 0) else Again(null, why ?: "an empty file", code)
        } finally { if (!done) out.delete() }
    }
    private class Way(val most: Double, val hdr: Boolean, val hevc: Boolean)
    /** Half as much again as the original spent on each picture, and never less than looks clean at this size. */
    fun bitrate(v: Look, fps: Double, hevc: Boolean): Int {
        val each = if (v.bitrate > 0 && v.fps > 0) v.bitrate / v.fps else 0.0
        return (maxOf(each * 1.5, v.width.toDouble() * v.height * (if (hevc) 0.14 else 0.24)) * maxOf(10.0, fps)).coerceIn(2_000_000.0, 160_000_000.0).toInt()
    }
}
