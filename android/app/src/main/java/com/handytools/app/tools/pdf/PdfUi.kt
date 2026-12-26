package com.handytools.app.tools.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import java.io.File
import kotlin.math.roundToInt

/** The ink a signature and typed text are written in: a deep blue-black, like a pen. */
const val PEN_INK = 0xFF14148A.toInt()

/**
 * The page as it is shown, sized to its own shape inside [maxHeight], so a fraction of the box is exactly a fraction of
 * the page. [content] draws on top of it and knows the page's size in pixels.
 */
@Composable
fun PageFrame(page: Bitmap, maxHeight: Dp = 380.dp, overlay: @Composable BoxScope.(IntSize) -> Unit) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    Box(Modifier.fillMaxWidth().height(maxHeight), contentAlignment = Alignment.Center) {
        Box(Modifier.aspectRatio(page.width.toFloat() / page.height.coerceAtLeast(1), matchHeightConstraintsFirst = page.height > page.width)
            .clip(RoundedCornerShape(8.dp)).background(Color.White).border(1.dp, Handy.palette.border, RoundedCornerShape(8.dp))
            .onSizeChanged { size = it }.testTag("pdf-page")) {
            val img = remember(page) { page.asImageBitmap() }
            Image(img, I18n.t("Page"), Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            if (size.width > 0) overlay(size)
        }
    }
}

/** Page 2 / 5 with arrows, for a file with more than one page. */
@Composable
fun PagerRow(page: Int, count: Int, onPage: (Int) -> Unit) {
    if (count <= 1) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { if (page > 0) onPage(page - 1) }, enabled = page > 0) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, I18n.t("Previous page")) }
        Text("${I18n.t("Page")} ${page + 1} / $count", fontSize = 13.sp, color = Handy.palette.textSecondary)
        IconButton(onClick = { if (page < count - 1) onPage(page + 1) }, enabled = page < count - 1) { Icon(Icons.AutoMirrored.Outlined.ArrowForward, I18n.t("Next page")) }
    }
}

/** Highlights and ink lines drawn over the page, the same way they'll be written into the file. */
@Composable
fun MarksLayer(marks: List<Mark>, size: IntSize, live: Mark? = null) {
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width.toFloat(); val h = size.height.toFloat()
        (marks + listOfNotNull(live)).forEach { m ->
            when (m) {
                is Mark.Highlight -> drawRect(Color(m.color).copy(alpha = 0.38f), Offset(m.rect.l * w, m.rect.t * h),
                    androidx.compose.ui.geometry.Size(m.rect.width * w, m.rect.height * h))
                is Mark.Ink -> if (m.pts.size > 1) {
                    val p = Path(); m.pts.forEachIndexed { i, (x, y) -> if (i == 0) p.moveTo(x * w, y * h) else p.lineTo(x * w, y * h) }
                    drawPath(p, Color(m.color), style = Stroke((m.width * w).coerceAtLeast(1.5f), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                is Mark.Line -> { val y = (if (m.strike) (m.rect.t + m.rect.b) / 2 else m.rect.b) * h
                    drawLine(Color(m.color), Offset(m.rect.l * w, y), Offset(m.rect.r * w, y), (m.width * w).coerceAtLeast(1.5f), StrokeCap.Round) }
                is Mark.Frame -> drawRect(Color(m.color), Offset(m.rect.l * w, m.rect.t * h), androidx.compose.ui.geometry.Size(m.rect.width * w, m.rect.height * h), style = Stroke((m.width * w).coerceAtLeast(1.5f)))
                is Mark.Arrow -> { val a = Offset(m.x1 * w, m.y1 * h); val e = Offset(m.x2 * w, m.y2 * h); val sw = (m.width * w).coerceAtLeast(1.5f)
                    drawLine(Color(m.color), a, e, sw, StrokeCap.Round)
                    ArrowHead.barbs(a.x, a.y, e.x, e.y, maxOf(10f, sw * 4f)).forEach { (x, y) -> drawLine(Color(m.color), e, Offset(x, y), sw, StrokeCap.Round) } }
                is Mark.Words -> drawContext.canvas.nativeCanvas.apply {
                    val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = m.color; textSize = m.size * w; typeface = android.graphics.Typeface.SANS_SERIF }
                    m.text.lines().forEachIndexed { k, line -> drawText(line, m.x * w, m.y * h + pt.textSize * (1 + k * 1.2f) - pt.textSize * 0.2f, pt) } }
                is Mark.Picture -> Unit
            }
        }
    }
}

/** The pictures (signature, date, text) on the page; the picked one has a dashed outline. */
@Composable
fun PicturesLayer(pics: List<Mark.Picture>, size: IntSize, selected: Long?) {
    val density = LocalDensity.current
    pics.forEach { p ->
        val w = p.w * size.width
        val h = w * p.bmp.height / p.bmp.width.coerceAtLeast(1)
        val img = remember(p.bmp) { p.bmp.asImageBitmap() }
        Box(Modifier.offset { IntOffset((p.cx * size.width - w / 2).roundToInt(), (p.cy * size.height - h / 2).roundToInt()) }
            .size(with(density) { w.toDp() }, with(density) { h.toDp() })) {
            Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            if (selected == p.id) Canvas(Modifier.fillMaxSize()) {
                drawRect(Color(0xFF7C3AED), style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))))
            }
        }
    }
}

/** Typed words as a crisp picture to lay on the page (any alphabet, unlike a PDF's built-in fonts). */
fun textPicture(text: String, color: Int = PEN_INK, bold: Boolean = false): Bitmap {
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; textSize = 96f; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
    val fm = p.fontMetrics
    val w = (p.measureText(text) + 16).toInt().coerceAtLeast(8)
    val h = (fm.descent - fm.ascent + 12).toInt().coerceAtLeast(8)
    return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { android.graphics.Canvas(it).drawText(text, 8f, -fm.ascent + 6, p) }
}

/** The signature you drew once, kept on this phone for next time (the iPhone keeps it too). */
object SavedSignature {
    private fun file(ctx: Context) = File(ctx.filesDir, "signature.png")
    fun load(ctx: Context): Bitmap? = runCatching { file(ctx).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } }.getOrNull()
    fun save(ctx: Context, b: Bitmap) { runCatching { file(ctx).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
}

/** A finger signature pad. "Use this signature" hands back the ink cropped tight, on a clear background. */
@Composable
fun SignaturePad(onDone: (Bitmap) -> Unit, onCancel: () -> Unit) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var current by remember { mutableStateOf<List<Offset>?>(null) }
    var pad by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    Column {
        Box(Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(12.dp)).background(Color.White)
            .border(1.dp, Handy.palette.border, RoundedCornerShape(12.dp)).onSizeChanged { pad = it }.testTag("sign-pad")) {
            Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { current = listOf(it) },
                    onDrag = { ch, _ -> ch.consume(); current = (current ?: emptyList()) + ch.position },
                    onDragEnd = { current?.let { if (it.isNotEmpty()) strokes.add(it) }; current = null },
                    onDragCancel = { current = null })
            }) {
                (strokes + listOfNotNull(current)).forEach { s ->
                    if (s.size > 1) {
                        val path = Path(); path.moveTo(s[0].x, s[0].y); for (i in 1 until s.size) path.lineTo(s[i].x, s[i].y)
                        drawPath(path, Color(PEN_INK), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    } else if (s.size == 1) drawCircle(Color(PEN_INK), 1.5.dp.toPx(), s[0])
                }
            }
            if (strokes.isEmpty() && current == null) Text(I18n.t("Sign here with your finger"), color = Color(0xFF64748B), fontSize = 13.sp, modifier = Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HSecondaryButton("Clear", Modifier.weight(1f), enabled = strokes.isNotEmpty()) { strokes.clear() }
            HSecondaryButton("Cancel", Modifier.weight(1f)) { onCancel() }
        }
        Spacer(Modifier.height(8.dp))
        HPrimaryButton("Use this signature", enabled = strokes.isNotEmpty(), modifier = Modifier.testTag("sign-use")) {
            inkBitmap(strokes.toList(), pad.width, pad.height, with(density) { 3.dp.toPx() })?.let(onDone)
        }
    }
}

/** The pad's strokes as a picture cropped to the ink. */
fun inkBitmap(strokes: List<List<Offset>>, w: Int, h: Int, strokePx: Float): Bitmap? {
    if (strokes.isEmpty() || w <= 0 || h <= 0) return null
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PEN_INK; style = Paint.Style.STROKE; strokeWidth = strokePx; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    var minX = w.toFloat(); var minY = h.toFloat(); var maxX = 0f; var maxY = 0f
    strokes.forEach { s ->
        val path = android.graphics.Path()
        s.forEachIndexed { i, o ->
            if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
            minX = minOf(minX, o.x); minY = minOf(minY, o.y); maxX = maxOf(maxX, o.x); maxY = maxOf(maxY, o.y)
        }
        if (s.size == 1) c.drawCircle(s[0].x, s[0].y, strokePx / 2, Paint(paint).apply { style = Paint.Style.FILL }) else c.drawPath(path, paint)
    }
    if (maxX < minX || maxY < minY) return null
    val pad = strokePx * 2
    val l = (minX - pad).toInt().coerceIn(0, w - 1); val t = (minY - pad).toInt().coerceIn(0, h - 1)
    val r = (maxX + pad).toInt().coerceIn(l + 1, w); val b = (maxY + pad).toInt().coerceIn(t + 1, h)
    return Bitmap.createBitmap(bmp, l, t, r - l, b - t)
}

/** A colour dot to pick an ink or highlighter colour. */
@Composable
fun ColorDot(color: Int, picked: Boolean, label: String, onPick: () -> Unit) {
    Box(Modifier.size(34.dp).clip(RoundedCornerShape(17.dp)).background(Color(color))
        .border(if (picked) 3.dp else 1.dp, if (picked) MaterialTheme.colorScheme.primary else Handy.palette.border, RoundedCornerShape(17.dp))
        .clickable(onClickLabel = I18n.t(label)) { onPick() })
}

/** "1 mark" / "3 marks" style counts. */
fun countLine(n: Int, one: String, many: String) = if (n == 1) I18n.t(one) else "$n " + I18n.t(many)

/** A file-safe base name for what we save. */
fun safeBase(name: String, fallback: String = "Document") = name.replace(Regex("[/\\\\:]"), "-").take(50).ifBlank { fallback }
