package com.handytools.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.handytools.app.BuildConfig
import com.handytools.app.HandyApp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.DarkMode

const val PRIVACY_URL = "https://manan99991.github.io/tenzy/privacy.html"
const val SUPPORT_EMAIL = "tenzy.app@gmail.com"

@Composable
fun SettingsScreen(onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val premium by HandyApp.instance.billing.isPremium.collectAsState()
    var showAbout by remember { mutableStateOf(false) }

    if (showAbout) AboutDialog(onDismiss = { showAbout = false })

    var themesOpen by remember { mutableStateOf(false) }
    var languagesOpen by remember { mutableStateOf(false) }
    var helpOpen by remember { mutableStateOf(false) }
    if (helpOpen) HelpDialog { helpOpen = false }
    val t = com.handytools.app.I18n
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = HandyTokens.Gutter),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // The concepts' head (13 Dec): a big title and one line on the aurora — the same as the iPhone.
            Column(Modifier.padding(top = HandyTokens.Space8)) {
                Text(t.t("Settings"), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                Text(t.t(com.handytools.app.I18n.t("Make Tenzy yours")), fontSize = 16.sp, color = Handy.palette.textSecondary)
            }

            // Tenzy Pro banner: crown square, what it is, a lime See Pro.
            Row(Modifier.fillMaxWidth().glass(22.dp, tint = Color(0xFF8B5CFF), hero = true)
                .clickable {
                    if (!premium) onOpen("paywall")
                    else if (!BuildConfig.INTERNAL_UNLOCK) com.handytools.app.ui.Outside.open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/account/subscriptions?sku=tenzy_pro_yearly&package=${ctx.packageName}")))
                }
                .padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Color(0xFF9B6BFF), Color(0xFF5B3BE0)))),
                    contentAlignment = Alignment.Center) { Icon(Icons.Outlined.WorkspacePremium, null, tint = Color.White) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.t("Tenzy Pro"), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                    Text(if (BuildConfig.INTERNAL_UNLOCK) "Testing build" else if (premium) t.t(com.handytools.app.I18n.t("Every helper, no limits"))
                        else t.f("%@ a month", HandyApp.instance.billing.monthlyPriceShown),
                        fontSize = 13.sp, color = Handy.palette.textSecondary)
                }
                Spacer(Modifier.width(4.dp))
                Text(t.t(if (premium && !BuildConfig.INTERNAL_UNLOCK) com.handytools.app.I18n.t("Manage") else "See Pro"), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    color = HandyColors.OnAccent, maxLines = 1,
                    modifier = Modifier.clip(CircleShape).background(HandyColors.Accent).padding(horizontal = 16.dp, vertical = 8.dp))
            }

            // 1 — look, business, permissions.
            Group {
                Row2(Icons.Outlined.DarkMode, 0xFF7B5CFF, t.t("Theme"), value = (ThemeStore.selected.value ?: ThemeStore.load(ctx)).title,
                    chevron = if (themesOpen) Icons.Outlined.ExpandLess else Icons.Outlined.ChevronRight) { themesOpen = !themesOpen }
                if (themesOpen) Box(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) { ThemePicker(com.handytools.app.ToolsOpen.watch()) { onOpen("paywall") } }
                Divider2()
                Row2(Icons.Outlined.Language, 0xFF3B82F6, t.t("Language"), value = t.choices.first { it.first == t.chosen(ctx) }.let { if (it.first.isEmpty()) t.t(it.second) else it.second },
                    chevron = if (languagesOpen) Icons.Outlined.ExpandLess else Icons.Outlined.ChevronRight, modifier = Modifier.testTag("set-language")) { languagesOpen = !languagesOpen }
                if (languagesOpen) com.handytools.app.ui.ChipFlow(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    t.choices.forEach { (code, name) ->
                        HChip(if (code.isEmpty()) t.t(name) else name, t.chosen(ctx) == code) {
                            t.choose(ctx, code); com.handytools.app.IconShortcuts.set(ctx); com.handytools.app.tools.hostActivity(ctx)?.recreate()
                        }
                    }
                }
                Divider2()
                Row2(Icons.Outlined.Notifications, 0xFFEC4899, t.t("Alerts"), t.t("Choose which ones you hear")) {
                    com.handytools.app.ui.Outside.open(ctx, Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                Divider2()
                Row2(Icons.Outlined.Tune, 0xFF22C55E, t.t("Permissions"), t.t("Camera, mic, location, photos")) {
                    com.handytools.app.ui.Outside.open(ctx, Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                Divider2()
                Row2(Icons.Outlined.Autorenew, 0xFFEC4899, t.t("Smart autoruns"), t.t("Small jobs done for you each day")) { onOpen("autoruns") }
                Divider2()
                BusinessSwitchRow()
            }

            // 2 — help.
            Group {
                Row2(Icons.Outlined.HelpOutline, 0xFFA855F7, t.t("Help and how-tos"), t.t("How Tenzy works, and all it does")) { helpOpen = true }
                Divider2()
                Row2(Icons.Outlined.Star, 0xFFF59E0B, t.t("Rate Tenzy"), t.t("30 seconds, means a lot")) {
                    com.handytools.app.ui.Outside.open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${ctx.packageName}")))
                }
                Divider2()
                Row2(Icons.Outlined.Share, 0xFF0EA5E9, t.t("Share Tenzy with a friend")) {
                    com.handytools.app.ui.Outside.open(ctx, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "https://play.google.com/store/apps/details?id=${ctx.packageName}"), null))
                }
                Divider2()
                Row2(Icons.Outlined.Mail, 0xFF6366F1, t.t("Send feedback"), SUPPORT_EMAIL) {
                    com.handytools.app.ui.Outside.open(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$SUPPORT_EMAIL?subject=Tenzy%20Android%20${BuildConfig.VERSION_NAME}")))
                }
            }

            // 3 — purchases and subscription (store-expected, and they fill what used to be dead space below).
            Group {
                Row2(Icons.Outlined.Restore, 0xFF14B8A6, t.t("Restore purchases"), t.t("Already Pro on this account? Get it back")) {
                    android.widget.Toast.makeText(ctx, t.t("Checking your purchases…"), android.widget.Toast.LENGTH_SHORT).show()
                    scope.launch {
                        HandyApp.instance.billing.refreshEntitlement()
                        android.widget.Toast.makeText(ctx, t.t(if (HandyApp.instance.billing.isPremium.value) "Tenzy Pro restored." else "No earlier purchase found on this account."), android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
                Divider2()
                Row2(Icons.Outlined.CreditCard, 0xFF8B5CFF, t.t("Manage subscription"), t.t("Change or cancel in Google Play")) {
                    com.handytools.app.ui.Outside.open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/account/subscriptions?sku=tenzy_pro_yearly&package=${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }

            // Only for someone who saved medicines in an earlier version: their list, to read or export.
            if (com.handytools.app.tools.notice.OldMedicines.saved(ctx)) Group {
                Row2(Icons.Outlined.Description, 0xFFEF4444, t.t("Your saved medicine list"), t.t("Reminders have stopped. View or export it")) { onOpen("oldmedicines") }
            }

            // 4 — privacy and legal.
            Group {
                Row2(Icons.Outlined.Lock, 0xFF10B981, t.t("Privacy"), t.t("Your photos, files and words stay on your phone")) { onOpen("privacy") }
                Divider2()
                Row2(Icons.Outlined.Policy, 0xFF0EA5E9, t.t("Privacy Policy"), t.t("How your data is handled")) {
                    com.handytools.app.ui.Outside.open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://manan99991.github.io/tenzy/privacy.html")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                Divider2()
                Row2(Icons.Outlined.Description, 0xFF64748B, t.t("Terms of Service"), t.t("The agreement in plain words")) {
                    com.handytools.app.ui.Outside.open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://manan99991.github.io/tenzy/terms.html")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                Divider2()
                Row2(Icons.Outlined.Info, 0xFF64748B, t.t("About Tenzy"), t.t("Version") + " " + BuildConfig.VERSION_NAME) { showAbout = true }
            }
            Spacer(Modifier.height(HandyTokens.Space8))
            // A quiet version footer so the page reads as finished on a tall screen — no dead space below the last card.
            Text("Tenzy ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})", fontSize = 12.sp,
                color = Handy.palette.textSecondary, modifier = Modifier.fillMaxWidth().padding(vertical = HandyTokens.Space8), textAlign = TextAlign.Center)
            ReviewerEntry()
            Spacer(Modifier.height(HandyTokens.Space8))
        }
        NavBarSpace()
    }
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().glass(22.dp)) { content() }
}

@Composable
private fun Divider2() {
    Box(Modifier.padding(start = 62.dp).fillMaxWidth().height(0.75.dp).background(Handy.palette.border.copy(alpha = 0.6f)))
}

/** One row of the concepts' grouped list: a coloured icon square, the name, a line or the value, a chevron. */
@Composable
internal fun Row2(icon: ImageVector, hex: Long, title: String, sub: String? = null, value: String? = null,
                 chevron: ImageVector = Icons.Outlined.ChevronRight, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val tint = Color(hex)
    Row(modifier.fillMaxWidth().heightIn(min = 54.dp).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.testTag("set-tile").size(34.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.7f)))),
            contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(19.dp), tint = Color.White) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onBackground)
            // Wraps rather than being cut: a line that ends in "…" says nothing.
            if (sub != null) Text(sub, fontSize = 12.sp, lineHeight = 15.sp, color = Handy.palette.textSecondary)
        }
        if (value != null) Text(value, fontSize = 15.sp, color = Handy.palette.textSecondary, maxLines = 1)
        if (trailing != null) trailing() else Icon(chevron, null, Modifier.size(20.dp), tint = Handy.palette.textSecondary)
    }
}

/** The full tool catalogue on its own page, so Settings stays short. Reached from the "All N tools" row. */
@Composable
fun AllToolsScreen(onOpen: (String) -> Unit) {
    val premium = com.handytools.app.ToolsOpen.watch()
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = HandyTokens.Gutter)) {
        Spacer(Modifier.height(HandyTokens.Space8))
        Text(com.handytools.app.I18n.t("What Tenzy does"), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(HandyTokens.Space8))
        Text(com.handytools.app.I18n.t("Every tool, in one place — tap any to open it. It all runs on your phone."),
            style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        Spacer(Modifier.height(HandyTokens.Space16))
        TOOLS.forEach { t -> MapRow(HomeShelves.jobName(t.route) ?: t.name, t.blurb, pro = ToolGate.isPro(t.route) && !premium) { onOpen(t.route) } }
        Spacer(Modifier.height(HandyTokens.Space24))
    }
}

/** One line in the "What Tenzy does" map: the tool's name and what it's for, tappable to open it. */
@Composable
private fun MapRow(name: String, blurb: String, pro: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .clickable { onClick() }.padding(vertical = HandyTokens.Space12),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(com.handytools.app.I18n.t(name), style = MaterialTheme.typography.bodyLarge)
            Text(com.handytools.app.I18n.t(blurb), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
        if (pro) {
            Text(com.handytools.app.I18n.t("PRO"), color = HandyColors.OnAccent, style = MaterialTheme.typography.labelSmall,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                modifier = Modifier.padding(end = HandyTokens.Space8)
                    .background(HandyColors.Accent, androidx.compose.foundation.shape.RoundedCornerShape(50))
                    .padding(horizontal = HandyTokens.Space8, vertical = 2.dp))
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = Handy.palette.textSecondary)
    }
}

/** Store reviewers can't buy or start a trial: they type the code we gave the store. Quiet, at the very bottom, and it says plainly
 *  what it is, what it isn't, and when it ends. */
@Composable
internal fun ReviewerEntry() {
    val t = com.handytools.app.I18n
    val access = HandyApp.instance.reviewer
    val until by access.until.collectAsState()
    val open = until > 0 && access.isOpen
    var show by remember { mutableStateOf(false) }
    val end = remember(until) { java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG).format(java.util.Date(until)) }
    Text(if (open) t.f("Reviewer access until %@", end) else t.t("Reviewer access"), fontSize = 12.sp, color = Handy.palette.textSecondary, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { show = true }.padding(vertical = 14.dp).testTag("reviewer-entry"))
    if (!show) return
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!busy) show = false },
        title = { Text(t.t("Reviewer access")) },
        text = {
            Column {
                if (open) Text(t.f("Every tool is open on this phone until %@. This isn't a subscription, and nothing is charged.", end), modifier = Modifier.testTag("reviewer-open"))
                else {
                    Text(t.t("For app store reviewers. The code opens every tool on this phone for 14 days. It isn't a subscription, and nothing is charged."),
                        style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
                    Spacer(Modifier.height(HandyTokens.Space12))
                    androidx.compose.material3.OutlinedTextField(typed, { typed = it.take(80); said = null }, label = { Text(t.t("Reviewer code")) }, singleLine = true, enabled = !busy,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Characters,
                            autoCorrectEnabled = false, keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth().testTag("reviewer-code"))
                }
                (if (busy) t.t("Checking…") else said)?.let { Spacer(Modifier.height(HandyTokens.Space8)); Text(it, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
            }
        },
        confirmButton = {
            if (open) TextButton(onClick = { show = false }) { Text(t.t("Close")) }
            else TextButton(enabled = !busy && typed.isNotBlank(), onClick = {
                busy = true
                scope.launch {
                    val a = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { access.enter(typed) }
                    busy = false
                    said = when (a) {
                        is com.handytools.app.billing.ReviewerAccess.Answer.Opened -> { typed = ""; null }
                        com.handytools.app.billing.ReviewerAccess.Answer.Wrong -> t.t("That code isn't right.")
                        is com.handytools.app.billing.ReviewerAccess.Answer.Wait -> t.f("Too many wrong tries. Try again in %d minutes.", a.minutes)
                    }
                }
            }) { Text(t.t("Open the tools")) }
        },
        dismissButton = {
            if (open) TextButton(onClick = { access.turnOff(); show = false }) { Text(t.t("Turn off")) }
            else TextButton(enabled = !busy, onClick = { show = false }) { Text(t.t("Close")) }
        },
    )
}

/** The three things to know, and the way to write to us. */
@Composable
private fun HelpDialog(onDismiss: () -> Unit) {
    val t = com.handytools.app.I18n
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t.t("Help and how-tos")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf("Say what you need" to "Type it on Home, like \u201Cshrink a video\u201D or \u201Csign a PDF\u201D. Tenzy opens the tool for it.",
                    "Or bring the file" to "Tap Photo, Video, PDF, Audio or File on Home, or share it to Tenzy from another app. You see what can be done with it.",
                    "Do the same job often?" to "Build your own puts the steps into one tap, and can remind you.").forEach { (head, body) ->
                    Column { Text(t.t(head), style = MaterialTheme.typography.titleMedium); Text(t.t(body), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t.t("Close")) } }
    )
}

@Composable
private fun AboutDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    // Build number is the surest way to confirm which build you're actually running.
    val version = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    val details = "Tenzy $version\n${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}"
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.handytools.app.R.drawable.tenzy_mark), null, Modifier.size(56.dp)) },
        title = { Text(com.handytools.app.I18n.t("Tenzy")) },
        text = {
            Column {
                Text("Version $version", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(HandyTokens.Space4))
                Text("${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}",
                    style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                Spacer(Modifier.height(HandyTokens.Space12))
                Text(com.handytools.app.I18n.t("Made by one person in Illinois. Every tool runs on your phone — nothing is uploaded."),
                    style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(com.handytools.app.I18n.t("Close")) } },
        dismissButton = {
            TextButton(onClick = {
                val cb = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cb?.setPrimaryClip(ClipData.newPlainText(com.handytools.app.I18n.t("Tenzy"), details))
                Toast.makeText(ctx, com.handytools.app.I18n.t("Copied — paste it into your feedback email"), Toast.LENGTH_SHORT).show()
            }) { Text(com.handytools.app.I18n.t("Copy details")) }
        }
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ThemePicker(premium: Boolean, onLockedTap: () -> Unit) {
    val ctx = LocalContext.current
    val current = ThemeStore.selected.value ?: ThemeStore.load(ctx)
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space12),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)
    ) {
        TenzyTheme.entries.forEach { th ->
            val selected = th == current
            val locked = th.isPro && !premium
            // The whole tile (swatch + its name/blurb) is one tap target, so tapping the label works too.
            Column(
                Modifier.width(100.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    .clickable { HandyHaptics.light(ctx); if (locked) onLockedTap() else ThemeStore.set(ctx, th) }
                    .semantics(mergeDescendants = true) {
                        contentDescription = th.title + " theme" +
                            if (selected) ", selected" else if (locked) ", Pro — tap to unlock" else ", tap to apply"
                    }
            ) {
                Box(
                    Modifier.fillMaxWidth().height(58.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                        .background(androidx.compose.ui.graphics.Brush.linearGradient(th.swatch))
                        .border(
                            if (selected) 2.5.dp else 1.dp,
                            if (selected) HandyColors.Accent else Handy.palette.border,
                            androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        selected -> Icon(Icons.Outlined.Check, "Selected", tint = Color.White)
                        locked -> Icon(Icons.Outlined.Lock, "Pro", tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(18.dp))
                        else -> {}
                    }
                }
                Spacer(Modifier.height(HandyTokens.Space4))
                Text(com.handytools.app.I18n.t(th.title), style = MaterialTheme.typography.labelMedium, maxLines = 1,
                    color = if (selected) HandyColors.Accent else MaterialTheme.colorScheme.onSurface)
                Text(if (th.isPro && !premium) "Pro" else com.handytools.app.I18n.t(th.blurb), style = MaterialTheme.typography.labelSmall,
                    color = Handy.palette.textSecondary, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SettingsSectionLabel(t: String) {
    Text(t.uppercase(), style = MaterialTheme.typography.labelSmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(bottom = HandyTokens.Space8))
}

@Composable
private fun SettingsRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = HandyTokens.Space12), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(24.dp), tint = HandyColors.Accent)
        Spacer(Modifier.width(HandyTokens.Space16))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = Handy.palette.textSecondary)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Handy.palette.border))
}
