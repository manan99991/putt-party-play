package com.handytools.app.tools.studio

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The reel engine's styles and editor (the iPhone's ReelStyles.swift + ReelDirector.swift, 25 Dec rebuild). Pure
 * Kotlin, line for line with the iPhone, so the same clips, music and take make the same edit on both phones.
 */
enum class ReelTransition(val overlaps: Boolean) { CUT(false), FLASH(false), PUNCH(false), WHIP(true), CROSSFADE(true), SLIDE(true), ZOOMBLUR(true), GLOW(true) }
enum class ReelMotion { STILL, PUSH, BEAT, DRIFT, HANDHELD }
enum class ReelTitleStyle { POP, SLIDE, TYPEWRITER, FADE, STAMP, GLOW }

data class ReelStyle(
    val id: String, val name: String, val emoji: String, val blurb: String,
    val music: String, val bpm: Double, val beatsPerShot: Int,
    val transitions: List<ReelTransition>, val transitionBeats: Double, val motion: ReelMotion,
    val slowOnDrop: Boolean, val ramps: Boolean, val freezeOnHit: Boolean, val speedsUp: Boolean,
    val saturation: Double, val contrast: Double, val vibrance: Double, val warmth: Double,
    val vignette: Double, val grain: Double, val bloom: Double,
    val title: ReelTitleStyle, val titleColor: Long,
) {
    companion object {
        private val T = ReelTransition.entries.associateBy { it.name }
        private fun tr(vararg n: String) = n.map { T.getValue(it) }
        val all = listOf(
            ReelStyle("party", "Party", "🪩", "Flash cuts and punches on every beat", "party", 126.0, 2, tr("FLASH", "PUNCH", "WHIP", "ZOOMBLUR"), 0.5, ReelMotion.BEAT, false, true, false, true, 1.18, 1.1, 0.35, 300.0, 0.25, 0.0, 0.25, ReelTitleStyle.POP, 0xFFFFFF),
            ReelStyle("cinematic", "Cinematic", "🎬", "Slow motion, soft fades, film colour", "epic", 90.0, 4, tr("CROSSFADE", "GLOW", "CROSSFADE", "CUT"), 1.0, ReelMotion.PUSH, true, false, false, false, 1.05, 1.12, 0.15, 250.0, 0.55, 0.04, 0.1, ReelTitleStyle.FADE, 0xFFEFD2),
            ReelStyle("travel", "Travel", "✈️", "Whip pans and place titles", "upbeat", 108.0, 2, tr("WHIP", "SLIDE", "WHIP", "PUNCH"), 0.5, ReelMotion.DRIFT, true, true, false, false, 1.15, 1.08, 0.4, 150.0, 0.2, 0.0, 0.15, ReelTitleStyle.SLIDE, 0xFFFFFF),
            ReelStyle("family", "Family", "🧸", "Warm colour, gentle zooms, soft fades", "chill", 92.0, 4, tr("CROSSFADE", "GLOW", "SLIDE"), 1.0, ReelMotion.PUSH, true, false, false, false, 1.06, 1.03, 0.2, 600.0, 0.2, 0.0, 0.3, ReelTitleStyle.GLOW, 0xFFF3E0),
            ReelStyle("sports", "Sports", "🏆", "Speed ramps, freeze frames, shakes", "party", 138.0, 2, tr("PUNCH", "ZOOMBLUR", "FLASH", "WHIP"), 0.5, ReelMotion.HANDHELD, true, true, true, true, 1.12, 1.16, 0.3, -200.0, 0.35, 0.0, 0.0, ReelTitleStyle.STAMP, 0xFFD54A),
            ReelStyle("retro", "Retro", "📼", "Warm film, grain and glow", "upbeat", 112.0, 2, tr("GLOW", "CUT", "SLIDE", "CROSSFADE"), 0.75, ReelMotion.HANDHELD, false, false, false, false, 1.0, 1.1, 0.1, 900.0, 0.45, 0.09, 0.35, ReelTitleStyle.TYPEWRITER, 0xFFE0B2),
            ReelStyle("minimal", "Minimal", "◻️", "Clean cuts, calm and true colour", "chill", 100.0, 4, tr("CUT", "CROSSFADE"), 0.5, ReelMotion.STILL, false, false, false, false, 1.02, 1.04, 0.1, 0.0, 0.0, 0.0, 0.0, ReelTitleStyle.FADE, 0xFFFFFF),
            ReelStyle("energy", "Energy", "⚡️", "Fast cuts that build, clean and bold", "party", 132.0, 1, tr("PUNCH", "ZOOMBLUR", "PUNCH", "SLIDE"), 0.5, ReelMotion.BEAT, false, true, false, true, 1.15, 1.14, 0.3, 0.0, 0.3, 0.0, 0.1, ReelTitleStyle.STAMP, 0xFFFFFF),
            ReelStyle("love", "Love", "💞", "Dreamy glow and slow, soft moments", "chill", 80.0, 4, tr("GLOW", "CROSSFADE"), 1.25, ReelMotion.PUSH, true, false, false, false, 1.04, 1.04, 0.2, 450.0, 0.3, 0.0, 0.45, ReelTitleStyle.GLOW, 0xFFE4EC),
            ReelStyle("birthday", "Birthday", "🎂", "Bright, bouncy, pops of colour", "upbeat", 120.0, 2, tr("PUNCH", "FLASH", "SLIDE", "WHIP"), 0.5, ReelMotion.BEAT, true, false, false, false, 1.16, 1.06, 0.4, 350.0, 0.15, 0.0, 0.2, ReelTitleStyle.POP, 0xFFF59D),
        )
        fun style(id: String) = all.firstOrNull { it.id == id } ?: all[0]
        /** Old style names (the four music moods) open the nearest style. */
        fun legacy(id: String) = when (id) { "upbeat" -> "travel"; "chill" -> "family"; "epic" -> "cinematic"; else -> id }
    }
}

/** A box, 0…1 of an upright picture, top-left origin (plain numbers, so it is tested off the phone). */
data class Box(val x: Double, val y: Double, val w: Double, val h: Double) {
    val midX get() = x + w / 2; val midY get() = y + h / 2; val maxX get() = x + w; val maxY get() = y + h
    fun union(o: Box): Box { val x0 = min(x, o.x); val y0 = min(y, o.y); return Box(x0, y0, max(maxX, o.maxX) - x0, max(maxY, o.maxY) - y0) }
    fun contains(o: Box) = o.x >= x && o.y >= y && o.maxX <= maxX && o.maxY <= maxY
}

object ReelDirector {
    data class Look(val t: Double, val sharp: Double = 0.5, val bright: Double = 0.5, val motion: Double = 0.2, val shake: Double = 0.0,
                    val faces: List<Box> = emptyList(), val smile: Double = 0.0, val loud: Double = 0.0)
    data class Clip(val length: Double, val w: Double, val h: Double, val looks: List<Look>, val photo: Boolean = false, val fps: Double = 30.0)
    data class Beats(val times: List<Double>, val downbeatPhase: Int = 0, val energy: List<Double> = emptyList(), val drop: Double? = null) {
        val period get() = if (times.size > 1) times[1] - times[0] else 0.5
        companion object {
            fun steady(period: Double, phase: Double = 0.0, seconds: Double): Beats {
                val p = max(0.2, period)
                val times = generateSequence(max(0.0, phase)) { it + p }.takeWhile { it <= seconds + p * 8 }.toList()
                return Beats(times, 0, times.indices.map { if (it < 4) 0.55 else 0.85 }, if (times.size > 4) times[4] else null)
            }
        }
    }
    data class Piece(val source: Double, val lasts: Double)
    data class Shot(val clip: Int, val from: Double, val start: Double, val duration: Double, val pieces: List<Piece>, val transition: ReelTransition,
                    val overlap: Double, val motion: ReelMotion, val focusX: Double, val focusY: Double, val faces: Box?, val hero: Boolean, val freezeAt: Double?) {
        val end get() = start + duration
        val sourceLength get() = pieces.sumOf { it.source }
        val slow get() = pieces.any { it.lasts > it.source * 1.3 }
    }
    data class Plan(val shots: List<Shot>, val total: Double, val beats: List<Double>, val drop: Double?, val titleFrom: Double?, val titleTo: Double?,
                    val endFrom: Double, val fps: Int)

    fun score(l: Look): Double {
        var s = 0.35 * l.sharp + 0.25 * min(1.0, l.motion * 2.2) - 0.25 * max(0.0, l.motion - 0.7)
        if (l.faces.isNotEmpty()) { val big = l.faces.maxOf { it.w * it.h }; s += 0.35 + 0.4 * min(1.0, big * 12) }
        s += 0.35 * l.smile + 0.25 * l.loud
        if (l.bright < 0.13) s -= 0.9 else if (l.bright < 0.22) s -= 0.3
        if (l.bright > 0.93) s -= 0.4
        if (l.sharp < 0.12) s -= 0.6 else if (l.sharp < 0.22) s -= 0.2
        s -= 0.6 * max(0.0, l.shake - 0.45)
        return s
    }

    fun windowScore(c: Clip, from: Double, length: Double): Double {
        val inside = c.looks.filter { it.t >= from - 0.13 && it.t <= from + length + 0.13 }
        if (inside.isEmpty()) return if (c.looks.isEmpty()) 0.3 else score(c.looks.minBy { abs(it.t - (from + length / 2)) })
        val sc = inside.map(::score)
        return 0.6 * sc.average() + 0.25 * sc.max() + 0.15 * sc.min()
    }

    fun focus(c: Clip, from: Double, length: Double): Triple<Double, Double, Box?> {
        val faces = c.looks.filter { it.t >= from - 0.3 && it.t <= from + length + 0.3 }.flatMap { it.faces }
        if (faces.isEmpty()) return Triple(0.5, 0.45, null)
        val box = faces.drop(1).fold(faces[0]) { a, b -> a.union(b) }
        val big = faces.maxBy { it.w * it.h }
        return Triple(0.6 * big.midX + 0.4 * box.midX, 0.6 * big.midY + 0.4 * box.midY, box)
    }

    fun slots(style: ReelStyle, beats: Beats, total: Double, clips: Int): List<Pair<Int, Int>> {
        val n = beats.times.indexOfFirst { it >= total - 0.001 }.let { if (it < 0) beats.times.size else it }
        val dropBeat = beats.drop?.let { d -> beats.times.indexOfFirst { abs(it - d) < 0.02 }.takeIf { it >= 0 } }
        val out = mutableListOf<Pair<Int, Int>>()
        var b = 0
        while (b < n) {
            var c = style.beatsPerShot
            val e = beats.energy.getOrNull(b) ?: 0.7
            if (e < 0.5) c *= 2
            if (style.speedsUp && b > n * 0.6) c = max(1, c / 2)
            if (dropBeat != null) {
                if (b < dropBeat && b + c > dropBeat) c = dropBeat - b
                if (b == dropBeat) c = max(c, style.beatsPerShot * 2)
            }
            if (clips == 1) c = max(c, 2)
            c = max(1, min(c, n - b))
            out += b to c; b += c
        }
        return out
    }

    fun plan(clips: List<Clip>, style: ReelStyle, beats: Beats, seconds: Double?, take: Int = 0, title: Boolean = false): Plan? {
        val usable = clips.indices.filter { clips[it].length > 0.15 }
        if (usable.isEmpty() || beats.times.size <= 2) return null
        val p = beats.period; val bar = p * 4
        val given = usable.sumOf { if (clips[it].photo) 2.5 else min(clips[it].length, 20.0) }
        val want = seconds ?: min(45.0, max(10.0, given * 0.75))
        val bars = max(2, (want / bar).roundToInt())
        val first = beats.times[0]
        val total = min(beats.times.last(), first + bars * bar)
        val sl = slots(style, beats, total, usable.size)
        if (sl.isEmpty()) return null
        val dropTime = beats.drop?.takeIf { it < total - p }
        fun importance(i: Int): Double {
            val (b, _) = sl[i]; val t = beats.times[b]
            var v = beats.energy.getOrNull(b) ?: 0.6
            if (dropTime != null && abs(t - dropTime) < 0.02) v += 2
            if (((b - beats.downbeatPhase) % 4) == 0) v += 0.2
            if (i == 0) v += 0.6
            return v
        }
        val order = sl.indices.sortedWith(compareByDescending<Int> { importance(it) }.thenBy { it })
        data class Pick(val clip: Int, var from: Double, val pieces: List<Piece>, val hero: Boolean, val freeze: Double?)
        val used = HashMap<Int, MutableList<ClosedFloatingPointRange<Double>>>()
        val picks = HashMap<Int, Pick>()
        val rng = SeededRandom(1000L + take * 7919L)
        val useCount = HashMap<Int, Int>()
        for (i in order) {
            val (b, cnt) = sl[i]
            val start = beats.times[b]; val end = beats.times[min(beats.times.size - 1, b + cnt)]
            val lasts = end - start
            val hero = dropTime != null && abs(start - dropTime) < 0.02
            var pieces: List<Piece>
            var freeze: Double? = null
            pieces = if (hero && style.slowOnDrop) listOf(Piece(lasts * 0.3, lasts * 0.3), Piece(lasts * 0.35, lasts * 0.7))
            else if (style.ramps && lasts >= p * 1.9 && (i + take) % 3 == 1) listOf(Piece(lasts * 0.5 * 1.8, lasts * 0.5), Piece(lasts * 0.5 * 0.6, lasts * 0.5))
            else listOf(Piece(lasts, lasts))
            if (style.freezeOnHit && hero) {
                val keep = lasts * 0.67
                pieces = listOf(Piece(keep * 0.6, keep), Piece(1.0 / 30, lasts - keep)); freeze = start + keep
            }
            val need = pieces.sumOf { it.source }
            var best: Triple<Double, Int, Double>? = null
            for (c in usable) {
                val clip = clips[c]; val len = clip.length; val fits = min(need, len)
                val steps = max(1, ((len - fits) / 0.25).toInt())
                for (k in 0..steps) {
                    val from = if (clip.photo) 0.0 else min(len - fits, k * 0.25)
                    val range = from..(from + fits)
                    val overlapsUsed = used[c]?.any { it.start <= range.endInclusive && range.start <= it.endInclusive } ?: false
                    var sc = windowScore(clip, from, fits)
                    if (overlapsUsed) sc -= if (clip.photo) 0.15 else 1.4
                    sc -= 0.35 * (useCount[c] ?: 0)
                    for (nb in listOf(i - 1, i + 1)) if (picks[nb]?.clip == c && usable.size > 1) sc -= 0.5
                    if (fits < need - 0.01) sc -= 0.15
                    sc += rng.next(0.0, if (take == 0) 0.02 else 0.35)
                    if (best == null || sc > best.first) best = Triple(sc, c, from)
                    if (clip.photo) break
                }
            }
            val bb = best ?: continue
            val len = clips[bb.second].length
            if (need > len) { val k = len / need; pieces = pieces.map { Piece(it.source * k, it.lasts) } }
            used.getOrPut(bb.second) { mutableListOf() } += bb.third..(bb.third + min(need, len))
            useCount[bb.second] = (useCount[bb.second] ?: 0) + 1
            picks[i] = Pick(bb.second, bb.third, pieces, hero, freeze)
        }
        for (c in usable) {
            val mine = sl.indices.filter { picks[it]?.clip == c && picks[it]?.hero == false }
            val froms = mine.mapNotNull { picks[it]?.from }.sorted()
            val ok = froms.zip(mine).all { (f, i) -> f + (picks[i]?.pieces?.sumOf { it.source } ?: 0.0) <= clips[c].length + 0.001 }
            if (ok && froms.size == mine.size) mine.zip(froms).forEach { (i, f) -> picks[i]?.from = f }
        }
        val shots = mutableListOf<Shot>()
        sl.forEachIndexed { i, (b, cnt) ->
            val pk = picks[i] ?: return@forEachIndexed
            val start = beats.times[b]; val end = beats.times[min(beats.times.size - 1, b + cnt)]
            val tr = if (i == 0) ReelTransition.CUT else if (pk.hero) style.transitions[0] else style.transitions[(i + take) % style.transitions.size]
            val (fx, fy, box) = focus(clips[pk.clip], pk.from, pk.pieces.sumOf { it.source })
            shots += Shot(pk.clip, pk.from, start, end - start, pk.pieces, tr, 0.0, style.motion, fx, fy, box, pk.hero, pk.freeze)
        }
        if (shots.isEmpty()) return null
        for (i in 1 until shots.size) if (shots[i].transition.overlaps) {
            val l = minOf(style.transitionBeats * p, 0.4 * shots[i].duration, 0.4 * shots[i - 1].duration, 1.2)
            shots[i] = shots[i].copy(overlap = max(0.12, l))
        }
        val reelEnd = shots.last().end; val ring = 1.4
        val fps = if (clips.any { it.fps >= 50 } || style.id == "sports") 60 else 30
        return Plan(shots, reelEnd + ring, beats.times.filter { it <= reelEnd + 0.001 }, dropTime,
            if (title) first + 0.25 else null, if (title) first + min(3.2, max(1.6, bar * 0.9)) else null, max(first, reelEnd - 0.6), fps)
    }

    /** The part of an upright picture (w×h) shown in an out-shaped frame, zoom ≥ 1 closer, holding the faces. Pixels, top-left. */
    fun crop(w: Double, h: Double, outW: Double, outH: Double, fx: Double, fy: Double, faces: Box?, zoom: Double = 1.0): Box {
        if (w <= 0 || h <= 0 || outW <= 0 || outH <= 0) return Box(0.0, 0.0, w, h)
        val aspect = outW / outH
        var cw = w; var ch = cw / aspect
        if (ch > h) { ch = h; cw = ch * aspect }
        var z = max(1.0, zoom)
        if (faces != null) { val maxZ = min(cw / max(1.0, faces.w * w * 1.25), ch / max(1.0, faces.h * h * 1.35)); z = max(1.0, min(z, maxZ)) }
        cw /= z; ch /= z
        var cx = fx * w; var cy = fy * h
        if (faces != null) {
            val x0 = faces.x * w; val x1 = faces.maxX * w; val y0 = faces.y * h; val y1 = faces.maxY * h
            cx = if (x1 - x0 <= cw) min(max(cx, x1 - cw / 2), x0 + cw / 2) else (x0 + x1) / 2
            cy = if (y1 - y0 <= ch) min(max((y0 + y1) / 2 + ch * 0.08, y1 - ch / 2 + ch * 0.02), y0 + ch / 2) else (y0 + y1) / 2
        }
        cx = min(max(cx, cw / 2), w - cw / 2); cy = min(max(cy, ch / 2), h - ch / 2)
        return Box(cx - cw / 2, cy - ch / 2, cw, ch)
    }

    fun zoom(s: Shot, t: Double, beats: List<Double>): Double {
        val dt = t - s.start; val u = (dt / max(0.1, s.duration)).coerceIn(0.0, 1.0)
        var z = when (s.motion) {
            ReelMotion.PUSH -> 1.0 + 0.1 * u
            ReelMotion.DRIFT -> 1.06
            ReelMotion.HANDHELD -> 1.05
            ReelMotion.BEAT -> 1.03 + (beats.lastOrNull { it <= t + 0.0005 }?.let { b -> if (t - b < 0.3) 0.07 * exp(-(t - b) * 9) else 0.0 } ?: 0.0)
            ReelMotion.STILL -> 1.0
        }
        if (s.transition == ReelTransition.PUNCH && dt >= 0 && dt < 0.35) z += 0.16 * (1 - dt / 0.35).pow(2)
        if (s.hero && s.motion != ReelMotion.PUSH) z += 0.05 * u
        return z
    }

    fun nudge(s: Shot, t: Double): Pair<Double, Double> {
        val dt = t - s.start
        var x = 0.0; var y = 0.0
        when (s.motion) {
            ReelMotion.DRIFT -> x = 0.018 * (dt / max(0.1, s.duration) - 0.5) * 2
            ReelMotion.HANDHELD -> { x = 0.006 * sin(dt * 2.1 + s.clip); y = 0.005 * sin(dt * 1.7 + 1.3) }
            else -> {}
        }
        val f = s.freezeAt
        if (f != null && t >= f && t - f < 0.45) { val k = exp(-(t - f) * 7); x += 0.022 * k * sin((t - f) * 70); y += 0.016 * k * kotlin.math.cos((t - f) * 61) }
        return x to y
    }

    /** The beats of the person's song from where it starts (iPhone ReelAnalyzer.songBeats). */
    fun songBeats(energy: FloatArray, rate: Double, period: Double, start: Double, seconds: Double): Beats {
        if (period <= 0.2) return Beats.steady(0.5, seconds = seconds)
        val times = generateSequence(0.0) { it + period }.takeWhile { it <= seconds + period * 8 }.toList()
        fun e(t: Double): Double {
            val a = ((start + t) * rate).toInt(); val b = ((start + t + period) * rate).toInt()
            if (a < 0 || b <= a || b > energy.size) return 0.0
            var s = 0.0; for (i in a until b) s += energy[i]; return s / (b - a)
        }
        var en = times.map(::e)
        val top = en.maxOrNull() ?: 1.0
        if (top > 0) en = en.map { kotlin.math.sqrt(it / top) }
        val phase = (0 until 4).maxBy { p0 -> (p0 until en.size step 4).sumOf { en[it] } }
        var drop: Double? = null; var jump = 0.12
        val n = times.indexOfFirst { it >= seconds }.let { if (it < 0) times.size else it }
        var b = phase + 4
        while (b < max(phase + 4, n - 8)) {
            if (b >= 4 && b + 4 <= en.size) {
                val before = en.subList(b - 4, b).sum() / 4; val after = en.subList(b, b + 4).sum() / 4
                if (after - before > jump) { jump = after - before; drop = times[b] }
            }
            b += 4
        }
        if (drop == null && n > phase + 8) drop = times[phase + 4]
        return Beats(times, phase, en, drop)
    }
}
