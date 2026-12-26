package com.handytools.app.tools

/**
 * A contact card, written so every phone and mail app reads it back as it was: a comma or a semicolon in a name or a company
 * ("Smith, Jones & Co") used to end the field there, and iPhones and Outlook refuse a card with no name parts.
 */
object VCard {
    fun esc(s: String): String = s.trim().replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r\n", "\n").replace("\n", "\\n")

    /** A name in its parts. "Dr. Lena Okafor-Smith, DDS": the family is Okafor-Smith; "Dr." goes before the name and "DDS" after it. */
    class Name(val family: String, val given: String, val before: String, val after: String)
    private val TITLE = Regex("(?i)^(?:dr|mr|mrs|ms|mx|miss|prof|professor|rev|sir|dame|hon|capt|lt|sgt|col|herr|frau|sr|sra|srta|dott|dra?|mme|mlle|shri|smt)\\.?$")
    private val AFTER = Regex("(?i)^(?:jr|sr|ii|iii|iv|esq|esquire|m\\.?d|d\\.?o|dds|dmd|dvm|d\\.?c|ph\\.?d|psy\\.?d|j\\.?d|ll\\.?[bm]|mba|cpa|cfa|cfp|pmp|p\\.?e|pe|rn|np|pa-c|lcsw|lpc|od|dpm|dpt|pt|pharm\\.?d|aia|leed ap|m\\.?a|m\\.?s|msc|b\\.?a|bsc|b\\.?s|obe|mbe|cbe|frcs|mrcp)\\.?$")
    fun name(full: String): Name {
        val bits = full.trim().split(Regex("\\s*,\\s*")).filter { it.isNotEmpty() }; val after = ArrayList(bits.drop(1))
        val p = ArrayList(bits.firstOrNull().orEmpty().split(Regex("\\s+")).filter { it.isNotEmpty() })
        // Without a comma only letters nobody has for a family name: "Pony H. Ma" is Ma, and "Anna Lee MD" has a doctor's letters.
        fun letters(w: String) = Regex("(?i)^(?:jr|sr|ii|iii|esq|dds|dmd|dvm|ph\\.?d|mba|cpa|psy\\.?d|pharm\\.?d)\\.?$").matches(w) || Regex("^(?:M\\.?D|J\\.?D)\\.?$").matches(w) && p.any { x -> x.any { it.isLowerCase() } }
        while (p.size > 2 && letters(p.last())) after.add(0, p.removeAt(p.size - 1))
        val before = ArrayList<String>(); while (p.size > 1 && TITLE.matches(p.first())) before += p.removeAt(0)
        // "Okafor-Smith, Lena": what comes after the comma is a name, not letters after one.
        if (bits.size == 2 && p.size == 1 && before.isEmpty() && !bits[1].split(Regex("\\s+")).all { AFTER.matches(it) }) return Name(p[0], bits[1], "", "")
        return Name(p.lastOrNull().orEmpty(), p.dropLast(1).joinToString(" "), before.joinToString(" "), after.joinToString(", "))
    }
    /** "Jane R. Doe" → "N:Doe;Jane R.;;;". */
    fun nameLine(full: String): String = name(full).let { "N:${esc(it.family)};${esc(it.given)};;${esc(it.before)};${esc(it.after)}" }

    fun of(name: String, org: String = "", title: String = "", phones: List<String> = emptyList(), emails: List<String> = emptyList(), url: String = "", address: String = "", note: String = "",
           phoneType: String = "", emailType: String = "", end: String = "\n"): String {
        val fn = name.ifBlank { org.ifBlank { emails.firstOrNull { it.isNotBlank() } ?: phones.firstOrNull { it.isNotBlank() }.orEmpty() } }
        val v = arrayListOf("BEGIN:VCARD", "VERSION:3.0", nameLine(name), "FN:" + esc(fn))
        if (org.isNotBlank()) v += "ORG:" + esc(org)
        if (title.isNotBlank()) v += "TITLE:" + esc(title)
        phones.filter { it.isNotBlank() }.forEach { v += "TEL$phoneType:" + it.trim() }
        emails.filter { it.isNotBlank() }.forEach { v += "EMAIL$emailType:" + it.trim() }
        if (url.isNotBlank()) v += "URL:" + url.trim()
        if (address.isNotBlank()) v += "ADR;TYPE=WORK:;;" + esc(address) + ";;;;"
        if (note.isNotBlank()) v += "NOTE:" + esc(note)
        v += "END:VCARD"
        return v.joinToString(end)
    }
}
