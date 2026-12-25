package com.handytools.app.tools.contacts

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.handytools.app.tools.Share
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Three taps: where they are now, where they should go, copy or move. Copy is the default. */
@Composable
fun ContactsTransferDialog(onDismiss: () -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var accounts by remember { mutableStateOf<List<ContactAccount>>(emptyList()) }
    var from by remember { mutableStateOf<String?>(null) }
    var to by remember { mutableStateOf<String?>(null) }
    var move by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var outcome by remember { mutableStateOf<ContactsTransfer.Outcome?>(null) }
    var backup by remember { mutableStateOf<File?>(null) }
    var noCopy by remember { mutableStateOf(false) }        // no safety copy, so nothing was moved
    var confirm by remember { mutableStateOf(false) }

    // A .vcf file (for example Google's "Export as vCard") is handed to the system importer, which asks which account to save into.
    val vcfPicker = com.handytools.app.tools.rememberLineFiles(setOf(com.handytools.app.tools.builder.Kind.FILE), busy = { busy }) { uri ->
        if (uri != null) runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "text/x-vcard")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun reload() { scope.launch { accounts = withContext(Dispatchers.IO) { ContactsTransfer.accounts(ctx) } } }
    LaunchedEffect(Unit) { reload() }

    val fromAcc = accounts.firstOrNull { it.key == from }
    val toAcc = accounts.firstOrNull { it.key == to }
    val ready = fromAcc != null && toAcc != null && fromAcc.key != toAcc.key && !busy

    fun run() {
        val f = fromAcc ?: return; val t = toAcc ?: return
        busy = true; noCopy = false; outcome = null; progress = 0f; backup = null
        scope.launch {
            val (b, o) = withContext(Dispatchers.IO) {
                // A move saves a backup file of the source first, so nothing is ever only in the removed copy.
                val bk = if (move) ContactsTransfer.backup(ctx, f) else null
                bk to if (move && bk == null) null else ContactsTransfer.transfer(ctx, f, t, move) { progress = it }
            }
            noCopy = o == null; backup = b; outcome = o; busy = false; onChanged(); reload()
        }
    }

    com.handytools.app.ui.SolidDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(com.handytools.app.I18n.t("Move contacts"), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onDismiss) { Text(com.handytools.app.I18n.t("Close")) }
                }
                Text(com.handytools.app.I18n.t("Pick where your contacts are now and where they should go. Nothing leaves this phone."), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)

                SectionLabel("1. Take contacts from")
                accounts.forEach { a -> AccountRow(a, from == a.key) { from = a.key; if (to == a.key) to = null } }

                SectionLabel("2. Put them into")
                accounts.filter { it.key != from && it.writable }.forEach { a -> AccountRow(a, to == a.key) { to = a.key } }
                Text(com.handytools.app.I18n.t("Don't see your Google account? Add it in Settings › Passwords & accounts › Add account › Google, and keep Contacts sync on."),
                    style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 6.dp))

                SectionLabel("3. How")
                com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HChip("Copy (keep originals)", !move) { move = false }
                    HChip("Move (remove from old)", move) { move = true }
                }
                if (move) Text(com.handytools.app.I18n.t("Move removes the originals from the first account once the copies are saved. If that account is Google, they're removed from your Google contacts too. A backup file is made first."),
                    style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 6.dp))

                Spacer(Modifier.height(16.dp))
                val n = fromAcc?.count ?: 0
                HPrimaryButton(
                    if (fromAcc == null || toAcc == null) "Pick two accounts"
                    else com.handytools.app.I18n.f(if (move) "Move contacts (%@) to %@" else "Copy contacts (%@) to %@", n, toAcc.name ?: toAcc.kind),
                    enabled = ready
                ) { if (move) confirm = true else run() }
                if (busy) { Spacer(Modifier.height(8.dp)); com.handytools.app.ui.ThinBar(progress = { progress }, modifier = Modifier.fillMaxWidth()) }

                TextButton(onClick = { vcfPicker.launch(arrayOf("text/x-vcard", "text/vcard", "text/directory", "*/*")) }) { Text(com.handytools.app.I18n.t("Or add contacts from a .vcf file")) }

                if (noCopy) Text(com.handytools.app.I18n.t("The safety copy couldn't be saved, so nothing was moved. Free some space, then try again."), Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.error)
                outcome?.let { o ->
                    Spacer(Modifier.height(12.dp))
                    HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text(com.handytools.app.I18n.f("%@ added", o.copied), style = MaterialTheme.typography.titleMedium)
                            if (o.alreadyThere > 0) NoteText(com.handytools.app.I18n.f("%@ already there, so skipped", o.alreadyThere))
                            if (o.failed > 0) NoteText(com.handytools.app.I18n.f("%@ couldn't be added. They were left where they are.", o.failed))
                            if (o.kept > 0) NoteText(com.handytools.app.I18n.fmt("%d stayed where they were: they hold something the other account doesn't.", o.kept))
                            if (o.removed > 0) NoteText(com.handytools.app.I18n.f("%@ removed from the old account", o.removed))
                            backup?.let { f -> TextButton(onClick = { Share.file(ctx, f, "text/x-vcard") }) { Text(com.handytools.app.I18n.t("Save the backup file")) } }
                        }
                    }
                }
            }
        }
    }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(com.handytools.app.I18n.f("Move %@ contacts?", fromAcc?.count ?: 0)) },
        text = { Text(com.handytools.app.I18n.f("They're copied into %@ first, then removed from %@. Contacts have no Trash, so removing can't be undone. A backup file is saved first.", toAcc?.title ?: com.handytools.app.I18n.t("the new account"), fromAcc?.title ?: com.handytools.app.I18n.t("the old one"))) },
        confirmButton = { TextButton(onClick = { confirm = false; run() }) { Text(com.handytools.app.I18n.t("Move")) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(com.handytools.app.I18n.t("Cancel")) } }
    )
}

@Composable
private fun AccountRow(a: ContactAccount, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.padding(start = 4.dp)) {
            Text(a.name?.takeIf { it.isNotBlank() } ?: a.kind, style = MaterialTheme.typography.titleSmall)
            Text(com.handytools.app.I18n.f("%@ contacts · %@", a.count, a.kind), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
    }
}
