package com.handytools.app.tools.notice

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.handytools.app.I18n
import com.handytools.app.MainActivity
import com.handytools.app.R

/**
 * Tenzy's notifications, put together by kind: two or more of a kind show as one summary ("3 autoruns finished") with a line for each, and
 * one on its own stays as it is. Medicine alerts have no kind here: each dose is always its own notification, never folded away.
 */
object Notices {
    enum class Kind(val group: String, val one: String, val many: String, val route: String) {
        AUTORUNS("tenzy.autoruns", "1 autorun finished", "%d autoruns finished", "autoruns"),
        REMINDERS("tenzy.reminders", "1 reminder", "%d reminders", "home"),
        BILLS("tenzy.bills", "1 bill or receipt", "%d bills and receipts", "docs"),
        JOBS("tenzy.jobs", "1 job finished", "%d jobs finished", "home"),
        WATCH("tenzy.watch", "1 price or page changed", "%d prices or pages changed", "pricewatch"),
        CONTACTS("tenzy.contacts", "1 note about your contacts", "%d notes about your contacts", "contacts"),
    }

    /** Sends [n] in its kind's group, then the summary when there are two or more of that kind showing. */
    fun post(ctx: Context, kind: Kind, id: Int, n: NotificationCompat.Builder, channel: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        runCatching { nm.notify(id, n.setGroup(kind.group).build()) }
        summarise(ctx, kind, channel)
    }

    /** The same for a notification already built: it joins its kind's group. */
    fun send(ctx: Context, kind: Kind, channel: String, id: Int, n: Notification) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val grouped = runCatching { Notification.Builder.recoverBuilder(ctx, n).setGroup(kind.group).build() }.getOrDefault(n)
        runCatching { nm.notify(id, grouped) }
        summarise(ctx, kind, channel)
    }

    /** One summary for the kind while two or more are showing; none (and the old one gone) with fewer. */
    fun summarise(ctx: Context, kind: Kind, channel: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val mine = runCatching { nm.activeNotifications.filter { it.notification.group == kind.group && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 } }.getOrDefault(emptyList())
        val sid = kind.group.hashCode()
        if (mine.size < 2) { if (mine.isEmpty()) nm.cancel(sid); return }
        val lines = mine.sortedByDescending { it.postTime }.map { s -> s.notification.extras.let { e -> listOfNotNull(e.getCharSequence(Notification.EXTRA_TITLE), e.getCharSequence(Notification.EXTRA_TEXT)).joinToString(": ") } }
        val title = I18n.fmt(kind.many, mine.size)
        val style = NotificationCompat.InboxStyle().setBigContentTitle(title).also { st -> lines.take(6).forEach { st.addLine(it) }; if (lines.size > 6) st.setSummaryText(I18n.fmt("and %d more", lines.size - 6)) }
        val open = PendingIntent.getActivity(ctx, sid, Intent(ctx, MainActivity::class.java).putExtra("route", kind.route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val s = NotificationCompat.Builder(ctx, channel).setSmallIcon(R.drawable.ic_notif).setContentTitle(title).setContentText(lines.first()).setStyle(style)
            .setGroup(kind.group).setGroupSummary(true).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN).setContentIntent(open).setAutoCancel(true)
        runCatching { nm.notify(sid, s.build()) }
    }
}
