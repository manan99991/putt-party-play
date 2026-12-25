package com.handytools.app.tools.audio

import android.content.Context
import android.media.MediaPlayer
import android.media.PlaybackParams
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.handytools.app.I18n
import com.handytools.app.I18n.t
import com.handytools.app.tools.Share
import com.handytools.app.tools.power.VoiceNote
import com.handytools.app.tools.power.VoiceNotes
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Plays a kept recording: the moment it is at, 10 seconds back and on, and 1, 1.5 or 2 times as fast (the iPhone's LinePlayer). Main thread only. */
class LinePlayer {
    companion object { /** The player last opened, so a test can see its state. */ @Volatile var last: LinePlayer? = null }
    private var mp: MediaPlayer? = null
    var playing by mutableStateOf(false); private set
    var now by mutableStateOf(0.0); private set
    var length by mutableStateOf(0.0); private set
    var speed by mutableFloatStateOf(1f)
    // The state is read first: read after a plain field that was still empty, the page never heard the length come and the bar never showed.
    val ready get() = length > 0 && mp != null
    /** Why the last recording couldn't be opened, for the tests. */
    var why: String? = null; private set

    fun load(path: String) {
        close()
        val made = runCatching { MediaPlayer().apply { setDataSource(path); prepare(); setOnCompletionListener { this@LinePlayer.playing = false; this@LinePlayer.now = 0.0; runCatching { seekTo(0) } } } }
        mp = made.getOrNull(); why = made.exceptionOrNull()?.let { "$it" }
        length = (mp?.duration ?: 0).coerceAtLeast(0) / 1000.0
        if (mp != null && length <= 0) why = "no length: ${mp?.duration}"
        last = this
    }
    fun toggle() { if (playing) pause() else play() }
    fun pause() { runCatching { mp?.pause() }; playing = false }
    /** From [from] seconds when given; at the chosen speed (a paused player would start on its own if the speed were set while paused). */
    fun play(from: Double? = null) {
        val p = mp ?: return
        if (from != null) { now = from.coerceIn(0.0, length); runCatching { p.seekTo((now * 1000).toInt()) } }
        runCatching { p.playbackParams = (p.playbackParams ?: PlaybackParams()).setSpeed(speed) }
        runCatching { p.start(); playing = true }
    }
    fun pick(s: Float) { speed = s; if (playing) runCatching { mp?.let { it.playbackParams = it.playbackParams.setSpeed(s) } } }
    fun jump(s: Double) { val t = (now + s).coerceIn(0.0, (length - 0.2).coerceAtLeast(0.0)); now = t; runCatching { mp?.seekTo((t * 1000).toInt()) } }
    fun tick() { mp?.let { if (playing) now = runCatching { it.currentPosition / 1000.0 }.getOrDefault(now) } }
    fun close() { runCatching { mp?.release() }; mp = null; playing = false; now = 0.0; length = 0.0 }
}

/** Back 10 seconds, play, on 10 seconds, the time, and the speeds. */
@Composable
fun LinePlayerBar(player: LinePlayer) {
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ player.jump(-10.0) }, Modifier.testTag("note-back")) { Icon(Icons.Outlined.Replay10, t("Back 10 seconds"), tint = HandyColors.Accent) }
                IconButton({ player.toggle() }, Modifier.testTag("note-play")) { Icon(if (player.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, t(if (player.playing) "Pause" else "Play"), tint = HandyColors.Accent) }
                IconButton({ player.jump(10.0) }, Modifier.testTag("note-forward")) { Icon(Icons.Outlined.Forward10, t("Forward 10 seconds"), tint = HandyColors.Accent) }
                Text(NoteLine.clock(player.now) + " / " + NoteLine.clock(player.length), Modifier.weight(1f).testTag("note-clock"), fontSize = 13.sp, color = Handy.palette.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1f to "1×", 1.5f to "1.5×", 2f to "2×").forEach { (s, l) -> HChip(l, player.speed == s) { player.pick(s) } }
            }
        }
    }
    LaunchedEffect(player.playing) { while (player.playing && isActive) { player.tick(); delay(250) } }
}

/** Kept notes and meetings, newest first: search, open, delete (iPhone's SavedNotesList). [kind] null shows both, at most [most]. */
@Composable
fun SavedNotesList(kind: String?, most: Int = Int.MAX_VALUE, refresh: Int = 0, onOpen: ((VoiceNote) -> Unit)? = null) {
    val ctx = LocalContext.current
    var bump by remember { mutableStateOf(0) }
    val mine = remember(kind, refresh, bump) { VoiceNotes.of(ctx, kind) }
    var find by remember { mutableStateOf("") }
    var all by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<VoiceNote?>(null) }
    if (mine.isEmpty()) return
    val f = find.trim()
    val hits = mine.filter { n -> f.isEmpty() || n.title.contains(f, true) || n.transcript.contains(f, true) || n.lines.any { it.who?.contains(f, true) == true } }
    val shown = hits.take(if (all || f.isNotEmpty()) Int.MAX_VALUE else minOf(most, 10))
    Column(Modifier.fillMaxWidth().testTag("saved-notes"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(t(if (kind == "meeting") "Past meetings" else if (kind == "voice") "Saved notes" else "Latest notes"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
            Text("${mine.size}", fontSize = 12.sp, color = Handy.palette.textSecondary)
        }
        if (mine.size > 2) OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth().testTag("notes-search"), placeholder = { Text(t("Search notes")) }, singleLine = true)
        shown.forEach { n ->
            HCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (n.kind == "meeting") Icons.Outlined.Groups else Icons.Outlined.GraphicEq, null, tint = HandyColors.Accent)
                    Column(Modifier.weight(1f).padding(start = 10.dp).clickable { if (onOpen != null) onOpen(n) else open = n }.testTag("note-open")) {
                        Text(n.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
                        if (n.transcript.isNotBlank()) Text(n.transcript, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Handy.palette.textSecondary)
                        Text(VoiceNotes.fmt(n.durationMs) + " · " + t(VoiceNotes.dateLabel(n.createdAt)), fontSize = 11.sp, color = Handy.palette.textSecondary)
                    }
                    IconButton({ VoiceNotes.delete(ctx, n); bump++; android.widget.Toast.makeText(ctx, t("It goes to Recently deleted for 30 days."), android.widget.Toast.LENGTH_SHORT).show() }) {
                        Icon(Icons.Outlined.Delete, t("Delete"), tint = Handy.palette.textSecondary)
                    }
                }
            }
        }
        if (!all && f.isEmpty() && hits.size > shown.size) Text(t("Show all"), Modifier.clickable { all = true }.padding(vertical = 6.dp), color = HandyColors.Accent, fontWeight = FontWeight.SemiBold)
        if (f.isNotEmpty() && hits.isEmpty()) Text(t("Not found in your notes."), fontSize = 12.sp, color = Handy.palette.textSecondary)
    }
    open?.let { n -> NotePage(n) { open = null; bump++ } }
}

/** One kept note or meeting on its own page: hear it, tap a line to hear that moment, find a word, who said it, change the words, ask about it, send it. */
@Composable
fun NotePage(start: VoiceNote, close: () -> Unit) {
    val done = remember { arrayOfNulls<() -> Unit>(1) }   // not a state: handing it over must not redraw the page
    com.handytools.app.ui.SolidDialog({ done[0]?.invoke() ?: close() }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        NotePageBody(start, close) { done[0] = it }
    }
}

/** The page itself, so it can be shown and tested on its own; [onBack] hands over what closing does (it keeps words being changed). */
@Composable
fun NotePageBody(start: VoiceNote, close: () -> Unit, onBack: ((() -> Unit) -> Unit) = {}) {
    val ctx = LocalContext.current
    var note by remember(start.id) { mutableStateOf(start) }
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    fun keep(n: VoiceNote) { note = n; VoiceNotes.put(ctx, n) }
    fun done() { if (editing) { val l = NoteLine.rejoined(note.allLines, draft); keep(note.copy(lines = l, transcript = NoteLine.text(l))) }; close() }
    onBack { done() }
    run {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).testTag("note-page")) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t(if (note.kind == "meeting") "Meeting" else "Voice note"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                com.handytools.app.ui.HTextButton(t("Done"), Modifier.testTag("note-done")) { done() }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(note.title, { keep(note.copy(title = it)) }, Modifier.fillMaxWidth().testTag("note-title"), label = { Text(t("Title")) }, singleLine = true)
                Text(java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.FULL, java.text.DateFormat.SHORT).format(java.util.Date(note.createdAt)), fontSize = 12.sp, color = Handy.palette.textSecondary)
                if (editing) {
                    OutlinedTextField(draft, { draft = it }, Modifier.fillMaxWidth().testTag("note-editor"), minLines = 8)
                    HPrimaryButton("Keep these words", Modifier.fillMaxWidth().testTag("note-keep")) { val l = NoteLine.rejoined(note.allLines, draft); keep(note.copy(lines = l, transcript = NoteLine.text(l))); editing = false }
                    HSecondaryButton("Leave it as it was", Modifier.fillMaxWidth()) { editing = false }
                } else {
                    NoteLinesWithSound(note.allLines, if (note.file.exists()) note.file.absolutePath else null) { keep(note.copy(lines = it)) }
                    HSecondaryButton("Change the words", Modifier.fillMaxWidth().testTag("note-edit")) { draft = NoteLine.text(note.allLines); editing = true }
                    HPrimaryButton("Share the words", Modifier.fillMaxWidth().testTag("note-share-words")) { Share.text(ctx, note.title + "\n\n" + NoteLine.script(note.allLines)) }
                    if (note.file.exists()) HSecondaryButton(I18n.t("Share the sound") + " · " + android.text.format.Formatter.formatShortFileSize(ctx, note.file.length()), Modifier.fillMaxWidth().testTag("note-share-sound")) { shareSound(ctx, note) }
                }
            }
        }
    }
}

/** The lines with the recording: the player above, a tap on a line's time plays from there. */
@Composable
fun NoteLinesWithSound(lines: List<NoteLine>, sound: String?, onChange: (List<NoteLine>) -> Unit = {}) {
    val player = remember { LinePlayer() }
    DisposableEffect(sound) { if (sound != null) player.load(sound); onDispose { player.close() } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (player.ready) LinePlayerBar(player)
        com.handytools.app.tools.ask.NoteLinesCard(lines, onChange, onHear = if (player.ready) ({ at -> player.play(from = at) }) else null,
            now = if (player.ready && player.now > 0) NoteLine.playing(lines, player.now) else null)
    }
}

/** The recording sent as an ordinary .m4a named after the note. */
fun shareSound(ctx: Context, note: VoiceNote) {
    val safe = note.title.replace(Regex("[\\\\/:*?\"<>|…]"), "").trim().take(60).ifEmpty { "Tenzy" }
    val out = java.io.File(java.io.File(ctx.cacheDir, "share-sound").apply { mkdirs() }, "$safe.${note.file.extension.ifEmpty { "m4a" }}")
    runCatching { note.file.copyTo(out, overwrite = true) }.onSuccess { Share.file(ctx, out, if (out.extension == "m4a") "audio/mp4" else "audio/*") }
}
