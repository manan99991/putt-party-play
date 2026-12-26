package com.handytools.app.tools.accident

import android.graphics.Bitmap
import android.graphics.PointF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.handytools.app.I18n.t
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import kotlin.math.hypot

/** Tap where the car was hit: a 3 × 3 grid seen from the driver's seat (twin of iOS DamagePicker). */
@Composable
internal fun DamagePicker(title: String, spots: Set<AccidentKit.Spot>?, onChange: (Set<AccidentKit.Spot>?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(t(title), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        AccidentKit.Spot.values().toList().chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { s ->
                    val on = spots?.contains(s) == true
                    Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).background(if (on) HandyColors.Danger else HandyColors.Accent.copy(alpha = 0.08f))
                        .clickable { val n = (spots ?: emptySet()).let { if (on) it - s else it + s }; onChange(n.ifEmpty { null }) }.testTag("damage-${s.name}"), contentAlignment = Alignment.Center) {
                        Text(t(s.title), fontSize = 12.sp, maxLines = 1, color = if (on) Color.White else MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

/** Draw the road with a finger, put the cars on it, turn them (twin of iOS AccidentSketchPage). [done] gets the finished picture. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SketchDialog(cars: List<String>, onClose: () -> Unit, done: (Bitmap) -> Unit) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var live by remember { mutableStateOf<List<Offset>>(emptyList()) }
    val at = remember { mutableStateListOf<Offset>() }
    val turn = remember { mutableStateListOf<Float>() }
    var moving by remember { mutableStateOf<Int?>(null) }
    var chosen by remember { mutableIntStateOf(0) }
    var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize(0, 0)) }
    val density = LocalDensity.current.density
    fun picture(): Bitmap {
        // In the sketch's own points (one per dp), the way it was drawn.
        val w = (size.width / density).toInt().coerceAtLeast(1); val h = (size.height / density).toInt().coerceAtLeast(1)
        fun p(o: Offset) = PointF(o.x / density, o.y / density)
        return AccidentKit.sketch(strokes.map { s -> s.map(::p) }, cars.indices.filter { it < at.size }.map { AccidentKit.Car(at[it].x / density, at[it].y / density, turn[it], cars[it]) }, w, h)
    }
    com.handytools.app.ui.SolidDialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, t("Close")) }
                Text(t("Sketch"), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton({ done(picture()); onClose() }, Modifier.testTag("sketch-keep")) { Text(t("Keep"), color = HandyColors.Accent, fontWeight = FontWeight.SemiBold) }
            }
            Text(t("Draw the road with your finger. Drag the cars where they were."), fontSize = 12.sp, color = Handy.palette.textSecondary)
            Canvas(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(12.dp)).background(Color.White).border(1.dp, Handy.palette.textSecondary.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                .onSizeChanged { s ->
                    size = s
                    if (at.isEmpty() && s.width > 0) cars.indices.forEach { i -> at += Offset(s.width * (0.3f + 0.4f * (i % 2)), s.height * (0.3f + 0.22f * (i / 2))); turn += 0f }
                }
                .testTag("accident-canvas")
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { o ->
                            moving = at.indices.minByOrNull { hypot(at[it].x - o.x, at[it].y - o.y) }?.takeIf { hypot(at[it].x - o.x, at[it].y - o.y) < 40 * density }
                            moving?.let { chosen = it } ?: run { live = listOf(o) }
                        },
                        onDrag = { c, _ ->
                            val m = moving
                            if (m != null) at[m] = Offset(c.position.x.coerceIn(16 * density, size.width - 16 * density), c.position.y.coerceIn(30 * density, size.height - 30 * density))
                            else live = live + c.position
                        },
                        onDragEnd = { if (moving == null && live.isNotEmpty()) strokes += live; live = emptyList(); moving = null },
                        onDragCancel = { live = emptyList(); moving = null })
                }) {
                val line = Stroke(width = 3 * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
                (strokes + listOf(live)).filter { it.isNotEmpty() }.forEach { s ->
                    drawPath(Path().apply { moveTo(s[0].x, s[0].y); if (s.size == 1) lineTo(s[0].x + 0.1f, s[0].y); s.drop(1).forEach { lineTo(it.x, it.y) } }, Color.Black, style = line)
                }
                at.forEachIndexed { i, p ->
                    translate(p.x, p.y) { rotate(turn.getOrElse(i) { 0f }, Offset.Zero) {
                        drawRoundRect(if (i == 0) Color(0xFF007AFF) else Color(0xFFFF3B30), Offset(-16 * density, -30 * density), Size(32 * density, 60 * density), CornerRadius(9 * density))
                        drawRoundRect(Color.White, Offset(-11 * density, -18 * density), Size(22 * density, 10 * density), CornerRadius(3 * density))
                        if (i == chosen && cars.size > 1) drawRoundRect(Color(0xFFF59E0B), Offset(-19 * density, -33 * density), Size(38 * density, 66 * density), CornerRadius(11 * density), style = Stroke(2 * density))
                    } }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (cars.size > 1) cars.forEachIndexed { i, n -> com.handytools.app.ui.HChip(n, chosen == i) { chosen = i } }
                com.handytools.app.ui.HCompactButton(t("Turn the car")) { if (chosen < turn.size) turn[chosen] = turn[chosen] + 45f }
                com.handytools.app.ui.HCompactButton(t("Undo")) { if (strokes.isNotEmpty()) strokes.removeAt(strokes.size - 1) }
            }
        }
    }
}
