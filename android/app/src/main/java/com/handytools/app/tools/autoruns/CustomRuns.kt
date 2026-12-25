package com.handytools.app.tools.autoruns

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.PersistableBundle
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.handytools.app.I18n
import com.handytools.app.tools.builder.Chain
import com.handytools.app.tools.builder.ChainRunner
import com.handytools.app.tools.builder.ChainStore
import com.handytools.app.tools.builder.Kind
import com.handytools.app.tools.builder.Payload
import com.handytools.app.tools.power.MediaEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 25 Dec (as on the iPhone): a tool someone built and set to run on its own gets what the built-in autoruns get — it runs in the
 * background at its time, only on what is new since its last successful run, joins the one "Today's sweep is done" summary, and is
 * Review (made and waiting for a look) or Auto (saved to the right place, and it says where). A tap opens its result, or Ready for you.
 *
 * Only a tool that starts from a photo or a video can run on its own (new items in the gallery are what Tenzy can pick up by itself);
 * any other keeps the plain reminder, and the editor says why. What was handled is kept by what it is (the item's id), never by time,
 * and an item is marked only once its result is saved (Auto, or Save on its page) or skipped. Until then a waiting result stands for it.
 */
object CustomRuns {
    fun canRun(c: Chain): Boolean = (c.start == Kind.IMAGE || c.start == Kind.PHOTO_FILE || c.start == Kind.VIDEO) && c.steps.isNotEmpty() && c.problem(c.start) == null
    fun isOn(c: Chain): Boolean = c.ownRun != null && c.schedule != null && canRun(c)
    fun video(c: Chain): Boolean = c.start == Kind.VIDEO

    /** No more than this many items in one run. */
    const val PER_RUN = 24
    /** An item whose run failed this many times is set aside: never retried every night, never counted as done. */
    const val TRIES = 2

    /** What's new: not handled, not waiting for a look, not set aside after failing — oldest first, at most [limit]. */
    fun fresh(ids: List<String>, handled: Set<String>, waiting: Set<String>, failed: Map<String, Int>, limit: Int = PER_RUN): List<String> =
        ids.asSequence().distinct().filter { it !in handled && it !in waiting && (failed[it] ?: 0) < TRIES }.take(limit).toList()

    /** Looked at: since the last run (an hour's overlap), the last day on a first run, never more than a week back. */
    fun window(last: Long?, now: Long): LongRange = (maxOf(last?.let { it - 3_600_000L } ?: (now - 86_400_000L), now - 7 * 86_400_000L)).coerceAtMost(now)..now

    /** The summary's words for what a run made. */
    fun line(name: String, made: Int, saved: Int, where: String?): String = when {
        saved == 1 -> I18n.f("%1\$@: 1 saved to %2\$@", name, where ?: I18n.t("your photos"))
        saved > 1 -> I18n.f("%1\$@: %2\$@ saved to %3\$@", name, saved.toString(), where ?: I18n.t("your photos"))
        made == 1 -> I18n.f("%@: 1 ready to look at", name)
        else -> I18n.f("%1\$@: %2\$@ ready to look at", name, made.toString())
    }

    // ---- what each runner has handled, kept on the phone; a test gives its own store ----

    interface Store { fun get(key: String): String?; fun put(key: String, value: String?) }
    class Prefs(ctx: Context) : Store {
        private val p = ctx.getSharedPreferences("custom_runs", Context.MODE_PRIVATE)
        override fun get(key: String) = p.getString(key, null)
        override fun put(key: String, value: String?) { p.edit().apply { if (value == null) remove(key) else putString(key, value) }.commit() }
    }

    class Ledger(private val s: Store) {
        fun handled(tool: String): Set<String> = s.get("handled.$tool")?.let { j -> JSONArray(j).let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } } ?: emptySet()
        @Synchronized fun mark(tool: String, ids: Collection<String>) { if (ids.isEmpty()) return
            val all = LinkedHashSet(s.get("handled.$tool")?.let { j -> JSONArray(j).let { a -> (0 until a.length()).map { a.getString(it) } } } ?: emptyList()); all += ids
            s.put("handled.$tool", JSONArray(all.toList().takeLast(5000)).toString()) }
        fun failed(tool: String): Map<String, Int> = s.get("failed.$tool")?.let { j -> JSONObject(j).let { o -> o.keys().asSequence().associateWith { o.getInt(it) } } } ?: emptyMap()
        @Synchronized fun fail(tool: String, id: String) { val o = s.get("failed.$tool")?.let { JSONObject(it) } ?: JSONObject(); o.put(id, o.optInt(id, 0) + 1); s.put("failed.$tool", o.toString()) }
        fun lastRun(tool: String): Long? = s.get("last.$tool")?.toLongOrNull()
        fun setLastRun(tool: String, at: Long) = s.put("last.$tool", at.toString())
        fun forget(tool: String) { listOf("handled", "failed", "last").forEach { s.put("$it.$tool", null) } }
    }

    /** One result a runner made. */
    data class Result(val id: String, val tool: String, val source: String, val file: String, val made: Long, val saved: Boolean = false, val where: String? = null) {
        fun json(): JSONObject = JSONObject().put("id", id).put("tool", tool).put("source", source).put("file", file).put("made", made).put("saved", saved).apply { where?.let { put("where", it) } }
        companion object { fun of(o: JSONObject) = Result(o.getString("id"), o.getString("tool"), o.getString("source"), o.getString("file"), o.getLong("made"), o.optBoolean("saved"), o.optString("where").ifEmpty { null }) }
    }

    /** An item to run on: its id and how to make the file. [make] returns the result file, or null when the tool couldn't make one. */
    class Item(val id: String, val make: suspend (File) -> File?)
    data class Made(val made: List<Result>, val saved: Int, val where: String?, val failed: Int)

    /**
     * The run itself, apart from the gallery, so a test hands it real items and checks real files. Review: each result waits. Auto: each is
     * saved with [save] (which says where, and the new item it made — or null when it couldn't, and then it waits instead, never lost and
     * never marked). An item is marked handled only once saved.
     */
    suspend fun run(tool: String, items: List<Item>, ledger: Ledger, waiting: Set<String>, auto: Boolean, dir: File, now: Long, save: (File) -> Pair<String, String?>?): Made {
        val todo = fresh(items.map { it.id }, ledger.handled(tool), waiting, ledger.failed(tool))
        val by = items.associateBy { it.id }; dir.mkdirs()
        val made = ArrayList<Result>(); var saved = 0; var where: String? = null; var failed = 0
        for (id in todo) {
            val f = try { by.getValue(id).make(dir) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { null }
            if (f == null || !f.exists() || f.length() == 0L) { ledger.fail(tool, id); failed++; continue }
            var r = Result(java.util.UUID.randomUUID().toString(), tool, id, f.absolutePath, now)
            if (auto) save(f)?.let { (w, newId) -> r = r.copy(saved = true, where = w); saved++; where = w; ledger.mark(tool, listOfNotNull(id, newId)) }
            made += r
        }
        return Made(made, saved, where, failed)
    }

    // ---- the phone's part ----

    private fun list(ctx: Context) = File(ctx.filesDir, "custom-runs.json")
    @Synchronized fun results(ctx: Context): List<Result> = runCatching { JSONArray(list(ctx).readText()).let { a -> (0 until a.length()).map { Result.of(a.getJSONObject(it)) } } }.getOrDefault(emptyList())
    @Synchronized private fun keep(ctx: Context, all: List<Result>) { list(ctx).writeText(JSONArray(all.sortedByDescending { it.made }.take(400).map { it.json() }).toString()) }
    fun waiting(ctx: Context, tool: String) = results(ctx).filter { it.tool == tool && !it.saved && File(it.file).exists() }

    /** What a tool made from one gallery item, written into [dir]. */
    private suspend fun makeOne(ctx: Context, c: Chain, uri: Uri, dir: File): File? {
        val input = if (video(c)) Payload.Clip(uri) else Payload.Pic(com.handytools.app.SafeBitmap.decode(ctx, uri, 3000) ?: return null, uri)
        val done = ChainRunner.run(c, input) as? com.handytools.app.tools.builder.Outcome.Done ?: return null
        val name = "${c.name.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifEmpty { "My tool" }} ${System.currentTimeMillis()}"
        return when (val v = done.value) {
            is Payload.Pic -> File(dir, "$name.jpg").also { f -> f.outputStream().use { v.bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) } }
            is Payload.Doc -> File(dir, "$name.${v.ext}").also { it.writeBytes(v.bytes) }
            is Payload.Words -> File(dir, "$name.txt").also { it.writeText(v.text) }
            is Payload.Clip -> File(dir, "$name.mp4").also { f -> ctx.contentResolver.openInputStream(v.uri)!!.use { i -> f.outputStream().use { i.copyTo(it) } } }
        }
    }

    /** New photos or videos in [window], oldest first. */
    private fun gallery(ctx: Context, video: Boolean, window: LongRange): List<Uri> = runCatching {
        val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val out = ArrayList<Uri>()
        ctx.contentResolver.query(base, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.DATE_ADDED} >= ? AND ${MediaStore.MediaColumns.DATE_ADDED} <= ?",
            arrayOf((window.first / 1000).toString(), (window.last / 1000 + 1).toString()), "${MediaStore.MediaColumns.DATE_ADDED} ASC")?.use { c -> while (c.moveToNext()) out += ContentUris.withAppendedId(base, c.getLong(0)) }
        out
    }.getOrDefault(emptyList())

    /** Photos and videos into the gallery, anything else into Downloads/Tenzy. Where, in words, and the new item's id; null when it couldn't be saved. */
    fun save(ctx: Context, f: File): Pair<String, String?>? {
        val ext = f.extension.lowercase()
        val kind = when (ext) { "jpg", "jpeg", "png", "webp", "gif" -> MediaEngine.Kind.IMAGE; "mp4", "mov", "m4v", "webm" -> MediaEngine.Kind.VIDEO; else -> null }
        if (kind != null) {
            val mime = when (ext) { "png" -> "image/png"; "webp" -> "image/webp"; "gif" -> "image/gif"; "mp4", "m4v", "mov" -> "video/mp4"; "webm" -> "video/webm"; else -> "image/jpeg" }
            val u = MediaEngine.saveToGallery(ctx, f.name, mime, kind, file = f) ?: return null
            return I18n.t(if (kind == MediaEngine.Kind.VIDEO) "your videos" else "your photos") to u.toString()
        }
        if (android.os.Build.VERSION.SDK_INT < 29) return null
        val cr = ctx.contentResolver
        val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        val v = android.content.ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, f.name); put(MediaStore.MediaColumns.MIME_TYPE, mime); put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/Tenzy") }
        val u = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return null
        val ok = runCatching { cr.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) } }; true }.getOrDefault(false)
        if (!ok) { runCatching { cr.delete(u, null, null) }; return null }
        return I18n.t("Downloads › Tenzy") to null
    }

    /** Runs one tool now on what's new in the gallery. [test]: the last day, nothing marked, nothing saved for good. */
    suspend fun runNow(ctx: Context, c: Chain, test: Boolean = false): Made {
        val now = System.currentTimeMillis()
        val ledger = Ledger(Prefs(ctx))
        val window = window(if (test) null else ledger.lastRun(c.id), now)
        val dir = File(ctx.filesDir, "custom-runs/${c.id}")
        val items = gallery(ctx, video(c), window).map { u -> Item(if (video(c)) "v:" + u.lastPathSegment else "p:" + u.lastPathSegment) { d -> makeOne(ctx, c, u, d) } }
        val use = if (test) Ledger(object : Store { val m = HashMap<String, String>(); override fun get(key: String) = m[key]; override fun put(key: String, value: String?) { if (value == null) m.remove(key) else m[key] = value } }) else ledger
        val out = run(c.id, items, use, waiting(ctx, c.id).map { it.source }.toSet(), auto = !test && c.ownRun?.auto == true, dir = dir, now = now) { f -> save(ctx, f)?.let { (w, u) -> w to u?.let { s -> (if (video(c)) "v:" else "p:") + Uri.parse(s).lastPathSegment } } }
        keep(ctx, results(ctx) + out.made)
        if (!test) { ledger.setLastRun(c.id, now); if (out.made.isNotEmpty()) note(ctx, c, out) }
        return out
    }

    /** Save from its page: to the right place, and only then marked as handled. */
    fun saveOne(ctx: Context, id: String): String? {
        val all = results(ctx); val r = all.firstOrNull { it.id == id } ?: return null
        val (w, u) = save(ctx, File(r.file)) ?: return null
        keep(ctx, all.map { if (it.id == id) it.copy(saved = true, where = w) else it })
        Ledger(Prefs(ctx)).mark(r.tool, listOfNotNull(r.source, u?.let { (if (r.source.startsWith("v:")) "v:" else "p:") + Uri.parse(it).lastPathSegment }))
        return w
    }
    /** Not wanted: the result goes, and the item never comes back. */
    fun skip(ctx: Context, id: String) {
        val all = results(ctx); val r = all.firstOrNull { it.id == id } ?: return
        File(r.file).delete(); keep(ctx, all.filter { it.id != id }); Ledger(Prefs(ctx)).mark(r.tool, listOf(r.source))
    }

    // ---- the day's one summary ----

    private fun notes(ctx: Context) = ctx.getSharedPreferences("custom_runs_today", Context.MODE_PRIVATE)
    private fun note(ctx: Context, c: Chain, o: Made) {
        notes(ctx).edit().putString("day." + c.id, java.time.LocalDate.now().toString()).putString("line." + c.id, line(c.name, o.made.size, o.saved, o.where)).commit()
    }
    /** Today's lines from the person's own tools: (tool id, name, line). */
    fun today(ctx: Context): List<Triple<String, String, String>> {
        val p = notes(ctx); val day = java.time.LocalDate.now().toString()
        return ChainStore.load(ctx).mapNotNull { c -> if (p.getString("day." + c.id, null) != day) null else p.getString("line." + c.id, null)?.let { Triple(c.id, c.name, it) } }
    }
    fun seen(ctx: Context, tool: String) { notes(ctx).edit().remove("day.$tool").apply(); Autoruns.digest(ctx) }

    /** Set by a tapped summary: the tool whose results to open. */
    var pending by androidx.compose.runtime.mutableStateOf<String?>(null)
}

/** A runner's work at its time, done by Android's own job scheduler with no page open; the summary comes once the result is there. */
class CustomRunWork : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val running = HashMap<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val id = params.extras.getString("tool") ?: return false
        val app = applicationContext
        running[params.jobId] = scope.launch {
            runCatching { ChainStore.load(app).firstOrNull { it.id == id && CustomRuns.isOn(it) }?.let { c -> if (CustomRuns.runNow(app, c).made.isNotEmpty()) Autoruns.digest(app) } }
            jobFinished(params, false)
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean { running.remove(params.jobId)?.cancel(); return true }

    companion object {
        fun start(ctx: Context, tool: String) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            val id = 8100 + (tool.hashCode() and 0x3FF)
            if (js.getPendingJob(id) != null) return
            val job = JobInfo.Builder(id, ComponentName(ctx, CustomRunWork::class.java)).setExtras(PersistableBundle().apply { putString("tool", tool) })
                .setRequiresBatteryNotLow(true).setOverrideDeadline(3 * 3600_000L).setBackoffCriteria(5 * 60_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL).build()
            runCatching { js.schedule(job) }
        }
    }
}
