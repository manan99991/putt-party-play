package com.handytools.app.tools.audio

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n.t
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Compress Audio (the iPhone's AudioCompressView): make a recording small enough to email or message. Pick a quality
 * (each shows the size it makes) or a size to fit under; it re-encodes as M4A, stepping up a level if this phone's
 * encoder refuses one, and shows before → after with a player before Save or Share.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioCompressScreen() {
    val ctx = LocalContext.current
    val job = remember { AudioJobs.state("audiocompress") }
    var file by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    var seconds by remember { mutableStateOf(0.0) }
    var srcBytes by remember { mutableStateOf(0L) }
    var fit by remember { mutableStateOf(false) }
    var level by remember { mutableStateOf(AudioMath.Level.BALANCED) }
    var targetMB by remember { mutableStateOf(10) }
    DisposableEffect(Unit) { onDispose { job.clear() } }
    LaunchedEffect(Unit) { AudioInbox.take("audiocompress")?.let { file = it; job.clear() } }
    LaunchedEffect(file) {
        val f = file ?: return@LaunchedEffect
        val r = withContext(Dispatchers.IO) { (AudioCore.info(ctx, f.first)?.durationSec ?: 0.0) to AudioCore.sizeOf(ctx, f.first) }
        seconds = r.first; srcBytes = r.second
        // A voice memo is best at Small; music keeps Balanced.
        if (seconds > 0 && srcBytes > 0 && srcBytes / seconds < 12_000) level = AudioMath.Level.SMALL
        AudioMath.levelsFor(srcBytes, seconds).let { if (level !in it) level = it.first() }
    }
    val levels = AudioMath.levelsFor(srcBytes, seconds)
    val chosen = if (fit) AudioMath.levelFitting(targetMB * 1_000_000L, seconds).let { (l, ok) -> (if (l in levels) l else levels.first()) to ok } else level to true

    fun run() {
        val f = file ?: return
        val pick = chosen.first
        job.clear()
        AudioJobs.start(ctx, "audiocompress", t("Compressing…"), "Compress Audio") { report, cancelled ->
            var last: AudioCore.Failure? = null; var refused = false
            // Best effort: if the encoder refuses this level on this phone, step to the next one up instead of failing.
            for (l in AudioMath.Level.values().reversed().filter { it.ordinal <= pick.ordinal } + AudioMath.Level.values().filter { it.ordinal > pick.ordinal }) {
                if (refused && l.ordinal < pick.ordinal) continue
                val out = AudioCore.outFile(ctx, f.second + " (compressed)", "m4a")
                try {
                    AudioCore.render(ctx, listOf(AudioCore.Piece(f.first)), out, AudioMath.Format.M4A, bitRate = l.bitRate, channels = l.channels,
                        rate = l.sampleRate, cancelled = cancelled, progress = report)
                    // Never a bigger file than the one it came from: a lower level is tried, else the person's own is kept.
                    if (srcBytes > 0 && out.length() >= srcBytes) { out.delete(); refused = true; continue }
                    val saved = if (srcBytes > 0) 100 - (out.length() * 100 / srcBytes).toInt() else 0
                    val head = if (saved > 0) AudioMath.size(srcBytes) + " → " + AudioMath.size(out.length()) + " · $saved% " + t("smaller")
                               else t("Done") + " — " + AudioMath.size(out.length()) + ". " + t("It was already well compressed.")
                    return@start AudioJobs.Result(listOf(out), "audio/mp4", head, listOf(t(l.title) + " · " + t(l.detail)), used = listOf(AudioCore.Piece(f.first)))
                } catch (e: AudioCore.Failure) { last = e; if (e.userMessage != AudioCore.CANT_WRITE) throw e }
            }
            if (refused) throw AudioCore.Failure("This sound is already as small as it gets without spoiling it. Your original is unchanged.")
            throw last ?: AudioCore.Failure(AudioCore.CANT_WRITE)
        }
    }

    PowerToolPage("audiocompress", compactHeader = file != null || job.result != null) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val res = job.result
            val cur = file
            when {
                res != null -> ResultCard(res, "Try another size") { job.clear() }
                cur == null -> {
                    SoundPickCard("Choose a recording, song or video — Tenzy shrinks its sound to the size you need.") { file = it.first(); job.clear() }
                    ExampleCard("A 40-minute lecture", "38.2 MB", "9.6 MB · fits email")
                }
                else -> {
                    FileRow(cur.second, listOfNotNull(seconds.takeIf { it > 0 }?.let { AudioMath.clock(it) }, srcBytes.takeIf { it > 0 }?.let { AudioMath.size(it) }).joinToString(" · ")) { file = null; job.clear() }
                    com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HChip("Pick quality", !fit) { fit = false; job.clear() }
                        HChip("Fit under a size", fit) { fit = true; job.clear() }
                    }
                    if (!fit) {
                        HCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(vertical = 4.dp)) {
                                levels.forEach { l ->
                                    Row(Modifier.fillMaxWidth().clickable { level = l; job.clear() }.padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                        RadioButton(selected = level == l, onClick = { level = l; job.clear() })
                                        Column(Modifier.weight(1f)) {
                                            Text(t(l.title), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 2)
                                            Text(t(l.detail), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        if (seconds > 0) Text("≈ " + AudioMath.size(l.estimatedBytes(seconds)), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                                    }
                                }
                            }
                        }
                    } else {
                        HCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(1, 5, 10, 16, 25).forEach { mb -> HChip("$mb MB", targetMB == mb) { targetMB = mb; job.clear() } }
                                }
                                val (l, fits) = chosen
                                Text(if (fits) t("Will use") + " " + t(l.title) + " — " + t("about") + " " + AudioMath.size(l.estimatedBytes(seconds))
                                     else t("Even the smallest setting makes about") + " " + AudioMath.size(l.estimatedBytes(seconds)) + " — " + t("it's a long recording. Trim it first in Trim & Fade to go smaller."),
                                    style = MaterialTheme.typography.bodySmall, color = if (fits) Handy.palette.textSecondary else androidx.compose.ui.graphics.Color(0xFFF59E0B))
                                Caption(t("25 MB fits Gmail and most email · 16 MB fits WhatsApp"))
                            }
                        }
                    }
                    job.error?.let { ErrorLine(it) }
                    if (job.running) ProgressCard(job) else HPrimaryButton("Compress") { run() }
                }
            }
        }
    }
}
