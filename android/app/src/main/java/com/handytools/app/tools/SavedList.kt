package com.handytools.app.tools

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Lists people save (medicines, invoices, receipts, their own tools…), kept so that nothing in one is ever lost. Each entry is
 * read on its own: one that can't be read used to make the whole list look empty, and the next save wrote that emptiness over
 * everything. Now it's left out of the list and carried along, as it was, by every save. A file that can't be read at all is
 * put aside before a new one takes its place, and a save is finished or it isn't there: never half a file.
 */
object SavedList {
    /** Every entry [one] can read. */
    fun <T : Any> parse(raw: String?, one: (JSONObject) -> T?): List<T> {
        val a = array(raw) ?: return emptyList()
        return (0 until a.length()).mapNotNull { i -> read(a, i, one) }
    }
    fun <T : Any> read(f: File, one: (JSONObject) -> T?): List<T> = parse(text(f), one)

    /** [items] as they're about to be saved, and after them the entries of [old] that [one] can't read. */
    fun <T : Any> keeping(old: String?, items: JSONArray, one: (JSONObject) -> T?): JSONArray {
        val a = array(old) ?: return items
        for (i in 0 until a.length()) if (read(a, i, one) == null) items.put(a.get(i))
        return items
    }

    /** Saves [items] over [f]. False when it couldn't be, and then [f] is as it was. */
    @Synchronized fun <T : Any> write(f: File, items: JSONArray, one: (JSONObject) -> T?): Boolean {
        val old = text(f)
        if (f.exists() && f.length() > 0 && array(old) == null && !setAside(f)) return false
        return replace(f, keeping(old, items, one).toString())
    }

    /** The whole text at once: a phone that dies halfway leaves the old file. */
    fun replace(f: File, text: String): Boolean = runCatching {
        f.parentFile?.mkdirs()
        // 26 Dec (diary-recover, owner: no saved thing lost on an update): the file as it was stays as .prev1, the one before as
        // .prev2, whenever it changes (SafeStore.previous reads them back).
        if (f.exists() && f.length() > 0) {
            val now = runCatching { f.readText() }.getOrNull()
            if (now == text) return@runCatching
            val p1 = File(f.path + ".prev1"); val p2 = File(f.path + ".prev2")
            if (p1.exists()) p1.copyTo(p2, overwrite = true)
            f.copyTo(p1, overwrite = true)
        }
        val tmp = File(f.parentFile, f.name + ".new")
        tmp.outputStream().use { o -> o.write(text.toByteArray()); o.fd.sync() }
        if (!tmp.renameTo(f)) { f.delete(); check(tmp.renameTo(f)) }
    }.isSuccess

    /** A file that can't be read, kept beside the new one under its own name (the newest five). */
    fun setAside(f: File): Boolean {
        val mine = f.parentFile?.listFiles { x -> x.name.startsWith(f.name + ".unread-") }.orEmpty().sortedBy { it.name }
        mine.dropLast(4).forEach { it.delete() }
        return f.renameTo(File(f.parentFile, "${f.name}.unread-${System.currentTimeMillis()}"))
    }

    private fun <T : Any> read(a: JSONArray, i: Int, one: (JSONObject) -> T?): T? = runCatching { a.optJSONObject(i)?.let(one) }.getOrNull()
    private fun text(f: File): String? = runCatching { if (f.exists()) f.readText() else null }.getOrNull()
    private fun array(raw: String?): JSONArray? = raw?.takeIf { it.isNotBlank() }?.let { runCatching { JSONArray(it) }.getOrNull() }
}
