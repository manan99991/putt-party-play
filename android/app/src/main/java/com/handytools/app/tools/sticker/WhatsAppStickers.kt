package com.handytools.app.tools.sticker

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

/**
 * Stickers straight into WhatsApp's sticker drawer (the landing place a sticker is made for; on the iPhone it's the
 * system sticker drawer). WhatsApp reads a pack from this app through [StickerPackProvider] after the person taps
 * "Add" in WhatsApp's own confirmation. Packs are kept in the app's own files, on the phone only; nothing is uploaded.
 */
object WhatsAppPacks {
    const val PUBLISHER = "Tenzy"
    fun authority(ctx: Context) = ctx.packageName + ".stickercontentprovider"
    fun dir(ctx: Context) = File(ctx.filesDir, "wa_stickers").apply { mkdirs() }

    /** WhatsApp or WhatsApp Business, whichever is on the phone. */
    fun app(ctx: Context): String? = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { p ->
        runCatching { ctx.packageManager.getPackageInfo(p, 0) }.isSuccess
    }

    /** A 512 × 512 sticker with a 16 px see-through margin, as WhatsApp asks. */
    fun square(sticker: Bitmap, side: Int = 512, margin: Int = 16): Bitmap {
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val room = (side - margin * 2).toFloat()
        val k = room / max(sticker.width, sticker.height)
        val w = sticker.width * k; val h = sticker.height * k
        Canvas(out).drawBitmap(sticker, null, RectF((side - w) / 2, (side - h) / 2, (side + w) / 2, (side + h) / 2), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    /** WebP under WhatsApp's 100 KB, stepping the quality down until it fits. */
    @Suppress("DEPRECATION")
    fun webp(b: Bitmap, limit: Int = StickerLogic.STATIC_LIMIT): ByteArray {
        val fmt = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        var q = 90
        var bytes: ByteArray
        do {
            bytes = ByteArrayOutputStream().also { b.compress(fmt, q, it) }.toByteArray()
            q -= 10
        } while (bytes.size > limit && q >= 20)
        return bytes
    }

    /**
     * Writes a new pack (3 to 30 stickers, each with one to three emoji) and returns its id. The tray icon is the first
     * sticker at 96 × 96.
     */
    fun write(ctx: Context, name: String, stickers: List<Bitmap>, emojis: List<List<String>>): String? {
        if (stickers.size < StickerLogic.PACK_MIN) return null
        val id = StickerLogic.packId(System.currentTimeMillis())
        val d = File(dir(ctx), id).apply { mkdirs() }
        return try {
            val files = JSONArray()
            stickers.take(StickerLogic.PACK_MAX).forEachIndexed { i, s ->
                val f = "s${i + 1}.webp"
                File(d, f).writeBytes(webp(square(s)))
                files.put(JSONObject().put("file", f).put("emoji", JSONArray(emojis.getOrNull(i)?.take(3) ?: listOf("😀"))))
            }
            val tray = Bitmap.createScaledBitmap(square(stickers[0], 512, 8), 96, 96, true)
            File(d, "tray.png").outputStream().use { tray.compress(Bitmap.CompressFormat.PNG, 100, it) }
            File(d, "pack.json").writeText(JSONObject().put("name", name.take(128)).put("version", "1").put("stickers", files).toString())
            id
        } catch (_: Throwable) { d.deleteRecursively(); null }
    }

    /**
     * An animated sticker WhatsApp takes: 512 × 512 frames as one animated WebP under 500 KB, quality stepped down
     * (then every other frame dropped, each shown twice as long) until it fits. Null if it can't be made.
     */
    @Suppress("DEPRECATION")
    fun animatedWebp(frames: List<Bitmap>, delayMs: Int = StickerLogic.DELAY_CS * 10, limit: Int = StickerLogic.ANIMATED_LIMIT): ByteArray? {
        if (frames.isEmpty()) return null
        val fmt = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        var use = frames.map { if (it.width == 512 && it.height == 512) it else square(it) }
        var delay = delayMs
        while (true) {
            var q = 80
            while (q >= 20) {
                val stills = use.map { f -> ByteArrayOutputStream().also { f.compress(fmt, q, it) }.toByteArray() }
                val made = AnimatedWebp.build(stills, 512, 512, delay) ?: return null
                if (made.size <= limit) return made
                q -= 15
            }
            if (use.size <= 4) return null
            use = use.filterIndexed { i, _ -> i % 2 == 0 }; delay *= 2
        }
    }

    /** A pack of animated stickers (WhatsApp keeps animated and still stickers in separate packs). */
    fun writeAnimated(ctx: Context, name: String, stickers: List<List<Bitmap>>, emojis: List<List<String>>): String? {
        if (stickers.size < StickerLogic.PACK_MIN) return null
        val id = StickerLogic.packId(System.currentTimeMillis())
        val d = File(dir(ctx), id).apply { mkdirs() }
        return try {
            val files = JSONArray()
            stickers.take(StickerLogic.PACK_MAX).forEachIndexed { i, frames ->
                val f = "a${i + 1}.webp"
                File(d, f).writeBytes(animatedWebp(frames) ?: throw IllegalStateException("too big"))
                files.put(JSONObject().put("file", f).put("emoji", JSONArray(emojis.getOrNull(i)?.take(3) ?: listOf("😀"))))
            }
            val tray = Bitmap.createScaledBitmap(square(stickers[0][0], 512, 8), 96, 96, true)
            File(d, "tray.png").outputStream().use { tray.compress(Bitmap.CompressFormat.PNG, 100, it) }
            File(d, "pack.json").writeText(JSONObject().put("name", name.take(128)).put("version", "1").put("animated", true).put("stickers", files).toString())
            id
        } catch (_: Throwable) { d.deleteRecursively(); null }
    }

    /** WhatsApp's own "Add to WhatsApp" step for the pack. */
    fun addIntent(ctx: Context, id: String, name: String, pkg: String): Intent =
        Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK").setPackage(pkg)
            .putExtra("sticker_pack_id", id).putExtra("sticker_pack_authority", authority(ctx)).putExtra("sticker_pack_name", name)

    internal fun packs(ctx: Context): List<Pair<String, JSONObject>> =
        (dir(ctx).listFiles() ?: emptyArray()).filter { it.isDirectory }.mapNotNull { d ->
            runCatching { d.name to JSONObject(File(d, "pack.json").readText()) }.getOrNull()
        }
}

/** Hands Tenzy's sticker packs to WhatsApp, in the shape WhatsApp's sticker API reads. Read-only. */
class StickerPackProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    private fun ctx(): Context = context ?: throw IllegalStateException("no context")

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val seg = uri.pathSegments
        val all = WhatsAppPacks.packs(ctx())
        return when {
            seg.size >= 1 && seg[0] == "metadata" -> {
                val c = MatrixCursor(arrayOf("sticker_pack_identifier", "sticker_pack_name", "sticker_pack_publisher", "sticker_pack_icon",
                    "android_play_store_link", "ios_app_download_link", "sticker_pack_publisher_email", "sticker_pack_publisher_website",
                    "sticker_pack_privacy_policy_website", "sticker_pack_license_agreement_website", "image_data_version",
                    "whatsapp_will_not_cache_stickers", "animated_sticker_pack"))
                all.filter { seg.size < 2 || it.first == seg[1] }.forEach { (id, j) ->
                    c.addRow(arrayOf<Any>(id, j.optString("name", "Tenzy stickers"), WhatsAppPacks.PUBLISHER, "tray.png",
                        "https://play.google.com/store/apps/details?id=" + ctx().packageName, "", "", "", "", "", j.optString("version", "1"), 0, if (j.optBoolean("animated", false)) 1 else 0))
                }
                c
            }
            seg.size >= 2 && seg[0] == "stickers" -> {
                val c = MatrixCursor(arrayOf("sticker_file_name", "sticker_emoji", "sticker_accessibility_text"))
                all.firstOrNull { it.first == seg[1] }?.second?.optJSONArray("stickers")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val s = arr.getJSONObject(i)
                        val em = s.optJSONArray("emoji")
                        val list = (0 until (em?.length() ?: 0)).mapNotNull { em?.getString(it) }
                        c.addRow(arrayOf<Any>(s.getString("file"), list.joinToString(","), "Sticker"))
                    }
                }
                c
            }
            else -> null
        }
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor? {
        val seg = uri.pathSegments
        if (seg.size != 3 || seg[0] != "stickers_asset") return null
        val id = seg[1]; val name = seg[2]
        // Only plain file names inside a pack's own folder.
        if (id.contains("/") || id.contains("..") || name.contains("/") || name.contains("..")) return null
        val f = File(File(WhatsAppPacks.dir(ctx()), id), name)
        if (!f.isFile) return null
        return AssetFileDescriptor(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY), 0, AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    override fun getType(uri: Uri): String? {
        val seg = uri.pathSegments
        val auth = WhatsAppPacks.authority(ctx())
        return when {
            seg.isEmpty() -> null
            seg[0] == "metadata" && seg.size == 1 -> "vnd.android.cursor.dir/vnd.$auth.metadata"
            seg[0] == "metadata" -> "vnd.android.cursor.item/vnd.$auth.metadata"
            seg[0] == "stickers" -> "vnd.android.cursor.dir/vnd.$auth.stickers"
            seg[0] == "stickers_asset" -> if (seg.last().endsWith(".png")) "image/png" else "image/webp"
            else -> null
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
