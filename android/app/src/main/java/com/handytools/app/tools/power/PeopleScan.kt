package com.handytools.app.tools.power

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Tells screenshots with a person in them from those without, on the phone (ML Kit face detection, nothing uploaded).
 * Answers are remembered, so reopening the Cleaner or switching tabs never re-checks a picture.
 */
internal object PeopleScan {
    private val known = ConcurrentHashMap<String, Boolean>()

    fun cached(uri: Uri): Boolean? = known[uri.toString()]
    fun forget(uris: Collection<Uri>) { uris.forEach { known.remove(it.toString()) } }

    /** Checks [uris] four at a time; [answer] is told each result as it lands, [progress] how many are done. */
    suspend fun scan(ctx: Context, uris: List<Uri>, progress: (Int) -> Unit, answer: (Uri, Boolean) -> Unit) {
        val todo = uris.filter { cached(it) == null }
        progress(uris.size - todo.size)
        if (todo.isEmpty()) return
        val detector = FaceDetection.getClient(FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST).setMinFaceSize(0.04f).build())
        var done = uris.size - todo.size
        try {
            for (chunk in todo.chunked(4)) {
                val results = coroutineScope {
                    chunk.map { u -> async(Dispatchers.Default) { u to hasPeople(ctx, detector, u) } }.awaitAll()
                }
                for ((u, r) in results) {
                    // A picture that can't be read stays unknown (it shows under All only) instead of guessing.
                    if (r != null) { known[u.toString()] = r; withContext(Dispatchers.Main) { answer(u, r) } }
                }
                done += chunk.size
                withContext(Dispatchers.Main) { progress(done) }
            }
        } finally { detector.close() }
    }

    private fun hasPeople(ctx: Context, detector: com.google.mlkit.vision.face.FaceDetector, uri: Uri): Boolean? = runCatching {
        val bmp = decode(ctx, uri, 640) ?: return null
        try { Tasks.await(detector.process(InputImage.fromBitmap(bmp, 0))).isNotEmpty() } finally { bmp.recycle() }
    }.getOrNull()

    private fun decode(ctx: Context, uri: Uri, target: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return null
        var sample = 1
        while (longest / (sample * 2) >= target) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }
}
