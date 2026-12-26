package com.handytools.app.tools.audio

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n.t
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/**
 * Ringtone (the iPhone's RingtoneView): any song, recording or video's sound, the best part picked for you (the loudest,
 * fullest stretch — usually the chorus), up to 30 seconds (10 for a notification sound), faded in and out. You hear
 * the exact part before making it. Android lets the tone land where it belongs: it's added to the phone's own
 * Ringtones (or Notifications) list and the Sound settings open on it — no new permission needed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RingtoneScreen() {
    val ctx = LocalContext.current
    val job = remember { AudioJobs.state("ringtone") }
    val player = rememberPlayer()
    var file by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    var analysis by remember { mutableStateOf<AudioMath.Analysis?>(null) }
    var levels by remember { mutableStateOf(FloatArray(0)) }
    var reading by remember { mutableFloatStateOf(0f) }
    var readError by remember { mutableStateOf<String?>(null) }
    var total by remember { mutableStateOf(0.0) }
    var start by remember { mutableStateOf(0.0) }
    var length by remember { mutableStateOf(30.0) }
    var kind by remember { mutableStateOf(Tones.Kind.RINGTONE) }
    var fade by remember { mutableStateOf(true) }
    var autoPicked by remember { mutableStateOf(false) }
    val cap = if (kind == Tones.Kind.ALERT) AudioMath.MAX_ALERT_SECONDS else AudioMath.MAX_RINGTONE_SECONDS
    DisposableEffect(Unit) { onDispose { job.clear() } }
    LaunchedEffect(Unit) { AudioInbox.take("ringtone")?.let { file = it; job.clear() } }

    fun pickBest() {
        if (levels.isEmpty() || total <= 0) return
        length = min(cap, total)
        start = AudioMath.bestStart(levels, total, length)
        autoPicked = true
        job.clear()
    }

    LaunchedEffect(file) {
        val f = file ?: return@LaunchedEffect
        analysis = null; levels = FloatArray(0); readError = null; reading = 0f; autoPicked = false
        val a = withContext(Dispatchers.Default) { AudioCore.analyze(ctx, f.first) { reading = it } }
        if (a == null || a.duration <= 0) { readError = AudioCore.NO_AUDIO; return@LaunchedEffect }
        analysis = a; total = a.duration; levels = a.levels(160)
        start = 0.0; length = min(cap, total)
        pickBest()
    }

    fun run() {
        val f = file ?: return
        player.stop()
        val s = start; val len = min(length, total - start); val k = kind
        val name = AudioMath.safeName(f.second, "Ringtone")
        job.clear()
        AudioJobs.start(ctx, "ringtone", t("Making your ringtone…"), "Ringtone") { report, cancelled ->
            val out = AudioCore.outFile(ctx, name, "m4a")
            AudioCore.render(ctx, listOf(AudioCore.Piece(f.first, s, s + len)), out, AudioMath.Format.M4A, bitRate = 160_000,
                shaper = EditShaper(len, if (fade) 0.6 else 0.0, if (fade) min(2.0, len / 4) else 0.0), cancelled = cancelled, progress = report)
            AudioJobs.Result(listOf(out), "audio/mp4", "Ringtone ready — play it, then add it to your phone.",
                listOf(AudioMath.clock(s) + " – " + AudioMath.clock(s + len), t(k.title)), extra = k, used = listOf(AudioCore.Piece(f.first, s, s + len)))
        }
    }

    PowerToolPage("ringtone", compactHeader = file != null || job.result != null) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val res = job.result
            val cur = file
            when {
                res != null -> {
                    val k = res.extra as? Tones.Kind ?: Tones.Kind.RINGTONE
                    var added by remember(res) { mutableStateOf(false) }
                    ResultCard(res, "Make another", onAgain = { job.clear() },
                        saveLabel = if (k == Tones.Kind.ALERT) "Add to my notification sounds" else "Add to my ringtones",
                        onSave = { fs ->
                            val uri = Tones.install(ctx, fs[0], k, fs[0].nameWithoutExtension)
                            added = uri != null
                            if (uri != null) t("Added. Now pick it in Sound settings.") else t("Couldn't add it here. Use Share to send it to Files instead.")
                        }, extra = {
                        if (added) HSecondaryButton("Open Sound settings") {
                            runCatching { ctx.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(t("To use it"), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            listOf("Tap Add to my ringtones.", "Tap Open Sound settings.",
                                if (k == Tones.Kind.ALERT) "Tap Default notification sound and pick it (it's under Tenzy or your own sounds)." else "Tap Phone ringtone and pick it (it's under Tenzy or your own sounds).")
                                .forEachIndexed { i, s -> Caption("${i + 1}. " + t(s)) }
                        }
                    })
                }
                cur == null -> {
                    SoundPickCard("Choose a song, recording or video. Tenzy finds its best part for your ringtone.",
                        note = "Songs from streaming apps are protected and can't be used — use a file you own, a voice memo or a video.") { file = it.first(); job.clear() }
                    ExampleCard("Chorus picked for you", "Song · 3:42", "0:58 – 1:28 ringtone", highlight = 0.4f..0.56f)
                }
                else -> {
                    FileRow(cur.second, if (total > 0) AudioMath.clock(total) else "") { player.stop(); file = null; job.clear() }
                    readError?.let { ErrorLine(it) }
                    if (analysis == null && readError == null) {
                        HCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Caption(t("Reading the clip…"))
                                com.handytools.app.ui.ThinBar(progress = { reading }, Modifier.fillMaxWidth(), color = HandyColors.Accent)
                            }
                        }
                    }
                    if (analysis != null) {
                        com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            HChip("Ringtone · up to 30 s", kind == Tones.Kind.RINGTONE) { kind = Tones.Kind.RINGTONE; job.clear(); if (autoPicked) pickBest() }
                            HChip("Alert · up to 10 s", kind == Tones.Kind.ALERT) {
                                kind = Tones.Kind.ALERT; job.clear(); length = min(length, AudioMath.MAX_ALERT_SECONDS); if (autoPicked) pickBest()
                            }
                        }
                        HCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                TrimWave(levels, total, start, start + length, { s, e ->
                                    player.stop(); job.clear(); autoPicked = false
                                    start = s; length = min(cap, max(0.5, e - s))
                                }, moveWhole = false, playhead = player.at, enabled = !job.running)
                                if (autoPicked) Caption("✦ " + t("Started on the song's best part — the loudest, fullest stretch. Drag the ends to move it."))
                                Text(t("Ringtone:") + " " + AudioMath.clock(start) + " – " + AudioMath.clock(min(start + length, total)) + "  ·  " + AudioMath.clock(length),
                                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                FixRow("Fade in and out", t("Starts softly and ends gently, like a real ringtone."), fade) { fade = it; job.clear() }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    HSecondaryButton(if (player.playing) "Stop" else "Hear this part", Modifier.weight(1f)) {
                                        if (player.playing) player.stop() else player.play(cur.first, start, start + length)
                                    }
                                    HSecondaryButton("Best part", Modifier.weight(1f)) { player.stop(); pickBest() }
                                }
                            }
                        }
                        job.error?.let { ErrorLine(it) }
                        if (job.running) ProgressCard(job) else HPrimaryButton("Make ringtone") { run() }
                    }
                }
            }
        }
    }
}
