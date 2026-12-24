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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.VideoLibrary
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
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.tools.autoruns.PaperFinds
import com.handytools.app.tools.builder.Chain
import com.handytools.app.tools.builder.ChainRunScreen
import com.handytools.app.tools.builder.ChainStore
import com.handytools.app.tools.builder.ExtraSteps
import com.handytools.app.tools.builder.Kind
import com.handytools.app.tools.builder.SheetStore
import com.handytools.app.tools.builder.kindOf
import com.handytools.app.tools.receipts.ExpenseCheck
import com.handytools.app.tools.receipts.ReceiptExtras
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

/** "The 3 photos", over the jobs for one kind when several kinds came together. */
private fun groupTitle(n: Int, kind: Kind): String = if (n == 1) countLabel(1, kind) else I18n.fmt(when (kind) { Kind.IMAGE -> "The %d photos"; Kind.VIDEO -> "The %d videos"; Kind.AUDIO -> "The %d recordings"; else -> "The %d PDFs" }, n)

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
fun ThumbRow(uris: List<Uri>, out: MutableList<Uri>? = null, named: Boolean = true) {
    val ctx = LocalContext.current; val density = LocalDensity.current
    var seeing by remember { mutableStateOf<Uri?>(null) }
    var all by remember { mutableStateOf(false) }
    seeing?.let { u ->
        com.handytools.app.ui.SolidDialog({ seeing = null }) {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.testTag("thumb-view").padding(HandyTokens.Space12).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                    FilePreview(u)
                    HSecondaryButton("Done") { seeing = null }
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 8.dp; val across = ((maxWidth + gap) / (72.dp + gap)).toInt().coerceAtLeast(if (named) 3 else 1); val side = (maxWidth - gap * (across - 1)) / across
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
                                if (p != null) Image(p.asImageBitmap(), null, Modifier.fillMaxSize().alpha(if (off) 0.3f else 1f), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                                else Icon(when (kind) { Kind.AUDIO -> Icons.Outlined.AudioFile; Kind.VIDEO -> Icons.Outlined.PlayCircle; Kind.PDF -> Icons.Outlined.PictureAsPdf; else -> Icons.Outlined.InsertDriveFile },
                                    null, tint = HandyColors.Accent)
                                if (named && kind != Kind.IMAGE) Text(remember(u) { MediaEngine.displayName(ctx, u) }, Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.62f)).padding(horizontal = 4.dp, vertical = 3.dp),
                                    color = Color.White, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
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

/** One receipt on the check list. [text] is all its words, for the Excel file's other columns. */
class Slip(val from: Uri, val receipt: PaperFinds.Receipt, val text: String, val right: Boolean = false, val out: Boolean = false) {
    /** Held back until the person has looked: no shop, no total, or a tax that can't be. */
    val needsLook: Boolean get() = !right && (receipt.merchant.isBlank() || receipt.total.toDoubleOrNull() == null || receipt.taxOdd || receipt.check || receipt.dateMs == null)
    fun with(r: PaperFinds.Receipt = receipt, right: Boolean = this.right, out: Boolean = this.out) = Slip(from, r, text, right, out)
}

/** What was read from the pictures: [looked] of [of], and what each one is. */
class PileLook {
    val kinds = mutableStateMapOf<Uri, PileKind>()
    val slips = mutableStateListOf<Slip>()
    val cards = mutableStateMapOf<Uri, PaperFinds.Card>()
    /** Photos that are a receipt already on the list. */
    val twice = mutableStateListOf<Uri>()
    var looked by mutableStateOf(0)
    var of by mutableStateOf(0)
    var stopped by mutableStateOf(false)
    var turn by mutableStateOf(0)
    internal var began by mutableStateOf(0L)
    /** How long the whole look took, in seconds, once it's done. */
    var took by mutableStateOf(0.0)
    val done: Boolean get() = looked >= of || stopped
    fun change(at: Int, s: Slip) { slips[at] = s }
    /** The ones the reader never answered for, once it has finished or was stopped. */
    fun unread(of: List<Uri>): List<Uri> = if (!done || of.isEmpty()) emptyList() else of.filter { kinds[it] == PileKind.UNREAD || it !in kinds && (stopped || this.of > 0) }

    internal fun take(u: Uri, s: PaperFinds.Seen) {
        s.card?.let { cards[u] = it }
        kinds[u] = if (s.words == null) PileKind.UNREAD else ManyPlan.kindOf(s.words, s.receipts.isNotEmpty(), s.card != null, s.table)
        s.receipts.forEachIndexed { i, r ->
            fun row(x: PaperFinds.Receipt) = ExpenseCheck.Row(if (x.dated) x.dateMs?.let { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it)) }.orEmpty() else "", x.merchant, x.total.toDoubleOrNull(), x.tax.toDoubleOrNull())
            if (slips.any { o -> o.from != u && (ExpenseCheck.alike(o.receipt.looks, r.looks) && o.receipt.total == r.total || ExpenseCheck.same(row(o.receipt), row(r))) }) twice += u
            else slips += Slip(u, r, s.texts[i])
        }
    }
}

/** Reads the pictures and PDFs in [uris] on the phone, a few at once; each shows as soon as it's read. */
@Composable
fun rememberPileLook(uris: List<Uri>, kinds: Map<Uri, Kind?>): PileLook {
    val ctx = LocalContext.current
    val look = remember(uris) { PileLook() }
    LaunchedEffect(uris, kinds, look.turn, look.stopped) {
        if (look.stopped) return@LaunchedEffect
        val readable = uris.filter { kinds[it] == Kind.IMAGE || kinds[it] == Kind.PDF }.filter { look.kinds[it].let { k -> k == null || k == PileKind.UNREAD } }
        if (readable.isEmpty()) return@LaunchedEffect
        look.looked = 0; look.of = readable.size; look.began = System.currentTimeMillis()
        PaperFinds.readThese(ctx, readable.associateWith { kinds[it] == Kind.PDF }, progress = { d, _ -> look.looked = minOf(d, look.of - 1) }) { u, s -> androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { look.take(u, s) } }
        look.looked = look.of; look.took = (System.currentTimeMillis() - look.began) / 1000.0
        android.util.Log.i("NEWWORK", "NEWWORK|reading ${readable.size} files took %.1f s, %.1f s each".format(Locale.US, look.took, look.took / readable.size))
    }
    return look
}

@Composable
private fun Note(words: String, tag: String = "receipts-note") = Text(words, Modifier.testTag(tag), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)

/**
 * The receipts found, to check, then into the expense sheet or out as an Excel file. The words and steps are the iPhone's
 * (docs/RECEIPTS-JOURNEY.md).
 */
@Composable
fun ReceiptsCard(uris: List<Uri>, look: PileLook) {
    val ctx = LocalContext.current; val openTool = com.handytools.app.LocalOpenTool.current
    val day = remember { SimpleDateFormat("d MMM yyyy", Locale.getDefault()) }
    var fixing by remember { mutableStateOf<Slip?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    var added by remember { mutableStateOf<Set<PaperFinds.Receipt>>(emptySet()) }
    var gone by remember { mutableStateOf<Int?>(null) }
    val list = look.slips.withIndex().filter { it.value.from in uris }.sortedBy { uris.indexOf(it.value.from) }
    val shown = list.filter { !it.value.out }; val ready = shown.filter { !it.value.needsLook }; val toAdd = ready.filter { it.value.receipt !in added }
    val held = shown.size - ready.size
    com.handytools.app.tools.AskForWork(if (!look.done || shown.isEmpty()) null else shown.map { it.value.receipt })
    fun count(n: Int, one: String, many: String) = if (n == 1) I18n.t(one) else I18n.fmt(many, n)
    HCard(Modifier.fillMaxWidth().testTag("receipts-card")) {
        Column(Modifier.padding(HandyTokens.Space16), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            Text(count(if (look.done) shown.size.coerceAtLeast(1) else uris.size, "Read 1 receipt", "Read %d receipts"), style = MaterialTheme.typography.titleLarge)
            Note(I18n.t("Check them, then add to your expense sheet or send as Excel"))
            if (!look.done) {
                Text(I18n.t("Reading photo %1\$d of %2\$d").replace("%1\$d", "${minOf(look.of, look.looked + 1)}").replace("%2\$d", "${look.of}"), Modifier.testTag("pile-reading"), style = MaterialTheme.typography.bodyMedium)
                LookBar(look)
                HTextButton("Stop", Modifier.testTag("receipts-stop")) { look.stopped = true }
            }
            shown.forEachIndexed { i, (at, s) ->
                val r = s.receipt; val on = fixing?.receipt?.photo == r.photo
                Column(Modifier.fillMaxWidth().testTag("receipt-row-$i")) {
                    Row(Modifier.fillMaxWidth().clickable { fixing = if (on) null else s }.padding(vertical = HandyTokens.Space4), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
                        var pic by remember(s.from) { mutableStateOf<Bitmap?>(null) }
                        LaunchedEffect(s.from) { pic = small(ctx, s.from, withContext(Dispatchers.IO) { kindOf(FileArrivals.mimeOf(ctx, s.from), false) }) }
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(Handy.palette.accentSoft)) { pic?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
                        Column(Modifier.weight(1f)) {
                            com.handytools.app.ui.WholeWords(r.merchant.ifBlank { I18n.t("Which shop?") }, style = MaterialTheme.typography.titleSmall, color = if (r.merchant.isBlank()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                            Text(listOfNotNull(r.dateMs?.let { day.format(Date(it))  }, r.tax.takeIf { it.isNotBlank() }?.let { I18n.t("Tax") + " " + it }).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                        }
                        Text(r.total.ifBlank { "?" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        androidx.compose.material3.IconButton({ look.change(at, s.with(out = true)); gone = at; if (on) fixing = null }, Modifier.size(44.dp).testTag("receipt-out-$i")) { Icon(Icons.Outlined.Close, I18n.t("Leave this one out"), Modifier.size(18.dp), tint = Handy.palette.textSecondary) }
                    }
                    com.handytools.app.tools.receipts.CheckDate(r.dateMs == null && !s.right) { d -> look.change(at, s.with(r.copy(dateMs = com.handytools.app.tools.receipts.ReceiptVault.ms(d), dated = true))) }
                    com.handytools.app.tools.receipts.CheckTotal(r.check && !s.right)
                    if (r.taxOdd) Text(I18n.t("The tax is too big for this total. One of the two was read wrong: check them against the receipt."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    if (s.needsLook) Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(false, { look.change(at, s.with(right = true)) }, Modifier.testTag("receipt-right-$i")); Text(I18n.t("It's right"), style = MaterialTheme.typography.bodyMedium) }
                    if (on) Column(verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                        fun put(x: PaperFinds.Receipt) { look.change(at, s.with(x)); fixing = s; said = null }
                        fun money(t: String) = t.filter { c -> c.isDigit() || c == '.' }
                        OutlinedTextField(r.merchant, { put(r.copy(merchant = it)) }, Modifier.fillMaxWidth().testTag("receipt-shop-$i"), singleLine = true, label = { Text(I18n.t("Shop")) })
                        Row(horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                            val keys = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
                            OutlinedTextField(r.total, { put(r.copy(total = money(it), taxOdd = false, check = false)) }, Modifier.weight(1f).testTag("receipt-total-$i"), singleLine = true, label = { Text(I18n.t("Total")) }, keyboardOptions = keys)
                            OutlinedTextField(r.tax, { put(r.copy(tax = money(it), taxOdd = false)) }, Modifier.weight(1f), singleLine = true, label = { Text(I18n.t("Tax")) }, keyboardOptions = keys)
                        }
                        var typed by remember(r.photo) { mutableStateOf(r.dateMs?.let { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it)) }.orEmpty()) }
                        OutlinedTextField(typed, { t -> typed = t; runCatching { java.time.LocalDate.parse(t.trim()).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()?.let { put(r.copy(dateMs = it, dated = true)) } },
                            Modifier.fillMaxWidth(), singleLine = true, label = { Text(I18n.t("Date") + " (2026-12-31)") })
                    }
                }
            }
            if (shown.isNotEmpty() && look.done) Note(I18n.t("Tap anything that isn't right and change it."))
            gone?.let { g -> look.slips.getOrNull(g)?.let { s -> HTextButton("${I18n.t("Put it back")} · ${s.receipt.merchant.ifBlank { I18n.t("Receipt") }}", Modifier.testTag("receipts-undo")) { look.change(g, s.with(out = false)); gone = null } } }
            if (look.done) {
                if (held > 0) Note(count(held, "1 needs a look first. Fix it above, or tick that it's right.", "%d need a look first. Fix them above, or tick that they're right."), "receipts-held")
                val twice = look.twice.count { it in uris }; if (twice > 0) Note(count(twice, "1 photo is the same receipt again. It counts once.", "%d photos are the same receipts again. They count once."), "receipts-twice")
                val unread = uris.count { look.kinds[it] == PileKind.UNREAD || it !in look.kinds }
                val other = uris.count { look.kinds[it].let { k -> k != null && k != PileKind.RECEIPT && k != PileKind.UNREAD } }
                if (other > 0) Note(count(other, "1 photo isn't a receipt, so it's left out.", "%d photos aren't receipts, so they're left out."), "receipts-unread")
                if (unread > 0) Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { Column { Note(count(unread, "1 photo couldn't be read just now.", "%d photos couldn't be read just now.")); ThumbRow(uris.filter { look.kinds[it] == PileKind.UNREAD || it !in look.kinds }, named = false) } }
                    HTextButton("Try again", Modifier.testTag("receipts-try")) { look.stopped = false; look.turn++ } }
                if (list.isEmpty() && unread == 0) Text(I18n.t("No receipts here"), Modifier.testTag("receipts-none"), style = MaterialTheme.typography.titleSmall)
            }
            said?.let { Text(it, Modifier.testTag("receipts-said"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
            if (said != null && toAdd.isEmpty()) HPrimaryButton("Open my sheets", Modifier.testTag("receipts-open-sheet")) { com.handytools.app.tools.builder.BuilderHandoff.openSheets = true; openTool?.invoke("builder") }
            else if (toAdd.isNotEmpty()) HPrimaryButton(count(toAdd.size, "Add 1 to my expense sheet", "Add %d to my expense sheet"), Modifier.testTag("receipts-to-sheet"), enabled = look.done) {
                val these = toAdd.map { it.value.receipt }; val r = PaperFinds.addToSheet(ctx, these); added = added + these
                said = "${r.rows} ${I18n.t(if (r.rows == 1) "receipt added to" else "receipts added to")} “${r.sheet.nameWithoutExtension}”." + (if (r.already > 0) " ${r.already} ${I18n.t("were already in it.")}" else "")
            }
            if (ready.isNotEmpty()) HSecondaryButton(count(ready.size, "Send 1 as Excel", "Send %d as Excel"), Modifier.testTag("receipts-to-excel"), enabled = look.done) {
                val f = ReceiptSheet.excel(ctx, ready.map { it.value })
                if (f != null) com.handytools.app.tools.LookFirst.show(f, SheetStore.XLSX) else said = I18n.t("The Excel file couldn't be made. Try again.")
            }
        }
    }
}

object ReceiptSheet {
    /** These receipts, a row each, with the same columns as the iPhone's. */
    fun table(slips: List<Slip>): List<List<String>> = listOf(ReceiptExtras.HEADER.split(',')) + slips.map { s -> val r = s.receipt
        listOf(ExpenseCheck.dateCell(r.dateMs?.let { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it)) }.orEmpty()), r.merchant.trim(), ExpenseCheck.totalCell(r.total), r.tax, ReceiptExtras.currency(s.text), ReceiptExtras.payment(s.text), ReceiptExtras.category(r.merchant + " " + s.text), ReceiptExtras.number(s.text), "Photo") }
    fun excel(ctx: Context, slips: List<Slip>): File? {
        val bytes = DataGrab.workbook(table(slips), I18n.t("Receipts"), true) ?: return null
        val name = "Receipts " + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".xlsx"
        return runCatching { File(File(ctx.cacheDir, "out").also { it.mkdirs() }, name).also { it.writeBytes(bytes) } }.getOrNull()
    }
}

/** Fills from the left as each one is read, with the time left once one has been. */
@Composable
private fun LookBar(look: PileLook) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(500) } }
    val part = if (look.of == 0) 0f else look.looked.toFloat() / look.of
    com.handytools.app.ui.ThinBar({ part }, Modifier.fillMaxWidth())
    val left = com.handytools.app.tools.audio.AudioMath.timeLeft(part, now - look.began)
    Note(if (left != null) I18n.t("About") + " " + com.handytools.app.tools.audio.AudioMath.clock(left / 1000.0 + 1) + " " + I18n.t("left") else I18n.t("You can pick a job now"))
}

@Composable
private fun Reading(look: PileLook, papers: Boolean = false) {
    Text(I18n.t(if (papers) "Looking at what's in them…" else "Looking for receipts…"), Modifier.testTag("pile-reading"), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
    Text(I18n.t(if (papers) "File %1\$d of %2\$d" else "Reading photo %1\$d of %2\$d").replace("%1\$d", "${minOf(look.of, look.looked + 1)}").replace("%2\$d", "${look.of}"), Modifier.testTag("pile-count"), style = MaterialTheme.typography.titleSmall)
    LookBar(look)
    HTextButton("Stop", Modifier.testTag("pile-stop")) { look.stopped = true }
}

/** What couldn't be read, shown so it's known which, with another go. */
@Composable
internal fun UnreadCard(which: List<Uri>, of: Int, look: PileLook) = HCard(Modifier.fillMaxWidth().testTag("pile-unread")) {
    Column(Modifier.padding(HandyTokens.Space16), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
        Text(if (look.stopped) I18n.fmt("Stopped. %1\$d of %2\$d weren't read.", which.size, of) else I18n.fmt("%1\$d of %2\$d couldn't be read", which.size, of), style = MaterialTheme.typography.titleMedium)
        ThumbRow(which, named = false)
        HPrimaryButton("Try again", Modifier.testTag("pile-try")) { look.stopped = false; look.turn++ }
    }
}

/** A job as a card: what it does, and one line on what comes out. */
@Composable
internal fun JobCard(j: ManyPlan.Job, onClick: () -> Unit) = OptionRow(iconFor(j), j.title, j.line, Modifier.testTag("job-${j.id}"), pro = j.route?.let { com.handytools.app.ui.ToolGate.isPro(it) } == true, onClick = onClick)

private fun iconFor(j: ManyPlan.Job): ImageVector? = when {
    j.id == "receipts" -> Icons.Outlined.ReceiptLong; "pdf" in j.id -> Icons.Outlined.PictureAsPdf; j.id.startsWith("smaller") -> Icons.Outlined.Compress; j.id == "location" -> Icons.Outlined.LocationOff
    j.id == "read" || j.id == "speech" -> Icons.Outlined.TextFields; j.id == "translate" -> Icons.Outlined.Translate; j.id == "joinvideos" -> Icons.Outlined.VideoLibrary; j.id == "soundonly" -> Icons.Outlined.GraphicEq
    j.route == "zipmaker" -> Icons.Outlined.FolderZip
    else -> j.route?.let { com.handytools.app.ui.routeIcon(it) } ?: com.handytools.app.ui.ALL_TOOLS.firstOrNull { it.route == j.route }?.vicon }

/**
 * Several files. What they are is read on the phone straight away and the job for that comes first; everything else that
 * takes several is under it, by kind, and can be tapped at any time.
 */
@Composable
internal fun ManyFiles(all: List<Uri>, onOpenAll: () -> Unit, onOne: (Uri) -> Unit) {
    val ctx = LocalContext.current
    val openTool = com.handytools.app.LocalOpenTool.current
    val out = remember(all) { mutableStateListOf<Uri>() }
    var bad by remember(all) { mutableStateOf<Set<Uri>>(emptySet()) }
    val uris = all.filter { it !in out && it !in bad }
    // From what's in each file, away from the screen (one of them can still be in the cloud).
    var known by remember(all) { mutableStateOf<Map<Uri, Kind?>?>(null) }
    LaunchedEffect(all) {
        // A damaged or empty one is left out of every job, and said.
        val (k, b) = withContext(Dispatchers.IO) { all.associateWith { kindOf(FileArrivals.mimeOf(ctx, it), false) } to all.filter { u -> fault(ctx, u).let { it != null && it != com.handytools.app.tools.DamagedFile.LOCKED } }.toSet() }
        bad = b; known = k
    }
    val kinds = known
    if (kinds == null) {
        Column(Modifier.fillMaxWidth().padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
            ToolHeader(countLabel(all.size, null), I18n.t("Looking at your files…")); LinearProgressIndicator(Modifier.fillMaxWidth()) }
        return
    }
    val look = rememberPileLook(remember(all, bad) { all.filter { it !in bad } }, kinds)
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
    // A result is called what it is: "Receipts 23 Dec 2026", "first and second".
    fun named(c: Chain, list: List<Uri>): Chain = if (c.fileName.isNotBlank()) c else c.copy(fileName = ManyPlan.resultName(c, lead, list.map { MediaEngine.displayName(ctx, it) }, kinds[list.first()]))
    fun go(j: ManyPlan.Job, list: List<Uri>) {
        when {
            j.id == "receipts" -> askedReceipts = true
            j.chain != null -> running = named(j.chain, list) to list
            j.route != null -> { com.handytools.app.tools.ToolInbox.give(ctx, j.route, list); openTool?.invoke(j.route) }
        }
    }
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxWidth().testTag("many-files").verticalScroll(scroll).padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        ToolHeader(if (look.done && lead == PileKind.RECEIPT && papers.size == uris.size && uris.all { look.kinds[it] == PileKind.RECEIPT }) I18n.fmt("%d receipts", uris.size)
            else groups.singleOrNull()?.let { countLabel(uris.size, it.first) } ?: countLabel(uris.size, null), I18n.t("Pick a job. It's done on all of them."))
        ThumbRow(all.filter { it !in bad }, out)
        if (bad.isNotEmpty()) HCard(Modifier.fillMaxWidth().testTag("files-bad")) { Column(Modifier.padding(HandyTokens.Space12), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            Text(if (bad.size == 1) I18n.t("1 file is damaged or empty, so it's left out.") else I18n.fmt("%d files are damaged or empty, so they're left out.", bad.size), style = MaterialTheme.typography.titleSmall)
            bad.forEach { Text(MediaEngine.displayName(ctx, it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) } } }
        if (uris.isEmpty()) return@Column
        // The job for what they are.
        val receipts = lead == PileKind.RECEIPT || askedReceipts
        val led = HashSet<String>()
        // It grows as things are read. Someone already further down keeps their place, so a card never moves from under a finger.
        var tall by remember { mutableStateOf(-1) }; var top by remember { mutableStateOf(0) }
        Column(Modifier.onPlaced { top = it.positionInParent().y.toInt() }.onSizeChanged { if (tall >= 0 && scroll.value > top) scroll.dispatchRawDelta((it.height - tall).toFloat()); tall = it.height }) { when {
            receipts -> { ReceiptsCard(papers, look); led += "receipts" }
            !look.done -> HCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(HandyTokens.Space16), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) { Reading(look, photos.isEmpty()) } }
            look.unread(papers).isNotEmpty() && lead == null -> { UnreadCard(look.unread(papers), papers.size, look) }
            lead == PileKind.CARD -> {
                led += "cards"
                val names = papers.mapNotNull { look.cards[it]?.let { c -> c.name.ifBlank { c.company } } }
                LeadCard(I18n.fmt("Add %d contacts", names.size), names.joinToString(", "), "Check and save them", "lead-cards") { go(ManyPlan.Job("cards", "", "", route = "cards"), photos) }
            }
            lead == PileKind.PRIVATE && photos.isNotEmpty() -> {
                led += "scrubber"
                LeadCard(I18n.t("Hide private details"), I18n.t("These look like IDs or cards. Names, numbers and faces are covered before you send them."), "Hide them", "lead-private") { go(ManyPlan.Job("scrubber", "", "", route = "scrubber"), photos) }
            }
            lead == PileKind.TABLE && photos.isNotEmpty() -> {
                led += "scancsv"
                LeadCard(I18n.t("Copy the table"), I18n.t("Into a spreadsheet, each value under its own heading."), "Copy it", "lead-table") { go(ManyPlan.Job("scancsv", "", "", route = "scancsv"), photos) }
            }
            lead == PileKind.PAGE && photos.size > 1 -> {
                led += "onepdf"
                LeadCard(I18n.t("Make one PDF"), I18n.t("These look like pages. They go into one PDF, in this order."), "Make the PDF", "lead-pdf") { running = named(ManyPlan.ONE_PDF, photos) to photos }
            }
        } }
        // Everything that takes several, by kind.
        val mine = remember { ChainStore.load(ctx) }
        val zip = uris.size > 1
        groups.forEach { (kind, list) ->
            if (kind == null) return@forEach
            if (groups.size > 1) Text(groupTitle(list.size, kind), Modifier.padding(top = HandyTokens.Space8).testTag("group-${kind.name}"), style = MaterialTheme.typography.titleMedium)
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
internal fun LeadCard(title: String, line: String, button: String, tag: String, onClick: () -> Unit) {
    HCard(Modifier.fillMaxWidth().testTag(tag)) {
        Column(Modifier.padding(HandyTokens.Space16), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (line.isNotBlank()) Text(com.handytools.app.I18n.t(line), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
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
