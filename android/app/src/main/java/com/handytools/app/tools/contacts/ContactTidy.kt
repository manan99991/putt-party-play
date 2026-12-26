package com.handytools.app.tools.contacts

import android.content.ContentProviderOperation
import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds

/**
 * "Tidy names and numbers" (the iPhone's ContactTidy, 24 Dec): names in capitals, "Smith, John" in one box, "gmial.com", the same
 * number twice, numbers without their country code: found all at once, each shown as it is and as it would be, and changed only
 * where ticked. The finding is pure and unit-tested; the phone's contacts are read and written at the bottom.
 */
object ContactTidy {
    data class Card(val id: String = "", val given: String = "", val family: String = "", val company: String = "",
                    val numbers: List<String> = emptyList(), val emails: List<String> = emptyList())
    enum class Kind(val title: String) { NAME("Names"), EMAIL("Email addresses"), NUMBER("Numbers saved twice"), CODE("Add the country code") }
    /** [card]: the whole card as it will be with this fix alone. */
    data class Fix(val id: String, val contact: String, val who: String, val kind: Kind, val was: String, val now: String, val card: Card)

    private val notFirst = setOf("jr", "sr", "phd", "md", "inc", "llc", "ltd", "dds", "esq")

    fun fixes(c: Card, region: String?): List<Fix> {
        val out = ArrayList<Fix>()
        val who = listOf(c.given, c.family).filter { it.isNotEmpty() }.joinToString(" ")
        val shown = if (who.isEmpty()) (if (c.company.isEmpty()) (c.emails.firstOrNull() ?: c.numbers.firstOrNull() ?: "") else c.company) else who
        fun add(k: Kind, n: Int, was: String, now: String, x: Card) { if (x != c) out += Fix("${c.id}-${k.name.lowercase()}-$n", c.id, shown, k, was, now, x) }
        // Names.
        var g = plain(c.given); var f = plain(c.family)
        if (f.isEmpty() && g.count { it == ',' } == 1) {
            val comma = g.indexOf(',')
            val last = plain(g.substring(0, comma)); val first = plain(g.substring(comma + 1))
            if (last.isNotEmpty() && first.isNotEmpty() && first.lowercase().filter { it.isLetter() } !in notFirst) { g = first; f = last }
        }
        if (g.isEmpty() && f.isEmpty() && c.company.isEmpty()) c.emails.firstOrNull()?.let { named(it) }?.let { g = it.first; f = it.second }
        val shout = (g + f).filter { it.isLetter() }
        if (shout.length >= 4 && latin(shout) && (shout == shout.uppercase() || shout == shout.lowercase())) { g = nice(g); f = nice(f, family = g.isNotEmpty()) }
        if (g != c.given || f != c.family) add(Kind.NAME, 0, if (who.isEmpty()) shown else who, listOf(g, f).filter { it.isNotEmpty() }.joinToString(" "), c.copy(given = g, family = f))
        // Addresses that can't be right.
        c.emails.forEachIndexed { i, e -> val n = mail(e); if (n != e) add(Kind.EMAIL, i, e, n, c.copy(emails = c.emails.toMutableList().also { it[i] = n })) }
        // One number written two ways.
        val once = distinct(c.numbers)
        if (once.size < c.numbers.size) add(Kind.NUMBER, 0, c.numbers.joinToString(", "), once.joinToString(", "), c.copy(numbers = once))
        else if (region != null) codes[region]?.let { code ->
            c.numbers.forEachIndexed { i, n -> if (local(n, region)) ContactBook.withCountryCode(n, code)?.let { w -> add(Kind.CODE, i, n, w, c.copy(numbers = c.numbers.toMutableList().also { it[i] = w })) } }
        }
        return out
    }

    fun plain(s: String): String = s.replace(Regex("\\s+"), " ").trim()
    private fun latin(s: String) = s.all { it.code < 0x250 }

    private val small = setOf("van", "von", "der", "den", "de", "da", "di", "del", "della", "la", "le", "bin", "ibn", "al", "dos", "das", "do", "y", "e", "zu", "ter", "ten")
    private val keep = setOf("II", "III", "IV", "MD", "PHD", "DDS", "CPA", "RN")

    /** "MARY-ANNE O'BRIEN" → "Mary-Anne O'Brien", "JAN VAN DER BERG" → "Jan van der Berg", "RONALD MCDONALD III" → "Ronald McDonald III". */
    fun nice(s: String, family: Boolean = false): String = s.split(" ").filter { it.isNotEmpty() }.mapIndexed { i, w ->
        when {
            w.uppercase() in keep -> if (w.uppercase() == "PHD") "PhD" else w.uppercase()
            // A family name that begins with one keeps it small, unless it's the whole name ("Do", "Le").
            (i > 0 || (family && s.contains(" "))) && w.lowercase() in small -> w.lowercase()
            else -> {
                val b = StringBuilder(); var up = true
                for (ch in w.lowercase()) { b.append(if (up && ch.isLetter()) ch.uppercaseChar() else ch); if (ch.isLetter()) up = false else if (ch in "-'’.") up = true }
                var o = b.toString()
                if (o.startsWith("Mc") && o.length > 3) o = "Mc" + o[2].uppercaseChar() + o.substring(3)
                if (o.endsWith("'S") || o.endsWith("’S")) o = o.dropLast(1) + "s"
                o
            }
        }
    }.joinToString(" ")

    private val roles = setOf("info", "office", "sales", "contact", "support", "admin", "team", "help", "no", "reply", "noreply", "service", "mail", "hello")

    /** "john.smith@…" → John, Smith. Only when it plainly holds two names. */
    fun named(email: String): Pair<String, String>? {
        val at = email.indexOf('@'); if (at < 0) return null
        val bits = email.substring(0, at).split('.', '_', '-').map { p -> p.filter { it.isLetter() } }.filter { it.length >= 2 }
        if (bits.size != 2 || bits.any { it.lowercase() in roles }) return null
        return nice(bits[0]) to nice(bits[1])
    }

    private val slips = mapOf("gmial.com" to "gmail.com", "gmai.com" to "gmail.com", "gamil.com" to "gmail.com", "gmal.com" to "gmail.com", "gnail.com" to "gmail.com", "gmail.co" to "gmail.com", "gmail.cm" to "gmail.com", "gmail.om" to "gmail.com",
        "hotmial.com" to "hotmail.com", "hotmal.com" to "hotmail.com", "hotmai.com" to "hotmail.com", "hotmail.co" to "hotmail.com", "yaho.com" to "yahoo.com", "yahooo.com" to "yahoo.com", "yhoo.com" to "yahoo.com", "yahoo.co" to "yahoo.com",
        "outlok.com" to "outlook.com", "outloo.com" to "outlook.com", "iclod.com" to "icloud.com", "icoud.com" to "icloud.com", "icloud.co" to "icloud.com")

    /** A slip in a well-known address, put right; anything else is left exactly as it is. */
    fun mail(e: String): String {
        val s = e.replace(Regex("\\s"), "")
        val at = s.lastIndexOf('@'); if (at < 0) return e
        var home = s.substring(at + 1).lowercase()
        if (home.endsWith(".con")) home = home.dropLast(3) + "com"
        home = slips[home] ?: home
        val now = s.substring(0, at + 1) + home
        return if (now.lowercase() == e.lowercase()) e else now
    }

    /** The same number once: "+1 630 555 0100" and "(630) 555-0100". The fuller writing stays. */
    fun distinct(numbers: List<String>): List<String> {
        val out = ArrayList<String>()
        for (n in numbers) { val i = out.indexOfFirst { same(it, n) }; if (i >= 0) { if (digits(n).length > digits(out[i]).length) out[i] = n } else out += n }
        return out
    }
    fun digits(s: String) = s.filter { it.isDigit() }
    fun same(a: String, b: String): Boolean {
        // An extension or a pause code makes it another number.
        if (a.any { it in ",;xX#*" } || b.any { it in ",;xX#*" }) return a == b
        fun bare(s: String) = digits(s).trimStart('0')
        val x = bare(a); val y = bare(b)
        val short = if (x.length <= y.length) x else y; val long = if (x.length <= y.length) y else x
        return short.isNotEmpty() && (short == long || (short.length >= 8 && long.endsWith(short) && long.length - short.length <= 3))
    }

    private val zeroLands = setOf("GB", "DE", "FR", "NL", "BE", "AT", "CH", "SE", "IE", "AU", "NZ", "ZA", "JP", "IN")
    /** Long enough to be a whole number of this country, without its code. Short codes and numbers of elsewhere stay out. */
    private fun local(n: String, region: String): Boolean {
        val d = digits(n)
        if (n.trim().startsWith("+") || d.startsWith("00")) return false
        if (region == "US" || region == "CA") return d.length == 10
        if (region in zeroLands) return (d.startsWith("0") && d.length in 9..12) || (region == "IN" && d.length == 10)
        return d.length in 9..11
    }
    val codes = mapOf("US" to "1", "CA" to "1", "GB" to "44", "IE" to "353", "DE" to "49", "AT" to "43", "CH" to "41", "FR" to "33", "BE" to "32", "NL" to "31", "ES" to "34", "PT" to "351", "IT" to "39", "SE" to "46", "NO" to "47", "DK" to "45", "FI" to "358", "PL" to "48",
        "IN" to "91", "JP" to "81", "CN" to "86", "AU" to "61", "NZ" to "64", "BR" to "55", "MX" to "52", "AR" to "54", "CO" to "57", "CL" to "56", "ZA" to "27", "SG" to "65", "HK" to "852", "AE" to "971")

    /** Several fixes of one contact as one card, each on top of the others. */
    fun merged(fixes: List<Fix>, onto: Card): Card {
        var out = onto
        for (f in fixes) out = when (f.kind) {
            Kind.NAME -> out.copy(given = f.card.given, family = f.card.family)
            Kind.EMAIL -> out.copy(emails = out.emails.map { if (it == f.was) f.now else it })
            Kind.NUMBER -> out.copy(numbers = f.card.numbers)
            Kind.CODE -> out.copy(numbers = out.numbers.map { if (it == f.was) f.now else it })
        }
        return out
    }

    /** Every fix in the address book, by name. */
    fun all(cards: List<Card>, region: String?): List<Fix> = cards.flatMap { fixes(it, region) }.sortedBy { it.who.lowercase() }

    /** Which fixes start ticked: all but the country codes (those only if these people are in your country). */
    fun ticked(fixes: List<Fix>): Set<String> = fixes.filter { it.kind != Kind.CODE }.map { it.id }.toSet()

    // ---------------------------------------------------------------- the phone's contacts

    /** The country the phone is in (the network's, else the SIM's, else the language's). */
    fun region(ctx: Context): String? {
        val tm = ctx.getSystemService(android.telephony.TelephonyManager::class.java)
        return listOf(runCatching { tm?.networkCountryIso }.getOrNull(), runCatching { tm?.simCountryIso }.getOrNull(), java.util.Locale.getDefault().country)
            .firstOrNull { !it.isNullOrBlank() }?.uppercase()
    }

    private class Rows { val names = ArrayList<Long>(); val phones = ArrayList<Triple<Long, Long, String>>(); val emails = ArrayList<Pair<Long, String>>(); var raw = -1L; var card = Card() }

    private fun rows(ctx: Context, only: String? = null): Map<String, Rows> {
        val by = LinkedHashMap<String, Rows>()
        val cols = arrayOf(ContactsContract.Data.CONTACT_ID, ContactsContract.Data.MIMETYPE, ContactsContract.Data._ID, ContactsContract.Data.RAW_CONTACT_ID,
            ContactsContract.Data.DATA1, ContactsContract.Data.DATA2, ContactsContract.Data.DATA3)
        val sel = if (only != null) ContactsContract.Data.CONTACT_ID + "=?" else null
        ctx.contentResolver.query(ContactsContract.Data.CONTENT_URI, cols, sel, only?.let { arrayOf(it) }, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0).toString(); val r = by.getOrPut(id) { Rows().also { it.card = Card(id) } }
                val row = c.getLong(2); val raw = c.getLong(3); if (r.raw < 0) r.raw = raw
                val d1 = c.getString(4).orEmpty()
                when (c.getString(1)) {
                    CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE -> { r.names += row; if (r.card.given.isEmpty() && r.card.family.isEmpty()) r.card = r.card.copy(given = c.getString(5).orEmpty(), family = c.getString(6).orEmpty()) }
                    CommonDataKinds.Organization.CONTENT_ITEM_TYPE -> if (r.card.company.isEmpty()) r.card = r.card.copy(company = d1)
                    CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> if (d1.isNotBlank()) { r.phones += Triple(row, raw, d1.trim()); r.card = r.card.copy(numbers = r.card.numbers + d1.trim()) }
                    CommonDataKinds.Email.CONTENT_ITEM_TYPE -> if (d1.isNotBlank()) { r.emails += row to d1.trim(); r.card = r.card.copy(emails = r.card.emails + d1.trim()) }
                }
            }
        }
        return by
    }

    fun cards(ctx: Context): List<Card> = rows(ctx).values.map { it.card }
    fun scan(ctx: Context): List<Fix> = all(cards(ctx), region(ctx))

    /** Writes the cards. What was there before comes back, to undo with; a card a work account won't let change counts as failed. */
    fun write(ctx: Context, cards: List<Card>): Pair<List<Card>, Int> {
        val before = ArrayList<Card>(); var failed = 0
        val cr = ctx.contentResolver
        for (new in cards) {
            val r = rows(ctx, new.id)[new.id] ?: run { failed++; null } ?: continue
            val old = r.card
            val ops = ArrayList<ContentProviderOperation>()
            fun update(row: Long, vararg kv: Pair<String, String?>) = ops.add(ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                .withSelection(ContactsContract.Data._ID + "=?", arrayOf(row.toString())).apply { kv.forEach { withValue(it.first, it.second) } }.build())
            if (new.given != old.given || new.family != old.family) for (row in r.names) update(row,
                CommonDataKinds.StructuredName.GIVEN_NAME to new.given, CommonDataKinds.StructuredName.FAMILY_NAME to new.family,
                CommonDataKinds.StructuredName.DISPLAY_NAME to listOf(new.given, new.family).filter { it.isNotEmpty() }.joinToString(" "))
            if (new.numbers != old.numbers) {
                if (new.numbers.size == old.numbers.size) r.phones.forEachIndexed { i, p -> if (p.third != new.numbers[i]) update(p.first, CommonDataKinds.Phone.NUMBER to new.numbers[i]) }
                else {
                    // Fewer: the writings no longer wanted go (a fuller writing that replaced one takes its row). More (undo): added back.
                    val left = new.numbers.toMutableList()
                    for (p in r.phones) {
                        val i = left.indexOf(p.third).takeIf { it >= 0 } ?: left.indexOfFirst { same(it, p.third) && it !in r.phones.map { q -> q.third } }
                        if (i >= 0) { if (left[i] != p.third) update(p.first, CommonDataKinds.Phone.NUMBER to left[i]); left.removeAt(i) }
                        else ops.add(ContentProviderOperation.newDelete(ContactsContract.Data.CONTENT_URI).withSelection(ContactsContract.Data._ID + "=?", arrayOf(p.first.toString())).build())
                    }
                    for (n in left) if (r.raw >= 0) ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).withValue(ContactsContract.Data.RAW_CONTACT_ID, r.raw)
                        .withValue(ContactsContract.Data.MIMETYPE, CommonDataKinds.Phone.CONTENT_ITEM_TYPE).withValue(CommonDataKinds.Phone.NUMBER, n)
                        .withValue(CommonDataKinds.Phone.TYPE, CommonDataKinds.Phone.TYPE_MOBILE).build())
                }
            }
            if (new.emails != old.emails && new.emails.size == old.emails.size) r.emails.forEachIndexed { i, e -> if (e.second != new.emails[i]) update(e.first, CommonDataKinds.Email.ADDRESS to new.emails[i]) }
            if (ops.isEmpty()) continue
            if (runCatching { cr.applyBatch(ContactsContract.AUTHORITY, ops) }.isSuccess) before += old else failed++
        }
        return before to failed
    }
}
