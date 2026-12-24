package com.handytools.app.tools.scancsv

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs

/**
 * Data Grabber's rules (the iPhone's DataGrab and XLSXWriter): what a photo's text is — a receipt, a business card, an
 * event or a table — and a table as rows, a CSV, a real Excel workbook (numbers stay numbers), with its columns summed
 * and a printed total checked. Pure, unit-tested off the phone.
 */
object DataGrab {
    /** A tidied version is only used when every number in it was in the original, and none went missing. */
    fun faithful(original: String, tidied: String): Boolean {
        fun nums(s: String) = Regex("\\d+(?:[.,]\\d+)*").findAll(s).map { it.value.filter(Char::isDigit) }.sorted().toList()
        return tidied.isNotBlank() && nums(original) == nums(tidied)
    }

    enum class Kind(val title: String) { RECEIPT("Receipt"), CARD("Card"), EVENT("Event"), TABLE("Table"), TEXT("Text") }

    const val MONEY = """(?:[$€£₹¥₩]|USD|EUR|GBP|INR|CAD|AUD|IDR|Rp\.?)?\s?-?(?:(?<![\d.,/])\d{1,3}(?:[,.]?\d{3}){0,3}[.,]\d{2}\b(?![.,/]\d)|(?<![\d.,])\d{1,3}(?:[.,]\d{3})+(?![.,]?\d))"""
    private val moneyRe = Regex(MONEY)
    private val emailRe = Regex("""[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}""", RegexOption.IGNORE_CASE)
    private val phoneRe = Regex("""(?<![\w@./])\+?\(?\d[\d ().\-]{5,}\d(?![\w@])""")
    private val dateRe = Regex("""(?i)\b\d{1,4}[/.\-]\d{1,2}[/.\-]\d{2,4}\b|\b\d{1,2}(?:st|nd|rd|th)?\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\b|\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.?\s+\d{1,2}\b|\b(mon|tue|wed|thu|fri|sat|sun)[a-z]*day\b""")

    private fun phones(text: String) = text.lines().flatMap { l -> phoneRe.findAll(l).map { it.value }.filter { v -> v.count { it.isDigit() } in 7..15 && !dateRe.matches(v.trim()) }.toList() }

    /** Which kind of thing the text is, the iPhone's way: receipt words with prices, a short card with contacts, an event with a date, or columns. */
    fun detect(text: String): Kind {
        val lower = text.lowercase()
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val moneyLines = lines.count { moneyRe.containsMatchIn(it) }
        if (headedTable(lines)) return Kind.TABLE
        if (Regex("""\b(total|subtotal|amount due|balance due|change|cash|visa|mastercard|receipt|thank you for)\b""").containsMatchIn(lower) && moneyLines >= 2) return Kind.RECEIPT
        com.handytools.app.tools.receipts.ReceiptMoney.let { m -> if (m.totalWord(text) && m.tillWords(text) >= 1 && com.handytools.app.tools.receipts.ReceiptRules.amounts(m.plain(text)) >= 2) return Kind.RECEIPT }
        val emails = emailRe.findAll(text).count()
        val ph = phones(text).size
        if (lines.size <= 14 && (emails > 0 || ph > 0) && moneyLines == 0 &&
            Regex("""\b(ceo|cto|manager|director|engineer|sales|consultant|founder|partner|agent|realtor|designer|developer|attorney|md|dds|llc|inc|ltd|gmbh|www\.|\.com)\b""").containsMatchIn(lower)) return Kind.CARD
        if (dateRe.containsMatchIn(text) && Regex("""\b(join us|invite|invitation|rsvp|meeting|webinar|concert|conference|workshop|party|appointment|doors|starts? at|pm|am|tickets?)\b""").containsMatchIn(lower) && moneyLines <= 2) return Kind.EVENT
        if (lines.size >= 3 && lines.count { columns(it).size >= 2 } >= (lines.size * 0.6).toInt()) return Kind.TABLE
        if ((emails > 0 || ph > 0) && lines.size <= 14) return Kind.CARD
        return Kind.TEXT
    }

    private val heads = setOf("item", "items", "qty", "quantity", "price", "unit price", "amount", "total", "description", "product", "name", "cost", "date", "category", "units", "sku", "order", "customer", "city", "name")
    /** Straight columns under a heading row ("Item  Qty  Price  Total"), with nothing that only a till prints: a table, not a receipt (the iPhone's rule). */
    fun headedTable(lines: List<String>): Boolean {
        val h = lines.take(4).indexOfFirst { l -> l.none { it.isDigit() } && columns(l).map { it.lowercase() }.let { c -> c.size >= 3 && c.count { it in heads } >= 2 } }
        if (h < 0) return false
        val under = lines.drop(h + 1); val wide = columns(lines[h]).size
        if (under.size < 2 || under.count { abs(columns(it).size - wide) <= 1 } < 0.6 * under.size) return false
        return !Regex("\\b(subtotal|sales tax|visa|mastercard|amex|debit|cash|change due|receipt|invoice|thank you)\\b").containsMatchIn(lines.joinToString("\n").lowercase())
    }

    /** Split a line into columns on tabs, pipes, 2+ spaces, or commas (whichever the line uses). */
    fun columns(line: String): List<String> {
        if (line.contains('\t')) return line.split('\t').map { it.trim() }
        if (line.contains('|')) return line.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        val bySpaces = line.split("  ").map { it.trim() }.filter { it.isNotEmpty() }
        if (bySpaces.size >= 2) return bySpaces
        if (line.contains(',')) return line.split(',').map { it.trim() }
        return listOf(line.trim())
    }

    /** "Supplies order - December" printed over a table's heading row, or null. */
    fun title(text: String): String? {
        val l = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        return l.firstOrNull()?.takeIf { l.size > 3 && columns(it).size == 1 && it.any(Char::isLetter) && (columns(l[1]).let { c -> c.size >= 3 && c.count { x -> x.lowercase() in heads } >= 2 } || ('\t' !in it && l.drop(1).all { r -> r.count { x -> x == '\t' } == l[1].count { x -> x == '\t' } && '\t' in r })) }
    }

    /** The table as rows of cells, padded to the same width; `ragged` counts rows that were short. */
    fun tableRows(text: String): Pair<List<List<String>>, Int> {
        val lines = text.lines().filter { it.isNotBlank() }
        // A title over the heading row is the table's name ([title]), not its first row.
        val rows = lines.drop(if (title(text) != null) 1 else 0).map { columns(it) }.filter { it.isNotEmpty() }
        val width = rows.maxOfOrNull { it.size } ?: 0
        return rows.map { it + List(maxOf(0, width - it.size)) { "" } } to rows.count { it.size < width }
    }

    fun csv(s: String) = if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    fun tableCSV(rows: List<List<String>>): String = rows.joinToString("\n") { r -> r.joinToString(",") { csv(it) } }
    fun tabs(rows: List<List<String>>): String = rows.joinToString("\n") { it.joinToString("\t") }

    fun cellNumber(s: String): Double? {
        val t = s.trim()
        if (t.isEmpty() || !Regex("""^[-+]?[$€£₹¥]?\s?-?\d[\d,]*(\.\d+)?%?$""").matches(t)) return null
        return t.filter { it.isDigit() || it == '.' || it == '-' }.toDoubleOrNull()
    }

    data class Total(val column: Int, val printed: Double, val added: Double) { val ok: Boolean get() = abs(printed - added) < 0.011 }
    data class TableCheck(val numberColumns: List<Int>, val sums: Map<Int, Double>, val suspect: Set<Pair<Int, Int>>, val totals: List<Total>)

    /** The cells to look at again, by name ("Door hinge · Price"): misread ones, and holes in a column of figures. [photo]: read off a picture. At most six. */
    fun doubts(rows: List<List<String>>, photo: Boolean): List<String> {
        if (rows.size < 3) return emptyList(); val c = tableCheck(rows, true)
        val holes = if (!photo) emptyList() else c.numberColumns.flatMap { n -> rows.indices.drop(1).filter { r -> rows[r].getOrNull(n).isNullOrBlank() && rows[r].count { it.isNotBlank() } > 1 }.map { it to n } }
        return (c.suspect + holes).distinct().sortedWith(compareBy({ it.first }, { it.second })).take(6).map { (r, n) -> listOf(rows[r].firstOrNull { x -> x.any { it.isLetter() } } ?: rows[r].firstOrNull { it.isNotBlank() }.orEmpty(), rows[0].getOrNull(n).orEmpty()).filter { it.isNotBlank() }.joinToString(" · ") }
    }

    /** Columns that are mostly numbers and their sums, cells that look misread ("1O.00"), and whether a printed Total adds up. */
    fun tableCheck(rows: List<List<String>>, header: Boolean): TableCheck {
        val body = rows.withIndex().drop(if (header) 1 else 0)
        val width = rows.maxOfOrNull { it.size } ?: 0
        fun isTotal(r: List<String>) = r.any { Regex("""(?i)^\s*(grand\s+)?(sub)?total\b""").containsMatchIn(it) }
        val numCols = ArrayList<Int>(); val sums = HashMap<Int, Double>(); val suspect = HashSet<Pair<Int, Int>>(); val totals = ArrayList<Total>()
        for (col in 0 until width) {
            val cells = body.filter { col < it.value.size && it.value[col].isNotBlank() }
            if (cells.size < 2) continue
            val nums = cells.filter { cellNumber(it.value[col]) != null }
            if (nums.size < cells.size * 0.7) continue
            numCols += col
            for (x in cells) if (cellNumber(x.value[col]) == null && x.value[col].any { it.isDigit() } && !isTotal(x.value)) suspect += x.index to col
            val sum = nums.filter { !isTotal(it.value) }.sumOf { cellNumber(it.value[col]) ?: 0.0 }
            if (!header || !TablePlaces.isNumbering(rows[0].getOrNull(col).orEmpty(), cells.map { it.value[col] })) sums[col] = sum
            nums.firstOrNull { isTotal(it.value) }?.let { t -> cellNumber(t.value[col])?.let { totals += Total(col, it, sum) } }
        }
        // Two figures in one cell ("18.50 18.50", "18.5018.50"): one of them belongs elsewhere.
        for (x in body) for (col in numCols) x.value.getOrNull(col)?.trim()?.let { v -> if (Regex("""\d[.,]\d{2} ?\D? ?\d+[.,]\d{2}$""").containsMatchIn(v) || Regex("""^(\S*\d\S*) \1$""").matches(v)) suspect += x.index to col }
        // Units times price is the total in nearly every row: the row where it isn't was misread.
        val whole = body.filter { !isTotal(it.value) }
        for (a in numCols) for (b in numCols) if (a < b) for (c in numCols) if (c != a && c != b) {
            val full = whole.mapNotNull { x -> val p = cellNumber(x.value.getOrElse(a) { "" }); val q = cellNumber(x.value.getOrElse(b) { "" }); val r = cellNumber(x.value.getOrElse(c) { "" }); if (p == null || q == null || r == null) null else x.index to (kotlin.math.abs(p * q - r) <= 0.011 + kotlin.math.abs(r) * 0.001) }
            if (full.size >= 3 && full.count { it.second } * 10 >= full.size * 6 && whole.count { x -> x.value.getOrNull(a) != "1" } > 1) full.filter { !it.second }.forEach { (i, _) -> suspect += i to c }
        }
        return TableCheck(numCols, sums, suspect, totals)
    }

    /** A receipt as spreadsheet rows (header first), money as plain numbers. */
    fun receiptRows(items: List<Pair<String, Double>>, subtotal: Double?, tax: Double?, tip: Double?, total: Double?): List<List<String>> {
        fun m(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
        val rows = mutableListOf(listOf("Item", "Amount"))
        items.forEach { rows += listOf(it.first, m(it.second)) }
        subtotal?.let { rows += listOf("Subtotal", m(it)) }
        tax?.let { rows += listOf("Tax", m(it)) }
        tip?.let { rows += listOf("Tip", m(it)) }
        total?.let { rows += listOf("Total", m(it)) }
        return rows
    }

    // A real Excel workbook

    /** A plain number for the cell when the text is clearly one ("1,234.50", "$12", "-3"); "45%" and "007" stay text. */
    fun number(raw: String): String? {
        var s = raw.trim()
        if (s.isEmpty() || s.length > 20 || s.endsWith("%")) return null
        for (sym in listOf("$", "€", "£", "¥", "₹")) if (s.startsWith(sym)) s = s.removePrefix(sym)
        if (s.startsWith("0") && s.length > 1 && !s.startsWith("0.")) return null
        if (Regex("""^-?\d{1,3}(,\d{3})+(\.\d+)?$""").matches(s)) s = s.replace(",", "")
        if (!Regex("""^-?\d+(\.\d+)?$""").matches(s)) return null
        return if (s.toDoubleOrNull()?.isFinite() == true) s else null
    }

    /** 0 → "A", 25 → "Z", 26 → "AA". */
    fun column(i: Int): String { var n = i + 1; var s = ""; while (n > 0) { val r = (n - 1) % 26; s = ('A' + r) + s; n = (n - 1) / 26 }; return s }

    fun escape(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        .filter { it.code >= 0x20 || it == '\t' || it == '\n' || it == '\r' }

    private const val HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
    private const val MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

    /** The sheet's XML: numbers as numbers, a bold header, a frozen header row and columns sized to their content. */
    fun sheetXml(rows: List<List<String>>, header: Boolean): String {
        val width = rows.maxOfOrNull { it.size } ?: 0
        val widths = IntArray(width) { 8 }
        for (r in rows) for ((c, v) in r.withIndex()) widths[c] = minOf(60, maxOf(widths[c], v.length + 2))
        val cols = widths.withIndex().joinToString("") { "<col min=\"${it.index + 1}\" max=\"${it.index + 1}\" width=\"${it.value}\" customWidth=\"1\"/>" }
        val sb = StringBuilder()
        rows.forEachIndexed { ri, r ->
            sb.append("<row r=\"${ri + 1}\">")
            for (c in 0 until width) {
                val v = r.getOrNull(c) ?: ""
                if (v.isEmpty()) continue
                val ref = column(c) + (ri + 1)
                val bold = header && ri == 0
                val n = if (bold) null else number(v)
                if (n != null) sb.append("<c r=\"$ref\"><v>$n</v></c>")
                else sb.append("<c r=\"$ref\" t=\"inlineStr\"${if (bold) " s=\"1\"" else ""}><is><t xml:space=\"preserve\">${escape(v)}</t></is></c>")
            }
            sb.append("</row>")
        }
        val freeze = if (header && rows.size > 1) "<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>"
            else "<sheetViews><sheetView workbookViewId=\"0\"/></sheetViews>"
        return HEAD + "<worksheet xmlns=\"$MAIN\" xmlns:r=\"$REL\"><dimension ref=\"A1:${column(maxOf(0, width - 1))}${rows.size}\"/>$freeze<cols>$cols</cols><sheetData>$sb</sheetData></worksheet>"
    }

    fun workbook(rows: List<List<String>>, sheetName: String = "Sheet1", header: Boolean = true): ByteArray? {
        if (rows.isEmpty() || (rows.maxOfOrNull { it.size } ?: 0) == 0) return null
        val name = sheetName.filter { it !in "[]:*?/\\" }.take(31).ifEmpty { "Sheet1" }
        val parts = linkedMapOf(
            "[Content_Types].xml" to HEAD + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
                "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" +
                "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/></Types>",
            "_rels/.rels" to HEAD + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>",
            "xl/workbook.xml" to HEAD + "<workbook xmlns=\"$MAIN\" xmlns:r=\"$REL\"><sheets><sheet name=\"${escape(name)}\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
            "xl/_rels/workbook.xml.rels" to HEAD + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>" +
                "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>",
            "xl/worksheets/sheet1.xml" to sheetXml(rows, header),
            "xl/styles.xml" to HEAD + "<styleSheet xmlns=\"$MAIN\"><fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>" +
                "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>" +
                "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>" +
                "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
                "<cellXfs count=\"2\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/><xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/></cellXfs>" +
                "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>",
        )
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { z -> for ((n, x) in parts) { z.putNextEntry(ZipEntry(n)); z.write(x.toByteArray(Charsets.UTF_8)); z.closeEntry() } }
        return bytes.toByteArray()
    }
}
