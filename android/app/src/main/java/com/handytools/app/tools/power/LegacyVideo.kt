package com.handytools.app.tools.power

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.handytools.app.I18n
import com.handytools.app.ui.DoneNotice
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.WorkProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The native reader (android/native/tenzyff.c over FFmpeg, LGPL, built in CI by android/native/build-ffmpeg.sh as
 * separate shared libraries: decoders and demuxers only, no network code). A build without the libraries still runs:
 * [loaded] is false and old video falls back to "Open with another app" and "Ask us".
 */
object LegacyNative {
    val loaded: Boolean by lazy { runCatching { System.loadLibrary("tenzyff"); true }.getOrDefault(false) }
    @JvmStatic external fun open(path: String): Long
    @JvmStatic external fun info(h: Long): LongArray
    @JvmStatic external fun setOutput(h: Long, w: Int, hh: Int)
    @JvmStatic external fun next(h: Long, video: ByteBuffer, audio: ByteBuffer, out: LongArray): Int
    @JvmStatic external fun close(h: Long)
    @JvmStatic external fun version(): String
}

/**
 * Old video Android can't play (14 Dec, the Android twin of iOS LegacyVideo.swift): DVD VOB and MPEG-2, Windows Media,
 * Flash, RealVideo, DivX/AVI and camcorder files. FFmpeg decodes them on the phone (interlaced DVD and camcorder video is
 * deinterlaced with bwdif so moving edges don't comb); the phone's own encoders write an ordinary H.264/AAC MP4 that plays,
 * saves and shares anywhere. Open plays that MP4, and every video tool gets the MP4 first. Nothing leaves the phone.
 */
object LegacyVideo {
    /** Kinds that may need converting (the phone is asked first: one it already plays is left alone). */
    /** (.dat, .ps and .mod are left to their first bytes: most are data, PostScript and tracker music, not video.) */
    val EXTS = setOf("vob", "mpg", "mpeg", "mpe", "m1v", "m2v", "mpv", "m2p", "vro", "evo", "wmv", "asf", "wm",
        "flv", "f4v", "rm", "rmvb", "rv", "divx", "xvid", "avi", "dv", "dif", "tod", "mts", "m2ts", "m2t", "ts", "ogv", "3g2")

    val available: Boolean get() = LegacyNative.loaded

    /** "FFmpeg 7.1 (LGPL version 2.1 or later)", or null when this build has no reader. */
    fun version(): String? = if (available) runCatching { LegacyNative.version() }.getOrNull() else null

    /** What to call it on the converting card. */
    fun kindName(ext: String): String = when (ext.lowercase()) {
        "vob", "vro", "evo" -> "DVD video"
        "mpg", "mpeg", "mpe", "m1v", "m2v", "mpv", "m2p", "ps", "dat" -> "MPEG video"
        "wmv", "asf", "wm" -> "Windows Media video"
        "flv", "f4v" -> "Flash video"
        "rm", "rmvb", "rv" -> "RealVideo"
        "divx", "xvid", "avi" -> "AVI video"
        "dv", "dif", "mod", "tod", "mts", "m2ts", "m2t", "ts" -> "Camcorder video"
        else -> "Video"
    }

    /** True when the phone's own decoders can play every track (so no converting is needed). */
    fun playable(ctx: Context, uri: Uri): Boolean = runCatching {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(ctx, uri, null)
            if (ex.trackCount == 0) return@runCatching false
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            var video = false
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: return@runCatching false
                if (!mime.startsWith("video/") && !mime.startsWith("audio/")) continue
                if (mime.startsWith("video/")) video = true
                f.setString(MediaFormat.KEY_FRAME_RATE, null)
                if (list.findDecoderForFormat(f) == null) return@runCatching false
            }
            // A decoder is listed for each track, but some (MPEG-2 in a DVD program stream on many phones) still give no
            // picture: only a picture that really comes out counts as playable.
            video && runCatching {
                val r = MediaMetadataRetriever()
                try { r.setDataSource(ctx, uri); r.getFrameAtTime(0) != null } finally { r.release() }
            }.getOrDefault(false)
        } finally { ex.release() }
    }.getOrDefault(false)

    /** Old video this phone can't play but Tenzy can convert. Reads the file (call off the main thread). */
    fun needsConvert(ctx: Context, uri: Uri, name: String): Boolean {
        if (!available) return false
        val ext = name.substringAfterLast('.', "").lowercase()
        return (ext in EXTS || sniffOld(ctx, uri)) && !playable(ctx, uri)
    }

    /** By name or first bytes only (cheap, fine on the main thread): a kind that may need converting. */
    fun looksOld(ctx: Context, uri: Uri): Boolean {
        if (!available) return false
        val ext = runCatching { FileViewer.displayName(ctx, uri) }.getOrDefault("").substringAfterLast('.', "").lowercase()
        return (ext in EXTS && ext != "ts") || sniffOld(ctx, uri)
    }

    /**
     * A video tool's own picker handed it old video (a WMV in the gallery, a VOB from Files): it goes to its file page,
     * where it's made into an MP4 and every video tool then gets the MP4. True when it was sent there.
     */
    fun sendIfOld(ctx: Context, uri: Uri, openRoute: ((String) -> Unit)?): Boolean {
        if (openRoute == null || !looksOld(ctx, uri)) return false
        FileArrivals.give(listOf(uri))
        openRoute("fileoptions")
        return true
    }

    /** 26 Dec: sound the phone can't play but Tenzy converts (AIFF, CAF, WMA), by its first bytes. Cheap. */
    fun soundToConvert(ctx: Context, uri: Uri): Boolean {
        if (!available) return false
        val h = runCatching { ctx.contentResolver.openInputStream(uri)?.use { i -> val b = ByteArray(FileSniff.HEAD); var n = 0; while (n < b.size) { val r = i.read(b, n, b.size - n); if (r < 0) break; n += r }; b.copyOf(n) } }.getOrNull() ?: return false
        return FileSniff.mime(h) in setOf("audio/aiff", "audio/x-caf", "audio/x-ms-wma")
    }
    /** Sound to convert that the phone can't already play. Reads the file (off the main thread). */
    fun soundNeedsConvert(ctx: Context, uri: Uri): Boolean = soundToConvert(ctx, uri) && runCatching {
        val p = android.media.MediaPlayer(); try { p.setDataSource(ctx, uri); p.prepare(); p.duration <= 0 } finally { p.release() } }.getOrDefault(true)

    /** MPEG program stream / elementary stream, ASF (WMV), FLV or RealMedia by their first bytes. */
    fun sniffOld(ctx: Context, uri: Uri): Boolean {
        val h = runCatching { ctx.contentResolver.openInputStream(uri)?.use { i -> ByteArray(16).also { b -> i.read(b) } } }.getOrNull() ?: return false
        fun at(vararg s: Int) = s.indices.all { (h[it].toInt() and 0xFF) == s[it] }
        return at(0, 0, 1, 0xBA) || at(0, 0, 1, 0xB3) || at(0x30, 0x26, 0xB2, 0x75, 0x8E, 0x66, 0xCF, 0x11) && !soundToConvert(ctx, uri) || at(0x46, 0x4C, 0x56, 0x01) || at(0x2E, 0x52, 0x4D, 0x46)
    }

    /** The finished MP4 for a source, kept so the same file opened twice converts once. */
    fun cachedOutput(ctx: Context, name: String, size: Long): File {
        val dir = File(ctx.cacheDir, "converted").apply { mkdirs() }
        val base = name.substringBeforeLast('.', name).replace(Regex("[/\\\\:*?\"<>|]"), "_").ifBlank { "Video" }
        return File(dir, "$base-$size." + (if (name.substringAfterLast('.', "").lowercase() in setOf("aif", "aiff", "aifc", "caf", "wma")) "m4a" else "mp4"))
    }

    class Stats(val frames: Int, val deinterlaced: Long, val audioBytes: Long, val width: Int, val height: Int)

    /** The size the encoder will take: the picture as it's meant to look, at most 1080p, rounded the way encoders like. */
    internal fun encoderSize(w0: Int, h0: Int, supported: (Int, Int) -> Boolean): Pair<Int, Int> {
        var w = w0.coerceAtLeast(16); var h = h0.coerceAtLeast(16)
        val big = maxOf(w, h).toFloat() / 1920f; val small = minOf(w, h).toFloat() / 1080f
        val shrink = maxOf(big, small)
        if (shrink > 1f) { w = (w / shrink).toInt(); h = (h / shrink).toInt() }
        w = w / 2 * 2; h = h / 2 * 2
        if (supported(w, h)) return w to h
        val w16 = (w + 8) / 16 * 16; val h16 = (h + 8) / 16 * 16
        if (supported(w16, h16)) return w16 to h16
        return (w / 16 * 16).coerceAtLeast(16) to (h / 16 * 16).coerceAtLeast(16)
    }

    /**
     * Converts [src] to an MP4 at [dst]. [progress] gets 0…1; [cancelled] is asked between pictures. Blocking: run it off
     * the main thread. Throws on failure (and leaves no half-written file).
     */
    fun convert(src: File, dst: File, progress: (Float) -> Unit, cancelled: () -> Boolean): Stats {
        if (!available) throw IOException("no reader in this build")
        dst.delete()
        val h = LegacyNative.open(src.path)
        if (h == 0L) throw IOException("can't read ${src.name}")
        var venc: MediaCodec? = null; var aenc: MediaCodec? = null; var muxer: MediaMuxer? = null
        var ok = false
        try {
            val info = LegacyNative.info(h)
            // 26 Dec: sound only (AIFF, CAF, WMA): made into an M4A (AAC), the same reader, no picture.
            if (info[0] == 0L) { val bytes = sound(h, dst, progress, cancelled); ok = true; progress(1f); return Stats(0, 0, bytes, 0, 0) }
            val hasAudio = info[2] == 1L
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            fun fmt(w: Int, hh: Int) = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, hh).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE, (w * hh * 6).coerceIn(1_500_000, 10_000_000))
                setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            // (findEncoderForFormat refuses a format that names a frame rate on some phones, so the question leaves it out.)
            fun encoderFor(a: Int, b: Int): String? = list.findEncoderForFormat(fmt(a, b).apply { setString(MediaFormat.KEY_FRAME_RATE, null) })
            val (w, hh) = encoderSize(info[0].toInt(), info[1].toInt()) { a, b -> encoderFor(a, b) != null }
            LegacyNative.setOutput(h, w, hh)
            val vName = encoderFor(w, hh)
            val v = if (vName != null) MediaCodec.createByCodecName(vName) else MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            venc = v
            v.configure(fmt(w, hh), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            v.start()
            if (hasAudio) {
                val af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 48_000, 2).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
                }
                aenc = runCatching { MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).also { it.configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); it.start() } }.getOrNull()
            }
            val a = aenc
            val m = MediaMuxer(dst.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            val mux = Mux(m, if (a != null) 2 else 1)
            val ySize = w * hh; val frameSize = ySize + 2 * (w / 2) * (hh / 2)
            val vBuf = ByteBuffer.allocateDirect(frameSize).order(ByteOrder.nativeOrder())
            val aBuf = ByteBuffer.allocateDirect(512 * 1024).order(ByteOrder.nativeOrder())
            val out = LongArray(4)
            var frames = 0; var lastPts = 0L; var audioBytes = 0L; var lastAudioPts = 0L
            var lastReport = -1L
            while (true) {
                if (cancelled()) throw IOException("cancelled")
                val rc = LegacyNative.next(h, vBuf, aBuf, out)
                if (out[2] != lastReport) { lastReport = out[2]; progress((out[2] / 1000f).coerceIn(0f, 0.99f)) }
                if (rc == 0) break
                when (rc) {
                    1 -> { feedVideo(v, vBuf, frameSize, w, hh, out[0], mux, a, cancelled); frames++; lastPts = out[0] }
                    2 -> if (a != null) { feedAudio(a, aBuf, out[1].toInt(), out[0], mux, v); audioBytes += out[1]; lastAudioPts = out[0] }
                    else -> throw IOException("decode failed")
                }
                drain(v, Mux.VIDEO, mux, false)
                if (a != null) drain(a, Mux.AUDIO, mux, false)
            }
            if (frames == 0) throw IOException("no pictures")
            // A sound track that never got any sound gets a moment of silence, so the MP4 is whole.
            if (a != null) {
                if (audioBytes == 0L) {
                    aBuf.clear(); repeat(48_000 / 10 * 4) { aBuf.put(0.toByte()) }
                    feedAudio(a, aBuf, 48_000 / 10 * 4, 0L, mux, v)
                }
                endOfStream(a, lastAudioPts + 100_000)
            }
            endOfStream(v, lastPts + 33_000)
            drain(v, Mux.VIDEO, mux, true)
            if (a != null) drain(a, Mux.AUDIO, mux, true)
            if (!mux.started) throw IOException("encoder gave nothing")
            m.stop()
            ok = true
            progress(1f)
            return Stats(frames, out[3], audioBytes, w, hh)
        } finally {
            runCatching { venc?.stop() }; runCatching { venc?.release() }
            runCatching { aenc?.stop() }; runCatching { aenc?.release() }
            runCatching { muxer?.release() }
            LegacyNative.close(h)
            if (!ok) dst.delete()
        }
    }

    /** The sound alone into an M4A. Throws on failure; the caller removes a half-written file. */
    private fun sound(h: Long, dst: File, progress: (Float) -> Unit, cancelled: () -> Boolean): Long {
        val af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 48_000, 2).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 192_000); setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
        }
        val a = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        var m: MediaMuxer? = null
        try {
            a.configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); a.start()
            val muxer = MediaMuxer(dst.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4); m = muxer
            val mux = Mux(muxer, 1, soundOnly = true)
            val vBuf = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder())
            val aBuf = ByteBuffer.allocateDirect(512 * 1024).order(ByteOrder.nativeOrder())
            val out = LongArray(4); var bytes = 0L; var last = 0L
            while (true) {
                if (cancelled()) throw IOException("cancelled")
                val rc = LegacyNative.next(h, vBuf, aBuf, out)
                progress((out[2] / 1000f).coerceIn(0f, 0.99f))
                if (rc == 0) break
                if (rc != 2) throw IOException("decode failed")
                feedAudio(a, aBuf, out[1].toInt(), out[0], mux, null); bytes += out[1]; last = out[0]
                drain(a, Mux.AUDIO, mux, false)
            }
            if (bytes == 0L) throw IOException("no sound")
            endOfStream(a, last + 100_000); drain(a, Mux.AUDIO, mux, true)
            if (!mux.started) throw IOException("encoder gave nothing")
            muxer.stop()
            return bytes
        } finally { runCatching { a.stop() }; runCatching { a.release() }; runCatching { m?.release() } }
    }

    /** Starts the muxer once every track's format is known; samples that come earlier wait. */
    private class Mux(val muxer: MediaMuxer, val expect: Int, val soundOnly: Boolean = false) {
        companion object { const val VIDEO = 0; const val AUDIO = 1 }
        var started = false
        private val track = intArrayOf(-1, -1)
        private val waiting = ArrayList<Triple<Int, ByteBuffer, MediaCodec.BufferInfo>>()
        fun format(kind: Int, f: MediaFormat) {
            if (track[kind] >= 0 || started) return
            track[kind] = muxer.addTrack(f)
            if ((soundOnly && track[AUDIO] >= 0) || (track[VIDEO] >= 0 && (expect == 1 || track[AUDIO] >= 0))) {
                muxer.start(); started = true
                for ((k, b, i) in waiting) muxer.writeSampleData(track[k], b, i)
                waiting.clear()
            }
        }
        fun write(kind: Int, b: ByteBuffer, i: MediaCodec.BufferInfo) {
            if (started) { muxer.writeSampleData(track[kind], b, i); return }
            val copy = ByteBuffer.allocate(i.size); copy.put(b); copy.flip()
            waiting += Triple(kind, copy, MediaCodec.BufferInfo().apply { set(0, i.size, i.presentationTimeUs, i.flags) })
        }
    }

    /** Takes whatever the encoder has finished. With [toEnd], waits for its end-of-stream. */
    private fun drain(enc: MediaCodec, kind: Int, mux: Mux, toEnd: Boolean) {
        val bi = MediaCodec.BufferInfo()
        var idle = 0
        while (true) {
            val i = enc.dequeueOutputBuffer(bi, if (toEnd) 10_000 else 0)
            when {
                i == MediaCodec.INFO_TRY_AGAIN_LATER -> { if (!toEnd || ++idle > 3_000) return }
                i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> mux.format(kind, enc.outputFormat)
                i >= 0 -> {
                    idle = 0
                    val b = enc.getOutputBuffer(i)
                    if ((bi.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) bi.size = 0
                    if (b != null && bi.size > 0) { b.position(bi.offset); b.limit(bi.offset + bi.size); mux.write(kind, b, bi) }
                    enc.releaseOutputBuffer(i, false)
                    if ((bi.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                }
            }
        }
    }

    private fun inputIndex(enc: MediaCodec, kind: Int, mux: Mux, other: MediaCodec?, cancelled: () -> Boolean = { false }): Int {
        val still = com.handytools.app.tools.StillMoving()
        while (true) {
            val i = enc.dequeueInputBuffer(10_000)
            if (i >= 0) return i
            if (still.stuck(0)) throw IOException("the encoder stands still")
            if (cancelled()) throw IOException("cancelled")
            drain(enc, kind, mux, false)
            other?.let { drain(it, 1 - kind, mux, false) }
        }
    }

    private fun feedVideo(enc: MediaCodec, frame: ByteBuffer, size: Int, w: Int, h: Int, ptsUs: Long, mux: Mux, other: MediaCodec?, cancelled: () -> Boolean) {
        val i = inputIndex(enc, Mux.VIDEO, mux, other, cancelled)
        val img = runCatching { enc.getInputImage(i) }.getOrNull()
        if (img != null) {
            val planes = img.planes
            var src = 0
            for (p in 0 until 3) {
                val pw = if (p == 0) w else w / 2; val ph = if (p == 0) h else h / 2
                val plane = planes[p]; val buf = plane.buffer; val rs = plane.rowStride; val ps = plane.pixelStride
                if (ps == 1) {
                    for (r in 0 until ph) {
                        frame.limit(src + r * pw + pw); frame.position(src + r * pw)
                        buf.position(r * rs); buf.put(frame)
                    }
                    frame.limit(frame.capacity())
                } else {
                    for (r in 0 until ph) { val row = src + r * pw; val at = r * rs; for (c in 0 until pw) buf.put(at + c * ps, frame.get(row + c)) }
                }
                src += pw * ph
            }
            enc.queueInputBuffer(i, 0, size, ptsUs, 0)
        } else {
            val b = enc.getInputBuffer(i) ?: return
            b.clear(); frame.position(0); frame.limit(size); b.put(frame); frame.limit(frame.capacity())
            enc.queueInputBuffer(i, 0, size, ptsUs, 0)
        }
    }

    private fun feedAudio(enc: MediaCodec, pcm: ByteBuffer, bytes: Int, ptsUs: Long, mux: Mux, other: MediaCodec?) {
        var done = 0
        while (done < bytes) {
            val i = inputIndex(enc, Mux.AUDIO, mux, other)
            val b = enc.getInputBuffer(i) ?: return
            b.clear()
            val n = minOf(b.remaining() / 4 * 4, bytes - done)
            pcm.limit(done + n); pcm.position(done); b.put(pcm); pcm.limit(pcm.capacity())
            enc.queueInputBuffer(i, 0, n, ptsUs + (done / 4) * 1_000_000L / 48_000, 0)
            done += n
        }
    }

    private fun endOfStream(enc: MediaCodec, ptsUs: Long) {
        var i = -1
        repeat(200) { if (i < 0) i = enc.dequeueInputBuffer(10_000) }
        if (i >= 0) enc.queueInputBuffer(i, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
    }

    /** Length of a finished MP4 in milliseconds (0 when it isn't a playable video). */
    fun durationMs(f: File): Long = runCatching {
        val r = MediaMetadataRetriever()
        try { r.setDataSource(f.path); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L } finally { r.release() }
    }.getOrDefault(0L)

    fun clock(ms: Long): String { val s = (ms + 500) / 1000; return "%d:%02d".format(s / 60, s % 60) }
}

/**
 * Conversions run here, not in a screen: they keep going when Tenzy is in the background or the page is left, finish
 * with a notification if the person is away, and the same file opened again picks up the same job (or the finished MP4).
 */
object LegacyJobs {
    class Job(val key: String, val name: String) {
        var progress by mutableFloatStateOf(0f)
        var started by mutableStateOf(System.currentTimeMillis())
        var output by mutableStateOf<File?>(null)
        var failed by mutableStateOf(false)
        @Volatile var cancel = false
    }
    private val jobs = HashMap<String, Job>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun get(uri: Uri): Job? = synchronized(jobs) { jobs[uri.toString()] }

    /** The job for this file, started if it isn't already. [route] is the page a finished notification opens. */
    fun start(ctx: Context, uri: Uri, name: String, route: String): Job {
        val app = ctx.applicationContext
        synchronized(jobs) {
            jobs[uri.toString()]?.let { if (!it.failed && !it.cancel) return it }
            val job = Job(uri.toString(), name)
            jobs[uri.toString()] = job
            scope.launch {
                val size = FileViewer.sizeOf(app, uri)
                val out = LegacyVideo.cachedOutput(app, name, size)
                if (out.exists() && out.length() > 0) { job.progress = 1f; job.output = out; return@launch }
                val ext = name.substringAfterLast('.', "bin").lowercase()
                val src = if (uri.scheme == "file") File(uri.path ?: "") else FileViewer.copyToCache(app, uri, ext)
                val ok = src != null && runCatching {
                    LegacyVideo.convert(src, out, { p -> job.progress = p }, { job.cancel })
                }.isSuccess
                if (src != null && uri.scheme != "file") src.delete()
                if (ok) {
                    job.output = out
                    if (out.extension == "m4a") DoneNotice.finished(app, route, "Your recording", "Your recording is ready to play. Tap to hear it.")
                    else DoneNotice.finished(app, route, "Your video", "Your video is ready to play. Tap to see it.")
                } else if (!job.cancel) job.failed = true
            }
            return job
        }
    }

    /** The finished MP4 as an address other screens and apps can read. */
    fun shareable(ctx: Context, f: File): Uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
}

/** The card while an old video becomes an MP4: what's happening, a live bar and the time left. */
@Composable
fun LegacyConvertCard(job: LegacyJobs.Job, ext: String, sound: Boolean = ext.lowercase() in setOf("aif", "aiff", "aifc", "caf", "wma")) {
    HCard(Modifier.fillMaxWidth().testTag("file-converting")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Movie, null, Modifier.size(22.dp), tint = HandyColors.Accent)
                Spacer(Modifier.width(8.dp))
                Text(I18n.t(if (sound) ext.uppercase() + " audio" else LegacyVideo.kindName(ext)), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            Text(I18n.t(if (sound) "This phone can't play this kind of recording on its own, so Tenzy is turning it into an M4A on your phone." else "This phone can't play this kind of video on its own, so Tenzy is turning it into an MP4 on your phone."),
                style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            WorkProgress(if (sound) "Making it an M4A…" else "Making it an MP4…", (job.progress * 1000).toInt(), 1000, job.started)
        }
    }
}

/** The finished MP4, played right here: the picture, how long it plays, and the way to keep or send it. */
@Composable
fun ConvertedVideoPlayer(file: File) {
    val ctx = LocalContext.current
    var ms by remember(file) { mutableStateOf(0L) }
    LaunchedEffect(file) { ms = withContext(Dispatchers.IO) { LegacyVideo.durationMs(file) } }
    var view by remember { mutableStateOf<android.widget.VideoView?>(null) }
    DisposableEffect(file) { onDispose { runCatching { view?.stopPlayback() } } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AndroidView(
            factory = { c ->
                android.widget.VideoView(c).apply {
                    val mc = android.widget.MediaController(c); mc.setAnchorView(this); setMediaController(mc)
                    setVideoPath(file.path)
                    setOnPreparedListener { mp -> mp.isLooping = false; seekTo(1) }
                    view = this
                }
            },
            modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(12.dp)).testTag("converted-video"))
        if (ms > 0) Row(Modifier.testTag("converted-plays"), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CheckCircle, null, Modifier.size(18.dp), tint = HandyColors.Accent)
            Spacer(Modifier.width(6.dp))
            Text(I18n.t("Plays for") + " " + LegacyVideo.clock(ms), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
        Text(I18n.t("Made into an MP4 on your phone so it plays everywhere. The original file is unchanged."),
            style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        HPrimaryButton("Play", icon = Icons.Outlined.PlayArrow, modifier = Modifier.testTag("converted-play")) { runCatching { view?.start() } }
        HPrimaryButton("Save or share the MP4", icon = Icons.Outlined.Share) {
            com.handytools.app.tools.Share.files(ctx, listOf(file), "video/mp4")
        }
    }
}

/**
 * Open, for old video: the conversion (live, time left, keeps going in the background), then the MP4 plays here. If it
 * can't be read at all, [fallback] (Open with another app, Ask us) — never a dead end.
 */
@Composable
fun LegacyOpen(uri: Uri, name: String, fallback: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val job = remember(uri) { LegacyJobs.start(ctx, uri, name, "fileoptions") }
    val out = job.output
    when {
        out != null -> ConvertedVideoPlayer(out)
        job.failed -> fallback()
        else -> LegacyConvertCard(job, name.substringAfterLast('.', ""))
    }
}
