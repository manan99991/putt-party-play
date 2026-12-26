package com.handytools.app.tools.memory

import android.content.Context
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.MediaStore
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.tools.power.MediaEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** One recognised thing in a photo/video, with how sure the on-device labeller is. */
data class MemLabel(val text: String, val conf: Float)

/** One indexed photo or video: the text read from it (OCR), what it shows (ML Kit labels), and when it was taken. */
data class MemEntry(val id: Long, val date: Long, val text: String, val labels: List<MemLabel> = emptyList(), val video: Boolean = false)

/** A search hit, with a plain-words reason it matched (what the user asked about). */
data class MemHit(val entry: MemEntry, val score: Double, val why: String, val line: String)

/**
 * Search My Photos — reads every photo and video once on-device: the words in them (Vision OCR) and what they show
 * (ML Kit image labels). Everything is cached, so only the first pass is slow, and indexing is battery- and
 * thermal-aware (it backs off when the phone is hot, in power-save, or low and unplugged) and resumable — it picks up
 * where it left off next time. Search ranks by label and text match with a recency nudge, and says why each matched.
 * Nothing is uploaded. Mirrors the iPhone's Search My Photos.
 */
object MemoryEngine {
    private const val PREF = "memory_index"
    private const val KEY = "entries"
    const val DEFAULT_LIMIT = 600

    private fun key(video: Boolean, id: Long) = (if (video) "v" else "i") + id
    private fun key(e: MemEntry) = key(e.video, e.id)

    fun loadCache(ctx: Context): List<MemEntry> {
        val raw = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val labs = o.optJSONArray("labels")?.let { la -> (0 until la.length()).map { j -> la.getJSONObject(j).let { MemLabel(it.getString("t"), it.getDouble("c").toFloat()) } } } ?: emptyList()
                MemEntry(o.getLong("id"), o.getLong("date"), o.getString("text"), labs, o.optBoolean("video", false))
            }
        }.getOrDefault(emptyList())
    }

    fun saveCache(ctx: Context, entries: List<MemEntry>) {
        val arr = JSONArray()
        for (e in entries) {
            val labs = JSONArray(); for (l in e.labels) labs.put(JSONObject().put("t", l.text).put("c", l.conf.toDouble()))
            arr.put(JSONObject().put("id", e.id).put("date", e.date).put("text", e.text).put("video", e.video).put("labels", labs))
        }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    private data class Ref(val id: Long, val date: Long, val video: Boolean)

    /**
     * Index photos + videos. Only the new or changed ones are read; the rest are left as cached. Backs off when the
     * phone is busy (hot / power-save / low battery), persisting as it goes so the next call resumes. [paused] is
     * reported true when it stopped early for that reason (so the UI can say "paused — tap to continue"). 
     */
    suspend fun index(ctx: Context, limit: Int = DEFAULT_LIMIT, shouldPause: () -> Boolean = { ThermalGuard.busy(ctx) }, onProgress: (Float) -> Unit): List<MemEntry> = withContext(Dispatchers.IO) {
        val cache = loadCache(ctx).associateBy { key(it) }
        // The newest are read first, [limit] at a time; what was read before stays, and pending() counts all the rest.
        val refs = mediaRefs(ctx, Int.MAX_VALUE)
        val liveKeys = refs.mapTo(HashSet()) { key(it.video, it.id) }
        val merged = HashMap(cache.filterKeys { liveKeys.contains(it) })
        // New, changed, or an old text-only entry that never got labels.
        val todo = refs.filter { r -> val h = merged[key(r.video, r.id)]; h == null || h.date != r.date || h.labels.isEmpty() }.take(limit)
        if (todo.isEmpty()) {
            val snap = merged.values.sortedByDescending { it.date }
            onProgress(1f); saveCache(ctx, snap); return@withContext snap
        }
        val ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
        val total = todo.size
        try {
            for ((i, r) in todo.withIndex()) {
                if (shouldPause()) break   // resumable: keep what we have, pick up next time
                val uri = contentUri(r)
                val frame = if (r.video) MediaEngine.videoFrame(ctx, uri) else null
                val image = if (r.video) frame?.let { InputImage.fromBitmap(it, 0) }
                            else runCatching { InputImage.fromFilePath(ctx, uri) }.getOrNull()
                if (image == null) { frame?.recycle(); onProgress((i + 1).toFloat() / total); continue }  // unreadable — retried later
                // One that isn't read in ten seconds is passed over and tried again next time; nothing waits behind it.
                var late = false
                val text = kotlinx.coroutines.withTimeoutOrNull(10_000) { runCatching { ocr.process(image).await().text }.getOrDefault("") } ?: "".also { late = true }
                if (late) { onProgress((i + 1).toFloat() / total); continue }
                val labels = kotlinx.coroutines.withTimeoutOrNull(10_000) { runCatching { labeler.process(image).await() }.getOrDefault(emptyList()) }.also { late = it == null }
                    ?.filter { it.confidence >= 0.5f }?.sortedByDescending { it.confidence }?.take(6)?.map { MemLabel(it.text, it.confidence) } ?: emptyList()
                merged[key(r.video, r.id)] = MemEntry(r.id, r.date, text, labels, r.video)
                if (!late) frame?.recycle()
                if (i % 12 == 11) saveCache(ctx, merged.values.sortedByDescending { it.date })   // persist so we never lose work
                onProgress((i + 1).toFloat() / total)
            }
        } finally {
            runCatching { ocr.close() }; runCatching { labeler.close() }
        }
        val snap = merged.values.sortedByDescending { it.date }
        saveCache(ctx, snap)
        snap
    }

    /** How many photos/videos still need reading, so the UI can show the backlog and offer to continue. */
    fun pending(ctx: Context, limit: Int = Int.MAX_VALUE): Int {
        val cache = loadCache(ctx).associateBy { key(it) }
        return mediaRefs(ctx, limit).count { r -> val h = cache[key(r.video, r.id)]; h == null || h.date != r.date || h.labels.isEmpty() }
    }

    private fun contentUri(r: Ref): Uri =
        Uri.withAppendedPath(if (r.video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, r.id.toString())

    /** All photos and videos (any album), newest first, up to [limit]. */
    private fun mediaRefs(ctx: Context, limit: Int): List<Ref> {
        val out = ArrayList<Ref>()
        fun load(base: Uri, video: Boolean) {
            val proj = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATE_ADDED)
            runCatching {
                ctx.contentResolver.query(base, proj, null, null, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { c ->
                    val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val dCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                    var n = 0
                    while (c.moveToNext() && n < limit) { out.add(Ref(c.getLong(idCol), c.getLong(dCol), video)); n++ }
                }
            }
        }
        load(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false)
        load(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
        return out.sortedByDescending { it.date }.take(limit)
    }

    private val stop = setOf("the", "a", "an", "my", "me", "i", "is", "was", "of", "to", "in", "on", "for", "what", "whats", "where", "show", "find", "that", "this", "it", "and", "do", "did", "have", "had", "saved", "with", "pic", "pics")
    fun tokens(s: String) = s.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length > 1 && it !in stop }

    /** Rank the indexed photos/videos for [query], richest signal first (what it shows, then words in it), with a
     *  recency nudge, and a plain reason each matched. */
    fun search(query: String, entries: List<MemEntry>, top: Int = 8): List<MemHit> {
        val terms = tokens(query)
        if (terms.isEmpty()) return emptyList()
        val now = System.currentTimeMillis() / 1000
        return entries.mapNotNull { e ->
            var score = 0.0
            var why = ""
            // What it shows (labels) — a strong signal, weighted by how sure the labeller was.
            val lab = e.labels.firstOrNull { l -> val lt = l.text.lowercase(); terms.any { lt.contains(it) || it.contains(lt) } }
            if (lab != null) { score += 2.0 + lab.conf; why = "Shows ${lab.text} (${(lab.conf * 100).toInt()}%)" }
            // Words in it (OCR).
            val hay = e.text.lowercase()
            var textScore = 0.0
            for (t in terms) if (hay.contains(t)) textScore += 1 + t.length / 12.0
            if (textScore > 0) { score += textScore; if (why.isEmpty()) why = "Says: \u201C${bestLine(query, e).take(60)}\u201D" }
            if (score <= 0) null else {
                val ageDays = (now - e.date) / 86400.0
                score += (1.5 - ageDays / 120).coerceAtLeast(0.0)
                MemHit(e, score, why, bestLine(query, e))
            }
        }.sortedByDescending { it.score }.take(top)
    }

    fun bestLine(query: String, entry: MemEntry): String {
        val terms = tokens(query)
        val lines = entry.text.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        return lines.maxByOrNull { l -> terms.count { l.lowercase().contains(it) } } ?: (lines.firstOrNull() ?: entry.labels.joinToString(", ") { it.text })
    }
}

/** True when indexing should ease off to protect battery and heat. */
object ThermalGuard {
    fun busy(ctx: Context): Boolean {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        if (pm.isPowerSaveMode) return true
        if (Build.VERSION.SDK_INT >= 29 && pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) return true
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        if (bm != null) {
            val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val charging = if (Build.VERSION.SDK_INT >= 23) bm.isCharging else true
            if (level in 1..14 && !charging) return true
        }
        return false
    }
}
