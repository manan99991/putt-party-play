package com.handytools.app.tools.animate

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.handytools.app.tools.animate.AnimatePlan.Phase
import com.handytools.app.tools.animate.AnimatePlan.Style
import com.handytools.app.tools.animate.GlStage.Item
import com.handytools.app.tools.animate.GlStage.Mat
import kotlin.math.*

/**
 * Animate's real 3D styles on Android — the same scenes as the iPhone (ios/HandyTools/Engines/Animate3D.swift): a
 * solid cube turning on a glossy floor, a block of paper with each page curling over on a wooden table, a thick card
 * flipping over, double doors swinging open, a ring of photos turning, and Polaroid prints dropping onto a table.
 */
class Stage3D(private val style: Style, private val photos: List<Bitmap>, private val gl: GlStage) {
    private val n get() = photos.size
    private val w = gl.width; private val h = gl.height
    private val frameAspect = w.toFloat() / h

    private val aspect: Float by lazy {
        val a = photos.take(12).map { it.width.toFloat() / max(1, it.height) }.sorted()
        if (a.isEmpty()) 0.75f else a[a.size / 2]
    }

    init { build() }

    fun draw(frame: Int, tl: AnimatePlan.Timeline) {
        val t = frame.toDouble() / tl.fps
        val p = AnimatePlan.phase(frame, tl)
        gl.items.clear()
        gl.exposure = 1f
        when (style) {
            Style.CUBE -> cube(p, t)
            Style.CARD_FLIP -> cardFlip(p, t)
            Style.DOORS -> doors(p, t)
            Style.CAROUSEL -> carousel(p, t)
            Style.POLAROID -> polaroids(p, t, tl)
            Style.PAGE_TURN -> album(p, t)
            Style.SHATTER -> shatter(p, t)
            Style.FILM_STRIP -> film(p, t)
            Style.FOLD -> fold(p, t)
            Style.PIXELATE -> tiles(p, t, 7, false)
            Style.BLINDS -> tiles(p, t, 9, true)
            Style.KEN_BURNS, Style.CROSSFADE, Style.LIGHT_LEAK -> photo3D(frame, tl)
            Style.RIPPLE, Style.SWIRL, Style.IRIS, Style.HEART, Style.DUST, Style.GLITCH -> surfaceSheet(p, t)
            Style.COPY_MACHINE -> scanner(p, t)
            Style.WHOOSH, Style.ZOOM_PULSE -> tunnel(p, t)
            Style.SLIDE -> slide(p, t)
            else -> flipbook(p, t)
        }
        gl.render()
    }

    private fun build() {
        when (style) {
            Style.CUBE, Style.CARD_FLIP, Style.DOORS, Style.CAROUSEL, Style.SHATTER, Style.FILM_STRIP, Style.FOLD,
            Style.PIXELATE, Style.BLINDS, Style.SLIDE, Style.RIPPLE, Style.SWIRL, Style.IRIS, Style.HEART, Style.DUST, Style.GLITCH, Style.COPY_MACHINE -> studio()
            Style.WHOOSH, Style.ZOOM_PULSE -> { studio(); gl.floorMat = null; gl.bgTop = floatArrayOf(0.02f, 0.02f, 0.04f); gl.bgBottom = floatArrayOf(0.01f, 0.01f, 0.02f); gl.fovDeg = 40f }
            Style.KEN_BURNS, Style.CROSSFADE, Style.LIGHT_LEAK -> { gl.floorMat = null; gl.bgTop = floatArrayOf(0f, 0f, 0f); gl.bgBottom = floatArrayOf(0f, 0f, 0f); gl.fovDeg = 34f; gl.vignette = 0.3f }
            else -> table()
        }
    }

    // MARK: shared

    private fun idx(j: Int) = ((j % max(1, n)) + n) % max(1, n)

    /** A photo cover-cropped to `ratio` (width/height), optionally on a paper margin; uploaded once. */
    private fun photo(j: Int, ratio: Float, long: Int = 1100, paper: Boolean = false): Int {
        val k = idx(j)
        return gl.texture("p$k-$ratio-$paper") {
            val ow = if (ratio >= 1) long else (long * ratio).toInt()
            val oh = if (ratio >= 1) (long / ratio).toInt() else long
            val out = Bitmap.createBitmap(max(2, ow), max(2, oh), Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            var r = RectF(0f, 0f, ow.toFloat(), oh.toFloat())
            if (paper) { c.drawColor(rgb(0.965f, 0.955f, 0.93f)); val m = ow * 0.055f; r = RectF(m, m, ow - m, oh - m) }
            coverInto(c, photos[k], r)
            out
        }
    }

    private fun coverInto(c: Canvas, src: Bitmap, r: RectF) {
        val s = max(r.width() / src.width, r.height() / src.height)
        val dw = src.width * s; val dh = src.height * s
        c.save(); c.clipRect(r)
        c.drawBitmap(src, null, RectF(r.centerX() - dw / 2, r.centerY() - dh * 0.47f, r.centerX() + dw / 2, r.centerY() + dh * 0.53f), Paint(Paint.FILTER_BITMAP_FLAG))
        c.restore()
    }

    private fun color(r: Float, g: Float, b: Float, rough: Float = 0.5f) = Mat(color = floatArrayOf(r, g, b, 1f), rough = rough)

    /** A box as six faces with their own materials (front, right, back, left, top, bottom). */
    private fun box(wd: Float, ht: Float, dp: Float, mats: List<Mat>, model: FloatArray) {
        for (f in 0 until 6) gl.items.add(Item(faces.getOrPut("$f/$wd/$ht/$dp") { GlStage.boxFace(f, wd, ht, dp) }, mats[f], model))
    }

    private val faces = HashMap<String, GlStage.Mesh>()
    private val paperEdge = color(0.95f, 0.94f, 0.91f, 0.6f)

    /** A photo printed on a stiff card: real thickness, paper edges, the photo on the front (and `back` on the back). */
    private fun slab(j: Int, cw: Float, ch: Float, thick: Float, model: FloatArray, back: Int? = null, border: Boolean = false) {
        val front = Mat(tex = if (border) polaroidPrint(j, cw, ch) else photo(j, cw / ch), rough = 0.45f)
        val backM = back?.let { Mat(tex = photo(it, cw / ch), rough = 0.45f) } ?: paperEdge
        box(cw, ch, thick, listOf(front, paperEdge, backM, paperEdge, paperEdge, paperEdge), model)
    }

    // MARK: studio — a dark room with a glossy floor, a warm key light with soft shadows and a cool rim

    private fun studio() {
        gl.floorMat = color(0.06f, 0.06f, 0.065f, 0.3f)
        gl.floorReflect = 0.22f
        gl.bgTop = floatArrayOf(0.09f, 0.10f, 0.15f); gl.bgBottom = floatArrayOf(0.02f, 0.02f, 0.02f)
        gl.skyTop = floatArrayOf(0.5f, 0.5f, 0.52f); gl.skyBottom = floatArrayOf(0.06f, 0.06f, 0.07f)
        gl.keyPos = floatArrayOf(-2.3f, 4.5f, 3.3f); gl.keyAt = floatArrayOf(0f, 0.7f, 0f)
        gl.keyColor = floatArrayOf(1f, 0.95f, 0.88f); gl.keyPower = 3.0f
        gl.rimPos = floatArrayOf(2.9f, 2.1f, -2.4f); gl.rimColor = floatArrayOf(0.5f, 0.66f, 1f); gl.rimPower = 0.8f
        gl.fovDeg = 34f
    }

    private fun table() {
        gl.floorMat = null
        gl.bgTop = floatArrayOf(0.35f, 0.24f, 0.16f); gl.bgBottom = floatArrayOf(0.25f, 0.17f, 0.11f)
        gl.skyTop = floatArrayOf(0.42f, 0.40f, 0.38f); gl.skyBottom = floatArrayOf(0.16f, 0.12f, 0.08f)
        // Key light from the front right: the page standing up mid-turn is lit on the side the camera sees.
        gl.keyPos = if (style == Style.FLIPBOOK) floatArrayOf(1.3f, 3.4f, 2.2f) else floatArrayOf(-1.6f, 3.8f, 1.5f)
        gl.keyAt = if (style == Style.FLIPBOOK) floatArrayOf(-0.1f, 0f, 0f) else floatArrayOf(0f, 0f, 0f)
        gl.keyColor = floatArrayOf(1f, 0.95f, 0.86f); gl.keyPower = 2.8f
        gl.rimPos = floatArrayOf(-2.2f, 1.6f, 0.8f); gl.rimColor = floatArrayOf(1f, 0.92f, 0.82f); gl.rimPower = 0.45f
        gl.fovDeg = if (style == Style.POLAROID) 40f else 38f
    }

    private fun woodTable(size: Float, repeat: Float) {
        val tex = gl.texture("wood", repeat = true) { wood() }
        gl.items.add(Item(GlStage.plane(size, size), Mat(tex = tex, rough = 0.55f, uv = floatArrayOf(repeat, repeat, 0f, 0f), castsShadow = false), M.model(0f, 0f, 0f)))
    }

    // MARK: cube

    private fun cube(p: Phase, t: Double) {
        val a = min(1.6f, max(0.6f, aspect)); val ch = 1.6f; val cw = ch * a
        val k = p.k
        val turn = if (p is Phase.Move) AnimatePlan.ease(p.v) else 0.0
        // Photo k sits on side k%4; a quarter turn brings side k+1 round to the front.
        val mats = MutableList(6) { color(0.92f, 0.92f, 0.92f, 0.38f) }
        for (d in 0 until 4) mats[(k + d) % 4] = Mat(tex = photo(min(n - 1, k + d), cw / ch), rough = 0.38f)
        val swing = sin(t * 0.9) * 0.06
        val hop = sin(PI * turn)
        val model = M.model(0f, (ch / 2 + 0.02 + 0.12 * hop).toFloat(), 0f,
            rx = (-0.05 - 0.10 * hop).toFloat(), ry = (-(k + turn) * PI / 2 + swing).toFloat())
        box(cw, ch, cw, mats, model)
        // The camera pulls back and rises mid-turn so the whole block, edges and top, reads as solid.
        val dist = 4.2 + 0.7 * hop
        val orbit = 0.18 * sin(t * 0.35)
        val fit = max(1.0, (cw * 1.25) / max(0.4, (frameAspect * ch).toDouble()))
        val r = dist * max(1.0, fit * 0.85)
        gl.lookAt(floatArrayOf((r * sin(orbit)).toFloat(), (1.25 + 0.45 * hop).toFloat(), (r * cos(orbit)).toFloat()), floatArrayOf(0f, ch * 0.5f, 0f))
    }

    // MARK: cards

    private val cardSize get() = min(1.6f, max(0.6f, aspect)).let { Pair(1.6f * it, 1.6f) }

    private fun frameCamera(ch: Float, cw: Float, extra: Double, t: Double) {
        val vfov = Math.toRadians(34.0)
        val needH = ch / 0.78; val needW = cw / 0.80 / frameAspect
        val dist = max(needH, needW) / 2 / tan(vfov / 2) + extra
        val orbit = 0.10 * sin(t * 0.4)
        gl.lookAt(floatArrayOf((dist * sin(orbit)).toFloat(), ch / 2 + 0.25f, (dist * cos(orbit)).toFloat()), floatArrayOf(0f, ch / 2 + 0.05f, 0f))
    }

    private fun cardFlip(p: Phase, t: Double) {
        val (cw, ch) = cardSize
        val v = (p as? Phase.Move)?.v ?: 0.0
        val e = AnimatePlan.ease(v); val lift = sin(PI * v)
        // One card, the next photo printed on its back: it lifts toward you, turns over in the air, and settles.
        val model = M.model(0f, (ch / 2 + 0.02 + 0.25 * lift).toFloat(), (0.45 * lift).toFloat(),
            rx = (-0.12 * lift).toFloat(), ry = (PI * e + 0.05 * sin(t * 0.8)).toFloat(), rz = (0.06 * lift).toFloat())
        slab(p.k, cw, ch, 0.03f, model, back = min(n - 1, p.k + 1))
        frameCamera(ch, cw, 0.6 * lift, t)
    }

    private fun doors(p: Phase, t: Double) {
        val (cw, ch) = cardSize
        val v = (p as? Phase.Move)?.v ?: 0.0
        val e = AnimatePlan.ease(v)
        // The next photo waits a step behind; the current one is two doors that swing open toward you.
        slab(min(n - 1, p.k + 1), cw, ch, 0.03f, M.model(0f, ch / 2 + 0.02f, (-0.35 + 0.35 * e).toFloat()))
        val tex = photo(p.k, cw / ch)
        val edge = color(0.93f, 0.93f, 0.93f)
        for (side in intArrayOf(-1, 1)) {
            val face = Mat(tex = tex, rough = 0.45f, uv = floatArrayOf(0.5f, 1f, if (side < 0) 0f else 0.5f, 0f))
            val hinge = M.model(side * cw / 2, ch / 2 + 0.02f, 0.02f, ry = (side * e * 1.9).toFloat())
            val leaf = M.mul(hinge, M.model(-side * cw / 4, 0f, 0f))
            box(cw / 2, ch, 0.03f, listOf(face, edge, edge, edge, edge, edge), leaf)
        }
        frameCamera(ch, cw, 0.3 * sin(PI * v), t)
    }

    private fun carousel(p: Phase, t: Double) {
        val (cw, ch) = cardSize
        val ringN = max(3, n)
        val r = (cw * 0.62 / sin(PI / ringN)).toFloat() + 0.2f
        val e = (p as? Phase.Move)?.let { AnimatePlan.ease(it.v) } ?: 0.0
        val ring = M.model(0f, 0f, 0f, ry = (-(p.k + e) * 2 * PI / ringN).toFloat())
        for (j in 0 until n) {
            val a = (j * 2 * PI / ringN).toFloat()
            slab(j, cw * 0.9f, ch * 0.9f, 0.025f, M.mul(ring, M.model(r * sin(a), ch * 0.45f + 0.05f, r * cos(a), ry = a)), back = (j + n / 2) % n)
        }
        val vfov = Math.toRadians(34.0)
        val dist = r + max(ch / 0.7, cw / 0.75 / frameAspect) / 2 / tan(vfov / 2)
        gl.lookAt(floatArrayOf((0.15 * sin(t * 0.3)).toFloat(), ch * 0.6f + 0.35f, dist.toFloat()), floatArrayOf(0f, ch * 0.42f, r))
    }

    // MARK: Polaroid stack

    private fun polaroidPrint(j: Int, pw: Float, ph: Float): Int = gl.texture("pol${idx(j)}") {
        val sw = 900; val sh = (900 * ph / pw).toInt()
        val out = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); c.drawColor(rgb(0.97f, 0.96f, 0.94f))
        coverInto(c, photos[idx(j)], RectF(sw * 0.06f, sw * 0.06f, sw * 0.94f, sh - sw * 0.24f))
        out
    }

    private fun polaroids(p: Phase, t: Double, tl: AnimatePlan.Timeline) {
        woodTable(12f, 2.5f)
        val pw = 1.0f; val ph = 1.0f / 0.82f
        val seg = tl.hold + tl.trans
        fun frac(x: Double) = x - floor(x)
        val current = if (p is Phase.Move) p.k + 1 else p.k
        for (j in 0..min(n - 1, current)) {
            val start = j * seg - (if (j > 0) tl.trans else 0.0)
            val fall = min(1.0, max(0.0, (t - start) / 0.55))
            val land = 1 - (1 - fall).pow(3)
            val sx = (frac(sin(j * 12.9898) * 43758.5453) * 2 - 1).toFloat()
            val sz = (frac(sin(j * 78.233) * 12345.678) * 2 - 1).toFloat()
            val up = (1 - land).toFloat(); val side = if (j % 2 == 0) 1f else -1f
            val x = 0.28f * sx * land.toFloat() + 0.9f * up * side; val z = 0.22f * sz * land.toFloat() - 0.3f * up
            val y = (0.006 + 0.012 * j).toFloat() + 1.1f * up
            // Lies flat (face up), spun to its own angle; drops in from the side, tumbling a little, never past the lens.
            val model = M.model(x, y, z, ry = 0.35f * sx - 0.1f + 0.9f * up * side, rx = (-PI / 2).toFloat() + 0.6f * up, rz = 0.35f * up * side)
            slab(j, pw, ph, 0.012f, model, border = true)
        }
        val vfov = Math.toRadians(40.0)
        val need = max(ph / 0.72, pw / 0.78 / frameAspect)
        val dist = need / 2 / tan(vfov / 2)
        val drift = 0.05 * sin(t * 0.5)
        gl.lookAt(floatArrayOf(drift.toFloat(), (dist * 0.93).toFloat(), (dist * 0.36).toFloat()), floatArrayOf(0f, 0f, 0.02f))
    }

    // MARK: Flipbook — a real block of paper on a wooden table, each page curling over

    private val spine get() = if (style == Style.PAGE_TURN) 0f else -0.5f
    private val pageW = 1f
    private val pageD by lazy { pageW / min(1.5f, max(0.62f, aspect)) }

    /** The bent page: angle 0 lies flat on the stack, π lies flat on the left; `curl` bends the free edge more. */
    private fun page(j: Int, angle: Double, curl: Double, y0: Float, back: Int? = null) {
        val segs = 36
        val dw = pageW / segs
        val xs = FloatArray(segs + 1); val ys = FloatArray(segs + 1); val th = FloatArray(segs + 1)
        xs[0] = spine; ys[0] = y0
        for (k in 0 until segs) {
            val u = (k + 0.5) / segs
            val a = (angle + curl * u.pow(1.6)).toFloat()
            th[k] = a; xs[k + 1] = xs[k] + cos(a) * dw; ys[k + 1] = ys[k] + sin(a) * dw
        }
        th[segs] = th[segs - 1]
        val z0 = -pageD / 2; val z1 = pageD / 2
        for (front in booleanArrayOf(true, false)) {
            val s = if (front) 1f else -1f
            val v = FloatArray(segs * 6 * 8); var o = 0
            fun put(k: Int, z: Float) {
                val nx = -sin(th[k]) * s; val ny = cos(th[k]) * s
                val lift = 0.0006f * s
                val u = k.toFloat() / segs
                floatArrayOf(xs[k] + nx * lift, ys[k] + ny * lift, z, nx, ny, 0f, if (front) u else 1 - u, if (z < 0) 0f else 1f).copyInto(v, o); o += 8
            }
            // Front faces up (counter-clockwise seen from above); the back is wound the other way, facing down.
            for (k in 0 until segs) {
                if (front) { put(k, z0); put(k, z1); put(k + 1, z0); put(k + 1, z0); put(k, z1); put(k + 1, z1) }
                else { put(k, z0); put(k + 1, z0); put(k, z1); put(k + 1, z0); put(k + 1, z1); put(k, z1) }
            }
            val mat = (if (front) Mat(tex = photo(j, pageW / pageD, 900, paper = true), rough = 0.85f)
                else back?.let { Mat(tex = photo(it, pageW / pageD, 900, paper = true), rough = 0.85f) } ?: color(0.94f, 0.93f, 0.9f, 0.85f)).also { it.oneSided = true }
            gl.items.add(Item(GlStage.mesh(v), mat, M.model(0f, 0f, 0f)))
        }
    }

    private fun flipbook(p: Phase, t: Double) {
        woodTable(9f, 2f)
        val k = p.k
        val v = (p as? Phase.Move)?.v ?: 0.0
        val left = max(0, n - k)
        val thick = (0.05 + 0.17 * left / max(1, n)).toFloat()
        // The block of paper still to flip, its sides lined sheet by sheet, and the metal clip on the spine.
        val edges = Mat(tex = gl.texture("edges") { pageEdges() }, rough = 0.9f)
        val top = color(0.96f, 0.95f, 0.92f, 0.9f)
        box(pageW, thick, pageD, listOf(edges, edges, edges, edges, top, edges), M.model(spine + pageW / 2, thick / 2, 0f))
        val metal = color(0.12f, 0.12f, 0.13f, 0.35f)
        box(0.06f, thick + 0.06f, pageD + 0.03f, List(6) { metal }, M.model(spine, thick / 2 + 0.01f, 0f))
        val y = thick + 0.001f
        // The next page waits on top; the one turning now curls over it; the last few lie fanned on the left.
        if (k + 1 < n || n == 1) page(min(n - 1, k + 1), 0.0, 0.0, y)
        if (p is Phase.Hold) page(k, 0.0, 0.0, y + 0.0015f)
        for ((i, back) in intArrayOf(3, 2, 1).withIndex()) if (k - back >= 0)
            page(k - back, PI - 0.10 - 0.05 * (2 - i) - 0.03 * sin(t * 2 + i), -0.08, y + 0.002f * (i + 1))
        if (p is Phase.Move) page(k, AnimatePlan.ease(v) * (PI - 0.14), sin(PI * v) * 0.95, y + 0.003f)
        // Camera: close in on the stack from the front, low enough that the block's edges and the curl read as solid.
        val drift = (sin(t * 0.8) * 0.025).toFloat()
        val span = 2 * tan(Math.toRadians(19.0))
        val d = max(1.45 / (span * frameAspect), pageD * 1.45 / span).toFloat()
        val elev = 0.92f
        val target = floatArrayOf(spine + pageW * 0.42f, thick * 0.6f, 0.04f)
        gl.lookAt(floatArrayOf(target[0] + 0.12f + drift, target[1] + d * sin(elev), target[2] + d * cos(elev) + drift), target)
    }


    // MARK: Page turn — an open photo album: a photo on each page of the spread, the page curling over

    private fun album(p: Phase, t: Double) {
        woodTable(9f, 2f)
        val k = p.k; val v = (p as? Phase.Move)?.v ?: 0.0
        val base = 0.03f
        val right = (0.012 + 0.05 * (n - k) / max(1, n)).toFloat()
        val left = (0.012 + 0.05 * k / max(1, n)).toFloat()
        val cover = color(0.30f, 0.09f, 0.08f, 0.55f)
        box(pageW * 2 + 0.1f, 0.03f, pageD + 0.1f, List(6) { cover }, M.model(0f, 0.015f, 0f))
        val edges = Mat(tex = gl.texture("edges") { pageEdges() }, rough = 0.9f)
        val top = color(0.96f, 0.95f, 0.92f, 0.9f)
        box(pageW, right, pageD, listOf(edges, edges, edges, edges, top, edges), M.model(pageW / 2 + 0.005f, base + right / 2, 0f))
        box(pageW, left, pageD, listOf(edges, edges, edges, edges, top, edges), M.model(-pageW / 2 - 0.005f, base + left / 2, 0f))
        // Each page carries its photo on both sides: a turned page shows it on the left, beside the next on the right.
        if (p is Phase.Move && k + 1 < n) page(k + 1, 0.0, 0.0, base + right + 0.001f)
        if (p is Phase.Hold) page(k, 0.0, 0.0, base + right + 0.001f)
        if (k >= 1) page(k - 1, PI - 0.02, 0.0, base + left + 0.001f, back = k - 1)
        if (p is Phase.Move) page(k, AnimatePlan.ease(v) * (PI - 0.03), sin(PI * v) * 0.8, base + max(left, right) + 0.004f, back = k)
        val span = 2 * tan(Math.toRadians(19.0))
        val d = max(2.35 / (span * frameAspect), pageD * 1.35 / span).toFloat()
        val elev = (1.0 + 0.03 * sin(t * 0.5)).toFloat()
        gl.lookAt(floatArrayOf((sin(t * 0.4) * 0.05).toFloat(), base + d * sin(elev), 0.02f + d * cos(elev)), floatArrayOf(0f, base, 0.02f))
    }

    // MARK: Shatter — the photo is a thick pane that breaks into shards which fly apart, the next photo behind it

    private class Shard(val meshes: List<GlStage.Mesh>, val base: FloatArray, val dir: FloatArray, val spin: FloatArray, val delay: Double)
    private var shardsFor = -1
    private var shardList: List<Shard> = emptyList()
    private var shardFront: Mat? = null

    private fun makeShards(k: Int) {
        val (cw, ch) = cardSize
        shardFront = Mat(tex = photo(k, cw / ch), rough = 0.2f)
        var seed = (k + 1).toLong() * 6364136223846793005L
        fun rnd(): Float { seed = seed * 6364136223846793005L + 1442695040888963407L; return ((seed ushr 33) and 0x7fffffff).toFloat() / Int.MAX_VALUE.toFloat() }
        val cols = 6; val rows = 8
        val g = Array(rows + 1) { r -> Array(cols + 1) { c ->
            var x = c.toFloat() / cols; var y = r.toFloat() / rows
            if (c in 1 until cols) x += (rnd() - 0.5f) * 0.7f / cols
            if (r in 1 until rows) y += (rnd() - 0.5f) * 0.7f / rows
            floatArrayOf(x, y)
        } }
        val out = ArrayList<Shard>()
        val ix = 0.52f; val iy = 0.42f
        for (r in 0 until rows) for (c in 0 until cols) {
            val a = g[r][c]; val b = g[r][c + 1]; val cc = g[r + 1][c + 1]; val d = g[r + 1][c]
            val tris = if ((r + c) % 2 == 0) listOf(Triple(a, b, cc), Triple(a, cc, d)) else listOf(Triple(a, b, d), Triple(b, cc, d))
            for ((p0, p1, p2) in tris) {
                val cx = (p0[0] + p1[0] + p2[0]) / 3; val cy = (p0[1] + p1[1] + p2[1]) / 3
                val meshes = shardMeshes(p0, p1, p2, cx, cy, cw, ch, 0.03f)
                val ax = cx - ix; val ay = cy - iy; val dist = sqrt(ax * ax + ay * ay)
                out += Shard(meshes, floatArrayOf((cx - 0.5f) * cw, (0.5f - cy) * ch + ch / 2 + 0.02f, 0.02f),
                    floatArrayOf(ax * 2.2f + (rnd() - 0.5f) * 0.4f, -ay * 2.2f + 0.3f + rnd() * 0.3f, 1.2f + rnd() * 1.4f - dist),
                    floatArrayOf((rnd() - 0.5f) * 6, (rnd() - 0.5f) * 6, (rnd() - 0.5f) * 4), dist * 0.45)
            }
        }
        shardList = out; shardsFor = k
    }

    /** One triangular shard (front with the photo's piece, back, three edges), centred on its centroid. */
    private fun shardMeshes(a: FloatArray, b: FloatArray, c: FloatArray, cx: Float, cy: Float, w: Float, h: Float, thick: Float): List<GlStage.Mesh> {
        val cross = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])
        val tri = if (cross < 0) listOf(a, b, c) else listOf(a, c, b)
        val z = thick / 2
        fun px(q: FloatArray) = (q[0] - cx) * w
        fun py(q: FloatArray) = (cy - q[1]) * h
        val front = FloatArray(24); val back = FloatArray(24)
        tri.forEachIndexed { i, q -> floatArrayOf(px(q), py(q), z, 0f, 0f, 1f, q[0], q[1]).copyInto(front, i * 8) }
        tri.reversed().forEachIndexed { i, q -> floatArrayOf(px(q), py(q), -z, 0f, 0f, -1f, 0f, 0f).copyInto(back, i * 8) }
        val sides = FloatArray(3 * 6 * 8); var o = 0
        for (i in 0 until 3) {
            val q0 = tri[i]; val q1 = tri[(i + 1) % 3]
            var nx = (q1[1] - q0[1]) * h; var ny = (q1[0] - q0[0]) * w
            val l = max(0.0001f, sqrt(nx * nx + ny * ny)); nx /= l; ny /= l
            val v = listOf(floatArrayOf(px(q0), py(q0), z), floatArrayOf(px(q1), py(q1), z), floatArrayOf(px(q1), py(q1), -z), floatArrayOf(px(q0), py(q0), -z))
            for (j in intArrayOf(0, 2, 1, 0, 3, 2)) { floatArrayOf(v[j][0], v[j][1], v[j][2], nx, ny, 0f, 0f, 0f).copyInto(sides, o); o += 8 }
        }
        return listOf(GlStage.mesh(front), GlStage.mesh(back), GlStage.mesh(sides))
    }

    private val glass = color(0.75f, 0.88f, 0.85f, 0.1f)

    private fun shatter(p: Phase, t: Double) {
        val (cw, ch) = cardSize
        val k = p.k; val v = (p as? Phase.Move)?.v ?: 0.0
        if (p is Phase.Hold) { slab(k, cw, ch, 0.03f, M.model(0f, ch / 2 + 0.02f, 0.005f)); frameCamera(ch, cw, 0.0, t); return }
        if (shardsFor != k) makeShards(k)
        slab(min(n - 1, k + 1), cw, ch, 0.03f, M.model(0f, ch / 2 + 0.02f, (-0.5 + 0.48 * AnimatePlan.ease(min(1.0, v * 1.3))).toFloat()))
        val shake = if (v < 0.08) (sin(t * 90) * 0.01).toFloat() else 0f
        val front = shardFront ?: return
        for (s in shardList) {
            val q = ((v - s.delay * 0.35) / 0.7).coerceIn(0.0, 1.0).toFloat()
            if (q >= 0.999f) continue
            val m = M.model(s.base[0] + s.dir[0] * q * 1.3f + shake, s.base[1] + s.dir[1] * q * 1.3f - 2.2f * q * q, s.base[2] + s.dir[2] * q * 1.3f,
                rx = s.spin[0] * q, ry = s.spin[1] * q, rz = s.spin[2] * q)
            gl.items.add(Item(s.meshes[0], front, m)); gl.items.add(Item(s.meshes[1], glass, m)); gl.items.add(Item(s.meshes[2], glass, m))
        }
        frameCamera(ch, cw, 0.25 * sin(PI * v), t)
    }

    // MARK: Film strip — a real strip of film curving through space, rolling one frame along

    private fun filmFrame(j: Int, ratio: Float): Int = gl.texture("film$j-$ratio") {
        val hh = 1000; val inner = hh * 0.78f; val ww = (inner * ratio + hh * 0.08f).toInt()
        val b = Bitmap.createBitmap(ww, hh, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        c.drawColor(rgb(0.07f, 0.06f, 0.05f))
        val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rgb(0.85f, 0.83f, 0.78f) }
        val hw = hh * 0.045f; val hgt = hh * 0.06f
        var x = hw * 0.6f
        while (x < ww - hw) { for (y in floatArrayOf(hh * 0.02f, hh - hh * 0.02f - hgt)) c.drawRoundRect(RectF(x, y, x + hw, y + hgt), hw * 0.25f, hw * 0.25f, hole); x += hw * 2.1f }
        val pic = RectF(hh * 0.04f, (hh - inner) / 2, hh * 0.04f + inner * ratio, (hh + inner) / 2)
        if (j in 0 until n) coverInto(c, photos[j], pic) else c.drawRect(pic, Paint().apply { color = rgb(0.16f, 0.13f, 0.1f) })
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.argb(205, 255, 158, 51); textSize = hh * 0.03f; typeface = android.graphics.Typeface.MONOSPACE }
        if (j in 0 until n) c.drawText("${j + 1}A", hh * 0.05f, hh * 0.115f, tp)
        b
    }

    private fun film(p: Phase, t: Double) {
        val (cw, ch) = cardSize
        val ratio = cw / ch
        val fh = ch * 1.1f; val fw = fh * (0.78f * ratio + 0.08f)
        val e = (p as? Phase.Move)?.let { AnimatePlan.ease(it.v) } ?: 0.0
        val r = 2.4f
        val dark = color(0.07f, 0.06f, 0.05f, 0.35f)
        val strip = M.model(0f, fh / 2 + 0.25f, 0f, rx = -0.06f, ry = (0.05 * sin(t * 0.4)).toFloat(), rz = -0.07f)
        for (j in (p.k - 4)..(p.k + 5)) {
            val s = (j - (p.k + e)).toFloat()
            val ang = s * (fw + 0.01f) / r
            if (abs(ang) >= 1.5f) continue
            val face = Mat(tex = filmFrame(if (j in 0 until n) j else -1, ratio), rough = 0.25f)
            box(fw, fh, 0.006f, listOf(face, dark, dark, dark, dark, dark), M.mul(strip, M.model(r * sin(ang), 0f, r * (cos(ang) - 1), ry = ang)))
        }
        frameCamera(fh + 0.4f, fw * 1.25f, 0.0, t)
    }

    // MARK: Fold — the photo folds up like an accordion and slides away, the next photo waiting behind

    private fun fold(p: Phase, t: Double) {
        val (cw, ch) = cardSize
        val v = (p as? Phase.Move)?.v ?: 0.0
        val e = AnimatePlan.ease(v).toFloat()
        if (p is Phase.Hold) { slab(p.k, cw, ch, 0.03f, M.model(0f, ch / 2 + 0.02f, 0.03f)); frameCamera(ch, cw, 0.0, t); return }
        slab(min(n - 1, p.k + 1), cw, ch, 0.03f, M.model(0f, ch / 2 + 0.02f, -0.35f + 0.35f * e))
        val panels = 4; val pw = cw / panels
        val theta = e * 1.35f
        var x = -cw / 2 - e * 0.55f * cw; var z = 0.03f
        val tex = photo(p.k, cw / ch)
        val edge = color(0.93f, 0.93f, 0.93f)
        if (e < 0.999f) for (i in 0 until panels) {
            val a = if (i % 2 == 0) theta else -theta
            val face = Mat(tex = tex, rough = 0.45f, uv = floatArrayOf(1f / panels, 1f, i.toFloat() / panels, 0f))
            box(pw, ch, 0.02f, listOf(face, edge, edge, edge, edge, edge), M.model(x + cos(a) * pw / 2, ch / 2 + 0.02f, z - sin(a) * pw / 2, ry = a))
            x += cos(a) * pw; z -= sin(a) * pw
        }
        frameCamera(ch, cw, 0.2 * sin(PI * v), t)
    }

    // MARK: Tiles and blinds — a wall of solid tiles (or slats) turning over one after another to the next photo

    private fun tiles(p: Phase, t: Double, cols: Int, slats: Boolean) {
        val (cw, ch) = cardSize
        val v = (p as? Phase.Move)?.v ?: 0.0
        if (p is Phase.Hold) { slab(p.k, cw, ch, 0.03f, M.model(0f, ch / 2 + 0.02f, 0f)); frameCamera(ch, cw, 0.0, t); return }
        val rows = if (slats) 1 else max(1, Math.round(cols * ch / cw))
        val tw = cw / cols; val th = ch / rows
        val depth = if (slats) 0.02f else tw * 0.55f
        val a = photo(p.k, cw / ch); val b = photo(min(n - 1, p.k + 1), cw / ch)
        val side = color(0.12f, 0.12f, 0.12f, 0.4f)
        for (r in 0 until rows) for (c in 0 until cols) {
            val uv = floatArrayOf(1f / cols, 1f / rows, c.toFloat() / cols, r.toFloat() / rows)
            val order = if (slats) c.toDouble() / cols else (c + r).toDouble() / (cols + rows)
            val q = (v * 1.7 - order * 0.7).coerceIn(0.0, 1.0)
            val e = AnimatePlan.ease(q)
            val model = M.model(-cw / 2 + tw * (c + 0.5f), ch - th * (r + 0.5f) + 0.02f, depth / 2 + (sin(PI * q) * (if (slats) 0.08 else 0.25)).toFloat(),
                ry = (PI * e).toFloat(), rx = if (slats) 0f else (0.25 * sin(PI * q)).toFloat())
            box(tw * 0.985f, th * (if (slats) 1f else 0.985f), depth,
                listOf(Mat(tex = a, rough = 0.4f, uv = uv), side, Mat(tex = b, rough = 0.4f, uv = uv), side, side, side), model)
        }
        frameCamera(ch, cw, 0.3 * sin(PI * v), t)
    }

    // MARK: Ken Burns and Crossfade as 3D photos — the subject lifted onto its own layer in front of its background;
    // the camera drifts and pushes in so they separate in depth (parallax). Crossfade dissolves through depth.

    private class Layers(val bg: Int, val fg: Int?)
    private val layerCache = HashMap<Int, Layers>()

    private fun layers(j: Int): Layers = layerCache.getOrPut(j) {
        val long = 1600
        val fw = if (frameAspect >= 1) long else (long * frameAspect).toInt(); val fh = if (frameAspect >= 1) (long / frameAspect).toInt() else long
        val framed = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
        coverInto(Canvas(framed), photos[j], RectF(0f, 0f, fw.toFloat(), fh.toFloat()))
        val (fg, bg) = split(framed)
        Layers(gl.texture("kb-bg$j") { bg }, fg?.let { f -> gl.texture("kb-fg$j") { f } })
    }

    private fun photo3D(frame: Int, tl: AnimatePlan.Timeline) {
        val t = frame.toDouble() / tl.fps
        val seg = tl.hold + tl.trans
        val dist = 4f
        val p = AnimatePlan.phase(frame, tl)
        val k = p.k; val v = (p as? Phase.Move)?.v ?: 0.0
        val showing = if (v > 0) listOf(k, min(n - 1, k + 1)) else listOf(k)
        fun pose(j: Int): FloatArray {
            val life = ((t - j * seg + (if (j > 0) tl.trans else 0.0)) / (seg + tl.trans)).coerceIn(0.0, 1.0).toFloat()
            val dir = if (j % 2 == 0) 1f else -1f
            return floatArrayOf(dir * (-0.22f + 0.44f * life), 0.06f * sin(j * 1.7f) * (1 - 2 * life), dist * (1 - 0.14f * life))
        }
        val e = AnimatePlan.ease(v).toFloat()
        val hh = (2 * dist * tan(Math.toRadians(17.0)) * 1.16).toFloat(); val ww = hh * frameAspect
        val zf = 0.45f; val sf = (dist - zf) / dist
        val cross = style == Style.CROSSFADE
        // Drawn in order. Ken Burns: this photo, then the next fading in over it. Crossfade: the next (waiting behind),
        // then this one drifting toward you and melting away.
        for (j in if (cross) showing.reversed() else showing) {
            val leakSwap = ((v - 0.36) / 0.28).coerceIn(0.0, 1.0).toFloat()
            val alpha = if (cross) (if (j == k) 1 - e else 1f) else if (j == k) 1f else if (style == Style.LIGHT_LEAK) leakSwap else e
            val zOff = if (cross) (if (j == k) 0.7f * e else -0.6f * (1 - e)) else 0f
            val l = layers(j)
            gl.items.add(Item(GlStage.plane(ww, hh), Mat(tex = l.bg, unlit = true, castsShadow = false, color = floatArrayOf(1f, 1f, 1f, alpha)),
                M.model(0f, 0f, zOff, rx = (PI / 2).toFloat())))
            l.fg?.let { gl.items.add(Item(GlStage.plane(ww * sf, hh * sf), Mat(tex = it, unlit = true, castsShadow = false, color = floatArrayOf(1f, 1f, 1f, alpha)),
                M.model(0f, 0f, zf + zOff, rx = (PI / 2).toFloat()))) }
        }
        val a = pose(k); val b = pose(min(n - 1, k + 1))
        val x = a[0] + (b[0] - a[0]) * e; val y = a[1] + (b[1] - a[1]) * e; val d = a[2] + (b[2] - a[2]) * e
        gl.lookAt(floatArrayOf(x, y, d), floatArrayOf(x * 0.35f, y * 0.35f, 0f))
        if (style == Style.LIGHT_LEAK && v > 0) {
            // Warm film light: blooms of orange and rose burning across, brightest mid-change.
            val i = min(1f, sin(PI * v).toFloat() * 1.25f)
            gl.items.add(Item(GlStage.plane(1.1f, 1.1f), Mat(tex = leakTexture(), unlit = true, castsShadow = false, color = floatArrayOf(1f, 1f, 1f, i)),
                M.model(x * 0.65f - 0.5f + v.toFloat(), y * 0.65f, d - 1.2f, rx = (PI / 2).toFloat(), rz = 0.4f * v.toFloat() - 0.2f)))
            gl.exposure = 1f + 0.15f * i
        }
    }

    // MARK: Whoosh and Beat zoom — photos hang one behind another down a dark tunnel of light streaks; the camera
    // flies through each to the next (Whoosh glides and banks; Beat zoom punches through with a flash).

    private val gap = 3.2f
    private val streaks: List<FloatArray> by lazy {
        var seed = 99L
        fun rnd(): Float { seed = seed * 6364136223846793005L + 1442695040888963407L; return ((seed ushr 33) and 0x7fffffff).toFloat() / Int.MAX_VALUE.toFloat() }
        val ch = cardSize.second
        List(n * 26) { val a = rnd() * 2 * PI.toFloat(); val r = 1.6f + rnd() * 1.4f
            floatArrayOf(r * cos(a), ch / 2 + r * sin(a) * 0.8f, 2 - rnd() * (n * gap + 4), 0.3f + rnd() * 1.4f, if (it % 3 == 0) 1f else 0f) }
    }

    private fun tunnel(p: Phase, t: Double) {
        val (cw, ch) = cardSize
        val v = (p as? Phase.Move)?.v ?: 0.0
        val vfov = Math.toRadians(40.0)
        val rest = (max(ch / 0.8, cw / 0.82 / frameAspect) / 2 / tan(vfov / 2)).toFloat()
        val e = if (style == Style.WHOOSH) AnimatePlan.ease(v).toFloat() else (1 - (1 - v).pow(4)).toFloat()
        val z = -(p.k + e) * gap + rest
        for (j in max(0, p.k - 1)..min(n - 1, p.k + 3)) {
            val side = if (j % 2 == 0) 1f else -1f
            slab(j, cw, ch, 0.03f, M.model(0f, ch / 2, -j * gap, ry = 0.06f * side, rz = 0.03f * side))
        }
        val cool = Mat(color = floatArrayOf(0.6f, 0.8f, 1f, 1f), unlit = true, castsShadow = false)
        val warm = Mat(color = floatArrayOf(1f, 0.72f, 0.42f, 1f), unlit = true, castsShadow = false)
        for (s in streaks) if (s[2] < z + 2 && s[2] > z - 14) box(0.012f, 0.012f, s[3], List(6) { if (s[4] > 0) warm else cool }, M.model(s[0], s[1], s[2]))
        val bump = sin(PI * v).toFloat()
        gl.fovDeg = 40f + (if (style == Style.WHOOSH) 22f else 18f) * bump
        gl.exposure = if (style == Style.ZOOM_PULSE) 1f + 2.5f * max(0.0, 1 - abs(v - 0.35) * 4).pow(2).toFloat() else 1f
        val wob = (sin(t * 0.7) * 0.05).toFloat()
        // The key light travels with the camera, so every photo down the tunnel is lit as you reach it.
        gl.keyPos = floatArrayOf(-1.6f, ch + 2.2f, z + 1.2f); gl.keyAt = floatArrayOf(0f, ch / 2, z - rest)
        gl.rimPos = floatArrayOf(2f, ch, z - rest - 1f)
        gl.lookAt(floatArrayOf(wob, ch / 2 + 0.25f * bump, z), floatArrayOf(wob, ch / 2, z - rest))
        if (style == Style.WHOOSH && bump > 0f) {
            // Bank into the turn: roll the view about its own axis.
            val r = FloatArray(16); android.opengl.Matrix.setRotateM(r, 0, Math.toDegrees(0.35 * bump.toDouble()).toFloat(), 0f, 0f, 1f)
            val vw = gl.view.copyOf(); android.opengl.Matrix.multiplyMM(gl.view, 0, r, 0, vw, 0)
        }
    }

    // MARK: Slide — photo cards on a glossy floor: the next slides in and pushes the last off the stage

    private fun slide(p: Phase, t: Double) {
        val (cw, ch) = cardSize
        val v = (p as? Phase.Move)?.v ?: 0.0
        val e = AnimatePlan.ease(v).toFloat(); val lean = sin(PI * v).toFloat()
        val push = cw * 1.18f
        slab(p.k, cw, ch, 0.035f, M.model(-push * e, ch / 2 + 0.02f + 0.06f * lean, -0.25f * lean, ry = 0.55f * e, rz = -0.05f * lean))
        if (p is Phase.Move) slab(min(n - 1, p.k + 1), cw, ch, 0.035f, M.model(push * (1 - e), ch / 2 + 0.02f + 0.06f * lean, -0.25f * lean, ry = -0.55f * (1 - e), rz = 0.05f * lean))
        frameCamera(ch, cw, 0.5 * lean, t)
    }


    // MARK: Living surfaces — the photo as a finely divided sheet rebuilt every frame: it ripples like water, twists
    // into a vortex, opens through a glowing iris or heart, crumbles to dust, or tears apart into slices.

    /** One sheet over a w×h photo: `move` bends each point (u, v down → offset); `pick` says which photo each cell
     *  shows (0 this, 1 next, -1 none); with `cell` every cell is loose (offset, scale) — for dust and glitch. */
    private fun sheet(w: Float, h: Float, cols: Int, rows: Int, a: Mat, b: Mat, model: FloatArray,
                      move: (Float, Float) -> FloatArray = { _, _ -> floatArrayOf(0f, 0f, 0f) },
                      cell: ((Float, Float) -> FloatArray)? = null, pick: (Float, Float) -> Int) {
        val outA = ArrayList<Float>(); val outB = ArrayList<Float>()
        fun put(o: ArrayList<Float>, p: FloatArray, n: FloatArray, u: Float, v: Float) { o.add(p[0]); o.add(p[1]); o.add(p[2]); o.add(n[0]); o.add(n[1]); o.add(n[2]); o.add(u); o.add(v) }
        if (cell == null) {
            val g = Array((rows + 1) * (cols + 1)) { i -> val r = i / (cols + 1); val c = i % (cols + 1)
                val u = c.toFloat() / cols; val v = r.toFloat() / rows; val d = move(u, v)
                floatArrayOf((u - 0.5f) * w + d[0], (0.5f - v) * h + d[1], d[2]) }
            fun at(r: Int, c: Int) = g[r.coerceIn(0, rows) * (cols + 1) + c.coerceIn(0, cols)]
            val nrm = Array(g.size) { i -> val r = i / (cols + 1); val c = i % (cols + 1)
                val dx = at(r, c + 1).zip(at(r, c - 1)) { x, y -> x - y }; val dy = at(r - 1, c).zip(at(r + 1, c)) { x, y -> x - y }
                var nx = dx[1] * dy[2] - dx[2] * dy[1]; var ny = dx[2] * dy[0] - dx[0] * dy[2]; var nz = dx[0] * dy[1] - dx[1] * dy[0]
                val l = max(1e-6f, sqrt(nx * nx + ny * ny + nz * nz)); nx /= l; ny /= l; nz /= l
                floatArrayOf(nx, ny, nz) }
            for (r in 0 until rows) for (c in 0 until cols) {
                val which = pick((c + 0.5f) / cols, (r + 0.5f) / rows); if (which < 0) continue
                val o = if (which == 0) outA else outB
                for ((rr, cc) in listOf(r to c, r + 1 to c, r to c + 1, r to c + 1, r + 1 to c, r + 1 to c + 1)) {
                    val i = rr * (cols + 1) + cc; put(o, g[i], nrm[i], cc.toFloat() / cols, rr.toFloat() / rows)
                }
            }
        } else {
            val up = floatArrayOf(0f, 0f, 1f)
            for (r in 0 until rows) for (c in 0 until cols) {
                val u0 = c.toFloat() / cols; val v0 = r.toFloat() / rows; val u1 = (c + 1f) / cols; val v1 = (r + 1f) / rows
                val which = pick((u0 + u1) / 2, (v0 + v1) / 2); if (which < 0) continue
                val m = cell((u0 + u1) / 2, (v0 + v1) / 2); val sc = m[3]; if (sc <= 0.01f) continue
                val cx = ((u0 + u1) / 2 - 0.5f) * w; val cy = (0.5f - (v0 + v1) / 2) * h
                val o = if (which == 0) outA else outB
                for ((u, v) in listOf(u0 to v0, u0 to v1, u1 to v0, u1 to v0, u0 to v1, u1 to v1)) {
                    val x = (u - 0.5f) * w; val y = (0.5f - v) * h
                    put(o, floatArrayOf(cx + (x - cx) * sc + m[0], cy + (y - cy) * sc + m[1], m[2]), up, u, v)
                }
            }
        }
        if (outA.isNotEmpty()) gl.items.add(Item(GlStage.mesh(outA.toFloatArray()), a, model))
        if (outB.isNotEmpty()) gl.items.add(Item(GlStage.mesh(outB.toFloatArray()), b, model))
    }

    /** A glowing ribbon through points (x, y) in the sheet's plane, a hair in front of it. */
    private fun ribbon(pts: List<FloatArray>, width: Float, glow: Mat, model: FloatArray) {
        val v = ArrayList<Float>()
        for (i in pts.indices) {
            val p0 = pts[i]; val p1 = pts[(i + 1) % pts.size]
            val dx = p1[0] - p0[0]; val dy = p1[1] - p0[1]; val l = max(1e-5f, sqrt(dx * dx + dy * dy))
            val nx = -dy / l * width / 2; val ny = dx / l * width / 2
            val q = listOf(floatArrayOf(p0[0] - nx, p0[1] - ny), floatArrayOf(p0[0] + nx, p0[1] + ny), floatArrayOf(p1[0] - nx, p1[1] - ny), floatArrayOf(p1[0] + nx, p1[1] + ny))
            for (j in intArrayOf(0, 2, 1, 1, 2, 3)) { v.add(q[j][0]); v.add(q[j][1]); v.add(0.02f); v.add(0f); v.add(0f); v.add(1f); v.add(0f); v.add(0f) }
        }
        gl.items.add(Item(GlStage.mesh(v.toFloatArray()), glow, model))
    }

    /** Inside the heart (x right, y up, about ±0.6). */
    private fun inHeart(x: Float, y: Float): Boolean { val xx = x * 1.6f; val yy = y * 1.6f + 0.15f; val q = xx * xx + yy * yy - 1; return q * q * q - xx * xx * yy * yy * yy <= 0 }

    private fun surfaceSheet(p: Phase, t: Double) {
        val (cw, ch) = cardSize
        val w = cw; val h = ch
        val k = p.k; val v = (p as? Phase.Move)?.v ?: 0.0
        val nx = min(n - 1, k + 1)
        val fv = v.toFloat(); val e = AnimatePlan.ease(v).toFloat()
        val gloss = style == Style.RIPPLE
        val a = Mat(tex = photo(k, cw / ch), rough = if (gloss) 0.12f else 0.45f); val b = Mat(tex = photo(nx, cw / ch), rough = if (gloss) 0.12f else 0.45f)
        val model = M.model(0f, h / 2 + 0.02f, 0f)
        val aspect = w / h
        fun dist(u: Float, vv: Float, cu: Float = 0.5f, cv: Float = 0.5f) = sqrt(((u - cu) * aspect).pow(2) + (vv - cv).pow(2)) * h
        when (style) {
            Style.RIPPLE -> {
                val r0 = fv * 1.35f * max(w, h); val amp = 0.09f * (1 - 0.5f * fv); val idle = (0.012 * sin(t * 1.3)).toFloat()
                sheet(w, h, 80, 106, a, b, model, move = { u, vv ->
                    val d = dist(u, vv, 0.5f, 0.45f)
                    val z = if (v > 0) amp * sin(16 * (d - r0)) * exp(-4.5f * abs(d - r0)) + 0.02f * sin(30 * d - t.toFloat() * 6) * exp(-2 * d) * fv
                        else idle * sin(6 * d - t.toFloat() * 2)
                    floatArrayOf(0f, 0f, z)
                }, pick = { u, vv -> if (v > 0 && dist(u, vv, 0.5f, 0.45f) < r0) 1 else 0 })
            }
            Style.SWIRL -> {
                val s = sin(PI * v).toFloat(); val rmax = 0.62f * sqrt(w * w + h * h)
                sheet(w, h, 72, 98, a, b, model, move = { u, vv ->
                    val x = (u - 0.5f) * w; val y = (0.5f - vv) * h
                    val f = max(0f, 1 - sqrt(x * x + y * y) / rmax); val ang = s * 7 * f * f
                    floatArrayOf(x * cos(ang) - y * sin(ang) - x, x * sin(ang) + y * cos(ang) - y, -1.1f * s * f * f)
                }, pick = { _, _ -> if (v >= 0.5) 1 else 0 })
            }
            Style.IRIS, Style.HEART -> {
                if (v > 0) slab(nx, cw, ch, 0.02f, M.model(0f, ch / 2 + 0.02f, -0.12f))
                val scale = e * 2.3f * max(w, h)
                sheet(w, h, 110, 146, a, b, model, pick = { u, vv ->
                    if (v <= 0) 0
                    else if (style == Style.IRIS) (if (dist(u, vv) < scale * 0.5f) -1 else 0)
                    else (if (inHeart((u - 0.5f) * w / max(0.001f, scale), (0.52f - vv) * h / max(0.001f, scale))) -1 else 0)
                })
                if (v > 0 && v < 1) {
                    val glow = if (style == Style.HEART) Mat(color = floatArrayOf(1f, 0.45f, 0.6f, 1f), unlit = true, castsShadow = false)
                        else Mat(color = floatArrayOf(1f, 0.88f, 0.6f, 1f), unlit = true, castsShadow = false)
                    val pts = (0 until 96).map { i ->
                        val th = i / 96.0 * 2 * PI
                        if (style == Style.IRIS) floatArrayOf((cos(th) * scale * 0.5).toFloat(), (sin(th) * scale * 0.5).toFloat())
                        else { // walk out from the middle until leaving the heart
                            var lo = 0f; var hi = 1f
                            repeat(18) { val m = (lo + hi) / 2; if (inHeart((cos(th) * m).toFloat(), (sin(th) * m).toFloat())) lo = m else hi = m }
                            floatArrayOf((cos(th) * lo).toFloat() * scale, (sin(th) * lo).toFloat() * scale - 0.02f * h)
                        }
                    }
                    ribbon(pts, 0.035f, glow, model)
                    gl.exposure = 1f + 0.25f * sin(PI * v).toFloat()
                }
            }
            Style.DUST -> {
                if (v > 0) slab(nx, cw, ch, 0.02f, M.model(0f, ch / 2 + 0.02f, -0.15f))
                fun noise(x: Float, y: Float): Float { val q = sin(x * 127.1f + y * 311.7f) * 43758.547f; return q - floor(q) }
                sheet(w, h, 60, 80, a, b, model, cell = { u, vv ->
                    val nn = noise(u, vv); val start = u * 0.6f + nn * 0.25f
                    val q = ((fv * 1.5f - start) / 0.55f).coerceIn(0f, 1f)
                    if (q <= 0f) floatArrayOf(0f, 0f, 0f, 1f)
                    else floatArrayOf((0.6f + nn) * q * q * 1.4f, (0.3f + noise(vv, u) * 0.8f) * q * 1.1f, (nn - 0.3f) * q * 0.9f, 1 - q * 0.9f)
                }, pick = { _, _ -> 0 })
            }
            else -> { // glitch
                val k2 = sin(PI * v).toFloat()
                fun hash(x: Float): Float { val y = sin(x * 12.9898f) * 43758.547f; return y - floor(y) }
                val tick = (t * 18).toInt().toFloat()
                sheet(w, h, 2, 40, a, b, model, cell = { _, vv ->
                    val row = floor(vv * 40)
                    val jump = if (hash(row + tick) > 0.6f) (hash(row * 3 + tick) - 0.5f) * 0.5f * k2 else 0f
                    floatArrayOf(jump * w, 0f, hash(row + tick * 7) * 0.12f * k2, 1f)
                }, pick = { u, vv ->
                    val row = floor(vv * 40)
                    val flip = hash(row * 5 + tick + floor(u * 2)) < k2 * 0.45f
                    if ((v >= 0.5) != flip) 1 else 0
                })
            }
        }
        frameCamera(ch, cw, if (style == Style.SWIRL) 0.4 * sin(PI * v) else 0.15 * sin(PI * v), t)
    }

    // MARK: Scanner — the photo lies on a flatbed's glass; a bright light bar sweeps under it, leaving the next photo

    private fun scanner(p: Phase, t: Double) {
        val (cw, ch) = cardSize
        val k = p.k; val v = (p as? Phase.Move)?.v ?: 0.0
        val body = Mat(color = floatArrayOf(0.16f, 0.16f, 0.17f, 1f), rough = 0.35f)
        box(cw + 0.36f, 0.12f, ch + 0.5f, List(6) { body }, M.model(0f, 0.06f, 0f))
        val barV = v.toFloat() * 1.08f - 0.04f
        val a = Mat(tex = photo(k, cw / ch), rough = 0.12f); val b = Mat(tex = photo(min(n - 1, k + 1), cw / ch), rough = 0.12f)
        // Lying flat on the glass: the sheet turned face up.
        sheet(cw, ch, 1, 200, a, b, M.model(0f, 0.125f, 0f, rx = (-PI / 2).toFloat()), pick = { _, vv -> if (v > 0 && vv < barV) 1 else 0 })
        if (v > 0 && v < 1) {
            val glow = Mat(color = floatArrayOf(0.8f, 1f, 0.88f, 1f), unlit = true, castsShadow = false)
            box(cw + 0.2f, 0.02f, 0.05f, List(6) { glow }, M.model(0f, 0.13f, -ch / 2 + barV * ch))
            gl.exposure = 1.1f
        }
        val vfov = Math.toRadians(34.0)
        val need = max(ch / 0.8, cw / 0.82 / frameAspect)
        val dist = need / 2 / tan(vfov / 2)
        val drift = 0.05 * sin(t * 0.5)
        gl.lookAt(floatArrayOf(drift.toFloat(), (dist * 0.9).toFloat(), (dist * 0.42).toFloat()), floatArrayOf(0f, 0.12f, 0.02f))
    }

    // MARK: Light leak — warm film light burning across the 3D photos, the photos swapping under its brightest moment

    private fun leakTexture(): Int = gl.texture("leak") {
        val b = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        for ((x, y, r, col) in listOf(Quad(190f, 210f, 260f, 0xFFFF8C26.toInt()), Quad(350f, 325f, 210f, 0xFFFF4059.toInt()), Quad(280f, 130f, 150f, 0xFFFFE680.toInt()))) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG); p.shader = android.graphics.RadialGradient(x, y, r, col, col and 0x00ffffff, android.graphics.Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, p)
        }
        b
    }
    private data class Quad(val x: Float, val y: Float, val r: Float, val col: Int)

    companion object {
        fun rgb(r: Float, g: Float, b: Float) = android.graphics.Color.rgb((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt())

        /** The subject cut out (null when there's none worth lifting) and the background with its place softly filled. */
        fun split(img: Bitmap): Pair<Bitmap?, Bitmap> {
            return try {
                val seg = com.google.mlkit.vision.segmentation.subject.SubjectSegmentation.getClient(
                    com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build())
                val res = try { com.google.android.gms.tasks.Tasks.await(seg.process(com.google.mlkit.vision.common.InputImage.fromBitmap(img, 0)), 20, java.util.concurrent.TimeUnit.SECONDS) } finally { seg.close() }
                val mask = res.foregroundConfidenceMask ?: return Pair(null, img)
                val w = img.width; val h = img.height
                mask.rewind()
                val conf = FloatArray(w * h); mask.get(conf)
                val share = conf.count { it > 0.5f }.toDouble() / conf.size
                if (share < 0.04 || share > 0.8) return Pair(null, img)
                val px = IntArray(w * h); img.getPixels(px, 0, w, 0, 0, w, h)
                val fg = IntArray(w * h) { i -> val a = (conf[i].coerceIn(0f, 1f) * 255).toInt(); (px[i] and 0x00ffffff) or (a shl 24) }
                // Background: a heavy blur of the photo under a widened, softened mask where the subject stood.
                val small = Bitmap.createScaledBitmap(img, max(2, w / 24), max(2, h / 24), true)
                val blur = Bitmap.createScaledBitmap(small, w, h, true)
                val bp = IntArray(w * h); blur.getPixels(bp, 0, w, 0, 0, w, h)
                val mw = max(2, w / 16); val mh = max(2, h / 16)
                val coarse = FloatArray(mw * mh)
                for (y in 0 until h step 2) for (x in 0 until w step 2) { val ci = (y * mh / h) * mw + x * mw / w; coarse[ci] = max(coarse[ci], conf[y * w + x]) }
                val bg = IntArray(w * h) { i ->
                    val x = i % w; val y = i / w
                    var m = 0f
                    val cx = x * mw / w; val cy = y * mh / h
                    for (dy in -1..1) for (dx in -1..1) { val xx = cx + dx; val yy = cy + dy; if (xx in 0 until mw && yy in 0 until mh) m = max(m, coarse[yy * mw + xx]) }
                    m = m.coerceIn(0f, 1f)
                    val a = px[i]; val b = bp[i]
                    val r = ((a shr 16 and 255) * (1 - m) + (b shr 16 and 255) * m).toInt(); val g = ((a shr 8 and 255) * (1 - m) + (b shr 8 and 255) * m).toInt(); val bl = ((a and 255) * (1 - m) + (b and 255) * m).toInt()
                    (0xff shl 24) or (r shl 16) or (g shl 8) or bl
                }
                small.recycle(); blur.recycle()
                Pair(Bitmap.createBitmap(fg, w, h, Bitmap.Config.ARGB_8888), Bitmap.createBitmap(bg, w, h, Bitmap.Config.ARGB_8888))
            } catch (e: Throwable) { Pair(null, img) }
        }

        /** Wood: fibres stretched along the grain, tinted warm, with darker growth bands. */
        fun wood(): Bitmap {
            val s = 512
            val rnd = java.util.Random(7)
            val px = IntArray(s * s)
            val rows = FloatArray(s) { rnd.nextFloat() }
            for (y in 0 until s) {
                // a fibre value per row, smoothed with its neighbours, plus slow bands
                val f = (rows[y] + rows[(y + 1) % s] + rows[(y + s - 1) % s]) / 3f
                for (x in 0 until s) {
                    val band = 0.5f + 0.5f * sin((y * 0.045f + 3f * sin(x * 0.006f + y * 0.002f)).toDouble()).toFloat()
                    val g = (0.55f + 0.25f * f + 0.2f * band + 0.06f * (rnd.nextFloat() - 0.5f)).coerceIn(0f, 1f)
                    px[y * s + x] = rgb(0.50f * g + 0.04f, 0.31f * g + 0.02f, 0.18f * g + 0.01f)
                }
            }
            return Bitmap.createBitmap(px, s, s, Bitmap.Config.ARGB_8888)
        }

        /** The side of a block of paper: fine lines, one per sheet. */
        fun pageEdges(): Bitmap {
            val b = Bitmap.createBitmap(64, 256, Bitmap.Config.ARGB_8888)
            val c = Canvas(b); c.drawColor(rgb(0.95f, 0.94f, 0.91f))
            val p = Paint()
            for (y in 0 until 256 step 3) { val g = 0.70f + 0.12f * (y % 7) / 7f; p.color = rgb(g, g, g); p.alpha = 140; c.drawRect(Rect(0, y, 64, y + 1), p) }
            return b
        }
    }
}
