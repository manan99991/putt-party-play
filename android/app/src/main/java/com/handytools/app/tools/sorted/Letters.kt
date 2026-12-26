package com.handytools.app.tools.sorted

import com.handytools.app.tools.SavedList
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
import com.handytools.app.tools.bin.AppBin
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** A letter or bill the person kept, with the details they checked (the iPhone's SortedLetters.Item). */
data class Letter(
    val id: String = java.util.UUID.randomUUID().toString(), val kind: String, val title: String, val amount: String? = null, val due: LocalDate? = null,
    val summary: String = "", /** Days before; null none, 0 on the day. */ val remindDays: Int? = null, val hour: Int = 9, val alsoOnDay: Boolean = true,
    val done: Boolean = false, val added: Long = System.currentTimeMillis(),
    /** How often it comes back; the day of the month it really falls on; the bills of one series; the letter's own pages, kept as a PDF on this phone. */
    val repeats: BillRepeats? = null, val day: Int? = null, val series: String? = null, val page: String? = null)

/** What to do with kept letters. Plain Kotlin, unit-tested. */
object Letters {
    val choices: List<Pair<Int?, String>> = listOf(null to "No reminder", 0 to "On the day", 1 to "Day before", 3 to "3 days before", 7 to "A week before")

    /** When its reminders come, soonest first; none once it's done or the moment has passed. */
    fun remindAt(l: Letter, now: LocalDateTime): List<LocalDateTime> {
        val due = l.due ?: return emptyList(); val days = l.remindDays ?: return emptyList()
        if (l.done) return emptyList()
        val out = listOf(due.minusDays(days.toLong()).atTime(l.hour, 0)) + if (days > 0 && l.alsoOnDay) listOf(due.atTime(l.hour, 0)) else emptyList()
        return out.filter { it.isAfter(now) }
    }

    /** Open ones by date (no date last), then the finished ones. */
    fun ordered(all: List<Letter>): List<Letter> = all.sortedWith(compareBy<Letter>({ it.done }, { it.due == null }, { it.due }, { -it.added }))

    /** What's still due, month by month: how many, and what they add up to. */
    fun months(all: List<Letter>): List<Triple<YearMonth, Int, Double>> = all.filter { !it.done && it.due != null }.groupBy { YearMonth.from(it.due) }.toSortedMap()
        .map { (m, l) -> Triple(m, l.size, l.sumOf { money(it.amount) }) }
    /** What's still due each month, every currency on its own: "€1.234,56 + $40.00". */
    fun monthTotals(all: List<Letter>): List<Triple<YearMonth, Int, String>> = all.filter { !it.done && it.due != null }.groupBy { YearMonth.from(it.due) }.toSortedMap()
        .map { (m, l) -> Triple(m, l.size, BillMoney.total(l.mapNotNull { it.amount })) }
    fun money(a: String?): Double = a.orEmpty().filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 0.0
    fun overdue(l: Letter, today: LocalDate): Boolean = !l.done && l.due != null && l.due.isBefore(today)

    /** "City Water: due tomorrow". */
    fun words(l: Letter, on: LocalDate, t: (String) -> String = { it }): String {
        val days = l.due?.let { ChronoUnit.DAYS.between(on, it) } ?: return l.title
        val whenDue = if (days <= 0) t("due today") else if (days == 1L) t("due tomorrow") else t("due in %d days").replace("%d", "$days")
        return "${l.title}: $whenDue" + (l.amount?.let { " · $it" } ?: "")
    }

    /** "Account 55-2910", "Ref: AB12345" → the number itself. */
    fun reference(text: String): String? = Regex("\\b(?:account|acct|reference|ref|invoice|policy|member|customer|case|claim)\\s*(?:no\\.?|number|num|#|id)?\\s*[:#]?\\s*([A-Z0-9][A-Z0-9\\-/]{3,24})", RegexOption.IGNORE_CASE)
        .findAll(text).map { it.groupValues[1] }.firstOrNull { v -> v.any(Char::isDigit) }
    fun emails(text: String): List<String> = Regex("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", RegexOption.IGNORE_CASE).findAll(text).map { it.value.lowercase() }.distinct().take(3).toList()
    fun phones(text: String): List<String> = Regex("(?<![\\w/-])\\+?\\(?\\d{2,4}\\)?[ .-]?\\d{3}[ .-]?\\d{3,4}(?:[ .-]?\\d{1,4})?(?![\\w/-])").findAll(text).map { it.value.trim() }
        .filter { v -> v.count(Char::isDigit) in 9..14 && v.any { it in " .-()+" } }.distinctBy { it.filter(Char::isDigit) }.take(3).toList()

    fun json(l: Letter): JSONObject = JSONObject().put("id", l.id).put("kind", l.kind).put("title", l.title).put("amount", l.amount ?: "").put("due", l.due?.toString() ?: "")
        .put("summary", l.summary).put("remind", l.remindDays ?: -1).put("hour", l.hour).put("onDay", l.alsoOnDay).put("done", l.done).put("added", l.added)
        .put("repeats", l.repeats?.name ?: "").put("day", l.day ?: 0).put("series", l.series ?: "").put("page", l.page ?: "")
    fun from(o: JSONObject): Letter = Letter(o.getString("id"), o.optString("kind"), o.optString("title"), o.optString("amount").ifEmpty { null },
        o.optString("due").ifEmpty { null }?.let { LocalDate.parse(it) }, o.optString("summary"), o.optInt("remind", -1).takeIf { it >= 0 }, o.optInt("hour", 9),
        o.optBoolean("onDay", true), o.optBoolean("done"), o.optLong("added"),
        o.optString("repeats").ifEmpty { null }?.let { r -> runCatching { BillRepeats.valueOf(r) }.getOrNull() }, o.optInt("day", 0).takeIf { it > 0 },
        o.optString("series").ifEmpty { null }, o.optString("page").ifEmpty { null })
}

/** The kept letters on this phone, and their reminders (ordinary alarms, so no special permission; they can be a few minutes late). */
object LetterStore {
    private fun file(ctx: Context) = File(ctx.filesDir, "letters.json")
    @Synchronized fun load(ctx: Context): List<Letter> = SavedList.read(file(ctx), Letters::from)
    private fun write(ctx: Context, all: List<Letter>) { SavedList.write(file(ctx), JSONArray().also { a -> all.forEach { a.put(Letters.json(it)) } }, Letters::from) }
    @Synchronized fun save(ctx: Context, l: Letter) { com.handytools.app.tools.Handed.over(); val all = load(ctx); write(ctx, if (all.any { it.id == l.id }) all.map { if (it.id == l.id) l else it } else all + l); arm(ctx, l) }
    /** To Recently deleted, where it can be put back for 30 days. */
    @Synchronized fun delete(ctx: Context, l: Letter) { AppBin.keep(ctx, "letter", l.title, file(ctx), "id", l.id, listOfNotNull(l.page?.let { LetterPages.file(ctx, it) }.takeIf { it?.exists() == true })); arm(ctx, l.copy(done = true)); write(ctx, load(ctx).filter { it.id != l.id }) }
    /** Done, or back. A bill that comes back puts its next one in the list; ticked by mistake, that next one (untouched) goes again. */
    @Synchronized fun toggleDone(ctx: Context, l: Letter) {
        val all = load(ctx); val cur = all.firstOrNull { it.id == l.id } ?: return
        if (!cur.done) {
            save(ctx, cur.copy(done = true, series = cur.series ?: if (cur.repeats != null) cur.id else null))
            BillRepeats.following(cur.copy(series = cur.series ?: cur.id), load(ctx))?.let { save(ctx, it) }
        } else {
            save(ctx, cur.copy(done = false))
            val series = cur.series ?: cur.id
            load(ctx).filter { it.id != cur.id && it.series == series && !it.done && cur.due != null && (it.due ?: LocalDate.MIN).isAfter(cur.due) && it.added >= cur.added }
                .forEach { n -> arm(ctx, n.copy(done = true)); write(ctx, load(ctx).filter { it.id != n.id }) }
        }
    }
    fun sync(ctx: Context) = load(ctx).forEach { arm(ctx, it) }

    private fun pending(ctx: Context, id: String, second: Boolean) = PendingIntent.getBroadcast(ctx, (id + second).hashCode(),
        Intent(ctx, LetterReceiver::class.java).setAction("letter.$id.$second").putExtra("id", id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun arm(ctx: Context, l: Letter) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pending(ctx, l.id, false)); am.cancel(pending(ctx, l.id, true))
        Letters.remindAt(l, LocalDateTime.now()).forEachIndexed { i, at -> runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pending(ctx, l.id, i == 1)) } }
    }

    /** The reminder exactly as it will look. [test] sends it now. */
    fun post(ctx: Context, l: Letter, test: Boolean = false): Boolean {
        if (!Permissions.canPostNotifications(ctx)) return false
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return false
        nm.createNotificationChannel(NotificationChannel("letters", I18n.t("Bills and letters"), NotificationManager.IMPORTANCE_DEFAULT))
        val on = if (test) Letters.remindAt(l, LocalDateTime.now()).firstOrNull()?.toLocalDate() ?: LocalDate.now() else LocalDate.now()
        val go = PendingIntent.getActivity(ctx, l.id.hashCode(), Intent(ctx, MainActivity::class.java).putExtra("route", "sorted")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, "letters").setSmallIcon(R.drawable.ic_notif).setContentTitle((if (test) I18n.t("Test") + " · " else "") + Letters.words(l, on, I18n::t))
            .setContentText(I18n.t("Tap to see the letter.")).setContentIntent(go).setAutoCancel(true).build()
        return runCatching { nm.notify(l.id.hashCode(), n) }.isSuccess
    }
}

class LetterReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val l = LetterStore.load(ctx).firstOrNull { it.id == intent.getStringExtra("id") } ?: return
        if (!l.done) LetterStore.post(ctx, l)
    }
}

/** The letter's own page, kept with it as a PDF on this phone (the iPhone's SortedLetters.keepPages). */
object LetterPages {
    fun folder(ctx: Context) = File(ctx.filesDir, "letters").apply { mkdirs() }
    fun file(ctx: Context, name: String) = File(folder(ctx), name)
    /** One page a picture, at most 2200 pixels wide. The file's name, or null when it couldn't be written. */
    fun keep(ctx: Context, pages: List<android.graphics.Bitmap>): String? = runCatching {
        if (pages.isEmpty()) return null
        val doc = android.graphics.pdf.PdfDocument()
        pages.forEachIndexed { i, b ->
            val s = minOf(1f, 2200f / b.width); val w = (b.width * s).toInt().coerceAtLeast(1); val h = (b.height * s).toInt().coerceAtLeast(1)
            val pg = doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(w, h, i + 1).create())
            pg.canvas.drawBitmap(b, null, android.graphics.Rect(0, 0, w, h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            doc.finishPage(pg)
        }
        val name = java.util.UUID.randomUUID().toString() + ".pdf"
        file(ctx, name).outputStream().use { doc.writeTo(it) }; doc.close(); name
    }.getOrNull()
    /** The first page as a picture, to look at. */
    fun picture(ctx: Context, name: String, width: Int = 1400): android.graphics.Bitmap? = runCatching {
        android.os.ParcelFileDescriptor.open(file(ctx, name), android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            android.graphics.pdf.PdfRenderer(fd).use { r -> r.openPage(0).use { p ->
                val h = (width.toFloat() * p.height / p.width).toInt().coerceAtLeast(1)
                android.graphics.Bitmap.createBitmap(width, h, android.graphics.Bitmap.Config.ARGB_8888).also { it.eraseColor(android.graphics.Color.WHITE); p.render(it, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
            } }
        }
    }.getOrNull()
}
