package com.handytools.app.tools.shots

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Cleaner › Similar shots and Blurry (the iPhone's 24 Dec page). Not Duplicates: these are different photos. Nothing is ticked, each is
 *  shown large, the one Tenzy would keep is only marked, and what goes is moved to the phone's trash, where it stays 30 days. */
@Composable
fun SimilarShotsScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var blurryTab by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<ShotFinder.Found?>(null) }
    var at by remember { mutableStateOf(0) }
    var ticked by remember { mutableStateOf(setOf<String>()) }
    var progress by remember { mutableStateOf(0f) }
    var stopped by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(Unit) { if (found == null) found = withContext(Dispatchers.Default) { ShotFinder.run(ctx, { stopped }) { p -> progress = maxOf(progress, p) } } }
    val f = found
    val sets = f?.sets.orEmpty()
    val items = if (!blurryTab) sets.flatMap { it.items } else f?.blurry.orEmpty()
    val chosen = items.filter { it.id in ticked }.distinctBy { it.id }
    fun gone(ids: Set<String>) {
        val now = found ?: return
        found = now.copy(blurry = now.blurry.filter { it.id !in ids }, sets = now.sets.mapNotNull { s -> s.items.filter { it.id !in ids }.takeIf { it.size > 1 }?.let { s.copy(items = it) } })
        at = at.coerceAtMost(maxOf(0, (found?.sets?.size ?: 1) - 1)); ticked = emptySet(); note = null
        com.handytools.app.tools.bin.DeletedNotice.show(ctx, I18n.t(com.handytools.app.tools.bin.DeletedNotice.PHOTOS))
    }
    val trash = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) gone(pending) else note = I18n.t("Nothing was deleted.")
        pending = emptySet()
    }
    fun delete() {
        val uris = chosen.map { it.uri }
        val sender = com.handytools.app.tools.power.CleanupEngine.trashRequest(ctx, uris, true)
        if (sender != null) { pending = chosen.map { it.id }.toSet(); trash.launch(IntentSenderRequest.Builder(sender).build()) }
        else scope.launch {
            val moved = withContext(Dispatchers.IO) { com.handytools.app.tools.power.CleanupEngine.legacyTrash(ctx, chosen.map { com.handytools.app.tools.power.CleanItem(it.uri, it.id, it.bytes, false) }) }
            val went = moved.mapNotNull { it.uri }.toSet()
            if (moved.isEmpty()) note = I18n.t("Nothing was deleted.") else gone(chosen.filter { it.uri in went }.map { it.id }.toSet())
        }
    }

    androidx.activity.compose.BackHandler { onClose() }
    com.handytools.app.ui.PowerToolPage("cleanup", compactHeader = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(I18n.t("Similar & blurry"), fontSize = 18.sp, color = MaterialTheme.colorScheme.onBackground)
                Text(I18n.t("You look, you choose. Nothing is ticked for you."), fontSize = 12.sp, color = Handy.palette.textSecondary)
            }
            Text("✕", fontSize = 20.sp, color = Handy.palette.textSecondary, modifier = Modifier.clickable(onClickLabel = I18n.t("Close")) { onClose() }.padding(10.dp).testTag("shots-close"))
        }
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HChip(I18n.t("Similar shots") + if (f == null) "" else " ${sets.size}", !blurryTab, modifier = Modifier.weight(1f).testTag("shots-similar")) { blurryTab = false; at = 0 }
            HChip(I18n.t("Blurry") + if (f == null) "" else " ${f.blurry.size}", blurryTab, modifier = Modifier.weight(1f).testTag("shots-blurry")) { blurryTab = true }
        }
        Spacer(Modifier.size(10.dp))
        if (f == null) {
            com.handytools.app.ui.WorkProgress("Looking at your photos, one by one…", (progress * 100).toInt(), 100, remember { System.currentTimeMillis() })
            HSecondaryButton("Stop", modifier = Modifier.fillMaxWidth().testTag("shots-stop")) { stopped = true }
        } else if (!blurryTab) {
            if (sets.isEmpty()) Text("✓ " + I18n.t("No similar shots found."), fontSize = 15.sp, color = Color(0xFF34B37E))
            else {
                val i = at.coerceIn(0, sets.size - 1); val s = sets[i]
                Text("${I18n.t("Set")} ${i + 1} ${I18n.t("of")} ${sets.size}", fontSize = 15.sp, color = MaterialTheme.colorScheme.onBackground)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    HSecondaryButton("Back", enabled = i > 0, modifier = Modifier.weight(1f)) { at = i - 1 }
                    HSecondaryButton("Next", enabled = i < sets.size - 1, modifier = Modifier.weight(1f).testTag("shots-next")) { at = i + 1 }
                }
                Text(I18n.t("Different photos of the same thing. Tap the ones you don't want."), fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(vertical = 6.dp))
                Pairs(s.items, s.best, s.why, ticked) { ticked = it }
            }
        } else {
            if (items.isEmpty()) Text("✓ " + I18n.t("No blurry photos found."), fontSize = 15.sp, color = Color(0xFF34B37E))
            else {
                Text(I18n.t("Nothing in these is sharp. Tap the ones you don't want."), fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(vertical = 6.dp))
                Pairs(items, null, "", ticked) { ticked = it }
            }
        }
        if (f != null) Column(Modifier.padding(top = 10.dp)) {
            Text(I18n.f(if (stopped) "Stopped. %d photos were looked at." else "%d photos were looked at.", f.looked), fontSize = 11.sp, color = Handy.palette.textSecondary, modifier = Modifier.testTag("shots-looked"))
            if (f.papers > 0) Text(I18n.t("Papers, cards and tickets are left out."), fontSize = 11.sp, color = Handy.palette.textSecondary)
            Text(I18n.t("Exact copies are under Duplicates."), fontSize = 11.sp, color = Handy.palette.textSecondary)
        }
        note?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp)) }
        if (chosen.isNotEmpty()) {
            Spacer(Modifier.size(12.dp))
            HPrimaryButton("${I18n.t("Delete")} ${chosen.size} · ${I18n.t("about")} ${com.handytools.app.tools.power.CleanupEngine.human(chosen.sumOf { it.bytes })}", modifier = Modifier.fillMaxWidth().testTag("shots-delete")) { delete() }
            Text(I18n.t(com.handytools.app.tools.bin.DeletedNotice.PHOTOS), fontSize = 11.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** Two across, whole pictures, not cut to squares. Tap to tick; swipe across to tick several. */
@Composable
private fun Pairs(list: List<ShotFinder.Item>, best: String?, why: String, ticked: Set<String>, onTicked: (Set<String>) -> Unit) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val rows = list.chunked(2)
    fun at(o: Offset): ShotFinder.Item? {
        if (size.width == 0 || rows.isEmpty()) return null
        val c = (o.x / (size.width / 2f)).toInt().coerceIn(0, 1); val r = (o.y / (size.height / rows.size.toFloat())).toInt().coerceIn(0, rows.size - 1)
        return rows[r].getOrNull(c)
    }
    var now by remember { mutableStateOf(ticked) }; now = ticked
    Column(Modifier.fillMaxWidth().onSizeChanged { size = it }.pointerInput(list) {
        detectHorizontalDragGestures(onDragStart = { o -> at(o)?.let { onTicked(now + it.id) } }) { ch, _ -> at(ch.position)?.let { if (it.id !in now) onTicked(now + it.id) } }
    }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { i -> Box(Modifier.weight(1f)) { BigShot(i, i.id in ticked, if (i.id == best) I18n.t("Best") + ": " + I18n.t(why) else null) { onTicked(if (i.id in ticked) ticked - i.id else ticked + i.id) } } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BigShot(item: ShotFinder.Item, ticked: Boolean, mark: String?, tap: () -> Unit) {
    val ctx = LocalContext.current
    val pic by produceState<Bitmap?>(null, item.uri) { value = withContext(Dispatchers.IO) { com.handytools.app.SafeBitmap.decode(ctx, item.uri, 900) } }
    Column(Modifier.clickable(onClickLabel = I18n.t(if (ticked) "Ticked to delete" else "Delete")) { tap() }.testTag("shots-photo")) {
        Box {
            val shape = RoundedCornerShape(12.dp)
            val ratio = if (item.w > 0 && item.h > 0) item.w.toFloat() / item.h else (pic?.let { it.width.toFloat() / it.height } ?: 0.75f)
            Box(Modifier.fillMaxWidth().aspectRatio(ratio.coerceIn(0.3f, 3f)).clip(shape).border(if (ticked) 4.dp else 0.dp, if (ticked) MaterialTheme.colorScheme.error else Color.Transparent, shape)) {
                pic?.let { Image(remember(it) { it.asImageBitmap() }, null, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit) }
            }
            Text(if (ticked) "🗑" else "○", Modifier.align(Alignment.TopEnd).padding(6.dp), fontSize = 20.sp, color = if (ticked) MaterialTheme.colorScheme.error else Color.White)
        }
        mark?.let { Text("★ $it", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, maxLines = 1, modifier = Modifier.padding(top = 4.dp)) }
    }
}
