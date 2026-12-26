package com.handytools.app.tools

import android.content.Context
import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.tools.builder.Kind
import com.handytools.app.tools.builder.kindOf
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyTokens
import com.handytools.app.ui.HTextButton

/**
 * Several things picked for a tool that works on one at a time (the iPhone's PickLine): the first opens at once and the
 * rest wait in line, with "2 of 5 · Next one" under the tool's page. Nothing picked is ever dropped. Tools that take
 * several together (a collage, a Zip) use [rememberManyPhotos] and [rememberManyFiles] and get them all.
 *
 * Every picker in the app is one of these four. A picker for one single thing needs its reason written beside it
 * ("One only: ..."); PickersTest fails without it.
 */
object PickLine {
    class Line(val owner: String, val all: List<Uri>, private val i: Int) {
        val total: Int get() = all.size; val at: Int get() = i + 1; val rest: List<Uri> get() = all.drop(i + 1); val before: Boolean get() = i > 0
        internal fun by(n: Int): Pair<Line, Uri>? = all.getOrNull(i + n)?.let { Line(owner, all, i + n) to it }
    }
    var line by mutableStateOf<Line?>(null); private set
    private class Hand(val use: (Uri) -> Unit, val busy: () -> Boolean)
    private val hands = mutableStateMapOf<String, Hand>()

    /** The pages the pickers belong to, while they are open. */
    internal fun here(owner: String, use: (Uri) -> Unit, busy: () -> Boolean) { hands[owner] = Hand(use, busy) }
    internal fun gone(owner: String) { if (line?.owner != owner) hands.remove(owner) }
    /** The page on screen (its place in Back). The line shows only on the page it was picked on. */
    var page by mutableStateOf<String?>(null)
    private var on: String? = null

    fun start(owner: String, picked: List<Uri>) {
        val all = picked.distinct()
        val first = all.firstOrNull() ?: return
        line?.owner?.takeIf { it != owner }?.let { hands.remove(it) }
        on = page
        line = if (all.size > 1) Line(owner, all, 0) else null; moved = 0L
        hands[owner]?.use?.invoke(first)
    }
    fun next() = move(1)
    /** The one before, opened again. */
    fun back() = move(-1)
    private var moved = 0L
    /** One press moves by one. While the one before is still opening, or right after a press, another press does nothing: two quick ones went
     *  past a photo without a word (24 Dec). */
    private fun move(n: Int) {
        val l = line ?: return; val hand = hands[l.owner] ?: return; val now = android.os.SystemClock.uptimeMillis()
        if (busy || now - moved < SETTLE) return
        val (to, u) = l.by(n) ?: return
        moved = now; line = to; hand.use(u)
    }
    private const val SETTLE = 900L
    fun clear() { line = null }
    /** "Skip the rest" and "Done". Not right after a move: the second of two quick presses can land on them. */
    fun leave() { if (android.os.SystemClock.uptimeMillis() - moved >= SETTLE) clear() }
    /** Shown only on the page the things were picked on. (A tool's "Choose a file" card goes away once a file is in, so
     *  it's the page that counts, not the card.) */
    val showing: Line? get() = line?.takeIf { it.owner in hands && on == page }
    val busy: Boolean get() = line?.let { hands[it.owner]?.busy?.invoke() } == true
}

/** Files on their way to a tool's page (from the page for several files). The tool's own picker takes them when the page opens. */
object ToolInbox {
    private var route: String? = null
    private var waiting: List<Pair<Uri, Kind?>> = emptyList()
    fun give(ctx: Context, to: String, uris: List<Uri>) {
        route = to
        waiting = uris.map { it to kindOf(com.handytools.app.tools.power.FileArrivals.mimeOf(ctx, it), false) }
    }
    /** The ones a picker for [takes] can use, once. An empty [takes] is any file at all. */
    fun take(takes: Set<Kind>): List<Uri> {
        val mine = waiting.filter { takes.isEmpty() || it.second in takes }.map { it.first }
        if (mine.isNotEmpty()) { waiting = emptyList(); route = null }
        return mine
    }
    /** Another page was opened instead: nothing waits for a tool nobody went to. */
    fun at(page: String?) { if (page != null && route != null && page != route) { route = null; waiting = emptyList() } }
    val empty: Boolean get() = waiting.isEmpty()
}

@Composable
private fun owned(takes: Set<Kind>, busy: () -> Boolean, use: (Uri) -> Unit): String {
    val id = rememberSaveable { java.util.UUID.randomUUID().toString() }
    val now by rememberUpdatedState(use); val nowBusy by rememberUpdatedState(busy)
    DisposableEffect(id) { PickLine.here(id, { Trouble.picked = listOf(it); now(it) }, { nowBusy() }); onDispose { PickLine.gone(id) } }
    LaunchedEffect(id) { ToolInbox.take(takes).let { if (it.isNotEmpty()) PickLine.start(id, it) } }
    return id
}

/** Photos (or videos) for a tool that works on one at a time. */
@Composable
fun rememberLinePhotos(takes: Set<Kind> = setOf(Kind.IMAGE), busy: () -> Boolean = { false }, use: (Uri?) -> Unit): com.handytools.app.ui.TenzyPicker {
    val id = owned(takes, busy) { use(it) }
    // Tenzy's own grid (26 Dec): slide a finger across to pick several, the phone's picker only when access is refused.
    return com.handytools.app.ui.rememberTenzyPicker(20) { PickLine.start(id, it) }
}

/** Files for a tool that works on one at a time. */
@Composable
fun rememberLineFiles(takes: Set<Kind> = emptySet(), busy: () -> Boolean = { false }, use: (Uri?) -> Unit): ManagedActivityResultLauncher<Array<String>, List<@JvmSuppressWildcards Uri>> {
    val id = owned(takes, busy) { use(it) }
    return rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { PickLine.start(id, it) }
}

/** The phone's own picker, with how many it takes said as it opens: it only says so itself once someone picks too many. */
private class UpTo(private val max: Int) : ActivityResultContracts.PickMultipleVisualMedia(max) {
    override fun createIntent(context: android.content.Context, input: PickVisualMediaRequest): android.content.Intent {
        if (max < 100) android.widget.Toast.makeText(context, com.handytools.app.I18n.fmt("You can pick up to %d.", max), android.widget.Toast.LENGTH_LONG).show()
        return super.createIntent(context, input)
    }
}
/** More were handed over than the tool holds: the person says which stay out. The last ones are out to begin with, so one tap goes on. */
@Composable
private fun TooMany(all: List<Uri>, max: Int, use: (List<Uri>) -> Unit) {
    val out = androidx.compose.runtime.remember(all) { androidx.compose.runtime.mutableStateListOf<Uri>().also { it.addAll(all.drop(max)) } }
    val stay = all.filter { it !in out }
    com.handytools.app.ui.SolidDialog({ use(stay.take(max)) }) {
        androidx.compose.material3.Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
            androidx.compose.foundation.layout.Column(Modifier.testTag("too-many").padding(HandyTokens.Space16).verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(HandyTokens.Space12)) {
                Text(I18n.fmt("This takes %d at a time", max), style = MaterialTheme.typography.titleLarge)
                Text(I18n.fmt("You have %d. Tap the ticks to choose which stay out.", all.size), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
                com.handytools.app.tools.power.ThumbRow(all, out, named = false)
                if (stay.size > max) Text(I18n.fmt("%d too many", stay.size - max), Modifier.testTag("too-many-over"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                com.handytools.app.ui.HPrimaryButton(I18n.fmt("Use these %d", stay.size), Modifier.testTag("too-many-go"), enabled = stay.size <= max) { use(stay) }
            }
        }
    }
}

/** Photos (or videos) for a tool that takes several together. */
@Composable
fun rememberManyPhotos(max: Int, takes: Set<Kind> = setOf(Kind.IMAGE), use: (List<Uri>) -> Unit): com.handytools.app.ui.TenzyPicker {
    val now by rememberUpdatedState(use)
    // More than it holds is never dropped in silence: which ones stay out is asked.
    var over by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<List<Uri>>(emptyList()) }
    LaunchedEffect(Unit) { ToolInbox.take(takes).let { if (it.size > max) over = it else if (it.isNotEmpty()) { Trouble.picked = it; now(it) } } }
    if (over.isNotEmpty()) TooMany(over, max) { over = emptyList(); Trouble.picked = it; now(it) }
    // Tenzy's own grid (26 Dec): slide a finger across to pick several; it never takes more than [max].
    return com.handytools.app.ui.rememberTenzyPicker(max) { if (it.isNotEmpty()) { Trouble.picked = it; now(it) } }
}

/** Files for a tool that takes several together. */
@Composable
fun rememberManyFiles(takes: Set<Kind> = emptySet(), use: (List<Uri>) -> Unit): ManagedActivityResultLauncher<Array<String>, List<@JvmSuppressWildcards Uri>> {
    val now by rememberUpdatedState(use)
    LaunchedEffect(Unit) { ToolInbox.take(takes).let { if (it.isNotEmpty()) { Trouble.picked = it; now(it) } } }
    return rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) { Trouble.picked = it; now(it) } }
}

/** "2 of 5 · Next one", under the page the things were picked on. */
@Composable
fun PickLineBar() {
    val l = PickLine.showing ?: return; val last = l.rest.isEmpty(); val skip = I18n.t(if (last) "Done" else "Skip the rest"); val next = I18n.t("Next one")
    // Side by side while the words have room. With large text or longer words "Next one" gets a row to itself: it broke into single letters (24 Dec).
    val tall = (skip.length + next.length) * androidx.compose.ui.platform.LocalDensity.current.fontScale > 26f
    val go: @Composable (Modifier) -> Unit = { m -> HPrimaryButton("Next one", m.testTag("pick-line-next"), enabled = !PickLine.busy) { PickLine.next() } }
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).testTag("pick-line")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${l.at} ${I18n.t("of")} ${l.total}", Modifier.testTag("pick-line-count"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            // Always there, faint on the first one: when it went away, the button beside it slid under the finger.
            androidx.compose.material3.IconButton({ PickLine.back() }, Modifier.testTag("pick-line-back"), enabled = l.before && !PickLine.busy) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack, I18n.t("The one before"), tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (l.before) 1f else .3f)) }
            if (last || tall) Spacer(Modifier.weight(1f))
            HTextButton(skip, Modifier.testTag("pick-line-skip")) { PickLine.leave() }
            if (!last && !tall) go(Modifier.weight(1.3f))
        }
        if (!last && tall) go(Modifier.fillMaxWidth())
    }
}
