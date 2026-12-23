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

    /** Unique names inside the zip, keeping each extension. Pure. */
    fun uniqueNames(names: List<String>): List<String> {
        val seen = mutableMapOf<String, Int>()
        return names.map { n ->
            val clean = n.replace("/", "-").ifBlank { "file" }
            val count = (seen[clean.lowercase()] ?: 0) + 1
            seen[clean.lowercase()] = count
            if (count == 1) clean else clean.substringBeforeLast('.', clean) + " ($count)" + (if ('.' in clean) "." + clean.substringAfterLast('.') else "")
        }
    }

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

    fun zip(ctx: Context, items: List<Item>, out: File, shrink: Boolean = false, strip: Boolean = false, progress: (Float) -> Unit = {}): Boolean = runCatching {
        val names = uniqueNames(items.map { it.name.trim().ifBlank { "File" } }.map { if ((shrink || strip) && isPhoto(it)) jpegName(it) else it })
        ZipOutputStream(out.outputStream().buffered()).use { z ->
            items.forEachIndexed { i, it ->
                z.putNextEntry(ZipEntry(names[i]))
                val prepared = if ((shrink || strip) && isPhoto(it.name)) prepared(ctx, it.uri, shrink) else null
                if (prepared != null) z.write(prepared) else ctx.contentResolver.openInputStream(it.uri)!!.use { s -> s.copyTo(z) }
                z.closeEntry()
                progress((i + 1f) / items.size)
            }
        }
        true
    }.getOrDefault(false)

    /** Kept for older callers: plain files into one zip. */
    fun zip(ctx: Context, uris: List<Uri>, out: File): Boolean = zip(ctx, uris.map { Item(it, name(ctx, it), 0) }, out)
}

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
    var working by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var error by remember { mutableStateOf<String?>(null) }
    fun add(list: List<Uri>) { list.forEach { u -> if (items.none { it.uri == u }) items += Zipper.Item(u, Zipper.name(ctx, u), Zipper.bytes(ctx, u)) } }
    val pick = com.handytools.app.tools.rememberManyFiles() { add(it) }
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
                ResultCard(r, "application/zip", null, I18n.t("One file, ready to send.")) { result = null; items.clear() }
                TextButton({ result = null; progress = 0f }) { Text(I18n.t("Back to the files"), color = HandyColors.Accent) }
            }
            return@PowerToolPage
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (items.isEmpty()) Text(I18n.t("Add files or photos. Tenzy packs them into one .zip that opens on any phone or computer."), color = Handy.palette.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HPrimaryButton("Add files", modifier = Modifier.weight(1f).testTag("zip-pick")) { pick.launch(arrayOf("*/*")) }
                HSecondaryButton("Add photos", Modifier.weight(1f)) { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
            }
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
                        Row(verticalAlignment = Alignment.CenterVertically) { Text(I18n.t("Remove where photos were taken"), Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface); Switch(strip, { strip = it }) }
                        Text(I18n.t("Applies to the photos in this zip only. Your originals don't change. Photos are saved as JPEG so they open everywhere."), fontSize = 11.sp, color = Handy.palette.textSecondary)
                    }
                }
                if (!shrink) Zipper.emailNote(total, hasPhotos = photoCount > 0)?.let { Text("✉ " + I18n.t(it), fontSize = 11.sp, color = Color(0xFFF5A623)) }
                OutlinedTextField(zipName, { zipName = it }, Modifier.fillMaxWidth().testTag("zip-name"), singleLine = true, label = { Text(I18n.t("Zip name")) })
                error?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }
                if (working) com.handytools.app.ui.ThinBar(progress = { progress }, Modifier.fillMaxWidth())
                HPrimaryButton(if (working) "Packing…" else "Make zip", enabled = !working, modifier = Modifier.testTag("zip-make")) {
                    working = true; error = null; progress = 0f
                    val name = zipName.replace(Regex("[/\\\\:]"), "-").trim().take(60).ifBlank { "Files" }
                    scope.launch {
                        val out = PdfCore.out(ctx, "$name.zip")
                        val ok = withContext(Dispatchers.IO) { Zipper.zip(ctx, items.toList(), out, shrink, strip) { p -> progress = p } }
                        working = false
                        if (ok) result = out else error = I18n.t("Couldn't make the zip — a file may have been moved. Try again.")
                    }
                }
                TextButton({ items.clear(); error = null }, Modifier.fillMaxWidth()) { Text(I18n.t("Clear all"), color = HandyColors.Accent) }
            }
        }
    }
}
