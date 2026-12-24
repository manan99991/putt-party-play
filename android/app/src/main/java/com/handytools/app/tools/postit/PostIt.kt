package com.handytools.app.tools.postit

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.handytools.app.tools.builder.VideoSteps
import java.io.File

/**
 * Post a Video (30 Nov, the iPhone's Post it): a video made right for where it's going — TikTok, Instagram Reels,
 * Stories and posts, YouTube Shorts and YouTube, Facebook Reels and posts, Snapchat, WhatsApp Status, X, Threads,
 * LinkedIn, Pinterest. The right shape (tall with soft blurred sides, nothing cut off), the opening part when it's
 * longer than the platform takes (or story-length pieces), small enough when there's a size limit. Then one tap
 * copies the caption (with that platform's tags) and opens that app on the video. The apps don't let anyone publish
 * for you without signing in to them, so the last tap — Post — is theirs. Deciding what to do is pure, so it's tested.
 */
object PostIt {
    enum class Shape { TALL, WIDE, ANY }

    data class Platform(
        val id: String, val name: String, val tint: Long, val shape: Shape,
        /** Longest it takes, in seconds (null = no practical limit). Kept a little under the platform's own. */
        val maxSeconds: Double?, val maxBytes: Long?, val tags: List<String>,
        /** The Android app, and (for the Play Store page) where to get it if it isn't installed. */
        val pkg: String,
        /** A longer clip becomes several pieces in order (Stories, Status), instead of keeping one part. */
        val splits: Boolean = false,
        /** The canvas when it isn't simply tall (9:16) or wide (16:9) — feed posts are 4:5. */
        val canvasW: Int? = null, val canvasH: Int? = null,
    ) {
        val canvasWidth: Int get() = canvasW ?: if (shape == Shape.WIDE) 1920 else 1080
        val canvasHeight: Int get() = canvasH ?: if (shape == Shape.WIDE) 1080 else 1920
        val ratio: String get() = when {
            canvasWidth == canvasHeight -> "1:1"
            canvasWidth > canvasHeight -> "16:9"
            canvasHeight.toDouble() / canvasWidth > 1.5 -> "9:16"
            else -> "4:5"
        }
    }

    val platforms: List<Platform> = listOf(
        Platform("tiktok", "TikTok", 0xFF111111, Shape.TALL, 595.0, 270_000_000L, listOf("#fyp", "#foryou"), "com.zhiliaoapp.musically"),
        Platform("reels", "Instagram Reels", 0xFFE1306C, Shape.TALL, 178.0, null, listOf("#reels"), "com.instagram.android"),
        Platform("stories", "Instagram Stories", 0xFFF77737, Shape.TALL, 59.0, null, emptyList(), "com.instagram.android", splits = true),
        Platform("igpost", "Instagram post", 0xFFC13584, Shape.ANY, 895.0, null, emptyList(), "com.instagram.android", canvasW = 1080, canvasH = 1350),
        Platform("shorts", "YouTube Shorts", 0xFFFF0000, Shape.TALL, 178.0, null, listOf("#shorts"), "com.google.android.youtube"),
        Platform("youtube", "YouTube", 0xFFCC0000, Shape.WIDE, null, null, emptyList(), "com.google.android.youtube"),
        Platform("facebook", "Facebook Reels", 0xFF1877F2, Shape.TALL, 88.0, null, listOf("#reels"), "com.facebook.katana"),
        Platform("fbpost", "Facebook post", 0xFF1877F2, Shape.ANY, null, null, emptyList(), "com.facebook.katana", canvasW = 1080, canvasH = 1350),
        Platform("snapchat", "Snapchat", 0xFFFFC800, Shape.TALL, 59.0, null, emptyList(), "com.snapchat.android", splits = true),
        Platform("x", "X", 0xFF000000, Shape.ANY, 138.0, 500_000_000L, emptyList(), "com.twitter.android", canvasW = 1080, canvasH = 1350),
        Platform("whatsapp", "WhatsApp Status", 0xFF25D366, Shape.TALL, 59.0, 16_000_000L, emptyList(), "com.whatsapp", splits = true),
        Platform("threads", "Threads", 0xFF101010, Shape.ANY, 295.0, null, emptyList(), "com.instagram.barcelona", canvasW = 1080, canvasH = 1350),
        Platform("linkedin", "LinkedIn", 0xFF0A66C2, Shape.ANY, 595.0, null, emptyList(), "com.linkedin.android", canvasW = 1080, canvasH = 1350),
        Platform("pinterest", "Pinterest", 0xFFE60023, Shape.TALL, 895.0, null, emptyList(), "com.pinterest"),
    )
    fun platform(id: String): Platform? = platforms.firstOrNull { it.id == id }

    /** What getting a video ready for a platform involves. */
    data class Plan(
        val makeTall: Boolean = false,
        /** Keep this many seconds when it's longer than the platform takes. */
        val keepSeconds: Double? = null,
        /** Or: the whole clip in pieces, in order, as (start, end) seconds. */
        val parts: List<Pair<Double, Double>>? = null,
        val underBytes: Long? = null,
        /** Each step in plain words, for the checklist (English; the screen translates). */
        val steps: List<String> = emptyList(),
    ) {
        val nothingToChange: Boolean get() = !makeTall && keepSeconds == null && parts == null && underBytes == null
    }

    fun plan(p: Platform, seconds: Double, bytes: Long, width: Int, height: Int): Plan {
        val steps = mutableListOf<String>()
        var makeTall = false; var keep: Double? = null; var parts: List<Pair<Double, Double>>? = null; var under: Long? = null
        val tall = height > width * 1.5
        if (p.shape == Shape.TALL && !tall && width > 0 && height > 0) {
            makeTall = true; steps += "Made tall (9:16) — soft blurred sides, nothing cut off"
        }
        val m = p.maxSeconds
        if (m != null && seconds > m + 0.5) {
            if (p.splits) {
                val n = Math.ceil(seconds / m).toInt(); val each = seconds / n
                parts = (0 until n).map { i -> (i * each) to minOf(seconds, (i + 1) * each) }
                steps += com.handytools.app.I18n.f("Split into %@ parts of %@, in order — post them one after another (%@ takes up to %@)", n, clock(each), p.name, clock(m))
            } else {
                keep = m
                steps += com.handytools.app.I18n.f("Keeps the first %@ · it's %@, %@ takes up to %@", clock(m), clock(seconds), p.name, clock(m))
            }
        }
        p.maxBytes?.let { b ->
            // Shortening shrinks it about in proportion; only shrink when a piece would still be over.
            val longest = parts?.maxOfOrNull { it.second - it.first } ?: keep ?: seconds
            val after = bytes.toDouble() * longest / maxOf(1.0, seconds)
            if (after > b * 0.97) { under = (b * 0.95).toLong(); steps += com.handytools.app.I18n.f("Made small enough for %@", p.name) }
        }
        val plan = Plan(makeTall, keep, parts, under, steps)
        return if (plan.nothingToChange) plan.copy(steps = listOf(com.handytools.app.I18n.f("Already the right shape, length and size for %@", p.name))) else plan
    }

    /** Apps that need exactly the same work share one made version (TikTok and Shorts, say), in the order picked. */
    fun groups(ps: List<Platform>, seconds: Double, bytes: Long, width: Int, height: Int): List<List<Platform>> {
        val out = LinkedHashMap<Plan, MutableList<Platform>>()
        for (p in ps) out.getOrPut(plan(p, seconds, bytes, width, height).copy(steps = emptyList())) { mutableListOf() }.add(p)
        return out.values.toList()
    }

    /** The apps someone picked, from the saved comma list: known ones only, no repeats, never none (TikTok). */
    fun chosen(stored: String): List<Platform> {
        val ps = stored.split(',').map { it.trim() }.distinct().mapNotNull { platform(it) }
        return ps.ifEmpty { listOf(platforms[0]) }
    }

    fun clock(s: Double): String { val t = Math.round(s).toInt(); return if (t < 60) "$t s" else "%d:%02d".format(t / 60, t % 60) }

    /** The words to paste: the person's caption, then the platform's tags that aren't already in it. */
    fun caption(text: String, p: Platform): String {
        val t = text.trim()
        val have = t.lowercase().split(' ', '\n').filter { it.isNotEmpty() }.toSet()
        val tags = p.tags.filter { it.lowercase() !in have }
        return listOf(t, tags.joinToString(" ")).filter { it.isNotEmpty() }.joinToString("\n\n")
    }

    // MARK: - Making it

    data class Facts(val seconds: Double, val bytes: Long, val width: Int, val height: Int)

    fun facts(ctx: Context, uri: Uri): Facts? = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, uri)
            fun n(k: Int) = r.extractMetadata(k)?.toDoubleOrNull() ?: 0.0
            val rot = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION).toInt()
            var w = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt(); var h = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
            if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
            val bytes = ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
            Facts(n(MediaMetadataRetriever.METADATA_KEY_DURATION) / 1000.0, bytes, w, h)
        } finally { r.release() }
    }.getOrNull()

    /** The video ready for [p] — one file, or the pieces in order for Stories and Status. Empty if it couldn't be made. */
    suspend fun prepare(ctx: Context, picked: Uri, p: Platform, part: (Float) -> Unit = {}, progress: (String) -> Unit = {}): List<File> {
        val f = facts(ctx, picked) ?: return emptyList()
        // What the gallery hands over is an address, not a file on disk: a video that needed no change was "ready" and then
        // couldn't be played, kept or posted. From here on it is a file of our own.
        progress("Getting it ready…")
        val uri = Uri.fromFile(kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { local(ctx, picked) } ?: return emptyList())
        val plan = plan(p, f.seconds, f.bytes, f.width, f.height)
        var pieces: List<Uri> = listOf(uri)
        if (plan.parts != null) {
            val made = mutableListOf<Uri>()
            plan.parts.forEachIndexed { i, r ->
                progress(com.handytools.app.I18n.f("Making part %@ / %@…", i + 1, plan.parts.size))
                val t = VideoSteps.trim(ctx, uri, (r.first * 1000).toLong(), (r.second * 1000).toLong()) ?: return emptyList()
                made += Uri.fromFile(t)
            }
            pieces = made
        } else if (plan.keepSeconds != null) {
            progress(com.handytools.app.I18n.t("Cutting it to the right length…"))
            val t = VideoSteps.trim(ctx, uri, 0L, (minOf(f.seconds, plan.keepSeconds) * 1000).toLong()) ?: return emptyList()
            pieces = listOf(Uri.fromFile(t))
        }
        val out = mutableListOf<File>()
        for (u in pieces) {
            var cur = u
            if (plan.makeTall) {
                progress("Making it tall…")
                cur = Uri.fromFile(TallVideo.make(ctx, cur, part) ?: return emptyList()); part(0f)
            }
            val limit = plan.underBytes
            if (limit != null && (cur.path?.let { File(it).length() } ?: 0L) > limit) {
                progress("Making it small enough…")
                cur = Uri.fromFile(VideoSteps.shrink(ctx, cur, limit) ?: return emptyList())
            }
            out += File(cur.path ?: return emptyList())
        }
        return out
    }

    /** The picked video as a file: itself when it already is one, otherwise a copy, made once for every app picked. */
    fun local(ctx: Context, uri: Uri): File? {
        if (uri.scheme == "file") return uri.path?.let { File(it) }?.takeIf { it.length() > 0 }
        val dir = File(ctx.cacheDir, "post").also { it.mkdirs() }
        val size = runCatching { ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1L
        val to = File(dir, "picked-${Integer.toHexString(uri.toString().hashCode())}-$size.mp4")
        if (size > 0 && to.length() == size) return to
        dir.listFiles()?.filter { it.name.startsWith("picked-") }?.forEach { it.delete() }      // only the video in hand
        val ok = runCatching { ctx.contentResolver.openInputStream(uri)?.use { i -> to.outputStream().use { i.copyTo(it) } } }.getOrNull() ?: 0L
        return if (ok > 0) to else { to.delete(); null }
    }

    // MARK: - The cover

    /** Pictures along the video to choose a cover from, at the video's own size when [full]. */
    suspend fun frames(video: File, count: Int = 6): List<android.graphics.Bitmap> = com.handytools.app.tools.power.BestPart.strip(com.handytools.app.HandyApp.instance, Uri.fromFile(video), count)

    /** The video opening on the picture at place [at] of [count] along it: apps show that first picture before it plays. The sound and length stay. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    suspend fun withCover(ctx: Context, video: File, at: Int, count: Int = 6, progress: (Double) -> Unit = {}): File? {
        val uri = Uri.fromFile(video)
        val (w, h) = com.handytools.app.tools.studio.VideoEffects.size(ctx, uri, 1920)
        val pic = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val r = android.media.MediaMetadataRetriever()
            try {
                r.setDataSource(ctx, uri)
                val dur = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                r.getFrameAtTime(dur * 1000 * (2 * at + 1) / (2 * count), android.media.MediaMetadataRetriever.OPTION_CLOSEST).let { b -> b ?: r.getFrameAtTime(dur * 1000 * (2 * at + 1) / (2 * count), android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC) }?.let { android.graphics.Bitmap.createScaledBitmap(it, w, h, true).copy(android.graphics.Bitmap.Config.ARGB_8888, false) }
            } catch (_: Throwable) { null } finally { runCatching { r.release() } }
        } ?: return null.also { android.util.Log.w("PostIt", "no picture for the cover") }
        val overlay = com.handytools.app.tools.studio.TimedOverlay({ t -> if (t < COVER_SECONDS) pic to 1f else null })
        val effects = listOf<androidx.media3.common.Effect>(
            androidx.media3.effect.Presentation.createForWidthAndHeight(w, h, androidx.media3.effect.Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP),
            androidx.media3.effect.OverlayEffect(com.google.common.collect.ImmutableList.of<androidx.media3.effect.TextureOverlay>(overlay)))
        val item = androidx.media3.transformer.EditedMediaItem.Builder(com.handytools.app.tools.power.Hidden.film(ctx, uri)).setEffects(androidx.media3.transformer.Effects(emptyList(), effects)).build()
        val out = File(File(ctx.cacheDir, "post").also { it.mkdirs() }, "cover-$at-${System.currentTimeMillis()}.mp4")
        val ok = com.handytools.app.tools.studio.Reels.export(ctx, androidx.media3.transformer.Composition.Builder(listOf(androidx.media3.transformer.EditedMediaItemSequence(listOf(item)))).build(), out, progress)
        if (!ok) android.util.Log.w("PostIt", "the cover wasn't written")
        return if (ok && out.length() > 0) out else { out.delete(); null }
    }
    const val COVER_SECONDS = 0.12

    // MARK: - Sending it

    fun installed(ctx: Context, p: Platform): Boolean = ctx.packageManager.getLaunchIntentForPackage(p.pkg) != null

    /** Copies the caption (with the platform's tags). Returns the words copied, "" if there were none. */
    fun copyCaption(ctx: Context, caption: String, p: Platform): String {
        val words = caption(caption, p)
        if (words.isNotEmpty()) (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.setPrimaryClip(ClipData.newPlainText("caption", words))
        return words
    }

    /** Opens the app's Play Store page. */
    fun getApp(ctx: Context, p: Platform): Boolean {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${p.pkg}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${p.pkg}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { ctx.startActivity(market) }.isSuccess || runCatching { ctx.startActivity(web) }.isSuccess
    }

    /** Keeps the made video (every part) in the phone's videos. How many were saved. */
    fun keep(ctx: Context, parts: List<File>, p: Platform): Int = parts.withIndex().count { (i, f) ->
        com.handytools.app.tools.autoruns.ReadyToPost.saveVideo(ctx, f, "Tenzy ${p.name}${if (parts.size > 1) " part ${i + 1}" else ""} ${System.currentTimeMillis() / 1000}.mp4", System.currentTimeMillis()) != null
    }

    enum class Sent { OPENED, STORE, FAILED }

    /**
     * Opens the platform's own app on the video (its share screen), with the caption alongside. Not installed → its
     * Play Store page. Never throws: the caller gets what happened, and the video is still there to share another way.
     */
    fun send(ctx: Context, parts: List<File>, p: Platform, words: String): Sent {
        if (parts.isEmpty()) return Sent.FAILED
        val uris = ArrayList(parts.map { com.handytools.app.tools.Share.address(ctx, com.handytools.app.tools.Share.steady(ctx, it)) })
        val i = Intent(if (uris.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).setType("video/mp4")
            .setPackage(p.pkg).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        if (uris.size > 1) i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris) else i.putExtra(Intent.EXTRA_STREAM, uris[0])
        if (words.isNotEmpty()) i.putExtra(Intent.EXTRA_TEXT, words)
        ctx.grantUriPermission(p.pkg, uris[0], Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (installed(ctx, p)) {
            if (runCatching { ctx.startActivity(i) }.isSuccess) return Sent.OPENED
            // The app is there but has no share screen for this — the ordinary share menu still gets it there.
            val any = Intent(i).setPackage(null)
            if (runCatching { ctx.startActivity(Intent.createChooser(any, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return Sent.OPENED
            return Sent.FAILED
        }
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${p.pkg}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${p.pkg}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (runCatching { ctx.startActivity(market) }.isSuccess || runCatching { ctx.startActivity(web) }.isSuccess) Sent.STORE else Sent.FAILED
    }
}
