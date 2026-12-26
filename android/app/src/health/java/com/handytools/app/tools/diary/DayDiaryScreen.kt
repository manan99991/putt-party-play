package com.handytools.app.tools.diary

import android.Manifest
import android.app.Activity
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat as AndroidDateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.handytools.app.I18n
import com.handytools.app.Permissions
import com.handytools.app.tools.power.FileTranscriber
import com.handytools.app.ui.HCard
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val GREEN = Color(0xFF2FBF71)
private val RED = Color(0xFFFF5A5F)

/**
 * Mood Diary (the iPhone's My Day): one round button — top half a bad day, bottom half a good one. One tap saves the day;
 * then, if you like, record a short message about why (written out in words on the phone). Reviewing the past needs the
 * diary's own PIN; saving never does. An evening reminder asks with Good / Bad buttons right on the notification.
 */
@Composable
fun DayDiaryScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val recordNow = remember { (ctx as? Activity)?.intent?.getBooleanExtra("diary.record", false) == true }
    var today by remember { mutableStateOf<DiaryStore.Day?>(null) }
    var askWhy by remember { mutableStateOf<DayDiary.Mood?>(null) }
    // Today is finished (a message saved, or "That's all"): one calm card, never the Good/Bad question again (Manan, 13 Dec).
    var finished by remember { mutableStateOf<DayDiary.Mood?>(null) }
    var recording by remember { mutableStateOf<DayDiary.Mood?>(null) }
    var started by remember { mutableLongStateOf(0L) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recFile by remember { mutableStateOf<File?>(null) }
    var saving by remember { mutableStateOf(false) }
    var thanks by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var review by remember { mutableStateOf(false) }
    var monthReview by remember { mutableStateOf(false) }
    var remind by remember { mutableStateOf(DiaryStore.remindOn(ctx)) }
    var hour by remember { mutableIntStateOf(DiaryStore.hour(ctx)) }
    var minute by remember { mutableIntStateOf(DiaryStore.minute(ctx)) }
    var notifOff by remember { mutableStateOf(false) }
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        today = withContext(Dispatchers.IO) { DiaryStore.day(ctx, DayDiary.key(DayDiary.diaryDay(System.currentTimeMillis()))) }
        // Already answered today (e.g. from the notification): show it as done, don't ask Good or Bad again.
        today?.let { d -> if (finished == null && recording == null && !recordNow) finished = d.mood }
    }
    LaunchedEffect(recording) { while (recording != null) { tick = System.currentTimeMillis(); delay(500) } }
    DisposableEffect(Unit) { onDispose { com.handytools.app.tools.Mic.done("diary"); runCatching { recorder?.stop() }; recorder?.release() } }

    fun done(m: DayDiary.Mood) { thanks = DayDiary.message(m); askWhy = null; finished = m }
    fun quick(m: DayDiary.Mood) {
        scope.launch {
            val d = withContext(Dispatchers.IO) { DiaryStore.log(ctx, m) }
            if (d == null) { error = "Couldn't save — try again."; return@launch }
            today = d; error = null; thanks = null; askWhy = m
        }
    }
    fun startRecording(m: DayDiary.Mood) {
        error = null; thanks = null
        val f = File(File(ctx.cacheDir, "diary-rec").also { it.mkdirs() }, "rec-${System.currentTimeMillis()}.m4a")
        val r = (if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder())
        val ok = runCatching {
            r.setAudioSource(MediaRecorder.AudioSource.MIC); r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC); r.setAudioEncodingBitRate(64_000); r.setAudioSamplingRate(44_100)
            r.setOutputFile(f.absolutePath); r.prepare(); r.start()
        }.isSuccess
        if (!ok) { r.release(); error = "The microphone couldn't start — just tap Good or Bad for now."; return }
        recorder = r; recFile = f; recording = m; started = System.currentTimeMillis(); askWhy = null
    }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val m = askWhy ?: today?.mood
        if (ok && m != null) startRecording(m) else if (!ok) error = "Tenzy needs the microphone to record — allow it in Settings, or just tap Good or Bad."
    }
    fun record(m: DayDiary.Mood) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecording(m)
        else { askWhy = m; mic.launch(Manifest.permission.RECORD_AUDIO) }
    }
    fun stopAndSave(m: DayDiary.Mood) {
        com.handytools.app.tools.Mic.done("diary")
        val r = recorder; val f = recFile
        recorder = null; recFile = null; recording = null
        val secs = (System.currentTimeMillis() - started) / 1000.0
        val stopped = runCatching { r?.stop() }.isSuccess; r?.release()
        if (!stopped || f == null || !f.exists()) { f?.delete(); done(m); return }
        saving = true
        scope.launch {
            // Written out in words too (on the phone only), so the diary can be read as well as heard.
            val words = if (FileTranscriber.isSupported(ctx)) runCatching { FileTranscriber.transcribe(ctx, f, (secs * 1000).toLong()) }.getOrNull()?.trim()?.ifEmpty { null } else null
            val stored = withContext(Dispatchers.IO) { DiaryStore.storeAudio(ctx, f) }
            val d = withContext(Dispatchers.IO) { DiaryStore.log(ctx, m, note = DiaryStore.Note(java.util.UUID.randomUUID().toString(), System.currentTimeMillis(), m, stored, secs, words)) }
            saving = false
            if (d == null) error = "Couldn't save — try again." else { today = d; done(m) }
        }
    }
    // Leaving the app stops the message and keeps it, so the microphone is never left on.
    LaunchedEffect(recording) { recording?.let { m -> com.handytools.app.tools.Mic.using("diary") { if (recording != null) stopAndSave(m) } } }
    LaunchedEffect(recordNow) { if (recordNow) { val m = withContext(Dispatchers.IO) { DiaryStore.day(ctx, DayDiary.key(DayDiary.diaryDay(System.currentTimeMillis()))) }?.mood; if (m != null) record(m) } }

    val notifAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> notifOff = !ok }
    fun applyReminder(on: Boolean) {
        DiaryStore.setReminder(ctx, on, hour, minute)
        if (on && !Permissions.canPostNotifications(ctx)) { if (Build.VERSION.SDK_INT >= 33) notifAsk.launch(Manifest.permission.POST_NOTIFICATIONS) else notifOff = true }
    }

    PowerToolPage("daydiary") {
        Text(DateFormat.getDateInstance(DateFormat.FULL).format(Date(DayDiary.diaryDay(System.currentTimeMillis()))), fontSize = 13.sp,
            color = Handy.palette.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        val rec = recording; val why = askWhy; val fin = finished
        when {
            rec != null -> HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(110.dp).clip(CircleShape).background(if (rec == DayDiary.Mood.GOOD) GREEN else RED), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Mic, null, tint = Color.White, modifier = Modifier.size(44.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(I18n.t(if (rec == DayDiary.Mood.GOOD) "Recording — what made it good?" else "Recording — what made it hard?"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                    Text(WorkClock.clock((tick - started).coerceAtLeast(0) / 1000), fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                    Spacer(Modifier.height(10.dp))
                    HPrimaryButton("Stop and save", modifier = Modifier.testTag("day-stop")) { stopAndSave(rec) }
                    HTextButton(I18n.t("Cancel")) { runCatching { recorder?.stop() }; recorder?.release(); recorder = null; recFile?.delete(); recFile = null; recording = null; done(rec) }
                }
            }
            fin != null -> HCard(Modifier.fillMaxWidth().testTag("day-finished")) {
                val good = fin == DayDiary.Mood.GOOD
                val notes = today?.notes?.size ?: 0
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(76.dp).clip(CircleShape).background(if (good) GREEN else RED), contentAlignment = Alignment.Center) {
                        Text("✓", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(I18n.t(if (good) "Saved — a good day" else "Saved — a hard day"), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                    Text(I18n.t(DayDiary.message(fin)), fontSize = 14.sp, textAlign = TextAlign.Center, color = Handy.palette.textSecondary, modifier = Modifier.padding(vertical = 8.dp))
                    if (notes > 0) Text("$notes " + I18n.t("voice note(s)"), fontSize = 13.sp, color = Handy.palette.textSecondary)
                    HTextButton(I18n.t(if (notes > 0) "Add another message" else "Record a short message"), Modifier.testTag("day-add-message")) { finished = null; record(fin) }
                }
            }
            why != null -> HCard(Modifier.fillMaxWidth()) {
                val good = why == DayDiary.Mood.GOOD
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(76.dp).clip(CircleShape).background(if (good) GREEN else RED), contentAlignment = Alignment.Center) {
                        Text("✓", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(I18n.t(if (good) "Saved — a good day" else "Saved — a hard day"), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                    Text(I18n.t(if (good) "Want to say what made it good? A few words is plenty — it's optional." else "Want to say what made it hard? Getting it out can help — it's optional."),
                        fontSize = 14.sp, textAlign = TextAlign.Center, color = Handy.palette.textSecondary, modifier = Modifier.padding(vertical = 8.dp))
                    HPrimaryButton("Record a short message", modifier = Modifier.testTag("day-record-why")) { record(why) }
                    Spacer(Modifier.height(8.dp))
                    HSecondaryButton("That's all — I'm done", Modifier.testTag("day-done")) { done(why) }
                    HTextButton(I18n.t(if (good) "Oops — it was a hard day" else "Oops — it was a good day")) { quick(if (good) DayDiary.Mood.BAD else DayDiary.Mood.GOOD) }
                }
            }
            else -> MoodButton { quick(it) }
        }
        // After the day is saved: how strong it was, what was in it, a few typed words. Each is kept the moment it's tapped.
        val t0 = today
        if (t0 != null && (fin != null || why != null) && rec == null) DiaryMoreCard(t0) { today = it }
        if (saving) com.handytools.app.ui.WorkProgress("Saving and writing it out in words…")
        if (fin != null) Unit else thanks?.let { Text("✓ " + I18n.t(it), fontSize = 15.sp, color = GREEN, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).testTag("day-thanks")) }
            ?: today?.let { d -> Text(I18n.t("Today so far:") + " " + I18n.t(if (d.mood == DayDiary.Mood.GOOD) "a good day" else "a hard day") +
                (if (d.notes.isEmpty()) "" else " · ${d.notes.size} " + I18n.t("voice note(s)")), fontSize = 13.sp, color = Handy.palette.textSecondary,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) }
        error?.let { Text(I18n.t(it), fontSize = 13.sp, color = Color(0xFFE53935), modifier = Modifier.padding(top = 6.dp)) }
        Spacer(Modifier.height(12.dp))
        HSecondaryButton("Review my days", Modifier.testTag("day-review")) { review = true }
        Spacer(Modifier.height(10.dp))
        HSecondaryButton("Look back on the month", Modifier.testTag("day-month-review")) { monthReview = true }
        Spacer(Modifier.height(12.dp))
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(I18n.t("Ask me every evening"), color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f).padding(end = 8.dp))
                    Switch(remind, { remind = it; applyReminder(it) }, modifier = Modifier.testTag("day-remind"))
                }
                if (remind) {
                    val is24 = AndroidDateFormat.is24HourFormat(ctx)
                    val label = SimpleDateFormat(if (is24) "HH:mm" else "h:mm a", Locale.getDefault()).format(Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute) }.time)
                    Text(I18n.t("At") + " " + label, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 8.dp).clickable {
                        TimePickerDialog(ctx, { _, h, m -> hour = h; minute = m; applyReminder(true) }, hour, minute, is24).show()
                    })
                    Text(I18n.t("You can answer Good or Bad right from the notification."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                    HSecondaryButton("Test run", Modifier.padding(top = 8.dp).testTag("day-test")) {
                        if (!Permissions.canPostNotifications(ctx)) { notifOff = true; if (Build.VERSION.SDK_INT >= 33) notifAsk.launch(Manifest.permission.POST_NOTIFICATIONS) }
                        else { DiaryStore.ask(ctx, test = true); thanks = "Test sent — check your notifications. That's what each evening looks like." }
                    }
                    if (notifOff) Column {
                        Text(I18n.t("Notifications are off for Tenzy, so the evening question can't arrive."), fontSize = 13.sp, color = Color(0xFFE53935), modifier = Modifier.padding(top = 6.dp))
                        HTextButton(I18n.t("Turn them on")) {
                            runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }
                    }
                }
            }
        }
        Text(I18n.t("Saving a day never needs your PIN. Looking back does. Your diary is encrypted on this phone and never uploaded."),
            fontSize = 11.sp, color = Handy.palette.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
    }

    if (review) com.handytools.app.ui.SolidDialog(onDismissRequest = { review = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { ReviewGate(onClose = { review = false }) { DiaryCalendar() } }
    }
    if (monthReview) com.handytools.app.ui.SolidDialog(onDismissRequest = { monthReview = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val ym = remember { monthToShow(ctx) }
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            ReviewGate(onClose = { monthReview = false }, title = "Your month") { MonthlyReviewContent(ym.first, ym.second) }
        }
    }
}

/** The round button: top half a bad day, bottom half a good day. */
@Composable
private fun MoodButton(onMood: (DayDiary.Mood) -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(Modifier.size(240.dp).clip(CircleShape).border(4.dp, Color.White.copy(alpha = 0.9f), CircleShape)) {
            Box(Modifier.fillMaxWidth().weight(1f).background(Brush.verticalGradient(listOf(Color(0xFFFF5A5F), Color(0xFFD93A3F))))
                .clickable { onMood(DayDiary.Mood.BAD) }.semantics { contentDescription = I18n.t("Bad day") }.testTag("day-bad"), contentAlignment = Alignment.TopCenter) {
                Text(I18n.t("Bad day"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 44.dp))
            }
            Box(Modifier.fillMaxWidth().weight(1f).background(Brush.verticalGradient(listOf(Color(0xFF2FBF71), Color(0xFF1E9E5A))))
                .clickable { onMood(DayDiary.Mood.GOOD) }.semantics { contentDescription = I18n.t("Good day") }.testTag("day-good"), contentAlignment = Alignment.BottomCenter) {
                Text(I18n.t("Good day"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 44.dp))
            }
        }
    }
}

/**
 * Asks for the diary PIN, sets one up the first time, offers recovery, then shows [destination] (the colour
 * calendar by default, or the monthly review). One lock/setup/recovery flow for every way of looking back.
 */
@Composable
internal fun ReviewGate(onClose: () -> Unit, title: String = "My days", destination: @Composable () -> Unit) {
    val ctx = LocalContext.current
    var stage by remember { mutableStateOf(if (DiaryStore.hasPin(ctx)) "lock" else "setup") }
    var pin by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var question by remember { mutableStateOf(DayDiary.questions[0]) }
    var answer by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var qOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, I18n.t("Close")) }
            Text(I18n.t(if (stage == "open") title else "Your diary is locked"), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
        }
        if (stage == "open") destination() else Column(Modifier.verticalScroll(rememberScrollState())) {
            when (stage) {
                "lock" -> {
                    Text(I18n.t("Enter your diary PIN"), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(vertical = 12.dp))
                    PinField(pin, "PIN") { pin = it; if (it.length >= 4 && DiaryStore.checkPin(ctx, it)) stage = "open" }
                    Spacer(Modifier.height(10.dp))
                    HPrimaryButton("Unlock", enabled = pin.length >= 4) { if (DiaryStore.checkPin(ctx, pin)) stage = "open" else error = "That's not it — try again." }
                    HTextButton(I18n.t("Forgot your PIN?")) { stage = "recover"; error = null; answer = "" }
                }
                "setup", "newpin" -> {
                    Text(I18n.t(if (stage == "setup") "Choose a PIN only you know. You'll need it to look back at your days — not to save them." else "Set a new PIN"),
                        fontSize = 14.sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(vertical = 8.dp))
                    PinField(pin, "New PIN (4–8 numbers)") { pin = it }
                    PinField(pin2, "Type it again") { pin2 = it }
                    if (stage == "setup") {
                        Text(I18n.t("If you forget it"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 12.dp))
                        Box {
                            HSecondaryButton(I18n.t(question)) { qOpen = true }
                            DropdownMenu(qOpen, { qOpen = false }) { DayDiary.questions.forEach { q -> DropdownMenuItem(text = { Text(I18n.t(q)) }, onClick = { question = q; qOpen = false }) } }
                        }
                        OutlinedTextField(answer, { answer = it }, singleLine = true, label = { Text(I18n.t("Your answer")) }, modifier = Modifier.fillMaxWidth())
                        Text(I18n.t("If you forget the PIN, this answer lets you set a new one. Pick something you'll always remember and others don't know. Capitals don't matter."),
                            fontSize = 12.sp, color = Handy.palette.textSecondary)
                    }
                    Spacer(Modifier.height(10.dp))
                    HPrimaryButton(if (stage == "setup") "Lock my diary" else "Save new PIN", enabled = pin.isNotEmpty() && (stage != "setup" || answer.trim().length >= 2)) {
                        val p = DayDiary.pinProblem(pin)
                        when {
                            p != null -> error = p
                            pin != pin2 -> error = "The two PINs don't match."
                            stage == "setup" -> { DiaryStore.setPin(ctx, pin, question, answer); stage = "open" }
                            else -> { DiaryStore.changePin(ctx, pin); stage = "open" }
                        }
                    }
                }
                "recover" -> {
                    Text(I18n.t("Answer your recovery question"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(vertical = 8.dp))
                    Text(I18n.t(DiaryStore.question(ctx) ?: ""), fontSize = 15.sp, color = MaterialTheme.colorScheme.onBackground)
                    OutlinedTextField(answer, { answer = it }, singleLine = true, label = { Text(I18n.t("Your answer")) }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    HPrimaryButton("Check") {
                        if (DiaryStore.checkAnswer(ctx, answer)) { stage = "newpin"; pin = ""; pin2 = ""; error = null }
                        else error = "That answer doesn't match. Capitals and spaces don't matter — try again."
                    }
                    HTextButton(I18n.t("Back")) { stage = "lock"; error = null }
                }
            }
            error?.let { Text(I18n.t(it), color = Color(0xFFE53935), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
        }
    }
}

@Composable
private fun PinField(v: String, label: String, set: (String) -> Unit) {
    OutlinedTextField(v, { s -> set(s.filter { it.isDigit() }.take(8)) }, singleLine = true, label = { Text(I18n.t(label)) },
        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth().testTag("day-pin"))
}

/** Every day green or red, month by month; tap a day for its voice notes and their words. */
@Composable
private fun DiaryCalendar() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var month by remember { mutableStateOf(Calendar.getInstance()) }
    var days by remember { mutableStateOf<Map<String, DiaryStore.Day>>(emptyMap()) }
    var picked by remember { mutableStateOf<DiaryStore.Day?>(null) }
    var streak by remember { mutableIntStateOf(0) }
    var showMonth by remember { mutableStateOf(false) }
    val y = month.get(Calendar.YEAR); val m = month.get(Calendar.MONTH) + 1
    LaunchedEffect(y, m) { days = withContext(Dispatchers.IO) { DiaryStore.recoverOldDays(ctx); DiaryStore.month(ctx, y, m) }; streak = withContext(Dispatchers.IO) { DayDiary.streak(DiaryStore.allKeys(ctx), System.currentTimeMillis()) } }
    val now = Calendar.getInstance()
    val isNow = y == now.get(Calendar.YEAR) && m == now.get(Calendar.MONTH) + 1
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HTextButton("‹") { month = (month.clone() as Calendar).apply { add(Calendar.MONTH, -1) } }
            Text(SimpleDateFormat("LLLL yyyy", Locale.getDefault()).format(month.time), fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
            if (!isNow) HTextButton("›") { month = (month.clone() as Calendar).apply { add(Calendar.MONTH, 1) } } else Spacer(Modifier.size(48.dp))
        }
        val first = Calendar.getInstance().firstDayOfWeek
        Row { (0 until 7).forEach { i -> val c = Calendar.getInstance().apply { set(Calendar.DAY_OF_WEEK, (first - 1 + i) % 7 + 1) }
            Text(SimpleDateFormat("EEEEE", Locale.getDefault()).format(c.time), fontSize = 11.sp, color = Handy.palette.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) } }
        DayDiary.monthGrid(y, m, first).forEach { week ->
            Row(Modifier.padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                week.forEach { n ->
                    val d = n?.let { days[String.format(Locale.US, "%04d-%02d-%02d", y, m, it)] }
                    Box(Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp))
                        .background(when { n == null -> Color.Transparent; d == null -> MaterialTheme.colorScheme.surface; d.mood == DayDiary.Mood.GOOD -> GREEN; else -> RED })
                        .clickable(enabled = d != null) { picked = d }, contentAlignment = Alignment.Center) {
                        if (n != null) Text("$n" + if (d?.notes?.isNotEmpty() == true) " •" else "", fontWeight = FontWeight.SemiBold, color = if (d == null) Handy.palette.textSecondary else Color.White)
                    }
                }
            }
        }
        val (g, b) = DayDiary.tally(days.values.map { it.mood })
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("● $g " + I18n.t("good"), color = GREEN, fontSize = 13.sp); Text("● $b " + I18n.t("hard"), color = RED, fontSize = 13.sp)
            Text("🔥 $streak " + I18n.t("days in a row"), color = Color(0xFFF59E0B), fontSize = 13.sp)
        }
        Spacer(Modifier.height(10.dp))
        // Already unlocked here, so the month's review opens straight away — no second PIN.
        HSecondaryButton("This month's review", Modifier.testTag("month-open")) { showMonth = true }
        var all by remember { mutableStateOf<List<DiaryStore.Day>>(emptyList()) }
        LaunchedEffect(Unit) { all = withContext(Dispatchers.IO) { DiaryStore.allDays(ctx) } }
        val together = remember(all) { DiaryMore.together(all) }
        if (together.isNotEmpty()) HCard(Modifier.fillMaxWidth().padding(top = 10.dp).testTag("diary-together")) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(I18n.t("What went with your good days"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                together.take(4).forEach { x -> Text(I18n.fmt("%1\$@: %2\$d%% good days, %3\$d%% without it", I18n.t(x.what), x.good, x.usual), color = MaterialTheme.colorScheme.onBackground) }
                Text(I18n.t("Only what went together in your diary. It doesn't say why, and it isn't medical advice."), fontSize = 11.sp, color = Handy.palette.textSecondary)
            }
        }
        if (all.isNotEmpty()) HSecondaryButton("Take my diary out as text", Modifier.padding(top = 10.dp).testTag("diary-export")) {
            com.handytools.app.tools.Share.text(ctx, DiaryMore.text(all) { I18n.t(it) })
        }
        picked?.let { d -> DayCard(d) { picked = null } }
    }
    if (showMonth) com.handytools.app.ui.SolidDialog(onDismissRequest = { showMonth = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { showMonth = false }) { Icon(Icons.Outlined.Close, I18n.t("Close")) }
                    Text(I18n.t("Your month"), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                }
                MonthlyReviewContent(y, m)
            }
        }
    }
}

@Composable
private fun DayCard(d: DiaryStore.Day, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf<String?>(null) }
    DisposableEffect(d.key) { onDispose { player?.release(); File(ctx.cacheDir, "diary-play").deleteRecursively() } }
    HCard(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("● " + I18n.t(DiaryMore.words(d)), color = if (d.mood == DayDiary.Mood.GOOD) GREEN else RED,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose, modifier = Modifier.testTag("diary-day-done")) { Icon(Icons.Outlined.Close, I18n.t("Done")) }
            }
            Text(runCatching { DateFormat.getDateInstance(DateFormat.FULL).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(d.key)!!) }.getOrDefault(d.key), fontSize = 12.sp, color = Handy.palette.textSecondary)
            d.did?.takeIf { it.isNotEmpty() }?.let { w -> Text(w.joinToString(" · ") { I18n.t(it) }, fontSize = 14.sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 4.dp)) }
            if (d.notes.isEmpty()) Text(I18n.t("You logged the day with one tap — no voice note."), fontSize = 13.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 6.dp))
            d.notes.forEach { n ->
                Column(Modifier.padding(top = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(n.at)), fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.weight(1f))
                        if (n.audio != null) HTextButton(I18n.t(if (playing == n.id) "Stop" else "Play")) {
                            player?.release(); player = null
                            if (playing == n.id) { playing = null; return@HTextButton }
                            DiaryStore.playable(ctx, n.audio)?.let { f ->
                                player = runCatching { MediaPlayer().apply { setDataSource(f.absolutePath); prepare(); setOnCompletionListener { playing = null }; start() } }.getOrNull()
                                playing = if (player != null) n.id else null
                            }
                        }
                    }
                    Text(n.transcript ?: I18n.t("Voice note — tap play to listen."), fontSize = 14.sp, color = MaterialTheme.colorScheme.onBackground)
                }
            }
        }
    }
}

/** After the day is saved: how strong it was, what you did, a few typed words (twin of iOS DiaryMoreCard). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun DiaryMoreCard(d: DiaryStore.Day, onChange: (DiaryStore.Day) -> Unit) {
    val ctx = LocalContext.current
    var words by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    fun change(how: (DiaryStore.Day) -> DiaryStore.Day) {
        val n = DiaryStore.change(ctx, d.key, how)
        if (n != null) { onChange(n); failed = false } else failed = true
    }
    fun write() {
        val t = words.trim(); if (t.isEmpty()) return
        change { it.copy(notes = it.notes + DiaryStore.Note(java.util.UUID.randomUUID().toString(), System.currentTimeMillis(), it.mood, transcript = t)) }
        if (!failed) words = ""
    }
    DisposableEffect(d.key) { onDispose { write() } }
    HCard(Modifier.fillMaxWidth().padding(top = 10.dp).testTag("diary-more")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(false, true).forEach { strong ->
                    val n = DiaryMore.shade(d.mood, strong)
                    val label = if (d.mood == DayDiary.Mood.GOOD) (if (strong) "Great" else "Good") else (if (strong) "Very hard" else "Hard")
                    com.handytools.app.ui.HChip(label, d.level == n) { change { it.copy(level = if (it.level == n) null else n) } }
                }
            }
            Text(I18n.t("What was in it?"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DiaryMore.doings.forEach { w ->
                    val on = d.did?.contains(w) == true
                    com.handytools.app.ui.HChip(w, on) { change { x -> val a = (x.did ?: emptyList()).let { if (on) it - w else it + w }; x.copy(did = a.ifEmpty { null }) } }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(words, { words = it }, Modifier.weight(1f).testTag("diary-words"), placeholder = { Text(I18n.t("A few words, if you like")) }, maxLines = 5)
                IconButton(onClick = { write() }, enabled = words.isNotBlank(), modifier = Modifier.testTag("diary-words-keep")) { Icon(Icons.Outlined.Check, I18n.t("Keep")) }
            }
            if (failed) Text(I18n.t("That couldn't be saved just now. Try again."), fontSize = 12.sp, color = Color(0xFFE53935))
        }
    }
}
