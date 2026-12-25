package com.handytools.app.tools.details

import android.content.ContentProviderOperation
import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds
import java.util.Base64

/**
 * Ask for details (twin of iOS DetailsAsk): no server, free forever.
 * 1. Tenzy makes a link to Tenzy's web page with the request after "#".
 * 2. The friend fills in only what they want and sends a reply link back. Their details ride after "#", which
 *    browsers never send to any website, so nothing is uploaded or stored online.
 * 3. Tapping the reply opens Tenzy (tenzy://details?d=…), which shows exactly what came and saves what you choose.
 */
object DetailsAsk {
    const val PAGE = "https://manan99991.github.io/tenzy/d.html"
    val fields = listOf("birthday" to "Birthday", "phone" to "Phone", "email" to "Email", "address" to "Address", "work" to "Company or job")

    data class Ask(val id: String, val from: String, val to: String?, val work: Boolean, val f: List<String>)

    data class Reply(
        val id: String? = null, val work: Boolean = false, val name: String? = null, val birthday: String? = null,
        val phone: String? = null, val email: String? = null, val address: String? = null,
        val company: String? = null, val title: String? = null, val note: String? = null,
    ) {
        /** "1990-03-14" or "-03-14" → (year or null, month, day). */
        val birthdayParts: Triple<Int?, Int, Int>?
            get() {
                val m = Regex("""^(\d{4})?-(\d{2})-(\d{2})$""").matchEntire(birthday ?: return null) ?: return null
                val y = m.groupValues[1].toIntOrNull()?.takeIf { it > 1800 }
                val mo = m.groupValues[2].toInt(); val d = m.groupValues[3].toInt()
                return if (mo in 1..12 && d in 1..31) Triple(y, mo, d) else null
            }
        val isEmpty: Boolean get() = listOf(name, birthday, phone, email, address, company, title).all { it.isNullOrBlank() }
    }

    // Links

    fun b64url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    fun unb64url(s: String): ByteArray? = runCatching { Base64.getUrlDecoder().decode(s) }.getOrNull()

    private fun q(s: String): String = buildString {
        append('"')
        for (c in s) when {
            c == '"' -> append("\\\""); c == '\\' -> append("\\\\"); c == '\n' -> append("\\n")
            c < ' ' -> append(String.format("\\u%04x", c.code)); else -> append(c)
        }
        append('"')
    }

    fun askJson(a: Ask): String = buildString {
        append("{\"v\":1,\"id\":").append(q(a.id)).append(",\"from\":").append(q(a.from))
        if (!a.to.isNullOrBlank()) append(",\"to\":").append(q(a.to))
        append(",\"k\":").append(q(if (a.work) "work" else "personal"))
        append(",\"f\":[").append(a.f.joinToString(",") { q(it) }).append("]}")
    }

    fun askLink(a: Ask): String = PAGE + "#a=" + b64url(askJson(a).toByteArray())

    fun message(a: Ask, link: String): String {
        val hi = if (!a.to.isNullOrBlank()) "Hi ${a.to}! " else "Hi! "
        val what = a.f.mapNotNull { k -> fields.firstOrNull { it.first == k }?.second?.lowercase() }
        val list = if (what.size > 1) what.dropLast(1).joinToString(", ") + " and " + what.last() else what.firstOrNull() ?: "details"
        return hi + com.handytools.app.I18n.f("Could you share your %@ so I have them right? Fill in only what you're happy to — it takes a minute and nothing is stored online: %@", list, link)
    }

    /** A flat JSON object of strings and numbers (what the web page sends back). Arrays and nesting are skipped. */
    fun parseFlat(json: String): Map<String, String>? {
        val s = json.trim()
        if (!s.startsWith("{") || !s.endsWith("}")) return null
        val out = HashMap<String, String>()
        var i = 1
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun str(): String? {
            if (s.getOrNull(i) != '"') return null
            i++
            val sb = StringBuilder()
            while (i < s.length) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        val e = s.getOrNull(i++) ?: return null
                        when (e) {
                            'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r'); 'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                            'u' -> { if (i + 4 > s.length) return null; sb.append(s.substring(i, i + 4).toIntOrNull(16)?.toChar() ?: return null); i += 4 }
                            else -> sb.append(e)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            return null
        }
        while (true) {
            ws()
            if (s.getOrNull(i) == '}') return out
            val k = str() ?: return null
            ws(); if (s.getOrNull(i) != ':') return null; i++; ws()
            when (s.getOrNull(i)) {
                '"' -> out[k] = str() ?: return null
                '[', '{' -> {   // skip a nested value
                    var depth = 0; var inStr = false
                    while (i < s.length) {
                        val c = s[i++]
                        if (inStr) { if (c == '\\') i++ else if (c == '"') inStr = false; continue }
                        if (c == '"') inStr = true else if (c == '[' || c == '{') depth++ else if (c == ']' || c == '}') { depth--; if (depth == 0) break }
                    }
                }
                else -> { val st = i; while (i < s.length && s[i] != ',' && s[i] != '}') i++; out[k] = s.substring(st, i).trim() }
            }
            ws()
            when (s.getOrNull(i)) { ',' -> i++; '}' -> return out; else -> return null }
        }
    }

    /** A reply from any form it arrives in: tenzy://details?d=…, the web page's …#r=…, or a message containing it. */
    fun reply(text: String): Reply? {
        val packed = Regex("""tenzy://details\?d=([A-Za-z0-9_-]+)""").find(text)?.groupValues?.get(1)
            ?: Regex("""#r=([A-Za-z0-9_-]+)""").find(text)?.groupValues?.get(1) ?: return null
        val bytes = unb64url(packed) ?: return null
        if (bytes.size >= 8_000) return null
        val m = parseFlat(String(bytes, Charsets.UTF_8)) ?: return null
        fun clip(k: String, n: Int): String? = m[k]?.replace(Regex("[\\u0000-\\u001F]"), " ")?.trim()?.takeIf { it.isNotEmpty() }?.take(n)
        val r = Reply(id = clip("id", 24), work = m["k"] == "work", name = clip("name", 80), birthday = clip("birthday", 10),
            phone = clip("phone", 40), email = clip("email", 120), address = clip("address", 300),
            company = clip("company", 80), title = clip("title", 80), note = clip("note", 140))
        val fixed = if (r.birthdayParts == null) r.copy(birthday = null) else r
        return if (fixed.isEmpty) null else fixed
    }

    // Who you've asked

    data class Sent(val id: String, val to: String, val at: Long, val answered: Boolean)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("details", Context.MODE_PRIVATE)
    fun sent(ctx: Context): List<Sent> = prefs(ctx).getString("sent", "").orEmpty().lines().mapNotNull { l ->
        val p = l.split('\t'); if (p.size < 4) null else Sent(p[0], p[1], p[2].toLongOrNull() ?: 0, p[3] == "1")
    }
    private fun store(ctx: Context, list: List<Sent>) = prefs(ctx).edit().putString("sent",
        list.take(50).joinToString("\n") { "${it.id}\t${it.to.replace('\t', ' ').replace('\n', ' ')}\t${it.at}\t${if (it.answered) 1 else 0}" }).apply()
    fun noteSent(ctx: Context, s: Sent) = store(ctx, listOf(s) + sent(ctx))
    fun markAnswered(ctx: Context, id: String?) { if (id != null) store(ctx, sent(ctx).map { if (it.id == id) it.copy(answered = true) else it }) }

    // Saving to Contacts

    fun digits(s: String) = s.filter { it.isDigit() }.takeLast(10)

    /** An existing contact that's clearly this person: same phone (last 10 digits) or email, else the same full name. */
    fun findExisting(ctx: Context, r: Reply): Long? {
        val cr = ctx.contentResolver
        r.phone?.takeIf { digits(it).length >= 7 }?.let { p ->
            cr.query(CommonDataKinds.Phone.CONTENT_URI, arrayOf(CommonDataKinds.Phone.RAW_CONTACT_ID, CommonDataKinds.Phone.NUMBER), null, null, null)?.use { c ->
                while (c.moveToNext()) if (digits(c.getString(1).orEmpty()) == digits(p)) return c.getLong(0)
            }
        }
        r.email?.let { e ->
            cr.query(CommonDataKinds.Email.CONTENT_URI, arrayOf(CommonDataKinds.Email.RAW_CONTACT_ID), "lower(${CommonDataKinds.Email.ADDRESS}) = ?", arrayOf(e.lowercase()), null)?.use { c ->
                if (c.moveToFirst()) return c.getLong(0)
            }
        }
        r.name?.takeIf { it.contains(' ') }?.let { n ->
            cr.query(ContactsContract.Data.CONTENT_URI, arrayOf(ContactsContract.Data.RAW_CONTACT_ID),
                "${ContactsContract.Data.MIMETYPE} = ? AND lower(${CommonDataKinds.StructuredName.DISPLAY_NAME}) = ?",
                arrayOf(CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE, n.lowercase()), null)?.use { c -> if (c.moveToFirst()) return c.getLong(0) }
        }
        return null
    }

    private fun has(ctx: Context, raw: Long, mime: String, col: String, match: (String) -> Boolean): Boolean =
        ctx.contentResolver.query(ContactsContract.Data.CONTENT_URI, arrayOf(col), "${ContactsContract.Data.RAW_CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
            arrayOf(raw.toString(), mime), null)?.use { c -> var f = false; while (c.moveToNext()) if (match(c.getString(0).orEmpty())) f = true; f } ?: false

    /** Writes the reply into Contacts: adds what's missing to [existing] (never removes or overwrites) or makes a new contact. */
    fun save(ctx: Context, r: Reply, existing: Long?) {
        val ops = ArrayList<ContentProviderOperation>()
        val back: Int
        fun row(mime: String): ContentProviderOperation.Builder {
            val b = ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).withValue(ContactsContract.Data.MIMETYPE, mime)
            return if (existing != null) b.withValue(ContactsContract.Data.RAW_CONTACT_ID, existing) else b.withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
        }
        if (existing == null) {
            ops += ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null).withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null).build()
            back = 0
            r.name?.let { ops += row(CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE).withValue(CommonDataKinds.StructuredName.DISPLAY_NAME, it).build() }
        } else back = -1
        fun missing(mime: String, col: String, match: (String) -> Boolean) = existing == null || !has(ctx, existing, mime, col, match)
        r.phone?.let { p -> if (missing(CommonDataKinds.Phone.CONTENT_ITEM_TYPE, CommonDataKinds.Phone.NUMBER) { digits(it) == digits(p) })
            ops += row(CommonDataKinds.Phone.CONTENT_ITEM_TYPE).withValue(CommonDataKinds.Phone.NUMBER, p)
                .withValue(CommonDataKinds.Phone.TYPE, if (r.work) CommonDataKinds.Phone.TYPE_WORK else CommonDataKinds.Phone.TYPE_MOBILE).build() }
        r.email?.let { e -> if (missing(CommonDataKinds.Email.CONTENT_ITEM_TYPE, CommonDataKinds.Email.ADDRESS) { it.equals(e, true) })
            ops += row(CommonDataKinds.Email.CONTENT_ITEM_TYPE).withValue(CommonDataKinds.Email.ADDRESS, e)
                .withValue(CommonDataKinds.Email.TYPE, if (r.work) CommonDataKinds.Email.TYPE_WORK else CommonDataKinds.Email.TYPE_HOME).build() }
        r.address?.let { a -> if (missing(CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE, CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS) { it.replace("\n", " ") == a })
            ops += row(CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE).withValue(CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS, a)
                .withValue(CommonDataKinds.StructuredPostal.TYPE, if (r.work) CommonDataKinds.StructuredPostal.TYPE_WORK else CommonDataKinds.StructuredPostal.TYPE_HOME).build() }
        if ((r.company != null || r.title != null) && missing(CommonDataKinds.Organization.CONTENT_ITEM_TYPE, CommonDataKinds.Organization.COMPANY) { true })
            ops += row(CommonDataKinds.Organization.CONTENT_ITEM_TYPE).withValue(CommonDataKinds.Organization.COMPANY, r.company)
                .withValue(CommonDataKinds.Organization.TITLE, r.title).build()
        r.birthdayParts?.let { (y, m, d) ->
            if (missing(CommonDataKinds.Event.CONTENT_ITEM_TYPE, CommonDataKinds.Event.TYPE) { it == CommonDataKinds.Event.TYPE_BIRTHDAY.toString() })
                ops += row(CommonDataKinds.Event.CONTENT_ITEM_TYPE).withValue(CommonDataKinds.Event.TYPE, CommonDataKinds.Event.TYPE_BIRTHDAY)
                    .withValue(CommonDataKinds.Event.START_DATE, (y?.toString() ?: "-") + "-" + "%02d-%02d".format(m, d)).build()
        }
        if (back == -1 && ops.isEmpty()) return
        ctx.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
    }
}

/** A reply opened from a message, waiting for its page. */
object DetailsInbox {
    @Volatile var reply: DetailsAsk.Reply? = null
}
