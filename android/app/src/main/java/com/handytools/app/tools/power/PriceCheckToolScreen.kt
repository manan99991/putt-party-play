package com.handytools.app.tools.power

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.I18n
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.builder.PriceDeal
import com.handytools.app.ui.ChipRow
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkProgress
import com.handytools.app.ui.rememberCamera
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.math.abs

private fun t(s: String) = I18n.t(s)
private fun money(v: Double) = PriceDeal.money(v)

/** The text a photo holds, read on the phone. */
private suspend fun readPhoto(ctx: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        val bmp = SafeBitmap.decode(ctx, uri) ?: return@runCatching null
        val r = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try { r.process(InputImage.fromBitmap(bmp, 0)).await().text } finally { r.close() }
    }.getOrNull()
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier.fillMaxWidth(), number: Boolean = false, tag: String? = null) {
    OutlinedTextField(value, onChange, (if (tag != null) modifier.testTag(tag) else modifier), label = { Text(t(label), maxLines = 1) }, singleLine = true,
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default)
}

/**
 * Price Check (the iPhone's PriceCheckView, ported 14 Dec): five things a shopper needs in the aisle — which size is
 * really the better deal (true unit price across mixed units, troy ounces for gold), whether the cart still fits the
 * budget, what a stacked sale really costs, how to split the bill to the cent, and what the words on a label mean.
 * All on the phone.
 */
@Composable
fun PriceCheckToolScreen() {
    var mode by remember { mutableIntStateOf(0) }
    PowerToolPage("pricecheck", tabs = listOf("Best deal", "Cart vs budget", "Sale price", "Split the bill", "Decode label"), selected = mode, onTab = { mode = it }) {
        when (mode) {
            0 -> ComparePanel()
            1 -> CartPanel()
            2 -> SalePanel()
            3 -> SplitPanel()
            else -> LabelPanel()
        }
    }
}

private class CompareRow(val id: Int) { var name by mutableStateOf(""); var price by mutableStateOf(""); var size by mutableStateOf("") }

@Composable
private fun ComparePanel() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var nextId by remember { mutableIntStateOf(2) }
    val rows = remember { mutableStateListOf(CompareRow(0), CompareRow(1)) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var troyManual by remember { mutableStateOf<Boolean?>(null) }
    val troy = troyManual ?: PriceMath.looksPrecious(rows.map { it.name })
    val usesOz = rows.any { it.size.lowercase().contains("oz") }
    val ranked = PriceMath.rank(rows.map { PriceMath.Entry(it.id, it.name, PriceDeal.price(it.price) ?: 0.0, it.size) }, troy)

    fun scan(uri: Uri?) {
        if (uri == null) return
        busy = true; note = null
        scope.launch {
            val found = readPhoto(ctx, uri)?.let { PriceDeal.extract(it) } ?: emptyList()
            busy = false
            if (found.isEmpty()) note = t("Couldn't read a price and size from that. Try a clearer shot, or type them in below.")
            else {
                rows.clear()
                found.forEach { (name, price, size) -> rows += CompareRow(nextId++).also { it.name = name; it.price = price; it.size = size } }
                if (rows.size < 2) rows += CompareRow(nextId++)
                troyManual = null
                note = I18n.fmt(if (found.size == 1) "Found %d item. Check the numbers below." else "Found %d items. Check the numbers below.", found.size)
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { scan(it) }
    val camera = rememberCamera { scan(it) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HPrimaryButton("Take a photo", Modifier.weight(1f).testTag("tool-camera"), enabled = !busy) { camera() }
            HSecondaryButton("From Photos", Modifier.weight(1f), enabled = !busy) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        if (busy) WorkProgress("Reading prices…")
        note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 12.sp, color = Handy.palette.textSecondary) }
        rows.forEachIndexed { i, row ->
            val r = ranked.firstOrNull { it.entry.id == row.id }
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(row.name, { row.name = it }, "Name (optional) — e.g. Store brand")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field(row.price, { row.price = it }, "Price", Modifier.weight(1f), number = true, tag = "price-$i")
                        Field(row.size, { row.size = it }, "Size — 500g, 1.5L, 12 ct", Modifier.weight(1.4f), tag = "size-$i")
                    }
                    if (r != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(r.perBase?.let { money(it) + " " + t(r.label) } ?: t(r.label), Modifier.weight(1f).testTag("unit-$i"), fontSize = 13.sp,
                            color = if (r.perBase == null) Handy.palette.textSecondary else MaterialTheme.colorScheme.onSurface)
                        if (r.bestValue) Text(
                            when { r.savingsPct == null -> t("Best value"); PriceMath.aboutTheSame(r.savingsPct) -> t("About the same — under 1% apart")
                                else -> I18n.fmt("Best — saves %d%%", Math.round(r.savingsPct).toInt()) },
                            Modifier.testTag("best-$i"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = HandyColors.Accent)
                    }
                }
            }
        }
        if (usesOz) Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t("Precious metal (troy ounce)"), color = MaterialTheme.colorScheme.onSurface)
                Text(t(if (troy) "“oz” = 31.1 g — gold, silver, platinum" else "“oz” = 28.35 g — food & household"), fontSize = 11.sp, color = Handy.palette.textSecondary)
            }
            Switch(troy, { troyManual = it }, Modifier.testTag("troy"))
        }
        Row {
            TextButton({ rows += CompareRow(nextId++) }, Modifier.testTag("add-item")) { Text("+ " + t("Add item"), color = HandyColors.Accent) }
            if (rows.size > 2) TextButton({ rows.removeAt(rows.lastIndex) }) { Text("− " + t("Remove"), color = MaterialTheme.colorScheme.error) }
        }
        Text(t("Tip: works across units — compare a 16 oz jar against a 500 g one and it still tells you which is cheaper per 100 g."), fontSize = 11.sp, color = Handy.palette.textSecondary)
    }
}

private class CartLine { var name by mutableStateOf(""); var price by mutableStateOf("") }

@Composable
private fun CartPanel() {
    var budget by remember { mutableStateOf("") }
    val lines = remember { mutableStateListOf(CartLine()) }
    val total = lines.sumOf { PriceDeal.price(it.price) ?: 0.0 }
    val b = PriceDeal.price(budget)
    val left = b?.let { it - total }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Field(budget, { budget = it }, "Budget (optional)", number = true, tag = "budget")
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row {
                    Text(t("Running total"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    Text(money(total), Modifier.testTag("cart-total"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                }
                if (left != null) {
                    Row {
                        Text(t(if (left < 0) "Over budget by" else "Left to spend"), Modifier.weight(1f), fontSize = 13.sp, color = Handy.palette.textSecondary)
                        Text(money(abs(left)), Modifier.testTag("cart-left"), color = if (left < 0) MaterialTheme.colorScheme.error else HandyColors.Accent)
                    }
                    LinearProgressIndicator(progress = { if (b > 0) (total / b).toFloat().coerceIn(0f, 1f) else 0f }, Modifier.fillMaxWidth(),
                        color = if (left < 0) MaterialTheme.colorScheme.error else HandyColors.Accent)
                }
            }
        }
        lines.forEachIndexed { i, line ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(line.name, { line.name = it }, "Item", Modifier.weight(1f))
                Field(line.price, { line.price = it }, "Price", Modifier.width(110.dp), number = true, tag = "cart-price-$i")
            }
        }
        Row {
            TextButton({ lines += CartLine() }, Modifier.testTag("cart-add")) { Text("+ " + t("Add item"), color = HandyColors.Accent) }
            if (lines.size > 1) TextButton({ lines.removeAt(lines.lastIndex) }) { Text("− " + t("Remove"), color = MaterialTheme.colorScheme.error) }
        }
    }
}

/** "30% off, then an extra 20% off" isn't 50% off — this shows what you really pay. */
@Composable
private fun SalePanel() {
    var price by remember { mutableStateOf("") }
    var first by remember { mutableStateOf("30") }
    var extra by remember { mutableStateOf("") }
    var tax by remember { mutableStateOf("") }
    val p = PriceDeal.price(price) ?: 0.0
    val f = PriceDeal.price(first) ?: 0.0; val x = PriceDeal.price(extra) ?: 0.0
    val r = PriceMath.sale(p, listOf(f, x), PriceDeal.price(tax) ?: 0.0)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Field(price, { price = it }, "Original price", number = true, tag = "sale-price")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(first, { first = it }, "% off", Modifier.weight(1f), number = true, tag = "sale-off")
            Field(extra, { extra = it }, "then extra % off", Modifier.weight(1f), number = true, tag = "sale-extra")
        }
        ChipRow { listOf("10", "20", "25", "30", "40", "50", "70").forEach { v -> HChip("$v%", first == v) { first = v } } }
        Field(tax, { tax = it }, "Sales tax % (optional)", number = true)
        if (p > 0) HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("You pay"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    Text(money(r.final), Modifier.testTag("sale-final"), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }
                Row {
                    Text(t("You save"), Modifier.weight(1f), fontSize = 13.sp, color = Handy.palette.textSecondary)
                    Text(money(r.saved), color = Color(0xFF34B37E))
                }
                Row {
                    Text(t("Real discount"), Modifier.weight(1f), fontSize = 13.sp, color = Handy.palette.textSecondary)
                    Text(PriceMath.percent(r.realPercent) + "% " + t("off"), Modifier.testTag("sale-real"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                }
                if (x > 0) Text(t("Not") + " " + PriceMath.percent(f + x) + "% — " + t("the extra discount comes off the already-lower price."), fontSize = 11.sp, color = Handy.palette.textSecondary)
                if (r.tax > 0) Text(t("Includes tax") + " " + money(r.tax), fontSize = 11.sp, color = Handy.palette.textSecondary)
            }
        }
    }
}

@Composable
private fun SplitPanel() {
    val ctx = LocalContext.current
    var total by remember { mutableStateOf("") }
    var tax by remember { mutableStateOf("") }
    var tip by remember { mutableDoubleStateOf(18.0) }
    var people by remember { mutableIntStateOf(2) }
    var roundUp by remember { mutableStateOf(true) }
    var tipOnPreTax by remember { mutableStateOf(true) }
    var copied by remember { mutableStateOf(false) }
    val sub = PriceDeal.price(total) ?: 0.0
    val r = PriceMath.split(sub, PriceDeal.price(tax) ?: 0.0, tip, people, roundUp, tipOnPreTax)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Field(total, { total = it; copied = false }, "Bill before tip", number = true, tag = "split-bill")
        Field(tax, { tax = it; copied = false }, "Tax on the bill (optional)", number = true)
        Text(t("Tip") + " ${tip.toInt()}%", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        ChipRow { listOf(0, 10, 15, 18, 20, 22, 25).forEach { v -> HChip("$v%", tip == v.toDouble()) { tip = v.toDouble(); copied = false } } }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$people " + t(if (people == 1) "person" else "people"), Modifier.weight(1f).testTag("split-people"), color = MaterialTheme.colorScheme.onSurface)
            TextButton({ if (people > 1) people-- ; copied = false }, Modifier.testTag("split-minus")) { Text("−", fontSize = 22.sp, color = HandyColors.Accent) }
            TextButton({ if (people < 30) people++ ; copied = false }, Modifier.testTag("split-plus")) { Text("+", fontSize = 22.sp, color = HandyColors.Accent) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t("Round each share up to the next whole amount"), Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
            Switch(roundUp, { roundUp = it; copied = false }, Modifier.testTag("split-round"))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t("Tip on the amount before tax"), Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
            Switch(tipOnPreTax, { tipOnPreTax = it; copied = false })
        }
        if (sub > 0) HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Each person pays"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    Text(money(r.each), Modifier.testTag("split-each"), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }
                Row { Text(t("Tip"), Modifier.weight(1f), fontSize = 13.sp, color = Handy.palette.textSecondary); Text(money(r.tip), color = MaterialTheme.colorScheme.onSurface) }
                Row { Text(t("Total with tip"), Modifier.weight(1f), fontSize = 13.sp, color = Handy.palette.textSecondary); Text(money(r.total), color = MaterialTheme.colorScheme.onSurface) }
                if (r.extra > 0.004) Text(t("Rounding up adds") + " " + money(r.extra) + " " + t("— a little extra for the server."), fontSize = 11.sp, color = Handy.palette.textSecondary)
                HSecondaryButton(if (copied) "Copied" else "Copy for the group chat", Modifier.fillMaxWidth().testTag("split-copy")) {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Tenzy", PriceMath.splitText(r, people, tip)))
                    copied = true
                }
            }
        }
    }
}

@Composable
private fun LabelPanel() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<PriceMath.Label?>(null) }
    var showText by remember { mutableStateOf(false) }
    fun decode(uri: Uri?) {
        if (uri == null) return
        busy = true; result = null
        scope.launch { result = PriceMath.decodeLabel(readPhoto(ctx, uri) ?: ""); busy = false }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { decode(it) }
    val camera = rememberCamera { decode(it) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HPrimaryButton("Take a photo", Modifier.weight(1f).testTag("label-camera"), enabled = !busy) { camera() }
            HSecondaryButton("From Photos", Modifier.weight(1f), enabled = !busy) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        if (busy) WorkProgress("Reading the label…")
        val r = result
        if (r != null) {
            r.servingLine { f, a -> I18n.fmt(f, *a) }?.let { n -> HCard(Modifier.fillMaxWidth()) { Text("⚠️ " + n, Modifier.padding(12.dp).testTag("label-serving"), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface) } }
            if (r.flags.isEmpty()) Text(t(if (r.rawText.isBlank()) "Couldn't read that — try a straight, well-lit shot of the ingredients list." else "Nothing on our watch-list stood out. Here's what we read below."),
                fontSize = 13.sp, color = Handy.palette.textSecondary)
            else {
                Text(t("On this label"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                r.flags.forEach { f ->
                    HCard(Modifier.fillMaxWidth().testTag("label-flag")) {
                        Column(Modifier.padding(10.dp)) {
                            Text(f.term.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }, color = MaterialTheme.colorScheme.onSurface)
                            Text(t(f.note), fontSize = 12.sp, color = Handy.palette.textSecondary)
                        }
                    }
                }
                Text(t("Guidance, not medical advice. Always check the label itself for allergens."), fontSize = 11.sp, color = Handy.palette.textSecondary)
            }
            if (r.rawText.isNotBlank()) {
                TextButton({ showText = !showText }) { Text(t("Text we read") + if (showText) " ▲" else " ▼", color = HandyColors.Accent) }
                if (showText) Text(r.rawText, fontSize = 12.sp, color = Handy.palette.textSecondary)
            }
        } else if (!busy) Text(t("Confused by an ingredients list? Snap it and get a plain-language read of the additives, allergens and the serving-size math."),
            fontSize = 13.sp, color = Handy.palette.textSecondary)
    }
}
