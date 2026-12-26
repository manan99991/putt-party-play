package com.handytools.app.tools.reclaim

import android.content.Context
import android.net.Uri
import android.os.StatFs
import com.handytools.app.I18n
import com.handytools.app.tools.shrink.ShrinkEngine
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.ceil

/**
 * Free up gigabytes, the parts that keep a long run honest (25 Dec, Manan: "40+ minutes, a rising estimate, and no
 * results until the end"). The same rules as the iPhone's ReclaimRun:
 * biggest first, two or three at once, time left from bytes (not item count), and saved after every item so a
 * stopped run carries on where it stopped. The pure parts are unit-tested on the JVM.
 */
object ReclaimRun {
    /** Biggest first; equal sizes keep their order. */
    fun <T> order(items: List<T>, bytes: (T) -> Long): List<T> =
        items.withIndex().sortedWith(compareByDescending<IndexedValue<T>> { bytes(it.value) }.thenBy { it.index }).map { it.value }

    /** Three on a cool phone, two normally, one when hot or saving power. */
    fun atOnce(powerSave: Boolean, hot: Boolean, cores: Int): Int = when {
        powerSave || hot -> 1
        cores >= 6 -> 3
        else -> 2
    }

    /** Milliseconds left from bytes done; null until 8 s and 2% are behind it, so the first guess isn't wild. */
    fun msLeft(doneBytes: Double, totalBytes: Double, elapsedMs: Long): Long? {
        if (totalBytes <= 0 || elapsedMs < 8_000 || doneBytes < totalBytes * 0.02) return null
        val rate = doneBytes / elapsedMs
        if (rate <= 0) return null
        return maxOf(0L, ((totalBytes - doneBytes) / rate).toLong())
    }

    fun leftLine(ms: Long?): String {
        if (ms == null) return I18n.t("Working out the time left…")
        if (ms < 60_000) return I18n.t("Under a minute left")
        val m = ceil(ms / 60_000.0).toInt()
        return if (m < 60) I18n.t("About %d min left").replace("%d", m.toString())
        else I18n.t("About %d h %d min left").replaceFirst("%d", (m / 60).toString()).replaceFirst("%d", (m % 60).toString())
    }

    data class Done(val id: String, val file: String, val after: Long, val worstDb: Double, val isVideo: Boolean, val item: ShrinkEngine.Item)
    data class Todo(val item: ShrinkEngine.Item, val isVideo: Boolean)
    data class State(val todo: List<Todo>, val done: List<Done>, val skipped: List<String>, val kept: List<String> = emptyList())

    /** After one item: moves it from to-do to done (or skipped). Pure. */
    fun finish(s: State, id: String, made: Done?): State = State(
        todo = s.todo.filter { it.item.uri.toString() != id },
        done = if (made != null) s.done.filter { it.id != id } + made else s.done,
        skipped = if (made == null && id !in s.skipped) s.skipped + id else s.skipped,
        kept = s.kept,
    )

    fun unfinished(s: State?): Boolean = s != null && (s.todo.isNotEmpty() || s.done.any { it.id !in s.kept })

    // MARK: JSON (org.json is on every Android phone and in the JVM tests via the android jar stubs' real copy)

    fun toJson(s: State): String = JSONObject().apply {
        put("todo", JSONArray(s.todo.map { t -> itemJson(t.item).put("video", t.isVideo) }))
        put("done", JSONArray(s.done.map { d -> JSONObject().apply { put("id", d.id); put("file", d.file); put("after", d.after); put("db", d.worstDb); put("video", d.isVideo); put("item", itemJson(d.item)) } }))
        put("skipped", JSONArray(s.skipped)); put("kept", JSONArray(s.kept))
    }.toString()

    fun fromJson(j: String): State? = runCatching {
        val o = JSONObject(j)
        val t = o.getJSONArray("todo"); val d = o.getJSONArray("done"); val sk = o.getJSONArray("skipped"); val k = o.optJSONArray("kept") ?: JSONArray()
        State(
            todo = (0 until t.length()).map { n -> val x = t.getJSONObject(n); Todo(itemFrom(x), x.getBoolean("video")) },
            done = (0 until d.length()).map { n -> val x = d.getJSONObject(n); Done(x.getString("id"), x.getString("file"), x.getLong("after"), x.getDouble("db"), x.getBoolean("video"), itemFrom(x.getJSONObject("item"))) },
            skipped = (0 until sk.length()).map { sk.getString(it) },
            kept = (0 until k.length()).map { k.getString(it) },
        )
    }.getOrNull()

    private fun itemJson(i: ShrinkEngine.Item) = JSONObject().apply {
        put("uri", i.uri.toString()); put("bytes", i.bytes); put("name", i.name); put("taken", i.taken); put("dur", i.durationMs)
        put("w", i.width); put("h", i.height); put("folder", i.folder ?: ""); put("mime", i.mime)
    }
    private fun itemFrom(x: JSONObject) = ShrinkEngine.Item(Uri.parse(x.getString("uri")), x.getLong("bytes"), x.getString("name"), x.getLong("taken"), x.getLong("dur"),
        x.getInt("w"), x.getInt("h"), x.getString("folder").ifEmpty { null }, x.getString("mime"))

    private fun file(ctx: Context, key: String) = File(ctx.filesDir, "$key-run.json")
    private val lock = Any()
    fun save(ctx: Context, s: State, key: String = "reclaim") = synchronized(lock) { runCatching { val f = file(ctx, key); val tmp = File(f.path + ".tmp"); tmp.writeText(toJson(s)); tmp.renameTo(f) } }
    fun load(ctx: Context, key: String = "reclaim"): State? = synchronized(lock) { runCatching { file(ctx, key).takeIf { it.exists() }?.readText()?.let { fromJson(it) } }.getOrNull() }
    fun update(ctx: Context, key: String = "reclaim", change: (State) -> State) = synchronized(lock) {
        val s = runCatching { file(ctx, key).takeIf { it.exists() }?.readText()?.let { fromJson(it) } }.getOrNull() ?: return@synchronized
        runCatching { val f = file(ctx, key); val tmp = File(f.path + ".tmp"); tmp.writeText(toJson(change(s))); tmp.renameTo(f) }
    }
    fun clear(ctx: Context, key: String = "reclaim") { synchronized(lock) { file(ctx, key).delete() } }

    /** Free space on the phone's main storage. */
    fun freeBytes(ctx: Context): Long = runCatching { StatFs(ctx.filesDir.path).availableBytes }.getOrDefault(0L)
}
