package com.handytools.app.tools.power

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.tools.builder.Kind
import com.handytools.app.tools.builder.kindOf
import com.handytools.app.ui.HCard
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HandyTokens
import com.handytools.app.ui.ToolHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 14 Dec (Manan): "No matter what the entry point to the app is, we should handle it by offering to open the file first,
 * then all the options they might be interested in with that kind of file that Tenzy offers."
 *
 * Every file that comes in — Open with (ACTION_VIEW, any type, content:// or file://), Share (ACTION_SEND and
 * ACTION_SEND_MULTIPLE, any type), the Home tiles — waits here and lands on one file page: Open first, then everything
 * Tenzy has for that kind of file. A kind Tenzy doesn't know still gets the page: Open, Open with another app, Ask us.
 */
object FileArrivals {
    /** The files the last way in brought (one or several). Observed, so a second share while the page is up shows it. */
    var uris by mutableStateOf<List<Uri>>(emptyList())
    /** What each one said it is, when the sender said (null otherwise). */
    var mimes: Map<Uri, String> = emptyMap()
    /** The one file a "Each file" row opened on its own page. */
    var one: Uri? = null; set(v) { field = v; ArrivalsKept.note() }
    /** The file Open shows in File Opener. */
    var opening: Uri? = null; set(v) { field = v; ArrivalsKept.note() }
    /** Files opened on their own page (each of several, each file inside an archive), by their place in Back. */
    private val pages = ArrayList<Uri>()

    /** The route of a file's own page (`filepage/N`). */
    fun page(u: Uri): String = synchronized(pages) { pages += u; "filepage/${pages.size - 1}" }.also { ArrivalsKept.note() }
    fun pageAt(i: Int): Uri? = synchronized(pages) { pages.getOrNull(i) }

    fun give(list: List<Uri>, said: String? = null) {
        uris = list.distinct()
        ArrivalsKept.keep(uris)
        mimes = if (said != null && !said.endsWith("/*") && said != "*/*" && uris.size == 1) mapOf(uris[0] to said) else emptyMap()
    }

    internal fun allPages(): List<Uri> = synchronized(pages) { pages.toList() }
    /** The phone closed Tenzy while it was in the background: what was there comes back, from the copies kept on disk. */
    fun restore(ctx: Context) {
        val was = ArrivalsKept.read(ctx) ?: return
        uris = was.uris; mimes = emptyMap(); one = was.one; opening = was.opening; synchronized(pages) { pages.clear(); pages += was.pages }
        ArrivalsKept.note()
    }
    /** For the tests: as after the phone closed the app. */
    internal fun forget() { uris = emptyList(); mimes = emptyMap(); synchronized(pages) { pages.clear() }; seen.clear() }

    /** Every file an intent carries: Open with's data, a share's stream or streams, and any in its clip data. Plain
     *  shared text or a web link is not a file (the share-a-link screen handles those). */
    fun from(i: Intent?): List<Uri> {
        if (i == null) return emptyList()
        val out = mutableListOf<Uri>()
        fun add(u: Uri?) { if (u != null && (u.scheme == "content" || u.scheme == "file") && u !in out) out += u }
        when (i.action) {
            Intent.ACTION_VIEW -> add(i.data)
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION") add(i.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION") val list = i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                list?.forEach { add(it) }
            }
            else -> return emptyList()
        }
        if (i.action == Intent.ACTION_SEND || i.action == Intent.ACTION_SEND_MULTIPLE) {
            val clip: ClipData? = i.clipData
            if (clip != null) for (k in 0 until clip.itemCount) add(clip.getItemAt(k).uri)
        }
        return out
    }

    private val seen = java.util.concurrent.ConcurrentHashMap<Uri, String>()
    /** The type of a file: from what's in it, else what the sender said, else what the phone knows, else from its name. */
    fun mimeOf(ctx: Context, u: Uri): String = seen.getOrPut(u) { look(ctx, u) }
    private fun look(ctx: Context, u: Uri): String {
        val head = runCatching { ctx.contentResolver.openInputStream(u)?.use { s -> val b = ByteArray(FileSniff.HEAD); var n = 0; while (n < b.size) { val r = s.read(b, n, b.size - n); if (r < 0) break; n += r }; b.copyOf(n) } }.getOrNull()
        val m = FileSniff.corrected(said(ctx, u), head)
        // 26 Dec: an MP4 or WebM with no picture in it is a recording: the sound tools are its tools.
        if (head != null && m.startsWith("video/") && (FileSniff.isMp4(head) || m == "video/webm" || m == "video/x-matroska") && FileViewer.soundOnly(ctx, u)) return FileViewer.soundKind(m)
        return m
    }
    private fun said(ctx: Context, u: Uri): String {
        mimes[u]?.let { return it }
        val known = runCatching { ctx.contentResolver.getType(u) }.getOrNull()
        if (!known.isNullOrBlank() && known != "application/octet-stream") return known
        val ext = (u.lastPathSegment ?: "").substringAfterLast('.', "").lowercase()
        return android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: known ?: "application/octet-stream"
    }
}

/** What the Open row says under its title. */
private fun openLine(kind: Kind?, archive: Boolean): String = when {
    archive -> "See what's inside"
    kind == Kind.VIDEO || kind == Kind.AUDIO -> "Play it here"
    kind == Kind.IMAGE -> "See it full size"
    else -> "Read it here"
}

/** Open — the first row on every file page. */
@Composable
fun OpenFirstRow(line: String, onClick: () -> Unit) {
    OptionRow(Icons.Outlined.Visibility, "Open", line, Modifier.testTag("file-open"), onClick = onClick)
}

@Composable
internal fun OptionRow(icon: ImageVector?, title: String, line: String, modifier: Modifier = Modifier, pro: Boolean = false, onClick: () -> Unit) {
    HCard(modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(HandyTokens.Space12), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon ?: Icons.Outlined.AutoAwesome, null, Modifier.size(26.dp), tint = HandyColors.Accent)
            Spacer(Modifier.width(HandyTokens.Space12))
            Column(Modifier.weight(1f)) {
                Text(I18n.t(title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(I18n.t(line), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (pro) com.handytools.app.ui.ProMark()
            Icon(Icons.Outlined.ChevronRight, null, tint = Handy.palette.textSecondary)
        }
    }
}

/**
 * The file page. One file of a kind Tenzy has tools for: Open, then those tools (the share-to-tool list, which carries
 * every ready-made and own tool for that kind, and the sound tools for a recording or a video). Any other file: Open,
 * Open with another app, and — for a kind no reader here knows — Ask us. Several files: Open (each one shown), send
 * them all, and each file with its own page.
 */
@Composable
fun FileOptionsScreen(uris: List<Uri>, onOpen: (Uri) -> Unit, onOpenAll: () -> Unit, onOne: (Uri) -> Unit) {
    val ctx = LocalContext.current
    if (uris.isEmpty()) {
        var got by remember { mutableStateOf<List<Uri>>(emptyList()) }
        if (got.isNotEmpty()) { FileOptionsScreen(got, onOpen, onOpenAll, onOne); return }
        val pick = com.handytools.app.tools.rememberManyFiles { if (it.isNotEmpty()) got = it }
        Column(Modifier.fillMaxWidth().padding(HandyTokens.Gutter)) {
            ToolHeader(I18n.t("File options"), I18n.t("Nothing came through from that app. Try sharing it again, or open the file from the Files app."), art = "fileviewer")
            Spacer(Modifier.height(HandyTokens.Space12))
            com.handytools.app.ui.HPrimaryButton("Open a file", Modifier.fillMaxWidth().testTag("have-open")) { pick.launch(arrayOf("*/*")) }
        }
        return
    }
    if (uris.size > 1) { ManyFiles(uris, onOpenAll, onOne); return }
    val u = uris[0]
    var meta by remember(u) { mutableStateOf<FileViewer.Meta?>(null) }
    var text by remember(u) { mutableStateOf<String?>(null) }
    var old by remember(u) { mutableStateOf(false) }
    LaunchedEffect(u) {
        val probed = withContext(Dispatchers.IO) { runCatching { FileViewer.probe(ctx, u) }.getOrNull() }
        // Old video (VOB, MPEG-2, WMV, Flash, Real, camcorder) this phone can't play: made into an MP4 first.
        if (probed?.kind == FileViewer.Kind.VIDEO) old = withContext(Dispatchers.IO) { LegacyVideo.needsConvert(ctx, u, probed.name) }
        // 26 Dec: sound the phone can't play (AIFF, CAF, WMA): made into an M4A first, the same way.
        if (probed?.kind == FileViewer.Kind.AUDIO) old = withContext(Dispatchers.IO) { LegacyVideo.soundNeedsConvert(ctx, u) }
        meta = probed
        // A text file: its words, so the text tools can run on them.
        val k = meta?.kind
        val size = meta?.size ?: 0L
        if (k != null && k in setOf(FileViewer.Kind.TEXT, FileViewer.Kind.CSV, FileViewer.Kind.JSON, FileViewer.Kind.XML) && size in 1L..1_000_000L) {
            text = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(u)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull() }
        }
    }
    val m = meta
    // What's wrong with it, said before anything is offered for it.
    var wrong by remember(u) { mutableStateOf<String?>(null) }
    var checked by remember(u) { mutableStateOf(false) }
    LaunchedEffect(u) { wrong = withContext(Dispatchers.IO) { fault(ctx, u) }; checked = true }
    if (m == null || !checked) {
        Column(Modifier.fillMaxWidth().padding(HandyTokens.Gutter)) { CircularProgressIndicator(color = HandyColors.Accent) }
        return
    }
    val mime = FileArrivals.mimeOf(ctx, u).takeIf { it != "application/octet-stream" } ?: m.mime
    val kind: Kind? = when (m.kind) {
        FileViewer.Kind.IMAGE -> Kind.IMAGE
        FileViewer.Kind.VIDEO -> Kind.VIDEO
        FileViewer.Kind.AUDIO -> Kind.AUDIO
        FileViewer.Kind.PDF -> Kind.PDF
        FileViewer.Kind.TEXT, FileViewer.Kind.CSV, FileViewer.Kind.JSON, FileViewer.Kind.XML -> if (!text.isNullOrBlank()) Kind.TEXT else null
        else -> kindOf(mime, false)
    }
    val line = openLine(kind, m.kind == FileViewer.Kind.ARCHIVE)
    if (wrong == GONE) {
        Column(Modifier.fillMaxWidth().padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
            ToolHeader(I18n.t("This file couldn't be opened"), I18n.t("The app it came from didn't let Tenzy read it. Share it again from there."))
        }
        return
    }
    if (wrong == EMPTY) {
        Column(Modifier.fillMaxWidth().padding(HandyTokens.Gutter).testTag("file-empty"), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
            ToolHeader(EMPTY, m.name)
            Text(I18n.t("There is nothing in it, so nothing can be done with it. It may not have downloaded all the way: get it or have it sent again."), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
        }
        return
    }
    // Damaged: said plainly, and no tool is offered that would only fail on it.
    wrong?.takeIf { it != com.handytools.app.tools.DamagedFile.LOCKED }?.let { why ->
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
            FileHead(u, m); WrongNote(why, u)
            if (why == com.handytools.app.tools.DamagedFile.CUT) OpenFirstRow(line) { onOpen(u) }
            // A kind this phone can't play is not damaged: the way on is another app, put first.
            val kindOnly = why in com.handytools.app.tools.DamagedFile.KINDS
            if (!kindOnly) Text(I18n.t("It may not have downloaded all the way: get it or have it sent again."), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
            OptionRow(Icons.Outlined.OpenInNew, "Open with another app", if (kindOnly) "An app that plays this kind can open it" else "Send it to an app made for it", Modifier.testTag("file-open-with")) { openExternally(ctx, u, m.mime) }
            OptionRow(Icons.Outlined.Share, "Share or save", "Send it on, or keep a copy", Modifier.testTag("file-share")) { shareAll(ctx, listOf(u)) }
        }
        return
    }
    if ((kind == Kind.VIDEO || kind == Kind.AUDIO) && old) { OldVideoPage(u, m, line, onOpen, sound = kind == Kind.AUDIO); return }
    if (kind != null) {
        // The share-to-tool page, with Open put first.
        val toolMime = when (kind) { Kind.IMAGE -> if (mime.startsWith("image/")) mime else "image/*"; Kind.VIDEO -> if (mime.startsWith("video/")) mime else "video/*"
            Kind.AUDIO -> if (mime.startsWith("audio/")) mime else "audio/*"; Kind.PDF -> "application/pdf"; else -> null }
        com.handytools.app.tools.builder.ShareToToolScreen(
            uri = if (kind == Kind.TEXT) null else u, mime = toolMime, text = if (kind == Kind.TEXT) text else null,
            otherWay = "Open with another app", onOpenInstead = { openExternally(ctx, u, m.mime) },
            openFirst = { onOpen(u) }, openLine = line, head = { FileHead(u, m); wrong?.let { WrongNote(it, u) } },
            // A receipt leads with its own job, before the long list.
            lead = if (kind != Kind.IMAGE) null else ({
                val one = remember(u) { listOf(u) }
                val look = rememberPileLook(one, remember(u) { mapOf(u to Kind.IMAGE) })
                val openTool = com.handytools.app.LocalOpenTool.current
                if (look.slips.isNotEmpty()) ReceiptsCard(one, look)
                else if (look.kinds[u] == PileKind.TABLE) LeadCard(I18n.t("Copy the table"), I18n.t("Into a spreadsheet, each value under its own heading."), "Copy it", "lead-table") { com.handytools.app.tools.ToolInbox.give(ctx, "scancsv", one); openTool?.invoke("scancsv") }
                else if (look.unread(one).isNotEmpty() && !look.stopped) UnreadCard(one, 1, look)
            }))
        return
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        ToolHeader(I18n.t("File options"), m.name + " · " + m.typeLabel + " · " + FileViewer.humanSize(m.size), art = "fileviewer")
        OpenFirstRow(line) { onOpen(u) }
        OptionRow(Icons.Outlined.OpenInNew, "Open with another app", "Send it to an app made for it", Modifier.testTag("file-open-with")) { openExternally(ctx, u, m.mime) }
        OptionRow(Icons.Outlined.Share, "Share or save", "Send it on, or keep a copy", Modifier.testTag("file-share")) { shareAll(ctx, listOf(u)) }
        // A kind Tenzy reads (an Outlook message) isn't one to ask us for.
        if (m.kind == FileViewer.Kind.BINARY && m.typeLabel != "Outlook message") AskForType(m.name)
    }
}

private const val GONE = "gone"
internal const val EMPTY = "This file is empty"
/** Why a file can't be used as it is: [GONE] (the sender's permission ended), a damaged photo, a locked PDF. Null: nothing wrong. */
internal fun fault(ctx: Context, u: Uri): String? {
    val mime = runCatching { FileArrivals.mimeOf(ctx, u) }.getOrDefault("")
    val first = runCatching { (ctx.contentResolver.openInputStream(u) ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { it.read() } }.getOrNull() ?: return GONE
    if (first < 0) return EMPTY
    val name = runCatching { FileViewer.displayName(ctx, u) }.getOrDefault("")
    return com.handytools.app.tools.DamagedFile.why(ctx, u, mime, name)
}

/** What was brought: a small picture of it (tap it to see it whole), its name and size. */
@Composable
private fun FileHead(u: Uri, m: FileViewer.Meta) {
    Row(Modifier.fillMaxWidth().testTag("file-head"), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Box(Modifier.width(76.dp)) { ThumbRow(remember(u) { listOf(u) }, named = false) }
        Spacer(Modifier.width(HandyTokens.Space12))
        Column(Modifier.weight(1f)) {
            Text(m.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(m.typeLabel + " · " + FileViewer.humanSize(m.size), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
    }
}
@Composable
private fun WrongNote(what: String, u: Uri) {
    val ctx = LocalContext.current; val openTool = com.handytools.app.LocalOpenTool.current
    HCard(Modifier.fillMaxWidth().testTag("file-wrong")) {
        Column(Modifier.padding(HandyTokens.Space12), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space8)) {
            Text(I18n.t(what), style = MaterialTheme.typography.titleSmall)
            if ("password" in what) com.handytools.app.ui.HPrimaryButton("Take the password off", Modifier.fillMaxWidth().testTag("file-unlock")) {
                com.handytools.app.tools.ToolInbox.give(ctx, "pdfprotect", listOf(u)); openTool?.invoke("pdfprotect") }
        }
    }
}

/**
 * Old video: Open first (it converts and plays there), and while the MP4 is being made a live card with the time left;
 * then the same page as any video, where every video tool gets the MP4. If it can't be read, the ways on.
 */
@Composable
private fun OldVideoPage(u: Uri, m: FileViewer.Meta, line: String, onOpen: (Uri) -> Unit, sound: Boolean = false) {
    val ctx = LocalContext.current
    val job = remember(u) { LegacyJobs.start(ctx, u, m.name, "fileoptions") }
    val out = job.output
    if (out != null) {
        val mp4 = remember(out) { LegacyJobs.shareable(ctx, out) }
        com.handytools.app.tools.builder.ShareToToolScreen(uri = mp4, mime = if (sound) "audio/mp4" else "video/mp4", otherWay = "Open with another app", head = { FileHead(u, m) },
            onOpenInstead = { openExternally(ctx, u, m.mime) }, openFirst = { onOpen(u) }, openLine = line)
        return
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space12)) {
        ToolHeader(I18n.t("File options"), m.name + " · " + m.typeLabel + " · " + FileViewer.humanSize(m.size), art = "fileviewer")
        OpenFirstRow(line) { onOpen(u) }
        if (!job.failed) {
            LegacyConvertCard(job, m.name.substringAfterLast('.', ""))
            Text(I18n.t(if (sound) "Getting your recording ready — it's made into an M4A on your phone first." else "Getting your video ready for this tool — it's made into an MP4 on your phone first."),
                style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
        OptionRow(Icons.Outlined.OpenInNew, "Open with another app", "Send it to an app made for it", Modifier.testTag("file-open-with")) { openExternally(ctx, u, m.mime) }
        OptionRow(Icons.Outlined.Share, "Share or save", "Send it on, or keep a copy", Modifier.testTag("file-share")) { shareAll(ctx, listOf(u)) }
        if (job.failed) AskForType(m.name)
    }
}

/** Open, for several files: each one shown, one after another, the way File Opener shows it. */
@Composable
fun OpenAllScreen(uris: List<Uri>) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(HandyTokens.Gutter), verticalArrangement = Arrangement.spacedBy(HandyTokens.Space16)) {
        ToolHeader(I18n.t("Open"), uris.size.toString() + " " + I18n.t("files"))
        uris.forEach { u -> Column(Modifier.testTag("opened-file")) { FilePreview(u) } }
    }
}

internal fun shareAll(ctx: Context, uris: List<Uri>) {
    runCatching {
        val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
                else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        i.type = "*/*"
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, I18n.t("Share")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { android.widget.Toast.makeText(ctx, com.handytools.app.I18n.t("Nothing on this phone can take that file."), android.widget.Toast.LENGTH_SHORT).show() }
}
