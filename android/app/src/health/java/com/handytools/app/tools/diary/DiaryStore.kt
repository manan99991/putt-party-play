package com.handytools.app.tools.diary

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.app.NotificationCompat
import com.handytools.app.I18n
import com.handytools.app.MainActivity
import com.handytools.app.Permissions
import com.handytools.app.R
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The diary on disk: one sealed file per day plus sealed recordings, in the app's own folder. The key lives in the
 * Android Keystore, so logging from a notification needs no PIN; reading back is gated by the diary's PIN in the app.
 * Only hashes of the PIN and the recovery answer are kept, never the words themselves. Nothing is uploaded.
 */
object DiaryStore {
    data class Note(val id: String, val at: Long, val mood: DayDiary.Mood, val audio: String? = null, val seconds: Double = 0.0, val transcript: String? = null)
    data class Day(val key: String, val mood: DayDiary.Mood, val notes: List<Note> = emptyList(), val updated: Long = System.currentTimeMillis(),
                   /** 1 very hard, 2 hard, 4 good, 5 great; null when only the one tap was made. */ val level: Int? = null,
                   /** What was in the day: "Friends", "Work"… */ val did: List<String>? = null)

    private const val ALIAS = "tenzy.diary.key"
    @Volatile private var dataKey: SecretKey? = null

    fun dir(ctx: Context) = File(ctx.filesDir, "daydiary").also { it.mkdirs() }
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("daydiary", 0)

    private fun hardwareKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        return g.generateKey()
    }

    /** Made once and kept wrapped by the Keystore key; a key file this phone can't open is set aside, never overwritten. */
    private fun key(ctx: Context): SecretKey {
        dataKey?.let { return it }
        val f = File(dir(ctx), ".key")
        val hw = hardwareKey()
        val raw = if (f.exists()) runCatching {
            val b = f.readBytes(); val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, hw, GCMParameterSpec(128, b.copyOfRange(0, 12))); c.doFinal(b, 12, b.size - 12)
        }.getOrElse { e ->
            // Only a key made on another phone is set aside. Anything else (the phone's key store busy or locked) can pass, and a new
            // key now would make every earlier day unreadable for good: nothing is saved instead, and the next try can work.
            if (com.handytools.app.tools.Keys.onlyForNow(e)) throw e
            null
        } else null
        val k = raw ?: ByteArray(32).also { SecureRandom().nextBytes(it) }.also { fresh ->
            if (f.exists()) f.renameTo(File(dir(ctx), ".key-" + System.currentTimeMillis()))
            val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, hw); f.writeBytes(c.iv + c.doFinal(fresh))
        }
        return SecretKeySpec(k, "AES").also { dataKey = it }
    }

    private fun seal(ctx: Context, b: ByteArray): ByteArray { val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key(ctx)); return c.iv + c.doFinal(b) }
    private fun openWith(k: SecretKey, b: ByteArray): ByteArray? = runCatching {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, b.copyOfRange(0, 12))); c.doFinal(b, 12, b.size - 12)
    }.getOrNull()

    /** 26 Dec: a day is tried with today's key, then with every earlier key file set aside (".key-…", never deleted). */
    private fun open(ctx: Context, b: ByteArray): ByteArray? = openWith(key(ctx), b) ?: oldKeys(ctx).firstNotNullOfOrNull { openWith(it, b) }

    private fun oldKeys(ctx: Context): List<SecretKey> {
        val hw = runCatching { hardwareKey() }.getOrNull() ?: return emptyList()
        return (dir(ctx).listFiles() ?: emptyArray()).filter { it.name.startsWith(".key-") }.mapNotNull { f ->
            runCatching { val b = f.readBytes(); val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, hw, GCMParameterSpec(128, b.copyOfRange(0, 12))); SecretKeySpec(c.doFinal(b, 12, b.size - 12), "AES") }.getOrNull()
        }
    }

    /** At launch: days sealed with an earlier key are sealed again with today's; the file as it was is kept in Before/. */
    fun recoverOldDays(ctx: Context): Int {
        val k = runCatching { key(ctx) }.getOrNull() ?: return 0
        var back = 0
        for (name in allKeys(ctx)) {
            val f = file(ctx, name); val raw = runCatching { f.readBytes() }.getOrNull() ?: continue
            if (openWith(k, raw) != null) continue
            val plain = oldKeys(ctx).firstNotNullOfOrNull { openWith(it, raw) } ?: continue
            val before = File(dir(ctx), "Before").apply { mkdirs() }
            val copy = File(before, "$name.day"); if (!copy.exists()) runCatching { copy.writeBytes(raw) }
            if (!copy.exists()) continue
            if (runCatching { val t = File(dir(ctx), "$name.day.tmp"); t.writeBytes(seal(ctx, plain)); t.renameTo(f) }.getOrDefault(false)) back++
        }
        return back
    }

    /** Days on the phone that no key opens: counted for the page, never deleted. */
    fun lockedDays(ctx: Context): List<String> = allKeys(ctx).filter { n -> runCatching { open(ctx, file(ctx, n).readBytes()) == null }.getOrDefault(false) }.sorted()

    private fun file(ctx: Context, key: String) = File(dir(ctx), "$key.day")

    private fun toJson(d: Day) = JSONObject().put("key", d.key).put("mood", d.mood.name).put("updated", d.updated).put("notes", JSONArray().apply {
        d.notes.forEach { n -> put(JSONObject().put("id", n.id).put("at", n.at).put("mood", n.mood.name).put("seconds", n.seconds)
            .apply { n.audio?.let { put("audio", it) }; n.transcript?.let { put("transcript", it) } }) }
    }).apply { d.level?.let { put("level", it) }; d.did?.let { put("did", JSONArray(it)) } }

    /** Field by field: anything missing or odd gets its default, so no day is ever dropped (26 Dec). */
    internal fun fromJson(o: JSONObject, fileKey: String = ""): Day {
        fun mood(x: String?) = runCatching { DayDiary.Mood.valueOf(x ?: "") }.getOrNull()
        val a = o.optJSONArray("notes") ?: JSONArray()
        val notes = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { n ->
            Note(n.optString("id").ifEmpty { java.util.UUID.randomUUID().toString() }, n.optLong("at"), mood(n.optString("mood")) ?: DayDiary.Mood.values().first(),
                n.optString("audio").ifEmpty { null }, n.optDouble("seconds", 0.0).let { if (it.isNaN()) 0.0 else it }, n.optString("transcript").ifEmpty { null })
        }
        return Day(o.optString("key").ifEmpty { fileKey }, mood(o.optString("mood")) ?: notes.lastOrNull()?.mood ?: DayDiary.Mood.values().first(), notes, o.optLong("updated"), if (o.has("level")) o.optInt("level") else null, o.optJSONArray("did")?.let { w -> (0 until w.length()).mapNotNull { w.optString(it).ifEmpty { null } } })
    }

    fun day(ctx: Context, key: String): Day? = file(ctx, key).takeIf { it.exists() }?.let { f -> open(ctx, f.readBytes())?.let { runCatching { fromJson(JSONObject(String(it)), key) }.getOrNull() } }

    fun allKeys(ctx: Context): Set<String> = (dir(ctx).list() ?: emptyArray()).filter { it.endsWith(".day") }.map { it.removeSuffix(".day") }.toSet()

    fun month(ctx: Context, year: Int, month: Int): Map<String, Day> {
        val prefix = String.format(java.util.Locale.US, "%04d-%02d-", year, month)
        return allKeys(ctx).filter { it.startsWith(prefix) }.mapNotNull { k -> day(ctx, k)?.let { k to it } }.toMap()
    }

    /** One tap: today's mood (the latest tap wins). */
    fun log(ctx: Context, mood: DayDiary.Mood, now: Long = System.currentTimeMillis(), note: Note? = null): Day? = runCatching {
        val k = DayDiary.key(DayDiary.diaryDay(now))
        // A day that's there but can't be opened is put aside, never written over.
        file(ctx, k).let { f -> if (f.exists() && day(ctx, k) == null) check(f.renameTo(File(dir(ctx), "$k.unread-$now"))) }
        // A changed answer drops the shade of the old one.
        val d = (day(ctx, k) ?: Day(k, mood)).let { it.copy(mood = mood, updated = now, notes = it.notes + listOfNotNull(note), level = if (it.mood != mood) null else it.level) }
        file(ctx, k).writeBytes(seal(ctx, toJson(d).toString().toByteArray()))
        d
    }.getOrNull()

    /** More about a day that's already in: how strong it was, what was done, a few words. Null when it can't be opened or written. */
    fun change(ctx: Context, key: String, how: (Day) -> Day): Day? = runCatching {
        val d = how(day(ctx, key) ?: return null).copy(updated = System.currentTimeMillis())
        file(ctx, key).writeBytes(seal(ctx, toJson(d).toString().toByteArray()))
        day(ctx, key)?.takeIf { it == d }
    }.getOrNull()

    /** Every day kept, oldest first. */
    fun allDays(ctx: Context): List<Day> = allKeys(ctx).sorted().mapNotNull { day(ctx, it) }

    /** A recording, sealed into the diary folder; the plain copy is deleted. Returns its stored name. */
    fun storeAudio(ctx: Context, src: File): String? = runCatching {
        val name = UUID.randomUUID().toString() + ".voice"
        File(dir(ctx), name).writeBytes(seal(ctx, src.readBytes())); src.delete(); name
    }.getOrNull()

    /** A playable copy of a stored recording, in the cache; the caller removes it after. */
    fun playable(ctx: Context, name: String): File? = runCatching {
        val plain = open(ctx, File(dir(ctx), name).readBytes()) ?: return null
        File(File(ctx.cacheDir, "diary-play").also { it.mkdirs() }, "$name.m4a").also { it.writeBytes(plain) }
    }.getOrNull()

    // ---- PIN and recovery: hashes only

    private fun hash(secret: String, salt: ByteArray): String {
        val spec = PBEKeySpec(DayDiary.normal(secret).toCharArray(), salt, 120_000, 256)
        return Base64.encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, Base64.NO_WRAP)
    }
    private fun salt(ctx: Context): ByteArray? = prefs(ctx).getString("salt", null)?.let { Base64.decode(it, Base64.NO_WRAP) }

    fun hasPin(ctx: Context) = prefs(ctx).contains("pin")
    fun question(ctx: Context): String? = prefs(ctx).getString("question", null)

    fun setPin(ctx: Context, pin: String, question: String, answer: String) {
        val s = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs(ctx).edit().putString("salt", Base64.encodeToString(s, Base64.NO_WRAP)).putString("pin", hash(pin, s))
            .putString("answer", hash(answer, s)).putString("question", question).apply()
    }
    fun changePin(ctx: Context, pin: String) { salt(ctx)?.let { prefs(ctx).edit().putString("pin", hash(pin, it)).apply() } }
    fun checkPin(ctx: Context, pin: String) = salt(ctx)?.let { hash(pin, it) == prefs(ctx).getString("pin", null) } ?: false
    fun checkAnswer(ctx: Context, a: String) = salt(ctx)?.let { hash(a, it) == prefs(ctx).getString("answer", null) } ?: false

    // ---- Evening reminder

    fun remindOn(ctx: Context) = prefs(ctx).getBoolean("remind", false)
    fun hour(ctx: Context) = prefs(ctx).getInt("hour", 21)
    fun minute(ctx: Context) = prefs(ctx).getInt("minute", 0)
    fun setReminder(ctx: Context, on: Boolean, hour: Int, minute: Int) {
        prefs(ctx).edit().putBoolean("remind", on).putInt("hour", hour).putInt("minute", minute).apply(); arm(ctx)
    }

    private fun alarmPi(ctx: Context, still: Boolean = false) = PendingIntent.getBroadcast(ctx, if (still) 7768 else 7760, Intent(ctx, DiaryReceiver::class.java).setAction(DiaryReceiver.ASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** An ordinary inexact alarm each evening (no exact-alarm permission); re-armed after each one and after a restart. */
    fun arm(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(alarmPi(ctx)); am.cancel(alarmPi(ctx, still = true))
        if (!remindOn(ctx)) return
        val at = DayDiary.nextAt(System.currentTimeMillis(), hour(ctx), minute(ctx))
        // Its twin may ring on a phone lying still (Doze holds a window alarm back); the first to come asks, the other is quiet.
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmPi(ctx, still = true)) }
        am.setWindow(AlarmManager.RTC_WAKEUP, at, 10 * 60_000L, alarmPi(ctx))
    }
    /** The evening question, once however many of its alarms ring. */
    fun askOnce(ctx: Context) {
        val now = System.currentTimeMillis(); val last = prefs(ctx).getLong("asked", 0L)
        if (!com.handytools.app.tools.notice.Booking.fresh(last, now)) return
        prefs(ctx).edit().putLong("asked", now).apply(); ask(ctx)
    }

    // ---- Monthly review reminder (on the 1st of each month)

    fun monthRemindOn(ctx: Context) = prefs(ctx).getBoolean("month.remind", false)
    fun monthHour(ctx: Context) = prefs(ctx).getInt("month.hour", 10)
    fun monthMinute(ctx: Context) = prefs(ctx).getInt("month.minute", 0)
    fun setMonthReminder(ctx: Context, on: Boolean, hour: Int, minute: Int) {
        prefs(ctx).edit().putBoolean("month.remind", on).putInt("month.hour", hour).putInt("month.minute", minute).apply(); armMonth(ctx)
    }

    private fun monthAlarmPi(ctx: Context) = PendingIntent.getBroadcast(ctx, 7770, Intent(ctx, DiaryReceiver::class.java).setAction(DiaryReceiver.MONTH),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** An ordinary inexact alarm on the 1st of each month (no exact-alarm permission); re-armed after each and after a restart. */
    fun armMonth(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(monthAlarmPi(ctx))
        if (monthRemindOn(ctx)) am.setWindow(AlarmManager.RTC_WAKEUP,
            MonthReview.nextFirstOfMonth(System.currentTimeMillis(), monthHour(ctx), monthMinute(ctx)), 30 * 60_000L, monthAlarmPi(ctx))
    }

    const val MONTH_NOTE_ID = 7771

    private fun openMonth(ctx: Context) = PendingIntent.getActivity(ctx, 7772,
        Intent(ctx, MainActivity::class.java).putExtra("route", "daydiary-month")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** "Your month, looked back on" — tapping opens the review page (never Home). */
    fun askMonthReview(ctx: Context, test: Boolean = false) {
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = channel(ctx) ?: return
        runCatching { nm.notify(MONTH_NOTE_ID, NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle((if (test) I18n.t("Test") + " · " else "") + I18n.t("Your month, looked back on"))
            .setContentText(I18n.t("A gentle look back at the month just gone — the few things that mattered, and how it felt. Only you can read it."))
            .setStyle(NotificationCompat.BigTextStyle().bigText(I18n.t("A gentle look back at the month just gone — the few things that mattered, and how it felt. Only you can read it.")))
            .setContentIntent(openMonth(ctx)).setAutoCancel(true).build()) }
    }

    const val CHANNEL = "daydiary"
    const val NOTE_ID = 7761

    private fun channel(ctx: Context): NotificationManager? = ctx.getSystemService(NotificationManager::class.java)?.also {
        it.createNotificationChannel(NotificationChannel(CHANNEL, I18n.t("Mood Diary"), NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun openApp(ctx: Context, record: Boolean) = PendingIntent.getActivity(ctx, if (record) 7763 else 7762,
        Intent(ctx, MainActivity::class.java).putExtra("route", "daydiary").putExtra("diary.record", record)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun action(ctx: Context, a: String, code: Int) = PendingIntent.getBroadcast(ctx, code, Intent(ctx, DiaryReceiver::class.java).setAction(a),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** "How was your day?" with Good and Bad right on the notification, and "Tell me about it" to record. */
    fun ask(ctx: Context, test: Boolean = false) {
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = channel(ctx) ?: return
        runCatching { nm.notify(NOTE_ID, NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle((if (test) I18n.t("Test") + " · " else "") + I18n.t("How was your day?"))
            .setContentText(I18n.t("Tap Good day or Bad day — no need to open the app. Only you can read it back."))
            .setContentIntent(openApp(ctx, false)).setAutoCancel(true)
            .addAction(0, I18n.t("🟢 Good day"), action(ctx, DiaryReceiver.GOOD, 7764))
            .addAction(0, I18n.t("🔴 Bad day"), action(ctx, DiaryReceiver.BAD, 7765))
            .addAction(0, I18n.t("🎙 Tell me about it"), openApp(ctx, true)).build()) }
    }

    /** Answered from the notification: a quiet "saved" note back, with a button to add a short message. */
    fun confirm(ctx: Context, mood: DayDiary.Mood) {
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = channel(ctx) ?: return
        runCatching { nm.notify(NOTE_ID, NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(I18n.t(if (mood == DayDiary.Mood.GOOD) "Saved — a good day 🟢" else "Saved — a hard day 🔴"))
            .setContentText(I18n.t(DayDiary.message(mood))).setContentIntent(openApp(ctx, false)).setAutoCancel(true)
            .addAction(0, I18n.t("🎙 Add a short message"), openApp(ctx, true)).build()) }
    }
}

/** The evening question, the Good / Bad buttons on it, and re-arming after a restart. */
class DiaryReceiver : BroadcastReceiver() {
    companion object { const val ASK = "com.tenzy.diary.ASK"; const val GOOD = "com.tenzy.diary.GOOD"; const val BAD = "com.tenzy.diary.BAD"; const val MONTH = "com.tenzy.diary.MONTH" }
    override fun onReceive(ctx: Context, intent: Intent) {
        runCatching {
            when (intent.action) {
                ASK -> { if (DiaryStore.remindOn(ctx)) DiaryStore.askOnce(ctx); DiaryStore.arm(ctx) }
                MONTH -> { if (DiaryStore.monthRemindOn(ctx)) DiaryStore.askMonthReview(ctx); DiaryStore.armMonth(ctx) }
                GOOD, BAD -> {
                    val mood = if (intent.action == GOOD) DayDiary.Mood.GOOD else DayDiary.Mood.BAD
                    if (DiaryStore.log(ctx, mood) != null) DiaryStore.confirm(ctx, mood)
                }
                Intent.ACTION_BOOT_COMPLETED -> { DiaryStore.arm(ctx); DiaryStore.armMonth(ctx) }
            }
        }
    }
}
