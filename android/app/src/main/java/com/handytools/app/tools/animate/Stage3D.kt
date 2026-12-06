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
        when (style) {
            Style.CUBE -> cube(p, t)
            Style.CARD_FLIP -> cardFlip(p, t)
            Style.DOORS -> doors(p, t)
            Style.CAROUSEL -> carousel(p, t)
            Style.POLAROID -> polaroids(p, t, tl)
            else -> flipbook(p, t)
        }
        gl.render()
    }

    private fun build() {
        when (style) {
            Style.CUBE, Style.CARD_FLIP, Style.DOORS, Style.CAROUSEL -> studio()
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
        val tex = gl.texture("wood", { wood() }, repeat = true)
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

    private val spine = -0.5f
    private val pageW = 1f
    private val pageD by lazy { pageW / min(1.5f, max(0.62f, aspect)) }

    /** The bent page: angle 0 lies flat on the stack, π lies flat on the left; `curl` bends the free edge more. */
    private fun page(j: Int, angle: Double, curl: Double, y0: Float) {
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
            for (k in 0 until segs) { put(k, z0); put(k, z1); put(k + 1, z0); put(k + 1, z0); put(k, z1); put(k + 1, z1) }
            val mat = if (front) Mat(tex = photo(j, pageW / pageD, 900, paper = true), rough = 0.85f) else color(0.94f, 0.93f, 0.9f, 0.85f)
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
        val edges = Mat(tex = gl.texture("edges", { pageEdges() }), rough = 0.9f)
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

    companion object {
        fun rgb(r: Float, g: Float, b: Float) = android.graphics.Color.rgb((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt())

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
