package com.handytools.app.tools.builder

import java.time.ZonedDateTime

/**
 * "Remind me to call Mum at 6", "remind me every Monday to put the bins out", "remind me in 20 minutes to check the
 * oven", "tomorrow at 9 remind me to pay rent" — a remind-me sentence becomes a set reminder in one tap. The iPhone's
 * ReminderWords, rule for rule, so both phones read every sentence the same way. Pure: the sentence and the time now
 * go in, the reminder comes out (null when it isn't a reminder), so every way of saying it is unit-tested.
 *
 * 10 Dec: also dates ("on the 15th", "December 20"), "in 3 days", "next week", "the weekend", "half past 3",
 * "quarter to 7", "5 o'clock", "18:30", "before bed", "after work", "first thing", "end of the day".
 * Scored with tools/remindcheck/sim.py; keep the three copies in step.
 */
object ReminderWords {
    /** What was said: the words to show, and when — once at [onceAt], or every [days] (1 = Sunday … 7 = Saturday; empty = every day) at [hour]:[minute]. */
    data class Said(val text: String, val once: Boolean, val onceAt: ZonedDateTime?, val days: List<Int>, val hour: Int, val minute: Int, /** It isn't clear which day is meant: it's asked, with the days it could be. */ val unsure: Boolean = false, val maybe: List<ZonedDateTime> = emptyList())

    fun isReminder(text: String): Boolean {
        val s = " " + text.lowercase().replace("’", "'") + " "
        return listOf(" remind me", " reminder to", " reminder for", " reminder about", " set a reminder", " set reminder",
            " don't let me forget", " dont let me forget", " remind us", " ping me", " nudge me", " i need a reminder").any { s.contains(it) }
    }

    private const val WHEN = """\b(?:at|by|around) (?:\d{1,2}(?:[:.]\d{2})?|noon|midday|midnight|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)\b(?! (?:%|percent|seconds?|secs?|minutes?|mb|kb|times|people|px))|\b\d{1,2}(?:[:.]\d{2})? ?(?:am|pm)\b|\b(?:tomorrow|tonight|this (?:morning|afternoon|evening|weekend)|next week|first thing)\b|\b(?:on|next|this|every|each) (?:mon|tues|wednes|thurs|fri|satur|sun)days?\b|\bevery (?:day|morning|evening|night|week)\b|\bin (?:an?|\d+|half an) (?:minutes?|mins?|hours?|hrs?|days?|weeks?)\b"""
    private const val TODO = """^(?:please |i (?:need|have|want|must|should|ought) (?:to )?|i've got to |i gotta |must |gotta |to )*(?:call|phone|ring|buy|pick up|collect|drop off|water|feed|walk|pay|meet|visit|take|bring|renew|cancel|book|clean|wash|do|go|leave|get|put|turn|check|order|return|start|wake|tidy|cook|charge|change|move|empty|text|tell|ask|say|give|send|finish|prepare|pack|iron|mow|defrost|study|practi[sc]e|see|talk|speak)\b"""
    private const val FILES = """\b(?:pdfs?|photos?|pictures?|images?|videos?|clips?|recordings?|audio|screenshots?|receipts?|files?|scans?|captions?|gifs?|stickers?|voice notes?|spreadsheets?|albums?|passwords?|watermarks?|links?|websites?)\b"""
    /** Something to do at a time, said without "remind me" ("call mum at 6"). A file in it makes it a job for a tool instead. */
    fun offered(text: String, now: ZonedDateTime = ZonedDateTime.now()): Said? {
        val s = text.trim().replace("’", "'"); val low = s.lowercase()
        if (isReminder(s) || !Regex(TODO).containsMatchIn(low) || !Regex(WHEN).containsMatchIn(low) || Regex(FILES).containsMatchIn(low)) return null
        return parse("remind me to " + s.replace(Regex("^(?:please |i (?:need|have|want|must|should|ought) (?:to )?|i've got to |i gotta |must |gotta |to )+", RegexOption.IGNORE_CASE), ""), now)
    }
    /** A reminder, asked for outright or only said as a thing to do. */
    fun asked(text: String): Said? = parse(text) ?: offered(text)
    /** In a box that only makes reminders, "remind me" needn't be said. */
    fun inItsOwnBox(text: String): Said? = parse(text) ?: if (Regex(WHEN).containsMatchIn(text.lowercase())) parse("remind me to " + text.trim()) else null

    private val dayNames = listOf("sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday")
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private const val WD = "(sun|mon|tues?|wed(nes)?|thu(rs)?|fri|sat(ur)?)"
    private val numberWords = listOf("forty five" to 45, "forty-five" to 45, "fifteen" to 15, "twenty" to 20, "thirty" to 30,
        "forty" to 40, "eleven" to 11, "twelve" to 12, "three" to 3, "seven" to 7, "eight" to 8, "four" to 4, "five" to 5,
        "nine" to 9, "one" to 1, "two" to 2, "six" to 6, "ten" to 10)
    private fun dayNumber(w: String): Int? { dayNames.forEachIndexed { i, n -> if (w.startsWith(n.take(3))) return i + 1 }; return null }
    private fun first(pattern: String, s: String): String? = Regex(pattern).find(s)?.value
    private fun words(m: String): List<String> = m.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
    private fun numbers(m: String): List<Int> = Regex("\\d+").findAll(m).mapNotNull { it.value.toIntOrNull() }.toList()
    private fun monthIn(m: String): Int? { months.forEachIndexed { i, x -> if (m.contains(" $x")) return i + 1 }; return null }
    private fun at(day: ZonedDateTime, h: Int, m: Int): ZonedDateTime = day.withHour(h).withMinute(m).withSecond(0).withNano(0)
    /** 1 = Sunday … 7 = Saturday, like the iPhone's calendar. */
    fun weekday(d: ZonedDateTime): Int = d.dayOfWeek.value % 7 + 1

    fun parse(text: String, now: ZonedDateTime = ZonedDateTime.now()): Said? = parse0(text, now, count = true)
    private fun parse0(text: String, now: ZonedDateTime, count: Boolean = false): Said? {
        if (!isReminder(text)) return null
        // Matched in lower case; what to be reminded of keeps the person's own capitals ("Call Mom").
        var said = " " + text.replace("’", "'") + " "
        said = said.replace(Regex("[!?,;]"), " ").replace(Regex("\\.(?!\\d)"), " ")      // "7.30" keeps its dot
        said = said.replace(Regex("(\\d)(st|nd|rd|th)\\b", RegexOption.IGNORE_CASE), "$1")
        for ((w, n) in numberWords) said = said.replace(Regex("\\b(in|at|for) $w\\b", RegexOption.IGNORE_CASE)) { "${it.groupValues[1]} $n" }
        said = said.replace(Regex("\\bo' ?clock\\b|\\boclock\\b", RegexOption.IGNORE_CASE), " ")
        // "3 days before December 5", "two weeks from Friday": the day it comes to, and none of its numbers is a clock.
        val counted = if (count) com.handytools.app.tools.CountedDays.find(said, now.toLocalDate()) else null
        if (counted != null) said = said.replaceRange(counted.range, " ").let { if (it.startsWith(" ")) it else " $it" }.replace(Regex(" +"), " ")
        val s = said.lowercase()
        val cut = mutableListOf<String>()           // the time words found, taken out of what's left to say

        // Repeats
        var days = listOf<Int>()
        var repeats = false
        val weekdays = first(" (every|each) (week ?days?|weekday)s? ", s) ?: first(" (on )?weekdays ", s)
        val weekends = if (weekdays == null) first(" (every|each|on) weekends? ", s) else null
        val everyDays = if (weekdays == null && weekends == null) first(" (every|each) ($WD(day)?s?( and |, ?| & )?)+", s) else null
        val onDays = if (weekdays == null && weekends == null && everyDays == null) first(" on (${WD}days( and |, ?| & )?)+", s) else null
        when {
            weekdays != null -> { repeats = true; days = listOf(2, 3, 4, 5, 6); cut += weekdays }
            weekends != null -> { repeats = true; days = listOf(1, 7); cut += weekends }
            everyDays != null -> { repeats = true; cut += everyDays; days = words(everyDays).filter { it !in listOf("every", "each", "and") }.mapNotNull { dayNumber(it) } }
            onDays != null -> { repeats = true; cut += onDays; days = words(onDays).filter { it !in listOf("on", "and") }.mapNotNull { dayNumber(it) } }   // "on Mondays" repeats; "on Monday" is once
            else -> (first(" (every|each) (day|morning|evening|night|afternoon) ", s) ?: first(" daily ", s) ?: first(" every single day ", s))?.let { repeats = true; cut += it }
        }

        // In N minutes / hours (a one-off from now), in N days / weeks
        var exact: ZonedDateTime? = null
        var daysAhead: Int? = null
        fun count(m: String): Double = m.trim().split(" ").getOrNull(1)?.toDoubleOrNull()
            ?: if (m.contains("few")) 3.0 else if (m.contains("couple")) 2.0 else 1.0
        val inSome = first(" in (an?|one|\\d+|a few|a couple of|a couple) ?(half an? )?(minutes?|mins?|hours?|hrs?) ", s)
        val inHalf = if (inSome == null) first(" in half an hour ", s) else null
        val inDays = if (inSome == null && inHalf == null) first(" in (an?|one|\\d+|a few|a couple of|a couple) (days?|weeks?) ", s) else null
        val dayAfter = if (inSome == null && inHalf == null && inDays == null) first(" (the )?day after tomorrow ", s) else null
        when {
            inSome != null -> {
                cut += inSome
                val n = count(inSome)
                val secs = if (inSome.contains("hour") || inSome.contains("hr")) n * 3600 else n * 60
                exact = now.plusSeconds((if (inSome.contains("half an hour")) 1800.0 else secs).toLong())
            }
            inHalf != null -> { cut += inHalf; exact = now.plusSeconds(1800) }
            inDays != null -> { cut += inDays; daysAhead = count(inDays).toInt() * (if (inDays.contains("week")) 7 else 1) }
            dayAfter != null -> { cut += dayAfter; daysAhead = 2 }
        }

        // The clock. "for" is not a time word on its own: "a table for 4" is four people, not four o'clock.
        var hour: Int? = null; var minute = 0; var meridiem: String? = null
        val past = first(" (at )?(quarter|half) (past|after|to) (\\d{1,2}) ?(am|pm)? ", s)
        val clock = if (past == null) first(" (at|by|around) (\\d{1,2})([:.](\\d{2}))? ?(am|pm|a m|p m)? ", s)
            ?: first(" (\\d{1,2})([:.](\\d{2}))? ?(am|pm) ", s) ?: first(" (\\d{1,2}):(\\d{2}) ", s) else null
        if (past != null) {
            cut += past
            val h = numbers(past).firstOrNull() ?: 12
            val q = if (past.contains("quarter")) 15 else 30
            if (past.contains(" to ")) { hour = if ((h - 1) % 12 == 0) 12 else (h - 1) % 12; minute = 60 - q } else { hour = h; minute = q }
            meridiem = if (past.contains("pm")) "pm" else if (past.contains("am")) "am" else null
        } else if (clock != null) {
            cut += clock
            val digits = numbers(clock)
            hour = digits.firstOrNull()
            if (digits.size > 1) minute = digits[1]
            meridiem = if (clock.contains("pm") || clock.contains("p m")) "pm" else if (clock.contains("am") || clock.contains("a m")) "am" else null
        } else first(" (at )?(noon|midday|lunchtime|lunch time) ", s)?.let { cut += it; hour = 12 }
            ?: first(" at midnight ", s)?.let { cut += it; hour = 0 }

        // Which day, for a one-off
        var dayOffset: Int? = null
        var onWeekday: Int? = null
        var weekdayMode: String? = null             // "next" (next Friday) or "nextweek" (next week)
        var onMonth: Int? = null
        var onDay: Int? = null
        val monthAlt = months.joinToString("|")
        val tomorrow = first(" tomorrow ", s)
        val today = if (tomorrow == null) first(" (today|tonight) ", s) else null
        val dayMonth = first(" (on )?(the )?(\\d{1,2}) (of )?($monthAlt)[a-z]* ", s)
        val monthDay = first(" (on )?($monthAlt)[a-z]* (the )?(\\d{1,2}) ", s)
        val onThe = first(" on the (\\d{1,2}) ", s)
        when {
            tomorrow != null -> { cut += tomorrow; dayOffset = 1 }
            today != null -> { if (today !in cut) cut += today; dayOffset = 0 }
            dayMonth != null && monthIn(dayMonth) != null -> { cut += dayMonth; onMonth = monthIn(dayMonth); onDay = numbers(dayMonth).first() }
            monthDay != null && monthIn(monthDay) != null -> { cut += monthDay; onMonth = monthIn(monthDay); onDay = numbers(monthDay).first() }
            onThe != null -> { cut += onThe; onDay = numbers(onThe).first() }
            else -> {
                val wdm = if (!repeats) first(" (on |next |this |coming )?${WD}day ", s) else null
                if (wdm != null) {
                    cut += wdm
                    onWeekday = words(wdm).mapNotNull { dayNumber(it) }.firstOrNull()
                    if (wdm.trim().startsWith("next")) weekdayMode = "next"
                } else first(" next week ", s)?.let { cut += it; onWeekday = 2; weekdayMode = "nextweek" }
                    ?: first(" (this |on the |at the )?weekend ", s)?.let { cut += it; onWeekday = 7 }
            }
        }

        // Parts of the day: also say which half of the clock a bare "at 7" means.
        var part: String? = null
        for ((w, p) in listOf(" tonight " to "night", " this evening " to "evening", " in the evening " to "evening", " every evening " to "evening",
            " this morning " to "morning", " in the morning " to "morning", " every morning " to "morning",
            " first thing " to "first", " when i wake up " to "first",
            " this afternoon " to "afternoon", " in the afternoon " to "afternoon", " every afternoon " to "afternoon",
            " every night " to "night", " at night " to "night", " before bed " to "bed", " at bedtime " to "bed",
            " before i go to bed " to "bed", " after work " to "afterwork", " after lunch " to "afterlunch",
            " after dinner " to "afterdinner",
            " tomorrow morning " to "morning", " tomorrow afternoon " to "afternoon", " tomorrow evening " to "evening",
            " tomorrow night " to "night")) {
            if (s.contains(w)) { part = p; if (w !in cut) cut += w; break }
        }
        if (part == null) first(" (at |by )?(the )?end of (the )?(work ?)?day ", s)?.let { part = "eod"; cut += it }
        if (part == null) first(" (on |next |this |every |each )?${WD}day (morning|afternoon|evening|night) ", s)?.let { m ->
            part = m.trim().split(" ").last(); cut += m    // "Friday evening"
        }
        val clockHour = hour
        if (clockHour != null) {
            var h = clockHour
            if (meridiem == "pm" && h < 12) h += 12
            else if (meridiem == "am" && h == 12) h = 0
            else if (meridiem == null && h in 1..11) {
                if (part in listOf("evening", "night", "afternoon", "bed", "afterwork", "afterdinner")) h += 12
                else if (part != "morning" && part != "first") {
                    // A bare "at 6": the next 6 o'clock that's still ahead — but nobody means 1–6 in the morning.
                    if (h <= 6) h += 12
                    else if (!repeats && exact == null && (dayOffset ?: 0) == 0 && onWeekday == null && onDay == null && daysAhead == null) {
                        val am = at(now, h, minute); val pm = at(now, h + 12, minute)
                        if (!am.isAfter(now) && pm.isAfter(now)) h += 12
                    }
                }
            }
            hour = minOf(23, h)
        } else part?.let {
            hour = mapOf("morning" to 8, "afternoon" to 15, "evening" to 19, "night" to 21, "first" to 7, "bed" to 21, "afterwork" to 17,
                "eod" to 17, "afterlunch" to 13, "afterdinner" to 19)[it]
            if (it == "bed") minute = 30
        }

        // What to be reminded of
        var what = said
        for (c in cut.sortedByDescending { it.length }) what = what.replace(c, " ", ignoreCase = true)
        for (lead in listOf(" please ", " can you ", " could you ", " hey tenzy ", " tenzy ", " hey ")) what = what.replace(lead, " ", ignoreCase = true)
        what = what.replace(Regex(" +"), " ")
        for (intro in listOf("^ ?(can you |could you |please )?(set (a|me a|up a) |i need a |create a |add a )?reminder (to|for|about|that) ",
            "^ ?(set (a|me a) )?reminder ",
            "^ ?(don'?t let me forget) (to |about )?", "^ ?make sure i ",
            "^ ?(remind|ping|nudge|alert) (me|us) (to|about|that|of|i need to|i have to|we need to|i should|i must|i gotta) ",
            "^ ?(remind|ping|nudge|alert) (me|us) ", " (and )?remind me (to|about|that|of) ", " (and )?remind me ")) {
            what = what.replace(Regex(intro, RegexOption.IGNORE_CASE), " ")
        }
        what = what.replace(Regex("^ ?(to|about|that) ", RegexOption.IGNORE_CASE), " ").trim()
        what = what.replace(Regex(" (at|on|in|by|for|around)$", RegexOption.IGNORE_CASE), "")
        what = what.replace(Regex(" +"), " ").trim()
        if (what.isEmpty()) what = "Reminder"       // "remind me at 7": the time was the whole of it
        what = what.take(1).uppercase() + what.drop(1)

        // Put it together
        exact?.let { return Said(what, true, it, emptyList(), it.hour, it.minute) }
        val h = hour ?: 9
        // Another day named outright ("tomorrow", "on Friday") is the one it's for; the counting is then part of what to remember.
        if (counted != null && !repeats && dayOffset == null && onWeekday == null && onDay == null && daysAhead == null) {
            val day = counted.day?.let { at(now.with(it), h, minute) }?.takeIf { it.isAfter(now) }
            return if (day != null) Said(what, true, day, emptyList(), h, minute) else Said(what, true, null, emptyList(), h, minute, unsure = true, maybe = counted.maybe.map { at(now.with(it), h, minute) }.filter { it.isAfter(now) })
        }
        if (counted != null && (repeats || dayOffset != null || onWeekday != null || onDay != null || daysAhead != null)) return parse0(text, now)
        if (repeats) return Said(what, false, null, days, h, minute)
        val wd = onWeekday
        val dd = onDay
        val ahead0 = daysAhead
        val whenAt: ZonedDateTime = when {
            ahead0 != null -> at(now.plusDays(ahead0.toLong()), h, minute)
            dayOffset != null -> {
                var w = at(now.plusDays(dayOffset.toLong()), h, minute)
                if (!w.isAfter(now)) w = w.plusDays(1)    // "today at 9" said at 10 means tomorrow — never a reminder in the past
                w
            }
            dd != null -> {
                // A date that's already gone this month (or year) means the next one; no 31 February.
                fun make(y: Int, mo: Int): ZonedDateTime? = runCatching { at(now.withDayOfMonth(1).withYear(y).withMonth(mo).withDayOfMonth(dd), h, minute) }.getOrNull()
                var y = now.year
                var mo = onMonth ?: now.monthValue
                if (onMonth == null && (make(y, mo)?.isAfter(now) != true)) { mo = mo % 12 + 1; if (mo == 1) y += 1 }
                var d = make(y, mo) ?: return null
                if (!d.isAfter(now)) d = make(y + 1, mo) ?: return null
                d
            }
            wd != null -> {
                val today0 = weekday(now)
                var ahead = (wd - today0 + 7) % 7
                if (ahead == 0 && !at(now, h, minute).isAfter(now)) ahead = 7
                // Said on a Wednesday, "next Friday" is the Friday of next week; "next Monday" already is.
                if (weekdayMode == "next" && today0 + ahead <= 7) ahead += 7
                if (weekdayMode == "nextweek") { ahead = (2 - today0 + 7) % 7; if (ahead == 0) ahead = 7 }
                at(now.plusDays(ahead.toLong()), h, minute)
            }
            else -> next(h, minute, now)
        }
        return Said(what, true, whenAt, emptyList(), h, minute)
    }

    /** The next time [hour]:[minute] comes round after [now]. */
    fun next(hour: Int, minute: Int, now: ZonedDateTime): ZonedDateTime {
        val today = at(now, hour, minute)
        return if (today.isAfter(now)) today else today.plusDays(1)
    }
}
