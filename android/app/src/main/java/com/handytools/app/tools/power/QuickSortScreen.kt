package com.handytools.app.tools.power

import android.app.Activity
import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.ui.EmptyState
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HandyHaptics
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/** Where Quick Sort pulls its run from. id = a stable key; the title/line explain it on one line. */
internal enum class QsSource(val id: String, val title: String, val line: String) {
    RECENT("recent", "Quick 20", "Your 20 newest photos"),
    MONTH("month", "This month", "Everything from this month"),
    FREE1("free1", "Free 1 GB", "Biggest first, until 1 GB"),
    FREE5("free5", "Free 5 GB", "Biggest first, until 5 GB"),
    SCREENSHOTS("screenshots", "Screenshots", "Newest screenshots first"),
    VIDEOS("videos", "Videos", "Biggest videos first"),
}

internal object QuickSortFetch {
    fun uri(id: String): Uri = Uri.parse(id)

    private fun query(ctx: android.content.Context, base: Uri, selection: String?, args: Array<String>?, sort: String?, limit: Int): List<QuickSort.Card> {
        val out = ArrayList<QuickSort.Card>()
        val proj = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.SIZE)
        runCatching {
            ctx.contentResolver.query(base, proj, selection, args, sort)?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val iS = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                while (c.moveToNext() && (limit <= 0 || out.size < limit)) {
                    val u = ContentUris.withAppendedId(base, c.getLong(iId))
                    out.add(QuickSort.Card(u.toString(), c.getLong(iS)))
                }
            }
        }
        return out
    }

    private val IMG = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    private val VID = MediaStore.Video.Media.EXTERNAL_CONTENT_URI

    fun cards(ctx: android.content.Context, source: QsSource): List<QuickSort.Card> = when (source) {
        QsSource.RECENT -> query(ctx, IMG, null, null, "${MediaStore.MediaColumns.DATE_ADDED} DESC", 20)
        QsSource.MONTH -> {
            val start = java.util.Calendar.getInstance().apply {
                set(java.util.Calendar.DAY_OF_MONTH, 1); set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0)
            }.timeInMillis / 1000
            val sel = "${MediaStore.MediaColumns.DATE_ADDED} >= ?"; val a = arrayOf(start.toString())
            (query(ctx, IMG, sel, a, "${MediaStore.MediaColumns.DATE_ADDED} DESC", 0) +
                query(ctx, VID, sel, a, "${MediaStore.MediaColumns.DATE_ADDED} DESC", 0)).sortedByDescending { it.bytes }
        }
        QsSource.FREE1 -> QuickSort.goal(allMedia(ctx), 1_000_000_000L)
        QsSource.FREE5 -> QuickSort.goal(allMedia(ctx), 5_000_000_000L)
        QsSource.SCREENSHOTS -> query(ctx, IMG, "${MediaStore.Images.Media.BUCKET_DISPLAY_NAME} = ?", arrayOf("Screenshots"),
            "${MediaStore.MediaColumns.DATE_ADDED} DESC", 500)
        QsSource.VIDEOS -> query(ctx, VID, null, null, "${MediaStore.MediaColumns.SIZE} DESC", 1000)
    }

    private fun allMedia(ctx: android.content.Context): List<QuickSort.Card> =
        query(ctx, IMG, null, null, "${MediaStore.MediaColumns.SIZE} DESC", 4000) +
            query(ctx, VID, null, null, "${MediaStore.MediaColumns.SIZE} DESC", 1000)
}

/** Quick Sort: tidy one photo at a time — swipe right to keep, left to the delete pile, Undo any time; check the
 *  pile and clear it in one go (Android asks and sends it to the recoverable Trash). Full-screen with a Close. */
@Composable
internal fun QuickSortScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf<QsSource?>(null) }
    var loading by remember { mutableStateOf(false) }
    var sort by remember { mutableStateOf(QuickSort(emptyList())) }
    var reviewing by remember { mutableStateOf(false) }
    var freed by remember { mutableStateOf<Long?>(null) }
    var pending by remember { mutableStateOf<List<Uri>>(emptyList()) }

    val trashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            freed = sort.pileBytes
            sort = sort.restoreAll()
        }
        pending = emptyList()
    }

    fun start(s: QsSource) {
        source = s; loading = true; freed = null; reviewing = false
        scope.launch {
            val cards = withContext(Dispatchers.IO) { QuickSortFetch.cards(ctx, s) }
            sort = QuickSort(cards); loading = false
        }
    }

    // Both copies of one picture swiped away: said before they go, as in the list of copies.
    var wiping by remember { mutableStateOf<List<List<Uri>>>(emptyList()) }
    fun trash() {
        val uris = sort.pile.map { QuickSortFetch.uri(it) }
        if (uris.isEmpty()) return
        val sender = CleanupEngine.trashRequest(ctx, uris, true)
        if (sender != null) { pending = uris; trashLauncher.launch(IntentSenderRequest.Builder(sender).build()); return }
        // Pre-R (API 26–29): no system trash request — move into Tenzy's own recoverable .trash folder.
        val items = sort.cards.filter { it.id in sort.pile }.map { CleanItem(QuickSortFetch.uri(it.id), QuickSortFetch.uri(it.id).lastPathSegment ?: "photo", it.bytes, false) }
        scope.launch {
            val moved = withContext(Dispatchers.IO) { CleanupEngine.legacyTrash(ctx, items) }
            if (moved.isNotEmpty()) { freed = moved.sumOf { it.size }; sort = sort.restoreAll() }
        }
    }
    fun deletePile() {
        scope.launch {
            val whole = withContext(Dispatchers.IO) { com.handytools.app.tools.spaceclean.SpaceCleanerEngine.wholeSets(ctx, sort.pile.map { QuickSortFetch.uri(it) }) }
            if (whole.isEmpty()) trash() else wiping = whole
        }
    }
    if (wiping.isNotEmpty()) androidx.compose.material3.AlertDialog(onDismissRequest = { wiping = emptyList() }, modifier = Modifier.testTag("quicksort-every-copy"), title = { Text(I18n.t("Delete every copy?")) },
        text = { Text(if (wiping.size == 1) I18n.t("You ticked every copy of one picture. None would be left.") else I18n.f("You ticked every copy of %@ pictures. None of them would be left.", wiping.size)) },
        confirmButton = { androidx.compose.material3.TextButton({ val keep = wiping.map { it.last() }.toSet(); sort.pile.filter { QuickSortFetch.uri(it) in keep }.forEach { sort = sort.restore(it) }; wiping = emptyList(); trash() }) { Text(I18n.t("Keep one of each"), color = HandyColors.Accent) } },
        dismissButton = { androidx.compose.material3.TextButton({ wiping = emptyList(); trash() }) { Text(I18n.t("Delete every copy"), color = HandyColors.Danger) } })

    // Close and Back alike: a pile swiped together isn't dropped without a word.
    com.handytools.app.tools.AskBeforeLeaving(sort.pile.isNotEmpty() && freed == null, onClose)
    val back = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val leave = { if (back != null) back.onBackPressed() else onClose() }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(I18n.t("Quick Sort"), fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Box(Modifier.size(40.dp).clip(CircleShape).background(Handy.palette.accentSoft)
                .clickable(onClickLabel = I18n.t("Close")) { leave() }
                .testTag("quicksort-close"), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Close, I18n.t("Close"), tint = HandyColors.Accent, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.size(12.dp))
        when {
            source == null -> SourcePicker { start(it) }
            loading -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            sort.done || reviewing -> Review(sort, freed,
                onRestore = { sort = sort.restore(it) }, onRestoreAll = { sort = sort.restoreAll() },
                onDelete = { deletePile() }, onMore = { source = null; freed = null; reviewing = false },
                onKeepSorting = { reviewing = false })
            else -> SwipeCard(ctx, sort,
                onKeep = { sort = sort.keep() }, onDelete = { sort = sort.delete() }, onUndo = { sort = sort.undo() },
                onReview = { reviewing = true })
        }
        Spacer(Modifier.size(8.dp))
        HSecondaryButton(I18n.t("Close"), Modifier.testTag("quicksort-close-btn")) { leave() }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.SourcePicker(onPick: (QsSource) -> Unit) {
    Text(I18n.t("Swipe right to keep, left to delete. Nothing is deleted until you check the pile at the end."),
        color = Handy.palette.textSecondary, fontSize = 14.sp)
    Spacer(Modifier.size(12.dp))
    LazyVerticalGrid(columns = GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
        items(QsSource.entries) { s ->
            HCard(Modifier.fillMaxWidth().testTag("quicksort-${s.id}"), onClick = { onPick(s) }) {
                Column(Modifier.padding(14.dp)) {
                    Text(I18n.t(s.title), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(I18n.t(s.line), fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.SwipeCard(ctx: android.content.Context, sort: QuickSort, onKeep: () -> Unit, onDelete: () -> Unit, onUndo: () -> Unit, onReview: () -> Unit) {
    val card = sort.current
    var drag by remember(card?.id) { mutableStateOf(Offset.Zero) }
    val anim by animateOffsetAsState(drag, label = "qsdrag")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("${sort.position + 1} / ${sort.cards.size}", fontSize = 13.sp, color = Handy.palette.textSecondary, modifier = Modifier.weight(1f).testTag("quicksort-progress"))
        HChip("${sort.pile.size} · ${CleanupEngine.human(sort.pileBytes)}", false) { onReview() }
    }
    Spacer(Modifier.size(10.dp))
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        val bmp by produceState<android.graphics.Bitmap?>(null, card?.id) {
            value = card?.let { withContext(Dispatchers.IO) { CleanupEngine.thumbnail(ctx, QuickSortFetch.uri(it.id), false) } }
        }
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.72f)
                .offset { IntOffset(anim.x.roundToInt(), (anim.y * 0.2f).roundToInt()) }
                .rotate(anim.x / 40f)
                .clip(RoundedCornerShape(20.dp)).background(Handy.palette.accentSoft)
                .pointerInput(card?.id) {
                    detectDragGestures(
                        onDrag = { ch, d -> ch.consume(); drag += d },
                        onDragEnd = {
                            if (drag.x > 140) { onKeep(); drag = Offset.Zero }
                            else if (drag.x < -140) { onDelete(); drag = Offset.Zero }
                            else drag = Offset.Zero
                        },
                        onDragCancel = { drag = Offset.Zero }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            val b = bmp
            if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            else CircularProgressIndicator()
            if (drag.x > 40) Stamp(I18n.t("Keep"), HandyColors.Success, Alignment.TopStart)
            if (drag.x < -40) Stamp(I18n.t("Delete"), HandyColors.Danger, Alignment.TopEnd)
        }
    }
    card?.let { Text(CleanupEngine.human(it.bytes), fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 6.dp)) }
    Spacer(Modifier.size(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        RoundBtn(Icons.Outlined.Delete, I18n.t("Delete"), HandyColors.Danger, Modifier.testTag("quicksort-delete")) { onDelete() }
        RoundBtn(Icons.Outlined.Undo, I18n.t("Undo"), HandyColors.Accent, Modifier.testTag("quicksort-undo")) { onUndo() }
        RoundBtn(Icons.Outlined.Favorite, I18n.t("Keep"), HandyColors.Success, Modifier.testTag("quicksort-keep")) { onKeep() }
    }
}

@Composable
private fun RoundBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(60.dp).clip(CircleShape).background(color).clickable(onClickLabel = label) { onClick() },
        contentAlignment = Alignment.Center
    ) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(26.dp)) }
}

@Composable
private fun Stamp(text: String, color: Color, align: Alignment) {
    Box(Modifier.fillMaxSize().padding(18.dp), contentAlignment = align) {
        Text(text, color = color, fontSize = 28.sp, fontWeight = FontWeight.Black,
            modifier = Modifier.rotate(if (align == Alignment.TopStart) -12f else 12f))
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Review(sort: QuickSort, freed: Long?, onRestore: (String) -> Unit, onRestoreAll: () -> Unit, onDelete: () -> Unit, onMore: () -> Unit, onKeepSorting: () -> Unit) {
    val ctx = LocalContext.current
    when {
        freed != null -> {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(I18n.t("Done. You freed about") + " " + CleanupEngine.human(freed), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = HandyColors.Success)
                    Spacer(Modifier.size(12.dp))
                    HPrimaryButton(I18n.t("Sort more")) { onMore() }
                }
            }
        }
        sort.pile.isEmpty() -> {
            EmptyState(Icons.Outlined.Favorite, I18n.t("Nothing to delete. Everything kept."))
            Spacer(Modifier.size(8.dp)); HPrimaryButton(I18n.t("Sort more")) { onMore() }
        }
        else -> {
            SectionLabel(I18n.t("Your delete pile") + " · ${sort.pile.size} · " + CleanupEngine.human(sort.pileBytes))
            NoteText(I18n.t("Tap one to keep it after all."))
            LazyVerticalGrid(columns = GridCells.Adaptive(92.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(sort.pile) { id ->
                    val bmp by produceState<android.graphics.Bitmap?>(null, id) { value = withContext(Dispatchers.IO) { CleanupEngine.thumbnail(ctx, QuickSortFetch.uri(id), false) } }
                    Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surface)
                        .clickable(onClickLabel = I18n.t("Keep this one")) { onRestore(id) }) {
                        val b = bmp
                        if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                }
            }
            Spacer(Modifier.size(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HSecondaryButton(I18n.t("Keep all"), Modifier.weight(1f)) { onRestoreAll() }
                HPrimaryButton(I18n.t("Delete") + " ${sort.pile.size}", Modifier.weight(1f).testTag("quicksort-delete-pile")) { onDelete() }
            }
            if (!sort.done) { Spacer(Modifier.size(6.dp)); HSecondaryButton(I18n.t("Keep sorting")) { onKeepSorting() } }
            NoteText(I18n.t("Android asks you to confirm. Everything goes to the recoverable Trash for 30 days."))
        }
    }
}
