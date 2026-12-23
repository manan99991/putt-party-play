package com.handytools.app.tools.billsplit

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.I18n.t
import com.handytools.app.tools.receipts.ReceiptRules
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.rememberCamera
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private val PALETTE = listOf(0xFF7B5CFF, 0xFFEC4899, 0xFF0EA5E9, 0xFFF59E0B, 0xFF22C55E, 0xFFEF4444, 0xFF14B8A6, 0xFF8B5CF6)
private fun personColor(i: Int) = Color(PALETTE[i % PALETTE.size])

/** Split the Bill (twin of iOS BillSplitView): photograph the receipt, tap who had what, send each person their share. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BillSplitScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var place by remember { mutableStateOf("") }
    val items = remember { mutableStateListOf<Pair<String, Double>>() }
    val who = remember { mutableStateListOf<Set<Int>>() }
    val people = remember { mutableStateListOf<String>() }
    var current by remember { mutableStateOf(0) }
    var tax by remember { mutableStateOf(0.0) }
    var printedTip by remember { mutableStateOf(0.0) }
    var other by remember { mutableStateOf(0.0) }          // a discount (below zero) or a service charge printed on the receipt
    var tipPercent by remember { mutableStateOf(0) }
    var newName by remember { mutableStateOf("") }

    val subtotal = items.sumOf { it.second }
    val tip = if (printedTip > 0) printedTip else Math.round(subtotal * tipPercent / 100.0 * 100) / 100.0
    val shares = BillSplit.shares(items.map { it.second }, who.toList(), people.size, tax + other, tip)

    fun read(uri: Uri?) {
        if (uri == null) return
        busy = true; note = null
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val bmp = com.handytools.app.SafeBitmap.decode(ctx, uri, 2560) ?: return@runCatching null
                    val text = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(bmp, 0)).await().text
                    ReceiptRules.read(text)
                }.getOrNull()
            }
            items.clear(); who.clear()
            r?.items?.filter { it.second > 0 }?.let { items.addAll(it) }
            repeat(items.size) { who.add(emptySet()) }
            if (people.isEmpty()) { people.add(t("Me")); people.add(t("Friend")) }
            current = 0
            place = r?.merchant ?: ""
            tax = r?.tax ?: 0.0
            printedTip = r?.tip ?: 0.0
            val amounts = items.map { it.second }
            other = BillSplit.adjustment(amounts, tax, printedTip, r?.total)
            if (BillSplit.looksIncomplete(amounts, tax, printedTip, r?.total)) note = t("These items don't add up to the total on the receipt. Check that none is missing.")
            if (items.isEmpty()) note = t("I couldn't find the items on this receipt. Try a flat, well-lit photo of the whole receipt.")
            busy = false
        }
    }
    val camera = rememberCamera { read(it) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { read(it) }
    fun addPerson() {
        val n = newName.trim()
        if (n.isEmpty()) return
        people.add(n); current = people.size - 1; newName = ""; focus.clearFocus()
    }

    PowerToolPage("billsplit") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HPrimaryButton("Photograph receipt", modifier = Modifier.weight(1f)) { camera() }
            HSecondaryButton("From Photos", modifier = Modifier.weight(1f)) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        if (busy) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.size(8.dp))
            Text(t("Reading the receipt…"), color = Handy.palette.textSecondary, fontSize = 13.sp)
        }
        note?.let { Text(com.handytools.app.I18n.t(it), color = Handy.palette.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)) }
        if (items.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            HCard { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("Who's paying? Pick a person, then tap what they had."), fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    people.forEachIndexed { i, p ->
                        Box(Modifier.background(if (current == i) personColor(i) else personColor(i).copy(alpha = 0.15f), RoundedCornerShape(50))
                            .clickable { current = i }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(p, color = if (current == i) Color.White else androidx.compose.material3.MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newName, { newName = it }, label = { Text(t("Add a name")) }, singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { addPerson() }))
                    Spacer(Modifier.size(8.dp))
                    HChip(t("Add"), selected = false) { addPerson() }
                }
            } }
            Spacer(Modifier.height(10.dp))
            HCard { Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                items.forEachIndexed { i, it ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable {
                        if (current in people.indices) who[i] = if (current in who[i]) who[i] - current else who[i] + current
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Text(it.first, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        who[i].sorted().forEach { p ->
                            Box(Modifier.size(20.dp).background(personColor(p), CircleShape), contentAlignment = Alignment.Center) {
                                Text(people.getOrNull(p)?.take(1) ?: "", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.size(8.dp))
                        Text(BillSplit.money(it.second))
                    }
                    HorizontalDivider(color = Handy.palette.border)
                }
                Text(t("Nobody tapped on an item? It's shared by everyone."), color = Handy.palette.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            } }
            Spacer(Modifier.height(10.dp))
            HCard { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row { Text(t("Tax"), Modifier.weight(1f)); Text(BillSplit.money(tax)) }
                if (other != 0.0) Row { Text(t(if (other < 0) "Discount on the receipt" else "Other charges on the receipt"), Modifier.weight(1f)); Text(BillSplit.money(other)) }
                if (printedTip > 0) Row { Text(t("Tip on the receipt"), Modifier.weight(1f)); Text(BillSplit.money(printedTip)) }
                else {
                    Text(t("Tip"))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0, 15, 18, 20, 25).forEach { pct -> HChip("$pct%", selected = tipPercent == pct) { tipPercent = pct } }
                    }
                }
                HorizontalDivider(color = Handy.palette.border)
                people.forEachIndexed { i, p ->
                    val owes = shares.getOrElse(i) { 0.0 }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(personColor(i), CircleShape)); Spacer(Modifier.size(8.dp))
                        Text(p, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(BillSplit.money(owes), fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = {
                            val mine = items.indices.filter { i in who[it] }.map { items[it].first }
                            val msg = BillSplit.message(p, owes, mine, place, t("Hi %1\$s, your share%2\$s is %3\$s."), t("at"))
                            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, msg), null))
                        }) { Icon(Icons.AutoMirrored.Outlined.Send, t("Send") + " " + p) }
                    }
                }
                Row { Text(t("Total"), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)); Text(BillSplit.money(shares.sum()), fontWeight = FontWeight.Bold) }
            } }
        }
    }
}
