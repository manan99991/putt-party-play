package com.handytools.app.tools.power

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.Share
import com.handytools.app.ui.ChipRow
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.PreviewBox
import com.handytools.app.ui.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.handytools.app.tools.health.HealthTools
import java.io.File
import java.io.FileOutputStream

private val TYPES = listOf("Red (protan)", "Green (deutan)", "Blue (tritan)")
private val MODES = listOfNotNull("See clearer", "Simulate", "Sample a colour", if (HealthTools.ON) "Which type?" else null)

/**
 * Color Vision — the twin of the iPhone's tool, in four jobs: See clearer (daltonise a photo so confusable
 * colours tell apart), Simulate (see how a colour-blind eye sees a photo), Sample a colour (tap a photo to name
 * the colour and check if two match), and Which type? (a quick colour-pair check that suggests red/green/blue
 * weakness — a helper, not a diagnosis). All on-device maths; nothing is uploaded.
 */
@Composable
fun ColorVisionToolScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableIntStateOf(0) }
    var src by remember { mutableStateOf<Bitmap?>(null) }
    var corrected by remember { mutableStateOf<Bitmap?>(null) }
    var simulated by remember { mutableStateOf<Bitmap?>(null) }
    var type by remember { mutableIntStateOf(1) }
    var working by remember { mutableStateOf(false) }
    var showOriginal by remember { mutableStateOf(false) }
    var samples by remember { mutableStateOf<List<Int>>(emptyList()) }

    var live by remember { mutableStateOf(false) }

    // Which type? check state.
    var rounds by remember { mutableStateOf<List<ColorTools.Round>>(emptyList()) }
    var roundIdx by remember { mutableIntStateOf(0) }
    var missed by remember { mutableStateOf<List<ColorTools.Deficiency>>(emptyList()) }
    var checkLine by remember { mutableStateOf<String?>(null) }
    var checkType by remember { mutableStateOf<ColorTools.Deficiency?>(null) }

    fun recomputeCorrected() {
        val s = src ?: return
        working = true
        scope.launch { val out = withContext(Dispatchers.IO) { ColorVisionEngine.daltonize(s, type) }; corrected = out; working = false }
    }
    fun recomputeSimulated() {
        val s = src ?: return
        working = true
        scope.launch { val out = withContext(Dispatchers.IO) { ColorVisionEngine.simulate(s, type) }; simulated = out; working = false }
    }

    val picker = com.handytools.app.tools.rememberLinePhotos(busy = { working }) { uri: Uri? ->
        if (uri == null) return@rememberLinePhotos
        working = true; corrected = null; simulated = null; samples = emptyList(); showOriginal = false
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { SafeBitmap.decode(ctx, uri, 1200) }
            src = bmp
            if (bmp == null) { working = false; return@launch }
            corrected = withContext(Dispatchers.IO) { ColorVisionEngine.daltonize(bmp, type) }
            simulated = withContext(Dispatchers.IO) { ColorVisionEngine.simulate(bmp, type) }
            working = false
        }
    }

    fun save(bmp: Bitmap?) {
        bmp ?: return
        scope.launch {
            val f = withContext(Dispatchers.IO) {
                try { val file = File(ctx.cacheDir, "Tenzy-colorvision-${System.currentTimeMillis()}.png"); FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }; file }
                catch (_: Throwable) { null }
            }
            if (f != null) Share.file(ctx, f, "image/png")
        }
    }

    fun startCheck() { rounds = ColorTools.rounds(); roundIdx = 0; missed = emptyList(); checkLine = null; checkType = null }
    fun pickTile(i: Int) {
        val r = rounds.getOrNull(roundIdx) ?: return
        if (i != r.oddIndex) missed = missed + r.deficiency
        if (roundIdx + 1 < rounds.size) roundIdx++ else { val res = ColorTools.result(missed); checkType = res.first; checkLine = res.second }
    }

    PowerToolPage("colorvision") {
        ChipRow { MODES.forEachIndexed { i, m -> HChip(I18n.t(m), mode == i) { mode = i } } }
        Spacer(Modifier.height(12.dp))
        if (mode < 2 && !live) { HSecondaryButton("See through the camera", Modifier.fillMaxWidth().testTag("cv-camera")) { live = true }; Spacer(Modifier.height(10.dp)) }

        if (live && mode < 2) {
            ColorVisionLive(type, simulate = mode == 1) { live = false }
            Spacer(Modifier.height(10.dp)); SectionLabel(I18n.t(if (HealthTools.ON) "Colour-blindness type" else "Colours that look alike"))
            ChipRow { TYPES.forEachIndexed { i, t -> HChip(I18n.t(t), type == i) { type = i; recomputeCorrected(); recomputeSimulated() } } }
        } else when (mode) {
            0 -> PhotoJob(ctx, src, if (showOriginal) src else (corrected ?: src), working,
                pick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Spacer(Modifier.height(6.dp)); Text(I18n.t(if (showOriginal) "Showing: original" else "Showing: corrected"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                Spacer(Modifier.height(10.dp)); SectionLabel(I18n.t(if (HealthTools.ON) "Colour-blindness type" else "Colours that look alike"))
                ChipRow { TYPES.forEachIndexed { i, t -> HChip(I18n.t(t), type == i) { type = i; recomputeCorrected(); recomputeSimulated() } } }
                Spacer(Modifier.height(10.dp))
                HSecondaryButton(I18n.t(if (showOriginal) "Show corrected" else "Compare with original"), Modifier.fillMaxWidth()) { showOriginal = !showOriginal }
                if (corrected != null) { Spacer(Modifier.height(8.dp)); HPrimaryButton(I18n.t("Save & share corrected"), Modifier.fillMaxWidth()) { save(corrected) } }
            }
            1 -> PhotoJob(ctx, src, simulated ?: src, working,
                pick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Spacer(Modifier.height(6.dp)); Text("${I18n.t("How")} ${I18n.t(TYPES[type])} ${I18n.t("sees it")}", style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                Spacer(Modifier.height(10.dp)); SectionLabel(I18n.t(if (HealthTools.ON) "Colour-blindness type" else "Colours that look alike"))
                ChipRow { TYPES.forEachIndexed { i, t -> HChip(I18n.t(t), type == i) { type = i; recomputeSimulated() } } }
                if (simulated != null) { Spacer(Modifier.height(8.dp)); HPrimaryButton(I18n.t("Save & share"), Modifier.fillMaxWidth()) { save(simulated) } }
            }
            2 -> SampleJob(src, samples, working,
                pick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onSample = { c -> samples = (samples + c).takeLast(2) },
                clear = { samples = emptyList() })
            else -> if (HealthTools.ON) CheckJob(rounds, roundIdx, checkLine, checkType,
                start = { startCheck() }, pick = { pickTile(it) },
                useType = { d -> type = d.ordinal; mode = 0; if (src != null) recomputeCorrected() })
        }

        NoteText(I18n.t(if (HealthTools.ON) "All on your phone. Daltonisation and the simulation help you tell colours apart or see how others see them; the check is a helper, not a medical test." else "All on your phone. It shifts colours that look alike so you can tell them apart, or shows a photo the way others see it."))
    }
}

/** Shared photo preview + picker for See clearer / Simulate; [extra] is the per-mode controls below. */
@Composable
private fun PhotoJob(
    ctx: android.content.Context, src: Bitmap?, shown: Bitmap?, working: Boolean,
    pick: () -> Unit, extra: @Composable () -> Unit,
) {
    PreviewBox(minHeight = 220.dp) {
        if (shown != null) Image(shown.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit)
        else Text(I18n.t(if (working) "Working…" else "Pick a photo to begin."), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary, modifier = Modifier.padding(horizontal = 20.dp))
    }
    Spacer(Modifier.height(12.dp))
    if (src == null) HPrimaryButton(I18n.t("Choose a photo"), Modifier.fillMaxWidth().testTag("cv-pick"), enabled = !working) { pick() }
    else HSecondaryButton(I18n.t("Choose a different photo"), Modifier.fillMaxWidth().testTag("cv-pick"), enabled = !working) { pick() }
    if (src != null) extra()
}

@Composable
private fun SampleJob(src: Bitmap?, samples: List<Int>, working: Boolean, pick: () -> Unit, onSample: (Int) -> Unit, clear: () -> Unit) {
    var boxPx by remember { mutableStateOf(IntSize.Zero) }
    PreviewBox(minHeight = 220.dp) {
        if (src != null) Image(
            src.asImageBitmap(), null,
            Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(12.dp))
                .onSizeChanged { boxPx = it }
                .pointerInput(src) {
                    detectTapGestures { off ->
                        if (boxPx.width > 0 && boxPx.height > 0) {
                            val x = (off.x / boxPx.width * src.width).toInt().coerceIn(0, src.width - 1)
                            val y = (off.y / boxPx.height * src.height).toInt().coerceIn(0, src.height - 1)
                            onSample(src.getPixel(x, y))
                        }
                    }
                }.testTag("cv-photo"),
            contentScale = ContentScale.FillWidth
        ) else Text(I18n.t(if (working) "Working…" else "Pick a photo, then tap it to name a colour."), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary, modifier = Modifier.padding(horizontal = 20.dp))
    }
    Spacer(Modifier.height(12.dp))
    if (src == null) HPrimaryButton(I18n.t("Choose a photo"), Modifier.fillMaxWidth(), enabled = !working) { pick() }
    else HSecondaryButton(I18n.t("Choose a different photo"), Modifier.fillMaxWidth(), enabled = !working) { pick() }
    if (src != null) {
        Spacer(Modifier.height(10.dp))
        Text(I18n.t("Tap the photo to pick a colour. Tap a second spot to compare two."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        for (c in samples) {
            val r = ((c shr 16) and 0xFF) / 255f; val g = ((c shr 8) and 0xFF) / 255f; val b = (c and 0xFF) / 255f
            val (nm, hex) = ColorTools.name(r, g, b)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(Color(c)))
                Spacer(Modifier.size(10.dp))
                Column { Text(I18n.t(nm), fontWeight = FontWeight.Bold); Text(hex, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
            }
        }
        if (samples.size == 2) {
            val a = samples[0]; val b = samples[1]
            val ca = floatArrayOf(((a shr 16) and 0xFF) / 255f, ((a shr 8) and 0xFF) / 255f, (a and 0xFF) / 255f)
            val cb = floatArrayOf(((b shr 16) and 0xFF) / 255f, ((b shr 8) and 0xFF) / 255f, (b and 0xFF) / 255f)
            Spacer(Modifier.height(8.dp))
            Text(I18n.t(ColorTools.matchWords(ca, cb)), fontWeight = FontWeight.Bold, color = Handy.palette.accent, modifier = Modifier.testTag("cv-match"))
        }
        if (samples.isNotEmpty()) { Spacer(Modifier.height(8.dp)); HSecondaryButton(I18n.t("Clear"), Modifier.fillMaxWidth()) { clear() } }
    }
}

@Composable
private fun CheckJob(
    rounds: List<ColorTools.Round>, roundIdx: Int, line: String?, type: ColorTools.Deficiency?,
    start: () -> Unit, pick: (Int) -> Unit, useType: (ColorTools.Deficiency) -> Unit,
) {
    if (rounds.isEmpty()) {
        PreviewBox(minHeight = 220.dp) { Text(I18n.t("A quick check: tap the one tile that doesn't match. Six rounds."), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary, modifier = Modifier.padding(horizontal = 20.dp)) }
        Spacer(Modifier.height(12.dp)); HPrimaryButton(I18n.t("Start the check"), Modifier.fillMaxWidth().testTag("cv-check-start")) { start() }
        return
    }
    if (line != null) {
        PreviewBox(minHeight = 180.dp) { Text(I18n.t(line), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(20.dp)) }
        Spacer(Modifier.height(12.dp))
        if (type != null) { HPrimaryButton("${I18n.t("Use this —")} ${I18n.t(type.short)}", Modifier.fillMaxWidth().testTag("cv-check-use")) { useType(type) }; Spacer(Modifier.height(8.dp)) }
        HSecondaryButton(I18n.t("Try again"), Modifier.fillMaxWidth()) { start() }
        return
    }
    val r = rounds[roundIdx]
    Text("${I18n.t("Round")} ${roundIdx + 1} ${I18n.t("of")} ${rounds.size} · ${I18n.t("tap the odd one out")}", style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
    Spacer(Modifier.height(10.dp))
    // A 3×3 grid of tiles.
    for (row in 0 until 3) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (col in 0 until 3) {
                val idx = row * 3 + col
                val t = r.tiles.getOrNull(idx)
                if (t != null) Box(
                    Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                        .background(Color(red = t[0], green = t[1], blue = t[2])).testTag("cv-tile-$idx").clickable { pick(idx) }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
