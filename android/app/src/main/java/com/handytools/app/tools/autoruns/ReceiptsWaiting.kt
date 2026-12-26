package com.handytools.app.tools.autoruns

import android.content.Context
import com.handytools.app.tools.receipts.ExpenseCheck
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Receipts found in the person's photos that aren't in the expense sheet yet. Each waits here, however many days it takes,
 * until it's added or skipped; after that it never comes back (it's known by its photo and by what the picture looks like).
 * Kept in the app's own files. The rules are in [State], pure, so they're unit-tested.
 */
object ReceiptsWaiting {
    data class Look(val looks: Long, val total: String)

    data class State(val waiting: List<PaperFinds.Receipt> = emptyList(), val dealtIds: Set<String> = emptySet(), val dealtLooks: List<Look> = emptyList(),
                     /** Photos already read, receipts or not: they aren't read again. */ val read: Set<String> = emptySet(),
                     /** Where the first look began; every later one starts there too, a month back at most. */ val from: Long = 0L) {
        private fun row(r: PaperFinds.Receipt) = ExpenseCheck.Row(if (r.dated) r.dateMs?.let { day(it) }.orEmpty() else "", r.merchant, r.total.toDoubleOrNull(), r.tax.toDoubleOrNull())
        private fun same(a: PaperFinds.Receipt, b: PaperFinds.Receipt) = a.photo == b.photo || (ExpenseCheck.alike(a.looks, b.looks) && a.total == b.total) ||
            // No day printed on either, photographed on different days: two receipts, unless the pictures say otherwise.
            (ExpenseCheck.same(row(a), row(b)) && (a.dated || b.dated || a.taken <= 0 || b.taken <= 0 || day(a.taken) == day(b.taken)))
        fun knows(r: PaperFinds.Receipt) = r.photo in dealtIds || dealtLooks.any { ExpenseCheck.alike(it.looks, r.looks) && it.total == r.total }

        /** [r] joins the ones waiting, unless it was dealt with before; a better reading of one already here takes its place. */
        fun offered(r: PaperFinds.Receipt): State {
            if (knows(r)) return this
            val i = waiting.indexOfFirst { same(it, r) }
            if (i < 0) return copy(waiting = waiting + r)
            return if (ExpenseCheck.worth(row(r)) > ExpenseCheck.worth(row(waiting[i]))) copy(waiting = waiting.toMutableList().also { it[i] = r }) else this
        }
        /** Added or skipped. */
        fun dealt(rs: List<PaperFinds.Receipt>): State = copy(waiting = waiting.filter { w -> rs.none { it.photo == w.photo } },
            dealtIds = (dealtIds + rs.map { it.photo }).toList().takeLast(4000).toSet(), dealtLooks = (dealtLooks + rs.filter { it.looks != 0L }.map { Look(it.looks, it.total) }).takeLast(2000))
        fun putBack(r: PaperFinds.Receipt): State = copy(waiting = waiting.filter { it.photo != r.photo } + r, dealtIds = dealtIds - r.photo, dealtLooks = dealtLooks.filter { it.looks != r.looks })
        fun changed(r: PaperFinds.Receipt): State = copy(waiting = waiting.map { if (it.photo == r.photo) r else it })
        fun looked(ids: Collection<String>): State = copy(read = (read + ids).toList().takeLast(6000).toSet())
        /** What to look through: from a week before the first look, and never more than a month back. */
        fun window(now: Long): LongRange = maxOf(if (from > 0) from else now - 7 * DAY, now - 31 * DAY)..now
        fun started(now: Long): State = if (from > 0) this else copy(from = now - 7 * DAY)
    }

    private const val DAY = 86_400_000L
    fun day(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

    fun toJson(s: State): String = JSONObject().put("from", s.from).put("ids", JSONArray(s.dealtIds.toList())).put("read", JSONArray(s.read.toList()))
        .put("looks", JSONArray().apply { s.dealtLooks.forEach { put(JSONObject().put("l", it.looks.toString()).put("t", it.total)) } })
        .put("waiting", JSONArray().apply { s.waiting.forEach { r -> put(JSONObject().put("photo", r.photo).put("merchant", r.merchant).put("total", r.total).put("tax", r.tax).put("taxOdd", r.taxOdd).put("check", r.check).put("taken", r.taken)
            .put("dated", r.dated).put("saved", r.saved).put("looks", r.looks.toString()).apply { r.dateMs?.let { put("date", it) } }) } }).toString()
    fun fromJson(t: String): State {
        val o = JSONObject(t)
        fun strings(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
        fun objects(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()
        return State(objects("waiting").map { r ->
                // One kept before 24 Dec carries the photo's day as its own when none was read.
                val day = if (r.has("date")) r.getLong("date") else null; val dated = r.optBoolean("dated")
                PaperFinds.Receipt(r.getString("photo"), r.optString("merchant"), r.optString("total"), day.takeIf { dated }, r.optString("tax"), r.optBoolean("taxOdd"), dated, r.optLong("saved"), r.optString("looks").toLongOrNull() ?: 0L,
                    r.optLong("taken", if (dated) 0L else day ?: 0L), r.optBoolean("check")) },
            strings("ids").toSet(), objects("looks").map { Look(it.getString("l").toLong(), it.getString("t")) }, strings("read").toSet(), o.optLong("from"))
    }

    private fun file(ctx: Context) = File(ctx.filesDir, "receipts-waiting.json")
    @Synchronized fun load(ctx: Context): State = runCatching { fromJson(file(ctx).readText()) }.getOrDefault(State())
    /** Changes what's kept, all at once: the run, the alarm and the page can't overwrite each other. A half-written file is never left. */
    @Synchronized fun update(ctx: Context, change: (State) -> State): State {
        val s = change(load(ctx)); val tmp = File(ctx.filesDir, "receipts-waiting.tmp")
        runCatching { tmp.writeText(toJson(s)); if (!tmp.renameTo(file(ctx))) { com.handytools.app.data.SafeStore.write(file(ctx), tmp.readText()); tmp.delete() } }
        return s
    }

    /** The one line a reminder says. */
    fun notice(n: Int): String = "$n " + com.handytools.app.I18n.t(if (n == 1) "receipt waiting to go into your expense sheet." else "receipts waiting to go into your expense sheet.")
}
