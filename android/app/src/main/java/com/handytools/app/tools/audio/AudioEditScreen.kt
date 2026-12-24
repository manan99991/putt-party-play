package com.handytools.app.tools.audio

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n.t
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How the clip starts and ends: the iPhone's Ends (fade in, fade out seconds). */
enum class Ends(val title: String, val fadeIn: Double, val fadeOut: Double) {
    CUT("Hard cut", 0.0, 0.0), SOFT("Soft fade", 0.4, 1.2), SLOW("Slow fade", 2.0, 4.0)
}

/**
 * Trim & Fade (the iPhone's AudioEditView): any length, on the phone. One quick pass reads the loudness, then the quiet
 * ends are skipped for you, the long pauses found and the volume matched — each a switch you can turn off. Drag the
 * ends on the waveform (or nudge them half a second), hear the part you're keeping, and make it as M4A or WAV.
 */
@Composable
fun AudioEditScreen() {
    val ctx = LocalContext.current
    val job = remember { AudioJobs.state("audioedit") }
    val player = rememberPlayer()
    var file by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    var analysis by remember { mutableStateOf<AudioMath.Analysis?>(null) }
    var bars by remember { mutableStateOf(FloatArray(0)) }
    var reading by remember { mutableFloatStateOf(0f) }
    var readError by remember { mutableStateOf<String?>(null) }
    var total by remember { mutableStateOf(0.0) }
    var start by remember { mutableStateOf(0.0) }
    var end by remember { mutableStateOf(0.0) }
    var autoNote by remember { mutableStateOf<String?>(null) }
    var cutPauses by remember { mutableStateOf(false) }
    var cutOut by remember { mutableStateOf(false) }            // the chosen part goes, the rest stays
    var evenVolume by remember { mutableStateOf(false) }
    var ends by remember { mutableStateOf(Ends.SOFT) }
    var format by remember { mutableStateOf(AudioMath.Format.M4A) }
    DisposableEffect(Unit) { onDispose { job.clear() } }
    LaunchedEffect(Unit) { AudioInbox.take("audioedit")?.let { file = it; job.clear() } }

    LaunchedEffect(file) {
        val f = file ?: return@LaunchedEffect
        analysis = null; readError = null; reading = 0f; autoNote = null; cutOut = false
        val a = withContext(Dispatchers.Default) { AudioCore.analyze(ctx, f.first) { reading = it } }
        if (a == null || a.duration <= 0) { readError = AudioCore.NO_AUDIO; return@LaunchedEffect }
        analysis = a; total = a.duration; bars = a.bars(90)
        val (s, e) = a.soundSpan()
        val lead = s; val trail = a.duration - e
        if (lead >= 0.4 || trail >= 0.6) {
            start = s; end = e
            val parts = ArrayList<String>()
            if (lead >= 0.4) parts += "%.1f s ".format(lead) + t("at the start")
            if (trail >= 0.6) parts += "%.1f s ".format(trail) + t("at the end")
            autoNote = t("Skipped quiet:") + " " + parts.joinToString(", ") + "."
        } else { start = 0.0; end = a.duration }
        cutPauses = a.pauses(start, end).size >= 3
        evenVolume = abs(20 * log10(a.boost(start, end).toDouble())) >= 2
    }

    val a = analysis
    val pauses = remember(a, start, end, cutOut) { a?.let { if (cutOut) it.pauses(0.0, start) + it.pauses(end, total) else it.pauses(start, end) } ?: emptyList() }
    val cuts = if (cutPauses) pauses else emptyList()
    val savedSec = cuts.sumOf { it.endInclusive - it.start }
    val newLength = max(0.0, (if (cutOut) total - (end - start) else end - start) - savedSec)
    val gainDB = a?.let { 20 * log10((if (cutOut) it.boost(0.0, total) else it.boost(start, end)).toDouble()) } ?: 0.0

    fun edited() { player.stop(); job.clear() }

    fun run() {
        val f = file ?: return
        val an = a ?: return
        if (end <= start) return
        player.stop()
        val keep = if (cutOut) AudioMath.keepRanges(0.0, total, cuts + listOf(start..end)) else AudioMath.keepRanges(start, end, cuts)
        if (keep.isEmpty()) return
        val lens = keep.map { it.endInclusive - it.start }
        val len = lens.sum()
        val gain = if (evenVolume) (if (cutOut) an.boost(0.0, total) else an.boost(start, end)) else 1f
        val fmt = format; val e = ends
        val facts = ArrayList<String>()
        facts += AudioMath.clock(len) + " " + t("long")
        if (cutOut) facts += t("Cut out") + " " + AudioMath.clock(start) + " – " + AudioMath.clock(end)
        if (cuts.isNotEmpty()) facts += "${cuts.size} " + t(if (cuts.size == 1) "pause cut" else "pauses cut")
        if (evenVolume && abs(gainDB) >= 1) facts += "%+d dB".format(gainDB.roundToInt())
        if (e != Ends.CUT) facts += t(e.title)
        job.clear()
        AudioJobs.start(ctx, "audioedit", t("Making your clip…"), "Trim & Fade") { report, cancelled ->
            val out = AudioCore.outFile(ctx, f.second + " (edited)", fmt.ext)
            AudioCore.render(ctx, keep.map { AudioCore.Piece(f.first, it.start, it.endInclusive) }, out, fmt,
                shaper = EditShaper(len, e.fadeIn, e.fadeOut, gain, lens, if (keep.size > 1) 0.012 else 0.0), cancelled = cancelled, progress = report)
            AudioJobs.Result(listOf(out), fmt.mime, "Your clip is ready. Play it, then save or share.", facts, used = keep.map { AudioCore.Piece(f.first, it.start, it.endInclusive) })
        }
    }

    PowerToolPage("audioedit", compactHeader = file != null || job.result != null) {
        com.handytools.app.tools.AskForWork(if (file == null || job.result != null || job.running || total <= 0 || start <= 0.0 && end >= total) null else listOf(start, end, cutOut))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val res = job.result
            val cur = file
            when {
                res != null -> ResultCard(res, "Change something") { job.clear() }
                cur == null -> {
                    SoundPickCard("Pick a recording, song or video. Tenzy trims the quiet ends for you, finds the long pauses and evens out the volume.",
                        note = "Any length. Stays on your phone.") { file = it.first(); job.clear() }
                    ExampleCard("Voice memo tidied", "4:12 with long pauses", "3:05 · 9 pauses cut", highlight = 0.08f..0.9f)
                }
                else -> {
                    FileRow(cur.second, if (total > 0) AudioMath.clock(total) else "") { player.stop(); file = null; job.clear() }
                    readError?.let { ErrorLine(it) }
                    if (a == null && readError == null) HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Caption(t("Reading the sound…"))
                            com.handytools.app.ui.ThinBar(progress = { reading }, Modifier.fillMaxWidth(), color = HandyColors.Accent)
                        }
                    }
                    if (a != null) {
                        HCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    HChip("Keep this part", !cutOut) { cutOut = false; edited() }
                                    HChip("Cut this part out", cutOut) {
                                        cutOut = true; autoNote = null
                                        // Nearly all of it chosen, as it is at the start: begin with a piece in the middle instead.
                                        if (end - start > total * 0.8) { start = total * 0.4; end = total * 0.6 }
                                        edited()
                                    }
                                }
                                TrimWave(bars, total, start, end, { s, e -> start = s; end = e; autoNote = null; edited() },
                                    cuts = if (cutOut) cuts + listOf(start..end) else cuts, playhead = player.at, enabled = !job.running)
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Nudger("Start", start, { start = it.coerceIn(0.0, end - 0.5); edited() })
                                    Box(Modifier.size(52.dp).background(HandyColors.Accent, CircleShape)
                                        .clickable { if (player.playing) player.stop() else player.play(cur.first, start, end) }
                                        .semantics { contentDescription = t(if (player.playing) "Stop" else if (cutOut) "Play the part you're cutting out" else "Play the part you're keeping") }, contentAlignment = Alignment.Center) {
                                        Icon(if (player.playing) Icons.Outlined.Stop else Icons.Outlined.PlayArrow, null, tint = HandyColors.OnAccent)
                                    }
                                    Nudger("End", end, { end = it.coerceIn(start + 0.5, total); edited() })
                                }
                                autoNote?.let { n ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("✦ $n", style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.weight(1f))
                                        Text(t("Undo"), style = MaterialTheme.typography.labelLarge, color = HandyColors.Accent,
                                            modifier = Modifier.clickable { start = 0.0; end = total; autoNote = null; edited() }.padding(8.dp))
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(t("New length") + " " + AudioMath.clock(newLength), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                    if (total - newLength >= 1) Text(t("was") + " " + AudioMath.clock(total) + " · −" + AudioMath.clock(total - newLength),
                                        style = MaterialTheme.typography.bodySmall, color = androidx.compose.ui.graphics.Color(0xFF22C55E))
                                }
                            }
                        }
                        HCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                FixRow("Cut long pauses",
                                    if (pauses.isEmpty()) t("No long pauses in this part.")
                                    else "${pauses.size} " + t(if (pauses.size == 1) "pause" else "pauses") + " · " + t("saves") + " " + AudioMath.clock(pauses.sumOf { it.endInclusive - it.start }) + ". " + t("A short breath is kept."),
                                    cutPauses, enabled = pauses.isNotEmpty()) { cutPauses = it; edited() }
                                HorizontalDivider(color = Handy.palette.border)
                                FixRow("Even out the volume",
                                    if (abs(gainDB) < 1) t("Already at a clear, steady level.")
                                    else if (gainDB > 0) t("Makes it") + " +${gainDB.roundToInt()} dB " + t("louder, with peaks kept soft.")
                                    else t("Brings it down") + " ${(-gainDB).roundToInt()} dB " + t("so it isn't harsh."),
                                    evenVolume, enabled = abs(gainDB) >= 1) { evenVolume = it; edited() }
                                HorizontalDivider(color = Handy.palette.border)
                                Caption(t("Start and end"))
                                com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Ends.values().forEach { e -> HChip(e.title, ends == e) { ends = e; edited() } } }
                                Caption(t("Save as"))
                                com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(AudioMath.Format.M4A, AudioMath.Format.WAV).forEach { f -> HChip(f.title, format == f) { format = f; edited() } }
                                }
                                Caption(t(if (format == AudioMath.Format.M4A) "Small, plays everywhere." else "Full quality, larger file."))
                            }
                        }
                        job.error?.let { ErrorLine(it) }
                        if (job.running) ProgressCard(job) else HPrimaryButton("Make the clip", enabled = newLength > 0.1) { run() }
                    }
                }
            }
        }
    }
}

/** − value + : moves an end by half a second. */
@Composable
private fun Nudger(label: String, value: Double, set: (Double) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Remove, t(label) + " " + t("earlier"), Modifier.size(40.dp).clickable { set(value - 0.5) }.padding(8.dp), tint = HandyColors.Accent)
        Column(Modifier.widthIn(min = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(t(label), style = MaterialTheme.typography.labelSmall, color = Handy.palette.textSecondary)
            Text(AudioMath.clockTenths(value), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        }
        Icon(Icons.Outlined.Add, t(label) + " " + t("later"), Modifier.size(40.dp).clickable { set(value + 0.5) }.padding(8.dp), tint = HandyColors.Accent)
    }
}
