package com.handytools.app.tools.thinking

import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.round

/**
 * Questions with one right answer, worked out on the phone (twin of iOS `ThinkExact.swift`): days between dates, what to put
 * aside, a loan's payment, renting against buying, sums. Worked out before anything else, since a guess can get a number wrong.
 * And real answers for the messages, preparations and time estimates people ask about most. The questions it reads are English,
 * so the answers are English too. Pure, so a JVM test holds it.
 */
object ThinkExact {
    private fun find(t: String, p: String): List<String>? =
        Regex(p, RegexOption.IGNORE_CASE).find(t)?.groups?.map { it?.value ?: "" }
    private fun has(t: String, p: String) = Regex(p, RegexOption.IGNORE_CASE).containsMatchIn(t)

    /** "$20,000", "20k", "1.5 million". */
    fun amount(s: String): Double? {
        val l = s.lowercase(); val v = l.filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: return null
        val tl = l.trim()
        return v * (if (l.contains("million") || tl.endsWith("m")) 1_000_000.0 else if (l.contains("k") || l.contains("thousand")) 1_000.0 else 1.0)
    }
    private const val CASH = """(?:[$€£₹]\s?)?\d[\d,]*(?:\.\d+)?\s?(?:k\b|thousand|million)?"""

    /** A number the way the phone writes it: "1,896.2" with [max] decimals at most and [min] at least. */
    fun fmt(v: Double, max: Int = 2, min: Int = 0): String {
        val d = maxOf(max, min); val k = 10.0.pow(d)
        return NumberFormat.getNumberInstance(Locale.getDefault()).apply { minimumFractionDigits = min; maximumFractionDigits = d }.format(round(v * k) / k)
    }
    fun money(v: Double, like: String): String {
        val sign = like.firstOrNull { it in "$€£₹" }?.toString() ?: ""
        return sign + fmt(v, 2, if (round(v) == v) 0 else 2)
    }
    private fun cents(v: Double) = round(v * 100) / 100

    fun answer(raw: String, nowMs: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): ThinkBrain.Answer? {
        val t = raw.trim()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        return days(t, today) ?: loan(t) ?: saving(t, today) ?: rentOrBuy(t) ?: sums(t)
    }

    private fun made(t: String, headline: String, how: List<String>, more: String = "", follow: List<String> = emptyList(), caution: String? = null) =
        ThinkBrain.Answer(kind = ThinkBrain.Kind.QUESTION, understood = "You asked: \u201C${t.take(160)}\u201D", headline = headline,
            sections = if (how.isEmpty()) emptyList() else listOf(ThinkBrain.Section("How it's worked out", how)), recommendation = more, followUps = follow, caution = caution)

    // Dates

    private val monthNames = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private const val MONTH = """(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.?"""

    private fun exact(y: Int, m: Int, d: Int): LocalDate? = runCatching { LocalDate.of(y, m, d) }.getOrNull()
    private fun next(m: Int, d: Int, today: LocalDate): LocalDate? = (0..8).asSequence().mapNotNull { exact(today.year + it, m, d) }.firstOrNull { !it.isBefore(today) }

    fun date(s: String, today: LocalDate, past: Boolean = false): LocalDate? {
        val l = s.lowercase()
        if (l.contains("today") || l.trim() == "now") return today
        if (l.contains("tomorrow")) return today.plusDays(1)
        if (l.contains("yesterday")) return today.minusDays(1)
        for ((n, m, d) in listOf(Triple("christmas eve", 12, 24), Triple("christmas", 12, 25), Triple("new year's eve", 12, 31), Triple("new years eve", 12, 31),
                Triple("new year", 1, 1), Triple("halloween", 10, 31), Triple("valentine", 2, 14))) if (l.contains(n)) return next(m, d, today)
        val m = find(l, MONTH + """\s+(\d{1,2})(?:st|nd|rd|th)?\b(?:,?\s*(\d{4}))?""")
            ?: find(l, """(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?""" + MONTH + """(?:,?\s*(\d{4}))?""")?.let { listOf(it[0], it[2], it[1], it[3]) }
        if (m != null) {
            val k = monthNames.indexOf(m[1]); val d = m[2].toIntOrNull()
            if (k >= 0 && d != null && d in 1..31) {
                return m[3].toIntOrNull()?.let { exact(it, k + 1, d) } ?: if (past) exact(today.year, k + 1, d) else next(k + 1, d, today)
            }
        }
        find(l, """\b(\d{4})-(\d{2})-(\d{2})\b""")?.let { g -> return exact(g[1].toInt(), g[2].toInt(), g[3].toInt()) }
        val week = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
        val k = week.indexOfFirst { l.contains(it) }
        if (k >= 0) return today.with(TemporalAdjusters.next(DayOfWeek.of(k + 1)))
        return null
    }
    fun long(d: LocalDate): String = d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.getDefault()))

    private fun said(n: Int, unit: String): String {
        val w = n / 7; val r = n % 7
        fun pl(x: Int, s: String) = "$x $s${if (x == 1) "" else "s"}"
        return if (unit.lowercase().startsWith("week")) (if (r == 0) pl(w, "week") else pl(w, "week") + " and " + pl(r, "day")) else pl(n, "day")
    }

    private fun days(t: String, today: LocalDate): ThinkBrain.Answer? {
        fun apart(a: LocalDate, b: LocalDate) = ChronoUnit.DAYS.between(a, b).toInt()
        find(t, """\bhow many (days?|weeks?) (?:are )?(?:there )?(?:between|from) (.+?) (?:and|to|until) (.+)""")?.let { m ->
            val a = date(m[2], today, past = true); var b = date(m[3], today, past = true)
            if (a != null && b != null) {
                if (b.isBefore(a) && !has(m[3], """\d{4}""")) b = b.plusYears(1)
                val n = abs(apart(a, b))
                return made(t, said(n, m[1]), listOf("From ${long(a)} to ${long(b)}.", "The first day isn't counted; the last one is."))
            }
        }
        find(t, """\bhow (?:many (days?|weeks?)|long) (?:is it |are left |left |do i have )?(?:until|till|til|to|before) (.+)""")?.let { m ->
            val d = date(m[2], today)
            if (d != null && !d.isBefore(today)) {
                val n = apart(today, d)
                return made(t, if (n == 0) "That's today" else said(n, m[1]), listOf("${long(d)} is the day.", "Counted from today, ${long(today)}."))
            }
        }
        find(t, """\b(\d{1,4}) (day|week|month|year)s? (from (?:today|now)|ago|after .+|before .+)""")?.let { m ->
            val n = m[1].toIntOrNull()
            if (n != null && has(t, """\b(what|which|when|date)\b""")) {
                val w = m[3].lowercase(); val back = w.startsWith("ago") || w.startsWith("before")
                val rest = m[3].replace(Regex("""^(after|before)\s+""", RegexOption.IGNORE_CASE), "")
                val from = if (has(m[3], "^(from|ago)")) today else date(rest, today, past = true)
                if (from != null) {
                    val by = (if (back) -n else n).toLong()
                    val d = when (m[2].lowercase()) { "day" -> from.plusDays(by); "week" -> from.plusWeeks(by); "month" -> from.plusMonths(by); else -> from.plusYears(by) }
                    return made(t, long(d), listOf("$n ${m[2].lowercase()}${if (n == 1) "" else "s"} ${if (back) "before" else "after"} ${long(from)}."))
                }
            }
        }
        return null
    }

    // Money

    private fun loan(t: String): ThinkBrain.Answer? {
        if (!has(t, """\b(loan|mortgage|borrow|financ\w+|payment)\b""")) return null
        val r = find(t, """(\d+(?:\.\d+)?)\s?(?:%|percent)""") ?: return null
        val rate = r[1].toDoubleOrNull()?.takeIf { it < 60 } ?: return null
        val y = find(t, """(\d+(?:\.\d+)?)[ -]?(year|yr|month|mo)s?\b""") ?: return null
        val n = y[1].toDoubleOrNull() ?: return null
        val c = find(t.replace(r[0], " ").replace(y[0], " "), CASH) ?: return null
        val p = amount(c[0])?.takeIf { it >= 100 } ?: return null
        val months = round(if (y[2].lowercase().startsWith("y")) n * 12 else n)
        if (months < 1 || months > 600) return null
        val i = rate / 1200; val pay = if (i == 0.0) p / months else p * i / (1 - (1 + i).pow(-months)); val paid = pay * months
        return made(t, "${money(cents(pay), c[0])} a month",
            listOf("${money(p, c[0])} at ${fmt(rate)} % a year, paid back over ${months.toInt()} months.",
                "You pay ${money(cents(paid), c[0])} in all; ${money(cents(paid - p), c[0])} of that is interest."),
            more = "Ask for the total with every fee in it (the APR), and compare that number between lenders.",
            follow = listOf("What if I pay it back faster?"), caution = "The sum, not financial advice. Fees and insurance aren't in it.")
    }

    private fun saving(t: String, today: LocalDate): ThinkBrain.Answer? {
        if (!has(t, """\b(save|saving|put aside|set aside)\b""") || has(t, """\b(save|saving)s? (time|space|battery|a file)\b""")) return null
        val c = find(t, CASH + """(?![\w%]*\s*(?:months?|weeks?|years?))""") ?: return null
        val goal = amount(c[0])?.takeIf { it >= 10 } ?: return null
        var months: Double? = null; var whenSaid = ""
        val rest = t.replace(c[0], " ")
        val m = find(rest, """(\d{1,3}) (month|week|year)s?""")
        if (m != null) {
            val n = m[1].toDouble(); val u = m[2].lowercase()
            months = if (u == "week") n / 4.345 else if (u == "year") n * 12 else n; whenSaid = "over " + m[0].lowercase()
        } else find(rest, """\b(?:by|before|until) (.+)""")?.let { b ->
            val d = date(b[1], today) ?: date(b[1] + " 1", today)
            if (d != null && d.isAfter(today)) { months = ChronoUnit.DAYS.between(today, d) / 30.44; whenSaid = "until ${long(d)}" }
        }
        val mo = months?.takeIf { it > 0.2 } ?: return null
        val perWeek = goal / (mo * 4.345)
        return made(t, if (mo >= 1.5) "${money(ceil(goal / mo), c[0])} a month" else "${money(ceil(perWeek), c[0])} a week",
            listOf("${money(goal, c[0])} $whenSaid.", "That's ${money(ceil(perWeek), c[0])} a week, or ${money(ceil(perWeek / 7 * 100) / 100, c[0])} a day.", "Rounded up, without any interest."),
            more = "Move it to a separate account on payday, before anything else is spent.", follow = listOf("Where can I cut to find that much?"))
    }

    private fun rentOrBuy(t: String): ThinkBrain.Answer? {
        val m = find(t, """(rent|lease|subscri\w+|pay)\w*[^.?]{0,40}?(""" + CASH + """)\s*(?:a|per|/|each|every)\s*(month|week|year|mo\b)""") ?: return null
        val b = find(t, """\b(buy|own|purchase)\w*[^.?]{0,40}?(""" + CASH + """)(?!\s*(?:a|per|/|each|every)\s*(?:month|week|year))""") ?: return null
        val r = amount(m[2]) ?: return null; val price = amount(b[2]) ?: return null
        if (r <= 0 || price <= r) return null
        val unit = m[3].lowercase()
        val monthly = if (unit == "week") r * 4.345 else if (unit == "year") r / 12 else r; val even = price / monthly
        val how = if (even < 24) "${ceil(even).toInt()} months" else "${fmt(even / 12, 1)} years"
        val lines = arrayListOf("${money(price, b[2])} divided by ${money(cents(monthly), m[2])} a month.")
        find(t.replace(m[0], " ").replace(b[0], " "), """(\d{1,2}) (year|month)s?""")?.let { y ->
            val n = y[1].toDouble(); val mo = if (y[2].lowercase() == "year") n * 12 else n
            lines += "Over ${y[0].lowercase()}: ${money(round(monthly * mo), m[2])} paid monthly, ${money(price, b[2])} bought."
        }
        lines += "Not counted: repairs, insurance, and what you'd get when you sell it."
        return ThinkBrain.Answer(kind = ThinkBrain.Kind.DECISION, understood = "You're weighing paying monthly against buying.", headline = "Buying pays off after $how",
            sections = listOf(ThinkBrain.Section("How it's worked out", lines)),
            recommendation = "If you'll surely use it longer than $how, buying costs less. If you're not sure, paying monthly keeps you free to stop.",
            caution = "General guidance, not financial advice.")
    }

    /** "15% of 80", "30% off 59.99", "12*7+3": worked out exactly. */
    private fun sums(t: String): ThinkBrain.Answer? {
        val q = t.lowercase().trim().replace("?", "").replace(",", "")
        if (q.length < 3 || q.length > 80) return null
        find(q, """(\d+(?:\.\d+)?)\s*(?:%|percent)\s+off\s+\$?(\d+(?:\.\d+)?)""")?.let { m ->
            val p = m[1].toDouble(); val v = m[2].toDouble()
            return made(t, fmt(v * (1 - p / 100), 2, 2), listOf("${fmt(p)}% off ${fmt(v, 2, 2)}: you save ${fmt(v * p / 100, 2, 2)}"))
        }
        find(q, """(\d+(?:\.\d+)?)\s*(?:%|percent)\s+of\s+\$?(\d+(?:\.\d+)?)""")?.let { m ->
            val p = m[1].toDouble(); val v = m[2].toDouble()
            return made(t, fmt(v * p / 100), listOf("${fmt(p)}% of ${fmt(v)}"))
        }
        if (Regex("""^\d{1,2}/\d{1,2}(/\d{2,4})?$""").matches(q)) return null
        var e = q
        for (w in listOf("what is ", "whats ", "what's ", "calculate ", "=")) e = e.replace(w, "")
        e = e.replace("x", "*").replace("×", "*").replace("÷", "/").replace(" ", "")
        if (e.none { it in "+-*/" } || !e.all { it in "0123456789.+-*/()" } || e.firstOrNull() == '*' || e.firstOrNull() == '/') return null
        val p = Calc(e); val v = p.expr() ?: return null
        if (p.i != e.length || !v.isFinite()) return null
        return made(t, fmt(v, 6), emptyList())
    }
    private class Calc(val s: String) {
        var i = 0
        fun expr(): Double? { var v = term() ?: return null; while (i < s.length && (s[i] == '+' || s[i] == '-')) { val op = s[i++]; val r = term() ?: return null; v = if (op == '+') v + r else v - r }; return v }
        fun term(): Double? { var v = factor() ?: return null; while (i < s.length && (s[i] == '*' || s[i] == '/')) { val op = s[i++]; val r = factor() ?: return null; v = if (op == '*') v * r else v / r }; return v }
        fun factor(): Double? {
            if (i < s.length && s[i] == '-') { i++; return factor()?.let { -it } }
            if (i < s.length && s[i] == '(') { i++; val v = expr() ?: return null; if (i >= s.length || s[i] != ')') return null; i++; return v }
            val from = i; while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            return s.substring(from, i).toDoubleOrNull()
        }
    }

    // Answered on every phone

    fun ready(raw: String, kind: ThinkBrain.Kind): ThinkBrain.Answer? = when (kind) {
        ThinkBrain.Kind.MESSAGE -> message(raw); ThinkBrain.Kind.PREP -> prep(raw); ThinkBrain.Kind.ESTIMATE -> estimate(raw); else -> null
    }

    private class Note(val whenSaid: String, val name: String, val short: String, val warm: String, val firm: String)
    private val notes = listOf(
        Note("""\b(sick|ill|unwell|not feeling well|day off|call(ing)? in)\b""", "Not coming in today", "Hi [name], I'm unwell and won't be in today. I'll let you know about tomorrow by [time].", "Hi [name], I'm sorry for the short notice. I'm not well and need to rest today. [Colleague] can help with anything urgent. I'll write this evening about tomorrow.", "Hello [name], I am ill and unable to work today, [date]. I will confirm tomorrow's attendance by [time]."),
        Note("""\b(resign|quit|notice|leaving my job)\b""", "Handing in your notice", "Dear [name], I'm resigning from my position as [job]. My last day will be [date].", "Dear [name], I've decided to move on, and my last day will be [date]. Thank you for everything I've learned here. I'll gladly help hand over my work.", "Dear [name], please accept this as formal notice of my resignation as [job], effective [date], as required by my contract."),
        Note("""\b(apolog|sorry|forgive)\w*""", "Saying sorry", "I'm sorry I [what you did]. That wasn't fair to you, and I'll [what you'll change].", "I've been thinking about [what happened]. I'm sorry I [what you did]. I can see it hurt you. You matter to me, and I want to put it right. Can we talk?", "I apologise for [what happened]. It was my mistake. I have [what you've done to fix it], and it won't happen again."),
        Note("""\b(refund|money back|complain\w*|broken|faulty|never arrived|wrong item)\b""", "Asking for your money back", "Hello, my order [number] arrived [what's wrong]. Please refund [amount] to the card I paid with.", "Hello, I was looking forward to this, but order [number] arrived [what's wrong]. Photos are attached. Could you refund [amount], please? Thank you for your help.", "Order [number], [date]: the item is [what's wrong]. I am asking for a full refund of [amount] within 14 days. Please confirm in writing."),
        Note("""\b(landlord|repair|heating|leak|deposit)\b""", "Writing to your landlord", "Hi [name], the [what] at [address] has been broken since [date]. When can someone come and fix it?", "Hi [name], I hope you're well. The [what] stopped working on [date], and it's hard without it. I'm home [days]. Could you send someone this week? Photos attached.", "Dear [name], I reported that the [what] at [address] is broken on [date]. Please have it repaired by [date] and confirm the appointment in writing."),
        Note("""\b(say no|decline|turn down|can'?t (come|make it)|cancel\w*|not coming)\b""", "Saying no", "Thanks for asking! I can't make it this time.", "Thank you so much for thinking of me. I can't this time, but I'd love to see you soon. How about [day]?", "Thank you for the invitation. I won't be able to take this on."),
        Note("""\b(raise|pay rise|more money|promotion|salary)\b""", "Asking for more pay", "Hi [name], could we meet this week to talk about my pay?", "Hi [name], I've enjoyed taking on [new work] this year. Could we find 20 minutes to talk about my role and pay?", "Hi [name], since [date] I have [result, with a number]. I'd like to discuss raising my salary to [amount]. When could we meet?"),
        Note("""\b(owe|owes|pay me back|lent|borrowed|invoice|overdue|unpaid)\b""", "Asking for money you're owed", "Hi [name], could you send me the [amount] from [when] this week?", "Hi [name], hope all's well! A small reminder about the [amount] from [when]. Whenever suits you this week is fine.", "Hello [name], [amount] has been due since [date]. Please pay it by [date]. If something is in the way, tell me today."),
        Note("""\b(thank|thanks|grateful)\b""", "Saying thank you", "Thank you for [what]. It really helped.", "I keep thinking about [what you did]. It meant a lot to me, because [why]. Thank you.", "Thank you for your help with [what]. I appreciate your time."),
        Note("""\b(condolence|passed away|died|loss|funeral)\b""", "When someone has died", "I'm so sorry about [name]. I'm thinking of you.", "I'm so sorry about [name]. I'll always remember [something about them]. You don't need to answer. I'll bring dinner on [day], if that's all right.", "Please accept my deepest sympathy on the death of [name]."),
    )
    private fun message(t: String): ThinkBrain.Answer? {
        if (!has(t, """^\s*(please\s+)?(help me\s+)?(write|draft|reply|respond|word|text|email|tell)\b""")) return null
        val n = notes.firstOrNull { has(t, it.whenSaid) } ?: return null
        return ThinkBrain.Answer(kind = ThinkBrain.Kind.MESSAGE, understood = "You want to write: ${n.name.lowercase()}.", headline = n.name,
            sections = listOf(ThinkBrain.Section("Before you send it", listOf("Fill in the words in [brackets].", "One thing in one message. The rest can wait."))), rewrite = n.warm,
            recommendation = "Pick the one that sounds like you, fill in the brackets and send it.",
            variants = listOf(ThinkBrain.Variant("Short", n.short), ThinkBrain.Variant("Warm", n.warm), ThinkBrain.Variant("Firm", n.firm)))
    }

    private class Prep(val whenSaid: String, val name: String, val bring: List<String>, val before: List<String>, val tip: String)
    private val preps = listOf(
        Prep("""\binterview\b""", "a job interview", listOf("Two printed copies of your CV", "The job advert, with the three things they stress marked", "Three questions of your own", "The address or link, and a phone number in case"), listOf("Find out who you'll meet and what the company sells", "Practise out loud: why this job, a hard thing you solved, a mistake and what you learned", "Lay out your clothes and test the camera or the route"), "Prepare three short true stories with a result. They answer most questions."),
        Prep("""\b(doctor|appointment|check-?up|specialist|hospital visit)\b""", "a doctor's visit", listOf("Your medicines, or photos of the boxes with the doses", "Your insurance card and ID", "When it started, how often, what makes it better or worse", "Your three questions, the most important first"), listOf("Write down how you've been each day until then", "Ask if you should come without eating", "Ask someone to come along if it's a hard one"), "Say your main worry in the first minute. Repeat back what you heard at the end."),
        Prep("""\b(surgery|operation|procedure)\b""", "an operation", listOf("ID, insurance card, the hospital's letter", "The list of your medicines and allergies", "Loose clothes, slippers, a long charging cable", "Someone's number who can be called"), listOf("Ask exactly when to stop eating and drinking, and which medicines to take or leave", "Arrange who drives you home and who stays the first night", "Make the bed, cook ahead, put what you need within reach"), "Follow the hospital's own instructions first; call them about anything unclear."),
        Prep("""\b(exam|test|finals)\b""", "an exam", listOf("ID and your exam letter", "Two pens, and a calculator if it's allowed", "Water and a watch"), listOf("Do one old paper against the clock", "Write each topic on one page, from memory, then check it", "Sleep. A tired hour late at night costs more than it gives"), "Do the questions you can first, then go back."),
        Prep("""\b(trip|travel|flight|flying|vacation|holiday|packing)\b""", "a trip", listOf("Passport or ID, tickets, a card and some cash", "Medicines in the hand luggage, with the prescription", "Chargers and an adapter", "One warm layer, even in summer"), listOf("Check in online and save the ticket on your phone", "Check the passport's end date: many countries want six months", "Tell the bank, and turn off the water at home"), "Pack, then take out a third."),
        Prep("""\b(first day|new job|new school)\b""", "a first day", listOf("The letter or email that says where and when", "ID and your bank details", "A notebook for names", "Lunch, in case there's nowhere to buy it"), listOf("Do the journey once at the same time of day", "Lay out your clothes", "Find the name of the person to ask for"), "Write down three names on the first day. Ask questions early, while it's expected."),
        Prep("""\b(moving|move house|moving day)\b""", "moving house", listOf("Keys, papers, medicines and chargers in a bag that stays with you", "Tape, a marker, bin bags, toilet paper", "Bedding in the last box in, first box out"), listOf("Change your address: bank, work, post, insurance", "Read the meters in both homes and photograph them", "Write the room on two sides of each box"), "Make the beds first. Everything else can wait until tomorrow."),
        Prep("""\b(baby|birth|due date)\b""", "the baby", listOf("ID, insurance card, your notes", "Loose clothes, a long charging cable, snacks", "For the baby: two sets of clothes, a hat, a blanket, nappies", "The car seat, fitted before the day"), listOf("Save the hospital's number, and ask when to call", "Decide who looks after children and pets", "Pack the bag by week 36"), "Ask your midwife or doctor which signs mean: come now."),
    )
    private fun prep(t: String): ThinkBrain.Answer? {
        val p = preps.firstOrNull { has(t, it.whenSaid) } ?: return null
        return ThinkBrain.Answer(kind = ThinkBrain.Kind.PREP, understood = "You're getting ready for ${p.name}.", headline = "Ready for ${p.name}",
            sections = listOf(ThinkBrain.Section("Take with you", p.bring)), steps = p.before.map { ThinkBrain.Step(it, null) }, recommendation = p.tip, followUps = listOf("What do people forget?"))
    }

    private val times = listOf(
        listOf("""\bpaint\w* (a |the |my )?(room|bedroom|living room|wall)""", "A day, over two", "Two coats: about 1 hour of taping, 2 to 3 hours for each coat, 4 hours of drying in between.", "Do the ceiling first and open the window."),
        listOf("""\bassembl\w*|\bikea|\bflat ?pack|\bput together\b""", "1 to 3 hours", "A bedside table takes about 45 minutes, a chest of drawers 2 hours, a wardrobe an afternoon for two people.", "Lay out and count every piece first."),
        listOf("""\bclean\w* (the |my |a )?(house|flat|apartment|home)""", "2 to 4 hours", "About 30 to 45 minutes for each room, and an hour for the kitchen.", "Top to bottom, floors last."),
        listOf("""\b(mow|cut)\w* (the |my )?(lawn|grass)""", "30 to 60 minutes", "For a garden of 200 to 400 square metres with an ordinary mower.", "Not when it's wet."),
        listOf("""\bpack\w* (up )?(the |my |a )?(house|flat|apartment|home)|\bmov(e|ing) (house|home)""", "3 to 5 days of packing", "Roughly a day for each room, and the kitchen takes longest.", "Start with what you won't need this month."),
        listOf("""\blearn\w* (to )?(drive|driving)""", "2 to 4 months", "Most people need 30 to 50 hours behind the wheel, at two or three hours a week.", "Little and often beats long lessons."),
        listOf("""\b(lose|losing) (\d+ )?(kg|kilos?|pounds?|lbs?|weight)""", "It depends, and slowly is what lasts", "Health services commonly name about 0.5 to 1 kg (1 to 2 pounds) a week as a steady pace.", "Ask your doctor what's right for you before you start."),
        listOf("""\b(write|writing) (a |my |an )?(essay|paper|report)""", "About 4 hours for 1,000 words", "1 hour to read and plan, 2 hours to write, 1 hour to correct after a break.", "Write badly first. Correct tomorrow."),
        listOf("""\b(do|doing|file|filing) (my |the )?tax(es)?""", "2 to 4 hours", "Mostly finding the papers. With them all in one folder, a simple return takes about an hour.", "Gather first, fill in later."),
    )
    private fun estimate(t: String): ThinkBrain.Answer? {
        val e = times.firstOrNull { has(t, it[0]) } ?: return null
        return ThinkBrain.Answer(kind = ThinkBrain.Kind.ESTIMATE, understood = "You asked: \u201C${t.take(160)}\u201D", headline = e[1],
            sections = listOf(ThinkBrain.Section("Why", listOf(e[2], "A usual range, not a promise. Add half again if it's your first time."))), recommendation = e[3])
    }
}
