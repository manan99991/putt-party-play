package com.handytools.app.tools.terms

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.I18n
import com.handytools.app.I18n.t
import com.handytools.app.tools.builder.ExtraSteps
import com.handytools.app.tools.builder.TextTidy
import com.handytools.app.tools.comeIntoView
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HCompactButton
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** What Am I Agreeing To? (twin of iOS TermsView): paste, screenshot or link; three plain cards; what changed since last time. */
@Composable
fun TermsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var text by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<TermsExplainer.Explanation?>(null) }
    /** Everything that was read, the linked page too. */
    var read by remember { mutableStateOf("") }

    fun explain() {
        focus.clearFocus(); note = null; busy = true; result = null
        val given = text; val rawLink = link.trim()
        scope.launch {
            var body = given
            val fromText = if (TermsExplainer.isJustANotice(given)) TextTidy.pageLink(given) else null
            val l = if (rawLink.isEmpty()) fromText else TextTidy.pageLink(rawLink)
            if (l != null) {
                stage = "Opening the terms page…"
                val html = withContext(Dispatchers.IO) { ExtraSteps.fetch(l) }
                if (html != null) {
                    val words = TextTidy.article(html)
                    if (words.isNotEmpty()) body = if (given.isEmpty()) words else given + "\n\n" + words
                } else if (given.isBlank()) {
                    busy = false; note = "Couldn't open that link. Check the connection, or open the page and share it to Tenzy."; return@launch
                }
            }
            stage = "Reading it for you…"
            val who = TermsExplainer.company(body)
            val previous = who?.let { withContext(Dispatchers.IO) { TermsExplainer.saved(ctx, it) } }
            val r = TermsExplainer.explain(body, previous) { I18n.t(it) }
            who?.let { withContext(Dispatchers.IO) { TermsExplainer.save(ctx, body, it) } }
            read = body; result = r; busy = false
        }
    }
    val shots = com.handytools.app.tools.rememberManyPhotos(10) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberManyPhotos
        busy = true; stage = "Reading the screenshots…"
        scope.launch {
            val all = withContext(Dispatchers.IO) {
                val parts = ArrayList<String>()
                for (u in uris) {
                    val bmp = com.handytools.app.SafeBitmap.decode(ctx, u, 2560) ?: continue
                    parts += com.handytools.app.tools.ReadingOrder.of(bmp)
                }
                parts.joinToString("\n").trim()
            }
            text = all
            if (all.isEmpty()) { busy = false; note = "No words found in those screenshots. Try a sharper one." } else explain()
        }
    }
    fun paste() {
        note = null
        scope.launch {
            when (val s = com.handytools.app.tools.Pasted.words(ctx)) {
                null -> note = com.handytools.app.tools.Pasted.EMPTY
                "" -> note = com.handytools.app.tools.Pasted.NO_WORDS
                else -> if (s.startsWith("http") && !s.contains(" ")) link = s else text = s
            }
        }
    }

    PowerToolPage("terms", compactHeader = result != null) {
        OutlinedTextField(text, { text = it }, label = { Text(t("Paste the email or terms here")) }, minLines = 4, maxLines = 10, modifier = Modifier.fillMaxWidth())
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(link, { link = it }, label = { Text(t("…or the link to the terms")) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.weight(1f))
            Spacer(Modifier.size(8.dp))
            HCompactButton(t("Paste")) { paste() }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HPrimaryButton("Explain it", Modifier.weight(1f), enabled = !busy && (text.isNotBlank() || link.isNotBlank())) { explain() }
            HSecondaryButton("Screenshots", Modifier.weight(1f), enabled = !busy) { shots.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        if (busy) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.size(8.dp))
            Text(t(stage), fontSize = 13.sp, color = Handy.palette.textSecondary)
        }
        note?.let { Text(t(it), color = HandyColors.Danger, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
        result?.takeIf { !busy }?.let { r ->
            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().comeIntoView(r, 380)); Cards(r)
            if (!r.noticeOnly) { AskTextCard(remember(read) { TermsExplainer.sentences(read) }, "Can I cancel at any time?"); TermsLetterCard(r, read) }
        }
        NoteText(t("This explains the text in everyday words. It isn't legal advice. For questions about your rights, ask a lawyer or the company."))
    }
}

@Composable
private fun Cards(r: TermsExplainer.Explanation) {
    val ctx = LocalContext.current
    var showQuotes by remember { mutableStateOf(false) }
    Spacer(Modifier.height(12.dp))
    r.changed?.let { (added, removed) ->
        Text(if (added + removed == 0) t("Nothing changed since you last checked.")
             else "$added " + t("new or changed parts since you last checked") + (if (removed > 0) ", $removed " + t("removed") else ""),
            fontWeight = FontWeight.SemiBold, color = HandyColors.Accent, modifier = Modifier.padding(bottom = 8.dp))
    }
    Card(t("In plain words"), HandyColors.Accent) { Text(r.whatItIs) }
    if (r.agreeing.isNotEmpty()) Card(t(if (r.noticeOnly) "What this email says" else "What you're agreeing to"), Color(0xFFF59E0B)) {
        r.agreeing.forEach { Bullet(it) }
    }
    if (r.forYou.isNotEmpty() || r.actions.isNotEmpty()) Card(t("What it means for you"), Color(0xFF0EA5E9)) {
        r.forYou.forEach { Bullet(it) }
        if (r.actions.isNotEmpty()) {
            Text(t("What you can do"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
            r.actions.forEach { Bullet("→ $it") }
        }
    }
    if (r.flags.isNotEmpty()) HCard(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = { showQuotes = !showQuotes }) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t("Where it says so") + if (showQuotes) "  ▴" else "  ▾", fontWeight = FontWeight.SemiBold)
            if (showQuotes) r.flags.forEach { f ->
                Column {
                    Text((if (f.watch) "⚠️ " else "ℹ️ ") + t(f.title), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("“${f.quote}”", fontStyle = FontStyle.Italic, fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
            }
        }
    }
    if (r.noticeOnly) Text(t("Tip: in the email, tap the link to the terms, then Share › Tenzy. That page has what you're actually agreeing to."),
        fontSize = 13.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(bottom = 8.dp))
    HSecondaryButton("Share this summary") {
        var s = (r.company?.let { "$it — " } ?: "") + t("What Am I Agreeing To?") + "\n\n" + r.whatItIs + "\n"
        if (r.agreeing.isNotEmpty()) s += "\n" + r.agreeing.joinToString("\n") { "• $it" } + "\n"
        if (r.forYou.isNotEmpty()) s += "\n" + r.forYou.joinToString("\n") { "• $it" } + "\n"
        s += "\n" + t("Not legal advice. Explained by Tenzy.")
        runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s), null)) }
    }
    if (r.chosen) Text(t("It is long, so the AI read the parts that matter most. Tenzy's own checks read all of it."), fontSize = 12.sp, color = com.handytools.app.ui.Handy.palette.textSecondary)
    Text(t(if (r.byAI) "Written by the AI on your phone from the text you gave." else "Found by Tenzy's checks on your phone."),
        fontSize = 11.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun Card(title: String, color: Color, content: @Composable () -> Unit) {
    HCard(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = color)
            content()
        }
    }
}

@Composable
private fun Bullet(s: String) {
    Row { Text("•  "); Text(s) }
}

/** Ask about these terms: answered with the very lines it comes from, or "I didn't find that in here." (twin of iOS AskTextCard). */
@Composable
internal fun AskTextCard(lines: List<String>, hint: String) {
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<List<Int>?>(null) }
    val focus = LocalFocusManager.current
    fun ask() { val q = question.trim(); if (q.isEmpty()) return; focus.clearFocus(); answer = AskText.find(q, lines) }
    HCard(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t("Ask about it"), fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(question, { question = it }, placeholder = { Text(t(hint)) }, singleLine = true, modifier = Modifier.weight(1f).testTag("ask-field"),
                    keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search), keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { ask() }))
                Spacer(Modifier.size(8.dp))
                HCompactButton(t("Ask")) { ask() }
            }
            answer?.let { a ->
                if (a.isEmpty()) Text(t("I didn't find that in here."), modifier = Modifier.testTag("ask-none"))
                else {
                    Text(t("It says:"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    a.forEach { i -> lines.getOrNull(i)?.let { Text("\u201C$it\u201D", modifier = Modifier.testTag("ask-line")) } }
                }
            }
        }
    }
}

/** "Write it for me": the letter that fits these terms, with your name in it, to mail or share; and a reminder before a deadline. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun TermsLetterCard(r: TermsExplainer.Explanation, terms: String) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("terms", 0) }
    var kind by remember { mutableStateOf<TermsLetter?>(null) }
    var name by remember { mutableStateOf(prefs.getString("letter.name", "").orEmpty()) }
    var account by remember { mutableStateOf("") }
    var noted by remember { mutableStateOf(false) }
    fun clause(k: TermsLetter): String? { val ids = when (k) { TermsLetter.OPT_OUT -> listOf("optout"); TermsLetter.CANCEL -> listOf("cancel", "autorenew"); else -> emptyList() }; return r.flags.firstOrNull { it.id in ids }?.quote }
    val kinds = TermsLetter.fitting(r.flags)
    if (kinds.isNotEmpty()) HCard(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t("Write it for me"), fontWeight = FontWeight.SemiBold)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                kinds.forEach { k -> com.handytools.app.ui.HChip(k.title, kind == k) { kind = if (kind == k) null else k } }
            }
            kind?.let { k ->
                OutlinedTextField(name, { name = it; prefs.edit().putString("letter.name", it).apply() }, label = { Text(t("Your name")) }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("letter-name"))
                OutlinedTextField(account, { account = it }, label = { Text(t("Your account's email or number")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                val words = k.text(r.company, name, account, clause(k)); val to = k.address(terms)
                Text(words, modifier = Modifier.fillMaxWidth().testTag("letter-text"))
                Text(if (to != null) com.handytools.app.I18n.f("The terms give this address: %@", to) else t("The terms give no email address. Look for where to send it on their site."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HPrimaryButton("Open in Mail", Modifier.weight(1f)) { com.handytools.app.ui.Outside.open(ctx, Intent(Intent.ACTION_SENDTO, k.mail(words, to))) }
                    HSecondaryButton("Share", Modifier.weight(1f)) { com.handytools.app.tools.Share.text(ctx, words) }
                }
            }
        }
    }
    val deadline = r.flags.firstOrNull { it.deadlineDays != null }
    val days = deadline?.deadlineDays ?: 0
    if (deadline != null && days > 1) {
        HSecondaryButton(if (noted) "Reminder set" else com.handytools.app.I18n.f("Remind me before the %d days are up", days), Modifier.fillMaxWidth().testTag("terms-remind"), enabled = !noted) {
            val day = java.time.LocalDate.now().plusDays(maxOf(1, days - 3).toLong()).atTime(9, 0)
            val at = day.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            com.handytools.app.tools.builder.OwnReminders.add(ctx, com.handytools.app.tools.builder.OwnReminders.Reminder("terms-${r.company ?: "deadline"}-$days",
                (r.company?.let { "$it: " } ?: "") + t(deadline.title), true, at, com.handytools.app.tools.builder.Schedule(day.hour, day.minute), route = "terms"))
            noted = true
        }
        Text(t("Counted from today. If the terms count from another day, change it there."), fontSize = 11.sp, color = Handy.palette.textSecondary)
    }
}
