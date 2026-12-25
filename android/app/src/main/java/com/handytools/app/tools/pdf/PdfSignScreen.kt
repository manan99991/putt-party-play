package com.handytools.app.tools.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.ui.ExampleCard
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * Sign a PDF (the iPhone's Sign): your saved signature, today's date, initials or any text, dropped on any page and
 * dragged into place; "Sign where it asks" reads every page for its signature and date lines and fills them. The
 * original pages stay sharp and searchable; the signed file is reopened and previewed before Share or Save.
 */
@Composable
fun PdfSignScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var src by remember { mutableStateOf<File?>(null) }
    var name by remember { mutableStateOf("Document") }
    var count by remember { mutableStateOf(0) }
    var page by remember { mutableStateOf(0) }
    var shown by remember { mutableStateOf<Bitmap?>(null) }
    val stamps = remember { mutableStateMapOf<Int, List<Mark.Picture>>() }
    var selected by remember { mutableStateOf<Long?>(null) }
    var signature by remember { mutableStateOf(SavedSignature.load(ctx)) }
    var pad by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var finding by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<File?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    val today = remember { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date()) }

    LaunchedEffect(src, page) { val f = src ?: return@LaunchedEffect; shown = withContext(Dispatchers.IO) { PdfCore.render(f, page, 1100) } }
    val here = stamps[page].orEmpty()
    val total = stamps.values.sumOf { it.size }

    fun add(bmp: Bitmap, w: Float) {
        val n = here.size
        val p = Mark.Picture(System.nanoTime(), bmp, 0.5f, minOf(0.85f, 0.7f + n * 0.06f), w)
        stamps[page] = here + p; selected = p.id
    }
    // The signature put on the page for you when it was drawn, until you move or size it: "Sign where it asks" takes it away again.
    var waiting by remember { mutableStateOf<Long?>(null) }
    fun update(id: Long, f: (Mark.Picture) -> Mark.Picture) { if (id == waiting) waiting = null; stamps[page] = here.map { if (it.id == id) f(it) else it } }

    PowerToolPage("pdfsign", compactHeader = src != null) {
        com.handytools.app.tools.AskBeforeLeaving(result == null && stamps.values.any { it.isNotEmpty() })
        val r = result; val s = src; val pg = shown
        when {
            r != null -> {
                Text(I18n.t("Signed — check it below, then save or share."), fontSize = 13.sp, color = Color(0xFF22C55E))
                Spacer(Modifier.height(8.dp))
                ResultCard(r, "application/pdf", preview, "$total " + I18n.t("placed") + " · " + r.name) { result = null; preview = null; src = null; stamps.clear(); shown = null; note = null }
                HTextButton(I18n.t("Keep editing")) { result = null; preview = null }
            }
            s == null -> {
                PdfPicker("Choose a PDF, then drop your signature where it needs to go.") { uri ->
                    scope.launch {
                        val f = withContext(Dispatchers.IO) { PdfCore.copyDrawn(ctx, uri) }
                        val n = f?.let { withContext(Dispatchers.IO) { PdfCore.pageCount(it) } } ?: 0
                        if (f == null || n == 0) { note = I18n.t("That PDF couldn't be opened. It may be damaged or locked with a password."); return@launch }
                        src = f; count = n; page = 0; stamps.clear(); name = PdfCore.name(ctx, uri); note = null
                    }
                }
                note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = com.handytools.app.ui.HandyColors.Danger, modifier = Modifier.padding(top = 8.dp)) }
                ExampleCard("Your signature and the date, placed on the line — the page stays sharp.") { SignExample() }
            }
            else -> {
                PagerRow(page, count) { page = it; selected = null }
                if (pg != null) PageFrame(pg) { size ->
                    Box(Modifier.fillMaxSize().pointerInput(page, here.size) {
                        var drag: Long? = null
                        detectDragGestures(
                            onDragStart = { o ->
                                drag = stamps[page].orEmpty().lastOrNull { p ->
                                    val b = PageMath.pictureBox(p.cx, p.cy, p.w, p.bmp.height.toFloat() / p.bmp.width, size.height.toFloat() / size.width)
                                    b.inset(-0.02f, -0.02f).contains(o.x / size.width, o.y / size.height)
                                }?.id
                                selected = drag
                            },
                            onDrag = { ch, d ->
                                val id = drag ?: return@detectDragGestures
                                ch.consume()
                                update(id) { it.copy(cx = (it.cx + d.x / size.width).coerceIn(0f, 1f), cy = (it.cy + d.y / size.height).coerceIn(0f, 1f)) }
                            },
                            onDragEnd = { drag = null }, onDragCancel = { drag = null })
                    }.pointerInput(page, here.size) {
                        detectTapGestures { o ->
                            selected = stamps[page].orEmpty().lastOrNull { p ->
                                PageMath.pictureBox(p.cx, p.cy, p.w, p.bmp.height.toFloat() / p.bmp.width, size.height.toFloat() / size.width)
                                    .inset(-0.02f, -0.02f).contains(o.x / size.width, o.y / size.height)
                            }?.id
                        }
                    }) { PicturesLayer(here, size, selected) }
                } else Box(Modifier.fillMaxWidth().height(380.dp), contentAlignment = Alignment.Center) { com.handytools.app.ui.Coming("Opening the page…", Modifier.testTag("pdf-coming")) }
                Text(I18n.t("Drag to move. Tap one to pick it, then resize or remove it."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                val sel = here.firstOrNull { it.id == selected }
                if (sel != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(I18n.t("Size"), fontSize = 13.sp, color = Handy.palette.textSecondary)
                    Spacer(Modifier.width(8.dp))
                    com.handytools.app.ui.HSlider(sel.w, { v -> update(sel.id) { it.copy(w = v) } }, valueRange = 0.06f..0.8f, modifier = Modifier.weight(1f))
                    IconButton(onClick = { stamps[page] = here.filter { it.id != sel.id }; selected = null }) { Icon(Icons.Outlined.Delete, I18n.t("Remove")) }
                }
                Spacer(Modifier.height(8.dp))
                HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        val sig = signature
                        if (pad) SignaturePad(onDone = { b -> SavedSignature.save(ctx, b); signature = b; pad = false; add(b, 0.35f); waiting = selected }, onCancel = { pad = false })
                        else if (sig != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(remember(sig) { sig.asImageBitmap() }, I18n.t("Your signature"),
                                    Modifier.height(44.dp).width(110.dp).clip(RoundedCornerShape(6.dp)).background(Color.White).padding(4.dp))
                                Spacer(Modifier.width(10.dp))
                                HSecondaryButton("Add signature", Modifier.weight(1f).testTag("sign-add")) { add(sig, 0.35f) }
                            }
                            HTextButton(I18n.t("Redo my signature")) { pad = true }
                        } else HSecondaryButton("Draw your signature", Modifier.testTag("sign-draw")) { pad = true }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HSecondaryButton("Add date", Modifier.weight(1f)) { add(textPicture(today), 0.25f) }
                            HSecondaryButton(if (finding) "Reading…" else "Sign where it asks", Modifier.weight(1f).testTag("sign-auto"), enabled = !finding) {
                                val sg = signature
                                if (sg == null) { note = I18n.t("Draw your signature first — then Tenzy puts it on every line that asks."); pad = true; return@HSecondaryButton }
                                finding = true; note = null
                                scope.launch {
                                    var signs = 0; var dates = 0; var first = -1
                                    for (i in 0 until count) {
                                        val b = withContext(Dispatchers.IO) { PdfCore.render(s, i, 1400) } ?: continue
                                        val spots = SignSpots.find(PdfMarkup.ocr(b)); b.recycle()
                                        if (spots.isNotEmpty() && first < 0) first = i
                                        stamps[i] = stamps[i].orEmpty() + spots.map { sp ->
                                            if (sp.kind == SignSpots.Kind.SIGNATURE) signs++ else dates++
                                            Mark.Picture(System.nanoTime(), if (sp.kind == SignSpots.Kind.SIGNATURE) sg else textPicture(today), sp.cx, sp.cy, sp.width)
                                        }
                                    }
                                    finding = false
                                    val spare = waiting
                                    if (signs > 0 && spare != null) { stamps.keys.toList().forEach { k -> stamps[k] = stamps[k].orEmpty().filter { it.id != spare } }; selected = null; waiting = null }
                                    if (first >= 0) page = first
                                    note = if (signs + dates == 0) I18n.t("No signature or date lines found — tap Add signature and drag it into place.")
                                    else I18n.f("Signed %@ places and dated %@. Check each page — drag anything that's off.", signs, dates)
                                }
                            }
                        }
                        if (finding) WorkProgress("Reading each page for where to sign…")
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(typed, { typed = it }, singleLine = true, modifier = Modifier.weight(1f).testTag("sign-text"),
                                label = { Text(I18n.t("Name, initials or any text")) })
                            HSecondaryButton("Add", Modifier.width(84.dp), enabled = typed.isNotBlank()) { add(textPicture(typed.trim()), 0.3f); typed = "" }
                        }
                        if (count > 1) HTextButton(I18n.t("Initials on every page")) {
                            val t = typed.trim()
                            if (t.isEmpty()) { note = I18n.t("Type your initials in the box above first."); return@HTextButton }
                            val pic = textPicture(t)
                            for (i in 0 until count) stamps[i] = stamps[i].orEmpty() + Mark.Picture(System.nanoTime() + i, pic, SignSpots.INITIALS_X, SignSpots.INITIALS_Y, 0.08f)
                            note = I18n.f("Initials added to all %@ pages, bottom right.", count); typed = ""
                        }
                    }
                }
                note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp)) }
                Spacer(Modifier.height(12.dp))
                if (working) WorkProgress("Signing your PDF…")
                HPrimaryButton(if (working) "Working…" else "Sign & preview", enabled = total > 0 && !working, modifier = Modifier.testTag("sign-go")) {
                    working = true; selected = null
                    val plan: Map<Int, List<Mark>> = stamps.toMap()
                    val firstSigned = plan.filterValues { it.isNotEmpty() }.keys.minOrNull() ?: 0
                    scope.launch {
                        val out = PdfCore.out(ctx, safeBase(name) + " (signed).pdf")
                        val ok = withContext(Dispatchers.IO) { PdfMarkup.stamp(ctx, s, out, plan) }
                        // Preview the REAL output: the saved file, reopened, at the first signed page.
                        preview = if (ok) withContext(Dispatchers.IO) { PdfCore.render(out, firstSigned, 900) } else null
                        working = false
                        if (ok && preview != null) result = out else note = I18n.t("Couldn't sign the PDF — try again.")
                    }
                }
                HTextButton(I18n.t("Choose a different PDF")) { src = null; stamps.clear(); shown = null; note = null }
            }
        }
    }
}

/** A small drawn page: lines of text and a signature on the line, for the example before the first PDF. */
@Composable
internal fun SignExample() {
    Box(Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(8.dp)).background(Color.White)) {
        Canvas(Modifier.fillMaxSize().padding(14.dp)) {
            val grey = Color(0xFFCBD5E1)
            for (i in 0 until 4) drawRect(grey, androidx.compose.ui.geometry.Offset(0f, i * 14f), androidx.compose.ui.geometry.Size(size.width * (if (i == 3) 0.6f else 0.95f), 6f))
            drawLine(Color(0xFF334155), androidx.compose.ui.geometry.Offset(0f, size.height - 8f), androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height - 8f), 2f)
        }
        Text("Alex Sample", fontFamily = FontFamily.Cursive, fontStyle = FontStyle.Italic, fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { 26.dp.toSp() }, color = Color(PEN_INK),
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 22.dp, bottom = 18.dp))
        Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date()), fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { 12.dp.toSp() }, color = Color(PEN_INK),
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 22.dp))
    }
}
