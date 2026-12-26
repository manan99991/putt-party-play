package com.handytools.app.tools.audiolab

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.handytools.app.I18n.t
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.LimitNote
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Plays the tone generator's sound through the speaker (the iPhone's ToneGenerator). Main thread for start/stop. */
class TonePlayer {
    private val main = Handler(Looper.getMainLooper())
    val synth = ToneSynth(RATE.toDouble())
    var playing by mutableStateOf(false)
        private set
    private var track: AudioTrack? = null
    private var thread: Thread? = null
    @Volatile private var run = false

    fun start() {
        if (playing) return
        run = true; playing = true
        // 26 Dec (bug hunt: 3 s freezes): the sound output is made on the sound's own thread, never the screen's.
        thread = Thread {
            val min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT)
            val t = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                    .setBufferSizeInBytes(maxOf(min, 4096 * 8)).setTransferMode(AudioTrack.MODE_STREAM).build()
            }.getOrNull()
            if (t == null) { main.post { if (thread === Thread.currentThread()) playing = false }; return@Thread }
            track = t
            val frames = 1024; val buf = FloatArray(frames * 2)
            runCatching {
                t.play()
                while (run) { synth.render(buf, frames); t.write(buf, 0, buf.size, AudioTrack.WRITE_BLOCKING) }
            }
            runCatching { t.stop() }; runCatching { t.release() }
        }.apply { name = "audiolab-tone"; start() }
    }

    fun stop() {
        run = false; synth.pulse = false
        thread = null; track = null
        playing = false
    }

    companion object { const val RATE = 44100 }
}

/** Microphone → pitch, about 10 times a second (the iPhone's Tuner). Results arrive on the main thread. */
class MicTuner(private val onPitch: (Pair<Double, Double>?) -> Unit) {
    @Volatile private var run = false
    private val main = Handler(Looper.getMainLooper())

    @SuppressLint("MissingPermission")
    fun start(ctx: Context): Boolean {
        if (run) return true
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false
        val rate = 44100
        run = true
        // 26 Dec (bug hunt: 3 s freezes): the microphone is opened on the tuner's own thread, never the screen's.
        Thread {
            val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = if (min <= 0) null else runCatching { AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 8192) * 2) }.getOrNull()
            if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) { runCatching { rec?.release() }; run = false; return@Thread }
            val s = ShortArray(4096); val f = FloatArray(4096)
            runCatching {
                rec.startRecording()
                while (run) {
                    var got = 0
                    while (got < s.size && run) { val n = rec.read(s, got, s.size - got); if (n <= 0) break; got += n }
                    if (got < s.size) continue
                    for (i in s.indices) f[i] = s[i] / 32768f
                    val r = Pitch.detect(f, rate.toDouble())
                    main.post { if (run) onPitch(r) }
                }
            }
            runCatching { rec.stop() }; runCatching { rec.release() }
        }.apply { name = "audiolab-tuner"; start() }
        com.handytools.app.tools.Mic.using(this) { stop() }
        return true
    }

    fun stop() { run = false; com.handytools.app.tools.Mic.done(this) }
}

/**
 * Audio Lab (the iPhone's AudioLabView, ported 14 Dec): a chromatic tuner with instrument presets and a guided
 * one-string-at-a-time mode, a tone generator (any frequency, three waveforms, volume, pan), speaker and earbud tests
 * (left / right, sweep, hearing range, bass rattle) and the 165 Hz water-eject pulse. All sound is made on the phone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioLabScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var kind by remember { mutableIntStateOf(0) }
    val tone = remember { TonePlayer() }
    var hz by remember { mutableDoubleStateOf(0.0) }
    var clarity by remember { mutableDoubleStateOf(0.0) }
    var smooth by remember { mutableDoubleStateOf(0.0) }
    var denied by remember { mutableStateOf(false) }
    var a4 by remember { mutableDoubleStateOf(440.0) }
    var preset by remember { mutableIntStateOf(0) }
    var guideIdx by remember { mutableIntStateOf(0) }
    var tuned by remember { mutableStateOf(setOf<Int>()) }
    var holdSince by remember { mutableLongStateOf(0L) }
    var ejecting by remember { mutableStateOf(false) }
    var freq by remember { mutableDoubleStateOf(440.0) }
    var wave by remember { mutableStateOf(ToneSynth.Wave.SINE) }
    var job by remember { mutableStateOf<Job?>(null) }

    val tuner = remember {
        MicTuner { r ->
            if (r == null) { clarity = maxOf(0.0, clarity - 0.2); return@MicTuner }
            smooth = if (smooth == 0.0) r.first else if (abs(r.first - smooth) / smooth > 0.06) r.first else smooth * 0.6 + r.first * 0.4
            hz = smooth; clarity = r.second
        }
    }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> denied = !ok; if (ok && kind == 0) tuner.start(ctx) }
    fun startTuner() { if (!tuner.start(ctx)) mic.launch(Manifest.permission.RECORD_AUDIO) }
    fun stopAll() { job?.cancel(); job = null; tone.stop(); tuner.stop(); ejecting = false }
    LaunchedEffect(Unit) { startTuner() }
    DisposableEffect(Unit) { onDispose { job?.cancel(); tone.stop(); tuner.stop() } }
    // Leaving the app lets the microphone go; coming back to an open tuner starts it again.
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_START && kind == 0 && !denied &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) tuner.start(ctx)
        }
        owner.lifecycle.addObserver(o); onDispose { owner.lifecycle.removeObserver(o) }
    }

    fun playFor(f: Double, pan: Float, ms: Long) {
        job?.cancel(); tone.synth.hz = f; tone.synth.wave = ToneSynth.Wave.SINE; tone.synth.gain = 0.5f; tone.synth.pan = pan; freq = f
        tone.start(); job = scope.launch { delay(ms); tone.stop() }
    }
    fun sweep(from: Double, to: Double, seconds: Double, gain: Float) {
        job?.cancel(); tone.synth.gain = gain; tone.synth.wave = ToneSynth.Wave.SINE; tone.synth.pan = 0f; tone.synth.hz = from; tone.start()
        job = scope.launch {
            val steps = (seconds * 30).toInt()
            for (i in 0..steps) { tone.synth.hz = ToneSynth.glide(from, to, i, steps); freq = tone.synth.hz; delay(33) }
            tone.stop()
        }
    }

    PowerToolPage("audiolab") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Tuner", "Tone", "Speaker test", "Eject water").forEachIndexed { i, n ->
                    HChip(n, kind == i) { if (kind != i) { stopAll(); kind = i; if (i == 0) startTuner() } }
                }
            }
            when (kind) {
                0 -> {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        TuneGuide.presets.forEachIndexed { i, p -> HChip(p.first, preset == i) { preset = i; guideIdx = 0; tuned = emptySet(); holdSince = 0 } }
                    }
                    val heard = clarity > 0.85
                    val n = Pitch.note(hz, a4)
                    val inTune = heard && abs(n.cents) < 5
                    // The cents needle, −50…50.
                    BoxWithConstraints(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.CenterStart) {
                        val w = maxWidth
                        Box(Modifier.fillMaxWidth().height(10.dp).background(Handy.palette.textSecondary.copy(alpha = 0.15f), RoundedCornerShape(4.dp)))
                        Box(Modifier.offset(x = w * 0.45f).width(w * 0.1f).height(10.dp).background(Color(0x5922C55E)))
                        Box(Modifier.offset(x = w / 2 - 1.dp).width(2.dp).height(24.dp).background(Handy.palette.textSecondary))
                        val c = if (heard) n.cents.coerceIn(-50.0, 50.0) else 0.0
                        Box(Modifier.offset(x = w / 2 - 3.dp + (w / 2 - 6.dp) * (c / 50).toFloat()).width(6.dp).height(40.dp)
                            .background(if (inTune) Color(0xFF22C55E) else HandyColors.Accent, CircleShape))
                    }
                    // Nothing heard yet: a note's outline, not a stray line.
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
                        Text(if (heard) n.name else "♪", fontSize = 80.sp, fontWeight = FontWeight.Bold, color = if (inTune) Color(0xFF22C55E) else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("audiolab-note"))
                        if (heard) Text("${n.octave}", fontSize = 30.sp, fontWeight = FontWeight.SemiBold, color = Handy.palette.textSecondary)
                    }
                    Text(if (heard) String.format(java.util.Locale.US, "%.1f Hz · %s%.0f cents", hz, if (n.cents >= 0) "+" else "", n.cents) else t("Play a single note…"),
                        Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 12.sp, color = Handy.palette.textSecondary)
                    val strings = TuneGuide.presets[preset].second
                    if (strings.isNotEmpty()) {
                        HCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (tuned.size == strings.size) {
                                    Text("✓ ${t("All")} ${strings.size} ${t("strings in tune")}", fontWeight = FontWeight.SemiBold, color = Color(0xFF22C55E))
                                    TextButton({ tuned = emptySet(); guideIdx = 0 }) { Text(t("Tune again"), color = HandyColors.Accent) }
                                } else {
                                    val i = minOf(guideIdx, strings.size - 1)
                                    val target = Pitch.frequency(strings[i], a4)
                                    val tn = Pitch.note(target, a4)
                                    val move = if (heard) TuneGuide.advice(hz, target) else null
                                    Text("${t("String")} ${i + 1} ${t("of")} ${strings.size}: ${tn.name}${tn.octave}", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                    Text(t(move?.let { TuneGuide.words(it) } ?: "Play just this string"), color = if (move == TuneGuide.Move.InTune) Color(0xFF22C55E) else MaterialTheme.colorScheme.onSurface)
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        strings.indices.forEach { k ->
                                            Text(if (k in tuned) "●" else if (k == i) "◉" else "○", fontSize = 18.sp,
                                                color = if (k in tuned) Color(0xFF22C55E) else if (k == i) HandyColors.Accent else Handy.palette.textSecondary,
                                                modifier = Modifier.clickable { guideIdx = k; holdSince = 0 })
                                        }
                                    }
                                    // A string held in tune for 0.8 s is done: tick it and move to the next one not yet tuned.
                                    LaunchedEffect(hz, i) {
                                        if (!heard || TuneGuide.advice(hz, target) != TuneGuide.Move.InTune) { holdSince = 0; return@LaunchedEffect }
                                        val now = System.currentTimeMillis()
                                        if (holdSince == 0L) holdSince = now
                                        else if (now - holdSince > 800) {
                                            tuned = tuned + i; holdSince = 0
                                            strings.indices.firstOrNull { it !in tuned }?.let { guideIdx = it }
                                        }
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            strings.forEach { midi ->
                                val sn = Pitch.note(Pitch.frequency(midi, a4), a4)
                                val active = heard && sn.name == n.name && sn.octave == n.octave
                                Box(Modifier.weight(1f).heightIn(min = 40.dp).background(if (active) HandyColors.Accent.copy(alpha = 0.2f) else Handy.palette.textSecondary.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                                    .border(1.dp, if (active) HandyColors.Accent else Handy.palette.textSecondary.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                                    .clickable { playFor(Pitch.frequency(midi, a4), 0f, 1500) }, contentAlignment = Alignment.Center) {
                                    Text("${sn.name}${sn.octave}", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                        Text(t("Tap a string to hear the reference pitch."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("A4 = ${a4.toInt()} Hz", fontSize = 12.sp, color = Handy.palette.textSecondary)
                        TextButton({ if (a4 > 415) a4 -= 1 }) { Text("−", fontSize = 20.sp, color = HandyColors.Accent) }
                        TextButton({ if (a4 < 466) a4 += 1 }) { Text("+", fontSize = 20.sp, color = HandyColors.Accent) }
                    }
                    if (denied) LimitNote("Microphone access is off. Allow it in Settings to tune.")
                }
                1 -> {
                    Text(ToneSynth.label(freq), Modifier.fillMaxWidth().testTag("audiolab-freq"), fontSize = 44.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface)
                    com.handytools.app.ui.HSlider(ToneSynth.sliderOf(freq).toFloat(), { v -> freq = ToneSynth.hzOf(v.toDouble()); tone.synth.hz = freq },
                        colors = SliderDefaults.colors(thumbColor = HandyColors.Accent, activeTrackColor = HandyColors.Accent))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("50" to 50.0, "100" to 100.0, "440" to 440.0, "1k" to 1000.0, "5k" to 5000.0, "10k" to 10000.0, "15k" to 15000.0).forEach { (l, f) ->
                            HChip(l, abs(freq - f) < 0.5) { freq = f; tone.synth.hz = f }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ToneSynth.Wave.entries.forEach { w -> HChip(w.title, wave == w) { wave = w; tone.synth.wave = w } }
                    }
                    var vol by remember { mutableDoubleStateOf(tone.synth.gain.toDouble()) }
                    var pan by remember { mutableDoubleStateOf(tone.synth.pan.toDouble()) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("🔈", fontSize = 14.sp); com.handytools.app.ui.HSlider(vol.toFloat(), { vol = it.toDouble(); tone.synth.gain = it }, Modifier.weight(1f)); Text("🔊", fontSize = 14.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t("L"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                        com.handytools.app.ui.HSlider(pan.toFloat(), { pan = it.toDouble(); tone.synth.pan = it }, Modifier.weight(1f), valueRange = -1f..1f)
                        Text(t("R"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    }
                    HPrimaryButton(if (tone.playing) "Stop" else "Play tone", Modifier.testTag("audiolab-play")) {
                        if (tone.playing) stopAll() else { tone.synth.hz = freq; tone.synth.wave = wave; tone.start() }
                    }
                    Text(t("Start quiet with earbuds. Pure tones above ~16 kHz are inaudible for most adults — that's normal."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
                2 -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HSecondaryButton("Left", Modifier.weight(1f)) { playFor(440.0, -1f, 1200) }
                        HSecondaryButton("Both", Modifier.weight(1f)) { playFor(440.0, 0f, 1200) }
                        HSecondaryButton("Right", Modifier.weight(1f)) { playFor(440.0, 1f, 1200) }
                    }
                    HSecondaryButton("Full sweep 40 Hz → 16 kHz (10 s)") { sweep(40.0, 16000.0, 10.0, 0.6f) }
                    if (com.handytools.app.tools.health.HealthTools.ON) HSecondaryButton("How high can you hear? 8 → 20 kHz") { sweep(8000.0, 20000.0, 12.0, 0.5f) }
                    HSecondaryButton("Bass rattle check — 45 Hz") {
                        job?.cancel(); tone.synth.gain = 0.8f; tone.synth.wave = ToneSynth.Wave.SINE; tone.synth.pan = 0f; tone.synth.hz = 45.0; freq = 45.0; tone.start()
                    }
                    if (tone.playing) {
                        Text(ToneSynth.label(freq), Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        HPrimaryButton("Stop") { stopAll() }
                    }
                    Text(t(if (com.handytools.app.tools.health.HealthTools.ON) "Left/Right confirms a swapped or dead channel; the sweep exposes buzzes and dropouts. The hearing sweep is a fun check, not a medical test." else "Left/Right confirms a swapped or dead channel; the sweep exposes buzzes and dropouts."),
                        fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
                else -> {
                    Text("💧", Modifier.fillMaxWidth(), fontSize = 56.sp, textAlign = TextAlign.Center)
                    Text(t(if (ejecting) "Pulsing… hold the phone speaker-down." else "Phone or earbuds get wet? 165 Hz pulses push water out of the speaker grille, like a sports watch does."),
                        Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = Handy.palette.textSecondary)
                    HPrimaryButton(if (ejecting) "Stop" else "Eject water (12 s)", Modifier.testTag("audiolab-eject")) {
                        if (ejecting) stopAll()
                        else {
                            job?.cancel()
                            tone.synth.wave = ToneSynth.Wave.SQUARE; tone.synth.hz = 165.0; tone.synth.gain = 1f; tone.synth.pan = 0f; tone.synth.pulse = true
                            tone.start(); ejecting = true
                            job = scope.launch { delay(12_000); tone.stop(); ejecting = false }
                        }
                    }
                    Text(t("Turn volume to max, unplug earbuds, run it 2–3 times. Dry the port with a cloth afterwards — don't use heat."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
            }
        }
    }
}

