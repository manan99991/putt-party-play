package com.handytools.app.tools.contacts

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentProviderOperation
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds
import androidx.core.app.NotificationCompat
import com.handytools.app.I18n
import com.handytools.app.MainActivity
import com.handytools.app.Permissions
import com.handytools.app.R
import com.handytools.app.tools.bin.AppBin
import com.handytools.app.tools.contacts.ContactBook.Labeled
import com.handytools.app.tools.contacts.ContactBook.Person
import com.handytools.app.tools.contacts.ContactBook.Tag
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * Reading and changing the phone's real contacts for the Contacts tool (the iPhone's ContactBook store half). Everything
 * stays on the phone; a delete keeps a .vcf copy in Tenzy's Recently deleted for 30 days first.
 */
object ContactStore {
    private fun label(type: Int, custom: String?, kind: String): String = when {
        !custom.isNullOrBlank() -> custom
        kind == "phone" -> when (type) {
            CommonDataKinds.Phone.TYPE_MOBILE -> "Mobile"; CommonDataKinds.Phone.TYPE_WORK, CommonDataKinds.Phone.TYPE_WORK_MOBILE -> "Work"
            CommonDataKinds.Phone.TYPE_HOME -> "Home"; else -> "Other"
        }
        else -> when (type) { 1 -> "Home"; 2 -> "Work"; else -> "Other" }
    }

    /** Every contact as one person, with what's saved on it. */
    fun people(ctx: Context): List<Person> {
        val cr = ctx.contentResolver
        class B(val id: String) {
            var given = ""; var family = ""; var display = ""; var company = ""; var title = ""; var photo = false; var lookup = ""
            val phones = ArrayList<Labeled>(); val emails = ArrayList<Labeled>(); val addresses = ArrayList<Labeled>(); val socials = ArrayList<Labeled>()
            var birthday: ContactBook.Birthday? = null; var account = ""; val groups = ArrayList<String>()
        }
        val byId = LinkedHashMap<String, B>()
        cr.query(ContactsContract.Contacts.CONTENT_URI, arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME,
            ContactsContract.Contacts.PHOTO_ID, ContactsContract.Contacts.LOOKUP_KEY), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val b = B(c.getLong(0).toString())
                b.display = c.getString(1).orEmpty(); b.photo = !c.isNull(2) && c.getLong(2) > 0; b.lookup = c.getString(3).orEmpty()
                byId[b.id] = b
            }
        }
        val accountOf = HashMap<Long, String>()
        cr.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf(ContactsContract.RawContacts._ID, ContactsContract.RawContacts.ACCOUNT_TYPE,
            ContactsContract.RawContacts.ACCOUNT_NAME), null, null, null)?.use { c ->
            while (c.moveToNext()) accountOf[c.getLong(0)] = accountTitle(c.getString(1), c.getString(2))
        }
        val cols = arrayOf(ContactsContract.Data.CONTACT_ID, ContactsContract.Data.MIMETYPE, ContactsContract.Data.DATA1, ContactsContract.Data.DATA2,
            ContactsContract.Data.DATA3, ContactsContract.Data.DATA4, ContactsContract.Data.DATA5, ContactsContract.Data.DATA6, ContactsContract.Data.RAW_CONTACT_ID)
        cr.query(ContactsContract.Data.CONTENT_URI, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val b = byId[c.getLong(0).toString()] ?: continue
                val d1 = c.getString(2).orEmpty()
                val type = if (c.isNull(3)) 0 else runCatching { c.getString(3).toInt() }.getOrDefault(0)
                val custom = c.getString(4)
                if (b.account.isEmpty()) b.account = accountOf[c.getLong(8)].orEmpty()
                when (c.getString(1)) {
                    CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE -> { b.given = c.getString(3).orEmpty(); b.family = c.getString(4).orEmpty() }
                    CommonDataKinds.Organization.CONTENT_ITEM_TYPE -> { b.company = d1; b.title = c.getString(5).orEmpty() }
                    CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> if (d1.isNotBlank()) b.phones.add(Labeled(label(type, custom, "phone"), d1.trim()))
                    CommonDataKinds.Email.CONTENT_ITEM_TYPE -> if (d1.isNotBlank()) b.emails.add(Labeled(label(type, custom, "email"), d1.trim()))
                    CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE -> if (d1.isNotBlank()) b.addresses.add(Labeled(label(type, custom, "postal"), d1.trim()))
                    CommonDataKinds.Im.CONTENT_ITEM_TYPE -> if (d1.isNotBlank()) b.socials.add(Labeled(c.getString(7)?.takeIf { it.isNotBlank() } ?: "Chat", d1.trim()))
                    CommonDataKinds.Website.CONTENT_ITEM_TYPE -> if (Regex("facebook|instagram|linkedin|twitter|x\\.com|tiktok", RegexOption.IGNORE_CASE).containsMatchIn(d1)) b.socials.add(Labeled("Social", d1.trim()))
                    CommonDataKinds.Event.CONTENT_ITEM_TYPE -> if (type == CommonDataKinds.Event.TYPE_BIRTHDAY) b.birthday = ContactBook.parseBirthday(d1)
                    CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE -> if (d1.isNotBlank()) b.groups.add(d1)
                }
            }
        }
        return byId.values.map { b ->
            val given = if (b.given.isEmpty() && b.family.isEmpty() && b.company.isEmpty() && b.phones.none { it.value == b.display } && b.emails.none { it.value == b.display }) b.display else b.given
            Person(b.id, given, b.family, b.company, b.title, b.phones.distinctBy { it.value.filter { ch -> ch.isDigit() } }, b.emails.distinctBy { it.value.lowercase() },
                b.addresses, b.socials, b.birthday, b.photo, b.account, b.groups, b.lookup)
        }.sortedBy { it.sortKey }
    }

    fun accountTitle(type: String?, name: String?): String = when {
        type == null -> "On this phone"
        type.contains("google") -> "Google" + (name?.let { " ($it)" } ?: "")
        type.contains("exchange") || type.contains("outlook") -> "Outlook" + (name?.let { " ($it)" } ?: "")
        type.contains("samsung") || type.contains("local") || type.contains("phone") -> "On this phone"
        else -> name ?: type
    }

    /** A .vcf of these people (vCards straight from the phone's own contacts). */
    fun vcard(ctx: Context, people: List<Person>, name: String): File? = runCatching {
        val out = File(File(ctx.cacheDir, "contacts").apply { mkdirs() }, name.replace(Regex("[/\\\\:]"), "-") + ".vcf")
        out.outputStream().use { os ->
            for (p in people) {
                if (p.lookup.isEmpty()) continue
                runCatching { ctx.contentResolver.openInputStream(Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_VCARD_URI, p.lookup))?.use { it.copyTo(os) } }
            }
        }
        out.takeIf { it.length() > 0 }
    }.getOrNull()

    fun csvFile(ctx: Context, people: List<Person>, tags: Map<String, Set<Tag>>, name: String): File? = runCatching {
        File(File(ctx.cacheDir, "contacts").apply { mkdirs() }, name.replace(Regex("[/\\\\:]"), "-") + ".csv").also {
            it.writeText("﻿" + ContactBook.csv(people, tags))   // the mark Excel needs to read accents and other scripts right
        }
    }.getOrNull()

    // ---------------------------------------------------------------- marks (Tenzy's own)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("contactbook", 0)
    fun tags(ctx: Context): Map<String, Set<Tag>> {
        val p = prefs(ctx)
        return Tag.values().flatMap { t -> (p.getStringSet("tag.${t.name}", emptySet()) ?: emptySet()).map { it to t } }
            .groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
    }
    fun mark(ctx: Context, ids: List<String>, tag: Tag, on: Boolean) {
        val p = prefs(ctx)
        val cur = (p.getStringSet("tag.${tag.name}", emptySet()) ?: emptySet()).toMutableSet()
        if (on) cur.addAll(ids) else cur.removeAll(ids.toSet())
        p.edit().putStringSet("tag.${tag.name}", cur).apply()
    }

    // ---------------------------------------------------------------- changes

    private fun rawIds(ctx: Context, contactId: String): List<Long> {
        val out = ArrayList<Long>()
        ctx.contentResolver.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf(ContactsContract.RawContacts._ID),
            ContactsContract.RawContacts.CONTACT_ID + "=?", arrayOf(contactId), null)?.use { c -> while (c.moveToNext()) out.add(c.getLong(0)) }
        return out
    }

    /** One field changed on everyone picked. Returns (changed, failed); a read-only account counts as failed. */
    fun bulkSet(ctx: Context, people: List<Person>, field: ContactBook.BulkField, value: String): Pair<Int, Int> {
        val v = value.trim()
        var changed = 0; var failed = 0
        val cr = ctx.contentResolver
        for (p in people) {
            val ops = ArrayList<ContentProviderOperation>()
            when (field) {
                ContactBook.BulkField.COUNTRY_CODE -> {
                    cr.query(ContactsContract.Data.CONTENT_URI, arrayOf(ContactsContract.Data._ID, CommonDataKinds.Phone.NUMBER),
                        ContactsContract.Data.CONTACT_ID + "=? AND " + ContactsContract.Data.MIMETYPE + "=?", arrayOf(p.id, CommonDataKinds.Phone.CONTENT_ITEM_TYPE), null)?.use { c ->
                        while (c.moveToNext()) {
                            val n = ContactBook.withCountryCode(c.getString(1).orEmpty(), v) ?: continue
                            ops.add(ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI).withSelection(ContactsContract.Data._ID + "=?", arrayOf(c.getLong(0).toString()))
                                .withValue(CommonDataKinds.Phone.NUMBER, n).build())
                        }
                    }
                }
                else -> {
                    val col = if (field == ContactBook.BulkField.COMPANY) CommonDataKinds.Organization.COMPANY else CommonDataKinds.Organization.TITLE
                    val raw = rawIds(ctx, p.id).firstOrNull() ?: run { failed++; null } ?: continue
                    var has = false
                    cr.query(ContactsContract.Data.CONTENT_URI, arrayOf(ContactsContract.Data._ID), ContactsContract.Data.RAW_CONTACT_ID + "=? AND " +
                        ContactsContract.Data.MIMETYPE + "=?", arrayOf(raw.toString(), CommonDataKinds.Organization.CONTENT_ITEM_TYPE), null)?.use { c ->
                        if (c.moveToFirst()) {
                            has = true
                            ops.add(ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI).withSelection(ContactsContract.Data._ID + "=?", arrayOf(c.getLong(0).toString()))
                                .withValue(col, v).build())
                        }
                    }
                    if (!has && v.isNotEmpty()) ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValue(ContactsContract.Data.RAW_CONTACT_ID, raw).withValue(ContactsContract.Data.MIMETYPE, CommonDataKinds.Organization.CONTENT_ITEM_TYPE)
                        .withValue(col, v).build())
                }
            }
            if (ops.isEmpty()) continue
            if (runCatching { cr.applyBatch(ContactsContract.AUTHORITY, ops) }.isSuccess) changed++ else failed++
        }
        return changed to failed
    }

    /** Deletes the people after keeping a .vcf copy of them in Recently deleted (30 days). Returns how many went. */
    fun delete(ctx: Context, people: List<Person>): Int {
        if (people.isEmpty()) return 0
        val copy = vcard(ctx, people, "Deleted contacts ${System.currentTimeMillis()}") ?: return 0
        val keep = File(ctx.filesDir, "contacts-deleted-${System.currentTimeMillis()}.vcf").also { copy.copyTo(it, overwrite = true) }
        AppBin.keep(ctx, "contacts", if (people.size == 1) people[0].name else "${people.size} " + I18n.t("contacts"), null, files = listOf(keep))
        var gone = 0
        for (p in people) {
            val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_LOOKUP_URI, p.lookup)
            if (runCatching { ctx.contentResolver.delete(uri, null, null) }.getOrDefault(0) > 0) gone++
        }
        return gone
    }

    // ---------------------------------------------------------------- birthday nudges

    fun birthdaysOn(ctx: Context) = prefs(ctx).getBoolean("bday.on", false)
    fun birthdayHour(ctx: Context) = prefs(ctx).getInt("bday.hour", 9)
    fun setBirthdays(ctx: Context, on: Boolean, hour: Int) { prefs(ctx).edit().putBoolean("bday.on", on).putInt("bday.hour", hour).apply(); arm(ctx) }

    private fun alarmPi(ctx: Context) = PendingIntent.getBroadcast(ctx, 7790, Intent(ctx, BirthdayReceiver::class.java).setAction(BirthdayReceiver.CHECK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Once a day at the chosen hour (an ordinary inexact alarm): any birthday tomorrow gets a nudge. */
    fun arm(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(alarmPi(ctx))
        if (!birthdaysOn(ctx)) return
        val now = java.time.ZonedDateTime.now()
        var at = now.toLocalDate().atTime(birthdayHour(ctx), 0).atZone(ZoneId.systemDefault())
        if (!at.isAfter(now)) at = at.plusDays(1)
        am.setWindow(AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(), 15 * 60_000L, alarmPi(ctx))
    }

    const val CHANNEL = "birthdays"

    /** Today's check: a nudge for each birthday tomorrow (or, for a test, the next birthday coming up). Returns how many. */
    fun nudge(ctx: Context, test: Boolean = false): Int {
        if (!Permissions.canPostNotifications(ctx)) return 0
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return 0
        nm.createNotificationChannel(NotificationChannel(CHANNEL, I18n.t("Birthdays"), NotificationManager.IMPORTANCE_DEFAULT))
        val today = LocalDate.now()
        val people = runCatching { people(ctx) }.getOrDefault(emptyList())
        val due = if (test) ContactBook.upcoming(people, today, 1) else ContactBook.upcoming(people, today, 50).filter { it.second == today.plusDays(1) }
        due.forEachIndexed { i, (p, date) ->
            val (title, body) = ContactBook.birthdayMessage(p, date)
            val open = PendingIntent.getActivity(ctx, 7791 + i, Intent(ctx, MainActivity::class.java).putExtra("route", "contacts")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            runCatching {
                com.handytools.app.tools.notice.Notices.send(ctx, com.handytools.app.tools.notice.Notices.Kind.CONTACTS, CHANNEL, 7800 + (p.id.hashCode() and 0xFF), NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif)
                    .setContentTitle((if (test) I18n.t("Test") + " · " else "") + title).setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setContentIntent(open).setAutoCancel(true).build())
            }
        }
        return due.size
    }
}

/** The daily birthday check, and re-arming after a restart. */
class BirthdayReceiver : BroadcastReceiver() {
    companion object { const val CHECK = "com.tenzy.contacts.BIRTHDAYS" }
    override fun onReceive(ctx: Context, intent: Intent) {
        runCatching {
            if (intent.action == CHECK && ContactStore.birthdaysOn(ctx)) ContactStore.nudge(ctx)
            ContactStore.arm(ctx)
        }
    }
}
