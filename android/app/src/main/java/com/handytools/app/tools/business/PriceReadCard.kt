package com.handytools.app.tools.business

import android.net.Uri
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.Amount
import com.handytools.app.tools.ReadingOrder
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.WorkProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Have a list already?": photos of it are read, then shown to check before anything is added (the iPhone's PriceReadCard). */
@Composable
internal fun PriceReadCard(items: List<PriceList.Item>, symbol: String, onList: (List<PriceList.Item>) -> Unit) {
    class Line(f: PriceRead.Found) { var name by mutableStateOf(f.name); var price by mutableStateOf(Amount.typed(f.price)); val unit = f.unit; var on by mutableStateOf(!PriceRead.same(f, items)); val found get() = PriceRead.Found(name, Mileage.number(price), unit) }
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var read by remember { mutableStateOf<List<Line>>(emptyList()) }
    var printed by remember { mutableStateOf<String?>(null) }
    fun take(uris: List<Uri>) {
        busy = true; note = null; read = emptyList()
        scope.launch {
            var opened = 0
            val pages = withContext(Dispatchers.Default) { uris.mapNotNull { u -> SafeBitmap.decode(ctx, u, 2400)?.let { opened++; PriceRead.read(ReadingOrder.piecesOf(it)) } } }
            read = pages.flatMap { it.items }.map { Line(it) }; printed = pages.firstNotNullOfOrNull { it.symbol }; busy = false
            if (read.isEmpty()) note = if (opened == 0) "Couldn't open that photo." else "No prices found. Fill the picture with the list, in good light, and try again."
        }
    }
    val camera = com.handytools.app.ui.rememberCamera { take(listOf(it)) }
    val pick = com.handytools.app.tools.rememberManyPhotos(10) { take(it) }
    HCard(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (read.isEmpty()) {
                Text(I18n.t("Have a list already?"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                Text(I18n.t("Take a photo of it and Tenzy types it in."), fontSize = 13.sp, color = Handy.palette.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HSecondaryButton("Take a photo", Modifier.weight(1f).testTag("price-camera"), enabled = !busy) { camera() }
                    HSecondaryButton("Choose photos", Modifier.weight(1f).testTag("price-photos"), enabled = !busy) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                }
                if (busy) WorkProgress("Reading the prices…")
                note?.let { Text(I18n.t(it), fontSize = 13.sp, color = HandyColors.Danger) }
                return@Column
            }
            Text(I18n.t("What the photo says"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
            Text(I18n.t("Check these before they go in your list."), fontSize = 13.sp, color = Handy.palette.textSecondary)
            printed?.takeIf { it !in symbol && symbol.isNotBlank() }?.let { Text(I18n.f("The photo shows prices in %@, but your list is in %@.", it, symbol), fontSize = 13.sp, color = HandyColors.Amber) }
            read.forEachIndexed { i, l ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(l.on, { l.on = it }, Modifier.testTag("price-read-$i").semantics { contentDescription = l.name })
                    OutlinedTextField(l.name, { l.name = it }, Modifier.weight(1f), singleLine = true, label = { Text(I18n.t("Name")) })
                    OutlinedTextField(l.price, { l.price = it }, Modifier.padding(start = 6.dp).width(104.dp), singleLine = true, label = { Text(I18n.t("Price")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
                val was = PriceRead.match(l.found, items)
                val more = listOfNotNull(l.unit.ifEmpty { null }?.let { I18n.t(it) }, was?.let { if (PriceRead.same(l.found, items)) I18n.t("Already in your list") else I18n.f("Was %@", PriceList.money(it.price, symbol)) })
                if (more.isNotEmpty()) Text(more.joinToString(" · "), Modifier.padding(start = 48.dp), fontSize = 12.sp, color = Handy.palette.textSecondary)
            }
            val ready = read.filter { it.on && it.found.price > 0 && it.name.isNotBlank() }
            HPrimaryButton(I18n.f("Add %d to my list", ready.size), Modifier.testTag("price-read-add"), enabled = ready.isNotEmpty()) {
                onList(ready.fold(items) { all, l -> PriceRead.take(l.found, all, PriceListStore::newId) }); read = emptyList()
            }
            HTextButton(I18n.t("Cancel")) { read = emptyList() }
        }
    }
}
