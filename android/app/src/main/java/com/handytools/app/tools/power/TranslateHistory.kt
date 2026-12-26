package com.handytools.app.tools.power

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What was translated before, kept on this phone (the iPhone's TranslateHistory, 24 Dec): the last 200, and every one with a star.
 *  A deleted one goes to Recently deleted for 30 days. */
object TranslateHistory {
    data class Item(val id: String, val from: String, val to: String, val text: String, val result: String, val date: Long, val star: Boolean = false) {
        fun json(): JSONObject = JSONObject().put("id", id).put("from", from).put("to", to).put("text", text).put("result", result).put("date", date).put("star", star)
        companion object { fun of(o: JSONObject) = Item(o.optString("id"), o.optString("from"), o.optString("to"), o.optString("text"), o.optString("result"), o.optLong("date"), o.optBoolean("star")) }
    }
    const val MOST = 200
    val changed = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun file(ctx: Context) = File(ctx.filesDir, "translations-kept.json")
    fun all(ctx: Context): List<Item> = runCatching { JSONArray(file(ctx).readText()).let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(Item::of) } } }.getOrDefault(emptyList())
    private fun save(ctx: Context, list: List<Item>) { runCatching { com.handytools.app.data.SafeStore.write(file(ctx), JSONArray().apply { list.forEach { put(it.json()) } }.toString()) }; changed.value++ }

    /** The same again moves to the top with its star; past [most] the oldest without a star goes. Pure. */
    fun added(list: List<Item>, i: Item, most: Int = MOST): List<Item> {
        val star = list.firstOrNull { it.text == i.text && it.to == i.to }?.star ?: false
        var plain = 0
        return (listOf(i.copy(star = star)) + list.filterNot { it.text == i.text && it.to == i.to }).filter { x -> x.star || ++plain <= most }
    }
    /** Starred ones on top; [q] looked for in what was written and in its translation. Pure. */
    fun found(list: List<Item>, q: String): List<Item> {
        val t = q.trim()
        val hit = if (t.isEmpty()) list else list.filter { it.text.contains(t, true) || it.result.contains(t, true) }
        return hit.filter { it.star } + hit.filterNot { it.star }
    }

    fun add(ctx: Context, from: String, to: String, text: String, result: String) {
        if (text.isBlank() || result.isBlank()) return
        save(ctx, added(all(ctx), Item(java.util.UUID.randomUUID().toString(), from, to, text.trim(), result.trim(), System.currentTimeMillis())))
    }
    fun toggle(ctx: Context, id: String) = save(ctx, all(ctx).map { if (it.id == id) it.copy(star = !it.star) else it })
    fun delete(ctx: Context, i: Item) {
        com.handytools.app.tools.bin.AppBin.keep(ctx, "translation", i.text.take(60), file(ctx), "id", i.id)
        save(ctx, all(ctx).filterNot { it.id == i.id })
    }
}
