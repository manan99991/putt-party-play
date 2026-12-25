package com.handytools.app.tools.subfinder

import android.Manifest
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.I18n.t
import com.handytools.app.Permissions
import com.handytools.app.tools.builder.OwnReminders
import com.handytools.app.tools.builder.Schedule
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Subscriptions (twin of iOS SubFinderView): statement screenshots in, every subscription and its yearly cost out. */
@Composable
fun SubFinderScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var subs by remember { mutableStateOf<List<SubFinder.Sub>?>(null) }
    var reminded by remember { mutableStateOf(setOf<String>()) }
    var note by remember { mutableStateOf<String?>(null) }
    val today = LocalDate.now()
    val fmt = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }

    fun read(uris: List<Uri>) {
        if (uris.isEmpty()) return
        busy = true; progress = 0f; note = null
        scope.launch {
            val text = StringBuilder()
            val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            uris.forEachIndexed { i, u ->
                withContext(Dispatchers.IO) {
                    runCatching {
                        val bmp = com.handytools.app.SafeBitmap.decode(ctx, u, 2560)
                        if (bmp != null) text.append(com.handytools.app.tools.ReadingOrder.of(rec.process(InputImage.fromBitmap(bmp, 0)).await())).append('\n')
                    }
                }
                progress = (i + 1f) / uris.size
            }
            subs = SubFinder.find(text.toString())
            busy = false
        }
    }
    val pick = com.handytools.app.tools.rememberManyPhotos(12) { read(it) }
    val askNotes = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) note = t("Notifications are off for Tenzy. Turn them on in Settings to get the reminder.")
    }

    /** Two days before the next charge, at 9 am, so there's time to cancel. Opens Subscriptions when tapped. */
    fun remind(s: SubFinder.Sub, next: LocalDate) {
        if (Build.VERSION.SDK_INT >= 33 && !Permissions.canPostNotifications(ctx)) askNotes.launch(Manifest.permission.POST_NOTIFICATIONS)
        val (day, days) = SubFinder.reminder(next) ?: run { note = "This one renews today, so there's no time left for a reminder. Cancel it now if you don't need it."; return }
        val at = day.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        OwnReminders.add(ctx, OwnReminders.Reminder("sub-${s.name}", s.name + " " + t(if (days == 2) "renews in 2 days" else if (days == 1) "renews tomorrow" else "renews today") + " · " + SubFinder.money(s.amount),
            true, at, Schedule(day.hour, day.minute), route = "subfinder"))
        reminded = reminded + s.name
    }

    PowerToolPage("subfinder") {
        HPrimaryButton(if (subs == null) "Pick statement screenshots" else "Pick other screenshots", enabled = !busy) {
            pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        if (busy) {
            Spacer(Modifier.height(10.dp))
            Text(t("Reading your statement…"), color = Handy.palette.textSecondary, fontSize = 13.sp)
            com.handytools.app.ui.ThinBar(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        }
        note?.let { Text(com.handytools.app.I18n.t(it), color = HandyColors.Danger, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
        val list = subs
        if (list != null && !busy) {
            Spacer(Modifier.height(12.dp))
            if (list.isEmpty()) {
                Text(t("No subscriptions found in these screenshots. Try a statement page with a month of card payments."))
            } else {
                HCard { Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(t("You pay about"), color = Handy.palette.textSecondary, fontSize = 13.sp)
                    Text(SubFinder.money(list.sumOf { it.perYear }), fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = HandyColors.Accent)
                    Text(t("a year for") + " ${list.size} " + t(if (list.size == 1) "subscription" else "subscriptions"), fontWeight = FontWeight.SemiBold)
                } }
                list.forEach { s ->
                    Spacer(Modifier.height(8.dp))
                    HCard { Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(s.name, fontWeight = FontWeight.SemiBold)
                        Text(SubFinder.money(s.perMonth) + " " + t("a month") + " · " + SubFinder.money(s.perYear) + " " + t("a year"),
                            color = Handy.palette.textSecondary, fontSize = 13.sp)
                        val next = s.next()
                        if (next != null && next.isAfter(today)) Text(t("Next charge about") + " " + next.format(fmt), color = Handy.palette.textSecondary, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HSecondaryButton("How to cancel", modifier = Modifier.weight(1f)) {
                                com.handytools.app.ui.Outside.open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(SubFinder.howToCancel(s))))
                            }
                            if (next != null && !next.isBefore(today)) {
                                HSecondaryButton(if (s.name in reminded) "Reminder set" else "Remind me first", modifier = Modifier.weight(1f).testTag("subfinder-remind"), enabled = s.name !in reminded) { remind(s, next) }
                            }
                        }
                    } }
                }
                NoteText(t("Read from your screenshots on your phone; nothing is uploaded. Prices are what your statement shows."))
            }
        }
    }
}
