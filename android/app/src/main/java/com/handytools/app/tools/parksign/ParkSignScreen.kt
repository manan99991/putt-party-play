package com.handytools.app.tools.parksign

import android.Manifest
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.handytools.app.ui.rememberCamera
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** Can I Park Here? (twin of iOS ParkSignView): photograph the sign, get yes / no / yes until, and a parking timer. */
@Composable
fun ParkSignScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var typing by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf<ParkSign.Answer?>(null) }
    var timerSet by remember { mutableStateOf(false) }
    val timeFmt = remember { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT) }

    fun run(uri: Uri?) {
        if (uri == null) return
        busy = true; answer = null; timerSet = false
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return@runCatching null
                    bmp to TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(bmp, 0)).await().text
                }.getOrNull()
            }
            photo = r?.first
            text = r?.second ?: ""
            answer = ParkSign.answer(text)
            busy = false
        }
    }
    val camera = rememberCamera { run(it) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { run(it) }
    val askNotes = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    fun time(d: LocalDateTime): String =
        d.toLocalTime().format(timeFmt) + if (d.toLocalDate() == LocalDate.now()) "" else " " + d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
    fun minutes(m: Int): String = when {
        m % 60 == 0 && m >= 60 -> (m / 60).toString() + " " + t(if (m == 60) "hour" else "hours")
        m > 60 -> "${m / 60} " + t(if (m / 60 == 1) "hour" else "hours") + " ${m % 60} " + t("minutes")
        else -> "$m " + t("minutes")
    }
    fun plain(r: ParkSign.Rule): String {
        val k = when (val kind = r.kind) {
            ParkSign.Kind.NoStopping -> t("No stopping"); ParkSign.Kind.NoStanding -> t("No standing"); ParkSign.Kind.NoParking -> t("No parking")
            ParkSign.Kind.TowAway -> t("Tow-away zone"); ParkSign.Kind.Cleaning -> t("Street cleaning: no parking"); ParkSign.Kind.Loading -> t("Loading only")
            is ParkSign.Kind.Permit -> t("Permit holders only") + (kind.zone?.let { " ($it)" } ?: "")
            is ParkSign.Kind.Limit -> t("Parking limit:") + " " + minutes(kind.minutes)
        }
        var out = k
        val s = r.start; val e = r.end
        out += if (s != null && e != null) ", " + LocalTime.of(s / 60, s % 60).format(timeFmt) + "–" + LocalTime.of(e / 60 % 24, e % 60).format(timeFmt) else ", " + t("all day")
        if (r.days != (1..7).toSet()) {
            // 1 = Sunday … 7 = Saturday, shown Monday first.
            out += ", " + r.days.sortedBy { (it + 5) % 7 }.joinToString(" ") { java.time.DayOfWeek.of(if (it == 1) 7 else it - 1).getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
        }
        return out
    }

    PowerToolPage("parksign") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HPrimaryButton("Photograph the sign", modifier = Modifier.weight(1f)) { camera() }
            HSecondaryButton("From Photos", modifier = Modifier.weight(1f)) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        if (busy) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.size(8.dp))
            Text(t("Reading the sign…"), color = Handy.palette.textSecondary, fontSize = 13.sp)
        }
        answer?.let { a ->
            val color = when (a.verdict) {
                ParkSign.Verdict.Yes -> HandyColors.Success
                is ParkSign.Verdict.YesUntil -> Color(0xFFF59E0B)
                ParkSign.Verdict.No -> HandyColors.Danger
                ParkSign.Verdict.PermitOnly, ParkSign.Verdict.LoadingOnly -> Color(0xFFF97316)
                ParkSign.Verdict.Unknown -> Handy.palette.textSecondary
            }
            val headline = when (val v = a.verdict) {
                ParkSign.Verdict.Yes -> t("Yes, you can park"); is ParkSign.Verdict.YesUntil -> t("Yes, until") + " " + time(v.at)
                ParkSign.Verdict.No -> t("No, not now"); ParkSign.Verdict.PermitOnly -> t("Only with a permit")
                ParkSign.Verdict.LoadingOnly -> t("Only for loading"); ParkSign.Verdict.Unknown -> t("I couldn't read a parking rule")
            }
            val detail = when (a.verdict) {
                ParkSign.Verdict.Unknown -> t("Get closer so the sign fills the photo, and keep it straight.")
                ParkSign.Verdict.Yes -> t("None of these rules apply right now.")
                is ParkSign.Verdict.YesUntil -> a.limitMinutes?.let { t("Time limit:") + " " + minutes(it) } ?: t("Until a restriction starts.")
                else -> null
            }
            Spacer(Modifier.height(12.dp))
            HCard { Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(when (a.verdict) { ParkSign.Verdict.No -> "⛔"; ParkSign.Verdict.Yes -> "✅"; ParkSign.Verdict.Unknown -> "❔"; else -> "⏱️" }, fontSize = 36.sp)
                    Spacer(Modifier.size(12.dp))
                    Column {
                        Text(headline, color = color, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                        detail?.let { Text(it) }
                    }
                }
                if (a.rules.isNotEmpty()) {
                    Text(t("The rules on this sign"), fontWeight = FontWeight.SemiBold)
                    a.rules.forEach { r -> Text((if (r.kind.banned) "🚫 " else "🅿️ ") + plain(r), fontSize = 13.sp) }
                }
                val v = a.verdict
                if (v is ParkSign.Verdict.YesUntil) {
                    HPrimaryButton(if (timerSet) "Timer set — you'll get a nudge 10 minutes before" else "Start a parking timer", enabled = !timerSet) {
                        if (Build.VERSION.SDK_INT >= 33 && !Permissions.canPostNotifications(ctx)) askNotes.launch(Manifest.permission.POST_NOTIFICATIONS)
                        val at = v.at.minusMinutes(10).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                        OwnReminders.add(ctx, OwnReminders.Reminder("parksign-${System.currentTimeMillis()}",
                            t("Move your car in 10 minutes") + " · " + time(v.at), true, maxOf(at, System.currentTimeMillis() + 60_000), Schedule(9, 0), route = "parksign"))
                        timerSet = true
                    }
                }
            } }
        }
        photo?.let {
            Spacer(Modifier.height(10.dp))
            Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp).clip(RoundedCornerShape(12.dp)))
        }
        Spacer(Modifier.height(10.dp))
        if (answer != null || typing) {
            OutlinedTextField(text, { text = it; answer = ParkSign.answer(it); timerSet = false }, modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp),
                label = { Text(t("What the sign says (fix it if a word was misread)")) })
        } else {
            TextButton({ typing = true }, Modifier.fillMaxWidth()) { Text(t("Type what the sign says instead")) }
        }
        NoteText(t("Always check the sign yourself. Hydrants, driveways, bus stops and local rules still apply."))
    }
}
