package com.handytools.app.tools.contacts

import android.content.ContentProviderOperation
import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import java.io.File

/** One aggregated contact plus the raw-contact rows behind it (needed to merge). */
data class ContactRec(
    val contactId: Long,
    val rawIds: MutableList<Long> = mutableListOf(),
    var name: String = "",
    val numbers: MutableSet<String> = linkedSetOf(),
    val emails: MutableSet<String> = linkedSetOf(),
    var lookupKey: String? = null
) {
    val hasName get() = name.isNotBlank()
    val hasNumber get() = numbers.isNotEmpty()
    fun normName() = name.lowercase().filter { it.isLetterOrDigit() }
    fun normNumbers() = numbers.map { it.filter(Char::isDigit).takeLast(10) }.filter { it.length >= 7 }
    fun whyIncomplete(): String = when {
        !hasName && !hasNumber -> "No name or number"
        !hasName -> "No name"
        else -> "No phone number"
    }
}

data class ContactsReport(
    val total: Int,
    val duplicateGroups: List<List<ContactRec>>,
    val incomplete: List<ContactRec>
) {
    val duplicateCount get() = duplicateGroups.sumOf { it.size - 1 }
}

/** Contacts cleanup: find duplicates + incomplete entries, merge without losing data, export a backup. */
object ContactsEngine {

    fun scan(ctx: Context): ContactsReport {
        val cr = ctx.contentResolver
        val byId = linkedMapOf<Long, ContactRec>()

        cr.query(ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME, ContactsContract.Contacts.LOOKUP_KEY),
            null, null, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(ContactsContract.Contacts._ID)
            val iName = c.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME)
            val iLk = c.getColumnIndexOrThrow(ContactsContract.Contacts.LOOKUP_KEY)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                byId[id] = ContactRec(contactId = id, name = c.getString(iName) ?: "", lookupKey = c.getString(iLk))
            }
        }
        cr.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.CONTACT_ID, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null)?.use { c ->
            val iC = c.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val iN = c.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (c.moveToNext()) { byId[c.getLong(iC)]?.numbers?.add((c.getString(iN) ?: "").trim()) }
        }
        cr.query(ContactsContract.CommonDataKinds.Email.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Email.CONTACT_ID, ContactsContract.CommonDataKinds.Email.ADDRESS),
            null, null, null)?.use { c ->
            val iC = c.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.CONTACT_ID)
            val iA = c.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.ADDRESS)
            while (c.moveToNext()) { byId[c.getLong(iC)]?.emails?.add((c.getString(iA) ?: "").trim()) }
        }
        cr.query(ContactsContract.RawContacts.CONTENT_URI,
            arrayOf(ContactsContract.RawContacts._ID, ContactsContract.RawContacts.CONTACT_ID),
            null, null, null)?.use { c ->
            val iR = c.getColumnIndexOrThrow(ContactsContract.RawContacts._ID)
            val iC = c.getColumnIndexOrThrow(ContactsContract.RawContacts.CONTACT_ID)
            while (c.moveToNext()) { byId[c.getLong(iC)]?.rawIds?.add(c.getLong(iR)) }
        }

        val all = byId.values.toList()
        val groups = duplicates(all)
        val incomplete = all.filter { !it.hasName || !it.hasNumber }
        return ContactsReport(all.size, groups, incomplete)
    }

    /** Could two names be one person: the same, "Kim" and "Kim Lou Wan", or "Sam Lee" and "Samuel Lee". A shared surname alone is never enough. Pure. */
    fun sameName(a: String, b: String): Boolean {
        fun words(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        val p = words(a); val q = words(b)
        if (p.isEmpty() || q.isEmpty()) return true
        if (p == q || p.joinToString("") == q.joinToString("")) return true
        val short = if (p.size <= q.size) p else q; val long = if (p.size <= q.size) q else p
        if (short.size < long.size && long.take(short.size) == short) return true
        return p.size > 1 && q.size > 1 && p.last() == q.last() && minOf(p[0].length, q[0].length) >= 3 && (p[0].startsWith(q[0]) || q[0].startsWith(p[0]))
    }

    /**
     * The likely duplicates. The same name; or a shared number, but only between names that could be one person: a family
     * on one landline, or colleagues on one office line, are different people and are never put together. Pure.
     */
    fun duplicates(all: List<ContactRec>): List<List<ContactRec>> {
        val groups = ArrayList<List<ContactRec>>(); val seen = HashSet<Long>()
        fun add(g: List<ContactRec>) { if (g.size > 1) { groups += g; g.forEach { seen += it.contactId } } }
        all.filter { it.normName().isNotEmpty() }.groupBy { it.normName() }.values.forEach { add(it) }
        val byNumber = LinkedHashMap<String, MutableList<ContactRec>>()
        for (r in all) for (n in r.normNumbers()) byNumber.getOrPut(n) { mutableListOf() }.add(r)
        for (sharing in byNumber.values) {
            val everyone = sharing.distinctBy { it.contactId }
            val people = ArrayList<MutableList<ContactRec>>()
            for (r in everyone.filter { it.hasName }) (people.firstOrNull { g -> g.all { sameName(it.name, r.name) } } ?: mutableListOf<ContactRec>().also { people += it }).add(r)
            // A number saved without a name belongs with its owner only when just one person uses that number.
            val nameless = everyone.filter { !it.hasName }
            if (people.size == 1) people[0] += nameless else if (people.isEmpty()) people += nameless.toMutableList()
            people.forEach { g -> if (g.none { it.contactId in seen }) add(g) }
        }
        return groups
    }

    /** Safe to join without looking: they share a number or an email, or all but one hold nothing that disagrees. Two people with
     *  the same name and different numbers are shown one group at a time, never swept up by "Merge all". Pure. */
    fun sure(group: List<ContactRec>): Boolean {
        val first = group.filter { it.hasNumber || it.emails.isNotEmpty() }
        if (first.size < 2) return true
        // Everyone with details must be linked to the rest through something shared.
        val linked = hashSetOf(first[0]); var grew = true
        fun keys(r: ContactRec) = r.normNumbers() + r.emails.map { it.lowercase() }
        while (grew) { grew = false; for (r in first) if (r !in linked && linked.any { l -> keys(l).any { it in keys(r) } }) { linked += r; grew = true } }
        return linked.size == first.size && group.all { a -> group.all { b -> sameName(a.name, b.name) } }
    }

    /** Merge a duplicate group by joining their raw contacts (keeps all data; nothing deleted). */
    fun merge(ctx: Context, group: List<ContactRec>) {
        val rawIds = group.flatMap { it.rawIds }.distinct()
        if (rawIds.size < 2) return
        val ops = ArrayList<ContentProviderOperation>()
        val anchor = rawIds.first()
        for (i in 1 until rawIds.size) {
            ops.add(ContentProviderOperation.newUpdate(ContactsContract.AggregationExceptions.CONTENT_URI)
                .withValue(ContactsContract.AggregationExceptions.TYPE, ContactsContract.AggregationExceptions.TYPE_KEEP_TOGETHER)
                .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID1, anchor)
                .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID2, rawIds[i])
                .build())
        }
        ctx.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
    }

    /** Export every contact to a .vcf backup file and return it. */
    fun exportVcf(ctx: Context): File {
        val cr = ctx.contentResolver
        val out = File(ctx.cacheDir, "contacts-backup-${System.currentTimeMillis()}.vcf")
        out.outputStream().use { os ->
            cr.query(ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts.LOOKUP_KEY), null, null, null)?.use { c ->
                val iLk = c.getColumnIndexOrThrow(ContactsContract.Contacts.LOOKUP_KEY)
                while (c.moveToNext()) {
                    val lk = c.getString(iLk) ?: continue
                    val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_VCARD_URI, lk)
                    runCatching { cr.openInputStream(uri)?.use { it.copyTo(os) } }
                }
            }
        }
        return out
    }
}
