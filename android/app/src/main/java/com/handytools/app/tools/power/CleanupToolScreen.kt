package com.handytools.app.tools.power

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.handytools.app.tools.Share
import com.handytools.app.tools.contacts.ContactRec
import com.handytools.app.tools.contacts.ContactsEngine
import com.handytools.app.tools.contacts.ContactsReport
import com.handytools.app.ui.EmptyState
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HCompactButton
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HandyHaptics
import com.handytools.app.ui.HandyTokens
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PermissionCard
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val GRID_CAP = 300

/** Clean Up — free space (photos/videos → recoverable Trash) and tidy contacts. Nothing is deleted outright. */
@Composable
fun CleanupToolScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var quickSort by remember { mutableStateOf(false) }
    var similar by remember { mutableStateOf(false) }
    val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    // ---- photo/video permission
    val mediaPerms = remember {
        when {
            Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
            Build.VERSION.SDK_INT >= 29 -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
    fun hasMedia() = ContextCompat.checkSelfPermission(ctx, mediaPerms[0]) == PackageManager.PERMISSION_GRANTED
    /** Another page may have asked for photos only (the receipts autorun does): then videos are asked for too, and never called checked when they weren't. */
    fun hasVideos() = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
    var videosSeen by remember { mutableStateOf(hasVideos()) }
    var mediaGranted by remember { mutableStateOf(hasMedia()) }
    var mediaDenied by remember { mutableStateOf(false) }
    val mediaLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { mediaGranted = hasMedia(); videosSeen = hasVideos(); if (!mediaGranted) mediaDenied = true }
    val settingsIntent = remember { Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")) }

    // ---- scan state
    var scanning by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf(0f) }
    var scan by remember { mutableStateOf<CleanScan?>(null) }
    var scanFailed by remember { mutableStateOf(false) }
    var comeBack by remember { mutableStateOf<com.handytools.app.tools.reclaim.Resume.Was?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var reviewing by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(setOf<Uri>()) }
    var status by remember { mutableStateOf<String?>(null) }
    val sessionTrash = remember { mutableStateListOf<CleanItem>() }
    var systemTrash by remember { mutableStateOf<List<CleanItem>>(emptyList()) }
    var pending by remember { mutableStateOf<List<CleanItem>>(emptyList()) }
    var confirmPurge by remember { mutableStateOf(false) }

    fun refreshTrash() {
        scope.launch {
            systemTrash = withContext(Dispatchers.IO) {
                if (modern) CleanupEngine.systemTrash(ctx)
                else CleanupEngine.legacyRecords(ctx).map { CleanItem(Uri.fromFile(java.io.File(it.trashed)), it.name, it.size, it.isVideo) }
            }
        }
    }
    LaunchedEffect(mediaGranted) { if (mediaGranted) refreshTrash(); if (mediaGranted && !videosSeen) mediaLauncher.launch(mediaPerms) }

    fun runScan() {
        if (scanning) return
        scanning = true; scanFailed = false; progress = 0f; phase = "Starting…"; reviewing = null
        scope.launch {
            val r = runCatching {
                withContext(Dispatchers.IO) { CleanupEngine.scan(ctx) { p, f -> scope.launch { phase = p; progress = f } } }
            }.getOrNull()
            scan = r; scanFailed = r == null; scanning = false; tick++
            // Back after Android ended the app: the list that was open, with its ticks.
            comeBack?.let { w -> comeBack = null; if (r != null) { tab = w.tab; val c = w.open?.let { id -> r.categories.firstOrNull { it.id == id } }
                if (c != null) { reviewing = c.id; selected = com.handytools.app.tools.reclaim.Resume.ticks(w.ticked, c.items.map { it.uri.toString() }).map(Uri::parse).toSet() } } }
        }
    }
    // Android ends the app when a permission is changed in Settings: where they were is kept and brought back (25 Dec).
    val memo = remember { ctx.getSharedPreferences("resume", 0) }
    LaunchedEffect(Unit) {
        com.handytools.app.tools.reclaim.Resume.read(memo.getString("cleanup", null), System.currentTimeMillis())?.takeIf { it.stage == "scanned" }?.let { w ->
            tab = w.tab; if (scan == null && hasMedia()) { comeBack = w; runScan() } }
    }
    // Left on purpose (closed, back, another tool): nothing to bring back next time. Only Android ending the app keeps the note.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (com.handytools.app.tools.hostActivity(ctx)?.isChangingConfigurations != true) memo.edit().remove("cleanup").apply() } }
    LaunchedEffect(scan != null, tab, reviewing, selected) {
        if (scan != null && !scanning) memo.edit().putString("cleanup", com.handytools.app.tools.reclaim.Resume.write(com.handytools.app.tools.reclaim.Resume.Was("scanned", tab,
            reviewing?.takeIf { it != "biggest" }, selected.map { it.toString() }, System.currentTimeMillis()))).apply()
    }

    // "Free 1 GB": the biggest things, shown to be looked through before anything goes.
    var biggest by remember { mutableStateOf<CleanCategory?>(null) }
    fun category(id: String): CleanCategory? = if (id == "biggest") biggest else scan?.categories?.firstOrNull { it.id == id }

    fun applyTrashed(items: List<CleanItem>) {
        if (items.isEmpty()) return
        val uris = items.map { it.uri }.toHashSet()
        scan?.categories?.forEach { c ->
            var kept = c.items.filter { it.uri !in uris }
            // In grouped categories (duplicates / look-alikes) a group left with only one photo is no
            // longer a duplicate of anything — drop the leftover so it doesn't linger as a false match.
            if (c.grouped) {
                val counts = kept.groupBy { it.group }.mapValues { it.value.size }
                kept = kept.filter { (counts[it.group] ?: 0) >= 2 }
            }
            c.items = kept
        }
        sessionTrash.addAll(items)
        PeopleScan.forget(uris)
        selected = selected - uris
        status = com.handytools.app.I18n.f("%@ moved to Trash · %@ freed", items.size, CleanupEngine.human(items.sumOf { it.size }))
        // Screenshots stay open after a delete so every tab (All / No people / People) shows what's left.
        if (reviewing != "shots") reviewing = null
        tick++
        HandyHaptics.success(ctx)
        refreshTrash()
    }

    val trashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) applyTrashed(pending) else status = "Nothing moved — you can try again any time."
        pending = emptyList()
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) { status = "Restored"; sessionTrash.clear(); refreshTrash(); if (scan != null) runScan() }
    }
    val purgeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) { status = "Deleted forever"; sessionTrash.clear(); refreshTrash() }
    }

    // Sets that would be left with no copy at all: asked about first. Every delete on this page goes through here.
    var wiping by remember { mutableStateOf<List<CleanItem>>(emptyList()) }
    fun moveToTrash(everyCopy: Boolean = false) {
        val cat = category(reviewing ?: return) ?: return
        val items = cat.items.filter { it.uri in selected }
        if (items.isEmpty()) return
        val sets = scan?.sets.orEmpty().map { s -> s.map { it.uri } }
        if (!everyCopy && KeepOne.wiped(sets, items.map { it.uri }).isNotEmpty()) { wiping = items; return }
        val sender = CleanupEngine.trashRequest(ctx, items.map { it.uri }, true)
        if (sender != null) { pending = items; trashLauncher.launch(IntentSenderRequest.Builder(sender).build()) }
        else scope.launch {
            val moved = withContext(Dispatchers.IO) { CleanupEngine.legacyTrash(ctx, items) }
            val went = moved.mapNotNull { it.uri }.toHashSet()
            applyTrashed(items.filter { it.uri in went })
            if (moved.isEmpty()) status = "Couldn't move those — storage permission may be missing."
        }
    }

    // Free 1 GB: the biggest things across every category, ticked and shown, one of each set of copies kept.
    fun freeBiggest() {
        val items = CleanupEngine.pickBiggest(scan ?: return)
        if (items.isEmpty()) return
        biggest = CleanCategory("biggest", "Free 1 GB", false, items); selected = items.map { it.uri }.toSet(); reviewing = "biggest"; status = null
    }

    val trashAll = (sessionTrash + systemTrash).distinctBy { it.uri.toString() }
    fun restoreAll() {
        if (modern) {
            val sender = CleanupEngine.trashRequest(ctx, trashAll.map { it.uri }, false) ?: return
            restoreLauncher.launch(IntentSenderRequest.Builder(sender).build())
        } else scope.launch {
            val n = withContext(Dispatchers.IO) { CleanupEngine.legacyRestoreAll(ctx) }
            status = "$n restored"; sessionTrash.clear(); refreshTrash()
        }
    }
    fun purgeAll() {
        if (modern) {
            val sender = CleanupEngine.deleteRequest(ctx, trashAll.map { it.uri }) ?: return
            purgeLauncher.launch(IntentSenderRequest.Builder(sender).build())
        } else scope.launch {
            val n = withContext(Dispatchers.IO) { CleanupEngine.legacyDeleteAll(ctx) }
            status = com.handytools.app.I18n.f("%@ deleted · %@ freed", n, CleanupEngine.human(trashAll.sumOf { it.size })); sessionTrash.clear(); refreshTrash()
        }
    }

    // ---- contacts
    fun hasContacts() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    var contactsGranted by remember { mutableStateOf(hasContacts()) }
    var contactsDenied by remember { mutableStateOf(false) }
    val contactsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { contactsGranted = hasContacts(); if (!contactsGranted) contactsDenied = true }
    // Test report TZ-01: permission granted in Android Settings, then Back — re-check on return so Scan unlocks at once.
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        videosSeen = hasVideos(); if (hasMedia()) { mediaGranted = true; mediaDenied = false }
        if (hasContacts()) { contactsGranted = true; contactsDenied = false }
    }
    var cReport by remember { mutableStateOf<ContactsReport?>(null) }
    var cSources by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
    var cBusy by remember { mutableStateOf(false) }
    var cNote by remember { mutableStateOf<String?>(null) }
    var dismissed by remember { mutableStateOf(setOf<String>()) }
    var confirmEmpty by remember { mutableStateOf(false) }
    fun groupKey(g: List<ContactRec>) = g.map { it.contactId }.sorted().joinToString(",")

    fun scanContacts() {
        cBusy = true
        scope.launch {
            val r = runCatching { withContext(Dispatchers.IO) { ContactsEngine.scan(ctx) } }.getOrNull()
            cSources = if (r == null) emptyMap() else withContext(Dispatchers.IO) { r.duplicateGroups.associate { g -> groupKey(g) to CleanupEngine.sources(ctx, g) } }
            cReport = r; cBusy = false
            if (r == null) cNote = com.handytools.app.I18n.t("Couldn't read contacts.")
        }
    }
    LaunchedEffect(contactsGranted, tab) { if (tab == 1 && contactsGranted && cReport == null && !cBusy) scanContacts() }

    // ------------------------------------------------------------------------------------------ UI
    if (quickSort) { androidx.activity.compose.BackHandler { quickSort = false }; QuickSortScreen { quickSort = false }; return }
    if (similar) { com.handytools.app.tools.shots.SimilarShotsScreen { similar = false }; return }
    androidx.activity.compose.BackHandler(reviewing != null) { reviewing = null }
    val trashCount = trashAll.size
    val tabs = listOf("Space", "Contacts", if (trashCount > 0) "Trash ($trashCount)" else "Trash")

    PowerToolPage("cleanup", tabs = tabs, selected = tab, onTab = { tab = it }, compactHeader = reviewing != null) {
        val openReclaim = com.handytools.app.LocalOpenTool.current
        when (tab) {
            0 -> SpaceTab(
                mediaGranted, mediaDenied, settingsIntent, { mediaLauncher.launch(mediaPerms) },
                scanning, phase, progress, scan, scanFailed, tick, reviewing?.let { category(it) }, selected, status,
                videosSeen = videosSeen, onVideos = { runCatching { ctx.startActivity(settingsIntent) } },
                onScan = { runScan() }, onReview = { id -> reviewing = id; selected = category(id)?.suggested?.map { it.uri }?.toSet() ?: emptySet(); status = null },
                onSelect = { sel -> selected = sel }, onSet = { u, on -> selected = if (on) selected + u else selected - u }, onBack = { reviewing = null }, onTrash = { moveToTrash() },
                onFreeBiggest = { freeBiggest() }, onQuickSort = { quickSort = true }, onSimilar = { similar = true }
            )
            1 -> ContactsTab(
                contactsGranted, contactsDenied, settingsIntent, { contactsLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)) },
                cReport, cSources, cBusy, cNote, dismissed,
                onMerge = { g -> cBusy = true; scope.launch { runCatching { withContext(Dispatchers.IO) { ContactsEngine.merge(ctx, g) } }; cNote = "Merged · ${g.firstOrNull { it.hasName }?.name ?: "contact"}"; HandyHaptics.success(ctx); scanContacts() } },
                onKeep = { g -> dismissed = dismissed + groupKey(g) },
                onRemoveEmpty = { confirmEmpty = true }, onRescan = { scanContacts() }
            )
            else -> TrashTab(trashAll, modern, status, onRestore = { restoreAll() }, onPurge = { confirmPurge = true })
        }
        if (tab == 0 && reviewing == null) {
            Spacer(Modifier.height(12.dp))
            HSecondaryButton(com.handytools.app.I18n.t("Free up space in bulk (photos + videos)")) { openReclaim?.invoke("reclaim") }
        }
    }

    if (wiping.isNotEmpty()) {
        val sets = scan?.sets.orEmpty(); val n = KeepOne.wiped(sets.map { s -> s.map { it.uri } }, wiping.map { it.uri }).size
        AlertDialog(
            onDismissRequest = { wiping = emptyList() }, modifier = Modifier.testTag("clean-every-copy"),
            title = { Text(com.handytools.app.I18n.t("Delete every copy?")) },
            text = { Text(if (n == 1) com.handytools.app.I18n.t("You ticked every copy of one picture. None would be left.") else com.handytools.app.I18n.f("You ticked every copy of %@ pictures. None of them would be left.", n)) },
            confirmButton = { TextButton(onClick = { selected = KeepOne.spare(sets, wiping) { it.size }.map { it.uri }.toSet(); wiping = emptyList(); moveToTrash() }) { Text(com.handytools.app.I18n.t("Keep one of each")) } },
            dismissButton = { TextButton(onClick = { wiping = emptyList(); moveToTrash(everyCopy = true) }) { Text(com.handytools.app.I18n.t("Delete every copy"), color = HandyColors.Danger) } },
        )
    }
    if (confirmPurge) {
        AlertDialog(
            onDismissRequest = { confirmPurge = false },
            title = { Text(com.handytools.app.I18n.f("Delete %@ items forever?", trashAll.size)) },
            text = { Text(com.handytools.app.I18n.f("This can't be undone. %@ will be freed.", CleanupEngine.human(trashAll.sumOf { it.size }))) },
            confirmButton = { TextButton(onClick = { confirmPurge = false; purgeAll() }) { Text(com.handytools.app.I18n.t("Delete forever"), color = HandyColors.Danger) } },
            dismissButton = { TextButton(onClick = { confirmPurge = false }) { Text(com.handytools.app.I18n.t("Keep in Trash")) } }
        )
    }
    if (confirmEmpty) {
        val empties = cReport?.incomplete?.filter { !it.hasName && !it.hasNumber } ?: emptyList()
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text(com.handytools.app.I18n.f("Remove %@ empty contacts?", empties.size)) },
            text = { Text(com.handytools.app.I18n.t("They have no name and no number, so there's nothing to recover — contacts don't have a Trash. Back up first if you'd like a copy.")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmEmpty = false; cBusy = true
                    scope.launch { val n = withContext(Dispatchers.IO) { CleanupEngine.deleteEmpty(ctx, empties) }; cNote = com.handytools.app.I18n.f("Empty contacts removed: %@", n); scanContacts() }
                }) { Text(com.handytools.app.I18n.t("Remove"), color = HandyColors.Danger) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { scope.launch { val f = runCatching { withContext(Dispatchers.IO) { ContactsEngine.exportVcf(ctx) } }.getOrNull(); if (f != null) Share.file(ctx, f, "text/x-vcard") } }) { Text(com.handytools.app.I18n.t("Back up (.vcf)")) }
                    TextButton(onClick = { confirmEmpty = false }) { Text(com.handytools.app.I18n.t("Cancel")) }
                }
            }
        )
    }
}

// ------------------------------------------------------------------------------------------ Space

@Composable
private fun SpaceTab(
    granted: Boolean, denied: Boolean, settingsIntent: Intent, onAsk: () -> Unit,
    scanning: Boolean, phase: String, progress: Float, scan: CleanScan?, scanFailed: Boolean, tick: Int,
    cat: CleanCategory?, selected: Set<Uri>, status: String?,
    onScan: () -> Unit, onReview: (String) -> Unit, onSelect: (Set<Uri>) -> Unit, onSet: (Uri, Boolean) -> Unit, onBack: () -> Unit, onTrash: () -> Unit,
    onFreeBiggest: () -> Unit = {}, onQuickSort: () -> Unit = {}, onSimilar: () -> Unit = {}, videosSeen: Boolean = true, onVideos: () -> Unit = {},
) {
    if (!granted) {
        if (denied) PermissionCard("Photos & videos", com.handytools.app.I18n.t("Tenzy needs to see your photos and videos to find what you can free up."), false, settingsIntent, "Open settings", com.handytools.app.I18n.t("Scanned on this phone only — nothing is uploaded."))
        else AskCard("Photos & videos", com.handytools.app.I18n.t("Tenzy needs to see your photos and videos to find what you can free up."), com.handytools.app.I18n.t("Scanned on this phone only — nothing is uploaded."), onAsk)
    }
    if (cat == null) {
        val reclaim = scan?.categories?.sumOf { it.bytes } ?: 0L
        Spacer(Modifier.height(12.dp))
        if (scan != null) Text(com.handytools.app.I18n.f("Up to %@", CleanupEngine.human(reclaim)), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Text(
            when {
                scanning -> com.handytools.app.I18n.t(phase)
                scan != null && !videosSeen -> com.handytools.app.I18n.f("Checked all %@ photos for copies. Videos weren't checked: Tenzy isn't allowed to see them.", scan.photos)
                scan != null -> com.handytools.app.I18n.f("Checked all %@ photos and %@ videos for copies.", scan.photos, scan.videos)
                scanFailed -> com.handytools.app.I18n.t("Couldn't scan. Check photo access and try again.")
                else -> com.handytools.app.I18n.t("Tap Scan to find what you can free up.")
            },
            style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp)
        )
        if (scan != null && !scanning && !videosSeen) HSecondaryButton("Open settings", Modifier.fillMaxWidth().padding(bottom = 8.dp)) { onVideos() }
        if (scanning) { com.handytools.app.ui.ThinBar(progress = { progress }, modifier = Modifier.fillMaxWidth()); Spacer(Modifier.height(12.dp)) }
        HPrimaryButton(if (scanning) "Scanning…" else if (scan != null) "Rescan" else "Scan photos & videos", enabled = granted && !scanning) { onScan() }
        status?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodyMedium, color = HandyColors.Success, modifier = Modifier.padding(top = 10.dp)) }
        if (scan != null) {
            Spacer(Modifier.height(8.dp))
            if (reclaim >= 1_000_000_000L) {
                HSecondaryButton(com.handytools.app.I18n.t("Free 1 GB — the biggest first"), Modifier.fillMaxWidth()) { onFreeBiggest() }
                Spacer(Modifier.height(8.dp))
            }
            val cats = scan.categories
            if (tick >= 0 && cats.all { it.items.isEmpty() }) EmptyState(Icons.Outlined.Photo, com.handytools.app.I18n.t("Nothing to clean — your photos are tidy."))
            cats.forEach { c ->
                if (c.items.isEmpty()) return@forEach
                HCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Handy.palette.accentSoft), contentAlignment = Alignment.Center) {
                            Icon(if (c.id == "videos") Icons.Outlined.Videocam else Icons.Outlined.Photo, null, tint = HandyColors.Accent)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.title, style = MaterialTheme.typography.titleMedium)
                            Text((if (c.grouped) com.handytools.app.I18n.f("%@ extra copies, one of each kept", c.spare.size) else com.handytools.app.I18n.f("%@ items", c.items.size)) + " · ${CleanupEngine.human(c.bytes)}", style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                        }
                        Box(Modifier.testTag("clean-review-${c.id}")) { HChip("Review", false) { onReview(c.id) } }
                    }
                }
            }
        }
        if (granted) MoreWaysToTidy(onQuickSort, onSimilar)
    } else if (cat.id == "shots") {
        ShotsReview(cat.items, selected, onSelect, onSet, onTrash, onBack)
    } else {
        val items = cat.items
        val sel = items.filter { it.uri in selected }
        SectionLabel(if (cat.grouped) com.handytools.app.I18n.f("%@ copies · keep one of each", items.size) else "${cat.title} · ${items.size}")
        NoteText(if (cat.grouped) "The extra copies are ticked. The one without a tick stays." else if (cat.id == "biggest") "These are ticked. Tap any you want to keep." else "Tick what can go. Hold one and slide to tick a whole run.")
        com.handytools.app.ui.ChipFlow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            HChip("Select all", false) { onSelect(items.map { it.uri }.toSet()) }
            HChip("Keep all", false) { onSelect(emptySet()) }
            if (cat.grouped) HChip("Keep one of each", false) { onSelect(cat.suggested.map { it.uri }.toSet()) }
        }
        Spacer(Modifier.height(10.dp))
        ThumbGrid(items.take(GRID_CAP), selected, cat.grouped, onSet) { uri -> onSelect(if (uri in selected) selected - uri else selected + uri) }
        if (cat.id == "blurry" && CleanupEngine.looked > 0) NoteText(com.handytools.app.I18n.f("Only your newest %@ photos were looked at for this.", CleanupEngine.looked))
        if (items.size > GRID_CAP) NoteText(com.handytools.app.I18n.f("Showing the first %@ of %@; Select all still covers every one.", GRID_CAP, items.size))
        Spacer(Modifier.height(12.dp))
        HPrimaryButton(if (sel.isEmpty()) "Nothing selected" else com.handytools.app.I18n.f("Move %@ to Trash · frees %@", sel.size, CleanupEngine.human(sel.sumOf { it.size })), enabled = sel.isNotEmpty(), icon = Icons.Outlined.Delete, modifier = Modifier.testTag("clean-trash")) { onTrash() }
        Spacer(Modifier.height(8.dp))
        HSecondaryButton("← Back to categories") { onBack() }
    }
    NoteText(com.handytools.app.I18n.t("Nothing is deleted outright — everything goes to a recoverable Trash. Files are shown in full so you can review before you act."))
}

/** "Notify me when it's time to clean" — a daily nudge once screenshots pile past a number you pick, with a Test run. */
@Composable
private fun CleanNotifyCard() {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(CleanReminder.on(ctx)) }
    var limit by remember { mutableIntStateOf(CleanReminder.limit(ctx)) }
    var custom by remember { mutableStateOf("") }
    HCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(com.handytools.app.I18n.t("Notify me when it's time to clean"), style = MaterialTheme.typography.titleMedium)
            Text(com.handytools.app.I18n.t("A daily check — a nudge when your screenshots pile up."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HChip(if (on) com.handytools.app.I18n.t("On") else com.handytools.app.I18n.t("Off"), on, leading = null) {
                    on = !on; CleanReminder.set(ctx, on, limit)
                }
            }
            if (on) {
                Spacer(Modifier.height(8.dp))
                SectionLabel(com.handytools.app.I18n.t("Nudge me after"))
                com.handytools.app.ui.ChipFlow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(100, 300, 500).forEach { v -> HChip("$v", limit == v && custom.isEmpty()) { custom = ""; limit = v; CleanReminder.set(ctx, true, v) } }
                }
                OutlinedTextField(
                    value = custom, onValueChange = { t -> custom = t.filter(Char::isDigit).take(5); custom.toIntOrNull()?.takeIf { it > 0 }?.let { limit = it; CleanReminder.set(ctx, true, it) } },
                    label = { Text(com.handytools.app.I18n.t("Or type a number")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("clean-notify-limit")
                )
                Spacer(Modifier.height(6.dp))
                HSecondaryButton(com.handytools.app.I18n.t("Send me a test"), Modifier.testTag("clean-notify-test")) {
                    CleanReminder.post(ctx, maxOf(limit, CleanupEngine.screenshotCount(ctx)), limit, test = true)
                }
            }
        }
    }
}

@Composable
private fun ThumbGrid(items: List<CleanItem>, selected: Set<Uri>, grouped: Boolean, onSet: (Uri, Boolean) -> Unit, onToggle: (Uri) -> Unit) {
    // Hold a picture and slide across others to select (or un-select) them all in one stroke, like the iPhone.
    val bounds = remember { mutableMapOf<Uri, Rect>() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val nowSelected by rememberUpdatedState(selected)
    val nowSet by rememberUpdatedState(onSet)
    val nowItems by rememberUpdatedState(items)
    fun hit(p: Offset): Uri? { val g = p + origin; return nowItems.firstOrNull { bounds[it.uri]?.contains(g) == true }?.uri }
    Column(Modifier.onGloballyPositioned { origin = it.positionInRoot() }.pointerInput(Unit) {
        var mode = true
        detectDragGesturesAfterLongPress(
            onDragStart = { p -> hit(p)?.let { u -> mode = u !in nowSelected; nowSet(u, mode) } },
            onDrag = { change, _ -> change.consume(); hit(change.position)?.let { u -> nowSet(u, mode) } },
        )
    }) {
        items.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { item ->
                    Thumb(item, item.uri in selected, grouped, Modifier.weight(1f).onGloballyPositioned { bounds[item.uri] = it.boundsInRoot() }) { onToggle(item.uri) }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Screenshots: All / No people / People tabs, with everything older than the newest N already selected. */
@Composable
private fun ShotsReview(all: List<CleanItem>, selected: Set<Uri>, onSelect: (Set<Uri>) -> Unit, onSet: (Uri, Boolean) -> Unit, onTrash: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val people = remember { mutableStateMapOf<Uri, Boolean>().also { m -> all.forEach { i -> PeopleScan.cached(i.uri)?.let { m[i.uri] = it } } } }
    var checked by remember { mutableIntStateOf(all.count { it.uri in people }) }
    var finished by remember { mutableStateOf(false) }
    var view by remember { mutableStateOf(ShotView.ALL) }
    var keep by remember { mutableIntStateOf(100) }
    var custom by remember { mutableStateOf("") }
    // A picture that can't be read never gets an answer, so "checking" ends when the scan does, not when every answer is in.
    val checking = !finished && all.any { it.uri !in people.keys }

    // Check each screenshot once, on the phone; tabs fill in as answers land.
    LaunchedEffect(all.size) {
        val todo = all.map { it.uri }.filter { it !in people }
        finished = false
        if (todo.isNotEmpty()) PeopleScan.scan(ctx, todo, { checked = all.size - (todo.size - it).coerceAtLeast(0) }) { u, r -> people[u] = r }
        finished = true
    }

    val shown = ShotSelection.shown(all, view) { people[it.uri] }
    val noPeople = ShotSelection.shown(all, ShotView.NO_PEOPLE) { people[it.uri] }.size
    val withPeople = ShotSelection.shown(all, ShotView.PEOPLE) { people[it.uri] }.size
    // Preselect the older ones again whenever the tab, the number to keep, the list, or the people answers change.
    val settled = !checking; val unread = if (settled) all.count { it.uri !in people.keys } else 0
    fun looked(l: List<CleanItem>) = ShotSelection.looked(l) { people[it.uri] }.map { it.uri }.toSet()
    LaunchedEffect(view, keep, all.size, settled) { if (settled) onSelect(looked(ShotSelection.olderThanNewest(shown, keep))) }

    val sel = shown.filter { it.uri in selected }
    SectionLabel("Screenshots · ${all.size}" + if (sel.isEmpty() || sel.map { it.uri }.toSet() != looked(ShotSelection.olderThanNewest(shown, keep))) "" else " — the older ones are already selected")
    if (unread > 0) NoteText(com.handytools.app.I18n.fmt("%d couldn't be opened, so they aren't selected.", unread))
    com.handytools.app.ui.ChipFlow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        HChip("All ${all.size}", view == ShotView.ALL) { view = ShotView.ALL }
        HChip(com.handytools.app.I18n.f("No people %@", noPeople), view == ShotView.NO_PEOPLE) { view = ShotView.NO_PEOPLE }
        HChip("People $withPeople", view == ShotView.PEOPLE) { view = ShotView.PEOPLE }
    }
    if (checking) {
        Spacer(Modifier.height(6.dp))
        com.handytools.app.ui.ThinBar(progress = { if (all.isEmpty()) 1f else checked.toFloat() / all.size }, modifier = Modifier.fillMaxWidth())
        NoteText(com.handytools.app.I18n.f("Checking for people on this phone · %@ of %@", checked, all.size))
    }
    Spacer(Modifier.height(8.dp))
    SectionLabel("Keep the newest")
    com.handytools.app.ui.ChipFlow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(100, 300, 500).forEach { n -> HChip("$n", keep == n && custom.isEmpty()) { custom = ""; keep = n } }
        HChip("None", keep == 0 && custom.isEmpty()) { custom = ""; keep = 0 }
    }
    OutlinedTextField(
        value = custom, onValueChange = { t -> custom = t.filter(Char::isDigit).take(5); ShotSelection.parseKeep(custom)?.let { keep = it } },
        label = { Text(com.handytools.app.I18n.t("Or type a number")) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
    )
    Spacer(Modifier.height(8.dp))
    com.handytools.app.ui.ChipFlow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        HChip("Select all", false) { onSelect(looked(shown)) }
        HChip("Keep all", false) { onSelect(emptySet()) }
    }
    Spacer(Modifier.height(10.dp))
    if (shown.isEmpty()) NoteText(if (all.isEmpty()) "No screenshots left." else if (checking) "Still checking…" else "Nothing in this tab.")
    ThumbGrid(shown.take(GRID_CAP), selected, false, onSet) { uri -> onSelect(if (uri in selected) selected - uri else selected + uri) }
    if (shown.size > GRID_CAP) NoteText(com.handytools.app.I18n.f("Showing the first %@ of %@; the selection still covers every one.", GRID_CAP, shown.size))
    Spacer(Modifier.height(12.dp))
    HPrimaryButton(if (sel.isEmpty()) "Nothing selected" else com.handytools.app.I18n.f("Move %@ to Trash · frees %@", sel.size, CleanupEngine.human(sel.sumOf { it.size })), enabled = sel.isNotEmpty(), icon = Icons.Outlined.Delete) { onTrash() }
    Spacer(Modifier.height(8.dp))
    HSecondaryButton("← Back to categories") { onBack() }
}

@Composable
private fun Thumb(item: CleanItem, selected: Boolean, grouped: Boolean, modifier: Modifier, onTap: (() -> Unit)?) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, item.uri) { value = withContext(Dispatchers.IO) { CleanupEngine.thumbnail(ctx, item.uri, item.isVideo) } }
    val base = modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surface)
        .border(if (selected) 2.dp else 1.dp, if (selected) HandyColors.Accent else Handy.palette.border, RoundedCornerShape(10.dp))
    // Name the tappable thumbnail on the Box itself: in the loading/failed state its only child is a
    // decorative icon, so without this the selectable tile reads as an unlabeled control.
    val tapMod = if (onTap != null) base.clickable { onTap() }.semantics { contentDescription = item.name + if (selected) ", selected" else "" } else base
    Box(tapMod) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(if (item.isVideo) Icons.Outlined.Videocam else Icons.Outlined.Photo, null, Modifier.align(Alignment.Center).size(28.dp), tint = Handy.palette.textSecondary)
        if (onTap != null) {
            Box(Modifier.padding(6.dp).size(22.dp).clip(CircleShape).background(if (selected) HandyColors.Accent else Color(0x66000000)).align(Alignment.TopStart), contentAlignment = Alignment.Center) {
                if (selected) Icon(Icons.Outlined.Check, null, Modifier.size(14.dp), tint = HandyColors.OnAccent)
            }
        }
        if (grouped && item.group >= 0) ThumbTag("G${item.group + 1}", Modifier.align(Alignment.TopEnd))
        item.why?.let { ThumbTag(it, Modifier.align(Alignment.BottomStart)) }
        ThumbTag(CleanupEngine.human(item.size), Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
private fun ThumbTag(text: String, modifier: Modifier) {
    Text(text, fontSize = 10.sp, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(4.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x99000000)).padding(horizontal = 5.dp, vertical = 2.dp))
}

/** Amber ask-card in the PermissionCard style, but for a runtime permission prompt. */
@Composable
private fun AskCard(title: String, why: String, privacy: String, onAsk: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(bottom = HandyTokens.Space12), shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = Handy.palette.warningSoft), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)) {
        Row(Modifier.padding(HandyTokens.Space16)) {
            Icon(Icons.Outlined.Shield, null, Modifier.size(24.dp), tint = HandyColors.Amber)
            Spacer(Modifier.width(HandyTokens.Space12))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp))
                Spacer(Modifier.height(HandyTokens.Space4))
                Text(why, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp))
                Spacer(Modifier.height(HandyTokens.Space4))
                Text(privacy, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                Spacer(Modifier.height(HandyTokens.Space12))
                HCompactButton("Allow") { onAsk() }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------ Contacts

@Composable
private fun ContactsTab(
    granted: Boolean, denied: Boolean, settingsIntent: Intent, onAsk: () -> Unit,
    report: ContactsReport?, sources: Map<String, List<String>>, busy: Boolean, note: String?, dismissed: Set<String>,
    onMerge: (List<ContactRec>) -> Unit, onKeep: (List<ContactRec>) -> Unit, onRemoveEmpty: () -> Unit, onRescan: () -> Unit,
) {
    if (!granted) {
        if (denied) PermissionCard("Contacts", com.handytools.app.I18n.t("Tenzy needs your contacts to find duplicates and merge them."), false, settingsIntent, "Open settings", com.handytools.app.I18n.t("Read and merged on this phone only."))
        else AskCard("Contacts", com.handytools.app.I18n.t("Tenzy needs your contacts to find duplicates and merge them."), com.handytools.app.I18n.t("Read and merged on this phone only."), onAsk)
        return
    }
    Spacer(Modifier.height(8.dp))
    var transferOpen by remember { mutableStateOf(false) }
    HCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = { transferOpen = true }) {
        Column(Modifier.padding(14.dp)) {
            Text(com.handytools.app.I18n.t("Move contacts between accounts"), style = MaterialTheme.typography.titleMedium)
            Text(com.handytools.app.I18n.t("Google, your phone, Exchange: copy or move in three taps."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
    }
    val nav = com.handytools.app.LocalOpenTool.current
    HCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = { nav?.invoke("details") }) {
        Column(Modifier.padding(14.dp)) {
            Text(com.handytools.app.I18n.t("Ask for details"), style = MaterialTheme.typography.titleMedium)
            Text(com.handytools.app.I18n.t("Send a link; they fill in their birthday, number and more, and Tenzy saves it."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
    }
    if (transferOpen) com.handytools.app.tools.contacts.ContactsTransferDialog(onDismiss = { transferOpen = false }, onChanged = onRescan)
    if (report == null) {
        if (busy) { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()); Text(com.handytools.app.I18n.t("Reading contacts…"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 8.dp)) }
        else HPrimaryButton("Scan my contacts") { onRescan() }
        note?.let { NoteText(it) }
        return
    }
    val groups = report.duplicateGroups.filter { g -> g.map { it.contactId }.sorted().joinToString(",") !in dismissed }
    val noName = report.incomplete.count { !it.hasName && it.hasNumber }
    val noNumber = report.incomplete.count { it.hasName && !it.hasNumber }
    val empties = report.incomplete.count { !it.hasName && !it.hasNumber }
    SectionLabel(com.handytools.app.I18n.f("Likely duplicates: %@ · no name: %@ · no number: %@", groups.size, noName, noNumber))
    note?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodyMedium, color = HandyColors.Success, modifier = Modifier.padding(bottom = 6.dp)) }
    if (groups.isEmpty() && empties == 0) EmptyState(Icons.Outlined.Contacts, com.handytools.app.I18n.t("Contacts are tidy. ✓"), com.handytools.app.I18n.f("%@ contacts, no duplicates found.", report.total))
    groups.forEach { g ->
        val key = g.map { it.contactId }.sorted().joinToString(",")
        HCard(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            Column(Modifier.padding(14.dp)) {
                Text(g.map { it.name.ifBlank { com.handytools.app.I18n.t("(no name)") } }.distinct().joinToString(" + "), style = MaterialTheme.typography.titleMedium)
                val details = (g.flatMap { it.numbers } + g.flatMap { it.emails }).distinct()
                Text(if (details.isEmpty()) com.handytools.app.I18n.t("No number or email") else details.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                val src = sources[key] ?: emptyList()
                Text(com.handytools.app.I18n.f("%@ entries", g.size) + (if (src.isNotEmpty()) " · from ${src.joinToString(", ")}" else ""), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                Spacer(Modifier.height(8.dp))
                com.handytools.app.ui.ChipFlow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HChip(if (busy) "Working…" else "Merge into one", false) { if (!busy) onMerge(g) }
                    HChip("Keep both", false) { onKeep(g) }
                }
            }
        }
    }
    if (empties > 0) {
        Spacer(Modifier.height(4.dp))
        HSecondaryButton(com.handytools.app.I18n.f("Also remove empty contacts: %@", empties), enabled = !busy) { onRemoveEmpty() }
    }
    Spacer(Modifier.height(8.dp))
    HSecondaryButton(if (busy) "Working…" else "Rescan", enabled = !busy) { onRescan() }
    NoteText(com.handytools.app.I18n.t("Merging links the entries into one contact and keeps every number and email — nothing is lost."))
}

// ------------------------------------------------------------------------------------------ Trash

@Composable
private fun TrashTab(items: List<CleanItem>, modern: Boolean, status: String?, onRestore: () -> Unit, onPurge: () -> Unit) {
    Spacer(Modifier.height(8.dp))
    if (items.isEmpty()) {
        EmptyState(Icons.Outlined.Delete, com.handytools.app.I18n.t("Trash is empty."), com.handytools.app.I18n.t("Anything you move here can be restored."))
        status?.let { NoteText(it) }
        return
    }
    SectionLabel("${items.size} items · ${CleanupEngine.human(items.sumOf { it.size })} · " + if (modern) "auto-deleted after 30 days" else "kept until you delete forever")
    ThumbGridReadOnly(items.take(GRID_CAP))
    if (items.size > GRID_CAP) NoteText(com.handytools.app.I18n.f("Showing the first %@ of %@.", GRID_CAP, items.size))
    status?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodyMedium, color = HandyColors.Success, modifier = Modifier.padding(top = 8.dp)) }
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        HSecondaryButton("Restore all", Modifier.weight(1f)) { onRestore() }
        HPrimaryButton("Delete forever", Modifier.weight(1f)) { onPurge() }
    }
    NoteText(if (modern) "This is the phone's own Trash — Android confirms each step with you and keeps items 30 days." else "Files sit in Pictures/Tenzy/.trash until you restore or delete them.")
}

@Composable
private fun ThumbGridReadOnly(items: List<CleanItem>) {
    items.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { item -> Thumb(item, false, false, Modifier.weight(1f), null) }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** Two more ways to tidy: one photo at a time, or a reminder. They come after the scan and what it found. */
@Composable
private fun MoreWaysToTidy(onQuickSort: () -> Unit, onSimilar: () -> Unit = {}) {
    Column {
        HCard(Modifier.fillMaxWidth().padding(top = 12.dp).testTag("clean-similar"), onClick = onSimilar) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Handy.palette.accentSoft), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.PhotoLibrary, null, tint = HandyColors.Accent)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(com.handytools.app.I18n.t("Similar shots and blurry photos"), style = MaterialTheme.typography.titleMedium)
                    Text(com.handytools.app.I18n.t("See them large, side by side. You choose."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                }
            }
        }
        HCard(Modifier.fillMaxWidth().padding(top = 12.dp), onClick = onQuickSort) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Handy.palette.accentSoft), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Delete, null, tint = HandyColors.Accent)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(com.handytools.app.I18n.t("Quick Sort: swipe to tidy"), style = MaterialTheme.typography.titleMedium)
                    Text(com.handytools.app.I18n.t("Keep or delete one photo at a time"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                }
            }
        }
        CleanNotifyCard()
    }
}
