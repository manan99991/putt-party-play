package com.handytools.app.tools

/**
 * A contact card, written so every phone and mail app reads it back as it was: a comma or a semicolon in a name or a company
 * ("Smith, Jones & Co") used to end the field there, and iPhones and Outlook refuse a card with no name parts.
 */
object VCard {
    fun esc(s: String): String = s.trim().replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r\n", "\n").replace("\n", "\\n")

    /** "Jane R. Doe" → "N:Doe;Jane R.;;;". */
    fun nameLine(full: String): String {
        val p = full.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return "N:${esc(p.lastOrNull().orEmpty())};${esc(p.dropLast(1).joinToString(" "))};;;"
    }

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
