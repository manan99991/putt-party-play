package com.handytools.app.ui

import android.Manifest
import android.content.Context
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.Permissions
import com.handytools.app.tools.autoruns.Autoruns
import com.handytools.app.tools.bin.AppBin
import com.handytools.app.tools.builder.ChainStore
import com.handytools.app.tools.builder.HistoryScreen
import com.handytools.app.tools.builder.OwnReminders
import com.handytools.app.tools.builder.ReminderSetCard
import com.handytools.app.tools.builder.ReminderWords
import com.handytools.app.tools.builder.RunHistory
import com.handytools.app.tools.builder.SheetStore
import com.handytools.app.tools.builder.SheetsScreen
import com.handytools.app.tools.health.HealthTools

/**
 * My stuff (the iPhone's middle tab, 12 Dec — Manan couldn't find his reminders on Android): everything that's
 * yours in one place. A hero with your counts (each one opens its list), Build a helper and Set an autorun,
 * Recently deleted, then reminders: make your own in one sentence, and everything set, each with a Test run.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MyStuffScreen(onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var page by remember { mutableStateOf<String?>(null) }   // "sheets" | "results": shown in place, Back returns here
    LaunchedEffect(HomeAsk.list) { HomeAsk.list?.let { page = it; HomeAsk.list = null } }
    when (page) {
        "sheets" -> { androidx.activity.compose.BackHandler { page = null }; Box(Modifier.fillMaxSize().statusBarsPadding()) { SheetsScreen { page = null } }; return }
        "results" -> { androidx.activity.compose.BackHandler { page = null }; Box(Modifier.fillMaxSize().statusBarsPadding()) { HistoryScreen { page = null } }; return }
    }

    // Read fresh each time the tab is shown (and after a change here).
    val counts = remember(refresh) { MyStuffCounts.now(ctx) }
    val reminders = remember(refresh) { OwnReminders.load(ctx) }
    val health = remember(refresh) { HealthTools.running(ctx) }
    val autoruns = remember(refresh) { Autoruns.on(ctx) }
    val binCount = remember(refresh) { runCatching { AppBin.all(ctx, purge = false).size }.getOrDefault(0) }
    var allowed by remember { mutableStateOf(Permissions.canPostNotifications(ctx)) }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok }

    var said by remember { mutableStateOf("") }
    val typing = androidx.compose.ui.platform.LocalFocusManager.current
    var justSet by remember { mutableStateOf<OwnReminders.Reminder?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var tested by remember { mutableStateOf<String?>(null) }
    var notYet by remember { mutableStateOf<Pair<com.handytools.app.tools.health.NotYet, String>?>(null) }
    val uses24h = DateFormat.is24HourFormat(ctx)

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = HandyTokens.Gutter, vertical = HandyTokens.Space16).testTag("mystuff"),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space16)
    ) {
        // 1. The hero: what you have, each count opens its list.
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF7B5CFF), Color(0xFF4F46E5), Color(0xFF0EA5E9))))
                .padding(HandyTokens.Space16),
            verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)
        ) {
            Text(I18n.t("My stuff"), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(I18n.t("Your helpers, autoruns, results and sheets, all in one place."), color = Color.White.copy(alpha = 0.9f),
                style = MaterialTheme.typography.bodyMedium)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.14f))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(16.dp)).padding(vertical = HandyTokens.Space8),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CountChip(counts.helpers, if (counts.helpers == 1) "helper" else "helpers", Modifier.weight(1f)) { com.handytools.app.tools.builder.BuilderHandoff.openMine = true; onOpen("builder") }
                ChipDivider()
                CountChip(counts.on, "running", Modifier.weight(1f)) { onOpen("autoruns") }
                ChipDivider()
                CountChip(counts.results, if (counts.results == 1) "result kept" else "results kept", Modifier.weight(1f)) { page = "results" }
                ChipDivider()
                CountChip(counts.sheets, if (counts.sheets == 1) "sheet" else "sheets", Modifier.weight(1f)) { page = "sheets" }
            }
        }

        // A question in your own words, answered from what's kept here.
        HCard(Modifier.fillMaxWidth().testTag("mine-ask"), onClick = { onOpen("ask") }) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = HandyTokens.Space12), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                Icon(Icons.Outlined.Search, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text(I18n.t("Ask your stuff"), style = MaterialTheme.typography.titleSmall)
                    Text(I18n.t("What did the drill cost?"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                }
                Icon(Icons.Outlined.ChevronRight, null, tint = Handy.palette.textSecondary)
            }
        }

        // 2. Make something new.
        Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            BigTile("Build a helper", "Start from one of ours or say what you need", Icons.Outlined.AutoAwesome, Color(0xFF7B5CFF),
                Modifier.weight(1f).testTag("mine-buildhelper")) { onOpen("builder") }
            BigTile("Set an autorun", "Jobs Tenzy does for you each day, or a nudge at a time", Icons.Outlined.Schedule, Color(0xFFF97316),
                Modifier.weight(1f).testTag("mine-smartruns")) { onOpen("autoruns") }
        }

        // 3. Nothing deleted in Tenzy is gone for good: 30 days here.
        HCard(Modifier.fillMaxWidth().testTag("mine-recentlydeleted"), onClick = { onOpen("recentlydeleted") }) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = HandyTokens.Space12), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                Icon(Icons.Outlined.Restore, null, tint = MaterialTheme.colorScheme.primary)
                Text(I18n.t("Recently deleted"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2)
                if (binCount > 0) Text("$binCount", style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                Icon(Icons.Outlined.ChevronRight, null, tint = Handy.palette.textSecondary)
            }
        }

        // 4. Build your own reminder, in one sentence.
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF7B5CFF), Color(0xFF9F7AEA))))
                .padding(HandyTokens.Space16).testTag("auto-own"),
            verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                Icon(Icons.Outlined.NotificationsActive, null, tint = Color.White)
                Text(I18n.t("Build your own reminder"), color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text(I18n.t("Say what and when — it reminds you, and can open the tool you need."), color = Color.White.copy(alpha = 0.9f),
                style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(said, { said = it; note = null; notYet = null }, Modifier.fillMaxWidth().testTag("reminder-input"),
                placeholder = { Text(I18n.t("e.g. remind me to call Mom every Sunday at 6pm")) }, singleLine = true,
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface, unfocusedContainerColor = MaterialTheme.colorScheme.surface))
            HPrimaryButton("Set reminder", Modifier.fillMaxWidth().testTag("reminder-set-button"), enabled = said.isNotBlank()) {
                val parsed = ReminderWords.inItsOwnBox(said)
                val absent = com.handytools.app.tools.health.NotYet.of(said)
                if (absent != null) { notYet = absent to said; note = null }
                else if (parsed == null) note = I18n.t("Say what and when, like “water the plants every Saturday at 9am”.")
                else {
                    val r = OwnReminders.from(parsed)
                    OwnReminders.add(ctx, r)
                    justSet = r; said = ""; note = null; refresh++; typing.clearFocus()
                }
            }
            note?.let { Text(com.handytools.app.I18n.t(it), color = Color.White, style = MaterialTheme.typography.bodySmall) }
        }
        notYet?.let { (n, words) -> com.handytools.app.tools.health.NotYetCard(n, words) }
        justSet?.let { r ->
            // The answer comes into view: it was under the fold, and nothing seemed to happen.
            val here = remember(r.id) { androidx.compose.foundation.relocation.BringIntoViewRequester() }
            androidx.compose.runtime.LaunchedEffect(r.id) { kotlinx.coroutines.delay(350); here.bringIntoView() }
            Box(Modifier.bringIntoViewRequester(here)) { ReminderSetCard(r) { justSet = null; refresh++ } }
        }

        if (!allowed) {
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(HandyTokens.Space12), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space4)) {
                    Text(I18n.t("Notifications are off for Tenzy"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                    Text(I18n.t("Nothing below can reach you until they're on."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                    HSecondaryButton("Turn on notifications", Modifier.fillMaxWidth()) {
                        if (Build.VERSION.SDK_INT >= 33) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else com.handytools.app.ui.Outside.open(ctx, android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
        }

        // 5. Everything set and running, each with Test run and a way to change it.
        Text(I18n.t("Set and running"), style = MaterialTheme.typography.titleSmall, color = Handy.palette.textSecondary)
        val nothing = reminders.isEmpty() && health == null && autoruns.isEmpty() && counts.scheduledTools == 0
        if (nothing) {
            HCard(Modifier.fillMaxWidth()) {
                Text(I18n.t("Nothing is set yet. Switch one on above — each takes a minute and has a Test run."),
                    Modifier.padding(HandyTokens.Space12), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
            }
        }
        reminders.sortedBy { it.next(System.currentTimeMillis()) ?: Long.MAX_VALUE }.forEach { r ->
            RunningRow(r.text, r.label(uses24h), testLabel = if (tested == r.id) "Sent — check the top of the screen" else "Test run",
                tag = "reminder-${r.id}",
                onTest = { OwnReminders.show(ctx, r); tested = r.id },
                secondLabel = "Remove", onSecond = {
                    OwnReminders.toBin(ctx, r); refresh++
                })
        }
        health?.let { h -> RunningRow(I18n.t(h.title), h.line, testLabel = "Open", tag = "running-${h.route}", onTest = { onOpen(h.route) }) }
        autoruns.forEach { k ->
            RunningRow(Autoruns.line(k), I18n.t("An autorun"), testLabel = "Open", tag = "running-${k.id}", onTest = { onOpen("autoruns") })
        }
        if (counts.scheduledTools > 0) {
            RunningRow(I18n.t("Your helpers on a schedule"), if (counts.scheduledTools == 1) I18n.t("1 helper") else "${counts.scheduledTools} " + I18n.t("helpers"),
                testLabel = "Open", tag = "running-helpers", onTest = { com.handytools.app.tools.builder.BuilderHandoff.openMine = true; onOpen("builder") })
        }
        Text(I18n.t("Reminders come from your phone itself, so they arrive even when Tenzy is closed."),
            style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        Spacer(Modifier.height(HandyTokens.Space16))
    }
}

/** The four counts in My stuff's hero — the same numbers the lists show. */
object MyStuffCounts {
    data class Counts(val helpers: Int, val on: Int, val results: Int, val sheets: Int, val scheduledTools: Int)

    fun now(ctx: Context): Counts {
        val chains = runCatching { ChainStore.load(ctx) }.getOrDefault(emptyList())
        val scheduled = chains.count { it.schedule != null }
        val on = runCatching { Autoruns.on(ctx).size }.getOrDefault(0) + runCatching { OwnReminders.load(ctx).size }.getOrDefault(0) + scheduled + (if (HealthTools.running(ctx) != null) 1 else 0)
        return Counts(
            helpers = chains.size,
            on = on,
            results = runCatching { RunHistory.all(ctx).size }.getOrDefault(0),
            sheets = runCatching { SheetStore.all(ctx).size }.getOrDefault(0),
            scheduledTools = scheduled
        )
    }
}

@Composable
private fun CountChip(n: Int, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.heightIn(min = 48.dp).clickable(onClick = onClick).testTag("mine-count-$label"), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Text("$n", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(I18n.t(label), color = Color.White.copy(alpha = 0.9f), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ChipDivider() = Box(Modifier.width(1.dp).height(28.dp).background(Color.White.copy(alpha = 0.3f)))

@Composable
private fun BigTile(title: String, sub: String, icon: ImageVector, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.heightIn(min = 150.dp).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface)
            .border(1.dp, tint.copy(alpha = 0.5f), RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(HandyTokens.Space12),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).background(tint), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White)
        }
        Text(I18n.t(title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2)
        Text(I18n.t(sub), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
    }
}

@Composable
private fun RunningRow(title: String, sub: String, testLabel: String, tag: String, onTest: () -> Unit,
                       secondLabel: String? = null, onSecond: (() -> Unit)? = null) {
    HCard(Modifier.fillMaxWidth().testTag(tag)) {
        Column(Modifier.padding(HandyTokens.Space12), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space4)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(com.handytools.app.I18n.t(sub), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                TextButton(onTest) { Text(I18n.t(testLabel)) }
                if (secondLabel != null && onSecond != null) TextButton(onSecond) { Text(I18n.t(secondLabel)) }
            }
        }
    }
}
