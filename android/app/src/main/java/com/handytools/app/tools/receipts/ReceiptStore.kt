package com.handytools.app.tools.receipts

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
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import org.json.JSONArray
import org.json.JSONObject

/** Receipts persisted as a small JSON file in the app's private storage — no database, no network. */
object ReceiptStore {
    fun file(ctx: Context) = File(ctx.filesDir, "receipts.json")

    fun load(ctx: Context): List<Receipt> {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val items = o.optJSONArray("items")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
                Receipt(
                    o.getLong("id"), o.getString("merchant"), o.getString("total"),
                    o.getLong("purchaseMs"), o.getInt("warrantyMonths"), o.getString("imagePath"),
                    o.optString("rawText", ""), items, if (o.has("returnDays") && !o.isNull("returnDays")) o.getInt("returnDays") else null,
                    o.optLong("addedMs", o.getLong("id")),
                )
            }.sortedBy { it.warrantyEndMs }
        } catch (e: Exception) { emptyList() }
    }

    fun save(ctx: Context, list: List<Receipt>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id); put("merchant", r.merchant); put("total", r.total)
                put("purchaseMs", r.purchaseMs); put("warrantyMonths", r.warrantyMonths); put("imagePath", r.imagePath)
                put("rawText", r.rawText); put("items", JSONArray(r.items)); r.returnDays?.let { put("returnDays", it) }; put("addedMs", r.addedMs)
            })
        }
        try { com.handytools.app.data.SafeStore.write(file(ctx), arr.toString()) } catch (_: Exception) {}
        ReceiptAlerts.arm(ctx)
    }
}

/**
 * The receipt alerts (the iPhone's WarrantyReminders and ReturnReminders): a warranty ending in 7, 14 or 30 days, a
 * return window closing in two days, and the last day to return. One quiet daily look at 9:00 (an inexact alarm, put
 * back after a restart) posts what's due; tapping one opens Warranty & Receipts.
 */
object ReceiptAlerts {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("receipts", 0)
    fun warrantyOn(ctx: Context) = prefs(ctx).getBoolean("warranty.remind", true)
    fun returnsOn(ctx: Context) = prefs(ctx).getBoolean("returns.remind", true)
    fun lead(ctx: Context) = prefs(ctx).getInt("warranty.lead", 7)
    fun set(ctx: Context, warranty: Boolean = warrantyOn(ctx), returns: Boolean = returnsOn(ctx), lead: Int = lead(ctx)) {
        prefs(ctx).edit().putBoolean("warranty.remind", warranty).putBoolean("returns.remind", returns).putInt("warranty.lead", lead).apply()
        arm(ctx)
    }

    private fun pi(ctx: Context) = PendingIntent.getBroadcast(ctx, 7440, Intent(ctx, ReceiptAlertReceiver::class.java).setAction(ReceiptAlertReceiver.CHECK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun arm(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pi(ctx))
        if (!warrantyOn(ctx) && !returnsOn(ctx)) return
        if (ReceiptStore.load(ctx).none { it.warrantyMonths > 0 || it.returnDays != null }) return
        var at = LocalDate.now().atTime(9, 0)
        if (!at.isAfter(java.time.LocalDateTime.now())) at = at.plusDays(1)
        am.setWindow(AlarmManager.RTC_WAKEUP, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), 30 * 60_000L, pi(ctx))
    }

    private fun fmt(d: LocalDate) = d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

    /** The words an alert says, in the phone's language. */
    fun message(r: Receipt, a: ReceiptVault.Alert): Pair<String, String> = when (a) {
        ReceiptVault.Alert.WARRANTY -> I18n.t("Warranty ending soon") to
            I18n.fmt("%1\$@ — warranty ends %2\$@. Tap to find the receipt.", r.merchant, fmt(r.warrantyEnds() ?: LocalDate.now()))
        else -> I18n.t(if (a == ReceiptVault.Alert.RETURN_LAST_DAY) "Last day to return" else "Return window closing") to
            I18n.fmt("%1\$@ — return by %2\$@. Tap for the receipt.", r.merchant + (if (r.total.isBlank()) "" else " · ${r.total}"), fmt(r.returnBy() ?: LocalDate.now()))
    }

    /** Today's alerts (or, for a Test run, how one will look). Returns how many were posted. */
    fun post(ctx: Context, test: Boolean = false): Int {
        if (!Permissions.canPostNotifications(ctx)) return 0
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return 0
        nm.createNotificationChannel(NotificationChannel("receipts", I18n.t("Warranty & Receipts"), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(ctx, 7441, Intent(ctx, MainActivity::class.java).putExtra("route", "receipts")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val list = ReceiptStore.load(ctx)
        val due: List<Pair<Receipt, ReceiptVault.Alert>> = if (test) {
            val r = list.firstOrNull { it.warrantyMonths > 0 } ?: Receipt(0, I18n.t("Your receipt"), "", System.currentTimeMillis(), 1, "")
            listOf(r to ReceiptVault.Alert.WARRANTY)
        } else list.flatMap { r -> ReceiptVault.alertsFor(r, LocalDate.now(), lead(ctx), warrantyOn(ctx), returnsOn(ctx)).map { r to it } }
        due.forEachIndexed { i, (r, a) ->
            val (title, body) = message(r, a)
            runCatching {
                nm.notify(7450 + ((r.id + a.ordinal) % 500).toInt() + i, NotificationCompat.Builder(ctx, "receipts").setSmallIcon(R.drawable.ic_notif)
                    .setContentTitle((if (test) I18n.t("Test run") + " · " else "") + title).setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setContentIntent(open).setAutoCancel(true).build())
            }
        }
        return due.size
    }
}

class ReceiptAlertReceiver : BroadcastReceiver() {
    companion object { const val CHECK = "com.tenzy.receipts.CHECK" }
    override fun onReceive(ctx: Context, intent: Intent) {
        runCatching { if (intent.action == CHECK) ReceiptAlerts.post(ctx); ReceiptAlerts.arm(ctx) }
    }
}
