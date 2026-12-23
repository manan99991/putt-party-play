package com.handytools.app.tools.sticker

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import androidx.core.content.FileProvider
import com.handytools.app.I18n.t
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.Share
import com.handytools.app.tools.power.MediaEngine
import com.handytools.app.tools.sticker.StickerLogic.Backdrop
import com.handytools.app.tools.sticker.StickerLogic.Edge
import com.handytools.app.tools.sticker.StickerLogic.EdgeColor
import com.handytools.app.tools.sticker.StickerLogic.Look
import com.handytools.app.tools.sticker.StickerLogic.Motion
import com.handytools.app.tools.sticker.StickerLogic.Style
import com.handytools.app.tools.cutout.Cutout
import com.handytools.app.ui.BigToggle
import com.handytools.app.ui.DoneNotice
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkProgress
import com.handytools.app.ui.rememberCamera
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The sticker work kept outside the page, so cutting out a dozen photos carries on if the person leaves the page or the
 * app, and the stickers are still there when they come back (a quiet notification says when it's done if they left).
 */
object StickerSession {
    var subjects by mutableStateOf<List<Bitmap>>(emptyList())
    var cutting by mutableStateOf(false)
    var cutDone by mutableIntStateOf(0)
    var cutTotal by mutableIntStateOf(0)
    var cutStarted by mutableLongStateOf(0L)
    var error by mutableStateOf<String?>(null)
    var note by mutableStateOf<String?>(null)
    var ideas by mutableStateOf<List<String>>(emptyList())
    var labels by mutableStateOf<List<String>>(emptyList())
    /** Google's cut-out is being fetched (once): rough ones are shown meanwhile and swapped when it's here. */
    var coming by mutableStateOf(false)
    /** The rough ones, to go back to after the better ones came. */
    var before by mutableStateOf<List<Bitmap>?>(null)
    /** What to cut again when it stopped: tapping Try again needs no new choice. */
    var again by mutableStateOf<List<Uri>>(emptyList())
    /** Its page is on the screen. */
    internal var seen = 0
    private var turn = 0
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun cut(ctx: Context, uris: List<Uri>) {
        if (cutting || uris.isEmpty()) return
        val app = ctx.applicationContext; val me = ++turn
        cutting = true; coming = false; before = null; cutDone = 0; cutTotal = uris.size; cutStarted = System.currentTimeMillis(); error = null; note = null; again = emptyList()
        scope.launch {
            val found = arrayOfNulls<Bitmap>(uris.size); val later = ArrayList<Int>()
            var unreadable = 0; var rough = false
            var worst: Cutout.Result? = null
            var first: Bitmap? = null
            for ((i, u) in uris.withIndex()) {
                val photo = SafeBitmap.decode(app, u, 2000)
                if (photo == null) unreadable++
                else {
                    if (first == null) first = photo
                    when (val r = Cutout.first(app, photo)) {
                        null -> later += i
                        is Cutout.Result.Cut -> { found[i] = r.bitmap; if (r.rough) { rough = true; later += i } }
                        else -> if (worst == null || r != Cutout.Result.Nothing) worst = r
                    }
                }
                withContext(Dispatchers.Main) { cutDone += 1 }
            }
            val look = first?.let { StickerCut.look(it) } ?: (emptyList<String>() to 0)
            fun skipped(): String? = (uris.size - found.count { it != null }).takeIf { it > 0 }?.let { "$it " + t("photo(s) skipped — no clear subject found.") }
            withContext(Dispatchers.Main) {
                cutting = false
                labels = look.first; ideas = StickerLogic.ideas(look.first, look.second)
                val now = found.filterNotNull()
                if (now.isNotEmpty()) { subjects = now; if (later.isEmpty()) note = skipped(); if (!rough) tell(app, "Your stickers are ready.") }
                coming = later.isNotEmpty()
                if (now.isEmpty() && later.isEmpty()) {
                    error = t(if (unreadable == uris.size) "That photo couldn't be opened." else Cutout.message(worst ?: Cutout.Result.Nothing) ?: Cutout.NOTHING)
                    if (worst == Cutout.Result.Failed) again = uris
                    tell(app, "Didn't finish. Open it to see why.")
                }
            }
            if (later.isEmpty()) return@launch
            val here = Cutout.wait(app)
            var better = 0
            if (here && me == turn) for (i in later) {
                val photo = SafeBitmap.decode(app, uris[i], 2000) ?: continue
                val r = Cutout.of(app, photo)
                if (r is Cutout.Result.Cut) { if (!r.rough) { found[i] = r.bitmap; better++ } } else if (worst == null || r != Cutout.Result.Nothing) worst = r
            }
            withContext(Dispatchers.Main) {
                if (me != turn) return@withContext          // another photo was picked meanwhile
                coming = false
                val now = found.filterNotNull()
                if (now.isEmpty()) {
                    error = t(Cutout.message(if (here) worst ?: Cutout.Result.Nothing else Cutout.Result.NotDownloaded)!!); if (!here || worst == Cutout.Result.Failed) again = uris
                    tell(app, "Didn't finish. Open it to see why.")
                } else if (better > 0) {
                    before = subjects.takeIf { rough && it.size == now.size }; subjects = now
                    note = skipped()
                    tell(app, if (rough) "The better cut-out is here." else "Your stickers are ready.")
                } else note = listOfNotNull(skipped(), if (rough) t(Cutout.ROUGH) else null).joinToString(" ").ifEmpty { null }
            }
        }
    }

    /** Away from Tenzy: a notification that opens this page. On another page of it: the line at the bottom. */
    private fun tell(app: Context, text: String) {
        DoneNotice.finished(app, "sticker", "Sticker Maker", text)
        if (!DoneNotice.away() && seen == 0) { com.handytools.app.tools.KeptPages.readyAt = System.currentTimeMillis(); com.handytools.app.tools.KeptPages.ready = "sticker" }
    }

    fun reset() { if (!cutting) { turn++; coming = false; before = null; subjects = emptyList(); error = null; note = null; again = emptyList(); ideas = emptyList() } }
}

/** A see-through checkerboard, so the sticker's clear background reads as clear. */
@Composable
private fun Checker(modifier: Modifier) {
    val light = Color(0xFFF1F1F4); val dark = Color(0xFFDCDCE2)
    Canvas(modifier) {
        val cell = 12.dp.toPx()
        drawRect(light)
        var y = 0f; var row = 0
        while (y < size.height) {
            var x = if (row % 2 == 0) 0f else cell
            while (x < size.width) { drawRect(dark, topLeft = androidx.compose.ui.geometry.Offset(x, y), size = androidx.compose.ui.geometry.Size(cell, cell)); x += cell * 2 }
            y += cell; row++
        }
    }
}

/** Frames played in a loop at the sticker speed (1/16 s each). */
@Composable
private fun Playing(frames: List<Bitmap>, modifier: Modifier, label: String) {
    var i by remember(frames) { mutableIntStateOf(0) }
    LaunchedEffect(frames) { while (frames.isNotEmpty()) { delay(62); i = (i + 1) % frames.size } }
    frames.getOrNull(i)?.let { Image(it.asImageBitmap(), label, modifier, contentScale = ContentScale.Fit) }
}

private fun cacheFile(ctx: Context, name: String, bytes: ByteArray): File =
    File(File(ctx.cacheDir, "stickers").apply { mkdirs() }, name).also { it.writeBytes(bytes) }

private fun copyToClipboard(ctx: Context, f: File): Boolean = runCatching {
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
    val cm = ctx.getSystemService(ClipboardManager::class.java)
    cm.setPrimaryClip(ClipData.newUri(ctx.contentResolver, "Sticker", uri))
}.isSuccess

/**
 * Sticker Maker (the iPhone's StickerMakerView, ported 14 Dec): pick one photo or a dozen; Tenzy cuts out each subject
 * and shows ten designed sticker styles live on YOUR photo, still or animated (nine moves). Fine-tune the look, edge,
 * colour, glow, shadow, what's behind it, words and sparkles. Add the pack to WhatsApp's sticker drawer, copy one into
 * any chat, save them to the gallery, or print a sticker sheet. On the phone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StickerMakerScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = StickerSession
    var current by remember { mutableIntStateOf(0) }
    var style by remember { mutableStateOf(StickerLogic.presets[0].style) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    val thumbs = remember { mutableStateMapOf<String, Bitmap>() }
    var animated by remember { mutableStateOf(false) }
    var motion by remember { mutableStateOf(Motion.BOUNCE) }
    var moving by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    val motionThumbs = remember { mutableStateMapOf<String, List<Bitmap>>() }
    var fineTune by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var workLabel by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var sheet by remember { mutableStateOf<Pair<File, Bitmap>?>(null) }
    var waResult by remember { mutableStateOf<String?>(null) }

    fun resetActions() { saved = false; copied = false; message = null; waResult = null }
    val picker = com.handytools.app.tools.rememberManyPhotos(12) { uris: List<Uri> ->
        if (uris.isNotEmpty()) { current = 0; preview = null; resetActions(); s.cut(ctx, uris.take(12)) }
    }
    val camera = rememberCamera { u -> current = 0; preview = null; resetActions(); s.cut(ctx, listOf(u)) }
    fun pick() = picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    val wa = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        waResult = if (r.resultCode == android.app.Activity.RESULT_OK) t("Added to WhatsApp. Find them under the sticker button in any chat.")
        else r.data?.getStringExtra("validation_error")?.let { t("WhatsApp didn't take the pack. Try again, or use Share.") }
    }

    val subjects = s.subjects
    androidx.compose.runtime.DisposableEffect(Unit) {
        s.seen++; if (com.handytools.app.tools.KeptPages.ready == "sticker") com.handytools.app.tools.KeptPages.ready = null
        onDispose { s.seen-- }
    }
    if (current >= subjects.size) current = 0

    LaunchedEffect(s.before) { if (s.before != null) resetActions() }          // "Saved" was about the rough one
    // The big preview (after a short pause while fine-tuning), and the ten styles drawn on this photo.
    LaunchedEffect(subjects, current, style) {
        val subj = subjects.getOrNull(current) ?: return@LaunchedEffect
        delay(120)
        preview = withContext(Dispatchers.Default) { StickerStudio.render(subj, style, 700) }
    }
    LaunchedEffect(subjects, current, style.caption) {
        val subj = subjects.getOrNull(current) ?: return@LaunchedEffect
        thumbs.clear()
        for (p in StickerLogic.presets) {
            val made = withContext(Dispatchers.Default) { StickerStudio.render(subj, p.style.copy(caption = style.caption), 180) }
            if (made != null) thumbs[p.id] = made
        }
    }
    LaunchedEffect(preview, motion, animated) {
        val still = preview ?: return@LaunchedEffect
        if (!animated) return@LaunchedEffect
        moving = withContext(Dispatchers.Default) { StickerMotion.frames(still, motion) }
    }
    LaunchedEffect(preview, animated) {
        val still = preview ?: return@LaunchedEffect
        if (!animated) return@LaunchedEffect
        motionThumbs.clear()
        val small = withContext(Dispatchers.Default) { Bitmap.createScaledBitmap(still, maxOf(1, still.width * 220 / maxOf(still.width, still.height)), maxOf(1, still.height * 220 / maxOf(still.width, still.height)), true) }
        for (m in Motion.values()) motionThumbs[m.id] = withContext(Dispatchers.Default) { StickerMotion.frames(small, m, 140, 16) }
    }

    /** Every sticker in the pack at full size (1024) in the chosen style. */
    suspend fun pack(): List<Bitmap> = withContext(Dispatchers.Default) { subjects.mapNotNull { StickerStudio.render(it, style, 1024) } }

    fun work(label: String, block: suspend () -> Unit) {
        if (working) return
        working = true; workLabel = label; message = null
        scope.launch { try { block() } finally { working = false } }
    }

    fun addToWhatsApp(pkg: String) = work("Making your WhatsApp pack…") {
        val chosen = StickerLogic.presets.indexOfFirst { StickerLogic.matches(it, style) }
        val plan = StickerLogic.packPlan(subjects.size, chosen)
        val made = withContext(Dispatchers.Default) {
            plan.mapNotNull { (i, preset) ->
                val st = if (preset < 0) style else StickerLogic.presets[preset].style.copy(caption = style.caption)
                StickerStudio.render(subjects[i], st, 512)
            }
        }
        val emo = List(made.size) { StickerLogic.emojis(style.caption, s.labels) }
        val name = t("Tenzy stickers") + " " + java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date())
        // Animated: every sticker moves the way the preview does, in a pack of animated stickers (as on the iPhone).
        val id = if (animated) withContext(Dispatchers.Default) {
            WhatsAppPacks.writeAnimated(ctx, name, made.map { StickerMotion.frames(it, motion, 512) }, emo)
        } else withContext(Dispatchers.IO) { WhatsAppPacks.write(ctx, name, made, emo) }
        if (id == null) { message = t("Couldn't make the sticker pack. Try again, or use Share."); return@work }
        if (plan.size > subjects.size) message = t("WhatsApp needs at least 3 stickers in a pack, so this sticker is in two more styles too.")
        runCatching { wa.launch(WhatsAppPacks.addIntent(ctx, id, name, pkg)) }.onFailure { message = t("WhatsApp didn't open. Use Share to send the sticker instead.") }
    }

    PowerToolPage("sticker", compactHeader = subjects.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (subjects.isEmpty()) {
                HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("✂️", fontSize = 52.sp)
                        Text(t("Pick one photo or a few — people, pets, food, anything. Tenzy cuts them out and shows you ten sticker styles to choose from."),
                            style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
                        if (s.coming) com.handytools.app.tools.cutout.CutoutComingCard(rough = false)
                        if (s.cutting) WorkProgress("Cutting out your stickers…", s.cutDone, s.cutTotal, s.cutStarted)
                        else {
                            HPrimaryButton("Choose photos", Modifier.fillMaxWidth().testTag("sticker-pick")) { pick() }
                            HSecondaryButton("Take a photo", Modifier.fillMaxWidth().testTag("tool-camera")) { camera() }
                        }
                        s.note?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
                        s.error?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("sticker-error")) }
                        if (s.again.isNotEmpty() && !s.cutting) HSecondaryButton("Try again", Modifier.fillMaxWidth().testTag("sticker-again")) { s.cut(ctx, s.again) }
                    }
                }
                return@Column
            }

            // The sticker, big, on a see-through checkerboard.
            Box(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                Checker(Modifier.fillMaxSize())
                when {
                    animated && moving.isNotEmpty() -> Playing(moving, Modifier.fillMaxSize().padding(8.dp).testTag("sticker-preview"), t("Animated sticker") + ": " + t(motion.title))
                    !animated && preview != null -> Image(preview!!.asImageBitmap(), t("Your sticker"), Modifier.fillMaxSize().padding(12.dp).testTag("sticker-preview"), contentScale = ContentScale.Fit)
                    else -> CircularProgressIndicator(color = HandyColors.Accent)
                }
            }

            if (s.coming) com.handytools.app.tools.cutout.CutoutComingCard(rough = true)
            s.before?.let { was -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("The better cut-out is here."), Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground)
                com.handytools.app.ui.HTextButton("Use the first one", Modifier.testTag("sticker-first")) { s.subjects = was; s.before = null }
            } }
            com.handytools.app.ui.ChipFlow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HChip("Still", !animated) { animated = false; resetActions() }
                HChip("Animated", animated) { animated = true; resetActions() }
            }

            if (animated) {
                Text(t("Move"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
                Motion.values().toList().chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { m ->
                            val on = m == motion
                            Column(Modifier.weight(1f).clickable { motion = m; resetActions() }.testTag("motion-${m.id}")
                                .semantics { contentDescription = t(m.title) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(12.dp))
                                    .border(if (on) 3.dp else 1.dp, if (on) HandyColors.Accent else Handy.palette.border, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                                    Checker(Modifier.fillMaxSize())
                                    val f = motionThumbs[m.id]
                                    if (f != null) Playing(f, Modifier.fillMaxSize().padding(4.dp), t(m.title)) else CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                }
                                Text(t(m.title), fontSize = 12.sp, maxLines = 1, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                                    color = if (on) HandyColors.Accent else MaterialTheme.colorScheme.onBackground)
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }

            if (subjects.size > 1) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    subjects.forEachIndexed { i, b ->
                        Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (current == i) HandyColors.Accent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface)
                            .border(2.dp, if (current == i) HandyColors.Accent else Color.Transparent, RoundedCornerShape(10.dp))
                            .clickable { current = i; resetActions() }.semantics { contentDescription = t("Sticker") + " ${i + 1}" }.padding(4.dp)) {
                            Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        }
                    }
                }
                Text(t("Your style applies to the whole pack."), fontSize = 12.sp, color = Handy.palette.textSecondary)
            }

            Text(t("Style"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
            StickerLogic.presets.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { p ->
                        val on = StickerLogic.matches(p, style)
                        Column(Modifier.weight(1f).clickable { style = p.style.copy(caption = style.caption); resetActions() }.testTag("sticker-style-${p.id}"),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(12.dp))
                                .border(if (on) 3.dp else 1.dp, if (on) HandyColors.Accent else Handy.palette.border, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                                Checker(Modifier.fillMaxSize())
                                val th = thumbs[p.id]
                                if (th != null) Image(th.asImageBitmap(), null, Modifier.fillMaxSize().padding(6.dp), contentScale = ContentScale.Fit)
                                else CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            }
                            Text(t(p.name), fontSize = 12.sp, maxLines = 1, color = if (on) HandyColors.Accent else MaterialTheme.colorScheme.onBackground)
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            OutlinedTextField(style.caption, { style = style.copy(caption = StickerLogic.caption(it)); resetActions() }, Modifier.fillMaxWidth().testTag("sticker-words"),
                label = { Text(t("Words on it (optional)")) }, placeholder = { Text(t("e.g. LOL, Yay, Miss you")) }, singleLine = true)
            if (s.ideas.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                s.ideas.forEach { w ->
                    val said = t(w)
                    HChip(said, style.caption == said) { style = style.copy(caption = if (style.caption == said) "" else said); resetActions() }
                }
            }

            TextButton({ fineTune = !fineTune }, Modifier.testTag("sticker-finetune")) {
                Text((if (fineTune) "▾ " else "▸ ") + t("Fine-tune"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
            }
            if (fineTune) FineTune(style) { style = it; resetActions() }

            // What to do with it.
            val waPkg = remember { WhatsAppPacks.app(ctx) }
            if (working) WorkProgress(workLabel)
            if (!animated) {
                if (waPkg != null) HPrimaryButton(if (subjects.size > 1) t("Add all to WhatsApp") + " (${subjects.size})" else t("Add to WhatsApp"),
                    Modifier.fillMaxWidth().testTag("sticker-whatsapp"), enabled = !working && preview != null) { addToWhatsApp(waPkg) }
                else HPrimaryButton("Share sticker", Modifier.fillMaxWidth().testTag("sticker-share"), enabled = !working && preview != null) {
                    preview?.let { Share.file(ctx, cacheFile(ctx, "Sticker.png", StickerStudio.png(it)), "image/png") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HSecondaryButton(if (copied) "Copied" else "Copy sticker", Modifier.weight(1f), enabled = preview != null) {
                        val p = preview ?: return@HSecondaryButton
                        copied = copyToClipboard(ctx, cacheFile(ctx, "Sticker.png", StickerStudio.png(p)))
                        if (copied) message = t("Copied — paste it into any chat")
                    }
                    HSecondaryButton(if (saved) "Saved" else if (subjects.size > 1) t("Save all") + " (${subjects.size})" else "Save to gallery", Modifier.weight(1f), enabled = !working && !saved) {
                        work("Finishing your stickers…") {
                            val made = pack()
                            val ok = withContext(Dispatchers.IO) {
                                made.mapIndexed { i, b -> MediaEngine.saveToGallery(ctx, "Tenzy sticker ${System.currentTimeMillis()}-$i.png", "image/png", MediaEngine.Kind.IMAGE, StickerStudio.png(b)) != null }.all { it }
                            }
                            if (ok) { saved = true; message = t("Saved to your gallery, in Pictures › Tenzy.") } else message = t("Couldn't save to the gallery. Use Share instead.")
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (waPkg != null) HSecondaryButton("Share", Modifier.weight(1f), enabled = preview != null) {
                        preview?.let { Share.file(ctx, cacheFile(ctx, "Sticker.png", StickerStudio.png(it)), "image/png") }
                    }
                    HSecondaryButton("Sticker sheet to print", Modifier.weight(1f), enabled = !working) {
                        work("Making your sticker sheet…") {
                            val made = pack()
                            val pdf = withContext(Dispatchers.Default) { StickerStudio.sheetPdf(made) }
                            val look = withContext(Dispatchers.Default) { sheetPreview(made) }
                            if (pdf == null || look == null) message = t("Couldn't make the sticker sheet.")
                            else sheet = cacheFile(ctx, "Tenzy sticker sheet.pdf", pdf) to look
                        }
                    }
                }
                Steps("Keep them in your sticker drawer", listOf(
                    if (waPkg != null) "Tap Add to WhatsApp, then Add in WhatsApp's box." else "Install WhatsApp to keep them in its sticker drawer, or tap Share.",
                    "In any WhatsApp chat, tap the sticker button next to the emoji key.",
                    "Other apps: tap Copy, then paste in the chat — or tap Share."))
            } else {
                HPrimaryButton("Share animated sticker", Modifier.fillMaxWidth().testTag("sticker-share-animated"), enabled = !working && moving.isNotEmpty()) {
                    work("Making your animated sticker…") {
                        val gif = withContext(Dispatchers.Default) { StickerMotion.gif(moving) }
                        if (gif == null) message = t("Couldn't make the animated sticker. Try another move.")
                        else Share.file(ctx, cacheFile(ctx, "Sticker.gif", gif), "image/gif")
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HSecondaryButton(if (copied) "Copied" else "Copy", Modifier.weight(1f), enabled = !working && moving.isNotEmpty()) {
                        work("Making your animated sticker…") {
                            val gif = withContext(Dispatchers.Default) { StickerMotion.gif(moving) }
                            copied = gif != null && copyToClipboard(ctx, cacheFile(ctx, "Sticker.gif", gif))
                            message = if (copied) t("Copied — paste it into any chat") else t("Couldn't make the animated sticker. Try another move.")
                        }
                    }
                    HSecondaryButton(if (saved) "Saved" else if (subjects.size > 1) t("Save all") + " (${subjects.size})" else "Save to gallery", Modifier.weight(1f), enabled = !working && !saved && moving.isNotEmpty()) {
                        val m = motion
                        work("Making your animated stickers…") {
                            val made = pack()
                            val ok = withContext(Dispatchers.Default) {
                                made.mapIndexed { i, b ->
                                    val g = StickerMotion.gif(StickerMotion.frames(b, m)) ?: return@mapIndexed false
                                    MediaEngine.saveToGallery(ctx, "Tenzy sticker ${System.currentTimeMillis()}-$i.gif", "image/gif", MediaEngine.Kind.IMAGE, g) != null
                                }.all { it }
                            }
                            if (ok) { saved = true; message = t("Saved to your gallery, in Pictures › Tenzy.") } else message = t("Couldn't save to the gallery. Use Share instead.")
                        }
                    }
                }
                Steps("Where it plays", listOf(
                    "Tap Share and pick WhatsApp, Messages or any chat — it sends as a moving GIF.",
                    "Or tap Copy, then paste it in the chat.",
                    "Saved to the gallery, it plays there too, ready to send any time."))
            }
            waResult?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
            message?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
            s.note?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
            TextButton({ s.reset(); preview = null; resetActions(); pick() }, Modifier.fillMaxWidth().testTag("sticker-more")) {
                Text(t("Make more"), color = HandyColors.Accent)
            }
        }
    }

    // The sheet, seen before it's shared (preview before share, always).
    sheet?.let { (file, look) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { sheet = null },
            title = { Text(t("Your sticker sheet")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Image(look.asImageBitmap(), t("Sticker sheet"), Modifier.fillMaxWidth().height(320.dp).border(1.dp, Handy.palette.border), contentScale = ContentScale.Fit)
                    Text(t("Print at 100% on A4 sticker paper, then cut around the white edge."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
            },
            confirmButton = { TextButton({ Share.file(ctx, file, "application/pdf"); sheet = null }) { Text(t("Share or print")) } },
            dismissButton = { TextButton({ sheet = null }) { Text(t("Close")) } },
        )
    }
}

/** Page one of the sticker sheet as a picture, for the look before sharing. */
private fun sheetPreview(stickers: List<Bitmap>): Bitmap? {
    if (stickers.isEmpty()) return null
    val k = 1.2f
    val out = Bitmap.createBitmap((595 * k).toInt(), (842 * k).toInt(), Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(out)
    c.drawColor(android.graphics.Color.WHITE)
    val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
    for (cell in StickerLogic.sheet(stickers.size).filter { it.page == 0 }) {
        val st = stickers[cell.sticker]
        val f = minOf(cell.size / maxOf(1, st.width), cell.size / maxOf(1, st.height))
        val w = st.width * f; val h = st.height * f
        val cx = cell.x + cell.size / 2; val cy = cell.y + cell.size / 2
        c.drawBitmap(st, null, android.graphics.RectF((cx - w / 2) * k, (cy - h / 2) * k, (cx + w / 2) * k, (cy + h / 2) * k), paint)
    }
    return out
}

@Composable
private fun Steps(title: String, lines: List<String>) {
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t(title), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            lines.forEachIndexed { i, l ->
                Row(verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(22.dp).clip(CircleShape).background(HandyColors.Accent), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = HandyColors.OnAccent)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(t(l), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FineTune(style: Style, set: (Style) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Group("Look") { Look.values().forEach { v -> HChip(v.title, style.look == v) { set(style.copy(look = v)) } } }
        Group("Edge") { Edge.values().forEach { v -> HChip(v.title, style.edge == v) { set(style.copy(edge = v)) } } }
        Swatches("Edge colour", style.edgeColor, true) { set(style.copy(edgeColor = it)) }
        Group("Behind it") { Backdrop.values().forEach { v -> HChip(v.title, style.backdrop == v) { set(style.copy(backdrop = v)) } } }
        if (style.backdrop != Backdrop.NONE) Swatches("Backdrop colour", style.backdropColor, false) { set(style.copy(backdropColor = it)) }
        BigToggle(t("Comic outline"), style.outline) { set(style.copy(outline = it)) }
        BigToggle(t("Neon glow"), style.glow) { set(style.copy(glow = it)) }
        BigToggle(t("Drop shadow"), style.shadow) { set(style.copy(shadow = it)) }
        BigToggle(t("Sparkles"), style.sparkles) { set(style.copy(sparkles = it)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Group(title: String, chips: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(t(title), fontSize = 12.sp, color = Handy.palette.textSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { chips() }
    }
}

@Composable
private fun Swatches(title: String, selected: EdgeColor, rainbow: Boolean, set: (EdgeColor) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(t(title), fontSize = 12.sp, color = Handy.palette.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EdgeColor.values().filter { rainbow || it != EdgeColor.RAINBOW }.forEach { c ->
                val on = selected == c
                val fill = if (c == EdgeColor.RAINBOW) Brush.sweepGradient(listOf(Color(0xFFFF5C9E), Color(0xFFFFD61A), Color(0xFF33DB9E), Color(0xFF339EFF), Color(0xFFBF80FF), Color(0xFFFF5C9E)))
                else Brush.linearGradient(listOf(Color(c.argb), Color(c.argb)))
                Box(Modifier.size(width = 40.dp, height = 44.dp).clickable { set(c) }.semantics { contentDescription = t(c.title) }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(30.dp).clip(CircleShape).background(fill).border(if (on) 3.dp else 1.dp, if (on) HandyColors.Accent else Handy.palette.border, CircleShape))
                }
            }
        }
    }
}
