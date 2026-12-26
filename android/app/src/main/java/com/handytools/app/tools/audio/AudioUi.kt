package com.handytools.app.tools.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.handytools.app.I18n.t
import com.handytools.app.tools.Share
import com.handytools.app.tools.power.MediaEngine
import com.handytools.app.tools.power.VoiceAudio
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HandyHaptics
import com.handytools.app.ui.Look
import com.handytools.app.ui.isAurora
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/*
 * The pieces every audio tool page is made of, so they all look and behave the same as the iPhone's: a pick card with
 * Record (the one lime button) and Pick a file, an example of the result before first use, a waveform card, live
 * progress with the time left, a player to hear the result, and Save / Share.
 */

/** Copies a picked file into Tenzy's own folder (off the main thread) so it stays readable while work runs in the background. */
suspend fun takeLocal(ctx: Context, uri: Uri): Pair<Uri, String>? = withContext(Dispatchers.IO) {
    runCatching {
        if (uri.scheme == "file") return@runCatching uri to AudioCore.displayName(ctx, uri)
        val name = AudioCore.displayName(ctx, uri)
        val ext = AudioCore.extension(ctx, uri).ifEmpty { "m4a" }
        val dir = File(ctx.cacheDir, "audio-in").apply { mkdirs() }
        val f = File(dir, "in-${System.nanoTime()}.$ext")
        ctx.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { o -> i.copyTo(o) } } ?: return@runCatching null
        if (f.length() == 0L) { f.delete(); return@runCatching null }
        Uri.fromFile(f) to name
    }.getOrNull()
}

/** The file chooser for sound: recordings, songs and videos (their sound is used). */
@Composable
fun rememberSoundPicker(multiple: Boolean = false, onPicked: (List<Uri>) -> Unit): () -> Unit {
    val types = arrayOf("audio/*", "video/*")
    val sounds = setOf(com.handytools.app.tools.builder.Kind.AUDIO, com.handytools.app.tools.builder.Kind.VIDEO)
    if (multiple) {
        val l = com.handytools.app.tools.rememberManyFiles(sounds) { onPicked(it) }
        return { l.launch(types) }
    }
    val openRoute = com.handytools.app.LocalOpenTool.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val l = com.handytools.app.tools.rememberLineFiles(sounds) { u -> if (u != null && !com.handytools.app.tools.power.LegacyVideo.sendIfOld(ctx, u, openRoute)) onPicked(listOf(u)) }
    return { l.launch(types) }
}

/** A recording made right here: tap Record (asks for the microphone once), tap Stop, and it's handed on as a file. */
class Recorder(private val ctx: Context) {
    var recording by mutableStateOf(false); private set
    var startedAt by mutableLongStateOf(0L); private set
    var level by mutableFloatStateOf(0f); private set
    private var rec: MediaRecorder? = null
    private var file: File? = null
    /** The recording as it was when the person left the app: kept, and handed on as if they had tapped Stop. */
    var onLeft: (File) -> Unit = {}
    fun start(): Boolean { val o = open() ?: return false; return began(o) }
    /** 26 Dec (bug hunt: 2-4 s freezes): the slow part, opening the microphone, on a background thread; [began] on the screen's. */
    fun open(): Pair<MediaRecorder, File>? {
        val f = File(File(ctx.cacheDir, "audio-in").apply { mkdirs() }, "rec-${System.currentTimeMillis()}.m4a")
        return runCatching { VoiceAudio.newRecorder(ctx, f).apply { prepare(); start() } }.getOrNull()?.let { it to f }
    }
    fun began(o: Pair<MediaRecorder, File>): Boolean {
        val (r, f) = o
        rec = r; file = f; startedAt = System.currentTimeMillis(); recording = true
        // Leaving the app lets the microphone go; MediaRecorder.stop can take a second, so off the screen's thread (26 Dec: 1.1 s hold in onStop).
        com.handytools.app.tools.Mic.using(this) {
            val r2 = rec ?: return@using; val f2 = file; rec = null; recording = false
            val main = android.os.Handler(android.os.Looper.getMainLooper())
            Thread { val ok = runCatching { r2.stop() }.isSuccess; runCatching { r2.release() }; val kept = f2?.takeIf { ok && it.length() > 0 }; if (kept != null) main.post { onLeft(kept) } }.start()
        }
        return true
    }
    fun poll() { level = runCatching { (rec?.maxAmplitude ?: 0) / 32767f }.getOrDefault(0f) }
    fun stop(): File? {
        com.handytools.app.tools.Mic.done(this)
        val r = rec ?: return null
        rec = null; recording = false
        val ok = runCatching { r.stop() }.isSuccess
        runCatching { r.release() }
        return file?.takeIf { ok && it.length() > 0 }
    }
    /** Stop with the microphone let go on a background thread (MediaRecorder.stop can take seconds). */
    suspend fun stopQuietly(): File? {
        com.handytools.app.tools.Mic.done(this)
        val r = rec ?: return null
        rec = null; recording = false
        val f = file
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { val ok = runCatching { r.stop() }.isSuccess; runCatching { r.release() }; f?.takeIf { ok && it.length() > 0 } }
    }
    fun cancel() { com.handytools.app.tools.Mic.done(this); runCatching { rec?.stop() }; runCatching { rec?.release() }; rec = null; recording = false; file?.delete() }
}

/**
 * The start of every audio tool: what it does in a line, Record (lime) and Pick a file. [onFiles] gets local copies.
 * [multiple] lets the file picker take several at once.
 */
@Composable
fun SoundPickCard(line: String, note: String? = null, multiple: Boolean = false, onFiles: (List<Pair<Uri, String>>) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val recorder = remember { Recorder(ctx) }
    /** Every recording is also a voice note, so leaving the tool before it's done never loses it. */
    fun keep(f: File) = com.handytools.app.tools.power.VoiceNotes.keep(ctx, f, t("My recording"))
    DisposableEffect(Unit) { onDispose {
        if (recorder.recording) recorder.stop()?.let { f -> if (keep(f) != null) android.widget.Toast.makeText(ctx.applicationContext, t("Your recording is kept in Voice, under Saved notes."), android.widget.Toast.LENGTH_LONG).show() }
    } }
    // Kept on its own thread, not this card's scope: leaving the app may close the card before the save is done.
    recorder.onLeft = { f -> val main = android.os.Handler(android.os.Looper.getMainLooper()); kotlin.concurrent.thread { keep(f); main.post { onFiles(listOf(Uri.fromFile(f) to t("My recording"))) } } }
    LaunchedEffect(recorder.recording) { while (recorder.recording) { recorder.poll(); delay(80) } }
    val pick = rememberSoundPicker(multiple) { uris ->
        busy = true; error = null
        // Not this card's own scope: with several picked, the card is gone by the time the next one is opened.
        kotlinx.coroutines.MainScope().launch {
            val got = uris.mapNotNull { takeLocal(ctx, it) }
            busy = false
            if (got.isEmpty()) error = t("Couldn't open that file. Try another one.") else onFiles(got)
        }
    }
    fun startRec() {
        if (busy) return
        busy = true
        scope.launch {
            val o = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { recorder.open() }
            busy = false
            if (o == null || !recorder.began(o)) error = t("The microphone is busy. Close other apps that record, then try again.") else HandyHaptics.light(ctx)
        }
    }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startRec() else error = t("Tenzy needs the microphone to record. You can still pick a file.")
    }
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (recorder.recording) {
                var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(250) } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).background(Color(0xFFEF4444), CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(t("Recording") + "  " + AudioMath.clock((now - recorder.startedAt) / 1000.0), fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(12.dp))
                    com.handytools.app.ui.ThinBar(progress = { recorder.level.coerceIn(0f, 1f) }, Modifier.weight(1f).height(6.dp), color = HandyColors.Accent)
                }
                HPrimaryButton("Stop and use it", icon = Icons.Outlined.Stop) {
                    scope.launch {
                        val f = recorder.stopQuietly()
                        if (f == null) error = t("That recording was too short. Try again.")
                        else { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { keep(f) }; onFiles(listOf(Uri.fromFile(f) to t("My recording"))) }
                    }
                }
            } else {
                HPrimaryButton("Record", icon = Icons.Outlined.Mic, enabled = !busy) {
                    if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRec()
                    else mic.launch(Manifest.permission.RECORD_AUDIO)
                }
                HSecondaryButton(if (busy) "Getting it ready…" else if (multiple) "Pick files" else "Pick a file", enabled = !busy) { pick() }
            }
            if (note != null) Text(t(note), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            error?.let { ErrorLine(it) }
        }
    }
}

@Composable
fun ErrorLine(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(Icons.Outlined.Warning, null, Modifier.size(18.dp).padding(top = 2.dp), tint = Color(0xFFF59E0B))
        Spacer(Modifier.width(6.dp))
        Text(t(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Fake but believable bars for the example card. */
fun sampleBars(n: Int = 56, seed: Int = 3): FloatArray {
    val r = java.util.Random(seed.toLong())
    return FloatArray(n) { i ->
        val phrase = kotlin.math.abs(kotlin.math.sin(i / 5.0)).toFloat()
        (0.15f + 0.75f * phrase * (0.6f + 0.4f * r.nextFloat())).coerceIn(0.06f, 1f)
    }
}

/** What the tool makes, shown before first use so the page is never empty: a waveform and the before → after. */
@Composable
fun ExampleCard(title: String, before: String, after: String, bars: FloatArray = remember { sampleBars() }, highlight: ClosedFloatingPointRange<Float>? = null) {
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("Example"), style = MaterialTheme.typography.labelSmall, color = HandyColors.OnAccent,
                    modifier = Modifier.background(HandyColors.Accent, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp))
                Spacer(Modifier.width(8.dp))
                Text(t(title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Bars(bars, Modifier.fillMaxWidth().height(44.dp), highlight)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(t(before), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                Spacer(Modifier.width(10.dp))
                Text("→  " + t(after), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodySmall, color = HandyColors.Accent, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Plain bars; the part in [highlight] (0…1 of the width) is lit. */
@Composable
fun Bars(bars: FloatArray, modifier: Modifier, highlight: ClosedFloatingPointRange<Float>? = null, cuts: List<ClosedFloatingPointRange<Float>> = emptyList(), playhead: Float? = null) {
    val on = HandyColors.Accent
    val off = if (isAurora()) Look.Violet.copy(alpha = 0.35f) else Handy.palette.textSecondary.copy(alpha = 0.3f)
    val cutColor = Color(0xFFEF4444).copy(alpha = 0.55f)
    Canvas(modifier) {
        val n = bars.size.coerceAtLeast(1)
        val w = size.width / n
        for (i in bars.indices) {
            val x = (i + 0.5f) / n
            val lit = highlight == null || x in highlight
            val cut = cuts.any { x in it }
            val h = (bars[i].coerceIn(0.04f, 1f) * size.height)
            drawRoundRect(if (cut) cutColor else if (lit) on else off, Offset(i * w + w * 0.15f, (size.height - h) / 2), Size(w * 0.7f, h), CornerRadius(w * 0.35f))
        }
        playhead?.let { p -> drawRect(Color.White, Offset(p * size.width - 1f, 0f), Size(2f, size.height)) }
    }
}

/**
 * The waveform with a kept part between two handles. Drag a handle to move that end; drag the lit middle or tap to
 * move the whole part (the ringtone's fixed length), as the iPhone's TrimWave.
 */
@Composable
fun TrimWave(bars: FloatArray, total: Double, start: Double, end: Double, onChange: (Double, Double) -> Unit, moveWhole: Boolean = false,
             cuts: List<ClosedFloatingPointRange<Double>> = emptyList(), playhead: Double? = null, enabled: Boolean = true) {
    val tot = total.coerceAtLeast(0.001)
    var width by remember { mutableFloatStateOf(1f) }
    var grab by remember { mutableStateOf(0) }   // 1 start, 2 end, 3 whole
    val latest by androidx.compose.runtime.rememberUpdatedState(Triple(start, end, onChange))
    Box(Modifier.fillMaxWidth().height(96.dp).semantics { contentDescription = t("Waveform. The lit part is what you keep.") }
        .pointerInput(enabled, moveWhole, tot) {
            if (!enabled) return@pointerInput
            detectTapGestures { p ->
                val (s, e, cb) = latest
                val at = (p.x / size.width) * tot
                val len = e - s
                if (moveWhole) { val ns = (at - len / 2).coerceIn(0.0, (tot - len).coerceAtLeast(0.0)); cb(ns, ns + len) }
                else if (kotlin.math.abs(at - s) < kotlin.math.abs(at - e)) cb(at.coerceIn(0.0, e - 0.5), e) else cb(s, at.coerceIn(s + 0.5, tot))
            }
        }
        .pointerInput(enabled, moveWhole, tot) {
            if (!enabled) return@pointerInput
            detectDragGestures(onDragStart = { p ->
                width = size.width.toFloat()
                val (s, e, _) = latest
                val xs = (s / tot * size.width).toFloat(); val xe = (e / tot * size.width).toFloat()
                grab = if (moveWhole) 3 else if (kotlin.math.abs(p.x - xs) < 48 && kotlin.math.abs(p.x - xs) <= kotlin.math.abs(p.x - xe)) 1
                    else if (kotlin.math.abs(p.x - xe) < 48) 2 else if (p.x > xs && p.x < xe) 3 else 0
            }, onDragEnd = { grab = 0 }) { change, drag ->
                change.consume()
                val (s, e, cb) = latest
                val dt = drag.x / width * tot
                when (grab) {
                    1 -> cb((s + dt).coerceIn(0.0, e - 0.5), e)
                    2 -> cb(s, (e + dt).coerceIn(s + 0.5, tot))
                    3 -> { val len = e - s; val ns = (s + dt).coerceIn(0.0, (tot - len).coerceAtLeast(0.0)); cb(ns, ns + len) }
                }
            }
        }) {
        Bars(bars, Modifier.fillMaxWidth().height(96.dp), (start / tot).toFloat()..(end / tot).toFloat(),
            cuts.map { (it.start / tot).toFloat()..(it.endInclusive / tot).toFloat() }, playhead?.let { (it / tot).toFloat() })
        Canvas(Modifier.fillMaxWidth().height(96.dp)) {
            for (x in listOf(start / tot, end / tot)) {
                val px = (x * size.width).toFloat()
                drawRoundRect(HandyColors.Accent, Offset(px - 3f, 0f), Size(6f, size.height), CornerRadius(3f))
                drawCircle(HandyColors.Accent, 9f, Offset(px, size.height / 2))
            }
        }
    }
}

/** Live progress: the bar, what it's doing, and the time left (or the time so far while it can't tell yet). */
@Composable
fun ProgressCard(state: AudioJobs.State) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.running) { while (state.running) { now = System.currentTimeMillis(); delay(500) } }
    val elapsed = now - state.startedAt
    val left = AudioMath.timeLeft(state.progress, elapsed)
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(t(state.label), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${(state.progress * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            }
            com.handytools.app.ui.ThinBar(progress = { state.progress.coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(8.dp), color = HandyColors.Accent)
            Text(if (left != null) t("About") + " " + AudioMath.clock(left / 1000.0 + 1) + " " + t("left") else t("Working") + " · " + AudioMath.clock(elapsed / 1000.0),
                style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            Text(t("You can leave this page. It keeps going and tells you when it's done."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            HSecondaryButton("Stop", Modifier.testTag("audio-stop")) { state.cancel() }
        }
    }
}

/** Plays a finished file (or the part you're keeping) so you hear it before it leaves the app. */
class Player(private val ctx: Context) {
    var playing by mutableStateOf(false); private set
    var position by mutableFloatStateOf(0f); private set      // 0…1 of what's being played
    var at by mutableStateOf<Double?>(null); private set       // seconds into the file, while playing
    private var mp: MediaPlayer? = null
    private val h = Handler(Looper.getMainLooper())
    private var from = 0.0; private var to = 0.0
    private val tick = object : Runnable {
        override fun run() {
            val p = mp ?: return
            val ms = runCatching { p.currentPosition }.getOrDefault(0)
            at = ms / 1000.0
            val span = (to - from).coerceAtLeast(0.001)
            position = (((ms / 1000.0) - from) / span).toFloat().coerceIn(0f, 1f)
            if (to > 0 && ms / 1000.0 >= to) { stop(); return }
            h.postDelayed(this, 100)
        }
    }
    /** Plays [uri] from [start] to [end] seconds (end ≤ 0 = to the end). */
    fun play(uri: Uri, start: Double = 0.0, end: Double = 0.0) {
        stop()
        // 26 Dec (bug hunt): readied off the screen's thread (prepare on a long file froze the page for seconds).
        val p = MediaPlayer(); mp = p; playing = true
        runCatching {
            p.setDataSource(ctx, uri)
            p.setOnPreparedListener { q ->
                if (mp !== q) return@setOnPreparedListener
                from = start; to = if (end > 0) end else q.duration / 1000.0
                if (start > 0) q.seekTo((start * 1000).toInt())
                q.start(); h.post(tick)
            }
            p.setOnErrorListener { q, _, _ -> if (mp === q) stop(); true }
            p.setOnCompletionListener { stop() }
            p.prepareAsync()
        }.onFailure { stop() }
    }
    fun stop() { h.removeCallbacks(tick); runCatching { mp?.stop() }; runCatching { mp?.release() }; mp = null; playing = false; at = null }
}

@Composable
fun rememberPlayer(): Player {
    val ctx = LocalContext.current
    val p = remember { Player(ctx) }
    DisposableEffect(Unit) { onDispose { p.stop() } }
    return p
}

/** One row: play/pause and a bar of how far it's got. */
@Composable
fun PlayRow(file: File, label: String = "Play preview") {
    val p = rememberPlayer()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).background(HandyColors.Accent, CircleShape).clickable { if (p.playing) p.stop() else p.play(Uri.fromFile(file)) }
            .semantics { contentDescription = t(if (p.playing) "Stop" else label) }, contentAlignment = Alignment.Center) {
            Icon(if (p.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null, tint = HandyColors.OnAccent)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t(if (p.playing) "Playing…" else label), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(6.dp))
            com.handytools.app.ui.ThinBar(progress = { p.position }, Modifier.fillMaxWidth().height(4.dp), color = HandyColors.Accent)
        }
    }
}

/** Saves to Music › Tenzy (or Ringtones / Notifications) so the music app and the phone's sound settings find it. */
fun saveAudio(ctx: Context, file: File, mime: String): Boolean =
    MediaEngine.saveToGallery(ctx, file.name, mime, MediaEngine.Kind.AUDIO, file = file) != null

fun mimeFor(file: File): String = when (file.extension.lowercase()) {
    "wav" -> "audio/wav"; "ogg" -> "audio/ogg"; "txt" -> "text/plain"; else -> "audio/mp4"
}

/**
 * The finished result: what it made, a player, then Save (lime) and Share — the iPhone's KeepShare. [extra] adds the
 * tool's own landing (set as ringtone, open in email…).
 */
@Composable
fun ResultCard(result: AudioJobs.Result, again: String, saveLabel: String? = null, onSave: ((List<File>) -> String)? = null,
               extra: @Composable ColumnScope.() -> Unit = {}, onAgain: () -> Unit) {
    val ctx = LocalContext.current
    var saved by remember(result) { mutableStateOf<String?>(null) }
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, null, tint = Color(0xFF22C55E), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(t(result.headline), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            }
            if (result.facts.isNotEmpty()) Text(result.facts.joinToString(" · ") { t(it) }, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            result.damaged?.let { DamagedPart(it) }
            // Every file is heard before it leaves (a batch shows each one, the first six).
            if (result.files.size == 1) PlayRow(result.files[0]) else result.files.take(6).forEach { PlayRow(it, it.nameWithoutExtension) }
            extra()
            HPrimaryButton(saveLabel ?: if (result.files.size > 1) "Save all" else "Save") {
                if (onSave != null) { saved = onSave(result.files); return@HPrimaryButton }
                val ok = result.files.all { saveAudio(ctx, it, mimeFor(it)) }
                saved = if (ok) t("Saved to Music › Tenzy.") else t("Couldn't save here. Use Share to send it to Files instead.")
                if (ok) HandyHaptics.success(ctx)
            }
            HSecondaryButton("Share") { Share.files(ctx, result.files, if (result.files.map { mimeFor(it) }.toSet().size == 1) mimeFor(result.files[0]) else "audio/*") }
            saved?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
            Text(t(again), style = MaterialTheme.typography.labelLarge, color = HandyColors.Accent,
                modifier = Modifier.clickable { onAgain() }.padding(vertical = 6.dp))
        }
    }
}

/** Part of what it was made from was damaged: said with the result, never left to be found out later. */
@Composable
fun DamagedPart(words: String) = Text(words, Modifier.testTag("damaged-part"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)

/** A file row: its name and what we know (length, size), with Change. */
@Composable
fun FileRow(name: String, meta: String, onChange: () -> Unit) {
    HCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 1)
            }
            Text(t("Change"), style = MaterialTheme.typography.labelLarge, color = HandyColors.Accent, modifier = Modifier.clickable { onChange() }.padding(8.dp))
        }
    }
}

/** A switch row with a line under it, the iPhone's fixRow. */
@Composable
fun FixRow(title: String, detail: String, on: Boolean, enabled: Boolean = true, onToggle: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t(title), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f), maxLines = 2)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = on && enabled, enabled = enabled, onCheckedChange = { HandyHaptics.light(ctx); onToggle(it) },
            modifier = Modifier.semantics { contentDescription = t(title) },
            colors = SwitchDefaults.colors(checkedTrackColor = HandyColors.Accent, checkedThumbColor = Color.White))
    }
}

/** A labelled slider with its value. */
@Composable
fun ValueSlider(label: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(t(label), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        }
        com.handytools.app.ui.HSlider(value = v, onValueChange = onChange, valueRange = range)
    }
}

@Composable
fun Caption(text: String) { Text(text, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, fontSize = 13.sp) }
