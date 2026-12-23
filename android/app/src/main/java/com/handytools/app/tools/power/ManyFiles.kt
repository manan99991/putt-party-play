package com.handytools.app.tools.power

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.tools.autoruns.PaperFinds
import com.handytools.app.tools.builder.Chain
import com.handytools.app.tools.builder.ChainRunScreen
import com.handytools.app.tools.builder.ChainStore
import com.handytools.app.tools.builder.ExtraSteps
import com.handytools.app.tools.builder.Kind
import com.handytools.app.tools.builder.SheetStore
import com.handytools.app.tools.builder.TextTidy
import com.handytools.app.tools.builder.kindOf
import com.handytools.app.tools.receipts.ExpenseCheck
import com.handytools.app.tools.scancsv.DataGrab
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HandyTokens
import com.handytools.app.ui.ToolHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** "4 photos", "3 PDFs": how many of what. */
fun countLabel(n: Int, kind: Kind?): String = "$n " + I18n.t(when (kind) {
    Kind.IMAGE -> if (n == 1) "photo" else "photos"; Kind.VIDEO -> if (n == 1) "video" else "videos"
    Kind.AUDIO -> if (n == 1) "recording" else "recordings"; Kind.PDF -> if (n == 1) "PDF" else "PDFs"; else -> if (n == 1) "file" else "files" })

/** A small picture of a file: the photo, a video's frame, a PDF's first page. Null for a kind that has none. */
private suspend fun small(ctx: Context, u: Uri, kind: Kind?): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        when (kind) {
            Kind.IMAGE -> com.handytools.app.SafeBitmap.decode(ctx, u, 240)
            Kind.VIDEO -> MediaEngine.videoFrame(ctx, u)?.let { Bitmap.createScaledBitmap(it, 240, maxOf(1, 240 * it.height / maxOf(1, it.width)), true) }
            Kind.PDF -> DocEngine.loadPage(ctx, u, true, 0)?.let { Bitmap.createScaledBitmap(it, 240, maxOf(1, 240 * it.height / maxOf(1, it.width)), true) }
            else -> null
        }
    }.getOrNull()
}

/**
 * A small picture of each file. Tap one to see it full size. With [out], each has a tick: tap it to leave that one out, or
 * drag a finger across several.
 */
@Composable
fun ThumbRow(uris: List<Uri>, out: MutableList<Uri>? = null) {
    val ctx = LocalContext.current; val density = LocalDensity.current
    var seeing by remember { mutableStateOf<Uri?>(null) }
    var all by remember { mutableStateOf(false) }
    seeing?.let { u ->
        androidx.compose.ui.window.Dialog({ seeing = null }) {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.testTag("thumb-view").padding(HandyTokens.Space12).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                    FilePreview(u)
                    HSecondaryButton("Done") { seeing = null }
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 8.dp; val across = ((maxWidth + gap) / (72.dp + gap)).toInt().coerceAtLeast(3); val side = (maxWidth - gap * (across - 1)) / across
        val shown = if (all || uris.size <= across * 2) uris else uris.take(across * 2)
        val step = with(density) { (side + gap).toPx() }
        fun at(x: Float, y: Float): Uri? = shown.getOrNull((y / step).toInt() * across + (x / step).toInt().coerceIn(0, across - 1))
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            Column(Modifier.testTag("thumbs").then(if (out == null) Modifier else Modifier.pointerInput(shown, across) {
                var leave = true; var last: Uri? = null; var y = 0f
                detectHorizontalDragGestures(onDragStart = { p -> y = p.y; at(p.x, p.y)?.let { u -> leave = u !in out; last = null } }) { c, _ ->
                    y = c.position.y
                    val u = at(c.position.x, y)
                    if (u != null && u != last) { last = u; if (leave) { if (u !in out && uris.size - out.size > 1) out.add(u) } else out.remove(u) }
                }
            }), verticalArrangement = Arrangement.spacedBy(gap)) {
                shown.chunked(across).forEachIndexed { r, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        row.forEachIndexed { c, u ->
                            val n = r * across + c
                            var kind by remember(u) { mutableStateOf<Kind?>(null) }
                            var pic by remember(u) { mutableStateOf<Bitmap?>(null) }
                            LaunchedEffect(u) { kind = withContext(Dispatchers.IO) { kindOf(FileArrivals.mimeOf(ctx, u), false) }; pic = small(ctx, u, kind) }
                            val off = out != null && u in out
                            Box(Modifier.size(side).clip(RoundedCornerShape(12.dp)).background(Handy.palette.accentSoft).clickable { seeing = u }.testTag("thumb-$n")
                                .semantics { contentDescription = I18n.t("File") + " ${n + 1}" }, contentAlignment = Alignment.Center) {
                                val p = pic
                                if (p != null) Image(p.asImageBitmap(), null, Modifier.fillMaxSize().alpha(if (off) 0.3f else 1f), contentScale = ContentScale.Crop)
                                else Icon(when (kind) { Kind.AUDIO -> Icons.Outlined.AudioFile; Kind.VIDEO -> Icons.Outlined.PlayCircle; Kind.PDF -> Icons.Outlined.PictureAsPdf; else -> Icons.Outlined.InsertDriveFile },
                                    null, tint = HandyColors.Accent)
                                if (out != null) Box(Modifier.align(Alignment.TopEnd).size(44.dp).clickable { if (off) out.remove(u) else if (uris.size - out.size > 1) out.add(u) }.testTag("thumb-tick-$n")
                                    .semantics { contentDescription = I18n.t(if (off) "Left out. Tap to use it." else "In use. Tap to leave it out.") }, contentAlignment = Alignment.TopEnd) {
                                    Box(Modifier.padding(5.dp).size(22.dp).clip(CircleShape).background(if (off) Color.Black.copy(alpha = 0.45f) else HandyColors.Accent).border(1.5.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
                                        if (!off) Icon(Icons.Outlined.Check, null, Modifier.size(15.dp), tint = HandyColors.OnAccent)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (shown.size < uris.size) HTextButton("${I18n.t("Show all")} · ${uris.size}", Modifier.testTag("thumbs-all")) { all = true }
        }
    }
}

/** What was read from the pictures: [looked] of [of], and what each one is. */
class PileLook {
    val kinds = mutableStateMapOf<Uri, PileKind>()
    val receipts = mutableStateMapOf<Uri, PaperFinds.Receipt>()
    val cards = mutableStateMapOf<Uri, PaperFinds.Card>()
    var looked by mutableStateOf(0)
    var of by mutableStateOf(0)
    val done: Boolean get() = looked >= of
}

/** Reads the pictures and PDFs in [uris] on the phone, a few at once; each shows as soon as it's read. */
@Composable
fun rememberPileLook(uris: List<Uri>, kinds: Map<Uri, Kind?>): PileLook {
    val ctx = LocalContext.current
    val look = remember(uris) { PileLook() }
    LaunchedEffect(uris, kinds) {
        val readable = uris.filter { kinds[it] == Kind.IMAGE || kinds[it] == Kind.PDF }.filter { it !in look.kinds }
        if (readable.isEmpty()) return@LaunchedEffect
        look.of = readable.size
        PaperFinds.readThese(ctx, readable.associateWith { kinds[it] == Kind.PDF }, progress = { d, _ -> look.looked = d }) { u, text, receipt, card ->
            receipt?.let { look.receipts[u] = it }; card?.let { look.cards[u] = it }
            look.kinds[u] = ManyPlan.kindOf(text, receipt != null, card != null)
        }
        look.looked = look.of
    }
    return look
}

/** The receipts found, to check, then into the expense sheet or out as an Excel file. */
@Composable
fun ReceiptsCard(uris: List<Uri>, look: PileLook) {
    val ctx = LocalContext.current
    val day = remember { SimpleDateFormat("d MMM yyyy", Locale.getDefault()) }
    var fixing by remember { mutableStateOf<Uri?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    val found = uris.mapNotNull { u -> look.receipts[u]?.let { u to it } }
    val none = uris.filter { it in look.kinds && it !in look.receipts }
    HCard(Modifier.fillMaxWidth().testTag("receipts-card")) {
        Column(Modifier.padding(HandyTokens.Space16), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            Text(if (uris.size == 1) I18n.t("Read this receipt") else I18n.fmt("Read %d receipts", if (look.done && found.isNotEmpty()) found.size else uris.size), style = MaterialTheme.typography.titleLarge)
            if (!look.done) Reading(look)
            found.forEachIndexed { i, (u, r) ->
                Column(Modifier.fillMaxWidth().testTag("receipt-row-$i")) {
                    Row(Modifier.fillMaxWidth().clickable { fixing = if (fixing == u) null else u }.padding(vertical = HandyTokens.Space8), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.merchant.ifBlank { I18n.t("Which shop?") }, style = MaterialTheme.typography.titleSmall)
                            Text(listOfNotNull(r.dateMs?.let { day.format(Date(it)) }, r.tax.takeIf { it.isNotBlank() }?.let { I18n.t("Tax") + " " + it }).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                        }
                        Text(r.total, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    if (fixing == u) Row(horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                        OutlinedTextField(r.merchant, { look.receipts[u] = r.copy(merchant = it); said = null }, Modifier.weight(1.6f), singleLine = true, label = { Text(I18n.t("Shop")) })
                        OutlinedTextField(r.total, { look.receipts[u] = r.copy(total = it.filter { c -> c.isDigit() || c == '.' }); said = null }, Modifier.weight(1f), singleLine = true, label = { Text(I18n.t("Total")) },
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                    }
                }
            }
            if (found.isNotEmpty() && look.done) Text(I18n.t("Tap a row to correct it."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            if (look.done && none.isNotEmpty()) Text(if (found.isEmpty()) I18n.t("No total could be read in these. A flat, bright photo of the whole receipt works best.")
                else I18n.fmt("No total could be read in %d of them.", none.size), Modifier.testTag("receipts-unread"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            if (found.isNotEmpty()) {
                HPrimaryButton("Add to my expense sheet", Modifier.testTag("receipts-to-sheet"), enabled = look.done) {
                    val r = PaperFinds.addToSheet(ctx, found.map { it.second })
                    said = I18n.fmt("%d added to %@.", r.rows, r.sheet.nameWithoutExtension) + (if (r.already > 0) " " + I18n.fmt("%d were in it already.", r.already) else "")
                }
                HSecondaryButton("Send as Excel", Modifier.testTag("receipts-to-excel"), enabled = look.done) {
                    val f = ReceiptSheet.excel(ctx, found.map { it.second })
                    if (f != null) com.handytools.app.tools.LookFirst.show(f, SheetStore.XLSX) else said = I18n.t("That sheet couldn't be made. Please try again.")
                }
            }
            said?.let { Text(it, Modifier.testTag("receipts-said"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
        }
    }
}

object ReceiptSheet {
    /** These receipts, a row each, as an Excel file. */
    fun excel(ctx: Context, receipts: List<PaperFinds.Receipt>): File? {
        var csv = ""
        receipts.forEach { r -> csv = TextTidy.mergedList(csv, TextTidy.expenseRow(r.dateMs, r.merchant, r.total, r.tax)) }
        val rows = csv.lines().filter { it.isNotBlank() }.map { ExpenseCheck.fields(it) }
        val bytes = DataGrab.workbook(rows, I18n.t("Receipts"), rows.size > 1) ?: return null
        val name = "Receipts " + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".xlsx"
        return runCatching { File(File(ctx.cacheDir, "out").also { it.mkdirs() }, name).also { it.writeBytes(bytes) } }.getOrNull()
    }
}

@Composable
private fun Reading(look: PileLook) {
    Text("${I18n.t("Reading")} ${minOf(look.of, look.looked + 1)} ${I18n.t("of")} ${look.of}", Modifier.testTag("pile-reading"), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
    LinearProgressIndicator(progress = { if (look.of == 0) 0f else look.looked.toFloat() / look.of }, Modifier.fillMaxWidth())
}

/** A job as a card: what it does, and one line on what comes out. */
@Composable
private fun JobCard(j: ManyPlan.Job, onClick: () -> Unit) = OptionRow(iconFor(j), j.title, j.line, Modifier.testTag("job-${j.id}"), onClick = onClick)

private fun iconFor(j: ManyPlan.Job): ImageVector? = com.handytools.app.ui.ALL_TOOLS.firstOrNull { it.route == j.route }?.vicon

/**
 * Several files. What they are is read on the phone straight away and the job for that comes first; everything else that
 * takes several is under it, by kind, and can be tapped at any time.
 */
@Composable
internal fun ManyFiles(all: List<Uri>, onOpenAll: () -> Unit, onOne: (Uri) -> Unit) {
    val ctx = LocalContext.current
    val openTool = com.handytools.app.LocalOpenTool.current
    val out = remember(all) { mutableStateListOf<Uri>() }
    val uris = all.filter { it !in out }
    // From what's in each file, away from the screen (one of them can still be in the cloud).
    var known by remember(all) { mutableStateOf<Map<Uri, Kind?>?>(null) }
    LaunchedEffect(all) { known = withContext(Dispatchers.IO) { all.associateWith { kindOf(FileArrivals.mimeOf(ctx, it), false) } } }
    val kinds = known
    if (kinds == null) {
        Column(Modifier.fillMaxWidth().padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
            ToolHeader(countLabel(all.size, null), I18n.t("Looking at your files…")); LinearProgressIndicator(Modifier.fillMaxWidth()) }
        return
    }
    val look = rememberPileLook(all, kinds)
    var running by remember { mutableStateOf<Pair<Chain, List<Uri>>?>(null) }
    var askedReceipts by remember { mutableStateOf(false) }
    running?.let { (c, list) ->
        androidx.activity.compose.BackHandler { running = null }
        ChainRunScreen(c, initialKind = kinds[list.first()] ?: Kind.IMAGE, initialMany = list) { running = null }
        return
    }
    val photos = uris.filter { kinds[it] == Kind.IMAGE }
    val papers = uris.filter { kinds[it] == Kind.IMAGE || kinds[it] == Kind.PDF }
    val groups = listOf(Kind.IMAGE, Kind.VIDEO, Kind.AUDIO, Kind.PDF, null).mapNotNull { k -> uris.filter { kinds[it] == k }.takeIf { it.isNotEmpty() }?.let { k to it } }
    val lead = if (papers.size * 2 >= uris.size) ManyPlan.lead(papers.mapNotNull { look.kinds[it] }, papers.size) else null
    fun go(j: ManyPlan.Job, list: List<Uri>) {
        when {
            j.id == "receipts" -> askedReceipts = true
            j.chain != null -> running = j.chain to list
            j.route != null -> { com.handytools.app.tools.ToolInbox.give(ctx, j.route, list); openTool?.invoke(j.route) }
        }
    }
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxWidth().testTag("many-files").verticalScroll(scroll).padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        ToolHeader(groups.singleOrNull()?.let { countLabel(uris.size, it.first) } ?: countLabel(uris.size, null), I18n.t("Pick a job. It's done on all of them."))
        ThumbRow(all, out)
        // The job for what they are.
        val receipts = lead == PileKind.RECEIPT || askedReceipts
        val led = HashSet<String>()
        // It grows as things are read. Someone already further down keeps their place, so a card never moves from under a finger.
        var tall by remember { mutableStateOf(-1) }; var top by remember { mutableStateOf(0) }
        Column(Modifier.onPlaced { top = it.positionInParent().y.toInt() }.onSizeChanged { if (tall >= 0 && scroll.value > top) scroll.dispatchRawDelta((it.height - tall).toFloat()); tall = it.height }) { when {
            receipts -> { ReceiptsCard(papers, look); led += "receipts" }
            !look.done -> HCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(HandyTokens.Space16), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) { Reading(look) } }
            lead == PileKind.CARD -> {
                led += "cards"
                val names = papers.mapNotNull { look.cards[it]?.let { c -> c.name.ifBlank { c.company } } }
                LeadCard(I18n.fmt("Add %d contacts", names.size), names.joinToString(", "), "Check and save them", "lead-cards") { go(ManyPlan.Job("cards", "", "", route = "cards"), photos) }
            }
            lead == PileKind.PRIVATE && photos.isNotEmpty() -> {
                led += "scrubber"
                LeadCard(I18n.t("Hide private details"), I18n.t("These look like IDs or cards. Names, numbers and faces are covered before you send them."), "Hide them", "lead-private") { go(ManyPlan.Job("scrubber", "", "", route = "scrubber"), photos) }
            }
            lead == PileKind.PAGE && photos.size > 1 -> {
                led += "onepdf"
                LeadCard(I18n.t("Make one PDF"), I18n.t("These look like pages. They go into one PDF, in this order."), "Make the PDF", "lead-pdf") { running = ManyPlan.ONE_PDF to photos }
            }
        } }
        // Everything that takes several, by kind.
        val mine = remember { ChainStore.load(ctx) }
        val zip = uris.size > 1
        groups.forEach { (kind, list) ->
            if (kind == null) return@forEach
            if (groups.size > 1) Text(countLabel(list.size, kind), Modifier.padding(top = HandyTokens.Space8).testTag("group-${kind.name}"), style = MaterialTheme.typography.titleMedium)
            val own = ManyPlan.own(kind, mine).filter { ExtraSteps.unavailable(ctx, it.chain!!) == null }
            if (own.isNotEmpty()) { Text(I18n.t("My tools"), style = MaterialTheme.typography.titleSmall, color = Handy.palette.textSecondary); own.forEach { j -> JobCard(j) { go(j, list) } } }
            val jobs = ManyPlan.jobs(kind).filter { it.id !in led && (list.size > 1 || !it.id.startsWith("join")) && (it.chain == null || it.chain.steps.isEmpty() || ExtraSteps.unavailable(ctx, it.chain) == null) }
            val tools = ManyPlan.tools(kind).filter { it.route !in led && !(it.route == "zipmaker" && groups.size > 1) }
            jobs.forEach { j -> JobCard(j) { go(j, list) } }
            tools.filter { !it.inTurn }.forEach { j -> JobCard(j) { go(j, list) } }
            val turns = tools.filter { it.inTurn }
            if (turns.isNotEmpty()) Fold(I18n.t("Tools that take them one after another"), "turns-${kind.name}") { turns.forEach { j -> JobCard(j) { go(j, list) } } }
        }
        if (zip && (groups.size > 1 || groups[0].first == null)) JobCard(ManyPlan.Job("zipmaker", "Zip files together", "One file with all of them in it", route = "zipmaker")) { go(ManyPlan.Job("zipmaker", "", "", route = "zipmaker"), uris) }
        OpenFirstRow("See each one here") { FileArrivals.uris = all; onOpenAll() }
        OptionRow(Icons.Outlined.Share, "Share or save them all", "Send them on together", Modifier.testTag("file-share-all")) { shareAll(ctx, uris) }
        Fold(I18n.t("Each file"), "each-file") {
            all.forEachIndexed { i, u ->
                var meta by remember(u) { mutableStateOf<FileViewer.Meta?>(null) }
                LaunchedEffect(u) { meta = withContext(Dispatchers.IO) { runCatching { FileViewer.probe(ctx, u) }.getOrNull() } }
                OptionRow(Icons.Outlined.InsertDriveFile, meta?.name ?: u.lastPathSegment ?: I18n.t("File"), meta?.let { it.typeLabel + " · " + FileViewer.humanSize(it.size) } ?: "Open it and everything for it",
                    Modifier.testTag("file-each-$i")) { onOne(u) }
            }
        }
    }
}

@Composable
private fun LeadCard(title: String, line: String, button: String, tag: String, onClick: () -> Unit) {
    HCard(Modifier.fillMaxWidth().testTag(tag)) {
        Column(Modifier.padding(HandyTokens.Space16), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (line.isNotBlank()) Text(line, style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
            HPrimaryButton(button, Modifier.testTag("$tag-go")) { onClick() }
        }
    }
}

/** A closed row that opens what's under it. */
@Composable
private fun Fold(title: String, tag: String, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    HCard(Modifier.fillMaxWidth().testTag(tag), onClick = { open = !open }) {
        Row(Modifier.fillMaxWidth().padding(HandyTokens.Space16), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.width(HandyTokens.Space8))
            Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = Handy.palette.textSecondary)
        }
    }
    if (open) content()
}
