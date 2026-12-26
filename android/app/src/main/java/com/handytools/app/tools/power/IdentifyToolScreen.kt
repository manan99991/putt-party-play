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

private data class IdResult(val labels: List<Pair<String, Int>>, val barcode: String?, val subject: WhatIsThis.Subject = WhatIsThis.Subject.OBJECT, val kind: WhatIsThis.Kind = WhatIsThis.Kind.OBJECT)

/** Faces (count, biggest share of the frame) and the share of person pixels from the person cut-out. */
private suspend fun personSignals(bmp: Bitmap, image: InputImage): Triple<Int, Double, Double> {
    val faces = try {
        val c = com.google.mlkit.vision.face.FaceDetection.getClient()
        try { c.process(image).await() } finally { c.close() }
    } catch (_: Throwable) { emptyList() }
    val area = (bmp.width.toDouble() * bmp.height).coerceAtLeast(1.0)
    val faceArea = faces.maxOfOrNull { it.boundingBox.width().toDouble() * it.boundingBox.height() / area } ?: 0.0
    val pixels = try {
        val seg = com.google.mlkit.vision.segmentation.Segmentation.getClient(
            com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions.Builder().setDetectorMode(com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions.SINGLE_IMAGE_MODE).build())
        val mask = try { seg.process(image).await() } finally { seg.close() }
        val buf = mask.buffer; buf.rewind(); var on = 0; val n = mask.width * mask.height
        for (i in 0 until n) if (buf.float > 0.6f) on++
        on.toDouble() / n.coerceAtLeast(1)
    } catch (_: Throwable) { 0.0 }
    // The selfie cut-out also marks statues and mannequins: without a face it needs much of the frame.
    return Triple(faces.size, faceArea, if (faces.isEmpty() && pixels < 0.3) pixels * 0.5 else pixels)
}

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
                        .sortedByDescending { it.confidence }.take(8)
                        .map { it.text to (it.confidence * 100).toInt() }
                    val barcode = try { BarcodeScanning.getClient().process(image).await().firstOrNull()?.rawValue } catch (_: Throwable) { null }
                    // Who or what it is comes first (26 Dec: a woman in a sari was "Plant 82%").
                    val (faces, faceArea, pixels) = personSignals(bmp, image)
                    val names = labels.map { it.first }
                    val animal = WhatIsThis.kindOf(names) == WhatIsThis.Kind.ANIMAL && (labels.firstOrNull { WhatIsThis.kindFor(it.first) == WhatIsThis.Kind.ANIMAL }?.second ?: 0) >= 70
                    val subject = WhatIsThis.mainSubject(WhatIsThis.Signals(faces, faceArea, pixels, animal, barcode != null))
                    val kind = when (subject) {
                        WhatIsThis.Subject.PERSON, WhatIsThis.Subject.PEOPLE -> WhatIsThis.Kind.PERSON
                        WhatIsThis.Subject.ANIMAL -> WhatIsThis.Kind.ANIMAL
                        else -> if (barcode != null) WhatIsThis.Kind.PRODUCT else WhatIsThis.kindOf(names)
                    }
                    // Labels that fit any photo never lead; for a thing, the label of its kind leads.
                    val shown = labels.filter { it.first.lowercase() !in WhatIsThis.GENERIC }.ifEmpty { labels }
                        .sortedByDescending { (if (WhatIsThis.kindFor(it.first) == kind) 1000 else 0) + it.second }
                    IdResult(if (kind == WhatIsThis.Kind.PERSON) emptyList() else shown, barcode, subject, kind)
                } catch (_: Throwable) { null }
            }
            working = false
            if (res == null || (res.labels.isEmpty() && res.barcode == null && res.kind != WhatIsThis.Kind.PERSON))
                error = "Couldn't make out what's in that photo. Try a clearer, closer shot."
            else result = res
        }
    }
    val picker = com.handytools.app.tools.rememberLinePhotos(busy = { working }) { uri -> usePhoto(uri) }
    val camera = com.handytools.app.ui.rememberCamera { usePhoto(it) }

    fun lookUp(q: String, maps: Boolean = false) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(if (maps) "geo:0,0?q=" + Uri.encode(q) else "https://www.google.com/search?q=" + Uri.encode(q)))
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

    PowerToolPage("identify", compactHeader = preview != null) {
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
            if (r.kind == WhatIsThis.Kind.PERSON) {
                Spacer(Modifier.height(16.dp))
                HCard(Modifier.fillMaxWidth().testTag("identify-person")) {
                    Column(Modifier.padding(14.dp)) {
                        Text(com.handytools.app.I18n.t(if (r.subject == WhatIsThis.Subject.PEOPLE) "A photo of people" else "A person"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(6.dp))
                        Text(com.handytools.app.I18n.t("A person. Tenzy never puts a name to a face. To name something else, get in close on just that thing."), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
                    }
                }
            }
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
<<<<<<< ours
                HPrimaryButton("Get the exact name", Modifier.fillMaxWidth().testTag("identify-lens")) { exactName() }
                NoteText(com.handytools.app.I18n.t("Opens Google Lens with this photo. The photo goes to Google when you do."))
                Spacer(Modifier.height(8.dp))
                HSecondaryButton(com.handytools.app.I18n.f("Search the web for \"%@\"", r.labels.first().first), Modifier.fillMaxWidth()) { lookUp(r.labels.first().first) }
||||||| base
                HSecondaryButton("Search the web for \"${r.labels.first().first}\"", Modifier.fillMaxWidth()) { lookUp(r.labels.first().first) }
=======
                // The buttons follow what the card decided the thing is, never the label text alone.
                WhatIsThis.steps(r.labels.first().first, r.kind).forEach { st ->
                    HPrimaryButton(com.handytools.app.I18n.t(st.title), Modifier.fillMaxWidth().testTag("identify-step")) { lookUp(st.query, st.maps) }
                    Spacer(Modifier.height(8.dp))
                }
                HSecondaryButton("Search the web for \"${r.labels.first().first}\"", Modifier.fillMaxWidth()) { lookUp(r.labels.first().first) }
>>>>>>> theirs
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
        NoteText(com.handytools.app.I18n.t("The photo stays on your phone. Looking it up on the web opens your browser."))
    }
}
