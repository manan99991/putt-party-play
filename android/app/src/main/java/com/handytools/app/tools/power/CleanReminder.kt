package com.handytools.app.tools.power

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.handytools.app.I18n
import com.handytools.app.MainActivity
import com.handytools.app.Permissions
import com.handytools.app.R

/**
 * "Notify me when it's time to clean" (Cleaner): tell me when I have 100 / 300 / 500 / my own number of screenshots.
 * Checked once a day with an ordinary inexact alarm (no exact-alarm permission) and when the Cleaner opens; fires from
 * a fresh count only, at most once a day. Tapping it opens the Cleaner. Mirrors the iPhone's screenshots smart-alert.
 */
object CleanReminder {
    const val NOTE_ID = 7302
    private const val CHANNEL = "cleanup"
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("cleanreminder", 0)

    fun on(ctx: Context) = prefs(ctx).getBoolean("on", false)
    fun limit(ctx: Context) = prefs(ctx).getInt("limit", 100)
    fun set(ctx: Context, on: Boolean, limit: Int) { prefs(ctx).edit().putBoolean("on", on).putInt("limit", limit).remove("fired").apply(); arm(ctx) }

    /** Fire now? On, at or past the limit, and not in the last 20 hours. Pure. */
    fun shouldFire(on: Boolean, count: Int, limit: Int, lastFired: Long, now: Long) = on && count >= limit && now - lastFired >= 20 * 3_600_000L

    fun message(count: Int, limit: Int) = com.handytools.app.I18n.f("You have %@ screenshots", count) to com.handytools.app.I18n.f("That's past your %@. Tap to tidy them up — keep the ones you want.", limit)

    fun check(ctx: Context, now: Long = System.currentTimeMillis()) {
        if (!on(ctx)) return
        val n = CleanupEngine.screenshotCount(ctx)
        if (shouldFire(true, n, limit(ctx), prefs(ctx).getLong("fired", 0L), now)) {
            post(ctx, n, limit(ctx), test = false)
            prefs(ctx).edit().putLong("fired", now).apply()
        }
    }

    fun post(ctx: Context, count: Int, limit: Int, test: Boolean) {
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, I18n.t("Clean Up"), NotificationManager.IMPORTANCE_DEFAULT))
        val (title, body) = message(count, limit)
        val open = PendingIntent.getActivity(ctx, "cleanup".hashCode(),
            Intent(ctx, MainActivity::class.java).putExtra("route", "cleanup").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle((if (test) I18n.t("Test") + " · " else "") + title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setContentIntent(open).setAutoCancel(true).build()
        runCatching { nm.notify(NOTE_ID, n) }
    }

    /** A daily inexact check while it's on; cancelled when it's off. */
    fun arm(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(ctx, 7302, Intent(ctx, CleanReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.cancel(pi)
        if (on(ctx)) am.setInexactRepeating(AlarmManager.RTC, System.currentTimeMillis() + AlarmManager.INTERVAL_HOUR, AlarmManager.INTERVAL_DAY, pi)
    }
}

class CleanReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val done = goAsync()
        Thread { try { CleanReminder.check(ctx.applicationContext) } finally { done.finish() } }.start()
    }
}
