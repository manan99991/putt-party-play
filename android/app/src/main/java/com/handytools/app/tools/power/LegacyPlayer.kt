package com.handytools.app.tools.power

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.SystemClock
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.handytools.app.I18n
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.WorkProgress
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Plays an old video (DVD VOB, MPEG-2, WMV, Flash, RealVideo, DivX, camcorder) straight away, decoding and showing pictures
 * as they come instead of making the whole file into an MP4 first. The FFmpeg reader ([LegacyNative], LGPL, decoders only)
 * hands one I420 picture and one stretch of 48 kHz stereo sound at a time; this draws the pictures on a [SurfaceView] and
 * plays the sound through an [AudioTrack], keeping them together ([PlaybackClock]). Nothing leaves the phone.
 *
 * Open plays within a second or two. Making a saveable MP4 ([LegacyJobs]) is a separate, background job, run only when the
 * person saves or shares — so a view never waits on a convert.
 */
class LegacyPlayback(private val srcPath: String) {
    enum class State { LOADING, PLAYING, PAUSED, ENDED, FAILED }

    @Volatile var state: State = State.LOADING; private set
    @Volatile var width = 0; private set
    @Volatile var height = 0; private set
    @Volatile var durationMs = 0L; private set
    /** Fires once, on the first picture drawn — the proof that viewing started without a full transcode. */
    var onFirstFrame: (() -> Unit)? = null
    var onStateChange: ((State) -> Unit)? = null

    @Volatile private var holder: SurfaceHolder? = null
    private var thread: Thread? = null
    @Volatile private var want = State.PLAYING   // what the person asked for: PLAYING or PAUSED
    @Volatile private var stopped = false
    @Volatile private var restart = false
    private val lock = Object()

    fun attach(h: SurfaceHolder) { synchronized(lock) { holder = h; lock.notifyAll() } }
    fun detach() { synchronized(lock) { holder = null } }

    fun start() {
        if (thread != null) return
        thread = Thread({ runCatching { loop() }.onFailure { setState(State.FAILED) } }, "legacy-play").also { it.start() }
    }

    fun toggle() {
        synchronized(lock) {
            when (state) {
                State.PLAYING -> { want = State.PAUSED; setState(State.PAUSED) }
                State.PAUSED -> { want = State.PLAYING; setState(State.PLAYING) }
                State.ENDED -> { restart = true; want = State.PLAYING; lock.notifyAll() }
                else -> {}
            }
            lock.notifyAll()
        }
    }

    fun release() {
        synchronized(lock) { stopped = true; lock.notifyAll() }
        runCatching { thread?.join(1500) }
        thread = null
    }

    private fun setState(s: State) { state = s; onStateChange?.invoke(s) }

    private fun awaitSurface(): SurfaceHolder? {
        synchronized(lock) {
            while (holder == null && !stopped) lock.wait(200)
            return holder
        }
    }

    private fun loop() {
        do {
            restart = false
            playOnce()
        } while (waitForRestart())
    }

    /** After a video ends, sit on ENDED until the person taps replay (restart) or the page goes away (stopped). */
    private fun waitForRestart(): Boolean {
        synchronized(lock) {
            while (!restart && !stopped) lock.wait(250)
            return restart && !stopped
        }
    }

    private fun playOnce() {
        val h = LegacyNative.open(srcPath)
        if (h == 0L) { setState(State.FAILED); return }
        var track: AudioTrack? = null
        var bmp: Bitmap? = null
        try {
            val info = LegacyNative.info(h)
            val w = info[0].toInt(); val hh = info[1].toInt()
            val hasAudio = info[2] == 1L
            if (w < 2 || hh < 2) { setState(State.FAILED); return }
            width = w; height = hh; durationMs = info[3]
            val pixels = IntArray(w * hh)
            bmp = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888)
            val frameBytes = w * hh + 2 * (w / 2) * (hh / 2)
            val vBuf = ByteBuffer.allocateDirect(frameBytes).order(ByteOrder.nativeOrder())
            val aBuf = ByteBuffer.allocateDirect(512 * 1024).order(ByteOrder.nativeOrder())
            val out = LongArray(4)
            val clock = PlaybackClock()

            // Sound is best-effort: if the sound card can't be set up, the picture still plays (it just runs silent).
            if (hasAudio) track = runCatching { newTrack().also { it.play() } }.getOrNull()
            var firstShown = false
            var wallAnchorMs = 0L              // when there's no sound: the clock's zero
            var firstPtsUs = Long.MIN_VALUE

            setState(State.PLAYING)
            loop@ while (true) {
                if (stopped || restart) break
                // Pause: hold here, keep the sound card quiet, until play or stop.
                if (want == State.PAUSED) {
                    runCatching { track?.pause() }
                    synchronized(lock) { while (want == State.PAUSED && !stopped && !restart) lock.wait(200) }
                    if (stopped || restart) break
                    runCatching { track?.play() }
                    // After a pause the wall clock would think it's late; re-anchor it to now.
                    if (!hasAudio && firstPtsUs != Long.MIN_VALUE) wallAnchorMs = SystemClock.uptimeMillis() - (lastShownUs - firstPtsUs) / 1000
                }
                val rc = LegacyNative.next(h, vBuf, aBuf, out)
                when (rc) {
                    0 -> { setState(State.ENDED); break@loop }
                    2 -> if (track != null) writeAll(track, aBuf, out[1].toInt())
                    1 -> {
                        val ptsUs = out[0]
                        if (firstPtsUs == Long.MIN_VALUE) { firstPtsUs = ptsUs; wallAnchorMs = SystemClock.uptimeMillis() }
                        // Decide against the clock. With sound, the sound card's write paces real time, so we never sleep
                        // long for the picture (that would starve the sound) — a picture that's early waits at most a short
                        // beat, then draws; one that's already late is dropped so the sound keeps up. With no sound, there's
                        // nothing to starve, so we wait exactly as long as the picture is early.
                        var drew = true
                        if (hasAudio && track != null) {
                            val clockUs = clock.audioClockUs(track.playbackHeadPosition.toLong(), 48_000)
                            val (action, waitUs) = clock.decide(ptsUs, clockUs)
                            when (action) {
                                PlaybackClock.Action.DROP -> drew = false
                                PlaybackClock.Action.WAIT -> { if (!stopped && !restart) Thread.sleep((waitUs / 1000).coerceIn(1L, 30L)) }
                                PlaybackClock.Action.SHOW -> {}
                            }
                        } else {
                            while (!stopped && !restart && want != State.PAUSED) {
                                val clockUs = (SystemClock.uptimeMillis() - wallAnchorMs) * 1000 + firstPtsUs
                                val (action, waitUs) = clock.decide(ptsUs, clockUs)
                                when (action) {
                                    PlaybackClock.Action.WAIT -> synchronized(lock) {
                                        if (want != State.PAUSED && !stopped && !restart) lock.wait((waitUs / 1000).coerceIn(1L, 100L))
                                    }
                                    PlaybackClock.Action.DROP -> { drew = false; break }
                                    PlaybackClock.Action.SHOW -> break
                                }
                            }
                        }
                        if (drew) {
                            Yuv420.i420ToArgb(vBuf, w, hh, pixels)
                            bmp.setPixels(pixels, 0, w, 0, 0, w, hh)
                            draw(bmp)
                            lastShownUs = ptsUs
                            if (!firstShown) { firstShown = true; onFirstFrame?.invoke() }
                        }
                    }
                    else -> { if (!firstShown) setState(State.FAILED); break@loop }
                }
            }
        } finally {
            runCatching { track?.stop() }; runCatching { track?.release() }
            runCatching { bmp?.recycle() }
            LegacyNative.close(h)
        }
    }

    @Volatile private var lastShownUs = 0L

    private fun draw(bmp: Bitmap) {
        val h = holder ?: awaitSurface() ?: return
        val canvas: Canvas = runCatching { h.lockCanvas() }.getOrNull() ?: return
        try {
            canvas.drawColor(Color.BLACK)
            val cw = canvas.width; val ch = canvas.height
            if (cw > 0 && ch > 0) {
                val scale = minOf(cw.toFloat() / bmp.width, ch.toFloat() / bmp.height)
                val dw = (bmp.width * scale).toInt(); val dh = (bmp.height * scale).toInt()
                val left = (cw - dw) / 2; val top = (ch - dh) / 2
                canvas.drawBitmap(bmp, null, Rect(left, top, left + dw, top + dh), null)
            }
        } finally { runCatching { h.unlockCanvasAndPost(canvas) } }
    }

    private fun writeAll(track: AudioTrack, buf: ByteBuffer, bytes: Int) {
        buf.position(0); buf.limit(bytes)
        var left = bytes
        while (left > 0 && !stopped) {
            val n = track.write(buf, left, AudioTrack.WRITE_BLOCKING)
            if (n <= 0) break
            left -= n
        }
        buf.limit(buf.capacity())
    }

    private fun newTrack(): AudioTrack {
        val min = AudioTrack.getMinBufferSize(48_000, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        // ~0.5 s of headroom (48 kHz · stereo · 2 bytes) so a short pause to pace the picture never starves the sound.
        val size = maxOf(min.coerceAtLeast(8192) * 2, 48_000 * 2 * 2 / 2)
        return AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(48_000)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setBufferSizeInBytes(size).setTransferMode(AudioTrack.MODE_STREAM).build()
    }
}

/**
 * Open, for an old video: it plays here at once (decoded on the fly), with a play/pause tap, and a button to keep it as an
 * MP4 (that convert runs in the background, with its own progress and a notification when it's done). If the file can't be
 * read at all, [fallback] — never a dead end, never a blocking "converting…" wait.
 */
@Composable
fun LegacyVideoPlayer(uri: Uri, name: String, fallback: @Composable () -> Unit) {
    val ctx = LocalContext.current
    var srcPath by remember(uri) { mutableStateOf<String?>(null) }
    var failed by remember(uri) { mutableStateOf(false) }
    // Copy a content:// file into the cache once (the native reader needs a path); a file:// one is used where it is.
    DisposableEffect(uri) {
        val ext = name.substringAfterLast('.', "bin").lowercase()
        val t = Thread {
            val f = if (uri.scheme == "file") File(uri.path ?: "") else FileViewer.copyToCache(ctx, uri, ext)
            if (f != null && f.exists()) srcPath = f.path else failed = true
        }.apply { start() }
        onDispose { runCatching { t.interrupt() } }
    }
    when {
        failed -> fallback()
        srcPath == null -> Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = HandyColors.Accent)
        }
        else -> LegacyPlayerSurface(srcPath!!, ctx, uri, name, fallback)
    }
}

@Composable
private fun LegacyPlayerSurface(path: String, ctx: Context, uri: Uri, name: String, fallback: @Composable () -> Unit) {
    var state by remember(path) { mutableStateOf(LegacyPlayback.State.LOADING) }
    var ratio by remember(path) { mutableFloatStateOf(16f / 9f) }
    val player = remember(path) {
        LegacyPlayback(path).apply {
            onStateChange = { s -> state = s; if (width > 0 && height > 0) ratio = width.toFloat() / height }
            onFirstFrame = { if (width > 0 && height > 0) ratio = width.toFloat() / height }
        }
    }
    DisposableEffect(player) { player.start(); onDispose { player.release() } }

    if (state == LegacyPlayback.State.FAILED) { fallback(); return }

    // A spoken label on the player surface (also what tests read, since a bare SurfaceView isn't in the a11y tree):
    // says plainly whether it's playing, paused, ended or still loading.
    val desc = when (state) {
        LegacyPlayback.State.PLAYING -> "Playing video"
        LegacyPlayback.State.PAUSED -> "Video paused"
        LegacyPlayback.State.ENDED -> "Video ended"
        else -> "Loading video"
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(ratio.coerceIn(0.3f, 3f)).clip(RoundedCornerShape(12.dp))
            .background(ComposeColor.Black).testTag("legacy-player").semantics { contentDescription = I18n.t(desc) },
            contentAlignment = Alignment.Center) {
            AndroidView(factory = { c ->
                SurfaceView(c).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(h: SurfaceHolder) { player.attach(h) }
                        override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) { player.attach(h) }
                        override fun surfaceDestroyed(h: SurfaceHolder) { player.detach() }
                    })
                }
            }, modifier = Modifier.fillMaxWidth())
            if (state == LegacyPlayback.State.LOADING) CircularProgressIndicator(color = ComposeColor.White)
            if (state == LegacyPlayback.State.PAUSED || state == LegacyPlayback.State.ENDED) {
                Icon(if (state == LegacyPlayback.State.ENDED) Icons.Outlined.Replay else Icons.Outlined.PlayArrow,
                    I18n.t("Play"), Modifier.size(56.dp), tint = ComposeColor.White)
            }
        }
        val label = when (state) {
            LegacyPlayback.State.PLAYING -> "Pause"
            LegacyPlayback.State.ENDED -> "Play again"
            else -> "Play"
        }
        val icon = if (state == LegacyPlayback.State.PLAYING) Icons.Outlined.Pause
            else if (state == LegacyPlayback.State.ENDED) Icons.Outlined.Replay else Icons.Outlined.PlayArrow
        HPrimaryButton(label, icon = icon, modifier = Modifier.testTag("legacy-playpause")) { player.toggle() }

        Text(I18n.t("Playing straight from the file on your phone — nothing to wait for. Save it as an MP4 to keep or share it anywhere."),
            style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        SaveAsMp4(ctx, uri, name)
    }
}

/**
 * Keep the old video as an ordinary MP4 — only when the person taps for it (viewing never waits on a convert). The job runs
 * in the background ([LegacyJobs]: keeps going if the app is backgrounded, notifies when done), with its own bar and time
 * left; then Save or share.
 */
@Composable
private fun SaveAsMp4(ctx: Context, uri: Uri, name: String) {
    // The convert starts only once the person asks for it (or if it's already been made for this file).
    var asked by remember(uri) { mutableStateOf(LegacyJobs.get(uri) != null) }
    if (!asked) {
        HPrimaryButton("Save or share the MP4", icon = Icons.Outlined.Share, modifier = Modifier.testTag("legacy-saveshare")) { asked = true }
        return
    }
    val job = remember(uri) { LegacyJobs.start(ctx, uri, name, "fileoptions") }
    val out = job.output
    when {
        out != null -> HPrimaryButton("Save or share the MP4", icon = Icons.Outlined.Share, modifier = Modifier.testTag("legacy-saveshare")) {
            com.handytools.app.tools.Share.files(ctx, listOf(out), "video/mp4")
        }
        job.failed -> {}  // the player still works; just no saveable MP4 offered
        else -> HCard(Modifier.fillMaxWidth().testTag("legacy-saving")) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Share, null, Modifier.size(18.dp), tint = HandyColors.Accent)
                    Spacer(Modifier.width(8.dp))
                    Text(I18n.t("Getting a saveable MP4 ready…"), style = MaterialTheme.typography.bodyMedium)
                }
                WorkProgress("Making it an MP4…", (job.progress * 1000).toInt(), 1000, job.started)
            }
        }
    }
}
