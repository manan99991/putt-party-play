package com.handytools.app.tools.reclaim

import org.json.JSONArray
import org.json.JSONObject

/**
 * Where someone was on Free up space / Clean up, kept on the phone (25 Dec: after changing a permission in Settings it started afresh).
 * Android ends the app when a permission is taken back or changed, so what was on the page is gone; this brings back the step, the tab,
 * the open list and every tick, and the scan is run again to show them. Kept for an hour; done or Start over clears it. Pure.
 */
object Resume {
    const val KEEP_MS = 60 * 60_000L
    data class Was(val stage: String, val tab: Int = 0, val open: String? = null, val ticked: List<String> = emptyList(), val at: Long = 0L)

    fun write(w: Was): String = JSONObject().put("stage", w.stage).put("tab", w.tab).put("open", w.open ?: "").put("at", w.at)
        .put("ticked", JSONArray().apply { w.ticked.forEach { put(it) } }).toString()

    /** What was kept, if it's still recent and makes sense. */
    fun read(s: String?, now: Long): Was? = runCatching {
        val o = JSONObject(s ?: return null); val at = o.optLong("at")
        if (at <= 0 || now - at > KEEP_MS || now < at) return null
        val t = o.optJSONArray("ticked"); Was(o.optString("stage").ifEmpty { return null }, o.optInt("tab"), o.optString("open").ifEmpty { null }, (0 until (t?.length() ?: 0)).mapNotNull { t?.getString(it) }, at)
    }.getOrNull()

    /** The ticks that are still there after the new scan, in its order; what has gone since is left out. */
    fun ticks(kept: List<String>, found: List<String>): List<String> { val k = kept.toSet(); return found.filter { it in k } }
}
