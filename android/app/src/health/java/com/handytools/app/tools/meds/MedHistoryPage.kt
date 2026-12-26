package com.handytools.app.tools.meds

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.WorkProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

/** Every day looked back on: a month in colours, one day's doses to put right, and a PDF for the doctor (the iPhone's MedHistory). */
@Composable
fun MedHistoryPage(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var data by remember { mutableStateOf(MedStore.load(ctx)) }
    val (meds, log) = data
    fun reload() { data = MedStore.load(ctx) }
    var month by remember { mutableLongStateOf(Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1) }.let { MedLogic.startOfDay(it.timeInMillis) }) }
    var picked by remember { mutableLongStateOf(MedLogic.startOfDay(System.currentTimeMillis())) }
    var span by remember { mutableIntStateOf(30) }
    var file by remember { mutableStateOf<File?>(null) }
    var look by remember { mutableStateOf<Bitmap?>(null) }
    val now = System.currentTimeMillis()

    LaunchedEffect(span, log.size, log.hashCode()) {
        file = null; look = null
        val made = withContext(Dispatchers.Default) {
            runCatching {
                val f = File(File(ctx.cacheDir, "meds").apply { mkdirs() }, I18n.t("Medicine record") + ".pdf")
                f.writeBytes(MedReport.pdf(meds, log, span)); f
            }.getOrNull()
        }
        file = made
        look = made?.let { withContext(Dispatchers.IO) { firstPage(it) } }
    }

    com.handytools.app.ui.SolidDialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().testTag("med-history-page"), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(I18n.t("Looking back"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    TextButton(onClick = onClose, modifier = Modifier.testTag("med-history-done")) { Text(I18n.t("Done")) }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // The month.
                    val cal = Calendar.getInstance().apply { timeInMillis = month }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ month = Calendar.getInstance().apply { timeInMillis = month; add(Calendar.MONTH, -1) }.timeInMillis }, Modifier.semantics { contentDescription = I18n.t("Previous month") }) { Text("‹", fontSize = 22.sp) }
                        Text(java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "MMMMyyyy"), java.util.Locale.getDefault()).format(java.util.Date(month)),
                            Modifier.weight(1f), fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        val thisMonth = Calendar.getInstance().let { it.get(Calendar.YEAR) == cal.get(Calendar.YEAR) && it.get(Calendar.MONTH) == cal.get(Calendar.MONTH) }
                        TextButton({ month = Calendar.getInstance().apply { timeInMillis = month; add(Calendar.MONTH, 1) }.timeInMillis }, Modifier.semantics { contentDescription = I18n.t("Next month") }, enabled = !thisMonth) { Text("›", fontSize = 22.sp) }
                    }
                    val first = cal.firstDayOfWeek
                    val lead = (cal.get(Calendar.DAY_OF_WEEK) - first + 7) % 7
                    val n = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
                    val names = java.text.DateFormatSymbols.getInstance().shortWeekdays
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row { for (k in 0 until 7) Text(names[(first - 1 + k) % 7 + 1].take(2), Modifier.weight(1f), fontSize = 11.sp, color = Handy.palette.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                        val cells: List<Long?> = List(lead) { null } + (0 until n).map { d -> Calendar.getInstance().apply { timeInMillis = month; add(Calendar.DAY_OF_YEAR, d) }.let { MedLogic.startOfDay(it.timeInMillis) } }
                        cells.chunked(7).forEach { week ->
                            Row {
                                week.forEach { d ->
                                    if (d == null) Spacer(Modifier.weight(1f).height(40.dp)) else {
                                        val all = if (d > now) emptyList() else MedReport.day(d, meds, log, now)
                                        val taken = all.count { it.state is MedReport.State.Taken }; val open = all.count { it.state == MedReport.State.Open }
                                        val tint = if (taken + open == 0) Color.Transparent else if (open == 0) HandyColors.Success else if (taken > 0) HandyColors.Amber else HandyColors.Danger
                                        Column(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(8.dp)).background(if (d == picked) HandyColors.Accent.copy(alpha = 0.16f) else Color.Transparent)
                                            .clickable(enabled = d <= now) { picked = d }
                                            .semantics { contentDescription = java.text.DateFormat.getDateInstance().format(java.util.Date(d)) + ", " + if (taken + open == 0) I18n.t("nothing due") else I18n.fmt("%1\$d of %2\$d taken", taken, taken + open) },
                                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                            Text("${Calendar.getInstance().apply { timeInMillis = d }.get(Calendar.DAY_OF_MONTH)}", fontSize = 13.sp, color = if (d > now) Handy.palette.textSecondary else MaterialTheme.colorScheme.onBackground)
                                            Box(Modifier.size(7.dp).clip(CircleShape).background(tint))
                                        }
                                    }
                                }
                                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Key(HandyColors.Success, "All taken"); Key(HandyColors.Amber, "Some taken"); Key(HandyColors.Danger, "None taken") }
                    }

                    // One day, to put right.
                    Column(Modifier.testTag("med-day"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "EEEEdMMMM"), java.util.Locale.getDefault()).format(java.util.Date(picked)), fontWeight = FontWeight.SemiBold)
                        val all = MedReport.day(picked, meds, log, now)
                        if (all.isEmpty()) Text(I18n.t("Nothing for this day."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                        all.forEach { x ->
                            var open by remember(x.med.id, x.at) { mutableStateOf(false) }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(x.med.name)
                                    Text(MedReport.said(x), fontSize = 12.sp, color = Handy.palette.textSecondary)
                                }
                                if (x.state != MedReport.State.Ahead) Box {
                                    TextButton({ open = true }, Modifier.testTag("med-change")) { Text(I18n.t("Change"), fontSize = 12.sp) }
                                    DropdownMenu(open, { open = false }) {
                                        DropdownMenuItem({ Text(I18n.t("Taken")) }, { open = false; MedStore.setTaken(ctx, x.med.id, x.at, true, x.at); reload() })
                                        DropdownMenuItem({ Text(I18n.t("Skipped")) }, { open = false; MedStore.skip(ctx, x.med.id, x.at, true); reload() })
                                        DropdownMenuItem({ Text(I18n.t("Not taken")) }, { open = false; MedStore.skip(ctx, x.med.id, x.at, false); reload() })
                                    }
                                }
                            }
                        }
                    }

                    // The paper for the doctor, seen before it's shared.
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(I18n.t("For your doctor"), fontWeight = FontWeight.SemiBold)
                        Text(I18n.t("A PDF with every medicine, how often it was taken, and each day."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(30, 90, 365).forEach { d -> HChip(if (d == 365) I18n.t("A year") else I18n.fmt("%d days", d), span == d) { span = d } }
                        }
                        val f = file; val l = look
                        if (f == null) WorkProgress("Making the PDF…")
                        else {
                            l?.let { Image(it.asImageBitmap(), I18n.t("Preview of the first page"), Modifier.fillMaxWidth().heightIn(max = 340.dp).border(1.dp, Handy.palette.border, RoundedCornerShape(10.dp)).testTag("med-pdf-preview"), contentScale = ContentScale.Fit) }
                            HSecondaryButton("Share", Modifier.fillMaxWidth().testTag("med-pdf-share")) { Share.file(ctx, f, "application/pdf") }
                        }
                    }
                    Text(I18n.t("Days count from when a medicine was put in Tenzy, or its times were last changed."), fontSize = 11.sp, color = Handy.palette.textSecondary)
                    Text(I18n.t("A reminder tool, not medical advice — always follow your doctor's or pharmacist's instructions. Stays on this phone."), fontSize = 11.sp, color = Handy.palette.textSecondary)
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun Key(c: Color, t: String) {
    Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(8.dp).clip(CircleShape).background(c)); Text(" " + I18n.t(t), fontSize = 11.sp, color = Handy.palette.textSecondary) }
}

/** The first page of a finished PDF, for the look before sharing. */
internal fun firstPage(f: File): Bitmap? = runCatching {
    ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { r -> r.openPage(0).use { p ->
            val w = 1000; val h = (w * p.height.toFloat() / p.width).toInt()
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.eraseColor(android.graphics.Color.WHITE); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
        } }
    }
}.getOrNull()
