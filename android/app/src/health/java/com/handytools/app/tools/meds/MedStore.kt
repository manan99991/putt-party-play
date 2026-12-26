package com.handytools.app.tools.meds

import com.handytools.app.tools.SavedList
import com.handytools.app.tools.TimeOfDay
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Base64
import androidx.core.app.NotificationCompat
import com.handytools.app.MainActivity
import com.handytools.app.Permissions
import com.handytools.app.R
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What the page shows first: a tapped alert's medicine, or a list that came from another phone. */
object MedFocus {
    @Volatile var med: String? = null
    @Volatile var at: Long = 0L
    @Volatile var soon: Boolean = false
    @Volatile var offered: List<Med>? = null
}

/** The medicines and the dose log, kept in the app's private files. Nothing leaves the phone. */
object MedStore {
    private fun file(ctx: Context) = File(ctx.filesDir, "tenzy-meds.json")

    /** Each medicine and each dose read on its own: one that can't be read never hides, or loses, the others (see SavedList). */
    fun load(ctx: Context): Pair<List<Med>, List<DoseLog>> = saved(ctx)?.let { o ->
        SavedList.parse(o.optJSONArray("meds")?.toString(), MedCodec::med) to SavedList.parse(o.optJSONArray("log")?.toString(), this::dose)
    } ?: (emptyList<Med>() to emptyList())

    private fun saved(ctx: Context): JSONObject? = runCatching { JSONObject(file(ctx).readText()) }.getOrNull()
    private fun dose(o: JSONObject) = DoseLog(o.getString("med"), o.getLong("at"), if (o.has("taken")) o.getLong("taken") else null, o.optBoolean("skipped"))

    fun save(ctx: Context, meds: List<Med>, log: List<DoseLog>) {
        val cutoff = System.currentTimeMillis() - 400 * MedLogic.DAY       // a year to look back on, and to show a doctor
        val o = JSONObject().put("meds", MedCodec.toJson(meds, keepIds = true)).put("log", JSONArray().apply {
            log.filter { it.scheduled >= cutoff }.forEach { put(JSONObject().put("med", it.medId).put("at", it.scheduled).apply { it.taken?.let { t -> put("taken", t) }; if (it.skipped) put("skipped", true) }) }
        })
        val f = file(ctx); val was = saved(ctx)
        o.put("meds", SavedList.keeping(was?.optJSONArray("meds")?.toString(), o.getJSONArray("meds"), MedCodec::med))
        // A file that can't be read at all is put aside, never written over.
        if (was != null || !f.exists() || f.length() == 0L || SavedList.setAside(f)) SavedList.replace(f, o.toString())
        MedAlarms.sync(ctx)
    }

    fun lastTaken(log: List<DoseLog>, m: Med): Long? = log.filter { it.medId == m.id }.mapNotNull { it.taken }.maxOrNull()

    fun isTaken(log: List<DoseLog>, m: Med, at: Long) = log.any { it.medId == m.id && Math.abs(it.scheduled - at) < 60_000 && it.taken != null }

    /** Log or un-log a dose; counts pills only when the state really changes, and posts the refill alert once. */
    fun isSkipped(log: List<DoseLog>, m: Med, at: Long) = log.any { it.medId == m.id && Math.abs(it.scheduled - at) < 60_000 && it.skipped }

    /** Left out on purpose. The count stays, nothing nags, and it doesn't show as missed. */
    fun skip(ctx: Context, medId: String, at: Long, on: Boolean) {
        val (meds0, _) = load(ctx); val m = meds0.firstOrNull { it.id == medId } ?: return
        if (isTaken(load(ctx).second, m, at)) setTaken(ctx, medId, at, false)
        val (meds, log) = load(ctx)
        save(ctx, meds, log.filterNot { it.medId == medId && Math.abs(it.scheduled - at) < 60_000 } + (if (on) listOf(DoseLog(medId, at, null, skipped = true)) else emptyList()))
        if (on) MedAlarms.dismiss(ctx, medId, at)
    }

    /** "As needed": each one is written down when it's taken. */
    fun took(ctx: Context, medId: String, at: Long = System.currentTimeMillis()) = setTaken(ctx, medId, at, true, at)
    fun taken(log: List<DoseLog>, m: Med): List<Long> = log.filter { it.medId == m.id }.mapNotNull { it.taken }.sorted()

    /** A medicine saved: new, or due at other times from now on, it counts from now (a dose moved from 8 to 9 made the whole week look missed). */
    fun saved(old: Med?, new: Med, now: Long = System.currentTimeMillis()): Med =
        if (old == null) (if (new.start == MedLogic.startOfDay(now)) new.copy(start = now) else new) else if (old.timing != new.timing) new.copy(start = now) else new

    fun setTaken(ctx: Context, medId: String, at: Long, taken: Boolean, `when`: Long = System.currentTimeMillis()) {
        var (meds, log) = load(ctx)
        val m = meds.firstOrNull { it.id == medId } ?: return
        if (isTaken(log, m, at) != taken && m.supply != null) {
            val after = MedLogic.counted(m, taken)
            meds = meds.map { if (it.id == medId) after else it }
            if (MedLogic.crossedRefill(m, after)) MedAlarms.postRefill(ctx, after)
        }
        log = log.filterNot { it.medId == medId && Math.abs(it.scheduled - at) < 60_000 } +
            (if (taken) listOf(DoseLog(medId, at, `when`)) else emptyList())
        save(ctx, meds, log)
        if (taken) MedAlarms.dismiss(ctx, medId, at)
    }

    /** Doses taken vs due over the last 7 days, and the ones missed ("Metformin Tue 8 PM"). */
    fun week(meds: List<Med>, log: List<DoseLog>, now: Long = System.currentTimeMillis()): Triple<Int, Int, List<String>> {
        var due = 0; var taken = 0; val missed = mutableListOf<String>()
        val fmt = java.text.SimpleDateFormat("EEE h a", java.util.Locale.getDefault())
        for (back in 6 downTo 0) {
            val day = now - back * MedLogic.DAY
            meds.forEach { m -> MedLogic.doses(m, day).filter { it <= now }.forEach { at ->
                if (isSkipped(log, m, at) || (!MedLogic.counts(m, at) && !isTaken(log, m, at))) return@forEach
                due++
                if (isTaken(log, m, at)) taken++ else if (at <= now - 3_600_000) missed += "${m.name} ${fmt.format(java.util.Date(at))}"
            } }
        }
        return Triple(taken, due, missed)
    }
}

/** The list as text for another phone: the same "tenzy-meds:" code the iPhone sends and reads, so lists move
 *  between an iPhone and an Android phone either way. Dates are Apple's reference seconds, as Swift encodes them. */
object MedCodec {
    const val PREFIX = "tenzy-meds:"
    private const val APPLE_EPOCH = 978_307_200L   // 2001-01-01 in Unix seconds

    private fun toApple(ms: Long) = ms / 1000.0 - APPLE_EPOCH
    private fun fromApple(s: Double) = ((s + APPLE_EPOCH) * 1000).toLong()

    fun toJson(meds: List<Med>, keepIds: Boolean): JSONArray = JSONArray().apply {
        meds.forEach { m ->
            put(JSONObject().apply {
                put("id", if (keepIds) m.id else java.util.UUID.randomUUID().toString().uppercase())
                put("name", m.name); put("dose", m.dose); put("note", m.note); put("pattern", m.pattern.key)
                put("times", JSONArray().apply { m.times.forEach { put(JSONObject().put("hour", it.hour).put("minute", it.minute)) } })
                put("weekdays", JSONArray(m.weekdays.sorted())); put("everyHours", m.everyHours)
                put("firstHour", m.firstHour); put("lastHour", m.lastHour); put("start", toApple(m.start))
                m.end?.let { put("end", toApple(it)) }; m.followUp?.let { put("followUp", toApple(it)) }
                put("followUpNote", m.followUpNote); put("paused", if (keepIds) m.paused else false)
                m.supply?.let { put("supply", it) }; m.perDose?.let { put("perDose", it) }; m.refillAt?.let { put("refillAt", it) }
                m.every?.let { put("every", it) }; m.dayOfMonth?.let { put("dayOfMonth", it) }; m.daysOn?.let { put("daysOn", it) }
                m.daysOff?.let { put("daysOff", it) }; m.earlyDays?.let { put("earlyDays", it) }; m.strength?.let { put("strength", it) }
                m.form?.let { put("form", it) }; m.gapHours?.let { put("gapHours", it) }; m.maxADay?.let { put("maxADay", it) }
            })
        }
    }

    fun meds(a: JSONArray): List<Med> = (0 until a.length()).map { med(a.getJSONObject(it)) }
    fun med(o: JSONObject): Med {
        val t = o.optJSONArray("times") ?: JSONArray()
        val w = o.optJSONArray("weekdays") ?: JSONArray()
        return Med(
            id = o.optString("id", java.util.UUID.randomUUID().toString()), name = o.optString("name"), dose = o.optString("dose"),
            note = o.optString("note"), pattern = Pattern.of(o.optString("pattern", "daily")),
            times = (0 until t.length()).map { j -> t.getJSONObject(j).let { TimeOfDay(it.getInt("hour"), it.getInt("minute")) } },
            weekdays = (0 until w.length()).map { w.getInt(it) }.toSet(), everyHours = o.optInt("everyHours", 8),
            firstHour = o.optInt("firstHour", 8), lastHour = o.optInt("lastHour", 22),
            start = if (o.has("start")) fromApple(o.getDouble("start")) else MedLogic.startOfDay(System.currentTimeMillis()),
            end = if (o.has("end")) fromApple(o.getDouble("end")) else null,
            followUp = if (o.has("followUp")) fromApple(o.getDouble("followUp")) else null,
            followUpNote = o.optString("followUpNote", com.handytools.app.I18n.t("Refill or check in with your doctor")), paused = o.optBoolean("paused"),
            supply = if (o.has("supply")) o.getInt("supply") else null, perDose = if (o.has("perDose")) o.getInt("perDose") else null,
            refillAt = if (o.has("refillAt")) o.getInt("refillAt") else null,
            every = o.optIntOrNull("every"), dayOfMonth = o.optIntOrNull("dayOfMonth"), daysOn = o.optIntOrNull("daysOn"),
            daysOff = o.optIntOrNull("daysOff"), earlyDays = o.optIntOrNull("earlyDays"),
            strength = o.optString("strength").ifEmpty { null }, form = o.optString("form").ifEmpty { null },
            gapHours = o.optIntOrNull("gapHours"), maxADay = o.optIntOrNull("maxADay"),
        )
    }

    private fun JSONObject.optIntOrNull(k: String): Int? = if (has(k) && !isNull(k)) optInt(k) else null

    /** 26 Dec: the list as a link, the same one the iPhone makes. The medicines ride after "#", which browsers never send to
     *  a website, so nothing is uploaded; the page hands them to Tenzy (tenzy://meds?d=…) or says where to get it. */
    const val LINK_PAGE = "https://manan99991.github.io/tenzy/m.html"
    fun packed(meds: List<Med>): String = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(toJson(meds, keepIds = false).toString().toByteArray())
    fun shareLink(meds: List<Med>): String = LINK_PAGE + "#" + packed(meds)
    fun linkMessage(meds: List<Med>): String =
        com.handytools.app.I18n.t("Your medicine reminders — tap the link to add them to Tenzy:") + "\n" + meds.joinToString("\n") { "• ${it.name} — ${MedLogic.summary(it)}" } + "\n" + shareLink(meds)

    fun shareText(meds: List<Med>): String =
        PREFIX + Base64.encodeToString(toJson(meds, keepIds = false).toString().toByteArray(), Base64.NO_WRAP)

    fun shareMessage(meds: List<Med>): String =
        com.handytools.app.I18n.t("Your medicine reminders:\n") + meds.joinToString("\n") { "• ${it.name} — ${MedLogic.summary(it)}" } +
            com.handytools.app.I18n.t("\n\nTo set them up: open Tenzy → Medicine Reminders → Family & caregiver → Paste a list, after copying this whole message.\n\n") + shareText(meds)

    /** Medicines from a message someone sent, or null if it isn't a Tenzy medicine list. */
    fun imported(text: String): List<Med>? = runCatching {
        // The link (…/m.html#…, tenzy://meds?d=…) or the older "tenzy-meds:" code.
        val marks = listOf("$LINK_PAGE#", "tenzy://meds?d=")
        val m = marks.firstOrNull { text.contains(it) }
        val json = if (m != null) {
            val b = text.substring(text.indexOf(m) + m.length).takeWhile { !it.isWhitespace() }
            String(java.util.Base64.getUrlDecoder().decode(b.replace('+', '-').replace('/', '_').trimEnd('=')))
        } else {
            val i = text.indexOf(PREFIX); if (i < 0) return null
            val b64 = text.substring(i + PREFIX.length).trim().takeWhile { !it.isWhitespace() }
            String(java.util.Base64.getMimeDecoder().decode(b64))
        }
        val list = meds(JSONArray(json))
        if (list.isEmpty() || list.size > 40) null else list.map { it.copy(id = java.util.UUID.randomUUID().toString(), paused = false) }
    }.getOrNull()
}

/**
 * The dose alerts. Android lets only alarm-clock apps ring at the exact minute, so these use the battery-friendly
 * window alarms Android gives every app: each arrives within a few minutes of its time, even when the phone is idle.
 * The next three days are armed, and every medicine's next dose however far off; topped up whenever an alert fires, the page opens, or the phone restarts.
 */
object MedAlarms {
    const val CHANNEL = "medicine"
    private const val PREFS = "medalarms"
    const val ACTION_DOSE = "com.tenzy.med.DOSE"
    const val ACTION_TAKEN = "com.tenzy.med.TAKEN"
    const val ACTION_SNOOZE = "com.tenzy.med.SNOOZE"
    const val ACTION_FOLLOW = "com.tenzy.med.FOLLOW"
    const val ACTION_AGAIN = "com.tenzy.med.AGAIN"
    /** The twin of each of these alarms, that may ring on a phone lying still. */
    const val ACTION_STILL = "com.tenzy.med.STILL"
    const val ACTION_SOON = "com.tenzy.med.SOON"

    fun followUpMinutes(ctx: Context) = ctx.getSharedPreferences("medcare", 0).getInt("followup", 0)

    private fun key(a: MedLogic.Alarm) = "${a.kind}|${a.med}|${a.dose}"
    private fun again(ctx: Context) = ctx.getSharedPreferences("medagain", 0)
    private fun armed(ctx: Context): List<MedLogic.Alarm> = ctx.getSharedPreferences(PREFS, 0).getStringSet("armed", emptySet()).orEmpty().mapNotNull { k -> runCatching {
        val (kind, med, at) = k.split("|"); val dose = at.toLong()
        MedLogic.Alarm(kind, med, dose, when (kind) { ACTION_FOLLOW -> dose + followUpMinutes(ctx) * 60_000L; ACTION_AGAIN -> again(ctx).getLong("$med|$at", dose); else -> dose }) }.getOrNull() }
    private fun cancel(ctx: Context, am: AlarmManager, a: MedLogic.Alarm) { am.cancel(pending(ctx, a.kind, a.med, a.dose)); am.cancel(pending(ctx, a.kind, a.med, a.dose, idle = true)) }

    /** Each one twice, and the first to come is the one that counts: the window alarm is within minutes, but waits while a phone
     *  has lain still for long; the other may ring then too. */
    private fun set(ctx: Context, am: AlarmManager, a: MedLogic.Alarm) {
        am.setWindow(AlarmManager.RTC_WAKEUP, a.due, if (a.kind == ACTION_AGAIN) 60_000L else 5 * 60_000L, pending(ctx, a.kind, a.med, a.dose))
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, a.due, pending(ctx, a.kind, a.med, a.dose, idle = true))
    }

    /** Sets the coming alerts, and tells of a dose whose time passed without one. [gone]: after a restart or an update, when the old alarms no longer come. */
    @Synchronized fun sync(ctx: Context, gone: Boolean = false, told: MedLogic.Alarm? = null) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val now = System.currentTimeMillis()
        val (meds, log) = MedStore.load(ctx)
        val old = armed(ctx).filter { told == null || key(it) != key(told) }
        // A heads-up days before is never "a dose whose time passed": it is set again below, never posted late.
        val (wait, late) = MedLogic.passed(old, now, gone) { a -> a.kind != ACTION_SOON && meds.firstOrNull { it.id == a.med }?.let { a.dose in MedLogic.doses(it, a.dose) && !MedStore.isTaken(log, it, a.dose) } == true }
        val snoozed = old.filter { a -> a.kind == ACTION_AGAIN && a.due > now && meds.any { it.id == a.med && !it.paused && !MedStore.isTaken(log, it, a.dose) } }
        (old - wait.toSet()).forEach { cancel(ctx, am, it) }
        val next = snoozed + MedLogic.upcoming(meds, now).map { (m, at) -> MedLogic.Alarm(ACTION_DOSE, m.id, at, at) } +
            MedLogic.followUps(meds, { m, at -> MedStore.isTaken(log, m, at) }, followUpMinutes(ctx), now).map { (m, dose, at) -> MedLogic.Alarm(ACTION_FOLLOW, m.id, dose, at) } +
            // 26 Dec (med-freq): a heads-up some days before a dose that comes weeks or months apart.
            MedLogic.headsUps(meds, now).map { (m, soon, dose) -> MedLogic.Alarm(ACTION_SOON, m.id, dose, soon) }
        // Never more than their share of the phone's alarm list, so the diary, the bedtime nudge and the autoruns always have a place too.
        val booked = com.handytools.app.tools.notice.Booking.fit(next, com.handytools.app.tools.notice.Booking.MEDICINES, due = { it.due }, of = { it.med })
        (next - booked.toSet()).forEach { cancel(ctx, am, it) }
        // One the phone refuses never stops the rest from being set.
        val placed = booked.filter { a -> runCatching { set(ctx, am, a) }.isSuccess }
        ctx.getSharedPreferences(PREFS, 0).edit().putStringSet("armed", (wait + placed).mapTo(mutableSetOf(), ::key)).commit()
        // Long past its time it only asks whether it was taken: it never tells anyone to take a dose hours late.
        if (late.isNotEmpty()) again(ctx).edit().apply { late.forEach { putLong("told|${key(it)}", now) } }.commit()
        late.forEach { a -> meds.firstOrNull { it.id == a.med }?.let { postDose(ctx, it, a.dose, followUp = a.kind == ACTION_FOLLOW || now - a.dose > 15 * 60_000L) } }
    }

    /** An alarm rang. True if it's the first word about it (each is set twice). */
    @Synchronized fun rang(ctx: Context, kind: String, med: String, dose: Long): Boolean {
        val a = MedLogic.Alarm(kind, med, dose, dose); val p = again(ctx); val said = "told|${key(a)}"; val now = System.currentTimeMillis()
        ctx.getSystemService(AlarmManager::class.java)?.let { cancel(ctx, it, a) }
        // Only what was surely told already is kept quiet: an alarm nobody knows of rings.
        val first = p.getLong(said, 0L) == 0L
        p.edit().apply { p.all.forEach { (k, v) -> if (k.startsWith("told|") && now - (v as? Long ?: 0L) > 3 * MedLogic.DAY) remove(k) }; if (kind == ACTION_AGAIN) remove("$med|$dose"); putLong(said, now) }.commit()
        sync(ctx, told = a); return first
    }

    private fun pending(ctx: Context, action: String, medId: String, at: Long, idle: Boolean = false): PendingIntent = PendingIntent.getBroadcast(
        ctx, "$action$medId$at".hashCode(),
        Intent(ctx, MedReceiver::class.java).setAction(if (idle) ACTION_STILL else action).putExtra("med", medId).putExtra("at", at).putExtra("kind", action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun channel(ctx: Context): NotificationManager? {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return null
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Medicine reminders", NotificationManager.IMPORTANCE_HIGH))
        return nm
    }

    fun notifId(medId: String, at: Long) = "$medId$at".hashCode()

    /** One dose alert with Taken and Snooze 10 min, opening Medicine Reminders when tapped. */
    fun postDose(ctx: Context, m: Med, at: Long, followUp: Boolean = false, test: Boolean = false) {
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = channel(ctx) ?: return
        val open = PendingIntent.getActivity(ctx, notifId(m.id, at),
            Intent(ctx, MainActivity::class.java).putExtra("route", "medreminder").putExtra("med", m.id).putExtra("at", at)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val whenText = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(at))
        val title = if (followUp) com.handytools.app.I18n.f("Did you take your %@?", m.name) else com.handytools.app.I18n.f("Time for %@", m.name)
        val body = if (followUp) com.handytools.app.I18n.f("It was due at %@. Tap Taken if you have.", whenText)
            else m.alertBody.ifEmpty { com.handytools.app.I18n.f("Due at %@", whenText) }
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif).setContentTitle(if (test) com.handytools.app.I18n.t("Test") + " · " + title else title).setContentText(body)
            .setContentIntent(open).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_REMINDER)
            .addAction(0, "Taken ✓", pending(ctx, ACTION_TAKEN, m.id, at))
            .addAction(0, "Snooze 10 min", pending(ctx, ACTION_SNOOZE, m.id, at))
            .build()
        runCatching { nm.notify(notifId(m.id, at), n) }
    }

    /** The heads-up days before a long-gap dose: no Taken button (it isn't the dose); a tap opens that medicine. */
    fun postSoon(ctx: Context, m: Med, dose: Long, title: (String) -> String = { com.handytools.app.I18n.t(it) }) {
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = channel(ctx) ?: return
        val open = PendingIntent.getActivity(ctx, "soon${m.id}$dose".hashCode(),
            Intent(ctx, MainActivity::class.java).putExtra("route", "medreminder").putExtra("med", m.id).putExtra("at", dose).putExtra("soon", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val whenText = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(dose))
        runCatching { nm.notify("soon${m.id}$dose".hashCode(), NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(MedLogic.earlyTitle(m, m.earlyDays ?: 1, title)).setContentText(title("Due %@").replace("%@", whenText))
            .setContentIntent(open).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_REMINDER).build()) }
    }

    fun postRefill(ctx: Context, m: Med) {
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = channel(ctx) ?: return
        val (t, b) = MedLogic.refillMessage(m)
        val open = PendingIntent.getActivity(ctx, "refill${m.id}".hashCode(),
            Intent(ctx, MainActivity::class.java).putExtra("route", "medreminder").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching { nm.notify("refill${m.id}".hashCode(), NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(t).setContentText(b).setStyle(NotificationCompat.BigTextStyle().bigText(b)).setContentIntent(open).setAutoCancel(true).build()) }
    }

    fun dismiss(ctx: Context, medId: String, at: Long) {
        ctx.getSystemService(NotificationManager::class.java)?.cancel(notifId(medId, at))
    }

    @Synchronized fun snooze(ctx: Context, medId: String, at: Long, minutes: Int = 10) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        dismiss(ctx, medId, at)
        // Kept with the others, so a restart or an update in these minutes doesn't lose it.
        val a = MedLogic.Alarm(ACTION_AGAIN, medId, at, System.currentTimeMillis() + minutes * 60_000L)
        again(ctx).edit().putLong("$medId|$at", a.due).remove("told|${key(a)}").commit(); set(ctx, am, a)
        val p = ctx.getSharedPreferences(PREFS, 0); p.edit().putStringSet("armed", p.getStringSet("armed", emptySet()).orEmpty() + key(a)).commit()
    }
}

/** Fires for a dose, a follow-up, or the Taken / Snooze buttons on an alert. */
class MedReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        runCatching {
            val medId = intent.getStringExtra("med") ?: return
            val at = intent.getLongExtra("at", 0L)
            val (meds, log) = MedStore.load(ctx)
            val m = meds.firstOrNull { it.id == medId } ?: return
            val kind = if (intent.action == MedAlarms.ACTION_STILL) intent.getStringExtra("kind").orEmpty() else intent.action.orEmpty()
            if (kind == MedAlarms.ACTION_DOSE || kind == MedAlarms.ACTION_FOLLOW || kind == MedAlarms.ACTION_AGAIN || kind == MedAlarms.ACTION_SOON) { if (!MedAlarms.rang(ctx, kind, medId, at)) return } else MedAlarms.sync(ctx)
            when (kind) {
                MedAlarms.ACTION_DOSE, MedAlarms.ACTION_AGAIN -> if (!MedStore.isTaken(log, m, at)) MedAlarms.postDose(ctx, m, at)
                MedAlarms.ACTION_FOLLOW -> if (!MedStore.isTaken(log, m, at)) MedAlarms.postDose(ctx, m, at, followUp = true)
                MedAlarms.ACTION_TAKEN -> MedStore.setTaken(ctx, medId, at, true)
                MedAlarms.ACTION_SNOOZE -> MedAlarms.snooze(ctx, medId, at)
                MedAlarms.ACTION_SOON -> if (!MedStore.isTaken(log, m, at)) MedAlarms.postSoon(ctx, m, at)
            }
        }
    }
}
