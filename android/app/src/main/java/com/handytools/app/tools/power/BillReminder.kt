package com.handytools.app.tools.power

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import androidx.core.app.NotificationCompat
import com.handytools.app.I18n
import com.handytools.app.MainActivity
import com.handytools.app.Permissions
import com.handytools.app.R
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import java.time.ZoneId

/**
 * "Reminder from a scanned bill" (Scan): read a due date off the scanned pages (on-device OCR) and set a one-shot
 * reminder for the day before it's due. Pure parsing in [BillDue] is unit-tested; the reminder uses an ordinary
 * (inexact) alarm, so it needs no special permission and can arrive a few minutes late when the phone saves battery.
 * Mirrors the iPhone's "reminder from a scanned bill". Nothing leaves the phone.
 */
object BillDue {
    data class Found(val date: LocalDate, val amount: String?)

    private val DUE = Regex(
        "(due date|payment due|amount due|balance due|total due|please pay by|pay by|due by|payment is due|autopay|\\bdue\\b)",
        RegexOption.IGNORE_CASE)
    private val MONTHS = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12)

    private data class Hit(val at: Int, val date: LocalDate)

    /** Read the pages on-device and find a bill's due date, or null. */
    internal suspend fun scan(ctx: Context, pages: List<DocScanPage>, filter: DocScanFilter, today: LocalDate = LocalDate.now()): Found? {
        if (pages.isEmpty()) return null
        val recognizer = try { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) } catch (_: Exception) { return null }
        val sb = StringBuilder()
        try {
            pages.forEach { src ->
                val bmp = DocEngine.process(src.source, src.rotation, filter, lowMem = true)
                runCatching {
                    val t = recognizer.process(InputImage.fromBitmap(bmp, 0)).await()
                    sb.append(t.text).append('\n')
                }
                bmp.recycle()
            }
        } finally { runCatching { recognizer.close() } }
        return find(sb.toString(), today)
    }

    /** Parse a due date (and an amount, when near "amount due") out of OCR text. Pure. */
    fun find(text: String, today: LocalDate = LocalDate.now()): Found? {
        if (text.isBlank()) return null
        val dates = allDates(text, today)
        if (dates.isEmpty()) return null
        // Prefer a date that follows a "due" phrase within a short window; otherwise the nearest date after any "due".
        val dueAt = DUE.findAll(text).map { it.range.first }.toList()
        val chosen: LocalDate = run {
            for (window in intArrayOf(45, 120)) {
                for (d in dueAt) {
                    val near = dates.filter { it.at in d..(d + window) }.minByOrNull { it.at }
                    if (near != null) return@run near.date
                }
            }
            // A date on the same line as a "due" keyword but just before it (e.g. "01/15/2027 Due").
            for (d in dueAt) {
                val before = dates.filter { it.at in (d - 40)..d }.maxByOrNull { it.at }
                if (before != null) return@run before.date
            }
            return null
        }
        return Found(chosen, amountNear(text))
    }

    private fun amountNear(text: String): String? {
        val m = Regex("(amount due|total due|balance due|please pay)[^\\n]{0,40}?(\\$?\\s?\\d[\\d,]*\\.\\d{2})", RegexOption.IGNORE_CASE).find(text)
        return m?.groupValues?.get(2)?.replace(" ", "")?.let { if (it.startsWith("$")) it else "$$it" }
    }

    private fun allDates(text: String, today: LocalDate): List<Hit> {
        val out = ArrayList<Hit>()
        // ISO yyyy-mm-dd
        Regex("(\\d{4})-(\\d{1,2})-(\\d{1,2})").findAll(text).forEach { m ->
            make(m.groupValues[1].toInt(), m.groupValues[2].toIntOrNull(), m.groupValues[3].toIntOrNull(), today)?.let { out += Hit(m.range.first, it) }
        }
        // US numeric mm/dd/yyyy or mm/dd/yy or mm/dd (year inferred)
        Regex("(?<![\\d/])(\\d{1,2})[/\\-.](\\d{1,2})(?:[/\\-.](\\d{2,4}))?(?![\\d/])").findAll(text).forEach { m ->
            val mo = m.groupValues[1].toIntOrNull(); val day = m.groupValues[2].toIntOrNull()
            val yr = m.groupValues[3].toIntOrNull()?.let { if (it < 100) 2000 + it else it }
            makeMD(mo, day, yr, today)?.let { out += Hit(m.range.first, it) }
        }
        // Month name: "Jan 5, 2027" / "January 5" / "Jan. 5th 2027"
        Regex("([A-Za-z]{3,9})\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?,?\\s*(\\d{4})?", RegexOption.IGNORE_CASE).findAll(text).forEach { m ->
            val mo = MONTHS[m.groupValues[1].take(3).lowercase()]
            val day = m.groupValues[2].toIntOrNull()
            val yr = m.groupValues[3].toIntOrNull()
            makeMD(mo, day, yr, today)?.let { out += Hit(m.range.first, it) }
        }
        // Day month: "5 January 2027" / "5th Jan"
        Regex("(\\d{1,2})(?:st|nd|rd|th)?\\s+([A-Za-z]{3,9})\\.?,?\\s*(\\d{4})?", RegexOption.IGNORE_CASE).findAll(text).forEach { m ->
            val day = m.groupValues[1].toIntOrNull()
            val mo = MONTHS[m.groupValues[2].take(3).lowercase()]
            val yr = m.groupValues[3].toIntOrNull()
            makeMD(mo, day, yr, today)?.let { out += Hit(m.range.first, it) }
        }
        return out
    }

    private fun make(year: Int, month: Int?, day: Int?, today: LocalDate): LocalDate? {
        if (month == null || day == null || month !in 1..12 || day !in 1..31) return null
        return runCatching { LocalDate.of(year, month, day) }.getOrNull()
    }

    /** Build a date from month+day, inferring the year so the date is the next occurrence from [today] (within a year). */
    private fun makeMD(month: Int?, day: Int?, year: Int?, today: LocalDate): LocalDate? {
        if (month == null || day == null || month !in 1..12 || day !in 1..31) return null
        if (year != null) return runCatching { LocalDate.of(year, month, day) }.getOrNull()
        val thisYear = runCatching { LocalDate.of(today.year, month, day) }.getOrNull() ?: return null
        // A bill's "due" date is in the near future; if this year's already past, it means next year.
        return if (thisYear.isBefore(today.minusDays(3))) thisYear.plusYears(1) else thisYear
    }
}

object BillReminder {
    const val NOTE_ID = 7355
    private const val CHANNEL = "bill_reminder"

    /** When the reminder should fire for a bill due [due]: the day before at 9am, or soon if that's already past. */
    fun triggerAt(due: LocalDate, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Long {
        val dayBefore = due.minusDays(1).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        if (dayBefore > now) return dayBefore
        val onDay = due.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        if (onDay > now) return onDay
        return now + 60_000L   // already due — remind in a minute so it never silently does nothing
    }

    fun words(due: LocalDate, amount: String?): Pair<String, String> {
        val amt = if (amount.isNullOrBlank()) "" else " of $amount"
        val title = com.handytools.app.I18n.f("Bill due %@", due.format(java.time.format.DateTimeFormatter.ofPattern("MMM d")))
        val body = com.handytools.app.I18n.f("A bill%@ is due %@. Tap to open your scans.", amt, due.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, MMM d")))
        return title to body
    }

    /** Set the one-shot reminder (ordinary alarm — no exact-alarm permission). */
    fun schedule(ctx: Context, due: LocalDate, amount: String?, at: Long = triggerAt(due)) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val (title, body) = words(due, amount)
        val pi = PendingIntent.getBroadcast(ctx, NOTE_ID,
            Intent(ctx, BillReminderReceiver::class.java).putExtra("title", title).putExtra("body", body),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.cancel(pi)
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
    }

    fun post(ctx: Context, title: String, body: String, test: Boolean) {
        BillDuePage.remember(ctx, title, body)
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, I18n.t("Bill reminders"), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(ctx, NOTE_ID,
            Intent(ctx, MainActivity::class.java).putExtra("route", "billdue").putExtra("billTitle", title).putExtra("billBody", body)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle((if (test) I18n.t("Test") + " · " else "") + title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setContentIntent(open).setAutoCancel(true).build()
        runCatching { com.handytools.app.tools.notice.Notices.send(ctx, com.handytools.app.tools.notice.Notices.Kind.BILLS, CHANNEL, NOTE_ID, n) }
    }
}

class BillReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val title = intent.getStringExtra("title") ?: return
        val body = intent.getStringExtra("body") ?: ""
        BillReminder.post(ctx.applicationContext, title, body, test = false)
    }
}
