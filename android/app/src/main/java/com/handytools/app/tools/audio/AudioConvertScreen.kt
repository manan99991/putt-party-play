package com.handytools.app.tools.audio

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n.t
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/** A peak meter that changes nothing: tells us afterwards if the result is silent (a screen recording made with the sound off). */
private class PeakWatch : AudioCore.Shaper {
    var peak = 0f
    override fun shape(x: FloatArray, n: Int, ch: Int, rate: Int, piece: Int, atSec: Double): FloatArray {
        for (i in 0 until n) { val a = abs(x[i]); if (a > peak) peak = a }
        return x
    }
}

/**
 * Audio Convert (the iPhone's AudioConvertView): one recording or a whole batch to M4A, WAV or OGG, picked by what it's
 * for. The size before and after is shown, the result plays before Save or Share, and a silent source is called out.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioConvertScreen() {
    val ctx = LocalContext.current
    val job = remember { AudioJobs.state("audioconvert") }
    var files by remember { mutableStateOf<List<Pair<Uri, String>>>(emptyList()) }
    var seconds by remember { mutableStateOf(0.0) }
    var srcBytes by remember { mutableStateOf(0L) }
    var srcIsMp3 by remember { mutableStateOf(false) }
    var format by remember { mutableStateOf(AudioMath.Format.M4A) }
    var purpose by remember { mutableStateOf<String?>(null) }
    val formats = remember { AudioMath.Format.values().filter { (it != AudioMath.Format.OGG || AudioCore.canOpus) && (it != AudioMath.Format.FLAC || AudioCore.canFlac) } }
    DisposableEffect(Unit) { onDispose { job.clear() } }
    LaunchedEffect(Unit) { AudioInbox.take("audioconvert")?.let { files = listOf(it); job.clear() } }
    LaunchedEffect(files) {
        val f = files.firstOrNull() ?: return@LaunchedEffect
        val facts = withContext(Dispatchers.IO) {
            Triple(files.sumOf { AudioCore.info(ctx, it.first)?.durationSec ?: 0.0 }, files.sumOf { AudioCore.sizeOf(ctx, it.first) },
                files.any { (it.first.path ?: "").endsWith(".mp3", true) })
        }
        seconds = facts.first; srcBytes = facts.second; srcIsMp3 = facts.third
        // A sensible default: converting an MP3? aim at M4A.
        if (srcIsMp3 || f.first.path?.endsWith(".mp3", true) == true) format = AudioMath.Format.M4A
    }

    fun run() {
        val list = files; val target = format
        job.clear()
        AudioJobs.start(ctx, "audioconvert", if (list.size == 1) t("Converting to") + " " + target.ext.uppercase() + "…" else t("Converting") + " ${list.size} " + t("files") + "…", "Audio Convert") { report, cancelled ->
            val made = ArrayList<File>(); var failed = 0; var silent = false
            for ((i, f) in list.withIndex()) {
                val watch = PeakWatch()
                val out = AudioCore.outFile(ctx, f.second, target.ext)
                try {
                    AudioCore.render(ctx, listOf(AudioCore.Piece(f.first)), out, target, shaper = watch, cancelled = cancelled) { p -> report((i + p) / list.size) }
                    made += out
                    if (watch.peak < 0.003f) silent = true
                } catch (e: AudioCore.Failure) { if (list.size == 1) throw e; failed++ }
            }
            if (made.isEmpty()) throw AudioCore.Failure(AudioCore.NO_AUDIO)
            val outBytes = made.sumOf { it.length() }
            val facts = ArrayList<String>()
            if (srcBytes > 0) {
                val change = (outBytes - srcBytes) * 100.0 / srcBytes
                facts += AudioMath.size(srcBytes) + " → " + AudioMath.size(outBytes) + " (" + (if (change < 0) "${(-change).toInt()}% " + t("smaller") else "${change.toInt()}% " + t("bigger")) + ")"
            }
            if (failed > 0) facts += "$failed " + t("couldn't be read")
            if (silent) facts += t("There's no sound in this recording — it was made with the sound off, so this file is silent.")
            AudioJobs.Result(made, target.mime, if (made.size == 1) "Converted — play it below, then save or share." else "${made.size} " + t("converted"), facts, used = list.map { AudioCore.Piece(it.first) })
        }
    }

    PowerToolPage("audioconvert", compactHeader = files.isNotEmpty() || job.result != null) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val res = job.result
            when {
                res != null -> ResultCard(res, "Convert another") { job.clear(); files = emptyList() }
                files.isEmpty() -> {
                    SoundPickCard("Choose a recording, song or video — or several — and change its format.",
                        note = "Works with M4A, MP3, WAV, OGG, FLAC and the sound from a video.", multiple = true) { files = it; job.clear() }
                    ExampleCard("Voice memo for email", "WAV · 10.1 MB", "M4A · 0.9 MB")
                }
                else -> {
                    FileRow(if (files.size == 1) files[0].second else "${files.size} " + t("files"),
                        listOfNotNull(seconds.takeIf { it > 0 }?.let { AudioMath.clock(it) }, srcBytes.takeIf { it > 0 }?.let { AudioMath.size(it) }).joinToString(" · ")) {
                        files = emptyList(); job.clear()
                    }
                    HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Caption(t("What's it for?"))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                AudioMath.purposes.filter { it.format in formats }.forEach { p ->
                                    HChip(p.label, purpose == p.label) { purpose = p.label; format = p.format; job.clear() }
                                }
                            }
                            AudioMath.purposes.firstOrNull { it.label == purpose }?.let { Caption(t(it.why)) }
                            Spacer(Modifier.height(4.dp))
                            Caption(t("Convert to"))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                formats.forEach { f -> HChip(f.title, format == f) { format = f; purpose = null; job.clear() } }
                            }
                            Caption(t(format.detail) + if (seconds > 0) " · " + t("about") + " " + AudioMath.size(AudioMath.estimatedBytes(format, seconds)) else "")
                            if (srcIsMp3) Caption(t("Android can read MP3 but can't create one — convert to M4A, which is smaller and plays everywhere."))
                        }
                    }
                    job.error?.let { ErrorLine(it) }
                    if (job.running) ProgressCard(job)
                    else HPrimaryButton(if (files.size == 1) "Convert" else t("Convert all to") + " " + format.ext.uppercase()) { run() }
                }
            }
        }
    }
}
