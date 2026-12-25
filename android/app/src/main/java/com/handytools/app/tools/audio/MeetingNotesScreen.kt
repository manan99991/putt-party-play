package com.handytools.app.tools.audio

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n.t
import com.handytools.app.LocalOpenTool
import com.handytools.app.tools.Share
import com.handytools.app.tools.ai.OnDeviceAI
import com.handytools.app.tools.power.FileTranscriber
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.PowerToolPage
import java.io.File

/** Everything Meeting Notes made from one recording. */
data class MeetingOut(val name: String, val transcript: String, val digest: MeetingDigest.Result, val subject: String, val email: String, /** Kept in Past meetings with its sound. */ val kept: com.handytools.app.tools.power.VoiceNote? = null) {
    fun allText(): String = buildString {
        append(digest.headline).append("\n\n")
        if (digest.points.isNotEmpty()) { append(t("Summary")).append(":\n"); digest.points.forEach { append("• ").append(it).append('\n') }; append('\n') }
        if (digest.decisions.isNotEmpty()) { append(t("Decisions")).append(":\n"); digest.decisions.forEach { append("• ").append(it).append('\n') }; append('\n') }
        append(t("To-dos")).append(":\n")
        if (digest.actions.isEmpty()) append(t("No to-dos were agreed in this meeting.")).append('\n') else digest.actions.forEach { append("☐ ").append(it.line).append('\n') }
        append("\n").append(t("Transcript")).append(":\n").append(transcript)
    }
}

/** Reads the whole recording on the phone, then writes the notes. Throws [AudioCore.Failure] with a plain reason. */
suspend fun meetingNotes(ctx: Context, uri: Uri, name: String, spoken: String? = null, report: (Float) -> Unit): MeetingOut {
    if (!FileTranscriber.isSupported(ctx)) throw AudioCore.Failure("Writing out a recording needs Android 13 or newer with speech recognition. Talk and take notes works on this phone: it writes as you speak.")
    val info = AudioCore.info(ctx, uri) ?: throw AudioCore.Failure(AudioCore.NO_AUDIO)
    // The recogniser takes plain 16 kHz mono sound best; a video or an odd format is made into that first.
    val wav = File(ctx.cacheDir, "meeting-${System.nanoTime()}.wav")
    val text = try {
        AudioCore.render(ctx, listOf(AudioCore.Piece(uri)), wav, AudioMath.Format.WAV, channels = 1, rate = 16_000) { report(it * 0.1f) }
        report(0.1f)
        FileTranscriber.transcribe(ctx, wav, (info.durationSec * 1000).toLong(), spoken)
    } finally { wav.delete() }
    if (text.isNullOrBlank()) throw AudioCore.Failure(FileTranscriber.whyNot("No speech was found in this recording. Try a clearer one, or check the phone's speech language in Settings."))
    report(0.8f)
    val d = MeetingDigest.onDevice(text, { i, p -> OnDeviceAI.ask(i, p, 50_000) }) { i, n -> report(0.8f + 0.18f * i / n) } ?: MeetingDigest.builtIn(text)
    val (subject, body) = MeetingDigest.email(d, MeetingDigest.people(d), name)
    val kept = keepMeeting(ctx, uri, text, info.durationSec, d.headline.ifBlank { name })
    report(1f)
    return MeetingOut(name, text, d, subject, body, kept)
}

/** The meeting kept by itself in Past meetings with its sound (a video: only the sound), as on the iPhone. Never stops the notes when it can't. */
fun keepMeeting(ctx: Context, uri: Uri, text: String, seconds: Double, title: String): com.handytools.app.tools.power.VoiceNote? = runCatching {
    val m4a = File(ctx.cacheDir, "meeting-keep-${System.nanoTime()}.m4a")
    val sound = runCatching { AudioCore.render(ctx, listOf(AudioCore.Piece(uri)), m4a, AudioMath.Format.M4A, bitRate = 64_000, channels = 1) }.getOrNull()
    if (sound == null || !sound.exists() || sound.length() < 500) { m4a.delete(); return@runCatching null }
    com.handytools.app.tools.power.VoiceNotes.add(ctx, sound, text, (seconds * 1000).toLong(), title.take(60), kind = "meeting", lines = NoteLine.spread(text, seconds))
}.getOrNull()

/**
 * Meeting Notes (the iPhone's MeetingNotesView): a recorded meeting, call or interview — or one recorded right here —
 * written out on the phone, then a headline, the key points, what was decided, a to-do list with who and when, and a
 * crisp follow-up email ready to send. Nothing is uploaded.
 */
@Composable
fun MeetingNotesScreen() {
    val ctx = LocalContext.current
    val job = remember { AudioJobs.state("meetingnotes") }
    val openTool = LocalOpenTool.current
    DisposableEffect(Unit) { onDispose { job.clear() } }

    fun run(f: Pair<Uri, String>) {
        job.clear()
        AudioJobs.start(ctx, "meetingnotes", t("Writing out the meeting…"), "Meeting Notes") { report, _ ->
            val name = if (AudioMath.looksMachineMade(f.second) || f.second == t("My recording")) t("our meeting") else f.second
            val out = meetingNotes(ctx, f.first, name, com.handytools.app.tools.SpokenLanguage.of(ctx, "meetingnotes"), report)
            AudioJobs.Result(emptyList(), "text/plain", out.digest.headline, extra = out, used = listOf(AudioCore.Piece(f.first)), damaged = FileTranscriber.stoppedEarly())
        }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) { AudioInbox.take("meetingnotes")?.let { run(it) } }

    PowerToolPage("meetingnotes", compactHeader = job.result != null || job.running) {
        com.handytools.app.tools.AskForWork(job.result)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val out = job.result?.extra as? MeetingOut
            when {
                out != null -> { job.result?.damaged?.let { DamagedPart(it) }; MeetingResult(out) { job.clear() } }
                job.running -> ProgressCard(job)
                else -> {
                    SoundPickCard("Record the meeting here, or choose a recorded meeting, call or interview. Tenzy turns it into notes — on your phone.",
                        note = "Works with M4A, MP3, WAV, OGG and the sound from a video.") { run(it.first()) }
                    com.handytools.app.tools.SpokenLanguageMenu("meetingnotes")
                    job.error?.let { e ->
                        ErrorLine(e)
                        if (e.contains("Talk and take notes")) HSecondaryButton("Open Talk and take notes") { openTool?.invoke("voice") }
                    }
                    if (job.error == null) ExampleCard("Team call, 24 minutes", "Recording", "5 points · 4 to-dos · email")
                    SavedNotesList("meeting")
                }
            }
        }
    }
}

private fun copy(ctx: Context, text: String) {
    com.handytools.app.tools.LongCopy.copy(ctx, "Tenzy", text)
}

@Composable
private fun Section(title: String, copyText: String, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text(t(title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                Text(t(if (copied) "Copied" else "Copy"), style = MaterialTheme.typography.labelLarge, color = HandyColors.Accent,
                    modifier = Modifier.clickable { copy(ctx, copyText); copied = true })
            }
            content()
        }
    }
}

@Composable
private fun MeetingResult(out: MeetingOut, again: () -> Unit) {
    val ctx = LocalContext.current
    val d = out.digest
    Text(d.headline, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
    Caption(t(if (d.engine == MeetingDigest.Engine.ON_DEVICE) "Written by your phone's own AI." else "Picked from what was said, on your phone."))
    if (d.points.isNotEmpty()) Section("Summary", d.points.joinToString("\n") { "• $it" }) { d.points.forEach { Body("• $it") } }
    if (d.decisions.isNotEmpty()) Section("Decisions", d.decisions.joinToString("\n") { "• $it" }) { d.decisions.forEach { Body("• $it") } }
    Section("To-dos", d.actions.joinToString("\n") { "☐ " + it.line }) {
        if (d.actions.isEmpty()) Caption(t("No to-dos were agreed in this meeting.")) else d.actions.forEach { Body("☐ " + it.line) }
        if (d.actions.isNotEmpty()) ToReminders(d.actions)
    }
    Section("Follow-up email", "Subject: ${out.subject}\n\n${out.email}") {
        Body(t("Subject:") + " " + out.subject, bold = true)
        Column(Modifier.fillMaxWidth().heightIn(max = 180.dp).verticalScroll(rememberScrollState())) { Body(out.email) }
        HSecondaryButton("Open in email") {
            if (!Share.sendTo(ctx, "mail", emptyList(), out.subject, out.email, emptyList(), "text/plain")) Share.text(ctx, "Subject: ${out.subject}\n\n${out.email}")
        }
    }
    Section("Transcript", out.transcript) {
        Column(Modifier.fillMaxWidth().heightIn(max = 200.dp).verticalScroll(rememberScrollState())) { Body(out.transcript) }
    }
    val kept = out.kept
    if (kept != null) {
        NoteLinesWithSound(kept.allLines, kept.file.absolutePath) { l -> com.handytools.app.tools.power.VoiceNotes.put(ctx, kept.copy(lines = l)) }
    } else com.handytools.app.tools.ask.NoteLinesCard(remember(out.transcript) { com.handytools.app.tools.ask.linesOf(out.transcript) })
    com.handytools.app.tools.TranslateWords(out.transcript)
    HPrimaryButton("Share all notes") { Share.text(ctx, out.allText()) }
    HSecondaryButton("Save notes as a file") {
        val f = AudioCore.outFile(ctx, out.name + " notes", "txt"); f.writeText(out.allText())
        Share.file(ctx, f, "text/plain")
    }
    Caption(t("Transcribed on your phone; nothing is uploaded."))
    Text(t("Choose a different recording"), style = MaterialTheme.typography.labelLarge, color = HandyColors.Accent, modifier = Modifier.clickable { again() }.padding(vertical = 6.dp))
}

/** Puts the to-dos where Tenzy's reminders live, My stuff, and says when each will ring. */
@Composable
private fun ToReminders(actions: List<MeetingDigest.Action>) {
    val ctx = LocalContext.current
    val store = com.handytools.app.tools.builder.OwnReminders
    var set by remember { mutableStateOf<List<com.handytools.app.tools.builder.OwnReminders.Reminder>>(emptyList()) }
    var note by remember { mutableStateOf<String?>(null) }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) note = "Notifications are off for Tenzy. Turn them on in Settings to get the reminder." }
    if (set.isEmpty()) HSecondaryButton("Put the to-dos in Reminders", Modifier.fillMaxWidth().testTag("meeting-reminders")) {
        val have = store.load(ctx); val new = MeetingReminders.of(actions).filter { r -> have.none { it.id == r.id } }
        // Room for thirty in all: an older reminder is never pushed out by a new one.
        val fit = new.take((com.handytools.app.tools.builder.OwnReminders.LIMIT - have.size).coerceAtLeast(0)); fit.forEach { store.add(ctx, it) }
        set = MeetingReminders.of(actions).filter { r -> r in fit || have.any { it.id == r.id } }
        note = if (fit.size < new.size) "My stuff holds 30 reminders, so not all of them fitted. Take some off there, then try again." else null
        if (fit.isNotEmpty()) com.handytools.app.ui.HandyHaptics.success(ctx)
        if (!com.handytools.app.Permissions.canPostNotifications(ctx)) { if (android.os.Build.VERSION.SDK_INT >= 33) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS) else note = "Notifications are off for Tenzy. Turn them on in Settings to get the reminder." }
    } else {
        Caption(t("Reminders set. They're in My stuff."))
        val h24 = android.text.format.DateFormat.is24HourFormat(ctx)
        set.forEach { r -> Caption("⏰ " + r.label(h24) + " · " + r.text) }
    }
    note?.let { Caption(t(it)) }
}

@Composable
private fun Body(text: String, bold: Boolean = false) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = if (bold) FontWeight.SemiBold else null)
}

@Suppress("unused")
private fun openMail(ctx: Context, subject: String, body: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, body).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
