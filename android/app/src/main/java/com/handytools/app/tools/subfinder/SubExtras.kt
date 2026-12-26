package com.handytools.app.tools.subfinder

import android.content.Context
import com.handytools.app.tools.SavedList
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import java.io.File

/**
 * The subscriptions on this phone (twin of iOS `SubStore`): the last check joined with every new one, plus anything typed in by
 * hand. A file of its own in the app's private folder; a deleted one goes to Recently deleted.
 */
object SubStore {
    val changed = MutableStateFlow(0)
    fun file(ctx: Context) = File(ctx.filesDir, "subscriptions.json")
    private fun atFile(ctx: Context) = File(ctx.filesDir, "subscriptions-at.txt")

    private fun one(o: org.json.JSONObject): SubFinder.Sub? = runCatching { SubFinder.fromJson(o) }.getOrNull()
    fun subs(ctx: Context): List<SubFinder.Sub>? = file(ctx).takeIf { it.exists() }?.let { f -> SavedList.read(f, ::one) }
    fun at(ctx: Context): Long? = runCatching { atFile(ctx).readText().trim().toLong() }.getOrNull()

    private fun keep(ctx: Context, s: List<SubFinder.Sub>, checked: Boolean) {
        val a = JSONArray(); s.forEach { a.put(SubFinder.toJson(it)) }
        SavedList.write(file(ctx), a, ::one)
        if (checked) runCatching { atFile(ctx).writeText(System.currentTimeMillis().toString()) }
        changed.value++
    }
    /** A new check: joined with what's kept, never undoing what was typed in. */
    fun take(ctx: Context, found: List<SubFinder.Sub>) = keep(ctx, SubFinder.joined(subs(ctx) ?: emptyList(), found), found.isNotEmpty())
    fun put(ctx: Context, s: SubFinder.Sub, was: String? = null) {
        val all = (subs(ctx) ?: emptyList()).toMutableList()
        val i = all.indexOfFirst { it.name == (was ?: s.name) }
        if (i >= 0) all[i] = s else all += s
        keep(ctx, all.sortedByDescending { it.perYear }, false)
    }
    /** Into Recently deleted first, then off the list. */
    fun remove(ctx: Context, s: SubFinder.Sub) {
        com.handytools.app.tools.bin.AppBin.keep(ctx, "subscription", s.name, file(ctx), idKey = "name", idValue = s.name)
        keep(ctx, (subs(ctx) ?: emptyList()).filter { it.name != s.name }, false)
    }
}
