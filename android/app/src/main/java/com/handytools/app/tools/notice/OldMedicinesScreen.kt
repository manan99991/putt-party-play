package com.handytools.app.tools.notice

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.DialogProperties
import com.handytools.app.I18n
import com.handytools.app.ui.BackArrow
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyTokens

/** The one notice, over whatever page Tenzy opens on, until it's answered. A tap outside it or Back doesn't count as read. */
@Composable
fun OldMedicinesNotice(openList: () -> Unit) {
    val ctx = LocalContext.current
    var show by remember { mutableStateOf(OldMedicines.owed(ctx)) }
    if (!show) return
    AlertDialog(
        onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        modifier = Modifier.testTag("oldmeds-notice"),
        title = { Text(I18n.t(OldMedicines.TITLE)) },
        text = { Text(I18n.t(OldMedicines.NOTICE)) },
        confirmButton = { TextButton({ OldMedicines.read(ctx); show = false; openList() }, Modifier.testTag("oldmeds-see")) { Text(I18n.t("See my list")) } },
        dismissButton = { TextButton({ OldMedicines.read(ctx); show = false }, Modifier.testTag("oldmeds-ok")) { Text(I18n.t("I understand")) } },
    )
}

/** The medicines saved in an earlier version, to read, send, copy or save as a file. Nothing here reminds, counts or edits. */
@Composable
fun OldMedicinesScreen() {
    val ctx = LocalContext.current
    val list = remember { OldMedicines.load(ctx) }
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { OldMedicines.read(ctx) }          // the notice is on this page too
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) note = if (runCatching { (ctx.contentResolver.openOutputStream(uri) ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { it.write(OldMedicines.text(list).toByteArray()) } }.isSuccess) "Saved." else "Couldn't save it there. Use Share instead."
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter).testTag("oldmeds-page"),
        verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            BackArrow()
            Text(I18n.t("Your saved medicine list"), style = MaterialTheme.typography.titleLarge)
        }
        HCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(HandyTokens.Space12), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space4)) {
            Text(I18n.t(OldMedicines.TITLE), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
            Text(I18n.t(OldMedicines.NOTICE), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        } }
        if (list.isEmpty()) Text(I18n.t("Nothing is saved on this phone."), color = Handy.palette.textSecondary)
        else {
            HPrimaryButton("Share my list", Modifier.fillMaxWidth().testTag("oldmeds-share")) {
                runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, OldMedicines.text(list)), null)) }
                    .onFailure { note = "No app here can take it. Use Copy or Save instead." }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
                HSecondaryButton("Copy", Modifier.weight(1f).testTag("oldmeds-copy")) {
                    com.handytools.app.tools.LongCopy.copy(ctx, "Tenzy", OldMedicines.text(list)); note = "Copied."
                }
                HSecondaryButton("Save as a file", Modifier.weight(1f).testTag("oldmeds-save")) { runCatching { save.launch("Medicine list.txt") }.onFailure { note = "Couldn't save it there. Use Share instead." } }
            }
            note?.let { Text(I18n.t(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            list.forEach { e ->
                HCard(Modifier.fillMaxWidth().testTag("oldmeds-entry")) { Column(Modifier.padding(HandyTokens.Space12)) {
                    Text(e.name, style = MaterialTheme.typography.titleSmall)
                    e.lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
                } }
            }
        }
    }
}
