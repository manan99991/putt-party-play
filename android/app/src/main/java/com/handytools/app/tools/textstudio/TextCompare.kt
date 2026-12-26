package com.handytools.app.tools.textstudio

/**
 * What Fix did to a text, word by word, so it can be seen and each change put back (the iPhone's TextCompare, 24 Dec: the corrected
 * text just stood there, and a name "corrected" into another word went out unnoticed). Pure, unit-tested.
 */
object TextCompare {
    /** A stretch that stayed (was == now) or was changed. Spaces and line breaks belong to the word before them, so joining [now] gives the text. */
    data class Piece(val id: Int, val was: String, val now: String) { val changed get() = was != now }

    fun words(s: String): List<String> {
        val out = ArrayList<String>(); val cur = StringBuilder(); var space = false
        for (c in s) {
            if (c.isWhitespace()) { cur.append(c); space = true } else { if (space) { out += cur.toString(); cur.clear(); space = false }; cur.append(c) }
        }
        if (cur.isNotEmpty()) out += cur.toString()
        return out
    }

    fun pieces(old: String, new: String): List<Piece> {
        val a = words(old); val b = words(new)
        if (a.size.toLong() * b.size >= 6_000_000L) return listOf(Piece(0, old, new))
        // Compared without the spaces, so a word at the end of a line is still the same word.
        val x = a.map { it.trim() }; val y = b.map { it.trim() }
        val l = Array(x.size + 1) { IntArray(y.size + 1) }
        for (i in x.indices.reversed()) for (j in y.indices.reversed()) l[i][j] = if (x[i] == y[j]) l[i + 1][j + 1] + 1 else maxOf(l[i + 1][j], l[i][j + 1])
        val out = ArrayList<Piece>(); var i = 0; var j = 0
        val was = StringBuilder(); val now = StringBuilder()
        fun flush() { if (was.isNotEmpty() || now.isNotEmpty()) { out += Piece(out.size, was.toString(), now.toString()); was.clear(); now.clear() } }
        while (i < x.size || j < y.size) {
            when {
                i < x.size && j < y.size && x[i] == y[j] -> { flush(); out += Piece(out.size, b[j], b[j]); i++; j++ }
                j >= y.size || (i < x.size && l[i + 1][j] >= l[i][j + 1]) -> { was.append(a[i]); i++ }
                else -> { now.append(b[j]); j++ }
            }
        }
        flush()
        return out
    }
    fun text(p: List<Piece>): String = p.joinToString("") { it.now }

    /** One change put back: the words it had before. */
    fun putBack(p: List<Piece>, id: Int): List<Piece> = p.map { if (it.id == id) it.copy(now = it.was) else it }

    private fun plain(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    private val patterns = listOf(
        Regex("https?://\\S+|\\S+@\\S+\\.\\w+", RegexOption.IGNORE_CASE),
        Regex("\\b\\d{1,2}(?:[:.]\\d{2})?\\s?(?:am|pm|a\\.m\\.|p\\.m\\.|uhr|h)\\b", RegexOption.IGNORE_CASE),
        Regex("[$£€₹¥]\\s?\\d[\\d.,]*|\\b\\d[\\d.,:/-]*%?", RegexOption.IGNORE_CASE),
        Regex("\\b(?:mon|tues|wednes|thurs|fri|satur|sun)day\\b|\\b(?:january|february|march|april|june|july|august|september|october|november|december)\\b(?:\\s+\\d{1,2})?", RegexOption.IGNORE_CASE),
    )
    /** People named in the text: "Dear Ms Rivera", "Mr. Okafor", two capitalised words in a row inside a sentence. */
    private val person = Regex("(?<=[a-z,;] )([A-Z][a-z'’-]+(?: [A-Z][a-z'’-]+)+)|\\b(?:Mr|Mrs|Ms|Miss|Dr)\\.? ([A-Z][a-z'’-]+)")

    /** Numbers, times, dates, links and names in the first text that the second doesn't have any more: what a shorter version must not lose
     *  without a word. "3 pm" and "3pm", "1,200" and "1200" are the same. */
    fun lost(old: String, new: String): List<String> {
        val have = plain(new); val out = ArrayList<String>()
        fun add(s: String) { val p = plain(s); if (p.isNotEmpty() && !have.contains(p) && out.none { plain(it).contains(p) }) out += s }
        for (r in patterns) r.findAll(old).forEach { add(it.value.trim(' ', '.', ',', ';', ':', '!', '?')) }
        person.findAll(old).forEach { m -> add((m.groupValues[1].ifEmpty { m.groupValues[2] }).trim()) }
        return out
    }

    /** Mistakes a spelling checker can't see, because every word in them is a word. English only, and only where it can't be meant. */
    private val slips: List<Pair<Regex, String>> = listOf(
        "\\b(could|should|would|must|might) of\\b" to "$1 have",
        "\\b(?!(?:had|that|very|no|bye|so|ha|really|many|much|is|her|you|it|on|in|do|can|more|long|knock)\\b)([a-z]{2,}) \\1\\b" to "$1",
        "\\balot\\b" to "a lot",
        "\\byour (welcome|going to|coming to|getting|invited to)\\b" to "you're $1",
        "\\bits (been|not|a|an|the)\\b" to "it's $1",
        "\\b(?:their|there) (going to|coming to)\\b" to "they're $1",
        "\\b(more|less|better|worse|bigger|smaller|rather|later|earlier|older|younger|faster|easier|cheaper) then\\b" to "$1 than",
        "\\bto (much|many|late|early|expensive) (?=for|to|of|and)" to "too $1 ",
        "\\ba (?=(?:apple|email|hour|honest|idea|example|answer|office|invoice|appointment|update|order|issue|error|old|easy|extra|item|event|address)\\b)" to "an ",
        "\\ban (?=(?:user|university|one|unique|european|useful)\\b)" to "a ",
    ).map { Regex(it.first, RegexOption.IGNORE_CASE) to it.second }

    fun slipsFixed(s: String): Pair<String, Int> {
        var out = s; var n = 0
        for ((re, w) in slips) {
            for (m in re.findAll(out).toList().reversed()) {
                var put = w.replace(Regex("\\$(\\d)")) { g -> m.groupValues.getOrElse(g.groupValues[1].toInt()) { "" } }
                // "Your going" at the start keeps its capital.
                if (m.value.firstOrNull()?.isUpperCase() == true) put = put.replaceFirstChar { it.uppercaseChar() }
                if (put != m.value) { out = out.replaceRange(m.range, put); n++ }
            }
        }
        return out to n
    }

    /** The built-in engine's reading of "Your way" when the phone has no AI: the nearest tone, so it never dead-ends. */
    fun toneFor(wish: String): String {
        val w = wish.lowercase()
        return when {
            listOf("formal", "polite", "professional", "landlord", "boss", "official", "firm").any { it in w } -> "More formal"
            listOf("friend", "warm", "kind", "nice").any { it in w } -> "Friendlier"
            listOf("casual", "relaxed", "chill").any { it in w } -> "More casual"
            listOf("sorry", "apolog").any { it in w } -> "Apologetic"
            listOf("confident", "strong", "assertive").any { it in w } -> "Confident"
            else -> "Clearer"
        }
    }
}
