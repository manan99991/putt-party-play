package com.handytools.app.tools.sticker

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlinx.coroutines.tasks.await

/** What's in a photo, for the sticker's word ideas. (Cutting it out is [com.handytools.app.tools.cutout.Cutout].) */
object StickerCut {
    /** What the photo shows (the phone's own labeller) and how many faces, for the word ideas and the pack's emoji. */
    suspend fun look(photo: Bitmap): Pair<List<String>, Int> {
        val img = InputImage.fromBitmap(photo, 0)
        val labels = runCatching {
            val l = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
            try { l.process(img).await().filter { it.confidence > 0.5f }.take(10).map { it.text.lowercase() } } finally { l.close() }
        }.getOrDefault(emptyList())
        val faces = runCatching {
            val f = FaceDetection.getClient()
            try { f.process(img).await().size } finally { f.close() }
        }.getOrDefault(0)
        return labels to faces
    }
}
