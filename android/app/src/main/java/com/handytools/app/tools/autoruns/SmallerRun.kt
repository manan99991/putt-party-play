package com.handytools.app.tools.autoruns

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.handytools.app.I18n
import com.handytools.app.tools.KeepGoing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The run behind "Smaller videos". It belongs to the app and not to its page: turning the phone or leaving the page while the copies are saved never loses
 * which of them are safe, and never saves one twice. Only originals whose copy is in the gallery and was read back may go. Used from the main thread.
 */
object SmallerRun {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    var stage by mutableStateOf(""); private set
    var progress by mutableStateOf(0.0); private set
    var finished by mutableStateOf(false); private set
    var saving by mutableStateOf(false); private set
    /** The copies made, those the gallery has whole, and those it didn't take at the last try. */
    val ready = mutableStateListOf<HeavyVideos.Smaller>()
    val safe = mutableStateListOf<HeavyVideos.Smaller>()
    val missed = mutableStateListOf<HeavyVideos.Smaller>()
    val left = mutableStateListOf<Pair<HeavyVideos.Item, String>>()
    /** What became of the originals, once the person has answered the phone's question. */
    var answer by mutableStateOf<String?>(null); private set
    private var job: Job? = null

    /** Looks for new heavy videos and makes the copies. Opened again with copies still to save or originals still to decide on, it shows those. */
    fun begin(ctx: Context) {
        val app = ctx.applicationContext
        if (job?.isActive == true || saving || finished && ready.all { it in safe || it.file.exists() }) return
        clear(); val k = SmartRuns.Kind.HEAVY_VIDEOS
        job = scope.launch {
            val now = System.currentTimeMillis(); val window = Autoruns.windowFor(app, k, now)
            stage = I18n.t("Looking at your new videos…")
            val found = HeavyVideos.find(app, window)
            found.forEachIndexed { i, item ->
                stage = "${I18n.t("Making it smaller")} · ${i + 1} / ${found.size}"
                var why = ""
                val s = HeavyVideos.prepare(app, item, { p -> progress = (i + p) / found.size }) { why = it }
                if (s != null) ready += s else left += item to why
            }
            Autoruns.markRun(app, k, now); Autoruns.clearReady(app, k)
            finished = true
        }
    }
    /** The copies were made with no page open: they're shown as they are, ready to save. */
    fun show(made: AutorunMade.Made.Smaller) {
        if (job?.isActive == true || saving || finished) return
        clear(); ready += made.ready.filter { it.file.exists() }; left += made.left; finished = true
    }
    /** The page is closed (turning the phone isn't that). Copies being saved go on, and saved ones whose originals weren't decided on yet are shown again. */
    fun leave() { if (saving || finished && safe.isNotEmpty() && answer == null) return; job?.cancel(); clear() }
    /** The person has answered the phone's question about the originals. */
    fun answered(gone: Boolean) { if (gone) { ready.removeAll(safe.toList()); safe.clear() }; answer = if (gone) I18n.t("The originals are in the phone's trash for 30 days.") else I18n.t("The originals were kept.") }
    private fun clear() { ready.clear(); safe.clear(); missed.clear(); left.clear(); finished = false; answer = null; progress = 0.0; stage = "" }

    /** Saves the copies that aren't in the gallery yet, each one once. */
    fun save(ctx: Context) {
        if (saving) return
        val app = ctx.applicationContext; saving = true; missed.clear(); answer = null
        scope.launch {
            try { KeepGoing.during(app) { for (s in ready.toList()) if (s !in safe) { if (withContext(Dispatchers.IO) { HeavyVideos.save(app, s) } != null) safe += s else missed += s } } } finally { saving = false }
        }
    }
    /** The originals that may go: each one's copy is safe. */
    fun originals(): List<Uri> = safe.map { it.item.uri }

    /** For the tests: these are made already. */
    internal fun put(made: List<HeavyVideos.Smaller>) { job?.cancel(); clear(); ready += made; finished = true }
    internal fun forget() { job?.cancel(); clear() }
}
