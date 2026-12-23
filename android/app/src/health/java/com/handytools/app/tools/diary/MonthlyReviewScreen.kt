package com.handytools.app.tools.diary

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat as AndroidDateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.handytools.app.I18n
import com.handytools.app.Permissions
import com.handytools.app.tools.ai.OnDeviceAI
import com.handytools.app.ui.HCard
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HTextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

private val GREEN = Color(0xFF2FBF71)
private val RED = Color(0xFFFF5A5F)
private val LIME = Color(0xFFC8F560)

/**
 * Monthly review of the day logs (the iPhone's MonthlyReviewView). Opened from its own notification on the 1st or
 * from the Mood Diary. Looking back is private, so it sits behind the diary's own lock. Lands on the most recent
 * month worth looking back on. [onClose] pops back to where it came from.
 */
@Composable
fun MonthlyReviewScreen(onClose: () -> Unit = {}) {
    val ctx = LocalContext.current
    val ym = remember { monthToShow(ctx) }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        ReviewGate(onClose = onClose, title = "Your month") { MonthlyReviewContent(ym.first, ym.second) }
    }
}

/** The month to open on: last month if it has entries, else the newest month that does, else this month. */
fun monthToShow(ctx: Context): Pair<Int, Int> {
    val now = Calendar.getInstance()
    val last = (now.clone() as Calendar).apply { add(Calendar.MONTH, -1) }
    val ly = last.get(Calendar.YEAR); val lm = last.get(Calendar.MONTH) + 1
    if (DiaryStore.month(ctx, ly, lm).isNotEmpty()) return ly to lm
    var newest: Pair<Int, Int>? = null
    for (k in DiaryStore.allKeys(ctx)) {
        val p = k.split("-")
        if (p.size < 2) continue
        val y = p[0].toIntOrNull() ?: continue
        val mo = p[1].toIntOrNull() ?: continue
        if (newest == null || (y to mo).toComparable() > newest!!.toComparable()) newest = y to mo
    }
    return newest ?: (now.get(Calendar.YEAR) to now.get(Calendar.MONTH) + 1)
}

private fun Pair<Int, Int>.toComparable() = first * 100 + second

/** The review itself: shape tiles, the warm write-up, what stood out, observations, preview-before-share, reminder. */
@Composable
fun MonthlyReviewContent(initialYear: Int, initialMonth: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var year by remember { mutableIntStateOf(initialYear) }
    var month by remember { mutableIntStateOf(initialMonth) }
    var result by remember { mutableStateOf<MonthReview.Result?>(null) }
    var writeup by remember { mutableStateOf("") }
    var writing by remember { mutableStateOf(false) }
    var sharePreview by remember { mutableStateOf(false) }

    LaunchedEffect(year, month) {
        val days = withContext(Dispatchers.IO) { DiaryStore.month(ctx, year, month).values.toList() }
        val r = MonthReview.summarize(MonthReview.from(days), year, month)
        result = r
        writeup = MonthReview.plainText(r)   // shows at once, so the page is never blank
        if (r.hasAny) {
            writing = OnDeviceAI.isAvailable()
            if (writing) {
                // Kept on the phone (diary is private): Gemini Nano runs on-device, nothing uploaded.
                val better = withContext(Dispatchers.Default) { OnDeviceAI.ask(MonthReview.aiInstructions, MonthReview.aiPrompt(r), 45_000) }
                if (!better.isNullOrBlank()) writeup = better.trim()
                writing = false
            }
        }
    }

    val now = Calendar.getInstance()
    val isNow = year == now.get(Calendar.YEAR) && month == now.get(Calendar.MONTH) + 1
    fun shift(by: Int) {
        val c = Calendar.getInstance().apply { clear(); set(year, month - 1, 1); add(Calendar.MONTH, by) }
        year = c.get(Calendar.YEAR); month = c.get(Calendar.MONTH) + 1
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        // Header: month + headline, on a soft gradient band.
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF6A20D9).copy(alpha = 0.55f), Color(0xFF4C68FF).copy(alpha = 0.35f))))
            .padding(16.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { shift(-1) }) { Text("‹", color = Color.White, fontSize = 26.sp) }
                    Text(MonthReview.monthTitle(year, month), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White,
                        textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    if (!isNow) IconButton(onClick = { shift(1) }) { Text("›", color = Color.White, fontSize = 26.sp) }
                    else Spacer(Modifier.size(48.dp))
                }
                result?.let { Text(I18n.t(MonthReview.headline(it)), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = LIME, modifier = Modifier.padding(top = 4.dp)) }
            }
        }
        Spacer(Modifier.height(14.dp))

        val r = result
        if (r == null) {
            Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (!r.hasAny) {
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(I18n.t("Nothing logged this month yet"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
                    Text(I18n.t("Tap a day Good or Bad in the Mood Diary, and your month builds its own review here — the few things that mattered, and how it all felt."),
                        fontSize = 14.sp, color = Handy.palette.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                }
            }
            MonthReminderCard()
        } else {
            // Shape of the month — a few calm tiles, no wall of stats.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("${r.logged}", I18n.t("days logged"), LIME, Modifier.weight(1f))
                StatTile("${r.good}", I18n.t("good"), GREEN, Modifier.weight(1f))
                StatTile("${r.bad}", I18n.t("hard"), RED, Modifier.weight(1f))
                if (r.longestGoodRun >= 2) StatTile("${r.longestGoodRun}", I18n.t("best run"), Color(0xFFF59E0B), Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))

            // The write-up (centrepiece).
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(I18n.t("Your month, in a few words"), fontSize = 13.sp, color = Handy.palette.textSecondary, modifier = Modifier.weight(1f))
                        if (writing) Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Text(" " + I18n.t("Polishing…"), fontSize = 11.sp, color = Handy.palette.textSecondary)
                        }
                    }
                    Text(writeup, fontSize = 16.sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 8.dp))
                }
            }
            Spacer(Modifier.height(12.dp))

            // What stood out.
            if (r.highlights.isNotEmpty()) {
                Text(I18n.t("What stood out"), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                r.highlights.forEach { h ->
                    HCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Row(Modifier.fillMaxWidth().padding(12.dp)) {
                            Box(Modifier.size(12.dp).clip(RoundedCornerShape(6.dp)).background(if (h.good) GREEN else RED).padding(top = 4.dp))
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(capFirst(MonthReview.dayName(h.dayKey)), fontSize = 12.sp, color = Handy.palette.textSecondary)
                                Text("\u201C${h.text}\u201D", fontSize = 15.sp, color = MaterialTheme.colorScheme.onBackground)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            // Gentle observations.
            if (r.observations.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(LIME.copy(alpha = 0.12f)).padding(12.dp)) {
                    r.observations.forEach { o -> Text("✦ " + I18n.t(o), fontSize = 15.sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(vertical = 2.dp)) }
                }
                Spacer(Modifier.height(12.dp))
            }

            if (!r.hasEnough) {
                HCard(Modifier.fillMaxWidth()) {
                    Text(I18n.t("Only a few days logged this month — this will get richer the more you check in. Even a tap a day is enough."),
                        fontSize = 13.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(12.dp))
                }
                Spacer(Modifier.height(12.dp))
            }

            HPrimaryButton("Share this review", modifier = Modifier.testTag("month-share")) { sharePreview = true }
            Spacer(Modifier.height(12.dp))
            MonthReminderCard()
        }
    }

    if (sharePreview && result != null) {
        val r = result!!
        val text = shareText(r, writeup)
        com.handytools.app.ui.SolidDialog(onDismissRequest = { sharePreview = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { sharePreview = false }) { Icon(Icons.Outlined.Close, I18n.t("Close")) }
                        Text(I18n.t("Share your month"), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                    }
                    Text(I18n.t("This is what you'll share"), fontSize = 13.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(vertical = 8.dp))
                    // The preview card — exactly the text that will be shared.
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF070620)).padding(20.dp)) {
                        Column {
                            Text(MonthReview.monthTitle(r.year, r.month), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF5F3FF))
                            Text(I18n.t(MonthReview.headline(r)), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = LIME, modifier = Modifier.padding(top = 6.dp))
                            Text(writeup, fontSize = 14.sp, color = Color(0xFFF5F3FF), modifier = Modifier.padding(top = 10.dp))
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    HPrimaryButton("Share") {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        runCatching { ctx.startActivity(Intent.createChooser(send, I18n.t("Share your month"))) }
                        sharePreview = false
                    }
                }
            }
        }
    }
}

private fun shareText(r: MonthReview.Result, writeup: String): String {
    val sb = StringBuilder()
    sb.append(MonthReview.monthTitle(r.year, r.month)).append("\n")
    sb.append(I18n.t(MonthReview.headline(r))).append("\n\n")
    sb.append(writeup)
    if (r.hasEnough) sb.append("\n\n").append("${r.good} ").append(I18n.t("good")).append(" · ${r.bad} ").append(I18n.t("hard")).append(" · ${r.logged} ").append(I18n.t("days logged"))
    sb.append("\n— Tenzy")
    return sb.toString()
}

@Composable
private fun StatTile(value: String, label: String, tint: Color, modifier: Modifier = Modifier) {
    HCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = tint)
            Text(label, fontSize = 11.sp, color = Handy.palette.textSecondary, maxLines = 1, textAlign = TextAlign.Center)
        }
    }
}

/** Set-once monthly reminder (on the 1st), with a Test run that proves it reaches you. */
@Composable
private fun MonthReminderCard() {
    val ctx = LocalContext.current
    var remind by remember { mutableStateOf(DiaryStore.monthRemindOn(ctx)) }
    var hour by remember { mutableIntStateOf(DiaryStore.monthHour(ctx)) }
    var minute by remember { mutableIntStateOf(DiaryStore.monthMinute(ctx)) }
    var notifOff by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    val notifAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> notifOff = !ok }
    fun apply(on: Boolean) {
        DiaryStore.setMonthReminder(ctx, on, hour, minute)
        if (on && !Permissions.canPostNotifications(ctx)) { if (Build.VERSION.SDK_INT >= 33) notifAsk.launch(Manifest.permission.POST_NOTIFICATIONS) else notifOff = true }
    }

    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(I18n.t("Send me the month's review"), color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Switch(remind, { remind = it; apply(it) }, modifier = Modifier.testTag("month-remind"))
            }
            if (remind) {
                val is24 = AndroidDateFormat.is24HourFormat(ctx)
                val label = java.text.SimpleDateFormat(if (is24) "HH:mm" else "h:mm a", java.util.Locale.getDefault())
                    .format(Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute) }.time)
                Text(I18n.t("On the 1st, at") + " " + label, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 8.dp).clickable {
                    TimePickerDialog(ctx, { _, h, m -> hour = h; minute = m; apply(true) }, hour, minute, is24).show()
                })
                Text(I18n.t("On the 1st of each month, a gentle look back at the month just gone. Tap it and this page opens."),
                    fontSize = 12.sp, color = Handy.palette.textSecondary)
                HSecondaryButton("Test run", Modifier.padding(top = 8.dp).testTag("month-test")) {
                    if (!Permissions.canPostNotifications(ctx)) { notifOff = true; if (Build.VERSION.SDK_INT >= 33) notifAsk.launch(Manifest.permission.POST_NOTIFICATIONS) }
                    else { DiaryStore.askMonthReview(ctx, test = true); note = "Test sent — check your notifications. That's what the 1st looks like." }
                }
                note?.let { Text(I18n.t(it), fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 6.dp)) }
                if (notifOff) Column {
                    Text(I18n.t("Notifications are off for Tenzy, so the monthly review can't arrive."), fontSize = 13.sp, color = RED, modifier = Modifier.padding(top = 6.dp))
                    HTextButton(I18n.t("Turn them on")) {
                        runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                }
            }
        }
    }
}

private fun capFirst(s: String): String = if (s.isEmpty()) s else s.substring(0, 1).uppercase() + s.substring(1)
