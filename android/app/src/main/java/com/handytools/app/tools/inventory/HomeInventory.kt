package com.handytools.app.tools.inventory

import com.handytools.app.tools.SavedList
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.UUID

/**
 * Home Inventory (twin of iOS Engines/HomeInventory.swift): photograph what you own, room by room, with what it is and
 * roughly what it's worth, kept as one list with photos for insurance. Kept in Tenzy's own folder (never the gallery),
 * exported as one PDF.
 */
object HomeInventory {
    data class Item(val id: String = UUID.randomUUID().toString(), val room: String, val name: String, val value: Double?,
                    val photo: String, val serial: String = "", val added: Long = System.currentTimeMillis())

    data class RoomTotal(val room: String, val count: Int, val value: Double)

    val rooms = listOf("Living room", "Kitchen", "Bedroom", "Office", "Bathroom", "Garage", "Other")

    /** Totals by room, biggest first (name breaks ties), and the grand total. Pure, so it's JVM-tested. */
    fun totals(items: List<Item>): Pair<List<RoomTotal>, Double> {
        val by = LinkedHashMap<String, RoomTotal>()
        for (i in items) {
            val old = by[i.room] ?: RoomTotal(i.room, 0, 0.0)
            by[i.room] = RoomTotal(i.room, old.count + 1, old.value + (i.value ?: 0.0))
        }
        val rooms = by.values.sortedWith(compareByDescending<RoomTotal> { it.value }.thenBy { it.room })
        return rooms to items.sumOf { it.value ?: 0.0 }
    }

    /** The list as rows for a spreadsheet, which is what most insurers' claim forms ask for. */
    fun rows(items: List<Item>, tr: (String) -> String): List<List<String>> = listOf(listOf("Room", "Item", "Value", "Serial", "Added").map(tr)) +
        items.sortedWith(compareBy<Item> { it.room }.thenBy { it.name }).map { i -> listOf(tr(i.room), i.name,
            i.value?.let { if (it == Math.rint(it)) it.toLong().toString() else String.format(java.util.Locale.US, "%.2f", it) } ?: "", i.serial,
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(Date(i.added))) }

    fun money(v: Double): String = NumberFormat.getCurrencyInstance().apply { maximumFractionDigits = 2 }.format(v)

    fun folder(ctx: Context) = File(ctx.filesDir, "inventory").apply { mkdirs() }
    private fun list(ctx: Context) = File(folder(ctx), "items.json")

    fun load(ctx: Context): List<Item> = SavedList.read(list(ctx), this::one)
    private fun one(o: JSONObject) =
            Item(o.getString("id"), o.getString("room"), o.getString("name"), if (o.has("value")) o.getDouble("value") else null,
                o.getString("photo"), o.optString("serial"), o.optLong("added"))

    fun save(ctx: Context, items: List<Item>) {
        val a = JSONArray()
        items.forEach { i -> a.put(JSONObject().apply {
            put("id", i.id); put("room", i.room); put("name", i.name); i.value?.let { put("value", it) }
            put("photo", i.photo); put("serial", i.serial); put("added", i.added)
        }) }
        SavedList.write(list(ctx), a, this::one)
    }

    fun store(ctx: Context, bmp: Bitmap): String? = runCatching {
        val s = minOf(1f, 1600f / maxOf(bmp.width, bmp.height))
        val b = if (s < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt(), (bmp.height * s).toInt(), true) else bmp
        val name = UUID.randomUUID().toString() + ".jpg"
        File(folder(ctx), name).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        name
    }.getOrNull()

    fun image(ctx: Context, name: String): Bitmap? = runCatching { BitmapFactory.decodeFile(File(folder(ctx), name).path) }.getOrNull()

    /** Off the list and into Recently deleted with its photo, where it stays 30 days. */
    fun remove(ctx: Context, i: Item) {
        com.handytools.app.tools.bin.AppBin.keep(ctx, "item", i.name, list(ctx), "id", i.id, listOf(File(folder(ctx), i.photo)))
        save(ctx, load(ctx).filter { it.id != i.id })
    }

    /** The insurance PDF: a summary page, then every item with its photo, three to a page. `tr` translates fixed words. */
    fun pdf(ctx: Context, items: List<Item>, out: File, tr: (String) -> String) {
        val (rooms, total) = totals(items)
        val doc = PdfDocument()
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean = false, grey: Boolean = false, c: android.graphics.Canvas) {
            ink.textSize = size; ink.typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
            ink.color = if (grey) Color.DKGRAY else Color.BLACK
            c.drawText(s, x, y + size, ink)
        }
        var pageNo = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(612, 792, pageNo++).create())
        var c = page.canvas
        text(tr("Home inventory"), 48f, 48f, 24f, true, c = c)
        text(DateFormat.getDateInstance(DateFormat.LONG).format(Date()) + " · ${items.size} " + tr("items") + " · " + money(total), 48f, 84f, 12f, grey = true, c = c)
        var y = 120f
        for (r in rooms) {
            text(tr(r.room), 48f, y, 13f, true, c = c)
            text("${r.count} · " + money(r.value), 360f, y, 13f, c = c)
            y += 22f
        }
        val sorted = items.sortedWith(compareBy<Item> { it.room }.thenBy { it.name })
        sorted.forEachIndexed { n, i ->
            if (n % 3 == 0) { doc.finishPage(page); page = doc.startPage(PdfDocument.PageInfo.Builder(612, 792, pageNo++).create()); c = page.canvas }
            val top = 48f + (n % 3) * 236f
            image(ctx, i.photo)?.let { img ->
                val s = minOf(220f / img.width, 220f / img.height)
                c.drawBitmap(img, null, RectF(48f, top, 48f + img.width * s, top + img.height * s), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            text(i.name, 284f, top, 15f, true, c = c)
            text(tr(i.room), 284f, top + 26f, 12f, grey = true, c = c)
            i.value?.let { text(money(it), 284f, top + 48f, 13f, c = c) }
            if (i.serial.isNotEmpty()) text(tr("Serial") + ": " + i.serial, 284f, top + 70f, 12f, c = c)
            text(tr("Added") + " " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(i.added)), 284f, top + 92f, 11f, grey = true, c = c)
        }
        doc.finishPage(page)
        out.outputStream().use { doc.writeTo(it) }; com.handytools.app.tools.fitit.PdfShrink.light(out)
        doc.close()
    }
}
