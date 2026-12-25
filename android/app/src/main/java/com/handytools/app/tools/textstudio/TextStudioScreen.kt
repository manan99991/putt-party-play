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
            Action.FIX -> {}
        }
    }

    fun run() {
        working = true; error = null; output = ""; note = ""
        val input = text; val a = action; val tn = tone; val ans = answer
        scope.launch {
            try {
                if (ai) {
                    val got = OnDeviceAI.ask(TextWork.instructions(a, tn, ans), input, 45_000)?.trim()
                    if (!got.isNullOrEmpty()) { output = got; return@launch }
                    note = t("The phone's AI was busy — used the built-in engine instead.")
                }
                if (a == Action.FIX) {
                    val english = Locale.getDefault().language == "en" || input.count { it in 'a'..'z' } > input.length / 3
                    val (typed, known) = TextWork.fixTypos(input)
                    val phone = PhoneSpelling.fix(ctx, typed)
                    val fixed = TextWork.mechanics(phone?.first ?: typed, english)
                    val n = known + (phone?.second ?: 0)
                    output = fixed
                    note = if (n == 0) t("No misspellings found; tidied spacing and capitals.") else t("Fixed misspellings and tidied spacing and capitals:") + " $n"
                } else fallback(input, a)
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
                if (text.isNotEmpty()) TextButton({ text = ""; output = "" }) { Text(t("Clear"), color = HandyColors.Accent) }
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
            if (action.needsAI && !ai) Text(t("This phone has no on-device AI, so Tenzy does this with its built-in rules."), fontSize = 12.sp,
                color = Handy.palette.textSecondary, modifier = Modifier.testTag("textstudio-rules-note"))
            if (working) WorkProgress("Working on your text…")
            else HPrimaryButton(TextWork.label(action, tone).let { t(it) }, Modifier.fillMaxWidth().testTag("textstudio-run"), enabled = text.isNotBlank()) { run() }
            error?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }

            if (output.isNotEmpty()) HCard(Modifier.fillMaxWidth().testTag("textstudio-output")) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // In a box of its own, so Copy is in sight however long it is.
                    Box(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) { Text(output, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.testTag("textstudio-output-text")) }
                    if (note.isNotEmpty()) Text(com.handytools.app.I18n.t(note), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HSecondaryButton("Copy", Modifier.weight(1f)) { ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Text", output)) }
                        HSecondaryButton("Share", Modifier.weight(1f)) { Share.text(ctx, output) }
                    }
                    TextButton({ text = output; output = ""; note = "" }, Modifier.testTag("textstudio-keep")) { Text("↺ " + t("Keep working on this version"), color = HandyColors.Accent) }
                }
            }
        }
    }
}
