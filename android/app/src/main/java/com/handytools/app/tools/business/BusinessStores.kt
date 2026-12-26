package com.handytools.app.tools.business

import com.handytools.app.tools.SavedList
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.handytools.app.I18n
import com.handytools.app.tools.bin.AppBin
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.UUID

/** The drives logged on this phone (a JSON list in the app's own folder). Deleting keeps a copy in Recently deleted. */
object MileageStore {
    fun file(ctx: Context) = File(File(ctx.filesDir, "business").also { it.mkdirs() }, "mileage.json")

    fun load(ctx: Context): List<Mileage.Trip> = SavedList.read(file(ctx), this::one).sortedByDescending { it.date }
    private fun one(o: JSONObject) =
            Mileage.Trip(o.getString("id"), o.getLong("date"), o.optString("from"), o.optString("to"), o.optString("why"), o.getDouble("miles"),
                o.optBoolean("roundTrip"), runCatching { Mileage.Purpose.valueOf(o.optString("purpose")) }.getOrDefault(Mileage.Purpose.BUSINESS),
                if (o.has("km")) o.getDouble("km") else null)

    private fun save(ctx: Context, trips: List<Mileage.Trip>) {
        val a = JSONArray()
        trips.forEach { t -> a.put(JSONObject().put("id", t.id).put("date", t.date).put("from", t.from).put("to", t.to).put("why", t.why)
            .put("miles", t.miles).put("roundTrip", t.roundTrip).put("purpose", t.purpose.name).apply { t.km?.let { put("km", it) } }) }
        SavedList.write(file(ctx), a, this::one)
    }

    fun add(ctx: Context, t: Mileage.Trip) = save(ctx, (load(ctx) + t).sortedByDescending { it.date })

    fun update(ctx: Context, t: Mileage.Trip) = save(ctx, load(ctx).map { if (it.id == t.id) t else it })

    // Kilometres or miles and the person's own rate, remembered.
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("mileage", 0)
    fun km(ctx: Context): Boolean = prefs(ctx).getBoolean("km", Mileage.Rule.usual())
    fun setKm(ctx: Context, km: Boolean) = prefs(ctx).edit().putBoolean("km", km).apply()
    fun own(ctx: Context): String = prefs(ctx).getString("rate", "").orEmpty()
    fun setOwn(ctx: Context, rate: String) = prefs(ctx).edit().putString("rate", rate).apply()
    fun rule(ctx: Context): Mileage.Rule = Mileage.Rule(km(ctx), Mileage.number(own(ctx)).takeIf { it > 0 }, PriceListStore.symbol(ctx))

    fun remove(ctx: Context, t: Mileage.Trip) {
        AppBin.keep(ctx, "trip", listOf(t.from, t.to).filter { it.isNotBlank() }.joinToString(" → ").ifBlank { t.why }, file(ctx), "id", t.id)
        save(ctx, load(ctx).filter { it.id != t.id })
    }

    /** The year's drives as a real Excel file ("Send spreadsheet" sent a .csv). */
    fun sheetFile(ctx: Context, year: Int): File? = csvFile(ctx, year)?.let { csv ->
        val rows = csv.readLines().filter { it.isNotBlank() }.map { com.handytools.app.tools.receipts.ExpenseCheck.fields(it) }
        com.handytools.app.tools.scancsv.DataGrab.workbook(rows, "Mileage $year")?.let { b -> File(csv.parentFile, csv.nameWithoutExtension + ".xlsx").also { it.writeBytes(b) } }
    }

    /** The year's drives as a table in a text file. */
    fun csvFile(ctx: Context, year: Int): File? = runCatching {
        val trips = load(ctx).filter { java.util.Calendar.getInstance().apply { timeInMillis = it.date }.get(java.util.Calendar.YEAR) == year }
        File(File(ctx.cacheDir, "business").also { it.mkdirs() }, Mileage.fileName(year)).also { it.writeText(Mileage.csv(trips, rule(ctx))) }
    }.getOrNull()

    fun newId() = UUID.randomUUID().toString()
}

/** Your price list, kept on this phone; the invoice's "From price list" reads it too. */
object PriceListStore {
    fun file(ctx: Context) = File(File(ctx.filesDir, "business").also { it.mkdirs() }, "pricelist.json")
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("pricelist", 0)

    fun load(ctx: Context): List<PriceList.Item> = SavedList.read(file(ctx), this::one)
    private fun one(o: JSONObject) = PriceList.Item(o.getString("id"), o.getString("name"), o.getDouble("price"), o.optString("unit"), o.optString("group").ifEmpty { null })

    fun save(ctx: Context, items: List<PriceList.Item>) {
        val a = JSONArray()
        items.forEach { i -> a.put(JSONObject().put("id", i.id).put("name", i.name).put("price", i.price).put("unit", i.unit).apply { i.group?.let { put("group", it) } }) }
        SavedList.write(file(ctx), a, this::one)
    }

    /** From a spreadsheet: a known name gets the new price, unit and group, the rest is added. */
    fun join(old: List<PriceList.Item>, new: List<PriceList.Item>): List<PriceList.Item> {
        val out = old.toMutableList()
        for (n in new) {
            fun norm(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
            val k = out.indexOfFirst { norm(it.name) == norm(n.name) && (it.unit == n.unit || n.unit.isEmpty() || it.unit.isEmpty()) }
            if (k >= 0) out[k] = out[k].copy(price = n.price, unit = n.unit.ifEmpty { out[k].unit }, group = n.group ?: out[k].group) else out += n
        }
        return out
    }

    fun remove(ctx: Context, i: PriceList.Item) {
        AppBin.keep(ctx, "priceItem", i.label, file(ctx), "id", i.id)
        save(ctx, load(ctx).filter { it.id != i.id })
    }

    /** The money symbol: the one the person picked, else the phone's own currency. */
    fun symbol(ctx: Context): String = prefs(ctx).getString("symbol", null)
        ?: runCatching { java.util.Currency.getInstance(java.util.Locale.getDefault()).symbol }.getOrDefault("$")
    fun setSymbol(ctx: Context, s: String) = prefs(ctx).edit().putString("symbol", s).apply()

    /** A one-colour price list PDF: your business name, the date, every item with its price, and a note. */
    fun pdf(ctx: Context, items: List<PriceList.Item>, from: String, note: String): File? = runCatching {
        val doc = PdfDocument()
        val w = 612; val h = 792; val m = 48f
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF141414.toInt() }
        val grey = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF6B6B6B.toInt(); textSize = 11f }
        val rule = Paint().apply { color = 0xFFDBDBDB.toInt(); strokeWidth = 0.75f }
        val accent = Paint().apply { color = 0xFF0D9488.toInt() }
        var n = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, n).create())
        var c = page.canvas
        var y = m
        c.drawRect(m, y, m + 36, y + 4, accent); y += 34
        ink.textSize = 26f; ink.typeface = Typeface.DEFAULT_BOLD; c.drawText(I18n.t("PRICE LIST"), m, y, ink); y += 18
        c.drawText(DateFormat.getDateInstance(DateFormat.LONG).format(Date()), m, y, grey); y += 20
        if (from.isNotBlank()) { ink.textSize = 11.5f; ink.typeface = Typeface.DEFAULT; from.lines().forEach { c.drawText(it, m, y, ink); y += 15 }; y += 12 }
        val sym = symbol(ctx)
        val head = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0D9488.toInt(); textSize = 14f; typeface = Typeface.DEFAULT_BOLD }
        for ((g, list) in PriceList.grouped(items.filter { it.name.isNotBlank() })) {
          if (g.isNotEmpty()) {
            // A heading never stands alone at the foot of a page.
            if (y + 60 > h - m - 30) { doc.finishPage(page); n++; page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, n).create()); c = page.canvas; y = m + 10 }
            y += 8; c.drawText(g, m, y, head); y += 22
          }
          list.forEach { item ->
            if (y > h - m - 30) { doc.finishPage(page); n++; page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, n).create()); c = page.canvas; y = m + 10 }
            ink.textSize = 12.5f; ink.typeface = Typeface.DEFAULT
            var label = item.label
            while (ink.measureText(label) > w - 2 * m - 130 && label.length > 4) label = label.dropLast(2) + "…"
            c.drawText(label, m, y, ink)
            ink.typeface = Typeface.DEFAULT_BOLD
            val price = PriceList.money(item.price, sym)
            c.drawText(price, w - m - ink.measureText(price), y, ink)
            y += 12; c.drawLine(m, y, w - m, y, rule); y += 18
          }
        }
        if (note.isNotBlank()) { y += 6; note.lines().forEach { c.drawText(it, m, y, grey); y += 14 } }
        doc.finishPage(page)
        val f = File(File(ctx.cacheDir, "business").also { it.mkdirs() }, I18n.t("Price list") + ".pdf")
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
        f
    }.getOrNull()

    fun newId() = UUID.randomUUID().toString()
}
