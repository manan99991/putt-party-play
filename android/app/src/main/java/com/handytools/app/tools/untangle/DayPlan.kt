package com.handytools.app.tools.untangle

import com.handytools.app.tools.health.HealthTools
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Plan My Day (the iPhone's UntanglePlan, ported 14 Dec): whatever the person dumps ("Shower, groceries, office work,
 * not feeling well") becomes a real plan — it reads the situation (unwell? low energy? stuck in bed? short on time?),
 * orders the steps so the day gets easier as it goes, times each one (travel included), adds rests when energy is low,
 * says why each step sits where it does and how it'll feel when it's done, then keeps up: Done / more time / skip
 * re-times everything after. Pure and deterministic, so a JVM test holds it.
 */
object DayPlan {
    enum class Kind(val placeQuery: String? = null) {
        CARE, GET_UP, HYGIENE, FOOD, GROCERIES("grocery store"), PHARMACY("pharmacy"), ERRAND, WORK, CHORES, CALL, EXERCISE, APPOINTMENT, OTHER;
        val needsTrip get() = this == GROCERIES || this == PHARMACY || this == ERRAND || this == APPOINTMENT
        val icon get() = when (this) {
            CARE -> if (HealthTools.ON) "💗" else "☕"; GET_UP -> "🌅"; HYGIENE -> "🚿"; FOOD -> "🍽"; GROCERIES -> "🛒"; PHARMACY -> if (HealthTools.ON) "💊" else "🛍"; ERRAND -> "🛍"; WORK -> "💻"
            CHORES -> "🏠"; CALL -> "📞"; EXERCISE -> "🚶"; APPOINTMENT -> "📅"; OTHER -> "✓"
        }
    }
    enum class Detail(val title: String) { QUICK("Quick & light"), BALANCED("Balanced"), DETAILED("Detailed") }
    enum class Energy(val title: String) { LOW("Low energy"), NORMAL("Normal"), HIGH("Full of energy") }
    enum class Status { TODO, DOING, DONE, SKIPPED }

    data class Step(
        val id: String = UUID.randomUUID().toString(), val title: String, val kind: Kind, val minutes: Int, val tripMinutes: Int = 0,
        val why: String = "", val feel: String = "", val substeps: List<String> = emptyList(), val items: List<String> = emptyList(),
        val isRest: Boolean = false, val fixedAt: LocalDateTime? = null, val start: LocalDateTime = LocalDateTime.MIN, val status: Status = Status.TODO,
    ) {
        val totalMinutes get() = minutes + tripMinutes
        val end: LocalDateTime get() = start.plusMinutes(totalMinutes.toLong())
    }

    data class Situation(val unwell: Boolean = false, val lowEnergy: Boolean = false, val stuckInBed: Boolean = false, val shortOnTime: Boolean = false) {
        val energy get() = if (lowEnergy || unwell) Energy.LOW else Energy.NORMAL
    }

    data class Plan(val steps: List<Step>, val situation: Situation, val detail: Detail, val energy: Energy, val startAt: LocalDateTime,
                    val encouragement: String, val careNote: String?) {
        val finishAt: LocalDateTime get() = steps.lastOrNull { it.status != Status.SKIPPED }?.end ?: startAt
        val totalMinutes get() = steps.filter { it.status != Status.SKIPPED }.sumOf { it.totalMinutes }
        val remaining get() = steps.filter { it.status == Status.TODO || it.status == Status.DOING }
        val progress: Double get() {
            val real = steps.filter { !it.isRest && it.status != Status.SKIPPED }
            return if (real.isEmpty()) 0.0 else real.count { it.status == Status.DONE }.toDouble() / real.size
        }
    }

    private val unwellWords = listOf("not feeling well", "not well", "sick", "unwell", "ill", "fever", "cold", "flu", "headache", "migraine", "cough",
        "sore throat", "nausea", "throwing up", "stomach", "pain", "hurts", "under the weather")
    private val lowWords = listOf("tired", "exhausted", "no energy", "drained", "lazy", "can't be bothered", "unmotivated", "overwhelmed", "low",
        "burnt out", "burned out", "sleepy", "don't feel like")
    private val bedWords = listOf("get out of bed", "can't get up", "cant get up", "in bed", "stay in bed", "still in bed", "get up")
    private val rushWords = listOf("asap", "hurry", "rush", "only have", "short on time", "quick", "in an hour", "before work")

    /** Whole-word / whole-phrase match, so "low" doesn't fire on "follow" and "ill" not on "pillow". */
    fun has(text: String, words: List<String>): Boolean {
        val l = " " + text.lowercase().replace("’", "'") + " "
        return words.any { w -> Regex("(?<![a-z])" + Regex.escape(w) + "(?![a-z])").containsMatchIn(l) }
    }

    fun isStateLine(s: String): Boolean {
        val states = unwellWords + lowWords + bedWords + listOf("feeling", "i feel", "feel awful", "feel terrible", "feel rough", "feel bad", "feel like crap", "mood", "awful", "terrible")
        val taskVerbs = listOf("buy", "get", "pick up", "call", "book", "clean", "finish", "send", "pay", "shower", "cook", "go to", "take", "make", "do")
        val words = s.lowercase().split(' ').count { it.isNotEmpty() }
        if (has(s, bedWords) && words <= 7) return true
        return has(s, states) && !has(s, taskVerbs) && words <= 9
    }

    /** Without the health tools, "not feeling well" only makes the day lighter, like "tired": no care step, no shopping for it, no advice. */
    fun situation(text: String) = if (HealthTools.ON) Situation(has(text, unwellWords), has(text, lowWords), has(text, bedWords), has(text, rushWords))
        else Situation(false, has(text, lowWords) || has(text, unwellWords), has(text, bedWords), has(text, rushWords))

    fun kind(task: String): Kind {
        fun any(ws: List<String>) = has(task, ws)
        return when {
            any(listOf("pharmacy", "medicine", "medication", "meds", "prescription", "tylenol", "ibuprofen", "advil", "chemist", "cvs", "walgreens")) -> if (HealthTools.ON) Kind.PHARMACY else Kind.ERRAND
            any(listOf("grocery", "groceries", "supermarket", "milk", "eggs", "bread", "vegetables", "costco", "walmart", "trader joe", "aldi", "food shopping", "shopping list", "fruit", "veggies")) -> Kind.GROCERIES
            any(listOf("shower", "bath", "bathe", "brush teeth", "get dressed", "shave", "wash hair", "skincare")) -> Kind.HYGIENE
            any(listOf("breakfast", "lunch", "dinner", "cook", "cooking", "eat", "meal", "meals", "snack")) -> Kind.FOOD
            any(listOf("office", "work", "email", "emails", "report", "meeting prep", "deck", "presentation", "deadline", "project", "homework", "study")) -> Kind.WORK
            any(listOf("clean", "cleaning", "laundry", "dishes", "vacuum", "tidy", "trash", "bins", "declutter", "organize")) -> Kind.CHORES
            any(listOf("call", "phone", "ring", "text", "reply to")) -> Kind.CALL
            any(listOf("gym", "walk", "run", "workout", "running", "yoga", "stretch", "exercise")) -> Kind.EXERCISE
            any(listOf("doctor", "dentist", "appointment", "clinic", "vet", "haircut", "bank", "post office", "dmv")) -> Kind.APPOINTMENT
            any(listOf("buy", "pick up", "return", "drop off", "store", "mall", "errand", "errands", "shop", "shopping")) -> Kind.ERRAND
            else -> Kind.OTHER
        }
    }

    /** A dump into jobs: lines, commas, sentences, "then / also / but", "and" before a new job (the iPhone's ThinkingEngine.split). */
    fun split(dump: String): List<String> {
        var pieces = dump.replace("’", "'").split('\n', '\r').flatMap { it.split(',', ';') }
        pieces = pieces.flatMap { p ->
            p.replace(Regex("""(?<!\b(?:dr|mr|mrs|ms|st|vs|etc|e\.g|i\.e|no|jr|sr|a\.m|p\.m))([.!?])\s+(?=\S)""", RegexOption.IGNORE_CASE), "$1\u001F").split('\u001F')
        }
        pieces = pieces.flatMap { it.replace(Regex("""\s+(?:but|and then|then|also|plus)\s+""", RegexOption.IGNORE_CASE), "\u001F").split('\u001F') }
        val verbs = "pay|reply|respond|call|ring|phone|text|email|e-mail|message|book|clean|finish|send|go|get|pick|take|make|do|fix|return|renew|write|check|schedule|wash|walk|cook|order|cancel|file|submit|buy|drop|post|mail|tidy|vacuum|water|feed|study|read|prepare|prep|print|sign|update|start|sort|change|charge|collect|visit|meet|see|plan|organi[sz]e|answer|follow"
        pieces = pieces.flatMap { it.replace(Regex("""\s+and\s+(?=(?:also\s+)?(?:$verbs)\b)""", RegexOption.IGNORE_CASE), "\u001F").split('\u001F') }
        return pieces.map { p ->
            var t = p.trim().trim('.', '!', '?')
            t = t.replace(Regex("""^(?:and\s+|so\s+|oh\s+and\s+)?(?:i\s+)?(?:still\s+|really\s+|also\s+)?(?:need to|needs to|have to|has to|gotta|got to|should|must|want to|wanna|ought to|remember to|don't forget to|dont forget to|i'll|i will)\s+""", RegexOption.IGNORE_CASE), "")
            t.trim()
        }.filter { it.isNotEmpty() && !isFiller(it) }
    }

    fun isFiller(s: String): Boolean = Regex("""^(?:ugh+|argh+|ok(?:ay)?|so|hmm+|help|lol|idk|(?:there's\s+|i\s+have\s+|got\s+)?(?:so much|too much|a lot|lots|loads|tons)(?:\s+(?:of\s+stuff|of\s+things))?(?:\s+to\s+do|\s+on\s+my\s+plate)?|where (?:do|should) i (?:even )?start|(?:my )?to ?do(?: list)?(?: today)?|today|things to do)$""")
        .matches(s.lowercase().trim())

    /** Like split, but a line with a list colon ("groceries: milk, eggs") stays one task. */
    fun splitKeepingLists(text: String): List<String> = text.split('\n', '\r').flatMap { l ->
        if (Regex("""(?<!\d):|:(?!\d)""").containsMatchIn(l)) listOf(l) else split(l)
    }.map { it.trim() }.filter { it.isNotEmpty() }

    /** Items in "groceries: milk, eggs" / "buy milk and eggs". */
    fun items(task: String): List<String> {
        var t = task
        val c = t.indexOf(':')
        if (c >= 0) t = t.substring(c + 1)
        else { val m = Regex("""\b(buy|get|pick up)\b""", RegexOption.IGNORE_CASE).find(t) ?: return emptyList(); t = t.substring(m.range.last + 1) }
        return t.replace(" and ", ",").split(',', ';', '/').map { it.trim { ch -> ch.isWhitespace() || !ch.isLetterOrDigit() } }.filter { it.isNotEmpty() && it.length < 40 }
    }

    fun make(text: String, detail: Detail = Detail.BALANCED, energyOverride: Energy? = null, start: LocalDateTime, tripMinutes: Int = 15): Plan {
        val sit = situation(text)
        val energy = energyOverride ?: sit.energy
        var lines = splitKeepingLists(text).filter { !isStateLine(it) }
        if (lines.isEmpty() && text.isNotBlank() && !isStateLine(text)) lines = listOf(text)
        var steps = lines.map { line ->
            val k = kind(line)
            Step(title = tidy(line), kind = k, minutes = length(line) ?: minutes(k, detail, energy), feel = feel(k), substeps = substeps(k), items = items(line),
                tripMinutes = if (k.needsTrip) tripMinutes * 2 else 0, fixedAt = clock(line, start))
        }.toMutableList()
        if (HealthTools.ON && sit.unwell) {
            steps.add(0, Step(title = "Rest, water and something light to eat", kind = Kind.CARE, minutes = if (energy == Energy.LOW) 20 else 15,
                why = com.handytools.app.I18n.t("Your body's asking for it — everything after goes easier on a little fuel."), feel = "A bit steadier, and ready for the next small thing.",
                substeps = listOf("A full glass of water", "Something light — toast, fruit, soup", "Sit or lie down for a few minutes")))
            if (steps.none { it.kind == Kind.PHARMACY }) {
                val g = steps.indexOfFirst { it.kind == Kind.GROCERIES || it.kind == Kind.ERRAND }
                if (g >= 0) {
                    val s = steps[g]
                    steps[g] = s.copy(substeps = s.substeps + "While you're out: the pharmacy aisle for anything you need",
                        items = if (s.items.any { it.lowercase().contains("medicine") }) s.items else s.items + "Anything from the pharmacy aisle")
                }
            }
        }
        if (sit.stuckInBed || (energy == Energy.LOW && steps.isNotEmpty())) {
            steps.add(0, Step(title = "Two-minute start", kind = Kind.GET_UP, minutes = 2, why = "The hardest part is the first move — this one is tiny on purpose.",
                feel = "You're up. That was the hardest step of the day.",
                substeps = listOf("Sit up and put your feet on the floor", "Open the curtains — let light in", if (HealthTools.ON) "Three slow breaths" else "Drink some water", "Stand up and stretch your arms up once")))
        }
        steps = order(steps, energy).toMutableList()
        for (i in steps.indices) if (steps[i].why.isEmpty()) steps[i] = steps[i].copy(why = why(steps[i], i, energy))
        var all = withRests(steps.filter { it.fixedAt == null }, energy) + steps.filter { it.fixedAt != null }
        if (detail == Detail.QUICK) all = all.map { it.copy(substeps = emptyList()) }
        if (detail == Detail.BALANCED) all = all.map { it.copy(substeps = it.substeps.take(2)) }
        val plan = Plan(all, sit, detail, energy, start, encouragement(sit, energy, all.count { !it.isRest }), if (HealthTools.ON && sit.unwell) CARE_NOTE else null)
        return retime(plan, start)
    }

    fun order(steps: List<Step>, energy: Energy): List<Step> {
        val rank: Map<Kind, Int> = if (energy == Energy.LOW)
            mapOf(Kind.GET_UP to 0, Kind.CARE to 1, Kind.HYGIENE to 2, Kind.FOOD to 3, Kind.PHARMACY to 4, Kind.GROCERIES to 5, Kind.ERRAND to 6, Kind.APPOINTMENT to 6,
                Kind.CALL to 7, Kind.WORK to 8, Kind.CHORES to 9, Kind.EXERCISE to 10, Kind.OTHER to 9)
        else mapOf(Kind.GET_UP to 0, Kind.CARE to 1, Kind.HYGIENE to 2, Kind.FOOD to 3, Kind.APPOINTMENT to 4, Kind.WORK to 5, Kind.CALL to 6, Kind.PHARMACY to 7,
            Kind.GROCERIES to 8, Kind.ERRAND to 8, Kind.CHORES to 9, Kind.EXERCISE to 10, Kind.OTHER to 9)
        val out = steps.withIndex().sortedWith(compareBy({ rank[it.value.kind] ?: 9 }, { it.index })).map { it.value }.toMutableList()
        for (i in out.indices) {
            if (i + 1 < out.size && out[i].kind.needsTrip && out[i + 1].kind.needsTrip && out[i].fixedAt == null && out[i + 1].fixedAt == null) {
                val legs = out[i].tripMinutes / 2
                out[i] = out[i].copy(tripMinutes = legs)
                out[i + 1] = out[i + 1].copy(tripMinutes = max(legs, out[i + 1].tripMinutes / 2), why = "Right after the last stop — one trip instead of two.")
            }
        }
        return out
    }

    fun withRests(steps: List<Step>, energy: Energy): List<Step> {
        if (energy != Energy.LOW || steps.size <= 2) return steps
        val out = ArrayList<Step>()
        steps.forEachIndexed { i, s ->
            out.add(s)
            val n = steps.getOrNull(i + 1)
            if (n != null && s.kind != Kind.GET_UP && (s.totalMinutes >= 15 || n.kind.needsTrip))
                out.add(Step(title = "Short rest", kind = Kind.CARE, minutes = 10, why = "Pacing yourself is how the whole list gets done.", feel = "Recharged for the next one.", isRest = true))
        }
        return out
    }

    /** Every start time from [now]; a step with its own time starts then, the others fill around it. */
    fun retime(plan: Plan, now: LocalDateTime): Plan {
        val active = plan.steps.filter { it.status == Status.TODO || it.status == Status.DOING }
        if (active.none { it.fixedAt != null }) {
            var t = now
            return plan.copy(steps = plan.steps.map { s -> if (s.status == Status.TODO || s.status == Status.DOING) { val n = s.copy(start = t); t = n.end; n } else s })
        }
        val flex = active.filter { it.fixedAt == null }.toMutableList()
        val fixed = active.filter { it.fixedAt != null }.sortedBy { it.fixedAt }
        val placed = ArrayList<Step>()
        var t = now
        for (f0 in fixed) {
            val lead = if (f0.kind.needsTrip) f0.tripMinutes / 2 else 0
            val want = f0.fixedAt!!.minusMinutes(lead.toLong())
            while (flex.isNotEmpty() && !t.plusMinutes(flex[0].totalMinutes.toLong()).isAfter(want)) {
                val q = flex.removeAt(0).copy(start = t); t = q.end; placed.add(q)
            }
            val f = f0.copy(start = if (t.isAfter(want)) t else want); t = f.end; placed.add(f)
        }
        for (q0 in flex) { val q = q0.copy(start = t); t = q.end; placed.add(q) }
        return plan.copy(steps = plan.steps.filter { it.status == Status.DONE || it.status == Status.SKIPPED } + placed)
    }

    /** "at 2pm", "2:30 p.m.", "at 14:00", "at noon" → the next such moment at or after [start]. A bare "at 2" isn't pinned. */
    fun clock(line: String, start: LocalDateTime): LocalDateTime? {
        val l = line.lowercase()
        var h: Int? = null; var m = 0
        if (Regex("""\b(at )?noon\b""").containsMatchIn(l)) h = 12
        else if (Regex("""\bat midnight\b""").containsMatchIn(l)) h = 0
        else {
            val ap = Regex("""\b(\d{1,2})(?::(\d{2}))?\s*(a\.?m\.?|p\.?m\.?)(?![a-z])""").find(l)
            if (ap != null) {
                val nums = ap.value.split(Regex("\\D+")).filter { it.isNotEmpty() }.map { it.toInt() }
                val hh = nums.firstOrNull() ?: return null
                if (hh !in 1..12) return null
                m = if (nums.size > 1) nums[1] else 0
                h = hh % 12 + if (ap.value.contains("p")) 12 else 0
            } else {
                val hm = Regex("""\bat (\d{1,2}):(\d{2})\b""").find(l)
                if (hm != null) {
                    val a = hm.groupValues[1].toInt(); val b = hm.groupValues[2].toInt()
                    if (a !in 0..23) return null
                    h = a; m = b
                }
            }
        }
        val hour = h ?: return null
        if (m !in 0..59) return null
        var d = start.withHour(hour).withMinute(m).withSecond(0).withNano(0)
        if (d.isBefore(start.minusMinutes(1))) d = d.plusDays(1)
        return d
    }

    /** "45 min", "2 hours", "1h 30m", "half an hour" in a line: how long it takes. "In 20 minutes" and "every hour" aren't lengths. Pure. */
    fun length(line: String): Int? {
        val l = line.lowercase(); fun has(p: String) = Regex(p).containsMatchIn(l)
        if (has("""\b(in|within|every) (an?|\d+) ?(h|hr|hour|m|min|minute)s?\b""")) return null
        if (has("""\bhalf an hour\b""")) return 30
        if (has("""\b(an|one) hour and a half\b""")) return 90
        if (has("""\b(for )?an hour\b""")) return 60
        val m = Regex("""\b(\d+(?:[.,]5)?)\s?(?:h|hrs?|hours?)(?:\s?(?:and )?(\d{1,2})\s?(?:m|min|mins|minutes)?)?\b|\b(\d{1,3})\s?(?:m|min|mins|minutes)\b""").find(l) ?: return null
        val part = m.value; val nums = part.replace(',', '.').split(Regex("[^0-9.]+")).filter { it.isNotEmpty() && it != "." }.mapNotNull { it.toDoubleOrNull() }
        val a = nums.firstOrNull() ?: return null
        val mins = if (Regex("""\d\s?h""").containsMatchIn(part)) (a * 60 + (nums.getOrNull(1) ?: 0.0)).toInt() else a.toInt()
        return if (mins in 1..720) mins else null
    }
    /** How long a step takes, set by hand (5 minutes to 12 hours); what comes after moves along. */
    fun setLength(p: Plan, id: String, minutes: Int): Plan {
        if (p.steps.none { it.id == id }) return p
        val q = p.copy(steps = p.steps.map { if (it.id == id) it.copy(minutes = minutes.coerceIn(5, 720)) else it })
        return retime(q, q.remaining.minOfOrNull { it.start } ?: q.startAt)
    }
    /** The step a "−" or "+" gives: 5 minutes, 15 above an hour. */
    fun nudge(minutes: Int, more: Boolean): Int = if (more) minutes + if (minutes >= 60) 15 else 5 else minutes - if (minutes > 60) 15 else 5
    /** Minutes with nothing planned before a step (shown when 10 or more). */
    fun free(before: Step, p: Plan): Int? {
        val i = p.steps.indexOfFirst { it.id == before.id }
        if (i <= 0 || p.steps[i].status == Status.SKIPPED) return null
        val was = p.steps.take(i).lastOrNull { it.status != Status.SKIPPED && it.status != Status.DONE } ?: return null
        val m = java.time.Duration.between(was.end, before.start).toMinutes().toInt(); return if (m >= 10) m else null
    }
    /** What goes into the calendar: every step still to do, at its time. Rests stay out. */
    fun events(p: Plan): List<Triple<String, Pair<LocalDateTime, LocalDateTime>, String>> =
        p.remaining.filter { !it.isRest }.map { Triple(it.title, it.start to it.end, it.items.joinToString("\n") { i -> "• $i" }) }

    fun markDone(p: Plan, id: String, now: LocalDateTime) = retime(p.copy(steps = p.steps.map { if (it.id == id) it.copy(status = Status.DONE) else it }), now)
    fun skip(p: Plan, id: String, now: LocalDateTime) = retime(p.copy(steps = p.steps.map { if (it.id == id) it.copy(status = Status.SKIPPED) else it }), now)
    fun extend(p: Plan, id: String, by: Int, now: LocalDateTime): Plan {
        val s = p.steps.firstOrNull { it.id == id } ?: return p
        val from = if (now.isBefore(s.start)) now else s.start
        return retime(p.copy(steps = p.steps.map { if (it.id == id) it.copy(minutes = it.minutes + by, status = Status.DOING) else it }), from)
    }
    fun move(p: Plan, id: String, up: Boolean, now: LocalDateTime): Plan {
        val l = p.steps.toMutableList(); val i = l.indexOfFirst { it.id == id }
        val j = if (up) i - 1 else i + 1
        if (i < 0 || j !in l.indices) return p
        val x = l[i]; l[i] = l[j]; l[j] = x
        return retime(p.copy(steps = l), now)
    }

    /** Dragged [by] places (minus: up). A step at a fixed time stays where it is, and the others go round it. Pure. */
    fun drag(p: Plan, id: String, by: Int, now: LocalDateTime): Plan {
        var out = p; val dir = by > 0
        repeat(kotlin.math.abs(by)) {
            val l = out.steps; val i = l.indexOfFirst { it.id == id }; if (i < 0 || l[i].fixedAt != null) return out
            var j = if (dir) i + 1 else i - 1
            while (j in l.indices && l[j].fixedAt != null) j += if (dir) 1 else -1
            if (j !in l.indices) return out
            val m = l.toMutableList(); val x = m.removeAt(i); m.add(j, x); out = retime(out.copy(steps = m), now)
        }
        return out
    }

    fun tidy(s: String): String {
        val t = s.trim { it.isWhitespace() || it in ".,;-•" }
        return if (t.isEmpty()) t else t[0].uppercaseChar() + t.substring(1)
    }

    fun minutes(k: Kind, detail: Detail, energy: Energy): Int {
        val base = mapOf(Kind.CARE to 15, Kind.GET_UP to 2, Kind.HYGIENE to 15, Kind.FOOD to 20, Kind.GROCERIES to 35, Kind.PHARMACY to 15, Kind.ERRAND to 25,
            Kind.WORK to 60, Kind.CHORES to 25, Kind.CALL to 10, Kind.EXERCISE to 30, Kind.APPOINTMENT to 45, Kind.OTHER to 20)
        var m = (base[k] ?: 20).toDouble()
        if (energy == Energy.LOW && (k == Kind.WORK || k == Kind.CHORES || k == Kind.EXERCISE)) m *= 0.75
        if (detail == Detail.QUICK) m *= 0.85
        return max(2, (m / 5).roundToInt() * 5)
    }

    fun feel(k: Kind): String = when (k) {
        Kind.CARE -> "A bit steadier, and ready for the next small thing."
        Kind.GET_UP -> "You're up. That was the hardest step of the day."
        Kind.HYGIENE -> "Fresh and more like yourself — this one lifts the whole day."
        Kind.FOOD -> "Fuelled. Focus comes back after you eat."
        Kind.GROCERIES -> "Fridge stocked — one less thing on your mind all week."
        Kind.PHARMACY -> if (HealthTools.ON) com.handytools.app.I18n.t("You've got what you need to feel better.") else "Done and off the list."
        Kind.ERRAND -> "Done and off the list."
        Kind.WORK -> "The work weight is lighter, and you can stop thinking about it."
        Kind.CHORES -> "A calmer space — you'll notice it every time you walk in."
        Kind.CALL -> "That's off your mind."
        Kind.EXERCISE -> "Clearer head and more energy, even after a short one."
        Kind.APPOINTMENT -> "Handled."
        Kind.OTHER -> "One more thing done."
    }

    fun substeps(k: Kind): List<String> = when (k) {
        Kind.HYGIENE -> listOf(if (HealthTools.ON) "Warm water, not hot, if you're unwell" else "Put a towel within reach", "Clean, comfy clothes after", "Drink a glass of water")
        Kind.GROCERIES -> listOf("Check the fridge and write the list first", "Go to the nearest store — the map button shows them", if (HealthTools.ON) "Easy foods if you're unwell: soup, fruit, crackers, tea" else "Bring bags, and something cold for the frozen things")
        Kind.PHARMACY -> if (!HealthTools.ON) emptyList() else listOf("Ask the pharmacist what suits your symptoms", "Check what you already have at home first")
        Kind.WORK -> listOf("Pick the ONE thing that matters most today", "Phone face-down, start a focus timer", "Stop at a natural break and note where you left off")
        Kind.CHORES -> listOf("Set a timer — stop when it rings", "Start with the spot you see most")
        Kind.FOOD -> listOf("Keep it simple", "Water with it")
        Kind.CALL -> listOf("Jot the one thing you need from the call")
        Kind.EXERCISE -> listOf("Easy pace — a short walk counts")
        Kind.APPOINTMENT -> listOf("Bring ID, card and anything they asked for", "Leave 10 minutes early")
        else -> emptyList()
    }

    fun why(s: Step, index: Int, energy: Energy): String = when (s.kind) {
        Kind.GET_UP -> "The hardest part is the first move — this one is tiny on purpose."
        Kind.CARE -> "Your body first — everything after goes easier."
        Kind.HYGIENE -> if (index <= 2) "A shower early resets how you feel for everything after it." else "A reset before the next stretch."
        Kind.FOOD -> "Eat before the bigger tasks so your energy holds."
        Kind.GROCERIES, Kind.PHARMACY, Kind.ERRAND -> if (energy == Energy.LOW) "Go while you still have the energy — and get it done in one trip." else "One trip, at a time stores are open and calm."
        Kind.WORK -> if (energy == Energy.LOW) "Once the basics are done, your head is clearer for work. A shorter block — it still counts." else "Your best focus block, with the small stuff out of the way first."
        Kind.CHORES -> "Lighter task for when energy dips."
        Kind.CALL -> "Quick win between bigger tasks."
        Kind.EXERCISE -> "Leaves you with more energy for the evening."
        Kind.APPOINTMENT -> "Fixed time — the rest fits around it."
        Kind.OTHER -> "Fits here without blocking anything else."
    }

    fun encouragement(s: Situation, energy: Energy, count: Int): String = when {
        HealthTools.ON && s.unwell -> com.handytools.app.I18n.t("You don't have to do it all at full speed today. Small steps, rest in between — doing it gently still gets it done.")
        s.stuckInBed -> "Just the two-minute start. Nothing else yet. Once you're up, the next step is waiting and it's small."
        energy == Energy.LOW -> com.handytools.app.I18n.f("Low days count too. %@ small steps, one at a time — you only ever have to do the next one.", count)
        s.shortOnTime -> "Tight on time, so it's ordered for speed — the must-dos first."
        else -> com.handytools.app.I18n.f("%@ steps, in the order that makes the rest easier. Start with the first one and let the plan carry you.", count)
    }

    const val CARE_NOTE = "Not a diagnosis. Call your doctor or go to urgent care if you have trouble breathing, chest pain, a high fever that won't come down, you can't keep fluids down, or you're getting worse or not better after a few days. In an emergency, call your local emergency number."

    fun text(p: Plan): String {
        val tf = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        val lines = arrayListOf(com.handytools.app.I18n.t("My plan · %@").substringBefore("%@") + (if (p.totalMinutes / 60 > 0) "${p.totalMinutes / 60}h " else "") + com.handytools.app.I18n.f("%@m · done by %@", p.totalMinutes % 60, tf.format(p.finishAt)), "")
        for (s in p.steps.filter { it.status != Status.SKIPPED }) {
            lines.add((if (s.status == Status.DONE) "✓" else "○") + " ${tf.format(s.start)}  ${s.title} — ${s.totalMinutes} min" + if (s.tripMinutes > 0) " incl. travel" else "")
            s.items.forEach { lines.add("     • $it") }
        }
        return lines.joinToString("\n")
    }

    /** "45 min", "2h", "2h 5m" — the page's way (the iPhone's UntangleView.duration). */
    fun duration(m: Int) = if (m >= 60) "${m / 60}h" + (if (m % 60 > 0) " ${m % 60}m" else "") else "$m min"
    /** "45 min", "2 h", "1 h 35 min" — the picture's way (UntanglePlanCard.duration). */
    fun cardDuration(m: Int) = if (m < 60) "$m min" else if (m % 60 == 0) "${m / 60} h" else "${m / 60} h ${m % 60} min"

    /** startIn's value for "Tomorrow, 8 AM". Late at night (9 PM to 4 AM) the plan is for tomorrow morning. */
    const val TOMORROW = -1
    fun isLate(now: LocalDateTime) = now.hour >= 21 || now.hour < 4
    fun startDate(startIn: Int, now: LocalDateTime): LocalDateTime {
        if (startIn != TOMORROW) return now.plusMinutes(startIn.toLong())
        val day = if (now.hour < 4) now.toLocalDate() else now.toLocalDate().plusDays(1)
        return day.atTime(8, 0)
    }

    /** The plan's steps still to do as calendar events with an alert as each starts (Android's stand-in for the
     *  iPhone's "Add the plan to Reminders, with alerts": every calendar app reads it). Pure. */
    fun ics(p: Plan, stamp: LocalDateTime): String {
        val f = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
        fun esc(t: String) = t.replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replace("\n", "\\n")
        val sb = StringBuilder("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Tenzy//Plan My Day//EN\r\n")
        for (s in p.steps.filter { !it.isRest && it.status == Status.TODO }) {
            val title = if (s.items.isEmpty()) s.title else s.title + ": " + s.items.joinToString(", ")
            sb.append("BEGIN:VEVENT\r\nUID:${s.id}@tenzy\r\nDTSTAMP:${f.format(stamp)}\r\nDTSTART:${f.format(s.start)}\r\nDTEND:${f.format(s.end)}\r\n")
            sb.append("SUMMARY:${esc(title)}\r\n")
            if (s.why.isNotEmpty()) sb.append("DESCRIPTION:${esc(s.why)}\r\n")
            sb.append("BEGIN:VALARM\r\nACTION:DISPLAY\r\nDESCRIPTION:${esc(s.title)}\r\nTRIGGER:PT0M\r\nEND:VALARM\r\nEND:VEVENT\r\n")
        }
        return sb.append("END:VCALENDAR\r\n").toString()
    }

}
