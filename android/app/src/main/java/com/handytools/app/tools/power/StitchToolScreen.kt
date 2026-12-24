package com.handytools.app.tools.power

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.Share
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.PreviewBox
import com.handytools.app.ui.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Long Screenshot — stitch a set of scrolling screenshots into one tall image. Tenzy works out the real
 * top-to-bottom order even if they're picked out of order, shows the fixed header/footer once, and removes
 * the overlap between each pair. You can reorder, drop or reverse the shots before stitching, and the joins
 * are marked on the result so you can check nothing is doubled or missing. Everything runs on the phone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StitchToolScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sources by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var thumbs by remember { mutableStateOf<Map<Uri, Bitmap>>(emptyMap()) }
    var result by remember { mutableStateOf<Bitmap?>(null) }
    var seams by remember { mutableStateOf<List<Int>>(emptyList()) }
    var gaps by remember { mutableStateOf<List<Int>>(emptyList()) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val picker = com.handytools.app.tools.rememberManyPhotos(12) { uris ->
        if (uris.isNotEmpty()) { sources = uris; result = null; seams = emptyList(); error = null }
    }

    /** One more for a part that was missed: it joins the others, and nothing already put in order is moved. */
    val more = com.handytools.app.tools.rememberManyPhotos(12) { uris ->
        if (uris.isNotEmpty()) { val all = (sources + uris).distinct(); sources = all.take(24); result = null; seams = emptyList(); gaps = emptyList(); error = if (all.size > 24) com.handytools.app.I18n.fmt("This takes %d at a time", 24) else null }
    }

    LaunchedEffect(sources) {
        val missing = sources.filter { it !in thumbs }
        if (missing.isEmpty()) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) { missing.mapNotNull { u -> SafeBitmap.decode(ctx, u, 240)?.let { u to it } } }
        thumbs = thumbs + loaded.toMap()
    }

    val latest = {
        scope.launch {
            val run = StitchExtras.latestRun(ctx)
            if (run.size < 2) error = "No scrolling run found. Take two or more screenshots in a row, then try again."
            else { sources = run; result = null; seams = emptyList(); error = null }
        }
        Unit
    }
    val photoPerm = if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_IMAGES else android.Manifest.permission.READ_EXTERNAL_STORAGE
    val askPhotos = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) latest() else error = "Allow photos to use your latest screenshots, or pick them yourself."
    }

    fun move(i: Int, d: Int) {
        val j = i + d
        if (i !in sources.indices || j !in sources.indices) return
        val m = sources.toMutableList(); val t = m[i]; m[i] = m[j]; m[j] = t
        sources = m; result = null; seams = emptyList()
    }
    fun removeAt(i: Int) { sources = sources.filterIndexed { k, _ -> k != i }; result = null; seams = emptyList() }

    fun stitch() {
        if (sources.size < 2) return
        working = true; result = null; seams = emptyList(); error = null
        scope.launch {
            val made = withContext(Dispatchers.IO) {
                try {
                    // At their own size: made smaller, the rows of two shots no longer line up and a pair that fits looks unrelated.
                    val bmps = sources.mapNotNull { SafeBitmap.decode(ctx, it, if (sources.size > 8) 2560 else 4096) }
                    if (bmps.size < 2) null else StitchEngine.join(bmps)
                } catch (_: Throwable) { null }
            }
            working = false
            if (made == null) error = "Couldn't line those up. Use screenshots from the same screen that overlap a little."
            else { result = made.image; seams = made.seams; gaps = made.gaps }
        }
    }

    fun save() {
        val bmp = result ?: return
        scope.launch {
            val f = withContext(Dispatchers.IO) {
                try {
                    val file = File(ctx.cacheDir, "Tenzy-long-${System.currentTimeMillis()}.png")
                    FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    file
                } catch (_: Throwable) { null }
            }
            // Seen first, with Save (which says so) and Share under it.
            if (f != null) com.handytools.app.tools.LookFirst.show(f, "image/png") else error = "Couldn't save it. Try Share instead."
        }
    }

    fun savePdf() {
        val bmp = result ?: return
        scope.launch {
            val f = withContext(Dispatchers.IO) { runCatching { File(ctx.cacheDir, "Tenzy-long-${System.currentTimeMillis()}.pdf").also { StitchExtras.pdf(bmp, it) } }.getOrNull() }
            if (f != null) com.handytools.app.tools.LookFirst.show(f, "application/pdf") else error = "The PDF couldn't be made. Save it as a picture instead."
        }
    }

    fun hidePrivate() {
        val bmp = result ?: return
        working = true; error = null
        scope.launch {
            val (covered, n) = runCatching { StitchExtras.hidePersonal(bmp) }.getOrDefault(bmp to -1)
            working = false
            result = covered
            error = if (n < 0) "That couldn't be checked. Try again." else if (n == 0) "Nothing private found. Have a look yourself too." else "Private details covered. Check it before you share."
        }
    }

    PowerToolPage("stitch", compactHeader = sources.isNotEmpty()) {
        com.handytools.app.tools.AskForWork(if (sources.size < 2) null else sources to result)
        val r = result
        PreviewBox(minHeight = 220.dp) {
            if (r != null) {
                Box(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                    val lineColor = Handy.palette.accent
                    Box(Modifier.fillMaxWidth()) {
                        Image(r.asImageBitmap(), null, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.FillWidth)
                        if (seams.isNotEmpty()) Canvas(Modifier.matchParentSize().testTag("stitch-seams")) {
                            for (s in seams) {
                                val y = (s.toFloat() / r.height) * size.height
                                drawLine(lineColor, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), strokeWidth = 3f)
                            }
                        }
                    }
                }
            } else Text(
                if (working) I18n.t("Stitching…") else if (sources.isNotEmpty()) "${sources.size} ${I18n.t("shots ready — put them in order, then Stitch.")}" else I18n.t("Pick 2–12 scrolling screenshots. Tenzy puts them in order and joins them."),
                style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary, modifier = Modifier.padding(horizontal = 20.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        val pickShots = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        if (sources.isEmpty()) {
            HPrimaryButton(I18n.t("Use my latest screenshots"), Modifier.fillMaxWidth().testTag("stitch-latest"), enabled = !working) {
                if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, photoPerm) == android.content.pm.PackageManager.PERMISSION_GRANTED) latest() else askPhotos.launch(photoPerm)
            }
            Spacer(Modifier.height(8.dp))
            HSecondaryButton(I18n.t("Pick screenshots"), Modifier.fillMaxWidth().testTag("stitch-pick"), enabled = !working) { pickShots() }
        } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HSecondaryButton(I18n.t("Add more"), Modifier.weight(1f).testTag("stitch-more"), enabled = !working) { more.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            HSecondaryButton(I18n.t("Start over"), Modifier.weight(1f).testTag("stitch-over"), enabled = !working) { sources = emptyList(); thumbs = emptyMap(); result = null; seams = emptyList(); gaps = emptyList(); error = null }
        }

        // Reorder / drop before stitching — Tenzy still auto-orders, but you have the final say.
        if (sources.size >= 2 && result == null) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("${sources.size} ${I18n.t("in this order")}")
                Spacer(Modifier.weight(1f))
                com.handytools.app.ui.HTextButton("Reverse order") { sources = sources.reversed(); result = null; seams = emptyList() }
            }
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sources.forEachIndexed { i, u ->
                    Column(Modifier.width(112.dp).testTag("stitch-shot-$i"), horizontalAlignment = Alignment.CenterHorizontally) {
                        val t = thumbs[u]
                        Box(Modifier.size(112.dp, 150.dp).clip(RoundedCornerShape(8.dp))) {
                            if (t != null) Image(t.asImageBitmap(), null, Modifier.fillMaxWidth().height(150.dp), contentScale = ContentScale.Crop)
                            Text("${i + 1}", Modifier.align(Alignment.TopStart).padding(4.dp), color = Handy.palette.accent, fontWeight = FontWeight.Bold)
                        }
                        // Each shot has its own arrows, right under it.
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            @Composable fun key(icon: androidx.compose.ui.graphics.vector.ImageVector, says: String, tag: String, on: Boolean, act: () -> Unit) =
                                androidx.compose.material3.IconButton(act, Modifier.size(37.dp, 44.dp).testTag(tag), enabled = on) { androidx.compose.material3.Icon(icon, I18n.t(says), Modifier.size(22.dp), tint = if (on) MaterialTheme.colorScheme.onSurface else Handy.palette.border) }
                            key(Icons.AutoMirrored.Outlined.ArrowBack, "Move up", "stitch-up-$i", i > 0 && !working) { move(i, -1) }
                            key(Icons.Outlined.Close, "Remove", "stitch-remove-$i", !working) { removeAt(i) }
                            key(Icons.AutoMirrored.Outlined.ArrowForward, "Move down", "stitch-down-$i", i < sources.size - 1 && !working) { move(i, 1) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            HPrimaryButton(if (working) I18n.t("Stitching…") else I18n.t("Stitch into one"), Modifier.fillMaxWidth().testTag("stitch-go"), enabled = !working) { stitch() }
        }

        if (r != null) {
            Spacer(Modifier.height(8.dp))
            SectionLabel("${r.width} × ${r.height}")
            if (seams.isNotEmpty()) Text(
                "${I18n.t("Joined in")} ${seams.size} ${I18n.t(if (seams.size == 1) "place — the line shows where. Check nothing is doubled or missing." else "places — the lines show where. Check nothing is doubled or missing.")}",
                style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary
            )
            gaps.firstOrNull()?.let { g ->
                Text(I18n.f("Shots %@ and %@ don't share anything, so a part between them is probably missing. Take one more in between, or change the order.", g + 1, g + 2),
                    Modifier.padding(top = 6.dp).testTag("stitch-gap"), style = MaterialTheme.typography.bodySmall, color = com.handytools.app.ui.HandyColors.Amber)
                com.handytools.app.ui.HTextButton(I18n.t("Go back and change the order")) { result = null; seams = emptyList(); gaps = emptyList() }
            }
            Spacer(Modifier.height(6.dp))
            HPrimaryButton(I18n.t("Save & share"), Modifier.fillMaxWidth().testTag("stitch-save")) { save() }
            Spacer(Modifier.height(4.dp))
            HSecondaryButton(I18n.t("Save as PDF"), Modifier.fillMaxWidth().testTag("stitch-pdf"), enabled = !working) { savePdf() }
            Spacer(Modifier.height(4.dp))
            HSecondaryButton(I18n.t(if (working) "Hiding private details…" else "Hide private details"), Modifier.fillMaxWidth().testTag("stitch-hide"), enabled = !working) { hidePrivate() }
        }
        error?.let { Spacer(Modifier.height(10.dp)); Text(I18n.t(it), color = Handy.palette.textSecondary, style = MaterialTheme.typography.bodyMedium) }
        NoteText(I18n.t("Works best on screenshots of the same screen taken as you scroll. Tenzy finds the overlap between each pair and the shared bars, and joins them — all on your phone."))
    }
}
