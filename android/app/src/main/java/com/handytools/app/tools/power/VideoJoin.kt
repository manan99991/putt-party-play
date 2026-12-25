package com.handytools.app.tools.power

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer

/** The phone's part of [JoinPlan]: clips made the same way joined by copying every picture as it is. Null when they can't be (the caller re-makes them). */
object VideoJoin {
    private fun track(f: MediaFormat): JoinPlan.Track {
        fun i(k: String) = if (f.containsKey(k)) runCatching { f.getInteger(k) }.getOrDefault(0) else 0
        val setup = listOf("csd-0", "csd-1", "csd-2").mapNotNull { k -> f.getByteBuffer(k)?.let { b -> val d = b.duplicate(); val a = ByteArray(d.remaining()); d.get(a); a.joinToString("") { "%02x".format(it) } } }
        return JoinPlan.Track(f.getString(MediaFormat.KEY_MIME).orEmpty(), i(MediaFormat.KEY_WIDTH), i(MediaFormat.KEY_HEIGHT), i(MediaFormat.KEY_SAMPLE_RATE), i(MediaFormat.KEY_CHANNEL_COUNT), setup, i(MediaFormat.KEY_ROTATION))
    }
    private class Read(val x: MediaExtractor, val picture: Int, val sound: Int, val clip: JoinPlan.Clip, val pf: MediaFormat, val sf: MediaFormat?)

    private fun read(ctx: Context, u: Uri): Read? {
        val x = MediaExtractor()
        return try {
            x.setDataSource(ctx, u, null)
            var p = -1; var s = -1
            for (t in 0 until x.trackCount) { val m = x.getTrackFormat(t).getString(MediaFormat.KEY_MIME).orEmpty(); if (p < 0 && m.startsWith("video/")) p = t else if (s < 0 && m.startsWith("audio/")) s = t }
            if (p < 0) { x.release(); return null }
            // The last picture's and the last sound's times, and the time between pictures, read from the pieces themselves.
            val times = ArrayList<Long>(); var lastP = 0L; var lastS = 0L
            x.selectTrack(p); if (s >= 0) x.selectTrack(s)
            while (true) { val t = x.sampleTime; if (t < 0) break; if (x.sampleTrackIndex == p) { if (times.size < 60) times += t; lastP = maxOf(lastP, t) } else lastS = maxOf(lastS, t); if (!x.advance()) break }
            x.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            val pf = x.getTrackFormat(p); val sf = if (s >= 0) x.getTrackFormat(s) else null
            Read(x, p, s, JoinPlan.Clip(track(pf), sf?.let(::track), lastP, lastS, JoinPlan.frame(times)), pf, sf)
        } catch (_: Throwable) { x.release(); null }
    }

    fun join(ctx: Context, clips: List<Uri>): File? {
        // A film with a part it doesn't show (an edit list) is shown as it plays only when it's made again.
        if (clips.any { runCatching { Hidden.of(ctx, it) }.getOrNull() != null }) return null
        val reads = clips.map { read(ctx, it) }
        try {
            if (reads.any { it == null }) return null
            val r = reads.filterNotNull(); val plan = r.map { it.clip }
            if (!JoinPlan.copyable(plan)) return null
            val out = File(File(ctx.cacheDir, "video-steps").also { it.mkdirs() }, "tenzy-${System.nanoTime()}.mp4")
            val m = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var ok = false
            try {
                val vp = m.addTrack(r[0].pf); val sp = r[0].sf?.let { m.addTrack(it) }
                plan[0].picture?.turn?.takeIf { it != 0 }?.let { m.setOrientationHint(it) }
                m.start()
                val room = ByteBuffer.allocate(16 * 1024 * 1024); val info = MediaCodec.BufferInfo()
                for ((i, c) in r.withIndex()) {
                    val shift = JoinPlan.starts(plan)[i]
                    while (true) {
                        room.clear(); val n = c.x.readSampleData(room, 0); if (n < 0) break
                        val to = if (c.x.sampleTrackIndex == c.picture) vp else sp
                        if (to != null) {
                            info.set(0, n, c.x.sampleTime + shift, if (c.x.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                            m.writeSampleData(to, room, info)
                        }
                        if (!c.x.advance()) break
                    }
                }
                m.stop(); ok = true
            } catch (_: Throwable) { ok = false } finally { runCatching { m.release() }; if (!ok) out.delete() }
            return out.takeIf { ok && VideoRescue.usable(ctx, it) }
        } finally { reads.forEach { it?.x?.release() } }
    }
}
