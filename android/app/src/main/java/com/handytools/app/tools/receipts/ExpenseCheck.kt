package com.handytools.app.tools.receipts

import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * What may never go into an expense sheet unseen, and when two rows are one receipt (the iPhone's ExpenseCheck, same rules).
 * 22 Dec, a real sheet: one receipt three times ("Hotel", "Shop Name", "Hotel", each 100.45 with 58.50 tax), two of them with
 * no date. Pure, so it's unit-tested.
 */
object ExpenseCheck {
    private val placeholders = setOf("shopname", "storename", "businessname", "companyname", "yourcompany", "yourcompanyname", "yourbusiness", "yourlogo", "merchant",
        "merchantname", "sellername", "vendor", "vendorname", "restaurantname", "hotelname", "name", "address", "yourname", "receipt", "cashreceipt", "salesreceipt", "salereceipt", "invoice", "taxinvoice",
        "bill", "total", "subtotal", "na", "none", "unknown", "store", "shop", "company", "business", "loremipsum", "yourtexthere", "samplereceipt", "customercopy", "merchantcopy",
        "nombredelatienda", "nombredelaempresa", "recibo", "factura", "nomdumagasin", "nomdelentreprise", "recu", "facture", "geschaftsname", "firmenname", "quittung", "rechnung", "kassenbon",
        "nomedelnegozio", "nomeazienda", "ricevuta", "scontrino", "fattura", "nomedaloja", "nomedaempresa", "fatura", "दुकानकानाम", "रसीद", "店名", "会社名", "領収書", "レシート", "商店名称", "公司名称", "收据", "发票")

    fun plain(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFKD).replace(Regex("\\p{Mn}+"), "").lowercase(Locale.US).filter { it.isLetterOrDigit() }
    /** The words of a blank form or a heading, not a shop's name. */
    fun isPlaceholder(name: String): Boolean {
        val p = plain(name)
        return p.isNotEmpty() && (p in placeholders || name.filterNot { it.isWhitespace() } in placeholders)
    }

    private val blankNames = setOf("shopname", "storename", "businessname", "companyname", "yourcompany", "yourcompanyname", "yourbusiness", "yourlogo", "merchantname", "sellername", "vendorname",
        "restaurantname", "hotelname", "nombredelatienda", "nombredelaempresa", "nomdumagasin", "nomdelentreprise", "geschaftsname", "firmenname", "nomedelnegozio", "nomeazienda", "nomedaloja", "nomedaempresa",
        "दुकानकानाम", "店名", "会社名", "商店名称", "公司名称")
    /** The place on a form where the shop's name should be, left as it came. ("Total" and "Receipt" are on real receipts too, so they don't count.) */
    fun isBlankName(line: String): Boolean = plain(line) in blankNames || line.filterNot { it.isWhitespace() || it == ':' || it == '：' } in blankNames

    /** No sales tax or VAT anywhere is near 40% of the price before tax (Hungary's 27% is the highest). */
    fun taxImpossible(tax: Double?, total: Double?): Boolean {
        if (tax == null || total == null || tax <= 0 || total <= 0) return false
        return tax >= total || tax > 0.4 * (total - tax)
    }

    /** What stands in a sheet where a day or a total couldn't be read, so an empty place can't be missed. */
    fun dateCell(date: String): String = date.ifEmpty { com.handytools.app.I18n.t("Check the date") }
    fun totalCell(total: String): String = total.ifEmpty { com.handytools.app.I18n.t("Check this total") }

    /** One row of an expense sheet, in plain values; an empty [date] means none is known. */
    data class Row(val date: String, val merchant: String, val total: Double?, val tax: Double? = null)

    /**
     * Two rows are one receipt when the money agrees to the cent, nothing says they're different days, and either the shop is the
     * same (or wasn't read) or the tax agrees to the cent too: a second reading often gets the name wrong, hardly ever both amounts.
     */
    fun same(a: Row, b: Row): Boolean {
        val x = a.total ?: return false; val y = b.total ?: return false
        if (abs(x - y) >= 0.005) return false
        if (a.date.isNotEmpty() && b.date.isNotEmpty() && a.date != b.date) return false
        if (a.tax != null && b.tax != null && abs(a.tax - b.tax) > 0.005) return false
        val m = plain(a.merchant); val n = plain(b.merchant)
        if (m.isEmpty() || n.isEmpty() || isPlaceholder(a.merchant) || isPlaceholder(b.merchant) || m == n || (minOf(m.length, n.length) >= 4 && (n in m || m in n))) return true
        return a.tax != null && b.tax != null && a.tax > 0 && abs(a.tax - b.tax) < 0.005
    }

    /** How complete a row is: the best of a set of repeats is the one kept. */
    fun worth(r: Row): Int = (if (r.date.isEmpty()) 0 else 4) + (if (r.merchant.isBlank() || isPlaceholder(r.merchant)) 0 else 4) + (if (r.tax != null && !taxImpossible(r.tax, r.total)) 1 else 0)

    // ---- a sheet ----

    /** One CSV line as its cells (quotes undone). */
    fun fields(line: String): List<String> {
        val out = ArrayList<String>(); val sb = StringBuilder(); var quoted = false; var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quoted && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == ',' && !quoted -> { out += sb.toString(); sb.clear() }
                else -> sb.append(c)
            }
            i++
        }
        return out + sb.toString()
    }
    private fun cell(s: String) = if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    private fun lines(csv: String) = csv.lines().map { it.trim() }.filter { it.isNotEmpty() }

    fun isExpenseHeader(line: String): Boolean = fields(line).map { it.trim() }.let { "Date" in it && "Merchant" in it && "Total" in it }
    fun row(cells: List<String>, header: List<String>): Row {
        fun at(k: String) = header.indexOf(k).let { i -> cells.getOrNull(i)?.trim().orEmpty() }
        fun num(k: String) = at(k).filter { it.isDigit() || it == '.' || it == '-' }.toDoubleOrNull()
        // "Check the date" stands where no day could be read: that is no date.
        return Row(at("Date").takeIf { d -> d.any { it.isDigit() } }.orEmpty(), at("Merchant"), num("Total"), num("Tax"))
    }

    /** A line about to be added, put right: a form's own words for a shop, or a tax that can't be. */
    private fun tidied(cells: List<String>, header: List<String>): List<String> {
        val c = cells.toMutableList(); val r = row(cells, header)
        fun put(k: String, v: String) { val i = header.indexOf(k); if (i in c.indices) c[i] = v }
        if (r.date.isEmpty()) put("Date", dateCell(""))
        if (isPlaceholder(r.merchant)) put("Merchant", "")
        if (taxImpossible(r.tax, r.total)) put("Tax", "")
        return c
    }

    /** The sheet with [incoming]'s rows added, each tidied, and none that's already in it. Null when neither is an expense sheet. */
    fun merged(existing: String, incoming: String, today: Date = Date()): String? {
        val old = lines(existing); var new = lines(incoming)
        val head = old.firstOrNull() ?: new.firstOrNull() ?: return null
        if (!isExpenseHeader(head)) return null
        if (new.firstOrNull() == head || (new.isNotEmpty() && isExpenseHeader(new.first()))) new = new.drop(1)
        val names = fields(head).map { it.trim() }
        val out = (if (old.isEmpty()) listOf(head) else old).toMutableList()
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(today)
        val have = old.drop(1).map { row(fields(it), names) }.toMutableList()
        for (l in new) {
            // A missing date stays missing: today's was put in for it until 24 Dec, and nobody could tell.
            val read = fields(l); val r = row(read, names).let { if (taxImpossible(it.tax, it.total)) it.copy(tax = null) else it }
            // With no day read, the same shop and a small sum can be another day's coffee: that one is added, not dropped.
            if (have.any { same(it, r) && (r.date.isNotEmpty() || it.date.isEmpty() || it.date == day || (r.total ?: 0.0) >= 20 || (it.tax != null && it.tax == r.tax)) }) continue
            val put = tidied(read, names)
            out += put.joinToString(",") { cell(it) }; have += row(put, names)
        }
        return out.joinToString("\n")
    }

    /** Lines that repeat a receipt already in the sheet (0 is the header). The most complete of each is kept, the earliest when they're alike. */
    fun repeats(csv: String): List<Int> {
        val all = lines(csv); val head = all.firstOrNull() ?: return emptyList()
        if (!isExpenseHeader(head)) return emptyList()
        val names = fields(head).map { it.trim() }; val rows = all.drop(1).map { row(fields(it), names) }
        val groups = ArrayList<MutableList<Int>>()
        rows.forEachIndexed { i, r -> (groups.firstOrNull { g -> g.all { same(rows[it], r) } } ?: ArrayList<Int>().also { groups += it }).add(i) }
        return groups.filter { it.size > 1 }.flatMap { g -> val best = g.maxByOrNull { worth(rows[it]) }; g.filter { it != best }.map { it + 1 } }.sorted()
    }
    fun without(gone: List<Int>, csv: String): String = lines(csv).filterIndexed { i, _ -> i !in gone }.joinToString("\n")

    // ---- the picture ----

    /** Two pictures of one thing differ in a few of these 64 bits; different pictures in about half. See PaperFinds.look. */
    fun alike(a: Long, b: Long): Boolean = a != 0L && b != 0L && java.lang.Long.bitCount(a xor b) <= 8
}
