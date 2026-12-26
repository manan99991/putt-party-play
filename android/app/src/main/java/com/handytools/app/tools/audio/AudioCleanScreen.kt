package com.handytools.app.tools.audio

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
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
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt

/** What a quick listen found: what the steady background sounds like (null: there is none), the speech level gain, and mains hum if there is any. */
data class CleanPlan(val noise: NoiseMeter.Noise?, val boost: Float, val hum: Double?, val duration: Double)

/** The whole cleanup as audio streams through: rumble and hum out, steady noise taken out from under the sound, level set, peaks kept soft. */
class CleanShaper(private val plan: CleanPlan, private val highPass: Boolean, private val reduceNoise: Boolean,
                  private val normalize: Boolean, private val strength: Double) : AudioCore.Shaper {
    private var filters: List<List<AudioMath.Biquad>>? = null
    private var reducer: NoiseReducer? = null
    private var asked = false
    override fun shape(x: FloatArray, n: Int, ch: Int, rate: Int, piece: Int, atSec: Double): FloatArray {
        val fs = filters ?: List(ch) {
            val list = ArrayList<AudioMath.Biquad>()
            if (highPass) {
                list += AudioMath.Biquad("highpass", 90.0, rate.toDouble())
                plan.hum?.let { h -> for (k in 2..4) list += AudioMath.Biquad("notch", h * k, rate.toDouble(), q = 12.0) }
            }
            list
        }.also { filters = it }
        if (!asked) { asked = true; if (reduceNoise) reducer = NoiseReducer.of(rate, ch, plan.noise, strength) }
        val fr = n / ch
        for (f in 0 until fr) {
            for (c in 0 until ch) {
                val i = f * ch + c
                var v = x[i]
                for (b in fs[c]) v = b.run(v)
                x[i] = v
            }
        }
        val r = reducer ?: return level(x, n)
        return r.push(x, n).let { level(it, it.size) }
    }
    override fun flush(ch: Int, rate: Int): FloatArray = reducer?.finish()?.let { level(it, it.size) } ?: FloatArray(0)
    private fun level(x: FloatArray, n: Int): FloatArray {
        val gain = if (normalize) plan.boost else 1f
        for (i in 0 until n) x[i] = AudioMath.softLimit(x[i] * gain)
        return x
    }
}

/** One quick pass: the steady background learnt after the rumble is gone, the speech level, and hum at 50 or 60 Hz. */
fun cleanPlan(ctx: Context, uri: Uri, progress: (Float) -> Unit): CleanPlan? {
    val inf = AudioCore.info(ctx, uri) ?: return null
    var hp: AudioMath.Biquad? = null
    var env: AudioMath.EnvelopeBuilder? = null
    var ch = 1
    var last = 0.0
    // The noise is learnt the way the sound is written later: one or two channels, rumble out.
    var meter: NoiseMeter? = null; var conv: AudioMath.Converter? = null; var low: List<AudioMath.Biquad> = emptyList()
    val ok = AudioCore.decode(ctx, AudioCore.Piece(uri), onFormat = { r, c -> val k = c.coerceIn(1, 2); meter = NoiseMeter(r, k); conv = AudioMath.Converter(r, c, r, k)
        low = List(k) { AudioMath.Biquad("highpass", 90.0, r.toDouble()) }; hp = AudioMath.Biquad("highpass", 90.0, r.toDouble()); env = AudioMath.EnvelopeBuilder(r); ch = c }) { x, n, at ->
        val h = hp!!; val e = env!!
        var i = 0
        while (i + ch <= n) { var s = 0f; for (c in 0 until ch) s += x[i + c]; e.add(h.run(s / ch)); i += ch }
        val y = conv!!.push(x, n); val k = low.size
        for (j in y.indices) y[j] = low[j % k].run(y[j])
        meter!!.push(y)
        if (inf.durationSec > 0 && at - last > 2) { last = at; progress((at / inf.durationSec * 0.9).toFloat().coerceIn(0f, 0.9f)) }
        true
    }
    if (!ok || env == null) return null
    val a = env!!.build(inf.durationSec)
    val hum = AudioCore.monoAt(ctx, AudioCore.Piece(uri, 0.0, 20.0), 8000, 20.0)?.let { AudioMath.humHz(it, 8000.0) }
    progress(1f)
    return CleanPlan(meter?.noise, a.boost(0.0, a.duration), hum, a.duration)
}

/**
 * Audio Cleanup (the iPhone's AudioCleanView): push down steady hiss between words, cut rumble and mains hum, and bring
 * a quiet recording up to an even level — honest DSP on the phone, not a studio denoiser. Before and after to compare.
 */
@Composable
fun AudioCleanScreen() {
    val ctx = LocalContext.current
    val job = remember { AudioJobs.state("audioclean") }
    val player = rememberPlayer()
    var file by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    var plan by remember { mutableStateOf<CleanPlan?>(null) }
    var reading by remember { mutableFloatStateOf(0f) }
    var readError by remember { mutableStateOf<String?>(null) }
    var reduce by remember { mutableStateOf(true) }
    var strength by remember { mutableFloatStateOf(0.6f) }
    var highPass by remember { mutableStateOf(true) }
    var normalize by remember { mutableStateOf(true) }
    var format by remember { mutableStateOf(AudioMath.Format.M4A) }
    DisposableEffect(Unit) { onDispose { job.clear() } }
    LaunchedEffect(Unit) { AudioInbox.take("audioclean")?.let { file = it; job.clear() } }

    LaunchedEffect(file) {
        val f = file ?: return@LaunchedEffect
        plan = null; readError = null; reading = 0f
        val p = withContext(Dispatchers.Default) { cleanPlan(ctx, f.first) { reading = it } }
        if (p == null) readError = AudioCore.NO_AUDIO else plan = p
    }

    fun run() {
        val f = file ?: return
        val p = plan ?: return
        player.stop()
        val fmt = format
        val shaperArgs = listOf(highPass, reduce, normalize)
        val st = strength.toDouble()
        job.clear()
        AudioJobs.start(ctx, "audioclean", t("Cleaning up…"), "Audio Cleanup") { report, cancelled ->
            val out = AudioCore.outFile(ctx, f.second + " (clean)", fmt.ext)
            AudioCore.render(ctx, listOf(AudioCore.Piece(f.first)), out, fmt,
                shaper = CleanShaper(p, shaperArgs[0], shaperArgs[1], shaperArgs[2], st), cancelled = cancelled, progress = report)
            val facts = ArrayList<String>()
            if (shaperArgs[1]) facts += t(if (NoiseReducer.worth(p.noise, st)) "Background noise down" else "No steady noise found to take out")
            if (shaperArgs[0]) facts += if (p.hum != null) t("Rumble and") + " ${p.hum.toInt()} Hz " + t("hum cut") else t("Rumble cut")
            if (shaperArgs[2]) { val db = 20 * log10(p.boost.toDouble()); if (abs(db) >= 1) facts += "%+d dB".format(db.roundToInt()) }
            AudioJobs.Result(listOf(out), fmt.mime, "Cleaned up — play it below, then save or share.", facts, extra = f.first, used = listOf(AudioCore.Piece(f.first)))
        }
    }

    PowerToolPage("audioclean", compactHeader = file != null || job.result != null) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val res = job.result
            val cur = file
            when {
                res != null -> ResultCard(res, "Clean again", extra = {
                    (res.extra as? Uri)?.let { src -> HSecondaryButton(if (player.playing) "Stop" else "Hear the original") { if (player.playing) player.stop() else player.play(src) } }
                }) { player.stop(); job.clear() }
                cur == null -> {
                    SoundPickCard("Pick a recording or clip and Tenzy will cut the background noise, drop the rumble and hum, and bring the volume up to an even level.",
                        note = "Best on a voice memo or a clip that is too quiet.") { file = it.first(); job.clear() }
                    ExampleCard("Voice memo with a fan on", "Hiss · too quiet", "Clear · even level")
                }
                else -> {
                    FileRow(cur.second, plan?.let { AudioMath.clock(it.duration) } ?: "") { player.stop(); file = null; job.clear() }
                    readError?.let { ErrorLine(it) }
                    if (plan == null && readError == null) HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Caption(t("Reading the clip…"))
                            com.handytools.app.ui.ThinBar(progress = { reading }, Modifier.fillMaxWidth(), color = HandyColors.Accent)
                        }
                    }
                    val p = plan
                    if (p != null) {
                        HCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                FixRow("Reduce background noise", t("Takes a steady hiss or hum out from under the voice too."), reduce) { reduce = it; job.clear() }
                                if (reduce) ValueSlider("Strength", t(if (strength < 0.45f) "Gentle" else if (strength < 0.75f) "Medium" else "Strong"), strength, 0.2f..1f) { strength = it; job.clear() }
                                if (reduce) Caption(t("Gentle keeps it natural; strong cuts more but can sound clipped."))
                                HorizontalDivider(color = Handy.palette.border)
                                FixRow("Cut rumble & hum", t("Removes low handling noise and mains hum.") + (p.hum?.let { " " + t("Hum found at") + " ${it.toInt()} Hz." } ?: ""), highPass) { highPass = it; job.clear() }
                                HorizontalDivider(color = Handy.palette.border)
                                val db = 20 * log10(p.boost.toDouble())
                                FixRow("Even out the volume", t("Brings a too-quiet clip up to a consistent level.") + if (abs(db) >= 1) " (%+d dB)".format(db.roundToInt()) else "", normalize) { normalize = it; job.clear() }
                                HorizontalDivider(color = Handy.palette.border)
                                Caption(t("Save as"))
                                com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(AudioMath.Format.M4A, AudioMath.Format.WAV).forEach { f -> HChip(f.title, format == f) { format = f; job.clear() } }
                                }
                            }
                        }
                        HSecondaryButton(if (player.playing) "Stop" else "Hear the original") { if (player.playing) player.stop() else player.play(cur.first) }
                        job.error?.let { ErrorLine(it) }
                        if (job.running) ProgressCard(job)
                        else HPrimaryButton("Clean it up", enabled = reduce || highPass || normalize) { run() }
                    }
                }
            }
        }
    }
}
