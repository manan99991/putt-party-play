package com.handytools.app.tools.receipts

/**
 * The shop and the total from a receipt's text — the iPhone's DataGrab.receipt rules (tools/receiptcheck), replacing
 * "the biggest amount on the page", which read the cash handed over as the total. Two-column receipts that come out of
 * the camera as all the labels then all the amounts are paired back up; a rounded total, then a "grand / final / net"
 * total, wins; cash minus change settles a total that's missing. Real receipts (SROIE, held-out set): 49 of 65 totals,
 * where the biggest amount got 29. Pure, so it's JVM-tested.
 */
object ReceiptRules {
    private const val MONEY = """(?:[$€£₹¥₩]|USD|EUR|GBP|INR|CAD|AUD|IDR|Rp\.?)?\s?-?(?:(?<![\d.,/])\d{1,3}(?:[,.]?\d{3}){0,3}[.,]\d{2}\b(?![.,/]\d)|(?<![\d.,])\d{1,3}(?:[.,]\d{3})+(?![.,]?\d))"""
    private val moneyRe = Regex(MONEY)
    private const val NOT_SHOP = """^(receipt|sales receipt|cash receipt|receipt example|invoice|tax invoice|bill|from|bill to|ship to|sold to|customer( name| address)?|logo|date.*|invoice (number|no\.?)|receipt (number|no\.?|#)|description|qty|thank you.*|welcome.*|copy|duplicate|original)$"""
    private const val SHOP_WORD = """\b(inc|llc|ltd|co|corp|company|store|shop|market|mart|cafe|café|coffee|restaurant|restoran|bar|grill|bakery|pharmacy|repair|services?|supply|hardware|foods?|kitchen|kitchenette|motors|garage|salon|studio|posters|stickers|outlet|sdn|bhd|s/b|enterprise|trading|holdings|furnishing|stationery|books?|petrol|grocer|electrical|supermarket|pvt|gmbh|plc|pty)\b"""
    private const val NOT_SHOP_LINE = """(co\.?\s*-?\s*re?g|company\s*(no|reg)|\bgst\b|\btax\s*invoice|order\s*number|\bcash\s*sale|receipt\s*example|^lot\b|^tel\b|^fax\b|google\.com|^\d{1,2}:\d{2}$|^(share|save|visit|done)$|\|)"""

    /** `items`: each bought line's name and amount (Split the Bill); `tax` and `tip` when the receipt prints them. */
    data class Read(val merchant: String, val total: Double?, val items: List<Pair<String, Double>> = emptyList(),
                    val tax: Double? = null, val tip: Double? = null, val subtotal: Double? = null,
                    /** A tax was read that no receipt could have (it, or the total, was misread); [tax] is then empty. */ val taxOdd: Boolean = false)

    private fun money(t: String) = moneyRe.findAll(t).map { it.value }.toList()
    private fun has(p: String, s: String) = Regex(p, RegexOption.IGNORE_CASE).containsMatchIn(s)

    private fun columns(line: String): List<String> = when {
        line.contains('\t') -> line.split('\t').map { it.trim() }
        line.contains('|') -> line.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        else -> {
            val sp = line.split("  ").map { it.trim() }.filter { it.isNotEmpty() }
            if (sp.size >= 2) sp else if (line.contains(',')) line.split(',').map { it.trim() } else listOf(line.trim())
        }
    }

    fun amount(m: String): Double? {
        var s = m.replace(Regex("[^\\d.,-]"), "")
        s = when {
            s.contains(',') && s.contains('.') && s.lastIndexOf(',') > s.lastIndexOf('.') -> s.replace(".", "").replace(",", ".")
            s.contains(',') && !s.contains('.') && s.substringAfterLast(',').length == 2 -> s.replace(",", ".")
            !s.contains(',') && Regex("-?\\d{1,3}(\\.\\d{3})+").matches(s) -> s.replace(".", "")
            else -> s.replace(",", "")
        }
        return s.toDoubleOrNull()
    }

    private fun moneyOnly(l: String) = Regex("""(?:RM|[$€£₹¥]|USD|EUR|GBP)?\s*$MONEY\s*[A-Z]{0,2}""").matches(l.trim())

    /** Labels read as one column and their amounts as the next: each amount goes back beside its label. */
    fun pairColumns(lines: List<String>): List<String> {
        val out = lines.toMutableList()
        var i = 0
        while (i < out.size) {
            var j = i
            while (j < out.size && money(out[j]).isEmpty() && out[j].count { it.isLetter() } >= 2 && out[j].length <= 48) j++
            val k = j - i
            if (k >= 1) {
                var m = j
                while (m < out.size && moneyOnly(out[m])) m++
                if (m - j >= 1 && m - j >= k - 2) {
                    // Fewer amounts than labels: a count line at the top of the run ("QTY(S) : 13" before TOTAL / CASH /
                    // CHANGE) has no amount of its own, so the amounts start after it.
                    var off = 0
                    // A shop's name on top has none either: the last amount belongs to the last line that names a sum.
                    val spare = k - (m - j)
                    val sum = (i until j).lastOrNull { has("\\b(total|change|cash|balance|amount|visa|mastercard|card)\\b", out[it]) }
                    if (spare > 0 && sum != null && sum - i + 1 - (m - j) in 0..spare) off = sum - i + 1 - (m - j)
                    else while (off < k - (m - j) && has("\\b(items?|qty|qtys?|quantity|pcs)\\b", out[i + off])) off++
                    for (n in 0 until minOf(k, m - j)) { out[i + off + n] = out[i + off + n] + "  " + out[j + n].trim(); out[j + n] = "" }
                    i = m; continue
                }
            }
            i = maxOf(j, i + 1)
        }
        return out.filter { it.isNotEmpty() }
    }

    /** How well a reading holds together: 0 the lines add up to the total, 1 but for a discount or a charge, 2 they don't. */
    private fun fit(r: Read): Int {
        val total = r.total ?: return 2
        if (r.items.isEmpty() || (r.tax ?: 0.0) < 0 || (r.tip ?: 0.0) < 0) return 2
        val lines = r.items.sumOf { it.second }; val gap = kotlin.math.abs(total - lines - (r.tax ?: 0.0) - (r.tip ?: 0.0))
        return if (gap < 0.02) 0 else if (gap <= 0.4 * lines) 1 else 2
    }
    /** The same receipt as the reader gave it ([plain]) and put back in rows by where the words stand ([rows]): whichever adds up better; when
     *  neither does, the rows, whose first line is really the top of the paper (where the shop's name is). */
    fun best(plain: String, rows: String): String = if (rows.isNotBlank() && fit(read(rows)) <= fit(read(plain))) rows else plain

    /** A line that can't be the shop's name: a heading ("Receipt"), a greeting, "Date…", "Tel…". */
    fun notShop(l: String): Boolean = l.lowercase().trim(' ', ':', '#').let { has(NOT_SHOP, it) || has(NOT_SHOP_LINE, it) || has("^(thank|welcome|please|hello|order|table|server|cashier|guest|store ?#|store \\d|reg)\\b", it) }

    /** Paper with prices on it that isn't a receipt: a bank or card statement (a day and a sum on line after line), or a menu (prices and no total). */
    fun notReceipt(text: String): Boolean {
        if (has("\\b(account summary|opening balance|closing balance|previous balance|statement (period|date)|minimum payment|transaction history|beginning balance|ending balance)\\b", text)) return true
        val lines = text.lines(); val month = "(jan(uary)?|feb(ruary)?|mar(ch)?|apr(il)?|may|june?|july?|aug(ust)?|sept?(ember)?|oct(ober)?|nov(ember)?|dec(ember)?)"
        // A day at the start of the line. "5.00" on its own is a price, so dots and dashes need their year too.
        val day = Regex("(?i)^\\W*(\\d{1,2}/\\d{1,2}(/\\d{2,4})?|\\d{1,2}[.-]\\d{1,2}[.-]\\d{2,4}|\\d{4}-\\d{2}-\\d{2}|$month\\.? \\d{1,2}|\\d{1,2} $month)\\b")
        if (lines.count { day.containsMatchIn(it) } >= 4) return true
        return money(text).size >= 5 && !has("\\b(total|amount due|balance due|amount paid|to pay|summe|gesamt|totale|importe|montant|a pagar|kul|कुल)\\b|合計|总计|合计", text)
    }

    fun read(text: String): Read {
        // Lines that are only punctuation (":" "=") or only a currency ("RM", "$") sit between a label and its amount.
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !Regex("(?i)[\\W_]+|RM|USD|MYR|[\$€£₹¥]").matches(it) }
        val top = lines.take(25).map { columns(it).firstOrNull() ?: it }
        val first = top.take(10)
        fun shopLike(l: String): Boolean {
            val low = l.lowercase().trim(' ', ':', '#')
            return l.length > 2 && !moneyRe.containsMatchIn(l) && !Regex("^\\d").containsMatchIn(l) && !has(NOT_SHOP, low) && !has(NOT_SHOP_LINE, low) &&
                !ExpenseCheck.isPlaceholder(l) && !low.contains("@") && !low.contains("www") && l.count { it.isLetter() } >= 3
        }
        val merchant = top.firstOrNull { shopLike(it) && has(SHOP_WORD, it) } ?: first.firstOrNull { shopLike(it) } ?: ""

        var total: Double? = null; var sub: Double? = null; var tax: Double? = null; var tip: Double? = null
        var balance: Double? = null; var strong: Double? = null; var rounded: Double? = null; var change: Double? = null; var tendered: Double? = null
        val items = ArrayList<Double>()
        val named = ArrayList<Pair<String, Double>>()
        val rows = pairColumns(lines).toMutableList()
        for (i in 0 until rows.size - 1) {
            if (has("^\\s*(grand\\s+)?total\\b[^\\d]*$", rows[i]) && money(rows[i]).isEmpty()) {
                val nxt = rows[i + 1]
                if (nxt.count { it.isLetter() } <= 3 && money(nxt).isNotEmpty()) { rows[i] = rows[i] + "  " + nxt; rows[i + 1] = "" }
            }
        }
        var summary = false
        for (raw in rows) {
            if (raw.isEmpty()) continue
            // A GST/tax summary table repeats the totals split by rate (excl. tax, tax, incl.): nothing in it is the bill.
            if (has("\\b(gst|tax|vat)\\s*(summary|analysis|breakdown)\\b", raw)) { summary = true; continue }
            if (summary && !has("\\b(cash|tendered|change|paid|card|visa)\\b", raw)) continue
            val l = raw.replace(Regex("\\d{1,2}(?:[.,]\\d{1,3})?\\s?%"), " ")
            val amt = money(l).mapNotNull { amount(it) }.lastOrNull() ?: continue
            val amounts = money(l).mapNotNull { amount(it) }
            val cells = columns(l).map { it.replace(moneyRe, "").trim(' ', '.', ':', '-', '\t', '$', '€', '£', '₹') }.filter { it.isNotEmpty() }.toMutableList()
            // "1  Front brake cables  100.00": a leading count is the quantity, not part of the name.
            if (cells.size > 1 && Regex("^\\d{1,3}$").matches(cells[0])) cells.removeAt(0)
            else if (cells.size == 1 && amounts.size >= 2) {
                val m = Regex("^\\d{1,3}\\s+(?=\\D)").find(cells[0])
                val q = m?.value?.trim()?.toDoubleOrNull()
                if (m != null && q != null && q > 0 && kotlin.math.abs(q * amounts[amounts.size - 2] - amt) <= 0.02) cells[0] = cells[0].substring(m.value.length)
            }
            val label = cells.joinToString(" ").trim()
            val low = label.lowercase()
            when {
                has("\\b(accepted|tendered|cash\\s*received|amount\\s*received|cash\\s*paid)\\b", low) -> tendered = amt
                has("\\b(sub ?total)\\b", low) -> sub = amt
                has("\\b(tax|vat|gst|hst)\\b", low) && !has("\\btotal\\b(?!\\s*(gst|tax|vat|hst))", low) -> tax = (tax ?: 0.0) + amt
                has("\\b(tip|gratuity)\\b", low) -> tip = amt
                has("\\btotal\\b.*\\b(due|payable)\\b", low) && amt > 0 -> strong = maxOf(strong ?: 0.0, amt)
                has("\\b(balance due|balance|amount due)\\b", low) -> if (amt > 0) balance = amt
                has("\\btotal\\s*(qty|quantity|items?|discount|savings?|saved|gst|tax|vat|excl|exclusive|before)", low) -> {}
                has("\\b(total after rounding|total amt rounded|rounded total|total rounded|total \\(?rounded\\)?|nett? total)\\b", low) && amt > 0 -> rounded = amt
                has("\\b(grand total|net total|final total|total amount|total payable|amount payable|total sales|total \\(?incl|total due|nett?)\\b", low) && amt > 0 -> strong = maxOf(strong ?: 0.0, amt)
                has("\\b(total|total paid|amount paid)\\b", low) -> if (amt > 0) total = maxOf(total ?: 0.0, amt)
                has("\\b(change|baki)\\b", low) -> change = amt
                has("\\b(cash|tendered|tunai)\\b", low) -> tendered = amt
                has("\\b(visa|mastercard|amex|card|auth|approval|paid)\\b", low) -> {}
                label.count { it.isLetter() } >= 2 && amt > 0 && label.split(" ").size <= 9 -> {
                    items += amt
                    if (!has("\\b(due date|p\\.?o\\.?|invoice|receipt (date|number|#))\\b", low)) named += label to amt
                }
            }
        }
        strong?.let { total = it }
        rounded?.let { total = it }
        val t = tendered; val c = change
        if (t != null && c != null && t > c) {
            val paid = Math.round((t - c) * 100) / 100.0
            val cur = total
            if (cur == null || (kotlin.math.abs(cur - paid) > 0.01 && (cur > t || cur == 0.0))) total = paid
        }
        if (total == null) total = balance
        if (total == null && sub != null) total = sub!! + (tax?.takeUnless { ExpenseCheck.taxImpossible(it, sub!! + it) } ?: 0.0) + (tip ?: 0.0)
        if (total == null && items.isNotEmpty()) total = items.sum()
        val odd = ExpenseCheck.taxImpossible(tax, total)
        return Read(merchant, total, named, if (odd) null else tax, tip, sub, odd)
    }
}
