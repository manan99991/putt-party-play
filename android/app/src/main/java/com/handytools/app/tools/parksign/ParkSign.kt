package com.handytools.app.tools.parksign

import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale

/**
 * Can I park here? (twin of iOS Engines/ParkSign.swift). Reads the words on a parking sign (or a stack of them) and
 * answers for right now: yes, no, or yes until a time, with every rule written out plainly. Pure, so it's JVM-tested.
 * Weekdays are 1 = Sunday … 7 = Saturday, like the iPhone.
 */
object ParkSign {

    sealed class Kind {
        object NoStopping : Kind(); object NoStanding : Kind(); object NoParking : Kind(); object TowAway : Kind()
        object Cleaning : Kind(); object Loading : Kind()
        data class Permit(val zone: String?) : Kind()
        data class Limit(val minutes: Int) : Kind()
        /** Disabled badges, buses, taxis, electric cars charging, valet, a fire lane: everyone else may not park. */
        data class Reserved(val w: String) : Kind()
        object Paid : Kind()
        val banned: Boolean get() = this is NoStopping || this is NoStanding || this is NoParking || this is TowAway || this is Cleaning || this is Reserved
        /** A limit and a meter stand on one sign. */
        val shares: Boolean get() = this is Limit || this is Paid
        val words: String get() = when (this) {
            NoStopping -> "No stopping"; NoStanding -> "No standing"; NoParking -> "No parking"; TowAway -> "Tow-away zone"
            Cleaning -> "Street cleaning: no parking"; Loading -> "Loading only"
            is Reserved -> w; Paid -> "Pay to park"
            is Permit -> zone?.let { com.handytools.app.I18n.f("Permit holders only (zone %@)", it) } ?: "Permit holders only"
            is Limit -> if (minutes % 60 == 0) com.handytools.app.I18n.f("%@-hour parking", minutes / 60) else com.handytools.app.I18n.f("%@-minute parking", minutes)
        }
    }

    fun weekday(t: LocalDateTime): Int = t.dayOfWeek.value % 7 + 1

    data class Rule(val kind: Kind, val days: Set<Int> = (1..7).toSet(), val start: Int? = null, val end: Int? = null) {
        fun applies(at: LocalDateTime): Boolean {
            val wd = weekday(at)
            val m = at.hour * 60 + at.minute
            val s = start; val e = end
            if (s == null || e == null) return wd in days
            if (s <= e) return wd in days && m >= s && m < e
            val yesterday = if (wd == 1) 7 else wd - 1
            return (wd in days && m >= s) || (yesterday in days && m < e)
        }
        val plain: String get() {
            var t = kind.words
            t += if (start != null && end != null) ", " + clock(start) + "–" + clock(end) else ", all day"
            if (days != (1..7).toSet()) t += ", " + dayWords(days)
            return t
        }
    }

    sealed class Verdict { object Yes : Verdict(); data class YesUntil(val at: LocalDateTime) : Verdict(); object No : Verdict()
        object PermitOnly : Verdict(); object LoadingOnly : Verdict(); object Unknown : Verdict() }

    data class Answer(val verdict: Verdict, val headline: String, val detail: String, val limitMinutes: Int? = null, val rules: List<Rule>,
                      /** Parking has to be paid for at that time. */ val paid: Boolean = false)

    private val dayNames = mapOf("SUN" to 1, "MON" to 2, "TUE" to 3, "WED" to 4, "THU" to 5, "FRI" to 6, "SAT" to 7)
    private fun day(w: String) = dayNames[w.take(3)]
    private const val D = """(SUN|MON|TUE|WED|THU|FRI|SAT)[A-Z]*\.?"""

    /** "MON-FRI", "MONDAY THRU FRIDAY", "SAT & SUN", "EXCEPT SUNDAY", "DAILY", "SCHOOL DAYS". */
    fun days(s: String): Set<Int>? {
        val u = s.uppercase()
        val out = HashSet<Int>()
        for (m in Regex(D + """\s*(?:-|–|THRU|THROUGH|TO)\s*""" + D).findAll(u)) {
            var i = day(m.groupValues[1]) ?: continue
            val j = day(m.groupValues[2]) ?: continue
            out += i; while (i != j) { i = i % 7 + 1; out += i }
        }
        val ranged = out.toSet()
        for (m in Regex("""\b""" + D + """(?![A-Z])""").findAll(u)) {
            val g = m.groups[1] ?: continue
            val i = day(g.value) ?: continue
            val before = u.substring(maxOf(0, g.range.first - 12), g.range.first)
            if (!before.contains("EXCEPT")) out += i
        }
        if (out.isEmpty() && ranged.isEmpty()) {
            if (u.contains("SCHOOL DAYS")) out += 2..6
            else if (u.contains("EXCEPT") || u.contains("DAILY") || u.contains("EVERY DAY") || u.contains("7 DAYS")) out += 1..7
        }
        val ex = u.indexOf("EXCEPT")
        if (ex >= 0) {
            val after = u.substring(ex + 6)
            for (m in Regex(D).findAll(after)) {
                val i = day(m.groupValues[1]) ?: continue
                if (out.isEmpty()) out += 1..7
                out -= i
            }
            if (after.contains("HOLIDAY") && out.isEmpty()) out += 1..7
        }
        return if (out.isEmpty()) null else out
    }

    /** "7AM-9AM", "8:00 AM TO 6:00 PM", "12-3PM", "NOON - 4PM", "10PM-6AM". Minutes after midnight. */
    fun hours(s: String): Pair<Int, Int>? {
        val u = s.uppercase().replace(".", "").replace("NOON", "12PM").replace("MIDNIGHT", "12AM")
        val m = Regex("""(\d{1,2})(?::(\d{2}))?\s*(AM|PM)?\s*(?:-|–|TO|THRU)\s*(\d{1,2})(?::(\d{2}))?\s*(AM|PM)""").find(u) ?: return ParkWords.hours24(s)
        val h1 = m.groupValues[1].toInt(); val h2 = m.groupValues[4].toInt(); val mer2 = m.groupValues[6]
        if (h1 > 12 || h2 > 12) return null
        val m1 = m.groupValues[2].toIntOrNull() ?: 0; val m2 = m.groupValues[5].toIntOrNull() ?: 0
        fun to24(h: Int, mer: String) = if (mer == "AM") (if (h == 12) 0 else h) else (if (h == 12) 12 else h + 12)
        val end = to24(h2, mer2) * 60 + m2
        val given = m.groupValues[3].ifEmpty { null }
        var mer1 = given ?: mer2
        if (given == null && to24(h1, mer1) * 60 + m1 > end) mer1 = if (mer2 == "PM") "AM" else "PM"
        if (given == null && h1 == 12 && mer2 == "PM") mer1 = "PM"
        return to24(h1, mer1) * 60 + m1 to end
    }

    fun kind(s: String): Kind? {
        val u = s.uppercase()
        if (u.contains("TOW")) return Kind.TowAway
        reserved.firstOrNull { Regex(it.first).containsMatchIn(u) }?.let { return Kind.Reserved(it.second) }
        if (Regex("^(PAY |METERED|PAID PARKING|PARKING METER)").containsMatchIn(u)) return Kind.Paid
        if (u.contains("NO STOPPING") || u.contains("NO STOP ")) return Kind.NoStopping
        if (u.contains("NO STANDING")) return Kind.NoStanding
        if (u.contains("STREET CLEANING") || u.contains("STREET SWEEPING") || u.contains("STREET CLEAN")) return Kind.Cleaning
        if (u.contains("NO PARKING") || u.contains("NO PARK")) return Kind.NoParking
        if (u.contains("LOADING") || u.contains("COMMERCIAL VEHICLES ONLY")) return Kind.Loading
        if (u.contains("PERMIT")) {
            val z = Regex("""(?:ZONE|AREA|DISTRICT)\s*([A-Z0-9]{1,4})""").find(u)?.groupValues?.get(1)
            return Kind.Permit(z)
        }
        Regex("""(\d{1,3})\s*(HOUR|HR|MINUTE|MIN)S?\b""").find(u)?.let {
            val n = it.groupValues[1].toInt()
            return Kind.Limit(if (it.groupValues[2].startsWith("H")) n * 60 else n)
        }
        return null
    }

    val reserved = listOf("DISABLED|HANDICAP|BLUE BADGE" to "Disabled badge holders only", "FIRE LANE" to "Fire lane: no parking", "BUS (STOP|ZONE)" to "Buses only",
        "TAXI" to "Taxis only", "ELECTRIC VEHICLE|EV CHARGING|EV ONLY" to "Electric cars charging only", "VALET" to "Valet only")

    /** Splits the sign into its rules: each starts at a rule word and keeps the times and days written after it. */
    fun rules(text: String): List<Rule> {
        val u = ParkWords.plainEnglish(text).replace("\n", " ")
        val starts = Regex("""(\b(?:DISABLED|HANDICAP\w*) (?:PARKING|PERMIT|PLACARD|BADGE)|BLUE BADGE|FIRE LANE|BUS (?:STOP|ZONE)|TAXI (?:STAND|ZONE|RANK)S?|ELECTRIC VEHICLES?|EV CHARGING|EV ONLY|VALET|PAY (?:AT|BY|HERE|TO)|METERED PARKING|PAID PARKING|PARKING METERS?|(?:MAX(?:IMUM)?(?: STAY)?|LIMIT|PARKING)\s*:?\s*\d{1,3}\s*(?:HOUR|HR|MINUTE|MIN)S?\b|TOW[- ]?AWAY|NO STOPPING|NO STANDING|NO PARKING|STREET (?:CLEANING|SWEEPING)|LOADING ZONE|COMMERCIAL VEHICLES ONLY|PERMIT (?:PARKING|ONLY|HOLDERS)|\d{1,3}\s*(?:HOUR|HR|MINUTE|MIN)S?\s*(?:FREE )?(?:PARKING|LIMIT|METERS?|MAX))""")
        val ms = starts.findAll(u).toList()
        val out = ArrayList<Rule>()
        var carry: Kind? = null   // "TOW-AWAY" printed above "NO STOPPING 7AM-9AM": one rule, the stricter name
        for ((i, m) in ms.withIndex()) {
            val endIdx = if (i + 1 < ms.size) ms[i + 1].range.first else u.length
            val chunk = u.substring(m.range.first, endIdx)
            var k = kind(m.value) ?: continue
            if (k is Kind.Permit) k = kind(chunk) ?: k
            val rest = u.substring(m.range.last + 1, endIdx)
            val bare = hours(rest) == null && days(rest) == null && !rest.contains("ANYTIME") && !rest.contains("ALL TIMES")
            if (bare && i + 1 < ms.size && rest.trim().length < 12 && k.banned) {
                carry = if (carry == Kind.TowAway || k == Kind.TowAway) Kind.TowAway else k; continue
            }
            val c = carry
            if (c != null && k.banned) k = if (c == Kind.TowAway) Kind.TowAway else k
            carry = null
            // "TOW-AWAY ZONE" or "STREET CLEANING" with no times of its own, below a ban: it says what happens then or why, not another rule.
            if ((k == Kind.TowAway || k == Kind.Cleaning) && bare && out.lastOrNull()?.kind?.banned == true) continue
            val h = hours(chunk)
            var rule = Rule(k, days(chunk) ?: (1..7).toSet(), h?.first, h?.second)
            // "2 HOUR PARKING 9AM-6PM · PAY AT METER": the times are said once, for both.
            val l = out.lastOrNull()
            if (bare && l != null && l.kind.shares && k.shares) rule = rule.copy(days = l.days, start = l.start, end = l.end)
            out += rule
        }
        carry?.let { out += Rule(it) }
        return out
    }

    fun answer(text: String, now: LocalDateTime = LocalDateTime.now()): Answer {
        val rs = rules(text)
        if (rs.isEmpty()) return Answer(Verdict.Unknown, "I couldn't read a parking rule", "Get closer so the sign fills the photo, and keep it straight.", rules = emptyList())
        val active = rs.filter { it.applies(now) }
        active.firstOrNull { it.kind.banned }?.let { b ->
            val until = endTime(b, now)
            return Answer(Verdict.No, "No, not now", until?.let { com.handytools.app.I18n.f("%@. Allowed again at %@.", b.plain, clock(it, now)) } ?: (b.plain + "."), rules = rs)
        }
        active.firstOrNull { it.kind is Kind.Permit }?.let { p ->
            val until = endTime(p, now)
            return Answer(Verdict.PermitOnly, "Only with a permit", until?.let { com.handytools.app.I18n.f("%@. Open to everyone at %@.", p.plain, clock(it, now)) } ?: (p.plain + "."), rules = rs)
        }
        active.firstOrNull { it.kind == Kind.Loading }?.let { return Answer(Verdict.LoadingOnly, "Only for loading", it.plain + ".", rules = rs) }
        val paid = active.any { it.kind == Kind.Paid }
        var limit: Int? = null
        var cut: LocalDateTime? = null
        active.firstOrNull { it.kind is Kind.Limit }?.let { lim ->
            val m = (lim.kind as Kind.Limit).minutes
            limit = m; cut = now.plusMinutes(m.toLong())
            val e = endTime(lim, now)
            if (e != null && e.isBefore(cut)) { cut = null; limit = null }   // the limit ends first: no limit after that
        }
        val nextBan = rs.filter { it.kind.banned || it.kind is Kind.Permit }.mapNotNull { nextStart(it, now) }.minOrNull()
        if (nextBan != null && nextBan.isBefore(now.plusHours(24))) { val c = cut; if (c == null || nextBan.isBefore(c)) cut = nextBan }
        val c = cut
        if (c != null) {
            val m = limit
            val why = when { m == null -> "Until a restriction starts"; m % 60 != 0 -> com.handytools.app.I18n.f("Up to %@ minutes", m); m == 60 -> "Up to 1 hour"; else -> com.handytools.app.I18n.f("Up to %@ hours", m / 60) }
            return Answer(Verdict.YesUntil(c), com.handytools.app.I18n.f("Yes, until %@", clock(c, now)), "$why.", m, rs, paid)
        }
        return Answer(Verdict.Yes, "Yes, you can park", if (paid) "Pay to park." else "None of these rules apply right now.", rules = rs, paid = paid)
    }

    /** When an active rule stops applying (same day, or next morning for overnight rules). */
    fun endTime(r: Rule, now: LocalDateTime): LocalDateTime? {
        val e = r.end
        if (e == null) {
            var d = now.toLocalDate().atStartOfDay()
            repeat(7) { d = d.plusDays(1); if (weekday(d) !in r.days) return d }
            return null
        }
        var at = now.withHour(e / 60).withMinute(e % 60).withSecond(0).withNano(0)
        if (!at.isAfter(now)) at = at.plusDays(1)
        return at
    }

    /** When a rule next starts after `now`, looking up to a week ahead. */
    fun nextStart(r: Rule, now: LocalDateTime): LocalDateTime? {
        for (off in 0 until 8) {
            val day = now.toLocalDate().plusDays(off.toLong()).atStartOfDay()
            if (weekday(day) !in r.days) continue
            val at = r.start?.let { day.withHour(it / 60).withMinute(it % 60) } ?: day
            if (at.isAfter(now)) return at
        }
        return null
    }

    fun clock(minutes: Int): String {
        val h = (minutes / 60) % 24; val m = minutes % 60
        val h12 = if (h % 12 == 0) 12 else h % 12
        val ap = if (h < 12) "AM" else "PM"
        return if (m == 0) "$h12 $ap" else String.format(Locale.US, "%d:%02d %s", h12, m, ap)
    }

    fun clock(d: LocalDateTime, now: LocalDateTime): String {
        val s = clock(d.hour * 60 + d.minute)
        return if (d.toLocalDate() == now.toLocalDate()) s else s + " " + d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
    }

    fun dayWords(d: Set<Int>): String {
        val n = listOf("", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        return when (d) { (2..6).toSet() -> com.handytools.app.I18n.t("Mon–Fri"); (2..7).toSet() -> com.handytools.app.I18n.t("Mon–Sat"); setOf(1, 7) -> com.handytools.app.I18n.t("Sat & Sun"); else -> d.sorted().joinToString(", ") { n[it] } }
    }
}
