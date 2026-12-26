package com.handytools.app.tools.ask

import java.text.Normalizer
import kotlin.math.ln

/**
 * A question about a text that is right here (a meeting, a note, the terms of a service), answered with the very lines it comes from
 * (the iPhone's AskText.swift). When nothing in it answers, it says so: half of what was asked (45 %) must be in a line. Plain matching,
 * on every phone, nothing sent anywhere. Pure.
 */
object AskText {
    private val asking = setOf("what", "who", "when", "where", "why", "how", "which", "do", "does", "did", "is", "are", "was", "were", "can", "could", "will", "would", "should", "the", "a", "an", "of", "to", "in", "on",
        "for", "and", "or", "we", "i", "you", "they", "he", "she", "it", "about", "say", "said", "tell", "me", "us", "there", "this", "that", "be", "have", "has", "with", "any", "much", "many", "long", "decide", "talk", "mention", "get", "got", "give", "ever", "still", "if", "please", "my", "your", "our", "their",
        "que", "quien", "cuando", "como", "el", "la", "los", "las", "un", "una", "de", "en", "y", "wer", "was", "wann", "wo", "wie", "der", "die", "das", "und", "le", "les", "des", "et", "qui", "quand", "est", "il", "che", "chi", "o", "os", "as", "quem")
    /** Words that mean the same in a contract or a meeting. */
    private val same: List<Set<String>> = listOf(setOf("cancel", "terminate", "end", "stop", "close", "quit"), setOf("refund", "reimburse", "return", "repay"),
        setOf("price", "cost", "fee", "charge", "pay", "payment", "money", "budget", "bill", "expensive"), setOf("sell", "share", "disclose", "transfer"), setOf("data", "information", "personal", "privacy"),
        setOf("deadline", "due", "date", "by"), setOf("sue", "court", "arbitration", "lawsuit", "dispute"), setOf("renew", "renewal", "renews", "automatically"), setOf("change", "modify", "update", "amend"),
        setOf("delete", "remove", "erase"), setOf("responsible", "liable", "liability"), setOf("photo", "picture", "content", "post"), setOf("kid", "child", "children", "minor"), setOf("meet", "meeting", "call"),
        setOf("buy", "purchase", "order"))

    private fun fold(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    /** The words, lower case, without accents; one and many are the same word (Android has no word-form list on the phone). */
    fun words(s: String): List<String> = Regex("[\\p{L}\\p{N}]+").findAll(fold(s)).map { m ->
        var w = m.value
        if (w.length > 4 && w.endsWith("s") && !w.endsWith("ss")) w = w.dropLast(1)
        w
    }.toList()

    /** The lines that answer, best first. Empty when nothing does. */
    fun find(question: String, lines: List<String>, most: Int = 3): List<Int> {
        val q = question.lowercase(); val all = words(question)
        val key = all.filter { it !in asking && (it.length > 1 || it.firstOrNull()?.isDigit() == true) }.toSet()
        if (lines.isEmpty() || (key.isEmpty() && all.size <= 1)) return emptyList()
        val bags = lines.map { words(it).toSet() }
        val df = HashMap<String, Int>(); for (b in bags) for (w in b) df[w] = (df[w] ?: 0) + 1
        fun rare(w: String) = ln(1 + lines.size.toDouble() / maxOf(1, df[w] ?: 1)) + 0.3
        fun has(l: String, p: String) = Regex(p, RegexOption.IGNORE_CASE).containsMatchIn(l)
        val whenQ = has(q, """\b(when|what (day|time|date)|how long|deadline|cuando|quand|wann|quando)\b""")
        val much = has(q, """\b(how much|how many|price|cost|budget|cuanto|combien|wieviel|wie viel|quanto)\b""")
        val who = has(q, """\b(who|quien|qui|wer|chi|quem)\b""")
        val whole = key.sumOf { rare(it) }
        val scored = mutableListOf<Pair<Int, Double>>()
        for ((i, b) in bags.withIndex()) {
            var s = 0.0
            for (k in key) {
                val g = same.firstOrNull { k in it }
                if (k in b) s += rare(k)
                else if (g != null && g.any { it in b }) s += rare(k) * 0.7
                else if (k.length > 4 && b.any { it.contains(k) || it.length > 4 && it.startsWith(k.take(5)) && kotlin.math.abs(it.length - k.length) < 4 }) s += rare(k) * 0.7
            }
            if (s <= 0) continue
            val l = lines[i]
            if (whenQ && has(l, """\d{1,2}(:\d{2})?\s?(am|pm|days?|weeks?|months?|years?|hours?)|\b(mon|tues|wednes|thurs|fri|satur|sun)day|tomorrow|tonight|next (week|month)|january|february|march|april|may|june|july|august|september|october|november|december|\d{1,2}[/.]\d{1,2}""")) s *= 1.4
            if (much && has(l, """[$€£¥₹]|\d""")) s *= 1.4
            if (who && l.split(' ').drop(1).any { it.firstOrNull()?.isUpperCase() == true && it.length > 2 }) s *= 1.2
            scored += i to s
        }
        val best = scored.maxOfOrNull { it.second } ?: 0.0
        // Half of what was asked must be in the line; one common word in passing is no answer.
        if (best <= 0 || best < whole * 0.45) return emptyList()
        return scored.filter { it.second >= best * 0.6 }.sortedWith(compareBy({ -it.second }, { it.first })).take(most).map { it.first }
    }
}
