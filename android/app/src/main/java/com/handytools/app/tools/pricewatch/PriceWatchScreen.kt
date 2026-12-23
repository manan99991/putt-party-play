package com.handytools.app.tools.pricewatch

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.Permissions
import com.handytools.app.ui.ChipRow
import com.handytools.app.ui.ExampleCard
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Price Watch (the iPhone's Price Watch): "tell me when this page's price drops below $50". Paste a product, flight or
 * rate page, choose drops below / goes above / changes, Check now to see the number Tenzy reads (and tap another if
 * it's the wrong one), then set it once — the phone checks a few times a day and tells you once when it crosses.
 */
@Composable
fun PriceWatchScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pages by remember { mutableStateOf(PageWatcher.load(ctx)) }
    var adding by remember { mutableStateOf(false) }
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var watch by remember { mutableStateOf(Watch(Condition.BELOW, 0.0, "")) }
    var valueText by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<String?>(null) }
    var choices by remember { mutableStateOf<List<Pair<Double, String>>>(emptyList()) }
    var checking by remember { mutableStateOf(false) }
    var notifOff by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> notifOff = !ok }
    val pageUrl = PageReader.url(url)

    fun startAdding() { adding = true; found = null; name = ""; valueText = ""; url = ""; choices = emptyList(); watch = Watch(Condition.BELOW, 0.0, "") }

    /** Check now: fetch the page and show the number Tenzy would watch. */
    fun testNow() {
        val u = pageUrl ?: return
        testing = true; found = null
        scope.launch {
            val probe = PageWatch("probe", name.ifBlank { PageReader.host(u) }, u, watch)
            val (r, text) = withContext(Dispatchers.IO) {
                val f = PageWatcher.fetch(u, null)
                PageWatcher.check(probe).first to (f as? PageWatcher.Fetch.Text)?.text
            }
            choices = text?.let { PageReader.candidates(it) }.orEmpty()
            testing = false
            val v = r.lastValue
            if (v != null) {
                val past = watch.condition != Condition.CHANGES && NumberReader.evaluate(watch, v, Memory(), 0).first
                val near = watch.near.trim()
                found = I18n.t("Found") + " " + NumberReader.plain(v) + (if (near.isEmpty()) "" else " " + I18n.t("next to") + " “$near”") + ". " +
                    I18n.t(if (watch.condition == Condition.CHANGES) "You'll hear when it changes." else if (past) "It's already past your number — you'd get an alert on the first check."
                        else "Not past your number yet — you'll get one alert when it is.")
                if (valueText.isEmpty() && watch.condition == Condition.BELOW) { valueText = NumberReader.plain(Math.rint(v * 0.9)); watch = watch.copy(value = Math.rint(v * 0.9)) }
            } else found = I18n.t(r.problem ?: "No number found on the page.")
        }
    }

    PowerToolPage("pricewatch") {
        if (notifOff) HCard(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            Column(Modifier.padding(12.dp)) {
                Text(I18n.t("Notifications are off for Tenzy, so a price drop can't reach you."), fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground)
                HTextButton(I18n.t("Turn them on")) {
                    runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }
        }
        if (pages.isEmpty() && !adding) ExampleCard("Running shoes · drops below 90 — checked a few times a day; you hear once when it does.") {
            Column {
                Row { Text(I18n.t("Running shoes"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f)); Text("$104.99", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground) }
                Text(I18n.t("Tells you when it drops below 90"), fontSize = 12.sp, color = Handy.palette.textSecondary)
            }
        }
        pages.forEach { p ->
            HCard(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, fontWeight = FontWeight.SemiBold, maxLines = 1, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
                        p.lastValue?.let { Text(NumberReader.plain(it), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground) }
                    }
                    Text(if (p.watch.condition == Condition.CHANGES) I18n.t("Tells you when it changes") else I18n.t("Tells you when it") + " " + I18n.t(p.watch.condition.label) + " " + NumberReader.plain(p.watch.value),
                        fontSize = 12.sp, color = Handy.palette.textSecondary)
                    if (p.problem != null) Text(I18n.t(p.problem), fontSize = 12.sp, color = com.handytools.app.ui.HandyColors.Danger)
                    else p.lastChecked?.let { Text(I18n.t("Checked") + " " + android.text.format.DateUtils.getRelativeTimeSpanString(it), fontSize = 11.sp, color = Handy.palette.textSecondary) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HTextButton(I18n.t("Open page")) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { pages = pages.filter { it.id != p.id }; PageWatcher.save(ctx, pages) }) { Icon(Icons.Outlined.Delete, I18n.t("Stop watching")) }
                    }
                }
            }
        }
        if (adding) HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                OutlinedTextField(url, { url = it }, singleLine = true, label = { Text(I18n.t("Paste the page link")) }, modifier = Modifier.fillMaxWidth().testTag("pricewatch-url"),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                if (url.isEmpty()) HTextButton(I18n.t("Paste")) {
                    scope.launch {
                        val t = com.handytools.app.tools.Pasted.words(ctx).orEmpty()
                        Regex("""https?://\S+""").find(t)?.value?.let { url = it } ?: run { note = I18n.t("There's no link on the clipboard — copy the page's link first.") }
                    }
                }
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(I18n.t("Name, e.g. Running shoes")) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                ChipRow { Condition.values().forEach { c -> HChip(c.label, watch.condition == c) { watch = watch.copy(condition = c) } } }
                if (watch.condition != Condition.CHANGES) OutlinedTextField(valueText, { t -> valueText = t; NumberReader.number(t)?.let { watch = watch.copy(value = it) } }, singleLine = true,
                    label = { Text(I18n.t("The number")) }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(watch.near, { watch = watch.copy(near = it) }, singleLine = true, label = { Text(I18n.t("Words next to it (optional), e.g. Price, Sale")) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                HSecondaryButton(if (testing) "Checking…" else "Check now", enabled = !testing && pageUrl != null, modifier = Modifier.testTag("pricewatch-test")) { testNow() }
                found?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 6.dp)) }
                if (choices.size > 1) {
                    Text(I18n.t("Not the right price? Tap the one to watch:"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 6.dp))
                    ChipRow {
                        choices.forEach { (v, words) ->
                            Column(Modifier.clip(RoundedCornerShape(10.dp)).border(1.dp, Handy.palette.border, RoundedCornerShape(10.dp))
                                .clickable { watch = watch.copy(near = words); testNow() }.padding(horizontal = 10.dp, vertical = 6.dp).testTag("pricewatch-choice")) {
                                Text(NumberReader.plain(v), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                                if (words.isNotEmpty()) Text(words, fontSize = 11.sp, maxLines = 1, color = Handy.palette.textSecondary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                HPrimaryButton(if (starting) "Checking…" else "Start watching", enabled = !starting && pageUrl != null && (watch.condition == Condition.CHANGES || (NumberReader.number(valueText) ?: 0.0) > 0), modifier = Modifier.testTag("pricewatch-save")) {
                    val u = pageUrl ?: return@HPrimaryButton
                    if (!Permissions.canPostNotifications(ctx) && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                    val p0 = PageWatch(PageWatcher.newId(), name.trim().ifEmpty { PageReader.host(u) }, u, watch)
                    scope.launch {
                        starting = true
                        val (p, line) = withContext(Dispatchers.IO) { PageWatcher.check(p0) }
                        starting = false
                        // Nothing to watch: it says so and stays here, instead of watching a number that isn't there.
                        if (p.lastValue == null) { found = I18n.t(p.problem ?: "No number found on the page."); return@launch }
                        pages = pages + p; PageWatcher.save(ctx, pages)
                        if (line != null) PageWatcher.post(ctx, p, line)
                        adding = false
                    }
                }
                HTextButton(I18n.t("Cancel")) { adding = false }
            }
        } else if (pages.size < PageWatcher.LIMIT) HPrimaryButton("Watch a page", modifier = Modifier.padding(top = 10.dp).testTag("pricewatch-add")) { startAdding() }
        else Text(I18n.t("Up to 10 pages, to keep it light on your battery."), fontSize = 12.sp, color = Handy.palette.textSecondary)
        if (pages.isNotEmpty() && !adding) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HSecondaryButton(if (checking) "Checking…" else "Check all now", Modifier.weight(1f), enabled = !checking) {
                    checking = true
                    scope.launch { withContext(Dispatchers.IO) { PageWatcher.checkAll(ctx, force = true) }; pages = PageWatcher.load(ctx); checking = false }
                }
                HSecondaryButton("Test run", Modifier.weight(1f).testTag("pricewatch-testrun")) {
                    if (!Permissions.canPostNotifications(ctx)) { notifOff = true; if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS); return@HSecondaryButton }
                    val p = pages.first()
                    val sample = NumberReader.sample(p.watch, p.lastValue)
                    PageWatcher.post(ctx, p, NumberReader.message(p.watch, sample, p.lastValue, p.name), test = true)
                    note = I18n.t("Test sent — check your notifications. That's what you'll see when it crosses.")
                }
            }
        }
        note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp)) }
        Text(I18n.t("Reads the page the way a browser first gets it. A few shops only show prices after running scripts — Check now tells you straight away if a page won't work. Nothing about you is sent anywhere."),
            fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 10.dp))
    }
}
