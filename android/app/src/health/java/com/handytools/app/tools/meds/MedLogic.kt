package com.handytools.app.tools.meds

import com.handytools.app.tools.TimeOfDay
import java.util.Calendar
import java.util.UUID

/**
 * Medicine Reminders on Android — the iPhone's rules, ported (Manan, 23 Nov: "complete the android"). Each medicine
 * has a schedule (set times every day, set times on chosen weekdays, or every N hours within waking hours), an
 * optional end date and follow-up, and an optional pill count with a refill alert. Pure, so it's JVM-tested with the
 * same cases as the iPhone. A reminder tool, not medical advice: it never suggests a dose.
 */
/** How often, in plain words; saved by the same names the iPhone uses, so lists move both ways (26 Dec: any frequency). */
enum class Pattern(val key: String, val words: String) {
    DAILY("daily", "Every day"), WEEKDAYS("weekdays", "Some days of the week"), EVERY_HOURS("everyHours", "Every few hours"),
    EVERY_DAYS("everyDays", "Every few days"), EVERY_WEEKS("everyWeeks", "Every few weeks"), EVERY_MONTHS("everyMonths", "Every few months"),
    MONTH_DAY("monthDay", "Same date each month"), CYCLE("cycle", "Days on, days off"), ONCE("once", "Just once"), AS_NEEDED("asNeeded", "When I need it");
    /** Far enough apart for a heads-up days before and a Calendar entry. */
    val longGap get() = this in setOf(EVERY_WEEKS, EVERY_MONTHS, MONTH_DAY, ONCE)
    companion object { fun of(k: String) = values().firstOrNull { it.key == k } ?: DAILY }
}

data class Med(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val dose: String = "",
    val note: String = "",
    val pattern: Pattern = Pattern.DAILY,
    val times: List<TimeOfDay> = listOf(TimeOfDay(8, 0)),
    val weekdays: Set<Int> = setOf(2, 3, 4, 5, 6),           // Calendar.DAY_OF_WEEK: 1 = Sunday … 7 = Saturday
    val everyHours: Int = 8,
    val firstHour: Int = 8,
    val lastHour: Int = 22,
    val start: Long = MedLogic.startOfDay(System.currentTimeMillis()),
    val end: Long? = null,
    val followUp: Long? = null,
    val followUpNote: String = "Refill or check in with your doctor",
    val paused: Boolean = false,
    val supply: Int? = null,
    val perDose: Int? = null,
    val refillAt: Int? = null,
    // 26 Dec, same meaning and names as the iPhone's:
    val every: Int? = null,
    val dayOfMonth: Int? = null,
    val daysOn: Int? = null,
    val daysOff: Int? = null,
    val earlyDays: Int? = null,
    val strength: String? = null,
    val form: String? = null,
    /** "As needed" only: what the label says, typed or read by the person. Tenzy counts, it never works a dose out. */
    val gapHours: Int? = null,
    val maxADay: Int? = null,
) {
    /** The times it's due, without the words around them. Changed times say nothing about the days before. */
    val timing: List<String> get() = listOf(pattern.key, times.sorted().joinToString { "${it.hour}:${it.minute}" }, weekdays.sorted().toString(), "$everyHours $firstHour $lastHour", "$every $dayOfMonth $daysOn $daysOff")
    /** What the alert says under the name: the dose, the strength, the note. */
    val alertBody: String get() = listOf(dose, strength ?: "", note).filter { it.isNotBlank() }.joinToString(" · ")
}

/** [skipped]: left out on purpose: not taken, and not forgotten either. */
data class DoseLog(val medId: String, val scheduled: Long, val taken: Long?, val skipped: Boolean = false)

object MedLogic {
    const val DAY = 86_400_000L

    fun startOfDay(t: Long): Long = Calendar.getInstance().apply {
        timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun at(day: Long, t: TimeOfDay): Long = Calendar.getInstance().apply {
        timeInMillis = startOfDay(day); set(Calendar.HOUR_OF_DAY, t.hour); set(Calendar.MINUTE, t.minute)
    }.timeInMillis

    private fun addDays(t: Long, n: Int): Long = Calendar.getInstance().apply { timeInMillis = t; add(Calendar.DAY_OF_YEAR, n) }.timeInMillis

    /** The clock times a medicine is due on any day it's due. */
    fun clockTimes(m: Med): List<TimeOfDay> = when (m.pattern) {
        Pattern.AS_NEEDED -> emptyList()
        Pattern.DAILY, Pattern.WEEKDAYS, Pattern.EVERY_DAYS, Pattern.EVERY_WEEKS, Pattern.EVERY_MONTHS, Pattern.MONTH_DAY, Pattern.CYCLE, Pattern.ONCE -> m.times.toSet().sorted()
        Pattern.EVERY_HOURS -> {
            val step = m.everyHours.coerceIn(1, 24)
            val last = if (m.lastHour >= m.firstHour) m.lastHour else m.firstHour
            (m.firstHour..last step step).map { TimeOfDay(it % 24, 0) }
        }
        Pattern.AS_NEEDED -> emptyList()
    }

    fun isDue(m: Med, day: Long): Boolean {
        if (m.paused) return false
        val d = startOfDay(day)
        if (d < startOfDay(m.start)) return false
        if (m.end != null && d > startOfDay(m.end)) return false
        val first = startOfDay(m.start)
        val c = Calendar.getInstance().apply { timeInMillis = d }
        return when (m.pattern) {
            Pattern.WEEKDAYS -> c.get(Calendar.DAY_OF_WEEK) in m.weekdays
            Pattern.DAILY, Pattern.EVERY_HOURS, Pattern.AS_NEEDED -> true
            Pattern.EVERY_DAYS -> daysBetween(first, d) % maxOf(1, m.every ?: 2) == 0
            Pattern.EVERY_WEEKS -> daysBetween(first, d) % (7 * maxOf(1, m.every ?: 1)) == 0
            Pattern.EVERY_MONTHS -> isMonthStep(first, d, maxOf(1, m.every ?: 1))
            Pattern.MONTH_DAY -> {
                val want = minOf(maxOf(1, m.dayOfMonth ?: Calendar.getInstance().apply { timeInMillis = first }.get(Calendar.DAY_OF_MONTH)), c.getActualMaximum(Calendar.DAY_OF_MONTH))
                c.get(Calendar.DAY_OF_MONTH) == want
            }
            Pattern.CYCLE -> { val on = maxOf(1, m.daysOn ?: 21); val off = maxOf(0, m.daysOff ?: 7); daysBetween(first, d) % (on + off) < on }
            Pattern.ONCE -> d == first
        }
    }

    /** Whole calendar days from a to b, counted on the calendar so a clock change never shifts it. */
    fun daysBetween(a: Long, b: Long): Int {
        val z = java.time.ZoneId.systemDefault()
        return java.time.temporal.ChronoUnit.DAYS.between(java.time.Instant.ofEpochMilli(a).atZone(z).toLocalDate(), java.time.Instant.ofEpochMilli(b).atZone(z).toLocalDate()).toInt()
    }

    /** Every N months, always counted from the first day (Jan 31 → Apr 30 → Jul 31); a short month uses its last day. */
    fun isMonthStep(first: Long, d: Long, n: Int): Boolean {
        val f = Calendar.getInstance().apply { timeInMillis = first }; val t = Calendar.getInstance().apply { timeInMillis = d }
        val rough = (t.get(Calendar.YEAR) - f.get(Calendar.YEAR)) * 12 + t.get(Calendar.MONTH) - f.get(Calendar.MONTH)
        for (k in listOf(rough - 1, rough, rough + 1)) {
            if (k < 0 || k % n != 0) continue
            val x = Calendar.getInstance().apply { timeInMillis = first; add(Calendar.MONTH, k) }
            if (startOfDay(x.timeInMillis) == startOfDay(d)) return true
        }
        return false
    }

    /** The next [count] doses after [after], however far off (up to 5 years). */
    fun next(m: Med, after: Long, count: Int = 3): List<Long> {
        if (m.pattern == Pattern.AS_NEEDED || m.paused) return emptyList()
        val out = mutableListOf<Long>()
        var day = maxOf(startOfDay(after), startOfDay(m.start))
        val stop = Calendar.getInstance().apply { timeInMillis = day; add(Calendar.YEAR, 5) }.timeInMillis
        while (out.size < count && day <= stop) {
            if (m.end != null && day > startOfDay(m.end)) break
            out += doses(m, day).filter { it > after }.take(count - out.size)
            day = addDays(day, 1)
        }
        return out
    }

    /** "Next: Mar 25, 2027 at 9:00 AM, then Jun 25, Sep 25". */
    fun preview(m: Med, now: Long, is24: Boolean, t: (String) -> String = { it }): String? {
        val n = next(m, now, 3); val first = n.firstOrNull() ?: return null
        val loc = java.util.Locale.getDefault()
        val full = java.text.SimpleDateFormat("MMM d, yyyy", loc)
        val c = Calendar.getInstance().apply { timeInMillis = first }
        var s = t("Next: %@").replace("%@", full.format(java.util.Date(first)) + " " + t("at") + " " + TimeOfDay(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)).label(is24))
        return s
    }

    /** The second row under it, short and never wrapping: "then Mar 25 · Jun 25" (a year only when it isn't this one). */
    fun previewThen(m: Med, now: Long, t: (String) -> String = { it }): String? {
        val n = next(m, now, 3).drop(1); if (n.isEmpty()) return null
        val loc = java.util.Locale.getDefault(); val year = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR)
        return t("then %@").replace("%@", n.joinToString(" · ") { at ->
            val y = Calendar.getInstance().apply { timeInMillis = at }.get(Calendar.YEAR)
            java.text.SimpleDateFormat(if (y == year) "MMM d" else "MMM d, yyyy", loc).format(java.util.Date(at)) })
    }

    fun doses(m: Med, day: Long): List<Long> = if (!isDue(m, day)) emptyList() else clockTimes(m).map { at(day, it) }

    /** Was this dose due after the medicine was added? One set up at noon has not missed this morning's. */
    fun counts(m: Med, at: Long): Boolean = at >= m.start

    fun today(meds: List<Med>, now: Long): List<Pair<Med, Long>> =
        meds.flatMap { m -> doses(m, now).map { m to it } }.sortedBy { it.second }

    /** Every alert to arm from [now] for the next [days] days, soonest first, at most [cap] (Android keeps a few
     *  hundred alarms per app; Tenzy tops the list up every time an alert fires or the app opens). */
    fun upcoming(meds: List<Med>, now: Long, days: Int = 3, cap: Int = 60): List<Pair<Med, Long>> {
        val out = mutableListOf<Pair<Med, Long>>()
        for (offset in 0 until days) {
            val day = addDays(startOfDay(now), offset)
            meds.filter { it.name.isNotBlank() }.forEach { m -> doses(m, day).filter { it > now }.forEach { out += m to it } }
        }
        // 26 Dec: every medicine's next doses however far off (every 3 months), so it rings even if Tenzy isn't opened.
        meds.filter { it.name.isNotBlank() && !it.paused }.forEach { m -> next(m, now, if (m.pattern.longGap || m.pattern == Pattern.EVERY_DAYS) 3 else 1).forEach { at -> if (out.none { it.first.id == m.id && it.second == at }) out += m to at } }
        val soon = out.sortedBy { it.second }.take(cap)
        // A weekly medicine, or one that starts later: its next dose is set however far off it is. Nothing else may ring before then to set it.
        val far = meds.filter { m -> m.name.isNotBlank() && !m.paused && soon.none { it.first.id == m.id } }.mapNotNull { m -> next(m, now, 1).firstOrNull()?.let { m to it } }
        return (soon + far).sortedBy { it.second }
    }


    /** One alarm that was set: for the dose at [dose], to ring at [due]. */
    data class Alarm(val kind: String, val med: String, val dose: Long, val due: Long)
    const val ON_ITS_WAY = 10 * 60_000L

    /** Of the alarms whose time has passed without a sound: those Android may still bring in a moment, and those the person must be told about
     *  now, one for each medicine. [gone]: the phone was off, or Tenzy was just updated, so none of them will come any more. */
    fun passed(set: List<Alarm>, now: Long, gone: Boolean, wanted: (Alarm) -> Boolean): Pair<List<Alarm>, List<Alarm>> {
        val past = set.filter { it.due <= now && wanted(it) }
        val wait = if (gone) emptyList() else past.filter { now - it.due < ON_ITS_WAY }
        return wait to (past - wait.toSet()).filter { now - it.due < DAY }.groupBy { it.med }.map { (_, l) -> l.maxBy { it.due } }
    }

    /** The heads-ups days before long-gap doses: (medicine, when it rings, the dose it is about). */
    fun headsUps(meds: List<Med>, now: Long): List<Triple<Med, Long, Long>> = meds.filter { it.name.isNotBlank() && it.pattern.longGap && (it.earlyDays ?: 0) > 0 }
        .flatMap { m -> next(m, now, 3).mapNotNull { at -> val soon = Calendar.getInstance().apply { timeInMillis = at; add(Calendar.DAY_OF_YEAR, -(m.earlyDays ?: 0)) }.timeInMillis; if (soon > now) Triple(m, soon, at) else null } }

    fun earlyTitle(m: Med, days: Int, t: (String) -> String = { it }): String =
        if (days == 1) t("%@ tomorrow").replace("%@", m.name) else t("%1\$@ in %2\$d days").replace("%1\$@", m.name).replace("%2\$d", days.toString())

    // ---- pill count ----

    fun dosesPerDay(m: Med): Double {
        val t = clockTimes(m).size.toDouble()
        return when (m.pattern) {
            Pattern.DAILY, Pattern.EVERY_HOURS -> t
            Pattern.WEEKDAYS -> t * m.weekdays.size / 7
            Pattern.EVERY_DAYS -> t / maxOf(1, m.every ?: 2)
            Pattern.EVERY_WEEKS -> t / (7 * maxOf(1, m.every ?: 1))
            Pattern.EVERY_MONTHS -> t / (30.44 * maxOf(1, m.every ?: 1))
            Pattern.MONTH_DAY -> t / 30.44
            Pattern.CYCLE -> { val on = maxOf(1, m.daysOn ?: 21).toDouble(); t * on / (on + maxOf(0, m.daysOff ?: 7)) }
            Pattern.ONCE, Pattern.AS_NEEDED -> 0.0
        }
    }
    fun dosesPerWeek(m: Med): Int = (dosesPerDay(m) * 7).toInt()

    fun daysLeft(m: Med): Int? {
        val left = m.supply ?: return null
        val perDay = dosesPerDay(m) * maxOf(1, m.perDose ?: 1)
        return if (perDay > 0) Math.floor(left / perDay).toInt() else null
    }

    fun counted(m: Med, taken: Boolean): Med {
        val left = m.supply ?: return m
        val n = maxOf(1, m.perDose ?: 1)
        return m.copy(supply = maxOf(0, if (taken) left - n else left + n))
    }

    /** True only on the dose that takes the count down to the refill point, so the alert comes once. */
    fun crossedRefill(old: Med, new: Med): Boolean {
        val a = old.supply ?: return false
        val b = new.supply ?: return false
        val at = old.refillAt ?: 7
        return a > at && b <= at
    }

    fun refillMessage(m: Med): Pair<String, String> {
        val left = m.supply ?: 0
        val days = daysLeft(m)?.let { if (it <= 0) com.handytools.app.I18n.t(" That's less than a day.") else com.handytools.app.I18n.f(" Enough for about this many days: %@.", it) } ?: ""
        return com.handytools.app.I18n.f("Time to refill %@", m.name) to com.handytools.app.I18n.f("%@ left.%@ Order more or ask your pharmacy, then update the count in Tenzy.", left, days)
    }

    // ---- plain words ----

    private val dayNames = mapOf(1 to "Sun", 2 to "Mon", 3 to "Tue", 4 to "Wed", 5 to "Thu", 6 to "Fri", 7 to "Sat")

    fun summary(m: Med, is24: Boolean = false): String {
        val times = clockTimes(m).map { it.label(is24) }
        val timeText = if (times.size <= 4) times.joinToString(", ") else com.handytools.app.I18n.f("%@ times a day", times.size)
        var s = when (m.pattern) {
            Pattern.DAILY -> com.handytools.app.I18n.f("Every day at %@", timeText)
            Pattern.EVERY_HOURS -> "Every ${m.everyHours} h, $timeText"
            Pattern.WEEKDAYS -> listOf(2, 3, 4, 5, 6, 7, 1).filter { it in m.weekdays }.joinToString(", ") { dayNames.getValue(it) } + " at $timeText"
            Pattern.EVERY_DAYS -> com.handytools.app.I18n.fmt("Every %1\$d days at %2\$@", maxOf(1, m.every ?: 2), timeText)
            Pattern.EVERY_WEEKS -> if ((m.every ?: 1) <= 1) com.handytools.app.I18n.fmt("Every week at %@", timeText) else com.handytools.app.I18n.fmt("Every %1\$d weeks at %2\$@", m.every ?: 1, timeText)
            Pattern.EVERY_MONTHS -> if ((m.every ?: 1) <= 1) com.handytools.app.I18n.fmt("Every month at %@", timeText) else com.handytools.app.I18n.fmt("Every %1\$d months at %2\$@", m.every ?: 1, timeText)
            Pattern.MONTH_DAY -> com.handytools.app.I18n.fmt("Day %1\$d of each month at %2\$@", m.dayOfMonth ?: Calendar.getInstance().apply { timeInMillis = m.start }.get(Calendar.DAY_OF_MONTH), timeText)
            Pattern.CYCLE -> com.handytools.app.I18n.fmt("%1\$d days on, %2\$d off, at %3\$@", maxOf(1, m.daysOn ?: 21), maxOf(0, m.daysOff ?: 7), timeText)
            Pattern.ONCE -> com.handytools.app.I18n.fmt("Once, %1\$@ at %2\$@", java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(m.start)), timeText)
            Pattern.AS_NEEDED -> com.handytools.app.I18n.t("When you need it") +
                (m.gapHours?.let { " · " + com.handytools.app.I18n.fmt("at least %d hours apart", it) } ?: "") + (m.maxADay?.let { " · " + com.handytools.app.I18n.fmt("at most %d a day", it) } ?: "")
        }
        if (m.pattern.longGap && (m.earlyDays ?: 0) > 0) s += " · " + if (m.earlyDays == 1) com.handytools.app.I18n.t("heads-up the day before") else com.handytools.app.I18n.fmt("heads-up %d days before", m.earlyDays ?: 1)
        m.supply?.let { left -> s += " · $left left" + (daysLeft(m)?.let { " (about $it d)" } ?: "") }
        return s
    }

    // ---- caregiver ----

    /** Doses whose follow-up nudge is still ahead and not taken, today and tomorrow, soonest first (max 6). */
    fun followUps(meds: List<Med>, taken: (Med, Long) -> Boolean, minutes: Int, now: Long): List<Triple<Med, Long, Long>> {
        if (minutes <= 0) return emptyList()
        return (today(meds, now) + today(meds, addDays(now, 1)))
            .map { (m, at) -> Triple(m, at, at + minutes * 60_000L) }
            .filter { it.third > now && !taken(it.first, it.second) }
            .sortedBy { it.third }.take(6)
    }

    fun weekSummary(taken: Int, due: Int, missed: List<String>): String {
        if (due == 0) return com.handytools.app.I18n.t("Reminders are set up — nothing was due yet this week.")
        val pct = Math.round(taken * 100.0 / due).toInt()
        var s = com.handytools.app.I18n.f("This week: %@ of %@ doses taken (%@%%).", taken, due, pct)
        if (missed.isNotEmpty()) s += " Missed: " + missed.take(4).joinToString(", ") + if (missed.size > 4) " and ${missed.size - 4} more." else "."
        return s
    }

    /** The text a caregiver gets: how the week went, today's doses, and the medicines with their times. */
    /** "Took Skyrizi Mar 25, next due Jun 25." — one line per medicine for the caregiver. */
    fun medLines(meds: List<Med>, lastTaken: (Med) -> Long?, now: Long, is24: Boolean = false): List<String> {
        val day = java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault())
        return meds.filter { !it.paused }.map { m ->
            val last = lastTaken(m)?.let { com.handytools.app.I18n.fmt("Took %1\$@ %2\$@", m.name, day.format(java.util.Date(it))) } ?: com.handytools.app.I18n.fmt("%@: not taken yet", m.name)
            val nx = next(m, now, 1).firstOrNull()
            if (m.pattern == Pattern.AS_NEEDED || nx == null) "$last." else {
                val c = Calendar.getInstance().apply { timeInMillis = nx }; val tl = TimeOfDay(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)).label(is24)
                val d = daysBetween(now, nx)
                "$last, " + com.handytools.app.I18n.fmt("next due %@", if (d == 0) com.handytools.app.I18n.t("today") + " $tl" else if (d == 1) com.handytools.app.I18n.t("tomorrow") + " $tl" else day.format(java.util.Date(nx))) + "."
            }
        }
    }

    fun update(name: String, meds: List<Med>, taken: Int, due: Int, missed: List<String>, today: List<Triple<String, String, Boolean>>, lastTaken: ((Med) -> Long?)? = null, now: Long = System.currentTimeMillis()): String {
        val first = name.trim().split(" ").firstOrNull().orEmpty()
        val lines = mutableListOf(if (first.isEmpty()) com.handytools.app.I18n.t("My medicines — an update from Tenzy:") else com.handytools.app.I18n.f("Hi %@ — my medicines, from Tenzy:", first))
        lines += weekSummary(taken, due, missed)
        if (today.isNotEmpty()) lines += "Today: " + today.joinToString(", ") { "${it.first} ${it.second} ${if (it.third) "✓ taken" else "not yet"}" } + "."
        val active = meds.filter { !it.paused }
        if (active.isNotEmpty() && lastTaken != null) lines += medLines(active, lastTaken, now).joinToString("\n") { "• $it" }
        else if (active.isNotEmpty()) lines += com.handytools.app.I18n.t("My medicines:\n") + active.joinToString("\n") { "• ${it.name} — ${summary(it)}" }
        return lines.joinToString("\n")
    }
}
