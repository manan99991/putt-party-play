package com.handytools.app.tools.terms

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.ln

/**
 * A question about a text that is right here (the terms of a service), answered with the very lines it comes from (twin of iOS
 * `AskText.find`). When nothing in it answers, it says so. Plain matching on the phone; nothing leaves it. Pure.
 */
object AskText {
    private val asking = setOf("what", "who", "when", "where", "why", "how", "which", "do", "does", "did", "is", "are", "was", "were", "can", "could", "will", "would", "should", "the", "a", "an", "of", "to", "in", "on",
        "for", "and", "or", "we", "i", "you", "they", "he", "she", "it", "about", "say", "said", "tell", "me", "us", "there", "this", "that", "be", "have", "has", "with", "any", "much", "many", "long", "decide", "talk", "mention", "get", "got", "give", "ever", "still", "if", "please", "my", "your", "our", "their",
        "que", "quien", "cuando", "como", "el", "la", "los", "las", "un", "una", "de", "en", "y", "wer", "was", "wann", "wo", "wie", "der", "die", "das", "und", "le", "les", "des", "et", "qui", "quand", "est", "il", "che", "chi", "o", "os", "as", "quem")
    /** Words that mean the same in a contract. */
    private val same: List<Set<String>> = listOf(setOf("cancel", "terminate", "end", "stop", "close", "quit"), setOf("refund", "reimburse", "return", "repay"), setOf("price", "cost", "fee", "charge", "pay", "payment", "money", "budget", "bill", "expensive"),
        setOf("sell", "share", "disclose", "transfer"), setOf("data", "information", "personal", "privacy"), setOf("deadline", "due", "date", "by"), setOf("sue", "court", "arbitration", "lawsuit", "dispute"), setOf("renew", "renewal", "renews", "automatically"),
        setOf("change", "modify", "update", "amend"), setOf("delete", "remove", "erase"), setOf("responsible", "liable", "liability"), setOf("photo", "picture", "content", "post"), setOf("kid", "child", "children", "minor"), setOf("meet", "meeting", "call"), setOf("buy", "purchase", "order"))

    fun words(s: String): List<String> = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
        .split(Regex("[^\\p{L}\\p{N}'-]+")).map { it.trim('\'', '-') }.filter { it.isNotEmpty() }
        .map { w -> if (w.length > 4 && w.endsWith("s") && !w.endsWith("ss")) w.dropLast(1) else w }

    private fun has(l: String, p: String) = Regex(p, RegexOption.IGNORE_CASE).containsMatchIn(l)

    /** The lines that answer, best first. Empty when nothing does. */
    fun find(question: String, lines: List<String>, most: Int = 3): List<Int> {
        val q = question.lowercase(); val all = words(question)
        val key = all.filter { it !in asking && (it.length > 1 || it.firstOrNull()?.isDigit() == true) }.toSet()
        if (lines.isEmpty() || (key.isEmpty() && all.size <= 1)) return emptyList()
        val bags = lines.map { words(it).toSet() }
        val df = HashMap<String, Int>(); for (b in bags) for (w in b) df[w] = (df[w] ?: 0) + 1
        fun rare(w: String) = ln(1 + lines.size.toDouble() / maxOf(1, df[w] ?: 1)) + 0.3
        val whenAsked = has(q, """\b(when|what (day|time|date)|how long|deadline|cuando|quand|wann|quando)\b""")
        val much = has(q, """\b(how much|how many|price|cost|budget|cuanto|combien|wieviel|wie viel|quanto)\b""")
        val who = has(q, """\b(who|quien|qui|wer|chi|quem)\b""")
        val whole = key.sumOf { rare(it) }
        val scored = ArrayList<Pair<Int, Double>>()
        for ((i, b) in bags.withIndex()) {
            var s = 0.0
            for (k in key) {
                if (k in b) s += rare(k)
                else if (same.firstOrNull { k in it }?.let { g -> g.any { it in b } } == true) s += rare(k) * 0.7
                else if (k.length > 4 && b.any { it.contains(k) || (it.length > 4 && it.startsWith(k.take(5)) && abs(it.length - k.length) < 4) }) s += rare(k) * 0.7
            }
            if (s <= 0) continue
            val l = lines[i]
            if (whenAsked && has(l, """\d{1,2}(:\d{2})?\s?(am|pm|days?|weeks?|months?|years?|hours?)|\b(mon|tues|wednes|thurs|fri|satur|sun)day|tomorrow|tonight|next (week|month)|january|february|march|april|may|june|july|august|september|october|november|december|\d{1,2}[/.]\d{1,2}""")) s *= 1.4
            if (much && has(l, """[$€£¥₹]|\d""")) s *= 1.4
            if (who && l.split(" ").drop(1).any { it.firstOrNull()?.isUpperCase() == true && it.length > 2 }) s *= 1.2
            scored += i to s
        }
        val best = scored.maxOfOrNull { it.second } ?: 0.0
        // Half of what was asked must be in the line; one common word in passing is no answer.
        if (best < whole * 0.45) return emptyList()
        return scored.filter { it.second >= best * 0.6 }.sortedWith(compareByDescending<Pair<Int, Double>> { it.second }.thenBy { it.first }).take(most).map { it.first }
    }
}
