package com.handytools.app.tools.accident

import android.Manifest
import androidx.compose.material.icons.filled.Delete
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.I18n
import com.handytools.app.I18n.t
import com.handytools.app.tools.Share
import com.handytools.app.tools.builder.BuilderInputs
import com.handytools.app.ui.BigToggle
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HCompactButton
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
import java.io.File
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

/** Car Accident Kit (twin of iOS AccidentKitView): safety first, the other driver's details, photos, where and when, one PDF. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccidentKitScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf(AccidentKit.Report()) }
    val photos = remember { mutableStateListOf<Bitmap>() }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var pdf by remember { mutableStateOf<File?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var shot by remember { mutableStateOf("scene") }
    var checks by remember { mutableStateOf(setOf<Int>()) }
    var locating by remember { mutableStateOf(false) }
    val other = report.other
    val draft = remember { AccidentDraft(ctx) }
    val names = remember { mutableStateListOf<String>() }
    var loaded by remember { mutableStateOf(false) }
    var askNew by remember { mutableStateOf(false) }
    var canBringBack by remember { mutableStateOf(false) }
    var drawing by remember { mutableStateOf(false) }
    var showMine by remember { mutableStateOf(false) }
    val myFolder = remember { ctx.filesDir }
    val whole = report.copy(photos = photos.toList())
    suspend fun open() {
        val kept = withContext(Dispatchers.IO) { draft.load() }
        if (kept != null && whole.isEmpty) {
            report = kept.first.copy(photos = emptyList()); photos.clear(); photos.addAll(kept.first.photos); names.clear(); names.addAll(kept.second)
            if (!kept.first.isEmpty) note = "Everything from before is still here."
        }
        // Your own details, typed once: there for the next report.
        if (report.mine.isEmpty) AccidentDraft.myDetails(myFolder)?.let { report = report.copy(mine = it.copy(damage = report.mine.damage)) }
        canBringBack = draft.canBringBack; loaded = true
    }
    // Left in that moment: kept all the same.
    val last by androidx.compose.runtime.rememberUpdatedState(Triple(loaded, whole, names.toList()))
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { val (l, r, n) = last; if (l && !r.isEmpty) kotlin.concurrent.thread { runCatching { draft.save(r, n) } } } }
    // Kept a moment after each change.
    LaunchedEffect(report, names.size, loaded) {
        if (!loaded) return@LaunchedEffect
        // 26 Dec (bug hunt): emptied by hand, it's kept empty too. Before, the last words typed came back after turning the phone.
        if (report.copy(photos = photos.toList()).isEmpty) { kotlinx.coroutines.delay(500); withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { runCatching { if (draft.load()?.first?.isEmpty == false) draft.save(AccidentKit.Report(mine = report.mine), emptyList()) } }; return@LaunchedEffect }
        kotlinx.coroutines.delay(500); val r = report.copy(photos = photos.toList()); val n = names.toList()
        withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { runCatching { draft.save(r, n) } }
    }
    fun setOther(d: AccidentKit.Driver) { report = report.copy(other = d); pdf = null; preview = null }

    val safety = listOf(
        "Are you or anyone hurt? Call emergency services first.",
        "Turn on your hazard lights. If you can, move the cars out of traffic.",
        "Stay calm and stick to the facts; don't argue about whose fault it was.",
    )
    val region = Locale.getDefault().country
    val emergency = if (region == "US" || region == "CA") "911" else "112"

    fun locate() {
        locating = true
        scope.launch {
            val t = BuilderInputs.whereAmI(ctx)?.lines()?.firstOrNull()?.removePrefix("I'm here:")?.trim()
            if (!t.isNullOrEmpty() && !t.startsWith("http")) report = report.copy(place = t)
            locating = false
        }
    }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) locate() }
    fun locateAsking() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) locate()
        else askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }
    LaunchedEffect(Unit) {
        open()
        if (report.place.isEmpty() && ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) locate()
    }

    fun handle(uri: Uri, kind: String) {
        busy = true; note = null
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { com.handytools.app.SafeBitmap.decode(ctx, uri, 2560) }
            if (bmp == null) { busy = false; note = "Couldn't open that photo. Try another."; return@launch }
            val img = InputImage.fromBitmap(bmp, 0)
            when (kind) {
                "licence" -> {
                    val raw = runCatching {
                        BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_PDF417).build())
                            .process(img).await().firstNotNullOfOrNull { it.rawValue }
                    }.getOrNull()
                    val d = raw?.let { AccidentKit.licence(it) }
                    if (d != null) {
                        setOther(report.other.copy(name = d.name, licence = d.licence, state = d.state, address = d.address))
                        note = "Read from the license's barcode."
                    } else note = "Couldn't read the barcode. Photograph the back of the license, close and flat, or type the details."
                }
                "insurance", "plate" -> {
                    val text = runCatching { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(img).await().text }.getOrNull().orEmpty()
                    if (kind == "insurance") {
                        val (insurer, policy) = AccidentKit.insurance(text)
                        setOther(report.other.copy(insurer = insurer.ifEmpty { report.other.insurer }, policy = policy.ifEmpty { report.other.policy }))
                    } else {
                        val p = AccidentKit.plate(text)
                        if (p.isNotEmpty()) setOther(report.other.copy(plate = p))
                    }
                }
            }
            photos.add(bmp); names.add(java.util.UUID.randomUUID().toString() + ".jpg"); pdf = null; preview = null
            busy = false
        }
    }
    val camera = rememberCamera { handle(it, shot) }
    val picker = com.handytools.app.tools.rememberManyPhotos(20) { list -> list.forEach { handle(it, "scene") } }
    fun take(kind: String) { shot = kind; camera() }

    // 26 Dec (bug hunt: 1.4-5 s holds under taps): the long form is a lazy list, so only what is on screen is laid out.
    PowerToolPage("accident", lazy = {
        item { Column(Modifier.fillMaxWidth().padding(horizontal = com.handytools.app.ui.HandyTokens.Gutter)) {
            // First, safety
            HCard { Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t("First, safety"), fontWeight = FontWeight.SemiBold)
                safety.forEachIndexed { i, s ->
                    Row(Modifier.fillMaxWidth().clickable { checks = if (i in checks) checks - i else checks + i }, verticalAlignment = Alignment.Top) {
                        Text(if (i in checks) "✓" else "○", color = if (i in checks) HandyColors.Success else Handy.palette.textSecondary, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.size(10.dp))
                        Text(t(s))
                    }
                }
                HPrimaryButton(t("Call") + " " + emergency) { com.handytools.app.ui.Outside.open(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$emergency"))) }
                BigToggle(t("Someone is hurt"), report.injuries) { report = report.copy(injuries = it); pdf = null; preview = null }
            } }
            Spacer(Modifier.height(10.dp))
            // The other driver
            HCard { Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("The other driver"), fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HCompactButton(t("Scan license (back)")) { take("licence") }
                    HCompactButton(t("Insurance card")) { take("insurance") }
                    HCompactButton(t("Number plate")) { take("plate") }
                }
                Field("Name", other.name) { setOther(other.copy(name = it)) }
                Field("Phone", other.phone, KeyboardType.Phone) { setOther(other.copy(phone = it)) }
                Field("License number", other.licence) { setOther(other.copy(licence = it)) }
                Field("Insurer", other.insurer) { setOther(other.copy(insurer = it)) }
                Field("Policy number", other.policy) { setOther(other.copy(policy = it)) }
                Field("Plate", other.plate) { setOther(other.copy(plate = it)) }
                Field("Car (make, model, color)", other.car) { setOther(other.copy(car = it)) }
                DamagePicker("Where is it damaged?", other.damage) { setOther(other.copy(damage = it)) }
            } }
        } }
        item { Column(Modifier.fillMaxWidth().padding(horizontal = com.handytools.app.ui.HandyTokens.Gutter)) {
            // The third car and any more.
            report.others.forEachIndexed { i, d ->
                fun setD(n: AccidentKit.Driver) { report = report.copy(others = report.others.toMutableList().also { l -> if (i < l.size) l[i] = n }); pdf = null; preview = null }
                Spacer(Modifier.height(10.dp))
                HCard { Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t("Another driver") + (if (report.others.size > 1) " ${i + 2}" else ""), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        androidx.compose.material3.IconButton({ report = report.copy(others = report.others.filterIndexed { k, _ -> k != i }); pdf = null; preview = null }) {
                            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Delete, t("Delete"), tint = Handy.palette.textSecondary)
                        }
                    }
                    Field("Name", d.name) { setD(d.copy(name = it)) }
                    Field("Phone", d.phone, KeyboardType.Phone) { setD(d.copy(phone = it)) }
                    Field("License number", d.licence) { setD(d.copy(licence = it)) }
                    Field("Insurer", d.insurer) { setD(d.copy(insurer = it)) }
                    Field("Policy number", d.policy) { setD(d.copy(policy = it)) }
                    Field("Plate", d.plate) { setD(d.copy(plate = it)) }
                    Field("Car (make, model, color)", d.car) { setD(d.copy(car = it)) }
                    DamagePicker("Where is it damaged?", d.damage) { setD(d.copy(damage = it)) }
                } }
            }
            Spacer(Modifier.height(8.dp))
        } }
        item { Column(Modifier.fillMaxWidth().padding(horizontal = com.handytools.app.ui.HandyTokens.Gutter)) {
            HSecondaryButton("Another car", Modifier.fillMaxWidth().testTag("accident-add-car")) { report = report.copy(others = report.others + AccidentKit.Driver()) }
            Spacer(Modifier.height(10.dp))
            // Your own side: typed once, there next time.
            HCard { Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("Your car"), fontWeight = FontWeight.SemiBold)
                DamagePicker("Where is it damaged?", report.mine.damage) { report = report.copy(mine = report.mine.copy(damage = it)); pdf = null; preview = null }
                TextButton({ showMine = !showMine }, Modifier.testTag("accident-mine")) { Text(t("Your details") + if (showMine) "  ▴" else "  ▾", color = HandyColors.Accent) }
                if (showMine) {
                    val m = report.mine
                    fun setM(n: AccidentKit.Driver) { report = report.copy(mine = n); pdf = null; preview = null; AccidentDraft.myDetails(myFolder, n) }
                    Field("Name", m.name) { setM(m.copy(name = it)) }
                    Field("Phone", m.phone, KeyboardType.Phone) { setM(m.copy(phone = it)) }
                    Field("License number", m.licence) { setM(m.copy(licence = it)) }
                    Field("Insurer", m.insurer) { setM(m.copy(insurer = it)) }
                    Field("Policy number", m.policy) { setM(m.copy(policy = it)) }
                    Field("Plate", m.plate) { setM(m.copy(plate = it)) }
                    Field("Car (make, model, color)", m.car) { setM(m.copy(car = it)) }
                    Text(t("Kept on your phone for the next report."), fontSize = 11.sp, color = Handy.palette.textSecondary)
                }
            } }
        } }
        item { Column(Modifier.fillMaxWidth().padding(horizontal = com.handytools.app.ui.HandyTokens.Gutter)) {
            Spacer(Modifier.height(10.dp))
            HCard { Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("Sketch"), fontWeight = FontWeight.SemiBold)
                report.sketch?.let { sk -> val img = remember(sk) { sk.asImageBitmap() }
                    Image(img, t("Sketch"), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(RoundedCornerShape(8.dp))) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    HSecondaryButton(if (report.sketch == null) "Draw what happened" else "Draw it again", Modifier.weight(1f).testTag("accident-sketch")) { drawing = true }
                    if (report.sketch != null) HCompactButton(t("Take the sketch out")) { report = report.copy(sketch = null); pdf = null; preview = null }
                }
            } }
        } }
        item { Column(Modifier.fillMaxWidth().padding(horizontal = com.handytools.app.ui.HandyTokens.Gutter)) {
            Spacer(Modifier.height(10.dp))
            // Photos of the scene
            HCard { Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("Photos of the scene"), fontWeight = FontWeight.SemiBold)
                Text(t("Both cars from all sides, the damage up close, the road, signs and anything that shows what happened."),
                    fontSize = 13.sp, color = Handy.palette.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HSecondaryButton("Take a photo", Modifier.weight(1f), enabled = !busy) { take("scene") }
                    HSecondaryButton("From Photos", Modifier.weight(1f), enabled = !busy) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                }
                if (photos.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    photos.forEach { p ->
                        val thumb = remember(p) { p.asImageBitmap() }
                        Image(thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)))
                    }
                }
            } }
        } }
        item { Column(Modifier.fillMaxWidth().padding(horizontal = com.handytools.app.ui.HandyTokens.Gutter)) {
            Spacer(Modifier.height(10.dp))
            // Where and when
            HCard { Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("Where and when"), fontWeight = FontWeight.SemiBold)
                Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(report.whenMillis)))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Field("Place", report.place) { report = report.copy(place = it) } }
                    if (locating) CircularProgressIndicator(Modifier.padding(start = 8.dp).size(20.dp), strokeWidth = 2.dp)
                    else TextButton({ locateAsking() }) { Text(t("Use my location"), color = HandyColors.Accent, fontSize = 13.sp) }
                }
                Field("Police report number", report.police) { report = report.copy(police = it) }
                Field("Witness name and phone", report.witness) { report = report.copy(witness = it) }
                OutlinedTextField(report.notes, { report = report.copy(notes = it) }, label = { Text(t("What happened")) },
                    minLines = 3, modifier = Modifier.fillMaxWidth())
            } }
        } }
        item { Column(Modifier.fillMaxWidth().padding(horizontal = com.handytools.app.ui.HandyTokens.Gutter)) {
            note?.let { Text(t(it), fontSize = 13.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 8.dp)) }
            if (busy) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.size(8.dp)); Text(t("Reading…"), fontSize = 13.sp)
            }
            Spacer(Modifier.height(12.dp))
            if (other.isEmpty && photos.isEmpty()) Text(t("Take a photo or fill in the other driver first. Then Tenzy can make the report."), fontSize = 13.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(bottom = 6.dp))
            HPrimaryButton("Make the report", enabled = !busy && !(other.isEmpty && photos.isEmpty())) {
                val f = File(ctx.cacheDir, "Accident report " + LocalDate.now() + ".pdf")
                busy = true; note = null; pdf = null; preview = null
                scope.launch {
                    val made = withContext(Dispatchers.Default) { AccidentKit.write(whole, f, { I18n.t(it) }) }
                    if (made == null) note = "The report couldn't be written: the phone may be full. Send the details as text now, and make it again when there's room."
                    else {
                        preview = withContext(Dispatchers.IO) { runCatching {
                            ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { r -> r.openPage(0).use { p ->
                                Bitmap.createBitmap(p.width * 2, p.height * 2, Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(android.graphics.Color.WHITE)
                                    p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } } }
                        }.getOrNull() }
                        pdf = f
                        if (made.withoutPhotos) note = "Your phone is nearly full, so this report has the facts but not the photos. Send the photos from your gallery, or free some space and make it again."
                    }
                    busy = false
                }
            }
            preview?.let {
                Spacer(Modifier.height(8.dp))
                Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).clip(RoundedCornerShape(10.dp)))
            }
            pdf?.let { f -> Spacer(Modifier.height(8.dp)); HPrimaryButton("Send the report") { Share.file(ctx, f, "application/pdf") } }
            if (!whole.isEmpty) {
                Spacer(Modifier.height(8.dp))
                HSecondaryButton("Send the details as text", Modifier.testTag("accident-text")) { Share.text(ctx, AccidentKit.text(whole) { I18n.t(it) }) }
            }
            if (askNew) HCard(Modifier.padding(top = 10.dp)) { Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("Start a new report?"), fontWeight = FontWeight.SemiBold)
                Text(t("This one is kept, and you can bring it back until you start another."), fontSize = 13.sp, color = Handy.palette.textSecondary)
                HPrimaryButton("Start a new report", Modifier.testTag("accident-new-yes")) {
                    // What was typed in the last half second goes with it.
                    draft.save(whole, names.toList()); draft.startOver(); report = AccidentKit.Report(mine = AccidentDraft.myDetails(myFolder) ?: AccidentKit.Driver()); photos.clear(); names.clear(); pdf = null; preview = null; note = null; askNew = false; canBringBack = draft.canBringBack
                }
                TextButton({ askNew = false }) { Text(t("Cancel"), color = HandyColors.Accent) }
            } }
            else if (!whole.isEmpty) TextButton({ askNew = true }, Modifier.testTag("accident-new")) { Text(t("Start a new report"), color = HandyColors.Accent) }
            else if (canBringBack) TextButton({ draft.bringBack(); scope.launch { open() } }, Modifier.testTag("accident-back")) { Text(t("Bring back the last report"), color = HandyColors.Accent) }
            NoteText(t("Everything stays on your phone until you send the report."))
        } }
        item { Spacer(Modifier.height(20.dp)) }
    }) {}
    if (drawing) SketchDialog(listOf(t("Me")) + (0..report.others.size).map { if (it == 0) t("Other") else t("Other") + " ${it + 1}" }, { drawing = false }) { b ->
        report = report.copy(sketch = b); pdf = null; preview = null
    }
}

@Composable
private fun Field(label: String, value: String, kb: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(t(label)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = kb))
}
