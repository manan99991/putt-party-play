package com.handytools.app.tools

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * The words of a photo in the order a person reads them. The phone's reader hands back blocks, and a wide space inside a
 * line is enough for it to make two: "Your water bill of" and "$84.20 is due on January 12" came back three lines apart.
 * Pieces that stand on one line are put back on it, left to right; two real columns (a newsletter) stay two, left one first.
 */
object ReadingOrder {
    /** A piece of a line and where it stands: its left and right edge, its middle, its height. */
    data class Piece(val text: String, val left: Float, val right: Float, val y: Float, val height: Float)

    fun read(pieces: List<Piece>): String {
        val all = pieces.filter { it.text.isNotBlank() }
        if (all.size < 2) return all.joinToString("\n") { it.text.trim() }
        columns(all)?.let { (a, b) -> return read(a) + "\n" + read(b) }
        return rows(all).joinToString("\n") { r -> r.joinToString(" ") { it.text.trim() } }
    }

    private fun rows(all: List<Piece>): List<List<Piece>> {
        val out = ArrayList<ArrayList<Piece>>()
        for (p in all.sortedBy { it.y }) {
            val r = out.lastOrNull()?.takeIf { row -> abs(row.map { it.y }.average() - p.y) < 0.5 * minOf(p.height, row.minOf { it.height }) && row.none { it.left < p.right - p.height / 2 && p.left < it.right - p.height / 2 } }
            if (r != null) r += p else out += arrayListOf(p)
        }
        return out.map { r -> r.sortedBy { it.left } }
    }

    /** Two columns of running text: an empty lane from top to bottom, with at least four long lines on each side. Names and prices are not that. */
    private fun columns(all: List<Piece>): Pair<List<Piece>, List<Piece>>? {
        if (all.size < 8) return null
        val high = all.map { it.height }.sorted()[all.size / 2]
        val s = all.sortedBy { it.left }; var end = s[0].right; var at = -1; var widest = 0f
        for (i in 1 until s.size) { val gap = s[i].left - end; if (gap > widest) { widest = gap; at = i }; end = maxOf(end, s[i].right) }
        if (at < 0 || widest < high) return null
        val a = s.take(at); val b = s.drop(at)
        fun running(l: List<Piece>) = l.count { it.text.trim().count { c -> c == ' ' } >= 3 } >= 4 && l.map { it.text.length }.average() >= 18
        return if (running(a) && running(b)) a to b else null
    }

    fun of(t: Text): String = pieces(t).let { if (it.size < 2) t.text.trim() else read(it) }

    /** How crooked the photo is, in degrees: the middle one of the longest lines' own slopes. */
    fun tilt(t: Text): Double = Math.toDegrees(slope(t.textBlocks.flatMap { it.lines }.filter { it.boundingBox != null && it.text.isNotBlank() }))
    private fun slope(lines: List<Text.Line>): Double {
        val slopes = lines.sortedByDescending { (it.boundingBox ?: android.graphics.Rect()).width() }.take(9).mapNotNull { l -> l.cornerPoints?.takeIf { it.size == 4 }?.let { atan2((it[1].y - it[0].y).toDouble(), (it[1].x - it[0].x).toDouble()) } }.sorted()
        return slopes.getOrNull(slopes.size / 2) ?: 0.0
    }
    /** Every line with where it stands, the photo's tilt taken out. */
    fun pieces(t: Text): List<Piece> {
        val lines = t.textBlocks.flatMap { it.lines }.filter { it.boundingBox != null && it.text.isNotBlank() }
        val a = -slope(lines); val c = cos(a).toFloat(); val s = sin(a).toFloat()
        return lines.map { l ->
            val b = (l.boundingBox ?: android.graphics.Rect()); val q = l.cornerPoints?.takeIf { it.size == 4 }
            if (q == null) Piece(l.text, b.left.toFloat(), b.right.toFloat(), b.exactCenterY(), b.height().toFloat().coerceAtLeast(1f))
            else {
                val xs = q.map { it.x * c - it.y * s }; val ys = q.map { it.x * s + it.y * c }
                Piece(l.text, xs.min(), xs.max(), ys.average().toFloat(), (ys.max() - ys.min()).coerceAtLeast(1f))
            }
        }
    }

    suspend fun piecesOf(b: Bitmap): List<Piece> {
        val r = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try { pieces(r.process(InputImage.fromBitmap(b, 0)).await()) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { emptyList() } finally { r.close() }
    }

    /** Reads [b] on the phone; "" when there's nothing to read or it can't. */
    suspend fun of(b: Bitmap): String {
        val r = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try { of(r.process(InputImage.fromBitmap(b, 0)).await()) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { "" } finally { r.close() }
    }
}
