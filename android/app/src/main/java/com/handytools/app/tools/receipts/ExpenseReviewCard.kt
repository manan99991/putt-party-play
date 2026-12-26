package com.handytools.app.tools.receipts

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyTokens
import java.io.File
import java.util.Locale

/**
 * A receipt held back for a look, on the run page (26 Dec, owner: "how do the expenses get sent to the excel sheet?"): shop, date, every
 * line, tax, total and category to fix in place, the mismatch said on the total with both numbers one tap each, the row it will become,
 * the sheet and where it is, and "Add to sheet" right there. Then "Added to Expenses.xlsx, row N" and Open in Excel / Sheets.
 * The iPhone's ReceiptResult.
 */
@Composable
fun ExpenseReviewCard(held: ExpenseSheet.Held) {
    val ctx = LocalContext.current
    fun money(v: Double) = String.format(Locale.US, "%.2f", v)
    var shop by remember { mutableStateOf(held.merchant) }
    var day by remember { mutableStateOf(held.dateMs?.let { java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date(it)) } ?: "") }
    var total by remember { mutableStateOf(held.total?.let(::money) ?: "") }
    var tax by remember { mutableStateOf(held.tax?.let(::money) ?: "") }
    var category by remember { mutableStateOf(held.category) }
    val amounts = remember { mutableStateListOf(*held.items.map { money(it.second) }.toTypedArray()) }
    var picked by remember { mutableStateOf<Double?>(null) }
    var typed by remember { mutableStateOf(false) }
    var added by remember { mutableStateOf<ExpenseSheet.Added?>(null) }
    var addedFile by remember { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    fun now(): ExpenseSheet.Held = held.copy(merchant = shop, dateMs = runCatching { java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(day)?.time }.getOrNull(),
        total = total.replace(',', '.').toDoubleOrNull(), tax = tax.replace(',', '.').toDoubleOrNull(), category = category,
        items = held.items.mapIndexed { i, (n, a) -> n to (amounts.getOrNull(i)?.replace(',', '.')?.toDoubleOrNull() ?: a) })
    val h = now()
    val mismatch = if (picked == null && !typed) ReceiptFix.mismatch(h.items.map { it.second }, h.total, h.tax, h.tip, h.subtotal) else null
    val why: String? = when { (h.total ?: 0.0) <= 0 -> I18n.t("Type the total from the receipt first."); mismatch != null -> I18n.t("Pick one of the two totals above first."); else -> null }

    fun add(file: String) {
        if (h.dateMs == null) day = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
        addedFile = file
        added = ExpenseSheet.add(ctx, now(), file)
    }
    fun tappedAdd() {
        val c = ExpenseSheet.chosen(ctx)
        if (c != null) add(c) else if (ExpenseSheet.underTest) add(com.handytools.app.tools.builder.TextTidy.fileName(com.handytools.app.tools.builder.TextTidy.DEFAULT_LIST, "List", ext = "csv")) else asking = true
    }

    Column(verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        HCard(Modifier.fillMaxWidth().testTag("expense-review")) {
            Column(Modifier.padding(HandyTokens.Space16), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(shop, { shop = it }, Modifier.fillMaxWidth().testTag("receipt-shop"), label = { Text(I18n.t("Shop")) }, singleLine = true)
                OutlinedTextField(day, { day = it }, Modifier.fillMaxWidth().testTag("receipt-date"), label = { Text(I18n.t("Date")) }, singleLine = true, placeholder = { Text("2026-12-26") })
                held.items.forEachIndexed { i, (name, _) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        OutlinedTextField(amounts[i], { amounts[i] = it }, Modifier.width(110.dp).testTag("receipt-line-$i"), singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    }
                }
                held.subtotal?.let { Text(I18n.t("Subtotal") + "  " + money(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
                OutlinedTextField(tax, { tax = it }, Modifier.fillMaxWidth().testTag("receipt-tax"), label = { Text(I18n.t("Tax")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(total, { total = it; typed = true }, Modifier.fillMaxWidth().testTag("receipt-total"), label = { Text(I18n.t("Total")) }, singleLine = true,
                    isError = mismatch != null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                mismatch?.let { m ->
                    Text(if (m.subtotalBacksPrinted) I18n.fmt("Total looks off: the items add to %@. The subtotal and tax agree with the printed total, so a line was probably misread.", money(m.fromLines))
                         else I18n.fmt("Total looks off: the items add to %@.", money(m.fromLines)),
                        Modifier.testTag("receipt-mismatch"), style = MaterialTheme.typography.bodySmall, color = com.handytools.app.ui.HandyColors.Amber)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HSecondaryButton(money(m.printed) + " · " + I18n.t("printed total"), Modifier.weight(1f).testTag("receipt-use-printed")) { picked = m.printed; total = money(m.printed) }
                        HSecondaryButton(money(m.fromLines) + " · " + I18n.t("items added up"), Modifier.weight(1f).testTag("receipt-use-lines")) { picked = m.fromLines; total = money(m.fromLines) }
                    }
                }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(I18n.t("Category"), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                    TextButton({ menu = true }, Modifier.testTag("receipt-category")) { Text(I18n.t(category)) }
                    DropdownMenu(menu, { menu = false }) {
                        CATEGORIES.forEach { c -> DropdownMenuItem(text = { Text(I18n.t(c)) }, onClick = { category = c; menu = false }) }
                    }
                }
            }
        }
        val sheet = ExpenseSheet.chosen(ctx)
        if (added == null) {
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(HandyTokens.Space12), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (sheet != null) ExpenseSheet.shownName(sheet) else I18n.t("Your expense sheet"), style = MaterialTheme.typography.titleSmall)
                    Text(if (sheet != null) ExpenseSheet.place(sheet) else I18n.t("The first time, you pick a sheet or make Expenses.xlsx."),
                        Modifier.testTag("receipt-sheet-place"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                    val header = sheet?.let { runCatching { File(ExpenseSheet.dir(ctx), it).readText().lines().firstOrNull { l -> l.isNotBlank() } }.getOrNull() } ?: ExpenseSheet.HEADER
                    val row = ExpenseSheet.row(h, header); val names = ExpenseCheck.fields(header).map { it.trim() }
                    val shown = listOf("Date", "Merchant", "Total", "Tax", "Category").mapNotNull { k -> names.indexOf(k).takeIf { it >= 0 }?.let { (if (k == "Merchant") "Shop" else k) to row.getOrElse(it) { "" } } }
                    Row(Modifier.fillMaxWidth().testTag("receipt-row-preview"), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        shown.forEach { (k, v) -> Column(Modifier.weight(1f)) { Text(I18n.t(k), style = MaterialTheme.typography.labelSmall, color = Handy.palette.textSecondary); Text(v.ifEmpty { "—" }, style = MaterialTheme.typography.bodySmall, maxLines = 1) } }
                    }
                }
            }
            HPrimaryButton("Add to sheet", Modifier.testTag("receipt-add-expenses"), enabled = why == null) { tappedAdd() }
            why?.let { Text(it, Modifier.testTag("receipt-add-why"), style = MaterialTheme.typography.bodySmall, color = com.handytools.app.ui.HandyColors.Amber) }
        } else {
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(HandyTokens.Space12), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    when (val a = added) {
                        is ExpenseSheet.Added.Row -> Text(I18n.fmt("Added to %@, row %@", ExpenseSheet.shownName(addedFile), a.n), Modifier.testTag("receipt-added"), style = MaterialTheme.typography.titleSmall, color = com.handytools.app.ui.HandyColors.Success)
                        is ExpenseSheet.Added.Already -> Text(I18n.fmt("Already in %@: the same shop, day and total.", ExpenseSheet.shownName(addedFile)), Modifier.testTag("receipt-added"), style = MaterialTheme.typography.titleSmall)
                        else -> Text(I18n.t("Couldn't write the sheet just now. Nothing was lost: tap Add to sheet again."), style = MaterialTheme.typography.bodySmall, color = com.handytools.app.ui.HandyColors.Amber)
                    }
                    Text(ExpenseSheet.place(addedFile), Modifier.testTag("receipt-sheet-place"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                    HPrimaryButton("Open in Excel / Sheets", Modifier.testTag("receipt-open-excel")) {
                        val uri = ExpenseSheet.mirror(ctx, addedFile) ?: return@HPrimaryButton
                        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        val send = Intent(Intent.ACTION_SEND).setType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        com.handytools.app.ui.Outside.open(ctx, Intent.createChooser(if (view.resolveActivity(ctx.packageManager) != null) view else send, I18n.t("Open in Excel / Sheets")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
        }
    }
    if (asking) SheetChooserDialog(onDismiss = { asking = false }) { f -> asking = false; ExpenseSheet.choose(ctx, f); add(f) }
}

val CATEGORIES = listOf("Meals", "Groceries", "Fuel", "Travel", "Lodging", "Parking & tolls", "Office & shipping", "Supplies & hardware", "Phone, internet & software", "Health", "Other")

/** The first receipt into a sheet: make "Expenses.xlsx" (or another name) or add to an expense sheet already on the phone. */
@Composable
fun SheetChooserDialog(onDismiss: () -> Unit, chose: (String) -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf("Expenses") }
    val have = remember { ExpenseSheet.dir(ctx).listFiles()?.filter { f -> f.name.endsWith(".csv") && runCatching { ExpenseCheck.isExpenseHeader(f.readText().lines().firstOrNull().orEmpty()) }.getOrDefault(false) }?.map { it.name }.orEmpty() }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(I18n.t("Where should expenses go?")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().testTag("sheet-new-name"), label = { Text(I18n.t("Sheet name")) }, suffix = { Text(ExpenseSheet.XLSX) }, singleLine = true)
                HPrimaryButton("Make this sheet", Modifier.testTag("sheet-make")) { chose(ExpenseSheet.freshName(name, have.toSet())) }
                if (have.isNotEmpty()) Text(I18n.t("Or add to one you have"), style = MaterialTheme.typography.labelMedium)
                have.forEach { f -> HSecondaryButton(ExpenseSheet.shownName(f), Modifier.testTag("sheet-use-${f.removeSuffix(".csv")}")) { chose(f) } }
                Text(I18n.t("Tenzy keeps the sheet and writes a real Excel copy to Documents › Tenzy after every receipt, so you can open it in Excel or Sheets any time."),
                    style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onDismiss, Modifier.testTag("sheet-close")) { Text(I18n.t("Close")) } })
}
