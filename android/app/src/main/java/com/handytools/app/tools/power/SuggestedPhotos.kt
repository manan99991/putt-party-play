package com.handytools.app.tools.power

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.I18n
import com.handytools.app.tools.scancsv.TableShape
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File

/**
 * "Suggested for this tool" (26 Dec): above the phone's own photo picker, the recent photos that suit the tool — tables for Copy a
 * table, receipts for receipts, faces for faces — read on the phone with ML Kit and scored by the same rule as the iPhone's picker
 * (PhotoKinds). What a photo held is kept, so it's read once. Nothing leaves the phone.
 */
object PhotoReader {
    private const val FILE = "photo-kinds-v1.json"
    private val lock = Any()
    private var cache: JSONObject? = null

    private fun load(ctx: Context): JSONObject = synchronized(lock) {
        cache ?: (runCatching { JSONObject(File(ctx.filesDir, FILE).readText()) }.getOrNull() ?: JSONObject()).also { cache = it }
    }
    private fun save(ctx: Context) = synchronized(lock) { runCatching { File(ctx.filesDir, FILE).writeText(cache.toString()) } }

    data class Photo(val uri: Uri, val key: String, val screenshot: Boolean)

    fun recent(ctx: Context, limit: Int): List<Photo> {
        val out = mutableListOf<Photo>()
        val cols = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_MODIFIED, MediaStore.Images.Media.DISPLAY_NAME)
        runCatching {
            ctx.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cols, null, null, "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    val id = c.getLong(0); val name = c.getString(2).orEmpty().lowercase()
                    out += Photo(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id), "$id:${c.getLong(1)}", name.startsWith("screenshot"))
                }
            }
        }
        return out
    }

    private fun small(ctx: Context, uri: Uri): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= 29) ctx.contentResolver.loadThumbnail(uri, Size(1024, 1024), null)
        else com.handytools.app.SafeBitmap.decode(ctx, uri)
    }.getOrNull()

    /** What's in one photo, from the kept readings or read now. */
    suspend fun seen(ctx: Context, p: Photo): PhotoKinds.Seen? = withContext(Dispatchers.Default) {
        load(ctx).optJSONObject(p.key)?.let { j -> return@withContext PhotoKinds.Seen(j.optString("t"), j.optInt("f"), j.optInt("c"), p.screenshot, j.optDouble("tb", 0.0)) }
        val bmp = small(ctx, p.uri) ?: return@withContext null
        val s = read(bmp, p.screenshot) ?: return@withContext null
        synchronized(lock) { load(ctx).put(p.key, JSONObject().put("t", s.text.take(1500)).put("f", s.faces).put("c", s.codes).put("tb", s.table)) }
        s
    }

    suspend fun read(bmp: Bitmap, screenshot: Boolean): PhotoKinds.Seen? = withTimeoutOrNull(12_000) {
        val img = InputImage.fromBitmap(bmp, 0)
        val tr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val vt = try { runCatching { tr.process(img).await() }.getOrNull() } finally { tr.close() }
        val words = vt?.textBlocks.orEmpty().flatMap { b -> b.lines.flatMap { l -> l.elements.mapNotNull { e -> e.boundingBox?.let { r ->
            TableShape.Word(e.text.trim(), r.left.toDouble(), r.top.toDouble(), r.width().toDouble(), r.height().toDouble()) } } } }
        val fd = FaceDetection.getClient()
        val faces = try { runCatching { fd.process(img).await().size }.getOrDefault(0) } finally { fd.close() }
        val bs = BarcodeScanning.getClient()
        val codes = try { runCatching { bs.process(img).await().size }.getOrDefault(0) } finally { bs.close() }
        val gw = 360; val gh = maxOf(8, gw * bmp.height / maxOf(1, bmp.width))
        val grey = runCatching {
            val s = Bitmap.createScaledBitmap(bmp, gw, gh, true); val px = IntArray(gw * gh); s.getPixels(px, 0, gw, 0, 0, gw, gh)
            IntArray(gw * gh) { val c = px[it]; (0.299 * ((c shr 16) and 0xff) + 0.587 * ((c shr 8) and 0xff) + 0.114 * (c and 0xff)).toInt() }
        }.getOrNull()
        PhotoKinds.Seen(vt?.text.orEmpty(), faces, codes, screenshot, PhotoKinds.tableScore(words, bmp.width, bmp.height, grey, gw, gh))
    }

    fun persist(ctx: Context) = save(ctx)
    fun thumb(ctx: Context, uri: Uri): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= 29) ctx.contentResolver.loadThumbnail(uri, Size(240, 240), null) else com.handytools.app.SafeBitmap.decode(ctx, uri)
    }.getOrNull()
}

private fun hasPhotos(ctx: Context) = ContextCompat.checkSelfPermission(ctx,
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

/** The row of suggested photos for a tool. Tap one to use it. Up to nine, newest first; the phone's own picker stays beside it. */
@Composable
fun SuggestedPhotos(kind: PhotoKinds.Kind, picked: (Uri) -> Unit) {
    val ctx = LocalContext.current
    var allowed by remember { mutableStateOf(hasPhotos(ctx)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    val found = remember(kind) { mutableStateListOf<Pair<Uri, Bitmap>>() }
    var looked by remember(kind) { mutableIntStateOf(0) }
    var total by remember(kind) { mutableIntStateOf(0) }
    var done by remember(kind) { mutableStateOf(false) }
    LaunchedEffect(kind, allowed) {
        if (!allowed) return@LaunchedEffect
        found.clear(); looked = 0; done = false
        val photos = withContext(Dispatchers.IO) { PhotoReader.recent(ctx, if (kind == PhotoKinds.Kind.PHOTO) 9 else 150) }
        total = photos.size
        for (p in photos) {
            if (found.size >= 9) break
            val s = PhotoReader.seen(ctx, p)
            looked++
            if (s != null && PhotoKinds.score(s, kind) >= PhotoKinds.THRESHOLD) withContext(Dispatchers.IO) { PhotoReader.thumb(ctx, p.uri) }?.let { found += p.uri to it }
        }
        withContext(Dispatchers.IO) { PhotoReader.persist(ctx) }
        done = true
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("suggested-photos")) {
        Text(I18n.t("Suggested for this tool"), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        if (!allowed) {
            Text(I18n.t(kind.title), fontSize = 12.sp, color = Handy.palette.textSecondary)
            HSecondaryButton("Show photos that suit this tool", Modifier.fillMaxWidth()) {
                ask.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            return@Column
        }
        Text(I18n.t(kind.title) + if (!done) " · " + I18n.t("Looking through your photos") + " $looked/$total" else "", fontSize = 12.sp, color = Handy.palette.textSecondary)
        // Laid out on the page, three to a row (never a sideways scroller).
        found.chunked(3).forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEachIndexed { c, (uri, bmp) ->
                    Image(bmp.asImageBitmap(), null, Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(8.dp)).testTag("suggested-${r * 3 + c}")
                        .clickable { picked(uri) }, contentScale = ContentScale.Crop)
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (done && found.isEmpty()) Text(I18n.t("None found in your recent photos"), fontSize = 12.sp, color = Handy.palette.textSecondary)
    }
}
