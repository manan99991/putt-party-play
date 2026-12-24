package com.handytools.app.tools.bin

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The note after anything is deleted: nothing is gone for good — where it went and that it can come back — with
 * "Don't show this for a month" (28–29 Nov, Manan; the same notice as on iPhone).
 */
object DeletedNotice {
    const val APP = "Moved to Recently deleted. Settings › Recently deleted puts it back for 30 days."
    const val PHOTOS = "They're in the phone's trash for 30 days — you can get them back from the Gallery or Files app."
    /** Recently deleted is in My stuff now; the sentence, in every language, still named Settings. */
    fun place(said: String): String = said.replace(I18n.t("Settings") + " ›", I18n.t("My stuff") + " ›")
    val message = MutableStateFlow<String?>(null)
    private const val KEY = "deletednote.snoozedUntil"

    fun snoozed(ctx: Context): Boolean = System.currentTimeMillis() < ctx.getSharedPreferences("tenzy", 0).getLong(KEY, 0L)
    fun snoozeForAMonth(ctx: Context) { ctx.getSharedPreferences("tenzy", 0).edit().putLong(KEY, System.currentTimeMillis() + 30 * 86_400_000L).apply() }
    fun show(ctx: Context, text: String) { if (!snoozed(ctx)) message.value = text }
}

/** Shown over every screen, at the bottom, after a delete. */
@Composable
fun DeletedNoticeHost() {
    val ctx = LocalContext.current
    val msg by DeletedNotice.message.collectAsState()
    var dontShow by remember(msg) { mutableStateOf(false) }
    val text = msg ?: return
    Box(Modifier.fillMaxSize().padding(16.dp).padding(bottom = 72.dp), contentAlignment = Alignment.BottomCenter) {
        Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp, shadowElevation = 6.dp, color = com.handytools.app.tools.menuGround(), modifier = Modifier.fillMaxWidth().testTag("deleted-banner")) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(DeletedNotice.place(I18n.t(text)), style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable { dontShow = !dontShow }.testTag("deleted-dont-show"), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (dontShow) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(I18n.t("Don't show this for a month"), style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    }
                    TextButton({ if (dontShow) DeletedNotice.snoozeForAMonth(ctx); DeletedNotice.message.value = null }, Modifier.testTag("deleted-ok")) { Text(I18n.t("OK")) }
                }
            }
        }
    }
}
