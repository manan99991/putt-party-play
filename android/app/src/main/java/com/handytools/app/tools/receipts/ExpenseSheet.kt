package com.handytools.app.tools.receipts

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Where receipts land, said and shown (26 Dec, owner: "how do the expenses get sent to the excel sheet?"). Tenzy keeps the sheet's rows
 * (filesDir/lists, as every list), and after every change writes a real Excel copy to Documents › Tenzy, so "Expenses.xlsx" is a file
 * the Files app shows and Excel or Sheets opens. The first time, the person picks or makes the sheet; every receipt helper then fills it.
 * The iPhone's ExpenseSheet.swift. Pure parts are unit-tested (ExpenseSheetTest).
 */
object ExpenseSheet {
    private const val PREFS = "expense_sheet"; private const val KEY = "file"
    // Built from single words: a path, not a sentence for the translator.
    val FOLDER = "Documents" + "/" + "Tenzy"
    const val XLSX = ".xlsx"

    /** A receipt held back for a look, keyed by the sentence the run stopped with, so the run page shows it as the editable card. */
    data class Held(val merchant: String, val dateMs: Long?, val total: Double?, val tax: Double?, val tip: Double?, val subtotal: Double?,
                    val currency: String, val items: List<Pair<String, Double>>, val category: String)
    private val held = LinkedHashMap<String, Held>()
    @Synchronized fun hold(why: String, h: Held) { if (held.size > 20) held.clear(); held[why] = h }
    @Synchronized fun heldFor(why: String?): Held? = why?.let { held[it] }

    fun chosen(ctx: Context): String? = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)?.takeIf { it.isNotBlank() }
    fun choose(ctx: Context, file: String) {
        val f = if (file.endsWith(".csv")) file else "$file.csv"
        val u = File(dir(ctx), f)
        if (!u.exists() || u.readText().isBlank()) runCatching { u.writeText(HEADER) }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, f).apply()
    }
    /** Instrumented tests that aren't about the first choice go straight to this month's sheet, as before. */
    private val instrumented: Boolean by lazy { runCatching { Class.forName("androidx.test.platform.app.InstrumentationRegistry") }.isSuccess }
    val underTest: Boolean get() = instrumented && !askInTests
    @Volatile var askInTests = false
    fun forget(ctx: Context) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply() }

    const val HEADER = "Date,Merchant,Total,Tax,Currency,Category"
    fun dir(ctx: Context): File = File(ctx.filesDir, "lists").also { it.mkdirs() }
    /** The sheet a receipt helper adds to for [pattern]: the picked one for the expense pattern, else the pattern's own file. */
    fun target(ctx: Context, pattern: String?, name: (String) -> String): String =
        if ((pattern ?: com.handytools.app.tools.builder.TextTidy.DEFAULT_LIST) == com.handytools.app.tools.builder.TextTidy.DEFAULT_LIST) chosen(ctx) ?: name(pattern ?: com.handytools.app.tools.builder.TextTidy.DEFAULT_LIST)
        else name(pattern ?: com.handytools.app.tools.builder.TextTidy.DEFAULT_LIST)
    /** "Expenses.csv" → "Expenses.xlsx". */
    fun shownName(file: String) = file.removeSuffix(".csv") + XLSX
    /** Where the Excel copy is, the way the Files app shows it. */
    fun place(file: String) = listOf("Files", "Documents", "Tenzy", shownName(file)).joinToString(" › ")
    /** A new sheet's file that isn't taken: "Expenses.csv", else "Expenses (2).csv". */
    fun freshName(base: String, taken: Set<String>): String {
        val b = base.trim().ifEmpty { "Expenses" }
        if ("$b.csv" !in taken) return "$b.csv"
        var n = 2; while ("$b ($n).csv" in taken) n++
        return "$b ($n).csv"
    }

    /** The row the card will write, under the sheet's own columns (what the preview shows before Add). Pure. */
    fun row(h: Held, header: String): List<String> {
        val names = ExpenseCheck.fields(header).map { it.trim() }
        val day = h.dateMs?.let { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it)) } ?: ""
        return names.map { k ->
            when (k) {
                "Date" -> day; "Merchant" -> h.merchant.trim(); "Total" -> h.total?.let { String.format(Locale.US, "%.2f", it) } ?: ""
                "Tax" -> h.tax?.let { String.format(Locale.US, "%.2f", it) } ?: ""; "Currency" -> h.currency; "Category" -> h.category
                "From" -> "Photo"; else -> ""
            }
        }
    }

    sealed class Added { data class Row(val n: Int) : Added(); object Already : Added(); object Failed : Added() }

    /** Pure: the sheet with the receipt added, and the spreadsheet row it's on (the header is row 1), or null when it's already there. */
    fun merged(existing: String, h: Held, today: Date = Date()): Pair<String, Int>? {
        val header = existing.lines().firstOrNull { it.isNotBlank() } ?: HEADER
        val incoming = header + "\n" + row(h, header).joinToString(",") { ExpenseCheck.cell(it) }
        val out = com.handytools.app.tools.builder.TextTidy.mergedList(existing.ifBlank { header }, incoming, today)
        val before = com.handytools.app.tools.builder.TextTidy.sheetRows(existing.ifBlank { header })
        val after = com.handytools.app.tools.builder.TextTidy.sheetRows(out)
        return if (after == before) null else out to (after + 1)
    }

    fun add(ctx: Context, h: Held, file: String): Added {
        val f = File(dir(ctx), file)
        val old = runCatching { if (f.exists()) f.readText() else "" }.getOrElse { return Added.Failed }
        val (text, n) = merged(old, h) ?: return Added.Already
        if (runCatching { f.writeText(text) }.isFailure) return Added.Failed
        mirror(ctx, file)
        return Added.Row(n)
    }

    /** The Excel copy in Documents › Tenzy, written again; returns where it is (a content address Excel or Sheets can open). */
    fun mirror(ctx: Context, file: String): Uri? {
        val text = runCatching { File(dir(ctx), file).readText() }.getOrNull() ?: return null
        val rows = text.lines().filter { it.isNotBlank() }.map { ExpenseCheck.fields(it) }
        val data = com.handytools.app.tools.scancsv.DataGrab.workbook(rows, "Expenses") ?: return null
        val name = shownName(file)
        return runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                val r = ctx.contentResolver
                val files = MediaStore.Files.getContentUri("external")
                val found = r.query(files, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?",
                    arrayOf(name, "$FOLDER/"), null)?.use { c -> if (c.moveToFirst()) android.content.ContentUris.withAppendedId(files, c.getLong(0)) else null }
                val uri = found ?: r.insert(files, ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, FOLDER)
                }) ?: return null
                r.openOutputStream(uri, "wt")?.use { it.write(data) } ?: return null
                uri
            } else {
                val out = File(ctx.getExternalFilesDir(null), name); out.writeBytes(data)
                androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", out)
            }
        }.getOrNull()
    }
}
