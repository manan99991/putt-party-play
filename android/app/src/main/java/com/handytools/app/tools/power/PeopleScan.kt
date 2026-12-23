package com.handytools.app.tools.power

import android.content.Context
import android.graphics.Bitmap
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
        // Given up on after ten seconds; the picture is then left to the reader still holding it.
        Tasks.await(detector.process(InputImage.fromBitmap(bmp, 0)), 10, java.util.concurrent.TimeUnit.SECONDS).isNotEmpty().also { bmp.recycle() }
    }.getOrNull()

    // Robust + upright via the shared decoder, so a valid photo never dead-ends the face scan.
    private fun decode(ctx: Context, uri: Uri, target: Int): Bitmap? =
        com.handytools.app.SafeBitmap.decode(ctx, uri, target)
}
