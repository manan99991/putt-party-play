package com.handytools.app.tools.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

/**
 * The Android plumbing the audio tools share, the twin of the iPhone's AudioStream + AVAssetReader/Writer path:
 * any recording, song or video's sound (MediaExtractor → MediaCodec) streamed as float samples, and written back as
 * M4A (AAC), WAV or OGG (Opus) chunk by chunk — so an hour-long file never has to fit in memory. Everything stays on
 * the phone. All of it runs off the main thread (callers use Dispatchers.Default / IO).
 */
object AudioCore {

    class Failure(val userMessage: String) : Exception(userMessage)

    const val NO_AUDIO = "That file has no sound Tenzy can read. Try another file, or a video with sound."
    const val CANT_READ = "Tenzy couldn't read this file's sound. Try saving it again from the app it came from."
    const val CANT_WRITE = "Your phone couldn't save the audio. Free some space and try again."

    data class Info(val durationSec: Double, val rate: Int, val channels: Int, val mime: String, val isVideo: Boolean)

    /** A slice of a file to read: from [startSec] to [endSec] (≤ 0 = to the end). */
    data class Piece(val uri: Uri, val startSec: Double = 0.0, val endSec: Double = 0.0)

    private fun extractor(ctx: Context, uri: Uri): MediaExtractor {
        val ex = MediaExtractor()
        if (uri.scheme == "file") ex.setDataSource(uri.path ?: throw java.io.FileNotFoundException("no path")) else ex.setDataSource(ctx, uri, null)
        return ex
    }

    private fun audioTrack(ex: MediaExtractor): Int {
        for (i in 0 until ex.trackCount) if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) return i
        return -1
    }

    /** What's in the file, or null when it has no sound the phone can read. */
    fun info(ctx: Context, uri: Uri): Info? = runCatching {
        val ex = extractor(ctx, uri)
        try {
            val t = audioTrack(ex)
            if (t < 0) return@runCatching null
            val f = ex.getTrackFormat(t)
            var isVideo = false
            for (i in 0 until ex.trackCount) if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) isVideo = true
            val durUs = if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) else 0L
            var dur = durUs / 1e6
            if (dur <= 0) dur = metaDuration(ctx, uri)
            Info(dur, f.getInteger(MediaFormat.KEY_SAMPLE_RATE), if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1,
                f.getString(MediaFormat.KEY_MIME) ?: "", isVideo)
        } finally { ex.release() }
    }.getOrNull()

    private fun metaDuration(ctx: Context, uri: Uri): Double {
        val m = MediaMetadataRetriever()
        return try { m.setDataSource(ctx, uri); (m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000.0 }
        catch (_: Exception) { 0.0 } finally { runCatching { m.release() } }
    }

    /**
     * Streams [piece]'s sound as interleaved floats (-1…1) at the file's own rate and channels. [onFormat] is told the
     * rate and channel count before the first chunk; [sink] gets each chunk and the output time in seconds and returns
     * false to stop early. Returns false when nothing could be read.
     */
    fun decode(ctx: Context, piece: Piece, cancelled: () -> Boolean = { false }, onFormat: (rate: Int, channels: Int) -> Unit,
               sink: (x: FloatArray, n: Int, atSec: Double) -> Boolean): Boolean {
        val ex = runCatching { extractor(ctx, piece.uri) }.getOrNull() ?: return false
        var codec: MediaCodec? = null
        try {
            val t = audioTrack(ex)
            if (t < 0) return false
            ex.selectTrack(t)
            val fmt = ex.getTrackFormat(t)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return false
            val startUs = (max(0.0, piece.startSec) * 1e6).toLong()
            // Behind the end of what a trimmed clip shows there may be sound that was cut off: it's never heard or read out here.
            val hid = com.handytools.app.tools.power.Hidden.of(ctx, piece.uri)?.us ?: Long.MAX_VALUE
            val endUs = minOf(if (piece.endSec > 0) (piece.endSec * 1e6).toLong() else Long.MAX_VALUE, hid)
            if (startUs > 0) ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val c = MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(fmt, null, null, 0)
            c.start()
            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1
            var floatPcm = false
            var told = false
            val info = MediaCodec.BufferInfo()
            var inEnd = false; var outEnd = false
            var any = false
            var stalls = 0
            val still = com.handytools.app.tools.StillMoving(); var steps = 0L
            var buf = FloatArray(0)
            while (!outEnd) {
                if (cancelled()) return any
                // A decoder that takes nothing and gives nothing: a damaged file. Slow is fine.
                if (still.stuck(steps)) { com.handytools.app.tools.Trouble.stood(ctx, listOf(piece.uri)); return false }
                if (!inEnd) {
                    val ix = c.dequeueInputBuffer(10_000)
                    if (ix >= 0) {
                        steps++
                        val ib = c.getInputBuffer(ix) ?: throw AudioCore.Failure(AudioCore.CANT_READ)
                        val n = ex.readSampleData(ib, 0)
                        // An open end is Long.MAX_VALUE, and MAX_VALUE + anything wraps negative: only a real end stops early.
                        if (n < 0 || (endUs != Long.MAX_VALUE && ex.sampleTime > endUs + 200_000)) { c.queueInputBuffer(ix, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inEnd = true }
                        else { c.queueInputBuffer(ix, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val ox = c.dequeueOutputBuffer(info, 10_000)
                when {
                    ox == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = c.outputFormat
                        rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        floatPcm = Build.VERSION.SDK_INT >= 24 && of.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    }
                    ox >= 0 -> {
                        stalls = 0; steps++
                        if (info.size > 0) {
                            if (!told) { onFormat(rate, ch); told = true }
                            val ob = c.getOutputBuffer(ox) ?: throw AudioCore.Failure(AudioCore.CANT_READ)
                            ob.position(info.offset); ob.limit(info.offset + info.size); ob.order(ByteOrder.LITTLE_ENDIAN)
                            val n = if (floatPcm) info.size / 4 else info.size / 2
                            if (buf.size < n) buf = FloatArray(n)
                            if (floatPcm) ob.asFloatBuffer().get(buf, 0, n) else { val sb = ob.asShortBuffer(); for (i in 0 until n) buf[i] = sb.get(i) / 32768f }
                            // Trim to the asked range, frame-exact.
                            val frames = n / ch
                            val t0 = info.presentationTimeUs
                            val usPerFrame = 1e6 / rate
                            var from = 0; var to = frames
                            if (t0 < startUs) from = min(frames, ((startUs - t0) / usPerFrame).toInt())
                            val tEnd = t0 + (frames * usPerFrame).toLong()
                            if (tEnd > endUs) to = max(from, ((endUs - t0) / usPerFrame).toInt())
                            if (to > from) {
                                val slice = if (from == 0 && to == frames) buf else buf.copyOfRange(from * ch, to * ch)
                                any = true
                                val at = (t0 + from * usPerFrame - startUs) / 1e6
                                if (!sink(slice, (to - from) * ch, max(0.0, at))) { c.releaseOutputBuffer(ox, false); return true }
                            }
                            if (tEnd > endUs) { c.releaseOutputBuffer(ox, false); return any }
                        }
                        c.releaseOutputBuffer(ox, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outEnd = true
                    }
                    ox == MediaCodec.INFO_TRY_AGAIN_LATER -> { if (inEnd && ++stalls > 3_000) outEnd = true }   // a decoder that never says "done"
                }
            }
            return any
        } catch (e: Exception) {
            return false
        } finally {
            runCatching { codec?.stop() }; runCatching { codec?.release() }; ex.release()
        }
    }

    /** The whole file (or a slice) as mono floats at [rate] — for analysis and the voice changer. Capped at [maxSec]. */
    fun monoAt(ctx: Context, piece: Piece, rate: Int, maxSec: Double, cancelled: () -> Boolean = { false }, progress: (Double) -> Unit = {}): FloatArray? {
        val cap = (rate * maxSec).toInt()
        var out = FloatArray(min(cap, rate * 60))
        var n = 0
        var conv: AudioMath.Converter? = null
        val ok = decode(ctx, piece, cancelled, { r, c -> conv = AudioMath.Converter(r, c, rate, 1) }) { x, len, at ->
            val y = conv!!.push(x, len)
            if (n + y.size > out.size) out = out.copyOf(min(cap, max(out.size * 2, n + y.size)))
            val take = min(y.size, out.size - n)
            System.arraycopy(y, 0, out, n, take); n += take
            progress(at)
            n < cap
        }
        if (!ok || n == 0) return null
        return out.copyOf(n)
    }

    /** One quick pass over the file: its loudness every 20 ms (the waveform, quiet ends, pauses, volume). */
    fun analyze(ctx: Context, uri: Uri, cancelled: () -> Boolean = { false }, progress: (Float) -> Unit = {}): AudioMath.Analysis? {
        val inf = info(ctx, uri) ?: return null
        var b: AudioMath.EnvelopeBuilder? = null
        var chans = 1
        var last = 0.0
        val ok = decode(ctx, Piece(uri), cancelled, { r, c -> b = AudioMath.EnvelopeBuilder(r); chans = c }) { x, n, at ->
            val e = b!!
            var i = 0
            while (i + chans <= n) { var s = 0f; for (c in 0 until chans) s += x[i + c]; e.add(s / chans); i += chans }
            if (inf.durationSec > 0 && at - last > 2) { last = at; progress((at / inf.durationSec).toFloat().coerceIn(0f, 0.99f)) }
            true
        }
        if (!ok || b == null) return null
        progress(1f)
        return b!!.build(inf.durationSec)
    }

    // ---------------------------------------------------------------- writing

    /** Where samples go: a file being written chunk by chunk. */
    interface Sink { fun write(x: FloatArray, n: Int); fun finish(): Boolean; fun abort() }

    /** 16-bit PCM WAV, its sizes filled in at the end. */
    class WavSink(private val file: File, val rate: Int, val channels: Int) : Sink {
        private val raf = RandomAccessFile(file, "rw").apply { setLength(0); write(ByteArray(44)) }
        private var bytes = 0L
        private var bb = ByteArray(0)
        override fun write(x: FloatArray, n: Int) {
            if (bb.size < n * 2) bb = ByteArray(n * 2)
            for (i in 0 until n) {
                val v = AudioMath.pcm16(x[i])
                bb[2 * i] = (v and 0xFF).toByte(); bb[2 * i + 1] = ((v shr 8) and 0xFF).toByte()
            }
            raf.write(bb, 0, n * 2); bytes += n * 2
        }
        override fun finish(): Boolean = try {
            val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            h.put("RIFF".toByteArray()); h.putInt((36 + bytes).toInt()); h.put("WAVE".toByteArray())
            h.put("fmt ".toByteArray()); h.putInt(16); h.putShort(1); h.putShort(channels.toShort()); h.putInt(rate)
            h.putInt(rate * channels * 2); h.putShort((channels * 2).toShort()); h.putShort(16)
            h.put("data".toByteArray()); h.putInt(bytes.toInt())
            raf.seek(0); raf.write(h.array()); raf.close(); bytes > 0
        } catch (_: Exception) { runCatching { raf.close() }; false }
        override fun abort() { runCatching { raf.close() }; file.delete() }
    }

    /** True when this phone can write OGG (Opus): Android 10 or newer with an Opus encoder. */
    val canOpus: Boolean by lazy {
        Build.VERSION.SDK_INT >= 29 && runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { it.isEncoder && it.supportedTypes.any { t -> t.equals(MediaFormat.MIMETYPE_AUDIO_OPUS, true) } }
        }.getOrDefault(false)
    }

    /** AAC in an .m4a, or Opus in an .ogg, through the phone's own encoder and muxer. */
    class CodecSink(private val file: File, val rate: Int, val channels: Int, bitRate: Int, private val opus: Boolean = false) : Sink {
        private val codec: MediaCodec
        private val muxer: MediaMuxer
        private var track = -1
        private var started = false
        private var frames = 0L
        private val info = MediaCodec.BufferInfo()
        private var wrote = false
        init {
            val mime = if (opus) MediaFormat.MIMETYPE_AUDIO_OPUS else MediaFormat.MIMETYPE_AUDIO_AAC
            val f = MediaFormat.createAudioFormat(mime, rate, channels)
            f.setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            if (!opus) f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384 * channels)
            codec = MediaCodec.createEncoderByType(mime)
            codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val outFmt = if (opus && Build.VERSION.SDK_INT >= 29) MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG else MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            muxer = MediaMuxer(file.absolutePath, outFmt)
        }

        private fun drain(end: Boolean) {
            var idle = 0
            while (true) {
                val ox = codec.dequeueOutputBuffer(info, if (end) 10_000 else 0)
                when {
                    ox == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { track = muxer.addTrack(codec.outputFormat); muxer.start(); started = true }
                    ox >= 0 -> {
                        val ob = codec.getOutputBuffer(ox) ?: throw AudioCore.Failure(AudioCore.CANT_READ)
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (info.size > 0 && started) { ob.position(info.offset); ob.limit(info.offset + info.size); muxer.writeSampleData(track, ob, info); wrote = true }
                        codec.releaseOutputBuffer(ox, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                    else -> { if (!end) return; if (++idle > 3_000) return }
                }
            }
        }

        override fun write(x: FloatArray, n: Int) {
            var off = 0
            var waits = 0
            while (off < n) {
                val ix = codec.dequeueInputBuffer(10_000)
                // An encoder that stops taking sound for three minutes is stuck: fail with a message instead of hanging forever.
                if (ix < 0) { drain(false); if (++waits > 18_000) throw AudioCore.Failure(AudioCore.CANT_WRITE); continue }
                waits = 0
                val ib = codec.getInputBuffer(ix) ?: throw AudioCore.Failure(AudioCore.CANT_READ)
                ib.clear(); ib.order(ByteOrder.LITTLE_ENDIAN)
                val room = (ib.capacity() / 2 / channels) * channels
                val take = min(room, n - off)
                for (i in 0 until take) ib.putShort(AudioMath.pcm16(x[off + i]).toShort())
                val pts = frames * 1_000_000L / rate
                codec.queueInputBuffer(ix, 0, take * 2, pts, 0)
                frames += take / channels
                off += take
                drain(false)
            }
        }

        override fun finish(): Boolean = try {
            var ix = -1; var tries = 0
            while (ix < 0 && tries++ < 100) { ix = codec.dequeueInputBuffer(10_000); if (ix < 0) drain(false) }
            if (ix >= 0) codec.queueInputBuffer(ix, 0, 0, frames * 1_000_000L / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            drain(true)
            runCatching { codec.stop() }; codec.release()
            if (started) muxer.stop()
            muxer.release()
            wrote && file.length() > 0
        } catch (_: Exception) { abort(); false }

        override fun abort() { runCatching { codec.stop() }; runCatching { codec.release() }; runCatching { if (started) muxer.stop() }; runCatching { muxer.release() }; file.delete() }
    }

    /** True when this phone can write FLAC (nearly every one can). */
    val canFlac: Boolean by lazy {
        runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { it.isEncoder && it.supportedTypes.any { t -> t.equals(MediaFormat.MIMETYPE_AUDIO_FLAC, true) } } }.getOrDefault(false)
    }

    /** FLAC through the phone's own encoder. Android has no writer for the file around it, so that's done here: the opening
     *  words come from the encoder, the frames follow, and the length is filled in at the end so players can show it. */
    class FlacSink(private val file: File, val rate: Int, val channels: Int) : Sink {
        private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_FLAC).apply {
            configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_FLAC, rate, channels).apply {
                setInteger(MediaFormat.KEY_FLAC_COMPRESSION_LEVEL, 5); setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384 * channels)
            }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            start()
        }
        private val raf = RandomAccessFile(file, "rw").apply { setLength(0) }
        private val info = MediaCodec.BufferInfo()
        private var frames = 0L; private var opened = false; private var wrote = false

        private fun opening(b: ByteArray) {
            if (opened || b.isEmpty()) return
            val mark = "fLaC".toByteArray()
            if (b.size >= 4 && b.copyOf(4).contentEquals(mark)) raf.write(b)
            else if (b.size == 34) { raf.write(mark); raf.write(byteArrayOf(0x80.toByte(), 0, 0, 34)); raf.write(b) }   // only the facts themselves
            else { raf.write(mark); raf.write(b) }
            opened = true
        }
        private fun drain(end: Boolean) {
            var idle = 0
            while (true) {
                val ox = codec.dequeueOutputBuffer(info, if (end) 10_000 else 0)
                when {
                    ox == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> codec.outputFormat.getByteBuffer("csd-0")?.let { b -> opening(ByteArray(b.remaining()).also { b.get(it) }) }
                    ox >= 0 -> {
                        val ob = codec.getOutputBuffer(ox) ?: throw AudioCore.Failure(AudioCore.CANT_READ); ob.position(info.offset); ob.limit(info.offset + info.size)
                        val b = ByteArray(info.size).also { ob.get(it) }
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) opening(b)
                        else if (b.isNotEmpty()) { if (!opened) throw Failure(CANT_WRITE); raf.write(b); wrote = true }
                        codec.releaseOutputBuffer(ox, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                    else -> { if (!end) return; if (++idle > 3_000) return }
                }
            }
        }
        override fun write(x: FloatArray, n: Int) {
            var off = 0; var waits = 0
            while (off < n) {
                val ix = codec.dequeueInputBuffer(10_000)
                if (ix < 0) { drain(false); if (++waits > 18_000) throw Failure(CANT_WRITE); continue }
                waits = 0
                val ib = codec.getInputBuffer(ix) ?: throw AudioCore.Failure(AudioCore.CANT_READ); ib.clear(); ib.order(ByteOrder.LITTLE_ENDIAN)
                val take = min(ib.capacity() / 2 / channels * channels, n - off)
                for (i in 0 until take) ib.putShort(AudioMath.pcm16(x[off + i]).toShort())
                codec.queueInputBuffer(ix, 0, take * 2, frames * 1_000_000L / rate, 0)
                frames += take / channels; off += take
                drain(false)
            }
        }
        override fun finish(): Boolean = try {
            var ix = -1; var tries = 0
            while (ix < 0 && tries++ < 100) { ix = codec.dequeueInputBuffer(10_000); if (ix < 0) drain(false) }
            if (ix >= 0) codec.queueInputBuffer(ix, 0, 0, frames * 1_000_000L / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            drain(true)
            runCatching { codec.stop() }; codec.release()
            // How long it is: 36 bits, from the middle of byte 21 of the file.
            if (raf.length() > 42) {
                raf.seek(21); val b = raf.readUnsignedByte(); raf.seek(21); raf.write((b and 0xF0) or ((frames ushr 32) and 0xF).toInt())
                raf.writeInt((frames and 0xFFFFFFFFL).toInt())
            }
            raf.close()
            wrote
        } catch (_: Exception) { abort(); false }
        override fun abort() { runCatching { codec.stop() }; runCatching { codec.release() }; runCatching { raf.close() }; file.delete() }
    }

    /** Opens the right [Sink] for [format]. Opus only takes 48 kHz (and a few lower rates), so its rate is fixed there. */
    fun sink(file: File, format: AudioMath.Format, rate: Int, channels: Int, bitRate: Int = 128_000): Sink = when (format) {
        AudioMath.Format.WAV -> WavSink(file, rate, channels)
        AudioMath.Format.FLAC -> FlacSink(file, rate, channels)
        AudioMath.Format.OGG -> CodecSink(file, 48_000, channels, min(bitRate, 64_000 * channels), opus = true)
        AudioMath.Format.M4A -> { val r = AudioMath.aacRate(rate); CodecSink(file, r, channels, AudioMath.safeAacRate(bitRate, r, channels)) }
    }

    fun outRate(format: AudioMath.Format, rate: Int): Int = when (format) {
        AudioMath.Format.OGG -> 48_000
        AudioMath.Format.M4A -> AudioMath.aacRate(rate)
        AudioMath.Format.WAV -> rate
        AudioMath.Format.FLAC -> if (rate in 8_000..96_000) rate else 48_000
    }

    /** What happens to the sound on its way to the file: gains, filters, speed. Gets output chunks in order. */
    interface Shaper {
        /** [x] holds [n] interleaved samples at [rate]/[ch]; [piece] is which source and [atSec] where in it. */
        fun shape(x: FloatArray, n: Int, ch: Int, rate: Int, piece: Int, atSec: Double): FloatArray
        /** Anything held back (a speed changer's tail), at the end. */
        fun flush(ch: Int, rate: Int): FloatArray = FloatArray(0)
    }

    /**
     * Reads [pieces] one after another (with [gapSec] of silence between them), runs each chunk through [shaper], and
     * writes [out] as [format]. Rate and channels default to the first piece's own (stereo at most). Reports 0…1 as it
     * goes. Throws [Failure] with a plain message when it can't. Runs on the calling (background) thread.
     */
    fun render(ctx: Context, pieces: List<Piece>, out: File, format: AudioMath.Format, bitRate: Int = 128_000,
               channels: Int? = null, rate: Int? = null, gapSec: Double = 0.0, shaper: Shaper? = null,
               cancelled: () -> Boolean = { false }, progress: (Float) -> Unit = {}): File {
        if (pieces.isEmpty()) throw Failure(NO_AUDIO)
        val infos = pieces.map { info(ctx, it.uri) ?: throw Failure(NO_AUDIO) }
        val lens = pieces.mapIndexed { i, p ->
            val d = infos[i].durationSec
            val e = if (p.endSec > 0) min(p.endSec, if (d > 0) d else p.endSec) else d
            max(0.1, e - p.startSec)
        }
        val total = lens.sum() + gapSec * (pieces.size - 1)
        val ch = (channels ?: min(2, infos[0].channels)).coerceIn(1, 2)
        val r = outRate(format, rate ?: infos[0].rate)
        out.parentFile?.mkdirs()
        val s = try { sink(out, format, r, ch, bitRate) } catch (e: Exception) { throw Failure(CANT_WRITE) }
        var done = 0.0
        try {
            for ((i, p) in pieces.withIndex()) {
                if (cancelled()) { s.abort(); throw Failure("Stopped.") }
                if (i > 0 && gapSec > 0) {
                    val silence = FloatArray((gapSec * r).toInt() * ch)
                    val shaped = shaper?.shape(silence, silence.size, ch, r, i, -1.0) ?: silence
                    s.write(shaped, shaped.size)
                    done += gapSec
                }
                var conv: AudioMath.Converter? = null
                val base = done
                val ok = decode(ctx, p, cancelled, { inR, inC -> conv = AudioMath.Converter(inR, inC, r, ch) }) { x, n, at ->
                    val y = conv!!.push(x, n)
                    val z = shaper?.shape(y, y.size, ch, r, i, at) ?: y
                    if (z.isNotEmpty()) s.write(z, z.size)
                    progress(((base + at) / total).toFloat().coerceIn(0f, 0.99f))
                    true
                }
                if (!ok) { s.abort(); throw Failure(if (infos[i].durationSec <= 0) NO_AUDIO else CANT_READ) }
                done += lens[i]
            }
            shaper?.flush(ch, r)?.let { if (it.isNotEmpty()) s.write(it, it.size) }
            if (!s.finish()) { out.delete(); throw Failure(CANT_WRITE) }
            progress(1f)
            return out
        } catch (f: Failure) { runCatching { s.abort() }; throw f } catch (e: Exception) { s.abort(); throw Failure(CANT_WRITE) }
    }

    /** A new, empty file in Tenzy's own audio folder with a readable name. */
    fun outFile(ctx: Context, name: String, ext: String): File {
        val dir = File(ctx.cacheDir, "audio-out").apply { mkdirs() }
        var f = File(dir, "${AudioMath.safeName(name)}.$ext")
        var k = 2
        while (f.exists()) { f = File(dir, "${AudioMath.safeName(name)} $k.$ext"); k++ }
        return f
    }

    /** A picked file's own name, without its ending. */
    fun displayName(ctx: Context, uri: Uri): String = runCatching {
        if (uri.scheme == "file") return@runCatching File(uri.path ?: "").nameWithoutExtension
        ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.substringBeforeLast('.') else null
        }
    }.getOrNull()?.let { com.handytools.app.tools.FileNames.clean(it) }?.takeIf { it.isNotBlank() } ?: "Audio"

    fun sizeOf(ctx: Context, uri: Uri): Long = runCatching {
        if (uri.scheme == "file") return@runCatching File(uri.path ?: "").length()
        ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
    }.getOrDefault(0L).coerceAtLeast(0L)

    /** The file's ending as the picker gave it (mp3, m4a, wav…), lower case, or "". */
    fun extension(ctx: Context, uri: Uri): String = runCatching {
        val n = if (uri.scheme == "file") File(uri.path ?: "").name else ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: ""
        n.substringAfterLast('.', "").lowercase()
    }.getOrDefault("")
}
