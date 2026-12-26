package com.handytools.app.tools.meme

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n.t
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.Share
import com.handytools.app.tools.power.CodesEngine
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Meme Maker (the iPhone's MemeMakerView, ported 12 Dec): pick a photo; Tenzy writes three funny captions for what's in
 * it (or type your own) and shows the photo in six meme looks at once, so you pick the funniest, then save or share.
 */
@Composable
fun MemeScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var top by remember { mutableStateOf("") }
    var bottom by remember { mutableStateOf("") }
    var ideas by remember { mutableStateOf<List<MemeWriter.Lines>>(emptyList()) }
    var writing by remember { mutableStateOf(false) }
    val previews = remember { mutableStateMapOf<String, Bitmap>() }
    var chosen by remember { mutableStateOf("classic") }
    var note by remember { mutableStateOf<String?>(null) }

    fun write() {
        if (writing) return
        writing = true
        val p = photo
        scope.launch {
            val got = MemeWriter.suggest(p)
            writing = false; ideas = got
            got.firstOrNull()?.let { top = it.top; bottom = it.bottom }
        }
    }
    fun onPicked(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            val b = withContext(Dispatchers.IO) { SafeBitmap.decode(ctx, uri, 1400) }
            if (b == null) { note = t("Couldn't open that photo — try another."); return@launch }
            note = null; photo = b; ideas = emptyList()
            if (top.isEmpty() && bottom.isEmpty()) { top = "WHEN SOMEONE SAYS"; bottom = "“QUICK QUESTION”" }
            write()   // jokes written straight away, so the first look is already funny
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { onPicked(it) }

    // All six looks again with the current words, after a short pause while typing.
    LaunchedEffect(photo, top, bottom) {
        val p = photo ?: return@LaunchedEffect
        delay(250)
        val made = withContext(Dispatchers.Default) { MemeLayouts.looks.associate { it.id to MemeLayouts.render(p, top, bottom, it.id, 1080) } }
        previews.clear(); previews.putAll(made)
    }

    PowerToolPage("meme") {
        val p = photo
        if (p == null) {
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("😂", fontSize = 52.sp)
                    Text(t("Pick a photo. Tenzy writes the jokes and shows it as six kinds of meme."), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
                    HPrimaryButton("Choose a photo", Modifier.fillMaxWidth().testTag("meme-pick")) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    com.handytools.app.tools.power.SuggestedPhotos(com.handytools.app.tools.power.PhotoKinds.Kind.PHOTO) { onPicked(it) }
                    note?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            }
            return@PowerToolPage
        }
        previews[chosen]?.let { big ->
            Image(big.asImageBitmap(), t("Your meme"), Modifier.fillMaxWidth().heightIn(max = 380.dp).clip(RoundedCornerShape(14.dp)).testTag("meme-preview"), contentScale = ContentScale.Fit)
        }
        // The six looks, three across, each already with these words.
        MemeLayouts.looks.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { l ->
                    Column(Modifier.weight(1f).clickable { chosen = l.id }.testTag("meme-look-${l.id}"), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surface)
                            .border(if (chosen == l.id) 2.dp else 1.dp, if (chosen == l.id) MaterialTheme.colorScheme.primary else Handy.palette.border, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center) {
                            previews[l.id]?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit) }
                        }
                        Text(t(l.name), fontSize = 11.sp, maxLines = 1, color = if (chosen == l.id) MaterialTheme.colorScheme.primary else Handy.palette.textSecondary)
                    }
                }
            }
        }
        HSecondaryButton(if (ideas.isEmpty()) "Write funny lines for me" else "New ideas", Modifier.fillMaxWidth().testTag("meme-ideas"), enabled = !writing) { write() }
        if (writing) NoteText(t("Thinking of something funny…"))
        ideas.forEach { idea ->
            val on = idea.top == top && idea.bottom == bottom
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface)
                .clickable { top = idea.top; bottom = idea.bottom }.padding(12.dp)) {
                Text(idea.top, fontWeight = FontWeight.Black, style = MaterialTheme.typography.bodySmall)
                Text(idea.bottom, fontWeight = FontWeight.Black, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
        OutlinedTextField(top, { top = it }, Modifier.fillMaxWidth().testTag("meme-top"), label = { Text(t("Top line")) }, singleLine = true)
        OutlinedTextField(bottom, { bottom = it }, Modifier.fillMaxWidth().testTag("meme-bottom"), label = { Text(t("Bottom line")) }, singleLine = true)
        previews[chosen]?.let { big ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HPrimaryButton("Save to Photos", Modifier.weight(1f).testTag("meme-save")) {
                    val ok = CodesEngine.saveJpegToGallery(ctx, big, "Tenzy meme ${System.currentTimeMillis()}.jpg")
                    android.widget.Toast.makeText(ctx, t(if (ok) "Saved to Photos" else "Couldn't save to your photos — try Share instead."), android.widget.Toast.LENGTH_SHORT).show()
                }
                HSecondaryButton("Share", Modifier.weight(1f).testTag("meme-share")) {
                    val f = File(ctx.cacheDir, "Tenzy meme.jpg")
                    runCatching { f.outputStream().use { big.compress(Bitmap.CompressFormat.JPEG, 92, it) } }.onSuccess { Share.file(ctx, f, "image/jpeg") }
                }
            }
        }
        TextButton({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth()) { Text(t("Choose a different photo")) }
        Spacer(Modifier.height(8.dp))
    }
}
