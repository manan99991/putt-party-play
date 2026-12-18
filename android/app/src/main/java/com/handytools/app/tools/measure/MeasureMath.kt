package com.handytools.app.tools.measure

import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/** A point in metres (y is up, as in ARCore's and ARKit's world). */
data class V3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun div(k: Float) = V3(x / k, y / k, z / k)
    fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length get() = sqrt(dot(this))
    fun norm() = this / length
}

/** Geometry for the tape measure (the iPhone's MeasureMath, ported 14 Dec). Pure. */
object MeasureMath {
    fun distance(a: V3, b: V3) = (a - b).length

    fun pathLength(p: List<V3>) = if (p.size < 2) 0f else p.zipWithNext { a, b -> distance(a, b) }.sum()

    /** Area of a roughly flat 3-D polygon (Newell's method). */
    fun polygonArea(p: List<V3>): Float {
        if (p.size < 3) return 0f
        var nx = 0f; var ny = 0f; var nz = 0f
        for (i in p.indices) {
            val a = p[i]; val b = p[(i + 1) % p.size]
            nx += (a.y - b.y) * (a.z + b.z); ny += (a.z - b.z) * (a.x + b.x); nz += (a.x - b.x) * (a.y + b.y)
        }
        return sqrt(nx * nx + ny * ny + nz * nz) / 2
    }

    fun height(base: V3, top: V3) = abs(top.y - base.y)

    fun length(m: Float, metric: Boolean): String {
        if (metric) return if (m < 1) String.format(Locale.US, "%.1f cm", m * 100) else String.format(Locale.US, "%.2f m", m)
        val inches = m * 39.3701
        if (inches < 12) return String.format(Locale.US, "%.1f in", inches)
        val ft = (inches / 12).toInt(); val rem = inches - ft * 12
        return String.format(Locale.US, "%d′ %.1f″", ft, rem)
    }
    fun area(m2: Float, metric: Boolean) = if (metric) String.format(Locale.US, "%.2f m²", m2) else String.format(Locale.US, "%.1f sq ft", m2 * 10.7639)

    data class Rect(val width: Float, val height: Float, val area: Float)
    /** A wall, window or door from two opposite corners: width along the floor, height straight up. */
    fun rectangle(a: V3, b: V3): Rect { val w = hypot(b.x - a.x, b.z - a.z); val h = abs(b.y - a.y); return Rect(w, h, w * h) }
    fun rectangleCorners(a: V3, b: V3) = listOf(a, V3(b.x, a.y, b.z), b, V3(a.x, b.y, a.z))

    data class Plane(val normal: V3, val centre: V3, val offBy: Float)
    fun plane(p: List<V3>): Plane {
        val c = p.fold(V3(0f, 0f, 0f)) { s, v -> s + v } / max(1, p.size).toFloat()
        var n = V3(0f, 0f, 0f)
        for (i in p.indices) n += (p[i] - c).cross(p[(i + 1) % p.size] - c)
        n = if (n.length < 1e-6f) V3(0f, 1f, 0f) else n.norm()
        return Plane(n, c, p.maxOfOrNull { abs((it - c).dot(n)) } ?: 0f)
    }

    fun flatten(p: List<V3>, n: V3, c: V3): List<Pair<Float, Float>> {
        val helper = if (abs(n.y) < 0.9f) V3(0f, 1f, 0f) else V3(1f, 0f, 0f)
        val u = helper.cross(n).norm(); val v = n.cross(u)
        return p.map { (it - c).dot(u) to (it - c).dot(v) }
    }

    /** True when two edges cross (corners tapped out of order make a bow-tie). */
    fun crosses(q: List<Pair<Float, Float>>): Boolean {
        val n = q.size
        if (n < 4) return false
        fun ccw(a: Pair<Float, Float>, b: Pair<Float, Float>, c: Pair<Float, Float>) = (b.first - a.first) * (c.second - a.second) - (b.second - a.second) * (c.first - a.first)
        for (i in 0 until n) {
            val a = q[i]; val b = q[(i + 1) % n]
            for (j in (i + 2) until (i + n - 1)) {
                val c = q[j % n]; val d = q[(j + 1) % n]
                if (ccw(a, b, c) * ccw(a, b, d) < 0 && ccw(c, d, a) * ccw(c, d, b) < 0) return true
            }
        }
        return false
    }

    data class Surface(val area: Float, val perimeter: Float, val points: List<V3>, val reordered: Boolean, val flat: Boolean)
    /** A floor or table (or a wall) from its corners: put back in order if tapped out of order, and flat or not. */
    fun surface(p: List<V3>): Surface {
        if (p.size < 3) return Surface(0f, pathLength(p), p, false, true)
        val pl = plane(p)
        val q = flatten(p, pl.normal, pl.centre)
        var ordered = p; var reordered = false
        if (crosses(q)) { ordered = q.indices.sortedBy { atan2(q[it].second, q[it].first) }.map { p[it] }; reordered = true }
        val per = pathLength(ordered + ordered[0])
        val flat = pl.offBy <= max(0.04f, per / ordered.size * 0.02f)
        return Surface(polygonArea(ordered), per, ordered, reordered, flat)
    }

    fun spare(space: Float, item: Float) = space - item
    /** The tightest side: room to spare (positive) or how much too big (negative). */
    fun worstGap(space: Float, spaceH: Float?, w: Float, h: Float?): Float {
        var gap = spare(space, w)
        if (spaceH != null && h != null) gap = minOf(gap, spare(spaceH, h))
        return gap
    }

    // ---------------------------------------------------------------- a photo with something of known size in it

    /** Things of a known size people have on them, for measuring from a photo when the phone can't do AR. */
    val references = listOf("A bank card (long side)" to 0.08560f, "A bank card (short side)" to 0.05398f, "A sheet of A4 (long side)" to 0.297f,
        "A sheet of US Letter (long side)" to 0.2794f, "A 1 € coin" to 0.02325f, "A US quarter" to 0.02426f)

    /**
     * Length from a photo: the reference object's two ends and the thing's two ends, tapped on the photo (pixels),
     * and the reference's real length. Right when both lie flat at the same distance from the camera.
     */
    fun fromPhoto(refA: Pair<Float, Float>, refB: Pair<Float, Float>, refMetres: Float, a: Pair<Float, Float>, b: Pair<Float, Float>): Float? {
        val ref = hypot(refB.first - refA.first, refB.second - refA.second)
        if (ref < 4f) return null
        return hypot(b.first - a.first, b.second - a.second) / ref * refMetres
    }
}

/** What to buy after measuring a floor (the iPhone's RoomMath). Pure. */
object RoomMath {
    data class Needs(val wallArea: Double, val paintLitres: Double, val paintCans: Int, val flooring: Double, val tiles: Int)
    const val COVERAGE_PER_LITRE = 10.0
    const val DOOR_AREA = 1.9
    const val WINDOW_AREA = 1.5
    const val WASTE = 1.10
    const val LITRES_PER_GALLON = 3.785

    fun needs(floorArea: Double, perimeter: Double, ceiling: Double, doors: Int, windows: Int, coats: Int = 2, tileSide: Double = 0.30, metric: Boolean): Needs {
        val walls = maxOf(0.0, perimeter * ceiling - doors * DOOR_AREA - windows * WINDOW_AREA)
        val litres = walls * maxOf(1, coats) / COVERAGE_PER_LITRE
        val can = if (metric) 2.5 else LITRES_PER_GALLON
        val cans = if (litres <= 0) 0 else ceil(litres / can - 1e-9).toInt()
        val tile = maxOf(0.01, tileSide * tileSide)
        val tiles = if (floorArea <= 0) 0 else ceil(floorArea * WASTE / tile - 1e-9).toInt()
        return Needs(walls, litres, cans, floorArea * WASTE, tiles)
    }

    fun paintText(n: Needs, metric: Boolean) = if (metric) String.format(Locale.US, "%.1f L", n.paintLitres) + " · ${n.paintCans} × 2.5 L"
        else String.format(Locale.US, "%.1f gal", n.paintLitres / LITRES_PER_GALLON) + " · ${n.paintCans} × 1 gal"
}

/** The measuring steps, in plain words, and what each job reads out (the iPhone's MeasureARView wording). Pure. */
object MeasureFlow {
    enum class Job(val title: String, val line: String, val icon: String) {
        LENGTH("Length", "A sofa, a table, a gap", "📏"), WALL("Wall or window", "Paint, wallpaper, blinds", "🪟"),
        FLOOR("Floor or table", "Flooring, a rug, tiles", "⬜"), HEIGHT("Height", "A TV, a shelf, the ceiling", "↕️")
    }

    /** Which step it is (or null) and what to do now. */
    fun step(j: Job, n: Int, hasSurface: Boolean, closed: Boolean): Pair<String?, String> {
        if (!hasSurface && n == 0) return null to "Move the phone slowly, pointing at the floor or the wall, until the dot turns green."
        return when (j) {
            Job.LENGTH -> when (n) { 0 -> "STEP 1 OF 2" to "Put the circle on one end and tap."; 1 -> "STEP 2 OF 2" to "Move to the other end — the length updates live — and tap."
                else -> "DONE" to "Measured. Tap again to add another length, or check it below." }
            Job.WALL -> when (n) { 0 -> "STEP 1 OF 2" to "Tap the bottom-left corner of the wall, window or door."; 1 -> "STEP 2 OF 2" to "Now tap the opposite corner, top-right."
                else -> "DONE" to "Width, height and area are below. Start over to measure another." }
            Job.FLOOR -> when {
                closed -> "DONE" to "Area and what to buy are below."
                n == 0 -> "CORNER 1" to "Tap the first corner of the floor or table."
                n < 3 -> "CORNER ${n + 1}" to "Go round the edge and tap the next corner."
                else -> "CORNER ${n + 1}" to "Tap the next corner, or tap the first corner again (or Finish) to close the shape."
            }
            Job.HEIGHT -> when (n) { 0 -> "STEP 1 OF 2" to "Tap the floor right below what you're measuring."; 1 -> "STEP 2 OF 2" to "Aim at the top — the height updates live — and tap."
                else -> "DONE" to "Height is below." }
        }
    }

    fun placeLabel(j: Job, n: Int) = when (j) {
        Job.LENGTH -> if (n == 0) "Set this end" else "Set the other end"
        Job.WALL -> if (n == 0) "Set first corner" else "Set opposite corner"
        Job.FLOOR -> "Add corner"
        Job.HEIGHT -> if (n == 0) "Set the floor" else "Set the top"
    }

    /** The job is finished taking points (more taps start over or, for a length, add another). */
    fun done(j: Job, n: Int, closed: Boolean) = when (j) { Job.LENGTH -> false; Job.WALL, Job.HEIGHT -> n >= 2; Job.FLOOR -> closed }

    /** The big number on screen, live while aiming ([cursor] is where the circle is). */
    fun readout(j: Job, p: List<V3>, cursor: V3?, closed: Boolean, metric: Boolean): String? {
        val n = p.size
        fun len(m: Float) = MeasureMath.length(m, metric)
        return when (j) {
            Job.LENGTH -> when { n == 1 && cursor != null -> len(MeasureMath.distance(p[0], cursor)); n >= 2 -> len(MeasureMath.pathLength(p)); else -> null }
            Job.WALL -> when { n >= 2 -> MeasureMath.rectangle(p[0], p[1]).let { "${len(it.width)} × ${len(it.height)}" }
                n == 1 && cursor != null -> MeasureMath.rectangle(p[0], cursor).let { "${len(it.width)} × ${len(it.height)}" }; else -> null }
            Job.FLOOR -> if (n >= 3) MeasureMath.area(MeasureMath.surface(p).area, metric) else if (n >= 1 && cursor != null && !closed) len(MeasureMath.distance(p.last(), cursor)) else null
            Job.HEIGHT -> when { n >= 2 -> len(MeasureMath.height(p[0], p[1])); n == 1 && cursor != null -> len(MeasureMath.height(p[0], cursor)); else -> null }
        }
    }

    /** One line to copy, share or save. Words are translated by the caller's [t]. */
    fun summary(j: Job, p: List<V3>, metric: Boolean, t: (String) -> String = { it }): String {
        fun len(m: Float) = MeasureMath.length(m, metric)
        return when (j) {
            Job.LENGTH -> if (p.size < 2) "" else t("Length") + ": " + p.zipWithNext { a, b -> len(MeasureMath.distance(a, b)) }.joinToString(" + ") + if (p.size > 2) " = " + len(MeasureMath.pathLength(p)) else ""
            Job.WALL -> if (p.size < 2) "" else MeasureMath.rectangle(p[0], p[1]).let { "${t("Width")} ${len(it.width)} × ${t("height")} ${len(it.height)} = ${MeasureMath.area(it.area, metric)}" }
            Job.FLOOR -> MeasureMath.surface(p).let { "${t("Area")} ${MeasureMath.area(it.area, metric)}, ${t("edge all round")} ${len(it.perimeter)}" }
            Job.HEIGHT -> if (p.size < 2) "" else "${t("Height")} ${len(MeasureMath.height(p[0], p[1]))}"
        }
    }

    /** A floor closes when a new corner lands within 15 cm of the first one (after 3 corners). */
    fun closes(p: List<V3>, next: V3) = p.size >= 3 && MeasureMath.distance(p[0], next) < 0.15f
}
