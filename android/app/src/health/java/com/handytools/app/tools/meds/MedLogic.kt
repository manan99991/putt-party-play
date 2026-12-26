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
enum class Pattern(val key: String) { DAILY("daily"), WEEKDAYS("weekdays"), EVERY_HOURS("everyHours"), AS_NEEDED("asNeeded");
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
    /** "As needed" only: what the label says, typed or read by the person. Tenzy counts, it never works a dose out. */
    val gapHours: Int? = null,
    val maxADay: Int? = null,
) {
    /** The times it's due, without the words around them. Changed times say nothing about the days before. */
    val timing: List<String> get() = listOf(pattern.key, times.sorted().joinToString { "${it.hour}:${it.minute}" }, weekdays.sorted().toString(), "$everyHours $firstHour $lastHour")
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
        Pattern.DAILY, Pattern.WEEKDAYS -> m.times.toSet().sorted()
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
        if (m.pattern == Pattern.WEEKDAYS) return Calendar.getInstance().apply { timeInMillis = d }.get(Calendar.DAY_OF_WEEK) in m.weekdays
        return true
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
        val soon = out.sortedBy { it.second }.take(cap)
        // A weekly medicine, or one that starts later: its next dose is set however far off it is. Nothing else may ring before then to set it.
        val far = meds.filter { m -> m.name.isNotBlank() && !m.paused && soon.none { it.first.id == m.id } }.mapNotNull { m -> next(m, now)?.let { m to it } }
        return (soon + far).sortedBy { it.second }
    }

    /** The next dose after [now], looked for from the day it starts on. */
    fun next(m: Med, now: Long): Long? { val from = maxOf(startOfDay(now), startOfDay(m.start)); return (0..8).firstNotNullOfOrNull { n -> doses(m, addDays(from, n)).firstOrNull { it > now } } }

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

    // ---- pill count ----

    fun dosesPerWeek(m: Med): Int = clockTimes(m).size * (if (m.pattern == Pattern.WEEKDAYS) m.weekdays.size else 7)

    fun daysLeft(m: Med): Int? {
        val left = m.supply ?: return null
        val perDay = dosesPerWeek(m) * maxOf(1, m.perDose ?: 1) / 7.0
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
            Pattern.AS_NEEDED -> com.handytools.app.I18n.t("When you need it") +
                (m.gapHours?.let { " · " + com.handytools.app.I18n.fmt("at least %d hours apart", it) } ?: "") + (m.maxADay?.let { " · " + com.handytools.app.I18n.fmt("at most %d a day", it) } ?: "")
        }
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
    fun update(name: String, meds: List<Med>, taken: Int, due: Int, missed: List<String>, today: List<Triple<String, String, Boolean>>): String {
        val first = name.trim().split(" ").firstOrNull().orEmpty()
        val lines = mutableListOf(if (first.isEmpty()) com.handytools.app.I18n.t("My medicines — an update from Tenzy:") else com.handytools.app.I18n.f("Hi %@ — my medicines, from Tenzy:", first))
        lines += weekSummary(taken, due, missed)
        if (today.isNotEmpty()) lines += "Today: " + today.joinToString(", ") { "${it.first} ${it.second} ${if (it.third) "✓ taken" else "not yet"}" } + "."
        val active = meds.filter { !it.paused }
        if (active.isNotEmpty()) lines += com.handytools.app.I18n.t("My medicines:\n") + active.joinToString("\n") { "• ${it.name} — ${summary(it)}" }
        return lines.joinToString("\n")
    }
}
