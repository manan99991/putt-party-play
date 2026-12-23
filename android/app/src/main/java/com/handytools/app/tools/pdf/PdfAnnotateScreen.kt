package com.handytools.app.tools.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
    var draw by remember { mutableStateOf(false) }
    var color by remember { mutableStateOf(palette[0].second) }
    var live by remember { mutableStateOf<Mark?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<File?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var summary by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }

    LaunchedEffect(src, page) { val f = src ?: return@LaunchedEffect; shown = withContext(Dispatchers.IO) { PdfCore.render(f, page, 1100) } }
    val here = marks[page].orEmpty()
    val total = marks.values.sumOf { it.size }

    PowerToolPage("pdfannotate", compactHeader = src != null) {
        com.handytools.app.tools.AskBeforeLeaving(result == null && marks.values.any { it.isNotEmpty() })
        val r = result; val s = src; val pg = shown
        when {
            r != null -> {
                Text(I18n.t("Marked up — written into the page, and the words are still selectable."), fontSize = 13.sp, color = Color(0xFF22C55E))
                Spacer(Modifier.height(8.dp))
                ResultCard(r, "application/pdf", preview, countLine(total, "1 mark", "marks") + " · " + r.name) { result = null; preview = null; src = null; marks.clear(); shown = null; note = null }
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
                PdfPicker("Choose a PDF, then highlight lines or draw on the page.") { uri ->
                    scope.launch {
                        val f = withContext(Dispatchers.IO) { PdfCore.copyDrawn(ctx, uri) }
                        val n = f?.let { withContext(Dispatchers.IO) { PdfCore.pageCount(it) } } ?: 0
                        if (f == null || n == 0) { note = I18n.t("That PDF couldn't be opened. It may be damaged or locked with a password."); return@launch }
                        src = f; count = n; page = 0; marks.clear(); name = PdfCore.name(ctx, uri); note = null
                    }
                }
                note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = com.handytools.app.ui.HandyColors.Danger, modifier = Modifier.padding(top = 8.dp)) }
                ExampleCard("Highlights and pen marks written into the page — every PDF app shows them.") { AnnotateExample() }
            }
            else -> {
                com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HChip("Highlight", !draw) { draw = false }
                    HChip("Draw", draw) { draw = true }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { palette.forEach { (n, c) -> ColorDot(c, color == c, n) { color = c } } }
                Spacer(Modifier.height(6.dp))
                PagerRow(page, count) { page = it }
                if (pg != null) PageFrame(pg) { size ->
                    Box(Modifier.fillMaxSize().pointerInput(page, draw, color) {
                        var start = Offset.Zero
                        var pts = mutableListOf<Pair<Float, Float>>()
                        detectDragGestures(
                            onDragStart = { o -> start = o; pts = mutableListOf(o.x / size.width to o.y / size.height) },
                            onDrag = { ch, _ ->
                                ch.consume()
                                val x = (ch.position.x / size.width).coerceIn(0f, 1f); val y = (ch.position.y / size.height).coerceIn(0f, 1f)
                                live = if (draw) { pts.add(x to y); Mark.Ink(pts.toList(), 0.008f, color) }
                                else Mark.Highlight(NRect.between(start.x / size.width, start.y / size.height, x, y), color)
                            },
                            onDragEnd = {
                                when (val m = live) {
                                    is Mark.Highlight -> if (m.rect.width > 0.01f && m.rect.height > 0.004f) marks[page] = marks[page].orEmpty() + m
                                    is Mark.Ink -> if (m.pts.size > 1) marks[page] = marks[page].orEmpty() + m
                                    else -> Unit
                                }
                                live = null
                            },
                            onDragCancel = { live = null })
                    }) { MarksLayer(here, size, live) }
                } else Box(Modifier.fillMaxWidth().height(380.dp), contentAlignment = Alignment.Center) { com.handytools.app.ui.Coming("Opening the page…", Modifier.testTag("pdf-coming")) }
                Text(I18n.t(if (draw) "Drag to draw." else "Drag across a line to highlight it."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (here.isNotEmpty()) {
                        HTextButton(I18n.t("Undo")) { marks[page] = here.dropLast(1) }
                        HTextButton(I18n.t("Clear this page")) { marks[page] = emptyList() }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(countLine(total, "1 mark", "marks"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
                note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = com.handytools.app.ui.HandyColors.Danger) }
                Spacer(Modifier.height(10.dp))
                if (working) WorkProgress("Writing your marks into the PDF…")
                HPrimaryButton(if (working) "Working…" else "Apply & preview", enabled = total > 0 && !working, modifier = Modifier.testTag("annotate-go")) {
                    working = true
                    val plan = marks.toMap()
                    val first = plan.filterValues { it.isNotEmpty() }.keys.minOrNull() ?: 0
                    scope.launch {
                        val out = PdfCore.out(ctx, safeBase(name) + " (marked up).pdf")
                        val ok = withContext(Dispatchers.IO) { PdfMarkup.stamp(ctx, s, out, plan) }
                        preview = if (ok) withContext(Dispatchers.IO) { PdfCore.render(out, first, 900) } else null
                        working = false
                        if (!ok || preview == null) { note = I18n.t("Couldn't apply the marks — try again."); return@launch }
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
                HTextButton(I18n.t("Choose a different PDF")) { src = null; marks.clear(); shown = null; note = null }
            }
        }
    }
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
