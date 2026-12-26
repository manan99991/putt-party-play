package com.handytools.app.tools.contacts

import android.content.Context
import android.provider.ContactsContract
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.handytools.app.I18n
import com.handytools.app.tools.autoruns.ContactsBackup
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun t(s: String) = I18n.t(s)

/** "Tidy names and numbers": every slip found, as it is and as it would be, ticked and changed together, with a way back. */
@Composable
fun ContactsTidyPage(onClose: () -> Unit, changed: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var fixes by remember { mutableStateOf<List<ContactTidy.Fix>?>(null) }
    var chosen by remember { mutableStateOf<Set<String>>(emptySet()) }
    var before by remember { mutableStateOf<List<ContactTidy.Card>>(emptyList()) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<ContactTidy.Kind?>(null) }

    suspend fun look() { val f = withContext(Dispatchers.IO) { runCatching { ContactTidy.scan(ctx) }.getOrDefault(emptyList()) }; fixes = f; chosen = ContactTidy.ticked(f) }
    LaunchedEffect(Unit) { look() }

    fun apply() {
        val all = fixes ?: return
        val pick = all.filter { it.id in chosen }.groupBy { it.contact }
        busy = true; note = null
        scope.launch {
            // A copy of everyone first. No copy, no change.
            val copy = withContext(Dispatchers.IO) { runCatching { ContactsBackup.make(ctx) }.getOrNull() }
            if (copy == null) { busy = false; note = t("Nothing was changed: the safety copy of your contacts couldn't be made. Free some space and try again."); return@launch }
            val r = withContext(Dispatchers.IO) {
                val cards = ContactTidy.cards(ctx).associateBy { it.id }
                ContactTidy.write(ctx, pick.mapNotNull { (id, f) -> cards[id]?.let { ContactTidy.merged(f, it) } })
            }
            before = r.first; busy = false
            note = if (r.second > 0) I18n.fmt("%1\$d contacts changed. %2\$d couldn't be: some work accounts don't allow it.", r.first.size, r.second) else I18n.fmt("%d contacts changed.", r.first.size)
            changed(); look()
        }
    }
    fun undo() {
        val old = before; busy = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { ContactTidy.write(ctx, old) }
            before = emptyList(); busy = false; note = I18n.fmt("%d contacts are as they were.", r.first.size); changed(); look()
        }
    }

    com.handytools.app.ui.SolidDialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().testTag("tidy-page"), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Tidy names and numbers"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    TextButton(onClick = onClose, modifier = Modifier.testTag("tidy-done")) { Text(t("Done")) }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val f = fixes
                    if (f == null) com.handytools.app.ui.WorkProgress("Reading your contacts…")
                    else {
                        if (f.isEmpty()) Text("✓ " + t("Every name, number and address looks right."), color = HandyColors.Success, modifier = Modifier.testTag("tidy-none"))
                        ContactTidy.Kind.values().forEach { k ->
                            val mine = f.filter { it.kind == k }
                            if (mine.isNotEmpty()) Section(k, mine, chosen, open == k, { open = if (open == k) null else k }) { chosen = it }
                        }
                    }
                    note?.let { Text(I18n.t(it), fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.testTag("tidy-note")) }
                    if (before.isNotEmpty()) HSecondaryButton(t("Put them back as they were"), Modifier.fillMaxWidth().testTag("tidy-undo"), enabled = !busy) { undo() }
                }
                if (!fixes.isNullOrEmpty()) HPrimaryButton(I18n.fmt("Change %d", chosen.size), Modifier.fillMaxWidth().padding(12.dp).testTag("tidy-apply"), enabled = !busy && chosen.isNotEmpty()) { apply() }
            }
        }
    }
}

@Composable
private fun Section(k: ContactTidy.Kind, mine: List<ContactTidy.Fix>, chosen: Set<String>, isOpen: Boolean, toggle: () -> Unit, set: (Set<String>) -> Unit) {
    val on = mine.count { it.id in chosen }
    HCard(Modifier.fillMaxWidth().testTag("tidy-${k.name.lowercase()}")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clickable(onClick = toggle), verticalAlignment = Alignment.CenterVertically) {
                    Text(t(k.title), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                    Text("  $on/${mine.size} " + if (isOpen) "▴" else "▾", fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
                TextButton({ set(if (on == mine.size) chosen - mine.map { it.id }.toSet() else chosen + mine.map { it.id }) }) { Text(t(if (on == mine.size) "Tick none" else "Tick all"), fontSize = 12.sp) }
            }
            if (k == ContactTidy.Kind.CODE) Text(t("So they also work from abroad and in WhatsApp. Tick them only if these people are in your country."), fontSize = 11.sp, color = Handy.palette.textSecondary)
            (if (isOpen) mine else mine.take(3)).forEach { f ->
                val ticked = f.id in chosen
                Row(Modifier.fillMaxWidth().clickable { set(if (ticked) chosen - f.id else chosen + f.id) }.semantics { selected = ticked }.testTag("tidy-fix"), verticalAlignment = Alignment.Top) {
                    Text(if (ticked) "●" else "○", fontSize = 18.sp, color = if (ticked) HandyColors.Accent else Handy.palette.textSecondary)
                    androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        if (k != ContactTidy.Kind.NAME) Text(f.who, fontSize = 12.sp, color = Handy.palette.textSecondary)
                        Text(f.was, fontSize = 12.sp, color = Handy.palette.textSecondary, textDecoration = TextDecoration.LineThrough)
                        Text(f.now, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            if (!isOpen && mine.size > 3) TextButton(toggle) { Text(I18n.fmt("Show all %d", mine.size), fontSize = 12.sp) }
        }
    }
}

/** What merging makes, to look at first: which name, every number and address once, and the rest. */
object MergeLook {
    data class Joined(val names: List<String>, val company: String = "", val lines: List<String> = emptyList())

    /** The names on the cards, the best first: the fullest, and written normally rather than in capitals. */
    fun names(all: List<String>): List<String> {
        fun shouts(s: String): Boolean { val l = s.filter { it.isLetter() }; return l == l.uppercase() || l == l.lowercase() }
        fun len(s: String) = s.filter { it.isLetterOrDigit() }.length
        return all.filter { it.isNotBlank() }.distinct().sortedWith(compareBy<String> { shouts(it) }.thenByDescending { len(it) })
    }

    fun joined(members: List<ContactBook.Person>): Joined {
        val numbers = ContactTidy.distinct(members.flatMap { p -> p.phones.map { it.value } })
        val mails = members.flatMap { p -> p.emails.map { it.value } }.distinctBy { it.lowercase() }
        val places = members.flatMap { p -> p.addresses.map { it.value.replace("\n", ", ") } }.distinct()
        val bday = members.firstNotNullOfOrNull { it.birthday }
        val lines = numbers.map { "☎︎ $it" } + mails.map { "✉︎ $it" } + places.map { "⌂ $it" } +
            listOfNotNull(bday?.let { "🎂 " + java.time.Month.of(it.month).getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault()) + " ${it.day}" + (it.year?.let { y -> ", $y" } ?: "") })
        val m = members.firstOrNull { it.company.isNotEmpty() || it.title.isNotEmpty() }
        return Joined(names(members.map { listOf(it.given, it.family).filter { s -> s.isNotEmpty() }.joinToString(" ") }), listOfNotNull(m?.title?.takeIf { it.isNotEmpty() }, m?.company?.takeIf { it.isNotEmpty() }).joinToString(", "), lines)
    }

    /** After joining: the chosen name becomes the card's name, and a number written twice is kept once (the fuller writing). */
    fun settle(ctx: Context, rawIds: List<Long>, name: String?) {
        if (rawIds.isEmpty()) return
        val cr = ctx.contentResolver
        val ids = rawIds.distinct().map { it.toString() }
        val inRaw = ContactsContract.Data.RAW_CONTACT_ID + " IN (" + ids.joinToString(",") { "?" } + ")"
        if (name != null) runCatching {
            cr.query(ContactsContract.Data.CONTENT_URI, arrayOf(ContactsContract.Data._ID, ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME),
                ContactsContract.Data.MIMETYPE + "=? AND " + inRaw, arrayOf(ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE) + ids, null)?.use { c ->
                while (c.moveToNext()) if (listOf(c.getString(1).orEmpty(), c.getString(2).orEmpty()).filter { it.isNotEmpty() }.joinToString(" ") == name) {
                    cr.update(ContactsContract.Data.CONTENT_URI, android.content.ContentValues().apply { put(ContactsContract.Data.IS_SUPER_PRIMARY, 1); put(ContactsContract.Data.IS_PRIMARY, 1) },
                        ContactsContract.Data._ID + "=?", arrayOf(c.getLong(0).toString())); break
                }
            }
        }
        // "+1 630 555 0100" and "(630) 555-0100" on the two cards: the shorter writing goes, the fuller one stays with its label.
        runCatching {
            val rows = ArrayList<Pair<Long, String>>()
            cr.query(ContactsContract.Data.CONTENT_URI, arrayOf(ContactsContract.Data._ID, ContactsContract.CommonDataKinds.Phone.NUMBER),
                ContactsContract.Data.MIMETYPE + "=? AND " + inRaw, arrayOf(ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE) + ids, null)?.use { c -> while (c.moveToNext()) rows += c.getLong(0) to c.getString(1).orEmpty() }
            val keep = ContactTidy.distinct(rows.map { it.second }).toMutableList()
            for ((id, n) in rows) { val i = keep.indexOf(n); if (i >= 0) keep.removeAt(i) else runCatching { cr.delete(ContactsContract.Data.CONTENT_URI, ContactsContract.Data._ID + "=?", arrayOf(id.toString())) } }
        }
    }
}

/** The card two or more become, seen before anything happens. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MergePreviewPage(members: List<ContactBook.Person>, count: Int, onClose: () -> Unit, merge: (String?) -> Unit) {
    val made = remember(members) { MergeLook.joined(members) }
    var name by remember { mutableStateOf<String?>(null) }
    com.handytools.app.ui.SolidDialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().testTag("merge-preview"), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("After merging"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    TextButton(onClick = onClose, modifier = Modifier.testTag("merge-cancel")) { Text(t("Cancel")) }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(name ?: made.names.firstOrNull() ?: t("(no name)"), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("merge-name"))
                        if (made.company.isNotEmpty()) Text(made.company, fontSize = 12.sp, color = Handy.palette.textSecondary)
                    }
                    if (made.names.size > 1) {
                        Text(t("Which name?"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            made.names.forEach { n -> HChip(n, (name ?: made.names.first()) == n) { name = n } }
                        }
                    }
                    made.lines.forEach { Text(it, Modifier.fillMaxWidth().testTag("merge-line"), color = MaterialTheme.colorScheme.onBackground) }
                    HorizontalDivider()
                    Text(I18n.fmt("%d cards become this one. Each card stays on your phone, joined into one; you can separate them again in Contacts.", count), fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
                HPrimaryButton(I18n.fmt("Merge %d into one", count), Modifier.fillMaxWidth().padding(12.dp).testTag("merge-go")) { merge(name ?: made.names.firstOrNull()); onClose() }
            }
        }
    }
}
