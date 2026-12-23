package com.handytools.app.tools.vault

import java.util.Calendar
import java.util.GregorianCalendar

/**
 * The Vault's reading rules (the iPhone's VaultExpiry and TravelPack): what a document is and when it runs out, read
 * from its own photo; when to remind (6 months and 1 month before); and which items belong in the travel pack. Pure,
 * so a JVM test holds them. Dates are epoch milliseconds in the phone's time zone.
 */
object VaultLogic {
    private val kinds = listOf(
        "passport" to "Passport", "driver" to "Driving license", "driving licen" to "Driving license", "visa" to "Visa",
        "residence permit" to "Residence permit", "identity card" to "ID card", "national id" to "ID card",
        "insurance" to "Insurance card", "membership" to "Membership card", "permit" to "Permit",
    )
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    private fun day(y: Int, m: Int, d: Int): Long? {
        if (m !in 1..12 || d !in 1..31 || y !in 1900..2200) return null
        val c = GregorianCalendar(y, m - 1, 1, 12, 0)
        if (d > c.getActualMaximum(Calendar.DAY_OF_MONTH)) return null
        c.set(Calendar.DAY_OF_MONTH, d)
        return c.timeInMillis
    }

    private fun year(s: String): Int { val y = s.toInt(); return if (y < 100) 2000 + y else y }

    /** Every date printed in [s]: 05/06/2028, 2028-06-05, 5 Jun 2028, June 5, 2028. */
    fun dates(s: String, dayFirst: Boolean = true): List<Long> {
        val out = mutableListOf<Long>()
        Regex("""\b(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})\b""").findAll(s).forEach { m ->
            day(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())?.let(out::add)
        }
        Regex("""\b(\d{1,2})[/.\-](\d{1,2})[/.\-](\d{4}|\d{2})\b""").findAll(s).forEach { m ->
            val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt(); val y = year(m.groupValues[3])
            (if (dayFirst) day(y, b, a) ?: day(y, a, b) else day(y, a, b) ?: day(y, b, a))?.let(out::add)
        }
        Regex("""\b(\d{1,2})\s*([A-Za-z]{3,9})\.?\s*(\d{4}|\d{2})\b""").findAll(s).forEach { m ->
            val mo = months.indexOf(m.groupValues[2].lowercase().take(3)) + 1
            if (mo > 0) day(year(m.groupValues[3]), mo, m.groupValues[1].toInt())?.let(out::add)
        }
        Regex("""\b([A-Za-z]{3,9})\.?\s+(\d{1,2}),?\s+(\d{4})\b""").findAll(s).forEach { m ->
            val mo = months.indexOf(m.groupValues[1].lowercase().take(3)) + 1
            if (mo > 0) day(m.groupValues[3].toInt(), mo, m.groupValues[2].toInt())?.let(out::add)
        }
        return out
    }

    /** "EXP 08/29" or "08/2029" on cards: the last day of that month. */
    fun monthYear(s: String): Long? {
        val m = Regex("""\b(0?[1-9]|1[0-2])\s?/\s?(\d{4}|\d{2})\b""").find(s) ?: return null
        val y = year(m.groupValues[2]); val mo = m.groupValues[1].toInt()
        val c = GregorianCalendar(y, mo - 1, 1, 12, 0)
        c.set(Calendar.DAY_OF_MONTH, c.getActualMaximum(Calendar.DAY_OF_MONTH))
        return c.timeInMillis
    }

    /** A passport's machine-readable line: its expiry (YYMMDD, characters 22–27 of the second line). */
    fun mrzExpiry(text: String): Long? {
        // Line 2 of a passport: number(9) check(1) nation(3) birth YYMMDD check sex expiry YYMMDD …
        val line = text.lines().map { it.replace(" ", "").uppercase() }.firstOrNull {
            it.length in 40..46 && Regex("^[A-Z0-9<]{9}[0-9][A-Z<]{3}[0-9]{6}[0-9][MF<X][0-9]{6}").containsMatchIn(it)
        } ?: return null
        val d = line.substring(21, 27).takeIf { it.all(Char::isDigit) } ?: return null
        return day(2000 + d.substring(0, 2).toInt(), d.substring(2, 4).toInt(), d.substring(4, 6).toInt())
    }

    /** What it is and when it expires, from the text on the document. */
    fun read(text: String, now: Long): Pair<String?, Long?> {
        val low = text.lowercase()
        val name = kinds.firstOrNull { low.contains(it.first) }?.second
        mrzExpiry(text)?.let { return (name ?: "Passport") to it }
        val american = Regex("""\b(usa|united states|driver license|driver's license|dl\s?(no|#|\d))\b""").containsMatchIn(low)
        val lines = text.lines()
        val label = Regex("""(?i)\b(expir\w*|valid (until|thru|through|to)|date of expiry|exp\.?|end date|renew by)\b""")
        for ((i, l) in lines.withIndex()) {
            if (!label.containsMatchIn(l)) continue
            val here = l + " " + lines.getOrElse(i + 1) { "" }
            val d = dates(here, !american).firstOrNull() ?: monthYear(here)
            if (d != null) return name to d
        }
        return name to dates(text, !american).filter { it > now }.maxOrNull()
    }

    /** The reminder moments still ahead: 6 months and 1 month before, at 9:00. Pairs of (months before, when). */
    fun reminders(expires: Long, now: Long): List<Pair<Int, Long>> = listOf(6, 1).mapNotNull { m ->
        val c = Calendar.getInstance().apply { timeInMillis = expires; add(Calendar.MONTH, -m); set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        if (c.timeInMillis > now) m to c.timeInMillis else null
    }

    private val travelWords = listOf("passport", "visa", "permit", "insurance", "licence", "license", "boarding", "ticket", "booking",
        "itinerary", "reservation", "vaccin", "yellow fever", "id card", "identity")

    /** In the travel pack: what the person chose, or by what it is. */
    fun travel(title: String, chosen: Boolean?): Boolean = chosen ?: travelWords.any { title.lowercase().contains(it) }

    /** What needs doing before a trip: expired, a passport under 6 months, or running out within a month. */
    fun warning(title: String, expires: Long?, now: Long): String? {
        val exp = expires ?: return null
        if (exp < now) return "Expired — renew it before you travel."
        val left = monthsBetween(now, exp)
        if (title.lowercase().contains("passport") && left < 6) return "Under 6 months left — many countries won't let you in. Renew it first."
        if (left < 1) return "Runs out within a month."
        return null
    }

    fun monthsBetween(from: Long, to: Long): Int {
        val a = Calendar.getInstance().apply { timeInMillis = from }; val b = Calendar.getInstance().apply { timeInMillis = to }
        var m = (b.get(Calendar.YEAR) - a.get(Calendar.YEAR)) * 12 + (b.get(Calendar.MONTH) - a.get(Calendar.MONTH))
        if (b.get(Calendar.DAY_OF_MONTH) < a.get(Calendar.DAY_OF_MONTH)) m--
        return m
    }

    fun isVideo(ext: String) = ext.lowercase() in setOf("mov", "mp4", "m4v", "3gp", "avi", "webm", "mkv")

    /** A file's name for the list: its own, unless that's a meaningless code (8BD61237-6442-…, IMG_20261214_093011). */
    fun niceTitle(name: String, ext: String, when_: String): String {
        val code = Regex("^[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-").containsMatchIn(name) ||
            (name.length >= 16 && !name.contains(" ") && name.count { it.isLetter() } < name.length / 3)
        if (!code && name.isNotBlank()) return name
        val kind = when {
            isVideo(ext) -> "Video"
            ext.lowercase() == "pdf" -> "PDF"
            ext.lowercase() in setOf("jpg", "jpeg", "png", "heic", "webp") -> "Picture"
            else -> "File"
        }
        return "$kind · $when_"
    }

    /** Bullets in place of a secret: never fewer than 6 or more than 14, so a short PIN looks like any other. */
    fun mask(secret: String) = "•".repeat(secret.length.coerceIn(6, 14))

    /** What a search shows: every word typed is somewhere in the name or, when [text] gives it, the words. */
    fun <T> found(items: List<T>, query: String, title: (T) -> String, text: (T) -> String): List<T> {
        fun plain(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("[\\u0300-\\u036f]"), "").lowercase()
        val words = plain(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        return if (words.isEmpty()) items else items.filter { i -> val all = plain(title(i) + "\n" + text(i)); words.all { it in all } }
    }
}
