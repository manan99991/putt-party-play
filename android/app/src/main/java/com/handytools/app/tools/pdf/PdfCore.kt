package com.handytools.app.tools.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * What the Android PDF tools share (Organize Pages, Protect, Convert, Sign, Mark up, Redact, Fill a Form, Make
 * Searchable — the iPhone's PDF tab): reading a picked PDF, drawing its pages for thumbnails and previews, and the
 * finished-file card (preview, Save, Share) every tool ends on. All on the phone.
 */
object PdfCore {
    @Volatile private var ready = false
    fun init(ctx: Context) { if (!ready) { PDFBoxResourceLoader.init(ctx.applicationContext); ready = true } }

    /** The file's name as the person sees it, without ".pdf". */
    fun name(ctx: Context, uri: Uri): String = if (uri.scheme == "file") uri.lastPathSegment?.substringBeforeLast('.')?.ifBlank { null } ?: "Document" else runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()?.substringBeforeLast('.')?.ifBlank { null } ?: "Document"

    /** Copies the picked file into the app's cache so it can be read more than once. */
    fun copy(ctx: Context, uri: Uri, ext: String = "pdf"): File? = runCatching {
        val f = File.createTempFile("in_", ".$ext", ctx.cacheDir)
        (ctx.contentResolver.openInputStream(uri) ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { i -> f.outputStream().use { i.copyTo(it) } }
        f
    }.getOrNull()

    /** [copy] with a filled form's answers drawn on its pages, for the tools that show or picture them (see [PdfMarkup.drawn]). */
    fun copyDrawn(ctx: Context, uri: Uri): File? = copy(ctx, uri)?.let { PdfMarkup.drawn(ctx, it) }

    fun out(ctx: Context, name: String): File {
        val dir = File(ctx.cacheDir, "out").apply { mkdirs() }
        return File(dir, name.replace("/", "-"))
    }

    fun pageCount(file: File): Int = runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { it.pageCount } }
    }.getOrDefault(0)

    /** Page [index] as a picture [width] pixels wide (white paper behind it). Null if it can't be drawn (locked PDF). */
    fun render(file: File, index: Int, width: Int = 600): Bitmap? = runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { r ->
                r.openPage(index).use { p ->
                    val h = (width.toFloat() * p.height / p.width).toInt().coerceAtLeast(1)
                    Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888).also {
                        it.eraseColor(AColor.WHITE); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        }
    }.getOrNull()

    fun thumbs(file: File, width: Int = 240): List<Bitmap?> = (0 until pageCount(file)).map { render(file, it, width) }

    /** A page that's almost all white (a blank scan page). Pure on the pixel data. */
    fun isBlank(pixels: IntArray, threshold: Double = 0.995): Boolean {
        if (pixels.isEmpty()) return true
        val white = pixels.count { p -> ((p shr 16) and 0xFF) > 245 && ((p shr 8) and 0xFF) > 245 && (p and 0xFF) > 245 }
        return white.toDouble() / pixels.size >= threshold
    }
    fun isBlank(b: Bitmap): Boolean {
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height); return isBlank(px)
    }
}

/** Asks for the password of [f], a copy of the PDF called [called], and hands over one that opens. Every page that meets a locked PDF asks the same way. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PdfPassword(f: File, called: String, why: String, onOpen: (Uri) -> Unit) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var password by remember(f) { mutableStateOf("") }
    var note by remember(f) { mutableStateOf<String?>(null) }
    var busy by remember(f) { mutableStateOf(false) }
    // The keyboard opened over the box and its button: both are kept above it, and the keyboard's own tick opens the PDF.
    val view = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val keys = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current)
    androidx.compose.runtime.LaunchedEffect(keys, note) { if (keys > 0) { kotlinx.coroutines.delay(120); view.bringIntoView() } }
    fun go() {
        if (password.isEmpty() || busy) return
        busy = true
        val tried = password          // what was in the box when it was sent, whatever is typed meanwhile
        scope.launch {
            val out = File(File(ctx.cacheDir, "unlocked").also { it.mkdirs() }, called.replace("/", "-") + ".pdf")
            val ok = withContext(Dispatchers.IO) { PdfSecure.unlock(ctx, f, tried, out) }
            busy = false
            android.util.Log.i("NEWWORK", "NEWWORK|unlock|" + when (ok) { true -> "opened"; null -> "not the password"; false -> "couldn't be read" })
            when (ok) {
                true -> { f.delete(); onOpen(Uri.fromFile(out)) }
                null -> if (password == tried) note = "That password didn't open it — check it and try again."
                false -> note = "That password is right, but the file couldn't be read. It may be damaged."
            }
        }
    }
    Text("$called.pdf", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground, maxLines = 2)
    Text(I18n.t(why), fontSize = 13.sp, color = Handy.palette.textSecondary)
    Spacer(Modifier.size(8.dp))
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().bringIntoViewRequester(view)) {
    androidx.compose.material3.OutlinedTextField(password, { password = it; note = null }, singleLine = true, label = { Text(I18n.t("Its password")) },
        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { go() }), modifier = Modifier.fillMaxWidth().testTag("pdf-password"))
    note?.let { Text(I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp).testTag("pdf-pick-note")) }
    Spacer(Modifier.size(10.dp))
    HPrimaryButton(if (busy) "Opening…" else "Open it", enabled = password.isNotEmpty() && !busy, modifier = Modifier.testTag("pdf-unlock")) { go() }
    }
}

/**
 * "Choose a PDF" — the first screen of every PDF tool. One with a password is asked for it here and handed on unlocked, and
 * one that can't be opened says so, so no tool starts on a file it can't read. [unlocks] false: the tool deals with locks itself.
 */
@Composable
fun PdfPicker(line: String, mime: String = "application/pdf", unlocks: Boolean = true, onPicked: (Uri) -> Unit) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var locked by remember { mutableStateOf<File?>(null) }
    var called by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    // Handed to the tool, which still has to draw it: until its page is there this says so. "Choose a PDF" came back for that while, as if nothing had been picked.
    var handed by remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(handed) { if (handed > 0) { kotlinx.coroutines.delay(30_000); handed = 0 } }
    fun open(uri: Uri) {
        if (!unlocks) { onPicked(uri); return }
        locked = null; note = null; busy = true
        scope.launch {
            val f = withContext(Dispatchers.IO) { PdfCore.copy(ctx, uri) }
            val lock = f != null && withContext(Dispatchers.IO) { PdfSecure.isLocked(ctx, f) }
            val pages = if (f == null || lock) 0 else withContext(Dispatchers.IO) { PdfCore.pageCount(f) }
            busy = false
            when {
                lock -> { locked = f; called = PdfCore.name(ctx, uri) }
                pages == 0 -> { f?.delete(); note = "That PDF can't be opened. It may be damaged, or not really a PDF. Your file wasn't changed." }
                else -> { f?.delete(); handed++; onPicked(uri) }
            }
        }
    }
    val pick = com.handytools.app.tools.rememberLineFiles(setOf(com.handytools.app.tools.builder.Kind.PDF), busy = { busy }) { it?.let(::open) }
    val f = locked
    if (f != null) {
        PdfPassword(f, called, "This PDF is locked. Type its password to go on. What you make from it opens without one.") { locked = null; handed++; onPicked(it) }
        Spacer(Modifier.size(8.dp))
        HSecondaryButton("Choose a different PDF", modifier = Modifier.testTag("pdf-pick")) { pick.launch(arrayOf(mime)) }
        return
    }
    HPrimaryButton(if (busy || handed > 0) "Opening…" else "Choose a PDF", enabled = !busy && handed == 0, modifier = Modifier.testTag("pdf-pick")) { pick.launch(arrayOf(mime)) }
    note?.let { Text(I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp).testTag("pdf-pick-note")) }
}

/**
 * The finished file: a preview of what was made, then Save (pick where) or Share — same as the iPhone. When several came out
 * ([all]), both mean every one of them; pictures are saved to Photos. "Start again" goes back to choosing a file.
 */
@Composable
fun ResultCard(file: File, mime: String, preview: Bitmap?, line: String, all: List<File> = listOf(file), /** Its page still has it when it is opened again. */ stays: Boolean = false, onAgain: () -> Unit) {
    com.handytools.app.tools.AskForWork(if (stays) null else file)
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var said by remember(file) { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { (ctx.contentResolver.openOutputStream(uri) ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { o -> file.inputStream().use { it.copyTo(o) } } > 0 }.getOrDefault(false) }
            if (ok) com.handytools.app.tools.Handed.over()
            said = if (ok) "Saved." else "Couldn't save it there. Try Share instead."
        }
    }
    val pictures = mime.startsWith("image/")
    Column {
        Text(I18n.t("Ready"), fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MaterialTheme.colorScheme.onBackground)
        Text(com.handytools.app.I18n.t(line), fontSize = 13.sp, color = Handy.palette.textSecondary)
        Spacer(Modifier.size(10.dp))
        val img = remember(preview) { preview?.asImageBitmap() }
        if (img != null) Image(img, I18n.t("Preview"), contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, Handy.palette.border, RoundedCornerShape(12.dp)).testTag("pdf-preview"))
        Spacer(Modifier.size(12.dp))
        HPrimaryButton(if (all.size > 1) I18n.f("Share all %@", all.size) else "Share", modifier = Modifier.testTag("pdf-share")) { Share.files(ctx, all, mime) }
        Spacer(Modifier.size(8.dp))
        HSecondaryButton(if (!pictures) "Save to my files" else if (all.size > 1) I18n.f("Save all %@ to Photos", all.size) else "Save to Photos", modifier = Modifier.testTag("pdf-save")) {
            if (!pictures) save.launch(file.name)
            else scope.launch {
                val n = withContext(Dispatchers.IO) { all.count { com.handytools.app.tools.power.MediaEngine.saveToGallery(ctx, it.name, mime, com.handytools.app.tools.power.MediaEngine.Kind.IMAGE, file = it) != null } }
                said = if (n == all.size) "Saved to Photos." else "Couldn't save them. Try Share instead."
            }
        }
        said?.let { Text(I18n.t(it), fontSize = 13.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 6.dp).testTag("pdf-saved")) }
        Spacer(Modifier.size(8.dp))
        HSecondaryButton("Start again") { onAgain() }
    }
}
