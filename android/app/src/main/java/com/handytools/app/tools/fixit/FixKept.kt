package com.handytools.app.tools.fixit

import com.handytools.app.tools.SavedList
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Fixes looked at, with the steps already done, so a job begun today goes on tomorrow (twin of iOS `FixKept`). On the phone
 * only, in the app's private folder; the photo isn't kept. The newest 30.
 */
class FixKept(private val file: File) {
    data class Item(val answer: FixIt.Answer, val done: Set<Int> = emptySet(), val at: Long = System.currentTimeMillis(), val fixed: Boolean = false) {
        val id: String get() = answer.id + "|" + answer.title
    }
    val changed = MutableStateFlow(0)
    var items: List<Item> = read(); private set

    private fun read(): List<Item> = SavedList.read(file) { o ->
        runCatching {
            val id = o.getString("id"); val a = FixIt.answer(id) ?: FixIt.codes.firstOrNull { it.answer.id == id }?.answer ?: return@runCatching null
            val d = o.optJSONArray("done") ?: JSONArray()
            Item(a, (0 until d.length()).map { d.getInt(it) }.toSet(), o.optLong("at"), o.optBoolean("fixed"))
        }.getOrNull()
    }
    private fun save() {
        items = items.sortedByDescending { it.at }.take(30)
        val a = JSONArray()
        items.forEach { i -> a.put(JSONObject().put("id", i.answer.id).put("done", JSONArray(i.done.sorted())).put("at", i.at).put("fixed", i.fixed)) }
        SavedList.write(file, a) { it }
        changed.value++
    }
    fun item(a: FixIt.Answer): Item? = items.firstOrNull { it.id == Item(a).id }
    /** Opened: it's in the list from now on. One that was finished starts afresh. */
    fun open(a: FixIt.Answer, now: Long = System.currentTimeMillis()) {
        var i = item(a) ?: Item(a); if (i.fixed) i = i.copy(done = emptySet(), fixed = false)
        items = listOf(i.copy(at = now)) + items.filter { it.id != i.id }; save()
    }
    fun tick(a: FixIt.Answer, step: Int) {
        val i = item(a) ?: return
        val done = if (step in i.done) i.done - step else i.done + step
        items = items.map { if (it.id == i.id) it.copy(done = done) else it }; save()
    }
    fun fixed(a: FixIt.Answer) { val i = item(a) ?: return; items = items.map { if (it.id == i.id) it.copy(fixed = true) else it }; save() }

    companion object {
        @Volatile private var one: FixKept? = null
        fun shared(ctx: android.content.Context): FixKept = one ?: synchronized(this) { one ?: FixKept(File(ctx.filesDir, "fixes.json")).also { one = it } }
    }
}
