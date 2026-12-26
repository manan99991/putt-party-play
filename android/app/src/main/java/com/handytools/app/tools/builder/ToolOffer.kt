package com.handytools.app.tools.builder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.SolidDialog

/** A tool someone sent as a link: seen first, and added only if the person wants it (as on the iPhone). The same tool twice is added once. */
object ToolOffer {
    var arrived by mutableStateOf<Chain?>(null)
    private fun same(a: Chain, b: Chain) = a.name == b.name && a.steps == b.steps
    fun has(mine: List<Chain>, c: Chain) = mine.any { same(it, c) }
}

@Composable
fun ToolOffer(onAdded: () -> Unit) {
    val c = ToolOffer.arrived ?: return; val ctx = LocalContext.current
    val mine = ChainStore.load(ctx); val have = ToolOffer.has(mine, c)
    SolidDialog({ ToolOffer.arrived = null }) {
        Column(Modifier.fillMaxWidth().padding(20.dp).testTag("tool-offer"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(I18n.t(if (have) "You already have this tool" else "Add this tool?"), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
            Text(I18n.t(c.name), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
            Text(c.line, style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
            HPrimaryButton(if (have) "Open" else "Add", Modifier.fillMaxWidth().testTag("tool-offer-add")) {
                if (!have) ChainStore.save(ctx, mine + c)
                ToolOffer.arrived = null; onAdded()
            }
            HTextButton("Not now", Modifier.fillMaxWidth().testTag("tool-offer-no")) { ToolOffer.arrived = null }
        }
    }
}
