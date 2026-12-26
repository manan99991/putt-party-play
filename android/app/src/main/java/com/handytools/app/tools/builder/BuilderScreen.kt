package com.handytools.app.tools.builder

import com.handytools.app.tools.cutout.Cutout
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.handytools.app.tools.Share
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyTokens
import com.handytools.app.ui.ToolHeader
import com.handytools.app.HandyApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.handytools.app.tools.power.MediaEngine
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.File

/** Saved chains, kept on the phone as JSON. */
object ChainStore {
    private const val FILE = "builder-chains.json"
    fun load(ctx: Context): List<Chain> = com.handytools.app.tools.SavedList.read(File(ctx.filesDir, FILE), Chain::fromJson)

    fun save(ctx: Context, chains: List<Chain>) {
        com.handytools.app.tools.SavedList.write(File(ctx.filesDir, FILE), JSONArray().also { a -> chains.forEach { a.put(it.toJson()) } }, Chain::fromJson)
    }

    /** The tool last run on something shared to Tenzy, offered first next time. */
    fun lastShared(ctx: Context): String? = ctx.getSharedPreferences("builder", Context.MODE_PRIVATE).getString("lastShared", null)
    fun setLastShared(ctx: Context, id: String) { ctx.getSharedPreferences("builder", Context.MODE_PRIVATE).edit().putString("lastShared", id).apply() }
}

/**
 * "Share to Tenzy" and "Start with what you have": a photo, video, recording, PDF, link or text is already in hand.
 * Pick a tool and it runs on it straight away; the result screen has Share, so it can go on to WhatsApp, email or
 * anywhere else. The person's own tools come first, and only tools this phone can run are listed.
 */
@Composable
fun ShareToToolScreen(uri: Uri?, mime: String? = "image/*", text: String? = null, otherWay: String = com.handytools.app.I18n.t("Just open the file"),
                      openFirst: (() -> Unit)? = null, openLine: String = "Read it here", head: (@Composable () -> Unit)? = null, lead: (@Composable () -> Unit)? = null, onOpenInstead: () -> Unit) {
    val openTool = com.handytools.app.LocalOpenTool.current
    val ctx = LocalContext.current
    val kind = kindOf(if (uri != null) mime else null, !text.isNullOrBlank()) ?: Kind.IMAGE
    val tools = remember(kind, text) { ChainOffers.forKind(kind, ChainStore.load(ctx), ChainStore.lastShared(ctx), if (kind == Kind.TEXT) text else null).filter { ExtraSteps.unavailable(ctx, it) == null } }
    var running by remember { mutableStateOf<Chain?>(null) }
    androidx.activity.compose.BackHandler(running != null) { running = null }
    running?.let { c -> ChainRunScreen(c, initial = uri, initialKind = kind, initialText = if (kind == Kind.TEXT) text else null) { running = null }; return }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        ToolHeader(com.handytools.app.I18n.t(when (kind) { Kind.IMAGE -> "What to do with this photo"; Kind.VIDEO -> "What to do with this video"; Kind.AUDIO -> "What to do with this recording"; Kind.PDF -> "What to do with this PDF"; else -> "What to do with this" }), com.handytools.app.I18n.t("Pick a job. Your file is already in it."))
        // formats-100: a calendar, contact card, mail, subtitle or map file is summed up as people read it, not shown as its raw lines.
        val said = remember(text, uri) { text?.let { t -> runCatching { com.handytools.app.tools.power.FormatReaders.readable(uri?.lastPathSegment ?: "", t) }.getOrNull() }
            ?.let { r -> r.cards.firstOrNull()?.let { c -> listOfNotNull(c.title, c.lines.firstOrNull()).joinToString(" · ") + if (r.cards.size > 1) "  (+${r.cards.size - 1})" else "" } } }
        if (kind == Kind.TEXT && text != null) Text(said ?: text.take(200), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 3)
        head?.invoke()
        lead?.invoke()
        // 14 Dec (file page): Open comes first, from every way a file comes in.
        if (openFirst != null) com.handytools.app.tools.power.OpenFirstRow(openLine, openFirst)
        // The person's own tools, then every tool Tenzy has for this kind with the file already in it, then the ready-made ones.
        val mine = remember { ChainStore.load(ctx).map { it.id }.toSet() }
        val real = remember(kind) { if (uri == null) emptyList() else com.handytools.app.tools.power.ManyPlan.forOne(kind) }
        @Composable fun row(c: Chain) = com.handytools.app.tools.power.OptionRow(null, c.name, c.line, Modifier.testTag("ready-${c.id}")) { ChainStore.setLastShared(ctx, c.id); running = c }
        @Composable fun heading(s: String) = Text(com.handytools.app.I18n.t(s), Modifier.padding(top = HandyTokens.Space8), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        val own = tools.filter { it.id in mine }
        if (own.isNotEmpty()) { heading("My tools"); own.forEach { row(it) } }
        if (real.isNotEmpty()) { heading(when (kind) { Kind.IMAGE -> "Tools for a photo"; Kind.VIDEO -> "Tools for a video"; Kind.AUDIO -> "Tools for a recording"; else -> "Tools for a PDF" })
            real.forEach { j -> com.handytools.app.tools.power.JobCard(j) { com.handytools.app.tools.ToolInbox.give(ctx, j.route!!, listOf(uri!!)); openTool?.invoke(j.route) } } }
        val ready = tools.filter { it.id !in mine }
        if (ready.isNotEmpty()) { heading("Quick jobs, done in one tap"); ready.forEach { row(it) } }
        if (tools.isEmpty() && openFirst == null) Text(com.handytools.app.I18n.t("No tool does that yet."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        HSecondaryButton(otherWay) { onOpenInstead() }
    }
}


@Composable
fun BuilderScreen() {
    val ctx = LocalContext.current
    val premium = com.handytools.app.ToolsOpen.watch()
    val openPaywall = com.handytools.app.ui.LocalOpenPaywall.current
    val mine = remember { mutableStateListOf<Chain>().also { it.addAll(ChainStore.load(ctx)) } }
    var editing by remember { mutableStateOf<Chain?>(null) }
    var running by remember { mutableStateOf<Chain?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var ask by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun saveAll() { ChainStore.save(ctx, mine.toList()); ToolReminders.sync(ctx, mine.toList()); PhotoWatch.arm(ctx) }
    fun proForSave() { note = "Free covers 2 saved tools. Go Pro for unlimited."; openPaywall?.invoke() }
    var showSheets by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showMine by remember { mutableStateOf(false) }
    var showTemplates by remember { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(false) }
    var linking by remember { mutableStateOf<Chain?>(null) }
    val prefs = remember { ctx.getSharedPreferences("builder", Context.MODE_PRIVATE) }
    var introSeen by remember { mutableStateOf(prefs.getBoolean("introSeen", false)) }
    fun setIntro(seen: Boolean) { introSeen = seen; prefs.edit().putBoolean("introSeen", seen).apply() }
    var have by remember { mutableStateOf<Kind?>(null) }     // "What do you have?": narrows the starters
    var runOn by remember { mutableStateOf<Uri?>(null) }      // the new photo a tapped "run this tool" notification came with
    var remindOffer by remember { mutableStateOf<ReminderWords.Said?>(null) }   // "call mum at 6": no tool, but a reminder it could be
    var offerNot by remember { mutableStateOf<String?>(null) }   // a part the offered tool doesn't do
    var described by remember { mutableStateOf(false) }      // it came from a sentence: what it will do is said in one line
    var nothing by remember { mutableStateOf(false) }; val wordsAt = remember { androidx.compose.ui.focus.FocusRequester() }
    var near by remember { mutableStateOf<List<String>>(emptyList()) }   // nothing could be built: the nearest there is
    var plan by remember { mutableStateOf<Describe.Said.Plan?>(null) }   // what a described tool will do, to agree to before it's built
    var planHint by remember { mutableStateOf<String?>(null) }
    var question by remember { mutableStateOf<Describe.Said.Ask?>(null) }   // which way round, when the words don't say
    var maybe by remember { mutableStateOf<Describe.Said.Plan?>(null) }   // the steps that come closest when nothing was understood
    var orSteps by remember { mutableStateOf<Describe.Said.Plan?>(null) }
    var alsoNear by remember { mutableStateOf<List<String>>(emptyList()) }
    var editHint by remember { mutableStateOf<String?>(null) }   // shown above the steps after Describe it, when the request was only half said
    var reminderSet by remember { mutableStateOf<OwnReminders.Reminder?>(null) }   // "remind me…" set in one tap
    var notYet by remember { mutableStateOf<Pair<com.handytools.app.tools.health.NotYet, String>?>(null) }   // asked for something this version doesn't have
    var renaming by remember { mutableStateOf<Chain?>(null) }
    var showOnce by remember { mutableStateOf(false) }           // a before and an after, and Tenzy works out the steps
    var newName by remember { mutableStateOf("") }
    // "Start with what you have": the thing picked (a file with its type, or text), waiting for a tool to be chosen.
    var givenUri by remember { mutableStateOf<Uri?>(null) }
    var givenMime by remember { mutableStateOf<String?>(null) }
    var givenText by remember { mutableStateOf<String?>(null) }
    var these by remember { mutableStateOf<List<Uri>>(emptyList()) }     // several picked at once, all of one kind
    var theseKind by remember { mutableStateOf(Kind.IMAGE) }
    val openRoute = com.handytools.app.LocalOpenTool.current
    fun give(uri: Uri?) {
        if (uri == null) return
        val mime = ctx.contentResolver.getType(uri)
        if (kindOf(mime, false) == null) {
            val name = runCatching { com.handytools.app.tools.power.MediaEngine.displayName(ctx, uri) }.getOrNull()
            // A Word/OpenDocument file opens into its real words (unzipped on-device), ready to summarise,
            // translate, turn into a PDF and share — instead of a dead "no tool for that file".
            val rich = BuilderInputs.richDocumentText(ctx, uri, name)
            // 14 Dec: any other file goes to its file page (Open first, then the ways on) — never a "couldn't open" line.
            if (!rich.isNullOrBlank()) { note = null; givenText = rich }
            else if (openRoute != null) { note = null; com.handytools.app.tools.power.FileArrivals.give(listOf(uri), mime); openRoute("fileoptions") }
            else note = unsupportedNote(mime, name)
        } else { note = null; givenMime = mime; givenUri = uri }
    }
    // Several at once: they wait here, and what's described (or picked) runs on every one of them.
    fun give(uris: List<Uri>) {
        val all = uris.distinct()
        if (all.size < 2) { give(all.firstOrNull()); return }
        note = null
        scope.launch {
        val kinds = withContext(Dispatchers.IO) { all.map { kindOf(com.handytools.app.tools.power.FileArrivals.mimeOf(ctx, it), false) }.distinct() }
        if (kinds.size == 1 && kinds[0] != null) { these = all; theseKind = kinds[0]!! }
        else if (openRoute != null) { com.handytools.app.tools.power.FileArrivals.give(all); openRoute("fileoptions") }
        else note = "Pick files of one kind at a time: photos together, or PDFs together."
        }
    }
    val havePhoto = com.handytools.app.tools.rememberManyPhotos(100, NOTHING_WAITING) { give(it) }
    val haveFile = com.handytools.app.tools.rememberManyFiles(NOTHING_WAITING) { give(it) }

    /** Opens a tool with what was picked already in it. */
    fun openWith(route: String) { if (these.isNotEmpty()) com.handytools.app.tools.ToolInbox.give(ctx, route, these); openRoute?.invoke(route) }

    /** A tool of Tenzy's own that does what was described. */
    var offer by remember { mutableStateOf<PlanCheck.BuiltIn?>(null) }
    offer?.let { o ->
        com.handytools.app.ui.SolidDialog({ offer = null }) {
            Column(Modifier.fillMaxWidth().padding(20.dp).testTag("built-in-offer"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(com.handytools.app.I18n.t("Based on what you asked, here's what Tenzy can do"), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
                Text(com.handytools.app.I18n.t(com.handytools.app.ui.HomeShelves.jobName(o.route) ?: com.handytools.app.ui.ALL_TOOLS.firstOrNull { it.route == o.route }?.name ?: if (o.route == "ask") "Ask your stuff" else "Tenzy"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                Text(com.handytools.app.I18n.t(com.handytools.app.ui.ALL_TOOLS.firstOrNull { it.route == o.route }?.blurb ?: if (o.route == "ask") "Answers from what you keep in Tenzy. The Vault stays closed." else ""), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
                offerNot?.let { Text(it, Modifier.testTag("built-in-not"), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary) }
                HPrimaryButton("Open it", Modifier.fillMaxWidth().testTag("built-in-open")) { offer = null; openWith(o.route) }
                orSteps?.let { p -> HSecondaryButton("See the steps instead", Modifier.testTag("built-in-steps")) { offer = null; plan = p } }
                NearestTools(alsoNear, "Not what you meant? Open one of these:") { offer = null; openWith(it) }
                com.handytools.app.ui.HTextButton("Not now", Modifier.fillMaxWidth()) { offer = null }
            }
        }
    }

    /** What was understood, on the page: a question, a plan to agree to, a tool that does it, or the nearest there is. Nothing is built here. */
    fun show(said: Describe.Said) {
        nothing = said is Describe.Said.None
        when (said) {
            is Describe.Said.Ask -> { note = null; question = said }
            is Describe.Said.Own -> { note = null; offer = PlanCheck.BuiltIn(said.route); orSteps = said.steps; alsoNear = here(said.near)
                // The phone's own model may put the other tools in a better order (never the tool itself); nothing changes without one.
                if (said.near.size >= 2) { val asked = ask; scope.launch { val j = AskJudge.judge(asked, said.near); if (ask == asked && j != said.near) alsoNear = here(j) } }; offerNot = if (said.not.isEmpty()) null else com.handytools.app.I18n.fmt("Not included: %@.", said.not.joinToString(", ") { com.handytools.app.I18n.t(it) }) }
            is Describe.Said.Plan -> {
                note = null
                planHint = when {
                    said.unlocks -> "It asks for your PDF's password when you use it. The new copy opens without one."
                    // A condition that can't sit on any step isn't dropped in silence.
                    said.chain.steps.none { it.only != null } && RuleReader.condition(PlannerWords.tidy(ask)) != null -> "Tenzy can't check that condition here, so these steps always run. Under each step you can choose when it runs."
                    else -> null
                }
                // Built for what was picked: words are read off a photo, a PDF or a recording first when the steps start with text.
                plan = if (these.isEmpty()) said else Describe.Said.Plan(said.chain.fitted(theseKind), said.sure, said.not, said.elsewhere, said.unlocks, said.near, said.more)
            }
            is Describe.Said.None -> {
                near = here(said.near); maybe = said.maybe
                note = if (near.isEmpty() && maybe == null) "No steps do that yet. This is what Tenzy can do with what you have:"
                    else if (said.cannot.isNotEmpty()) com.handytools.app.I18n.fmt("No steps do this: %@. These tools come closest.", said.cannot.joinToString(", ") { com.handytools.app.I18n.t(it) }) else "These tools come closest."
            }
        }
        // A phone with a language model of its own reads what the rules couldn't. What it says is checked against the same steps, and is only a plan.
        if (said is Describe.Said.None || said is Describe.Said.Plan && !said.sure) { val asked = ask; scope.launch { PlanModel.read(asked)?.let { c ->
            if (ask == asked && editing == null && running == null && (plan == null || plan?.chain?.id == (said as? Describe.Said.Plan)?.chain?.id)) { near = emptyList(); show(Describe.Said.Plan(c, true, emptyList(), null, false, here(NearTools.nearest(asked, 2)))) } } } }
    }

    // Describe it: a remind-me sentence is set right away (as on the iPhone), anything else becomes a tool to look over.
    fun describe(answered: Boolean = false, without: String? = null) {
        notYet = com.handytools.app.tools.health.NotYet.of(ask)?.let { it to ask }
        if (notYet != null) { note = null; reminderSet = null; return }
        // "Remind me to call Mum at 6": that's a reminder, set right away (as on the iPhone), not a tool.
        ReminderWords.parse(ask)?.let { said ->
            OwnReminders.set(ctx, said) { reminderSet = it; ask = ""; note = null }
            return
        }
        // "Call mum at 6" names no reminder, so it's offered, not set.
        remindOffer = ReminderWords.offered(ask); offer = null; near = emptyList()
        if (remindOffer != null) { note = null; return }
        plan = null; question = null; maybe = null
        // The same understanding as search (Ask): the rules, with Ask's first tool in front when it put a tool first. An answer to the page's own
        // question is read by the rules as it was.
        // Off the main thread: the reader's safety check takes a moment, and the page must never freeze.
        val asked = ask
        scope.launch { val s = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { if (answered || without != null) Describe.read(asked, answered, without) else Ask.understand(asked).shown }
            if (ask == asked) show(s) }
    }
    // Said on Home's ask box: built here straight away.
    val openMineNow = BuilderHandoff.openMine
    LaunchedEffect(BuilderHandoff.openSheets) { if (BuilderHandoff.openSheets) { BuilderHandoff.openSheets = false; showSheets = true } }
    LaunchedEffect(openMineNow) { if (openMineNow) { BuilderHandoff.openMine = false; showMine = true } }
    val handed = BuilderHandoff.ask
    LaunchedEffect(handed) {
        if (handed != null) { BuilderHandoff.ask = null; ask = handed; describe() }
    }

    // A tapped reminder lands here: open that tool ready to run.
    val reminded = ToolReminders.pending
    LaunchedEffect(reminded) {
        if (reminded != null) {
            (mine.firstOrNull { it.id == reminded } ?: ChainTemplates.all.firstOrNull { it.id == reminded })?.let { editing = null; runOn = ToolReminders.pendingPhoto; running = it }
            ToolReminders.pending = null; ToolReminders.pendingPhoto = null
        }
    }

    // The phone's Back goes one level up, never straight out with the work in hand.
    var leaving by remember { mutableStateOf(false) }
    val inside = editing != null || running != null || plan != null || question != null || these.isNotEmpty() || givenUri != null || givenText != null || showOnce || showSheets || showHistory || showMine || showTemplates || showGuide
    androidx.activity.compose.BackHandler(inside) {
        when {
            editing != null -> leaving = true
            question != null -> question = null
            plan != null -> plan = null
            running != null -> { running = null; runOn = null }
            these.isNotEmpty() -> { these = emptyList(); note = null }
            givenUri != null || givenText != null -> { givenUri = null; givenMime = null; givenText = null }
            showOnce -> showOnce = false; showSheets -> showSheets = false; showHistory -> showHistory = false
            showMine -> showMine = false; showTemplates -> showTemplates = false; else -> showGuide = false
        }
    }
    if (leaving && editing != null) com.handytools.app.ui.SolidDialog({ leaving = false }) {
        Column(Modifier.fillMaxWidth().padding(20.dp).testTag("builder-leave"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(com.handytools.app.I18n.t("Leave without saving this tool?"), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
            HPrimaryButton("Keep building", Modifier.fillMaxWidth().testTag("builder-stay")) { leaving = false }
            com.handytools.app.ui.HTextButton("Leave it", Modifier.fillMaxWidth().testTag("builder-leave-go")) { leaving = false; editing = null; editHint = null }
        }
    }

    editing?.let { c ->
        ChainEditor(c, hint = editHint, described = described, onCancel = { editing = null; editHint = null; described = false }) { saved ->
            val i = mine.indexOfFirst { it.id == saved.id }
            if (i >= 0) { mine[i] = saved; saveAll(); editing = null; editHint = null; if (these.isNotEmpty()) running = saved }
            else if (BuilderLimits.canSave(mine.size, premium)) { mine.add(saved); saveAll(); editing = null; editHint = null; if (these.isNotEmpty()) running = saved }
            else { editing = null; editHint = null; proForSave() }
        }
        return
    }
    /** Kept with the other tools; false when there's no room for one more without Pro. */
    fun keep(c: Chain): Boolean {
        if (!premium && c.needsPro) { openPaywall?.invoke(); return false }
        if (!BuilderLimits.canSave(mine.size, premium)) { proForSave(); return false }
        mine.add(c); saveAll(); return true
    }
    question?.let { q -> WhichWay(q, ask, onPick = { pick, less -> question = null; ask = pick; describe(answered = true, without = less) }, onPlan = { p -> question = null; if (p != null) show(p) else note = com.handytools.app.I18n.t("Nothing was changed.") }) { question = null }; return }
    plan?.takeIf { running == null }?.let { p ->
        PlanPage(p, ask, if (these.isEmpty()) null else com.handytools.app.tools.power.countLabel(these.size, theseKind), planHint,
            onBuild = { c -> val made = c.copy(name = ChainPlanner.savedName(c)); if (keep(made)) { plan = null; ask = ""; running = made } },
            onChange = { c -> plan = null; described = true; editHint = planHint; editing = c }, onOpen = { r -> plan = null; openWith(r) }) { plan = null }
        return
    }
    if (these.isNotEmpty() && running == null) {
        TheseScreen(these, theseKind, ask, { ask = it }, note, onBack = { these = emptyList(); note = null }, onDescribe = { describe() }, maybe = maybe, onMaybe = { p -> note = null; near = emptyList(); maybe = null; planHint = null; plan = p }, near = near, onOpen = { openWith(it) }) { running = it }
        return
    }
    if (givenUri != null || givenText != null) {
        ShareToToolScreen(givenUri, givenMime, givenText, otherWay = "Back") { givenUri = null; givenMime = null; givenText = null }
        return
    }
    renaming?.let { r ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(com.handytools.app.I18n.t("Name this tool")) },
            text = { OutlinedTextField(newName, { newName = it }, singleLine = true, label = { Text(com.handytools.app.I18n.t("Name")) }) },
            confirmButton = { TextButton({
                val name = newName.trim()
                val i = mine.indexOfFirst { it.id == r.id }
                if (name.isNotEmpty() && i >= 0) { mine[i] = mine[i].copy(name = name); saveAll() }
                renaming = null
            }) { Text(com.handytools.app.I18n.t("Save")) } },
            dismissButton = { TextButton({ renaming = null }) { Text(com.handytools.app.I18n.t("Cancel")) } })
    }
    if (showOnce) { ShowOnceScreen(onClose = { showOnce = false }) { c, unsure -> showOnce = false; editHint = unsure; editing = c }; return }
    running?.let { c -> ChainRunScreen(c, initial = runOn, initialMany = these, initialKind = if (these.isEmpty()) Kind.IMAGE else theseKind) { running = null; runOn = null }; return }
    if (showSheets) { SheetsScreen { showSheets = false }; return }
    if (showHistory) { HistoryScreen { showHistory = false }; return }
    if (showMine) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
            TextButton({ showMine = false }) { Text(com.handytools.app.I18n.t("‹ Back")) }
            Text(com.handytools.app.I18n.t("My tools"), style = MaterialTheme.typography.headlineSmall)
            if (mine.isEmpty()) Text(com.handytools.app.I18n.t("Nothing saved yet. Build one from the start screen and it lands here."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            mine.toList().forEach { c ->
                ChainRow(c, onRun = { running = c }, onEdit = { editHint = null; described = false; editing = c }, onCopy = { copy(ctx, c); note = "Copied. Paste it into Tenzy on another phone." }, onLink = { linking = c }, onDelete = { com.handytools.app.tools.bin.AppBin.keep(ctx, "tool", c.name, java.io.File(ctx.filesDir, "builder-chains.json"), "id", c.id); mine.removeAll { it.id == c.id }; saveAll() },
                    onRename = { newName = c.name; renaming = c },
                    onTop = if (mine.firstOrNull()?.id == c.id) null else ({ mine.removeAll { it.id == c.id }; mine.add(0, c); saveAll(); note = com.handytools.app.I18n.f("%@ is now first.", c.name) }),
                    onPin = { note = if (pinToHome(ctx, c)) com.handytools.app.I18n.f("Follow the phone's prompt to put %@ on your Home screen.", c.name) else com.handytools.app.I18n.t("This phone's Home screen doesn't take shortcuts from apps.") },
                    onDuplicate = { if (BuilderLimits.canSave(mine.size, premium)) { val k = c.copy(id = java.util.UUID.randomUUID().toString(), name = c.name + " copy", schedule = null, auto = AutoRun.OFF); mine.add(k); saveAll(); note = com.handytools.app.I18n.f("Duplicated as %@.", k.name) } else proForSave() })
            }
            val sheetCount = SheetStore.all(ctx).size
            if (sheetCount > 0) HCard(Modifier.fillMaxWidth(), onClick = { showSheets = true }) { Column(Modifier.padding(HandyTokens.Space12)) { Text(com.handytools.app.I18n.t("My sheets"), style = MaterialTheme.typography.titleSmall); Text(if (sheetCount == 1) com.handytools.app.I18n.t("1 sheet your tools add to") else com.handytools.app.I18n.f("%@ sheets your tools add to", sheetCount), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) } }
            val historyCount = RunHistory.all(ctx).size
            if (historyCount > 0) HCard(Modifier.fillMaxWidth(), onClick = { showHistory = true }) { Column(Modifier.padding(HandyTokens.Space12)) { Text(com.handytools.app.I18n.t("Recent results"), style = MaterialTheme.typography.titleSmall); Text(if (historyCount == 1) com.handytools.app.I18n.t("The last thing a tool made") else com.handytools.app.I18n.f("The last %@ things your tools made", historyCount), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) } }
        }
        return
    }
    if (showTemplates) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                TextButton({ showTemplates = false }) { Text(com.handytools.app.I18n.t("‹ Back")) }
                Row {
                    TextButton({ editHint = null; described = false; editing = Chain.blank() }) { Text(com.handytools.app.I18n.t("Blank")) }
                    TextButton({
                        val c = ToolLink.chain(paste(ctx))
                        if (c != null) { if (BuilderLimits.canSave(mine.size, premium)) { mine.add(c); saveAll(); note = "Added ${c.name}."; showTemplates = false } else proForSave() } else note = "Copy a tool from another Tenzy first, then tap Paste. Tools that use steps this phone doesn't have can't be added."
                    }) { Text(com.handytools.app.I18n.t("Paste a tool")) }
                }
            }
            Text(com.handytools.app.I18n.t("Start from a template"), style = MaterialTheme.typography.headlineSmall)
            // Wraps onto a second line on a narrow phone rather than scrolling sideways.
            com.handytools.app.ui.ChipRow {
                listOf<Pair<String, Kind?>>("All" to null, "Photo" to Kind.IMAGE, "Text" to Kind.TEXT, "Video" to Kind.VIDEO, "Sound" to Kind.AUDIO, "PDF" to Kind.PDF).forEach { (label, k) ->
                    if (have == k) Button({ have = k }) { Text(com.handytools.app.I18n.t(label)) } else OutlinedButton({ have = k }) { Text(com.handytools.app.I18n.t(label)) }
                }
            }
            BuilderIntro.starters(have).filter { ExtraSteps.unavailable(ctx, it) == null }.forEach { c ->
                ChainRow(c, onRun = { running = c }, onEdit = { editHint = null; editing = c.copy(id = java.util.UUID.randomUUID().toString(), name = c.name + " (mine)") }, onCopy = { copy(ctx, c); note = "Copied." }, onDelete = null)
            }
        }
        return
    }
    if (showGuide) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
            TextButton({ showGuide = false }) { Text(com.handytools.app.I18n.t("‹ Back")) }
            Text(com.handytools.app.I18n.t("How building works"), style = MaterialTheme.typography.headlineSmall)
            BuilderIntro.PAGES.forEach { (title, body) ->
                HCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(HandyTokens.Space16), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space4)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(body, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                } }
            }
            HPrimaryButton("Show me one") {
                showGuide = false
                ChainTemplates.all.firstOrNull { it.id == BuilderIntro.DEMO_ID }?.let { editing = it.copy(id = java.util.UUID.randomUUID().toString(), name = it.name + " (mine)") }
            }
        }
        return
    }
    linking?.let { c -> ToolLinkDialog(c) { linking = null } }

    // The start screen: one clear, non-scrolling page. Two ways in — say it, or hand it what you
    // have — then everything else (your tools, templates, the guide) is one tap away at the foot.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) { val tall = maxHeight
    // One page on an ordinary phone; on a short one (or with the keyboard up) it scrolls rather than losing its foot.
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = tall).padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space16)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
            com.handytools.app.ui.BackArrow()
            Text(com.handytools.app.I18n.t("Build your own"), style = MaterialTheme.typography.headlineMedium)
        }
        Text(com.handytools.app.I18n.t("Make a tool that does the whole job — it runs on your phone."), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)

        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(HandyTokens.Space16), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                Text(com.handytools.app.I18n.t("Describe it"), style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(ask, { ask = it; notYet = null; remindOffer = null; near = emptyList(); maybe = null; nothing = false }, Modifier.fillMaxWidth().focusRequester(wordsAt).testTag("describe-field"), placeholder = { Text(com.handytools.app.I18n.t("e.g. shrink a photo under 1 MB and hide where it was taken")) }, minLines = 1, maxLines = 2)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    HPrimaryButton("Build it for me", Modifier.weight(1f), enabled = ask.isNotBlank()) { describe() }
                    // A request someone sent, a link, or a screenshot of either: its words go in the box.
                    TextButton({
                        note = null
                        scope.launch {
                            when (val c = com.handytools.app.tools.Pasted.words(ctx)) {
                                null -> note = com.handytools.app.I18n.t(com.handytools.app.tools.Pasted.EMPTY)
                                "" -> note = com.handytools.app.I18n.t(com.handytools.app.tools.Pasted.NO_WORDS)
                                else -> ask = TextTidy.joined(ask, c)
                            }
                        }
                    }, Modifier.testTag("describe-paste")) { Text(com.handytools.app.I18n.t("Paste")) }
                }
            }
        }

        HCard(Modifier.fillMaxWidth().testTag("show-once"), onClick = { showOnce = true }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = HandyTokens.Space16, vertical = HandyTokens.Space12)) {
                Text(com.handytools.app.I18n.t("Show it once"), style = MaterialTheme.typography.titleSmall)
                Text(com.handytools.app.I18n.t("Give Tenzy one thing before and after. It works out the steps, so the next one takes a tap."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            }
        }

        Text(com.handytools.app.I18n.t("…or start with what you have"), style = MaterialTheme.typography.titleSmall, color = Handy.palette.textSecondary)
        Column(verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                BuildObjectTile("Photo", Modifier.weight(1f)) { havePhoto.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                BuildObjectTile("Video", Modifier.weight(1f)) { havePhoto.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
                BuildObjectTile("Audio", Modifier.weight(1f)) { haveFile.launch(arrayOf("audio/*")) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                BuildObjectTile("PDF", Modifier.weight(1f)) { haveFile.launch(arrayOf("application/pdf")) }
                BuildObjectTile("File", Modifier.weight(1f)) { haveFile.launch(arrayOf("*/*")) }
                // Words and links are offered text tools; a copied screenshot or photo is offered every photo tool, like picking it.
                BuildObjectTile("Paste", Modifier.weight(1f)) {
                    when (val p = com.handytools.app.tools.Pasted.read(ctx)) {
                        is com.handytools.app.tools.Pasted.Words -> { note = null; givenText = p.text }
                        is com.handytools.app.tools.Pasted.Picture -> { note = null; givenMime = ctx.contentResolver.getType(p.uri) ?: "image/png"; givenUri = p.uri }
                        com.handytools.app.tools.Pasted.Nothing -> note = com.handytools.app.I18n.t(com.handytools.app.tools.Pasted.EMPTY)
                    }
                }
            }
        }

        note?.let { Text(com.handytools.app.I18n.t(it), Modifier.testTag("builder-note"), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground) }
        if (note != null && ask.isNotBlank()) TellDeveloper(ask, emptyList())
        if (note != null && (near.isNotEmpty() || maybe != null)) {
            maybe?.let { p -> HPrimaryButton(Describe.lines(p.chain).joinToString(" › ") { it.text }, Modifier.testTag("builder-maybe")) { note = null; near = emptyList(); maybe = null; planHint = null; plan = p } }
            NearestTools(near, "Open one of these:") { openWith(it) }
        }
        if (note != null && nothing) { WhatYouHave(ask) { openWith(it) }
            HSecondaryButton("Say it another way", Modifier.testTag("builder-again")) { note = null; nothing = false; near = emptyList(); maybe = null; runCatching { wordsAt.requestFocus() } } }
        notYet?.let { (n, words) -> com.handytools.app.tools.health.NotYetCard(n, words) }
        remindOffer?.let { said ->
            HCard(Modifier.fillMaxWidth().testTag("builder-remind-offer")) {
                Column(Modifier.padding(HandyTokens.Space16), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
                Text(com.handytools.app.I18n.t("No tool does that, but Tenzy can remind you."), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
                HPrimaryButton("Set this reminder", Modifier.fillMaxWidth().testTag("builder-remind-set")) { OwnReminders.set(ctx, said) { reminderSet = it; ask = ""; remindOffer = null } }
                }
            }
        }
        reminderSet?.let { r -> ReminderSetCard(r) { reminderSet = null } }

        Spacer(Modifier.weight(1f))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            val footPad = androidx.compose.foundation.layout.PaddingValues(horizontal = HandyTokens.Space8, vertical = HandyTokens.Space12)
            OutlinedButton({ showMine = true }, Modifier.weight(1f), contentPadding = footPad) { Text(if (mine.isEmpty()) com.handytools.app.I18n.t("My tools") else com.handytools.app.I18n.t("My tools") + " · ${mine.size}", maxLines = 1, style = MaterialTheme.typography.labelLarge) }
            OutlinedButton({ showTemplates = true }, Modifier.weight(1f), contentPadding = footPad) { Text(com.handytools.app.I18n.t("Templates"), maxLines = 1, style = MaterialTheme.typography.labelLarge) }
            OutlinedButton({ showGuide = true }, Modifier.weight(1f), contentPadding = footPad) { Text(com.handytools.app.I18n.t("Guide"), maxLines = 1, style = MaterialTheme.typography.labelLarge) }
        }
    }
    }
}

/** A picker on a page that isn't where files from the several-files page go. */
private val NOTHING_WAITING = setOf(Kind.FILE)

/** Several things picked on the start page: say what should happen to all of them, or tap a tool that takes them. */
@Composable
private fun TheseScreen(uris: List<Uri>, kind: Kind, ask: String, onAsk: (String) -> Unit, note: String?, onBack: () -> Unit, onDescribe: () -> Unit, maybe: Describe.Said.Plan? = null, onMaybe: (Describe.Said.Plan) -> Unit = {}, near: List<String> = emptyList(), onOpen: (String) -> Unit = {}, onRun: (Chain) -> Unit) {
    val ctx = LocalContext.current
    val tools = remember(kind) { ChainOffers.forKind(kind, ChainStore.load(ctx), ChainStore.lastShared(ctx)).filter { ExtraSteps.unavailable(ctx, it) == null } }
    androidx.activity.compose.BackHandler { onBack() }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        Column(Modifier.testTag("these-count")) { ToolHeader(com.handytools.app.tools.power.countLabel(uris.size, kind), com.handytools.app.I18n.t("Say what you need, or pick a job. It's done on all of them.")) }
        com.handytools.app.tools.power.ThumbRow(uris)
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(HandyTokens.Space16), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                Text(com.handytools.app.I18n.t("What should happen to all of them?"), style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(ask, onAsk, Modifier.fillMaxWidth().testTag("describe-field"), minLines = 1, maxLines = 3,
                    placeholder = { Text(com.handytools.app.I18n.t("e.g. read my receipts into Excel")) })
                HPrimaryButton("Build it for me", Modifier.testTag("these-build"), enabled = ask.isNotBlank()) { onDescribe() }
            }
        }
        note?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
        if (note != null) { maybe?.let { p -> HPrimaryButton(Describe.lines(p.chain).joinToString(" › ") { it.text }, Modifier.testTag("builder-maybe")) { onMaybe(p) } }; NearestTools(near, "Open one of these:") { onOpen(it) } }
        Text(com.handytools.app.I18n.t("Or pick a ready-made one. It runs on every one of them."), style = MaterialTheme.typography.titleSmall, color = Handy.palette.textSecondary)
        tools.forEach { c ->
            HCard(Modifier.fillMaxWidth(), onClick = { ChainStore.setLastShared(ctx, c.id); onRun(c) }) {
                Column(Modifier.fillMaxWidth().padding(HandyTokens.Space12)) {
                    Text(c.name, style = MaterialTheme.typography.titleSmall)
                    Text(c.line, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                }
            }
        }
    }
}

/** One object you can start from — a tappable card with a clear label. Six of these sit on the
 *  start screen so the whole "what do you have?" choice is on one page, nothing to scroll. */
@Composable
private fun BuildObjectTile(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    HCard(modifier, onClick = onClick) {
        Column(Modifier.fillMaxWidth().padding(vertical = HandyTokens.Space16), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
            Text(com.handytools.app.I18n.t(label), style = MaterialTheme.typography.titleSmall)
        }
    }
}

/** A tool as a QR code and a link, to hand to someone else. Shown only once the link page is live ([ToolLink.LIVE]). */
@Composable
private fun ToolLinkDialog(c: Chain, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val link = remember(c.id) { runCatching { ToolLink.link(c) }.getOrNull() }
    val code = remember(link) { link?.let { com.handytools.app.tools.power.CodesEngine.qr(it) } }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDone,
        title = { Text(c.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                if (code != null) Image(code.asImageBitmap(), "QR code for this tool", Modifier.fillMaxWidth())
                Text(if (code != null) com.handytools.app.I18n.t("Point another phone's camera at this, or send the link. It opens the tool in Tenzy.") else com.handytools.app.I18n.t("This tool is too big to fit in a QR code. Send the link instead."), style = MaterialTheme.typography.bodySmall)
                Text(com.handytools.app.I18n.t("The link never carries your email addresses, phone numbers, reminders or a PDF password."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            }
        },
        confirmButton = {
            TextButton({
                link?.let { l -> runCatching { ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, l), "Send the link")) } }
            }) { Text(com.handytools.app.I18n.t("Send the link")) }
        },
        dismissButton = { TextButton(onDone) { Text(com.handytools.app.I18n.t("Done")) } },
    )
}

private fun copy(ctx: Context, c: Chain) {
    com.handytools.app.tools.LongCopy.copy(ctx, com.handytools.app.I18n.t("Tenzy tool"), c.shareText)
}
/** Puts a tool on the Home screen as its own icon: one tap opens Tenzy with that tool ready to run. False if the launcher can't. */
private fun pinToHome(ctx: Context, c: Chain): Boolean = try {
    if (!androidx.core.content.pm.ShortcutManagerCompat.isRequestPinShortcutSupported(ctx)) false else {
        val open = android.content.Intent(ctx, com.handytools.app.MainActivity::class.java).setAction(android.content.Intent.ACTION_VIEW)
            .putExtra("route", "builder").putExtra("tool", c.id)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val info = androidx.core.content.pm.ShortcutInfoCompat.Builder(ctx, "tool-${c.id}")
            .setShortLabel(c.name.take(24).ifBlank { "Tenzy tool" }).setLongLabel(c.name.ifBlank { "Tenzy tool" })
            .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(ctx, com.handytools.app.R.mipmap.ic_launcher))
            .setIntent(open).build()
        androidx.core.content.pm.ShortcutManagerCompat.requestPinShortcut(ctx, info, null)
    }
} catch (_: Throwable) { false }

private fun paste(ctx: Context): String =
    (com.handytools.app.tools.Pasted.read(ctx) as? com.handytools.app.tools.Pasted.Words)?.text.orEmpty()

@Composable
private fun ChainRow(c: Chain, onRun: () -> Unit, onEdit: () -> Unit, onCopy: () -> Unit, onDelete: (() -> Unit)?, onDuplicate: (() -> Unit)? = null,
                     onRename: (() -> Unit)? = null, onTop: (() -> Unit)? = null, onPin: (() -> Unit)? = null, onLink: (() -> Unit)? = null) {
    var menu by remember { mutableStateOf(false) }
    HCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(HandyTokens.Space12), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(c.name, style = MaterialTheme.typography.titleSmall)
                Text(c.line, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                if (ExtraSteps.unavailable(LocalContext.current, c) != null) Text(com.handytools.app.I18n.t("Has a step this phone can't run"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                if (c.auto.isNotEmpty()) Text(AutoRun.label(c.auto), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                c.schedule?.let { w -> Text(com.handytools.app.I18n.t("Reminder: ") + w.label(android.text.format.DateFormat.is24HourFormat(LocalContext.current)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            }
            TextButton(onRun) { Text(com.handytools.app.I18n.t("Run")) }
            TextButton({ menu = true }) { Text(com.handytools.app.I18n.t("More")) }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text(if (onDelete == null) com.handytools.app.I18n.t("Edit a copy") else com.handytools.app.I18n.t("Edit")) }, onClick = { menu = false; onEdit() })
                if (onRename != null) DropdownMenuItem(text = { Text(com.handytools.app.I18n.t("Rename")) }, onClick = { menu = false; onRename() })
                if (onPin != null) DropdownMenuItem(text = { Text(com.handytools.app.I18n.t("Add to Home screen")) }, onClick = { menu = false; onPin() })
                if (onTop != null) DropdownMenuItem(text = { Text(com.handytools.app.I18n.t("Move to top")) }, onClick = { menu = false; onTop() })
                if (onDuplicate != null) DropdownMenuItem(text = { Text(com.handytools.app.I18n.t("Duplicate")) }, onClick = { menu = false; onDuplicate() })
                DropdownMenuItem(text = { Text(com.handytools.app.I18n.t("Copy to share")) }, onClick = { menu = false; onCopy() })
                if (onLink != null && ToolLink.LIVE) DropdownMenuItem(text = { Text(com.handytools.app.I18n.t("Share as a link or QR code")) }, onClick = { menu = false; onLink() })
                if (onDelete != null) DropdownMenuItem(text = { Text(com.handytools.app.I18n.t("Delete")) }, onClick = { menu = false; onDelete() })
            }
        }
    }
}

/** A flow from what you give, through each step, to what you get, with each step tried on a sample as you build. */
@Composable
private fun ChainEditor(start: Chain, hint: String? = null, described: Boolean = false, onCancel: () -> Unit, onSave: (Chain) -> Unit) {
    var chain by remember { mutableStateOf(start) }
    var addMenu by remember { mutableStateOf(false) }
    val previews = remember { mutableStateListOf<Preview?>() }
    // What the person said they start with, before there is a first step to tell us.
    var startChoice by remember { mutableStateOf<Kind?>(null) }
    val ctx = LocalContext.current
    val premium = com.handytools.app.ToolsOpen.watch()
    val openPaywall = com.handytools.app.ui.LocalOpenPaywall.current
    val fitting = chain.end?.let { e -> Block.values().filter { e.feeds(it.takes) || (e == Kind.PDF && Step(it, each = true).takes == Kind.PDF && chain.steps.any { s -> s.each }) } } ?: startChoice?.let { BlockGoals.starting(it) } ?: emptyList()
    // Steps that fit here and that this phone can run, and the ones that fit but it can't.
    val options = fitting.filter { ExtraSteps.unavailable(ctx, it) == null }
    val missing = fitting.filter { ExtraSteps.unavailable(ctx, it) != null }
    val problem = chain.problem()

    LaunchedEffect(chain.steps) {
        previews.clear(); chain.steps.forEach { previews.add(null) }
        val first = chain.steps.firstOrNull() ?: return@LaunchedEffect
        if (first.takes == Kind.VIDEO || first.takes == Kind.AUDIO || first.takes == Kind.PDF) {
            // There is no sample video, recording or PDF to try steps on, so say what each one will do instead of showing a result.
            chain.steps.forEachIndexed { i, s -> previews[i] = ExtraSteps.unavailable(ctx, s.block)?.let { Preview.Bad(com.handytools.app.I18n.f("Not available on this phone. %@", it)) } ?: Preview.Doc(com.handytools.app.I18n.t(s.block.blurb)) }
            return@LaunchedEffect
        }
        delay(250)
        var v: Payload = when {
            first.block == Block.READ_TEXT -> Payload.Pic(sampleReceipt())
            first.block == Block.READ_CODE -> Payload.Pic(com.handytools.app.tools.power.CodesEngine.qr("https://example.com/sale?utm_source=poster") ?: samplePhoto())
            first.block == Block.PAGE_TEXT -> Payload.Words("https://example.com/article")
            first.block.takes == Kind.TEXT -> Payload.Words(SAMPLE_TEXT)
            else -> Payload.Pic(samplePhoto())
        }
        for ((i, s) in chain.steps.withIndex()) {
            if (!v.kind.feeds(s.block.takes)) { previews[i] = Preview.Bad(com.handytools.app.I18n.f("Needs %@ from the step above.", s.block.takes.label)); continue }
            val why = ExtraSteps.unavailable(ctx, s.block)
            if (why != null) { previews[i] = Preview.Bad("Not available on this phone. $why"); return@LaunchedEffect }
            if (s.block in ExtraSteps.NO_PREVIEW) {
                // These need a voice, a translator or a download, so the sample isn't run through them.
                previews[i] = Preview.Doc(com.handytools.app.I18n.t(s.block.blurb))
                if (s.block.gives == Kind.TEXT) continue          // the steps below still preview, on the text as it was
                for (j in i + 1 until chain.steps.size) previews[j] = Preview.Doc(com.handytools.app.I18n.t(chain.steps[j].block.blurb))
                return@LaunchedEffect
            }
            when (val r = ChainRunner.apply(StepReading.ready(chain.steps, i), v, dryRun = true)) {   // a preview never saves anything
                is Outcome.Done -> { v = r.value; previews[i] = Preview.of(r.value) }
                is Outcome.Stopped -> { previews[i] = Preview.Bad(r.why); return@LaunchedEffect }
            }
        }
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
        ToolHeader("Build a tool", com.handytools.app.I18n.t("Each step is tried on a sample so you can see it work."))
        OutlinedTextField(chain.name, { chain = chain.copy(name = it) }, Modifier.fillMaxWidth(), label = { Text(com.handytools.app.I18n.t("Name your tool")) }, singleLine = true)
        if ((chain.name.isBlank() || chain.name.trim() == "My tool") && chain.steps.isNotEmpty())
            Text(com.handytools.app.I18n.f("No name yet. It will be saved as “%@”.", ChainPlanner.autoName(chain)), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        if (described && chain.steps.isNotEmpty()) Text(com.handytools.app.I18n.f("This will: %@.", ChainPlanner.does(chain)), Modifier.testTag("builder-does"), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
        hint?.let { Text(com.handytools.app.I18n.t(it), Modifier.testTag("builder-hint"), style = MaterialTheme.typography.bodyLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary) }
        Text(if (chain.steps.isEmpty()) com.handytools.app.I18n.t("You give it a photo, text, a video, a recording or a PDF. The first step decides which.") else com.handytools.app.I18n.f("You give it %@", com.handytools.app.I18n.t(chain.start.label)), style = MaterialTheme.typography.titleSmall)
        chain.steps.forEachIndexed { i, s ->
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(HandyTokens.Space12), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                    Text("${i + 1}. ${com.handytools.app.I18n.t(s.plain)}" + if (s.block.isProStep && !premium) "   · PRO" else "", style = MaterialTheme.typography.titleSmall)
                    Text(com.handytools.app.I18n.t(s.block.blurb), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                    StepRuleRow(s, chain.given(i)) { ns -> chain = chain.copy(steps = chain.steps.toMutableList().also { it[i] = ns }) }
                    StepSettings(s) { ns -> chain = chain.copy(steps = chain.steps.toMutableList().also { it[i] = ns }) }
                    // A step with nothing to try it on would only say its own line again.
                    PreviewStrip(previews.getOrNull(i).takeUnless { it is Preview.Doc && it.d == com.handytools.app.I18n.t(s.block.blurb) })
                    Row {
                        if (i > 0) TextButton({ chain = chain.copy(steps = chain.steps.toMutableList().also { it.add(i - 1, it.removeAt(i)) }) }) { Text(com.handytools.app.I18n.t("Up")) }
                        if (i < chain.steps.size - 1) TextButton({ chain = chain.copy(steps = chain.steps.toMutableList().also { it.add(i + 1, it.removeAt(i)) }) }) { Text(com.handytools.app.I18n.t("Down")) }
                        TextButton({ chain = chain.copy(steps = chain.steps.toMutableList().also { it.removeAt(i) }) }) { Text(com.handytools.app.I18n.t("Remove")) }
                    }
                }
            }
        }
        if (chain.steps.isEmpty() && startChoice == null) {
            // First question of a new tool: what do you have? Everything offered after this fits the answer.
            Text(com.handytools.app.I18n.t("What do you start with?"), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                Button({ startChoice = Kind.IMAGE }, Modifier.weight(1f)) { Text(com.handytools.app.I18n.t("A photo")) }
                Button({ startChoice = Kind.TEXT }, Modifier.weight(1f)) { Text(com.handytools.app.I18n.t("Text")) }
                Button({ startChoice = Kind.VIDEO }, Modifier.weight(1f)) { Text(com.handytools.app.I18n.t("A video")) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                Button({ startChoice = Kind.AUDIO }, Modifier.weight(1f)) { Text(com.handytools.app.I18n.t("A recording")) }
                Button({ startChoice = Kind.PDF }, Modifier.weight(1f)) { Text(com.handytools.app.I18n.t("A PDF")) }
            }
            Text(com.handytools.app.I18n.t("A photo tool also takes scans, PDF pages and QR codes. A text tool also takes a link, what you say, a contact, where you are, or the words in a PDF. A recording tool writes out what was said."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        } else {
            if (chain.steps.isEmpty()) {
                Text(com.handytools.app.I18n.f("You start with %@. You only see steps that work with it.", com.handytools.app.I18n.t(startChoice?.label.orEmpty())), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                TextButton({ startChoice = null }) { Text(com.handytools.app.I18n.t("Start with something else")) }
            }
            HSecondaryButton(if (chain.steps.isEmpty()) "Add the first step" else "Add a step") { addMenu = true }
            DropdownMenu(addMenu, { addMenu = false }) {
                // Grouped by what you want to get done; only steps that fit what the tool has at this point.
                BlockGoals.grouped(options).forEach { (goal, blocks) ->
                    Text(com.handytools.app.I18n.t(goal), style = MaterialTheme.typography.labelMedium, color = Handy.palette.textSecondary, modifier = Modifier.padding(horizontal = HandyTokens.Space12, vertical = HandyTokens.Space4))
                    blocks.forEach { b ->
                        if (b.isProStep && !premium) DropdownMenuItem(text = { Text(com.handytools.app.I18n.t(b.title) + " — Pro") }, onClick = { addMenu = false; openPaywall?.invoke() })
                        else DropdownMenuItem(text = { Text(com.handytools.app.I18n.t(b.title)) }, onClick = { addMenu = false; chain = chain.copy(steps = chain.steps + Step(b, defaults(b))) })
                    }
                }
                if (missing.isNotEmpty()) {
                    Text(com.handytools.app.I18n.t("Not on this phone"), style = MaterialTheme.typography.labelMedium, color = Handy.palette.textSecondary, modifier = Modifier.padding(horizontal = HandyTokens.Space12, vertical = HandyTokens.Space4))
                    missing.forEach { b -> DropdownMenuItem(text = { Text(com.handytools.app.I18n.t(b.title)) }, onClick = {}, enabled = false) }
                }
            }
            if (!premium) Text(com.handytools.app.I18n.t("Free tools use the basic steps. The ones marked Pro unlock with Tenzy Pro."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            missing.firstOrNull()?.let { first ->
                Text(if (missing.size == 1) com.handytools.app.I18n.f("%@ is greyed out on this phone. %@", first.title, ExtraSteps.unavailable(ctx, first)) else com.handytools.app.I18n.f("%@ steps are greyed out because this phone can't run them. Everything else works.", missing.size),
                    style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            }
        }
        chain.end?.let {
            Text(com.handytools.app.I18n.f("You get %@. Then:", com.handytools.app.I18n.t(it.label)), style = MaterialTheme.typography.titleSmall)
            val fin = chain.finish ?: Finish()
            // "Open" only makes sense when the tool ends with text (a link).
            Finish.KINDS.filter { k -> k != "open" || it == Kind.TEXT }.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                    pair.forEach { k ->
                        if (k == fin.kind) Button({}, Modifier.weight(1f)) { Text(Finish.title(k)) }
                        else OutlinedButton({ chain = chain.copy(finish = fin.copy(kind = k)) }, Modifier.weight(1f)) { Text(Finish.title(k)) }
                    }
                }
            }
            if (fin.kind == "mail" || fin.kind == "message") {
                OutlinedTextField(fin.to, { v -> chain = chain.copy(finish = fin.copy(to = v)) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(if (fin.kind == "mail") com.handytools.app.I18n.t("Email address (optional)") else com.handytools.app.I18n.t("Phone number (optional)")) })
            }
            if (it != Kind.TEXT) {
                OutlinedTextField(chain.fileName, { v -> chain = chain.copy(fileName = v) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(com.handytools.app.I18n.t("File name (optional), e.g. Signed form {date}")) })
                Text(com.handytools.app.I18n.t("Write {date} where today's date should go."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            }
            if (chain.start == Kind.IMAGE && it != Kind.TEXT) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    androidx.compose.material3.Switch(chain.combine, { on -> chain = chain.copy(combine = on, onePage = on && chain.onePage, collage = if (on) false else chain.collage, gif = if (on) false else chain.gif, versus = if (on) false else chain.versus) })
                    Text(com.handytools.app.I18n.t("  Put all pages or photos into one PDF"), style = MaterialTheme.typography.bodyMedium)
                }
                if (chain.combine) Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    androidx.compose.material3.Switch(chain.onePage, { on -> chain = chain.copy(onePage = on) })
                    Text(com.handytools.app.I18n.t("  All on a single page (both sides of an ID)"), style = MaterialTheme.typography.bodyMedium)
                }
                if (it == Kind.IMAGE || it == Kind.PHOTO_FILE) Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    androidx.compose.material3.Switch(chain.collage, { on -> chain = if (on) chain.copy(collage = true, combine = false, onePage = false, gif = false, versus = false) else chain.copy(collage = false) })
                    Text(com.handytools.app.I18n.t("  Put all photos into one picture (a collage)"), style = MaterialTheme.typography.bodyMedium)
                }
                if (it == Kind.IMAGE || it == Kind.PHOTO_FILE) Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    androidx.compose.material3.Switch(chain.gif, { on -> chain = if (on) chain.copy(gif = true, collage = false, combine = false, onePage = false, versus = false) else chain.copy(gif = false) })
                    Text(com.handytools.app.I18n.t("  Play all photos as one GIF"), style = MaterialTheme.typography.bodyMedium)
                }
                if (it == Kind.IMAGE || it == Kind.PHOTO_FILE) Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    androidx.compose.material3.Switch(chain.versus, { on -> chain = if (on) chain.copy(versus = true, gif = false, collage = false, combine = false, onePage = false) else chain.copy(versus = false) })
                    Text(com.handytools.app.I18n.t("  Before and after: two photos side by side"), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (chain.start == Kind.PDF && it == Kind.PDF) Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                androidx.compose.material3.Switch(chain.combine, { on -> chain = chain.copy(combine = on) })
                Text(com.handytools.app.I18n.t("  Join several PDFs into one"), style = MaterialTheme.typography.bodyMedium)
            }
            if (fin.kind != "share") Text(
                when (fin.kind) { "mail" -> "When the tool finishes, an email opens with the result attached. You tap Send."
                    "message" -> "When the tool finishes, a message opens with the result attached. You tap Send."
                    "open" -> "When the tool finishes, the link it made opens."
                    else -> "When the tool finishes, WhatsApp opens with the result attached. You pick the chat and tap Send." },
                style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
        if (chain.end != null) ScheduleCard(chain.schedule) { w -> chain = chain.copy(schedule = w) }
        if (chain.end != null && chain.start == Kind.IMAGE) AutoRunCard(chain.auto) { a -> chain = chain.copy(auto = a) }
        if (problem != null && chain.steps.isNotEmpty()) Text(problem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        // A name is optional: a tool saved without one is named for what it does.
        HPrimaryButton("Save", enabled = problem == null) { if (!premium && chain.needsPro) openPaywall?.invoke() else onSave(chain.copy(name = ChainPlanner.savedName(chain))) }
        HSecondaryButton("Cancel") { onCancel() }
        Spacer(Modifier.heightIn(min = 24.dp))
    }
}

@Composable
internal fun StepSettings(s: Step, onChange: (Step) -> Unit) {
    fun set(k: String, v: String) = onChange(s.copy(settings = s.settings + (k to v)))
    when (s.block) {
        Block.SHRINK -> {
            // Steps through a short list of limits, down to the 20-50 KB that government and bank upload forms ask for.
            val mb = s.settings["mb"]?.toDoubleOrNull() ?: 2.0
            val i = TextTidy.LIMITS.indexOfFirst { it >= mb }.let { if (it < 0) TextTidy.LIMITS.lastIndex else it }
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                TextButton({ set("mb", TextTidy.LIMITS[(i - 1).coerceAtLeast(0)].toString()) }) { Text(com.handytools.app.I18n.t("−")) }
                Text("Under ${TextTidy.limitLabel(mb)}", style = MaterialTheme.typography.bodyMedium)
                TextButton({ set("mb", TextTidy.LIMITS[(i + 1).coerceAtMost(TextTidy.LIMITS.lastIndex)].toString()) }) { Text(com.handytools.app.I18n.t("+")) }
            }
        }
        Block.CHAT_LINK -> {
            OutlinedTextField(s.settings["cc"] ?: "1", { v -> set("cc", v.filter { it.isDigit() }) }, singleLine = true, label = { Text(com.handytools.app.I18n.t("Country code (without +)")) })
            Text(com.handytools.app.I18n.t("Used when the number is written without one."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
        Block.ADD_TO_LIST -> {
            OutlinedTextField(s.settings["list"] ?: TextTidy.DEFAULT_LIST, { v -> set("list", v) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(com.handytools.app.I18n.t("Sheet name")) })
            Text(com.handytools.app.I18n.t("Write {month} to start a fresh sheet each month. The sample shown here is not saved."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
        Block.STAMP -> StampSettings(s.settings["marks"] ?: StampPlan.STANDARD) { v -> set("marks", v) }
        Block.WATERMARK -> {
            OutlinedTextField(s.settings["text"] ?: "", { v -> set("text", v) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(com.handytools.app.I18n.t("Words to write across it")) })
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { androidx.compose.material3.Checkbox(s.settings["date"] != "no", { on -> set("date", if (on) "yes" else "no") }); Text(com.handytools.app.I18n.t("Add today's date each time it runs"), style = MaterialTheme.typography.bodyMedium) }
        }
        Block.PASSPORT_PHOTO -> Column {
            PriceDeal.PASSPORT.forEach { (id, label, _) ->
                TextButton({ set("country", id) }) { Text((if ((s.settings["country"] ?: "us") == id) "● " else "") + com.handytools.app.I18n.t(label)) }
            }
        }
        Block.VIDEO_SHRINK -> com.handytools.app.ui.ChipRow {
            val mb = TextTidy.videoLimit(s.settings["mb"])
            if (mb !in TextTidy.VIDEO_LIMITS.map { it.toDouble() }) Text("● " + TextTidy.limitLabel(mb), Modifier.padding(12.dp))
            TextTidy.VIDEO_LIMITS.forEach { m -> TextButton({ set("mb", m.toString()) }) { Text(if (m.toDouble() == mb) "● $m MB" else "$m MB") } }
        }
        Block.RETURN_BY -> Row {
            val days = TextTidy.returnDays(s.settings["days"])
            TextTidy.RETURN_WINDOWS.forEach { d -> TextButton({ set("days", d.toString()) }) { Text((if (d == days) "● " else "") + com.handytools.app.I18n.f("%@ days", d)) } }
        }
        Block.RESIZE_PHOTO -> Column {
            TextTidy.SIZES.forEach { (label, value) ->
                TextButton({ set("size", value) }) { Text((if ((s.settings["size"] ?: "413x531") == value) "● " else "") + com.handytools.app.I18n.t(label)) }
            }
        }
        Block.CLEAN_TEXT -> com.handytools.app.ui.ChipRow {
            val shape = s.settings["shape"] ?: "lines"
            listOf("lines" to "Keep lines", "paragraph" to "One paragraph").forEach { (id, label) ->
                TextButton({ set("shape", id) }) { Text((if (id == shape) "● " else "") + com.handytools.app.I18n.t(label)) }
            }
        }
        Block.SUMMARIZE -> {
            val n = s.settings["sentences"]?.toIntOrNull() ?: 3
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                TextButton({ set("sentences", (n - 1).coerceAtLeast(1).toString()) }) { Text(com.handytools.app.I18n.t("−")) }
                Text(com.handytools.app.I18n.f("%@ sentences", n), style = MaterialTheme.typography.bodyMedium)
                TextButton({ set("sentences", (n + 1).coerceAtMost(8).toString()) }) { Text(com.handytools.app.I18n.t("+")) }
            }
            Row {
                val fmt = s.settings["format"] ?: "paragraph"
                listOf("paragraph" to "Paragraph", "bullets" to "Bullets").forEach { (id, label) ->
                    TextButton({ set("format", id) }) { Text((if (id == fmt) "● " else "") + com.handytools.app.I18n.t(label)) }
                }
            }
        }
        Block.VIDEO_TRIM -> {
            Row {
                listOf("first" to "The start", "last" to "The end").forEach { (id, label) ->
                    TextButton({ set("side", id) }) { Text((if ((if (s.settings["side"] == "last") "last" else "first") == id) "● " else "") + com.handytools.app.I18n.t(label)) }
                }
            }
            com.handytools.app.ui.ChipRow {
                val secs = s.settings["secs"]?.toIntOrNull() ?: 30
                TextTidy.TRIM_LENGTHS.forEach { n -> TextButton({ set("secs", n.toString()) }) { Text((if (n == secs) "● " else "") + com.handytools.app.I18n.f("%@ sec", n)) } }
            }
        }
        Block.VIDEO_ROTATE -> Row {
            listOf("right" to "Right", "left" to "Left", "flip" to "Upside down").forEach { (id, label) ->
                TextButton({ set("turn", id) }) { Text((if ((s.settings["turn"] ?: "right") == id) "● " else "") + com.handytools.app.I18n.t(label)) }
            }
        }
        Block.TRANSLATE -> {
            var open by remember { mutableStateOf(false) }
            val to = TextTidy.languageCode(s.settings["to"])
            OutlinedButton({ open = true }) { Text(com.handytools.app.I18n.f("Translate into %@", TextTidy.languageShown(to))) }
            DropdownMenu(open, { open = false }) {
                TextTidy.LANGUAGES.forEach { (code, name) -> DropdownMenuItem(text = { Text(TextTidy.languageShown(code)) }, onClick = { open = false; set("to", code) }) }
            }
            Text(com.handytools.app.I18n.t("The first time you use a language, the phone downloads it and needs a connection."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
        Block.PHOTO_PDF -> com.handytools.app.ui.ChipRow {
            val size = s.settings["pagesize"] ?: "auto"
            listOf("auto" to com.handytools.app.I18n.t("Fit photo"), "a4" to "A4", "letter" to "US Letter").forEach { (id, label) ->
                TextButton({ set("pagesize", id) }) { Text((if (id == size) "● " else "") + com.handytools.app.I18n.t(label)) }
            }
        }
        Block.READ_ALOUD -> com.handytools.app.ui.ChipRow {
            val speed = s.settings["speed"] ?: "normal"
            listOf("slow" to "Slow", "normal" to "Normal", "fast" to "Fast").forEach { (id, label) ->
                TextButton({ set("speed", id) }) { Text((if (id == speed) "● " else "") + com.handytools.app.I18n.t(label)) }
            }
        }
        Block.MAKE_QR -> com.handytools.app.ui.ChipRow {
            val st = s.settings["sturdiness"] ?: "normal"
            listOf("normal" to "Normal", "high" to com.handytools.app.I18n.t("High (survives a logo)")).forEach { (id, label) ->
                TextButton({ set("sturdiness", id) }) { Text((if (id == st) "● " else "") + com.handytools.app.I18n.t(label)) }
            }
        }
        Block.SPEECH_TEXT -> {
            var open by remember { mutableStateOf(false) }
            val lang = s.settings["lang"] ?: "auto"
            val label = if (lang == "auto") com.handytools.app.I18n.t("Auto (phone language)") else TextTidy.languageShown(lang)
            OutlinedButton({ open = true }) { Text(com.handytools.app.I18n.f("Spoken: %@", label)) }
            DropdownMenu(open, { open = false }) {
                DropdownMenuItem(text = { Text(com.handytools.app.I18n.t("Auto (phone language)")) }, onClick = { open = false; set("lang", "auto") })
                TextTidy.LANGUAGES.forEach { (code, name) -> DropdownMenuItem(text = { Text(TextTidy.languageShown(code)) }, onClick = { open = false; set("lang", code) }) }
            }
            Text(com.handytools.app.I18n.t("Set this to the language spoken in the recording."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
        Block.REWRITE -> com.handytools.app.ui.ChipRow {
            val style = TextTidy.rewriteStyle(s.settings["style"])
            TextTidy.REWRITE_STYLES.forEach { (id, label) -> TextButton({ set("style", id) }) { Text((if (id == style) "● " else "") + com.handytools.app.I18n.t(label)) } }
        }
        Block.PDF_SHRINK -> com.handytools.app.ui.ChipRow {
            val mb = TextTidy.pdfLimit(s.settings["mb"])
            if (mb !in TextTidy.PDF_LIMITS.map { it.toDouble() }) Text("● " + TextTidy.limitLabel(mb), Modifier.padding(12.dp))
            TextTidy.PDF_LIMITS.forEach { m -> TextButton({ set("mb", m.toString()) }) { Text(if (m.toDouble() == mb) "● $m MB" else "$m MB") } }
        }
        Block.PDF_LOCK -> {
            OutlinedTextField(s.settings["password"] ?: "", { v -> set("password", v) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(com.handytools.app.I18n.t("Password")) },
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
            Text(com.handytools.app.I18n.t("Kept on this phone with the tool. It is left out when you copy the tool to share."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
        Block.PDF_PAGES ->
            OutlinedTextField(s.settings["pages"] ?: "", { v -> set("pages", v) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(com.handytools.app.I18n.t("Pages, e.g. 1-3, 5 (empty keeps all)")) })
        Block.EMOJI_FACES -> com.handytools.app.ui.ChipRow {
            val now = TextTidy.faceEmoji(s.settings["emoji"])
            TextTidy.FACE_EMOJIS.forEach { e -> TextButton({ set("emoji", e) }) { Text(if (e == now) "● $e" else e) } }
        }
        Block.MEME -> {
            OutlinedTextField(s.settings["top"] ?: "", { v -> set("top", v) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(com.handytools.app.I18n.t("Top line")) })
            OutlinedTextField(s.settings["bottom"] ?: "", { v -> set("bottom", v) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(com.handytools.app.I18n.t("Bottom line")) })
            Text(com.handytools.app.I18n.t("Leave them empty to type new words every time you run the tool."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
        // Every choice on the page at once, wrapping onto more lines — never a sideways scroll.
        Block.VIDEO_SPEED -> Column(verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            com.handytools.app.tools.power.SpeedRows(TextTidy.speedRate(s.settings["speed"]), 0.0) { r -> set("speed", TextTidy.speedSetting(r) ?: "1") }
        }
        Block.HIDE_SENSITIVE -> ChoiceChips(TextTidy.HIDE_WHAT, s.covers) { set("what", it) }
        Block.ART_FILTER -> ChoiceChips(PixelArt.STYLES.map { it.first to it.second }, PixelArt.style(s.settings["style"])) { set("style", it) }
        Block.VOICE_CHANGE -> ChoiceChips(TextTidy.VOICES.map { it.first to it.second },
            TextTidy.VOICES.firstOrNull { it.first == s.settings["voice"] }?.first ?: "chipmunk") { set("voice", it) }
        Block.POST_TO -> {
            val current = com.handytools.app.tools.postit.PostIt.platform(s.settings["platform"] ?: "")?.id ?: "tiktok"
            ChoiceChips(com.handytools.app.tools.postit.PostIt.platforms.map { it.id to it.name }, current) { set("platform", it) }
            com.handytools.app.tools.postit.PostIt.platform(current)?.let { p ->
                Text(com.handytools.app.I18n.t("Made for") + " " + p.name + ": " + com.handytools.app.I18n.t(if (p.shape == com.handytools.app.tools.postit.PostIt.Shape.TALL) "tall 9:16" else "keeps its shape") +
                    (p.maxSeconds?.let { ", " + com.handytools.app.I18n.t("up to") + " " + com.handytools.app.tools.postit.PostIt.clock(it) } ?: "") + ". " + com.handytools.app.I18n.t("Then it opens the app with the video ready."),
                    style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            }
        }
        Block.VIDEO_CELEBRATE -> CelebrateStepSettings(s.settings["theme"] ?: "", s.settings["text"] ?: "", { set("theme", it) }) { set("text", it) }
        Block.VIDEO_LOOP -> Row {
            listOf("boomerang" to "Forwards and back", "reverse" to "Backwards").forEach { (id, label) ->
                TextButton({ set("style", id) }) { Text((if ((if (s.settings["style"] == "reverse") "reverse" else "boomerang") == id) "● " else "") + com.handytools.app.I18n.t(label)) }
            }
        }
        Block.CONVERT -> Row {
            listOf("JPG", "PNG").forEach { f -> TextButton({ set("format", f) }) { Text(if ((s.settings["format"] ?: "JPG") == f) "● $f" else f) } }
        }
        else -> {}
    }
}

sealed class Preview {
    class Words(val t: String) : Preview()
    class Pic(val b: Bitmap) : Preview()
    class Doc(val d: String) : Preview()
    class Bad(val w: String) : Preview()
    companion object {
        fun of(p: Payload): Preview = when (p) {
            is Payload.Words -> Words(p.text)
            is Payload.Pic -> Pic(p.bmp)
            is Payload.Clip -> Doc("Video")
            is Payload.Doc ->
                if (p.ext in listOf("csv", "vcf", "ics")) Words(String(p.bytes))
                else BitmapFactory.decodeByteArray(p.bytes, 0, p.bytes.size)?.takeIf { p.kind == Kind.PHOTO_FILE }?.let { Pic(it) }
                    ?: Doc("${p.ext.uppercase()} file · ${(p.bytes.size + 999) / 1000} KB")
        }
    }
}

@Composable
private fun PreviewStrip(p: Preview?) {
    Column(Modifier.fillMaxWidth()) {
        when (p) {
            null -> Text(com.handytools.app.I18n.t("Trying it on a sample…"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            is Preview.Words -> Text(p.t.lines().take(6).joinToString("\n"), style = MaterialTheme.typography.bodySmall)
            is Preview.Pic -> Image(p.b.asImageBitmap(), null, Modifier.heightIn(max = 120.dp))
            is Preview.Doc -> Text(p.d, style = MaterialTheme.typography.bodySmall)
            is Preview.Bad -> Text(p.w, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

private const val SAMPLE_TEXT = "Team sync Friday at 3pm in Room 4. Please send the budget to Ana by Thursday. Call the vendor about the invoice. Review the launch checklist before noon. Priya Rao, Design Lead, priya@studio.example, 555 010 2030."

private fun samplePhoto(): Bitmap = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888).also { b ->
    val c = Canvas(b)
    c.drawColor(AColor.rgb(90, 140, 215))
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.rgb(217, 166, 128) }
    c.drawCircle(600f, 640f, 220f, p)
    p.color = AColor.rgb(50, 64, 102); c.drawRect(300f, 900f, 900f, 1600f, p)
}

private fun sampleReceipt(): Bitmap = Bitmap.createBitmap(900, 1100, Bitmap.Config.ARGB_8888).also { b ->
    val c = Canvas(b); c.drawColor(AColor.WHITE)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.BLACK; textSize = 48f }
    listOf("CORNER CAFE" to "", "Latte" to "4.50", "Croissant" to "3.25", "Sandwich" to "5.97", "Subtotal" to "13.72", "Tax" to "1.10", "Total" to "14.82").forEachIndexed { i, (l, r) ->
        val y = 120f + i * 90f
        c.drawText(l, 60f, y, p); if (r.isNotEmpty()) c.drawText(r, 640f, y, p)
    }
}

/** Give it a photo or some text, see the result, share it. */
@Composable
internal fun ChainRunScreen(chain: Chain, initial: Uri? = null, initialKind: Kind = Kind.IMAGE, initialText: String? = null, initialMany: List<Uri> = emptyList(), onDone: () -> Unit) {
    val ctx = LocalContext.current
    // The run belongs to the app, so leaving this page or Tenzy doesn't stop it.
    val run = remember(chain.id) { RunSession.of(ctx, chain) }
    val scope = run.scope
    val here = LocalContext.current.findHost()
    androidx.compose.runtime.DisposableEffect(run) { onDispose { if (here?.isChangingConfigurations != true) run.closed() } }
    var text by remember { mutableStateOf("") }
    var busy by run::busy
    var message by run::message
    var result by run::result
    // The photo a fun result was made from, so other looks can be tried on it with one tap.
    var source by run::source
    var look by run::look
    var restyling by remember { mutableStateOf(false) }
    // A collage's or a photos GIF's photos, so its result can switch looks without picking them again.
    var joined by run::joined
    // The last single run's input and tool, so "Try another look" can run it again with one choice changed.
    var runInput by run::runInput
    var runTool by run::runTool
    var picks by run::picks
    var remaking by remember { mutableStateOf(false) }
    var remakeStart by remember { mutableStateOf(0L) }
    var batch by run::batch
    var progress by run::progress
    // When the current run began, for the running clock under it.
    val busySince by run::busySince
    // What each result of a many-at-once run is called in the list: a photo, or a file.
    var noun by run::noun
    val premium = com.handytools.app.ToolsOpen.watch()
    val openPaywall = com.handytools.app.ui.LocalOpenPaywall.current
    // A meme's words can be typed fresh for each run.
    val memeStep = remember(chain) { chain.steps.firstOrNull { it.block == Block.MEME } }
    var memeTop by remember { mutableStateOf(memeStep?.settings?.get("top").orEmpty()) }
    var memeBottom by remember { mutableStateOf(memeStep?.settings?.get("bottom").orEmpty()) }
    /** The run waiting for the first-time sheet choice. */
    var sheetFirst by remember { mutableStateOf<(() -> Unit)?>(null) }
    /** The tool as it runs this time: a meme step takes the words typed on this screen. */
    fun live(): Chain = if (memeStep == null) chain else chain.copy(steps = chain.steps.map { s ->
        if (s.block == Block.MEME) s.copy(settings = s.settings + mapOf("top" to memeTop, "bottom" to memeBottom)) else s })

    /** So the result is still there after this screen is closed. */
    fun keep(made: Payload) { scope.launch(Dispatchers.IO) { RunHistory.add(ctx, chain.name, chain.outName("").trimEnd('.'), made) } }

    fun go(input: Payload, from: ChainRunner.Checkpoint? = null) {
        // The first receipt into a sheet: pick one or make Expenses.xlsx, then the run goes on by itself.
        if (chain.steps.any { it.block == Block.ADD_TO_LIST && (it.settings["list"] ?: TextTidy.DEFAULT_LIST) == TextTidy.DEFAULT_LIST } && chain.steps.any { it.block == Block.EXPENSE_ROW } &&
            com.handytools.app.tools.receipts.ExpenseSheet.chosen(ctx) == null && sheetFirst == null && !com.handytools.app.tools.receipts.ExpenseSheet.underTest) { sheetFirst = { go(input, from) }; return }
        busy = true; result = null; message = null; batch = emptyList(); joined = emptyList(); run.lines = emptyList(); run.point = from
        runInput = input; runTool = live(); picks = emptyMap()
        source = (input as? Payload.Pic)?.bmp
        look = live().steps.lastOrNull()?.let { if (it.block == Block.ART_FILTER) PixelArt.style(it.settings["style"]) else it.settings["style"] ?: it.settings["emoji"] } ?: "classic"
        val tool = live()
        run.work {
            val rough = Cutout.Roughly()
            val r = withContext(rough) { ChainRunner.report(tool, input, from) { run.point = it } }
            // The step-by-step story, when there's more than one step to tell of or something was left out.
            run.lines = if (tool.steps.size > 1 || r.lines.any { it.mark is ChainRunner.Mark.NotNeeded }) r.lines else emptyList()
            run.point = r.checkpoint
            val made = r.result?.takeIf { r.completed }
            if (made != null) { result = made; keep(made); message = r.caution ?: noSmaller(ctx, tool, input, made) } else message = r.why ?: "Stopped."
            busy = false
            if (!rough.yes) return@work
            // Shown at once, made without Google's cut-out: when that is here, the same steps again and the better one in its place.
            if (made != null) message = listOfNotNull(r.caution, com.handytools.app.I18n.t(Cutout.ROUGH)).joinToString(" ")
            val shown = result; run.coming = true
            val came = try { Cutout.wait(ctx) } finally { run.coming = false }
            fun same() = !busy && runInput === input && result === shown && picks.isEmpty()
            if (!came || !same()) return@work
            val b = withContext(Cutout.Roughly()) { ChainRunner.report(tool, input, null) }
            val better = b.result?.takeIf { b.completed } ?: return@work
            if (same()) { result = better; keep(better); message = b.caution; if (run.lines.isNotEmpty() || made == null) run.lines = if (tool.steps.size > 1) b.lines else emptyList() }
        }
    }
    // Opened from "Share to Tenzy": the shared photo runs straight away, no picking needed.
    // The same for anything handed over before the tool was chosen: a video, a recording, a PDF, or text.
    LaunchedEffect(initial, initialText) {
        val given: Any = initialText ?: initial ?: return@LaunchedEffect
        if (!run.handOver(given)) return@LaunchedEffect
        if (initialText != null) { text = initialText; go(Payload.Words(initialText)) }
        else if (initial != null) when (initialKind) {
            Kind.VIDEO -> go(Payload.Clip(initial))
            Kind.AUDIO, Kind.PDF -> {
                val bytes = withContext(Dispatchers.IO) { BuilderInputs.bytes(ctx, initial) }
                if (bytes == null) message = "That file couldn't be opened. Try another."
                else go(Payload.Doc(bytes, if (initialKind == Kind.PDF) "pdf" else BuilderInputs.audioExt(ctx, initial)))
            }
            else -> {
                val bmp = withContext(Dispatchers.IO) { com.handytools.app.SafeBitmap.decode(ctx, initial, 4096) }
                if (bmp != null) go(Payload.Pic(bmp, initial, MediaEngine.sizeOf(ctx, initial))) else message = "That photo couldn't be opened. Try another."
            }
        }
    }
    /** One result per photo. A photo that can't be processed never stops the others; it just gets its own note. */
    // The photos kept for switching looks, at most 1600 px on the long side so twenty of them stay light in memory.
    fun keepSmall(pics: List<android.graphics.Bitmap>) = pics.map { b ->
        val k = 1600f / maxOf(b.width, b.height)
        if (k >= 1f) b else android.graphics.Bitmap.createScaledBitmap(b, maxOf(1, (b.width * k).toInt()), maxOf(1, (b.height * k).toInt()), true)
    }
    suspend fun joinClips(made: List<BatchItem>, n: Int): Boolean {
        val clips = made.mapNotNull { it.file }.map { Uri.fromFile(it) }
        progress = com.handytools.app.I18n.t("Joining…"); RunProgress.begin()
        val one = try { VideoSteps.join(ctx, clips) { RunProgress.set(it) } } finally { RunProgress.end() }
        if (one == null) { message = com.handytools.app.tools.PhoneRoom.why(ctx, "These videos couldn't be joined on this phone."); return false }
        result = Payload.Clip(Uri.fromFile(one)); keep(Payload.Clip(Uri.fromFile(one)))
        batch = made.filter { it.note != null }
        if (clips.size < n) message = com.handytools.app.I18n.fmt("%d of %d couldn't be used and were left out.", n - clips.size, n)
        return true
    }
    // Locked PDFs are asked for their password, one after another, and what comes back is used in their place.
    val opened = remember { HashMap<Uri, Uri>() }
    var shut by remember { mutableStateOf<Triple<File, String, (Uri) -> Unit>?>(null) }
    suspend fun locked(u: Uri): File? = withContext(Dispatchers.IO) { com.handytools.app.tools.pdf.PdfCore.copy(ctx, u)?.let { f -> if (com.handytools.app.tools.pdf.PdfSecure.isLocked(ctx, f)) f else { f.delete(); null } } }
    var waiting by remember { mutableStateOf<List<Uri>>(emptyList()) }; var waitingKind by remember { mutableStateOf(Kind.IMAGE) }
    /** [quietly]: the same again with the finer cut-out, with the first results staying on the page until the new ones are there. */
    fun runBatch(uris: List<Uri>, kind: Kind = Kind.IMAGE, quietly: Boolean = false) {
        waiting = uris.drop(chain.most); waitingKind = kind
        val picked = uris.take(chain.most); run.lines = emptyList(); run.point = null; val leftOut = uris.size - picked.size
        if (!quietly) { busy = true; result = null; batch = emptyList(); joined = emptyList() }
        message = null; runInput = null; runTool = null; picks = emptyMap()
        val rough = Cutout.Roughly()
        run.work(after = {
            if (rough.yes && !quietly) {
                message = listOfNotNull(message, com.handytools.app.I18n.t(Cutout.ROUGH)).joinToString(" ")
                val one = result; val many = batch; run.coming = true
                val came = try { Cutout.wait(ctx) } finally { run.coming = false }
                if (came && !busy && result === one && batch === many && picks.isEmpty()) runBatch(uris, kind, quietly = true)
            }
        }) {
            val dir = File(ctx.cacheDir, "batch-${System.currentTimeMillis()}").also { it.mkdirs() }
            val out = ArrayList<BatchItem>()
            // For "one PDF for everything" each page keeps its picture and the pictures are joined at the end.
            val perPage = live().let { it.copy(steps = it.stepsPerPage) }
            val pages = ArrayList<android.graphics.Bitmap>()
            val sheets = ArrayList<JpegPdf.Page>()      // for one PDF each page is kept as a small JPEG, so a hundred fit
            fun hold(b: android.graphics.Bitmap) { if (chain.combine && !chain.onePage) sheets.add(JpegPdf.page(b)) else pages.add(b) }
            var joinable = chain.combine || chain.collage || chain.gif || chain.versus || chain.flipbook
            noun = if (kind == Kind.IMAGE) "Photo" else "File"
            val keptSmall = ArrayList<Payload>(); val pdfs = ArrayList<ByteArray>()
            if (kind == Kind.PDF) for (u in picked) if (u !in opened) locked(u)?.let { f ->
                busy = false; progress = ""; shut = Triple(f, ManyRun.name(ctx, u).removeSuffix(".pdf")) { free -> opened[u] = free; shut = null; runBatch(uris, kind, quietly) }; return@work }
            picked.forEachIndexed { i, one ->
                val uri = opened[one] ?: one
                progress = com.handytools.app.I18n.t("Working…") + " ${i + 1} " + com.handytools.app.I18n.t("of") + " ${picked.size}"
                val name = withContext(Dispatchers.IO) { ManyRun.name(ctx, one) }
                val given = ManyRun.open(ctx, uri, kind)
                if (given == null) { out.add(BatchItem(i + 1, note = "Couldn't open this one.", name = name)); if (!quietly) batch = out.toList(); return@forEachIndexed }
                when (val r = if (perPage.steps.isEmpty()) Outcome.Done(ManyRun.asFile(ctx, given)) else withContext(rough) { ChainRunner.run(perPage, given) }) {
                    is Outcome.Done -> {
                        ManyRun.small(r.value)?.let { keptSmall.add(it) }
                        if (kind != Kind.IMAGE) { joinable = false; (r.value as? Payload.Doc)?.takeIf { chain.combine && it.kind == Kind.PDF }?.let { pdfs.add(it.bytes) } }
                        else if (chain.combine || chain.collage || chain.gif || chain.versus || chain.flipbook) when (val v = r.value) {
                            is Payload.Pic -> withContext(Dispatchers.Default) { hold(v.bmp) }
                            is Payload.Doc -> BitmapFactory.decodeByteArray(v.bytes, 0, v.bytes.size)?.takeIf { v.kind == Kind.PHOTO_FILE }?.let { b -> withContext(Dispatchers.Default) { hold(b) } } ?: run { joinable = false }
                            else -> joinable = false
                        }
                        val had = weight(ctx, given); val got = weight(ctx, r.value)
                        out.add(BatchItem.of(i + 1, r.value, dir, name, r.doubt ?: if (had > 0 && got > 0 && perPage.steps.isNotEmpty() && perPage.steps.all { it.block in SHRINKS }) shrunk(had, got, perPage.steps[0]) else r.damaged))
                    }
                    is Outcome.Stopped -> out.add(BatchItem(i + 1, note = r.why, name = name))
                }
                if (!quietly) batch = out.toList()       // what's done shows while the rest go on, and stays if it's stopped
            }
            if (leftOut > 0) message = com.handytools.app.I18n.fmt("%d at a time. %d more to go.", chain.most, leftOut)
            if (chain.versus) {
                // Before and after: the first and the last result side by side.
                if (joinable && pages.size >= 2) {
                    val one = withContext(Dispatchers.Default) { FunSteps.beforeAfter(pages.first(), pages.last()) }
                    result = Payload.Pic(one); keep(Payload.Pic(one))
                    joined = withContext(Dispatchers.Default) { keepSmall(listOf(pages.first(), pages.last())) }; look = "side"
                } else message = "Before and after needs two photos: pick the before and the after together."
                busy = false; progress = ""
                return@work
            }
            if (chain.flipbook) {
                // A flipbook plays the photos as a page-turning riffle video: the Animate tool's engine and page curl, shaped to the photos.
                if (joinable && pages.size >= 2) {
                    val small = withContext(Dispatchers.Default) { keepSmall(pages) }
                    progress = "Turning the pages…"
                    RunProgress.begin()
                    val made = try {
                        withContext(Dispatchers.Default) {
                            com.handytools.app.tools.animate.AnimateRender.render(small, com.handytools.app.tools.animate.AnimatePlan.settingsFor(small.map { it.width to it.height },
                                com.handytools.app.tools.animate.AnimatePlan.Style.FLIPBOOK), File(ctx.cacheDir, "animate")) { p -> RunProgress.set(p) }
                        }
                    } finally { RunProgress.end() }
                    if (made != null) { result = Payload.Clip(Uri.fromFile(made)); keep(Payload.Clip(Uri.fromFile(made))); joined = small; look = "flipbook" }
                    else message = "The flipbook couldn't be made on this phone. Try fewer photos."
                } else message = "A flipbook needs at least two photos."
                busy = false; progress = ""
                return@work
            }
            if (chain.gif && joinable && pages.isNotEmpty()) {
                // One GIF for everything: the results played one after another.
                val skipped = out.count { it.note != null }
                val one = withContext(Dispatchers.Default) { FunSteps.photosGif(pages) }
                if (one != null) {
                    result = Payload.Doc(one, "gif"); keep(Payload.Doc(one, "gif")); joined = withContext(Dispatchers.Default) { keepSmall(pages) }; look = "normal"; batch = out.filter { it.note != null }
                    if (skipped > 0) message = com.handytools.app.I18n.f("%@ of %@ couldn't be used and were left out.", skipped, picked.size)
                    busy = false; progress = ""
                    return@work
                }
            }
            if (chain.collage && joinable && pages.isNotEmpty()) {
                // One picture for everything: the results laid out as a collage.
                val skipped = out.count { it.note != null }
                val one = withContext(Dispatchers.Default) { ChainRunner.collage(pages) }
                if (one != null) {
                    result = Payload.Pic(one); joined = withContext(Dispatchers.Default) { keepSmall(pages) }; look = "grid"; batch = out.filter { it.note != null }
                    if (skipped > 0) message = com.handytools.app.I18n.f("%@ of %@ couldn't be used and were left out.", skipped, picked.size)
                    busy = false; progress = ""
                    return@work
                }
            }
            // The steps after "make one PDF" (shrink it, lock it) are done to the one file. When one can't be, its reason is given, not the unfinished file.
            suspend fun finished(pdf: Payload): Payload? = if (chain.stepsAfterJoin.isEmpty()) pdf else when (val r = ChainRunner.run(live().let { it.copy(steps = it.stepsAfterJoin, combine = false) }, pdf)) {
                is Outcome.Done -> r.value
                is Outcome.Stopped -> { message = r.why; null }
            }
            if (chain.combine && joinable && (pages.isNotEmpty() || sheets.isNotEmpty())) {
                val skipped = out.count { it.note != null }
                val pdfSize = chain.steps.firstOrNull { it.block == Block.PHOTO_PDF }?.settings?.get("pagesize") ?: "auto"
                progress = com.handytools.app.I18n.t("Working…")
                finished(Payload.Doc(withContext(Dispatchers.Default) { if (sheets.isNotEmpty()) JpegPdf.make(sheets, pdfSize) else ChainRunner.onePdf(pages, chain.onePage, pdfSize) }, "pdf"))?.let { result = it; keep(it) }
                batch = out.filter { it.note != null }          // the one PDF is the result; its photos aren't listed again under it
                if (skipped > 0 && result != null) message = com.handytools.app.I18n.f("%@ of %@ couldn't be used and were left out.", skipped, picked.size)
                busy = false; progress = ""
                return@work
            }
            val good = out.count { it.note == null }
            if (kind == Kind.VIDEO && chain.combine && good > 1) { joinClips(out, picked.size); busy = false; progress = ""; return@work }
            val one = if (kind == Kind.PDF && chain.combine && pdfs.size == good && good > 1) withContext(Dispatchers.IO) { BuilderInputs.joinPdfs(ctx, pdfs) }?.let { finished(Payload.Doc(it, "pdf")) ?: run { batch = emptyList(); busy = false; progress = ""; return@work } }
                else if (keptSmall.size == good) withContext(Dispatchers.Default) { ManyRun.together(chain, keptSmall) } else null
            if (one != null) {
                // One result for everything. The list stays only when something couldn't be used, to say which.
                result = one; keep(one); batch = if (good < picked.size) out.filter { it.note != null } else emptyList()
                if (good < picked.size) message = com.handytools.app.I18n.fmt("%d of %d couldn't be used and were left out.", picked.size - good, picked.size)
                busy = false; progress = ""
                return@work
            }
            batch = out; busy = false; progress = ""
            withContext(Dispatchers.IO) { RunHistory.add(ctx, chain.name, out.filter { it.note == null }.mapNotNull { it.file }, out.filter { it.note == null }.mapNotNull { it.text }.joinToString("\n\n").ifEmpty { null }) }
        }
    }
    /** One goes step by step, with its story; several go one after another. */
    fun take(uris: List<Uri>, kind: Kind) {
        if (uris.isEmpty()) return
        // One photo can't be a collage, a flipbook or a before and after: ask for the rest instead of handing it back with bars.
        if (chain.onlyJoins && uris.size == 1) { message = "This needs two videos or more. Pick them together."; return }
        if (uris.size == 1 && kind == Kind.IMAGE && (chain.collage || chain.gif || chain.versus || chain.flipbook)) {
            message = if (chain.versus) "Pick two photos: the before, then the after." else "This needs two photos or more. Pick them together."; return
        }
        val one = uris.size == 1 && !(kind == Kind.IMAGE && (chain.combine || chain.collage || chain.gif || chain.versus || chain.flipbook))
        if (!one) { runBatch(uris, kind); return }
        busy = true; message = null
        scope.launch {
            if (kind == Kind.PDF) locked(uris[0])?.let { f -> busy = false; shut = Triple(f, ManyRun.name(ctx, uris[0]).removeSuffix(".pdf")) { free -> shut = null; take(listOf(free), kind) }; return@launch }
            val p = ManyRun.open(ctx, uris[0], kind)
            if (p != null) go(p) else { busy = false; message = if (kind == Kind.IMAGE) "That photo couldn't be opened. Try another." else "That file couldn't be opened. Try another." }
        }
    }
    LaunchedEffect(initialMany) { if (initialMany.isNotEmpty() && run.handOver(initialMany)) take(initialMany, initialKind) }
    // Google's document scanner: finds the page edges, straightens it, takes several pages. It can be missing or stale
    // on some phones and can throw as well as fail, so every path falls back to choosing photos.
    val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val uris = com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult.fromActivityResultIntent(res.data)?.pages?.map { it.imageUri } ?: emptyList()
        if (uris.isNotEmpty()) runBatch(uris)
    }
    val picker = com.handytools.app.tools.rememberManyPhotos(chain.most, NOTHING_WAITING) { take(it, Kind.IMAGE) }

    // More ways in: what you say, one contact, a PDF (its words for a text tool, its pages for a photo tool).
    // Listened to on this phone only (never the voice-typing app, which may send the sound away).
    var beforeSpeech by remember { mutableStateOf("") }
    val dictation = remember { com.handytools.app.ui.AskDictation(ctx) { said -> text = TextTidy.joined(beforeSpeech, said) } }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { dictation.stop() } }
    val speak = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { message = null; beforeSpeech = text; dictation.start() } else message = com.handytools.app.I18n.t("Tenzy needs the microphone to hear you. Allow it in Settings, or type instead.")
    }
    val contact = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val picked = res.data?.data?.let { BuilderInputs.contact(ctx, it) }.orEmpty()
        if (picked.isNotBlank()) text = TextTidy.joined(text, picked)
    }
    // PDFs: their words for a text tool, their pages for a photo tool.
    val pdf = com.handytools.app.tools.rememberManyFiles(NOTHING_WAITING) { uris ->
        busy = true; message = null
        scope.launch {
            if (chain.start == Kind.TEXT) {
                val words = withContext(Dispatchers.IO) { uris.map { BuilderInputs.words(ctx, it) { d, n -> progress = com.handytools.app.I18n.f("Reading page %@ of %@…", d, n) } } }
                busy = false; progress = ""
                if (words.any { it.isNullOrBlank() }) message = "No words found in that PDF."
                words.forEach { w -> if (!w.isNullOrBlank()) text = TextTidy.joined(text, w) }
            } else {
                val pages = withContext(Dispatchers.IO) { java.io.File(ctx.cacheDir, "pdf-in").deleteRecursively(); uris.flatMap { BuilderInputs.pdfPages(ctx, it) } }
                busy = false
                if (pages.isEmpty()) message = "That PDF couldn't be opened. Try another." else runBatch(pages)
            }
        }
    }
    val videoPicker = com.handytools.app.tools.rememberManyPhotos(chain.most, NOTHING_WAITING) { take(it, Kind.VIDEO) }
    val audioPicker = com.handytools.app.tools.rememberManyFiles(NOTHING_WAITING) { take(it, Kind.AUDIO) }
    val pdfFiles = com.handytools.app.tools.rememberManyFiles(NOTHING_WAITING) { take(it, Kind.PDF) }
    val locationAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.none { it }) { message = "Tenzy needs the location permission to add where you are. Allow it in Settings, or type the place in."; return@rememberLauncherForActivityResult }
        busy = true; message = null
        scope.launch {
            val here = BuilderInputs.whereAmI(ctx)
            busy = false
            if (here == null) message = "Tenzy couldn't find where you are. Check that Location is switched on, or type the place in." else text = TextTidy.joined(text, here)
        }
    }

    fun scan() {
        val noScanner = { message = "The camera scanner isn't available on this phone, so choose photos instead."; picker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        val activity = com.handytools.app.tools.power.DocEngine.findActivity(ctx) ?: return noScanner()
        try {
            val options = com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true).setPageLimit(chain.most)
                .setResultFormats(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .setScannerMode(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.SCANNER_MODE_FULL).build()
            com.google.mlkit.vision.documentscanner.GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
                .addOnSuccessListener { sender ->
                    try { scanLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(sender).build()) } catch (_: Throwable) { noScanner() }
                }
                .addOnFailureListener { noScanner() }
        } catch (_: Throwable) { noScanner() }
    }
    // A free user can't run a tool that uses a Pro step; they see the lock card instead of the inputs.
    if (!premium && chain.needsPro) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
            ToolHeader(chain.name, "A Pro tool")
            val pro = chain.proSteps.joinToString(", ") { it.title }
            Text(com.handytools.app.I18n.f("This tool uses Pro steps: %@. Go Pro to run it, with every other Pro step, all the built-in tools and no daily limits.", pro),
                style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
            HPrimaryButton("Go Pro") { openPaywall?.invoke() }
            HSecondaryButton("Back") { onDone() }
        }
        return
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        ToolHeader(chain.name, chain.line)
        ExtraSteps.unavailable(ctx, chain)?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        if (memeStep != null) {
            OutlinedTextField(memeTop, { memeTop = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(com.handytools.app.I18n.t("Top line")) })
            OutlinedTextField(memeBottom, { memeBottom = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(com.handytools.app.I18n.t("Bottom line")) })
        }
        val ways: @Composable () -> Unit = {
        if (initialMany.isNotEmpty()) {
            // They came with the tool: a small picture of each instead of the ways to pick.
            com.handytools.app.tools.power.ThumbRow(initialMany)
        } else if (chain.start == Kind.AUDIO) {
            HPrimaryButton("Choose recordings", enabled = !busy) { audioPicker.launch(arrayOf("audio/*")) }
            Text(com.handytools.app.I18n.t("Pick one recording or several. They never leave this phone."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        } else if (chain.start == Kind.PDF) {
            HPrimaryButton("Choose PDFs", enabled = !busy) { pdfFiles.launch(arrayOf("application/pdf")) }
            Text(if (chain.combine) com.handytools.app.I18n.t("Pick the PDFs to join. They go into one PDF in the order the phone lists them.") else com.handytools.app.I18n.t("Pick one, or several at once. Each one gets the same steps."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        } else if (chain.start == Kind.TEXT) {
            com.handytools.app.ui.ChipRow {
                TextButton({
                    message = null
                    scope.launch {
                        when (val c = com.handytools.app.tools.Pasted.words(ctx)) {
                            null -> message = com.handytools.app.I18n.t(com.handytools.app.tools.Pasted.EMPTY)
                            "" -> message = com.handytools.app.I18n.t(com.handytools.app.tools.Pasted.NO_WORDS)
                            else -> text = TextTidy.joined(text, c)
                        }
                    }
                }, Modifier.testTag("run-paste")) { Text(com.handytools.app.I18n.t("Paste")) }
                if (dictation.available || dictation.running) TextButton({ if (dictation.running) dictation.stop() else speak.launch(android.Manifest.permission.RECORD_AUDIO) }) {
                    Text(com.handytools.app.I18n.t(if (dictation.running) "Stop" else "Speak"))
                }
                TextButton({
                    try { contact.launch(android.content.Intent(android.content.Intent.ACTION_PICK, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) }
                    catch (_: Throwable) { message = "This phone has no contacts app to pick from." }
                }) { Text(com.handytools.app.I18n.t("Contact")) }
                TextButton({ pdf.launch(arrayOf("application/pdf")) }) { Text(com.handytools.app.I18n.t("PDF")) }
                TextButton({ locationAsk.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)) }) { Text(com.handytools.app.I18n.t("Location")) }
            }
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 300.dp), label = { Text(com.handytools.app.I18n.t("Your text")) })
            HPrimaryButton("Run", enabled = text.isNotBlank() && !busy) { dictation.stop(); go(Payload.Words(text)) }
        } else if (chain.start == Kind.VIDEO) {
            HPrimaryButton("Choose videos", enabled = !busy) { videoPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
            Text(com.handytools.app.I18n.t("Long videos take a little while. You can use other apps meanwhile."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        } else {
            HPrimaryButton("Choose photos", enabled = !busy) { picker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            HSecondaryButton("Scan a document") { scan() }
            HSecondaryButton("Choose a PDF") { pdf.launch(arrayOf("application/pdf")) }
            Text(if (chain.combine) com.handytools.app.I18n.t("Pick or scan as many pages as you need. They all go into one PDF.") else if (chain.collage) com.handytools.app.I18n.f("Pick up to %@ photos. They are laid out as one picture.", MAX_BATCH) else if (chain.gif) com.handytools.app.I18n.f("Pick up to %@ photos. They play one after another as a GIF.", MAX_BATCH) else if (chain.versus) com.handytools.app.I18n.t("Pick two photos: the before, then the after.") else if (chain.flipbook) com.handytools.app.I18n.t("Pick 2–20 photos. They flip like the pages of a book.") else com.handytools.app.I18n.f("Pick one, or up to %@ at once. Each one gets the same steps.", MAX_BATCH), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
        }
        shut?.let { (f, called, go) -> HCard(Modifier.fillMaxWidth().testTag("run-locked")) { Column(Modifier.padding(HandyTokens.Space16)) {
            com.handytools.app.tools.pdf.PdfPassword(f, called, "This PDF is locked with a password. Type it to go on; your own file stays as it is.", go) } } }
        // What was made comes first; the ways to start again go under it. Written text stays where it is, to be changed and run again.
        val made = !busy && chain.start != Kind.TEXT && (result != null || batch.isNotEmpty())
        if (!made) ways()
        if (busy) {
            RunProgressLine(progress.ifEmpty { "Working…" }, busySince)
            if (run.stoppable) HSecondaryButton("Stop", Modifier.testTag("run-stop")) { run.stop() }
        }
        sheetFirst?.let { next -> com.handytools.app.tools.receipts.SheetChooserDialog(onDismiss = { sheetFirst = null }) { f -> com.handytools.app.tools.receipts.ExpenseSheet.choose(ctx, f); sheetFirst = null; next() } }
        message?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
        // A receipt held back for a look (26 Dec): fixed and added right here, never a dead end.
        if (!busy) com.handytools.app.tools.receipts.ExpenseSheet.heldFor(message)?.let { h -> androidx.compose.runtime.key(message) { com.handytools.app.tools.receipts.ExpenseReviewCard(h) } }
        if (run.coming) com.handytools.app.tools.cutout.CutoutComingCard(rough = result != null || batch.isNotEmpty())
        if (!busy && run.lines.isNotEmpty()) {
            val at = run.point; val given = runInput
            RunStepLog(run.lines, if (at != null && given != null && result == null && runTool?.steps == live().steps) ({ go(given, at) }) else null)
        }
        when (val r = result) {
            is Payload.Words -> {
                // A long text scrolls in a box of its own, so what can be done with it stays in reach (24 Dec: 31 swipes to Run).
                Column(Modifier.fillMaxWidth().heightIn(max = 340.dp).verticalScroll(rememberScrollState())) { Text(r.text, style = MaterialTheme.typography.bodyMedium) }
                HSecondaryButton("Copy") {
                    com.handytools.app.tools.LongCopy.copy(ctx, com.handytools.app.I18n.t("Tenzy"), r.text)
                    if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(ctx, com.handytools.app.I18n.t("Copied"), android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            is Payload.Pic -> {
                Image(r.bmp.asImageBitmap(), null, Modifier.heightIn(max = 320.dp))
                // Fun photos: every other look one tap away on the same photo (the same as the iPhone's finish card).
                val last = live().steps.lastOrNull()
                // A still from a video: the other best moments, one tap away (the same as the iPhone's still card).
                (runInput as? Payload.Clip)?.uri?.let { clip -> if (last?.block == Block.VIDEO_STILL) com.handytools.app.tools.power.BestMomentsRow(clip) { result = Payload.Pic(it) } }
                val looks = when (last?.block) {
                    Block.EMOJI_MOSAIC -> TextTidy.MOSAIC_STYLES
                    Block.MEME -> TextTidy.MEME_STYLES
                    Block.ART_FILTER -> PixelArt.STYLES
                    Block.EMOJI_FACES -> TextTidy.FACE_EMOJIS.map { it to it }
                    else -> emptyList()
                }
                val from = source
                if (chain.versus && joined.size == 2) {
                    // Before and after: side by side, one above the other, or half and half.
                    Text(com.handytools.app.I18n.t("Try another layout"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                    ChoiceChips(TextTidy.REVEAL_STYLES, look) { id ->
                        if (restyling || id == look) return@ChoiceChips
                        restyling = true
                        scope.launch {
                            result = Payload.Pic(withContext(Dispatchers.Default) { FunSteps.beforeAfter(joined[0], joined[1], id) }); look = id
                            restyling = false
                        }
                    }
                } else if (chain.collage && joined.size > 1) {
                    // A collage: the same photos in another layout.
                    Text(com.handytools.app.I18n.t("Try another layout"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                    ChoiceChips(TextTidy.COLLAGE_LOOKS, look) { id ->
                        if (restyling || id == look) return@ChoiceChips
                        restyling = true
                        scope.launch {
                            val made = withContext(Dispatchers.Default) { ChainRunner.collage(joined, id) }
                            if (made != null) { result = Payload.Pic(made); look = id } else message = "That layout couldn't be made from these photos."
                            restyling = false
                        }
                    }
                } else if (looks.isNotEmpty() && from != null && chain.steps.size == 1) {
                    Text(if (last?.block == Block.EMOJI_FACES) com.handytools.app.I18n.t("Try another emoji") else com.handytools.app.I18n.t("Try another look"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                    ChoiceChips(looks, look) { id ->
                        if (restyling || id == look || last == null) return@ChoiceChips
                        restyling = true
                        scope.launch {
                            val key = if (last.block == Block.EMOJI_FACES) "emoji" else "style"
                            when (val o = ChainRunner.apply(last.copy(settings = last.settings + (key to id)), Payload.Pic(from))) {
                                is Outcome.Done -> { result = o.value; look = id }
                                is Outcome.Stopped -> message = "That look couldn't be made from this photo."
                            }
                            restyling = false
                        }
                    }
                    if (restyling) Text(com.handytools.app.I18n.t("Making that look…"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                }
                HPrimaryButton("Save or share") {
                    val f = File(ctx.cacheDir, chain.outName("jpg")).also { it.writeBytes(MediaEngine.jpeg(r.bmp, 92)) }
                    Share.file(ctx, f, "image/jpeg")
                }
            }
            is Payload.Clip -> if (chain.steps.lastOrNull()?.block == Block.POST_TO) {
                // Post it's own finish: made ready for the platform, then one tap into the app.
                PostReadyCard(r.uri, com.handytools.app.tools.postit.PostIt.platform(chain.steps.last().settings["platform"] ?: "") ?: com.handytools.app.tools.postit.PostIt.platforms[0])
            } else {
                val f = r.uri.path?.let { File(it) }
                // Watch it before it leaves the app.
                f?.takeIf { it.exists() }?.let { file -> androidx.compose.runtime.key(file.path) { com.handytools.app.tools.studio.ResultPlayer(file, "builder-video") } }
                if (chain.flipbook && joined.size > 1) {
                    // The same photos in any other animation (the iPhone's flipbook finish): a kind first, then its looks.
                    Text(com.handytools.app.I18n.t("Try another animation"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                    var group by remember { mutableStateOf<com.handytools.app.tools.animate.AnimatePlan.Group?>(null) }
                    ChoiceChips(com.handytools.app.tools.animate.AnimatePlan.Group.values().map { it.name to it.title }, group?.name ?: "") { id ->
                        group = com.handytools.app.tools.animate.AnimatePlan.Group.values().firstOrNull { it.name == id }
                    }
                    group?.let { g ->
                        ChoiceChips(com.handytools.app.tools.animate.AnimatePlan.Style.values().filter { it.group == g }.map { it.id to it.title }, look) { id ->
                            if (restyling || id == look) return@ChoiceChips
                            val st = com.handytools.app.tools.animate.AnimatePlan.Style.of(id) ?: return@ChoiceChips
                            restyling = true
                            scope.launch {
                                RunProgress.begin()
                                val made = try {
                                    withContext(Dispatchers.Default) {
                                        com.handytools.app.tools.animate.AnimateRender.render(joined, com.handytools.app.tools.animate.AnimatePlan.settingsFor(joined.map { it.width to it.height }, st),
                                            File(ctx.cacheDir, "animate")) { p -> RunProgress.set(p) }
                                    }
                                } finally { RunProgress.end() }
                                if (made != null) { result = Payload.Clip(Uri.fromFile(made)); look = id } else message = "That animation couldn't be made from these photos."
                                restyling = false
                            }
                        }
                    }
                    if (restyling) RunProgressLine("Making that look…", System.currentTimeMillis())
                }
                Text(com.handytools.app.I18n.t("Your video is ready") + (f?.takeIf { it.exists() }?.let { " · ${MediaEngine.human(it.length())}" } ?: ""), style = MaterialTheme.typography.titleSmall)
                HPrimaryButton("Save or share") { if (f != null && f.exists()) Share.file(ctx, f, "video/mp4") else message = "The video couldn't be found to share. Run the tool again." }
            }
            is Payload.Doc -> {
                if (r.ext.equals("gif", ignoreCase = true)) GifView(r.bytes, Modifier.fillMaxWidth().heightIn(max = 320.dp))
                if (r.ext.equals("gif", ignoreCase = true) && chain.gif && joined.size > 1) {
                    // Photos played as a GIF: slow, fast, back and forth or fading, one tap away on the same photos.
                    Text(com.handytools.app.I18n.t("Try another look"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                    ChoiceChips(TextTidy.GIF_LOOKS, look) { id ->
                        if (restyling || id == look) return@ChoiceChips
                        restyling = true
                        scope.launch {
                            val made = withContext(Dispatchers.Default) { FunSteps.photosGif(joined, look = id) }
                            if (made != null) { result = Payload.Doc(made, "gif"); look = id } else message = "That look couldn't be made from these photos."
                            restyling = false
                        }
                    }
                    if (restyling) Text(com.handytools.app.I18n.t("Making that look…"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                }
                // Above the preview: a PDF's pages are tall, and the button was under all of them.
                if (r.ext != "vcf") Text("${MediaEngine.human(r.bytes.size.toLong())} · ${r.ext.uppercase()}", style = MaterialTheme.typography.bodySmall)
                HPrimaryButton("Save or share") {
                    val f = File(ctx.cacheDir, chain.outName(r.ext)).also { it.writeBytes(r.bytes) }
                    Share.file(ctx, f, mimeFor(r.ext))
                }
                if (!r.ext.equals("gif", ignoreCase = true)) {
                    // The PDF, sound, sheet or picture itself, not just its size.
                    var peek by remember(r) { mutableStateOf<File?>(null) }
                    LaunchedEffect(r) { peek = withContext(Dispatchers.IO) { runCatching { File(ctx.cacheDir, chain.outName(r.ext)).also { it.writeBytes(r.bytes) } }.getOrNull() } }
                    if (r.ext == "vcf") ContactCard(String(r.bytes)) else peek?.let { f -> Column(Modifier.testTag("run-preview")) { com.handytools.app.tools.power.FilePreview(com.handytools.app.tools.Share.address(ctx, f)) } }
                }
            }
            null -> {}
        }
        // Other looks for this result, one tap each (QR style, GIF speed, summary length, backdrop…), as the iPhone.
        val rIn = runInput; val rTool = runTool
        if (result != null && !busy && rIn != null && rTool != null) {
            for (g in TextTidy.resultLooks(rTool.steps.map { it.block })) {
                val gid = "${g.step}.${g.key}"
                val now = picks[gid] ?: rTool.steps[g.step].settings[g.key]?.takeIf { it.isNotEmpty() } ?: g.fallback
                Text(g.title, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                ChoiceChips(g.options, now) { id ->
                    if (remaking || id == now) return@ChoiceChips
                    remaking = true; remakeStart = System.currentTimeMillis()
                    scope.launch {
                        val next = rTool.copy(steps = rTool.steps.mapIndexed { i, st ->
                            var set = st.settings
                            for (o in TextTidy.resultLooks(rTool.steps.map { it.block })) if (o.step == i) picks["${o.step}.${o.key}"]?.let { set = set + (o.key to it) }
                            if (i == g.step) set = set + (g.key to id)
                            st.copy(settings = set)
                        })
                        when (val o = ChainRunner.run(next, rIn)) {
                            is Outcome.Done -> { result = o.value; picks = picks + (gid to id) }
                            is Outcome.Stopped -> message = "That one couldn't be made from this. The result above is unchanged."
                        }
                        remaking = false
                    }
                }
            }
            if (remaking) {
                var secs by remember { mutableStateOf(0L) }
                LaunchedEffect(remakeStart) { while (true) { secs = (System.currentTimeMillis() - remakeStart) / 1000; kotlinx.coroutines.delay(1000) } }
                Text(com.handytools.app.I18n.f("Making it… %@ s", secs), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            }
        }
        // The tool's own ending: open email, messages or WhatsApp already filled in. If that app isn't on this phone,
        // fall back to the share menu so the result always has somewhere to go.
        val fin = chain.finish
        val okItems = batch.filter { it.note == null }
        if (fin != null && fin.kind != "share" && (result != null || okItems.isNotEmpty())) {
            HPrimaryButton(fin.label) {
                if (fin.kind == "open") {
                    // "Open it": follow the link the tool made (a WhatsApp chat, a cleaned link). No link: say so; the result stays on screen.
                    val t = (result as? Payload.Words)?.text ?: ""
                    val found = TextTidy.details(t).links.firstOrNull() ?: t.trim()
                    val url = if (found.startsWith("http", ignoreCase = true)) found else "https://$found"
                    val opened = found.isNotEmpty() && !found.contains(' ') && runCatching {
                        ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.isSuccess
                    if (!opened) message = "There was no link to open. The result is shown above to copy."
                    return@HPrimaryButton
                }
                val files = ArrayList<File>(); var text: String? = null
                when (val r = result) {
                    is Payload.Words -> text = r.text
                    is Payload.Pic -> files.add(File(ctx.cacheDir, chain.outName("jpg")).also { it.writeBytes(MediaEngine.jpeg(r.bmp, 92)) })
                    is Payload.Doc -> files.add(File(ctx.cacheDir, chain.outName(r.ext)).also { it.writeBytes(r.bytes) })
                    is Payload.Clip -> r.uri.path?.let { File(it) }?.takeIf { it.exists() }?.let { files.add(it) }
                    null -> { files.addAll(okItems.mapNotNull { it.file }); text = okItems.mapNotNull { it.text }.joinToString("\n\n").ifEmpty { null } }
                }
                val mime = files.map { it.extension }.distinct().singleOrNull()?.let { mimeFor(it) } ?: "*/*"
                if (!Share.sendTo(ctx, fin.kind, fin.recipients, chain.name, text, files, mime)) {
                    message = com.handytools.app.I18n.f("%@ isn't available on this phone, so here is the share menu instead.", Finish.title(fin.kind))
                    if (files.isNotEmpty()) Share.files(ctx, files, mime) else if (text != null) Share.text(ctx, text)
                }
            }
        }
        if (batch.isNotEmpty()) {
            val ok = batch.filter { it.note == null }
            if (!busy) Text(if (ok.isEmpty() && result != null) com.handytools.app.I18n.t("Left out") else "${ok.size} ${com.handytools.app.I18n.t("of")} ${batch.size} ${com.handytools.app.I18n.t("done")}", Modifier.testTag("batch-done"), style = MaterialTheme.typography.titleMedium)
            batch.forEach { b -> BatchCard(b, b.name.ifBlank { "$noun ${b.n}" }) }
            // More than one go's worth were picked: the rest are one tap away, never dropped.
            if (!busy && waiting.isNotEmpty()) HPrimaryButton(com.handytools.app.I18n.fmt("Do the other %d", waiting.size), Modifier.testTag("batch-more")) { val more = waiting; runBatch(more, waitingKind) }
            val files = ok.mapNotNull { it.file }
            if (files.isNotEmpty() && !busy) {
                val mime = files.map { it.extension }.distinct().singleOrNull()?.let { mimeFor(it) } ?: "*/*"
                HPrimaryButton(com.handytools.app.I18n.f("Save or share all (%@)", files.size)) { com.handytools.app.tools.LookFirst.show(files, mime) }
            }
            val texts = ok.mapNotNull { b -> b.text?.let { "$noun ${b.n}\n$it" } }
            if (texts.isNotEmpty()) HSecondaryButton("Copy all text") {
                com.handytools.app.tools.LongCopy.copy(ctx, com.handytools.app.I18n.t("Tenzy"), texts.joinToString("\n\n"))
                if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(ctx, com.handytools.app.I18n.t("Copied"), android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        if (made) ways()
        HSecondaryButton("Done") { onDone() }
    }
}

/** A contact as a contact: who, where, and the ways to reach them, with one tap into the phone's Contacts. */
@Composable
private fun ContactCard(vcf: String) {
    val ctx = LocalContext.current
    fun of(k: String) = vcf.lines().firstOrNull { it.substringBefore(':').substringBefore(';').equals(k, true) }?.substringAfter(':')?.replace(";", " ")?.replace("\\,", ",")?.trim().orEmpty()
    val rows = listOf("Title" to of("TITLE"), "Company" to of("ORG"), "Phone" to of("TEL"), "Email" to of("EMAIL")).filter { it.second.isNotBlank() }
    HCard(Modifier.fillMaxWidth().testTag("contact-card")) {
        Column(Modifier.padding(HandyTokens.Space16), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            Text(of("FN").ifBlank { com.handytools.app.I18n.t("No name found") }, style = MaterialTheme.typography.titleLarge)
            rows.forEach { (k, v) -> Row { Text(com.handytools.app.I18n.t(k), Modifier.weight(0.3f), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary); Text(v, Modifier.weight(0.7f), style = MaterialTheme.typography.bodyMedium) } }
            HPrimaryButton("Add to contacts", Modifier.fillMaxWidth().testTag("contact-add")) {
                com.handytools.app.ui.Outside.open(ctx, android.content.Intent(android.content.Intent.ACTION_INSERT, android.provider.ContactsContract.Contacts.CONTENT_URI).apply {
                    putExtra(android.provider.ContactsContract.Intents.Insert.NAME, of("FN")); putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, of("TEL")); putExtra(android.provider.ContactsContract.Intents.Insert.EMAIL, of("EMAIL"))
                    putExtra(android.provider.ContactsContract.Intents.Insert.COMPANY, of("ORG")); putExtra(android.provider.ContactsContract.Intents.Insert.JOB_TITLE, of("TITLE")) })
            }
        }
    }
}

/** One of several results: its picture or its words, the file it came from, and what went wrong if it did. Tap it to see all of it. */
@Composable
private fun BatchCard(b: BatchItem, name: String) {
    val ctx = LocalContext.current; var open by remember(b) { mutableStateOf(false) }
    HCard(Modifier.fillMaxWidth().testTag("batch-${b.n}"), onClick = if (b.note == null) ({ open = !open }) else null) {
        Column(Modifier.padding(HandyTokens.Space12), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space4)) {
            Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            b.note?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            b.text?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = if (open) Int.MAX_VALUE else 4, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
            b.file?.let { f ->
                Text(b.summary, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                if (open) com.handytools.app.tools.power.FilePreview(Share.address(ctx, f))
            }
        }
    }
}

internal const val MAX_BATCH = 20
/** How many go in at once: things kept as files as they're made can be a hundred; a collage or a flipbook holds every picture at the same time. */
internal val Chain.most: Int get() = if (collage || gif || versus || flipbook || (combine && onePage)) MAX_BATCH else 100

internal fun mimeFor(ext: String): String = when (ext) {
    "jpg", "jpeg" -> "image/jpeg"; "png" -> "image/png"; "mp4" -> "video/mp4"; "m4a" -> "audio/mp4"; "wav" -> "audio/wav"; "mp3" -> "audio/mpeg"; "gif" -> "image/gif"; "vcf" -> "text/x-vcard"; "ics" -> "text/calendar"; "csv" -> "text/csv"; "xlsx" -> SheetStore.XLSX; "pdf" -> "application/pdf"; else -> "*/*"
}

/** One photo's outcome in a batch run. Results are written to a cache folder straight away so twenty full-size
 *  results never sit in memory together. */
internal class BatchItem(val n: Int, val file: File? = null, val text: String? = null, val summary: String = "", val note: String? = null, val name: String = "") {
    companion object {
        fun of(n: Int, p: Payload, dir: File, name: String = "", said: String? = null): BatchItem = made(n, p, dir).let { BatchItem(it.n, it.file, it.text, said?.takeIf { _ -> it.note == null } ?: it.summary, it.note, name) }
        private fun made(n: Int, p: Payload, dir: File): BatchItem = try {
            when (p) {
                is Payload.Words -> BatchItem(n, text = p.text, summary = "${p.text.length} characters")
                is Payload.Pic -> File(dir, "Tenzy-$n.jpg").also { it.writeBytes(MediaEngine.jpeg(p.bmp, 92)) }.let { BatchItem(n, file = it, summary = "${MediaEngine.human(it.length())} · JPG") }
                is Payload.Clip -> p.uri.takeIf { it.scheme == "file" }?.path?.let { File(it) }?.takeIf { it.exists() }?.let { BatchItem(n, file = it, summary = "${MediaEngine.human(it.length())} · ${it.extension.uppercase()}") } ?: BatchItem(n, note = "Couldn't save this result.")
                is Payload.Doc -> File(dir, "Tenzy-$n.${p.ext}").also { it.writeBytes(p.bytes) }.let { BatchItem(n, file = it, summary = "${MediaEngine.human(p.bytes.size.toLong())} · ${p.ext.uppercase()}") }
            }
        } catch (_: Exception) { BatchItem(n, note = "Couldn't save this result.") }
    }
}

private val SHRINKS = setOf(Block.SHRINK, Block.PDF_SHRINK, Block.VIDEO_SHRINK)
private fun weight(ctx: Context, p: Payload): Long = when (p) { is Payload.Pic -> p.size; is Payload.Doc -> p.bytes.size.toLong(); is Payload.Clip -> MediaEngine.sizeOf(ctx, p.uri); else -> 0L }
/** Said when a shrink had nothing to take away. */
private fun noSmaller(ctx: Context, tool: Chain, had: Payload, got: Payload): String? =
    if (tool.steps.lastOrNull()?.let { it.block in SHRINKS && weight(ctx, got) > asked(it) } == true) shrunk(weight(ctx, had), weight(ctx, got), tool.steps.last())
    else if (tool.steps.lastOrNull()?.block in SHRINKS && tool.steps.size == 1 && weight(ctx, had).let { it > 0 && weight(ctx, got) >= it }) com.handytools.app.tools.power.Smaller.ALREADY else null
/** The size a shrink step promises, in bytes. */
private fun asked(s: Step): Long = com.handytools.app.tools.Bytes.of(when (s.block) { Block.VIDEO_SHRINK -> TextTidy.videoLimit(s.settings["mb"]); Block.PDF_SHRINK -> TextTidy.pdfLimit(s.settings["mb"]); else -> s.settings["mb"]?.toDoubleOrNull() ?: 2.0 })
/** What shrinking did: from and to, or that it was small enough already. */
private fun shrunk(had: Long, got: Long, s: Step): String =
    if (got > asked(s)) com.handytools.app.I18n.f("%@ is as small as it gets. That's over the %@ you asked for.", MediaEngine.human(got), com.handytools.app.tools.Bytes.said(asked(s)))
    else if (got >= had || had <= asked(s)) com.handytools.app.I18n.f("Already small enough: %@", MediaEngine.human(got))
    else MediaEngine.human(had) + " → " + MediaEngine.human(got)

/** A step's choices as chips that wrap onto as many lines as they need (no sideways scrolling), the current one picked. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ChoiceChips(options: List<Pair<String, String>>, now: String, onPick: (String) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        options.forEach { (id, label) -> com.handytools.app.ui.HChip(com.handytools.app.I18n.t(label), selected = id == now) { onPick(id) } }
    }
}

/** Words typed or said in Home's ask box, waiting for the Build page to make them into a tool (iPhone: Home builds in place). */
object BuilderHandoff {
    /** Open the sheets straight away (after receipts were added to one). */
    var openSheets by androidx.compose.runtime.mutableStateOf(false)
    var ask: String? by mutableStateOf(null)
    /** My stuff › helpers count: open straight on My tools. */
    var openMine: Boolean by mutableStateOf(false)
}

/** "Decorate it for a celebration": which one (the next one coming up, or any of them, in a menu) and the words. */
@Composable
private fun CelebrateStepSettings(theme: String, words: String, onTheme: (String) -> Unit, onWords: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val picked = com.handytools.app.tools.studio.CelebrateThemes.theme(theme)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        androidx.compose.foundation.layout.Box {
            HSecondaryButton(if (picked == null) com.handytools.app.I18n.t("The next one coming up") else picked.emoji + " " + com.handytools.app.I18n.t(picked.name)) { open = true }
            DropdownMenu(open, { open = false }) {
                DropdownMenuItem({ Text(com.handytools.app.I18n.t("The next one coming up")) }, { onTheme(""); open = false })
                com.handytools.app.tools.studio.CelebrateThemes.ordered().forEach { t ->
                    DropdownMenuItem({ Text(t.emoji + " " + com.handytools.app.I18n.t(t.name)) }, { onTheme(t.id); open = false })
                }
            }
        }
        OutlinedTextField(words, onWords, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(com.handytools.app.I18n.t("Words on the video (empty = the greeting)")) })
        Text(com.handytools.app.I18n.t("The words go where they won't cover a face."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
    }
}

private tailrec fun Context.findHost(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findHost()
    else -> null
}
