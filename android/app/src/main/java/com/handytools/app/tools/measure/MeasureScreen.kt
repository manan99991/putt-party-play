package com.handytools.app.tools.measure

import com.handytools.app.tools.SavedList
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Paint
import android.net.Uri
import android.opengl.GLSurfaceView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.handytools.app.I18n.t
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.Share
import com.handytools.app.tools.bin.AppBin
import com.handytools.app.tools.power.RulerPanel
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.LimitNote
import com.handytools.app.ui.PowerToolPage
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Saved measurements, in Tenzy's own files on the phone (the iPhone's RoomMath saved list). */
object MeasureStore {
    data class Saved(val id: String, val name: String, val value: String, val date: Long)
    private fun file(ctx: Context) = File(File(ctx.filesDir, "measure").apply { mkdirs() }, "list.json")
    fun load(ctx: Context): List<Saved> = SavedList.read(file(ctx), this::one)
    private fun one(o: JSONObject) = Saved(o.getString("id"), o.getString("name"), o.getString("value"), o.optLong("date"))
    private fun store(ctx: Context, l: List<Saved>) {
        SavedList.write(file(ctx), JSONArray().apply { l.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("value", it.value).put("date", it.date)) } }, this::one)
    }
    fun add(ctx: Context, name: String, value: String) {
        com.handytools.app.tools.Handed.over()
        store(ctx, listOf(Saved(UUID.randomUUID().toString(), name.trim().ifEmpty { "Measurement" }, value, System.currentTimeMillis())) + load(ctx))
    }
    fun remove(ctx: Context, s: Saved) {
        runCatching { AppBin.keep(ctx, "measure", s.name, file(ctx), "id", s.id) }
        store(ctx, load(ctx).filter { it.id != s.id })
    }
}

private fun usesMetric() = Locale.getDefault().country !in setOf("US", "LR", "MM")

/**
 * Measure (the iPhone's MeasureARView, ported 14 Dec): start from the job — a length, a wall or window, a floor or
 * table, a height — and the camera walks you through it step by step with the size written on every line, then Will
 * it fit? and what to buy. On ARCore (Google Play Services for AR, optional). Phones without it get the on-screen ruler
 * and measuring from a photo with a card or a sheet of paper in it — never a dead end.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MeasureScreen() {
    val ctx = LocalContext.current
    val ar = remember { ArMeasure(ctx) }
    var job by remember { mutableStateOf<MeasureFlow.Job?>(null) }
    var other by remember { mutableIntStateOf(0) }       // 1 = ruler, 2 = from a photo
    var metric by remember { mutableStateOf(ctx.getSharedPreferences("measure", 0).getBoolean("metric", usesMetric())) }
    var saved by remember { mutableStateOf(MeasureStore.load(ctx)) }
    LaunchedEffect(Unit) { ar.check() }
    DisposableEffect(Unit) { onDispose { ar.close() } }

    PowerToolPage("measure", compactHeader = job != null || other != 0) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when {
                job != null -> Measuring(ar, job!!, metric, onBack = { ar.reset(); job = null }, onSaved = { saved = MeasureStore.load(ctx) })
                other == 1 -> { BackRow { other = 0 }; RulerPanel() }
                other == 2 -> { BackRow { other = 0 }; FromPhoto(metric) { saved = MeasureStore.load(ctx) } }
                else -> {
                    when (ar.support) {
                        ArMeasure.Support.READY -> {
                            Text(t("What are you measuring?"), fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurface)
                            MeasureFlow.Job.entries.chunked(2).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    row.forEach { j ->
                                        HCard(Modifier.weight(1f).heightIn(min = 112.dp).testTag("measure-job-${j.ordinal}"), onClick = { job = j }) {
                                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(j.icon, fontSize = 24.sp)
                                                Text(t(j.title), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                                Text(t(j.line), fontSize = 12.sp, color = Handy.palette.textSecondary)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        ArMeasure.Support.NEEDS_INSTALL -> HCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(t("Measuring with the camera needs Google Play Services for AR, a free Google app."), color = MaterialTheme.colorScheme.onSurface)
                                HSecondaryButton("Get Google Play Services for AR") { (ctx as? Activity)?.let { ar.install(it) } }
                            }
                        }
                        ArMeasure.Support.UNSUPPORTED -> LimitNote("This phone can't measure with the camera (it has no AR). Use the ruler on the screen, or measure from a photo with a card in it.")
                        ArMeasure.Support.CHECKING -> Text(t("Checking this phone's camera for AR…"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    }
                    Text(t(if (ar.support == ArMeasure.Support.READY) "Or without the camera" else "Measure another way"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (ar.support == ArMeasure.Support.READY) {
                            HSecondaryButton("Screen ruler", Modifier.weight(1f).testTag("measure-ruler")) { other = 1 }
                            HSecondaryButton("From a photo", Modifier.weight(1f).testTag("measure-photo")) { other = 2 }
                        } else {
                            HPrimaryButton("From a photo", Modifier.weight(1f).testTag("measure-photo")) { other = 2 }
                            HSecondaryButton("Screen ruler", Modifier.weight(1f).testTag("measure-ruler")) { other = 1 }
                        }
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HChip("ft/in", !metric) { metric = false; ctx.getSharedPreferences("measure", 0).edit().putBoolean("metric", false).apply() }
                HChip("m/cm", metric) { metric = true; ctx.getSharedPreferences("measure", 0).edit().putBoolean("metric", true).apply() }
            }
            if (saved.isNotEmpty() && job == null) HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(t("My measurements"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    saved.forEach { s ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(s.name, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                                Text(s.value + " · " + DateFormat.getDateInstance(DateFormat.SHORT).format(Date(s.date)), fontSize = 12.sp, color = Handy.palette.textSecondary)
                            }
                            TextButton({ Share.text(ctx, s.name + ": " + s.value) }) { Text(t("Share"), color = HandyColors.Accent) }
                            TextButton({ MeasureStore.remove(ctx, s); saved = MeasureStore.load(ctx) }) { Text("🗑", color = Handy.palette.textSecondary) }
                        }
                    }
                }
            }
            if (ar.support != ArMeasure.Support.UNSUPPORTED)
                Text(t("This application runs on Google Play Services for AR (ARCore), which is provided by Google and governed by the Google Privacy Policy."), fontSize = 11.sp, color = Handy.palette.textSecondary)
        }
    }
}

@Composable
private fun BackRow(onBack: () -> Unit) {
    TextButton(onBack) { Text("‹ " + t("Change"), color = HandyColors.Accent) }
}

@Composable
private fun Measuring(ar: ArMeasure, job: MeasureFlow.Job, metric: Boolean, onBack: () -> Unit, onSaved: () -> Unit) {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }
    var closed by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    var viewSize by remember { mutableStateOf(IntSize(1, 1)) }
    val view = remember { GLSurfaceView(ctx).apply { setEGLContextClientVersion(2); preserveEGLContextOnPause = true; setRenderer(ar); renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY } }
    DisposableEffect(granted, lifecycle) {
        if (!granted) return@DisposableEffect onDispose { }
        if (ar.resume()) view.onResume()
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_PAUSE) { view.onPause(); ar.pause() }
            if (e == Lifecycle.Event.ON_RESUME) { if (ar.resume()) view.onResume() }
        }
        lifecycle.lifecycle.addObserver(obs)
        onDispose { lifecycle.lifecycle.removeObserver(obs); view.onPause(); ar.pause() }
    }
    val p = ar.points
    com.handytools.app.tools.AskForWork(if (p.isEmpty()) null else p.size to closed)
    // A floor closes itself when the next corner lands back on the first one.
    LaunchedEffect(p.size) {
        if (job == MeasureFlow.Job.FLOOR && !closed && p.size >= 4 && MeasureMath.distance(p[0], p.last()) < 0.15f) { ar.undo(); closed = true }
        // A wall or a height is two points: a third tap starts again from that point.
        if ((job == MeasureFlow.Job.WALL || job == MeasureFlow.Job.HEIGHT) && p.size > 2) ar.reset()
    }
    val done = MeasureFlow.done(job, p.size, closed)
    fun len(m: Float) = MeasureMath.length(m, metric)

    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onBack) { Text("‹ " + t("Change"), color = HandyColors.Accent) }
        Text(t(job.title), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    }
    Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(16.dp)).background(Color.Black).onSizeChanged { viewSize = it }) {
        if (granted) AndroidView({ view }, Modifier.fillMaxSize())
        else Text(t("Measuring needs the camera. Turn it on in Settings, then come back."), Modifier.align(Alignment.Center).padding(16.dp), color = Color.White)
        // Points, lines and sizes over the camera picture.
        Canvas(Modifier.fillMaxSize().pointerTapToPlace { if (!done) ar.place() }) {
            val sx = size.width / viewSize.width.coerceAtLeast(1); val sy = size.height / viewSize.height.coerceAtLeast(1)
            val pts = ar.screen.map { it?.let { (x, y) -> Offset(x * sx, y * sy) } }
            val label = Paint().apply { color = android.graphics.Color.WHITE; textSize = 15.sp.toPx(); isFakeBoldText = true; setShadowLayer(6f, 0f, 0f, android.graphics.Color.BLACK); textAlign = Paint.Align.CENTER }
            fun line(a: Int, b: Int, text: String?) {
                val pa = pts.getOrNull(a) ?: return; val pb = pts.getOrNull(b) ?: return
                drawLine(Color.White, pa, pb, strokeWidth = 4.dp.toPx())
                if (text != null) drawContext.canvas.nativeCanvas.drawText(text, (pa.x + pb.x) / 2, (pa.y + pb.y) / 2 - 8.dp.toPx(), label)
            }
            when (job) {
                MeasureFlow.Job.LENGTH -> for (i in 0 until p.size - 1) line(i, i + 1, len(MeasureMath.distance(p[i], p[i + 1])))
                MeasureFlow.Job.FLOOR -> { for (i in 0 until p.size - 1) line(i, i + 1, len(MeasureMath.distance(p[i], p[i + 1]))); if (closed) line(p.size - 1, 0, len(MeasureMath.distance(p.last(), p[0]))) }
                MeasureFlow.Job.WALL -> if (p.size >= 2) line(0, 1, MeasureMath.rectangle(p[0], p[1]).let { "${len(it.width)} × ${len(it.height)}" })
                MeasureFlow.Job.HEIGHT -> if (p.size >= 2) line(0, 1, len(MeasureMath.height(p[0], p[1])))
            }
            pts.forEach { o -> if (o != null) { drawCircle(Color.White, 9.dp.toPx(), o); drawCircle(HandyColors.Accent, 6.dp.toPx(), o) } }
            // The aim circle: green once there's a surface under it.
            drawCircle(if (ar.hasSurface) Color(0xFF22C55E) else Color.White, 18.dp.toPx(), center, style = Stroke(3.dp.toPx()))
            drawCircle(if (ar.hasSurface) Color(0xFF22C55E) else Color.White, 3.dp.toPx(), center)
        }
        val (count, text) = MeasureFlow.step(job, p.size, ar.hasSurface, closed)
        Column(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(10.dp).background(Color(0x99000000), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 8.dp)) {
            count?.let { Text(t(it), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.8f)) }
            Text(t(text), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.testTag("measure-step"))
        }
        MeasureFlow.readout(job, p, ar.aim, closed, metric)?.let {
            Text(com.handytools.app.I18n.t(it), Modifier.align(Alignment.BottomCenter).padding(12.dp).background(Color(0x99000000), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 6.dp),
                fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
    ar.problem?.let { Text(t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        HPrimaryButton(MeasureFlow.placeLabel(job, p.size), Modifier.weight(1f).testTag("measure-place"), enabled = ar.hasSurface && !done) { ar.place() }
        if (job == MeasureFlow.Job.FLOOR && p.size >= 3 && !closed) HChip("Finish", false) { closed = true }
        HChip("Undo", false) { if (closed) closed = false else ar.undo() }
        HChip("Start over", false) { closed = false; ar.reset() }
    }
    val ready = (job == MeasureFlow.Job.FLOOR && p.size >= 3) || p.size >= 2
    if (ready) HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (job) {
                MeasureFlow.Job.LENGTH -> {
                    p.zipWithNext().forEachIndexed { i, (a, b) -> Row2("${t("Length")} ${i + 1}", len(MeasureMath.distance(a, b))) }
                    if (p.size > 2) Row2(t("Total"), len(MeasureMath.pathLength(p)), true)
                    WillItFit(MeasureMath.distance(p[0], p[1]), null, metric)
                }
                MeasureFlow.Job.WALL -> {
                    val r = MeasureMath.rectangle(p[0], p[1])
                    Row2(t("Width"), len(r.width)); Row2(t("Height"), len(r.height)); Row2(t("Area"), MeasureMath.area(r.area, metric), true)
                    if (r.height < 0.15f) Text(t("The two corners are almost level — tap a bottom corner, then the top corner opposite it."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    val litres = r.area * 2 / RoomMath.COVERAGE_PER_LITRE
                    Row2("${t("Paint for this wall")} (2 ${t("coats")})", if (metric) String.format(Locale.US, "%.1f L", litres) else String.format(Locale.US, "%.2f gal", litres / RoomMath.LITRES_PER_GALLON))
                    WillItFit(r.width, r.height, metric)
                }
                MeasureFlow.Job.HEIGHT -> Row2(t("Height"), len(MeasureMath.height(p[0], p[1])), true)
                MeasureFlow.Job.FLOOR -> {
                    val s = MeasureMath.surface(p)
                    Row2(t("Area"), MeasureMath.area(s.area, metric), true); Row2(t("Edge all round"), len(s.perimeter))
                    if (s.reordered) Text(t("The corners were tapped out of order, so Tenzy put them back in order round the edge."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    if (!s.flat) Text("⚠️ " + t("These corners aren't on one flat surface (some may be on the wall or furniture). Start over and tap only floor corners."), fontSize = 12.sp, color = Color(0xFFF59E0B))
                    if (!closed) Text(t("Tap Finish (or the first corner again) when you've tapped every corner."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
            }
            val summary = MeasureFlow.summary(job, p, metric) { t(it) }
            com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HChip("Copy", false) { (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Measure", summary)); note = "Copied." }
                HChip("Share", false) { Share.text(ctx, summary) }
                HChip("Save", false) { name = ""; naming = true }
            }
            note?.let { Text("✓ " + t(it), fontSize = 12.sp, color = HandyColors.Accent) }
        }
    }
    if (job == MeasureFlow.Job.FLOOR && closed && p.size >= 3) BuyCard(p, metric)
    if (naming) AlertDialog(onDismissRequest = { naming = false }, title = { Text(t("Save this measurement")) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(t("Name, like Sofa space")) }) },
        confirmButton = { TextButton({ MeasureStore.add(ctx, name.ifBlank { t(job.title) }, MeasureFlow.summary(job, p, metric) { t(it) }); naming = false; note = "Saved to My measurements"; onSaved() }) { Text(t("Save")) } },
        dismissButton = { TextButton({ naming = false }) { Text(t("Cancel")) } })
}

/** Taps on the camera picture place a point, as the button does. */
private fun Modifier.pointerTapToPlace(onTap: () -> Unit) = this.then(Modifier.pointerInput(Unit) { detectTapGestures { onTap() } })

@Composable
private fun Row2(k: String, v: String, strong: Boolean = false, modifier: Modifier = Modifier) {
    Row(Modifier.fillMaxWidth()) {
        Text(k, Modifier.weight(1f), color = Handy.palette.textSecondary, fontSize = 14.sp)
        Text(v, modifier, fontWeight = if (strong) FontWeight.Bold else FontWeight.Medium, fontSize = if (strong) 18.sp else 14.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun WillItFit(space: Float, spaceH: Float?, metric: Boolean) {
    var w by remember { mutableStateOf("") }
    var h by remember { mutableStateOf("") }
    val unit = if (metric) 0.01f else 0.0254f
    Text(t("Will it fit?"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(w, { w = it }, Modifier.weight(1f).testTag("measure-fit-w"), singleLine = true, label = { Text(t(if (metric) "Its width, cm" else "Its width, inches")) },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
        if (spaceH != null) OutlinedTextField(h, { h = it }, Modifier.weight(1f), singleLine = true, label = { Text(t(if (metric) "Its height, cm" else "Its height, inches")) },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
    }
    val wm = w.replace(',', '.').toFloatOrNull()?.times(unit) ?: return
    val hm = h.replace(',', '.').toFloatOrNull()?.times(unit)
    val worst = MeasureMath.worstGap(space, spaceH, wm, hm)
    Text(if (worst >= 0) "✓ ${t("Fits, with")} ${MeasureMath.length(worst, metric)} ${t("to spare")}" else "✗ ${t("Too big by")} ${MeasureMath.length(-worst, metric)}",
        fontWeight = FontWeight.SemiBold, color = if (worst >= 0.02f) Color(0xFF22C55E) else if (worst >= 0) Color(0xFFF59E0B) else MaterialTheme.colorScheme.error,
        modifier = Modifier.testTag("measure-fit"))
    if (worst >= 0 && worst < 0.02f) Text(t("Only just — allow for skirting boards and handles."), fontSize = 12.sp, color = Handy.palette.textSecondary)
}

@Composable
private fun BuyCard(p: List<V3>, metric: Boolean) {
    val ctx = LocalContext.current
    var ceiling by remember { mutableDoubleStateOf(if (metric) 2.4 else 8.0) }
    var doors by remember { mutableIntStateOf(1) }
    var windows by remember { mutableIntStateOf(1) }
    var coats by remember { mutableIntStateOf(2) }
    var tile by remember { mutableDoubleStateOf(if (metric) 0.3 else 0.3048) }
    val s = MeasureMath.surface(p)
    val n = RoomMath.needs(s.area.toDouble(), s.perimeter.toDouble(), if (metric) ceiling else ceiling * 0.3048, doors, windows, coats, tile, metric)
    fun area(m2: Double) = MeasureMath.area(m2.toFloat(), metric)
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("🛒 " + t("What to buy for this room"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Stepper("${t("Ceiling height")} " + String.format(Locale.US, if (metric) "%.1f m" else "%.1f ft", ceiling),
                { ceiling = (ceiling - if (metric) 0.1 else 0.5).coerceAtLeast(if (metric) 1.8 else 6.0) }, { ceiling = (ceiling + if (metric) 0.1 else 0.5).coerceAtMost(if (metric) 6.0 else 20.0) })
            Stepper("${t("Doors")} $doors", { if (doors > 0) doors-- }, { if (doors < 6) doors++ })
            Stepper("${t("Windows")} $windows", { if (windows > 0) windows-- }, { if (windows < 10) windows++ })
            Stepper("${t("Coats of paint")} $coats", { if (coats > 1) coats-- }, { if (coats < 3) coats++ })
            Row2(t("Wall area"), area(n.wallArea)); Row2(t("Paint"), RoomMath.paintText(n, metric)); Row2(t("Flooring (with 10% for cuts)"), area(n.flooring))
            com.handytools.app.ui.ChipFlow(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("Tile size"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                (if (metric) listOf(0.2, 0.3, 0.6) else listOf(0.1524, 0.3048, 0.6096)).forEach { side ->
                    HChip(if (metric) "${(side * 100).toInt()} cm" else "${Math.round(side / 0.0254)}\"", kotlin.math.abs(tile - side) < 0.001) { tile = side }
                }
            }
            Row2(t("Tiles (10% spare)"), "${n.tiles}", true)
            Text(t("Usual numbers: a liter of paint covers about 10 m² per coat; check the can. Doors and windows are taken off the walls."), fontSize = 12.sp, color = Handy.palette.textSecondary)
            HSecondaryButton("Share the shopping list") {
                Share.text(ctx, listOf("${t("Room")}: ${MeasureFlow.summary(MeasureFlow.Job.FLOOR, p, metric) { t(it) }}", "${t("Paint")} ($coats ${t("coats")}): ${RoomMath.paintText(n, metric)}",
                    "${t("Flooring")}: ${area(n.flooring)}", "${t("Tiles")}: ${n.tiles}").joinToString("\n"))
            }
        }
    }
}

@Composable
private fun Stepper(label: String, minus: () -> Unit, plus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(com.handytools.app.I18n.t(label), Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
        TextButton(minus) { Text("−", fontSize = 20.sp, color = HandyColors.Accent) }
        TextButton(plus) { Text("+", fontSize = 20.sp, color = HandyColors.Accent) }
    }
}

/**
 * Measuring from a photo, for phones without AR: pick a photo with a card (or a sheet of paper, or a coin) lying
 * next to the thing, tap the reference's two ends, then the thing's two ends.
 */
@Composable
internal fun FromPhoto(metric: Boolean, start: Bitmap? = null, onSaved: () -> Unit) {
    val ctx = LocalContext.current
    var bmp by remember { mutableStateOf(start) }
    var ref by remember { mutableIntStateOf(0) }
    var taps by remember { mutableStateOf(listOf<Pair<Float, Float>>()) }
    var box by remember { mutableStateOf(IntSize(1, 1)) }
    var note by remember { mutableStateOf<String?>(null) }
    com.handytools.app.tools.AskForWork(taps.ifEmpty { null })
    // One only: the taps are measured on one picture.
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u: Uri? -> if (u != null) { bmp = SafeBitmap.decode(ctx, u, 2000); taps = emptyList() } }
    val camera = com.handytools.app.ui.rememberCamera { u -> bmp = SafeBitmap.decode(ctx, u, 2000); taps = emptyList() }
    Text(t("Lay a bank card, a sheet of paper or a coin flat next to what you're measuring, and take the photo straight down."), fontSize = 13.sp, color = Handy.palette.textSecondary)
    FlowRowRefs(ref) { ref = it; taps = emptyList() }
    val b = bmp
    if (b == null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HPrimaryButton("Take the photo", Modifier.weight(1f)) { camera() }
            HSecondaryButton("Pick a photo", Modifier.weight(1f).testTag("measure-pick")) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        return
    }
    val step = when (taps.size) { 0 -> when (ref) { 0, 1 -> "Tap one end of the card."; 2, 3 -> "Tap one end of the sheet."; else -> "Tap one side of the coin." }; 1 -> "Tap its other end."; 2 -> "Now tap one end of what you're measuring."; 3 -> "Tap its other end."; else -> "Measured. Tap Start over to measure something else in the photo." }
    Text(t(step), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.testTag("measure-photo-step"))
    val measured = if (taps.size == 4) MeasureMath.fromPhoto(taps[0], taps[1], MeasureMath.references[ref].second, taps[2], taps[3]) else null
    // Once measured, the photo shows the numbers drawn on it: exactly the picture Share sends.
    val marked = remember(b, taps, measured, metric) { measured?.let { MeasurePhoto.annotate(b, taps, MeasureMath.length(it, metric)) } }
    Box(Modifier.fillMaxWidth().aspectRatio(b.width.toFloat() / b.height).clip(RoundedCornerShape(12.dp)).onSizeChanged { box = it }) {
        Image((marked ?: b).asImageBitmap(), null, Modifier.fillMaxSize().testTag(if (marked != null) "measure-photo-marked" else "measure-photo-plain"), contentScale = ContentScale.Fit)
        Canvas(Modifier.fillMaxSize().testTag("measure-photo-canvas").pointerInput(b) {
            detectTapGestures { o -> if (taps.size < 4) taps = taps + (o.x / box.width * b.width to o.y / box.height * b.height) }
        }) {
            val s = this.size.width / b.width
            val pts = taps.map { Offset(it.first * s, it.second * s) }
            if (marked == null) {
                pts.forEachIndexed { i, o -> drawCircle(if (i < 2) Color(0xFF0EA5E9) else HandyColors.Accent, 7.dp.toPx(), o) }
                if (pts.size >= 2) drawLine(Color(0xFF0EA5E9), pts[0], pts[1], 3.dp.toPx())
            }
        }
    }
    if (taps.size == 4) {
        val m = MeasureMath.fromPhoto(taps[0], taps[1], MeasureMath.references[ref].second, taps[2], taps[3])
        if (m == null) Text(t("The two ends of the reference are too close together — tap them again."), color = MaterialTheme.colorScheme.error)
        else HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row2(t("Length"), MeasureMath.length(m, metric), true, Modifier.testTag("measure-photo-length"))
                Text(t("Right when the thing and the reference lie flat, side by side, and the photo is taken straight on."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                WillItFit(m, null, metric)
                com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HChip("Share picture", false) {
                        marked?.let { pic ->
                            val f = java.io.File(ctx.cacheDir, "Measured ${System.currentTimeMillis()}.jpg")
                            f.outputStream().use { pic.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                            Share.file(ctx, f, "image/jpeg")
                        }
                    }
                    HChip("Share", false) { Share.text(ctx, t("Length") + ": " + MeasureMath.length(m, metric)) }
                    HChip("Save", false) { MeasureStore.add(ctx, t("From a photo"), t("Length") + ": " + MeasureMath.length(m, metric)); note = "Saved to My measurements"; onSaved() }
                }
                note?.let { Text("✓ " + t(it), fontSize = 12.sp, color = HandyColors.Accent) }
            }
        }
    }
    com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        HChip("Start over", false) { taps = emptyList(); note = null }
        HChip("Another photo", false) { bmp = null; taps = emptyList(); note = null }
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowRefs(sel: Int, onPick: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MeasureMath.references.forEachIndexed { i, (n, _) -> HChip(n, sel == i) { onPick(i) } }
    }
}


/** The photo with what was measured drawn on it (the iPhone's measured photo): the reference in blue, the measured line in lime with its length. */
object MeasurePhoto {
    fun annotate(b: Bitmap, taps: List<Pair<Float, Float>>, label: String): Bitmap {
        val out = b.copy(Bitmap.Config.ARGB_8888, true)
        val c = android.graphics.Canvas(out)
        val u = minOf(out.width, out.height).toFloat()
        val line = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = maxOf(3f, u * 0.008f); strokeCap = android.graphics.Paint.Cap.ROUND }
        val dot = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        fun seg(i: Int, color: Int) {
            if (taps.size < i + 2) return
            val (x1, y1) = taps[i]; val (x2, y2) = taps[i + 1]
            line.color = android.graphics.Color.WHITE; line.strokeWidth = maxOf(5f, u * 0.013f); c.drawLine(x1, y1, x2, y2, line)
            line.color = color; line.strokeWidth = maxOf(3f, u * 0.008f); c.drawLine(x1, y1, x2, y2, line)
            dot.color = color; c.drawCircle(x1, y1, u * 0.012f, dot); c.drawCircle(x2, y2, u * 0.012f, dot)
        }
        seg(0, 0xFF0EA5E9.toInt()); seg(2, 0xFFD2FF3A.toInt())
        if (taps.size >= 4) {
            val (x1, y1) = taps[2]; val (x2, y2) = taps[3]
            val text = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                textSize = maxOf(18f, u * 0.055f); typeface = android.graphics.Typeface.DEFAULT_BOLD; color = 0xFF0B0B10.toInt(); textAlign = android.graphics.Paint.Align.CENTER
            }
            val w = text.measureText(label); val h = text.textSize
            val cx = ((x1 + x2) / 2).coerceIn(w / 2 + h * 0.6f, out.width - w / 2 - h * 0.6f)
            val cy = ((y1 + y2) / 2 - h * 1.1f).coerceIn(h * 1.2f, out.height - h * 0.4f)
            val pill = android.graphics.RectF(cx - w / 2 - h * 0.45f, cy - h * 1.05f, cx + w / 2 + h * 0.45f, cy + h * 0.35f)
            dot.color = 0xFFD2FF3A.toInt(); c.drawRoundRect(pill, h * 0.5f, h * 0.5f, dot)
            c.drawText(label, cx, cy, text)
        }
        return out
    }
}
