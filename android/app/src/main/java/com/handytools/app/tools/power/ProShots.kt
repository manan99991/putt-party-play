package com.handytools.app.tools.power

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.handytools.app.I18n
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Pro Camera's finishing and paperwork on Android: the looks offered after a shot, the Pro finish (level the
 *  horizon from the phone's own tilt, stretch the tones, the touch the scene calls for), the stamped photo and the
 *  guided-shots PDF. */
object ProShots {
    /** Plain numbers for one look, so the maths is testable. */
    data class Grade(val warm: Double = 0.0, val sat: Double = 1.0, val con: Double = 1.0, val bri: Double = 0.0,
                     val exposure: Double = 1.0, val vignette: Double = 0.0, val mono: Boolean = false)

    fun grade(look: ProSense.Look, scene: ProSense.Scene): Grade = when (look) {
        ProSense.Look.PRO -> when (scene) {
            ProSense.Scene.SUNSET -> Grade(warm = 0.08, sat = 1.2)
            ProSense.Scene.LANDSCAPE, ProSense.Scene.SNOW_BEACH, ProSense.Scene.BACKLIT -> Grade(sat = 1.15, con = 1.06)
            ProSense.Scene.NIGHT, ProSense.Scene.STARS, ProSense.Scene.INDOOR -> Grade(con = 1.03)
            ProSense.Scene.FOOD -> Grade(warm = 0.03, sat = 1.2)
            ProSense.Scene.DOCUMENT -> Grade(sat = 0.95, con = 1.15)
            else -> Grade(sat = 1.08)
        }
        ProSense.Look.NATURAL -> Grade()
        ProSense.Look.GOLDEN -> Grade(warm = 0.2, sat = 1.15, con = 1.05, vignette = 0.5)
        ProSense.Look.WARM -> Grade(warm = 0.11, sat = 1.05)
        ProSense.Look.COOL -> Grade(warm = -0.17, con = 1.05)
        ProSense.Look.VIVID -> Grade(sat = 1.35, con = 1.06)
        ProSense.Look.DRAMATIC -> Grade(sat = 1.1, con = 1.25, bri = -0.03, vignette = 0.9)
        ProSense.Look.SOFT -> Grade(con = 0.9, bri = 0.04)
        ProSense.Look.MONO -> Grade(sat = 0.0, con = 1.1, mono = true)
        ProSense.Look.SILHOUETTE -> Grade(exposure = 0.5, sat = 1.25, con = 1.4, vignette = 0.6)
        ProSense.Look.CRISP -> Grade(sat = 0.9, con = 1.15, bri = 0.02)
    }

    /** The low and high ends of the tones (1st and 99th percentile of brightness), for the Pro finish's stretch. */
    fun levels(argb: IntArray): Pair<Int, Int> {
        if (argb.isEmpty()) return 0 to 255
        val hist = IntArray(256)
        for (p in argb) hist[(((p shr 16) and 255) * 299 + ((p shr 8) and 255) * 587 + (p and 255) * 114) / 1000]++
        val lowAt = argb.size / 100; val highAt = argb.size - argb.size / 100
        var acc = 0; var lo = 0; var hi = 255
        for (i in 0..255) { acc += hist[i]; if (acc > lowAt) { lo = i; break } }
        acc = 0
        for (i in 0..255) { acc += hist[i]; if (acc >= highAt) { hi = i; break } }
        return if (hi - lo < 32) 0 to 255 else lo to hi
    }

    /** Small tilts are mistakes worth fixing; big ones are a choice to keep (same as the iPhone). */
    fun shouldStraighten(degrees: Double) = abs(degrees) in 0.4..8.0

    /** How much to enlarge a picture turned by `degrees` so its corners never show. */
    fun coverScale(degrees: Double, w: Int, h: Int): Double {
        if (w <= 0 || h <= 0) return 1.0
        val t = Math.toRadians(abs(degrees))
        return max(cos(t) + h.toDouble() / w * sin(t), cos(t) + w.toDouble() / h * sin(t))
    }

    fun matrix(g: Grade, lo: Int = 0, hi: Int = 255): ColorMatrix {
        val m = ColorMatrix()
        // Stretch the tones so the darkest 1% is black and the brightest 1% is white.
        val k = 255f / (hi - lo).coerceAtLeast(1)
        m.set(floatArrayOf(k, 0f, 0f, 0f, -lo * k, 0f, k, 0f, 0f, -lo * k, 0f, 0f, k, 0f, -lo * k, 0f, 0f, 0f, 1f, 0f))
        val e = g.exposure.toFloat()
        m.postConcat(ColorMatrix(floatArrayOf(e, 0f, 0f, 0f, 0f, 0f, e, 0f, 0f, 0f, 0f, 0f, e, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
        val w = g.warm.toFloat()
        m.postConcat(ColorMatrix(floatArrayOf(1f + w / 2, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f - w / 2, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
        m.postConcat(ColorMatrix().apply { setSaturation(g.sat.toFloat()) })
        val c = g.con.toFloat(); val t = 128f * (1 - c) + (g.bri * 255).toFloat()
        m.postConcat(ColorMatrix(floatArrayOf(c, 0f, 0f, 0f, t, 0f, c, 0f, 0f, t, 0f, 0f, c, 0f, t, 0f, 0f, 0f, 1f, 0f)))
        return m
    }

    /** The photo with a look: the Pro finish also levels a slightly crooked horizon using the tilt the phone measured
     *  when the shot was taken. Returns a new bitmap; the original is left alone. */
    fun apply(src: Bitmap, look: ProSense.Look, scene: ProSense.Scene, tiltAtShot: Double = 0.0): Bitmap {
        if (look == ProSense.Look.NATURAL) return src.copy(Bitmap.Config.ARGB_8888, false)
        val g = grade(look, scene)
        var lo = 0; var hi = 255
        if (look == ProSense.Look.PRO) {
            val small = Bitmap.createScaledBitmap(src, 64, max(1, 64 * src.height / max(1, src.width)), true)
            val px = IntArray(small.width * small.height).also { small.getPixels(it, 0, small.width, 0, 0, small.width, small.height) }
            levels(px).let { lo = it.first; hi = it.second }
            if (small != src) small.recycle()
        }
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(matrix(g, lo, hi)) }
        if (look == ProSense.Look.PRO && shouldStraighten(tiltAtShot)) {
            val s = coverScale(tiltAtShot, src.width, src.height).toFloat()
            c.save(); c.translate(src.width / 2f, src.height / 2f); c.rotate(-tiltAtShot.toFloat()); c.scale(s, s)
            c.drawBitmap(src, -src.width / 2f, -src.height / 2f, paint); c.restore()
        } else c.drawBitmap(src, 0f, 0f, paint)
        if (g.vignette > 0) {
            val r = max(src.width, src.height) * 0.75f
            c.drawRect(0f, 0f, src.width.toFloat(), src.height.toFloat(), Paint().apply {
                shader = RadialGradient(src.width / 2f, src.height / 2f, r, intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb((g.vignette * 170).toInt(), 0, 0, 0)),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            })
        }
        return out
    }

    /** The photo with a dark strip along the bottom: what it shows, when and where. The photo itself is not cropped. */
    fun stamp(img: Bitmap, text: String): Bitmap {
        val bar = max(36f, img.height * 0.055f)
        val out = Bitmap.createBitmap(img.width, (img.height + bar).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawBitmap(img, 0f, 0f, null)
        c.drawRect(0f, img.height.toFloat(), img.width.toFloat(), out.height.toFloat(), Paint().apply { color = Color.rgb(20, 20, 20) })
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = bar * 0.42f; typeface = Typeface.DEFAULT_BOLD }
        var t = text
        while (t.length > 4 && p.measureText(t) > img.width - bar * 0.8f) t = t.dropLast(2)
        if (t != text) t = t.trimEnd() + "…"
        c.drawText(t, bar * 0.4f, img.height + bar * 0.66f, p)
        return out
    }

    data class Taken(val name: String, val file: File, val atMs: Long)

    /** One PDF, as on the iPhone: a cover with the job, date, place and the list of shots; then two stamped photos a page. */
    fun report(job: ShotGuide.Job, taken: List<Taken>, place: String?, startedMs: Long, out: File): File {
        val doc = PdfDocument()
        val full = DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.SHORT)
        val short = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        var n = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(612, 792, n).create())
        var c = page.canvas
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 28f; typeface = Typeface.DEFAULT_BOLD }
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14f; color = Color.DKGRAY }
        val cap = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f; typeface = Typeface.DEFAULT_BOLD }
        c.drawText(I18n.t(job.title), 48f, 90f, title)
        var y = 130f
        val lines = listOf(full.format(Date(startedMs)), place ?: "",
            I18n.fmt("%@ photos, each stamped with the time it was taken", "${taken.size}"),
            I18n.t("Made with Tenzy on this phone. Photos are unedited apart from the stamp."))
        for (l in lines) if (l.isNotBlank()) { c.drawText(l, 48f, y, body); y += 26f }
        y += 12f
        taken.forEachIndexed { i, t ->
            if (y > 740f) { doc.finishPage(page); n++; page = doc.startPage(PdfDocument.PageInfo.Builder(612, 792, n).create()); c = page.canvas; y = 60f }
            c.drawText("${i + 1}. " + ShotGuide.stampText(I18n.t(t.name), short.format(Date(t.atMs)), place), 48f, y, cap); y += 20f
        }
        doc.finishPage(page)
        taken.chunked(2).forEach { pair ->
            n++
            page = doc.startPage(PdfDocument.PageInfo.Builder(612, 792, n).create()); c = page.canvas
            pair.forEachIndexed { k, t ->
                val img = decode(t.file, 1600) ?: return@forEachIndexed
                val stamped = stamp(img, ShotGuide.stampText(I18n.t(t.name), short.format(Date(t.atMs)), place))
                val box = RectF(48f, 40f + k * 366f, 564f, 40f + k * 366f + 346f)
                val s = min(box.width() / stamped.width, box.height() / stamped.height)
                val w = stamped.width * s; val h = stamped.height * s
                c.drawBitmap(stamped, null, RectF(box.centerX() - w / 2, box.top, box.centerX() + w / 2, box.top + h), Paint(Paint.FILTER_BITMAP_FLAG))
                stamped.recycle(); img.recycle()
            }
            doc.finishPage(page)
        }
        out.outputStream().use { doc.writeTo(it) }; com.handytools.app.tools.fitit.PdfShrink.light(out)
        doc.close()
        return out
    }

    /** A photo file at most `maxSide` pixels on its longer side, the right way up. */
    fun decode(f: File, maxSide: Int): Bitmap? = runCatching {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(f.path, o)
        var sample = 1
        while (max(o.outWidth, o.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val b = android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val deg = runCatching {
            when (androidx.exifinterface.media.ExifInterface(f.path).getAttributeInt(androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION, 1)) {
                6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f
            }
        }.getOrDefault(0f)
        val k = min(1f, maxSide.toFloat() / max(b.width, b.height))
        if (deg == 0f && k >= 1f) b else {
            val m = android.graphics.Matrix().apply { postRotate(deg); postScale(k, k) }
            Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true).also { if (it != b) b.recycle() }
        }
    }.getOrNull()

    /** Save a JPEG of a bitmap. */
    fun jpeg(b: Bitmap, f: File, q: Int = 94): File { f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, q, it) }; return f }

}
