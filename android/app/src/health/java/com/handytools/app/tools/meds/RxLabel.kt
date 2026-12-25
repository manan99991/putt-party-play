package com.handytools.app.tools.meds

import com.handytools.app.tools.TimeOfDay
import java.util.Calendar

/**
 * "Scan the label" — the iPhone's RxLabel, rule for rule: a pharmacy label's text fills in the medicine (name and
 * strength, how much, when, for how many days, the count in the bottle). Only what's printed is used; "as needed" is
 * saved without set reminders; "as directed" leaves the times to the person; the label's words go in the note to check
 * against the bottle. Scored with tools/rxcheck. A reminder tool, not medical advice.
 */
object RxLabel {
    data class Reading(
        val name: String, val dose: String, val note: String, val directions: String, val asNeeded: Boolean,
        val pattern: Pattern = Pattern.DAILY, val times: List<TimeOfDay> = emptyList(), val everyHours: Int? = null,
        val firstHour: Int = 8, val lastHour: Int = 22, val weekly: Boolean = false, val days: Int? = null,
        val supply: Int? = null, val perDose: Int? = null,
        /** Doses a day at most, as printed. */
        val most: Int? = null,
    )

    private val NUMBER_WORDS = mapOf("one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0, "six" to 6.0, "half" to 0.5,
        "once" to 1.0, "twice" to 2.0, "thrice" to 3.0)
    private val FORMS = mapOf("tablet" to "tablet", "tablets" to "tablet", "tab" to "tablet", "tabs" to "tablet", "capsule" to "capsule",
        "capsules" to "capsule", "cap" to "capsule", "caps" to "capsule", "puff" to "puff", "puffs" to "puff", "drop" to "drop", "drops" to "drop",
        "ml" to "ml", "spray" to "spray", "sprays" to "spray", "patch" to "patch", "softgel" to "softgel", "softgels" to "softgel",
        "lozenge" to "lozenge", "teaspoon" to "teaspoon", "teaspoonful" to "teaspoon", "tsp" to "teaspoon", "pill" to "pill", "pills" to "pill",
        "unit" to "unit", "units" to "unit", "sachet" to "sachet", "suppository" to "suppository", "application" to "application")
    private val COUNTED = setOf("tablet", "capsule", "softgel", "pill", "lozenge", "patch", "suppository", "sachet")
    private const val VERBS = "(?:take|give|inhale|instill|apply|use|place|insert|dissolve|chew|inject|spray)"

    private fun has(p: String, s: String) = Regex(p).containsMatchIn(s)
    private fun first(p: String, s: String) = Regex(p).find(s)

    /** Null when the text isn't a medicine label (no directions, or no medicine with a strength). */
    fun read(text: String): Reading? {
        val lines = text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        val lowAll = lines.joinToString(" ").lowercase()
        var sig: String? = null
        for ((i, l) in lines.withIndex()) {
            if (!has("(?i)^$VERBS\\b", l)) continue
            sig = l
            if (i + 1 < lines.size && has("(?i)^(and|then|with|for|as|at|every|in|on|before|after|until|daily|twice|times)\\b", lines[i + 1])) sig += " " + lines[i + 1]
            break
        }
        val directions = sig ?: return null
        var s = " " + directions.lowercase().replace("-", " ") + " "
        s = s.replace(Regex("\\bpo\\b"), "by mouth")
        for ((a, b) in listOf("\\bq\\.?d\\.?\\b" to "once daily", "\\bb\\.?i\\.?d\\.?\\b" to "twice daily", "\\bt\\.?i\\.?d\\.?\\b" to "three times daily",
            "\\bq\\.?i\\.?d\\.?\\b" to "four times daily", "\\bq\\.?h\\.?s\\.?\\b" to "at bedtime", "\\bp\\.?r\\.?n\\.?\\b" to "as needed",
            "\\bq\\s?(\\d+)\\s?h\\b" to "every \$1 hours", "\\bq\\.?a\\.?m\\.?\\b" to "every morning", "\\bq\\.?p\\.?m\\.?\\b" to "every evening")) {
            s = s.replace(Regex(a), b)
        }

        var name: String? = null
        for (l in lines) {
            val m = first("(?i)^([a-z][a-z0-9 \\-]*?)\\s*(\\d+(?:\\.\\d+)?\\s?(?:mg|mcg|g|ml|%|iu|units?)(?:\\s?/\\s?\\d+(?:\\.\\d+)?\\s?ml)?)(?![a-z0-9])", l) ?: continue
            if (has("(?i)^$VERBS", l)) continue
            val drugWords = m.groupValues[1].trim()
            if (drugWords.length < 3 || has("(?i)\\b(qty|rx|refill|dr)\\b", drugWords)) continue
            val drug = drugWords.split(" ").filter { it.isNotEmpty() }.joinToString(" ") { w ->
                if (w.length <= 3 && w == w.uppercase() && w !in listOf("TAB", "CAP")) w else w.take(1).uppercase() + w.drop(1).lowercase()
            }
            var strength = m.groupValues[2]
            strength = if (strength.contains("/")) strength.lowercase().replace(" ", "")
                else strength.replace(Regex("(?i)(\\d)\\s?(mg|mcg|g|ml|iu|units?)\\b"), "$1 $2").lowercase()
            name = "$drug $strength"
            break
        }
        val med = name ?: return null

        var dose = ""; var perDose: Int? = null
        val formAlt = FORMS.keys.sortedByDescending { it.length }.joinToString("|")
        first("\\b(\\d+(?:\\.\\d+)?|\\d/\\d|one|two|three|four|half)\\s*(?:a\\s)?($formAlt)\\b", s)?.let { m ->
            val n = m.groupValues[1]; val form = FORMS[m.groupValues[2]] ?: m.groupValues[2]
            val value = NUMBER_WORDS[n] ?: fraction(n)
            val shown = if (n.first().isDigit()) n else if (value == Math.rint(value)) value.toInt().toString() else "1/2"
            dose = "$shown $form" + if (value > 1 && form != "ml") "s" else ""
            if (value == Math.rint(value) && form in COUNTED) perDose = value.toInt()
        }
        val asNeeded = has("\\b(as needed|when required|if needed|as required|when needed)\\b", s)
        val note = listOf("with food", "with meals", "on an empty stomach", "with water", "with a full glass of water", "before breakfast", "after meals", "before meals")
            .filter { s.contains(it) }.joinToString(", ")
        val days = first("\\bfor (\\d+) days?\\b", s)?.groupValues?.get(1)?.toIntOrNull()
        val supply = if (perDose == null) null else (first("(?:\\bqty\\b\\.?:?\\s*|(?<!rx)#)(\\d{1,4})\\b(?!\\s*(?:ml|g|inhaler|bottle|tube))", lowAll)
            ?: first("\\bquantity:?\\s*(\\d{1,4})\\b", lowAll))?.groupValues?.get(1)?.toIntOrNull()
        val base = Reading(med, dose, note, directions, asNeeded, days = days, supply = supply, perDose = perDose)
        if (asNeeded) {
            val gap = first("\\bevery (\\d+)(?: to \\d+)? hours?\\b", s)?.groupValues?.get(1)?.toIntOrNull()
            // "Do not exceed 3 tablets in 24 hours", "maximum 4 a day": only when it counts what one dose counts.
            val most = first("\\b(?:not (?:exceed|more than|take more than)|no more than|max(?:imum)?(?: of)?)\\s+(\\d+)\\s*(?:[a-z]+\\s*)?(?:in|per|a|every|each)\\s*(?:24 ?h(?:ou)?rs?|day|24 hour)", " $lowAll ")
                ?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }?.let { n -> maxOf(1, n / maxOf(1, perDose ?: 1)) }
            return base.copy(everyHours = gap, most = most)
        }

        val every = first("\\bevery (\\d+)(?: to \\d+)? hours?\\b", s)?.groupValues?.get(1)?.toIntOrNull()
        val countMatch = first("\\b(once|twice|thrice|one|two|three|four|five|six|\\d) (?:times? )?(?:a |per |each )?(day|daily)\\b", s)
            ?: first("\\b(once|twice|one|two|three|four|\\d) times? daily\\b", s)
        val count: Int? = countMatch?.let { NUMBER_WORDS[it.groupValues[1]]?.toInt() ?: it.groupValues[1].toIntOrNull() }
            ?: if (has("\\b(daily|every day|each day|a day)\\b", s)) 1 else null
        val bedtime = has("\\b(at bedtime|at night|before bed|every night|nightly)\\b", s)
        val evening = has("\\b(every evening|in the evening|each evening|with dinner|with supper)\\b", s)
        val morning = has("\\b(every morning|in the morning|each morning|before breakfast|with breakfast)\\b", s)
        fun t(h: Int, m: Int = 0) = TimeOfDay(h, m)
        return when {
            has("\\b(once (a|per|each) week|weekly|every week)\\b", s) -> base.copy(weekly = true, pattern = Pattern.WEEKDAYS, times = listOf(t(8)))
            every != null && count == null -> {
                val firstH = mapOf(12 to 8, 8 to 6, 6 to 0)[every] ?: 8
                val lastH = mapOf(12 to 20, 8 to 22, 6 to 18)[every] ?: 22
                base.copy(pattern = Pattern.EVERY_HOURS, everyHours = every, firstHour = firstH, lastHour = lastH,
                    times = (firstH..lastH step maxOf(1, every)).map { t(it) })
            }
            count == null && !bedtime && !evening && !morning -> base      // "Take as directed": no times printed, none made up
            else -> base.copy(times = when (val c = count ?: 1) {
                1 -> listOf(if (bedtime) t(21) else if (s.contains("before breakfast")) t(7, 30) else if (evening) t(18) else t(8))
                2 -> if (s.contains("with meals") || s.contains("with food")) listOf(t(8), t(18)) else listOf(t(8), t(20))
                3 -> if (s.contains("with meals")) listOf(t(8), t(13), t(18)) else listOf(t(8), t(14), t(20))
                else -> if (c <= 4) listOf(t(8), t(12), t(16), t(20)).take(c) else (0 until c).map { t(8 + it * (14 / (c - 1))) }
            })
        }
    }

    /** The medicine as Medicine Reminders keeps it, starting [start]. "As needed" has no reminders; the hours the label asks between two are kept. */
    fun med(r: Reading, start: Long = System.currentTimeMillis(), id: String? = null): Med {
        val day = MedLogic.startOfDay(start)
        val noteText = listOfNotNull(r.note.takeIf { it.isNotEmpty() }?.let { it.take(1).uppercase() + it.drop(1) }, "Label: ${r.directions}").joinToString(". ")
        val weekday = Calendar.getInstance().apply { timeInMillis = start }.get(Calendar.DAY_OF_WEEK)
        var m = Med(name = r.name, dose = r.dose, note = noteText, pattern = if (r.asNeeded) Pattern.AS_NEEDED else r.pattern, start = day, gapHours = if (r.asNeeded) r.everyHours else null, maxADay = if (r.asNeeded) r.most else null,
            end = r.days?.takeIf { it > 0 }?.let { d -> Calendar.getInstance().apply { timeInMillis = day; add(Calendar.DAY_OF_YEAR, d - 1) }.timeInMillis })
        if (id != null) m = m.copy(id = id)
        if (r.times.isNotEmpty()) m = m.copy(times = r.times)
        if (!r.asNeeded) r.everyHours?.let { m = m.copy(everyHours = it, firstHour = r.firstHour, lastHour = r.lastHour) }
        if (r.weekly) m = m.copy(weekdays = setOf(weekday))
        val s = r.supply; val p = r.perDose
        if (s != null && p != null) m = m.copy(supply = s, perDose = p, refillAt = maxOf(p, minOf(7 * p, s / 4)))
        return m
    }

    private fun fraction(n: String): Double {
        val p = n.split("/")
        if (p.size == 2) { val a = p[0].toDoubleOrNull(); val b = p[1].toDoubleOrNull(); if (a != null && b != null && b > 0) return a / b }
        return n.toDoubleOrNull() ?: 1.0
    }
}
