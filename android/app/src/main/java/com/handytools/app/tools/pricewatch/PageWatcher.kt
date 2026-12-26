package com.handytools.app.tools.pricewatch

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.handytools.app.I18n
import com.handytools.app.MainActivity
import com.handytools.app.Permissions
import com.handytools.app.R
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/** One watched page. */
data class PageWatch(
    val id: String, val name: String, val url: String, val watch: Watch, val memory: Memory = Memory(),
    val lastChecked: Long? = null, val lastValue: Double? = null, val problem: String? = null, val etag: String? = null,
)

/**
 * Price Watch on the phone: at most 10 pages, checked a few times a day by Android's own job scheduler only when there's
 * a connection and the battery isn't low — one small download per page, skipped when the page says it hasn't changed,
 * and nothing at all when there are no watches. Only the page itself is fetched; nothing about the person is sent.
 */
object PageWatcher {
    const val LIMIT = 10
    private const val MAX_BYTES = 3_000_000
    private const val MIN_GAP = 2 * 3600_000L
    private const val JOB = 7740
    private const val CHANNEL = "pricewatch"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("pricewatch", 0)

    fun load(ctx: Context): List<PageWatch> = com.handytools.app.tools.SavedList.parse(prefs(ctx).getString("pages", null), this::one)
    private fun one(o: JSONObject): PageWatch {
            val w = o.getJSONObject("watch"); val m = o.optJSONObject("memory") ?: JSONObject()
            return PageWatch(o.getString("id"), o.getString("name"), o.getString("url"),
                Watch(runCatching { Condition.valueOf(w.getString("condition")) }.getOrDefault(Condition.BELOW), w.optDouble("value", 0.0), w.optString("near")),
                Memory(if (m.has("last")) m.getDouble("last") else null, m.optBoolean("armed", true), if (m.has("fired")) m.getLong("fired") else null),
                if (o.has("checked")) o.getLong("checked") else null, if (o.has("value")) o.getDouble("value") else null,
                o.optString("problem").ifEmpty { null }, o.optString("etag").ifEmpty { null })
    }

    fun save(ctx: Context, pages: List<PageWatch>) {
        val a = JSONArray()
        pages.take(LIMIT).forEach { p ->
            a.put(JSONObject().put("id", p.id).put("name", p.name).put("url", p.url)
                .put("watch", JSONObject().put("condition", p.watch.condition.name).put("value", p.watch.value).put("near", p.watch.near))
                .put("memory", JSONObject().apply { p.memory.last?.let { put("last", it) }; put("armed", p.memory.armed); p.memory.fired?.let { put("fired", it) } })
                .apply { p.lastChecked?.let { put("checked", it) }; p.lastValue?.let { put("value", it) }; p.problem?.let { put("problem", it) }; p.etag?.let { put("etag", it) } })
        }
        com.handytools.app.data.SafeStore.putPrefs(prefs(ctx), "pages", com.handytools.app.tools.SavedList.keeping(prefs(ctx).getString("pages", null), a, this::one).toString())
        schedule(ctx, pages.isNotEmpty())
    }

    fun newId() = UUID.randomUUID().toString()

    sealed class Fetch { data class Text(val text: String, val etag: String?) : Fetch(); object Unchanged : Fetch(); data class Failed(val why: String) : Fetch() }

    /** One download of the page, off the main thread (the caller's job). */
    fun fetch(url: String, etag: String?): Fetch = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 20_000; c.instanceFollowRedirects = true
        c.setRequestProperty("Accept", "text/html")
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) Tenzy PriceWatch")
        if (etag != null) c.setRequestProperty("If-None-Match", etag)
        val code = c.responseCode
        when {
            code == 304 -> Fetch.Unchanged
            code !in 200..299 -> Fetch.Failed(com.handytools.app.I18n.f("The page didn't open (error %@).", code))
            else -> {
                val bytes = c.inputStream.use { s -> val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(16_384); var n = 0
                    while (true) { val r = s.read(buf); if (r < 0) break; n += r; if (n > MAX_BYTES) break; out.write(buf, 0, r) }; if (n > MAX_BYTES) null else out.toByteArray() }
                if (bytes == null) Fetch.Failed("That page is too big to check.")
                else Fetch.Text(PageReader.visibleText(String(bytes, Charsets.UTF_8)), c.getHeaderField("ETag"))
            }
        }.also { c.disconnect() }
    } catch (_: Throwable) { Fetch.Failed("Couldn't reach the page — no connection, or the site blocked the check.") }

    /** Look at one page now. Returns the updated watch and, when it should speak up, the line to send. */
    fun check(p: PageWatch, now: Long = System.currentTimeMillis()): Pair<PageWatch, String?> {
        val base = p.copy(lastChecked = now)
        return when (val f = fetch(p.url, p.etag)) {
            Fetch.Unchanged -> base to null
            is Fetch.Failed -> base.copy(problem = f.why) to null
            is Fetch.Text -> {
                val v = PageReader.bestValue(f.text, p.watch)
                    ?: return base.copy(etag = f.etag, problem = "No number found on the page. Some shops only show prices after the page runs scripts — try the product's mobile page, or add the words next to the price.") to null
                val before = p.memory.last
                val (fire, m) = NumberReader.evaluate(p.watch, v, p.memory, now)
                base.copy(etag = f.etag, problem = null, lastValue = v, memory = m) to (if (fire) NumberReader.message(p.watch, v, before, p.name) else null)
            }
        }
    }

    /** Check every page that's due (or all of them), post what crossed, save. Never call on the main thread. */
    fun checkAll(ctx: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        val updated = load(ctx).map { p ->
            if (!force && p.lastChecked != null && now - p.lastChecked < MIN_GAP) p
            else check(p, now).also { (q, line) -> if (line != null) post(ctx, q, line) }.first
        }
        // Keep edits made while checking: only the fields a check changes are written back.
        val fresh = load(ctx).map { f -> updated.firstOrNull { it.id == f.id }?.let { u -> f.copy(lastChecked = u.lastChecked, lastValue = u.lastValue, memory = u.memory, problem = u.problem, etag = u.etag) } ?: f }
        save(ctx, fresh)
    }

    fun post(ctx: Context, p: PageWatch, line: String, test: Boolean = false) {
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, I18n.t("Price Watch"), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(ctx, 7741, Intent(ctx, MainActivity::class.java).putExtra("route", "pricewatch")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching { com.handytools.app.tools.notice.Notices.send(ctx, com.handytools.app.tools.notice.Notices.Kind.WATCH, CHANNEL, ("pw" + p.id + (if (test) "t" else "")).hashCode(), NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle((if (test) I18n.t("Test") + " · " else "") + I18n.t("Price Watch")).setContentText(line + " " + I18n.t("Tap to see it."))
            .setStyle(NotificationCompat.BigTextStyle().bigText(line + " " + I18n.t("Tap to see it."))).setContentIntent(open).setAutoCancel(true).build()) }
    }

    /** A few times a day, only with a connection and a battery that isn't low; nothing scheduled when nothing is watched. */
    fun schedule(ctx: Context, on: Boolean) {
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        if (!on) { js.cancel(JOB); return }
        if (js.getPendingJob(JOB) != null) return
        runCatching {
            js.schedule(JobInfo.Builder(JOB, ComponentName(ctx, PriceWatchJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setRequiresBatteryNotLow(true).setPersisted(true)
                .setPeriodic(6 * 3600_000L, 2 * 3600_000L).build())
        }
    }
}

/** Android's job scheduler wakes this a few times a day; it checks the pages that are due and goes back to sleep. */
class PriceWatchJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        Thread { runCatching { PageWatcher.checkAll(app) }; jobFinished(params, false) }.start()
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean = true
}
