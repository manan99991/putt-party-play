package com.handytools.app.ui

import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.outlined.Close
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** The unlock screen a free user lands on when they open a Pro tool — iPhone-style: it names the
 *  tool, says it's part of Pro, and offers the one upgrade that unlocks every Pro tool. Never a
 *  dead end: "Not now" takes them straight back. */
/** On a tool that needs Pro, wherever tools are listed. Nothing for someone who has it. */
@Composable
fun ProMark() {
    if (com.handytools.app.ToolsOpen.watch()) return
    Text(com.handytools.app.I18n.t("PRO"), Modifier.padding(horizontal = 6.dp).background(HandyColors.Accent, androidx.compose.foundation.shape.RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp).testTag("pro-mark"),
        color = HandyColors.OnAccent, style = MaterialTheme.typography.labelSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1)
}

@Composable
fun ProLockScreen(route: String, onBack: () -> Unit, onPro: () -> Unit) {
    val tool = (TOOLS + SCANSORT_TOOLS + MORE_TOOLS).firstOrNull { it.route == route }
    // Test report TZ-04: the paywall says the job the person tapped ("Test my internet"), not the tool's inner name.
    val name = HomeShelves.jobName(route)?.let { com.handytools.app.I18n.t(it) } ?: tool?.name ?: "This tool"
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(horizontal = HandyTokens.Gutter, vertical = 6.dp).size(40.dp).glass(20.dp).clickable(onClick = onBack)
            .semantics { contentDescription = com.handytools.app.I18n.t("Back") }, contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Close, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onBackground)
        }
        Column(
            Modifier.align(Alignment.Center).fillMaxWidth().padding(HandyTokens.Gutter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(HandyTokens.Space16)
        ) {
            Box(Modifier.size(76.dp).background(Handy.palette.accentSoft, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Lock, null, tint = HandyColors.Accent, modifier = Modifier.size(34.dp))
            }
            Text(name, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(
                com.handytools.app.I18n.t("Go Pro to unlock it and every other Pro tool — no daily limits, and unlimited tools you build yourself."),
                style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary, textAlign = TextAlign.Center
            )
            val billing = com.handytools.app.HandyApp.instance.billing
            val trial = billing.trialDays(true)
            HPrimaryButton(if (trial != null) com.handytools.app.I18n.f("Try Pro free for %@", billing.daysWords(trial)) else com.handytools.app.I18n.t("See Pro plans"), onClick = onPro)
            Text(com.handytools.app.I18n.f("%@ a month or %@ a year · cancel anytime", billing.monthlyPriceShown, billing.yearlyPriceShown),
                style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, textAlign = TextAlign.Center)
            TextButton(onClick = onBack) { Text(com.handytools.app.I18n.t("Not now")) }
        }
    }
}
