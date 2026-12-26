package com.handytools.app.tools.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.ui.ExampleCard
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
 * Redact a PDF (the iPhone's Redact): drag a box over anything to hide, or let Tenzy box the personal details for you.
 * Each page with a box is rebuilt as a picture with solid black burnt in, so the hidden words are gone — not just
 * covered. Afterwards the finished file is searched for every hidden word to prove it, before Share or Save.
 */
@Composable
fun PdfRedactScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var src by remember { mutableStateOf<File?>(null) }
    var name by remember { mutableStateOf("Document") }
    var count by remember { mutableStateOf(0) }
    var page by remember { mutableStateOf(0) }
    var shown by remember { mutableStateOf<Bitmap?>(null) }
    val boxes = remember { mutableStateMapOf<Int, List<NRect>>() }
    var drawing by remember { mutableStateOf<NRect?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var finding by remember { mutableStateOf(false) }
    var findDone by remember { mutableStateOf(0) }
    var working by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<File?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var proof by remember { mutableStateOf<String?>(null) }
    var proofOk by remember { mutableStateOf(true) }

    LaunchedEffect(src, page) { val f = src ?: return@LaunchedEffect; shown = withContext(Dispatchers.IO) { PdfCore.render(f, page, 1100) } }
    val here = boxes[page].orEmpty()
    val total = boxes.values.sumOf { it.size }

    PowerToolPage("pdfredact", compactHeader = src != null) {
        com.handytools.app.tools.AskBeforeLeaving(result == null && boxes.values.any { it.isNotEmpty() })
        val r = result; val s = src; val pg = shown
        when {
            r != null -> {
                val p = proof
                if (p != null && proofOk) { Text(I18n.t("Redacted — the hidden text is gone, not just covered."), fontSize = 13.sp, color = Color(0xFF22C55E)); Spacer(Modifier.height(6.dp)) }
                if (p == null) WorkProgress("Checking the hidden words are really gone…")
                else Text(p, fontSize = 13.sp, color = if (proofOk) Color(0xFF22C55E) else com.handytools.app.ui.HandyColors.Danger, modifier = Modifier.testTag("redact-proof"))
                Spacer(Modifier.height(8.dp))
                ResultCard(r, "application/pdf", preview, "$total " + I18n.t("regions") + " · " + r.name) { result = null; preview = null; proof = null; src = null; boxes.clear(); shown = null; note = null }
                HTextButton(I18n.t("Edit the redactions")) { result = null; preview = null; proof = null }
            }
            s == null -> {
                PdfPicker("Choose a PDF, then drag a box over anything you want gone.") { uri ->
                    scope.launch {
                        val f = withContext(Dispatchers.IO) { PdfCore.copyDrawn(ctx, uri) }
                        val n = f?.let { withContext(Dispatchers.IO) { PdfCore.pageCount(it) } } ?: 0
                        if (f == null || n == 0) { note = I18n.t("That PDF couldn't be opened. It may be damaged or locked with a password."); return@launch }
                        src = f; count = n; page = 0; boxes.clear(); name = PdfCore.name(ctx, uri); note = null
                    }
                }
                note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = com.handytools.app.ui.HandyColors.Danger, modifier = Modifier.padding(top = 8.dp)) }
                ExampleCard("Card and account numbers blacked out for good — then checked that they're really gone.") { RedactExample() }
            }
            else -> {
                PagerRow(page, count) { page = it }
                if (pg != null) PageFrame(pg) { size ->
                    Box(Modifier.fillMaxSize().pointerInput(page) {
                        var start = Offset.Zero
                        detectDragGestures(
                            onDragStart = { start = it; drawing = null },
                            onDrag = { ch, _ -> ch.consume(); drawing = NRect.between(start.x / size.width, start.y / size.height, ch.position.x / size.width, ch.position.y / size.height) },
                            onDragEnd = { drawing?.let { d -> if (d.width > 0.01f && d.height > 0.01f) boxes[page] = boxes[page].orEmpty() + d }; drawing = null },
                            onDragCancel = { drawing = null })
                    }.pointerInput(page, here.size) {
                        detectTapGestures { o ->
                            val list = boxes[page].orEmpty()
                            val hit = list.lastOrNull { it.contains(o.x / size.width, o.y / size.height) }
                            if (hit != null) boxes[page] = list - hit
                        }
                    }) {
                        Canvas(Modifier.fillMaxSize()) {
                            val w = this.size.width; val h = this.size.height
                            here.forEach { b ->
                                drawRect(Color.Black, Offset(b.l * w, b.t * h), Size(b.width * w, b.height * h))
                                drawRect(Color(0xFFC8F560), Offset(b.l * w, b.t * h), Size(b.width * w, b.height * h), style = Stroke(2f))
                            }
                            drawing?.let { b -> drawRect(Color.Black.copy(alpha = 0.5f), Offset(b.l * w, b.t * h), Size(b.width * w, b.height * h)) }
                        }
                    }
                } else Box(Modifier.fillMaxWidth().height(380.dp), contentAlignment = Alignment.Center) { com.handytools.app.ui.Coming("Opening the page…", Modifier.testTag("pdf-coming")) }
                Text(I18n.t("Drag on the page to black out a region. Tap a box to remove it."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (here.isNotEmpty()) HTextButton(I18n.t("Clear this page")) { boxes[page] = emptyList() }
                    Spacer(Modifier.weight(1f))
                    Text(countLine(total, "1 region", "regions"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
                HSecondaryButton(if (finding) "Reading…" else "Find personal details for me", enabled = !finding, modifier = Modifier.testTag("redact-find")) {
                    finding = true; findDone = 0; note = null
                    scope.launch {
                        var added = 0
                        val people = HashSet<String>()      // named on one page, hidden on every page after it (and on its own)
                        for (i in 0 until count) {
                            val b = withContext(Dispatchers.IO) { PdfCore.render(s, i, 1400) }
                            if (b != null) {
                                val lines = PdfMarkup.ocr(b); people += RedactFinder.names(lines)
                                val found = RedactFinder.find(lines, people); b.recycle()
                                val cur = boxes[i].orEmpty().toMutableList()
                                for (f in found) if (cur.none { RedactFinder.covered(f, it) > 0.6f }) { cur += f; added++ }
                                boxes[i] = cur
                            }
                            findDone = i + 1
                        }
                        finding = false
                        note = if (added == 0) I18n.t("Nothing personal found — drag boxes over anything else you want gone.")
                        else I18n.f("Boxed %@ personal details — account and card numbers, phones, emails, addresses, IDs. Check each page; tap a box to remove it.", added)
                    }
                }
                if (finding) WorkProgress("Reading each page…", findDone, count)
                note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp)) }
                Spacer(Modifier.height(12.dp))
                if (working) WorkProgress("Burning in the redactions…")
                HPrimaryButton(if (working) "Working…" else "Redact & preview", enabled = total > 0 && !working, modifier = Modifier.testTag("redact-go")) {
                    working = true; proof = null
                    val plan = boxes.toMap()
                    val first = plan.filterValues { it.isNotEmpty() }.keys.minOrNull() ?: 0
                    scope.launch {
                        val out = PdfCore.out(ctx, safeBase(name) + " (redacted).pdf")
                        // What is under the boxes is read first, so none of it is written back as searchable words, and the proof below looks for it.
                        val hidden = mutableListOf<String>()
                        for ((i, list) in plan) if (list.isNotEmpty()) {
                            val b = withContext(Dispatchers.IO) { PdfCore.render(s, i, 1400) } ?: continue
                            hidden += RedactFinder.hiddenWords(PdfMarkup.ocr(b), list); b.recycle()
                            hidden += RedactFinder.hiddenWords(withContext(Dispatchers.IO) { PdfMarkup.textLines(ctx, s, i) }, list)
                        }
                        val ok = withContext(Dispatchers.IO) { PdfMarkup.redact(ctx, s, out, plan, hidden.distinct()) }
                        preview = if (ok) withContext(Dispatchers.IO) { PdfCore.render(out, first, 900) } else null
                        working = false
                        if (!ok || preview == null) { note = I18n.t("Couldn't redact the PDF — try again."); return@launch }
                        result = out
                        com.handytools.app.ui.DoneNotice.finished(ctx, "pdfredact", "Redact", "Your redacted PDF is ready. Tap to see it.")
                        // Prove it: every word that was under a box, searched for in the finished file's words and a fresh read of its pages.
                        var text = withContext(Dispatchers.IO) { PdfMarkup.text(ctx, out) }
                        for (i in plan.keys) {
                            val b = withContext(Dispatchers.IO) { PdfCore.render(out, i, 1400) } ?: continue
                            text += " " + PdfMarkup.ocr(b).joinToString(" ") { it.text }; b.recycle()
                        }
                        val still = RedactFinder.stillFound(hidden.distinct(), text)
                        proofOk = still.isEmpty()
                        proof = when {
                            hidden.isEmpty() -> I18n.t("Checked: nothing readable was under the boxes.")
                            still.isEmpty() -> I18n.f("Proved: searched the finished file for all %@ hidden words — none can be found.", hidden.distinct().size)
                            else -> I18n.t("Still readable in the file:") + " " + still.take(5).joinToString(", ") + ". " + I18n.t("Make those boxes bigger and redact again.")
                        }
                    }
                }
                HTextButton(I18n.t("Choose a different PDF")) { src = null; boxes.clear(); shown = null; note = null }
            }
        }
    }
}

@Composable
private fun RedactExample() {
    Box(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(8.dp)).background(Color.White)) {
        Canvas(Modifier.fillMaxSize().padding(14.dp)) {
            val grey = Color(0xFFCBD5E1)
            for (i in 0 until 5) {
                val y = i * 16f
                drawRect(grey, Offset(0f, y), Size(size.width * 0.35f, 7f))
                drawRect(if (i == 1 || i == 3) Color.Black else grey, Offset(size.width * 0.42f, y - 3f), Size(size.width * 0.5f, if (i == 1 || i == 3) 13f else 7f))
            }
        }
    }
}
