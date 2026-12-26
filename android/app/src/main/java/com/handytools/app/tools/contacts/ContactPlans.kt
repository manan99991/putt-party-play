package com.handytools.app.tools.contacts

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract
import androidx.core.app.NotificationCompat
import com.handytools.app.I18n
import com.handytools.app.MainActivity
import com.handytools.app.Permissions
import com.handytools.app.R
import com.handytools.app.tools.contacts.ContactBook.Person
import com.handytools.app.tools.contacts.ContactBook.PlanKind
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * "Plan a call or visit" (the iPhone's ContactPlans): an alert at the time (or before), and for a visit a "leave now"
 * alert worked out from the drive, each with Call and Directions buttons on it; a Test run shows the exact alerts now;
 * and the plan can go into the calendar (the calendar's own screen, so nothing is added without a tap). Ordinary
 * inexact alarms only, as the rulebook asks. Tapping an alert opens Contacts.
 */
object ContactPlans {
    private const val CHANNEL = "contact-plans"
    private const val BASE = 8300

    data class Setup(val reminderAt: LocalDateTime, val leaveAt: LocalDateTime?, val travelMinutes: Int?)

    private fun millis(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun extras(i: Intent, p: Person, kind: PlanKind, start: LocalDateTime, travel: Int?, note: String, leaving: Boolean, test: Boolean): Intent {
        val (title, body) = ContactBook.planMessage(p, kind, start, travel, note, leaving)
        return i.putExtra("title", (if (test) I18n.t("Test") + " · " else "") + title).putExtra("body", body)
            .putExtra("tel", p.phones.firstOrNull()?.value?.filter { it.isDigit() || it == '+' }.orEmpty())
            .putExtra("addr", p.addresses.firstOrNull()?.value?.replace("\n", ", ").orEmpty())
            .putExtra("n", (p.id + start.toString() + leaving).hashCode() and 0xFFFF)
    }

    /** Book the alerts: [remindBefore] minutes ahead of the start (0 = at the time) and, for a visit with a drive, "leave now". */
    fun schedule(ctx: Context, p: Person, kind: PlanKind, start: LocalDateTime, remindBefore: Int, note: String, travelMinutes: Int?,
                 now: LocalDateTime = LocalDateTime.now()): Setup {
        val at = start.minusMinutes(remindBefore.toLong())
        val leave = if (kind == PlanKind.CALL) null else ContactBook.leaveBy(start, travelMinutes)
        val am = ctx.getSystemService(AlarmManager::class.java)
        fun arm(time: LocalDateTime, leaving: Boolean) {
            val i = extras(Intent(ctx, ContactPlanReceiver::class.java).setAction(ContactPlanReceiver.ALERT), p, kind, start, travelMinutes, note, leaving, false)
            val pi = PendingIntent.getBroadcast(ctx, BASE + i.getIntExtra("n", 0), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            runCatching { am?.setWindow(AlarmManager.RTC_WAKEUP, millis(time), 60_000L, pi) }
        }
        if (at.isAfter(now)) arm(at, false)
        if (leave != null && leave.isAfter(now) && kotlin.math.abs(java.time.Duration.between(leave, at).toMinutes()) >= 1) arm(leave, true)
        return Setup(at, leave, travelMinutes)
    }

    /** The same alerts right now, marked "Test", so the person sees exactly what will arrive. */
    fun testRun(ctx: Context, p: Person, kind: PlanKind, start: LocalDateTime, note: String, travelMinutes: Int?) {
        post(ctx, extras(Intent(), p, kind, start, travelMinutes, note, false, true))
        if (kind != PlanKind.CALL && travelMinutes != null) post(ctx, extras(Intent(), p, kind, start, travelMinutes, note, true, true).putExtra("n", 77))
    }

    fun post(ctx: Context, i: Intent) {
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, I18n.t("Calls and visits"), NotificationManager.IMPORTANCE_DEFAULT))
        val n = i.getIntExtra("n", 0)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        // A tap opens Contacts, the page that set it up.
        val open = PendingIntent.getActivity(ctx, BASE + 1000 + n, Intent(ctx, MainActivity::class.java).putExtra("route", "contacts")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), flags)
        val b = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(i.getStringExtra("title")).setContentText(i.getStringExtra("body"))
            .setStyle(NotificationCompat.BigTextStyle().bigText(i.getStringExtra("body"))).setContentIntent(open).setAutoCancel(true)
        i.getStringExtra("tel")?.takeIf { it.isNotEmpty() }?.let { tel ->
            b.addAction(0, I18n.t("Call"), PendingIntent.getActivity(ctx, BASE + 2000 + n, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$tel")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags))
        }
        i.getStringExtra("addr")?.takeIf { it.isNotEmpty() }?.let { a ->
            b.addAction(0, I18n.t("Directions"), PendingIntent.getActivity(ctx, BASE + 3000 + n,
                Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(a))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags))
        }
        runCatching { com.handytools.app.tools.notice.Notices.send(ctx, com.handytools.app.tools.notice.Notices.Kind.CONTACTS, CHANNEL, BASE + 4000 + n, b.build()) }
    }

    /** The calendar's own "new event" screen, filled in: the person sees it and taps Save to keep it. */
    fun calendarIntent(p: Person, kind: PlanKind, start: LocalDateTime, note: String): Intent {
        val title = when (kind) { PlanKind.CALL -> "Call"; PlanKind.VISIT -> "Visit"; PlanKind.MEETING -> "Meet" } + " " + p.name
        val minutes = if (kind == PlanKind.CALL) 15L else 60L
        val notes = (listOf(note.trim()) + p.phones.take(1).map { "Phone: ${it.value}" }).filter { it.isNotEmpty() }.joinToString("\n")
        return Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, title)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, millis(start))
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, millis(start.plusMinutes(minutes)))
            .putExtra(CalendarContract.Events.EVENT_LOCATION, p.addresses.firstOrNull()?.value?.replace("\n", ", ").orEmpty())
            .putExtra(CalendarContract.Events.DESCRIPTION, notes)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * About how long the drive to [address] is from where the phone last was: the phone's own geocoder finds the
     * address, then [ContactBook.driveMinutes] estimates from the distance. Null when either isn't known (no
     * location permission, no fix yet, or the address can't be found).
     */
    @Suppress("DEPRECATION")
    fun driveMinutes(ctx: Context, address: String): Int? = runCatching {
        if (!Geocoder.isPresent()) return null
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        val here: Location = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time } ?: return null
        val place = Geocoder(ctx).getFromLocationName(address.replace("\n", ", "), 1)?.firstOrNull() ?: return null
        val d = FloatArray(1)
        Location.distanceBetween(here.latitude, here.longitude, place.latitude, place.longitude, d)
        ContactBook.driveMinutes(d[0] / 1000.0)
    }.getOrNull()

    // MARK: groups and photos (the iPhone's ContactBook.makeGroup / add(toGroup:) / setPhoto)

    /** The raw contacts behind a contact, with their account. */
    private fun raws(ctx: Context, contactId: String): List<Triple<Long, String?, String?>> {
        val out = ArrayList<Triple<Long, String?, String?>>()
        ctx.contentResolver.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf(ContactsContract.RawContacts._ID, ContactsContract.RawContacts.ACCOUNT_TYPE,
            ContactsContract.RawContacts.ACCOUNT_NAME), ContactsContract.RawContacts.CONTACT_ID + "=?", arrayOf(contactId), null)?.use { c ->
            while (c.moveToNext()) out += Triple(c.getLong(0), c.getString(1), c.getString(2))
        }
        return out
    }

    /** A new group in the account most of [people] are saved in. Its id, or null if that account won't take groups. */
    fun makeGroup(ctx: Context, name: String, people: List<Person>): String? = runCatching {
        val accounts = people.flatMap { raws(ctx, it.id) }.map { it.second to it.third }
        // Not `groupingBy{}.eachCount()`: the compiler's helper can't read the class that makes ("Couldn't load KotlinClass"), starts
        // over without itself, and can then run out of memory (see PriceDeal, the same thing).
        val (type, acct) = accounts.groupBy { it }.maxByOrNull { it.value.size }?.key ?: (null to null)
        val v = ContentValues().apply {
            put(ContactsContract.Groups.TITLE, name.trim()); put(ContactsContract.Groups.GROUP_VISIBLE, 1)
            put(ContactsContract.Groups.ACCOUNT_TYPE, type); put(ContactsContract.Groups.ACCOUNT_NAME, acct)
        }
        ctx.contentResolver.insert(ContactsContract.Groups.CONTENT_URI, v)?.lastPathSegment
    }.getOrNull()

    /**
     * Add [people] to group [groupId]. Returns how many couldn't join: a group belongs to one account, so someone saved
     * only in another account can't (the same rule as the iPhone's).
     */
    fun addToGroup(ctx: Context, people: List<Person>, groupId: String): Int {
        var gType: String? = null; var gName: String? = null; var found = false
        ctx.contentResolver.query(ContactsContract.Groups.CONTENT_URI, arrayOf(ContactsContract.Groups.ACCOUNT_TYPE, ContactsContract.Groups.ACCOUNT_NAME),
            ContactsContract.Groups._ID + "=?", arrayOf(groupId), null)?.use { c -> if (c.moveToFirst()) { gType = c.getString(0); gName = c.getString(1); found = true } }
        if (!found) return people.size
        var failed = 0
        for (p in people) {
            if (groupId in p.groups) continue
            val raw = raws(ctx, p.id).firstOrNull { it.second == gType && it.third == gName }
            if (raw == null) { failed++; continue }
            val op = ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValue(ContactsContract.Data.RAW_CONTACT_ID, raw.first)
                .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.GroupMembership.GROUP_ROW_ID, groupId.toLong()).build()
            if (runCatching { ctx.contentResolver.applyBatch(ContactsContract.AUTHORITY, arrayListOf(op)) }.isFailure) failed++
        }
        return failed
    }

    /** The contact's photo set to [photo] (at most 720 px, as a JPEG), or taken off when null. False if the account won't allow it. */
    fun setPhoto(ctx: Context, p: Person, photo: Bitmap?): Boolean = runCatching {
        val bytes = photo?.let { b ->
            val k = minOf(1f, 720f / maxOf(b.width, b.height))
            val s = if (k < 1f) Bitmap.createScaledBitmap(b, maxOf(1, (b.width * k).toInt()), maxOf(1, (b.height * k).toInt()), true) else b
            ByteArrayOutputStream().also { s.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
        }
        val ids = raws(ctx, p.id).map { it.first }
        if (ids.isEmpty()) return false
        val ops = ArrayList<ContentProviderOperation>()
        for (raw in ids) {
            ops += ContentProviderOperation.newDelete(ContactsContract.Data.CONTENT_URI)
                .withSelection("${ContactsContract.Data.RAW_CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?",
                    arrayOf(raw.toString(), ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE)).build()
        }
        if (bytes != null) ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValue(ContactsContract.Data.RAW_CONTACT_ID, ids.first())
            .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE)
            .withValue(ContactsContract.Data.IS_SUPER_PRIMARY, 1)
            .withValue(ContactsContract.CommonDataKinds.Photo.PHOTO, bytes).build()
        ctx.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
        true
    }.getOrDefault(false)

    /** The contact's photo, small, to show on the page. */
    fun photo(ctx: Context, p: Person): Bitmap? = runCatching {
        val uri = android.content.ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, p.id.toLong())
        ContactsContract.Contacts.openContactPhotoInputStream(ctx.contentResolver, uri, true)?.use { android.graphics.BitmapFactory.decodeStream(it) }
    }.getOrNull()
}

/** Fires a booked call or visit alert. */
class ContactPlanReceiver : BroadcastReceiver() {
    companion object { const val ALERT = "com.tenzy.contacts.PLAN" }
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == ALERT) ContactPlans.post(ctx, intent)
    }
}
