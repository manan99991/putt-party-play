package com.handytools.app.tools.studio

import android.graphics.Bitmap
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlaySettings

/**
 * One picture laid over a video that changes with time (the trailer's cards and flashes, a funny moment's words):
 * [pick] gives the picture and how see-through it is at a time in seconds (null: nothing), [scaleAt] how big.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class TimedOverlay(
    private val pick: (Double) -> Pair<Bitmap, Float>?,
    private val scaleAt: (Double) -> Float = { 1f },
    /** Where its middle sits on the frame, -1…1 across and up (0, 0 is the middle). */
    private val anchorAt: (Double) -> Pair<Float, Float> = { 0f to 0f },
    /** The video's size in pixels, so a picture can sit partly or wholly past the edge (Media3 only takes anchors in -1…1). */
    private val frame: Pair<Int, Int>? = null,
) : BitmapOverlay() {
    private val clear = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
    override fun getBitmap(presentationTimeUs: Long): Bitmap = pick(presentationTimeUs / 1e6)?.first ?: clear
    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val t = presentationTimeUs / 1e6
        val a = pick(t)?.second ?: 0f
        val s = scaleAt(t)
        val (x, y) = anchorAt(t)
        val bx = x.coerceIn(-1f, 1f); val by = y.coerceIn(-1f, 1f)
        // Past the edge: pin the frame's anchor to the edge and move the picture's own anchor so its middle lands at (x, y).
        var ox = 0f; var oy = 0f
        val pic = pick(t)?.first
        if (frame != null && pic != null && (bx != x || by != y)) {
            val rw = pic.width * s / frame.first.toFloat(); val rh = pic.height * s / frame.second.toFloat()
            if (rw > 0) ox = ((bx - x) / rw).coerceIn(-1f, 1f)
            if (rh > 0) oy = ((by - y) / rh).coerceIn(-1f, 1f)
        }
        // Media3 1.5: OverlaySettings is the class with the builder.
        return OverlaySettings.Builder().setAlphaScale(a.coerceIn(0f, 1f)).setScale(s, s)
            .setBackgroundFrameAnchor(bx, by).setOverlayFrameAnchor(ox, oy).build()
    }
}
