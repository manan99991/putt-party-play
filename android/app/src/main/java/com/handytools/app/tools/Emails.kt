package com.handytools.app.tools

/**
 * Email addresses in words read from a photo. The reader often puts a space beside the @ or a dot ("priya@northwind. com") or
 * takes the @ for a letter in a ring; the address on a business card was then left out without a word.
 */
object Emails {
    private val plain = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
    /** Never a space on both sides of the @: that is "meet @ noon". */
    private val torn = Regex("""([A-Za-z0-9_%+\-]+(?: ?\. ?[A-Za-z0-9_%+\-]+)*)(?:[@©®] ?| [@©®])([A-Za-z0-9\-]+(?: ?\. ?[A-Za-z0-9\-]+)* ?\. ?[a-z]{2,})(?![A-Za-z0-9])""")

    fun find(text: String): List<String> = text.lines().flatMap { l ->
        val whole = plain.findAll(l).map { it.value }.toList()
        whole.ifEmpty { torn.findAll(l).map { (it.groupValues[1] + "@" + it.groupValues[2]).filterNot { c -> c == ' ' } }.filter { plain.matches(it) }.toList() }
    }.distinct()

    /** [text] with each address written the way it should be, so everything that looks for one finds it. */
    fun mended(text: String): String = text.lines().joinToString("\n") { l ->
        if (plain.containsMatchIn(l)) l else torn.replace(l) { m -> (m.groupValues[1] + "@" + m.groupValues[2]).filterNot { it == ' ' }.takeIf { plain.matches(it) } ?: m.value }
    }
}
