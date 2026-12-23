package com.handytools.app.tools.receipts

import java.text.DateFormat
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Locale

/**
 * Where a receipt or a letter is from, told by what only that country prints (a tax number, a tax's name, a phone code, its money), and what
 * follows from it: the currency, and whether 05/12 is the 5th of December or the 12th of May. Pure, unit-tested.
 */
object PaperPlace {
    /** [dayFirst] null: that country writes it both ways, or the paper doesn't say. [currency] "" when nothing says. */
    data class Place(val country: String, val currency: String, val dayFirst: Boolean?)

    private class Clue(val country: String, val weight: Int, pattern: String) { val re = Regex(pattern) }
    private fun c(country: String, weight: Int, pattern: String) = Clue(country, weight, pattern)
    private const val A = "(?<![\\p{L}\\p{M}\\d])"; private const val Z = "(?![\\p{L}\\p{M}\\d])"
    private val clues = listOf(
        c("IN", 4, "(?i)$A(gst ?in|cgst|sgst|igst|fssai)$Z"), c("IN", 4, "₹|(?i)$A(rs\\.? ?\\d|inr)"), c("IN", 3, "\\+ ?91[ -]?\\d"), c("IN", 2, "[\\u0900-\\u0963\\u0970-\\u097F]{2}"), c("IN", 3, "(?<![\\d,])\\d{1,2}(,\\d{2})+,\\d{3}(?![\\d,])"), c("IN", 2, "(?i)$A(upi|paytm|phonepe)$Z"),
        c("CH", 5, "$A(CHF|CHE-\\d)|\\+ ?41[ -]?\\d"),
        c("DE", 3, "(?i)$A(mwst|ust-?id|umsatzsteuer|steuer-?nr|summe|rückgeld|gesamtbetrag|gesamt|zwischensumme|girocard|vielen dank|bar gegeben)"), c("DE", 4, "\\+ ?4[39][ -]?\\d"),
        c("FR", 3, "(?i)$A(tva|siret|siren|ttc|sous-?total|carte bancaire|espèces|rendu|merci)$Z"), c("FR", 4, "\\+ ?33[ -]?\\d"),
        c("ES", 2, "(?i)$A(efectivo|cambio|fecha|importe|gracias|base imponible|tarjeta|total a pagar)$Z"), c("ES", 3, "(?i)$A[cn]\\.?i\\.?f\\.?:? ?[a-z]?\\d{7,8}|\\+ ?34[ -]?\\d"), c("ES", 1, "(?i)${A}iva$Z"),
        c("MX", 5, "(?i)${A}(mxn|r\\.?f\\.?c\\.?:? ?[a-zñ&]{3,4}\\d{6})|\\+ ?52[ -]?\\d"),
        c("PT", 3, "(?i)$A(multibanco|contribuinte|obrigad[oa]|numerário|nif)$Z"), c("PT", 4, "\\+ ?351[ -]?\\d"), c("PT", 1, "(?i)$A(iva|troco|dinheiro)$Z"),
        c("BR", 5, "(?i)R\\$|$A(cnpj|cpf)$Z|\\+ ?55[ -]?\\d"), c("BR", 2, "(?i)$A(troco|dinheiro|valor total|obrigad[oa])$Z"),
        c("IT", 3, "(?i)${A}p(art)?\\.? ?iva|$A(scontrino|documento commerciale|totale|contante|contanti|resto|imponibile|grazie)$Z"), c("IT", 4, "\\+ ?39[ -]?\\d"),
        c("JP", 4, "[\\u3041-\\u30FF]{2}|登録番号|消費税|お預|お釣|領収|\\+ ?81[ -]?\\d"), c("JP", 2, "[円税]"),
        c("CN", 4, "合计|总计|实付|应付|微信|支付宝|发票|小票|谢谢|\\+ ?86[ -]?\\d|(?i)$A(cny|rmb)"), c("CN", 1, "元"),
        c("GB", 4, "£|(?i)${A}gbp|vat (no|reg)[^\\n]{0,8}(gb|\\d{3})|\\+ ?44[ -]?\\d"), c("GB", 2, "$A[A-Z]{1,2}\\d[A-Z\\d]? ?\\d[A-Z]{2}$Z"),
        c("AU", 4, "(?i)${A}(abn|eftpos|aud)$Z|\\+ ?61[ -]?\\d"), c("AU", 2, "$A(NSW|VIC|QLD|ACT|TAS) \\d{4}$Z"), c("NZ", 5, "(?i)${A}nzd|\\+ ?64[ -]?\\d"),
        c("CA", 4, "(?i)$A(hst|pst|qst|cad)$Z|C(A)?\\$"), c("CA", 3, "$A[A-Z]\\d[A-Z] ?\\d[A-Z]\\d$Z"),
        c("US", 4, "(?i)$A(sales tax|usd)$Z"), c("US", 4, "$A[A-Z]{2}\\.? \\d{5}(-\\d{4})?$Z"), c("US", 3, "[a-z],? (A[KLRZ]|C[OT]|DE|FL|GA|HI|I[ADLN]|K[SY]|LA|M[ADEINOST]|N[CDEHJMVY]|O[HKR]|PA|RI|S[CD]|T[NX]|UT|V[AT]|W[AIVY])(?m:$| \\d{5})"), c("US", 1, "(?i)${A}tax$Z"), c("US", 2, "\\(\\d{3}\\) ?\\d{3}[- ]\\d{4}"),
        c("MY", 5, "$A(RM ?\\d|MYR|SST)|(?i)$A(sdn\\.? bhd)|\\+ ?60[ -]?\\d"), c("SG", 5, "S\\$|${A}SGD|\\+ ?65[ -]?\\d"), c("ID", 5, "${A}(Rp\\.? ?\\d|IDR)|(?i)${A}tunai$Z"), c("AE", 5, "(?i)${A}(aed|dhs)|\\+ ?971"), c("ZA", 5, "${A}ZAR|\\+ ?27[ -]?\\d"),
    )
    private val money = mapOf("IN" to "INR", "CH" to "CHF", "MX" to "MXN", "BR" to "BRL", "JP" to "JPY", "CN" to "CNY", "GB" to "GBP", "AU" to "AUD", "NZ" to "NZD", "CA" to "CAD", "US" to "USD", "MY" to "MYR", "SG" to "SGD", "ID" to "IDR", "AE" to "AED", "ZA" to "ZAR",
        "DE" to "EUR", "FR" to "EUR", "ES" to "EUR", "PT" to "EUR", "IT" to "EUR")

    fun of(text: String): Place {
        val t = ascii(text)
        val score = HashMap<String, Int>(); for (k in clues) if (k.re.containsMatchIn(t)) score.merge(k.country, k.weight, Int::plus)
        // The name of a tax is shared by neighbours: what only one of them has settles it.
        val best = score.maxByOrNull { it.value }?.takeIf { b -> b.value >= 3 && score.none { it.key != b.key && it.value == b.value && money[it.key] != money[b.key] } }?.key.orEmpty()
        val said = when {
            '€' in t || Regex("${A}EUR$Z").containsMatchIn(t) -> "EUR"; '£' in t -> "GBP"; Regex("C(A)?\\$").containsMatchIn(t) -> "CAD"; Regex("${A}A(U)?\\$").containsMatchIn(t) -> "AUD"; Regex("${A}NZ\\$").containsMatchIn(t) -> "NZD"; Regex("${A}S\\$").containsMatchIn(t) -> "SGD"; '₹' in t -> "INR"; "R$" in t -> "BRL"
            else -> Regex("$A(USD|CAD|AUD|NZD|GBP|INR|CHF|JPY|CNY|MXN|BRL|MYR|SGD|IDR|AED|ZAR|KRW|SEK|NOK|DKK|PLN|CZK)$Z").find(t)?.value
                ?: money[best] ?: if ('¥' in t) (if (Regex("[\\u3041-\\u30FF円]").containsMatchIn(t)) "JPY" else if (Regex("[\\u4E00-\\u9FFF]").containsMatchIn(t)) "CNY" else "JPY") else if ('₩' in t) "KRW" else if ('$' in t) "USD" else ""
        }
        // Money printed on it that the place doesn't use: the money is right, the place was a guess.
        val land = if (best.isNotEmpty() && said.isNotEmpty() && money[best] != said) "" else best
        val order = when {
            land == "US" -> false
            land in setOf("CA", "JP", "CN", "ZA") -> null
            land.isNotEmpty() || said in setOf("EUR", "GBP", "INR", "BRL", "AUD", "NZD", "MXN", "CHF", "MYR", "SGD", "IDR", "AED", "SEK", "NOK", "DKK", "PLN", "CZK") -> true
            said == "USD" && '$' !in t -> false
            else -> null
        }
        return Place(land, said, order)
    }

    /** How this phone's region writes a day in numbers. */
    fun dayFirstHere(l: Locale = Locale.getDefault()): Boolean = runCatching { (DateFormat.getDateInstance(DateFormat.SHORT, l) as SimpleDateFormat).toPattern().let { p -> p.indexOf('d') in 0 until p.indexOf('M').coerceAtLeast(0) } }.getOrDefault(false)
    /** The day first in [text]: by where the paper is from, or else as this phone's region writes it. */
    fun dayFirst(text: String): Boolean = of(text).dayFirst ?: dayFirstHere()

    /** Full-width and Indian digits as plain ones, and full-width marks (￥ ，．：) as the usual ones. */
    fun ascii(s: String): String = if (s.all { it.code < 0x250 }) s else buildString(s.length) {
        for (ch in s) when {
            ch == '￥' -> append('¥')
            ch.code in 0xFF01..0xFF5E || ch == '　' -> append(Normalizer.normalize(ch.toString(), Normalizer.Form.NFKC))
            ch.isDigit() && ch !in '0'..'9' -> append('0' + Character.digit(ch, 10))
            ch == '\u00A0' || ch == '\u202F' || ch == '\u2009' || ch == '\u2007' -> append(' ')
            else -> append(ch)
        }
    }

    // ---- days ----

    /** Months as they're printed in the app's nine languages, by how they begin (accents aside). */
    private val months = listOf("jan|ene|gen|जन", "feb|fev|fév|fevr|फर|फ़र", "mar|mär|maer|mrz|mars|मार्च", "apr|abr|avr|अप्र", "may|mai|mag|मई", "jun|giu|juin|जून", "jul|lug|juil|जुल", "aug|ago|aou|aoû|अग", "sep|set|सित", "oct|okt|ott|out|अक्", "nov|नव", "dec|dez|dic|déc|दिस")
    private val monthRe = Regex("(?i)(?<!\\d)(\\d{1,2})(?:st|nd|rd|th|er|º|\\.)?[ -]*(?:de |of )?(${months.joinToString("|")})[\\p{L}\\p{M}]*\\.?,?[ -]*(?:de )?(\\d{4}|\\d{2}(?![\\d:.,]))")
    private val monthFirstRe = Regex("(?i)(?<![\\p{L}\\p{M}])(${months.joinToString("|")})[\\p{L}\\p{M}]*\\.? {0,2}(\\d{1,2})(?:st|nd|rd|th)?,? +(\\d{4})(?!\\d)")
    private val cjk = Regex("(\\d{4}) ?年 ?(\\d{1,2}) ?月 ?(\\d{1,2})")
    private val iso = Regex("(?<!\\d)(\\d{4}) ?[-/.] ?(\\d{1,2}) ?[-/.] ?(\\d{1,2})(?!\\d)")
    private val numbers = Regex("(?<![\\d.,/-])(\\d{1,2}) ?([-/.]) ?(\\d{1,2}) ?\\2 ?(\\d{4}|\\d{2})(?![\\d/-]|[.,]\\d)")
    private fun month(s: String) = months.indexOfFirst { m -> m.split('|').any { s.startsWith(it, true) } } + 1

    /** Every day printed with its year, in the order they stand. A day that could be read both ways and would still be to come one way is the other. */
    fun days(text: String, today: LocalDate = LocalDate.now(), dayFirst: Boolean = dayFirst(text)): List<LocalDate> {
        val t = PaperDates.mended(ascii(text)); val out = ArrayList<Pair<Int, LocalDate>>()
        fun put(at: Int, y: Int, m: Int, d: Int): LocalDate? = runCatching { LocalDate.of(if (y < 100) y + 2000 else y, m, d) }.getOrNull()?.also { if (it.year in 1990..2100 && out.none { o -> o.first == at }) out += at to it }
        for (m in cjk.findAll(t)) put(m.range.first, m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        for (m in iso.findAll(t)) put(m.range.first, m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        for (m in numbers.findAll(t)) {
            val a = m.groupValues[1].toInt(); val b = m.groupValues[3].toInt(); val y = m.groupValues[4].toInt().let { if (it < 100) it + 2000 else it }
            val first = if (a > 12) true else if (b > 12) false else {
                val one = runCatching { LocalDate.of(y, b, a) }.getOrNull(); val two = runCatching { LocalDate.of(y, a, b) }.getOrNull(); val late = today.plusDays(1)
                if (one != null && two != null && (one > late) != (two > late)) one <= late else dayFirst
            }
            if (first) put(m.range.first, y, b, a) else put(m.range.first, y, a, b)
        }
        for (m in monthRe.findAll(t)) put(m.range.first, m.groupValues[3].toInt(), month(m.groupValues[2]), m.groupValues[1].toInt())
        for (m in monthFirstRe.findAll(t)) put(m.range.first, m.groupValues[3].toInt(), month(m.groupValues[1]), m.groupValues[2].toInt())
        return out.sortedBy { it.first }.map { it.second }
    }
}
