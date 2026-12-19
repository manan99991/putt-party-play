package com.handytools.app.tools.sticker

import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.tasks.await

/**
 * Cutting the subject out of a photo with Google's on-device subject cut-out (the iPhone uses its own subject lift).
 * Its model is a one-time Play-services download: fetched here the first time, with a plain message if it can't be.
 */
object StickerCut {
    sealed class Result {
        data class Cut(val bitmap: Bitmap) : Result()
        object NoSubject : Result()
        object NeedsDownload : Result()
    }

    /** Make sure the cut-out model is on the phone. False when it can't be fetched (offline, no Play services). */
    suspend fun ready(ctx: Context): Boolean {
        val seg = SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableForegroundBitmap().build())
        return try {
            val mi = ModuleInstall.getClient(ctx)
            if (mi.areModulesAvailable(seg).await().areModulesAvailable()) true
            else { mi.installModules(ModuleInstallRequest.newBuilder().addApi(seg).build()).await(); true }
        } catch (_: Throwable) { false } finally { runCatching { seg.close() } }
    }

    suspend fun cut(photo: Bitmap): Result {
        val seg = SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableForegroundBitmap().build())
        return try {
            val fg = seg.process(InputImage.fromBitmap(photo, 0)).await().foregroundBitmap
            val trimmed = fg?.let { StickerStudio.trim(it) }
            // A cut-out smaller than a sliver isn't a subject (a speck of noise).
            if (trimmed == null || trimmed.width < 12 || trimmed.height < 12) Result.NoSubject else Result.Cut(trimmed)
        } catch (e: Throwable) {
            val m = (e.message ?: "").lowercase()
            if (m.contains("model") || m.contains("download") || m.contains("module") || m.contains("unavailable")) Result.NeedsDownload else Result.NoSubject
        } finally { runCatching { seg.close() } }
    }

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
