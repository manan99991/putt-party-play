package com.handytools.app.tools.textstudio

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SpellCheckerSession
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import android.view.textservice.TextServicesManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n.t
import com.handytools.app.tools.Share
import com.handytools.app.tools.ai.OnDeviceAI
import com.handytools.app.tools.textstudio.TextWork.Action
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.LimitNote
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkProgress
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/** The phone's own spell checker (Gboard's, Samsung's…), where the phone has one: its first guess for each typo. */
object PhoneSpelling {
    suspend fun fix(ctx: Context, text: String, locale: Locale = Locale.getDefault()): Pair<String, Int>? {
        val tsm = ctx.getSystemService(TextServicesManager::class.java) ?: return null
        return withTimeoutOrNull(5_000) {
            suspendCancellableCoroutine { cont ->
                var session: SpellCheckerSession? = null
                val listener = object : SpellCheckerSession.SpellCheckerSessionListener {
                    override fun onGetSuggestions(results: Array<out SuggestionsInfo>?) {}
                    override fun onGetSentenceSuggestions(results: Array<out SentenceSuggestionsInfo>?) {
                        val edits = ArrayList<Triple<Int, Int, String>>(); val away = TextWork.addresses.findAll(text).map { it.range }.toList()
                        results?.filterNotNull()?.forEach { r ->
                            for (i in 0 until r.suggestionsCount) {
                                val s = r.getSuggestionsInfoAt(i) ?: continue
                                val typo = (s.suggestionsAttributes and SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO) != 0
                                if (!typo || s.suggestionsCount < 1) continue
                                val at = r.getOffsetAt(i); val len = r.getLengthAt(i)
                                if (at < 0 || len <= 0 || at + len > text.length) continue
                                if (away.any { at in it }) continue
                                val word = text.substring(at, at + len)
                                val g = s.getSuggestionAt(0) ?: continue
                                // Never a number, and never a capitalised name turned into a lower-case word.
                                if (word.any { it.isDigit() } || g.equals(word, true) || (word[0].isUpperCase() && !g[0].isUpperCase())) continue
                                edits.add(Triple(at, len, g))
                            }
                        }
                        var out = text
                        for ((at, len, g) in edits.sortedByDescending { it.first }) out = out.substring(0, at) + g + out.substring(at + len)
                        runCatching { session?.close() }
                        if (cont.isActive) cont.resume(out to edits.size)
                    }
                }
                val made = runCatching { tsm.newSpellCheckerSession(null, locale, listener, true) }.getOrNull()
                session = made
                if (made == null) { if (cont.isActive) cont.resume(null) }
                else runCatching { made.getSentenceSuggestions(arrayOf(TextInfo(text)), 3) }.onFailure { if (cont.isActive) cont.resume(null) }
                cont.invokeOnCancellation { runCatching { session?.close() } }
            }
        }
    }
}

/** One thing made from the text, kept so nothing tried is gone. */
data class Version(val name: String, val text: String, val pieces: List<TextCompare.Piece> = emptyList(), val lost: List<String> = emptyList(), val note: String = "")

/** The result with the changed words standing out. */
@Composable
private fun marked(out: String, pieces: List<TextCompare.Piece>): androidx.compose.ui.text.AnnotatedString {
    if (pieces.none { it.changed }) return androidx.compose.ui.text.AnnotatedString(out)
    val soft = HandyColors.Accent.copy(alpha = 0.18f)
    return androidx.compose.ui.text.buildAnnotatedString {
        for (p in pieces) if (p.changed) withStyle(androidx.compose.ui.text.SpanStyle(background = soft, fontWeight = FontWeight.Bold)) { append(p.now) } else append(p.now)
    }
}

/** "Translate it": on the phone, into the person's own languages first, never the one it's already in. */
@Composable
fun TranslateWords(text: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var from by remember(text) { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var made by remember(text) { mutableStateOf<String?>(null) }
    var to by remember(text) { mutableStateOf("") }
    var problem by remember(text) { mutableStateOf<String?>(null) }
    LaunchedEffect(text) { from = com.handytools.app.tools.power.TranslateEngine.language(text.take(2000)) }
    val mine = remember { androidx.core.os.LocaleListCompat.getAdjustedDefault().let { l -> (0 until l.size()).mapNotNull { l[it]?.language } } }
    val choices = remember(from) { com.handytools.app.tools.power.TranslateEngine.LANGS.filter { it.code != from }.sortedBy { l -> mine.indexOf(l.code).let { if (it < 0) Int.MAX_VALUE else it } } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box {
            HSecondaryButton(if (made == null) t("Translate it") else com.handytools.app.tools.power.TranslateEngine.name(to), Modifier.fillMaxWidth().testTag("translate-words"), enabled = !busy) { open = true }
            androidx.compose.material3.DropdownMenu(open, { open = false }, Modifier.heightIn(max = 360.dp)) {
                choices.forEach { c -> androidx.compose.material3.DropdownMenuItem({ Text(c.name) }, {
                    open = false; to = c.code; busy = true; problem = null
                    scope.launch {
                        made = runCatching { com.handytools.app.tools.power.TranslateEngine.translate(from ?: "en", c.code, text) }.getOrNull()
                        if (made == null) problem = t("Translation languages are downloaded from Google the first time you use them.")
                        busy = false
                    }
                }) }
            }
        }
        if (busy) WorkProgress("Translating on your phone…")
        made?.let { m ->
            Text(m, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.testTag("translated-words"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HSecondaryButton("Copy", Modifier.weight(1f)) { ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Text", m)) }
                HSecondaryButton("Share", Modifier.weight(1f)) { Share.text(ctx, m) }
            }
        }
        problem?.let { Text(it, fontSize = 12.sp, color = HandyColors.Amber) }
    }
}

/**
 * Text Studio (the iPhone's TextStudioView, ported 14 Dec): one box for everything you do to words before sending them —
 * fix, rewrite in a tone, shorten, expand, bullet, summarize, draft a reply (yes / later / no / ask / thank) or
 * subject lines. Results go back into the box to keep working. The phone's own AI where it has one; real spelling and
 * summary engines on every phone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TextStudioScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    // What was being written is there again after a call or a look at another app.
    val kept = remember { ctx.getSharedPreferences("textstudio", 0) }
    var text by remember { mutableStateOf(kept.getString("draft", "").orEmpty()) }
    LaunchedEffect(text) { kotlinx.coroutines.delay(400); kept.edit().putString("draft", text).apply() }
    var output by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var action by remember { mutableStateOf(Action.FIX) }
    var tone by remember { mutableStateOf("Clearer") }
    var answer by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // "Your way": what to do with the text, in the person's own words.
    var wish by remember { mutableStateOf("") }
    // What Fix changed, word by word; facts this version doesn't have; and everything made from this text so far.
    var pieces by remember { mutableStateOf<List<TextCompare.Piece>>(emptyList()) }
    var lost by remember { mutableStateOf<List<String>>(emptyList()) }
    var versions by remember { mutableStateOf<List<Version>>(emptyList()) }
    fun clearResult() { output = ""; note = ""; pieces = emptyList(); lost = emptyList() }
    fun show(v: Version) { output = v.text; pieces = v.pieces; lost = v.lost; note = v.note }
    fun made(out: String, a: Action, input: String) {
        output = out
        pieces = if (a == Action.FIX) TextCompare.pieces(input, out) else emptyList()
        lost = if (a in setOf(Action.FIX, Action.REWRITE, Action.SHORTEN, Action.EXPAND, Action.BULLETS, Action.YOURS)) TextCompare.lost(input, out) else emptyList()
        val first = if (versions.isEmpty()) listOf(Version("My text", input)) else versions
        val name = if (first.any { it.name == a.title }) a.title + " " + (first.count { it.name.startsWith(a.title) } + 1) else a.title
        versions = first + Version(name, out, pieces, lost, note)
    }
    var ai by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { ai = OnDeviceAI.isAvailable() }
    val stats = remember(text) { TextWork.stats(text) }

    fun fallback(input: String, a: Action) {
        when (a) {
            Action.SHORTEN -> { output = TextWork.shorten(input)
                note = t(if (output.trim() == input.trim()) "It's already short. Nothing could go without losing what it says." else "Kept what you ask for, every date, and the most informative sentences.") }
            Action.BULLETS -> output = TextWork.bullets(input)
            Action.SUMMARIZE -> { output = TextWork.summarize(input, 3).joinToString("\n") { "• $it" }; note = t("Key sentences, picked by what the text talks about most.") }
            // No on-device AI: the same jobs done by rules, so the button never dead-ends.
            Action.REWRITE -> { output = TextRules.rewrite(input, tone); note = t(if (output.trim() == input.trim()) "It already reads that way, so nothing was changed." else "Rewritten by Tenzy's built-in rules (this phone has no on-device AI).") }
            Action.EXPAND -> { output = TextRules.expand(input); note = t("Short forms spelt out and full sentences made, with nothing added.") }
            Action.REPLY -> { output = TextRules.reply(input, tone, answer); note = t("A reply from your answer and their question. Check it before you send it.") }
            Action.SUBJECT -> { output = TextRules.subjects(input).joinToString("\n"); note = t("Made from what the email talks about most.") }
            Action.YOURS -> { output = TextRules.rewrite(input, TextCompare.toneFor(wish)); note = t("Rewritten by Tenzy's built-in rules (this phone has no on-device AI).") }
            Action.FIX -> {}
        }
    }

    fun run(keeping: List<String> = emptyList()) {
        working = true; error = null; clearResult()
        val input = text; val a = action; val tn = tone; val ans = answer; val w = wish
        scope.launch {
            try {
                if (ai) {
                    val must = if (keeping.isEmpty()) "" else " " + "These must stay in, exactly as written: ${keeping.joinToString("; ")}."
                    val got = OnDeviceAI.ask(TextWork.instructions(a, tn, ans, w) + must, input, 45_000)?.trim()
                    if (!got.isNullOrEmpty()) { made(got, a, input); return@launch }
                    note = t("The phone's AI was busy — used the built-in engine instead.")
                }
                if (a == Action.FIX) {
                    val english = Locale.getDefault().language == "en" || input.count { it in 'a'..'z' } > input.length / 3
                    val (typed, known) = TextWork.fixTypos(input)
                    val phone = PhoneSpelling.fix(ctx, typed)
                    var fixed = TextWork.mechanics(phone?.first ?: typed, english)
                    var n = known + (phone?.second ?: 0)
                    if (english) { val sl = TextCompare.slipsFixed(fixed); fixed = sl.first; n += sl.second }
                    note = if (n == 0) t("No misspellings found; tidied spacing and capitals.") else com.handytools.app.I18n.fmt(if (n == 1) "Fixed %d mistake and tidied spacing and capitals." else "Fixed %d mistakes and tidied spacing and capitals.", n)
                    made(fixed, a, input)
                } else { fallback(input, a); if (output.isNotEmpty()) made(output, a, input) }
            } finally { working = false }
        }
    }

    PowerToolPage("textstudio", compactHeader = output.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(max = 260.dp).testTag("textstudio-input"), minLines = if (text.length > 1200) 3 else 6,
                placeholder = { Text(t("Type or paste your text, email, or the message you're replying to…")) })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton({
                    scope.launch { com.handytools.app.tools.Pasted.words(ctx)?.let { if (it.isNotBlank()) text = it } }
                }, Modifier.testTag("textstudio-paste")) { Text(t("Paste"), color = HandyColors.Accent) }
                if (text.isNotEmpty()) TextButton({ text = ""; clearResult(); versions = emptyList() }) { Text(t("Clear"), color = HandyColors.Accent) }
            }
            if (text.isNotEmpty()) Text("${stats.words} " + t("words") + " · ${stats.readingSeconds}s " + t("read") + " · " + t("grade") + " " +
                String.format(Locale.getDefault(), "%.0f", stats.grade), fontSize = 12.sp, color = Handy.palette.textSecondary)

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Action.values().forEach { a -> HChip(a.title, action == a) { action = a } }
            }
            if (action == Action.REPLY) {
                Text(t("Your answer"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Handy.palette.textSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextWork.answers.forEach { a -> HChip(a, answer == a) { answer = if (answer == a) "" else a } }
                }
                Text(t("Tone"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Handy.palette.textSecondary)
            }
            if (action == Action.REWRITE || action == Action.REPLY) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextWork.tones.forEach { tn -> HChip(tn, tone == tn) { tone = tn } }
                }
            }
            if (action == Action.YOURS) OutlinedTextField(wish, { wish = it.take(200) }, Modifier.fillMaxWidth().testTag("textstudio-wish"), maxLines = 3,
                placeholder = { Text(t("Say what you want, like “for my landlord, firm but polite”")) })
            if (action.needsAI && !ai) Text(t("This phone has no on-device AI, so Tenzy does this with its built-in rules."), fontSize = 12.sp,
                color = Handy.palette.textSecondary, modifier = Modifier.testTag("textstudio-rules-note"))
            if (working) WorkProgress("Working on your text…")
            else HPrimaryButton(TextWork.label(action, tone).let { t(it) }, Modifier.fillMaxWidth().testTag("textstudio-run"), enabled = text.isNotBlank() && (action != Action.YOURS || wish.isNotBlank())) { run() }
            error?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }

            if (output.isNotEmpty()) HCard(Modifier.fillMaxWidth().testTag("textstudio-output")) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // In a box of its own, so Copy is in sight however long it is.
                    if (versions.size > 1) FlowRow(Modifier.testTag("textstudio-versions"), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        versions.forEach { v -> HChip(t(v.name.substringBeforeLast(' ').takeIf { v.name.last().isDigit() } ?: v.name) + (if (v.name.last().isDigit()) " " + v.name.substringAfterLast(' ') else ""), v.text == output) { show(v) } }
                    }
                    // In a box of its own, so Copy is in sight however long it is; the changed words stand out.
                    Box(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) { Text(marked(output, pieces), color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.testTag("textstudio-output-text")) }
                    if (lost.isNotEmpty()) {
                        Text("⚠ " + com.handytools.app.I18n.f("Not in this version: %@", lost.take(6).joinToString(", ")), fontSize = 12.sp, color = HandyColors.Amber, modifier = Modifier.testTag("textstudio-lost"))
                        if (ai) TextButton({ run(lost) }, enabled = !working) { Text("↻ " + t("Do it again and keep these"), color = HandyColors.Accent) }
                    }
                    val all = pieces.filter { it.changed }
                    if (all.isNotEmpty()) Column(Modifier.fillMaxWidth().testTag("textstudio-changes"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(com.handytools.app.I18n.fmt("%d changes", all.size), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        all.take(12).forEach { p ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(p.was.trim(), fontSize = 12.sp, color = Handy.palette.textSecondary, textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough, maxLines = 2)
                                Text("  →  ", fontSize = 11.sp, color = Handy.palette.textSecondary)
                                Text(p.now.trim(), Modifier.weight(1f), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 2)
                                TextButton({ pieces = TextCompare.putBack(pieces, p.id); output = TextCompare.text(pieces); lost = emptyList() }, Modifier.testTag("textstudio-putback")) { Text(t("Put back"), fontSize = 12.sp) }
                            }
                        }
                        if (all.size > 12) Text(com.handytools.app.I18n.fmt("and %d more, marked in the text above", all.size - 12), fontSize = 11.sp, color = Handy.palette.textSecondary)
                    }
                    if (note.isNotEmpty()) Text(com.handytools.app.I18n.t(note), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HSecondaryButton("Copy", Modifier.weight(1f)) { ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Text", output)) }
                        HSecondaryButton("Share", Modifier.weight(1f)) { Share.text(ctx, output) }
                    }
                    TranslateWords(output)
                    TextButton({ text = output; clearResult() }, Modifier.testTag("textstudio-keep")) { Text("↺ " + t("Keep working on this version"), color = HandyColors.Accent) }
                }
            }
        }
    }
}
