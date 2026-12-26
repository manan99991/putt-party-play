package com.handytools.app.tools.power

/**
 * Which words of a line give someone away: an email, a phone, a card or an account number. The line is read whole and the
 * words the find covers are given back, so a card number printed in fours and a phone's area code are found too (word by
 * word, "4111 1111 1111 1111" was four harmless words). Pure.
 */
object PersonalText {
    private val email = Regex("""[A-Z0-9._%+\-]+@[A-Z0-9.\-]+\.[A-Z]{2,}""", RegexOption.IGNORE_CASE)
    private val number = Regex("""[+(]{0,2}\d(?:[\d ().\-]*\d)?""")
    private val price = Regex("""\d{1,6}[.]\d{2}""")

    fun hits(words: List<String>): Set<Int> {
        val line = StringBuilder(); val from = IntArray(words.size)
        words.forEachIndexed { i, w -> if (i > 0) line.append(' '); from[i] = line.length; line.append(w) }
        fun cover(r: IntRange) = words.indices.filter { from[it] <= r.last && from[it] + words[it].length - 1 >= r.first }
        val out = HashSet<Int>()
        email.findAll(line).forEach { out += cover(it.range) }
        number.findAll(line).forEach { m ->
            val s = m.value
            if (s.count { it.isDigit() } >= 6 && !s.trim().split(' ').all { price.matches(it) }) out += cover(m.range)
        }
        return out
    }
}
