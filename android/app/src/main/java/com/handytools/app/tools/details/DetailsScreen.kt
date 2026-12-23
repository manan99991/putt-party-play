package com.handytools.app.tools.details

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.handytools.app.I18n.t
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormatSymbols
import java.util.UUID

/** Ask for details (twin of iOS AskDetailsSheet + ReceivedDetailsCard): send the link; save what comes back. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var reply by remember { mutableStateOf(DetailsInbox.reply) }
    var saved by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var to by remember { mutableStateOf("") }
    var from by remember { mutableStateOf(ctx.getSharedPreferences("details", 0).getString("me", "").orEmpty()) }
    var work by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(setOf("birthday", "phone", "email")) }
    var sent by remember { mutableStateOf(DetailsAsk.sent(ctx)) }

    fun doSave(r: DetailsAsk.Reply) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { DetailsAsk.save(ctx, r, DetailsAsk.findExisting(ctx, r)) }.isSuccess }
            if (ok) { saved = true; DetailsAsk.markAnswered(ctx, r.id); sent = DetailsAsk.sent(ctx); note = null }
            else note = "Couldn't save to Contacts. Try again."
        }
    }
    val askContacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.all { it }) reply?.let { doSave(it) } else note = "Tenzy needs Contacts access to save these details."
    }
    fun saveAsking(r: DetailsAsk.Reply) {
        val perms = arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
        if (perms.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }) doSave(r) else askContacts.launch(perms)
    }
    fun share(text: String) = runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) }

    PowerToolPage("details") {
        val r = reply
        if (r != null) {
            // What came back
            HCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text((r.name ?: t("Someone")) + " " + t("shared their details"), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                r.birthdayParts?.let { (y, m, d) -> Line("Birthday", DateFormatSymbols.getInstance().months[m - 1] + " " + d + (y?.let { ", $it" } ?: "")) }
                r.phone?.let { Line("Phone", it) }
                r.email?.let { Line("Email", it) }
                r.address?.let { Line("Address", it) }
                listOfNotNull(r.title, r.company).joinToString(", ").takeIf { it.isNotEmpty() }?.let { Line("Work", it) }
                r.note?.let { Line("Note", it) }
            } }
            Spacer(Modifier.height(10.dp))
            if (!saved) {
                HPrimaryButton("Save to Contacts") { saveAsking(r) }
                Text(t("Adds to the matching contact if you have one; never replaces what's there."), fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 6.dp))
            } else {
                Text("✓ " + t("Saved to Contacts"), color = HandyColors.Success, fontWeight = FontWeight.SemiBold)
                if (r.birthdayParts != null) Text(t("Their birthday is in Contacts now, so Google Calendar's Birthdays and Tenzy's Morning Summary will remind you."),
                    fontSize = 13.sp, color = Handy.palette.textSecondary)
                Spacer(Modifier.height(8.dp))
                HSecondaryButton("Say thanks") { share(t("Thanks") + (r.name?.let { ", " + it.substringBefore(' ') } ?: "") + "! " + t("Got your details.")) }
            }
            note?.let { Text(t(it), color = HandyColors.Danger, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
            Spacer(Modifier.height(10.dp))
            HSecondaryButton("Ask someone else") { DetailsInbox.reply = null; reply = null; saved = false }
            return@PowerToolPage
        }
        // The ask
        Text(t("Ask a friend or contact for their birthday, number and more. They fill in only what they want; nothing is stored online."),
            color = Handy.palette.textSecondary, fontSize = 14.sp)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(to, { to = it }, label = { Text(t("Their name (optional)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(from, { from = it }, label = { Text(t("Your name")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        Text(t("Ask for"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DetailsAsk.fields.forEach { (k, label) -> HChip(t(label), selected = k in picked) { picked = if (k in picked) picked - k else picked + k } }
        }
        com.handytools.app.ui.ChipFlow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            HChip(t("Personal"), selected = !work) { work = false }
            HChip(t("Work"), selected = work) { work = true }
        }
        Spacer(Modifier.height(12.dp))
        HPrimaryButton("Send the request", enabled = picked.isNotEmpty() && from.isNotBlank()) {
            ctx.getSharedPreferences("details", 0).edit().putString("me", from.trim()).apply()
            val a = DetailsAsk.Ask(UUID.randomUUID().toString().take(8), from.trim().take(40), to.trim().ifEmpty { null }?.take(80), work,
                DetailsAsk.fields.map { it.first }.filter { it in picked })
            val link = DetailsAsk.askLink(a)
            DetailsAsk.noteSent(ctx, DetailsAsk.Sent(a.id, a.to ?: t("Someone"), System.currentTimeMillis(), false))
            sent = DetailsAsk.sent(ctx)
            share(DetailsAsk.message(a, link))
        }
        val waiting = sent.filter { !it.answered }
        if (waiting.isNotEmpty()) {
            Text(t("Waiting to hear from"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
            Text(waiting.take(8).joinToString(", ") { it.to }, color = Handy.palette.textSecondary, fontSize = 14.sp)
        }
        NoteText(t("Their answers travel inside the link, after the #, which is never sent to any website. When they reply, tap their link to save it here."))
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row { Text(t(label) + ": ", fontWeight = FontWeight.SemiBold); Text(value) }
}
