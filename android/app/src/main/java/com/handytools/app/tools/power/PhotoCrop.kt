package com.handytools.app.tools.power

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Crop, turn, mirror and straighten, as one sum (the iPhone's StudioCrop): the preview and the saved file come from the same numbers,
 * and no choice ever leaves an empty corner. Pure apart from [render].
 */
data class PhotoCrop(val shape: Shape = Shape.AS_IS, val turns: Int = 0, val mirrored: Boolean = false,
                     /** degrees, clockwise */ val angle: Double = 0.0, val zoom: Double = 1.0,
                     /** where the frame sits, -1…1 of the room there is */ val x: Double = 0.0, val y: Double = 0.0) {
    enum class Shape(val title: String, val ratio: Double?) { AS_IS("As it is", null), SQUARE("Square", 1.0), PORTRAIT("4:5", 0.8), STORY("9:16", 9.0 / 16), PHOTO("3:2", 1.5), WIDE("16:9", 16.0 / 9) }

    data class Frame(val w: Double, val h: Double, val offX: Double, val offY: Double)

    /** For a picture this size: the frame's size, and its middle measured from the picture's middle (both in the turned picture's own pixels). */
    fun frame(width: Int, height: Int): Frame {
        val wq = if (turns % 2 == 0) width.toDouble() else height.toDouble(); val hq = if (turns % 2 == 0) height.toDouble() else width.toDouble()
        val a = abs(angle) * Math.PI / 180; val c = cos(a); val s = sin(a); val r = shape.ratio ?: (wq / max(1.0, hq))
        val h = min(wq / (r * c + s), hq / (r * s + c)) / max(1.0, zoom); val w = r * h
        val roomX = max(0.0, (wq - (w * c + h * s)) / 2); val roomY = max(0.0, (hq - (w * s + h * c)) / 2)
        return Frame(w, h, roomX * x.coerceIn(-1.0, 1.0), roomY * y.coerceIn(-1.0, 1.0))
    }

    /** A drag across the shown frame (in parts of it) moves the picture with the finger. */
    fun moved(dx: Double, dy: Double, start: PhotoCrop, width: Int, height: Int): PhotoCrop {
        val f = start.frame(width, height); val a = -angle * Math.PI / 180
        val wq = if (turns % 2 == 0) width.toDouble() else height.toDouble(); val hq = if (turns % 2 == 0) height.toDouble() else width.toDouble()
        val px = dx * f.w; val py = dy * f.h; val mx = px * cos(a) - py * sin(a); val my = px * sin(a) + py * cos(a)
        val t = abs(angle) * Math.PI / 180
        val roomX = (wq - (f.w * cos(t) + f.h * sin(t))) / 2; val roomY = (hq - (f.w * sin(t) + f.h * cos(t))) / 2
        return copy(x = if (roomX > 1) (start.x - mx / roomX).coerceIn(-1.0, 1.0) else 0.0, y = if (roomY > 1) (start.y - my / roomY).coerceIn(-1.0, 1.0) else 0.0)
    }

    /** Every pixel the frame shows, at full size. */
    fun render(src: Bitmap): Bitmap {
        val f = frame(src.width, src.height)
        val ow = max(1, f.w.toInt()); val oh = max(1, f.h.toInt())
        val out = Bitmap.createBitmap(ow, oh, if (src.hasAlpha()) Bitmap.Config.ARGB_8888 else Bitmap.Config.ARGB_8888)
        val m = Matrix()
        m.postTranslate(-src.width / 2f, -src.height / 2f)
        m.postRotate(90f * (turns % 4))
        if (mirrored) m.postScale(-1f, 1f)
        m.postTranslate(-f.offX.toFloat(), -f.offY.toFloat())
        m.postRotate(angle.toFloat())
        m.postTranslate(ow / 2f, oh / 2f)
        Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    /** What it did, in plain words, for the "What changed" card. */
    fun said(out: Bitmap): List<String> = listOfNotNull("${out.width} × ${out.height} px",
        if (abs(angle) >= 0.1) com.handytools.app.I18n.f("Straightened by %@°", String.format(java.util.Locale.getDefault(), "%.1f", abs(angle))) else null)
}

/**
 * When and where a photo was taken, and with what: carried over to its better copy, so the gallery shows it on its own day and not today
 * (the iPhone's PhotoStamp). Orientation is not carried: the copy is already upright.
 */
object PhotoStamp {
    private val tags = listOf(ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED, ExifInterface.TAG_DATETIME, ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF, ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_LENS_MODEL, ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, ExifInterface.TAG_FOCAL_LENGTH)

    fun read(ctx: Context, uri: Uri?): Map<String, String> = if (uri == null) emptyMap() else runCatching {
        ctx.contentResolver.openInputStream(com.handytools.app.tools.shrink.Keepsake.whole(ctx, uri))?.use { s -> val e = ExifInterface(s); tags.mapNotNull { t -> e.getAttribute(t)?.let { t to it } }.toMap() }
    }.getOrNull().orEmpty()

    /** A JPEG of [b] with [stamp] written into it. */
    fun jpeg(ctx: Context, b: Bitmap, quality: Int, stamp: Map<String, String>): ByteArray {
        val bytes = MediaEngine.jpeg(b, quality)
        if (stamp.isEmpty()) return bytes
        return runCatching {
            val f = File.createTempFile("stamp", ".jpg", ctx.cacheDir); f.writeBytes(bytes)
            ExifInterface(f.absolutePath).apply { stamp.forEach { (k, v) -> setAttribute(k, v) }; setAttribute(ExifInterface.TAG_ORIENTATION, "1"); saveAttributes() }
            f.readBytes().also { f.delete() }
        }.getOrDefault(bytes)
    }

    /** It has a day or a place worth keeping. */
    fun worthIt(stamp: Map<String, String>) = stamp.keys.any { it.startsWith("DateTime") || it.startsWith("GPS") }
}
