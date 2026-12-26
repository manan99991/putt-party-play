package com.handytools.app.tools.vault

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.app.NotificationCompat
import com.handytools.app.I18n
import com.handytools.app.MainActivity
import com.handytools.app.Permissions
import com.handytools.app.R
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The Vault on disk: each item is two files in the app's own private folder — its details and its contents — both
 * sealed with AES-256-GCM under a key that lives in the phone's Android Keystore and never leaves it. Nothing is in
 * the gallery, nothing is backed up by Tenzy, nothing is uploaded. Deleting moves an item's sealed files to
 * Recently deleted for 30 days, so a slip can be undone.
 */
object VaultStore {
    enum class Kind { NOTE, SECRET, PHOTO, VIDEO, DOCUMENT }

    data class Item(
        val id: String, val kind: Kind, val title: String, val text: String = "", val date: Long = System.currentTimeMillis(),
        val ext: String = "", val bytes: Long = 0, val expires: Long? = null, val travel: Boolean? = null,
    )

    private const val ALIAS = "tenzy.vault.key"
    const val MAX_BYTES = 150_000_000L

    /** The Keystore key: made once, never leaves the phone's secure hardware. It only wraps the data key. */
    private fun hardwareKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        return g.generateKey()
    }

    @Volatile private var dataKey: SecretKey? = null
    /** For the tests: as after Tenzy was closed, the key is read from its file again. */
    internal fun forget() { dataKey = null }

    /** The data key that seals each item (fast for big videos), itself kept only wrapped by the Keystore key. */
    private fun key(ctx: Context): SecretKey {
        dataKey?.let { return it }
        val f = File(dir(ctx), ".key")
        val hw = hardwareKey()
        val raw = if (f.exists()) runCatching {
            val b = f.readBytes(); val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, hw, GCMParameterSpec(128, b.copyOfRange(0, 12))); c.doFinal(b, 12, b.size - 12)
        }.getOrElse { e ->
            // Only a key made on another phone is set aside. Anything else (the key store busy or locked) can pass; a new key now would
            // make everything already in the Vault unreadable for good.
            if (com.handytools.app.tools.Keys.onlyForNow(e)) throw e
            null
        } else null
        val k = raw ?: ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }.also { fresh ->
            // Written once. A key file this phone can't open (copied from another phone) is kept aside, never overwritten.
            if (f.exists()) f.renameTo(File(dir(ctx), ".key-" + System.currentTimeMillis()))
            run { val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, hw); f.writeBytes(c.iv + c.doFinal(fresh)) }
        }
        return javax.crypto.spec.SecretKeySpec(k, "AES").also { dataKey = it }
    }

    /** The key can be had. If not, the Vault stays locked: opened without it, it would look empty and take nothing in. */
    fun ready(ctx: Context): Boolean = runCatching { key(ctx) }.isSuccess

    fun seal(ctx: Context, plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key(ctx))
        return c.iv + c.doFinal(plain)
    }

    fun open(ctx: Context, sealed: ByteArray): ByteArray? = runCatching {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(ctx), GCMParameterSpec(128, sealed.copyOfRange(0, 12)))
        c.doFinal(sealed, 12, sealed.size - 12)
    }.getOrNull()

    fun dir(ctx: Context) = File(ctx.filesDir, "vault").also { it.mkdirs() }
    private fun meta(ctx: Context, id: String) = File(dir(ctx), "$id.item")
    private fun blob(ctx: Context, id: String) = File(dir(ctx), "$id.blob")

    private fun toJson(i: Item) = JSONObject().put("id", i.id).put("kind", i.kind.name).put("title", i.title).put("text", i.text)
        .put("date", i.date).put("ext", i.ext).put("bytes", i.bytes).apply { i.expires?.let { put("expires", it) }; i.travel?.let { put("travel", it) } }

    private fun fromJson(o: JSONObject) = Item(o.getString("id"), Kind.valueOf(o.getString("kind")), o.optString("title"), o.optString("text"),
        o.optLong("date"), o.optString("ext"), o.optLong("bytes"), if (o.has("expires")) o.getLong("expires") else null, if (o.has("travel")) o.getBoolean("travel") else null)

    /** Every item, newest first. Only called once the person has unlocked. */
    fun all(ctx: Context): List<Item> = (dir(ctx).listFiles { f -> f.name.endsWith(".item") } ?: emptyArray()).mapNotNull { f ->
        open(ctx, f.readBytes())?.let { runCatching { fromJson(JSONObject(String(it))) }.getOrNull() }
    }.sortedByDescending { it.date }

    fun save(ctx: Context, item: Item) { meta(ctx, item.id).writeBytes(seal(ctx, toJson(item).toString().toByteArray())) }

    fun add(ctx: Context, kind: Kind, title: String, text: String = "", data: ByteArray? = null, ext: String = ""): Item {
        val id = UUID.randomUUID().toString()
        if (data != null) blob(ctx, id).writeBytes(seal(ctx, data))
        if (full) throw java.io.IOException("a test's full phone")
        return Item(id, kind, title, text, ext = ext, bytes = data?.size?.toLong() ?: text.length.toLong()).also { save(ctx, it) }
    }

    fun data(ctx: Context, item: Item): ByteArray? = blob(ctx, item.id).takeIf { it.exists() }?.let { open(ctx, it.readBytes()) }

    /** For the tests: the phone is full once the first half of an item is written. */
    @Volatile internal var full = false
    /** For the tests: done to an item's file right after it was written. */
    @Volatile internal var spoil: ((File) -> Unit)? = null
    /** [data] locked in, and opened again before it counts: the one in the gallery may go after this. Null when it didn't get in whole, and then nothing of it stays. */
    fun lock(ctx: Context, kind: Kind, title: String, data: ByteArray, ext: String): Item? {
        val before = dir(ctx).list().orEmpty().toSet()
        val item = runCatching { add(ctx, kind, title, data = data, ext = ext) }.getOrElse { android.util.Log.w("Vault", "not locked: $it"); null }
        if (item != null) { spoil?.invoke(blob(ctx, item.id)); if (holds(ctx, item, data)) return item; drop(ctx, item) }
        else dir(ctx).listFiles().orEmpty().filter { it.name !in before && (it.name.endsWith(".item") || it.name.endsWith(".blob")) }.forEach { it.delete() }        // never the key, which may be new too
        return null
    }
    /** Photos and videos locked in: which of them are safe in here, and how many aren't. [each] is told of a safe one, with what it holds. */
    class Taken(val safe: List<android.net.Uri>, val failed: Int)
    suspend fun take(ctx: Context, uris: List<android.net.Uri>, progress: (Int) -> Unit, each: (Item, ByteArray) -> Unit): Taken {
        var failed = 0; val safe = ArrayList<android.net.Uri>(); val io = kotlinx.coroutines.Dispatchers.IO
        uris.forEachIndexed { i, u ->
            val type = ctx.contentResolver.getType(u) ?: ""; val video = type.startsWith("video")
            val item = kotlinx.coroutines.withContext(io) {
                val size = runCatching { ctx.contentResolver.openAssetFileDescriptor(u, "r")?.use { it.length } }.getOrNull() ?: 0L
                val data = if (size > MAX_BYTES) null else runCatching { ctx.contentResolver.openInputStream(u)?.use { it.readBytes() } }.getOrNull()
                val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: if (video) "mp4" else "jpg"
                val now = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date())
                data?.let { d -> lock(ctx, if (video) Kind.VIDEO else Kind.PHOTO, I18n.t(if (video) "Video" else "Photo") + " · " + now, d, ext)?.let { it to d } }
            }
            if (item == null) failed++ else { each(item.first, item.second); safe += u }
            progress(i + 1)
        }
        return Taken(safe, failed)
    }

    /** Whether [item] opens again as exactly [plain]: only then may the one in the gallery go. */
    fun holds(ctx: Context, item: Item, plain: ByteArray): Boolean = runCatching { data(ctx, item)?.contentEquals(plain) == true }.getOrDefault(false)
    /** One that didn't get in whole. */
    fun drop(ctx: Context, item: Item) { meta(ctx, item.id).delete(); blob(ctx, item.id).delete() }

    /** A readable copy (for Export), named for what it really is; removed when the Vault locks. */
    fun tempFile(ctx: Context, item: Item): File? {
        val d = data(ctx, item) ?: return null
        val dir = File(ctx.cacheDir, "vault-open/" + java.util.UUID.randomUUID()).also { it.mkdirs() }
        return File(dir, safe(item.title) + "." + VaultOpenLogic.realExt(item.ext, d.copyOf(minOf(4096, d.size)))).also { it.writeBytes(d) }
    }

    /** What opening an item gave: a readable file and the viewer for it, or why not (a short code; the screen words it). */
    sealed class Opened {
        data class Ready(val file: File, val ext: String, val show: VaultOpenLogic.Show) : Opened()
        data class Failed(val code: String, val ext: String = "") : Opened()
    }

    /** 26 Dec: open an item for Tenzy's own viewer — decrypt, read the real kind from the bytes, write a temp copy. Off the main thread. */
    fun openFile(ctx: Context, item: Item): Opened {
        val b = blob(ctx, item.id)
        if (!b.exists()) return Opened.Failed("missing")
        val d = runCatching { open(ctx, b.readBytes()) }.getOrNull() ?: return Opened.Failed("damaged")
        val ext = VaultOpenLogic.realExt(item.ext, d.copyOf(minOf(4096, d.size)))
        val dir = File(ctx.cacheDir, "vault-open/" + java.util.UUID.randomUUID())
        return try {
            dir.mkdirs()
            val f = File(dir, "vault-" + item.id.take(6) + "." + ext).also { it.writeBytes(d) }
            Opened.Ready(f, ext, VaultOpenLogic.show(ext))
        } catch (e: java.io.IOException) {
            dir.deleteRecursively()
            Opened.Failed(if (ctx.cacheDir.usableSpace < d.size + 20_000_000L) "noroom" else "damaged", ext)
        }
    }

    fun clearTemp(ctx: Context) { File(ctx.cacheDir, "vault-open").deleteRecursively() }

    private fun safe(s: String) = s.replace(Regex("[^A-Za-z0-9 ._-]"), "-").take(40).ifBlank { "Vault item" }

    /** To Recently deleted, still sealed, for 30 days. */
    fun delete(ctx: Context, item: Item) {
        com.handytools.app.tools.bin.AppBin.keep(ctx, "vault", I18n.t("Vault item"), null, files = listOf(meta(ctx, item.id), blob(ctx, item.id)))
        VaultReminders.cancel(ctx, item.id)
    }

    fun totalBytes(ctx: Context) = (dir(ctx).listFiles { f -> !f.name.startsWith(".") } ?: emptyArray()).sumOf { it.length() }
}

/** "A document expires in 6 months": two quiet reminders per dated item. The alert never says what it is. */
object VaultReminders {
    private const val CHANNEL = "vault"

    private fun pi(ctx: Context, id: String, months: Int, expires: Long): PendingIntent =
        PendingIntent.getBroadcast(ctx, ("$id-$months").hashCode(), Intent(ctx, VaultReceiver::class.java).putExtra("months", months).putExtra("expires", expires),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun schedule(ctx: Context, id: String, expires: Long?) {
        cancel(ctx, id)
        val e = expires ?: return
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        VaultLogic.reminders(e, System.currentTimeMillis()).forEach { (m, at) -> am.setWindow(AlarmManager.RTC_WAKEUP, at, 60 * 60_000L, pi(ctx, id, m, e)) }
    }

    fun cancel(ctx: Context, id: String) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        listOf(6, 1).forEach { am.cancel(pi(ctx, id, it, 0L)) }
    }

    fun post(ctx: Context, months: Int, expires: Long) {
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, I18n.t("Vault"), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(ctx, 7801, Intent(ctx, MainActivity::class.java).putExtra("route", "vault")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val title = I18n.t(if (months == 6) "A document expires in 6 months" else "A document expires next month")
        val body = I18n.f("Something in your Vault runs out on %@. Open Vault to see what — and renew it in time.", DateFormat.getDateInstance(DateFormat.LONG).format(Date(expires)))
        runCatching { nm.notify(("vault$expires$months").hashCode(), NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body)).setContentIntent(open).setAutoCancel(true).build()) }
    }
}

class VaultReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        runCatching { VaultReminders.post(ctx, intent.getIntExtra("months", 1), intent.getLongExtra("expires", 0L)) }
    }
}
