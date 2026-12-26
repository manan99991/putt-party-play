package com.handytools.app.data

import java.io.File

/**
 * 26 Dec owner rule: no saved thing is ever lost, on an update or otherwise. Every saved list is written through here:
 * the file as it was is kept as .prev1 (and the one before as .prev2) whenever it changes, and the new one is written to
 * a temporary file first and moved into place, so a crash mid-write or a list read wrong and saved back empty can
 * always be undone from the copy.
 */
object SafeStore {
    fun write(f: File, text: String) {
        f.parentFile?.mkdirs()
        if (f.exists()) {
            val now = runCatching { f.readText() }.getOrNull()
            if (now == text) return
            if (!now.isNullOrBlank()) {
                val p1 = File(f.path + ".prev1"); val p2 = File(f.path + ".prev2")
                if (p1.exists()) p1.copyTo(p2, overwrite = true)
                f.copyTo(p1, overwrite = true)
            }
        }
        val tmp = File(f.path + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) { f.writeText(text); tmp.delete() }
    }

    /** The newest copy kept before the last change, for a reader that found the file unreadable. */
    fun previous(f: File): String? = listOf(".prev1", ".prev2").map { File(f.path + it) }.firstOrNull { it.exists() }?.readText()

    /** A saved list kept in settings: the value as it was stays under "<key>.prev1" whenever it changes. */
    fun putPrefs(p: android.content.SharedPreferences, key: String, text: String) {
        val now = p.getString(key, null)
        if (now == text) return
        p.edit().apply { if (!now.isNullOrBlank() && now != "[]") putString("$key.prev1", now) }.putString(key, text).apply()
    }

    /** Each item read on its own: one that can't be read is skipped, never the whole list. */
    inline fun <T> each(a: org.json.JSONArray, read: (org.json.JSONObject) -> T): List<T> =
        (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { o -> runCatching { read(o) }.getOrNull() } }
}
