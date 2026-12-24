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

/** One short question before anything is planned: which way round. */
@Composable
internal fun WhichWay(q: Describe.Said.Ask, said: String, onPick: (String, String?) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter).testTag("which-way"), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        ToolHeader(I18n.t(q.question), I18n.f("You asked: %@", said))
        HPrimaryButton(q.first.first, Modifier.testTag("which-first")) { onPick(q.first.second, q.without) }
        q.second?.let { HPrimaryButton(it.first, Modifier.testTag("which-second")) { onPick(it.second, null) } }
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
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter).testTag("plan-page"), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        ToolHeader(I18n.t(if (plan.sure) "This will:" else "Is this what you meant?"), I18n.f("You asked: %@", said))
        // Not sure: the way to say no comes before the plan, not only under it.
        if (!plan.sure) {
            if (!no) HSecondaryButton("No, something else", Modifier.testTag("plan-no")) { no = true }
            // What it can be instead, at once: these steps changed, the tools that come closest, or other words.
            else HCard(Modifier.fillMaxWidth().testTag("plan-else")) { Column(Modifier.fillMaxWidth().padding(HandyTokens.Space16), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                HSecondaryButton("Change the steps", Modifier.testTag("plan-else-change")) { onChange(c) }
                HSecondaryButton("Say it another way", Modifier.testTag("plan-else-say")) { onBack() }
                NearestTools(here(plan.near), "Open one of these:") { onOpen(it) }
            } }
            Text(I18n.t("This will:"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        }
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
        if (plan.not.isNotEmpty()) {
            Text(I18n.fmt("Not included: %@.", plan.not.joinToString(", ") { I18n.t(it) }), Modifier.testTag("plan-not"), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            plan.elsewhere?.let { r -> HTextButton(I18n.f("For that part, open “%@”.", toolLabel(r)), Modifier.testTag("plan-elsewhere")) { onOpen(r) } }
        }
        // What was left out and a step does: one tap puts it in.
        plan.more.filter { m -> c.steps.none { it.block == m.step.block } }.forEachIndexed { k, m -> PlanFill.put(c, m.chain.steps.firstOrNull { it.block == m.step.block } ?: m.step)?.let { with ->
            HSecondaryButton(I18n.f("Add: %@", Describe.say(m.step)), Modifier.testTag("plan-add-$k")) { c = with; open = with.steps.indexOfFirst { Describe.waits(it) } } } }
        hint?.let { Text(I18n.t(it), Modifier.testTag("plan-hint"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground) }
        problem?.let { Text(it, Modifier.testTag("plan-problem"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        HPrimaryButton("Build it", Modifier.testTag("plan-build"), enabled = !nothing && problem == null && !waits) { onBuild(if (c == plan.chain) c else c.copy(name = ChainPlanner.named(c))) }
        HSecondaryButton("Change it", Modifier.testTag("plan-edit")) { onChange(c) }
        Text(I18n.t("Nothing is saved or run until you tap Build it."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        if (!no) NearestTools(here(plan.near), "Not what you meant? Open one of these:") { onOpen(it) }
        if (!no) HTextButton("Say it another way", Modifier.fillMaxWidth().testTag("plan-back")) { onBack() }
    }
}
