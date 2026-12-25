package com.handytools.app.tools.power

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer

/**
 * The phone's part of [Salvage]: a finished video is only handed over when it really holds a picture, and when the full re-make of a
 * damaged file fails, everything that can be read of it is copied out as it is (trim, mute, To MP4).
 */
object VideoRescue {
    /** A made file that holds a picture and a length: never an empty or a broken one. */
    fun usable(ctx: Context, f: File): Boolean {
        if (!f.exists() || f.length() < 1_000L) return false
        val x = MediaExtractor()
        val picture = try { x.setDataSource(f.absolutePath); val room = ByteBuffer.allocate(8_000_000)
            (0 until x.trackCount).any { t -> x.getTrackFormat(t).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/") && run { x.selectTrack(t); val n = runCatching { x.readSampleData(room, 0) }.getOrDefault(-1); x.unselectTrack(t); n > 0 } }
        } catch (_: Throwable) { false } finally { x.release() }
        if (!picture) return false
        val r = MediaMetadataRetriever()
        return try { r.setDataSource(f.absolutePath); (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) > 0L } catch (_: Throwable) { false } finally { runCatching { r.release() } }
    }

    /** What can be read of [uri] between [fromMs] and [toMs], copied as it is into an MP4, without its sound if [sound] is false. Null when no picture could be read. */
    fun copyOut(ctx: Context, uri: Uri, sound: Boolean = true, fromMs: Long = 0L, toMs: Long = Long.MAX_VALUE): Pair<File, Salvage.Saved>? {
        val out = File(File(ctx.cacheDir, "video-made").also { it.mkdirs() }, "tenzy-${System.nanoTime()}.mp4")
        val x = MediaExtractor(); var mux: MediaMuxer? = null; var started = false
        try {
            x.setDataSource(ctx, uri, null)
            val m = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            mux = m
            val to = HashMap<Int, Int>(); val pictures = HashSet<Int>()
            for (t in 0 until x.trackCount) {
                val f = x.getTrackFormat(t); val kind = f.getString(MediaFormat.KEY_MIME).orEmpty()
                val take = kind.startsWith("video/") && pictures.isEmpty() || sound && kind.startsWith("audio/") && to.size < 2
                if (!take) continue
                val n = runCatching { m.addTrack(f) }.getOrNull() ?: continue
                x.selectTrack(t); to[t] = n; if (kind.startsWith("video/")) { pictures += t; if (f.containsKey(MediaFormat.KEY_ROTATION)) runCatching { m.setOrientationHint(f.getInteger(MediaFormat.KEY_ROTATION)) } }
            }
            if (pictures.isEmpty()) return null
            runCatching { MediaMetadataRetriever().let { r -> try { r.setDataSource(ctx, uri); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()?.let { d -> m.setOrientationHint(d) } } finally { r.release() } } }
            m.start(); started = true
            if (fromMs > 0) x.seekTo(fromMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val room = ByteBuffer.allocate(16 * 1024 * 1024); val info = MediaCodec.BufferInfo()
            val saved = Salvage.copy(read = {
                room.clear(); val size = x.readSampleData(room, 0)
                if (size < 0) null else Salvage.Piece(x.sampleTrackIndex, x.sampleTime, size, x.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0).also { x.advance() }
            }, write = { p, at ->
                info.set(0, p.size, at, if (p.whole) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0); room.position(0); room.limit(p.size)
                m.writeSampleData(to.getValue(p.track), room, info)
            }, picture = { it in pictures }, fromUs = fromMs * 1000, toUs = if (toMs == Long.MAX_VALUE) Long.MAX_VALUE else toMs * 1000)
            runCatching { m.stop() }; runCatching { m.release() }; mux = null
            return if (saved.usable && usable(ctx, out)) out to saved else { out.delete(); null }
        } catch (_: Throwable) { out.delete(); return null }
        finally { x.release(); mux?.let { runCatching { if (started) it.stop() }; runCatching { it.release() } } }
    }

    /**
     * The re-make failed: everything that can be read is copied out; and when even that can't be made, the pictures are decoded through
     * and the part before the damage is saved (25 Dec: noise inside the pictures). With what to say beside it. Null: nothing could be saved.
     */
    fun saveWhatCan(ctx: Context, uri: Uri, sound: Boolean, fromMs: Long = 0L, toMs: Long = Long.MAX_VALUE): Pair<File, String?>? {
        copyOut(ctx, uri, sound, fromMs, toMs)?.let { (f, s) -> return f to note(s) }
        val at = com.handytools.app.tools.DamagedFile.breaksAt(ctx, uri) ?: return null
        if (at <= fromMs + 500) return null
        return copyOut(ctx, uri, sound, fromMs, minOf(toMs, at))?.let { (f, _) -> f to com.handytools.app.I18n.f(com.handytools.app.tools.DamagedFile.FROM, com.handytools.app.tools.DamagedFile.clock(at)) }
    }

    /** What the page says when only part of it could be saved. */
    fun note(s: Salvage.Saved): String? = if (!s.damaged) null else com.handytools.app.I18n.f("Part of this video is damaged. Here's everything that could be read: %@.", clock(s.seconds))
    private fun clock(sec: Double): String { val t = sec.toLong(); return if (t >= 3600) "%d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60) else "%d:%02d".format(t / 60, t % 60) }
}
