package com.handytools.app.tools.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.ui.ExampleCard
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Mark up a PDF (the iPhone's Annotate): sweep a highlighter over a line or draw freehand, in the colour you pick. The
 * marks are written into the page itself, so they show in every reader, and the words underneath stay readable and
 * searchable. After applying, it lists what you highlighted, ready to copy or share.
 */
@Composable
fun PdfAnnotateScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = remember { listOf("Yellow" to 0xFFFFEB3B.toInt(), "Green" to 0xFF4ADE80.toInt(), "Pink" to 0xFFF472B6.toInt(),
        "Blue" to 0xFF60A5FA.toInt(), "Red" to 0xFFEF4444.toInt(), "Black" to 0xFF111111.toInt()) }
    var src by remember { mutableStateOf<File?>(null) }
    var name by remember { mutableStateOf("Document") }
    var count by remember { mutableStateOf(0) }
    var page by remember { mutableStateOf(0) }
    var shown by remember { mutableStateOf<Bitmap?>(null) }
    val marks = remember { mutableStateMapOf<Int, List<Mark>>() }
    var tool by remember { mutableStateOf(AnnotateTool.HIGHLIGHT) }
    var thick by remember { mutableStateOf(1) }
    val undo = remember { androidx.compose.runtime.mutableStateListOf<Pair<Int, List<Mark>>>() }
    val redo = remember { androidx.compose.runtime.mutableStateListOf<Pair<Int, List<Mark>>>() }
    var words by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var pageWords by remember { mutableStateOf<List<NRect>>(emptyList()) }
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    fun set(p: Int, to: List<Mark>) { undo += p to marks[p].orEmpty(); redo.clear(); marks[p] = to }
    var color by remember { mutableStateOf(palette[0].second) }
    var live by remember { mutableStateOf<Mark?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<File?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var summary by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }

    LaunchedEffect(src, page) { val f = src ?: return@LaunchedEffect; zoom = 1f; pan = Offset.Zero
        shown = withContext(Dispatchers.IO) { PdfCore.render(f, page, 1600) }
        pageWords = withContext(Dispatchers.IO) { PdfMarkup.textLines(ctx, f, page).map { it.box } } }
    val here = marks[page].orEmpty()
    val total = marks.values.sumOf { it.size }

    PowerToolPage("pdfannotate", compactHeader = src != null) {
        com.handytools.app.tools.AskBeforeLeaving(result == null && marks.values.any { it.isNotEmpty() })
        val r = result; val s = src; val pg = shown
        when {
            r != null -> {
                Text(I18n.t("Your marks are in the page. It is as sharp as before, and its words can still be found and copied."), fontSize = 13.sp, color = Color(0xFF22C55E))
                Spacer(Modifier.height(8.dp))
                ResultCard(r, "application/pdf", preview, countLine(total, "1 mark", "marks") + " · " + r.name) { result = null; preview = null; src = null; marks.clear(); undo.clear(); redo.clear(); shown = null; note = null }
                if (summary.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(I18n.t("What you highlighted") + " (${summary.size})", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                            summary.take(30).forEach { (p, t) ->
                                Row(Modifier.padding(top = 4.dp)) {
                                    Text("p.$p", fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.width(34.dp))
                                    Text(t, fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            HSecondaryButton("Share the highlights") {
                                Share.text(ctx, I18n.t("Highlights from") + " $name\n\n" + summary.joinToString("\n") { "p.${it.first} — ${it.second}" })
                            }
                        }
                    }
                }
                HTextButton(I18n.t("Edit the marks")) { result = null; preview = null }
            }
            s == null -> {
                PdfPicker("Choose a PDF, then mark words, draw or write on the page.") { uri ->
                    scope.launch {
                        val f = withContext(Dispatchers.IO) { PdfCore.copyDrawn(ctx, uri) }
                        val n = f?.let { withContext(Dispatchers.IO) { PdfCore.pageCount(it) } } ?: 0
                        if (f == null || n == 0) { note = I18n.t("That PDF couldn't be opened. It may be damaged or locked with a password."); return@launch }
                        src = f; count = n; page = 0; marks.clear(); undo.clear(); redo.clear(); name = PdfCore.name(ctx, uri); note = null
                    }
                }
                note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = com.handytools.app.ui.HandyColors.Danger, modifier = Modifier.padding(top = 8.dp)) }
                ExampleCard("Mark words, draw, point or write on the page. It stays as sharp as it was.") { AnnotateExample() }
            }
            else -> {
                com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnnotateTool.values().forEach { t -> HChip(t.title, tool == t, modifier = Modifier.testTag("annotate-${t.name.lowercase()}")) { tool = t } }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    palette.forEach { (n, c) -> ColorDot(c, color == c, n) { color = c } }
                }
                if (tool != AnnotateTool.HIGHLIGHT) com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Thin", "Middle", "Thick").forEachIndexed { k, t -> HChip(t, thick == k, modifier = Modifier.testTag("annotate-thick-$k")) { thick = k } }
                }
                Spacer(Modifier.height(6.dp))
                PagerRow(page, count) { page = it }
                val lineW = listOf(0.003f, 0.006f, 0.011f)[thick]
                if (pg != null) Box(Modifier.fillMaxWidth().height(420.dp).clip(RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                    Box(Modifier.graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y }) {
                        PageFrame(pg, 420.dp) { size ->
                            Box(Modifier.fillMaxSize().testTag("annotate-page").pointerInput(page, tool, color, thick, pageWords) {
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    fun fx(o: Offset) = (o.x / size.width).coerceIn(0f, 1f)
                                    fun fy(o: Offset) = (o.y / size.height).coerceIn(0f, 1f)
                                    val sx = fx(down.position); val sy = fy(down.position); val pts = mutableListOf(sx to sy); var two = false; var moved = false
                                    while (true) {
                                        val ev = awaitPointerEvent(); val ps = ev.changes.filter { it.pressed }
                                        if (ps.isEmpty()) break
                                        if (ps.size >= 2) {
                                            // Two fingers: come closer or move about, never a mark.
                                            two = true; live = null
                                            val z = ev.calculateZoom(); val pn = ev.calculatePan()
                                            zoom = (zoom * z).coerceIn(1f, 5f); pan = if (zoom == 1f) Offset.Zero else pan + pn * zoom
                                            ev.changes.forEach { it.consume() }; continue
                                        }
                                        if (two) continue
                                        val c = ps.first(); c.consume(); val x = fx(c.position); val y = fy(c.position); moved = true
                                        live = when (tool) {
                                            AnnotateTool.DRAW -> { pts.add(x to y); Mark.Ink(pts.toList(), lineW, color) }
                                            AnnotateTool.HIGHLIGHT -> Mark.Highlight(NRect.between(sx, sy, x, y), color)
                                            AnnotateTool.UNDERLINE, AnnotateTool.STRIKE -> Mark.Line(NRect.between(sx, sy, x, y), tool == AnnotateTool.STRIKE, lineW, color)
                                            AnnotateTool.ARROW -> Mark.Arrow(sx, sy, x, y, lineW, color)
                                            AnnotateTool.BOX -> Mark.Frame(NRect.between(sx, sy, x, y), lineW, color)
                                            AnnotateTool.WORDS -> null
                                        }
                                    }
                                    if (two) { live = null; return@awaitEachGesture }
                                    if (tool == AnnotateTool.WORDS) { words = sx to sy; return@awaitEachGesture }
                                    val m = live; live = null
                                    val add: List<Mark> = when (m) {
                                        // On the line: the sweep is fitted to the words it touched, one mark for each line.
                                        is Mark.Highlight -> if (m.rect.width > 0.01f) LineSnap.snap(m.rect.let { r -> if (r.height < 0.01f) r.copy(t = r.t - 0.008f, b = r.b + 0.008f) else r }, pageWords)
                                            .map { Mark.Highlight(it.inset(-0.002f, -0.002f).clamp(), m.color) } else emptyList()
                                        is Mark.Line -> if (m.rect.width > 0.01f) LineSnap.snap(m.rect.let { r -> if (r.height < 0.01f) r.copy(t = r.t - 0.008f, b = r.b + 0.008f) else r }, pageWords)
                                            .map { m.copy(rect = it) } else emptyList()
                                        is Mark.Ink -> if (moved && m.pts.size > 1) listOf(m) else emptyList()
                                        is Mark.Arrow -> if (kotlin.math.hypot(m.x2 - m.x1, m.y2 - m.y1) > 0.02f) listOf(m) else emptyList()
                                        is Mark.Frame -> if (m.rect.width > 0.01f && m.rect.height > 0.01f) listOf(m) else emptyList()
                                        else -> emptyList()
                                    }
                                    if (add.isNotEmpty()) set(page, marks[page].orEmpty() + add)
                                }
                            }) { MarksLayer(here, size, live) }
                        }
                    }
                } else Box(Modifier.fillMaxWidth().height(380.dp), contentAlignment = Alignment.Center) { com.handytools.app.ui.Coming("Opening the page…", Modifier.testTag("pdf-coming")) }
                Text(I18n.t(tool.hint) + "  " + I18n.t("Pinch with two fingers to come closer."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                words?.let { (wx, wy) ->
                    var typed by remember(wx, wy) { mutableStateOf("") }
                    androidx.compose.material3.AlertDialog(onDismissRequest = { words = null }, title = { Text(I18n.t("Your words")) },
                        text = { androidx.compose.material3.OutlinedTextField(typed, { typed = it }, Modifier.fillMaxWidth().testTag("annotate-words-field"), placeholder = { Text(I18n.t("Type here")) }) },
                        confirmButton = { androidx.compose.material3.TextButton({ set(page, here + Mark.Words(typed.trim(), wx, wy, listOf(0.022f, 0.03f, 0.042f)[thick], color)); words = null }, enabled = typed.isNotBlank(), modifier = Modifier.testTag("annotate-words-add")) { Text(I18n.t("Add")) } },
                        dismissButton = { androidx.compose.material3.TextButton({ words = null }) { Text(I18n.t("Cancel")) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (undo.isNotEmpty()) HTextButton(I18n.t("Undo")) { val (p, was) = undo.removeAt(undo.lastIndex); redo += p to marks[p].orEmpty(); marks[p] = was; page = p }
                    if (redo.isNotEmpty()) HTextButton(I18n.t("Redo")) { val (p, was) = redo.removeAt(redo.lastIndex); undo += p to marks[p].orEmpty(); marks[p] = was; page = p }
                    if (here.isNotEmpty()) HTextButton(I18n.t("Clear this page")) { set(page, emptyList()) }
                    Spacer(Modifier.weight(1f))
                    Text(countLine(total, "1 mark", "marks"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
                note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = com.handytools.app.ui.HandyColors.Danger) }
                Spacer(Modifier.height(10.dp))
                if (working) WorkProgress("Putting your marks in…")
                HPrimaryButton(if (working) "Working…" else "Apply & preview", enabled = total > 0 && !working, modifier = Modifier.testTag("annotate-go")) {
                    working = true
                    val plan = marks.toMap()
                    val first = plan.filterValues { it.isNotEmpty() }.keys.minOrNull() ?: 0
                    scope.launch {
                        val out = PdfCore.out(ctx, safeBase(name) + " (marked up).pdf")
                        val ok = withContext(Dispatchers.IO) { PdfMarkup.stamp(ctx, s, out, plan) }
                        preview = if (ok) withContext(Dispatchers.IO) { PdfCore.render(out, first, 900) } else null
                        working = false
                        if (!ok || preview == null) { note = I18n.t("Couldn't put the marks in. Your marks are still here, so try again."); return@launch }
                        result = out
                        // What was highlighted, read from the pages, in reading order.
                        val pages = plan.keys.sorted()
                        val lines = mutableListOf<List<OcrLine>>(); val rects = mutableListOf<List<NRect>>()
                        for (i in 0..(pages.maxOrNull() ?: -1)) {
                            val hl = plan[i].orEmpty().filterIsInstance<Mark.Highlight>().map { it.rect }
                            if (hl.isEmpty()) { lines += emptyList<OcrLine>(); rects += emptyList<NRect>(); continue }
                            val b = withContext(Dispatchers.IO) { PdfCore.render(s, i, 1400) }
                            lines += (b?.let { PdfMarkup.ocr(it) }.orEmpty()); rects += hl; b?.recycle()
                        }
                        summary = Highlights.lines(lines, rects)
                    }
                }
                HTextButton(I18n.t("Choose a different PDF")) { src = null; marks.clear(); undo.clear(); redo.clear(); shown = null; note = null }
            }
        }
    }
}

/** What a finger does on the page. */
enum class AnnotateTool(val title: String, val hint: String) {
    HIGHLIGHT("Highlight", "Drag along the words to highlight them."), UNDERLINE("Underline", "Drag along the words to underline them."),
    STRIKE("Strike out", "Drag along the words to strike them out."), DRAW("Draw", "Draw with your finger."),
    ARROW("Arrow", "Drag to where the arrow should point."), BOX("Box", "Drag a frame around something."), WORDS("Words", "Tap the page where your words should start.")
}

@Composable
private fun AnnotateExample() {
    Box(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(8.dp)).background(Color.White)) {
        Canvas(Modifier.fillMaxSize().padding(14.dp)) {
            val grey = Color(0xFF94A3B8)
            for (i in 0 until 5) drawRect(grey, Offset(0f, i * 16f + 4f), Size(size.width * (if (i == 4) 0.5f else 0.92f), 6f))
            drawRect(Color(0xFFFFEB3B).copy(alpha = 0.5f), Offset(-4f, 16f), Size(size.width * 0.8f, 16f))
            drawCircle(Color(0xFFEF4444), 26f, Offset(size.width * 0.8f, 58f), style = androidx.compose.ui.graphics.drawscope.Stroke(3f))
        }
    }
}
