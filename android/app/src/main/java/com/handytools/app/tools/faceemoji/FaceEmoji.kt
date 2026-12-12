package com.handytools.app.tools.faceemoji

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import java.util.UUID
import kotlin.math.max

/** One face covered by an emoji (or left showing). Normalised 0…1, top-left origin. */
data class FaceCover(val x: Float, val y: Float, val w: Float, val h: Float, val emoji: String?, val manual: Boolean = false,
                     val id: String = UUID.randomUUID().toString())

/**
 * Face Emoji (the iPhone's FaceEmoji, ported 12 Dec): every face in a photo can get an emoji, and you decide which.
 * Pure state rules here (tested), drawing below.
 */
object FaceEmoji {
    val palette = listOf("😀", "😎", "🥳", "😇", "🤡", "🐶", "🐱", "🦄", "👽", "🤖", "🙈", "⭐️", "❤️", "🌸")

    /** A tap on a face: showing → covered; covered with another emoji → this one; covered with this one → uncovered
     *  (a face added by hand is removed instead). */
    fun tap(covers: List<FaceCover>, id: String, current: String): List<FaceCover> {
        val i = covers.indexOfFirst { it.id == id }
        if (i < 0) return covers
        val c = covers[i]
        return when {
            c.emoji == null || c.emoji != current -> covers.toMutableList().also { it[i] = c.copy(emoji = current) }
            c.manual -> covers.filterIndexed { j, _ -> j != i }
            else -> covers.toMutableList().also { it[i] = c.copy(emoji = null) }
        }
    }

    /** An emoji from the row: the picked face takes it, or every covered face (all of them when none is covered yet). */
    fun choose(covers: List<FaceCover>, focused: String?, e: String): List<FaceCover> {
        val f = covers.indexOfFirst { it.id == focused && it.emoji != null }
        if (f >= 0) return covers.toMutableList().also { it[f] = it[f].copy(emoji = e) }
        val anyCovered = covers.any { it.emoji != null }
        return covers.map { if (it.emoji != null || !anyCovered) it.copy(emoji = e) else it }
    }

    /** A face added by tapping at (px,py): sized like the faces the phone found (or a fifth of the width). */
    fun add(covers: List<FaceCover>, px: Float, py: Float, aspect: Float, emoji: String): List<FaceCover> {
        val sizes = covers.filter { !it.manual }.map { it.w }.sorted()
        val w = if (sizes.isEmpty()) 0.18f else sizes[sizes.size / 2]
        val h = w * aspect
        return covers + FaceCover(px - w / 2, py - h / 2, w, h, emoji, manual = true)
    }

    /** The covers drawn over the photo at full size. [scale] grows every emoji (1 = just covers the face). */
    fun render(src: Bitmap, covers: List<FaceCover>, scale: Float): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        covers.forEach { f ->
            val e = f.emoji ?: return@forEach
            val w = f.w * out.width; val h = f.h * out.height
            p.textSize = max(w, h) * 1.2f * scale
            val cx = (f.x + f.w / 2) * out.width; val cy = (f.y + f.h / 2) * out.height
            c.drawText(e, cx, cy - (p.descent() + p.ascent()) / 2, p)
        }
        return out
    }
}
