package com.handytools.app.tools.audio

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n.t
import com.handytools.app.tools.studio.Voices
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.Look
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.isAurora
import java.io.File
import kotlin.math.min

/** Each voice's picture and line, the same as the iPhone's (ChainText.voiceLooks). */
val VOICE_LOOKS = mapOf(
    "chipmunk" to ("🐿️" to "Tiny, quick and squeaky"), "helium" to ("🎈" to "Like you breathed in a balloon"),
    "deep" to ("🐻" to "Low and calm, like a bear"), "giant" to ("🗿" to "Huge, slow and booming"),
    "robot" to ("🤖" to "Metal, buzzing, beep-boop"), "alien" to ("👽" to "Warbly, from another planet"),
    "monster" to ("👹" to "Growly and scary"), "walkie" to ("📻" to "Crackly radio, over and out"),
    "cave" to ("🦇" to "Echoing in a giant cave"), "ghost" to ("👻" to "Floaty, spooky and far away"),
    "baby" to ("👶" to "Little and wobbly, goo-goo"), "oldman" to ("👴" to "Shaky and creaky, back in my day"),
    "underwater" to ("🐠" to "Glub glub — talking from the bottom of the sea"), "megaphone" to ("📣" to "Loud, tinny, coach on the field"),
    "villain" to ("🦹" to "Dark, low and menacing"), "autotune" to ("🎤" to "Snaps to the notes, like a pop song"),
    "announcer" to ("🏟️" to "Booming from the stands"), "radio" to ("🕰️" to "Crackly old wireless, 1940s"),
    "whisper" to ("🤫" to "A breathy secret, no voice at all"),
)

object VoiceRender {
    const val RATE = 24_000
    const val WINDOW = 600.0
    private const val CHUNK = 45.0
    private const val OVERLAP = 0.3

    /**
     * [src] in voice [id] as an .m4a: read as mono, changed in 45-second parts that overlap and cross-fade (so a long
     * recording never needs all its copies in memory at once), then written. All of it: more than ten minutes is read five minutes at a time.
     */
    fun render(ctx: Context, src: Uri, id: String, out: File, cancelled: () -> Boolean, progress: (Float) -> Unit): File {
        val long = AudioCore.info(ctx, src)?.durationSec ?: 0.0; val part = if (long > WINDOW) WINDOW / 2 else WINDOW
        fun window(from: Double): FloatArray? = AudioCore.monoAt(ctx, AudioCore.Piece(src, from, if (long > WINDOW) from + part else 0.0), RATE, if (long > WINDOW) part + 1 else 36_000.0, cancelled) { }
        var x = window(0.0) ?: throw AudioCore.Failure(AudioCore.NO_AUDIO); var next = part; var ahead = if (next < long) window(next) else null; var before = 0L
        if (ahead == null && long - next > 2) throw AudioCore.Failure(AudioCore.CANT_READ)
        progress(0.08f)
        val sink = AudioCore.CodecSink(out, RATE, 1, AudioMath.safeAacRate(96_000, RATE, 1))
        try {
            val chunk = (CHUNK * RATE).toInt(); val ov = (OVERLAP * RATE).toInt()
            var tail: FloatArray? = null     // the end of the last part, to cross-fade into this one
            var at = 0
            while (at < x.size) {
                if (cancelled()) throw AudioCore.Failure("Stopped.")
                val from = maxOf(0, at - ov); val to = min(x.size, at + chunk)
                val y = Voices.render(id, x.copyOfRange(from, to), RATE.toDouble())
                // Some voices speak faster or slower, so the part comes back longer or shorter: scale the overlap with it.
                val ratio = y.size.toDouble() / (to - from).coerceAtLeast(1)
                val lead = ((at - from) * ratio).toInt()
                if (tail != null && lead > 0) {
                    val n = minOf(lead, tail.size, y.size)
                    for (i in 0 until n) { val w = i.toFloat() / n; y[i] = tail[i] * (1 - w) + y[i] * w }
                }
                val last = to >= x.size && ahead == null
                val keepEnd = if (last) y.size else y.size - min((ov * ratio).toInt(), y.size)
                sink.write(y, keepEnd)
                tail = if (last) null else y.copyOfRange(keepEnd, y.size)
                if (last) break
                at = to
                progress((0.08 + 0.9 * (before + at) / maxOf(before + x.size.toDouble(), long * RATE)).toFloat())
                if (at >= x.size) { // the next stretch, with the end of this one in front for the cross-fade
                    val end = x.copyOfRange(maxOf(0, x.size - ov), x.size); before += x.size - end.size; x = end + ahead!!; at = end.size; next += part; ahead = if (next < long) window(next) else null; if (ahead == null && long - next > 2) throw AudioCore.Failure(AudioCore.CANT_READ) }
            }
            if (!sink.finish()) throw AudioCore.Failure(AudioCore.CANT_WRITE)
            progress(1f)
            return out
        } catch (e: AudioCore.Failure) { sink.abort(); throw e } catch (e: Exception) { sink.abort(); throw AudioCore.Failure("Couldn't change that recording. Try another clip.") }
    }
}

/**
 * Change a Voice (the iPhone's Soundboard): record or pick a voice, tap one of nineteen voices — chipmunk, robot,
 * giant, alien, ghost and more — and hear it changed. Pitch moves without changing the pace, so the words stay clear.
 * Tap another voice to try it on the same clip. Never voice cloning or a real person's voice.
 */
@Composable
fun SoundboardScreen() {
    val ctx = LocalContext.current
    val job = remember { AudioJobs.state("soundboard") }
    var file by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    var selected by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) { onDispose { job.clear() } }
    androidx.compose.runtime.LaunchedEffect(Unit) { AudioInbox.take("soundboard")?.let { file = it; job.clear() } }

    fun choose(id: String) {
        val f = file ?: return
        if (job.running) return
        selected = id
        job.clear()
        val name = Voices.all.firstOrNull { it.id == id }?.name ?: id
        AudioJobs.start(ctx, "soundboard", t("Changing the voice…"), "Change a Voice") { report, cancelled ->
            val out = AudioCore.outFile(ctx, f.second + " (" + name + ")", "m4a")
            VoiceRender.render(ctx, f.first, id, out, cancelled, report)
            AudioJobs.Result(listOf(out), "audio/mp4", "Your new voice is ready — play it, then save or share.", listOf(t(name)), used = listOf(AudioCore.Piece(f.first)))
        }
    }

    PowerToolPage("soundboard", compactHeader = file != null) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val cur = file
            if (cur == null) {
                SoundPickCard("Record yourself or choose a recording or a video, then tap a voice to transform it.",
                    note = "Up to ten minutes. Changed on your phone; nothing is uploaded.") { file = it.first(); selected = null; job.clear() }
                // What it can do, before first use: every voice's face in one small card.
                com.handytools.app.ui.HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(t("19 voices to try"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(Voices.all.joinToString("  ") { VOICE_LOOKS[it.id]?.first ?: "🎙️" }, fontSize = 22.sp, lineHeight = 32.sp)
                        Caption(t("Chipmunk, robot, giant, alien, ghost, old radio and more."))
                    }
                }
                return@Column
            }
            FileRow(cur.second, "") { file = null; selected = null; job.clear() }
            val res = job.result
            if (res != null) ResultCard(res, "Tap another voice below to try it") { job.clear() }
            job.error?.let { ErrorLine(it) }
            if (job.running) ProgressCard(job)
            if (res == null && !job.running) Caption(t("Tap a voice to hear your clip in it."))
            VoiceGrid(selected, enabled = !job.running) { choose(it) }
        }
    }
}

/** Short names for the voice tiles, so every name fits one line four across. */
private val SHORT = mapOf("walkie" to "Walkie", "cave" to "Cave", "autotune" to "Auto-tune", "announcer" to "Announcer", "radio" to "Radio")

/** All nineteen voices on the page at once, four across — no sideways scrolling, and it fits one screen. */
@Composable
private fun VoiceGrid(selected: String?, enabled: Boolean, onPick: (String) -> Unit) {
    val rows = Voices.all.chunked(4)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { v ->
                    val on = v.id == selected
                    val look = VOICE_LOOKS[v.id]
                    Column(Modifier.weight(1f).height(70.dp)
                        .background(if (on) HandyColors.Accent.copy(alpha = 0.18f) else if (isAurora()) Look.GlassFill.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                        .border(if (on) 2.dp else 1.dp, if (on) HandyColors.Accent else Handy.palette.border, RoundedCornerShape(16.dp))
                        .clickable(enabled = enabled) { onPick(v.id) }
                        .semantics { contentDescription = t(v.name) + ". " + t(look?.second ?: "") }
                        .padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text(look?.first ?: "🎙️", fontSize = 22.sp)
                        Spacer(Modifier.height(2.dp))
                        Text(t(SHORT[v.id] ?: v.name), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        selected?.let { s -> VOICE_LOOKS[s]?.let { Caption(it.first + "  " + t(it.second)) } }
    }
}
