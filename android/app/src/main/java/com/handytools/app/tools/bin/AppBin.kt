package com.handytools.app.tools.bin

import com.handytools.app.tools.SavedList
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Tenzy's own Recently deleted (29 Nov, Manan: "never delete user files permanently"), the same as on iPhone. Anything
 * deleted inside Tenzy — a saved tool, a kept result, a voice note, a receipt, an invoice, a sheet — moves here with its
 * files first, stays 30 days, and comes back with one tap from Settings › Recently deleted. After 30 days it goes for good.
 *
 * Every store here keeps a JSON array in a file, so an item is kept as its own JSON object and put back into that array.
 */
object AppBin {
    const val DAYS = 30
    private const val DAY = 86_400_000L

    data class Entry(
        val id: String, val kind: String, val title: String, val date: Long,
        /** The store's array file, relative to filesDir ("" for a file kept on its own, like a sheet). */
        val store: String, val idKey: String, val item: String,
        /** File name in the entry's folder → where it lived, relative to filesDir. */
        val files: Map<String, String>,
    ) {
        fun daysLeft(now: Long = System.currentTimeMillis()): Int = maxOf(0, DAYS - ((now - date) / DAY).toInt())
    }

    /** Bumped whenever something goes in or comes out, so screens showing the list refresh. */
    val changed = MutableStateFlow(0)

    private fun root(ctx: Context) = File(ctx.filesDir, "RecentlyDeleted").also { it.mkdirs() }
    private fun index(ctx: Context) = File(root(ctx), "index.json")
    private fun rel(ctx: Context, f: File): String = f.absoluteFile.relativeTo(ctx.filesDir.absoluteFile).path

    /**
     * Keeps the item whose [idKey] is [idValue] in the JSON array [store], plus [files], before the store removes it.
     * Never blocks a delete: an item that can't be read is kept by its title alone.
     */
    fun keep(ctx: Context, kind: String, title: String, store: File?, idKey: String = "id", idValue: Any? = null, files: List<File> = emptyList(), now: Long = System.currentTimeMillis(), whole: JSONObject? = null) {
        val item = whole?.toString() ?: runCatching {
            val a = JSONArray(store!!.readText())
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.first { it.opt(idKey)?.toString() == idValue.toString() }.toString()
        }.getOrDefault("{}")
        val id = java.util.UUID.randomUUID().toString()
        val dir = File(root(ctx), id).also { it.mkdirs() }
        val kept = mutableMapOf<String, String>()
        files.filter { it.exists() }.forEachIndexed { n, src ->
            val name = "$n-${src.name}"
            val dst = File(dir, name)
            if (!src.renameTo(dst)) runCatching { if (src.isDirectory) src.copyRecursively(dst) else src.copyTo(dst) }
            if (dst.exists()) kept[name] = rel(ctx, src)
        }
        val e = Entry(id, kind, title.ifBlank { label(kind) }, now, store?.let { rel(ctx, it) } ?: "", idKey, item, kept)
        save(ctx, all(ctx, purge = false) + e)
        changed.value++
        DeletedNotice.show(ctx, DeletedNotice.APP)
    }

    /** Everything kept, newest first; anything past 30 days is removed for good on the way. */
    fun all(ctx: Context, now: Long = System.currentTimeMillis(), purge: Boolean = true): List<Entry> {
        val list = SavedList.read(index(ctx), this::one)
        if (!purge) return list
        val old = list.filter { now - it.date > DAYS * DAY }
        if (old.isNotEmpty()) {
            old.forEach { File(root(ctx), it.id).deleteRecursively() }
            save(ctx, list - old.toSet())
        }
        return (list - old.toSet()).sortedByDescending { it.date }
    }

    private fun one(o: JSONObject): Entry {
        val fo = o.optJSONObject("files") ?: JSONObject()
        return Entry(o.getString("id"), o.getString("kind"), o.getString("title"), o.getLong("date"), o.optString("store"),
            o.optString("idKey", "id"), o.optString("item", "{}"), fo.keys().asSequence().associateWith { fo.getString(it) })
    }

    /** Puts it back where it was, files first. The entry goes only when that worked. */
    /** A file whose folder Tenzy can't reach any more: the page asks for the folder again. */
    val needsFolder = MutableStateFlow<Entry?>(null)

    fun restore(ctx: Context, e: Entry, into: android.net.Uri? = null): Boolean {
        val dir = File(root(ctx), e.id)
        // Contacts come back through the phone's own Contacts app: it opens the saved card and the person taps Import.
        if (e.kind == "contacts") {
            val card = dir.listFiles()?.firstOrNull { it.extension == "vcf" } ?: return false
            val u = runCatching { androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", card) }.getOrNull() ?: return false
            val ok = runCatching {
                ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(u, "text/x-vcard")
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
            return ok   // kept in the bin until 30 days, in case the import is cancelled
        }
        // A file from a folder of the person's goes back to that folder; without access to it any more, the folder is asked for again.
        if (e.kind == "folderfile") {
            val kept = dir.listFiles()?.firstOrNull() ?: return false
            when (com.handytools.app.tools.reclaim.FileSpace.putBack(ctx, JSONObject(e.item), kept, into)) {
                com.handytools.app.tools.reclaim.FileSpace.Back.DONE -> { dir.deleteRecursively(); save(ctx, all(ctx, purge = false).filter { it.id != e.id }); changed.value++; return true }
                com.handytools.app.tools.reclaim.FileSpace.Back.NO_ACCESS -> { needsFolder.value = e; return false }
                else -> return false
            }
        }
        if (e.kind == "reminder") {
            if (runCatching { com.handytools.app.tools.builder.OwnReminders.putBack(ctx, JSONObject(e.item)) }.isFailure) return false
        }
        for ((name, where) in e.files) {
            val dst = File(ctx.filesDir, where)
            if (dst.exists()) continue
            dst.parentFile?.mkdirs()
            val src = File(dir, name)
            if (!src.renameTo(dst) && runCatching { if (src.isDirectory) src.copyRecursively(dst) else src.copyTo(dst) }.isFailure) return false
        }
        if (e.store.isNotEmpty()) {
            val ok = runCatching {
                val f = File(ctx.filesDir, e.store)
                val a = if (f.exists()) JSONArray(f.readText()) else JSONArray()
                val o = JSONObject(e.item)
                val there = (0 until a.length()).any { a.optJSONObject(it)?.opt(e.idKey)?.toString() == o.opt(e.idKey)?.toString() }
                if (!there && o.length() > 0) {
                    val out = JSONArray().put(o)
                    for (i in 0 until a.length()) out.put(a.get(i))
                    check(SavedList.replace(f, out.toString()))
                }
            }.isSuccess
            if (!ok) return false
        }
        if (e.kind == "subscription") com.handytools.app.tools.subfinder.SubStore.changed.value++
        dir.deleteRecursively()
        save(ctx, all(ctx, purge = false).filter { it.id != e.id })
        changed.value++
        return true
    }

    fun label(kind: String): String = when (kind) {
        "tool" -> "Helper"; "result" -> "Result"; "voiceNote" -> "Voice note"; "receipt" -> "Receipt"; "letter" -> "Letter"
        "invoice" -> "Invoice"; "sheet" -> "Sheet"; "contacts" -> "Contacts"; "folderfile" -> "File"; "reminder" -> "Reminder"; "translation" -> "Translation"; "subscription" -> "Subscription"; else -> "Item"
    }

    private fun save(ctx: Context, list: List<Entry>) {
        val a = JSONArray()
        list.forEach { e ->
            a.put(JSONObject().put("id", e.id).put("kind", e.kind).put("title", e.title).put("date", e.date).put("store", e.store)
                .put("idKey", e.idKey).put("item", e.item).put("files", JSONObject(e.files as Map<*, *>)))
        }
        SavedList.write(index(ctx), a, this::one)
    }
}
