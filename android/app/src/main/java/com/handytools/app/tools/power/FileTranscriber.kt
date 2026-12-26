package com.handytools.app.tools.power

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.resume

/**
 * Transcribes an already-recorded audio file, OFF the microphone — so it works even on devices
 * (e.g. Samsung) where a live SpeechRecognizer can't share the mic with the recorder. Decodes the
 * file to PCM, then feeds it to the on-device recognizer via RecognizerIntent.EXTRA_AUDIO_SOURCE
 * (Android 13+). Returns the transcript, or null when the device can't do it (caller keeps its note).
 *
 * Purely additive: it never touches recording/playback/trim, so a null result is no worse than
 * before. Also powers transcription of imported audio files.
 */
object FileTranscriber {

    /** True when this device can transcribe a file (needs Android 13+ and an available recognizer). */
    fun isSupported(ctx: Context): Boolean =
        stand != null || Build.VERSION.SDK_INT >= 33 && com.handytools.app.tools.PhoneSpeech.available(ctx)

    /** A stand-in for the phone's speech reader, for the tests: it is given what the real one would be, and answers as it does. */
    internal var stand: ((RecognitionListener, Intent) -> Unit)? = null

    /**
     * Recognition timeout for a clip of [durationMs]: ~2.5x its length, at least 20s, with
     * no cap: one of 15 minutes cut an hour's recording short without a word. A reader that hears nothing new for [QUIET]
     * is given up sooner, and then it is said that only part was written out. A segmented session normally finishes on its own (onEndOfSegmentedSession), so this
     * ceiling only bites a genuinely stuck run. Pure function so FileTranscriberTest can guard it.
     */
    fun budgetMs(durationMs: Long): Long = (durationMs * 5 / 2).coerceAtLeast(20_000L)

    /** Decodes [file] + runs recognition. Null if unsupported or nothing decoded/recognised. */
    suspend fun transcribe(ctx: Context, file: File, durationMs: Long, langTag: String? = null): String? {
        // Only ever the phone's own recogniser: with none on the phone, nothing is listened to and nothing is sent.
        if (!isSupported(ctx)) return null
        lastError = 0
        val pcm = try { withContext(Dispatchers.IO) { decodeToPcm(file) } } catch (_: Exception) { null } ?: return null
        try {
            return recognise(ctx, pcm.file, pcm.sampleRate, langTag, budgetMs(durationMs))
        } finally {
            try { pcm.file.delete() } catch (_: Exception) {}
        }
    }

    /** Recognises one piece of plain 16-bit mono sound already on disk (a caption's stretch of a video). Null if nothing was heard or it can't run. */
    suspend fun recognisePcm(ctx: Context, pcm: File, sampleRate: Int, langTag: String? = null, timeoutMs: Long = 30_000): String? {
        if (!isSupported(ctx)) return null
        return recognise(ctx, pcm, sampleRate, langTag, timeoutMs)
    }

    /** How long the phone's reader may hear nothing new, before what it has is taken. The tests make it shorter. */
    @Volatile internal var QUIET = 240_000L
    @Volatile private var early = false
    /** Said once with words that aren't the whole recording's. */
    fun stoppedEarly(): String? = if (early) com.handytools.app.I18n.t("The phone's speech reader stopped before the end, so only the first part was written out.").also { early = false } else null

    /** The recogniser's own error for the last file, or 0. */
    @Volatile var lastError = 0; private set
    /** [nothingSaid] only when the phone listened and heard nothing; otherwise what really stopped it. */
    fun whyNot(nothingSaid: String): String = reason(lastError) ?: nothingSaid
    internal fun reason(error: Int): String? = when (error) {
        0, SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null
        12, 13 -> "This phone can't write out this language by itself yet. Add its speech pack in the phone's Settings, then try again."
        else -> "The phone's speech reader stopped before it could finish. The recording is fine. Try again in a moment."
    }

    private data class Pcm(val file: File, val sampleRate: Int)

    /** Any supported sound file as plain 16-bit mono sound in a temporary file, with its sample rate. Null when it can't be read. The caller deletes the file. */
    fun monoPcm(src: File): Pair<File, Int>? = try { decodeToPcm(src)?.let { it.file to it.sampleRate } } catch (_: Throwable) { null }

    /** Decodes any supported audio file to signed 16-bit little-endian mono PCM in a temp file. */
    private fun decodeToPcm(src: File): Pcm? {
        val extractor = MediaExtractor()
        extractor.setDataSource(src.absolutePath)
        var track = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { track = i; format = f; break }
        }
        if (track < 0 || format == null) { extractor.release(); return null }
        extractor.selectTrack(track)

        val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
        val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1

        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val out = File.createTempFile("asr_pcm_", ".raw", src.parentFile)
        val sink = out.outputStream().buffered()
        val info = MediaCodec.BufferInfo()
        var sawInputEnd = false
        var sawOutputEnd = false
        try {
            val still = com.handytools.app.tools.StillMoving(); var steps = 0L
            while (!sawOutputEnd) {
                if (still.stuck(steps)) throw java.io.IOException("the recording stands still")
                if (!sawInputEnd) {
                    val inIx = codec.dequeueInputBuffer(10_000)
                    if (inIx >= 0) {
                        steps++
                        val buf = codec.getInputBuffer(inIx) ?: throw java.io.IOException("the media decoder gave no buffer")
                        val size = extractor.readSampleData(buf, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sawInputEnd = true
                        } else {
                            codec.queueInputBuffer(inIx, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                var outIx = codec.dequeueOutputBuffer(info, 10_000)
                while (outIx >= 0) {
                    steps++
                    if (info.size > 0) {
                        val buf = codec.getOutputBuffer(outIx) ?: throw java.io.IOException("the media decoder gave no buffer")
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        writeMonoPcm16(buf, channels, sink)
                    }
                    codec.releaseOutputBuffer(outIx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) { sawOutputEnd = true; break }
                    outIx = codec.dequeueOutputBuffer(info, 0)
                }
            }
        } finally {
            sink.flush(); sink.close()
            try { codec.stop() } catch (_: Exception) {}
            try { codec.release() } catch (_: Exception) {}
            extractor.release()
        }
        return if (out.length() > 0) Pcm(out, sampleRate) else { out.delete(); null }
    }

    /** Writes a decoder output buffer as mono 16-bit PCM, averaging channels when the source isn't mono. */
    private fun writeMonoPcm16(buf: ByteBuffer, channels: Int, sink: java.io.OutputStream) {
        val sb = buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val n = sb.remaining()
        val two = ByteArray(2)
        if (channels <= 1) {
            var i = 0
            while (i < n) { val s = sb.get(); two[0] = (s.toInt() and 0xFF).toByte(); two[1] = ((s.toInt() shr 8) and 0xFF).toByte(); sink.write(two); i++ }
        } else {
            var i = 0
            while (i + channels <= n) {
                var sum = 0
                for (c in 0 until channels) sum += sb.get().toInt()
                val s = (sum / channels)
                two[0] = (s and 0xFF).toByte(); two[1] = ((s shr 8) and 0xFF).toByte(); sink.write(two)
                i += channels
            }
        }
    }

    /** Runs the on-device recogniser against a PCM file, accumulating every segment it returns. */
    private suspend fun recognise(ctx: Context, pcm: File, sampleRate: Int, langTag: String?, timeoutMs: Long): String? =
        suspendCancellableCoroutine { cont ->
            val main = Handler(Looper.getMainLooper())
            main.post {
                val fake = stand
                val recognizer = if (fake != null) null else com.handytools.app.tools.PhoneSpeech.create(ctx) ?: run {
                    lastError = SpeechRecognizer.ERROR_CLIENT; if (cont.isActive) cont.resume(null); return@post }

                val pfd = try { ParcelFileDescriptor.open(pcm, ParcelFileDescriptor.MODE_READ_ONLY) } catch (_: Exception) {
                    try { recognizer?.destroy() } catch (_: Exception) {}
                    if (cont.isActive) cont.resume(null); return@post
                }

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    // The chosen spoken language, when the tool set one; otherwise the recogniser's default.
                    if (!langTag.isNullOrBlank()) putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pfd)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, sampleRate)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                    // End the session when the file is fully read, and surface each utterance.
                    putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                }

                val acc = StringBuilder(); var heard = 0L; early = false
                var done = false
                fun finish() {
                    if (done) return
                    done = true
                    main.removeCallbacksAndMessages(null)
                    try { recognizer?.destroy() } catch (_: Exception) {}
                    try { pfd.close() } catch (_: Exception) {}
                    if (cont.isActive) cont.resume(acc.toString().trim().ifEmpty { null })
                }
                fun add(b: Bundle?) { heard = android.os.SystemClock.uptimeMillis()
                    b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let {
                        if (it.isNotBlank()) { if (acc.isNotEmpty()) acc.append(' '); acc.append(it.trim()) }
                    }
                }

                val ears = object : RecognitionListener {
                    override fun onReadyForSpeech(p: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(r: Float) {}
                    override fun onBufferReceived(b: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(p: Bundle?) { heard = android.os.SystemClock.uptimeMillis() }
                    override fun onEvent(t: Int, p: Bundle?) {}
                    override fun onResults(b: Bundle?) { add(b); finish() }     // a reader without segments ends here: waiting on lost the words
                    override fun onSegmentResults(b: Bundle) { add(b) }          // one utterance of the file
                    override fun onEndOfSegmentedSession() { finish() }          // whole file consumed
                    override fun onError(code: Int) {
                        // ERROR_NO_MATCH / ERROR_SPEECH_TIMEOUT at EOF just means "that's all" — keep what we have.
                        if (acc.isEmpty()) lastError = code else if (code != SpeechRecognizer.ERROR_NO_MATCH && code != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) early = true
                        finish()
                    }
                }
                recognizer?.setRecognitionListener(ears)
                // Out of time, or nothing new for a long while: what was heard so far is kept, and said to be a part.
                val began = android.os.SystemClock.uptimeMillis(); heard = began
                main.postDelayed(object : Runnable { override fun run() { if (done) return; val now = android.os.SystemClock.uptimeMillis()
                    if (now - began < timeoutMs && now - heard < QUIET) { main.postDelayed(this, 500); return }
                    if (acc.isEmpty()) lastError = SpeechRecognizer.ERROR_NETWORK_TIMEOUT else early = true; try { recognizer?.cancel() } catch (_: Exception) {}; finish() } }, 500)
                cont.invokeOnCancellation { main.post { try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) {}; try { pfd.close() } catch (_: Exception) {} } }
                try { if (fake != null) fake(ears, intent) else recognizer?.startListening(intent) } catch (_: Exception) { if (acc.isEmpty()) lastError = SpeechRecognizer.ERROR_CLIENT; finish() }
            }
        }
}
