package com.handytools.app.tools

import com.handytools.app.tools.receipts.PaperDates
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * A day told by counting from another one: "14 days from Nov 28", "a week before Christmas Day on December 25", "within 3 days of the 5th" (24 Dec: that
 * drill went into the calendar on the day it was borrowed). Every place that reads a day from words asks here first. When it can't be told which day is
 * meant, [Found.day] is null and [Found.maybe] has those it could be: it's shown and asked, never guessed. Pure, tested.
 */
object CountedDays {
    /** [range]: the words it was said in. [told]: a day to count from was named, whether or not it could be read. */
    class Found(val range: IntRange, val day: LocalDate?, val maybe: List<LocalDate> = emptyList())

    private val few = linkedMapOf("an?" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12,
        "thirteen" to 13, "fourteen" to 14, "fifteen" to 15, "twenty" to 20, "twenty[- ]one" to 21, "twenty[- ]eight" to 28, "thirty" to 30, "forty[- ]five" to 45, "sixty" to 60, "ninety" to 90, "(?:a )?couple(?: of)?" to 2)
    private val N = "(\\d{1,3}|" + few.keys.sortedByDescending { it.length }.joinToString("|") + "|(?:a )?few|several|some)"
    private const val UNIT = "((?:working|business|week) ?days?|days?|nights?|weeks?|wks?|fortnights?|months?|years?)"
    /** "The day before …" counts one without saying so. */
    private val count = Regex("(?i)(?<![\\w.])(?:(?:no later than|not later than|at least|exactly|within|in|by) )?(?:$N[ -]?$UNIT|the (day|week|month|night))['’]? (from|after|following|before|prior to|ahead of|of)\\b(?:\\s|$)")
    private val within = Regex("(?i)(?<![\\w.])(?:within(?: the next)? $N[ -]?$UNIT|$N[ -]?$UNIT (?:later|afterwards?|earlier|beforehand)|(?:the )?(?:day|week|month) (?:after|before)(?= ?(?:[,.;!?]|$)))\\b")
    private val names = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
    private const val WEEKDAY = "(?:next |this |coming )?(mon|tues?|wed(?:nes)?|thu(?:rs)?|fri|sat(?:ur)?|sun)(?:day)?\\b"
    private val fixed = listOf(Regex("(?i)^christmas eve\\b") to (12 to 24), Regex("(?i)^(?:christmas|xmas)(?: day)?\\b") to (12 to 25), Regex("(?i)^(?:new year'?s eve)\\b") to (12 to 31), Regex("(?i)^(?:new year(?:'?s)?(?: day)?)\\b") to (1 to 1), Regex("(?i)^halloween\\b") to (10 to 31), Regex("(?i)^valentine'?s(?: day)?\\b") to (2 to 14))

    private fun number(s: String): Int? = s.toIntOrNull() ?: few.entries.firstOrNull { Regex("(?i)" + it.key).matches(s) }?.value
    /** [n] units on from [d]; the 31st and a month on is that month's last day. */
    private fun on(d: LocalDate, n: Int, unit: String): LocalDate { val u = unit.lowercase(); return when { "working" in u || "business" in u || u.startsWith("weekd") || u.startsWith("week d") -> { var x = d; var left = kotlin.math.abs(n); val by = if (n < 0) -1L else 1L; while (left > 0) { x = x.plusDays(by); if (x.dayOfWeek != DayOfWeek.SATURDAY && x.dayOfWeek != DayOfWeek.SUNDAY) left-- }; x }
        u.startsWith("fortnight") -> d.plusWeeks(2L * n); u.startsWith("w") -> d.plusWeeks(n.toLong()); u.startsWith("month") -> d.plusMonths(n.toLong()); u.startsWith("y") -> d.plusYears(n.toLong()); else -> d.plusDays(n.toLong()) } }

    /** A day named at the very start of [s], and how long its words are. */
    private fun anchor(s: String, today: LocalDate): Pair<LocalDate, Int>? {
        val lead = Regex("(?i)^(?:on |the |of )*").find(s)?.value?.length ?: 0; val t = s.substring(lead)
        fun hit(m: MatchResult?, d: (MatchResult) -> LocalDate?) = m?.let { x -> d(x)?.let { it to lead + x.range.last + 1 } }
        hit(Regex("(?i)^(?:today|now|tonight)\\b").find(t)) { today }?.let { return it }
        hit(Regex("(?i)^tomorrow\\b").find(t)) { today.plusDays(1) }?.let { return it }; hit(Regex("(?i)^yesterday\\b").find(t)) { today.minusDays(1) }?.let { return it }
        for ((r, md) in fixed) hit(r.find(t)) { near(today, md.first, md.second) }?.let { return it }
        // "Friday, December 5": the date says it better than the day of the week.
        val skip = Regex("(?i)^$WEEKDAY,? +(?=\\d|[a-z]{3,9}\\.? \\d|the \\d)").find(t)?.value?.length ?: 0
        PaperDates.all(t.substring(skip), today).firstOrNull { it.range.first == 0 }?.let { return it.day to lead + skip + it.range.last + 1 }
        hit(Regex("^(\\d{1,2})/(\\d{1,2})(?![/\\d])").find(t)) { m -> val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt(); if (a > 12 || com.handytools.app.tools.receipts.PaperPlace.dayFirstHere() && b <= 12) near(today, b, a) else near(today, a, b) }?.let { return it }
        hit(Regex("(?i)^$WEEKDAY").find(t)) { m -> val d = names.indexOfFirst { it.startsWith(m.groupValues[1].lowercase().take(3)) }; if (d < 0) null else today.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(d + 1))) }?.let { return it }
        hit(Regex("(?i)^(\\d{1,2})(?:st|nd|rd|th)?\\b(?! ?(?:%|/|:|[ap]m|people|days?|weeks?|months?|hours?|min))").find(t)) { m -> if (!Regex("(?i)(?:the |on )").containsMatchIn(s.take(lead)) && !Regex("(?i)\\d(?:st|nd|rd|th)").containsMatchIn(m.value)) null else ofMonth(today, m.groupValues[1].toInt()) }?.let { return it }
        return null
    }
    private fun near(today: LocalDate, m: Int, d: Int): LocalDate? = runCatching { LocalDate.of(today.year, m, d).let { if (it < today.minusDays(60)) it.plusYears(1) else if (it > today.plusDays(305)) it.minusYears(1) else it } }.getOrNull()
    private fun ofMonth(today: LocalDate, d: Int): LocalDate? { if (d !in 1..31) return null; var m = today.withDayOfMonth(1); repeat(12) { runCatching { m.withDayOfMonth(d) }.getOrNull()?.let { x -> if (!x.isBefore(today)) return x }; m = m.plusMonths(1) }; return null }

    /** The first day told by counting in [text]; null when nothing is counted. */
    fun find(text: String, today: LocalDate = LocalDate.now()): Found? {
        for (m in count.findAll(text)) {
            val g = m.groupValues; val how = g[4].lowercase(); val unit = g[2].ifEmpty { g[3] }; val n = if (g[1].isEmpty()) 1 else number(g[1])
            val rest = text.substring(m.range.last + 1); val stop = rest.indexOfAny(charArrayOf('\n', ';', '!', '?')).let { if (it < 0) rest.length else it }; val part = rest.substring(0, stop)
            // "Within 14 days of", but "2 weeks of holiday" counts nothing.
            if (how == "of" && !Regex("(?i)within").containsMatchIn(m.value)) continue
            // "The day after tomorrow" and "the week of": read elsewhere.
            if (g[1].isEmpty() && Regex("(?i)^tomorrow\\b").containsMatchIn(part)) continue
            val back = how in setOf("before", "prior to", "ahead of")
            var a = anchor(part, today); var used = a?.second ?: 0
            // "3 days before the party on December 5": the day belongs to what is named.
            if (a == null) Regex("(?i)^(?:(?:the|my|our|his|her|their|your|a|an) )?(?:[\\p{L}'’-]+ ){1,4}?(?:is |are |was |starts |ends )?(?:on |by |, |\\()").find(part)?.let { w -> anchor(part.substring(w.value.length), today)?.let { a = it; used = w.value.length + it.second } }
            val range = m.range.first until (m.range.last + 1 + used)
            val from = a?.first ?: return if (Regex("(?i)^(?:dinner|lunch|breakfast|work|school|bed|bedtime|eating|(?:my |your |each |every )?meals?)\\b").containsMatchIn(part)) null else Found(m.range, null)      // "one a day before breakfast" counts nothing
            if (n == null) return Found(range, null, listOf(2, 3).map { on(from, if (back) -it else it, unit) })     // "a few days after": how many is anybody's guess
            val day = on(from, if (back) -n else n, unit)
            // Holidays aren't known here, so working days are only a proposal.
            return if (Regex("(?i)working|business").containsMatchIn(unit)) Found(range, null, listOf(day)) else Found(range, day)
        }
        // "Borrowed Nov 28, return within 14 days": most likely from that day, but nobody said so.
        for (m in within.findAll(text)) {
            val line = text.lastIndexOf('\n', m.range.first).let { it + 1 } until text.indexOf('\n', m.range.last).let { if (it < 0) text.length else it }
            val d = PaperDates.all(text.substring(line.first, line.last + 1), today).singleOrNull()?.day
            val n = number(m.groupValues[1].ifEmpty { m.groupValues[3] }.ifEmpty { "a" }) ?: continue; val unit = m.groupValues[2].ifEmpty { m.groupValues[4] }.ifEmpty { Regex("(?i)week|month").find(m.value)?.value ?: "day" }
            val back = Regex("(?i)earlier|beforehand|before").containsMatchIn(m.value)
            return Found(m.range, null, (listOfNotNull(d) + today).distinct().map { on(it, if (back) -n else n, unit) }.filter { !it.isBefore(today) })
        }
        return abroad(text)
    }

    // The other eight languages: a count beside a date isn't worked out there, so it's asked about, and the date it counts from is never taken for the day.
    private val month by lazy { ("enero febrero marzo abril mayo junio julio agosto septiembre setiembre octubre noviembre diciembre janvier février fevrier mars avril mai juin juillet août aout septembre octobre novembre décembre decembre " +
        "januar jänner februar märz april juni juli august september oktober november dezember gennaio febbraio aprile maggio giugno luglio settembre ottobre dicembre janeiro fevereiro março maio junho julho setembro outubro novembro dezembro " +
        "जनवरी फ़रवरी फरवरी मार्च अप्रैल मई जून जुलाई अगस्त सितंबर सितम्बर अक्टूबर अक्तूबर नवंबर नवम्बर दिसंबर दिसम्बर").split(" ").joinToString("|") }
    private val dated by lazy { Regex("(?iu)(?<!\\d)\\d{1,2}(?:\\.|er|º|°)? ?(?:de |di |d')?(?:$month)(?![\\p{L}\\p{M}])|\\d{1,2} ?月 ?\\d{1,2} ?[日号號]|(?<![\\d.,/])\\d{1,2}[./]\\d{1,2}[./](?:\\d{2,4})?(?!\\d)") }
    private val amount by lazy { Regex("(?iu)(?<![\\p{L}\\d.,/])(?:\\d{1,3}|una?|une|einen?|eine[rm]?|um|uma|dos|tres|deux|trois|zwei|drei|due|tre|dois|duas|três|एक|दो|तीन) ?(?:d[ií]as?|jours?|tage?n?|giorn[oi]|semanas?|semaines?|wochen?|settiman[ae]|mes(?:es)?|mois|monate?n?|mes[ei]|m[eê]s|दिनों|दिन|हफ़्तों|हफ़्ते|हफ्ते|सप्ताह|महीनों|महीने|महीना)(?![\\p{L}\\p{M}])|(?:\\d{1,3}|[一二两兩三四五六七八九十]{1,3}) ?(?:日間|日(?=前|後|后|以内|以內|内|內|目)|天|個月|个月|か月|ヶ月|カ月|週間|周|星期)") }
    private val apart by lazy { Regex("(?iu)(?<![\\p{L}\\p{M}])(?:antes|después|despues|a partir|desde|dentro|tras|avant|après|apres|suivant|à compter|dans les|sous|vor|nach|ab|innerhalb|binnen|prima|dopo|entro|dal|dall'|a partire|depois|após|apos|पहले|बाद|भीतर|अंदर)(?![\\p{L}\\p{M}])|前|後|后|以内|以內|内|內|から|起") }
    private fun abroad(text: String): Found? {
        var at = 0
        for (l in text.split('\n')) {
            val d = dated.find(l); val a = if (d == null) null else amount.findAll(l).firstOrNull { it.range.last < d.range.first || it.range.first > d.range.last }
            if (d != null && a != null) { val rest = l.replaceRange(d.range, " ".repeat(d.value.length)); if (apart.containsMatchIn(rest)) return Found(at + minOf(d.range.first, a.range.first)..at + maxOf(d.range.last, a.range.last), null) }
            at += l.length + 1
        }
        return null
    }
}
