package com.handytools.app.tools.ask

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.I18n.t
import com.handytools.app.tools.audio.NoteLine
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors

/**
 * The lines of a note or a meeting, with "Find a word", "Who?" (names put by the person, never guessed) and "Ask about it" (answered with the
 * lines it comes from, or "I didn't find that in here."). One piece for every place that shows such lines, so they work the same everywhere.
 */
@Composable
fun NoteLinesCard(start: List<NoteLine>, onChange: (List<NoteLine>) -> Unit = {}, /** Tap a line's time to hear that moment (when the sound is kept). */ onHear: ((Double) -> Unit)? = null, /** The line being heard now. */ now: Int? = null) {
    var lines by remember(start) { mutableStateOf(start) }
    var find by remember { mutableStateOf("") }
    var naming by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(setOf<Int>()) }
    var name by remember { mutableStateOf("") }
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<List<Int>?>(null) }
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(question, { question = it; answer = null }, Modifier.fillMaxWidth().testTag("ask-question"), label = { Text(t("Ask about it")) }, singleLine = true)
            HSecondaryButton("Ask", Modifier.fillMaxWidth().testTag("ask-go"), enabled = question.isNotBlank()) { answer = AskText.find(question, lines.map { it.text }) }
            answer?.let { a ->
                if (a.isEmpty()) Text(t("I didn't find that in here."), Modifier.testTag("ask-none"), fontSize = 13.sp, color = Handy.palette.textSecondary)
                else a.forEach { i -> Text("“" + lines[i].text + "”" + (lines[i].at?.let { " · " + NoteLine.clock(it) } ?: ""), Modifier.testTag("ask-line"), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface) }
            }
            OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth().testTag("find-word"), label = { Text(t("Find a word")) }, singleLine = true)
            val shown = NoteLine.matching(lines, find)
            if (find.isNotBlank()) Text(I18n.f("%d found", shown.size), fontSize = 12.sp, color = Handy.palette.textSecondary)
            HSecondaryButton(if (naming) "Done" else "Who?", Modifier.fillMaxWidth().testTag("note-who")) {
                if (naming && picked.isNotEmpty() && name.isNotBlank()) { lines = NoteLine.named(lines, picked, name); onChange(lines) }
                naming = !naming; picked = emptySet()
            }
            if (naming) {
                Text(t("Tap the lines this person said, then type their name."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().testTag("note-name"), label = { Text(t("Name")) }, singleLine = true)
            }
            shown.forEach { i ->
                val l = lines[i]
                val hear = if (!naming && onHear != null) l.at else null
                Row(Modifier.fillMaxWidth().then(if (i == now) Modifier.background(HandyColors.Accent.copy(alpha = 0.12f)) else Modifier)
                    .clickable(enabled = naming || hear != null) { if (naming) picked = if (i in picked) picked - i else picked + i else hear?.let { onHear?.invoke(it) } }
                    .then(if (hear != null) Modifier.testTag("line-play-$i") else Modifier), verticalAlignment = Alignment.Top) {
                    Text((if (naming) (if (i in picked) "☑ " else "☐ ") else if (hear != null) "▶ " else "") + (l.at?.let { NoteLine.clock(it) + "  " } ?: ""), fontSize = 12.sp, color = HandyColors.Accent)
                    Column(Modifier.weight(1f)) {
                        l.who?.let { Text(it, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface) }
                        Text(l.text, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

/** Plain words as lines to look through: one a sentence (no times when the words came without them). */
fun linesOf(text: String): List<NoteLine> = text.split(Regex("(?<=[.!?])\\s+|\\n+")).map { it.trim() }.filter { it.isNotEmpty() }.map { NoteLine(null, it) }
