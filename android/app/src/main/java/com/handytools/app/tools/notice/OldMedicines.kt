package com.handytools.app.tools.notice

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.handytools.app.I18n
import com.handytools.app.MainActivity
import com.handytools.app.Permissions
import com.handytools.app.R
import com.handytools.app.tools.TimeOfDay
import com.handytools.app.tools.health.HealthTools
import org.json.JSONObject
import java.io.File

/**
 * Only does anything in a build without the health tools (healthTools=false). For people who saved medicines in an earlier
 * version: their alarms are cancelled, they are told once and clearly that no more reminders will come, and they can read and
 * export the list they saved. Nothing they saved is changed or deleted; the file is only ever read. A build with the tools
 * takes all of that back ([undo]): the notice goes and every reminder is set again.
 */
object OldMedicines {
    const val OLD_ROUTE = "medreminder"
    const val NOTE_ID = 7790
    const val CHANNEL = "important"
    private const val PREFS = "old_medicines"
    private const val SEEN = "seen"; private const val POSTED = "posted"; private const val SETTLED = "settled"

    data class Entry(val name: String, val lines: List<String>)

    private fun file(ctx: Context) = File(ctx.filesDir, "tenzy-meds.json")
    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, 0)

    fun saved(ctx: Context): Boolean = !HealthTools.ON && load(ctx).isNotEmpty()
    /** The notice still has to be read. */
    fun owed(ctx: Context): Boolean = saved(ctx) && !prefs(ctx).getBoolean(SEEN, false)
    fun read(ctx: Context) {
        prefs(ctx).edit().putBoolean(SEEN, true).apply()
        ctx.getSystemService(NotificationManager::class.java)?.cancel(NOTE_ID)
    }

    fun load(ctx: Context, is24: Boolean = android.text.format.DateFormat.is24HourFormat(ctx)): List<Entry> =
        runCatching { parse(file(ctx).readText(), is24) }.getOrDefault(emptyList())

    /** The saved list in plain words: what they typed, and the times they had set. */
    fun parse(json: String, is24: Boolean): List<Entry> {
        val a = JSONObject(json).getJSONArray("meds")
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").trim().ifEmpty { return@mapNotNull null }
            val times = o.optJSONArray("times")?.let { t -> (0 until t.length()).mapNotNull { t.optJSONObject(it) }
                .map { TimeOfDay(it.optInt("hour"), it.optInt("minute")) }.distinct().sorted().joinToString(", ") { it.label(is24) } }.orEmpty()
            val whenDue = when (o.optString("pattern", "daily")) {
                "everyHours" -> "${I18n.t("Every")} ${o.optInt("everyHours", 8)} h, ${TimeOfDay(o.optInt("firstHour", 8), 0).label(is24)} – ${TimeOfDay(o.optInt("lastHour", 22), 0).label(is24)}"
                "weekdays" -> (o.optJSONArray("weekdays")?.let { w -> (0 until w.length()).map { w.optInt(it) }.filter { it in 1..7 }
                    .sortedBy { (it + 5) % 7 }.joinToString(", ") { d -> java.time.DayOfWeek.of(if (d == 1) 7 else d - 1).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()) } }.orEmpty() + " " + times).trim()
                else -> if (times.isEmpty()) "" else "${I18n.t("Every day")}, $times"
            }
            Entry(name, listOfNotNull(o.optString("dose").trim().ifEmpty { null }, whenDue.ifEmpty { null }, o.optString("note").trim().ifEmpty { null },
                if (o.has("supply")) "${o.optInt("supply")} ${I18n.t("left when last counted")}" else null,
                if (o.optBoolean("paused")) I18n.t("Paused") else null))
        }
    }

    fun text(list: List<Entry>): String = I18n.t("Medicines saved in Tenzy") + "\n\n" +
        list.joinToString("\n\n") { e -> (listOf(e.name) + e.lines.map { "  $it" }).joinToString("\n") } +
        "\n\n" + I18n.t("Tenzy no longer sends reminders for these.") + "\n"

    // ---- after an update ----

    private const val P = "com.handytools.app.tools."
    /** What the removed tools could have armed: the class each alarm went to, its action and its number. */
    private fun fixedAlarms() = listOf(
        Triple("${P}diary.DiaryReceiver", "com.tenzy.diary.ASK", 7760), Triple("${P}diary.DiaryReceiver", "com.tenzy.diary.MONTH", 7770),
        Triple("${P}power.BedtimeReceiver", "com.tenzy.rest.BEDTIME", 7363),
        // Each evening alarm's twin, that rings on a phone lying still.
        Triple("${P}diary.DiaryReceiver", "com.tenzy.diary.ASK", 7768), Triple("${P}power.BedtimeReceiver", "com.tenzy.rest.BEDTIME", 7366))

    /** An alarm an earlier version armed, if it's still there. The class is gone, so it's found by name. */
    fun oldAlarm(ctx: Context, cls: String, action: String, code: Int): PendingIntent? = PendingIntent.getBroadcast(
        ctx, code, Intent(action).setComponent(ComponentName(ctx.packageName, cls)), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)

    /** Clears the old alarms, alerts and alert settings, and posts the notice. Safe to run at every start. */
    @Synchronized fun settle(ctx: Context) {
        if (HealthTools.ON) { undo(ctx); return }
        val am = ctx.getSystemService(AlarmManager::class.java); val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!prefs(ctx).getBoolean(SETTLED, false)) {
            val armed = ctx.getSharedPreferences("medalarms", 0).getStringSet("armed", emptySet()).orEmpty()
            val doses = armed.flatMap { k -> k.split("|").takeIf { it.size == 3 }?.let { l -> listOf(l[0], "com.tenzy.med.STILL").map { Triple("${P}meds.MedReceiver", it, (l[0] + l[1] + l[2]).hashCode()) } }.orEmpty() }
            (doses + fixedAlarms()).forEach { (c, a, n) ->
                runCatching { oldAlarm(ctx, c, a, n)?.let { am?.cancel(it); it.cancel() } }
            }
            // Their notification settings go too, and anything of theirs still showing with them.
            listOf("medicine", "daydiary", "rest").forEach { runCatching { nm?.deleteNotificationChannel(it) } }
            prefs(ctx).edit().putBoolean(SETTLED, true).apply()
        }
        if (owed(ctx) && !prefs(ctx).getBoolean(POSTED, false) && Permissions.canPostNotifications(ctx) && nm != null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, I18n.t("Important changes"), NotificationManager.IMPORTANCE_HIGH))
            val open = PendingIntent.getActivity(ctx, NOTE_ID, Intent(ctx, MainActivity::class.java).putExtra("route", "oldmedicines")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val body = I18n.t(NOTICE)
            runCatching { nm.notify(NOTE_ID, NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif).setContentTitle(I18n.t(TITLE))
                .setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body)).setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(open).build()) }.onSuccess { prefs(ctx).edit().putBoolean(POSTED, true).apply() }
        }
    }

    /** The reminders are here again: someone a build without them told otherwise gets them back, and the notice goes. */
    private fun undo(ctx: Context) {
        if (prefs(ctx).all.isEmpty()) return
        HealthTools.rearm(ctx)
        ctx.getSystemService(NotificationManager::class.java)?.let { nm -> nm.cancel(NOTE_ID); runCatching { nm.deleteNotificationChannel(CHANNEL) } }
        prefs(ctx).edit().clear().apply()          // so a later build without them would tell them again
    }

    const val TITLE = "Medicine reminders have stopped"
    const val NOTICE = "This version of Tenzy doesn't send medicine reminders. Don't rely on Tenzy for your doses: set them up somewhere else today. Your list is still on this phone."
}

/** Right after an update, even if Tenzy isn't opened: reminders are set again, or, in a build without them, the person hears that none will come. */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) { runCatching { OldMedicines.settle(ctx) }; HealthTools.rearm(ctx) }
    }
}
