package com.handytools.app.tools.power

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.PowerToolPage

/** Where a bill reminder's notification opens: the bill it's about, what's due and when, and the way on from there. */
object BillDuePage {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("bill_due", 0)
    /** The last reminder, so its page still shows it when the notification is tapped later or the app was closed. */
    fun remember(ctx: Context, title: String, body: String) { prefs(ctx).edit().putString("title", title).putString("body", body).apply() }
    fun last(ctx: Context): Pair<String, String>? = prefs(ctx).getString("title", null)?.let { it to prefs(ctx).getString("body", "").orEmpty() }
}

@Composable
fun BillDueScreen(onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val bill = remember { BillDuePage.last(ctx) }
    PowerToolPage("docs") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (bill == null) { Text(I18n.t("No bill reminder is waiting."), style = MaterialTheme.typography.bodyMedium); return@Column }
            HCard(Modifier.fillMaxWidth().testTag("bill-due")) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Spacer(Modifier.height(4.dp))
                    Text(bill.first, style = MaterialTheme.typography.titleLarge)
                    Text(bill.second, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(4.dp))
                }
            }
            HPrimaryButton(I18n.t("Done, it's paid"), Modifier.fillMaxWidth().testTag("bill-paid")) { BillDuePage.remember(ctx, "", ""); onOpen("home") }
            HSecondaryButton(I18n.t("Scan another bill"), Modifier.fillMaxWidth()) { DocsOpenTab.tab = 1; onOpen("docs") }
        }
    }
}
