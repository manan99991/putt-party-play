package com.handytools.app.tools.shots

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import com.google.android.gms.tasks.Tasks
import org.json.JSONObject
import java.io.File

/** Looks through the photos once for shots of the same thing and for blurry ones, and remembers what it read. Never ticks, never deletes:
 *  it only shows. (The iPhone's ShotFinder, 24 Dec.) Screenshots stay out; papers, cards, tickets and codes are left out of both lists. */
object ShotFinder {
    data class Item(val uri: Uri, val id: String, val bytes: Long, val w: Int, val h: Int)
    data class Found(val sets: List<Group> = emptyList(), val blurry: List<Item> = emptyList(), val looked: Int = 0, val unread: Int = 0, val papers: Int = 0)
    data class Group(val items: List<Item>, val best: String, val why: String)

    private fun cacheFile(ctx: Context) = File(ctx.filesDir, "shot-looks.json")

    /** Grey values of [b] at its long side [long], row by row. */
    fun grey(b: Bitmap, long: Int = ShotLook.LONG): Triple<IntArray, Int, Int> {
        val k = long.toFloat() / maxOf(b.width, b.height); val w = maxOf(24, (b.width * k).toInt()); val h = maxOf(24, (b.height * k).toInt())
        val s = Bitmap.createScaledBitmap(b, w, h, true); val px = IntArray(w * h); s.getPixels(px, 0, w, 0, 0, w, h); if (s !== b) s.recycle()
        return Triple(IntArray(w * h) { val p = px[it]; (((p shr 16) and 255) * 299 + ((p shr 8) and 255) * 587 + (p and 255) * 114) / 1000 }, w, h)
    }

    /** Paper, cards, tickets, codes: kept out of both lists. Two receipts look alike from afar and are not the same thing. */
    fun isPaper(b: Bitmap): Boolean = runCatching {
        val img = com.google.mlkit.vision.common.InputImage.fromBitmap(b, 0)
        val rec = com.google.mlkit.vision.text.TextRecognition.getClient(com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS)
        val lines = try { Tasks.await(rec.process(img)).textBlocks.flatMap { it.lines }.filter { it.text.length >= 4 } } finally { rec.close() }
        val area = (b.width * b.height).toDouble()
        if (lines.size >= 4 && ShotLook.textShare(lines.mapNotNull { it.boundingBox?.let { r -> r.width() * r.height() / area } }) >= 0.12) return true
        val bc = com.google.mlkit.vision.barcode.BarcodeScanning.getClient()
        try { Tasks.await(bc.process(img)).isNotEmpty() } finally { bc.close() }
    }.getOrDefault(false)

    /** How good the faces are: eyes open and a smile, 0 when there are none. */
    fun faces(b: Bitmap): Double = runCatching {
        val d = com.google.mlkit.vision.face.FaceDetection.getClient(com.google.mlkit.vision.face.FaceDetectorOptions.Builder()
            .setClassificationMode(com.google.mlkit.vision.face.FaceDetectorOptions.CLASSIFICATION_MODE_ALL).build())
        val fs = try { Tasks.await(d.process(com.google.mlkit.vision.common.InputImage.fromBitmap(b, 0))) } finally { d.close() }
        if (fs.isEmpty()) 0.0 else fs.map { f -> ((f.leftEyeOpenProbability ?: 0.5f) + (f.rightEyeOpenProbability ?: 0.5f) + (f.smilingProbability ?: 0.3f)) / 3.0 }.average()
    }.getOrDefault(0.0)

    private fun picture(ctx: Context, uri: Uri, side: Int): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= 29) ctx.contentResolver.loadThumbnail(uri, Size(side, side), null)
        else com.handytools.app.SafeBitmap.decode(ctx, uri, side)
    }.getOrNull()

    fun run(ctx: Context, stop: () -> Boolean = { false }, progress: (Float) -> Unit = {}): Found {
        data class Row(val item: Item, val time: Double, val mod: Long, val fav: Boolean)
        val rows = ArrayList<Row>()
        val cols = mutableListOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.SIZE, MediaStore.Images.Media.WIDTH, MediaStore.Images.Media.HEIGHT, MediaStore.Images.Media.DISPLAY_NAME)
        if (Build.VERSION.SDK_INT >= 29) cols += MediaStore.Images.Media.RELATIVE_PATH
        if (Build.VERSION.SDK_INT >= 30) cols += MediaStore.Images.Media.IS_FAVORITE
        runCatching { ctx.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cols.toTypedArray(), null, null, MediaStore.Images.Media.DATE_TAKEN + " DESC")?.use { c ->
            while (c.moveToNext()) {
                val path = if (Build.VERSION.SDK_INT >= 29) c.getString(cols.indexOf(MediaStore.Images.Media.RELATIVE_PATH)).orEmpty() else ""
                val name = c.getString(7).orEmpty()
                if (path.contains("Screenshot", true) || name.startsWith("Screenshot", true)) continue
                val id = c.getLong(0); val taken = c.getLong(1).takeIf { it > 0 } ?: c.getLong(2) * 1000
                rows += Row(Item(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id), id.toString(), c.getLong(4), c.getInt(5), c.getInt(6)),
                    taken / 1000.0, c.getLong(3), Build.VERSION.SDK_INT >= 30 && c.getInt(cols.indexOf(MediaStore.Images.Media.IS_FAVORITE)) == 1)
            }
        } }
        val cache = runCatching { JSONObject(cacheFile(ctx).readText()) }.getOrDefault(JSONObject())
        val shots = ArrayList<ShotLook.Shot>(); val byId = HashMap<String, Item>(); var unread = 0; var fresh = 0
        rows.forEachIndexed { i, r ->
            if (stop()) return@forEachIndexed
            if (i % 10 == 0) progress(0.9f * i / maxOf(1, rows.size))
            var c = cache.optJSONObject(r.item.id)
            if (c == null || c.optLong("m") != r.mod) {
                val b = picture(ctx, r.item.uri, 640) ?: run { unread++; return@forEachIndexed }
                val (g, w, h) = grey(b); b.recycle()
                c = JSONObject().put("m", r.mod).put("s", ShotLook.sharpness(g, w, h) ?: JSONObject.NULL).put("g", ShotLook.small(g, w, h).joinToString(",") { Integer.toHexString(it) })
                cache.put(r.item.id, c); if (++fresh % 300 == 0) runCatching { cacheFile(ctx).writeText(cache.toString()) }
            }
            val small = c.optString("g").split(',').mapNotNull { it.toIntOrNull(16) }.toIntArray()
            byId[r.item.id] = r.item
            shots += ShotLook.Shot(r.item.id, r.time, small, r.item.w.toDouble() / maxOf(1, r.item.h), if (c.isNull("s")) null else c.optDouble("s"), r.fav)
        }
        runCatching { cacheFile(ctx).writeText(cache.toString()) }
        // Exact copies have their own place in Cleaner (Duplicates): all but the first of each stay out of here.
        val seen = HashMap<String, String>(); val copies = HashSet<String>()
        for (s in shots.sortedBy { it.time }) { val k = s.small.contentHashCode().toString() + ":" + byId[s.id]?.bytes; if (seen.containsKey(k)) copies += s.id else seen[k] = s.id }
        val sets = ShotLook.sets(shots, copies); val soft = shots.filter { ShotLook.isBlurry(it.sharp) && !it.favourite && it.id !in copies }
        val steps = maxOf(1, sets.size + soft.size); var done = 0; var papers = 0
        val groups = ArrayList<Group>(); val blurry = ArrayList<Item>()
        for (s in sets) {
            if (stop()) break
            done++; progress(0.9f + 0.1f * done / steps)
            val kept = ArrayList<ShotLook.Shot>(); var paper = false
            for (x in s) { val b = picture(ctx, byId[x.id]?.uri ?: continue, 1200) ?: continue
                try { if (isPaper(b)) { paper = true; break }; kept += x.copy(faces = faces(b)) } finally { b.recycle() } }
            if (paper) { papers += s.size; continue }
            if (kept.size < 2) continue
            val (best, why) = ShotLook.best(kept); groups += Group(kept.mapNotNull { byId[it.id] }, best, why)
        }
        for (x in soft) {
            if (stop()) break
            done++; progress(0.9f + 0.1f * done / steps)
            val b = picture(ctx, byId[x.id]?.uri ?: continue, 1200) ?: continue
            try {
                // Looked at once more in a larger size, and never a page of text: a soft photo of a receipt may be the only one there is.
                if (isPaper(b)) { papers++; continue }
                val (g, w, h) = grey(b); if (ShotLook.isBlurry(ShotLook.sharpness(g, w, h))) byId[x.id]?.let { blurry += it }
            } finally { b.recycle() }
        }
        progress(1f)
        return Found(groups, blurry, shots.size, unread, papers)
    }
}
