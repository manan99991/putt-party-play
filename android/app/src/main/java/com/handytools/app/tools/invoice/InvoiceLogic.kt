package com.handytools.app.tools.invoice

import com.handytools.app.tools.SavedList
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.UUID
import kotlin.math.roundToLong

/**
 * Invoices & Quotes, the same rules as the iPhone (Business tab, 23 Nov): totals to the cent, numbers that count up
 * per kind (INV-0001, Q-0001), 3 a month free (counted when made, so deleting one doesn't hand it back), unpaid
 * invoices kept until marked paid, and "overdue" once the pay-by day has passed. Pure, so it's JVM-tested.
 */
object InvoiceLogic {
    enum class Kind { INVOICE, QUOTE }
    data class Line(val what: String, val qty: Double, val price: Double) { val amount get() = round2(qty * price) }
    data class Doc(
        val id: String = UUID.randomUUID().toString(), val kind: Kind, val number: String, val date: Long, val due: Long?,
        val from: String, val to: String, val lines: List<Line>, val taxPercent: Double, val notes: String,
        val currency: String, val paid: Boolean = false,
        /** Percent off, before tax. */ val discount: Double = 0.0,
    ) {
        val subtotal get() = round2(lines.sumOf { it.amount })
        val off get() = round2(subtotal * discount.coerceIn(0.0, 100.0) / 100)
        val tax get() = round2((subtotal - off) * taxPercent / 100)
        val total get() = round2(subtotal - off + tax)
        val who get() = to.lineSequence().firstOrNull()?.trim().orEmpty()
        fun overdue(now: Long): Boolean = kind == Kind.INVOICE && !paid && due != null && startOfDay(due) < startOfDay(now)
    }

    const val FREE_PER_MONTH = 3

    fun round2(v: Double): Double = (v * 100).roundToLong() / 100.0

    fun nextNumber(kind: Kind, after: List<Doc>): String {
        val prefix = if (kind == Kind.INVOICE) "INV-" else "Q-"
        val used = after.filter { it.kind == kind }.mapNotNull { it.number.takeLastWhile(Char::isDigit).toIntOrNull() }
        return prefix + "%04d".format((used.maxOrNull() ?: 0) + 1)
    }

    /** The invoice for a quote that was accepted: same customer, same lines, its own number, due in two weeks. */
    fun accepted(quote: Doc, after: List<Doc>, now: Long = System.currentTimeMillis()): Doc =
        quote.copy(id = UUID.randomUUID().toString(), kind = Kind.INVOICE, number = nextNumber(Kind.INVOICE, after), date = now, due = now + 14 * 86_400_000L, paid = false)

    /** Everyone invoiced or quoted before, newest first, each once. */
    fun customers(docs: List<Doc>, limit: Int = 20): List<String> =
        docs.sortedByDescending { it.date }.map { it.to.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(limit)

    /** Quotes and paid invoices, newest first: everything that isn't waiting to be paid. */
    fun earlier(docs: List<Doc>): List<Doc> = docs.filter { it.kind == Kind.QUOTE || it.paid }.sortedByDescending { it.date }

    fun left(made: Int, premium: Boolean): Int? = if (premium) null else (FREE_PER_MONTH - made).coerceAtLeast(0)

    fun sameMonth(a: Long, b: Long): Boolean {
        val x = Calendar.getInstance().apply { timeInMillis = a }; val y = Calendar.getInstance().apply { timeInMillis = b }
        return x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && x.get(Calendar.MONTH) == y.get(Calendar.MONTH)
    }

    fun startOfDay(t: Long): Long = Calendar.getInstance().apply {
        timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Unpaid invoices, soonest due first (quotes are never waiting to be paid). */
    fun unpaid(docs: List<Doc>): List<Doc> = docs.filter { it.kind == Kind.INVOICE && !it.paid }.sortedBy { it.due ?: Long.MAX_VALUE }

    /** "2 or 2.5": no trailing .0. */
    fun qty(v: Double): String = if (v == Math.floor(v)) v.toLong().toString() else v.toString()

    /** Reads "1,250.50" or "1250,50" the way people type them. */
    fun number(s: String): Double = com.handytools.app.tools.Amount.parse(s) ?: 0.0
}

/** The invoices and quotes made on this phone, kept in the app's private files. Nothing leaves the phone. */
object InvoiceStore {
    private const val PREFS = "invoice"
    private fun file(ctx: Context) = File(ctx.filesDir, "invoices.json")

    fun load(ctx: Context): List<InvoiceLogic.Doc> = SavedList.read(file(ctx), this::one)
    private fun one(o: JSONObject): InvoiceLogic.Doc {
            val ls = o.getJSONArray("lines")
            return InvoiceLogic.Doc(
                id = o.getString("id"), kind = InvoiceLogic.Kind.valueOf(o.getString("kind")), number = o.getString("number"),
                date = o.getLong("date"), due = if (o.has("due")) o.getLong("due") else null,
                from = o.optString("from"), to = o.optString("to"),
                lines = (0 until ls.length()).map { j -> ls.getJSONObject(j).let { InvoiceLogic.Line(it.getString("what"), it.getDouble("qty"), it.getDouble("price")) } },
                taxPercent = o.optDouble("tax", 0.0), notes = o.optString("notes"), currency = o.optString("currency", "$"), paid = o.optBoolean("paid"), discount = o.optDouble("discount", 0.0),
            )
    }

    private fun save(ctx: Context, docs: List<InvoiceLogic.Doc>) {
        val a = JSONArray()
        docs.forEach { d ->
            a.put(JSONObject().apply {
                put("id", d.id); put("kind", d.kind.name); put("number", d.number); put("date", d.date)
                d.due?.let { put("due", it) }
                put("from", d.from); put("to", d.to); put("tax", d.taxPercent); put("notes", d.notes); put("currency", d.currency); put("paid", d.paid); if (d.discount > 0) put("discount", d.discount)
                put("lines", JSONArray().apply { d.lines.forEach { l -> put(JSONObject().put("what", l.what).put("qty", l.qty).put("price", l.price)) } })
            })
        }
        SavedList.write(file(ctx), a, this::one)
    }

    fun add(ctx: Context, d: InvoiceLogic.Doc) {
        save(ctx, listOf(d) + load(ctx))
        val key = monthKey(d.date)
        val p = ctx.getSharedPreferences(PREFS, 0)
        p.edit().putInt(key, p.getInt(key, 0) + 1).apply()
    }
    fun setPaid(ctx: Context, id: String, paid: Boolean) = save(ctx, load(ctx).map { if (it.id == id) it.copy(paid = paid) else it })
    fun remove(ctx: Context, id: String) {
        load(ctx).firstOrNull { it.id == id }?.let { com.handytools.app.tools.bin.AppBin.keep(ctx, "invoice", "${it.number} ${it.to}".trim(), file(ctx), "id", id) }
        save(ctx, load(ctx).filterNot { it.id == id })
    }

    /** Made this month — counted when made. */
    fun madeThisMonth(ctx: Context, now: Long = System.currentTimeMillis()): Int =
        maxOf(ctx.getSharedPreferences(PREFS, 0).getInt(monthKey(now), 0), load(ctx).count { InvoiceLogic.sameMonth(it.date, now) })

    private fun monthKey(t: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = t }
        return "made.${c.get(Calendar.YEAR)}-${c.get(Calendar.MONTH) + 1}"
    }

    /** The form as it was left, so a call or a look at another page doesn't lose what was typed. */
    fun draft(ctx: Context): JSONObject? = ctx.getSharedPreferences(PREFS, 0).getString("draft", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
    fun setDraft(ctx: Context, o: JSONObject?) = ctx.getSharedPreferences(PREFS, 0).edit().apply { if (o == null) remove("draft") else putString("draft", o.toString()) }.apply()

    // The logo for the top of every page: one picture, kept with the invoices (the iPhone's, same sizes).
    private fun logoFile(ctx: Context) = File(ctx.filesDir, "invoice-logo.png")
    fun logo(ctx: Context): android.graphics.Bitmap? = logoFile(ctx).takeIf { it.exists() }?.let { android.graphics.BitmapFactory.decodeFile(it.path) }
    fun setLogo(ctx: Context, b: android.graphics.Bitmap?) {
        if (b == null) { logoFile(ctx).delete(); return }
        val k = minOf(1f, 900f / maxOf(b.width, b.height))
        val small = if (k < 1f) android.graphics.Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true) else b
        logoFile(ctx).outputStream().use { small.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Your details, typed once. */
    fun from(ctx: Context): String = ctx.getSharedPreferences(PREFS, 0).getString("from", "") ?: ""
    fun setFrom(ctx: Context, v: String) = ctx.getSharedPreferences(PREFS, 0).edit().putString("from", v).apply()
}
