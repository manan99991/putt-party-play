package com.handytools.app.tools.power

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * The scan being worked on, kept on the phone as it grows (the iPhone's ScanDraft). Until 23 Dec twelve scanned pages were
 * gone after one tap on Back, or a phone call that closed the app. The next scan takes its place; after 30 days it is let go.
 * It stays out of the phone's cloud backup: people scan passports and contracts.
 */
internal object ScanDraft {
    class Kept(val pages: List<DocScanPage>, val filter: DocScanFilter)
    class Waiting(val pages: Int, val saved: Long)
    private const val DAYS = 30L * 86_400_000
    private val line = Any()
    private val later = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun folder(ctx: Context) = File(ctx.noBackupFilesDir, "scan-draft")
    private fun index(ctx: Context) = File(folder(ctx), "scan.json")
    private fun read(ctx: Context): JSONObject? = runCatching { JSONObject(index(ctx).readText()) }.getOrNull()?.takeIf { (it.optJSONArray("pages")?.length() ?: 0) > 0 }

    /** How many pages wait, and since when. Quick: reads the list only. */
    fun waiting(ctx: Context, now: Long = System.currentTimeMillis()): Waiting? = synchronized(line) {
        val k = read(ctx) ?: return null
        if (now - k.optLong("saved") >= DAYS) { folder(ctx).deleteRecursively(); return null }
        Waiting(k.getJSONArray("pages").length(), k.optLong("saved"))
    }

    /** Keeps [pages] as they are now, also when the page they're on is closed the next moment. */
    fun keep(ctx: Context, pages: List<DocScanPage>, filter: DocScanFilter) { val app = ctx.applicationContext; later.launch { save(app, pages, filter) } }

    /** Pictures are written once each; only the list changes when a page is turned or moved. No pages: what was kept stays. */
    fun save(ctx: Context, pages: List<DocScanPage>, filter: DocScanFilter, now: Long = System.currentTimeMillis()): Boolean = synchronized(line) {
        val dir = folder(ctx).apply { mkdirs() }
        val list = JSONArray(); val used = hashSetOf("scan.json")
        for (p in pages) {
            val f = File(dir, p.id + ".jpg")
            if (!f.exists() && !whole(f) { o -> p.source.compress(Bitmap.CompressFormat.JPEG, 92, o) }) continue
            used += f.name
            list.put(JSONObject().put("id", p.id).put("rotation", p.rotation))
        }
        if (list.length() == 0) return false
        val words = JSONObject().put("saved", now).put("filter", filter.name).put("pages", list).toString()
        if (!whole(index(ctx)) { o -> o.write(words.toByteArray()); true }) return false
        dir.listFiles()?.forEach { if (it.name !in used) it.delete() }
        true
    }

    /** The scan as it was; a page whose picture can't be read is left out rather than losing the rest. */
    fun load(ctx: Context): Kept? = synchronized(line) {
        val k = read(ctx) ?: return null
        val a = k.getJSONArray("pages")
        val pages = (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id")
            val b = runCatching { BitmapFactory.decodeFile(File(folder(ctx), "$id.jpg").path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }) }.getOrNull() ?: return@mapNotNull null
            DocScanPage(b, o.optInt("rotation"), id)
        }
        if (pages.isEmpty()) null else Kept(pages, DocScanFilter.values().firstOrNull { it.name == k.optString("filter") } ?: DocScanFilter.COLOR)
    }

    fun clear(ctx: Context) { synchronized(line) { folder(ctx).deleteRecursively() } }

    /** A finished file or none: never half a page. */
    private fun whole(f: File, write: (java.io.OutputStream) -> Boolean): Boolean = runCatching {
        val t = File(f.path + ".new-" + UUID.randomUUID().toString().take(6))
        val ok = t.outputStream().use(write) && t.renameTo(f)
        if (!ok) t.delete()
        ok
    }.getOrDefault(false)
}
