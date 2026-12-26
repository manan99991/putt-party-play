package com.handytools.app.tools.vault

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.handytools.app.I18n
import java.io.File

/**
 * Video and audio for the Vault viewer (26 Dec). A TextureView, not VideoView: VideoView's SurfaceView cut a hole through the
 * viewer's own window, so on a phone the Close button and title vanished over a playing video (seen on the emulator matrix).
 * Play/pause, a seek bar and the time are Tenzy's own controls, always on top. Audio shows a note and the same controls.
 */
@Composable
fun VaultPlayer(file: File, video: Boolean, onError: () -> Unit) {
    val mp = remember(file) { MediaPlayer() }
    var ready by remember(file) { mutableStateOf(false) }
    var playing by remember(file) { mutableStateOf(false) }
    var pos by remember(file) { mutableStateOf(0) }
    var dur by remember(file) { mutableStateOf(0) }
    var aspect by remember(file) { mutableStateOf(16f / 9f) }
    DisposableEffect(file) {
        runCatching {
            mp.setDataSource(file.absolutePath)
            mp.setOnPreparedListener { p -> dur = p.duration; if (p.videoWidth > 0 && p.videoHeight > 0) aspect = p.videoWidth.toFloat() / p.videoHeight; ready = true; p.start(); playing = true }
            mp.setOnCompletionListener { playing = false }
            mp.setOnErrorListener { _, _, _ -> onError(); true }
            if (!video) mp.prepareAsync()
        }.onFailure { onError() }
        onDispose { runCatching { mp.stop() }; mp.release() }
    }
    // The time follows the real clock (a Handler), not Compose's frame clock, so it moves even while nothing else redraws.
    DisposableEffect(file) {
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        val tick = object : Runnable { override fun run() { if (ready) runCatching { pos = mp.currentPosition }; h.postDelayed(this, 250) } }
        h.post(tick); onDispose { h.removeCallbacks(tick) }
    }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (video) AndroidView(factory = { c -> TextureView(c).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) { runCatching { mp.setSurface(Surface(t)); mp.prepareAsync() }.onFailure { onError() } }
                    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) {}
                    override fun onSurfaceTextureDestroyed(t: SurfaceTexture) = true
                    override fun onSurfaceTextureUpdated(t: SurfaceTexture) {}
                } } }, modifier = Modifier.fillMaxWidth().aspectRatio(aspect))
            else Icon(Icons.Outlined.MusicNote, null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(96.dp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).testTag("vault-viewer-controls"), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (mp.isPlaying) { mp.pause(); playing = false } else if (ready) { mp.start(); playing = true } }, modifier = Modifier.testTag("vault-viewer-playpause")) {
                Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, I18n.t(if (playing) "Pause" else "Play"), tint = Color.White)
            }
            Slider(value = if (dur > 0) pos.toFloat() / dur else 0f, onValueChange = { v -> if (ready && dur > 0) { mp.seekTo((v * dur).toInt()); pos = (v * dur).toInt() } }, modifier = Modifier.weight(1f))
            Text("${t(pos)} / ${t(dur)}", color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp).testTag("vault-viewer-time").semantics { contentDescription = (pos / 1000.0).toString() })
        }
    }
}

private fun t(ms: Int) = (ms / 1000).let { "%d:%02d".format(it / 60, it % 60) }
