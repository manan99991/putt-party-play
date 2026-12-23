package com.handytools.app.tools.scenes

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.tools.cutout.Cutout
import com.handytools.app.tools.power.MediaEngine
import com.handytools.app.ui.ChipRow
import com.handytools.app.ui.ExampleCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkProgress
import com.handytools.app.ui.rememberCamera
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.random.Random

/**
 * Put Me In… (the iPhone's scene tool): pick a photo of someone and a situation — jail, a bull chase, a wanted poster,
 * outer space — and Tenzy cuts the person out on the phone and puts them in the drawn scene, as a cartoon or as
 * themselves, with a caption. Another one, another look; previewed before Share or Save. Nothing uploaded.
 */
@Composable
fun ScenesScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var person by remember { mutableStateOf<Bitmap?>(null) }
    var scene by remember { mutableStateOf<Scenes.Scene?>(null) }
    var cartoon by remember { mutableStateOf(true) }
    var seed by remember { mutableIntStateOf(1) }
    var result by remember { mutableStateOf<Bitmap?>(null) }
    var working by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var fetching by remember { mutableStateOf<Float?>(null) }
    var again by remember { mutableStateOf<Uri?>(null) }

    fun draw() {
        val p = person ?: return; val s = scene ?: return
        working = true
        scope.launch {
            result = withContext(Dispatchers.Default) { runCatching { SceneArt.draw(s, p, cartoon, seed) }.getOrNull() }
            working = false
            if (result == null) note = I18n.t("Couldn't draw that one — try another scene.")
        }
    }

    fun take(u: Uri) {
        working = true; note = null; result = null; person = null; again = null
        scope.launch {
            val img = withContext(Dispatchers.IO) { MediaEngine.loadImage(ctx, u, 1400)?.bitmap }
            if (img == null) { working = false; note = I18n.t("That photo couldn't be opened."); return@launch }
            photo = img
            val cut = Cutout.of(ctx, img) { p -> scope.launch { fetching = p } }
            fetching = null
            person = (cut as? Cutout.Result.Cut)?.bitmap
            working = false
            if ((cut as? Cutout.Result.Cut)?.rough == true) note = I18n.t(Cutout.ROUGH)
            if (person == null) { note = I18n.t(if (cut == Cutout.Result.Nothing) "No one stood out clearly in that photo. Try one where the person stands clear of the background." else Cutout.message(cut)!!)
                again = if (cut == Cutout.Result.Nothing) null else u }
            else if (scene != null) draw()
        }
    }
    val camera = rememberCamera { take(it) }
    val pick = com.handytools.app.tools.rememberLinePhotos(busy = { working }) { it?.let(::take) }

    PowerToolPage("scenes") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            photo?.let { Image(remember(it) { it.asImageBitmap() }, null, contentScale = ContentScale.Crop, modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp))) }
            if (photo == null) HPrimaryButton("Choose a photo", Modifier.weight(1f).testTag("scenes-pick")) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            else HSecondaryButton("Different photo", Modifier.weight(1f)) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            HSecondaryButton("Camera", Modifier.width(110.dp).testTag("tool-camera")) { camera() }
        }
        note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = com.handytools.app.ui.HandyColors.Danger, modifier = Modifier.padding(top = 6.dp).testTag("scenes-note")) }
        again?.let { u -> if (!working) HSecondaryButton("Try again", Modifier.padding(top = 6.dp).testTag("scenes-again")) { take(u) } }
        if (working) WorkProgress(if (fetching != null) "Getting the cut-out ready (once)…" else if (person == null) "Cutting out the person…" else "Drawing your scene…")
        fetching?.let { f -> com.handytools.app.ui.ThinBar(progress = { f }, Modifier.fillMaxWidth().height(6.dp)) }
        val r = result
        if (r != null) {
            Spacer(Modifier.height(10.dp))
            Image(remember(r) { r.asImageBitmap() }, I18n.t("Preview"), contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().aspectRatio(SceneArt.W.toFloat() / SceneArt.H).clip(RoundedCornerShape(16.dp)).border(1.dp, Handy.palette.border, RoundedCornerShape(16.dp)).testTag("scenes-result"))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                HChip("Cartoon", cartoon) { if (!cartoon) { cartoon = true; draw() } }
                HChip("As they are", !cartoon) { if (cartoon) { cartoon = false; draw() } }
                Spacer(Modifier.weight(1f))
                HTextButton(I18n.t("Another one")) { seed = Random.nextInt(1, 1_000_000); draw() }
            }
            Spacer(Modifier.height(6.dp))
            HPrimaryButton("Share", modifier = Modifier.testTag("scenes-share")) {
                scope.launch {
                    val f = withContext(Dispatchers.IO) { File(File(ctx.cacheDir, "scenes").also { it.mkdirs() }, "Tenzy ${scene?.name ?: "Scene"}.png").also { o -> o.outputStream().use { r.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
                    Share.file(ctx, f, "image/png")
                }
            }
            Spacer(Modifier.height(8.dp))
            HSecondaryButton("Save to Photos") {
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { MediaEngine.saveToGallery(ctx, "Tenzy ${scene?.id ?: "scene"} ${System.currentTimeMillis()}.png", "image/png", MediaEngine.Kind.IMAGE, bytes = MediaEngine.png(r)) } != null
                    note = I18n.t(if (ok) "Saved to Photos." else "Couldn't save it. Try Share instead.")
                }
            }
        }
        if (person != null) {
            Scenes.groups.forEach { g ->
                Text(I18n.t(g.title), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
                ChipRow { Scenes.inGroup(g.id).forEach { s -> HChip(s.emoji + " " + I18n.t(s.name), scene?.id == s.id) { if (!working) { scene = s; seed = Random.nextInt(1, 1_000_000); draw() } } } }
            }
            Spacer(Modifier.height(10.dp))
            HSecondaryButton("Surprise me", enabled = !working && person != null) { scene = Scenes.surprise(scene?.id) { Random.nextInt(it) }; seed = Random.nextInt(1, 1_000_000); draw() }
        } else if (photo == null) ExampleCard("Anyone, cut out of their own photo and dropped into a scene — in jail, on a wanted poster, floating in space.") {
            Column {
                Text("🚔 " + I18n.t("In jail") + "  ·  🤠 " + I18n.t("Wanted poster") + "  ·  🚀 " + I18n.t("In space"), fontSize = 14.sp, color = MaterialTheme.colorScheme.onBackground)
                Text(I18n.t("Pick a photo, then a scene — one tap each."), fontSize = 12.sp, color = Handy.palette.textSecondary)
            }
        }
    }
}
