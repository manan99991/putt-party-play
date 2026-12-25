package com.handytools.app.tools.autoruns

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import com.handytools.app.I18n
import com.handytools.app.MainActivity
import com.handytools.app.Permissions
import com.handytools.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Smart autoruns on Android: which are on and when, when each last ran, and the phone's part — an ordinary (inexact)
 * alarm at each chosen time, a quick look for something to do, and a notification only when there is something
 * ("3 videos could be 410 MB smaller"). Tapping it opens the autorun, which does the work with a live progress bar and
 * shows everything before anything is saved, sent or deleted. The person's "Test run" does the same on demand.
 */
object Autoruns {
    private const val PREFS = "autoruns"
    private const val CHANNEL = "autoruns"

    /** The autoruns Android does so far, in the page's order; the others stay iPhone-only until they're built here. */
    val available: List<SmartRuns.Kind> = listOf(SmartRuns.Kind.RECEIPTS, SmartRuns.Kind.OVERDUE_INVOICES, SmartRuns.Kind.BUSINESS_CARDS, SmartRuns.Kind.PAPER_PDFS, SmartRuns.Kind.DAY_COLLAGE, SmartRuns.Kind.WEEK_FILM, SmartRuns.Kind.READY_TO_POST,
        SmartRuns.Kind.HEAVY_VIDEOS, SmartRuns.Kind.TIDY_PHOTOS, SmartRuns.Kind.CONTACTS_BACKUP, SmartRuns.Kind.VOICE_NOTES)

    /** The autoruns this phone can do: voice memos only where it can listen on its own (nothing is ever sent). */
    fun here(ctx: Context): List<SmartRuns.Kind> = available.filter { it != SmartRuns.Kind.VOICE_NOTES || VoiceNotes.canListen(ctx) }

    /** What an autorun does, in Android's words where Android does it differently (pages are straightened, not
     *  flattened), otherwise the iPhone's. */
    fun line(k: SmartRuns.Kind): String = when (k) {
        SmartRuns.Kind.PAPER_PDFS -> "Turns new photos of letters, bills and forms into clean PDFs you can search — each page cropped and straightened, pages taken together in one file, named from what it says."
        else -> k.line
    }

    /** Set when a notification is tapped; the page opens that autorun and clears it. */
    var pending by mutableStateOf<String?>(null)
    /** The tapped notification said its result was there: open that, don't start again. */
    var pendingReady = false

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun plan(ctx: Context, k: SmartRuns.Kind): SmartRuns.Plan {
        val saved = prefs(ctx).getString("plan." + k.id, null) ?: return SmartRuns.Plan.start(k)
        return runCatching {
            val o = JSONObject(saved)
            SmartRuns.Plan(o.optBoolean("on"), o.optBoolean("twice"), o.optInt("hour", 20), o.optInt("minute", 0),
                if (o.has("weekday")) o.getInt("weekday") else null)
        }.getOrDefault(SmartRuns.Plan.start(k))
    }

    fun setPlan(ctx: Context, k: SmartRuns.Kind, p: SmartRuns.Plan) {
        val o = JSONObject().put("on", p.on).put("twice", p.twice).put("hour", p.hour).put("minute", p.minute)
        p.weekday?.let { o.put("weekday", it) }
        prefs(ctx).edit().putString("plan." + k.id, o.toString()).apply()
        sync(ctx)
    }

    fun lastRun(ctx: Context, k: SmartRuns.Kind): Long? = prefs(ctx).getLong("last." + k.id, 0L).takeIf { it > 0 }
    fun markRun(ctx: Context, k: SmartRuns.Kind, at: Long) { prefs(ctx).edit().putLong("last." + k.id, at).apply() }

    /** The autoruns that are on. */
    fun on(ctx: Context): Set<SmartRuns.Kind> = here(ctx).filter { plan(ctx, it).on }.toSet()

    // ---- habit offers (For you) ----

    fun offersOff(ctx: Context): Boolean = prefs(ctx).getBoolean("offers.off", false)
    fun setOffersOff(ctx: Context, off: Boolean) { prefs(ctx).edit().putBoolean("offers.off", off).apply() }
    fun hidden(ctx: Context): Set<SmartRuns.Kind> = prefs(ctx).getStringSet("offers.hidden", emptySet()).orEmpty().mapNotNull { SmartRuns.Kind.of(it) }.toSet()
    fun hide(ctx: Context, k: SmartRuns.Kind) { prefs(ctx).edit().putStringSet("offers.hidden", hidden(ctx).map { it.id }.toSet() + k.id).apply() }

    /** The one autorun worth offering on Home from the person's own habit, with on how many days lately they did it by hand. */
    fun offer(ctx: Context, now: Long = System.currentTimeMillis()): Pair<SmartRuns.Kind, Int>? {
        if (offersOff(ctx)) return null
        val days = ToolDays.all(ctx, now)
        val today = ToolDays.day(now)
        val recent = days.mapValues { (_, d) -> d.filter { it > today - 14 }.toSet() }
        val k = SmartRuns.suggested(recent, emptyMap(), on(ctx), hidden(ctx)).firstOrNull { it in here(ctx) } ?: return null
        return k to k.habitTools.flatMap { recent[it].orEmpty() }.toSet().size
    }

    // ---- the phone's part ----

    /** Arms one alarm per autorun that's on, at its next chosen time. */
    fun sync(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val now = ZonedDateTime.now()
        for (k in here(ctx)) {
            val pi = alarm(ctx, k)
            am.cancel(pi)
            val next = SmartRuns.nextDue(plan(ctx, k), now) ?: continue
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), pi) }
        }
    }

    private fun alarm(ctx: Context, k: SmartRuns.Kind): PendingIntent = PendingIntent.getBroadcast(
        ctx, ("autorun." + k.id).hashCode(), Intent(ctx, AutorunReceiver::class.java).putExtra("autorun", k.id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** At an autorun's time: look quickly for something to do and say so only when there is something. */
    suspend fun due(ctx: Context, k: SmartRuns.Kind) {
        val now = System.currentTimeMillis()
        val last = lastRun(ctx, k)
        val zone = ZoneId.systemDefault()
        if (!SmartRuns.isDue(plan(ctx, k), last?.let { ZonedDateTime.ofInstant(Instant.ofEpochMilli(it), zone) }, ZonedDateTime.now(zone))) return
        val window = SmartRuns.window(last, now)
        val news = when (k) {
            SmartRuns.Kind.HEAVY_VIDEOS -> HeavyVideos.find(ctx, window).let { found ->
                if (found.isEmpty()) null else HeavyVideos.notice(found)
            }
            SmartRuns.Kind.READY_TO_POST -> ReadyToPost.find(ctx, window).size.let { n ->
                if (n == 0) null else if (n == 1) I18n.t("1 new clip can be made ready to post.") else I18n.fmt("%d new clips can be made ready to post.", n)
            }
            SmartRuns.Kind.DAY_COLLAGE -> PhotoDays.find(ctx, window).count { !it.screenshot }.let { n ->
                if (n < 4) null else I18n.fmt("%d new photos — tap to see the best of them as one collage.", n)
            }
            SmartRuns.Kind.WEEK_FILM -> PhotoDays.find(ctx, weekWindow(now)).count { !it.screenshot }.let { n ->
                if (n < 8) null else I18n.fmt("%d photos this week — tap to make them into one short film.", n)
            }
            // Receipts wait until they're added or skipped, however old they are, and that's said once a day at most. What can be read in
            // a few seconds is read now; the rest when it's opened.
            SmartRuns.Kind.RECEIPTS -> {
                val before = ReceiptsWaiting.load(ctx).waiting.size
                val unread = PaperFinds.gatherReceipts(ctx, now, PaperFinds.Limits(all = 8_000))
                receiptsNews(ctx, maxOf(before, ReceiptsWaiting.load(ctx).waiting.size), unread, ReceiptsWaiting.day(now))
            }
            // Cards need each photo read, so the quick look only counts the new photos; the reading happens when it's opened.
            SmartRuns.Kind.BUSINESS_CARDS, SmartRuns.Kind.PAPER_PDFS -> PhotoDays.find(ctx, window).count { k != SmartRuns.Kind.PAPER_PDFS || !it.screenshot }.let { n ->
                if (n == 0) null else I18n.fmt(if (k == SmartRuns.Kind.PAPER_PDFS) "%d new photos — tap to turn any pages of paper into PDFs." else "%d new photos — tap to find the business cards in them.", n)
            }
            SmartRuns.Kind.VOICE_NOTES -> VoiceNotes.memos(ctx, window).size.let { n ->
                if (n == 0 || !VoiceNotes.canListen(ctx)) null else if (n == 1) I18n.t("1 new voice memo — tap to have it written up.")
                else I18n.fmt("%d new voice memos — tap to have them written up.", n)
            }
            // A quick count of old screenshots; the full look (copies, look-alikes) happens when it's opened.
            SmartRuns.Kind.TIDY_PHOTOS -> TidyPhotos.oldScreenshotCount(ctx, now).let { n ->
                if (n < 20) null else I18n.fmt("%d screenshots are over a week old — tap to tidy them up.", n)
            }
            // The week's copy is made right here; a word only when someone has disappeared since the last one.
            SmartRuns.Kind.CONTACTS_BACKUP -> ContactsBackup.make(ctx, now)?.takeIf { it.gone.isNotEmpty() }?.let { r -> markRun(ctx, k, now); ready(ctx, k, AutorunMade.Made.Backup(r)); return }
            // Only when something is overdue (as on the iPhone).
            SmartRuns.Kind.OVERDUE_INVOICES -> OverdueInvoices.overdue(com.handytools.app.tools.invoice.InvoiceStore.load(ctx), now).size.let { n ->
                if (n == 0) null else OverdueInvoices.notice(n)
            }
            else -> null
        }
        // The window is kept for the run the notification opens; nothing found still counts as a run.
        prefs(ctx).edit().putLong("ready.from." + k.id, window.first).putLong("ready.to." + k.id, window.last).apply()
        markRun(ctx, k, now)
        if (news == null) return
        // What can be made is made now, and told of once it's there; a tap then opens it. Only what needs nothing made says so at once.
        if (k in AutorunWork.makes) AutorunWork.start(ctx, k, news) else notify(ctx, k, news)
    }

    /** The result of [k] is there: its notification, which opens that result. */
    fun ready(ctx: Context, k: SmartRuns.Kind, made: AutorunMade.Made) {
        AutorunMade.save(ctx, k, made)
        // Auto: the job is finished here and the summary says where it went; if it couldn't be saved, it waits in Tenzy to look at.
        val where = if (AutorunMade.auto(ctx, k) && k in AutorunMade.autoCan) AutorunMade.finish(ctx, made) else null
        // What it was made from is never used again (a receipt row, a collage photo, a video).
        AutorunMade.dealt(ctx, k, AutorunMade.sources(made))
        AutorunMade.note(ctx, k, AutorunMade.short(made, where != null), where)
        digest(ctx)
    }

    /** One summary for every runner's results today: "Today's sweep is done: 11 expenses added · 12 photos in your collage". A tap opens
     *  the one result, or the list of today's results when there are several. */
    fun digest(ctx: Context) {
        val built = AutorunMade.today(ctx)
        val own = CustomRuns.today(ctx)
        // The person's own tools join the same one summary: (kind or null, line, where).
        val all = built.map { Triple<SmartRuns.Kind?, String, String?>(it.first, it.second, it.third) } + own.map { Triple<SmartRuns.Kind?, String, String?>(null, it.third, null) }
        if (all.isEmpty()) { ctx.getSystemService(NotificationManager::class.java)?.cancel(DIGEST); return }
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, I18n.t("Smart autoruns"), NotificationManager.IMPORTANCE_DEFAULT))
        val text = I18n.t("Today's sweep is done:") + " " + all.joinToString(" · ") { it.second }
        val wheres = all.mapNotNull { (k, s, w) -> w?.let { "$s: $it" } }
        val body = (listOf(text) + wheres).joinToString("\n")
        val one = all.singleOrNull()?.first
        val ownOne = if (all.size == 1 && one == null) own.firstOrNull()?.first else null
        val intent = Intent(ctx, MainActivity::class.java).putExtra("route", "autoruns").apply { if (one != null) putExtra("autorun", one.id).putExtra("ready", true) else if (ownOne != null) putExtra("customrun", ownOne) else putExtra("results", true) }
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(ctx, DIGEST, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif).setContentTitle(I18n.t("Smart autoruns")).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setOnlyAlertOnce(true).setContentIntent(open).setAutoCancel(true).build()
        runCatching { nm.notify(DIGEST, n) }
    }
    const val DIGEST = 7950


    /** What the receipts reminder says, or null for nothing: none waiting and none unread, or already said today. Remembers that it was said. */
    fun receiptsNews(ctx: Context, waiting: Int, unread: Int, today: String): String? {
        if (waiting == 0 && unread == 0) return null
        if (prefs(ctx).getString("receipts.said", null) == today) return null
        prefs(ctx).edit().putString("receipts.said", today).apply()
        return if (waiting > 0) ReceiptsWaiting.notice(waiting) else I18n.t("Tap and Tenzy looks for receipts that aren't in your expense sheet yet.")
    }

    /** The week's film looks at the last seven days. */
    fun weekWindow(now: Long): LongRange = (now - 7L * 24 * 3600_000)..now

    /** The window the next opened run looks at: the one its notification found, else since the last run — and always at least the
     *  last 24 hours, so opening it a second time still finds today's things instead of saying there are none. */
    fun windowFor(ctx: Context, k: SmartRuns.Kind, now: Long = System.currentTimeMillis()): LongRange {
        val p = prefs(ctx)
        val from = p.getLong("ready.from." + k.id, 0L); val to = p.getLong("ready.to." + k.id, 0L)
        return if (from in 1 until to) from..to else SmartRuns.openedWindow(lastRun(ctx, k), now)
    }

    /** Nothing left to say: its alert goes. */
    fun quiet(ctx: Context, k: SmartRuns.Kind) {
        AutorunMade.seen(ctx, k); digest(ctx); ctx.getSystemService(NotificationManager::class.java)?.cancel(("autorun." + k.id).hashCode()); com.handytools.app.tools.notice.Notices.summarise(ctx, com.handytools.app.tools.notice.Notices.Kind.AUTORUNS, CHANNEL) }

    fun clearReady(ctx: Context, k: SmartRuns.Kind) { prefs(ctx).edit().remove("ready.from." + k.id).remove("ready.to." + k.id).apply() }

    internal fun notify(ctx: Context, k: SmartRuns.Kind, text: String, ready: Boolean = false) {
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, I18n.t("Smart autoruns"), NotificationManager.IMPORTANCE_DEFAULT))
        val intent = Intent(ctx, MainActivity::class.java).putExtra("route", "autoruns").putExtra("autorun", k.id).putExtra("ready", ready)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(ctx, ("autorun." + k.id).hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(I18n.t(k.title)).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true)
        com.handytools.app.tools.notice.Notices.post(ctx, com.handytools.app.tools.notice.Notices.Kind.AUTORUNS, ("autorun." + k.id).hashCode(), n, CHANNEL)
    }
}

/** Fires at an autorun's time (look, maybe say so, arm the next) and after a restart (arm them all again). */
class AutorunReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val k = intent.getStringExtra("autorun")?.let { SmartRuns.Kind.of(it) }
        val done = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                if (k != null) runCatching { Autoruns.due(ctx.applicationContext, k) }
                Autoruns.sync(ctx.applicationContext)
                com.handytools.app.tools.shrink.ShrinkReminder.arm(ctx.applicationContext)   // back after a restart
            } finally { done.finish() }
        }
    }
}
