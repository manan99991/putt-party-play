package com.handytools.app.tools.ask

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.tools.Amount
import com.handytools.app.tools.builder.RunHistory
import com.handytools.app.tools.builder.SheetStore
import com.handytools.app.tools.business.MileageStore
import com.handytools.app.tools.business.PriceListStore
import com.handytools.app.tools.health.HealthTools
import com.handytools.app.tools.inventory.HomeInventory
import com.handytools.app.tools.invoice.InvoiceStore
import com.handytools.app.tools.planner.PlannerStore
import com.handytools.app.tools.receipts.ExpenseCheck
import com.handytools.app.tools.receipts.ReceiptStore
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyTokens
import com.handytools.app.ui.ToolHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Everything kept in Tenzy that isn't locked away, read fresh each time the page opens. One list that can't be read never hides the others. */
object KeptStuff {
    private fun day(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    private fun line(vararg parts: String) = parts.filter { it.isNotBlank() }.joinToString(" \u00B7 ")

    fun gather(ctx: Context): List<AskStuff.Item> {
        val out = ArrayList<AskStuff.Item>()
        fun from(add: () -> List<AskStuff.Item>) { runCatching { add() }.onSuccess { out += it } }
        from { PlannerStore.entries.map { AskStuff.Item("p${it.id}", AskStuff.Source.PLANNER, it.text, line(it.list, it.person.orEmpty(), it.place, if (it.done) I18n.t("Done") else ""), it.due?.toLocalDate()) } }
        from { InvoiceStore.load(ctx).map { d -> AskStuff.Item("i${d.id}", AskStuff.Source.INVOICE, "${d.number} ${d.who}".trim(), d.lines.joinToString(", ") { it.what }, day(d.date),
            d.currency + "%,.2f".format(d.total), "${d.to} ${d.notes} ${if (d.paid) "paid" else "unpaid"}") } }
        from { val km = MileageStore.rule(ctx).km
            MileageStore.load(ctx).map { AskStuff.Item("t${it.id}", AskStuff.Source.TRIP, "${it.from} \u2192 ${it.to}", it.why, day(it.date), Amount.typed(it.distance(km)) + if (km) " km" else " mi", miles = if (km) null else it.counted) } }
        from { PriceListStore.load(ctx).map { AskStuff.Item("l${it.id}", AskStuff.Source.PRICE, it.label, amount = Amount.typed(it.price)) } }
        from { HealthTools.kept(ctx).mapIndexed { n, (name, detail) -> AskStuff.Item("m$n", AskStuff.Source.MEDICINE, name, detail) } }
        from { ReceiptStore.load(ctx).map { AskStuff.Item("r${it.id}", AskStuff.Source.RECEIPT, it.merchant.ifBlank { I18n.t("Receipt") }, it.items.joinToString(", "), day(it.purchaseMs), it.total, it.rawText) } }
        from { HomeInventory.load(ctx).map { AskStuff.Item("h${it.id}", AskStuff.Source.INVENTORY, it.name, line(I18n.t(it.room), it.serial), day(it.added), it.value?.let { v -> Amount.typed(v) }.orEmpty()) } }
        from { RunHistory.all(ctx).map { AskStuff.Item("k${it.id}", AskStuff.Source.RESULT, it.tool, (it.text ?: it.files.joinToString(", ")).take(160), day(it.whenMs), more = it.text.orEmpty().take(20_000)) } }
        from { SheetStore.all(ctx).flatMap { s -> s.file.readLines().filter { it.isNotBlank() }.drop(1).mapIndexed { n, r ->
            val f = ExpenseCheck.fields(r).filter { it.isNotBlank() }
            AskStuff.Item("s${s.name}#$n", AskStuff.Source.SHEET, f.take(3).joinToString(" \u00B7 "), s.name, more = f.joinToString(" "))
        } } }
        return out
    }
}

/** A question in your own words, answered with your own items and nothing else. Each one opens where it lives. Nothing is sent or stored. */
@Composable
fun AskStuffScreen(onOpen: (String) -> Unit) {
    val ctx = LocalContext.current; val keys = LocalFocusManager.current
    var question by rememberSaveable { mutableStateOf("") }
    var asked by rememberSaveable { mutableStateOf("") }
    var all by remember { mutableStateOf<List<AskStuff.Item>?>(null) }
    var answer by remember { mutableStateOf<AskStuff.Answer?>(null) }
    LaunchedEffect(Unit) { PlannerStore.load(ctx); all = withContext(Dispatchers.IO) { KeptStuff.gather(ctx) } }
    LaunchedEffect(asked, all) { val have = all; answer = if (asked.isBlank() || have == null) null else withContext(Dispatchers.Default) { AskStuff.answer(asked, have) } }
    fun ask(q: String) { question = q; asked = q.trim(); keys.clearFocus() }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = HandyTokens.Gutter, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
        ToolHeader("Ask your stuff", if (!HealthTools.ON) "Ask about anything you keep in Tenzy: receipts, things you own, tasks, invoices, miles, results and sheets. The Vault stays closed." else "Ask about anything you keep in Tenzy: receipts, things you own, tasks, invoices, miles, medicines, results and sheets. The Vault and your diary stay closed.", art = "ui_ask")
        OutlinedTextField(question, { question = it }, Modifier.fillMaxWidth().testTag("ask-field"), singleLine = true,
            placeholder = { Text(I18n.t("What did the drill cost?")) },
            trailingIcon = { if (question.isNotEmpty()) IconButton({ question = ""; asked = "" }) { Icon(Icons.Outlined.Close, I18n.t("Clear")) } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { ask(question) }))
        val a = answer
        if (a == null) AskStuff.TRIES.forEach { q -> HSecondaryButton(q) { ask(I18n.t(q)) } }
        else {
            a.line?.let { SelectionContainer { Text(it, Modifier.testTag("ask-line"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground) } }
            if (a.items.isEmpty()) HCard(Modifier.fillMaxWidth().testTag("ask-none")) {
                Column(Modifier.padding(HandyTokens.Space16), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                    Text(I18n.t(if (all.isNullOrEmpty()) "There's nothing kept in Tenzy yet. Save a receipt or a task and ask again." else "Nothing you keep in Tenzy matches that."), style = MaterialTheme.typography.bodyLarge)
                    HSecondaryButton("Look in my photos") { onOpen("memory") }
                }
            }
            a.items.forEach { i ->
                HCard(Modifier.fillMaxWidth().testTag("ask-item").clickable { onOpen(i.source.page) }) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(HandyTokens.Space12), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                        Column(Modifier.weight(1f)) {
                            Text(i.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                            if (i.detail.isNotEmpty()) Text(i.detail, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 2)
                            Text(listOfNotNull(I18n.t(i.source.title), i.date?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))).joinToString(" \u00B7 "),
                                style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                        }
                        if (i.amount.isNotEmpty()) Text(i.amount, style = MaterialTheme.typography.titleMedium)
                        Icon(Icons.Outlined.ChevronRight, null, tint = Handy.palette.textSecondary)
                    }
                }
            }
        }
    }
}
