package com.handytools.app.tools.vault

import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FlightTakeoff
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.handytools.app.I18n
import com.handytools.app.tools.pdf.PdfMarkup
import com.handytools.app.ui.ExampleCard
import com.handytools.app.ui.HCard
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * Vault (the iPhone's Vault): notes, secrets, photos, videos and files, each sealed with a key kept in the phone's
 * secure hardware, opened only with the phone's own screen lock (fingerprint, face, PIN or pattern). A photo taken
 * here never touches the gallery; a photo moved in can leave the gallery (to its bin, recoverable); a copied secret
 * leaves the clipboard after 30 seconds. It locks the moment you leave. Passports and IDs get expiry reminders and a
 * travel pack.
 */
@Composable
fun VaultScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val km = remember { ctx.getSystemService(KeyguardManager::class.java) }
    var unlocked by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<VaultStore.Item>>(emptyList()) }
    val thumbs = remember { mutableStateMapOf<String, Bitmap>() }
    var adding by remember { mutableStateOf<VaultStore.Kind?>(null) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var revealed by remember { mutableStateOf(setOf<String>()) }
    var toast by remember { mutableStateOf<String?>(null) }
    var viewing by remember { mutableStateOf<Bitmap?>(null) }
    var importing by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val prefs = remember { ctx.getSharedPreferences("vault", 0) }
    var moveOut by remember { mutableStateOf(prefs.getBoolean("moveOriginal", true)) }
    var pendingTrash by remember { mutableStateOf<List<Uri>>(emptyList()) }

    fun reload() { scope.launch { items = withContext(Dispatchers.IO) { VaultStore.all(ctx) } } }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<VaultStore.Item?>(null) }
    var draftTitle by remember { mutableStateOf("") }; var draftText by remember { mutableStateOf("") }
    fun edit(i: VaultStore.Item) { draftTitle = i.title; draftText = i.text; editing = i }
    /** Saved when it's closed, by Done, Back, or the Vault locking behind it. */
    fun keepEdit() {
        val e = editing ?: return; editing = null
        if (draftTitle.trim() != e.title || draftText != e.text) {
            val u = e.copy(title = draftTitle.trim().ifEmpty { e.title }, text = draftText, bytes = draftText.length.toLong())
            if (runCatching { VaultStore.save(ctx, u) }.isSuccess) items = items.map { if (it.id == u.id) u else it }
        }
        draftTitle = ""; draftText = ""
    }
    fun lock() { keepEdit(); query = ""; unlocked = false; items = emptyList(); thumbs.clear(); revealed = emptySet(); viewing = null; VaultStore.clearTemp(ctx) }

    // Locks the moment Tenzy goes to the background — but not while the person is in the camera, the photo picker or a
    // viewer that the Vault itself opened (they come straight back).
    var away by remember { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP && !away) lock()
            if (e == Lifecycle.Event.ON_RESUME) away = false
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); VaultStore.clearTemp(ctx) }
    }

    val confirm = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK && !VaultStore.ready(ctx)) toast = I18n.t("The Vault can't be opened right now. Everything in it is still there: try again in a moment.")
        else if (r.resultCode == android.app.Activity.RESULT_OK) { unlocked = true; reload() } else toast = I18n.t("Still locked.")
    }
    @Suppress("DEPRECATION")
    fun unlock() {
        val i = km?.createConfirmDeviceCredentialIntent(I18n.t("Open your Vault"), I18n.t("Use your fingerprint, face, PIN or pattern."))
        if (i == null) toast = null else confirm.launch(i)
    }

    /** A photo of a passport, licence or card: read what it is and when it runs out, then set the reminders. */
    fun readExpiry(item: VaultStore.Item, data: ByteArray) {
        scope.launch {
            val bmp = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(data, 0, data.size) } ?: return@launch
            val text = PdfMarkup.ocr(bmp).joinToString("\n") { it.text }
            val (name, exp) = VaultLogic.read(text, System.currentTimeMillis())
            if (exp == null || exp < System.currentTimeMillis()) return@launch
            val updated = item.copy(expires = exp, title = if (name != null && item.title.startsWith(I18n.t("Photo"))) I18n.t(name) else item.title)
            withContext(Dispatchers.IO) { VaultStore.save(ctx, updated) }
            VaultReminders.schedule(ctx, updated.id, exp)
            toast = I18n.f("%@: expires %@. Reminders set 6 months and 1 month before.", I18n.t(name ?: "Document"), DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(exp)))
            reload()
        }
    }

    val trash = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        toast = if (r.resultCode == android.app.Activity.RESULT_OK) I18n.t("Locked in the Vault and moved out of your gallery to its trash — recoverable there for 30 days.")
        else I18n.t("Locked in the Vault. Still in your gallery — the move wasn't confirmed.")
        if (r.resultCode == android.app.Activity.RESULT_OK) com.handytools.app.tools.bin.DeletedNotice.show(ctx, com.handytools.app.tools.bin.DeletedNotice.PHOTOS)
        pendingTrash = emptyList()
    }

    fun importMedia(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            importing = 0 to uris.size
            var failed = 0; val done = mutableListOf<Uri>()
            uris.forEachIndexed { i, u ->
                val type = ctx.contentResolver.getType(u) ?: ""
                val video = type.startsWith("video")
                val size = runCatching { ctx.contentResolver.openAssetFileDescriptor(u, "r")?.use { it.length } }.getOrNull() ?: 0L
                val data = if (size > VaultStore.MAX_BYTES) null else withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(u)?.use { it.readBytes() } }.getOrNull() }
                if (data == null) failed++ else {
                    val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: if (video) "mp4" else "jpg"
                    val now = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date())
                    // Opened again before it counts: the one in the gallery may go after this.
                    val item = withContext(Dispatchers.IO) { runCatching { VaultStore.add(ctx, if (video) VaultStore.Kind.VIDEO else VaultStore.Kind.PHOTO, I18n.t(if (video) "Video" else "Photo") + " · " + now, data = data, ext = ext) }.getOrNull()?.let { if (VaultStore.holds(ctx, it, data)) it else { VaultStore.drop(ctx, it); null } } }
                    if (item == null) failed++ else {
                        if (!video && uris.size <= 5) readExpiry(item, data)
                        done += u
                    }
                }
                importing = (i + 1) to uris.size
            }
            importing = null; reload()
            val locked = uris.size - failed
            toast = I18n.f("Locked %@.", if (locked == 1) I18n.t("1 item") else I18n.f("%d items", locked)) +
                (if (failed > 0) " " + I18n.f("%@ couldn't be read (or were over 150 MB) — try those again.", failed) else "")
            // Take them out of the gallery: Android moves them to its own bin (recoverable 30 days) once the person confirms.
            if (moveOut && done.isNotEmpty() && Build.VERSION.SDK_INT >= 30) {
                val media = done.mapNotNull { u -> mediaStoreUri(u, ctx.contentResolver.getType(u) ?: "") }
                if (media.isNotEmpty()) runCatching {
                    val pi = MediaStore.createTrashRequest(ctx.contentResolver, media, true)
                    pendingTrash = media
                    away = true
                    trash.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                }.onFailure { toast = (toast ?: "") + " " + I18n.t("Still in your gallery — remove it there if you like.") }
            }
        }
    }
    val pickMedia = com.handytools.app.tools.rememberManyPhotos(100, setOf(com.handytools.app.tools.builder.Kind.IMAGE, com.handytools.app.tools.builder.Kind.VIDEO)) { importMedia(it) }
    val pickFile = com.handytools.app.tools.rememberManyFiles(setOf(com.handytools.app.tools.builder.Kind.PDF)) { picked ->
        scope.launch { for (u in picked) {
            val name = runCatching { ctx.contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull() ?: "File"
            val ext = name.substringAfterLast('.', "")
            val data = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(u)?.use { it.readBytes() } }.getOrNull() }
            if (data == null || data.size > VaultStore.MAX_BYTES) { toast = I18n.t("Couldn't read that file (the Vault takes files up to 150 MB)."); continue }
            val now = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date())
            withContext(Dispatchers.IO) { VaultStore.add(ctx, if (VaultLogic.isVideo(ext)) VaultStore.Kind.VIDEO else VaultStore.Kind.DOCUMENT,
                VaultLogic.niceTitle(name.substringBeforeLast('.'), ext, now), data = data, ext = ext) }
            toast = I18n.t("Locked in the Vault."); reload()
        } }
    }
    // A photo taken here goes straight into the Vault: the camera writes to Tenzy's private cache (never the gallery),
    // and that copy is deleted as soon as it's sealed.
    val camera = com.handytools.app.ui.rememberCamera { u ->
        scope.launch {
            val data = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(u)?.use { it.readBytes() } }.getOrNull() }
            u.lastPathSegment?.let { File(File(ctx.cacheDir, "camera"), it).delete() }
            if (data == null || data.isEmpty()) return@launch
            val now = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date())
            val item = withContext(Dispatchers.IO) { VaultStore.add(ctx, VaultStore.Kind.PHOTO, I18n.t("Photo") + " · " + now, data = data, ext = "jpg") }
            readExpiry(item, data); reload()
        }
    }

    PowerToolPage("vault") {
        com.handytools.app.tools.AskForWork(if (adding != null && (title.isNotBlank() || body.isNotBlank())) listOf(title, body) else editing?.takeIf { draftTitle.isNotBlank() || draftText.isNotBlank() }?.let { listOf(draftTitle, draftText) })
        if (!unlocked) {
            val secure = km?.isDeviceSecure == true
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(32.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.height(8.dp))
                Text(I18n.t("Locked"), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                Text(I18n.t(if (secure) "Everything in here is sealed with a key kept in this phone's secure hardware, opened only with your screen lock."
                    else "The Vault opens with your phone's screen lock. Set a PIN, pattern or fingerprint first — it takes a minute."),
                    fontSize = 14.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(vertical = 8.dp))
            }
            if (secure) HPrimaryButton("Unlock", modifier = Modifier.testTag("vault-unlock")) { unlock() }
            else HPrimaryButton("Set a screen lock") { runCatching { ctx.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            toast?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp)) }
            ExampleCard("Your passport photo, Wi-Fi password and door code — locked, with a reminder before the passport runs out.") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExampleRow(Icons.Outlined.FlightTakeoff, "Passport", I18n.t("Expires") + " 12 Mar 2031")
                    ExampleRow(Icons.Outlined.Key, "Wi-Fi at home", "••••••••••")
                    ExampleRow(Icons.Outlined.Notes, "Door codes", "Garage 4471, side gate 2…")
                }
            }
            return@PowerToolPage
        }
        // Unlocked.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HSecondaryButton("Note", Modifier.weight(1f)) { adding = if (adding == VaultStore.Kind.NOTE) null else VaultStore.Kind.NOTE; title = ""; body = "" }
            HSecondaryButton("Secret", Modifier.weight(1f).testTag("vault-secret")) { adding = if (adding == VaultStore.Kind.SECRET) null else VaultStore.Kind.SECRET; title = ""; body = "" }
            HSecondaryButton("Camera", Modifier.weight(1f)) { away = true; camera() }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HSecondaryButton("Photo or video", Modifier.weight(1f)) { away = true; pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
            HSecondaryButton("File", Modifier.weight(1f)) { away = true; pickFile.launch(arrayOf("*/*")) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(I18n.t("Take it out of the gallery"), fontSize = 14.sp, color = MaterialTheme.colorScheme.onBackground)
                Text(I18n.t(if (moveOut) "Only the Vault keeps it. Android asks you to confirm; it goes to the gallery's trash." else "Off: a copy stays visible in your gallery."),
                    fontSize = 12.sp, color = Handy.palette.textSecondary)
            }
            Switch(moveOut, { moveOut = it; prefs.edit().putBoolean("moveOriginal", it).apply() })
        }
        importing?.let { (d, n) -> WorkProgress(I18n.f("Locking %@ of %@…", d, n), d, n) }
        val kind = adding
        if (kind != null) HCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Column(Modifier.padding(12.dp)) {
                OutlinedTextField(title, { title = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(I18n.t(if (kind == VaultStore.Kind.SECRET) "What is it? (Wi-Fi at mom's, garage code…)" else "Title")) })
                OutlinedTextField(body, { body = it }, singleLine = kind == VaultStore.Kind.SECRET, minLines = if (kind == VaultStore.Kind.NOTE) 4 else 1,
                    modifier = Modifier.fillMaxWidth().testTag("vault-body"), label = { Text(I18n.t(if (kind == VaultStore.Kind.SECRET) "The secret itself" else "Note")) })
                Spacer(Modifier.height(8.dp))
                HPrimaryButton(if (kind == VaultStore.Kind.SECRET) "Save secret" else "Save note", enabled = body.isNotBlank()) {
                    val t = title.trim().ifEmpty { I18n.t(if (kind == VaultStore.Kind.SECRET) "Secret" else "Note") }
                    val b = body
                    scope.launch { withContext(Dispatchers.IO) { VaultStore.add(ctx, kind, t, b) }; adding = null; title = ""; body = ""; reload() }
                }
                HTextButton(I18n.t("Cancel")) { adding = null }
            }
        }
        // The travel pack: papers for a border or check-in desk, together, with what to fix before you go.
        val now = System.currentTimeMillis()
        val pack = items.filter { it.kind == VaultStore.Kind.PHOTO || it.kind == VaultStore.Kind.DOCUMENT }.filter { VaultLogic.travel(it.title, it.travel) }
        if (pack.isNotEmpty()) HCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.FlightTakeoff, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(6.dp))
                    Text(I18n.t("Travel pack"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                }
                Text(I18n.t("Everything you need at the border or the check-in desk, here even with no signal."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                pack.forEach { p ->
                    val w = VaultLogic.warning(p.title, p.expires, now)
                    Text(p.title, fontSize = 14.sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 6.dp))
                    if (w != null) Text(I18n.t(w), fontSize = 12.sp, color = com.handytools.app.ui.HandyColors.Danger)
                    else p.expires?.let { Text(I18n.t("Valid until") + " " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)), fontSize = 12.sp, color = Color(0xFF22C55E)) }
                }
            }
        }
        toast?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp)) }
        if (items.isEmpty()) Text(I18n.t("Nothing here yet. Add a note, a secret, a photo straight from the camera, or a file."),
            fontSize = 14.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(vertical = 16.dp))
        // Search looks at names and notes. A secret is found by its name only, so typing here never gives one away.
        if (items.size > 3) OutlinedTextField(query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("vault-search"), label = { Text(I18n.t("Search the Vault")) })
        val shown = if (items.size > 3) VaultLogic.found(items, query, { it.title }) { if (it.kind == VaultStore.Kind.NOTE) it.text else "" } else items
        if (shown.isEmpty() && items.isNotEmpty()) Text(I18n.t("Nothing in the Vault matches."), fontSize = 13.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(vertical = 10.dp))
        shown.forEach { item ->
            LaunchedEffect(item.id) {
                if (item.kind == VaultStore.Kind.PHOTO && thumbs[item.id] == null) withContext(Dispatchers.IO) {
                    VaultStore.data(ctx, item)?.let { d ->
                        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(d, 0, d.size, o)
                        var s = 1; while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= 160) s *= 2
                        BitmapFactory.decodeByteArray(d, 0, d.size, BitmapFactory.Options().apply { inSampleSize = s })
                    }
                }?.let { thumbs[item.id] = it }
            }
            VaultRow(item, thumbs[item.id], item.id in revealed, now,
                onOpen = {
                    when (item.kind) {
                        VaultStore.Kind.PHOTO -> scope.launch { viewing = withContext(Dispatchers.IO) { VaultStore.data(ctx, item)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } } }
                        VaultStore.Kind.SECRET -> revealed = if (item.id in revealed) revealed - item.id else revealed + item.id
                        VaultStore.Kind.NOTE -> edit(item)
                        else -> scope.launch {
                            val f = withContext(Dispatchers.IO) { VaultStore.tempFile(ctx, item) } ?: return@launch
                            val u = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
                            val type = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(item.ext.lowercase()) ?: "*/*"
                            away = true
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                .onFailure { toast = I18n.t("No app on this phone opens this kind of file.") }
                        }
                    }
                },
                onEdit = { edit(item) },
                onCopy = { copy(ctx, item.text, sensitive = true); toast = I18n.t("Copied — clears from the clipboard in 30 s") },
                onExport = {
                    scope.launch {
                        val f = withContext(Dispatchers.IO) { VaultStore.tempFile(ctx, item) } ?: return@launch
                        com.handytools.app.tools.Share.file(ctx, f, android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(item.ext.lowercase()) ?: "*/*")
                    }
                },
                onExpiry = {
                    if (item.expires != null) scope.launch { val u = item.copy(expires = null); withContext(Dispatchers.IO) { VaultStore.save(ctx, u) }; VaultReminders.cancel(ctx, item.id); reload() }
                    else scope.launch { withContext(Dispatchers.IO) { VaultStore.data(ctx, item) }?.let { readExpiry(item, it) } }
                },
                onTravel = { scope.launch { val u = item.copy(travel = !VaultLogic.travel(item.title, item.travel)); withContext(Dispatchers.IO) { VaultStore.save(ctx, u) }; reload() } },
                onDelete = { scope.launch { withContext(Dispatchers.IO) { VaultStore.delete(ctx, item) }; thumbs.remove(item.id); reload() } })
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(I18n.f("%d items", items.size), fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.weight(1f))
            HTextButton(I18n.t("Lock now")) { lock() }
        }
        Text(com.handytools.app.tools.bin.DeletedNotice.place(I18n.t("Camera photos never touch the gallery. Copied secrets leave the clipboard after 30 s. Deleted items wait 30 days in Settings › Recently deleted. Forget your screen lock and the Vault can't be opened — by design.")),
            fontSize = 12.sp, color = Handy.palette.textSecondary)
    }

    editing?.let { e ->
        com.handytools.app.ui.SolidDialog(onDismissRequest = { keepEdit() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(16.dp).testTag("vault-note")) {
                OutlinedTextField(draftTitle, { draftTitle = it }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("vault-note-title"), label = { Text(I18n.t("Title")) })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(draftText, { draftText = it }, minLines = if (e.kind == VaultStore.Kind.NOTE) 8 else 2, modifier = Modifier.fillMaxWidth().testTag("vault-note-text"), label = { Text(I18n.t(if (e.kind == VaultStore.Kind.SECRET) "The secret itself" else "Note")) })
                Spacer(Modifier.height(10.dp))
                HPrimaryButton("Done", Modifier.fillMaxWidth().testTag("vault-note-done")) { keepEdit() }
                Spacer(Modifier.height(6.dp))
                HSecondaryButton("Copy", Modifier.fillMaxWidth()) { copy(ctx, draftText, sensitive = e.kind == VaultStore.Kind.SECRET); toast = I18n.t(if (e.kind == VaultStore.Kind.SECRET) "Copied — clears from the clipboard in 30 s" else "Note copied") }
            }
        }
    }

    viewing?.let { b ->
        com.handytools.app.ui.SolidDialog(onDismissRequest = { viewing = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { viewing = null }) {
                Image(remember(b) { b.asImageBitmap() }, I18n.t("Photo"), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                Text(I18n.t("Tap to close"), color = Color.White, fontSize = 13.sp, modifier = Modifier.align(Alignment.TopCenter).padding(top = 40.dp))
            }
        }
    }
}

@Composable
private fun ExampleRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
        Column { Text(I18n.t(title), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground); Text(com.handytools.app.I18n.t(sub), fontSize = 12.sp, color = Handy.palette.textSecondary) }
    }
}

@Composable
private fun VaultRow(item: VaultStore.Item, thumb: Bitmap?, revealed: Boolean, now: Long, onOpen: () -> Unit, onEdit: () -> Unit, onCopy: () -> Unit, onExport: () -> Unit,
                     onExpiry: () -> Unit, onTravel: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    HCard(Modifier.fillMaxWidth().padding(top = 8.dp), onClick = onOpen) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                if (thumb != null) Image(remember(thumb) { thumb.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(when (item.kind) { VaultStore.Kind.NOTE -> Icons.Outlined.Notes; VaultStore.Kind.SECRET -> Icons.Outlined.Key
                    VaultStore.Kind.VIDEO -> Icons.Outlined.Videocam; else -> Icons.Outlined.Description }, null, tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, fontWeight = FontWeight.SemiBold, maxLines = 1, color = MaterialTheme.colorScheme.onBackground)
                when (item.kind) {
                    VaultStore.Kind.SECRET -> Text(if (revealed) item.text else VaultLogic.mask(item.text), fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Handy.palette.textSecondary)
                    VaultStore.Kind.NOTE -> Text(item.text, maxLines = 2, fontSize = 13.sp, color = Handy.palette.textSecondary)
                    else -> Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(item.date)) + " · " + com.handytools.app.tools.fitit.FitPlan.format(item.bytes), fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
                item.expires?.let { e ->
                    val soon = VaultLogic.monthsBetween(now, e) < 6
                    Text(I18n.t(if (e < now) "Expired" else "Expires") + " " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(e)), fontSize = 12.sp,
                        color = if (soon) Color(0xFFF59E0B) else Handy.palette.textSecondary)
                }
            }
            if (item.kind == VaultStore.Kind.SECRET) {
                IconButton(onClick = onOpen) { Icon(if (revealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, I18n.t("Show or hide")) }
                IconButton(onClick = onCopy) { Icon(Icons.Outlined.ContentCopy, I18n.t("Copy")) }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, I18n.t("More")) }
                DropdownMenu(menu, { menu = false }, containerColor = com.handytools.app.tools.menuGround()) {
                    if (item.kind == VaultStore.Kind.PHOTO || item.kind == VaultStore.Kind.VIDEO || item.kind == VaultStore.Kind.DOCUMENT) {
                        DropdownMenuItem(text = { Text(I18n.t("Export")) }, onClick = { menu = false; onExport() })
                        if (item.expires != null) DropdownMenuItem(text = { Text(I18n.t("No expiry reminders")) }, onClick = { menu = false; onExpiry() })
                        else if (item.kind == VaultStore.Kind.PHOTO) DropdownMenuItem(text = { Text(I18n.t("Read the expiry date")) }, onClick = { menu = false; onExpiry() })
                        DropdownMenuItem(text = { Text(I18n.t(if (VaultLogic.travel(item.title, item.travel)) com.handytools.app.I18n.t("Take out of the travel pack") else com.handytools.app.I18n.t("Add to the travel pack"))) }, onClick = { menu = false; onTravel() })
                    }
                    if (item.kind == VaultStore.Kind.NOTE || item.kind == VaultStore.Kind.SECRET) DropdownMenuItem(text = { Text(I18n.t("Change")) }, onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text(I18n.t("Delete")) }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}

/** A secret copied for 30 seconds: marked sensitive (no preview on screen), then cleared if it's still there. */
private fun copy(ctx: Context, text: String, sensitive: Boolean) {
    val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText("Tenzy", text)
    if (sensitive && Build.VERSION.SDK_INT >= 24) clip.description.extras = PersistableBundle().apply {
        putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
    }
    cm.setPrimaryClip(clip)
    if (sensitive) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
        runCatching { if (cm.primaryClip?.getItemAt(0)?.text?.toString() == text) { if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip() else cm.setPrimaryClip(ClipData.newPlainText("", "")) } }
    }, 30_000)
}

/** The gallery's own entry for a picked photo or video, so it can go to the gallery's bin. */
private fun mediaStoreUri(u: Uri, type: String): Uri? {
    if (u.authority == MediaStore.AUTHORITY && !u.path.orEmpty().contains("picker")) return u
    val id = u.lastPathSegment?.toLongOrNull() ?: return null
    val base = if (type.startsWith("video")) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    return android.content.ContentUris.withAppendedId(base, id)
}
