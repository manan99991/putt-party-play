package com.handytools.app.tools.power

import android.content.Context
import android.net.Uri
import com.handytools.app.HandyApp
import java.io.File
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject

/**
 * What was picked for or sent to Tenzy, kept in its own folder while it's in use. The phone closes an app in the background to
 * save memory, and with it went the right to read the files: the person came back to "Nothing came through from that app".
 * One batch at a time; the next one replaces it, and a fresh start of the app clears it.
 */
object ArrivalsKept {
    class Was(val uris: List<Uri>, val one: Uri?, val opening: Uri?, val pages: List<Uri>)
    private const val MOST = 600L * 1024 * 1024
    private val copies = java.util.concurrent.ConcurrentHashMap<String, String>()
    @Volatile private var batch = 0L
    private fun dir(ctx: Context) = File(ctx.filesDir, "arrived")
    private fun list(ctx: Context) = File(dir(ctx), "list.json")

    /** Copies [uris], away from the screen. Already our own files (copies from before) stay as they are. */
    fun keep(uris: List<Uri>) {
        val ctx = runCatching { HandyApp.instance }.getOrNull() ?: return
        val now = System.nanoTime(); batch = now
        thread(name = "arrivals") {
            val into = File(dir(ctx), now.toString()); var used = 0L
            write(ctx)
            uris.forEachIndexed { i, u ->
                if (batch != now) return@thread
                val held = copies[u.toString()]?.takeIf { File(it).exists() }
                if (u.authority == ctx.packageName + ".fileprovider" || held != null) return@forEachIndexed
                runCatching {
                    val f = File(File(into, "$i").also { it.mkdirs() }, MediaEngine.displayName(ctx, u).replace('/', '_').ifBlank { "file" }.takeLast(120))
                    (ctx.contentResolver.openInputStream(u) ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { s -> f.outputStream().use { o ->
                        val b = ByteArray(1 shl 16)
                        while (true) { val n = s.read(b); if (n < 0) break; used += n; if (used > MOST || batch != now || dir(ctx).usableSpace < 200L * 1024 * 1024) { f.delete(); return@thread }; o.write(b, 0, n) }
                    } }
                    copies[u.toString()] = f.path; write(ctx)
                }
            }
            // The batch before this one isn't needed any more.
            if (batch == now) dir(ctx).listFiles()?.filter { it.isDirectory && it != into && copies.none { c -> c.value.startsWith(it.path + "/") && uris.any { u -> u.toString() == c.key } } }?.forEach { it.deleteRecursively() }
        }
    }
    /** Which page was opened since: remembered too, so Back still works. */
    fun note() { val ctx = runCatching { HandyApp.instance }.getOrNull() ?: return; if (dir(ctx).exists()) thread { write(ctx) } }

    @Synchronized private fun write(ctx: Context) { runCatching {
        dir(ctx).mkdirs()
        fun all(l: List<Uri>) = JSONArray().also { a -> l.forEach { a.put(it.toString()) } }
        val o = JSONObject().put("uris", all(FileArrivals.uris)).put("pages", all(FileArrivals.allPages())).put("one", FileArrivals.one?.toString() ?: "").put("opening", FileArrivals.opening?.toString() ?: "")
            .put("copies", JSONObject(copies.toMap() as Map<*, *>))
        val t = File(dir(ctx), "list.tmp"); t.writeText(o.toString()); t.renameTo(list(ctx))
    } }

    /** What was there, each as the copy kept of it; one with no copy as it was, if it can still be read. */
    @Synchronized fun read(ctx: Context): Was? { return runCatching {
        val o = JSONObject(list(ctx).readText()); val c = o.optJSONObject("copies") ?: JSONObject()
        fun now(s: String): Uri? = if (s.isBlank()) null else c.optString(s).takeIf { it.isNotBlank() && File(it).exists() }?.let { com.handytools.app.tools.Share.address(ctx, File(it)) }
            ?: Uri.parse(s).takeIf { u -> runCatching { (ctx.contentResolver.openInputStream(u) ?: throw java.io.FileNotFoundException("this file can\'t be opened")).close() }.isSuccess }
        fun all(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
        val uris = all("uris").mapNotNull(::now); if (uris.isEmpty()) return@runCatching null
        Was(uris, now(o.optString("one")), now(o.optString("opening")), all("pages").map { now(it) ?: Uri.EMPTY })
    }.getOrNull() }

    /** A fresh start: nothing was left half done, so nothing is kept. */
    fun clear(ctx: Context) { batch = System.nanoTime(); copies.clear(); thread { dir(ctx).deleteRecursively() } }
    internal fun copied(u: Uri): Boolean = copies.containsKey(u.toString())
}
