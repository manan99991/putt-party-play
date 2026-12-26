package com.handytools.app.tools.audio

/** One stretch of a note or a meeting: what was said, when it began in the recording (seconds), and who said it once that's filled in by the person. */
data class NoteLine(val at: Double?, val text: String, val who: String? = null) {
    companion object {
        fun clock(s: Double): String { val t = s.toInt(); return if (t >= 3600) "%d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60) else "%d:%02d".format(t / 60, t % 60) }
        fun text(lines: List<NoteLine>) = lines.joinToString("\n") { it.text }
        /** To send: with the time and the name where there is one. */
        fun script(lines: List<NoteLine>) = lines.joinToString("\n") { l -> listOfNotNull(l.at?.let { "[${clock(it)}]" }, l.who?.let { "$it:" }, l.text).joinToString(" ") }

        /** The words were changed by hand: every line keeps its moment and its name, a new line gets the moment of the one before it. Pure. */
        fun rejoined(old: List<NoteLine>, text: String): List<NoteLine> {
            val new = text.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
            fun bag(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.toSet()
            fun near(a: String, b: String): Double { val x = bag(a); val y = bag(b); return if (x.isEmpty() || y.isEmpty()) 0.0 else x.intersect(y).size.toDouble() / maxOf(x.size, y.size) }
            val out = mutableListOf<NoteLine>(); var next = 0
            for (t in new) {
                val rest = (next until old.size)
                val hit = rest.firstOrNull { old[it].text == t } ?: rest.firstOrNull { near(old[it].text, t) > 0.5 } ?: if (new.size == old.size) out.size else null
                if (hit != null && hit < old.size) { out += NoteLine(old[hit].at, t, old[hit].who); next = hit + 1 }
                else out += NoteLine(out.lastOrNull()?.at ?: old.firstOrNull()?.at, t, out.lastOrNull()?.who)
            }
            return out
        }

        /**
         * Words without their moments (read from a file) as lines, one a sentence, each given the moment it is near in a recording of [seconds]:
         * where it starts in the words, as a share of the whole. Without a length, no moments. Pure.
         */
        fun spread(text: String, seconds: Double): List<NoteLine> {
            val parts = text.split(Regex("(?<=[.!?。！？])\\s+|\\n+")).map { it.trim() }.filter { it.isNotEmpty() }
                // The phone's reader often writes no full stops: a long stretch is cut every 18 words, so a line is still a moment to tap.
                .flatMap { p -> p.split(Regex("\\s+")).chunked(18).map { it.joinToString(" ") } }
            if (parts.isEmpty()) return emptyList()
            val total = parts.sumOf { it.length }.coerceAtLeast(1); var before = 0
            return parts.map { p -> NoteLine(if (seconds > 0) Math.round(seconds * before / total * 10) / 10.0 else null, p).also { before += p.length } }
        }

        /** The line being said at a moment. */
        fun playing(lines: List<NoteLine>, t: Double): Int? = lines.indexOfLast { (it.at ?: Double.POSITIVE_INFINITY) <= t + 0.05 }.takeIf { it >= 0 }

        /** "Find a word": the lines holding it, in what was said or in the name. */
        fun matching(lines: List<NoteLine>, find: String): List<Int> {
            val f = find.trim()
            return lines.indices.filter { f.isEmpty() || lines[it].text.contains(f, true) || lines[it].who?.contains(f, true) == true }
        }

        /** Timed words as turns: a new one whenever the talking pauses for more than [gap] seconds. It finds when the talk breaks, never who spoke. */
        fun turns(words: List<Triple<String, Double, Double>>, gap: Double = 1.2): List<NoteLine> {
            if (words.isEmpty()) return emptyList()
            val out = mutableListOf<NoteLine>(); val cur = mutableListOf<String>()
            var start = words[0].second; var prevEnd = words[0].second
            for ((i, w) in words.withIndex()) {
                if (i > 0 && w.second - prevEnd > gap) { out += NoteLine(start, cur.joinToString(" ")); cur.clear(); start = w.second }
                cur += w.first; prevEnd = maxOf(prevEnd, w.third)
            }
            if (cur.isNotEmpty()) out += NoteLine(start, cur.joinToString(" "))
            return out
        }

        /** "Who?": the same name on every turn the person picks. Names are put by the person, never guessed. */
        fun named(lines: List<NoteLine>, picked: Set<Int>, name: String): List<NoteLine> = lines.mapIndexed { i, l -> if (i in picked) l.copy(who = name.trim().ifEmpty { null }) else l }
    }
}

/** When each finished stretch of listening began: it watches the words as they come in. Pure. */
class SpokenTimes {
    val starts = mutableListOf<Double>()
    private var began: Double? = null
    fun saw(live: String, committed: Int, at: Double, exact: Double? = null) {
        if (live.isNotEmpty() && began == null) began = at
        while (starts.size < committed) { starts += maxOf(starts.lastOrNull() ?: 0.0, exact ?: began ?: at); began = if (live.isEmpty()) null else at }
        while (starts.size > committed) starts.removeAt(starts.size - 1)
    }
    fun lines(words: List<String>) = words.mapIndexed { i, w -> NoteLine(starts.getOrNull(i) ?: starts.lastOrNull(), w) }
}
