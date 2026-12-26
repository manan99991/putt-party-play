package com.handytools.app.tools.builder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.tools.Amount
import com.handytools.app.ui.Handy

/** Under each step in the editor: when it runs ("Always runs", "Only if it's over 2 MB") and, where it can, on every page or line. */
@Composable
internal fun StepRuleRow(step: Step, given: Kind, onChange: (Step) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var typed by remember(step.block, step.only?.test, step.only?.not) { mutableStateOf(step.only?.let { if (it.test == StepRule.Test.SAYS) it.value else Amount.typed(it.number) }.orEmpty()) }
    val choices = StepRule.tests(given).flatMap { t ->
        when (t) {
            StepRule.Test.SAYS -> listOf("Only if it says…" to false, "Unless it says…" to true)
            StepRule.Test.OVER_MB -> listOf("Only if it's over a size" to false, "Only if it's under a size" to true)
            StepRule.Test.OVER_PAGES -> listOf("Only if it has more pages than…" to false)
            StepRule.Test.OVER_WORDS -> listOf("Only if it's long" to false, "Only if it's short" to true)
            StepRule.Test.OVER_SECONDS -> listOf("Only if it's longer than…" to false, "Only if it's shorter than…" to true)
            StepRule.Test.TALL -> listOf("Only if it's tall" to false, "Only if it's wide" to true)
        }.map { (name, not) -> Triple(t, name, not) }
    }
    val rule = step.only
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TextButton({ open = true }, Modifier.testTag("step-when")) {
            Text(if (rule == null) I18n.t("Always runs") + " ▾" else if (rule.isBlank) I18n.t("Only if…") + " ▾" else rule.label.replaceFirstChar { it.uppercase() } + " ▾")
        }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(text = { Text(I18n.t("Always")) }, onClick = { open = false; onChange(step.copy(only = null)) })
            choices.forEach { (test, name, not) ->
                DropdownMenuItem(text = { Text(I18n.t(name)) }, onClick = { open = false; onChange(step.copy(only = StepRule(test, if (test.start > 0) StepRule.short(test.start) else "", not))) })
            }
        }
        if (rule != null && rule.test != StepRule.Test.TALL) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val word = rule.test == StepRule.Test.SAYS
            OutlinedTextField(typed, { t ->
                typed = t
                if (word) onChange(step.copy(only = rule.copy(value = t.take(300))))
                else Amount.parse(t)?.let { onChange(step.copy(only = rule.copy(value = StepRule.short(it)))) }          // kept with a dot, whatever the region
            }, Modifier.weight(1f).testTag("step-when-value"), singleLine = true, label = { Text(I18n.t(if (word) "Word or phrase, like invoice" else "Number")) },
                keyboardOptions = KeyboardOptions(keyboardType = if (word) KeyboardType.Text else KeyboardType.Decimal))
            when (rule.test) { StepRule.Test.OVER_MB -> "MB"; StepRule.Test.OVER_PAGES -> "pages"; StepRule.Test.OVER_WORDS -> "words"; StepRule.Test.OVER_SECONDS -> "seconds"; else -> null }
                ?.let { Text(I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
        }
        if (step.canRepeat) {
            val name = I18n.t(if (step.block.takes == Kind.IMAGE) "Do it on every page of a PDF" else "Do it line by line")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Switch(step.each, { onChange(step.copy(each = it)) }, Modifier.testTag("step-each").semantics { contentDescription = name })
                Text(name, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** What each step did, and the way on from where it stopped. */
@Composable
internal fun RunStepLog(lines: List<ChainRunner.Line>, onContinue: (() -> Unit)?) {
    com.handytools.app.ui.HCard(Modifier.testTag("run-steplog")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            lines.forEach { l ->
                val (sign, said) = when (val m = l.mark) {
                    ChainRunner.Mark.Ran -> "✓" to null
                    is ChainRunner.Mark.Doubt -> "✓" to m.why
                    ChainRunner.Mark.Bare -> "✓" to I18n.t("No faces or personal text found.")
                    ChainRunner.Mark.Skipped -> "–" to I18n.t("Found nothing here, so it was skipped — the next steps still ran.")
                    is ChainRunner.Mark.NotNeeded -> "–" to I18n.t("Not needed this time:") + " " + m.rule.label + "."
                    is ChainRunner.Mark.Stopped -> "✗" to m.why
                }
                Text("$sign  " + I18n.t(l.block.title), style = MaterialTheme.typography.bodyMedium)
                if (said != null) Text(I18n.t(said), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            }
            if (onContinue != null) {
                com.handytools.app.ui.HSecondaryButton("Continue from here", Modifier.testTag("run-continue")) { onContinue() }
                Text(I18n.t("The finished steps are kept, so only the rest is done."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            }
        }
    }
}
