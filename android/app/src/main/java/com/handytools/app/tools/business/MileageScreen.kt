package com.handytools.app.tools.business

import android.app.DatePickerDialog
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.ui.ChipRow
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.PowerToolPage
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Business Miles (the iPhone's Business tab tool): log a drive in seconds — where, why, how far, or one tap on a usual
 * trip — see this month and this year with a rough deduction at the IRS rate, and send the year to an accountant as a
 * spreadsheet, previewed first. Stays on the phone.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MileageScreen() {
    val ctx = LocalContext.current
    var trips by remember { mutableStateOf(MileageStore.load(ctx)) }
    var from by remember { mutableStateOf("") }
    var to by remember { mutableStateOf("") }
    var why by remember { mutableStateOf("") }
    var miles by remember { mutableStateOf("") }
    var round by remember { mutableStateOf(false) }
    var purpose by remember { mutableStateOf(Mileage.Purpose.BUSINESS) }
    var date by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var justAdded by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val thisYear = Calendar.getInstance().get(Calendar.YEAR)
    var year by remember { mutableStateOf(thisYear) }
    var editing by remember { mutableStateOf<Mileage.Trip?>(null) }
    var km by remember { mutableStateOf(MileageStore.km(ctx)) }
    var own by remember { mutableStateOf(MileageStore.own(ctx)) }
    val rule = Mileage.Rule(km, Mileage.number(own).takeIf { it > 0 }, remember { PriceListStore.symbol(ctx) })
    val month = Mileage.totals(trips, Calendar.MONTH, now, rule)
    val yr = Mileage.totals(trips, Calendar.YEAR, if (year == thisYear) now else Calendar.getInstance().apply { set(year, 11, 31, 12, 0) }.timeInMillis, rule)
    val years = Mileage.years(trips)
    val (rate, rateYear) = Mileage.rate(Mileage.Purpose.BUSINESS, year)
    fun usd(v: Double) = rule.money + String.format(Locale.US, "%,.2f", v)
    val keys = androidx.compose.ui.platform.LocalFocusManager.current
    val board = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val form = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    fun clear() { editing = null; from = ""; to = ""; why = ""; miles = ""; round = false; date = System.currentTimeMillis() }
    fun change(t: Mileage.Trip) { editing = t; from = t.from; to = t.to; why = t.why; miles = t.typed(km); round = t.roundTrip; purpose = t.purpose; date = t.date }
    androidx.compose.runtime.LaunchedEffect(editing) { if (editing != null) form.bringIntoView() }

    PowerToolPage("mileage") {
        com.handytools.app.tools.AskForWork(listOf(from, to, why, miles).takeIf { l -> l.any { it.isNotBlank() } })
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                if (years.size > 1) { ChipRow { years.take(6).forEach { y -> HChip("$y", year == y) { year = y; exporting = false } } }; Spacer(Modifier.height(6.dp)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Stat(String.format(Locale.US, "%.1f", month.total), I18n.t(if (km) "km this month" else "miles this month"), Modifier.weight(1f))
                    Box(Modifier.width(1.dp).height(34.dp).background(Handy.palette.border))
                    Stat(String.format(Locale.US, "%.1f", yr.total), I18n.f(if (km) "km in %d" else "miles in %d", year), Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (year == thisYear) I18n.t("Rough deduction this year") else I18n.f("Rough deduction for %d", year), fontSize = 12.sp, color = Handy.palette.textSecondary)
                        Text(if (km && rule.own == null) "—" else usd(yr.estimate), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.testTag("mileage-estimate"))
                    }
                    if (trips.isNotEmpty()) HSecondaryButton("Send to accountant", Modifier.width(170.dp).testTag("mileage-export")) { exporting = !exporting }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HChip("miles", !km) { km = false; MileageStore.setKm(ctx, false); editing?.let { change(it) } }
                    HChip("km", km) { km = true; MileageStore.setKm(ctx, true); editing?.let { change(it) } }
                    OutlinedTextField(own, { own = it; MileageStore.setOwn(ctx, it) }, singleLine = true, label = { Text(I18n.t(if (km) "Your rate per km" else "Your own rate"), maxLines = 2) },
                        modifier = Modifier.weight(1f).testTag("mileage-rate"), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
                if (rule.own != null) Text(I18n.fmt("At your own rate: %1\$@ for each %2\$@. An estimate, not tax advice.", rule.money + own.trim(), rule.unit), fontSize = 11.sp, color = Handy.palette.textSecondary)
                else if (km) Text(I18n.t("Type the rate your tax office or employer allows for a kilometre to see an estimate."), fontSize = 11.sp, color = Handy.palette.textSecondary)
                else Text(I18n.f("At the IRS standard rate for %d: %@ a business mile. An estimate, not tax advice — your accountant decides what you can claim.", rateYear, String.format(Locale.US, "$%.3f", rate)),
                    fontSize = 11.sp, color = Handy.palette.textSecondary)
                // The mid-year note only matters once there are drives to count (keeps the first view on one screen).
                if (!km && rule.own == null && trips.isNotEmpty() && Mileage.changedMidYear(rateYear)) Text(I18n.t("The rate went up on 1 July; drives before then count at the earlier rate."), fontSize = 11.sp, color = Handy.palette.textSecondary)
            }
        }
        if (exporting) {
            val rows = trips.filter { Calendar.getInstance().apply { timeInMillis = it.date }.get(Calendar.YEAR) == year }.sortedBy { it.date }
            HCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(if (yr.trips == 1) I18n.f(if (km) "1 drive · %@ km · about %@" else "1 drive · %@ miles · about %@", String.format(Locale.US, "%.1f", yr.total), usd(yr.estimate)) else I18n.f(if (km) "%d drives · %@ km · about %@" else "%d drives · %@ miles · about %@", yr.trips, String.format(Locale.US, "%.1f", yr.total), usd(yr.estimate)), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                    Spacer(Modifier.height(8.dp))
                    // The spreadsheet as it will open: the first rows, before it's sent.
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).border(1.dp, Handy.palette.border, RoundedCornerShape(8.dp)).testTag("mileage-preview")) {
                        SheetRow(listOf(I18n.t("Date"), I18n.t("To"), I18n.t("Why"), if (km) "km" else I18n.t("Miles")), true)
                        rows.take(8).forEach { r -> SheetRow(listOf(DateFormat.getDateInstance(DateFormat.SHORT).format(Date(r.date)), r.to, r.why, String.format(Locale.US, "%.1f", r.distance(km)))) }
                        if (rows.size > 8) SheetRow(listOf("…", "", "", ""))
                        SheetRow(listOf(I18n.t("Total"), "", "", String.format(Locale.US, "%.1f", yr.total)), true)
                    }
                    Spacer(Modifier.height(8.dp))
                    HPrimaryButton("Send spreadsheet", modifier = Modifier.testTag("mileage-send")) { MileageStore.sheetFile(ctx, year)?.let { com.handytools.app.tools.LookFirst.show(it, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet") } }
                    Text(I18n.t("Opens in Excel, Google Sheets or Numbers. Each drive is a row, with the rate and estimate beside it."), fontSize = 11.sp, color = Handy.palette.textSecondary)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        HCard(Modifier.fillMaxWidth().bringIntoViewRequester(form)) {
            Column(Modifier.padding(12.dp)) {
                Text(I18n.t(if (editing == null) "Add a drive" else "Change this drive"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                val usual = Mileage.usual(trips)
                if (usual.isNotEmpty()) {
                    Text(I18n.t("Your usual trips — tap to fill in"), fontSize = 11.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(vertical = 4.dp))
                    ChipRow { usual.forEach { t -> HChip((t.to.ifBlank { t.why }) + " · " + Mileage.plain(t.distance(km) / (if (t.roundTrip) 2 else 1)) + " " + rule.unit, false) {
                        from = t.from; to = t.to; why = t.why; miles = t.typed(km); round = t.roundTrip; purpose = t.purpose } } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(from, { from = it }, singleLine = true, label = { Text(I18n.t("From")) }, modifier = Modifier.weight(1f).testTag("mileage-from"))
                    OutlinedTextField(to, { to = it }, singleLine = true, label = { Text(I18n.t("To")) }, modifier = Modifier.weight(1f).testTag("mileage-to"))
                }
                OutlinedTextField(why, { why = it }, singleLine = true, label = { Text(I18n.t("Why — e.g. client visit, supplies run")) }, modifier = Modifier.fillMaxWidth().testTag("mileage-why"))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(miles, { miles = it }, singleLine = true, label = { Text(I18n.t(if (km) "Kilometers" else "Miles"), maxLines = 1) }, modifier = Modifier.width(128.dp).testTag("mileage-miles"),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    Text(I18n.t("Round trip"), fontSize = 14.sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
                    Switch(round, { round = it }, modifier = Modifier.testTag("mileage-round"))
                }
                Spacer(Modifier.height(8.dp))
                ChipRow { Mileage.Purpose.values().forEach { p -> HChip(p.title, purpose == p) { purpose = p } } }
                Text(I18n.t("When") + ": " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(date)), color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(vertical = 10.dp).clickable {
                        val c = Calendar.getInstance().apply { timeInMillis = date }
                        DatePickerDialog(ctx, { _, y, m, d -> date = Calendar.getInstance().apply { set(y, m, d, 12, 0) }.timeInMillis }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
                            .apply { datePicker.maxDate = System.currentTimeMillis() }.show()
                    })
                HPrimaryButton(if (editing == null) "Add drive" else "Save", enabled = Mileage.number(miles) > 0, modifier = Modifier.testTag("mileage-add")) {
                    val far = Mileage.number(miles)
                    val t = Mileage.Trip(editing?.id ?: MileageStore.newId(), date, from.trim(), to.trim(), why.trim(), if (km) far / Mileage.PER_MILE else far, round, purpose, if (km) far else null)
                    if (editing == null) MileageStore.add(ctx, t) else MileageStore.update(ctx, t)
                    trips = MileageStore.load(ctx); justAdded = t.id; clear(); keys.clearFocus(); board?.hide()
                }
                if (editing != null) HTextButton(I18n.t("Cancel")) { clear(); keys.clearFocus() }
                if (Mileage.number(miles) <= 0 && !km) Text(I18n.t("Type how many miles the drive was."), fontSize = 11.sp, color = Handy.palette.textSecondary)
            }
        }
        if (trips.isNotEmpty()) HCard(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Column(Modifier.padding(12.dp)) {
                Text(I18n.t("Your drives"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                var asking by remember { mutableStateOf<String?>(null) }
                trips.take(30).forEach { t ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(if (justAdded == t.id) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent)
                        .testTag("mileage-drive").combinedClickable(onClick = { asking = null; change(t) }, onLongClick = { asking = t.id }).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(listOf(t.from, t.to).filter { it.isNotBlank() }.joinToString(" → ").ifBlank { I18n.t(t.purpose.title) }, fontWeight = FontWeight.SemiBold, maxLines = 1, color = MaterialTheme.colorScheme.onBackground)
                            Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(t.date)) + (if (t.why.isBlank()) "" else " · " + t.why) + (if (t.roundTrip) " · " + I18n.t("round trip") else ""),
                                fontSize = 11.sp, maxLines = 1, color = Handy.palette.textSecondary)
                        }
                        Text(String.format(Locale.US, "%.1f ", t.distance(km)) + rule.unit, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                    }
                    if (asking == t.id) Row {
                        HTextButton(I18n.t("Delete this drive")) { MileageStore.remove(ctx, t); trips = MileageStore.load(ctx); asking = null; if (editing?.id == t.id) clear() }
                        HTextButton(I18n.t("Keep it")) { asking = null }
                    }
                }
                if (trips.size > 30) Text(I18n.f("And %d more in the spreadsheet.", trips.size - 30), fontSize = 11.sp, color = Handy.palette.textSecondary)
                Text(I18n.t("Tap a drive to change it; touch and hold to delete."), fontSize = 11.sp, color = Handy.palette.textSecondary)
            }
        }
        Text(I18n.t("Stays on your phone. Nothing is uploaded."), fontSize = 11.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun Stat(v: String, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(v, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
        com.handytools.app.ui.WholeWords(label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = Handy.palette.textSecondary, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
private fun SheetRow(cells: List<String>, head: Boolean = false) {
    Row(Modifier.fillMaxWidth().background(if (head) MaterialTheme.colorScheme.surface else androidx.compose.ui.graphics.Color.Transparent).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        cells.forEachIndexed { i, c ->
            Text(c, fontSize = 12.sp, fontWeight = if (head) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, color = MaterialTheme.colorScheme.onBackground,
                textAlign = if (i == 3) TextAlign.End else TextAlign.Start, modifier = Modifier.weight(if (i == 0) 1.1f else 1f))
        }
    }
}
