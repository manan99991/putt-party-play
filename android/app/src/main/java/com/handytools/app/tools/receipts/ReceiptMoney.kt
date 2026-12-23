package com.handytools.app.tools.receipts

import java.util.Locale
import kotlin.math.abs

/**
 * The amounts on a receipt as they were printed, not as the camera spelled them (23 Dec: ₹1,065.76 went into an expense sheet as 65.76).
 * The phone's reader doesn't know ₹ and gives F, 7, T, {, * or nothing; it puts a space inside "1, 065.76"; and every country groups its
 * thousands its own way. [plain] writes each amount as 1065.76 and never drops a leading digit; [settle] takes off a digit that was really
 * the money's sign, only when the receipt's own sums then come out. Pure, unit-tested on what the phone really read.
 */
object ReceiptMoney {
    enum class Kind { ITEM, SUB, TAX, TIP, STRONG, TOTAL, ROUNDED, BALANCE, CASH, CHANGE, PAID, DISCOUNT, ROUNDING, OTHER }

    /** Long words the reader tore in two ("Gesamtbet rag", "Masterca rd"), put together again. */
    private val torn = listOf("gesamtbetrag", "gesamtsumme", "zwischensumme", "rechnungsbetrag", "umsatzsteuer", "mehrwertsteuer", "rückgeld", "wechselgeld", "kartenzahlung", "girocard", "mastercard", "subtotal", "subtotale", "complessivo", "multibanco", "contante", "efectivo", "gratuity", "imponible", "imponibile")
        .map { w -> Regex("(?i)(?<!\\p{L})" + w.toList().joinToString(" ?") { Regex.escape(it.toString()) } + "(?!\\p{L})") to w }
    fun whole(l: String): String = if (' ' !in l) l else torn.fold(l) { s, (re, w) -> re.replace(s) { m -> if (' ' in m.value) (if (m.value.any { it.isLowerCase() }) w.replaceFirstChar { it.uppercase() } else w.uppercase()) else m.value } }
    private fun has(p: Regex, s: String) = p.containsMatchIn(s)
    private const val B = "(?<![\\p{L}\\p{M}\\d])"; private const val E = "(?![\\p{L}\\p{M}\\d])"
    private fun w(words: String, free: String = "") = Regex("(?i)$B(?:$words)$E" + if (free.isEmpty()) "" else "|$free")

    private val sub = w("sub[ -]?total[ei]?|zwischensumme|sous[ -]?total(?: ht)?|total ht|base imponible|imponibile|netto(?:betrag)?|net amount|taxable (?:value|amount)", "小計|小计|उप[ -]?(?:योग|कुल)")
    private val tax = w("(?:sales )?tax|vat|[csi]?gst|hst|pst|qst|sst|cess|mwst|ust|umsatzsteuer|mehrwertsteuer|tva|iva|imposto|impuesto|icms|iss", "消費[税稅]|内税|外税|税額|增值税|税额|जीएसटी|${B}कर$E")
    private val strongTotal = w("gesamtbetrag|gesamtsumme|endbetrag|endsumme|zu zahlen|rechnungsbetrag|zahlbetrag|net [àa] payer|[àa] payer|total ttc|montant total|totale? complessivo|totale documento|importe total|total a pagar|valor total|valor a pagar|total geral|total general", "総合計|总计|應付|应付|实付|सकल योग|कुल राशि|देय राशि")
    private val total = w("totale?|summe|gesamt|insgesamt|importe|montant", "[合台][計计汁]|$B(?:कुल|योग)$E")
    private val cash = w("espèces|especes|efectivo|contant[ei]|pagamento contanti|dinheiro|numerário|numerario|bar gegeben|barzahlung|gegeben", "^\\s*bar\\s*$|お?預り|お預|[现現]金|नकद|नगद")
    private val change = w("rückgeld|ruckgeld|wechselgeld|rendu|monnaie|cambio|vuelto|resto|troco", "お?釣|找零|वापसी")
    private val paid = w("girocard|ec[ -]?karte|karte|kartenzahlung|carte(?: bancaire)?|cb|tarjeta|carta di credito|bancomat|multibanco|mb way|cart[ãa]o|pix|eftpos|interac|upi|paytm|phonepe|g ?pay|maestro", "微信支付|支付宝|クレジット|भुगतान")
    private val rounding = w("round(?:ing|ed)?(?: ?off| adj(?:ustment)?)?|r/off|rundung|arrondi|redondeo|arrotondamento|arredondamento")
    private val discount = w("discounts?|savings?|rabatt|nachlass|remise|réduction|descuento|sconto|desconto|coupon", "割引|値引|优惠|折扣|छूट")
    private val tip = w("tip|gratuity|trinkgeld|pourboire|propina|mancia|gorjeta|service charge", "服务费|サービス料")
    private val any = listOf(sub, tax, strongTotal, total, cash, change, paid)

    /** A word that says "this is the sum", in any of the app's languages. */
    fun totalWord(text: String): Boolean = whole(text).let { t -> has(total, t) || has(strongTotal, t) || has(Regex("(?i)\\b(amount due|balance due|amount paid|to pay)\\b"), t) }
    /** Amounts with no word for their sum, on a paper whose other words weren't read either: it's in letters this reader doesn't know. A price
     *  list or a table in plain words has no sum and needs no other reader. On rupee paper the sum's own word can be the only one in Hindi. */
    fun unnamed(t: String): Boolean {
        if (ReceiptRules.amounts(plain(t)) < 2 || totalWord(t)) return false
        return PaperPlace.of(t).currency == "INR" || t.lines().count { l -> Regex("\\p{L}{4,}").containsMatchIn(l) } < 0.5 * t.lines().count { it.isNotBlank() }
    }
    /** Words only a receipt or a till has, in any of the app's languages: how many different kinds of them. */
    fun tillWords(t: String): Int = listOf(sub, tax, cash, change, paid).count { has(it, whole(t)) }
    /** A line that names a sum rather than something bought. */
    fun namesSum(l: String): Boolean = any.any { has(it, l) }
    /** What a label outside English says; null when none of these words is in it. */
    fun kind(low: String): Kind? = when {
        has(sub, low) -> Kind.SUB
        has(rounding, low) && !has(total, low) -> Kind.ROUNDING
        has(tax, low) && !(has(total, low) || has(strongTotal, low)) -> Kind.TAX
        has(strongTotal, low) -> Kind.STRONG
        has(change, low) -> Kind.CHANGE
        has(cash, low) -> Kind.CASH
        has(discount, low) && !has(Regex("(?i)\\btotal (?:after|incl)"), low) -> Kind.DISCOUNT
        has(paid, low) && !has(total, low) -> Kind.PAID
        has(tip, low) -> Kind.TIP
        has(total, low) && low.none { it in 'a'..'z' } -> Kind.TOTAL
        has(w("totale|summe|gesamt|insgesamt|importe|montant"), low) -> Kind.TOTAL
        else -> null
    }

    /** Stands on a line of its own under words read from a photo too blurred to trust. It can't be seen, and says so wherever the text goes. */
    const val BLURRED = "\u2063"
    /** How sure the reader has to be, on average, before its figures are taken as they are: 23 photos that could be read gave 0.71 to 0.86, a blurred one 0.49. */
    fun tooBlurred(sure: List<Float>): Boolean = sure.size >= 4 && sure.average() < 0.62

    // ---- as printed ----

    private const val SIGN = "€£$₹¥₩"
    /** Numbers that are nobody's money: a tax number, a phone, a day. */
    private val ids = Regex("$B(?i:cnpj|cpf|che|abn|p\\.? ?iva|partita iva|gst ?in|vat (?:no|reg)|siret|siren|n\\.?i\\.?f|c\\.?i\\.?f|r\\.?f\\.?c|steuer ?- ?nr|ust ?- ?id ?-?(?:nr)?|telefon|tel|ph|phone|fax|mob|fssai|hst(?= \\d{5})|gst (?:no|reg))[ .:#°-]*(?:(?i:no|nr|reg|gb|de)[ .:]*)*[+(]?[\\dA-Z]*\\d[\\dA-Z ./()-]{4,}|登録番号[^\\n]*")
    private val day = Regex("(?<![\\d.,])(?:\\d{4} ?[-/.年] ?\\d{1,2} ?[-/.月] ?\\d{1,2}日?|\\d{1,2} ?([-/.]) ?\\d{1,2} ?\\1 ?(?:\\d{4}|\\d{2}(?![\\d.,])))(?!\\d(?!\\d?:))")
    private const val END = "(?= ?(?:[$SIGN]|EUR|CHF|USD|[A-Z*])?\\s*(?:$|\\s{2}|\\t))"
    private val percent = Regex("(\\d) ?([.,]) ?(\\d{1,2})(?= ?%)")
    private val thousandGap = Regex("(?<=[\\dlIoO|]) ?([.,]) ?(?=[\\dOo]{3} ?[.,] ?[\\dOo]{2}(?![\\dOo]))")
    private val centGap = Regex("(?<=\\d)(?: ([.,]) ?|([.,]) )(?=[\\dOo]{2}$END)")
    private val lettered = Regex("(?<![\\p{L}\\p{M}\\d.,])[\\dOolI|]{1,3}(?:[.,][\\dOolI|]{2,3})*[.,][\\dOolI|]{2}(?![\\p{L}\\d])")
    private val spaced = Regex("(^|\\s{2}|\\t|[$SIGN] ?|(?i:total|ttc|summe|totale|betrag|payer) )(\\d{1,3}(?: \\d{3})+[.,]\\d{2})(?!\\d)")
    private const val GROUPED = "\\d{1,3}(?:[.,]\\d{3})+[.,]\\d{2}|\\d{1,3}(?:[.,]\\d{2})+[.,]\\d{3}(?:\\.\\d{2})?|\\d+[.,]\\d{2}"
    private const val STOP = "(?![\\d/]|[.,:]\\d)"
    /** One character stuck to an amount that isn't a sign we know: the sign, misread. ("x2.50" and "@2.50" are how many and each.) */
    private val mark = Regex("(?<![\\p{L}\\p{M}\\d.,/:'#-])[^\\s\\d$SIGN.,:/()+%'\"xX@#|-](?=(?:$GROUPED)$STOP)")
    private val amount = Regex("(?<![\\d.,/:])(?:$GROUPED)$STOP")
    private val round = Regex("([$SIGN]) ?(\\d{1,3}(?:[.,]\\d{2,3})*[.,]\\d{3}|\\d{1,8})(?![\\d.,/]*\\d)(?!%)")
    private val wholeAfter = Regex("(?<![\\d.,/-])(\\d{1,3}(?:,\\d{3})+|\\d{1,7}) ?[円元](?!\\p{L})")
    private val bare = Regex("(\\s{2}|\\t|^)(\\d{1,3}(?:,\\d{3})+|\\d{2,7})\\s*$")

    fun value(t: String): Double? {
        val s = t.filter { it.isDigit() || it == '.' || it == ',' }; val at = s.indexOfLast { it == '.' || it == ',' }
        return if (at < 0 || s.length - at - 1 != 2) s.filter { it.isDigit() }.toDoubleOrNull() else (s.substring(0, at).filter { it.isDigit() } + "." + s.substring(at + 1)).toDoubleOrNull()
    }
    private fun two(v: Double) = String.format(Locale.US, "%.2f", v)

    /** [text] with every amount written plainly ("1065.76"), its real sign kept where there is one, and numbers that aren't money left out. */
    fun plain(text: String, place: PaperPlace.Place = PaperPlace.of(text)): String = noted(text, place).replace(SURE, "").replace(ODD, "")
    /** Beside an amount: its sign, or a thousands' mark right after its first digit, was read, so that digit is a digit. */
    const val SURE = "\uE001"
    /** Beside an amount: thousands are marked on this paper but not in it, so its first digit was probably the sign ("7640.00" beside "1,065.76"). */
    const val ODD = "\uE000"
    private val firm = Regex("^\\d[.,]\\d{2,3}[.,]"); private val loose = Regex("^\\d{4}[.,]\\d{2}$"); private val anyGroup = Regex("(?<![\\d.,])\\d{1,3} ?[.,] ?\\d{3} ?[.,] ?\\d{2}(?!\\d)")
    /** [plain], with what the paper says about each amount's first digit ([SURE], [ODD]) still beside it. */
    fun noted(text: String, place: PaperPlace.Place = PaperPlace.of(text)): String { val grouped = anyGroup.containsMatchIn(text); return PaperPlace.ascii(text).lines().joinToString("\n") { line ->
        var s = whole(line).replace(ids, "").replace(day, "")
        s = s.replace(Regex("(?<![\\p{L}])(?:R|CA|AU|NZ|US|MX|A|C|S)\\\$ ?(?=\\d)"), "\\$").replace(Regex("(?i)(?<![\\p{L}])rs\\.? ?(?=\\d)"), "₹")
        s = percent.replace(s) { it.groupValues[1] + it.groupValues[2] + it.groupValues[3] }
        s = thousandGap.replace(s, "$1"); s = centGap.replace(s) { it.groupValues[1] + it.groupValues[2] }
        s = lettered.replace(s) { m -> if (m.value.count { it.isDigit() } < 2) m.value else m.value.map { when (it) { 'O', 'o' -> '0'; 'l', 'I', '|' -> '1'; else -> it } }.joinToString("") }
        s = s.replace(Regex("(?<=\\d)['’`´](?=\\d{3})"), "")
        s = spaced.replace(s) { it.groupValues[1] + it.groupValues[2].replace(" ", "") }
        s = mark.replace(s) { if (it.value in "$SURE$ODD") it.value else SURE }
        s = amount.replace(s) { m -> value(m.value)?.let { v -> (if (firm.containsMatchIn(m.value)) SURE else if (grouped && loose.containsMatchIn(m.value)) ODD else "") + two(v) } ?: m.value }
        s = round.replace(s) { m -> m.groupValues[1] + (value(m.groupValues[2])?.let(::two) ?: m.groupValues[2]) }
        s = wholeAfter.replace(s) { m -> value(m.groupValues[1])?.let(::two) ?: m.value }
        if (place.currency in setOf("JPY", "KRW", "IDR")) s = bare.replace(s) { m -> m.groupValues[1] + (value(m.groupValues[2])?.let(::two) ?: m.groupValues[2]) }
        s
    } }

    // ---- the receipt's own sums ----

    /** One row with an amount. [signed]: its money sign was read, so no digit of it can be one. */
    data class Row(val at: Int, val kind: Kind, val amount: Double, val signed: Boolean, /** How many and each, when the row says so. */ val times: Double? = null, /** See [ODD]. */ val odd: Boolean = false)
    data class Settled(/** New amounts by [Row.at]. */ val changes: Map<Int, Double>, /** Something else on the paper agrees with the total. */ val agrees: Boolean, /** There was something to compare it with. */ val could: Boolean, /** Another total would agree just as well. */ val either: Boolean = false)

    private fun cents(v: Double) = Math.round(v * 100)
    /** The amount without its first digit, when that can have been the money's sign: ₹640.00 read as 7640.00. */
    private fun without(r: Row): Double? {
        val s = two(abs(r.amount)); if (r.signed || r.amount < 0 || s.indexOf('.') < 2) return null
        val rest = s.drop(1); if (rest[0] == '0' && rest[1] != '.') return null
        return rest.toDouble()
    }

    /**
     * What the amounts must have been for the items, the tax and the total to agree. Nothing changes unless a sum then comes out that didn't
     * before, or the paper itself says a first digit was the sign. [unread]: this money's sign is one the reader never gets right (₹);
     * [signs]: some of them were seen as a letter, so they are printed.
     */
    fun settle(rows: List<Row>, unread: Boolean = false, signs: Boolean = false): Settled {
        val t = rows.lastOrNull { it.kind == Kind.ROUNDED } ?: rows.filter { it.kind == Kind.STRONG }.maxByOrNull { it.amount } ?: rows.filter { it.kind == Kind.TOTAL }.maxByOrNull { it.amount } ?: return Settled(emptyMap(), agrees = false, could = false)
        val s = rows.lastOrNull { it.kind == Kind.SUB }; val tax = rows.filter { it.kind == Kind.TAX }.takeLast(5); val items = rows.filter { it.kind == Kind.ITEM }.take(60)
        val round = rows.filter { it.kind == Kind.ROUNDING }.sumOf { it.amount }
        val other = rows.filter { it.kind == Kind.TIP }.sumOf { it.amount } + round - rows.filter { it.kind == Kind.DISCOUNT }.sumOf { abs(it.amount) }
        val tendered = rows.lastOrNull { it.kind == Kind.CASH }; val change = rows.lastOrNull { it.kind == Kind.CHANGE } ?: rows.lastOrNull { it.kind == Kind.BALANCE && tendered != null }
        val pays = rows.filter { it.kind == Kind.PAID } + rows.filter { (it.kind == Kind.TOTAL || it.kind == Kind.STRONG) && it.at != t.at }
        fun ways(r: Row?): List<Double?> = if (r == null) listOf(null) else listOfNotNull(r.amount, without(r))
        fun near(a: Double, b: Double) = abs(a - b) < 0.025
        fun taken(r: Row) = two(r.amount)[0].let { it == '7' || it == '2' || (signs && it == '1') }
        /** What it costs to take this one's first digit for the sign: nothing, or less, when the paper hints at it. */
        fun cost(r: Row): Int = if (r.odd) -6 else if (unread && signs && taken(r)) -1 else 2

        /** The first digits to take off so the items come to [target], the likeliest ones; null when none do. */
        fun items(target: Double): Pair<Set<Int>, Int>? {
            if (items.isEmpty()) return null
            val forced = items.filter { r -> without(r)?.let { d -> r.times != null && near(r.times, d) } == true }.map { it.at }.toSet()
            val over = items.sumOf { r -> cents(if (r.at in forced) without(r)!! else r.amount) } - cents(target)
            if (over < -2) return null
            var sums = HashMap<Long, Pair<Set<Int>, Int>>().also { it[0L] = emptySet<Int>() to 0 }
            for (r in items) { if (r.at in forced) continue; val d = without(r) ?: continue; val gap = cents(r.amount) - cents(d)
                val next = HashMap(sums); for ((k, v) in sums) { val n = k + gap; if (n <= over + 2 && (next[n]?.second ?: 999) > v.second + cost(r)) next[n] = v.first + r.at to v.second + cost(r) }
                sums = next; if (sums.size > 20_000) return null }
            return (-2L..2L).mapNotNull { sums[over + it] }.minByOrNull { it.second }?.let { it.first + forced to it.second }
        }

        class Way(val points: Int, val cost: Int, val changes: Map<Int, Double>)
        val found = ArrayList<Way>(); var asRead = 0
        val taxWays = tax.fold(listOf(emptyList<Double>())) { all, r -> all.flatMap { a -> ways(r).map { a + it!! } } }
        for (tv in ways(t)) for (sv in ways(s)) for (xs in taxWays) {
            val total = tv!!; val x = xs.sum(); var points = 0; var price = 0
            val ch = HashMap<Int, Double>(); if (total != t.amount) { ch[t.at] = total; price += cost(t) }; if (s != null && sv != s.amount) { ch[s.at] = sv!!; price += cost(s) }
            tax.forEachIndexed { i, r -> if (xs[i] != r.amount) { ch[r.at] = xs[i]; price += cost(r) } }
            // The subtotal and what comes on top; or tax already inside.
            if (sv != null && (near(sv + x + other, total) || near(sv + other, total) || near(sv, total))) points += 4
            val aims = (if (sv != null) listOf(sv, sv + abs(other), total) else emptyList()) + listOf(total - other, total - round, total - x - other, total)
            aims.distinct().mapNotNull(::items).minByOrNull { it.second }?.let { (off, c) -> points += 4; price += c; for (r in items) if (r.at in off) ch[r.at] = without(r)!! }
            if (pays.any { p -> ways(p).any { it != null && near(it, total) } }) points += 2
            if (tendered != null && change != null) ways(tendered).forEach { c -> ways(change).forEach { b -> if (near(c!! - b!!, total)) points = points or 1 } }
            if (tax.isNotEmpty() && ExpenseCheck.taxImpossible(x, total)) points -= 3
            if (ch.isEmpty()) asRead = points
            if (points > 0) found += Way(points, price, ch)
        }
        val could = s != null || items.isNotEmpty() || pays.isNotEmpty()
        val best = found.maxWithOrNull(compareBy<Way> { it.points }.thenBy { -it.cost }) ?: return Settled(emptyMap(), false, could)
        val asItIs = Way(asRead, 0, emptyMap()); val take = if (asRead == best.points && best.cost >= 0) asItIs else best
        val total = take.changes[t.at] ?: t.amount
        // Two totals would do, and nothing on the paper settles which: ₹98.93 or 298.93.
        val either = unread && found.any { w -> w.points == take.points && !near(w.changes[t.at] ?: t.amount, total) && taken(t) }
        // The payments, put right only to agree with the total.
        val more = pays.mapNotNull { p -> without(p)?.takeIf { near(it, total) && !near(p.amount, total) }?.let { p.at to it } }
        return Settled(if (take.changes.isEmpty()) emptyMap() else take.changes + more, take.points > 0, could, either)
    }
}
