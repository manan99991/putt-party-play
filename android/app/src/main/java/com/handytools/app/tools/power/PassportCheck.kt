package com.handytools.app.tools.power

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * A reality check for a passport photo (the iPhone's PassportCheck): one face, straight, eyes open, neutral, sharp, evenly
 * lit, enough detail, a light plain background. Each is a pass or a fail with how to fix it. A helper, not an official
 * verdict: countries add their own rules, and the page says so. Read on the phone.
 */
object PassportCheck {
    data class Item(val id: String, val title: String, val pass: Boolean, val fix: String)
    /** What was measured on the photo. Null means the phone couldn't tell, so that line is left out rather than guessed. */
    data class Seen(val faces: Int, val yaw: Float = 0f, val roll: Float = 0f, val pitch: Float = 0f, val eyesOpen: Float? = null, val smile: Float? = null,
                    val detail: Double? = null, val facePx: Int = 0, val left: Double? = null, val right: Double? = null,
                    val backMean: Double? = null, val backSpread: Double? = null)

    /** The verdicts. Pure. */
    fun judge(s: Seen): List<Item> {
        val out = ArrayList<Item>()
        out += Item("one", "One face, clearly visible", s.faces == 1,
            if (s.faces == 0) "No face found. Face the camera with your whole head in view." else "More than one face. Only you should be in the photo.")
        if (s.faces == 0) return out
        val yaw = abs(s.yaw); val roll = abs(s.roll); val pitch = abs(s.pitch)
        out += Item("straight", "Looking straight at the camera", yaw < 10 && roll < 8 && pitch < 14,
            if (yaw >= 10) "Your face is turned to one side." else if (roll >= 8) "Your head is tilted. Keep it level." else "Your chin is up or down. Hold the camera at eye level.")
        s.eyesOpen?.let { out += Item("eyes", "Eyes open", it > 0.5f, "Eyes look closed. Take another with eyes open.") }
        s.smile?.let { out += Item("mouth", "Neutral face", it < 0.6f, "That's a big smile. Most countries want a neutral face.") }
        s.detail?.let { out += Item("sharp", "Sharp and in focus", it >= 40.0, "The face is blurry. Hold steady and use more light.") }
        out += Item("resolution", "Enough detail to print", s.facePx >= 240, "The face is small in the photo. Step closer.")
        if (s.left != null && s.right != null) out += Item("light", "Even light, no harsh shadows", abs(s.left - s.right) < 0.16 && minOf(s.left, s.right) > 0.22,
            if (minOf(s.left, s.right) <= 0.22) "Too dark. Face a window or a lamp." else "One side of the face is in shadow.")
        if (s.backMean != null && s.backSpread != null) out += Item("background", "Light, plain background", s.backMean > 0.72 && s.backSpread < 0.12,
            "The background is dark or busy. Stand in front of a plain light wall.")
        return out
    }

    /** [original] is the photo as taken; [finished] the cropped passport photo, for the background. */
    suspend fun run(original: Bitmap, finished: Bitmap): List<Item> = withContext(Dispatchers.Default) {
        val finder = FaceDetection.getClient(FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL).build())
        val faces = try { finder.process(InputImage.fromBitmap(original, 0)).await() } catch (_: Exception) { emptyList() } finally { finder.close() }
        val f = faces.maxByOrNull { it.boundingBox.height() } ?: return@withContext judge(Seen(0))
        val box = Rect(f.boundingBox).also { if (!it.intersect(0, 0, original.width, original.height)) return@withContext judge(Seen(0)) }
        val crop = Bitmap.createBitmap(original, box.left, box.top, box.width(), box.height())
        val sides = gray(crop, 32, 32)
        val (mean, spread) = border(finished)
        judge(Seen(faces.size, f.headEulerAngleY, f.headEulerAngleZ, f.headEulerAngleX,
            listOfNotNull(f.leftEyeOpenProbability, f.rightEyeOpenProbability).minOrNull(), f.smilingProbability,
            detail(gray(crop, 200, 200), 200, 200), box.height(),
            sides.filterIndexed { i, _ -> i % 32 < 16 }.average() / 255, sides.filterIndexed { i, _ -> i % 32 >= 16 }.average() / 255, mean, spread))
    }

    /** How much fine detail there is: the spread of each point's difference from its neighbours. Blur makes it small. Pure. */
    fun detail(g: IntArray, w: Int, h: Int): Double {
        var n = 0; var sum = 0.0; var sq = 0.0
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val v = (4 * g[i] - g[i - 1] - g[i + 1] - g[i - w] - g[i + w]).toDouble()
            n++; sum += v; sq += v * v
        }
        return if (n == 0) 0.0 else sq / n - (sum / n) * (sum / n)
    }

    /** Brightness and evenness of the edge around the finished photo, 0…1. */
    private fun border(b: Bitmap): Pair<Double, Double> {
        val g = gray(b, 40, 50)
        val v = g.filterIndexed { i, _ -> val x = i % 40; val y = i / 40; y < 30 && (x < 4 || x >= 36 || y < 4) }.map { it / 255.0 }
        val m = v.average()
        return m to kotlin.math.sqrt(v.sumOf { (it - m) * (it - m) } / v.size)
    }

    private fun gray(b: Bitmap, w: Int, h: Int): IntArray {
        val s = Bitmap.createScaledBitmap(b, w, h, true)
        val px = IntArray(w * h); s.getPixels(px, 0, w, 0, 0, w, h)
        if (s !== b) s.recycle()
        return IntArray(px.size) { val c = px[it]; (299 * ((c shr 16) and 255) + 587 * ((c shr 8) and 255) + 114 * (c and 255)) / 1000 }
    }
}
