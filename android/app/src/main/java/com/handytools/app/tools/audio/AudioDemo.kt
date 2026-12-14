package com.handytools.app.tools.audio

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * CI screenshots of the audio tools with a recording loaded (debug builds only): a made-up voice memo — quiet start,
 * "syllables" with short and long pauses, a fan-like hiss, a quiet end — handed to the tool so its waveform, pauses and
 * options are on screen exactly as a person sees them after picking a file.
 */
object AudioDemo {
    fun sample(ctx: Context): Pair<Uri, String> {
        val f = File(ctx.cacheDir, "audio-in/demo-voice-memo.wav").apply { parentFile?.mkdirs() }
        if (!f.exists()) {
            val rate = 16_000
            val sink = AudioCore.WavSink(f, rate, 1)
            val rnd = java.util.Random(7)
            val parts = listOf(1.5 to false, 2.0 to true, 0.3 to false, 1.6 to true, 1.4 to false, 2.2 to true, 0.25 to false, 1.8 to true,
                1.1 to false, 2.4 to true, 0.3 to false, 1.5 to true, 1.6 to false, 2.0 to true, 2.0 to false)
            var t = 0
            for ((sec, voiced) in parts) {
                val n = (sec * rate).toInt()
                val x = FloatArray(n) { i ->
                    val hiss = (rnd.nextFloat() - 0.5f) * 0.006f
                    if (!voiced) hiss else {
                        val tt = (t + i).toDouble() / rate
                        val syll = sin(PI * ((i % 4000) / 4000.0)).toFloat()
                        val pitch = 140 + 20 * sin(2 * PI * 0.7 * tt)
                        val v = (0.6 * sin(2 * PI * pitch * tt) + 0.3 * sin(4 * PI * pitch * tt) + 0.15 * sin(6 * PI * pitch * tt)).toFloat()
                        0.05f * syll * v + hiss
                    }
                }
                sink.write(x, n); t += n
            }
            sink.finish()
        }
        return Uri.fromFile(f) to "Voice memo"
    }

    val tools = listOf("audioedit", "ringtone", "audioclean", "audiomix", "soundboard", "audiocompress", "audioconvert")

    /** The tool's page with the sample already picked. */
    @Composable
    fun Screen(tool: String) {
        val ctx = LocalContext.current
        var ready by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { AudioInbox.give(tool, withContext(Dispatchers.IO) { sample(ctx) }); ready = true }
        if (!ready) return
        when (tool) {
            "audioedit" -> AudioEditScreen(); "ringtone" -> RingtoneScreen(); "audioclean" -> AudioCleanScreen()
            "audiomix" -> AudioMixScreen(); "soundboard" -> SoundboardScreen(); "audiocompress" -> AudioCompressScreen()
            "audioconvert" -> AudioConvertScreen()
        }
    }
}

/**
 * Debug-only self-test the CI screenshot shows: every audio engine run for real on the sample on the emulator — each
 * result read back (its length and that it isn't silent). A ✗ in the screenshot is a broken engine, not a layout issue.
 */
@Composable
fun AudioSelfTest() {
    val ctx = LocalContext.current
    val lines = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateListOf<String>() }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) {
            val src = AudioDemo.sample(ctx).first
            val inDur = AudioCore.info(ctx, src)?.durationSec ?: 0.0
            fun check(name: String, f: File, want: Double, tol: Double = 0.6) {
                val i = AudioCore.info(ctx, Uri.fromFile(f))
                var peak = 0f
                AudioCore.decode(ctx, AudioCore.Piece(Uri.fromFile(f)), onFormat = { _, _ -> }) { x, n, _ -> for (k in 0 until n) peak = maxOf(peak, kotlin.math.abs(x[k])); true }
                val d = i?.durationSec ?: 0.0
                val ok = i != null && kotlin.math.abs(d - want) <= tol && peak > 0.005f
                lines += (if (ok) "✓ " else "✗ ") + name + " · " + AudioMath.clock(d) + " (want " + AudioMath.clock(want) + ") · " + AudioMath.size(f.length()) + " · peak " + "%.2f".format(peak)
            }
            fun step(name: String, block: () -> Unit) {
                try { block() } catch (e: Throwable) { lines += "✗ $name · " + ((e as? AudioCore.Failure)?.userMessage ?: e.javaClass.simpleName + " " + e.message) }
            }
            lines += "Sample " + AudioMath.clock(inDur)
            for (fmt in AudioMath.Format.values()) step("Convert ${fmt.ext}") {
                if (fmt == AudioMath.Format.OGG && !AudioCore.canOpus) { lines += "– OGG not on this phone"; return@step }
                val o = AudioCore.outFile(ctx, "selftest", fmt.ext); AudioCore.render(ctx, listOf(AudioCore.Piece(src)), o, fmt); check("Convert ${fmt.ext}", o, inDur)
            }
            step("Compress smallest") {
                val l = AudioMath.Level.SMALLEST; val o = AudioCore.outFile(ctx, "selftest", "m4a")
                AudioCore.render(ctx, listOf(AudioCore.Piece(src)), o, AudioMath.Format.M4A, bitRate = l.bitRate, channels = l.channels, rate = l.sampleRate); check("Compress smallest", o, inDur)
            }
            val a = AudioCore.analyze(ctx, src)
            lines += if (a == null) "✗ Analyze" else "✓ Analyze · pauses ${a.pauses(0.0, a.duration).size} · span " + AudioMath.clock(a.soundSpan().first) + "–" + AudioMath.clock(a.soundSpan().second)
            if (a != null) step("Trim & Fade") {
                val (s, e) = a.soundSpan(); val keep = AudioMath.keepRanges(s, e, a.pauses(s, e)); val lens = keep.map { it.endInclusive - it.start }
                val o = AudioCore.outFile(ctx, "selftest", "m4a")
                AudioCore.render(ctx, keep.map { AudioCore.Piece(src, it.start, it.endInclusive) }, o, AudioMath.Format.M4A, shaper = EditShaper(lens.sum(), 0.4, 1.2, a.boost(s, e), lens, 0.012))
                check("Trim & Fade (${keep.size} parts)", o, lens.sum())
            }
            step("Ringtone") {
                val o = AudioCore.outFile(ctx, "selftest", "m4a")
                AudioCore.render(ctx, listOf(AudioCore.Piece(src, 2.0, 12.0)), o, AudioMath.Format.M4A, shaper = EditShaper(10.0, 0.6, 2.0)); check("Ringtone 10 s", o, 10.0)
            }
            step("Cleanup") {
                val p = cleanPlan(ctx, src) { }!!; val o = AudioCore.outFile(ctx, "selftest", "m4a")
                AudioCore.render(ctx, listOf(AudioCore.Piece(src)), o, AudioMath.Format.M4A, shaper = CleanShaper(p, true, true, true, 0.6)); check("Cleanup", o, inDur)
            }
            step("Speed 1.5x") { val o = AudioCore.outFile(ctx, "selftest", "m4a"); AudioCore.render(ctx, listOf(AudioCore.Piece(src)), o, AudioMath.Format.M4A, shaper = SpeedShaper(1.5f)); check("Speed 1.5x", o, inDur / 1.5, 1.0) }
            step("Join") { val o = AudioCore.outFile(ctx, "selftest", "m4a"); AudioCore.render(ctx, listOf(AudioCore.Piece(src), AudioCore.Piece(src)), o, AudioMath.Format.M4A, gapSec = 1.0); check("Join 2 + 1 s", o, inDur * 2 + 1, 1.0) }
            step("Voice robot") { val o = AudioCore.outFile(ctx, "selftest", "m4a"); VoiceRender.render(ctx, src, "robot", o, { false }) { }; check("Voice robot", o, inDur, 1.0) }
            step("Tags") {
                val m4a = AudioCore.outFile(ctx, "selftest", "m4a"); AudioCore.render(ctx, listOf(AudioCore.Piece(src)), m4a, AudioMath.Format.M4A)
                val tagged = AudioTagWriter.retagMp4(m4a.readBytes(), AudioTagWriter.Tags("Self test", "Tenzy", "Tests"))
                val o = AudioCore.outFile(ctx, "selftest-tagged", "m4a"); tagged?.let { o.writeBytes(it) }
                val mmr = android.media.MediaMetadataRetriever(); mmr.setDataSource(o.absolutePath)
                val title = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE); mmr.release()
                lines += (if (title == "Self test") "✓ " else "✗ ") + "Tags read back: $title"
                check("Tagged file plays", o, inDur)
            }
            lines += "Done"
        }
    }
    androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF070620)).statusBarsPadding().padding(16.dp)) {
        lines.forEach { androidx.compose.material3.Text(it, color = androidx.compose.ui.graphics.Color.White, fontSize = 13.sp) }
    }
}

/** Debug-only: a tool's finished page (its result card) with a real result made from the sample, for the CI screenshot. */
@Composable
fun AudioDoneDemo(tool: String) {
    val ctx = LocalContext.current
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val r = withContext(Dispatchers.Default) {
            val src = AudioDemo.sample(ctx).first
            when (tool) {
                "meetingnotes" -> {
                    val text = "Okay. Hi everyone. The main thing today is the kitchen installation for the Harris project. " +
                        "The cabinets arrived on Tuesday but two of the doors are scratched, so the supplier needs to replace them. " +
                        "Sam will call the supplier about the scratched doors by Friday. We agreed to push the countertop install to next week. " +
                        "Priya, can you send the updated schedule to the client? I'll update the budget sheet with the new countertop price tomorrow. Thanks everyone, bye."
                    val d = MeetingDigest.builtIn(text); val (sub, body) = MeetingDigest.email(d, MeetingDigest.people(d), "our meeting")
                    AudioJobs.Result(emptyList(), "text/plain", d.headline, extra = MeetingOut("Team call", text, d, sub, body))
                }
                "ringtone" -> {
                    val o = AudioCore.outFile(ctx, "Voice memo", "m4a")
                    AudioCore.render(ctx, listOf(AudioCore.Piece(src, 2.0, 12.0)), o, AudioMath.Format.M4A, shaper = EditShaper(10.0, 0.6, 2.0))
                    AudioJobs.Result(listOf(o), "audio/mp4", "Ringtone ready — play it, then add it to your phone.", listOf("0:02 – 0:12", "Ringtone"), extra = Tones.Kind.RINGTONE)
                }
                else -> {
                    val o = AudioCore.outFile(ctx, "Voice memo", "m4a")
                    AudioCore.render(ctx, listOf(AudioCore.Piece(src)), o, AudioMath.Format.M4A)
                    AudioJobs.Result(listOf(o), "audio/mp4", "Converted — play it below, then save or share.", listOf("702 KB → " + AudioMath.size(o.length())))
                }
            }
        }
        AudioJobs.state(tool).result = r
        ready = true
    }
    if (!ready) return
    when (tool) { "meetingnotes" -> MeetingNotesScreen(); "ringtone" -> RingtoneScreen(); else -> AudioConvertScreen() }
}
