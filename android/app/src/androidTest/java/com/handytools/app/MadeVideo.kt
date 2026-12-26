package com.handytools.app

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.sin

/**
 * A real video made on the phone for the tests: H.264 picture of a disk moving across a soft gradient with fine grain (so the bitrate is
 * really used), and an AAC tone that rises and falls, muxed into an MP4. [bitrate] is constant, so the file is as big as asked.
 */
object MadeVideo {
    fun make(out: File, seconds: Int, w: Int = 1280, h: Int = 720, fps: Int = 30, bitrate: Int = 24_000_000, sound: Boolean = true): File {
        val frames = seconds * fps
        val vf = MediaFormat.createVideoFormat("video/avc", w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate); setInteger(MediaFormat.KEY_FRAME_RATE, fps); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
        }
        val video = MediaCodec.createEncoderByType("video/avc").apply { configure(vf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); start() }
        val rate = 44_100
        val audio = if (!sound) null else MediaCodec.createEncoderByType("audio/mp4a-latm").apply {
            configure(MediaFormat.createAudioFormat("audio/mp4a-latm", rate, 1).apply { setInteger(MediaFormat.KEY_BIT_RATE, 128_000); setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC) }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); start()
        }
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var vt = -1; var at = -1; var started = false
        val pendingV = ArrayList<Pair<ByteBuffer, MediaCodec.BufferInfo>>(); val pendingA = ArrayList<Pair<ByteBuffer, MediaCodec.BufferInfo>>()
        fun write(track: Int, buf: ByteBuffer, info: MediaCodec.BufferInfo, pend: MutableList<Pair<ByteBuffer, MediaCodec.BufferInfo>>) {
            if (!started) { val c = ByteBuffer.allocate(info.size); buf.position(info.offset); buf.limit(info.offset + info.size); c.put(buf); c.flip()
                pend += c to MediaCodec.BufferInfo().apply { set(0, info.size, info.presentationTimeUs, info.flags) } }
            else muxer.writeSampleData(track, buf, info)
        }
        fun tryStart() {
            if (started || vt < 0 || (audio != null && at < 0)) return
            muxer.start(); started = true
            pendingV.forEach { muxer.writeSampleData(vt, it.first, it.second) }; pendingA.forEach { muxer.writeSampleData(at, it.first, it.second) }
            pendingV.clear(); pendingA.clear()
        }
        fun drain(codec: MediaCodec, isVideo: Boolean, end: Boolean): Boolean {
            val info = MediaCodec.BufferInfo()
            while (true) {
                val i = codec.dequeueOutputBuffer(info, if (end) 10_000 else 0)
                when {
                    i == MediaCodec.INFO_TRY_AGAIN_LATER -> return false
                    i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { if (isVideo) vt = muxer.addTrack(codec.outputFormat) else at = muxer.addTrack(codec.outputFormat); tryStart() }
                    i >= 0 -> {
                        val b = codec.getOutputBuffer(i)!!
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (info.size > 0) write(if (isVideo) vt else at, b, info, if (isVideo) pendingV else pendingA)
                        codec.releaseOutputBuffer(i, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
                    }
                }
            }
        }
        val rnd = java.util.Random(7)
        val grain = ByteArray(w * h).also { rnd.nextBytes(it) }
        var f = 0; var vDone = false; var aDone = audio == null
        val samplesPerFrame = rate / fps; var sample = 0L; var aSent = false
        while (!vDone || !aDone) {
            if (f <= frames) {
                val ii = video.dequeueInputBuffer(10_000)
                if (ii >= 0) {
                    if (f == frames) { video.queueInputBuffer(ii, 0, 0, f * 1_000_000L / fps, MediaCodec.BUFFER_FLAG_END_OF_STREAM) }
                    else {
                        val img = video.getInputImage(ii)!!
                        val cx = (w * (0.15 + 0.7 * f / frames)).toInt(); val cy = (h * (0.5 + 0.25 * sin(f * 2 * PI / fps))).toInt(); val r = h / 6
                        val yP = img.planes[0]; val yb = yP.buffer; val row = ByteArray(w)
                        for (y in 0 until h) {
                            for (x in 0 until w) {
                                val inside = (x - cx) * (x - cx) + (y - cy) * (y - cy) < r * r
                                row[x] = ((if (inside) 200 else 60 + 90 * x / w) + (grain[(y * w + x + f * 31) % grain.size].toInt() and 7)).toByte()
                            }
                            if (yP.pixelStride == 1) { yb.position(y * yP.rowStride); yb.put(row) } else for (x in 0 until w) yb.put(y * yP.rowStride + x * yP.pixelStride, row[x])
                        }
                        for (p in 1..2) { val pl = img.planes[p]; val b = pl.buffer
                            for (y in 0 until h / 2) for (x in 0 until w / 2) b.put(y * pl.rowStride + x * pl.pixelStride, (if (p == 1) 100 + 60 * y * 2 / h else 150).toByte()) }
                        video.queueInputBuffer(ii, 0, w * h * 3 / 2, f * 1_000_000L / fps, 0)
                    }
                    f++
                }
            }
            if (!vDone) vDone = drain(video, true, f > frames)
            if (audio != null && !aDone) {
                if (!aSent) {
                    val ai = audio.dequeueInputBuffer(0)
                    if (ai >= 0) {
                        val total = seconds.toLong() * rate
                        if (sample >= total) { audio.queueInputBuffer(ai, 0, 0, sample * 1_000_000 / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM); aSent = true }
                        else {
                            val b = audio.getInputBuffer(ai)!!; b.clear()
                            val n = minOf(samplesPerFrame.toLong() * 4, total - sample, (b.capacity() / 2).toLong()).toInt()
                            for (k in 0 until n) { val t = (sample + k).toDouble() / rate; val v = (sin(2 * PI * (330 + 110 * sin(t)) * t) * 9000 * (0.6 + 0.4 * sin(t * 3))).toInt(); b.put((v and 0xFF).toByte()); b.put((v shr 8 and 0xFF).toByte()) }
                            audio.queueInputBuffer(ai, 0, n * 2, sample * 1_000_000 / rate, 0); sample += n
                        }
                    }
                }
                aDone = drain(audio, false, aSent)
            }
        }
        video.stop(); video.release(); audio?.stop(); audio?.release(); muxer.stop(); muxer.release()
        return out
    }
}
