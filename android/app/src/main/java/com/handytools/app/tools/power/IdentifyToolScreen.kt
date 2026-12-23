package com.handytools.app.tools.power

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.handytools.app.SafeBitmap
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.PreviewBox
import com.handytools.app.ui.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.testTag

private data class IdResult(val labels: List<Pair<String, Int>>, val barcode: String?)

/**
 * Identify — point a photo at something and know what it is. On-device ML Kit labels the main
 * objects (with a confidence %), and if there's a barcode it reads that too, with a one-tap web
 * lookup. Everything runs on the phone; the photo is never uploaded.
 */
@Composable
fun IdentifyToolScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf<Uri?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<IdResult?>(null) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun usePhoto(uri: Uri?) {
        if (uri == null) return
        working = true; result = null; error = null; preview = null
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { SafeBitmap.decode(ctx, uri, 1600) }
            if (bmp == null) { working = false; error = "Couldn't read that photo. Try another."; return@launch }
            if (withContext(Dispatchers.IO) { com.handytools.app.tools.DamagedPhoto.looks(ctx, uri) }) { working = false; error = com.handytools.app.tools.DamagedPhoto.SAY; return@launch }
            preview = bmp; source = uri
            val res = withContext(Dispatchers.IO) {
                try {
                    val image = InputImage.fromBitmap(bmp, 0)
                    val labels = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS).process(image).await()
                        .sortedByDescending { it.confidence }.take(5)
                        .map { it.text to (it.confidence * 100).toInt() }
                    val barcode = try { BarcodeScanning.getClient().process(image).await().firstOrNull()?.rawValue } catch (_: Throwable) { null }
                    IdResult(labels, barcode)
                } catch (_: Throwable) { null }
            }
            working = false
            if (res == null || (res.labels.isEmpty() && res.barcode == null))
                error = "Couldn't make out what's in that photo. Try a clearer, closer shot."
            else result = res
        }
    }
    val picker = com.handytools.app.tools.rememberLinePhotos(busy = { working }) { uri -> usePhoto(uri) }
    val camera = com.handytools.app.ui.rememberCamera { usePhoto(it) }

    fun lookUp(q: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q)))
        runCatching { ctx.startActivity(intent) }
    }

    /** The exact breed, plant or product is on the web, not on the phone: Google Lens gets the photo when the person asks for it (the iPhone hands it to Apple's lookup). */
    fun exactName() {
        val u = source ?: return
        scope.launch {
            val f = withContext(Dispatchers.IO) { runCatching { java.io.File(ctx.cacheDir, "lens.jpg").also { o -> SafeBitmap.decode(ctx, u, 1600)!!.let { b -> o.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } } } }.getOrNull() } ?: return@launch
            val shared = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
            fun ask(pkg: String?) = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, shared).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).also { i -> i.clipData = android.content.ClipData.newRawUri(null, shared); pkg?.let(i::setPackage) }
            // The Lens app, else Google's own app (Lens lives in it), else whatever the phone has.
            if (listOf("com.google.ar.lens", "com.google.android.googlequicksearchbox").none { p -> runCatching { ctx.startActivity(ask(p)) }.isSuccess }) com.handytools.app.tools.Share.file(ctx, f, "image/jpeg")
        }
    }

    PowerToolPage("identify") {
        PreviewBox(minHeight = 200.dp) {
            val p = preview
            if (p != null) Image(p.asImageBitmap(), null, Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Fit)
            else Text(if (working) com.handytools.app.I18n.t("Looking…") else com.handytools.app.I18n.t("Pick a photo of a thing, plant, animal or product."), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary, modifier = Modifier.padding(horizontal = 20.dp))
        }
        Spacer(Modifier.height(12.dp))
        HPrimaryButton(if (working) com.handytools.app.I18n.t("Looking…") else if (result != null) "Identify another" else "Choose a photo", enabled = !working) {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        Spacer(Modifier.height(8.dp))
        HSecondaryButton(com.handytools.app.I18n.t("Take a photo"), Modifier.testTag("tool-camera"), enabled = !working) { camera() }
        error?.let { Spacer(Modifier.height(12.dp)); Text(com.handytools.app.I18n.t(it), color = Handy.palette.textSecondary, style = MaterialTheme.typography.bodyMedium) }

        result?.let { r ->
            if (r.labels.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                SectionLabel("Looks like")
                r.labels.forEachIndexed { i, (name, pct) ->
                    HCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(14.dp)) {
                            Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                            Text("$pct%", style = MaterialTheme.typography.bodyMedium, color = if (i == 0) HandyColors.Accent else Handy.palette.textSecondary)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                HPrimaryButton("Get the exact name", Modifier.fillMaxWidth().testTag("identify-lens")) { exactName() }
                NoteText(com.handytools.app.I18n.t("Opens Google Lens with this photo. The photo goes to Google when you do."))
                Spacer(Modifier.height(8.dp))
                HSecondaryButton("Search the web for \"${r.labels.first().first}\"", Modifier.fillMaxWidth()) { lookUp(r.labels.first().first) }
            }
            if (r.barcode != null) {
                Spacer(Modifier.height(16.dp))
                SectionLabel("Barcode")
                HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(r.barcode, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(8.dp))
                        HSecondaryButton("Look up this product", Modifier.fillMaxWidth()) { lookUp(r.barcode) }
                    }
                }
            }
        }
        NoteText(com.handytools.app.I18n.t("Recognises everyday objects, plants, animals and products on-device — the photo never leaves your phone. For a web lookup it opens your browser."))
    }
}
