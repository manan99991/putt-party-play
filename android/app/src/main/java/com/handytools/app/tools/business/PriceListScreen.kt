package com.handytools.app.tools.business

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.tools.invoice.InvoiceStore
import com.handytools.app.tools.pdf.PdfCore
import com.handytools.app.ui.HCard
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Price List (the iPhone's Business tab tool): what you sell or charge, with prices, in one place. Send a clean PDF to
 * a customer — previewed first — and pick from the list in Invoices & Quotes so nothing is typed twice.
 */
@OptIn(ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PriceListScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf(PriceListStore.load(ctx)) }
    var symbol by remember { mutableStateOf(PriceListStore.symbol(ctx)) }
    var name by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("") }
    var group by remember { mutableStateOf("") }
    var unitsOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<PriceList.Item?>(null) }
    var note by remember { mutableStateOf("") }
    var pdf by remember { mutableStateOf<File?>(null) }
    var page by remember { mutableStateOf<Bitmap?>(null) }
    var asking by remember { mutableStateOf<String?>(null) }
    val from = remember { InvoiceStore.from(ctx) }
    val canSave = name.isNotBlank() && Mileage.number(price) > 0

    fun changed(list: List<PriceList.Item>) { PriceListStore.save(ctx, list); items = list; pdf = null; page = null }

    PowerToolPage("pricelist") {
        com.handytools.app.tools.AskForWork(listOf(name, price).takeIf { l -> l.any { it.isNotBlank() } })
        PriceReadCard(items, symbol) { changed(it) }
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text(I18n.t(if (editing == null) "Add an item" else "Change this item"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(I18n.t("What — e.g. Faucet repair, Logo design")) }, modifier = Modifier.fillMaxWidth().testTag("price-name"))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(symbol, { symbol = it.take(3); PriceListStore.setSymbol(ctx, symbol) }, singleLine = true, label = { com.handytools.app.ui.WholeWords(I18n.t("Symbol"), style = androidx.compose.material3.LocalTextStyle.current, maxLines = 1) }, modifier = Modifier.width(96.dp))
                    OutlinedTextField(price, { price = it }, singleLine = true, label = { Text(I18n.t("Price")) }, modifier = Modifier.width(104.dp).testTag("price-price"),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    Column(Modifier.weight(1f)) {
                        HTextButton(if (unit.isBlank()) I18n.t("Unit") else I18n.t(unit)) { unitsOpen = true }
                        DropdownMenu(unitsOpen, { unitsOpen = false }, containerColor = com.handytools.app.tools.menuGround()) {
                            DropdownMenuItem(text = { Text(I18n.t("No unit")) }, onClick = { unit = ""; unitsOpen = false })
                            PriceList.units.forEach { u -> DropdownMenuItem(text = { Text(I18n.t(u)) }, onClick = { unit = u; unitsOpen = false }) }
                        }
                    }
                }
                OutlinedTextField(group, { group = it }, singleLine = true, label = { Text(I18n.t("Group (optional), e.g. Repairs")) }, modifier = Modifier.fillMaxWidth().testTag("price-group"))
                val groups = items.mapNotNull { it.group }.toSet().sorted()
                if (groups.isNotEmpty()) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    groups.forEach { g -> com.handytools.app.ui.HChip(g, group == g) { group = g } }
                }
                Spacer(Modifier.height(6.dp))
                HPrimaryButton(if (editing == null) "Add to list" else "Save", enabled = canSave, modifier = Modifier.testTag("price-add")) {
                    val e = editing; val heading = group.trim().ifEmpty { null }
                    if (e != null) changed(items.map { if (it.id == e.id) e.copy(name = name.trim(), price = Mileage.number(price), unit = unit, group = heading) else it })
                    else changed(items + PriceList.Item(PriceListStore.newId(), name.trim(), Mileage.number(price), unit, heading))
                    // The group stays: the next thing is mostly in the same one.
                    editing = null; name = ""; price = ""; unit = ""
                }
                if (editing != null) HTextButton(I18n.t("Cancel")) { editing = null; name = ""; price = ""; unit = ""; group = "" }
            }
        }
        if (items.isEmpty()) {
            Text(I18n.t("Your list is empty. Add what you charge — each, per hour or per visit — and send it as a PDF."),
                fontSize = 13.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 12.dp))
            com.handytools.app.ui.ExampleCard("A clean one-page price list with your business name — and each item a tap away on an invoice.") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Faucet repair (each)" to 120.0, "Call-out (per visit)" to 65.0, "Labor (per hour)" to 85.0).forEach { (n, p) ->
                        Row { Text(I18n.t(n), fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f)); Text(PriceList.money(p, symbol), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground) }
                    }
                }
            }
        } else {
            HCard(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(I18n.f("Your list (%d)", items.size), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                    PriceList.grouped(items).forEach { (g, inGroup) ->
                      if (g.isNotEmpty()) Text(g, fontWeight = FontWeight.Bold, color = com.handytools.app.ui.HandyColors.Accent, modifier = Modifier.padding(top = 6.dp))
                      inGroup.forEach { i ->
                        Row(Modifier.fillMaxWidth().combinedClickable(onClick = { editing = i; name = i.name; price = String.format(Locale.US, "%.2f", i.price).removeSuffix(".00"); unit = i.unit; group = i.group ?: ""; asking = null },
                            onLongClick = { asking = i.id }).padding(vertical = 6.dp).testTag("price-item-${i.name}"), verticalAlignment = Alignment.CenterVertically) {
                            Text(i.label, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f), maxLines = 2)
                            Text(PriceList.money(i.price, symbol), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                        }
                        if (asking == i.id) Row {
                            HTextButton(I18n.t("Delete")) { PriceListStore.remove(ctx, i); items = PriceListStore.load(ctx); pdf = null; page = null; asking = null }
                            HTextButton(I18n.t("Keep it")) { asking = null }
                        }
                      }
                    }
                    Text(I18n.t("Tap an item to change it; touch and hold to delete."), fontSize = 11.sp, color = Handy.palette.textSecondary)
                }
            }
        }
        PriceSheetCard(items, symbol) { changed(it) }
        if (items.isNotEmpty()) {
            HCard(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(I18n.t("Send to a customer"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                    OutlinedTextField(note, { note = it; pdf = null; page = null }, label = { Text(I18n.t("A note at the bottom (optional) — e.g. Prices valid until March")) },
                        modifier = Modifier.fillMaxWidth(), maxLines = 3)
                    Spacer(Modifier.height(8.dp))
                    val f = pdf
                    if (f == null) HSecondaryButton("Make PDF", Modifier.testTag("price-make")) {
                        scope.launch {
                            val made = withContext(Dispatchers.IO) { PriceListStore.pdf(ctx, items, from, note) }
                            page = made?.let { withContext(Dispatchers.IO) { PdfCore.render(it, 0, 900) } }; pdf = made
                        }
                    } else {
                        // The page as the customer will see it, before it's sent.
                        page?.let { b -> Image(remember(b) { b.asImageBitmap() }, I18n.t("Preview"), contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, Handy.palette.border, RoundedCornerShape(10.dp)).testTag("price-preview")) }
                        Spacer(Modifier.height(8.dp))
                        HPrimaryButton("Send", modifier = Modifier.testTag("price-send")) { Share.file(ctx, f, "application/pdf") }
                    }
                    if (from.isBlank()) Text(I18n.t("Your business name goes at the top: type it once in Invoices & Quotes."), fontSize = 11.sp, color = Handy.palette.textSecondary)
                }
            }
        }
        Text(I18n.t("Stays on your phone. Nothing is uploaded."), fontSize = 11.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 8.dp))
    }
}

/** All prices at once, and the list as a spreadsheet, out and in (twin of iOS PriceSheetCard). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PriceSheetCard(items: List<PriceList.Item>, symbol: String, changed: (List<PriceList.Item>) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var percent by remember { mutableStateOf("") }
    var round by remember { mutableStateOf(PriceRound.CENTS) }
    var group by remember { mutableStateOf<String?>(null) }
    var before by remember { mutableStateOf<List<PriceList.Item>?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val by = com.handytools.app.tools.Amount.parse(percent.replace("-", "").replace("%", "").replace("+", ""))?.let { if (percent.contains("-")) -it else it }?.takeIf { it != 0.0 && it > -100 && it <= 1000 }
    val pick = com.handytools.app.tools.rememberLineFiles { u ->
        if (u == null) return@rememberLineFiles
        scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(u)?.use { s ->
                val b = s.readBytes()
                if (b.size >= 2 && (b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte() || b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte())) String(b, Charsets.UTF_16)
                else String(b, Charsets.UTF_8).let { t -> if (t.contains('\uFFFD')) String(b, charset("windows-1252")) else t }
            } }.getOrNull() }
            if (text == null) { note = "That file couldn't be opened. Save it as CSV and try again."; return@launch }
            val r = PriceSheet.read(text) { PriceListStore.newId() }
            if (r.items.isEmpty()) { note = "No names with prices in that file. It needs a column with names and one with prices."; return@launch }
            before = items; changed(PriceListStore.join(items, r.items))
            note = I18n.f("%d items brought in.", r.items.size) + if (r.left > 0) " " + I18n.f("%d rows had no name or no price and were left out.", r.left) else ""
        }
    }
    HCard(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (items.isNotEmpty()) {
                Text(I18n.t("Change all prices"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(percent, { percent = it }, singleLine = true, placeholder = { Text(I18n.t("+5 or -10")) }, modifier = Modifier.width(140.dp).testTag("price-percent"),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text))
                    Text("%", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                }
                val groups = PriceList.grouped(items).map { it.first }
                if (groups.size > 1) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    com.handytools.app.ui.HChip("Everything", group == null) { group = null }
                    groups.forEach { g -> com.handytools.app.ui.HChip(if (g.isEmpty()) "No group" else g, group == g) { group = g } }
                }
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PriceRound.values().forEach { r -> com.handytools.app.ui.HChip(r.title, round == r) { round = r } }
                }
                if (by != null) {
                    val new = PriceSheet.changed(items, by, round, group); val moved = items.zip(new).filter { (a, b) -> a.price != b.price }
                    // What changes, shown before anything is changed.
                    moved.take(4).forEach { (a, b) -> Row(Modifier.fillMaxWidth()) {
                        Text(a.name, Modifier.weight(1f), maxLines = 1, color = MaterialTheme.colorScheme.onBackground)
                        Text(PriceList.money(a.price, symbol), color = Handy.palette.textSecondary, textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
                        Text("  " + PriceList.money(b.price, symbol), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                    } }
                    HPrimaryButton(I18n.f("Change %d prices", moved.size), enabled = moved.isNotEmpty(), modifier = Modifier.testTag("price-change")) { before = items; changed(new); percent = "" }
                }
                before?.let { b -> HTextButton(I18n.t("Put the old prices back"), Modifier.testTag("price-undo")) { changed(b); before = null } }
            }
            Text(I18n.t("Spreadsheet"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HSecondaryButton("Bring one in", Modifier.weight(1f).testTag("price-import")) { pick.launch(arrayOf("text/csv", "text/comma-separated-values", "text/tab-separated-values", "text/plain", "application/csv", "application/vnd.ms-excel")) }
                if (items.isNotEmpty()) HSecondaryButton("Send as CSV", Modifier.weight(1f).testTag("price-csv")) {
                    // The mark at the start makes Excel read accents right.
                    val f = File(File(ctx.cacheDir, "business").also { it.mkdirs() }, I18n.t("Price list") + ".csv")
                    if (runCatching { f.writeText("\uFEFF" + PriceSheet.csv(items)) }.isSuccess) Share.file(ctx, f, "text/csv")
                }
            }
            Text(I18n.t(note ?: "A CSV file from Excel, Numbers or Google Sheets, with names and prices."), fontSize = 12.sp, color = Handy.palette.textSecondary)
        }
    }
}
