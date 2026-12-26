package com.handytools.app.tools.animate

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Add-your-music-on-the-beat for Animate (iPhone parity). Everything runs on the phone:
 *  - decode a picked song to mono PCM (any format the phone can read),
 *  - find its tempo and the first downbeat with an energy-onset autocorrelation (pure, unit-tested),
 *  - [AnimatePlan.timeline] snaps each photo's time to a whole number of beats, so cuts land on the beat,
 *  - the song is re-encoded to AAC and muxed into the finished MP4, trimmed/looped to the video and started on
 *    the first beat so the downbeat lands with the first cut.
 * Best-effort throughout: any failure returns null and the video is still made, just silent — never a crash or hang.
 */
object BeatSync {
    const val ANALYSIS_RATE = 22_050

    data class Song(val pcm: FloatArray, val rate: Int, val durationSec: Double, val periodSec: Double, val firstBeatSec: Double, val bpm: Int)

    /** Decode + analyse a picked song. Heavy — call off the main thread. Null if it can't be read. */
    fun analyze(ctx: Context, uri: Uri, maxSeconds: Int = 120): Song? {
        val (pcm, rate) = decodeMonoPcm(ctx, uri, ANALYSIS_RATE, maxSeconds) ?: return null
        if (pcm.size < rate) return null   // under a second of audio: nothing to lock onto
        val (period, firstBeat) = detectPeriod(pcm, rate)
        return Song(pcm, rate, pcm.size.toDouble() / rate, period, firstBeat, (60.0 / period).roundToInt())
    }

    /** Decode any phone-readable audio to mono float PCM at [targetRate]. Null on failure. */
    fun decodeMonoPcm(ctx: Context, uri: Uri, targetRate: Int, maxSeconds: Int): Pair<FloatArray, Int>? {
        val ex = MediaExtractor()
        return try {
            ex.setDataSource(ctx, uri, null)
            var track = -1; var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { track = i; fmt = f; break }
            }
            if (track < 0 || fmt == null) return null
            ex.selectTrack(track)
            val srcRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
            val dec = MediaCodec.createDecoderByType(mime)
            dec.configure(fmt, null, null, 0)
            dec.start()
            val info = MediaCodec.BufferInfo()
            val out = ArrayList<Float>(targetRate * min(maxSeconds, 120))
            val maxSamples = srcRate.toLong() * maxSeconds   // in source mono-sample time
            var monoSeen = 0L
            val stride = max(1, srcRate / targetRate)         // simple decimation to the analysis rate
            var inDone = false; var outDone = false; var strideCount = 0
            val still = com.handytools.app.tools.StillMoving(); var steps = 0L
            while (!outDone) {
                if (still.stuck(steps)) { com.handytools.app.tools.Trouble.stood(ctx, listOf(uri)); return null }
                if (!inDone) {
                    val ii = dec.dequeueInputBuffer(10_000)
                    if (ii >= 0) {
                        steps++
                        val ib = dec.getInputBuffer(ii) ?: throw java.io.IOException("the media decoder gave no buffer")
                        val sz = ex.readSampleData(ib, 0)
                        if (sz < 0) { dec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { dec.queueInputBuffer(ii, 0, sz, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val oi = dec.dequeueOutputBuffer(info, 10_000)
                if (oi >= 0) {
                    steps++
                    val ob = dec.getOutputBuffer(oi)
                    if (ob != null && info.size > 0) {
                        ob.position(info.offset); ob.limit(info.offset + info.size)
                        val sb = ob.asShortBuffer()
                        var i = 0
                        val count = sb.remaining()
                        while (i + channels <= count) {
                            var acc = 0
                            for (c in 0 until channels) acc += sb.get(i + c).toInt()
                            if (strideCount % stride == 0) out.add((acc.toFloat() / channels) / 32768f)
                            strideCount++
                            i += channels
                            monoSeen++
                        }
                    }
                    dec.releaseOutputBuffer(oi, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                }
                if (monoSeen >= maxSamples) outDone = true
            }
            dec.stop(); dec.release()
            if (out.isEmpty()) null else out.toFloatArray() to (srcRate / stride)
        } catch (_: Throwable) { null } finally { runCatching { ex.release() } }
    }

    /** Tempo period (s) and first-beat time (s) from mono PCM, by onset-envelope autocorrelation. Pure; unit-tested. */
    fun detectPeriod(pcm: FloatArray, rate: Int): Pair<Double, Double> {
        val hop = max(1, rate / 100)                    // ~10 ms frames
        val frames = pcm.size / hop
        if (frames < 8) return 0.5 to 0.0
        val energy = DoubleArray(frames)
        for (f in 0 until frames) {
            var e = 0.0
            val base = f * hop
            for (j in 0 until hop) { val v = pcm[base + j].toDouble(); e += v * v }
            energy[f] = sqrt(e / hop)
        }
        // Half-wave-rectified difference = onset strength.
        val onset = DoubleArray(frames)
        for (f in 1 until frames) onset[f] = max(0.0, energy[f] - energy[f - 1])
        val framesPerSec = rate.toDouble() / hop
        // Search 60–180 BPM.
        val minLag = max(1, (framesPerSec * 60.0 / 180.0).toInt())
        val maxLag = min(frames - 1, (framesPerSec * 60.0 / 60.0).toInt())
        var bestLag = minLag; var bestScore = -1.0
        for (lag in minLag..maxLag) {
            var s = 0.0
            for (f in lag until frames) s += onset[f] * onset[f - lag]
            if (s > bestScore) { bestScore = s; bestLag = lag }
        }
        val period = bestLag / framesPerSec
        // First beat: the first onset peak that stands clearly above the average, within the first ~3 s.
        val avg = onset.average().coerceAtLeast(1e-9)
        var firstBeatFrame = 0
        val limit = min(frames - 1, (framesPerSec * 3).toInt())
        for (f in 1 until limit) if (onset[f] > avg * 2.5 && onset[f] >= onset[f - 1] && onset[f] >= onset.getOrElse(f + 1) { 0.0 }) { firstBeatFrame = f; break }
        return period to (firstBeatFrame / framesPerSec)
    }

    // ------------------------------------------------------------------ muxing

    private fun ptsUs(sample: Long, rate: Int) = sample * 1_000_000L / rate

    /** Re-encode [song] to AAC and mux it into [video] (video copied, audio trimmed/looped to the video length and
     *  started on the first beat). Returns the new file, or null on any failure (caller keeps the silent video). */
    fun addMusic(video: File, song: Song, dir: File): File? {
        if (!video.exists()) return null
        dir.mkdirs()
        val out = File(dir, "animate-music-${System.nanoTime()}.mp4")
        val ex = MediaExtractor()
        var muxer: MediaMuxer? = null
        var ok = false
        try {
            ex.setDataSource(video.path)
            var vIdx = -1; var vFmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) { vIdx = i; vFmt = f; break }
            }
            if (vIdx < 0 || vFmt == null) return null
            val durUs = runCatching {
                MediaMetadataRetriever().run { setDataSource(video.path); val d = extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L; release(); d * 1000L }
            }.getOrDefault(0L)
            if (durUs <= 0L) return null
            val rate = song.rate
            val totalSamples = (durUs * rate / 1_000_000L)
            val startSample = (song.firstBeatSec * rate).toLong().coerceIn(0L, max(0L, song.pcm.size - 1L))
            muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val vTrack = muxer.addTrack(vFmt)
            var aTrack = -1; var started = false
            encodeAac(song.pcm, rate, startSample, totalSamples,
                onFormat = { af -> aTrack = muxer!!.addTrack(af); muxer!!.start(); started = true },
                onSample = { buf, info -> if (started) muxer!!.writeSampleData(aTrack, buf, info) })
            if (!started) return null
            // Copy the video samples.
            ex.selectTrack(vIdx)
            val cap = if (vFmt.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) vFmt.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(1 shl 20) else (1 shl 21)
            val vbuf = ByteBuffer.allocate(cap)
            val vinfo = MediaCodec.BufferInfo()
            while (true) {
                val sz = ex.readSampleData(vbuf, 0)
                if (sz < 0) break
                vinfo.offset = 0; vinfo.size = sz; vinfo.presentationTimeUs = ex.sampleTime
                vinfo.flags = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                muxer.writeSampleData(vTrack, vbuf, vinfo)
                if (!ex.advance()) break
            }
            ok = true
        } catch (_: Throwable) {
            ok = false
        } finally {
            runCatching { if (ok) muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { ex.release() }
        }
        return if (ok && out.length() > 0) out else { out.delete(); null }
    }

    /** Write mono PCM to a standalone AAC .m4a (used by tests, and available for "save the audio"). */
    fun writeM4a(pcm: FloatArray, rate: Int, out: File): Boolean {
        var muxer: MediaMuxer? = null
        var aTrack = -1; var started = false; var ok = false
        try {
            muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val m = muxer
            encodeAac(pcm, rate, 0L, pcm.size.toLong(),
                onFormat = { af -> aTrack = m.addTrack(af); m.start(); started = true },
                onSample = { buf, info -> if (started) m.writeSampleData(aTrack, buf, info) })
            ok = started
        } catch (_: Throwable) { ok = false } finally {
            runCatching { if (ok) muxer?.stop() }; runCatching { muxer?.release() }
        }
        return if (ok && out.length() > 0) true else { out.delete(); false }
    }

    /** Encode [totalSamples] of mono PCM (looping from [startSample]) to AAC, calling [onFormat] once and [onSample]
     *  per encoded packet. Shared by [addMusic] and [writeM4a]. */
    private fun encodeAac(pcm: FloatArray, rate: Int, startSample: Long, totalSamples: Long,
                          onFormat: (MediaFormat) -> Unit, onSample: (ByteBuffer, MediaCodec.BufferInfo) -> Unit) {
        val n = pcm.size
        if (n == 0 || totalSamples <= 0) return
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        enc.start()
        val info = MediaCodec.BufferInfo()
        var fed = 0L; var inDone = false; var outDone = false
        try {
            val still = com.handytools.app.tools.StillMoving(); var steps = 0L
            while (!outDone) {
                if (still.stuck(steps)) throw java.io.IOException("the encoder stands still")
                if (!inDone) {
                    val ii = enc.dequeueInputBuffer(10_000)
                    if (ii >= 0) {
                        steps++
                        val ib = enc.getInputBuffer(ii) ?: throw java.io.IOException("the media decoder gave no buffer"); ib.clear()
                        val remaining = totalSamples - fed
                        if (remaining <= 0L) {
                            enc.queueInputBuffer(ii, 0, 0, ptsUs(fed, rate), MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true
                        } else {
                            val capSamples = ib.capacity() / 2
                            val toWrite = min(capSamples.toLong(), remaining).toInt()
                            val pts = ptsUs(fed, rate)
                            for (j in 0 until toWrite) {
                                val idx = ((startSample + fed + j) % n).toInt()
                                ib.putShort((pcm[idx].coerceIn(-1f, 1f) * 32767f).toInt().toShort())
                            }
                            enc.queueInputBuffer(ii, 0, toWrite * 2, pts, 0); fed += toWrite
                        }
                    }
                }
                var oi = enc.dequeueOutputBuffer(info, 10_000)
                while (true) {
                    if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { onFormat(enc.outputFormat) }
                    else if (oi >= 0) {
                        steps++
                        val ob = enc.getOutputBuffer(oi) ?: throw java.io.IOException("the media decoder gave no buffer")
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (info.size > 0) { ob.position(info.offset); ob.limit(info.offset + info.size); onSample(ob, info) }
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                        enc.releaseOutputBuffer(oi, false)
                    } else break
                    if (outDone) break
                    oi = enc.dequeueOutputBuffer(info, 0)
                }
            }
        } finally {
            runCatching { enc.stop() }; runCatching { enc.release() }
        }
    }
}
