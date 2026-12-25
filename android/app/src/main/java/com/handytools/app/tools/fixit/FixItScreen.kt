package com.handytools.app.tools.fixit

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.clickable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.I18n.t
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.rememberCamera
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** Fix It (twin of iOS FixItView): photograph the problem or pick what it is; see what it means, how urgent, and the steps. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FixItScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var image by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf<FixIt.Kind?>(null) }
    var read by remember { mutableStateOf<FixIt.Read?>(null) }
    var open by remember { mutableStateOf<FixIt.Answer?>(null) }
    var typed by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("Samsung") }
    val kept = remember { FixKept.shared(ctx) }
    val keptChange by kept.changed.collectAsState()

    fun run(uri: Uri?) {
        if (uri == null) return
        open = null; read = null; busy = true
        val hint = kind
        scope.launch {
            val got = withContext(Dispatchers.IO) {
                runCatching {
                    val bmp = com.handytools.app.SafeBitmap.decode(ctx, uri, 2560) ?: return@runCatching null
                    bmp to runCatching { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(bmp, 0)).await().text }.getOrDefault("")
                }.getOrNull()
            }
            image = got?.first
            val r = FixIt.read(got?.second.orEmpty(), hint)
            read = r
            r.kind?.let { kind = it }
            if (r.picked.size == 1) { kept.open(r.picked[0]); open = r.picked[0] }
            busy = false
        }
    }
    val camera = rememberCamera { run(it) }
    val picker = com.handytools.app.tools.rememberLinePhotos(busy = { busy }) { run(it) }
    fun search(q: String) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FixIt.searchUrl(q)))) } }

    BackHandler(enabled = open != null || kind != null) { if (open != null) open = null else kind = null }

    PowerToolPage("fixit", compactHeader = image != null || open != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HPrimaryButton("Photograph", Modifier.weight(1f), enabled = !busy) { camera() }
            HSecondaryButton("From Photos", Modifier.weight(1f), enabled = !busy) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        if (busy) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.size(8.dp))
            Text(t("Looking at the problem…"), fontSize = 13.sp, color = Handy.palette.textSecondary)
        }
        image?.let {
            Spacer(Modifier.height(10.dp))
            Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp).clip(RoundedCornerShape(10.dp)))
        }
        Spacer(Modifier.height(10.dp))
        val o = open
        if (o != null) {
            AnswerCard(o, kept, keptChange) { search((read?.brand?.let { "$it " } ?: "") + o.title) }
            TextButton({ open = null; read = null; image = null; kind = null }, Modifier.fillMaxWidth()) { Text(t("Something else"), color = HandyColors.Accent) }
            return@PowerToolPage
        }
        read?.takeIf { !busy }?.let { r ->
            when {
                r.picked.isEmpty() -> Text(t(if (r.kind == null) "I couldn't tell from the photo. What is it?" else "Which one is it?"), fontWeight = FontWeight.SemiBold)
                r.picked.size > 1 -> {
                    Text(t("It could be one of these:"), fontWeight = FontWeight.SemiBold)
                    r.picked.forEach { a -> AnswerRow(a) { kept.open(a); open = a } }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        val k = kind
        if (k == null) {
            Text(t("Or pick what needs fixing"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
            val before = remember(keptChange) { kept.items.take(6) }
            FixIt.Kind.entries.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { kk ->
                        HCard(Modifier.weight(1f), onClick = { kind = kk }) {
                            Row(Modifier.padding(10.dp).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(Color(kk.hex)))
                                Spacer(Modifier.width(10.dp))
                                com.handytools.app.ui.WholeWords(t(kk.title), style = androidx.compose.material3.MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            // Fixes begun or looked at before, to go on with.
            if (before.isNotEmpty()) {
                Text(t("Looked at before"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
                before.forEach { i ->
                    HCard(Modifier.fillMaxWidth().padding(bottom = 6.dp).testTag("fixit-before"), onClick = { kept.open(i.answer); open = i.answer }) {
                        Column(Modifier.padding(12.dp).heightIn(min = 32.dp)) {
                            Text(t(i.answer.title))
                            Text(if (i.fixed) t("Fixed") else if (i.answer.steps.isEmpty()) java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(i.at))
                                else com.handytools.app.I18n.f("%1\$d of %2\$d steps done", i.done.size, i.answer.steps.size), fontSize = 12.sp, color = Handy.palette.textSecondary)
                        }
                    }
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t(k.title), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton({ kind = null }) { Text(t("Change"), color = HandyColors.Accent) }
            }
            if (k == FixIt.Kind.Appliance) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { FixIt.brands.forEach { b -> HChip(b, selected = brand == b) { brand = b } } }
                OutlinedTextField(typed, { typed = it }, label = { Text(t("Type the code on the display, like 4C")) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters))
                if (typed.isNotBlank()) {
                    val hits = FixIt.codes("$brand $typed").second
                    if (hits.isEmpty()) {
                        Text(t("That code isn't in Tenzy's list yet. The maker's page has every code:"), fontSize = 13.sp, color = Handy.palette.textSecondary)
                        Spacer(Modifier.height(6.dp))
                        HSecondaryButton("Search the maker's fix") { search(com.handytools.app.I18n.f("%@ %@ error code", brand, typed)) }
                    } else hits.forEach { c -> AnswerRow(c.answer) { kept.open(c.answer); open = c.answer } }
                } else FixIt.codes.filter { it.brand == brand }.forEach { c -> AnswerRow(c.answer) { kept.open(c.answer); open = c.answer } }
            } else FixIt.answers(k).forEach { a -> AnswerRow(a) { kept.open(a); open = a } }
        }
    }
}

@Composable
private fun AnswerRow(a: FixIt.Answer, onClick: () -> Unit) {
    HCard(Modifier.fillMaxWidth().padding(bottom = 6.dp), onClick = onClick) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(Color(a.urgency.hex)))
            Spacer(Modifier.width(12.dp))
            Text(t(a.title), modifier = Modifier.weight(1f))
            Text("›", color = Handy.palette.textSecondary, fontSize = 20.sp)
        }
    }
}

@Composable
private fun AnswerCard(a: FixIt.Answer, kept: FixKept, change: Int, onSearch: () -> Unit) {
    val ctx = LocalContext.current
    val item = remember(change, a) { kept.item(a) }
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(t(a.title), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(t(a.urgency.label), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(a.urgency.hex)).padding(horizontal = 8.dp, vertical = 3.dp))
            Text(t(a.meaning))
            if (a.steps.isNotEmpty()) {
                Text(t("What to do"), fontWeight = FontWeight.SemiBold)
                a.steps.forEachIndexed { i, s ->
                    val done = item?.done?.contains(i) == true
                    // A tap ticks the step off, and it stays ticked next time.
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { kept.tick(a, i) }.testTag("fixit-step-$i"), verticalAlignment = Alignment.Top) {
                        Box(Modifier.size(22.dp).clip(CircleShape).background(if (done) HandyColors.Success else HandyColors.Accent), contentAlignment = Alignment.Center) {
                            Text(if (done) "✓" else "${i + 1}", color = HandyColors.OnAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(t(s), color = if (done) Handy.palette.textSecondary else androidx.compose.ui.graphics.Color.Unspecified)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HPrimaryButton(if (item?.fixed == true) "Fixed" else "It's fixed", Modifier.weight(1f).testTag("fixit-fixed"), enabled = item?.fixed != true) { kept.fixed(a) }
                    HSecondaryButton("Share", Modifier.weight(1f)) {
                        com.handytools.app.tools.Share.text(ctx, (listOf(t(a.title), t(a.meaning)) + a.steps.mapIndexed { n, x -> "${n + 1}. ${t(x)}" }).joinToString("\n"))
                    }
                }
            }
            HSecondaryButton("Search for more", onClick = onSearch)
        }
    }
}
