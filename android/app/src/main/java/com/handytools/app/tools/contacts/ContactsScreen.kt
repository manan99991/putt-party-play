package com.handytools.app.tools.contacts

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.handytools.app.I18n.t
import com.handytools.app.LocalOpenTool
import com.handytools.app.Permissions
import com.handytools.app.tools.Share
import com.handytools.app.tools.autoruns.Autoruns
import com.handytools.app.tools.autoruns.ContactsBackup
import com.handytools.app.tools.autoruns.SmartRuns
import com.handytools.app.tools.contacts.ContactBook.Filter
import com.handytools.app.tools.contacts.ContactBook.Person
import com.handytools.app.tools.contacts.ContactBook.Tag
import com.handytools.app.ui.BigToggle
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkProgress
import com.handytools.app.ui.dragSelectArea
import com.handytools.app.ui.dragSelectRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.util.Locale

/** What a "find contacts that…" tap opened: the filters (or the search) the list starts from. */
private data class Finding(val filters: Set<Filter>, val query: String = "", val group: String? = null, val account: String? = null)

/**
 * Contacts (the iPhone's ContactsView + ContactsBookView, ported 14 Dec): find anyone by what they have or what's
 * missing, then send, save as a spreadsheet, back up, mark, fix or delete them together; birthdays nudged the day
 * before; duplicates merged; contacts moved between accounts; a weekly backup; and "Ask for details". On the phone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContactsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val open = LocalOpenTool.current
    fun granted() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_CONTACTS) == PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(granted()) }
    var denied by remember { mutableStateOf(false) }
    var people by remember { mutableStateOf<List<Person>>(emptyList()) }
    var tags by remember { mutableStateOf<Map<String, Set<Tag>>>(emptyMap()) }
    var groups by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var loading by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var finding by remember { mutableStateOf<Finding?>(null) }
    var report by remember { mutableStateOf<ContactsReport?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var showTransfer by remember { mutableStateOf(false) }
    var pendingMerge by remember { mutableStateOf<List<List<ContactRec>>?>(null) }
    var opened by remember { mutableStateOf<Person?>(null) }
    var tidyNames by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<List<ContactRec>?>(null) }

    fun reload() {
        if (!allowed) return
        loading = true
        scope.launch {
            val got = withContext(Dispatchers.IO) { runCatching { ContactStore.people(ctx) }.getOrDefault(emptyList()) }
            val rep = withContext(Dispatchers.IO) { runCatching { ContactsEngine.scan(ctx) }.getOrNull() }
            val gs = withContext(Dispatchers.IO) { groupNames(ctx) }
            people = got; report = rep; groups = gs; tags = ContactStore.tags(ctx); loading = false
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = granted(); denied = !allowed; if (allowed) reload()
    }
    LaunchedEffect(Unit) { reload() }

    PowerToolPage("contacts", compactHeader = finding != null) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val f = finding
            if (f != null && allowed) {
                Results(f, people, tags, groups, onBack = { finding = null; reload() }, onOpen = { opened = it }, onChanged = { reload() })
                return@Column
            }
            // Ask a friend for their birthday, address or new number (the details tool, as on the iPhone's Contacts).
            HCard(Modifier.fillMaxWidth().testTag("contacts-ask"), onClick = { open?.invoke("details") }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("🎂", fontSize = 26.sp); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t("Ask for details"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        Text(t("Birthdays, numbers and more, from the person"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    }
                    Text("›", fontSize = 22.sp, color = Handy.palette.textSecondary)
                }
            }
            if (!allowed) {
                HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("👥", fontSize = 40.sp)
                        Text(t("Contacts needs access"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        Text(t("To find, fix and back up your contacts, it needs to read them. Nothing is uploaded — it all stays on your phone."),
                            fontSize = 13.sp, color = Handy.palette.textSecondary)
                        if (denied) HPrimaryButton("Open Settings to allow contacts", Modifier.fillMaxWidth()) {
                            runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        } else HPrimaryButton("Allow contacts access", Modifier.fillMaxWidth().testTag("contacts-allow")) {
                            ask.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS))
                        }
                    }
                }
                return@Column
            }

            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().testTag("contacts-search"), singleLine = true,
                label = { Text(t("Search name, company, phone or email")) })
            if (query.isNotBlank()) {
                val found = ContactBook.filtered(people, query, emptySet(), null, null, tags)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${found.size} " + t(if (found.size == 1) "contact" else "contacts"), fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.weight(1f))
                    if (found.size > 1) TextButton({ finding = Finding(emptySet(), query) }) { Text(t("Work on all of them"), color = HandyColors.Accent) }
                }
                found.take(25).forEach { p -> PersonRow(p, tags[p.id] ?: emptySet(), null, onTap = { opened = p }, onInfo = { opened = p }) }
                if (found.size > 25) Text(com.handytools.app.I18n.f("Showing the first %@ of %@.", 25, found.size), fontSize = 12.sp, color = Handy.palette.textSecondary)
                if (found.isEmpty() && !loading) Text(t("No one matches. Try fewer letters, or part of their number."), fontSize = 13.sp, color = Handy.palette.textSecondary)
            } else {
                // Every way to find people, on one screen, with how many each finds.
                val counts = remember(people, tags) { ContactBook.counts(people, tags) }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(t("Find contacts that…"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
                    Text(if (loading) "…" else "${people.size} " + t("in all"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
                Text(t("Tap one to see just those people — then send, save, back up or fix them together."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                for ((a, b) in Filter.pairs) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FinderButton(a, counts[a] ?: 0, Modifier.weight(1f)) { finding = Finding(setOf(a)) }
                    FinderButton(b, counts[b] ?: 0, Modifier.weight(1f)) { finding = Finding(setOf(b)) }
                }
                Text(t("Your marks"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Filter.marks.forEach { m -> FinderButton(m, counts[m] ?: 0, Modifier.weight(1f)) { finding = Finding(setOf(m)) } } }
                Text(t("Kind of contact"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Filter.kinds.forEach { k -> FinderButton(k, counts[k] ?: 0, Modifier.weight(1f)) { finding = Finding(setOf(k)) } } }
                val accounts = people.map { it.account }.filter { it.isNotEmpty() }.distinct()
                if (groups.isNotEmpty() || accounts.size > 1) {
                    Text(t("Groups and accounts"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        groups.filter { (id, _) -> people.any { it.groups.contains(id) } }.forEach { (id, name) -> HChip(name, false) { finding = Finding(emptySet(), group = id) } }
                        if (accounts.size > 1) accounts.forEach { a -> HChip(a, false) { finding = Finding(emptySet(), account = a) } }
                    }
                }
            }

            Birthdays(people)

            Text(t("Clean up"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
            val r = report
            if (r != null) {
                Text("${r.total} " + t("contacts") + " · ${r.duplicateCount} " + t(if (r.duplicateCount == 1) "duplicate" else "duplicates"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                if (r.duplicateGroups.isEmpty()) Text(t("No duplicates found."), fontSize = 13.sp, color = Handy.palette.textSecondary)
                val sure = r.duplicateGroups.filter { ContactsEngine.sure(it) }
                if (sure.size > 1) HSecondaryButton(t("Merge all") + " ${sure.size} " + t("duplicate groups"), Modifier.fillMaxWidth().testTag("contacts-merge-all"), enabled = !busy) { pendingMerge = sure }
                if (sure.size < r.duplicateGroups.size) Text(t("Same name but different numbers: check those one by one."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                if (r.duplicateGroups.size > 20) Text(com.handytools.app.I18n.f("Showing the first %@ of %@.", 20, r.duplicateGroups.size), fontSize = 12.sp, color = Handy.palette.textSecondary)
                r.duplicateGroups.take(20).forEach { g ->
                    HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            g.forEach { rec ->
                                Text(if (rec.hasName) rec.name else t("(no name)"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                val sub = (rec.numbers + rec.emails).take(2).joinToString(" · ")
                                if (sub.isNotEmpty()) Text(com.handytools.app.I18n.t(sub), fontSize = 12.sp, color = Handy.palette.textSecondary)
                            }
                            HSecondaryButton(t("See the merged card"), Modifier.fillMaxWidth().testTag("merge-see"), enabled = !busy) { preview = g }
                        }
                    }
                }
                val empty = people.filter { it.phones.isEmpty() && it.emails.isEmpty() && it.addresses.isEmpty() }
                val noName = people.filter { it.given.isBlank() && it.family.isBlank() && it.company.isBlank() && (it.phones.isNotEmpty() || it.emails.isNotEmpty()) }
                if (empty.isEmpty() && noName.isEmpty()) Text(t("No empty or nameless contacts. ✓"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                if (noName.isNotEmpty()) TidyRow(t("No name at all"), noName.size) { finding = Finding(setOf(Filter.NO_FIRST, Filter.NO_LAST)) }
                if (empty.isNotEmpty()) TidyRow(t("Empty — nothing saved"), empty.size) { finding = Finding(setOf(Filter.NO_PHONE, Filter.NO_EMAIL, Filter.NO_ADDRESS)) }
            } else if (loading) WorkProgress("Reading your contacts…")
            HCard(Modifier.fillMaxWidth().testTag("tidy-names"), onClick = { tidyNames = true }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Aa", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = HandyColors.Accent); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t("Tidy names and numbers"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        Text(t("Names in capitals, mistyped emails, numbers saved twice."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    }
                    Text("›", fontSize = 22.sp, color = Handy.palette.textSecondary)
                }
            }
            HCard(Modifier.fillMaxWidth().testTag("move-contacts"), onClick = { showTransfer = true }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("⇄", fontSize = 24.sp, color = HandyColors.Accent); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t("Move contacts between accounts"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        Text(t("Google, your phone, work: copy or move in three taps."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    }
                    Text("›", fontSize = 22.sp, color = Handy.palette.textSecondary)
                }
            }
            if (busy) WorkProgress("Merging your duplicates…")

            Text(t("Back up"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
            BackupCard(people.size)
            note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 12.sp, color = Handy.palette.textSecondary) }
            Text(t("Everything runs on your phone; nothing is uploaded. Deleted contacts are kept in Recently deleted for 30 days."), fontSize = 12.sp, color = Handy.palette.textSecondary)
        }
    }

    pendingMerge?.let { gs ->
        AlertDialog(onDismissRequest = { pendingMerge = null },
            title = { Text(if (gs.size == 1) t("Merge these contacts?") else t("Merge all duplicate groups?")) },
            text = { Text(t("Every number and email is kept on one contact, joined together on your phone. Nothing is deleted.")) },
            confirmButton = { TextButton({
                pendingMerge = null; busy = true
                scope.launch {
                    var failed = 0
                    withContext(Dispatchers.IO) { for (g in gs) if (runCatching { ContactsEngine.merge(ctx, g) }.isFailure) failed++ }
                    busy = false
                    note = if (failed > 0) "$failed " + t("group(s) couldn't be merged. The rest were.") else t("Merged.")
                    reload()
                }
            }) { Text(if (gs.size == 1) t("Merge") else t("Merge all")) } },
            dismissButton = { TextButton({ pendingMerge = null }) { Text(t("Cancel")) } })
    }
    if (tidyNames) ContactsTidyPage(onClose = { tidyNames = false }, changed = { reload() })
    preview?.let { g ->
        val ids = g.map { it.contactId.toString() }.toSet()
        MergePreviewPage(people.filter { it.id in ids }, g.size, onClose = { preview = null }) { name ->
            busy = true
            scope.launch {
                val ok = withContext(Dispatchers.IO) { runCatching { ContactsEngine.merge(ctx, g); MergeLook.settle(ctx, g.flatMap { it.rawIds }, name) }.isSuccess }
                busy = false; note = if (ok) t("Merged.") else t("Couldn't merge those contacts."); reload()
            }
        }
    }
    if (showTransfer) ContactsTransferDialog(onDismiss = { showTransfer = false }, onChanged = { reload() })
    opened?.let { p -> PersonDialog(p, groups) { opened = null; reload() } }
}

private fun groupNames(ctx: Context): Map<String, String> = runCatching {
    val out = LinkedHashMap<String, String>()
    ctx.contentResolver.query(ContactsContract.Groups.CONTENT_URI, arrayOf(ContactsContract.Groups._ID, ContactsContract.Groups.TITLE, ContactsContract.Groups.DELETED),
        null, null, null)?.use { c -> while (c.moveToNext()) if (c.getInt(2) == 0 && !c.getString(1).isNullOrBlank()) out[c.getLong(0).toString()] = c.getString(1) }
    out
}.getOrDefault(emptyMap())

@Composable
private fun FinderButton(f: Filter, count: Int, modifier: Modifier, onClick: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface).border(1.dp, Handy.palette.border, RoundedCornerShape(12.dp))
        .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp).testTag("finder-${f.name.lowercase()}"), verticalAlignment = Alignment.CenterVertically) {
        com.handytools.app.ui.WholeWords(t(f.title), Modifier.weight(1f), MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), MaterialTheme.colorScheme.onSurface, maxLines = 3)
        Text("$count", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (count > 0) HandyColors.Accent else Handy.palette.textSecondary)
    }
}

@Composable
private fun TidyRow(title: String, count: Int, onClick: () -> Unit) {
    HCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            Text("$count ›", fontWeight = FontWeight.SemiBold, color = Handy.palette.textSecondary)
        }
    }
}

@Composable
private fun PersonRow(p: Person, marks: Set<Tag>, picked: Boolean?, modifier: Modifier = Modifier, onTap: () -> Unit, onInfo: () -> Unit) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface).clickable(onClick = onTap).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (picked != null) {
            Icon(if (picked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank, null, tint = if (picked) HandyColors.Accent else Handy.palette.textSecondary)
            Spacer(Modifier.width(8.dp))
        }
        Box(Modifier.size(36.dp).clip(CircleShape).background(HandyColors.Accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Text(p.initials.take(2), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name + (if (marks.contains(Tag.FAVORITE)) " ★" else "") + (if (marks.contains(Tag.EMERGENCY)) " ✚" else "") + (if (marks.contains(Tag.IMPORTANT)) " !" else ""),
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
            val sub = listOfNotNull(p.company.takeIf { it.isNotEmpty() }, p.phones.firstOrNull()?.value, p.emails.firstOrNull()?.value).take(2).joinToString(" · ")
            if (sub.isNotEmpty()) Text(com.handytools.app.I18n.t(sub), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Handy.palette.textSecondary)
        }
        IconButton(onInfo, Modifier.size(40.dp)) { Icon(Icons.Outlined.Info, t("Open") + " " + p.name, tint = HandyColors.Accent) }
    }
}

/** The people a finder found, all ticked, with everything that can be done to them on screen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Results(start: Finding, people: List<Person>, tagsIn: Map<String, Set<Tag>>, groups: Map<String, String>,
                    onBack: () -> Unit, onOpen: (Person) -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var filters by remember(start) { mutableStateOf(start.filters) }
    var tags by remember(tagsIn) { mutableStateOf(tagsIn) }
    val shown = ContactBook.filtered(people, start.query, filters, start.group, start.account, tags)
    var picked by remember(start, filters, people) { mutableStateOf(shown.map { it.id }.toSet()) }
    val chosen = shown.filter { it.id in picked }
    var ready by remember { mutableStateOf<Pair<File, String>?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var narrow by remember { mutableStateOf(false) }
    var markMenu by remember { mutableStateOf(false) }
    var fixMenu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ContactBook.BulkField?>(null) }
    var editValue by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    var grouping by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf<String?>(null) }
    val drag = remember(start, filters, people) { com.handytools.app.ui.DragSelect({ id -> id in picked }) { id, on -> picked = if (on) picked + id else picked - id } }
    val heading = when {
        start.group != null -> groups[start.group] ?: t("A group")
        start.account != null -> start.account
        start.query.isNotBlank() -> "“${start.query}”"
        else -> filters.sortedBy { it.ordinal }.joinToString(" + ") { t(it.title) }
    }
    val exportName = heading.ifBlank { t("Contacts") }.take(40)

    TextButton(onBack, Modifier.testTag("results-back")) { Text("‹ " + t("All contacts"), color = HandyColors.Accent) }
    Text("${shown.size} " + t(if (shown.size == 1) "contact" else "contacts") + (if (heading.isNotBlank()) " · $heading" else ""),
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        filters.sortedBy { it.ordinal }.forEach { f -> HChip("✕ " + t(f.title), true) { filters = filters - f } }
        Box {
            HChip("+ " + t("Narrow it down"), false) { narrow = true }
            DropdownMenu(narrow, { narrow = false }, containerColor = com.handytools.app.tools.menuGround()) {
                Filter.values().filter { f -> f !in filters && f.opposite?.let { it in filters } != true }.forEach { f ->
                    val n = shown.count { ContactBook.passes(it, f, tags[it.id] ?: emptySet()) }
                    DropdownMenuItem(text = { Text(t(f.title) + " · $n") }, onClick = { filters = filters + f; narrow = false })
                }
            }
        }
    }
    val only = filters.singleOrNull()?.opposite
    if (only != null) TextButton({ filters = setOf(only) }, Modifier.testTag("results-opposite")) { Text("⇄ " + t("Show the opposite") + ": " + t(only.title), color = HandyColors.Accent) }

    // Everything you can do with the ticked people, all on screen (three across, nothing sideways).
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile("Send", "📤", Modifier.weight(1f), chosen.isNotEmpty()) {
                    working = "Getting them ready…"
                    scope.launch { val f = withContext(Dispatchers.IO) { ContactStore.vcard(ctx, chosen, exportName) }; working = null; ready = f?.let { it to "text/x-vcard" }; if (f == null) note = t("Couldn't make the file. Try again.") }
                }
                Tile("Spreadsheet", "📊", Modifier.weight(1f), chosen.isNotEmpty()) {
                    scope.launch { val f = withContext(Dispatchers.IO) { ContactStore.csvFile(ctx, chosen, tags, exportName) }; ready = f?.let { it to "text/csv" } }
                }
                Tile("Back up", "💾", Modifier.weight(1f), chosen.isNotEmpty()) {
                    working = "Getting them ready…"
                    scope.launch { val f = withContext(Dispatchers.IO) { ContactStore.vcard(ctx, chosen, "$exportName backup ${LocalDate.now()}") }; working = null; ready = f?.let { it to "text/x-vcard" } }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    Tile("Mark", "★", Modifier.fillMaxWidth(), chosen.isNotEmpty()) { markMenu = true }
                    DropdownMenu(markMenu, { markMenu = false }, containerColor = com.handytools.app.tools.menuGround()) {
                        Tag.values().forEach { tg ->
                            DropdownMenuItem(text = { Text(t("Mark as") + " " + t(tg.title)) }, onClick = {
                                markMenu = false; ContactStore.mark(ctx, chosen.map { it.id }, tg, true); tags = ContactStore.tags(ctx); note = "${chosen.size} " + t("marked") + " " + t(tg.title)
                            })
                            DropdownMenuItem(text = { Text(t("Unmark") + " " + t(tg.title)) }, onClick = {
                                markMenu = false; ContactStore.mark(ctx, chosen.map { it.id }, tg, false); tags = ContactStore.tags(ctx)
                            })
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    Tile("Fix", "✎", Modifier.fillMaxWidth(), chosen.isNotEmpty()) { fixMenu = true }
                    DropdownMenu(fixMenu, { fixMenu = false }, containerColor = com.handytools.app.tools.menuGround()) {
                        ContactBook.BulkField.values().forEach { bf ->
                            DropdownMenuItem(text = { Text(t(bf.title)) }, onClick = {
                                fixMenu = false; editing = bf
                                editValue = if (bf == ContactBook.BulkField.COUNTRY_CODE) ContactBook.callingCode(Locale.getDefault().country) else ""
                            })
                        }
                    }
                }
                Tile("Group", "👥", Modifier.weight(1f), chosen.isNotEmpty()) { grouping = true }
                Tile("Delete", "🗑", Modifier.weight(1f), chosen.isNotEmpty(), danger = true) { confirmDelete = true }
            }
            working?.let { WorkProgress(it) }
            ready?.let { (file, mime) -> ReadyFile(file, mime, chosen.size) }
        }
    }
    note?.let { Text("✓ $it", fontSize = 12.sp, color = Color(0xFF16A34A)) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("${chosen.size} " + t("of") + " ${shown.size} " + t("ticked"), fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.weight(1f))
        TextButton({ picked = if (chosen.size == shown.size) emptySet() else shown.map { it.id }.toSet() }, Modifier.testTag("results-tick-all")) {
            Text(t(if (chosen.size == shown.size) "Tick none" else "Tick all"), color = HandyColors.Accent)
        }
    }
    Text(t("Touch and hold a contact, then slide over others to tick or untick them all."), fontSize = 11.sp, color = Handy.palette.textSecondary)
    Column(Modifier.dragSelectArea(drag), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        shown.take(400).forEach { p ->
            PersonRow(p, tags[p.id] ?: emptySet(), p.id in picked, Modifier.dragSelectRow(drag, p.id),
                onTap = { picked = if (p.id in picked) picked - p.id else picked + p.id }, onInfo = { onOpen(p) })
        }
        if (shown.size > 400) Text(t("Showing the first 400. Narrow it down to see the rest."), fontSize = 12.sp, color = Handy.palette.textSecondary)
    }
    if (shown.isEmpty()) Text(t("No one left here. Everyone that matched has been sorted out."), fontSize = 13.sp, color = Handy.palette.textSecondary)

    editing?.let { bf ->
        AlertDialog(onDismissRequest = { editing = null }, title = { Text(t(bf.title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(editValue, { editValue = it }, singleLine = true, label = { Text(t(bf.prompt)) })
                    Text(t(if (bf == ContactBook.BulkField.COUNTRY_CODE) "Numbers that already start with + or 00 are left as they are. A leading 0 is dropped, the way international dialling needs."
                        else "This changes the contact on your phone and the account it syncs to."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
            },
            confirmButton = { TextButton({
                editing = null; working = "Changing them…"
                val v = editValue
                scope.launch {
                    val (changed, failed) = withContext(Dispatchers.IO) { ContactStore.bulkSet(ctx, chosen, bf, v) }
                    working = null
                    note = "$changed " + t("changed") + (if (failed > 0) " · $failed " + t("couldn't be changed (read-only account)") else "")
                    onChanged()
                }
            }) { Text(t("Change") + " ${chosen.size}") } },
            dismissButton = { TextButton({ editing = null }) { Text(t("Cancel")) } })
    }
    if (grouping) GroupDialog(chosen, groups, onClose = { grouping = false }) { msg -> grouping = false; note = msg; onChanged() }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text(t("Delete") + " ${chosen.size} " + t("contacts?")) },
        text = { Text(t("They're removed from your phone and every account they're saved in. A copy is kept in Recently deleted for 30 days, so you can put them back.")) },
        confirmButton = { TextButton({
            confirmDelete = false; working = "Deleting…"
            val list = chosen
            scope.launch {
                val gone = withContext(Dispatchers.IO) { ContactStore.delete(ctx, list) }
                working = null
                note = if (gone == 0) t("Couldn't delete them. Nothing was changed.") else "$gone " + t("deleted — kept in Recently deleted for 30 days")
                onChanged()
            }
        }) { Text(t("Delete") + " ${chosen.size} " + t("contacts"), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text(t("Keep them")) } })
}

@Composable
private fun Tile(title: String, icon: String, modifier: Modifier, enabled: Boolean, danger: Boolean = false, onClick: () -> Unit) {
    val ink = if (!enabled) Handy.palette.textSecondary.copy(alpha = 0.5f) else if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Column(modifier.defaultMinSize(minHeight = 64.dp).clip(RoundedCornerShape(12.dp)).background(Handy.palette.accentSoft.copy(alpha = 0.4f))
        .clickable(enabled = enabled, onClick = onClick).padding(6.dp).testTag("results-" + title.lowercase().replace(' ', '-')),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(icon, fontSize = 18.sp, color = ink)
        com.handytools.app.ui.WholeWords(t(title), style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = ink, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** The file made from the ticked people, seen before it goes anywhere (what's in it), then shared or opened. */
@Composable
private fun ReadyFile(file: File, mime: String, count: Int) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surface).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("📄 " + file.name, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (mime == "text/csv") {
            val rows = remember(file) { runCatching { file.readText().removePrefix("﻿").split("\r\n").filter { it.isNotEmpty() }.take(4) }.getOrDefault(emptyList()) }
            rows.forEach { Text(it.split(',').take(4).joinToString("  |  "), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Handy.palette.textSecondary) }
            Text("$count " + t("rows · opens in Sheets or Excel"), fontSize = 11.sp, color = Handy.palette.textSecondary)
        } else Text("$count " + t("contacts in one card file — any phone's Contacts can take them in."), fontSize = 11.sp, color = Handy.palette.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HSecondaryButton("Share", Modifier.weight(1f)) { Share.file(ctx, file, mime) }
            HSecondaryButton("Open", Modifier.weight(1f)) {
                val u = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { Share.file(ctx, file, mime) }
            }
        }
        Text(t("Save to Files or Google Drive, or send it in any app."), fontSize = 11.sp, color = Handy.palette.textSecondary)
    }
}

/** One person: reach them, wish them happy birthday, or edit everything in the phone's Contacts. */
@Composable
private fun PersonDialog(p: Person, groups: Map<String, String>, onClose: () -> Unit) {
    val ctx = LocalContext.current
    fun go(i: Intent) = runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    fun copy(s: String) { ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Contact", s)) }
    val scope = rememberCoroutineScope()
    var photo by remember(p.id) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var hasPhoto by remember(p.id) { mutableStateOf(p.hasPhoto) }
    var photoNote by remember(p.id) { mutableStateOf<String?>(null) }
    var planning by remember(p.id) { mutableStateOf(false) }
    LaunchedEffect(p.id, hasPhoto) { photo = if (hasPhoto) kotlinx.coroutines.withContext(Dispatchers.IO) { ContactPlans.photo(ctx, p) } else null }
    fun setPhoto(b: android.graphics.Bitmap?) {
        scope.launch {
            val ok = kotlinx.coroutines.withContext(Dispatchers.IO) { ContactPlans.setPhoto(ctx, p, b) }
            if (ok) { hasPhoto = b != null; photo = b; photoNote = t(if (b == null) "Photo removed." else "Photo saved to the contact.") }
            else photoNote = t("This contact's account doesn't allow photo changes.")
        }
    }
    // One only: a contact has one photo.
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) scope.launch { kotlinx.coroutines.withContext(Dispatchers.IO) { com.handytools.app.SafeBitmap.decode(ctx, u, 1600) }?.let { setPhoto(it) } }
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { b -> if (b != null) setPhoto(b) }
    if (planning) { PlanDialog(p) { msg -> planning = false; if (msg != null) photoNote = msg }; return }
    AlertDialog(onDismissRequest = onClose, title = { Text(p.name) },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // The photo: see it, change it (photos or camera) or take it off.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val img = photo
                    if (img != null) androidx.compose.foundation.Image(img.asImageBitmap(), null, Modifier.size(56.dp).clip(CircleShape).testTag("contact-photo"),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    else Box(Modifier.size(56.dp).clip(CircleShape).background(Handy.palette.accentSoft), contentAlignment = Alignment.Center) { Text(p.initials, fontWeight = FontWeight.Bold) }
                    Column {
                        com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            HChip(t(if (hasPhoto) "Change photo" else "Add photo"), false) { pickPhoto.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                            HChip(t("Camera"), false) { runCatching { takePhoto.launch(null) } }
                        }
                        if (hasPhoto) TextButton({ setPhoto(null) }, Modifier.testTag("contact-photo-remove")) { Text(t("Remove photo"), color = HandyColors.Accent, fontSize = 12.sp) }
                    }
                }
                photoNote?.let { Text("✓ $it", fontSize = 12.sp, color = Color(0xFF16A34A)) }
                HPrimaryButton(t("Plan a call or visit"), Modifier.fillMaxWidth().testTag("plan-contact")) { planning = true }
                if (p.company.isNotEmpty() || p.title.isNotEmpty()) Text(listOf(p.title, p.company).filter { it.isNotEmpty() }.joinToString(" · "), color = Handy.palette.textSecondary)
                p.phones.forEach { ph ->
                    Text(t(ph.label) + ": " + ph.value, color = MaterialTheme.colorScheme.onSurface)
                    com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HChip("Call", false) { go(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + ph.value.filter { it.isDigit() || it == '+' }))) }
                        HChip("Message", false) { go(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + ph.value.filter { it.isDigit() || it == '+' }))) }
                        HChip("Copy", false) { copy(ph.value) }
                    }
                }
                p.emails.forEach { e ->
                    Text(e.value, color = MaterialTheme.colorScheme.onSurface)
                    com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HChip("Email", false) { go(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + e.value))) }
                        HChip("Copy", false) { copy(e.value) }
                    }
                }
                p.addresses.firstOrNull()?.let { a ->
                    Text(a.value.replace("\n", ", "), color = MaterialTheme.colorScheme.onSurface)
                    HChip("Directions", false) { go(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(a.value.replace("\n", ", "))))) }
                }
                p.birthday?.let { b ->
                    val next = ContactBook.nextBirthday(b, LocalDate.now())
                    Text("🎂 " + java.time.MonthDay.of(b.month, b.day).let { md -> java.time.format.DateTimeFormatter.ofPattern("d MMMM").format(md) } +
                        (next?.let { n -> ContactBook.age(b, n)?.let { a -> " · " + t("turns") + " $a" } } ?: ""), color = MaterialTheme.colorScheme.onSurface)
                    val wish = ContactBook.birthdayWish(p, next ?: LocalDate.now())
                    Text(wish, fontSize = 12.sp, color = Handy.palette.textSecondary)
                    com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        p.phones.firstOrNull()?.let { ph ->
                            HChip("Send the wish", false) { go(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + ph.value.filter { it.isDigit() || it == '+' })).putExtra("sms_body", wish)) }
                        }
                        HChip("Copy", false) { copy(wish) }
                    }
                }
                val gs = p.groups.mapNotNull { groups[it] }
                if (gs.isNotEmpty()) Text(t("Groups") + ": " + gs.joinToString(", "), fontSize = 12.sp, color = Handy.palette.textSecondary)
                if (p.account.isNotEmpty()) Text(t("Saved in") + ": " + p.account, fontSize = 12.sp, color = Handy.palette.textSecondary)
            }
        },
        confirmButton = { TextButton({
            val u = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_LOOKUP_URI, p.lookup)
            go(Intent(Intent.ACTION_EDIT).setDataAndType(u, ContactsContract.Contacts.CONTENT_ITEM_TYPE).putExtra("finishActivityOnSaveCompleted", true))
            onClose()
        }) { Text(t("Edit everything in Contacts")) } },
        dismissButton = { TextButton(onClose) { Text(t("Done")) } })
}

/** "Remind me the day before birthdays": the chosen hour, a Test run, and notifications asked for when it's turned on. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Birthdays(people: List<Person>) {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(ContactStore.birthdaysOn(ctx)) }
    var hour by remember { mutableStateOf(ContactStore.birthdayHour(ctx)) }
    var note by remember { mutableStateOf<String?>(null) }
    var notifOff by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> notifOff = !ok }
    val withBday = people.count { it.birthday != null }
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BigToggle(t("Remind me the day before birthdays"), on) { v ->
                on = v; ContactStore.setBirthdays(ctx, v, hour)
                if (v && !Permissions.canPostNotifications(ctx)) { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else notifOff = true }
            }
            Text(t("Uses the birthdays saved in your contacts. You get a nudge the day before, with their number so you can call or text."), fontSize = 12.sp, color = Handy.palette.textSecondary)
            if (withBday == 0) Text(t("None of your contacts has a birthday saved yet. Add one in a contact and it's picked up here."), fontSize = 12.sp, color = Handy.palette.textSecondary)
            if (on) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(8, 9, 12, 18).forEach { h -> HChip(String.format(Locale.getDefault(), "%d:00", h), hour == h) { hour = h; ContactStore.setBirthdays(ctx, true, h) } }
                }
                HSecondaryButton("Test run", Modifier.fillMaxWidth().testTag("birthday-test")) {
                    if (!Permissions.canPostNotifications(ctx)) { notifOff = true; if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS); return@HSecondaryButton }
                    val n = ContactStore.nudge(ctx, test = true)
                    note = if (n > 0) t("Test sent — it's in your notifications now.") else t("No birthdays saved yet, so there's nothing to remind you of.")
                }
            }
            if (notifOff) {
                Text(t("Notifications are off for Tenzy, so the reminder can't show."), fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                TextButton({ runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
                    Text(t("Open notification settings"), color = HandyColors.Accent)
                }
            }
            note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 12.sp, color = HandyColors.Accent) }
        }
    }
}

/** A copy of every contact now, and the weekly copy (the same switch as Settings › Smart autoruns — one schedule). */
@Composable
private fun BackupCard(total: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var weekly by remember { mutableStateOf(Autoruns.plan(ctx, SmartRuns.Kind.CONTACTS_BACKUP).on) }
    var last by remember { mutableStateOf(ContactsBackup.copies(ctx).firstOrNull()) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BigToggle(t("Back up every week"), weekly) { v ->
                weekly = v
                Autoruns.setPlan(ctx, SmartRuns.Kind.CONTACTS_BACKUP, Autoruns.plan(ctx, SmartRuns.Kind.CONTACTS_BACKUP).copy(on = v))
            }
            Text(t("Keeps a dated copy on your phone each week and tells you if anyone has disappeared since the last copy — one tap brings them back."),
                fontSize = 12.sp, color = Handy.palette.textSecondary)
            Text(t("Last copy") + ": " + (last?.let { java.text.DateFormat.getDateInstance().format(java.util.Date(it.lastModified())) } ?: t("never")), fontSize = 12.sp, color = Handy.palette.textSecondary)
            if (busy) WorkProgress("Backing up your contacts…")
            HPrimaryButton(t("Back up all") + " $total " + t("contacts now"), Modifier.fillMaxWidth().testTag("backup-now"), enabled = !busy) {
                busy = true
                scope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { ContactsBackup.make(ctx) }.getOrNull() }
                    busy = false
                    if (r == null) note = t("Couldn't back up your contacts. Try again.")
                    else { last = r.file; note = "${r.count} " + t("contacts backed up") + (if (r.gone.isNotEmpty()) " · " + ContactsBackup.notice(r.gone.size) else "") }
                }
            }
            last?.let { f ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HSecondaryButton("Save to a cloud drive", Modifier.weight(1f)) { Share.file(ctx, f, "text/x-vcard") }
                    HSecondaryButton("Email a copy", Modifier.weight(1f)) {
                        if (!Share.sendTo(ctx, "mail", emptyList(), t("My contacts backup"), t("Attached is a backup of my contacts (.vcf). Keep it somewhere safe."), listOf(f), "text/x-vcard"))
                            Share.file(ctx, f, "text/x-vcard")
                    }
                }
            }
            note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 12.sp, color = HandyColors.Accent) }
        }
    }
}


/** Add the ticked people to a group, or make a new group for them (the iPhone's GroupPickerView). */
@Composable
private fun GroupDialog(people: List<Person>, groups: Map<String, String>, onClose: () -> Unit, onDone: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun finish(gid: String, title: String) {
        busy = true
        scope.launch {
            val failed = kotlinx.coroutines.withContext(Dispatchers.IO) { ContactPlans.addToGroup(ctx, people, gid) }
            busy = false
            val added = people.size - failed
            onDone("$added " + t("added to") + " $title" + (if (failed > 0) " · $failed " + t("are saved in another account, so they can't join it") else ""))
        }
    }
    AlertDialog(onDismissRequest = onClose, title = { Text(t("Group") + " ${people.size}") },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().testTag("group-new-name"), singleLine = true,
                    label = { Text(t("New group name (e.g. Soccer parents)")) })
                HPrimaryButton(t("Make the group and add them"), Modifier.fillMaxWidth().testTag("group-make"), enabled = name.isNotBlank() && !busy) {
                    val n = name.trim()
                    scope.launch {
                        val gid = kotlinx.coroutines.withContext(Dispatchers.IO) { ContactPlans.makeGroup(ctx, n, people) }
                        if (gid == null) problem = t("This account doesn't allow new groups. Try a Google contact.") else finish(gid, n)
                    }
                }
                if (groups.isNotEmpty()) {
                    Text(t("Add to a group"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    groups.forEach { (id, title) -> HSecondaryButton(title, Modifier.fillMaxWidth(), enabled = !busy) { finish(id, title) } }
                    Text(t("A group belongs to one account (Google, the phone…). People saved in another account can't join it."), fontSize = 11.sp, color = Handy.palette.textSecondary)
                }
                problem?.let { Text(com.handytools.app.I18n.t(it), fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                if (busy) WorkProgress("Adding them…")
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onClose) { Text(t("Close")) } })
}

/**
 * "Call my doctor at 8 tomorrow" (the iPhone's PlanContactView): what, when, how early to be reminded and a note; for a
 * visit, the drive from here and a "leave now" alert. Set it up books the alerts (asking for notifications first),
 * offers the calendar's own new-event screen, then a Test run shows the exact alerts.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlanDialog(p: Person, onClose: (String?) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf(ContactBook.PlanKind.CALL) }
    var start by remember { mutableStateOf(java.time.LocalDateTime.now().plusHours(1).withSecond(0).withNano(0)) }
    var before by remember { mutableStateOf(0) }
    var note by remember { mutableStateOf("") }
    var travel by remember { mutableStateOf<Int?>(null) }
    var finding by remember { mutableStateOf(false) }
    var noFix by remember { mutableStateOf(false) }
    var calendar by remember { mutableStateOf(true) }
    var setup by remember { mutableStateOf<ContactPlans.Setup?>(null) }
    var notifOff by remember { mutableStateOf(false) }
    val address = p.addresses.firstOrNull()?.value?.replace("\n", ", ")
    val clock = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM, h:mm a")
    val hm = java.time.format.DateTimeFormatter.ofPattern("h:mm a")
    fun findTravel() {
        val a = address ?: return
        finding = true; noFix = false
        scope.launch {
            travel = kotlinx.coroutines.withContext(Dispatchers.IO) { ContactPlans.driveMinutes(ctx, a) }
            noFix = travel == null; finding = false
        }
    }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { findTravel() }
    fun book() {
        setup = ContactPlans.schedule(ctx, p, kind, start, before, note, if (kind == ContactBook.PlanKind.CALL) null else travel)
        if (calendar) runCatching { ctx.startActivity(ContactPlans.calendarIntent(p, kind, start, note)) }
    }
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> notifOff = !ok; if (ok) book() }
    AlertDialog(onDismissRequest = { onClose(null) }, title = { Text(t("Plan with") + " " + p.given.ifEmpty { p.name }) },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ContactBook.PlanKind.values().forEach { k -> HChip(t(k.title), kind == k) {
                        kind = k; if (k != ContactBook.PlanKind.CALL && travel == null && address != null) askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    } }
                }
                HSecondaryButton(t("When") + ": " + clock.format(start), Modifier.fillMaxWidth().testTag("plan-when")) {
                    android.app.DatePickerDialog(ctx, { _, y, m, d ->
                        android.app.TimePickerDialog(ctx, { _, h, min -> start = java.time.LocalDateTime.of(y, m + 1, d, h, min) }, start.hour, start.minute, false).show()
                    }, start.year, start.monthValue - 1, start.dayOfMonth).apply { datePicker.minDate = System.currentTimeMillis() - 1000 }.show()
                }
                Text(t("Remind me"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "At the time", 10 to "10 min before", 30 to "30 min before", 60 to "1 hour before", 1440 to "1 day before").forEach { (m, label) ->
                        HChip(t(label), before == m) { before = m }
                    }
                }
                OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(t("Note (e.g. ask about test results)")) })
                Text(t("The alert shows their number and address, with Call and Directions buttons right on it."), fontSize = 11.sp, color = Handy.palette.textSecondary)
                if (kind != ContactBook.PlanKind.CALL) {
                    Text(t("Getting there"), fontWeight = FontWeight.SemiBold)
                    if (address == null) Text(t("No address saved for this contact. Add one with Edit everything in Contacts to get a \"leave now\" alert and directions."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    else {
                        Text(address, fontSize = 12.sp)
                        val tr = travel
                        when {
                            finding -> WorkProgress("Working out the drive…")
                            tr != null -> {
                                Text(t("About") + " $tr " + t("min drive from here (an estimate) — you'll get a \"leave now\" alert"), fontSize = 12.sp, modifier = Modifier.testTag("plan-drive"))
                                ContactBook.leaveBy(start, tr)?.let { Text(t("Leave by") + " " + hm.format(it), fontWeight = FontWeight.SemiBold) }
                            }
                            else -> {
                                TextButton({ askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }) { Text(t("Work out the drive time"), color = HandyColors.Accent) }
                                if (noFix) Text(t("Tenzy couldn't time the drive (location is off or the address wasn't found). You'll still get the reminder."), fontSize = 11.sp, color = Handy.palette.textSecondary)
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Switch(calendar, { calendar = it }, Modifier.testTag("plan-calendar"))
                    Text("  " + t("Also add it to my calendar"), fontSize = 13.sp)
                }
                HPrimaryButton(t("Set it up"), Modifier.fillMaxWidth().testTag("plan-setup")) {
                    if (Permissions.canPostNotifications(ctx)) { notifOff = false; book() }
                    else if (Build.VERSION.SDK_INT >= 33) askNotif.launch(Manifest.permission.POST_NOTIFICATIONS) else notifOff = true
                }
                if (notifOff) TextButton({ runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
                    Text(t("Notifications are off for Tenzy. Turn them on to get this alert."), color = HandyColors.Accent, fontSize = 12.sp)
                }
                setup?.let { su ->
                    Text("🔔 " + t("Reminder:") + " " + clock.format(su.reminderAt), fontSize = 12.sp, modifier = Modifier.testTag("plan-reminder"))
                    su.leaveAt?.let { Text("🚗 " + t("Leave now alert:") + " " + hm.format(it), fontSize = 12.sp) }
                    HSecondaryButton(t("Test run — send me these alerts now"), Modifier.fillMaxWidth().testTag("plan-test")) {
                        ContactPlans.testRun(ctx, p, kind, start, note, if (kind == ContactBook.PlanKind.CALL) null else travel)
                    }
                }
            }
        },
        confirmButton = { TextButton({ onClose(setup?.let { t("Set") + ": " + t(kind.title).lowercase() + " " + p.name + " " + clock.format(start) + "." }) }) { Text(t("Done")) } },
        dismissButton = {})
}
