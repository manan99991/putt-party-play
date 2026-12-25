package com.handytools.app.tools.power

import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Codec
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/** One video or sound export, run to its end. Stopping the job that waits for it stops the export too. */
@OptIn(UnstableApi::class)
object VideoJob {
    /** The library gives up by itself after 10 seconds without a finished frame, which a slow or busy phone passes on a heavy effect while still
     *  working. It is told to wait longer than [com.handytools.app.tools.StillMoving] does, so that one rule decides, and can say which file it was. */
    const val PATIENCE_MS = 600_000L
    const val STUCK = "it stopped part of the way"
    /** Pictures and pieces of sound written by any export so far: a number that grows is a job that moves, also when the file or the per cent doesn't show it. */
    internal val written = java.util.concurrent.atomic.AtomicLong()
    private class Counted(private val m: androidx.media3.muxer.Muxer) : androidx.media3.muxer.Muxer by m {
        override fun writeSampleData(trackToken: androidx.media3.muxer.Muxer.TrackToken, byteBuffer: java.nio.ByteBuffer, bufferInfo: android.media.MediaCodec.BufferInfo) { written.incrementAndGet(); m.writeSampleData(trackToken, byteBuffer, bufferInfo) }
        /** Of what the original says about itself only its day goes along: never where it was filmed, or with what. */
        override fun addMetadataEntry(metadataEntry: androidx.media3.common.Metadata.Entry) { if (metadataEntry is androidx.media3.container.Mp4TimestampData || metadataEntry is androidx.media3.container.Mp4OrientationData) m.addMetadataEntry(metadataEntry) }
    }
    private class Counts : androidx.media3.muxer.Muxer.Factory {
        private val f = androidx.media3.transformer.DefaultMuxer.Factory()
        override fun create(path: String): androidx.media3.muxer.Muxer = Counted(f.create(path))
        override fun getSupportedSampleMimeTypes(trackType: Int) = f.getSupportedSampleMimeTypes(trackType)
    }
    /**
     * Up to Android 11 a video's pictures are handed over one at a time. The library lets five wait there, as on newer phones, and trusts a setting that
     * Android 11 doesn't have (it came with 12): the waiting ones overwrote each other, and every film made again lost its last four pictures and stood still
     * for them (24 Dec). It does the same itself on two phones it knows this of.
     */
    private class OneAtATime(private val c: Codec) : Codec by c {
        override fun getMaxPendingFrameCount() = 1
    }
    private class Careful(private val f: Codec.DecoderFactory) : Codec.DecoderFactory {
        override fun createForAudioDecoding(format: Format): Codec = f.createForAudioDecoding(format)
        override fun createForVideoDecoding(format: Format, outputSurface: Surface, requestSdrToneMapping: Boolean): Codec = OneAtATime(f.createForVideoDecoding(format, outputSurface, requestSdrToneMapping))
    }
    /** Makes every picture and sound afresh, whatever could have been copied. */
    private class Afresh(private val f: Codec.EncoderFactory) : Codec.EncoderFactory {
        override fun createForAudioEncoding(format: Format): Codec = f.createForAudioEncoding(format)
        override fun createForVideoEncoding(format: Format): Codec = f.createForVideoEncoding(format)
        override fun audioNeedsEncoding() = true
        override fun videoNeedsEncoding() = true
    }
    /** For the tests: as it was up to 1.0.24. */
    @Volatile internal var asBefore = false
    /** One of the films read next holds a part that isn't shown ([Hidden]). Set and read on the main thread, around the start of one export. */
    private var afresh = false
    internal suspend fun hides(ctx: android.content.Context, from: List<android.net.Uri>): Boolean = !asBefore && withContext(Dispatchers.IO) { from.distinct().any { Hidden.of(ctx, it) != null } }
    internal fun <T> starting(hidden: Boolean, start: () -> T): T { afresh = hidden; try { return start() } finally { afresh = false } }
    /** Every export starts from this one. */
    fun builder(ctx: android.content.Context): Transformer.Builder = Transformer.Builder(ctx).setMaxDelayBetweenMuxerSamplesMs(PATIENCE_MS).setMuxerFactory(Counts())
        .apply { if (afresh) setEncoderFactory(Afresh(androidx.media3.transformer.DefaultEncoderFactory.Builder(ctx).build())) }
        .apply { if (android.os.Build.VERSION.SDK_INT <= 30) setAssetLoaderFactory(DefaultAssetLoaderFactory(ctx, Careful(DefaultDecoderFactory.Builder(ctx).build()), Clock.DEFAULT)) }

    /** The films and sounds an export reads. */
    fun sources(c: Composition): List<android.net.Uri> = c.sequences.flatMap { q -> q.editedMediaItems }.mapNotNull { it.mediaItem.localConfiguration?.uri }

    /** [start] builds and starts the export with the listener it's given. Null when it worked, otherwise why it didn't. */
    suspend fun run(ctx: android.content.Context, /** What it reads, to say which is damaged. */ from: List<android.net.Uri>, /** Where it writes: a file that grows is a job that moves. */ out: java.io.File, progress: (Float) -> Unit, start: (Transformer.Listener) -> Transformer): String? = withContext(Dispatchers.Main) {
        val hidden = hides(ctx, from)
        coroutineScope {
            var t: Transformer? = null; var giveUp: (() -> Unit)? = null
            val ticker = launch {
                val h = ProgressHolder()
                val still = com.handytools.app.tools.StillMoving()
                while (true) { delay(300); t?.let {
                    if (it.getProgress(h) == Transformer.PROGRESS_STATE_AVAILABLE) progress(h.progress / 100f)
                    // Never by how long it takes: a long film on a slow phone goes on as long as it gets anywhere.
                    if (still.stuck(Triple(h.progress, out.length(), written.get()))) { runCatching { it.cancel() }; giveUp?.invoke() }
                } }
            }
            val why = suspendCancellableCoroutine<String?> { cont ->
                val listener = object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (cont.isActive) cont.resume(null) }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        if (cont.isActive) cont.resume(exportException.message?.take(90) ?: "the phone's video codec refused it")
                    }
                }
                giveUp = { if (cont.isActive) cont.resume(STUCK) }
                try { t = starting(hidden) { start(listener) } } catch (e: Exception) { if (cont.isActive) cont.resume(e.message?.take(90) ?: "couldn't start") }
                cont.invokeOnCancellation { runCatching { t?.cancel() } }
            }
            ticker.cancel()
            if (why == null) com.handytools.app.tools.Trouble.over() else if (why == STUCK) withContext(Dispatchers.IO) { com.handytools.app.tools.Trouble.stood(ctx, from) }
            why
        }
    }
}
