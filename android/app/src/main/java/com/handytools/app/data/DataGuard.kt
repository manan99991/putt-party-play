package com.handytools.app.data

import android.content.Context
import androidx.core.content.pm.PackageInfoCompat
import java.io.File

/**
 * 26 Dec owner rule: no saved thing is ever lost on an app update.
 * On the first start of a new app version, before anything reads its data: every saved store (small data files in the
 * app's folder, the settings files and the databases) is copied to files/backups/<old version>/; the last 2 are kept.
 * Then each store's migration chain runs from the version it was written by to today's, one step at a time; a step that
 * fails leaves the store as it was.
 */
object DataGuard {
    /** steps[store][n] turns version n's text into version n+1's. Every store is at version 1 today. */
    val current: Map<String, Int> = mapOf("*" to 1)
    val steps: MutableMap<String, Map<Int, (String) -> String?>> = mutableMapOf()
    private const val KEEP = 2
    private const val MAX = 8_000_000L
    private val kinds = setOf("json", "day", "xml", "db", "db-wal", "db-shm")

    fun onLaunch(ctx: Context) = runCatching {
        val p = ctx.getSharedPreferences("dataguard", 0)
        val v = PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0))
        val last = p.getLong("version", -1)
        if (last == v) return@runCatching
        val base = File(ctx.filesDir, "backups")
        if (last >= 0) backUp(ctx, File(base, "v$last"))
        migrate(ctx)
        (base.listFiles() ?: emptyArray()).sortedByDescending { it.lastModified() }.drop(KEEP).forEach { it.deleteRecursively() }
        p.edit().putLong("version", v).apply()
    }

    fun backUp(ctx: Context, dest: File) {
        if (dest.exists()) return
        val root = ctx.filesDir.parentFile ?: return
        for (dir in listOf("files", "shared_prefs", "databases")) {
            val from = File(root, dir); if (!from.exists()) continue
            from.walkTopDown().onEnter { it.name != "backups" && it.name != "cache" && it.name != "db-backup" }.filter { f ->
                f.isFile && f.length() <= MAX && (f.extension.lowercase() in kinds || f.name.endsWith(".db-wal") || f.name.endsWith(".db-shm") || f.name.startsWith(".key"))
            }.forEach { f -> runCatching { f.copyTo(File(dest, dir + "/" + f.relativeTo(from).path), overwrite = false) } }
        }
    }

    fun migrate(ctx: Context) {
        val p = ctx.getSharedPreferences("dataguard", 0)
        for ((store, chain) in steps) {
            val have = p.getInt("v.$store", 1); val want = current[store] ?: current["*"] ?: 1
            if (have >= want) continue
            val f = File(ctx.filesDir, store)
            if (f.exists()) {
                var t: String? = f.readText()
                for (n in have until want) { t = t?.let { chain[n]?.invoke(it) }; if (t == null) break }
                if (t != null) SafeStore.write(f, t)
            }
            p.edit().putInt("v.$store", want).apply()
        }
    }
}
