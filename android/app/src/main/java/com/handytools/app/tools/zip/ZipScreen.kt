package com.handytools.app.tools.zip

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.pdf.PdfCore
import com.handytools.app.tools.pdf.ResultCard
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Make a Zip: many files into one, to send as a single attachment. Names that clash get " (2)". */
object Zipper {
    const val EMAIL_LIMIT = 25_000_000L          // what most email services accept

    /** Unique names inside the zip, keeping each extension and each file's folder ("Trip/day 1/a.jpg"). Pure. */
    fun uniqueNames(names: List<String>): List<String> {
        val seen = mutableMapOf<String, Int>()
        return names.map { n ->
            val parts = n.split('/').map { it.replace("\\", "-").trim() }.filter { it.isNotEmpty() && it != "." && it != ".." }
            val clean = parts.joinToString("/").ifBlank { "file" }
            val count = (seen[clean.lowercase()] ?: 0) + 1
            seen[clean.lowercase()] = count
            if (count == 1) clean else clean.substringBeforeLast('.', clean) + " ($count)" + (if ('.' in clean.substringAfterLast('/')) "." + clean.substringAfterLast('.') else "")
        }
    }

    /** Small enough for every mail service once the mail has made it a third bigger, as mail does with every attachment. */
    const val MAIL_PART = 18_000_000L

    /** Files shared out over as few zips as go, each small enough to mail, in the order they stand. A file too big by itself gets its own. Pure. */
    fun parts(sizes: List<Long>, limit: Long = MAIL_PART): List<List<Int>> {
        val out = mutableListOf<Pair<MutableList<Int>, Long>>()
        sizes.forEachIndexed { i, n ->
            val k = out.indexOfFirst { it.second + n <= limit }
            if (k >= 0) { out[k].first += i; out[k] = out[k].first to out[k].second + n } else out += mutableListOf(i) to n
        }
        return out.map { it.first }
    }

    /** Kinds whose place can be taken out by changing the file's details only, the picture bytes left as they are. Pure. */
    fun placeEditable(name: String) = name.substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "png", "webp", "dng")

    private val gpsTags: List<String> by lazy {
        androidx.exifinterface.media.ExifInterface::class.java.fields.filter { it.name.startsWith("TAG_GPS_") }.mapNotNull { runCatching { it.get(null) as String }.getOrNull() }
    }

    /** True when the file says where it was taken (for photos with readable details; videos via the place line). */
    fun hasPlace(f: File): Boolean = runCatching {
        if (placeEditable(f.name)) androidx.exifinterface.media.ExifInterface(f.path).let { e -> e.latLong != null || gpsTags.any { e.getAttribute(it) != null && it != androidx.exifinterface.media.ExifInterface.TAG_GPS_VERSION_ID } }
        else if (isVideo(f.name)) android.media.MediaMetadataRetriever().run { try { setDataSource(f.path); !extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_LOCATION).isNullOrBlank() } finally { release() } }
        else false
    }.getOrDefault(false)

    /** The place taken out of [f] in place, changing only its details: the picture's bytes stay exactly as they were.
     *  Returns false when this kind of file can't be changed that way (it then still says where it was taken). */
    fun dropPlace(f: File): Boolean = runCatching {
        if (!placeEditable(f.name)) return false
        val e = androidx.exifinterface.media.ExifInterface(f.path)
        gpsTags.forEach { e.setAttribute(it, null) }
        e.saveAttributes(); true
    }.getOrDefault(false)

    fun isVideo(name: String) = name.substringAfterLast('.', "").lowercase() in setOf("mp4", "mov", "m4v", "mkv", "webm", "3gp", "avi")

    /** A photo that can be re-saved as a JPEG (not a GIF, which would lose its animation). Pure. */
    fun isPhoto(name: String) = name.substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "png", "heic", "heif", "webp", "bmp", "tif", "tiff")

    /** "IMG_0042.HEIC" → "IMG_0042.jpg" once it's re-saved as a JPEG. Pure. */
    fun jpegName(name: String) = name.substringBeforeLast('.', name).ifBlank { "Photo" } + ".jpg"

    /** Plain words about the size against the email limit. "Make photos smaller" is only suggested when there are photos to shrink. Pure. */
    fun emailNote(bytes: Long, hasPhotos: Boolean = false): String? = when {
        bytes <= EMAIL_LIMIT -> null
        hasPhotos -> "Over 25 MB — too big for most email. Turn on Make photos smaller, or send it through a link (Drive, Dropbox)."
        else -> "Over 25 MB — too big for most email. Send it through a link (Drive, Dropbox)."
    }

    fun size(bytes: Long): String = when {
        bytes >= 1_000_000 -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1_000_000.0)
        bytes >= 1_000 -> String.format(java.util.Locale.US, "%.0f KB", bytes / 1_000.0)
        else -> "$bytes B"
    }

    fun name(ctx: Context, uri: Uri): String = runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()?.let { com.handytools.app.tools.FileNames.clean(it) }?.ifBlank { null } ?: "file"

    fun bytes(ctx: Context, uri: Uri): Long = runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
    }.getOrNull() ?: 0L

    /** The photo again as a JPEG — shrunk to 2560 px when asked — with no location or camera details. Null keeps the original. */
    fun prepared(ctx: Context, uri: Uri, shrink: Boolean): ByteArray? = runCatching {
        val b: Bitmap = SafeBitmap.decode(ctx, uri, if (shrink) 2560 else 8192) ?: return null
        ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, if (shrink) 72 else 92, it) }.toByteArray()
    }.getOrNull()

    data class Item(val uri: Uri, val name: String, val bytes: Long)

    /** What came of taking the place out: how many had it taken out, and how many still say where they were taken. */
    data class Places(var removed: Int = 0, var kept: Int = 0)

    fun zip(ctx: Context, items: List<Item>, out: File, shrink: Boolean = false, strip: Boolean = false, places: Places = Places(), progress: (Float) -> Unit = {}): Boolean = runCatching {
        val names = uniqueNames(items.map { it.name.trim().ifBlank { "File" } }.map { if (shrink && isPhoto(it)) it.substringBeforeLast('/', "").let { d -> if (d.isEmpty()) "" else "$d/" } + jpegName(it.substringAfterLast('/')) else it })
        val tmp = File(ctx.cacheDir, "zipprep").apply { mkdirs() }
        ZipOutputStream(out.outputStream().buffered()).use { z ->
            items.forEachIndexed { i, it ->
                z.putNextEntry(ZipEntry(names[i]))
                val prepared = if (shrink && isPhoto(it.name)) prepared(ctx, it.uri, true) else null
                if (prepared != null) { z.write(prepared); if (strip) places.removed++ }
                else if (strip && (isPhoto(it.name) || isVideo(it.name))) {
                    // A copy whose details alone are changed: the picture itself is never made again.
                    val c = File(tmp, "p$i." + it.name.substringAfterLast('.', "bin"))
                    (ctx.contentResolver.openInputStream(it.uri) ?: throw java.io.FileNotFoundException("this file can\\'t be opened")).use { s -> c.outputStream().use { o -> s.copyTo(o) } }
                    if (hasPlace(c)) { if (dropPlace(c) && !hasPlace(c)) places.removed++ else places.kept++ }
                    c.inputStream().use { s -> s.copyTo(z) }; c.delete()
                } else (ctx.contentResolver.openInputStream(it.uri) ?: throw java.io.FileNotFoundException("this file can\\'t be opened")).use { s -> s.copyTo(z) }
                z.closeEntry()
                progress((i + 1f) / items.size)
            }
        }
        // Read it back: every file is in it.
        java.util.zip.ZipFile(out).use { zf -> zf.size() == items.size }
    }.getOrDefault(false)

    /** Several zips, each small enough to email: "Name 1 of 3.zip". Every file is in one of them. */
    fun zipParts(ctx: Context, items: List<Item>, base: String, shrink: Boolean, strip: Boolean, places: Places = Places(), progress: (Float) -> Unit = {}): List<File> {
        val groups = parts(items.map { it.bytes })
        return groups.mapIndexedNotNull { k, g ->
            val f = com.handytools.app.tools.pdf.PdfCore.out(ctx, if (groups.size == 1) "$base.zip" else "$base ${k + 1} of ${groups.size}.zip")
            if (zip(ctx, g.map { items[it] }, f, shrink, strip, places) { p -> progress((k + p) / groups.size) }) f else return emptyList()
        }
    }

    /** The files of a chosen folder, with their place in it ("Trip/day 1/IMG_1.jpg"). Hidden files stay out. */
    fun folder(ctx: Context, tree: Uri): List<Item> {
        val root = androidx.documentfile.provider.DocumentFile.fromTreeUri(ctx, tree) ?: return emptyList()
        val out = mutableListOf<Item>()
        fun walk(d: androidx.documentfile.provider.DocumentFile, path: String) {
            d.listFiles().forEach { f -> val n = f.name ?: return@forEach; if (n.startsWith(".")) return@forEach
                if (f.isDirectory) walk(f, "$path/$n") else if (f.isFile) out += Item(f.uri, "$path/$n", f.length()) }
        }
        walk(root, root.name ?: "Folder")
        return out.sortedBy { it.name.lowercase() }
    }

    /** Kept for older callers: plain files into one zip. */
    fun zip(ctx: Context, uris: List<Uri>, out: File): Boolean = zip(ctx, uris.map { Item(it, name(ctx, it), 0) }, out)
}

/** Plain words on what came of taking the place out. */
private fun places(p: Zipper.Places): String? = listOfNotNull(
    if (p.removed > 0) I18n.f("The place was taken out of %d. The pictures themselves weren't touched.", p.removed) else null,
    if (p.kept > 0) I18n.f("%d still say where they were taken: that kind of file can't be changed without making it again.", p.kept) else null).joinToString(" ").ifBlank { null }

/**
 * Make a Zip (the iPhone's ZipMakerView, ported 14 Dec): add files and photos, see each one with its size, rename or
 * remove it, make photos smaller for email and take out where they were taken, name the zip, then the finished zip with
 * its size and whether it fits in an email — before Share or Save.
 */
@Composable
fun ZipScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val items = remember { mutableStateListOf<Zipper.Item>() }
    var zipName by remember { mutableStateOf("Files") }
    var shrink by remember { mutableStateOf(false) }
    var strip by remember { mutableStateOf(true) }
    var result by remember { mutableStateOf<File?>(null) }
    var several by remember { mutableStateOf(false) }
    var placeNote by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(0) }
    var working by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var error by remember { mutableStateOf<String?>(null) }
    fun add(list: List<Uri>) { list.forEach { u -> if (items.none { it.uri == u }) items += Zipper.Item(u, Zipper.name(ctx, u), Zipper.bytes(ctx, u)) } }
    val pick = com.handytools.app.tools.rememberManyFiles() { add(it) }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { t ->
        if (t != null) scope.launch { val got = withContext(Dispatchers.IO) { Zipper.folder(ctx, t) }; if (got.isEmpty()) failed++ ; got.forEach { g -> if (items.none { it.uri == g.uri }) items += g } }
    }
    val photos = com.handytools.app.tools.rememberManyPhotos(100, setOf(com.handytools.app.tools.builder.Kind.FILE)) { add(it) }
    val total = items.sumOf { it.bytes }
    val photoCount = items.count { Zipper.isPhoto(it.name) }

    PowerToolPage("zipmaker", compactHeader = items.isNotEmpty()) {
        val r = result
        if (r != null) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("✓ ${r.name} — " + I18n.fmt(if (items.size == 1) "%d file" else "%d files", items.size) + ", ${Zipper.size(r.length())}",
                    Modifier.testTag("zip-result"), color = Color(0xFF34B37E))
                Text(if (r.length() < total) I18n.t("Packed") + " ${Zipper.size(total)} → ${Zipper.size(r.length())}"
                    else I18n.t("Photos and videos are already compressed, so the zip is about the same size — it's one tidy file to send."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                val tooBig = Zipper.emailNote(r.length(), hasPhotos = photoCount > 0 && !shrink)
                Text(tooBig?.let { I18n.t(it) } ?: I18n.t("Small enough to email."), fontSize = 12.sp,
                    color = if (tooBig != null) Color(0xFFF5A623) else Handy.palette.textSecondary)
                placeNote?.let { Text(it, fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.testTag("zip-places")) }
                ResultCard(r, "application/zip", null, I18n.t("One file, ready to send.")) { result = null; items.clear() }
                TextButton({ result = null; progress = 0f }) { Text(I18n.t("Back to the files"), color = HandyColors.Accent) }
            }
            return@PowerToolPage
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (items.isEmpty()) Text(I18n.t("Add files, folders or photos. Tenzy packs them into one .zip that opens on any phone or computer."), fontSize = 13.sp, color = Handy.palette.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HPrimaryButton("Add files", modifier = Modifier.weight(1f).testTag("zip-pick")) { pick.launch(arrayOf("*/*")) }
                HSecondaryButton("Add photos", Modifier.weight(1f)) { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
            }
            HSecondaryButton("Add a folder", Modifier.fillMaxWidth().testTag("zip-folder")) { folder.launch(null) }
            if (failed > 0) Text(I18n.f("%d couldn't be opened, or had nothing in it. The rest is in the list.", failed), fontSize = 12.sp, color = Color(0xFFF5A623))
            items.forEachIndexed { i, it ->
                HCard(Modifier.fillMaxWidth().testTag("zip-item")) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (Zipper.isPhoto(it.name)) "🖼" else if (it.name.substringAfterLast('.', "").lowercase() in setOf("mp4", "mov", "m4v", "mkv", "webm", "3gp", "avi")) "🎬" else "📄", fontSize = 18.sp)
                        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                            OutlinedTextField(it.name, { v -> items[i] = it.copy(name = v) }, Modifier.fillMaxWidth(), singleLine = true, textStyle = MaterialTheme.typography.bodyMedium)
                            Text(Zipper.size(it.bytes), fontSize = 11.sp, color = Handy.palette.textSecondary)
                        }
                        Box(Modifier.size(40.dp).clickable { items.removeAt(i) }.semantics { contentDescription = I18n.t("Remove") }, contentAlignment = Alignment.Center) {
                            Text("✕", color = Handy.palette.textSecondary)
                        }
                    }
                }
            }
            if (items.isNotEmpty()) {
                Text(I18n.fmt(if (items.size == 1) "%d file" else "%d files", items.size) + " · " + Zipper.size(total), Modifier.testTag("zip-total"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                if (photoCount > 0) HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) { Text(I18n.t("Make photos smaller (good for email)"), Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface); Switch(shrink, { shrink = it }, Modifier.testTag("zip-shrink")) }
                        Row(verticalAlignment = Alignment.CenterVertically) { Text(I18n.t("Remove where photos and videos were taken"), Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface); Switch(strip, { strip = it }, Modifier.testTag("zip-strip")) }
                        Text(I18n.t(if (shrink) "The smaller photos are JPEGs. Your originals don't change." else "Only the place is taken out. The pictures stay exactly as they are."), fontSize = 11.sp, color = Handy.palette.textSecondary)
                    }
                }
                if (total > Zipper.EMAIL_LIMIT) HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) { Text(I18n.t("Several zips, each small enough to email"), Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface); Switch(several, { several = it }, Modifier.testTag("zip-several")) }
                        if (!several) Text("✉ " + I18n.t("One zip this big won't go by email. As several they do, or send one through iCloud or Drive."), fontSize = 11.sp, color = Color(0xFFF5A623))
                    }
                }
                OutlinedTextField(zipName, { zipName = it }, Modifier.fillMaxWidth().testTag("zip-name"), singleLine = true, label = { Text(I18n.t("Zip name")) })
                placeNote?.let { if (result == null) Text(it, fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.testTag("zip-parts-note")) }
                error?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }
                if (working) com.handytools.app.ui.ThinBar(progress = { progress }, Modifier.fillMaxWidth())
                HPrimaryButton(if (working) "Packing…" else "Make zip", enabled = !working, modifier = Modifier.testTag("zip-make")) {
                    working = true; error = null; progress = 0f
                    val name = zipName.replace(Regex("[/\\\\:]"), "-").trim().take(60).ifBlank { "Files" }
                    scope.launch {
                        val out = PdfCore.out(ctx, "$name.zip")
                        val pl = Zipper.Places()
                        if (several && total > Zipper.EMAIL_LIMIT) {
                            val files = withContext(Dispatchers.IO) { Zipper.zipParts(ctx, items.toList(), name, shrink, strip, pl) { p -> progress = p } }
                            working = false
                            if (files.isEmpty()) error = I18n.t("The zip didn't check out — try again.")
                            else { error = null; placeNote = listOfNotNull(if (files.size > 1) I18n.f("%d zips, each small enough to email. Every file is in one of them.", files.size) else null, places(pl)).joinToString(" "); com.handytools.app.tools.LookFirst.show(files, "application/zip") }
                            return@launch
                        }
                        val ok = withContext(Dispatchers.IO) { Zipper.zip(ctx, items.toList(), out, shrink, strip, pl) { p -> progress = p } }
                        working = false
                        placeNote = places(pl)
                        if (ok) result = out else error = I18n.t("Couldn't make the zip — a file may have been moved. Try again.")
                    }
                }
                TextButton({ items.clear(); error = null }, Modifier.fillMaxWidth()) { Text(I18n.t("Clear all"), color = HandyColors.Accent) }
            }
        }
    }
}
