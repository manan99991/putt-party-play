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
                    /** A tax was read that no receipt could have (it, or the total, was misread); [tax] is then empty. */ val taxOdd: Boolean = false,
                    /** Nothing else on the paper agrees with the total (or its first digit may have been the money's sign): it should be looked at. */ val check: Boolean = false,
                    /** Something else on the paper agrees with the total. */ val agrees: Boolean = false,
                    /** The tax is part of the prices already ("davon MwSt"), not added to them. */ val taxInside: Boolean = false)

    private fun money(t: String) = moneyRe.findAll(t).map { it.value }.toList()
    /** How many amounts of money are in [t]. */
    fun amounts(t: String): Int = money(t).size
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
                    val sum = (i until j).lastOrNull { ReceiptMoney.namesSum(out[it]) || has("\\b(total|change|cash|balance|amount|visa|mastercard|card)\\b", out[it]) }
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

    /** How well a reading holds together: 0 its goods and something else agree with the total, 1 only a part does, 2 nothing does. */
    private fun fit(r: Read): Int = if (r.total == null || !r.agrees || (r.tax ?: 0.0) < 0 || (r.tip ?: 0.0) < 0) 2 else if (r.items.isEmpty() || (r.check)) 1 else 0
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
        return money(ReceiptMoney.plain(text)).size >= 5 && !ReceiptMoney.totalWord(text)
    }

    fun read(given: String): Read {
        // Camera junk put right first (26 Dec): "$12.0šł" is $12.00, an item code isn't part of the name, a tax flag isn't a word.
        val text = ReceiptFix.clean(given)
        val place = PaperPlace.of(text)
        // Lines that are only punctuation (":" "=") or only a currency ("RM", "$") sit between a label and its amount.
        val noted = ReceiptMoney.noted(text, place)
        val lines = noted.lines().map { it.trim() }.filter { it.isNotEmpty() && !Regex("(?i)[\\W_]+|RM|USD|MYR|[\$€£₹¥]").matches(it) }
        val top = lines.take(25).map { columns(it).firstOrNull() ?: it }
        val first = top.take(10)
        fun shopLike(l: String): Boolean {
            val low = l.lowercase().trim(' ', ':', '#')
            return l.length > 2 && !moneyRe.containsMatchIn(l) && !Regex("^\\d").containsMatchIn(l) && !has(NOT_SHOP, low) && !has(NOT_SHOP_LINE, low) &&
                !ExpenseCheck.isPlaceholder(l) && !low.contains("@") && !low.contains("www") && l.count { it.isLetter() } >= 3
        }
        // The shop stands above what was bought: "Filter Coffee x3  135.00" has a shop's word in it too.
        val above = lines.take(25).indexOfFirst { moneyRe.containsMatchIn(it) }.let { n -> if (n > 0 && top.take(n).any(::shopLike)) top.take(n) else top }
        val merchant = above.firstOrNull { shopLike(it) && has(SHOP_WORD, it) } ?: first.firstOrNull { shopLike(it) } ?: ""

        val rows = pairColumns(lines).toMutableList()
        for (i in 0 until rows.size - 1) {
            if ((has("^\\s*(grand\\s+)?total\\b[^\\d]*$", rows[i]) || (ReceiptMoney.totalWord(rows[i]) && rows[i].none { it.isDigit() })) && money(rows[i]).isEmpty()) {
                val nxt = rows[i + 1]
                if (nxt.count { it.isLetter() } <= 3 && money(nxt).isNotEmpty()) { rows[i] = rows[i] + "  " + nxt; rows[i + 1] = "" }
            }
        }
        val seen = ArrayList<ReceiptMoney.Row>(); var guessed = false
        /** Adds the rows up; [put] holds amounts whose first digit turned out to be the money's sign. */
        fun pass(put: Map<Int, Double>): Read {
        var total: Double? = null; var sub: Double? = null; var tax: Double? = null; var tip: Double? = null
        var balance: Double? = null; var strong: Double? = null; var rounded: Double? = null; var change: Double? = null; var tendered: Double? = null
        val items = ArrayList<Double>()
        val named = ArrayList<Pair<String, Double>>()
        /** How many of each named line, when only one price was printed on it (it may be the price of one). */
        val counts = ArrayList<Double?>()
        seen.clear()
        var summary = false
        for ((at, raw) in rows.withIndex()) {
            if (raw.isEmpty()) continue
            // A GST/tax summary table repeats the totals split by rate (excl. tax, tax, incl.): nothing in it is the bill.
            if (has("\\b(gst|tax|vat)\\s*(summary|analysis|breakdown)\\b", raw)) { summary = true; continue }
            if (summary && !has("\\b(cash|tendered|change|paid|card|visa)\\b", raw)) continue
            // What was noted beside the row's last amount.
            val said = raw.lastIndexOfAny(charArrayOf(ReceiptMoney.SURE[0], ReceiptMoney.ODD[0])).let { n -> if (n < 0 || moneyRe.findAll(raw).lastOrNull()?.range?.first?.let { it > n + 2 } == true) ' ' else if (raw[n] == ReceiptMoney.SURE[0]) 'S' else 'O' }
            val l = raw.replace(ReceiptMoney.SURE, "").replace(ReceiptMoney.ODD, "").replace(Regex("\\d{1,2}(?:[.,]\\d{1,3})?\\s?%"), " ")
            val amt = put[at] ?: money(l).mapNotNull { amount(it) }.lastOrNull() ?: continue
            val amounts = money(l).mapNotNull { amount(it) }
            // "  4 @ 1.25" or "2.31 lb @ 0.59/lb" under an item, with no words of its own: that item's quantity and amount.
            val atp = ReceiptFix.atPrice(l)
            if (atp != null && named.isNotEmpty() && items.isNotEmpty() && items.last() == named.last().second &&
                l.replace(moneyRe, " ").replace(Regex("(?i)\\b(lb|lbs|kg|g|oz|ea|pcs?)\\b"), "").count { it.isLetter() } < 2) {
                val line = if (amounts.size >= 2 && kotlin.math.abs(amt - atp.second) > 0.001) amt else Math.round(atp.first * atp.second * 100) / 100.0
                val k = named.size - 1
                items[items.size - 1] = line; named[k] = named[k].first to line; counts[k] = null
                continue
            }
            // The letter a till prints behind a price is its tax rate, not part of the name.
            val cells = columns(l.replace(Regex("(?<=[.,]\\d{2}) ?[A-Z]{1,2}\\*?\\s*$"), "")).map { it.replace(moneyRe, "").trim(' ', '.', ':', '-', '\t', '$', '€', '£', '₹') }.filter { it.isNotEmpty() }.toMutableList()
            // "1  Front brake cables  100.00": a leading count is the quantity, not part of the name.
            var count: Double? = null
            if (cells.size > 1 && Regex("^\\d{1,3}$").matches(cells[0])) { if (amounts.size < 2) count = cells[0].toDoubleOrNull(); cells.removeAt(0) }
            else if (cells.size == 1 && amounts.size >= 2) {
                val m = Regex("^\\d{1,3}\\s+(?=\\D)").find(cells[0])
                val q = m?.value?.trim()?.toDoubleOrNull()
                if (m != null && q != null && q > 0 && kotlin.math.abs(q * amounts[amounts.size - 2] - amt) <= 0.02) cells[0] = cells[0].substring(m.value.length)
            }
            val label = cells.joinToString(" ").trim()
            val low = label.lowercase()
            fun row(k: ReceiptMoney.Kind) {
                val each = if (k == ReceiptMoney.Kind.ITEM && amounts.size >= 2) Regex("(?<![\\d.])(\\d{1,3})(?![\\d.])").find(l)?.value?.toDoubleOrNull()?.let { it * amounts[amounts.size - 2] } else null
                seen += ReceiptMoney.Row(at, k, amt, said == 'S' || money(l).lastOrNull()?.trim()?.firstOrNull()?.let { it in "€£$₹¥₩" } == true, each, said == 'O')
            }
            val foreign = ReceiptMoney.kind(low)
            when {
                has("\\b(accepted|tendered|cash\\s*received|amount\\s*received|cash\\s*paid)\\b", low) -> { tendered = amt; row(ReceiptMoney.Kind.CASH) }
                has("\\b(sub ?total)\\b", low) || foreign == ReceiptMoney.Kind.SUB -> { sub = amt; row(ReceiptMoney.Kind.SUB) }
                foreign == ReceiptMoney.Kind.ROUNDING -> row(ReceiptMoney.Kind.ROUNDING)
                foreign == ReceiptMoney.Kind.TAX || (has("\\b(tax|vat|gst|hst)\\b", low) && !has("\\btotal\\b(?!\\s*(gst|tax|vat|hst))", low)) -> { tax = (tax ?: 0.0) + amt; row(ReceiptMoney.Kind.TAX) }
                has("\\b(tip|gratuity)\\b", low) || foreign == ReceiptMoney.Kind.TIP -> { tip = amt; row(ReceiptMoney.Kind.TIP) }
                has("\\btotal\\b.*\\b(due|payable)\\b", low) && amt > 0 -> { strong = maxOf(strong ?: 0.0, amt); row(ReceiptMoney.Kind.STRONG) }
                has("\\b(balance due|balance|amount due)\\b", low) -> if (amt > 0) { balance = amt; row(ReceiptMoney.Kind.BALANCE) }
                has("\\btotal\\s*(qty|quantity|items?|discount|savings?|saved|gst|tax|vat|excl|exclusive|before)", low) -> {}
                has("\\b(total after rounding|total amt rounded|rounded total|total rounded|total \\(?rounded\\)?|nett? total)\\b", low) && amt > 0 -> { rounded = amt; row(ReceiptMoney.Kind.ROUNDED) }
                (foreign == ReceiptMoney.Kind.STRONG || has("\\b(grand total|net total|final total|total amount|total payable|amount payable|net payable|total sales|total \\(?incl|total due|nett?)\\b", low)) && amt > 0 -> { strong = maxOf(strong ?: 0.0, amt); row(ReceiptMoney.Kind.STRONG) }
                has("\\b(total|total paid|amount paid)\\b", low) || foreign == ReceiptMoney.Kind.TOTAL -> if (amt > 0) { total = maxOf(total ?: 0.0, amt); row(ReceiptMoney.Kind.TOTAL) }
                has("\\b(change|baki)\\b", low) || foreign == ReceiptMoney.Kind.CHANGE -> { change = amt; row(ReceiptMoney.Kind.CHANGE) }
                has("\\b(cash|tendered|tunai)\\b", low) || foreign == ReceiptMoney.Kind.CASH -> { tendered = amt; row(ReceiptMoney.Kind.CASH) }
                has("\\b(visa|mastercard|amex|card|auth|approval|paid)\\b", low) || foreign == ReceiptMoney.Kind.PAID -> row(ReceiptMoney.Kind.PAID)
                foreign == ReceiptMoney.Kind.DISCOUNT -> row(ReceiptMoney.Kind.DISCOUNT)
                label.count { it.isLetter() } >= 2 && amt > 0 && label.split(" ").size <= 9 -> {
                    items += amt; row(ReceiptMoney.Kind.ITEM)
                    if (!has("\\b(due date|p\\.?o\\.?|invoice|receipt (date|number|#))\\b", low)) { named += label.replace(Regex("\\s+\\d{1,3} ?[xX×*]$"), "").replace(Regex("^[xX×@]\\s+"), "").trim() to amt; counts += count }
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
        // No line names the sum: what was bought isn't it (a blurred 186.38 was filed as the one price that could be read, 3.25).
        guessed = total == null && items.isNotEmpty()
        val odd = ExpenseCheck.taxImpossible(tax, total)
        // One price per line that was the price of ONE: five at 5.60 is 28.00, when only that reading adds up.
        ReceiptFix.unitPrices(counts.zip(named.map { it.second }), total, tax, tip, sub)?.let { times ->
            val k = items.size - named.size
            times.forEachIndexed { i, v -> named[i] = named[i].first to v; if (k + i in items.indices) items[k + i] = v }
        }
        return Read(merchant, total, named, if (odd) null else tax, tip, sub, odd)
        }
        val asRead = pass(emptyMap()); val sums = ReceiptMoney.settle(seen, place.currency == "INR", signs = Regex("(?:^|\\s)" + ReceiptMoney.SURE + "\\d{1,3}\\.").containsMatchIn(noted))
        val r = if (sums.changes.isEmpty()) asRead else pass(sums.changes)
        // A rupee sign is never read as one, so a lone total that begins with one of the digits it's taken for can't be trusted by itself.
        val sign = place.currency == "INR" && !sums.agrees && r.total?.let { it >= 100 && it.toString()[0] in "712" } == true
        // The lines as finally read (quantities, @-lines) bear the total out: that settles it too.
        val linesAgree = r.items.isNotEmpty() && r.total != null && ReceiptFix.mismatch(r.items.map { it.second }, r.total, r.tax, r.tip, r.subtotal) == null
        return r.copy(check = guessed || ReceiptMoney.BLURRED in text || r.total != null && ( (sums.could && !sums.agrees && !linesAgree) || sums.either || sign), agrees = (sums.agrees || linesAgree) && !guessed,
            taxInside = r.total != null && (r.tax ?: 0.0) > 0 && r.items.isNotEmpty() && kotlin.math.abs(r.items.sumOf { it.second } + (r.tip ?: 0.0) - r.total) < 0.025)
    }
}
