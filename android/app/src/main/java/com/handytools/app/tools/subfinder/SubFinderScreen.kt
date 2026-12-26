package com.handytools.app.tools.subfinder

import android.Manifest
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.I18n.t
import com.handytools.app.Permissions
import com.handytools.app.tools.builder.OwnReminders
import com.handytools.app.tools.builder.Schedule
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Subscriptions (twin of iOS SubFinderView): statement screenshots in, every subscription and its yearly cost out. */
@Composable
fun SubFinderScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    val changed by SubStore.changed.collectAsState()
    val subs = remember(changed) { SubStore.subs(ctx) }
    var nothing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Pair<SubFinder.Sub?, Boolean>?>(null) }
    var reminded by remember { mutableStateOf(setOf<String>()) }
    var note by remember { mutableStateOf<String?>(null) }
    val today = LocalDate.now()
    val fmt = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }

    fun read(uris: List<Uri>) {
        if (uris.isEmpty()) return
        busy = true; progress = 0f; note = null
        scope.launch {
            val text = StringBuilder()
            val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            uris.forEachIndexed { i, u ->
                withContext(Dispatchers.IO) {
                    runCatching {
                        val bmp = com.handytools.app.SafeBitmap.decode(ctx, u, 2560)
                        if (bmp != null) text.append(com.handytools.app.tools.ReadingOrder.of(rec.process(InputImage.fromBitmap(bmp, 0)).await())).append('\n')
                    }
                }
                progress = (i + 1f) / uris.size
            }
            val found = SubFinder.find(text.toString())
            nothing = found.isEmpty()
            withContext(Dispatchers.IO) { SubStore.take(ctx, found) }
            busy = false
        }
    }
    val pick = com.handytools.app.tools.rememberManyPhotos(12) { read(it) }
    val askNotes = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) note = t("Notifications are off for Tenzy. Turn them on in Settings to get the reminder.")
    }

    /** Two days before the next charge, at 9 am, so there's time to cancel. Opens Subscriptions when tapped. */
    fun remind(s: SubFinder.Sub, next: LocalDate) {
        if (Build.VERSION.SDK_INT >= 33 && !Permissions.canPostNotifications(ctx)) askNotes.launch(Manifest.permission.POST_NOTIFICATIONS)
        val (day, days) = SubFinder.reminder(next) ?: run { note = "This one renews today, so there's no time left for a reminder. Cancel it now if you don't need it."; return }
        val at = day.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        OwnReminders.add(ctx, OwnReminders.Reminder("sub-${s.name}", s.name + " " + t(if (days == 2) "renews in 2 days" else if (days == 1) "renews tomorrow" else "renews today") + " · " + SubFinder.money(s.amount, s.currency),
            true, at, Schedule(day.hour, day.minute), route = "subfinder"))
        reminded = reminded + s.name
    }

    PowerToolPage("subfinder") {
        HPrimaryButton(if (subs == null) "Pick statement screenshots" else "Pick other screenshots", enabled = !busy) {
            pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        Spacer(Modifier.height(8.dp))
        HSecondaryButton("Add one by hand", modifier = Modifier.fillMaxWidth().testTag("subfinder-add"), enabled = !busy) { editing = null to true }
        if (busy) {
            Spacer(Modifier.height(10.dp))
            Text(t("Reading your statement…"), color = Handy.palette.textSecondary, fontSize = 13.sp)
            com.handytools.app.ui.ThinBar(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        }
        note?.let { Text(com.handytools.app.I18n.t(it), color = HandyColors.Danger, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
        val list = subs ?: emptyList()
        if (!busy && (nothing || (subs != null && list.isEmpty()))) {
            Spacer(Modifier.height(12.dp))
            Text(t("No subscriptions found in these screenshots. Try a statement page with a month of card payments."))
        }
        if (list.isNotEmpty() && !busy) {
            Spacer(Modifier.height(12.dp))
            run {
                HCard { Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(t("You pay about"), color = Handy.palette.textSecondary, fontSize = 13.sp)
                    SubFinder.totals(list).forEach { (cur, year) ->
                        Text(SubFinder.money(year, cur), fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = HandyColors.Accent, modifier = Modifier.testTag("subfinder-total"))
                    }
                    Text(t("a year for") + " ${list.size} " + t(if (list.size == 1) "subscription" else "subscriptions"), fontWeight = FontWeight.SemiBold)
                } }
                Spacer(Modifier.height(8.dp))
                HSecondaryButton("Share the list", modifier = Modifier.fillMaxWidth().testTag("subfinder-share")) {
                    com.handytools.app.tools.Share.text(ctx, SubFinder.text(list, { t(it) }, { it.format(fmt) }))
                }
                list.forEach { s ->
                    Spacer(Modifier.height(8.dp))
                    HCard { Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(s.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            androidx.compose.material3.IconButton({ editing = s to true }, Modifier.testTag("subfinder-edit")) {
                                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Edit, t("Change"), tint = HandyColors.Accent)
                            }
                            androidx.compose.material3.IconButton({ SubStore.remove(ctx, s) }, Modifier.testTag("subfinder-delete")) {
                                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Delete, t("Delete"), tint = Handy.palette.textSecondary)
                            }
                        }
                        Text((if (s.rate == PayEvery.MONTHLY) "" else SubFinder.money(s.amount, s.currency) + " " + t(s.rate.title).lowercase() + " · ") +
                            SubFinder.money(s.perMonth, s.currency) + " " + t("a month") + " · " + SubFinder.money(s.perYear, s.currency) + " " + t("a year"),
                            color = Handy.palette.textSecondary, fontSize = 13.sp)
                        val w = s.was
                        if (w != null && w != s.amount) {
                            Text(com.handytools.app.I18n.f(if (s.amount > w) "Went up from %@: %@ more a year" else "Went down from %@: %@ less a year",
                                SubFinder.money(w, s.currency), SubFinder.money(kotlin.math.abs(s.amount - w) * s.rate.perYear, s.currency)),
                                fontSize = 12.sp, color = if (s.amount > w) HandyColors.Danger else HandyColors.Success, modifier = Modifier.testTag("subfinder-rise"))
                        }
                        val next = s.next()
                        if (next != null && next.isAfter(today)) Text(t("Next charge about") + " " + next.format(fmt), color = Handy.palette.textSecondary, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HSecondaryButton("How to cancel", modifier = Modifier.weight(1f)) {
                                com.handytools.app.ui.Outside.open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(SubFinder.howToCancel(s))))
                            }
                            if (next != null && !next.isBefore(today)) {
                                HSecondaryButton(if (s.name in reminded) "Reminder set" else "Remind me first", modifier = Modifier.weight(1f).testTag("subfinder-remind"), enabled = s.name !in reminded) { remind(s, next) }
                            }
                        }
                    } }
                }
                NoteText(t("Read from your screenshots on your phone; nothing is uploaded. Prices are what your statement shows."))
            }
        }
    }
    editing?.let { (sub, _) -> SubEditDialog(sub) { editing = null } }
}

/** One subscription, typed in or put right (twin of iOS SubEditPage). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SubEditDialog(sub: SubFinder.Sub?, done: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(sub?.name ?: "") }
    var price by remember { mutableStateOf(sub?.amount?.let { com.handytools.app.tools.Amount.typed(it) } ?: "") }
    var every by remember { mutableStateOf(sub?.rate ?: PayEvery.MONTHLY) }
    var currency by remember { mutableStateOf(sub?.currency ?: SubFinder.localCurrency()) }
    var nextText by remember { mutableStateOf(sub?.next()?.toString() ?: "") }
    val amount = com.handytools.app.tools.Amount.parse(price) ?: 0.0
    val nextDay = runCatching { LocalDate.parse(nextText.trim()) }.getOrNull()
    androidx.compose.material3.AlertDialog(onDismissRequest = done, title = { Text(t(if (sub == null) "Add one by hand" else "Change")) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.OutlinedTextField(name, { name = it }, label = { Text(t("Name")) }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("sub-name"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedTextField(price, { price = it }, label = { Text(t("Price")) }, singleLine = true, modifier = Modifier.weight(1f).testTag("sub-price"),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                androidx.compose.material3.OutlinedTextField(currency, { currency = it.uppercase().take(3) }, label = { Text(t("Currency")) }, singleLine = true, modifier = Modifier.weight(0.7f))
            }
            Text(t("How often"), fontWeight = FontWeight.SemiBold)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PayEvery.values().forEach { e -> com.handytools.app.ui.HChip(e.title, every == e) { every = e } }
            }
            androidx.compose.material3.OutlinedTextField(nextText, { nextText = it }, label = { Text(t("Next charge")) }, placeholder = { Text("2027-01-31") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        } },
        confirmButton = { androidx.compose.material3.TextButton(enabled = name.isNotBlank() && amount > 0, modifier = Modifier.testTag("sub-keep"), onClick = {
            val n = name.trim(); val svc = SubFinder.service(n)
            var s = sub ?: SubFinder.Sub(n, amount, false, null, 1, svc?.cancel, svc != null)
            if (s.amount != amount) s = s.copy(was = if (sub == null) null else s.amount)
            s = s.copy(name = n, amount = amount, every = every, yearly = every == PayEvery.YEARLY, currency = currency.takeIf { it.length == 3 }, byHand = true,
                // The date of the last charge that makes the next one fall on the day given.
                lastCharged = nextDay?.let { every.before(it) })
            SubStore.put(ctx, s, sub?.name); done()
        }) { Text(t("Keep")) } },
        dismissButton = { androidx.compose.material3.TextButton(done) { Text(t("Cancel")) } })
}
