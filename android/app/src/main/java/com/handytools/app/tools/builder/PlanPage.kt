package com.handytools.app.tools.builder

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.handytools.app.I18n
import com.handytools.app.ui.*

/** The name a tool goes by on Home. */
internal fun toolLabel(route: String): String = I18n.t(HomeShelves.jobName(route) ?: ALL_TOOLS.firstOrNull { it.route == route }?.name ?: if (route == "ask") "Ask your stuff" else "Tenzy")
/** Those of [routes] this version has. */
internal fun here(routes: List<String>): List<String> = routes.filter { r -> r == "ask" || HomeShelves.jobName(r) != null || ALL_TOOLS.any { it.route == r } }

/** The nearest tools, each a tap away, with what was picked already in it. */
@Composable
internal fun NearestTools(routes: List<String>, title: String, open: (String) -> Unit) {
    if (routes.isEmpty()) return
    Text(I18n.t(title), Modifier.padding(top = HandyTokens.Space8), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
    routes.forEachIndexed { i, r -> HSecondaryButton(toolLabel(r), Modifier.testTag("builder-near-$i")) { open(r) } }
}

/** What there is to start with: tapped, it shows the jobs Home has for it. Open already on what the words named. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WhatYouHave(ask: String, open: (String) -> Unit) {
    val kinds = listOf("photos" to "A photo", "video" to "A video", "pdf" to "A PDF", "audio" to "A recording", "words" to "Some text")
    val named = remember(ask) { when (PlanProof.given(PlannerWords.tidy(PlanReader.english(ask)))) { "photo" -> "photos"; "video" -> "video"; "pdf" -> "pdf"; "audio" -> "audio"; else -> null } }
    var on by remember(ask) { mutableStateOf(named) }
    Text(I18n.t("What do you have?"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
    FlowRow(Modifier.testTag("what-you-have"), horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) { kinds.forEach { (id, name) -> HChip(name, on == id) { on = if (on == id) null else id } } }
    on?.let { id -> Column(Modifier.testTag("what-you-can-do"), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) { here(HomeShelves.all.firstOrNull { it.id == id }?.tools.orEmpty()).forEach { r -> HSecondaryButton(toolLabel(r)) { open(r) } } } }
}

/** One short question before anything is planned: which way round. */
@Composable
internal fun WhichWay(q: Describe.Said.Ask, said: String, onPick: (String, String?) -> Unit, onPlan: (Describe.Said.Plan?) -> Unit = {}, onBack: () -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter).testTag("which-way"), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        ToolHeader(I18n.t(q.question), I18n.f("You asked: %@", said))
        if (q.neutral) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            q.plans.forEachIndexed { i, (label, p) -> HSecondaryButton(label, Modifier.weight(1f).testTag(if (i == 0) "which-neutral-yes" else "which-neutral-keep")) { onPlan(p) } }
        } else if (q.plans.isNotEmpty()) q.plans.forEachIndexed { i, (label, p) ->
            if (i == 0) HPrimaryButton(label, Modifier.testTag("which-first")) { onPlan(p) } else HSecondaryButton(label, Modifier.testTag("which-second")) { onPlan(p) }
        } else {
            HPrimaryButton(q.first.first, Modifier.testTag("which-first")) { onPick(q.first.second, q.without) }
            q.second?.let { HPrimaryButton(it.first, Modifier.testTag("which-second")) { onPick(it.second, null) } }
        }
        HTextButton("Say it another way", Modifier.fillMaxWidth()) { onBack() }
    }
}

/** What a described tool will do, step by step, before it exists. Nothing is saved or run until "Build it". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlanPage(plan: Describe.Said.Plan, said: String, files: String?, hint: String?, onBuild: (Chain) -> Unit, onChange: (Chain) -> Unit, onOpen: (String) -> Unit, onBack: () -> Unit) {
    var c by remember(plan) { mutableStateOf(plan.chain) }
    // A password that isn't there yet is asked for on the page.
    var open by remember(plan) { mutableStateOf(plan.chain.steps.indexOfFirst { Describe.waits(it) }) }
    var swap by remember { mutableStateOf(-1) }
    var no by remember(plan) { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val lines = Describe.lines(c)
    val waits = c.steps.any { Describe.waits(it) }
    val nothing = c.steps.isEmpty() && lines.isEmpty()
    val problem = if (nothing || c.steps.isEmpty()) null else c.problem()
    fun set(i: Int, s: Step) { c = c.copy(steps = c.steps.toMutableList().also { it[i] = s }) }
    if (no) {
        // In the plan's place, not under it: every other way on, once.
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter).testTag("plan-else"), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
            ToolHeader(I18n.t("What would you like instead?"), I18n.f("You asked: %@", said))
            HSecondaryButton("Change the steps", Modifier.testTag("plan-else-change")) { onChange(c) }
            HSecondaryButton("Say it another way", Modifier.testTag("plan-else-say")) { onBack() }
            NearestTools(here((listOfNotNull(plan.elsewhere) + plan.near).distinct()), "Open one of these:") { onOpen(it) }
            HTextButton("Back to the plan", Modifier.fillMaxWidth().testTag("plan-else-back")) { no = false }
        }
        return
    }
    // One page for every plan: what was asked, the steps, what's not in it, and two ways on.
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter).testTag("plan-page"), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        ToolHeader(I18n.t(if (plan.sure) "Based on what you asked, here's what Tenzy can do" else "Is this what you meant?"), I18n.f("You asked: %@", said))
        Text(I18n.t("This will:"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        files?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary) }
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(HandyTokens.Space16), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                if (nothing) Text(I18n.t("Nothing is left to do. Change it, or say it another way."), Modifier.testTag("plan-empty"), style = MaterialTheme.typography.bodyLarge)
                lines.forEachIndexed { n, l ->
                    if (n > 0) HorizontalDivider(color = Handy.palette.border)
                    Text("${n + 1}. ${l.text}", Modifier.fillMaxWidth().testTag("plan-line-$n"), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                    val i = l.step
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8), verticalArrangement = Arrangement.Center) {
                        // Said here, not after "Build it".
                        if (i != null && c.steps[i].block.isProStep) Box(Modifier.heightIn(min = HandyTokens.PrimaryButtonHeight), contentAlignment = androidx.compose.ui.Alignment.Center) { ProMark() }
                        if (i != null) TextButton({ open = if (open == i) -1 else i }, Modifier.testTag("plan-change-$n").semantics { contentDescription = I18n.t("Change") + ": " + l.text }) { Text(I18n.t("Change")) }
                        TextButton({ open = -1; c = Describe.without(c, l) }, Modifier.testTag("plan-remove-$n").semantics { contentDescription = I18n.t("Remove") + ": " + l.text }) { Text(I18n.t("Remove")) }
                    }
                    if (i != null && open == i) {
                        StepSettings(c.steps[i]) { set(i, it) }
                        val others = remember(c, i) { Describe.instead(c, i).filter { ExtraSteps.unavailable(ctx, it) == null } }
                        if (others.isNotEmpty()) Box {
                            TextButton({ swap = i }, Modifier.testTag("plan-swap-$n")) { Text(I18n.t("Do something else instead")) }
                            DropdownMenu(swap == i, { swap = -1 }) { others.forEach { b -> DropdownMenuItem(text = { Text(I18n.t(b.title)) }, onClick = { swap = -1; set(i, Step(b, defaults(b))) }) } }
                        }
                    }
                }
            }
        }
        // A part whose step was added here is in it now.
        val left = plan.not.filter { n -> plan.more.none { m -> m.part == n && c.steps.any { it.block == m.step.block } } }
        if (left.isNotEmpty()) {
            Text(I18n.fmt("Not included: %@.", left.joinToString(", ") { I18n.t(it) }), Modifier.testTag("plan-not"), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            TellDeveloper(said, left)
        }
        // What was left out and a step does: one tap puts it in.
        plan.more.filter { m -> c.steps.none { it.block == m.step.block } }.forEachIndexed { k, m -> PlanFill.put(c, m.chain.steps.firstOrNull { it.block == m.step.block } ?: m.step)?.let { with ->
            HSecondaryButton(I18n.f("Add: %@", Describe.say(m.step)), Modifier.testTag("plan-add-$k")) { c = with; open = with.steps.indexOfFirst { Describe.waits(it) } } } }
        hint?.let { Text(I18n.t(it), Modifier.testTag("plan-hint"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground) }
        problem?.let { Text(it, Modifier.testTag("plan-problem"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        HPrimaryButton("Build it", Modifier.testTag("plan-build"), enabled = !nothing && problem == null && !waits) { onBuild(if (c == plan.chain) c else c.copy(name = ChainPlanner.named(c))) }
        HSecondaryButton("No, something else", Modifier.testTag("plan-no")) { no = true }
    }
}

/** The question page on its own, for the phone tests. */
@Composable
fun WhichWayForTest(q: Describe.Said.Ask, said: String, onPlan: (Describe.Said.Plan?) -> Unit) = WhichWay(q, said, onPick = { _, _ -> }, onPlan = onPlan) { }

/** What was asked for and isn't in Tenzy yet goes to the developer in one tap (same as the iPhone). */
@Composable
internal fun TellDeveloper(asked: String, missing: List<String>) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    TextButton({
        runCatching {
            ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:$SUPPORT_EMAIL?subject=" +
                android.net.Uri.encode("Tenzy Android ${com.handytools.app.BuildConfig.VERSION_NAME}: please add this") + "&body=" + android.net.Uri.encode(Ask.tellBody(asked, missing))))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }, Modifier.testTag("plan-tell-dev")) { Text(I18n.t("Tell the developer")) }
}
