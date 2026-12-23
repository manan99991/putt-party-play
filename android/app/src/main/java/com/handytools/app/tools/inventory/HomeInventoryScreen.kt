package com.handytools.app.tools.inventory

import androidx.compose.ui.platform.testTag
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.handytools.app.I18n
import com.handytools.app.I18n.t
import com.handytools.app.tools.Share
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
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
import java.time.LocalDate

/** Home Inventory (twin of iOS HomeInventoryView): room by room, a photo of each thing with its value, one PDF for insurance. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeInventoryScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val items = remember { mutableStateListOf<HomeInventory.Item>().apply { addAll(HomeInventory.load(ctx)) } }
    var room by remember { mutableStateOf(HomeInventory.rooms[0]) }
    var busy by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<HomeInventory.Item?>(null) }
    var pdf by remember { mutableStateOf<File?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    val (roomTotals, total) = HomeInventory.totals(items)
    // One put back from Recently deleted is here again when this page is.
    val binned by com.handytools.app.tools.bin.AppBin.changed.collectAsState()
    androidx.compose.runtime.LaunchedEffect(binned) { val now = HomeInventory.load(ctx); if (now.map { it.id } != items.map { it.id }) { items.clear(); items.addAll(now) } }

    fun saveAll() { HomeInventory.save(ctx, items.toList()); pdf = null; preview = null }
    fun add(uris: List<Uri>) {
        if (uris.isEmpty()) return
        busy = true
        val r = room
        scope.launch {
            val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
            for (u in uris) {
                val added = withContext(Dispatchers.IO) {
                    runCatching {
                        val bmp = com.handytools.app.SafeBitmap.decode(ctx, u, 2000) ?: return@runCatching null
                        val label = runCatching { labeler.process(InputImage.fromBitmap(bmp, 0)).await().maxByOrNull { it.confidence }?.text }.getOrNull()
                        val file = HomeInventory.store(ctx, bmp) ?: return@runCatching null
                        HomeInventory.Item(room = r, name = (label ?: t("Something")).replaceFirstChar { it.uppercase() }, value = null, photo = file)
                    }.getOrNull()
                }
                added?.let { items.add(it) }
            }
            saveAll(); busy = false
        }
    }
    val camera = rememberCamera { add(listOf(it)) }
    val picker = com.handytools.app.tools.rememberManyPhotos(30) { add(it) }

    editing?.let { e -> ItemEditor(e, onDone = { saved ->
        val k = items.indexOfFirst { it.id == e.id }
        if (k >= 0) { if (saved != null) items[k] = saved else { HomeInventory.remove(ctx, items[k]); items.removeAt(k) } }
        saveAll(); editing = null
    }); return }

    PowerToolPage("inventory") {
        HCard { Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(HomeInventory.money(total), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = HandyColors.Accent)
            Text(t(if (items.size == 1) "1 item" else "%d items").replace("%d", "${items.size}") + " · " + t(if (roomTotals.size == 1) "1 room" else "%d rooms").replace("%d", "${roomTotals.size}"), color = Handy.palette.textSecondary, fontSize = 13.sp)
        } }
        Text(t("Room"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            HomeInventory.rooms.forEach { r -> HChip(t(r), selected = room == r) { room = r } }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HPrimaryButton("Photograph", modifier = Modifier.weight(1f), enabled = !busy) { camera() }
            HSecondaryButton("From Photos", modifier = Modifier.weight(1f), enabled = !busy) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        if (busy) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.size(8.dp))
            Text(t("Naming what's in your photos…"), fontSize = 13.sp)
        }
        val here = items.filter { it.room == room }
        Spacer(Modifier.height(10.dp))
        if (here.isEmpty()) Text(t("Nothing in this room yet."), color = Handy.palette.textSecondary, fontSize = 13.sp)
        here.forEach { i ->
            HCard(Modifier.fillMaxWidth().padding(bottom = 6.dp), onClick = { editing = i }) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val img = remember(i.photo) { HomeInventory.image(ctx, i.photo) }
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).background(Color.Gray.copy(alpha = 0.2f))) {
                        img?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.size(52.dp)) }
                    }
                    Spacer(Modifier.size(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(i.name, fontWeight = FontWeight.SemiBold)
                        Text(i.value?.let { HomeInventory.money(it) } ?: t("Add a value"), fontSize = 13.sp,
                            color = if (i.value == null) HandyColors.Accent else Handy.palette.textSecondary)
                    }
                    Text("›", color = Handy.palette.textSecondary, fontSize = 20.sp)
                }
            }
        }
        if (items.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            HSecondaryButton("Make the insurance PDF") {
                val f = File(ctx.cacheDir, "Home inventory " + LocalDate.now() + ".pdf")
                HomeInventory.pdf(ctx, items.toList(), f) { I18n.t(it) }
                pdf = f
                preview = runCatching {
                    ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { r -> r.openPage(0).use { p ->
                        Bitmap.createBitmap(p.width * 2, p.height * 2, Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(android.graphics.Color.WHITE)
                            p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } } }
                }.getOrNull()
            }
            preview?.let {
                Spacer(Modifier.height(8.dp))
                Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).clip(RoundedCornerShape(10.dp)))
            }
            Spacer(Modifier.height(8.dp))
            HSecondaryButton("Share as a spreadsheet", modifier = Modifier.testTag("inventory-sheet")) {
                com.handytools.app.tools.scancsv.DataGrab.workbook(HomeInventory.rows(items.toList()) { I18n.t(it) }, "Inventory")?.let { b ->
                    val f = File(ctx.cacheDir, "Home inventory " + LocalDate.now() + ".xlsx"); f.writeBytes(b)
                    com.handytools.app.tools.LookFirst.show(f, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                }
            }
            pdf?.let { f -> Spacer(Modifier.height(8.dp)); HPrimaryButton("Share or save the PDF") { Share.file(ctx, f, "application/pdf") } }
        }
        NoteText(t("Kept on your phone in Tenzy, not in your gallery. Export a copy now and then and keep it somewhere safe, like Google Drive."))
    }
}

/** Fix the name, add the value and serial number, move it to another room, or take it off the list. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemEditor(item: HomeInventory.Item, onDone: (HomeInventory.Item?) -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(item.name) }
    var value by remember { mutableStateOf(item.value?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "") }
    var serial by remember { mutableStateOf(item.serial) }
    var room by remember { mutableStateOf(item.room) }
    BackHandler { onDone(item) }
    PowerToolPage("inventory") {
        val img = remember(item.photo) { HomeInventory.image(ctx, item.photo) }
        img?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)) }
        OutlinedTextField(name, { name = it }, label = { Text(t("What it is")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value, { value = it }, label = { Text(t("What it's worth")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        OutlinedTextField(serial, { serial = it }, label = { Text(t("Serial number (optional)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text(t("Room"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            HomeInventory.rooms.forEach { r -> HChip(t(r), selected = room == r) { room = r } }
        }
        Spacer(Modifier.height(12.dp))
        HPrimaryButton("Save") {
            val v = com.handytools.app.tools.Amount.parse(value)
            onDone(item.copy(name = name.trim().ifEmpty { item.name }, value = v, serial = serial.trim(), room = room))
        }
        Spacer(Modifier.height(8.dp))
        HSecondaryButton("Cancel") { onDone(item) }
        TextButton({ onDone(null) }, Modifier.fillMaxWidth()) { Text(t("Take it off the list"), color = HandyColors.Danger) }
    }
}
