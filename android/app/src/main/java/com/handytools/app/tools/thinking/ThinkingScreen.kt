package com.handytools.app.tools.thinking

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.tools.builder.ThinkingActions
import com.handytools.app.tools.builder.ThinkingEngine
import com.handytools.app.tools.builder.ThinkingPlaces
import com.handytools.app.tools.untangle.ThinkSeed
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.PowerToolPage
import java.io.File

/**
 * Think it through — the one box for whatever is on your mind. Type it (worries, a decision, a to-do list, a
 * question, a message, places to go) and Tenzy works out what you need and answers THAT, with a weighable
 * decision board, how a message comes across, places near you, and small next steps. The twin of iOS
 * ThinkBoxView, on the built-in [ThinkBrain] engine (Android has no on-device language model yet, so the kinds
 * that need one to write fresh prose say so honestly). Opens straight onto an answer when another tool
 * (Plan My Day) hands it a worry or decision through [ThinkSeed].
 */
private val GREEN = Color(0xFF2E9E5B)
private val RED = Color(0xFFD1453B)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThinkingScreen() {
    val ctx = LocalContext.current
    var input by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf(ThinkBrain.Detail.BALANCED) }
    var answer by remember { mutableStateOf<ThinkBrain.Answer?>(null) }
    var asked by remember { mutableStateOf("") }
    var followUp by remember { mutableStateOf("") }
    var board by remember { mutableStateOf<List<ThinkBrain.Option>>(emptyList()) }
    var variant by remember { mutableStateOf<String?>(null) }
    var broken by remember { mutableStateOf<Map<String, List<ThinkBrain.Step>>>(emptyMap()) }

    fun run(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        asked = t
        val a = ThinkBrain.checked(ThinkBrain.builtIn(t, region = java.util.Locale.getDefault().country), t)
        answer = a
        board = a.options
        variant = null
        broken = emptyMap()
    }

    // A worry or decision handed over from Plan My Day is answered the moment the tool opens.
    LaunchedEffect(Unit) {
        ThinkSeed.take()?.let { seed ->
            if (seed.isNotBlank()) { input = seed; run(seed) }
        }
    }

    PowerToolPage("thinking", compactHeader = answer != null) {
        com.handytools.app.tools.AskForWork(answer?.let { listOf(it, board, broken) } ?: input.trim().ifEmpty { null })
        val a = answer
        if (a == null) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text(I18n.t("What's on your mind?")) },
                placeholder = { Text(I18n.t("\"money, debts, overwhelmed\", \"should I take the new job?\", \"call mom, pay rent, book dentist\"")) },
                minLines = 5,
                modifier = Modifier.fillMaxWidth().heightIn(min = 150.dp).testTag("think-input")
            )
            Spacer(Modifier.size(10.dp))
            Text(I18n.t("How much detail in the steps"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            Spacer(Modifier.size(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (d in ThinkBrain.Detail.values()) HChip(I18n.t(d.label), d == detail) { detail = d }
            }
            Spacer(Modifier.size(12.dp))
            HPrimaryButton(I18n.t("Think it through"), Modifier.fillMaxWidth().testTag("think-go"), enabled = input.isNotBlank()) { run(input) }
        } else {
            AnswerView(ctx, a, board, variant, broken, detail,
                onVariant = { variant = it },
                onWeigh = { oi, pro, pi -> board = weigh(board, oi, pro, pi) },
                onAdd = { oi, pro, text -> board = addPoint(board, oi, pro, text) },
                onBreak = { step -> broken = broken + (step.text to ThinkBrain.breakDown(step, detail)) },
                onFollowUp = { q -> run(q) },
                onNew = { answer = null; input = ""; asked = ""; followUp = "" }
            )
            Spacer(Modifier.size(16.dp))
            OutlinedTextField(
                value = followUp,
                onValueChange = { followUp = it },
                label = { Text(I18n.t("Ask a follow-up…")) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.size(8.dp))
            HPrimaryButton(I18n.t("Ask"), Modifier.fillMaxWidth(), enabled = followUp.isNotBlank()) {
                val q = followUp; followUp = ""; run(q)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnswerView(
    ctx: Context,
    a: ThinkBrain.Answer,
    board: List<ThinkBrain.Option>,
    variant: String?,
    broken: Map<String, List<ThinkBrain.Step>>,
    detail: ThinkBrain.Detail,
    onVariant: (String) -> Unit,
    onWeigh: (Int, Boolean, Int) -> Unit,
    onAdd: (Int, Boolean, String) -> Unit,
    onBreak: (ThinkBrain.Step) -> Unit,
    onFollowUp: (String) -> Unit,
    onNew: () -> Unit,
) {
    val secondary = Handy.palette.textSecondary
    val accent = Handy.palette.accent

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(I18n.t(a.kind.label), style = MaterialTheme.typography.labelMedium, color = accent, modifier = Modifier.weight(1f))
        com.handytools.app.ui.HTextButton("New") { onNew() }
    }
    Spacer(Modifier.size(8.dp))

    a.support?.let { s ->
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(I18n.t("Talk to someone now"), fontWeight = FontWeight.Bold)
                Spacer(Modifier.size(4.dp))
                Text(I18n.t(s.line))
                Spacer(Modifier.size(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    s.call?.let { HSecondaryButton(I18n.t("Call")) { open(ctx, "tel:$it") } }
                    s.text?.let { HSecondaryButton(I18n.t("Text")) { open(ctx, "sms:$it") } }
                    HSecondaryButton(I18n.t("Website")) { open(ctx, s.web) }
                }
            }
        }
        Spacer(Modifier.size(12.dp))
    }

    // Headline card.
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(I18n.t(a.headline), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (a.understood.isNotEmpty()) {
                Spacer(Modifier.size(4.dp))
                Text(I18n.t(a.understood), color = secondary)
            }
            if (a.support == null) a.tone?.let { t ->
                Spacer(Modifier.size(6.dp))
                Text("${I18n.t("You sound")} ${I18n.t(t)} — ${I18n.t(toneNote(t))}", style = MaterialTheme.typography.bodySmall, color = secondary)
            }
        }
    }
    Spacer(Modifier.size(12.dp))

    val bottomLineFirst = a.kind == ThinkBrain.Kind.DECISION || a.kind == ThinkBrain.Kind.WORRY || a.kind == ThinkBrain.Kind.IDEA || a.kind == ThinkBrain.Kind.PREP
    if (bottomLineFirst) RecommendationCard(a, accent)

    // A message or judged message: the ready-to-send text with tone versions.
    if (a.rewrite.isNotEmpty()) {
        val versions = listOf(ThinkBrain.Variant(if (a.kind == ThinkBrain.Kind.JUDGE) "Suggested reply" else "Best fit", a.rewrite)) + a.variants
        val shown = versions.firstOrNull { it.label == variant } ?: versions[0]
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(I18n.t(if (a.kind == ThinkBrain.Kind.JUDGE) "If you want to reply" else "Ready to send"), fontWeight = FontWeight.Bold)
                if (versions.size > 1) {
                    Spacer(Modifier.size(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (v in versions) HChip(I18n.t(v.label), v.label == shown.label) { onVariant(v.label) }
                    }
                }
                Spacer(Modifier.size(8.dp))
                Text(shown.text)
                Spacer(Modifier.size(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HSecondaryButton(I18n.t("Copy")) { copy(ctx, shown.text) }
                    HSecondaryButton(I18n.t("Send")) { Share.text(ctx, shown.text) }
                }
            }
        }
        Spacer(Modifier.size(12.dp))
    }

    for (s in a.sections) {
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(I18n.t(s.title), fontWeight = FontWeight.Bold)
                for (b in s.bullets) {
                    Spacer(Modifier.size(6.dp))
                    Row {
                        Text("•  ", color = accent)
                        Text(I18n.t(b))
                    }
                }
            }
        }
        Spacer(Modifier.size(12.dp))
    }

    // Places near you — a tap opens Maps, searched around the phone.
    a.places?.takeIf { it.isNotEmpty() }?.let { qs ->
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(I18n.t("Near you right now"), fontWeight = FontWeight.Bold)
                Text(I18n.t("Tap one to see the closest places in Maps, with directions."), style = MaterialTheme.typography.bodySmall, color = secondary)
                for (q in qs) {
                    Spacer(Modifier.size(8.dp))
                    HSecondaryButton(I18n.t(q), Modifier.fillMaxWidth()) { open(ctx, ThinkingPlaces.mapsUri(q)) }
                }
                qs.firstNotNullOfOrNull { ThinkingPlaces.listingsUrl(it) }?.let { u ->
                    Spacer(Modifier.size(8.dp))
                    HSecondaryButton(I18n.t("What's on today"), Modifier.fillMaxWidth()) { open(ctx, u) }
                }
            }
        }
        Spacer(Modifier.size(12.dp))
    }

    a.web?.let { q ->
        com.handytools.app.ui.HPrimaryButton(I18n.t("Search the web"), Modifier.fillMaxWidth().testTag("think-web")) { open(ctx, "https://www.google.com/search?q=" + Uri.encode(q)) }
        Spacer(Modifier.size(12.dp))
    }

    // Decision board — tap a reason to make it matter more or less, add your own; the lean updates.
    if (board.isNotEmpty()) {
        DecisionBoard(ctx, board, accent, onWeigh, onAdd)
        Spacer(Modifier.size(12.dp))
    }

    if (a.steps.isNotEmpty()) {
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(I18n.t(if (a.kind == ThinkBrain.Kind.TASKS) "Your list" else "Small first steps"), fontWeight = FontWeight.Bold)
                a.steps.forEachIndexed { i, s ->
                    Spacer(Modifier.size(8.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Text("${i + 1}", color = accent, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 10.dp))
                        Column(Modifier.weight(1f)) { Text(I18n.t(s.text)) }
                        s.minutes?.let { Text("$it ${I18n.t("min")}", style = MaterialTheme.typography.bodySmall, color = secondary) }
                    }
                    broken[s.text]?.let { smalls ->
                        for (b in smalls) {
                            Row(Modifier.padding(start = 24.dp, top = 4.dp)) {
                                Text("◦  ", color = accent)
                                Column(Modifier.weight(1f)) { Text(I18n.t(b.text), style = MaterialTheme.typography.bodySmall) }
                                b.minutes?.let { Text("$it ${I18n.t("min")}", style = MaterialTheme.typography.bodySmall, color = secondary) }
                            }
                        }
                    } ?: run {
                        Text(I18n.t("Too big? Break it down"), style = MaterialTheme.typography.bodySmall, color = accent,
                            modifier = Modifier.padding(start = 24.dp, top = 2.dp).clickable { onBreak(s) })
                    }
                }
                if (a.kind == ThinkBrain.Kind.TASKS) {
                    Spacer(Modifier.size(12.dp))
                    HSecondaryButton(I18n.t("Add dated steps to Calendar"), Modifier.fillMaxWidth()) { addToCalendar(ctx, a.understood, a) }
                }
            }
        }
        Spacer(Modifier.size(12.dp))
    }

    if (!bottomLineFirst) RecommendationCard(a, accent)

    if (a.followUps.isNotEmpty()) {
        Text(I18n.t("Ask next"), style = MaterialTheme.typography.labelMedium, color = secondary)
        for (q in a.followUps) {
            Spacer(Modifier.size(6.dp))
            HSecondaryButton(I18n.t(q), Modifier.fillMaxWidth()) { onFollowUp(q) }
        }
        Spacer(Modifier.size(12.dp))
    }

    a.caution?.let { Text(I18n.t(it), style = MaterialTheme.typography.bodySmall, color = secondary); Spacer(Modifier.size(4.dp)) }
    Text(I18n.t(ThinkBrain.ENGINE_NOTE), style = MaterialTheme.typography.bodySmall, color = secondary)
    Spacer(Modifier.size(10.dp))
    HSecondaryButton(I18n.t("Share"), Modifier.fillMaxWidth()) { Share.text(ctx, ThinkBrain.plain(a)) }
}

@Composable
private fun RecommendationCard(a: ThinkBrain.Answer, accent: Color) {
    if (a.recommendation.isEmpty()) return
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(I18n.t("What I'd do"), fontWeight = FontWeight.Bold, color = accent)
            Spacer(Modifier.size(4.dp))
            Text(I18n.t(a.recommendation))
        }
    }
    Spacer(Modifier.size(12.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DecisionBoard(
    ctx: Context,
    board: List<ThinkBrain.Option>,
    accent: Color,
    onWeigh: (Int, Boolean, Int) -> Unit,
    onAdd: (Int, Boolean, String) -> Unit,
) {
    val lean = ThinkBrain.lean(board)
    val border = Handy.palette.border
    Text(
        if (lean != null) "${I18n.t("Leaning")}: ${I18n.t(lean.first.name)} (+${lean.second})"
        else I18n.t("Even so far — tap a reason to make it matter more, or add your own"),
        fontWeight = FontWeight.Bold, color = accent
    )
    board.forEachIndexed { oi, o ->
        Spacer(Modifier.size(8.dp))
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(I18n.t(o.name), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(if (o.score >= 0) "+${o.score}" else "${o.score}", fontWeight = FontWeight.Bold, color = if (o.score >= 0) GREEN else RED)
                }
                o.pros.forEachIndexed { pi, p -> PointRow(p, true, accent, border) { onWeigh(oi, true, pi) } }
                o.cons.forEachIndexed { ci, c -> PointRow(c, false, accent, border) { onWeigh(oi, false, ci) } }
                var typed by remember(o.name) { mutableStateOf("") }
                Spacer(Modifier.size(6.dp))
                OutlinedTextField(typed, { typed = it }, label = { Text(I18n.t("Add your own reason…")) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.size(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HSecondaryButton(I18n.t("Pro")) { if (typed.isNotBlank()) { onAdd(oi, true, typed.trim()); typed = "" } }
                    HSecondaryButton(I18n.t("Con")) { if (typed.isNotBlank()) { onAdd(oi, false, typed.trim()); typed = "" } }
                }
            }
        }
    }
    Spacer(Modifier.size(6.dp))
    Text(I18n.t("Dots show how much each reason matters — tap to change it."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
}

@Composable
private fun PointRow(p: ThinkBrain.Point, pro: Boolean, accent: Color, border: Color, onTap: () -> Unit) {
    Spacer(Modifier.size(6.dp))
    Row(Modifier.fillMaxWidth().clickable { onTap() }, verticalAlignment = Alignment.CenterVertically) {
        Text(if (pro) "+ " else "− ", color = if (pro) GREEN else RED, fontWeight = FontWeight.Bold)
        Text(p.text, modifier = Modifier.weight(1f))
        Row {
            repeat(3) { i ->
                Box(Modifier.padding(start = 3.dp).size(7.dp).background(if (i < p.weight) accent else border, CircleShape))
            }
        }
    }
}

private fun toneNote(t: String): String = when (t) {
    "stressed" -> "kept this calm and short."
    "in a hurry" -> "straight to the point."
    "frustrated" -> "kept this steady and practical."
    "excited" -> "let's make the most of it."
    "in pain" -> "you're not alone."
    else -> "answered to match."
}

private fun weigh(board: List<ThinkBrain.Option>, oi: Int, pro: Boolean, pi: Int): List<ThinkBrain.Option> =
    board.mapIndexed { i, o ->
        if (i != oi) o else {
            val pros = o.pros.toMutableList(); val cons = o.cons.toMutableList()
            if (pro) pros[pi] = pros[pi].copy(weight = pros[pi].weight % 3 + 1)
            else cons[pi] = cons[pi].copy(weight = cons[pi].weight % 3 + 1)
            ThinkBrain.Option(o.name, pros, cons)
        }
    }

private fun addPoint(board: List<ThinkBrain.Option>, oi: Int, pro: Boolean, text: String): List<ThinkBrain.Option> =
    board.mapIndexed { i, o ->
        if (i != oi) o else {
            val pros = o.pros.toMutableList(); val cons = o.cons.toMutableList()
            if (pro) pros.add(ThinkBrain.Point(text, 2)) else cons.add(ThinkBrain.Point(text, 2))
            ThinkBrain.Option(o.name, pros, cons)
        }
    }

/** Open a geo:/tel:/https hand-off, honestly reporting when no app can take it. */
private fun open(ctx: Context, url: String) {
    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    catch (_: android.content.ActivityNotFoundException) { Toast.makeText(ctx, I18n.t("No app on this phone can open that"), Toast.LENGTH_SHORT).show() }
}

private fun copy(ctx: Context, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Tenzy", text))
    Toast.makeText(ctx, I18n.t("Copied"), Toast.LENGTH_SHORT).show()
}

/** Build one .ics holding every dated task from what was asked and hand it to the calendar. */
private fun addToCalendar(ctx: Context, @Suppress("UNUSED_PARAMETER") understood: String, a: ThinkBrain.Answer) {
    // Re-read the asked lines as dated tasks (the steps carry no due date themselves).
    val dump = a.steps.joinToString("\n") { it.text }
    val tasks = ThinkingEngine.tasks(dump, System.currentTimeMillis())
    val events = tasks.mapNotNull { t -> t.due?.let { Triple(t.text.replaceFirstChar { c -> c.uppercase() }, it, t.actions.place ?: "") } }
    if (events.isEmpty()) {
        Toast.makeText(ctx, I18n.t("No dated steps to add"), Toast.LENGTH_SHORT).show()
        return
    }
    val ics = ThinkingActions.icsCalendar(events)
    val file = File(ctx.cacheDir, "tenzy-plan.ics").apply { writeText(ics) }
    Share.file(ctx, file, "text/calendar")
}
