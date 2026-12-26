package com.handytools.app.tools.contacts

import java.time.LocalDate
import java.time.MonthDay

/**
 * The address book as Tenzy sees it (the iPhone's ContactBook, ported 14 Dec): one person per contact, the one-tap
 * finders ("No email" ↔ "Has an email"…) with how many each finds, search, a spreadsheet of anyone, birthdays coming
 * round, and the bulk fixes. Pure, so a JVM test holds every choice.
 */
object ContactBook {
    data class Labeled(val label: String, val value: String)
    data class Birthday(val month: Int, val day: Int, val year: Int? = null)

    data class Person(
        val id: String,
        val given: String = "",
        val family: String = "",
        val company: String = "",
        val title: String = "",
        val phones: List<Labeled> = emptyList(),
        val emails: List<Labeled> = emptyList(),
        val addresses: List<Labeled> = emptyList(),
        val socials: List<Labeled> = emptyList(),
        val birthday: Birthday? = null,
        val hasPhoto: Boolean = false,
        val account: String = "",
        val groups: List<String> = emptyList(),
        val lookup: String = "",
    ) {
        val name: String get() {
            val n = listOf(given, family).filter { it.isNotEmpty() }.joinToString(" ")
            return if (n.isNotEmpty()) n else if (company.isNotEmpty()) company else phones.firstOrNull()?.value ?: emails.firstOrNull()?.value ?: "No name"
        }
        val initials: String get() {
            val parts = listOf(given, family).filter { it.isNotEmpty() }
            return (if (parts.isEmpty()) name.take(1) else parts.joinToString("") { it.take(1) }).uppercase()
        }
        val sortKey: String get() = (if (family.isEmpty()) name else "$family $given").lowercase()
    }

    enum class Filter(val title: String) {
        FAVORITE("Favorites"), EMERGENCY("Emergency"), IMPORTANT("Important"),
        NO_PHONE("No phone number"), HAS_PHONE("Has a phone number"), NO_EMAIL("No email"), HAS_EMAIL("Has an email"),
        NO_FIRST("No first name"), HAS_FIRST("Has a first name"), NO_LAST("No last name"), HAS_LAST("Has a last name"),
        NO_COMPANY("No company"), COMPANY("Has a company"), NO_PHOTO("No photo"), HAS_PHOTO("Has a photo"),
        NO_BIRTHDAY("No birthday"), BIRTHDAY("Has a birthday"), NO_ADDRESS("No address"), HAS_ADDRESS("Has an address"),
        EMAIL_ONLY("Only an email"), PHONE_ONLY("Only a phone number"), NO_MOBILE("No mobile number"), MOBILE("Has a mobile number"),
        WORK("Work"), HOME("Home"), SOCIAL("Social media");

        /** The other side of a pair ("No email" ↔ "Has an email"); null for marks and kinds. */
        val opposite: Filter? get() = pairs.firstOrNull { it.first == this }?.second ?: pairs.firstOrNull { it.second == this }?.first

        companion object {
            val pairs: List<Pair<Filter, Filter>> = listOf(
                NO_PHONE to HAS_PHONE, NO_EMAIL to HAS_EMAIL, NO_FIRST to HAS_FIRST, NO_LAST to HAS_LAST,
                NO_COMPANY to COMPANY, NO_PHOTO to HAS_PHOTO, NO_BIRTHDAY to BIRTHDAY, NO_ADDRESS to HAS_ADDRESS,
                NO_MOBILE to MOBILE, EMAIL_ONLY to PHONE_ONLY)
            val marks = listOf(FAVORITE, EMERGENCY, IMPORTANT)
            val kinds = listOf(WORK, HOME, SOCIAL)
        }
    }

    /** Tenzy's own marks on a contact (kept in Tenzy, on the phone). */
    enum class Tag(val title: String) { FAVORITE("Favorite"), EMERGENCY("Emergency"), IMPORTANT("Important") }

    fun kind(label: String): String {
        val l = label.lowercase()
        return when {
            l.contains("work") -> "work"
            l.contains("home") -> "home"
            l.contains("mobile") || l.contains("iphone") || l.contains("cell") -> "mobile"
            else -> "other"
        }
    }

    fun passes(p: Person, f: Filter, tags: Set<Tag>): Boolean {
        fun blank(s: String) = s.isBlank()
        val all = p.phones + p.emails + p.addresses
        return when (f) {
            Filter.FAVORITE -> tags.contains(Tag.FAVORITE)
            Filter.EMERGENCY -> tags.contains(Tag.EMERGENCY)
            Filter.IMPORTANT -> tags.contains(Tag.IMPORTANT)
            Filter.NO_PHONE -> p.phones.isEmpty()
            Filter.HAS_PHONE -> p.phones.isNotEmpty()
            Filter.NO_EMAIL -> p.emails.isEmpty()
            Filter.HAS_EMAIL -> p.emails.isNotEmpty()
            Filter.NO_FIRST -> blank(p.given)
            Filter.HAS_FIRST -> !blank(p.given)
            Filter.NO_LAST -> blank(p.family)
            Filter.HAS_LAST -> !blank(p.family)
            Filter.NO_COMPANY -> blank(p.company)
            Filter.COMPANY -> !blank(p.company)
            Filter.NO_PHOTO -> !p.hasPhoto
            Filter.HAS_PHOTO -> p.hasPhoto
            Filter.NO_BIRTHDAY -> p.birthday == null
            Filter.BIRTHDAY -> p.birthday != null
            Filter.NO_ADDRESS -> p.addresses.isEmpty()
            Filter.HAS_ADDRESS -> p.addresses.isNotEmpty()
            Filter.EMAIL_ONLY -> p.phones.isEmpty() && p.emails.isNotEmpty()
            Filter.PHONE_ONLY -> p.phones.isNotEmpty() && p.emails.isEmpty()
            Filter.NO_MOBILE -> p.phones.none { kind(it.label) == "mobile" }
            Filter.MOBILE -> p.phones.any { kind(it.label) == "mobile" }
            Filter.WORK -> p.company.isNotEmpty() || all.any { kind(it.label) == "work" }
            Filter.HOME -> all.any { kind(it.label) == "home" }
            Filter.SOCIAL -> p.socials.isNotEmpty()
        }
    }

    fun counts(people: List<Person>, tags: Map<String, Set<Tag>>): Map<Filter, Int> =
        Filter.values().associateWith { f -> people.count { passes(it, f, tags[it.id] ?: emptySet()) } }

    /** Search by any part of the name, company, job title, email, or the digits of a number. */
    fun matches(p: Person, query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        val digits = q.filter { it.isDigit() }
        if (digits.length >= 3 && q.all { it.isDigit() || " +-()".contains(it) }) return p.phones.any { it.value.filter { c -> c.isDigit() }.contains(digits) }
        val hay = (listOf(p.name, p.company, p.title) + p.emails.map { it.value } + p.socials.map { it.value }).joinToString(" ").lowercase()
        return q.split(' ').filter { it.isNotEmpty() }.all { hay.contains(it) }
    }

    fun filtered(people: List<Person>, query: String, filters: Set<Filter>, group: String?, account: String?, tags: Map<String, Set<Tag>>): List<Person> =
        people.filter { p ->
            (group == null || p.groups.contains(group)) && (account == null || p.account == account) &&
                matches(p, query) && filters.all { passes(p, it, tags[p.id] ?: emptySet()) }
        }.sortedBy { it.sortKey }

    // ---------------------------------------------------------------- spreadsheet

    fun csvCell(s: String): String = if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    val csvHeader = listOf("Name", "First name", "Last name", "Company", "Job title", "Mobile", "Work phone", "Home phone", "Other phones",
        "Emails", "Address", "Birthday", "Social", "Marks", "Account")

    /** A spreadsheet that opens in Sheets or Excel, one row per person. */
    fun csv(people: List<Person>, tags: Map<String, Set<Tag>> = emptyMap()): String {
        fun phones(p: Person, k: String) = p.phones.filter { kind(it.label) == k }.joinToString("; ") { it.value }
        val rows = people.map { p ->
            val b = p.birthday
            val bday = if (b == null) "" else if (b.year != null) String.format(java.util.Locale.ROOT, "%04d-%02d-%02d", b.year, b.month, b.day)
                else String.format(java.util.Locale.ROOT, "--%02d-%02d", b.month, b.day)
            listOf(p.name, p.given, p.family, p.company, p.title, phones(p, "mobile"), phones(p, "work"), phones(p, "home"), phones(p, "other"),
                p.emails.joinToString("; ") { it.value }, p.addresses.firstOrNull()?.value?.replace("\n", ", ") ?: "", bday,
                p.socials.joinToString("; ") { "${it.label}: ${it.value}" }, (tags[p.id] ?: emptySet()).map { it.title }.sorted().joinToString("; "), p.account)
                .joinToString(",") { csvCell(it) }
        }
        return (listOf(csvHeader.joinToString(",")) + rows).joinToString("\r\n") + "\r\n"
    }

    // ---------------------------------------------------------------- birthdays

    /** The next time a birthday comes round (today counts). Feb 29 comes round within four years. */
    fun nextBirthday(b: Birthday, today: LocalDate): LocalDate? {
        for (y in today.year..today.year + 4) {
            val d = runCatching { LocalDate.of(y, b.month, b.day) }.getOrNull() ?: continue
            if (!d.isBefore(today)) return d
        }
        return null
    }

    fun upcoming(people: List<Person>, today: LocalDate, limit: Int = 24): List<Pair<Person, LocalDate>> =
        people.mapNotNull { p -> p.birthday?.let { b -> nextBirthday(b, today)?.let { p to it } } }.sortedBy { it.second }.take(limit)

    fun age(b: Birthday, on: LocalDate): Int? { val y = b.year ?: return null; return if (y > 1800) on.year - y else null }

    fun ordinal(n: Int): String {
        val s = if (n % 100 in 11..13) "th" else listOf("th", "st", "nd", "rd", "th", "th", "th", "th", "th", "th")[n % 10]
        return "$n$s"
    }

    /** A birthday wish ready to send, with the milestone when the year is known. */
    fun birthdayWish(p: Person, on: LocalDate): String {
        val first = if (p.given.isEmpty()) p.name else p.given
        val a = p.birthday?.let { age(it, on) }
        if (a != null && a > 0 && (a % 10 == 0 || a == 18 || a == 21)) return com.handytools.app.I18n.f("Happy %@ birthday, %@! 🎉 What a milestone — hope it's a brilliant day.", ordinal(a), first)
        return com.handytools.app.I18n.f("Happy birthday, %@! 🎂 Hope you have a wonderful day.", first)
    }

    fun birthdayMessage(p: Person, on: LocalDate): Pair<String, String> {
        val turning = p.birthday?.let { age(it, on) }?.let { " — turning $it" } ?: ""
        val reach = p.phones.firstOrNull()?.let { com.handytools.app.I18n.f(" Call or text: %@.", it.value) } ?: ""
        return com.handytools.app.I18n.f("%@'s birthday is tomorrow%@", p.name, turning) to com.handytools.app.I18n.f("Don't forget to wish them.%@", reach)
    }

    fun parseBirthday(raw: String?): Birthday? {
        val s = raw?.trim().orEmpty()
        Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})""").find(s)?.let { m ->
            val (y, mo, d) = m.destructured
            return valid(mo.toInt(), d.toInt())?.copy(year = y.toInt().takeIf { it > 1800 })
        }
        Regex("""^--(\d{1,2})-?(\d{1,2})""").find(s)?.let { m -> return valid(m.groupValues[1].toInt(), m.groupValues[2].toInt()) }
        return null
    }
    private fun valid(m: Int, d: Int): Birthday? = runCatching { MonthDay.of(m, d); Birthday(m, d) }.getOrNull()

    // ---------------------------------------------------------------- bulk fixes

    enum class BulkField(val title: String, val prompt: String) {
        COMPANY("Set company", "Company name (leave empty to clear)"),
        JOB_TITLE("Set job title", "Job title (leave empty to clear)"),
        COUNTRY_CODE("Add country code to phone numbers", "Country code, e.g. +1 or +44"),
    }

    /** A local number → international. "+…" and "00…" are left alone (null); one leading trunk 0 is dropped. */
    fun withCountryCode(number: String, raw: String): String? {
        val code = raw.filter { it.isDigit() }
        val t = number.trim()
        if (code.isEmpty() || t.startsWith("+") || t.startsWith("00")) return null
        val digits = t.filter { it.isDigit() }
        if (digits.length < 7) return null
        if (code == "1" && digits.length == 11 && digits.startsWith("1")) {
            val afterOne = t.dropWhile { !it.isDigit() }.drop(1)
            return "+1 " + afterOne.trim()
        }
        var rest = t
        val i = rest.indexOfFirst { it.isDigit() }
        if (i >= 0 && rest[i] == '0') rest = rest.removeRange(i, i + 1)
        return "+$code " + rest.trim()
    }

    /** The dialling code for a phone's country, for the country-code fix's starting value. */
    fun callingCode(country: String): String = when (country.uppercase()) {
        "US", "CA" -> "+1"; "GB" -> "+44"; "IN" -> "+91"; "AU" -> "+61"; "DE" -> "+49"; "FR" -> "+33"; "ES" -> "+34"; "IT" -> "+39"
        "PT" -> "+351"; "BR" -> "+55"; "MX" -> "+52"; "JP" -> "+81"; "CN" -> "+86"; "IE" -> "+353"; "NZ" -> "+64"; "ZA" -> "+27"
        "NL" -> "+31"; "SG" -> "+65"; "AE" -> "+971"; else -> "+1"
    }

    // MARK: plan a call or visit (the iPhone's ContactBook.PlanKind / leaveBy / planMessage)

    enum class PlanKind(val title: String) { CALL("Call"), VISIT("Visit"), MEETING("Meet") }

    /** When to set off: the start, less the drive, less a few minutes to park and walk in. Null without a drive time. */
    fun leaveBy(start: java.time.LocalDateTime, travelMinutes: Int?, buffer: Int = 10): java.time.LocalDateTime? {
        val t = travelMinutes ?: return null
        if (t <= 0) return null
        return start.minusMinutes((t + buffer).toLong())
    }

    /**
     * About how long the drive is from a straight-line distance: roads wind (about 1.3× the straight line) and town
     * driving averages about 35 km/h, plus a few minutes to get going. An estimate, and the page says so.
     */
    fun driveMinutes(km: Double): Int = maxOf(1, Math.ceil(km * 1.3 / 35.0 * 60.0 + 3).toInt())

    /** The alert's title and words: who, when, the number or address, and the note. */
    fun planMessage(p: Person, kind: PlanKind, start: java.time.LocalDateTime, travelMinutes: Int?, note: String, leaving: Boolean,
                    clock: (java.time.LocalDateTime) -> String = { java.time.format.DateTimeFormatter.ofPattern("h:mm a").format(it) }): Pair<String, String> {
        val at = clock(start)
        val phone = p.phones.firstOrNull()?.value
        val addr = p.addresses.firstOrNull()?.value?.replace("\n", ", ")
        val lines = ArrayList<String>()
        if (note.isNotBlank()) lines += note.trim()
        return when (kind) {
            PlanKind.CALL -> {
                phone?.let { lines += "Number: $it" }
                com.handytools.app.I18n.f("Time to call %@", p.name) to (if (lines.isEmpty()) com.handytools.app.I18n.t("Tap to call.") else lines.joinToString(" · "))
            }
            PlanKind.VISIT, PlanKind.MEETING -> {
                addr?.let { lines += it }; phone?.let { lines += it }
                if (leaving && travelMinutes != null) com.handytools.app.I18n.f("Leave now for %@ — %@ min drive", p.name, travelMinutes) to (com.handytools.app.I18n.f("You're due at %@. ", at) + lines.joinToString(" · "))
                else "${if (kind == PlanKind.VISIT) "Visit" else "Meeting with"} ${p.name} at $at" to lines.joinToString(" · ")
            }
        }
    }
}
