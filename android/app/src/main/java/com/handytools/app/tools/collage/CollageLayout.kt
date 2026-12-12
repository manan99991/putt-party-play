package com.handytools.app.tools.collage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A plain rectangle for the layout maths, so it can be unit-tested without Android. */
/** Where a photo's faces are, 0…1 from the top-left. */
data class Focus(val x: Float, val y: Float)

data class Box(val x: Float, val y: Float, val w: Float, val h: Float) {
    val right get() = x + w
    val bottom get() = y + h
}

/**
 * The iPhone's Collage layouts (CollageLayout.swift), ported 12 Dec. Each layout turns "n photos" into frames that tile
 * the canvas exactly, with an even gap between tiles and around the edge. Photos fill their frame (cropped, never
 * stretched), and when their faces are known the crop keeps the faces in frame.
 */
enum class CollageLayout(val title: String) {
    GRID("Grid"), HERO("Hero"), SIDE_HERO("Side hero"), MOSAIC("Mosaic"), STRIP("Photo strip");

    fun frames(count: Int, cw: Float, ch: Float, gap: Float): List<Box> {
        if (count <= 0 || cw <= 0f || ch <= 0f) return emptyList()
        val area = Box(gap, gap, cw - 2 * gap, ch - 2 * gap)
        if (count == 1) return listOf(area)
        return when (this) {
            GRID -> gridRows(count, area, gap)
            HERO -> {
                val topH = (area.h - gap) * (if (count <= 3) 0.6f else 0.55f)
                val top = Box(area.x, area.y, area.w, topH)
                val below = Box(area.x, area.y + topH + gap, area.w, area.h - topH - gap)
                listOf(top) + gridRows(count - 1, below, gap, maxPerRow = 3)
            }
            SIDE_HERO -> {
                val wide = cw >= ch
                if (wide) {
                    val mainW = (area.w - gap) * 0.6f
                    listOf(Box(area.x, area.y, mainW, area.h)) + line(count - 1, Box(area.x + mainW + gap, area.y, area.w - mainW - gap, area.h), gap, vertical = true)
                } else {
                    val mainH = (area.h - gap) * 0.6f
                    listOf(Box(area.x, area.y, area.w, mainH)) + line(count - 1, Box(area.x, area.y + mainH + gap, area.w, area.h - mainH - gap), gap, vertical = false)
                }
            }
            MOSAIC -> {
                // Rows alternate 2 and 3 tiles (2 first), a magazine rhythm.
                val sizes = mutableListOf<Int>(); var left = count; var two = true
                while (left > 0) { val n = min(left, if (two) 2 else 3); sizes += n; left -= n; two = !two }
                rows(sizes, area, gap)
            }
            STRIP -> line(count, area, gap, vertical = ch >= cw)
        }
    }

    companion object {
        /** The layout that suits a pick: a mosaic for 5 or more, a hero for 3, a grid otherwise (as on the iPhone). */
        fun suited(count: Int) = if (count >= 5) MOSAIC else if (count == 3) HERO else GRID

        fun gridRows(count: Int, r: Box, gap: Float, maxPerRow: Int? = null): List<Box> {
            if (count <= 0) return emptyList()
            val aspect = r.w / max(r.h, 1f)
            var cols = max(1, sqrt(count * aspect.toDouble()).roundToInt())
            if (maxPerRow != null) cols = min(cols, maxPerRow)
            cols = min(cols, count)
            val sizes = mutableListOf<Int>(); var left = count
            while (left > 0) { val n = min(cols, left); sizes += n; left -= n }
            return rows(sizes, r, gap)
        }

        fun rows(sizes: List<Int>, r: Box, gap: Float): List<Box> {
            val h = (r.h - gap * (sizes.size - 1)) / max(1, sizes.size)
            val out = mutableListOf<Box>()
            sizes.forEachIndexed { i, n ->
                val y = r.y + i * (h + gap)
                val w = (r.w - gap * (n - 1)) / n
                for (j in 0 until n) out += Box(r.x + j * (w + gap), y, w, h)
            }
            return out
        }

        fun line(count: Int, r: Box, gap: Float, vertical: Boolean): List<Box> {
            if (count <= 0) return emptyList()
            return if (vertical) {
                val h = (r.h - gap * (count - 1)) / count
                (0 until count).map { Box(r.x, r.y + it * (h + gap), r.w, h) }
            } else {
                val w = (r.w - gap * (count - 1)) / count
                (0 until count).map { Box(r.x + it * (w + gap), r.y, w, r.h) }
            }
        }

        /** Where a filled photo of size (w,h) sits in frame [f]: centred, or shifted to put the faces in the middle. Never leaves a gap. */
        fun placed(w: Float, h: Float, f: Box, focus: Focus?): Box {
            var x = f.x + f.w / 2 - w / 2
            var y = f.y + f.h / 2 - h / 2
            if (focus != null) {
                x = min(f.x, max(f.right - w, f.x + f.w / 2 - focus.x * w))
                y = min(f.y, max(f.bottom - h, f.y + f.h / 2 - focus.y * h))
            }
            return Box(x, y, w, h)
        }

        /** The finished collage. [gapRatio] and [cornerRatio] are fractions of the canvas's short side. */
        fun render(images: List<Bitmap>, layout: CollageLayout, cw: Int, ch: Int, gapRatio: Float, cornerRatio: Float,
                   background: Int, focus: List<Focus?>? = null, footer: String? = null): Bitmap {
            val short = min(cw, ch).toFloat()
            val gap = (short * gapRatio).roundToInt().toFloat()
            val corner = short * cornerRatio
            val band = if (footer == null) 0f else (short * 0.085f).roundToInt().toFloat()
            val frames = layout.frames(images.size, cw.toFloat(), ch - band, gap)
            val out = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            c.drawColor(background)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            images.zip(frames).forEachIndexed { i, (img, f) ->
                c.save()
                val r = min(corner, min(f.w, f.h) / 2)
                c.clipPath(Path().apply { addRoundRect(RectF(f.x, f.y, f.right, f.bottom), r, r, Path.Direction.CW) })
                val k = max(f.w / max(img.width, 1), f.h / max(img.height, 1))
                val p = placed(img.width * k, img.height * k, f, focus?.getOrNull(i))
                c.drawBitmap(img, Rect(0, 0, img.width, img.height), RectF(p.x, p.y, p.right, p.bottom), paint)
                c.restore()
            }
            if (footer != null && band > 0f) {
                val lum = (Color.red(background) * 0.299 + Color.green(background) * 0.587 + Color.blue(background) * 0.114) / 255
                val ink = if (lum < 0.5) Color.argb(217, 255, 255, 255) else Color.rgb(51, 51, 51)
                val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ink; textSize = band * 0.42f; textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD); letterSpacing = 0.02f
                }
                var size = tp.textSize
                while (tp.measureText(footer) > cw - gap * 2 && size > 8f) { size -= 1f; tp.textSize = size }
                val y = ch - band / 2 - gap * 0.2f - (tp.descent() + tp.ascent()) / 2
                c.drawText(footer, cw / 2f, y, tp)
            }
            return out
        }
    }
}

/** Where the collage is going, sized as the platforms want it. */
enum class CollageFormat(val title: String, val ratio: String, val w: Int, val h: Int) {
    STORY("Story", "9:16", 1080, 1920), PORTRAIT("Portrait", "4:5", 1080, 1350),
    SQUARE("Square", "1:1", 1080, 1080), WIDE("Wide", "16:9", 1920, 1080)
}
