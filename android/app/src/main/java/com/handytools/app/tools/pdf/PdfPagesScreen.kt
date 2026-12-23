package com.handytools.app.tools.pdf

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.PowerToolPage
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/** One page in the new order: which file it comes from, which page, and how far it's turned. Pure. */
data class PageItem(val source: Int, val page: Int, val turn: Int = 0)

object PdfPages {
    fun start(pages: Int, source: Int = 0) = (0 until pages).map { PageItem(source, it) }
    fun move(items: List<PageItem>, from: Int, by: Int): List<PageItem> {
        val to = (from + by).coerceIn(0, items.lastIndex)
        if (to == from) return items
        return items.toMutableList().apply { add(to, removeAt(from)) }
    }
    /** The page at [from] taken out and put in at [to]. */
    fun place(items: List<PageItem>, from: Int, to: Int): List<PageItem> = if (from !in items.indices || to !in items.indices) items else items.toMutableList().apply { add(to, removeAt(from)) }
    fun turn(items: List<PageItem>, i: Int) = items.mapIndexed { j, p -> if (j == i) p.copy(turn = (p.turn + 90) % 360) else p }
    /** Turn every page a quarter clockwise — for a whole PDF scanned sideways. */
    fun turnAll(items: List<PageItem>) = items.map { it.copy(turn = (it.turn + 90) % 360) }
    /** The pages back in their first order: every source in turn, every page, no turns. Rebuilt from the
     *  thumbnail keys so "Undo all" works even after pages were added, moved, turned or dropped. */
    fun original(keys: Collection<Pair<Int, Int>>): List<PageItem> =
        keys.sortedWith(compareBy({ it.first }, { it.second })).map { PageItem(it.first, it.second) }
    /** True when a page has been moved, turned or came from a PDF added later — so the row can say "was page N". */
    fun moved(items: List<PageItem>, i: Int): Boolean { val p = items[i]; return p.source != 0 || p.page != i || p.turn != 0 }

    /** Builds the new PDF from [sources] in [items] order. Pages are copied, not redrawn, so text stays sharp. */
    /** Which of [pages] stand on their heads: read as they are and turned round, the way that gives far more words is the right one. */
    suspend fun upsideDown(sources: List<File>, pages: List<PageItem>, onPage: (Int) -> Unit = {}): Set<Pair<Int, Int>> {
        val rec = com.google.mlkit.vision.text.TextRecognition.getClient(com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS); val out = HashSet<Pair<Int, Int>>()
        try {
            pages.forEachIndexed { k, p ->
                onPage(k); val b = PdfCore.render(sources[p.source], p.page, 1200) ?: return@forEachIndexed
                // Words that stand upright and words that stand on their heads, as the reader sees them. It reads some of the second kind too, so both ways count.
                suspend fun words(turn: Int): Pair<Int, Int> {
                    val lines = runCatching { rec.process(com.google.mlkit.vision.common.InputImage.fromBitmap(b, (p.turn + turn) % 360)).await() }.getOrNull()?.textBlocks.orEmpty().flatMap { it.lines }
                    fun count(l: List<com.google.mlkit.vision.text.Text.Line>) = l.sumOf { x -> x.elements.count { e -> e.text.count { it.isLetter() } >= 3 && e.text.all { it.isLetter() || it in ".,:;'’-!?()" } } }
                    return count(lines.filter { kotlin.math.abs(it.angle) < 45f }) to count(lines.filter { kotlin.math.abs(it.angle) > 135f })
                }
                val now = words(0); val other = words(180); b.recycle()
                val up = (now.first + other.second).toFloat(); val turned = (now.second + other.first).toFloat()
                android.util.Log.i("NEWWORK", "NEWWORK| page ${p.page + 1} as it is $now, turned $other")
                if (standsOnItsHead(up, turned)) out += p.source to p.page
            }
        } finally { rec.close() }
        return out
    }
    fun standsOnItsHead(up: Float, turned: Float) = turned >= 4 && turned > up * 1.5f

    fun build(ctx: Context, sources: List<File>, items: List<PageItem>, out: File): Boolean = runCatching {
        PdfCore.init(ctx)
        val docs = sources.map { PDDocument.load(it) }
        try {
            PDDocument().use { dst ->
                items.forEach { item ->
                    val p = dst.importPage(docs[item.source].getPage(item.page))
                    if (item.turn != 0) p.rotation = (p.rotation + item.turn) % 360
                }
                dst.save(out)
            }
        } finally { docs.forEach { it.close() } }
        true
    }.getOrDefault(false)

    /** One PDF per page, for "split". */
    fun split(ctx: Context, sources: List<File>, items: List<PageItem>, base: String): List<File> = items.mapIndexedNotNull { i, it ->
        val f = PdfCore.out(ctx, "$base - page ${i + 1}.pdf")
        if (build(ctx, sources, listOf(it), f)) f else null
    }
}

@Composable
fun PdfPagesScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sources by remember { mutableStateOf(listOf<File>()) }
    var thumbs by remember { mutableStateOf(mapOf<Pair<Int, Int>, Bitmap?>()) }
    var items by remember { mutableStateOf(listOf<PageItem>()) }
    var name by remember { mutableStateOf("Document") }
    var result by remember { mutableStateOf<File?>(null) }
    var working by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var moving by remember { mutableStateOf<Int?>(null) }

    val inTurn = remember { kotlinx.coroutines.sync.Mutex() }      // several PDFs go in one after another, in order
    fun add(uri: android.net.Uri, first: Boolean) {
        working = true
        scope.launch { inTurn.withLock {
            val f = withContext(Dispatchers.IO) { PdfCore.copyDrawn(ctx, uri) }
            val n = f?.let { PdfCore.pageCount(it) } ?: 0
            if (f == null || n == 0) { note = I18n.t("That PDF couldn't be opened. It may be damaged or locked with a password."); working = false; return@withLock }
            val src = if (first) 0 else sources.size
            val t = withContext(Dispatchers.IO) { (0 until n).associate { (src to it) to PdfCore.render(f, it, 240) } }
            if (first) { sources = listOf(f); thumbs = t; items = PdfPages.start(n); name = PdfCore.name(ctx, uri) }
            else { sources = sources + f; thumbs = thumbs + t; items = items + PdfPages.start(n, src); note = I18n.t("Added") + ": $n " + I18n.t("pages") }
            working = false
        } }
    }
    val more = com.handytools.app.tools.rememberManyFiles(setOf(com.handytools.app.tools.builder.Kind.PDF)) { it.forEach { u -> add(u, false) } }

    PowerToolPage("pdfpages") {
        com.handytools.app.tools.AskBeforeLeaving(result == null && items.isNotEmpty() && !working && items != PdfPages.original(thumbs.keys))
        moving?.let { from ->
            var to by remember(from) { mutableStateOf("") }
            val n = to.trim().toIntOrNull()?.takeIf { it in 1..items.size }
            androidx.compose.material3.AlertDialog(onDismissRequest = { moving = null }, title = { Text(I18n.f("Move page %@ to…", from + 1)) },
                text = { androidx.compose.material3.OutlinedTextField(to, { to = it }, Modifier.fillMaxWidth().testTag("pdfpages-to"), singleLine = true, label = { Text(I18n.f("A place from 1 to %@", items.size)) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)) },
                confirmButton = { androidx.compose.material3.TextButton({ items = PdfPages.place(items, from, n!! - 1); moving = null }, enabled = n != null) { Text(I18n.t("Move")) } },
                dismissButton = { androidx.compose.material3.TextButton({ moving = null }) { Text(I18n.t("Cancel")) } })
        }
        val r = result
        when {
            r != null -> ResultCard(r, "application/pdf", remember(r) { PdfCore.render(r, 0, 900) },
                "${items.size} " + I18n.t("pages") + " · " + r.name) { result = null }
            sources.isEmpty() -> PdfPicker("Choose a PDF, then move, turn or remove its pages.") { add(it, true) }
            else -> {
                val original = remember(thumbs) { PdfPages.original(thumbs.keys) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${items.size} " + I18n.t("pages"), fontSize = 13.sp, color = Handy.palette.textSecondary, modifier = Modifier.weight(1f))
                    if (items != original) Text(I18n.t("Undo all"), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable(onClickLabel = I18n.t("Undo all")) { items = original; note = null }.padding(4.dp).testTag("pdfpages-undo"))
                }
                Spacer(Modifier.size(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HSecondaryButton("Add a PDF", modifier = Modifier.weight(1f)) { more.launch(arrayOf("application/pdf")) }
                    HSecondaryButton("Drop blank pages", modifier = Modifier.weight(1f)) {
                        val before = items.size
                        items = items.filterNot { p -> thumbs[p.source to p.page]?.let { PdfCore.isBlank(it) } ?: false }
                        note = I18n.t("Removed") + " ${before - items.size} " + I18n.t("blank pages")
                    }
                }
                Spacer(Modifier.size(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HSecondaryButton("Reverse the order", modifier = Modifier.weight(1f)) { items = items.reversed() }
                    HSecondaryButton("Turn all", modifier = Modifier.weight(1f)) { items = PdfPages.turnAll(items) }
                }
                Spacer(Modifier.size(6.dp))
                HSecondaryButton(if (working) "Checking which pages are upside down…" else "Fix upside-down pages", enabled = !working, modifier = Modifier.testTag("pdfpages-upside")) {
                    working = true; note = null
                    scope.launch {
                        val now = items; val flips = withContext(Dispatchers.IO) { PdfPages.upsideDown(sources, now) }
                        items = items.map { if (it.source to it.page in flips) it.copy(turn = (it.turn + 180) % 360) else it }; working = false
                        note = if (flips.isEmpty()) "No upside-down pages found." else if (flips.size == 1) "Turned 1 page the right way up." else I18n.f("Turned %@ pages the right way up.", flips.size)
                    }
                }
                note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 6.dp)) }
                items.forEachIndexed { i, p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        val b = thumbs[p.source to p.page]
                        if (b != null) Image(remember(b) { b.asImageBitmap() }, null,
                            Modifier.width(64.dp).height(84.dp).clip(RoundedCornerShape(6.dp)).border(1.dp, Handy.palette.border, RoundedCornerShape(6.dp)).rotate(p.turn.toFloat()))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            // Tap the number to send the page straight to another place: in a long file, one step at a time is no way to go.
                            Text("${I18n.t("Page")} ${i + 1}" + if (items.size > 3) "  ⇅" else "", Modifier.clickable(items.size > 1, onClickLabel = I18n.t("Move to…")) { moving = i }.padding(vertical = 6.dp).testTag("pdfpages-place-$i"), fontSize = 16.sp, color = MaterialTheme.colorScheme.onBackground)
                            if (PdfPages.moved(items, i)) Text(
                                I18n.t("was page") + " ${p.page + 1}" + if (p.turn != 0) " · ${p.turn}°" else "",
                                fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.testTag("pdfpages-was-$i"))
                        }
                        Ctl("↑", "Move up") { items = PdfPages.move(items, i, -1) }
                        Ctl("↓", "Move down") { items = PdfPages.move(items, i, 1) }
                        Ctl("⟳", "Turn") { items = PdfPages.turn(items, i) }
                        if (items.size > 1) Ctl("✕", "Remove") { items = items.filterIndexed { j, _ -> j != i } }
                    }
                }
                Spacer(Modifier.size(12.dp))
                HPrimaryButton(if (working) "Working…" else "Make the new PDF", enabled = !working && items.isNotEmpty(), modifier = Modifier.testTag("pdfpages-make")) {
                    working = true
                    scope.launch {
                        val out = PdfCore.out(ctx, "$name (organized).pdf")
                        val ok = withContext(Dispatchers.IO) { PdfPages.build(ctx, sources, items, out) }
                        working = false
                        if (ok) result = out else note = I18n.t("Couldn't make the PDF. Try again.")
                    }
                }
                Spacer(Modifier.size(8.dp))
                if (items.size > 1) HSecondaryButton("Split into one PDF per page") {
                    working = true
                    scope.launch {
                        val files = withContext(Dispatchers.IO) { PdfPages.split(ctx, sources, items, name) }
                        working = false
                        if (files.isNotEmpty()) com.handytools.app.tools.LookFirst.show(files, "application/pdf")
                    }
                }
            }
        }
    }
}

@Composable
private fun Ctl(symbol: String, label: String, onClick: () -> Unit) {
    Text(symbol, fontSize = 18.sp, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(44.dp).clickable(onClickLabel = I18n.t(label), onClick = onClick).padding(top = 10.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}
