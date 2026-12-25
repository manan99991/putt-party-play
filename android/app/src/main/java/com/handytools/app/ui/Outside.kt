package com.handytools.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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

/**
 * Everything that opens another app goes through here. On a phone with no app for it (no mail app, no browser, no store) the
 * phone throws, and Tenzy closed. Now it says so, with the address to copy. OutsideTest finds any that go round it.
 */
object Outside {
    /** What couldn't be opened, in words worth copying: a web address, an email address, a number. Empty: nothing to copy. */
    var stuck by mutableStateOf<String?>(null)

    fun open(ctx: Context, i: Intent) {
        runCatching { ctx.startActivity(if (hosted(ctx)) i else i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { stuck = words(i) }
    }
    private fun hosted(ctx: Context) = com.handytools.app.tools.hostActivity(ctx) != null
    fun words(i: Intent): String = i.dataString.orEmpty().let { d ->
        when { d.startsWith("market://details?id=") -> "https://play.google.com/store/apps/details?id=" + d.substringAfter("id=")
            d.startsWith("mailto:") || d.startsWith("tel:") -> d.substringAfter(":").substringBefore("?")
            d.startsWith("http") -> d
            else -> "" }
    }
}

@Composable
fun OutsideHost() {
    val what = Outside.stuck ?: return; val ctx = LocalContext.current
    SolidDialog({ Outside.stuck = null }) {
        Column(Modifier.fillMaxWidth().padding(20.dp).testTag("outside-stuck"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(I18n.t("No app here can open this"), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
            if (what.isNotBlank()) {
                Text(what, style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
                HPrimaryButton("Copy", Modifier.fillMaxWidth().testTag("outside-copy")) {
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Tenzy", what)); Outside.stuck = null
                }
            }
            HTextButton("Close", Modifier.fillMaxWidth()) { Outside.stuck = null }
        }
    }
}
