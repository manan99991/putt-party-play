package com.handytools.app.tools.audio

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

/** How long the clips fade into each other when they're blended. */
private const val BLEND = 2.0
/** What the pauses add to the clips' own length, or the blends take off. */
private fun joinExtra(lengths: List<Double>, gap: Double): Double =
    if (gap >= 0) gap * (lengths.size - 1) else -lengths.zipWithNext { a, b -> min(BLEND, min(a, b) / 3) }.sum()

/** [sources] one after another as one M4A, with [gap] seconds between them or each fading into the next for [blend] seconds. [even]:
 *  every clip is brought to the same loudness first. */
internal fun joinSounds(ctx: android.content.Context, sources: List<Uri>, out: File, gap: Double = 0.0, blend: Double = 0.0, even: Boolean = true,
                        cancelled: () -> Boolean = { false }, progress: (Float) -> Unit = {}): File {
    val listen = if (even) 0.4f else 0f
    val gains = sources.mapIndexed { i, u ->
        if (cancelled()) throw AudioCore.Failure("Stopped.")
        val g = if (even) AudioCore.analyze(ctx, u, cancelled)?.let { it.boost(0.0, it.duration, lowest = -24.0) } ?: 1f else 1f
        progress(listen * (i + 1) / sources.size); g
    }
    val lengths = sources.map { AudioCore.info(ctx, it)?.durationSec ?: 0.0 }
    return AudioCore.render(ctx, sources.map { AudioCore.Piece(it) }, out, AudioMath.Format.M4A, bitRate = 160_000, channels = 2, rate = 44_100, gapSec = gap,
        shaper = JoinShaper(gains, lengths, blend), cancelled = cancelled) { progress(listen + (1 - listen) * it) }
}

private class Clip(val uri: Uri, val name: String, var seconds: Double = 0.0, var readable: Boolean = true)

/**
 * Join & Speed (the iPhone's AudioMixView): put recordings in order as one file (with a pause between them if you
 * like), or play lectures and voice memos faster or slower without the chipmunk effect — one file, or several at once,
 * kept apart or joined. Each result plays before you save it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioMixScreen() {
    val ctx = LocalContext.current
    val job = remember { AudioJobs.state("audiomix") }
    var join by remember { mutableStateOf(true) }
    val clips = remember { mutableStateListOf<Clip>() }
    var gap by remember { mutableStateOf(0.0) }                // below zero: each fades into the next
    var even by remember { mutableStateOf(true) }
    var rate by remember { mutableStateOf(1.5f) }
    var alsoJoin by remember { mutableStateOf(false) }
    var version by remember { mutableStateOf(0) }       // bumps when a clip's length is read
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    DisposableEffect(Unit) { onDispose { job.clear() } }

    fun add(list: List<Pair<Uri, String>>) {
        val fresh = list.map { Clip(it.first, it.second) }
        clips.addAll(fresh); job.clear()
        scope.launch {
            withContext(Dispatchers.IO) { fresh.forEach { c -> val i = AudioCore.info(ctx, c.uri); c.seconds = i?.durationSec ?: 0.0; c.readable = i != null } }
            version++
        }
    }
    LaunchedEffect(Unit) { AudioInbox.take("audiomix")?.let { add(listOf(it)) } }
    val picker = rememberSoundPicker(multiple = true) { uris ->
        scope.launch { add(uris.take(30).mapNotNull { takeLocal(ctx, it) }) }
    }
    val total = remember(version, clips.size, gap) { clips.sumOf { it.seconds } + if (clips.size > 1) joinExtra(clips.map { it.seconds }, gap) else 0.0 }

    fun runJoin() {
        val list = clips.filter { it.readable }.toList(); val g = gap; val same = even
        job.clear()
        AudioJobs.start(ctx, "audiomix", t("Joining…"), "Join & Speed") { report, cancelled ->
            if (list.size < 2) throw AudioCore.Failure("Add at least two clips to join.")
            val out = AudioCore.outFile(ctx, list[0].name + " (joined)", "m4a")
            joinSounds(ctx, list.map { it.uri }, out, gap = max(0.0, g), blend = if (g < 0) BLEND else 0.0, even = same, cancelled = cancelled, progress = report)
            AudioJobs.Result(listOf(out), "audio/mp4", t("Joined") + " — " + AudioMath.clock(list.sumOf { it.seconds } + joinExtra(list.map { it.seconds }, g)),
                listOfNotNull("${list.size} " + t("clips"), t("Same loudness").takeIf { same }), used = list.map { AudioCore.Piece(it.uri) })
        }
    }

    fun runSpeed() {
        val list = clips.filter { it.readable }.toList(); val r = rate; val together = alsoJoin && list.size > 1
        job.clear()
        AudioJobs.start(ctx, "audiomix", t("Changing the speed…"), "Join & Speed") { report, cancelled ->
            if (list.isEmpty()) throw AudioCore.Failure(AudioCore.NO_AUDIO)
            val made = ArrayList<File>()
            if (together) {
                val out = AudioCore.outFile(ctx, list[0].name + " (${r}x)", "m4a")
                AudioCore.render(ctx, list.map { AudioCore.Piece(it.uri) }, out, AudioMath.Format.M4A, channels = 2, rate = 44_100,
                    shaper = SpeedShaper(r), cancelled = cancelled, progress = report)
                made += out
            } else for ((i, c) in list.withIndex()) {
                val out = AudioCore.outFile(ctx, c.name + " (${r}x)", "m4a")
                AudioCore.render(ctx, listOf(AudioCore.Piece(c.uri)), out, AudioMath.Format.M4A, shaper = SpeedShaper(r), cancelled = cancelled) { p -> report((i + p) / list.size) }
                made += out
            }
            AudioJobs.Result(made, "audio/mp4", "${made.size} " + t(if (made.size == 1) "file" else "files") + " " + t("at") + " ${r}×",
                listOf(t("new length") + " " + AudioMath.clock(list.sumOf { it.seconds } / r), t("Voices keep their natural pitch.")), used = list.map { AudioCore.Piece(it.uri) })
        }
    }

    PowerToolPage("audiomix", compactHeader = clips.isNotEmpty() || job.result != null) {
        com.handytools.app.tools.AskForWork(if (job.result != null || job.running || clips.size < 2) null else clips.toList())
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val res = job.result
            if (res != null) { ResultCard(res, "Back to editing") { job.clear() }; return@Column }
            com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HChip("Join clips", join) { join = true; job.clear() }
                HChip("Change speed", !join) { join = false; job.clear() }
            }
            if (clips.isEmpty()) {
                SoundPickCard(if (join) "Pick two or more recordings, songs or videos. They play one after another in the order shown."
                              else "Pick lectures, podcasts or voice memos — one or several — to play faster or slower.", multiple = true) { add(it) }
                if (join) ExampleCard("Three voice memos", "0:42 + 1:10 + 0:31", "One file · 2:23")
                else ExampleCard("A one-hour lecture", "1:00:00 at 1×", "40:00 at 1.5× · same voice")
            } else {
                HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        val seen = version   // re-read when a clip's length arrives
                        clips.forEachIndexed { i, c ->
                            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${i + 1}", fontWeight = FontWeight.Bold, color = HandyColors.Accent, modifier = Modifier.padding(end = 10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(c.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(if (!c.readable) t("No sound Tenzy can read in this file — remove it") else if (c.seconds > 0) AudioMath.clock(c.seconds) else "…",
                                        style = MaterialTheme.typography.bodySmall, color = if (c.readable) Handy.palette.textSecondary else Color(0xFFF59E0B))
                                }
                                if (join) {
                                    Icon(Icons.Outlined.ArrowUpward, t("Move up"), Modifier.size(40.dp).clickable(enabled = i > 0) { clips.add(i - 1, clips.removeAt(i)); job.clear() }.padding(9.dp),
                                        tint = if (i > 0) HandyColors.Accent else Handy.palette.textSecondary.copy(alpha = 0.3f))
                                    Icon(Icons.Outlined.ArrowDownward, t("Move down"), Modifier.size(40.dp).clickable(enabled = i < clips.size - 1) { clips.add(i + 1, clips.removeAt(i)); job.clear() }.padding(9.dp),
                                        tint = if (i < clips.size - 1) HandyColors.Accent else Handy.palette.textSecondary.copy(alpha = 0.3f))
                                }
                                Icon(Icons.Outlined.Delete, t("Remove"), Modifier.size(40.dp).clickable { clips.removeAt(i); job.clear() }.padding(9.dp), tint = Handy.palette.textSecondary)
                            }
                        }
                    }
                }
                HSecondaryButton("Add more") { picker() }
                HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (join) {
                            Caption(t("Pause between clips"))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(0.0, 0.5, 1.0, 2.0, -1.0).forEach { g -> HChip(if (g == 0.0) "None" else if (g < 0) "Blend" else "${if (g % 1.0 == 0.0) g.toInt().toString() else g.toString()} s", gap == g) { gap = g; job.clear() } }
                            }
                            if (gap < 0) Caption(t("Each clip fades into the next."))
                            FixRow("Same loudness", t("Quiet clips come up and loud ones down, so they match."), even) { even = it; job.clear() }
                            Text(t("Total") + " " + AudioMath.clock(total), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        } else {
                            Caption(t("Speed"))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(0.5f, 0.75f, 1.25f, 1.5f, 2f).forEach { r -> HChip("${if (r % 1f == 0f) r.toInt().toString() else r.toString()}×", rate == r) { rate = r; job.clear() } }
                            }
                            val secs = clips.sumOf { it.seconds }
                            Caption((if (rate > 1) t("Faster") else t("Slower")) + " — " + (if (clips.size == 1) t("new length") else t("all together")) + " " +
                                AudioMath.clock(secs / rate) + ". " + t("Voices keep their natural pitch."))
                            if (clips.size > 1) FixRow("Also join them into one file", t("One file instead of one for each."), alsoJoin) { alsoJoin = it; job.clear() }
                        }
                    }
                }
                job.error?.let { ErrorLine(it) }
                val readable = clips.count { it.readable }
                if (job.running) ProgressCard(job)
                else if (join) HPrimaryButton("Join into one", enabled = readable >= 2) { runJoin() }
                else HPrimaryButton(if (readable == 1) "Change speed" else t("Change speed of all") + " $readable", enabled = readable >= 1) { runSpeed() }
                if (join && readable < 2) Caption(t("Add at least two clips to join."))
            }
        }
    }
}
