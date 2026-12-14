package com.handytools.app.tools.findphone

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Find My Phone (twin of iOS Engines/PhoneFinder.swift, 12 Dec). Two listeners on the microphone's raw samples, on the
 * phone, nothing recorded or kept:
 * - [Claps]: three to six claps in a steady rhythm that then stop (the iPhone's v11 chain search, line for line).
 * - [Whistle]: one clear whistle held for half a second.
 * Plus [moved] for Phone Guard. Pure Kotlin, no Android types, so the unit tests run on the JVM.
 */
object PhoneFinder {

    /** Phone Guard: picked up = tilted more than 20° from where it lay, or jolted by more than 0.3 g. Readings in g. */
    fun moved(bx: Double, by: Double, bz: Double, nx: Double, ny: Double, nz: Double): Boolean {
        val bl = sqrt(bx * bx + by * by + bz * bz)
        val nl = sqrt(nx * nx + ny * ny + nz * nz)
        if (bl <= 0.1 || nl <= 0.01) return false
        if (abs(nl - 1) > 0.3) return true
        val cos = (bx * nx + by * ny + bz * nz) / (bl * nl)
        return acos(max(-1.0, min(1.0, cos))) * 180 / Math.PI > 20
    }

    private data class Peak(val t: Double, val p: Double, val b: Double, val voiced: Boolean)
    private data class Bang(val t: Double, val p: Double, val voiced: Boolean)
    private data class Frame(val t: Double, val h: Double, val r: Double)
    private data class Waiting(val t: Double, val peak: Double, val bright: Double)

    /** The value 90% of [v] sit below (linear between neighbours, like numpy's percentile). */
    fun p90(v: List<Double>): Double {
        if (v.isEmpty()) return 0.0
        val s = v.sorted()
        val pos = 0.9 * (s.size - 1)
        val lo = pos.toInt()
        val hi = min(lo + 1, s.size - 1)
        val frac = pos - lo
        return s[lo] + (s[hi] - s[lo]) * frac
    }

    /**
     * v12 (14 Dec, twin of the iPhone's): speech and TV set v11 off (a "p", "t" or "k" is a sharp crack too). Each bang
     * waits 120 ms to hear what follows it (a vowel = a syllable, at most one per run), the gaps between the claps must
     * be clearly quieter than the claps, and so must the second after the last one.
     */
    class Claps(val sampleRate: Double, var needed: Int = 3, var sensitivity: Double = 1.0) {
        private val frame = max(64, (sampleRate / 100).toInt())
        private var pending = FloatArray(0)
        private var last = 0f
        private var floor = 0.002
        private var prev = 0.0
        private var now = 0.0
        private var candPeak = 0.0
        private var candT = 0.0
        private var candFrames = 0
        private var candBright = 0.0
        private var hasCand = false
        private var peaks = ArrayList<Peak>()
        private var armedT = 0.0
        private var armedLevel = 0.0
        private var armed = false
        private val hist = ArrayDeque<Frame>()
        private val waiting = ArrayDeque<Waiting>()

        /** Feed samples (any count). True when a clap pattern has just been heard. */
        fun feed(x: FloatArray): Boolean {
            val buf = FloatArray(pending.size + x.size)
            System.arraycopy(pending, 0, buf, 0, pending.size)
            System.arraycopy(x, 0, buf, pending.size, x.size)
            var heard = false
            var start = 0
            while (buf.size - start >= frame) {
                var dd = 0.0
                var ee = 0.0
                var l = last
                for (k in start until start + frame) {
                    val v = buf[k]
                    val d = (v - l).toDouble()
                    dd += d * d
                    ee += v.toDouble() * v.toDouble()
                    l = v
                }
                start += frame
                last = l
                val h = sqrt(dd / frame) + 1e-7
                val r = sqrt(ee / frame) + 1e-7
                if (step(h, r)) heard = true
            }
            pending = buf.copyOfRange(start, buf.size)
            return heard
        }

        private fun step(h: Double, r: Double): Boolean {
            var heard = false
            now += frame / sampleRate
            hist.addLast(Frame(now, h, r))
            while (hist.isNotEmpty() && now - hist.first().t > 6.5) hist.removeFirst()
            while (waiting.isNotEmpty() && now - waiting.first().t >= 0.12) {
                val w = waiting.removeFirst()
                sharp(w.t, w.peak, w.bright, voiced(w.t))
            }
            if (hasCand) {
                val peak = max(candPeak, h)
                val bright = max(candBright, h / r)
                if (h < 0.3 * peak && candFrames >= 1) {
                    hasCand = false
                    waiting.addLast(Waiting(candT, peak, bright))
                } else if (candFrames >= 9) {
                    hasCand = false   // too long to be a clap
                } else {
                    candPeak = peak; candBright = bright; candFrames += 1
                }
            } else if (h > max(floor * 4 / sensitivity, 0.006 / sensitivity) && h > prev * 1.8) {
                hasCand = true; candPeak = h; candT = now; candFrames = 0; candBright = h / r
            }
            if (!hasCand) {
                floor = if (h > floor) floor * 0.995 + h * 0.005 else floor * 0.95 + h * 0.05
                floor = max(floor, 0.0005)
            }
            prev = h
            if (armed && now - armedT >= 1.0) {
                val ok = stoppedAfter(armedT, armedLevel)
                armed = false; peaks = ArrayList()
                if (ok) heard = true
            }
            return heard
        }

        private fun median(v: List<Double>): Double {
            if (v.isEmpty()) return 0.0
            val s = v.sorted()
            return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
        }

        /** A consonant is followed by its vowel (as loud as the burst, louder than just before); a clap dies away. */
        private fun voiced(t0: Double): Boolean {
            val before = ArrayList<Double>()
            var bangPeak = 0.0
            var afterSum = 0.0
            var afterCount = 0
            for (f in hist) {
                if (f.t >= t0 - 0.06 && f.t < t0 - 0.005) before.add(f.r)
                if (f.t >= t0 - 0.005 && f.t < t0 + 0.035) bangPeak = max(bangPeak, f.r)
                if (f.t >= t0 + 0.04 && f.t < t0 + 0.11) { afterSum += f.r; afterCount += 1 }
            }
            if (bangPeak <= 0.0 || afterCount == 0) return false
            val rb = if (before.isEmpty()) 0.0 else median(before)
            val ra = afterSum / afterCount
            return ra > 0.45 * bangPeak && ra > 1.6 * rb
        }

        /** The second after the last clap must be quiet too: a person stops, a TV keeps going. */
        private fun stoppedAfter(t0: Double, level: Double): Boolean {
            val after = ArrayList<Double>()
            for (f in hist) if (f.t > t0 + 0.15 && f.t <= t0 + 1.0) after.add(f.h)
            if (after.isEmpty()) return true
            return p90(after) < 0.35 * level
        }

        private fun sharp(t0: Double, peak: Double, bright: Double, voiced: Boolean) {
            val kept = ArrayList<Peak>()
            for (e in peaks) if (t0 - e.t < 6) kept.add(e)
            kept.add(Peak(t0, peak, bright, voiced))
            peaks = kept

            var bestLength = 0
            var bestLevel = 0.0
            if (bright >= 0.5) {
                val sharpOnes = ArrayList<Bang>()
                for (e in peaks) if (e.b >= 0.5) sharpOnes.add(Bang(e.t, e.p, e.voiced))
                val chains = ArrayList<List<Bang>>()
                grow(listOf(Bang(t0, peak, voiced)), sharpOnes, peak, chains)
                for (chain in chains) {
                    val level = judge(chain) ?: continue
                    if (chain.size > bestLength || (chain.size == bestLength && level > bestLevel)) {
                        bestLength = chain.size
                        bestLevel = level
                    }
                }
            }
            if (bestLength > 0) {
                armed = true; armedT = t0; armedLevel = bestLevel
            } else if (armed && peak >= 0.8 * armedLevel) {
                armed = false   // something else as sharp: not a clean call
            }
        }

        private fun grow(chain: List<Bang>, events: List<Bang>, end: Double, out: MutableList<List<Bang>>) {
            if (chain.size >= needed) out.add(chain)
            if (chain.size >= 7) return
            val first = chain[0]
            var i = events.size - 1
            while (i >= 0) {
                val e = events[i]
                i -= 1
                val gap = first.t - e.t
                if (gap <= 0.18) continue
                if (gap >= 0.9) break
                if (e.p >= 0.5 * end && e.p <= 2 * end) {
                    val longer = ArrayList<Bang>(chain.size + 1)
                    longer.add(e)
                    longer.addAll(chain)
                    grow(longer, events, end, out)
                }
            }
        }

        private fun judge(chain: List<Bang>): Double? {
            if (chain.size > 6) return null                      // claps stop; music doesn't
            var voicedCount = 0
            for (c in chain) if (c.voiced) voicedCount += 1
            if (voicedCount > 1) return null                     // syllables, not claps
            val gaps = ArrayList<Double>()
            for (i in 1 until chain.size) gaps.add(chain[i].t - chain[i - 1].t)
            val longest = gaps.maxOrNull() ?: return null
            val shortest = gaps.minOrNull() ?: return null
            if (longest >= 2 * shortest) return null
            val loud = chain.map { it.p }
            val level = median(loud)
            val top = loud.max()
            val low = loud.min()
            if (top > 2.5 * low) return null
            val start = chain[0].t
            val finish = chain[chain.size - 1].t
            val around = ArrayList<Double>()
            for (e in peaks) {
                var inChain = false
                for (c in chain) if (c.t == e.t) inChain = true
                if (inChain) continue
                if (e.t >= start - 0.8 && e.t <= finish) around.add(e.p)
                if (e.t >= start - 0.8 && e.t < start - 0.02 && e.p >= 0.8 * level) return null   // a bang just before
            }
            if (around.size >= 2) {
                val room = median(around)
                if (level < 1.4 * room || low < 1.15 * room) return null   // must stand out from the other sounds
            }
            // Between the claps it must be clearly quieter than the claps (each clap's own 150 ms left out).
            val between = ArrayList<Double>()
            for (f in hist) {
                if (f.t <= start || f.t >= finish) continue
                var nearClap = false
                for (c in chain) if (f.t >= c.t - 0.02 && f.t <= c.t + 0.15) nearClap = true
                if (!nearClap) between.add(f.h)
            }
            if (between.isNotEmpty() && p90(between) > 0.35 * level) return null
            return level
        }
    }

    /** A near-pure tone between 700 Hz and 4.2 kHz, steady to within 12% slice to slice, held for half a second. */
    class Whistle(val sampleRate: Double, var sensitivity: Double = 1.0) {
        private val frame = max(128, (sampleRate * 0.02).toInt())
        private var pending = FloatArray(0)
        private var run = 0
        private var pitch = 0.0

        fun feed(x: FloatArray): Boolean {
            val buf = FloatArray(pending.size + x.size)
            System.arraycopy(pending, 0, buf, 0, pending.size)
            System.arraycopy(x, 0, buf, pending.size, x.size)
            var heard = false
            var start = 0
            while (buf.size - start >= frame) {
                val w = buf.copyOfRange(start, start + frame)
                start += frame
                var ee = 0.0
                for (v in w) ee += v.toDouble() * v.toDouble()
                val rms = sqrt(ee / frame)
                var ok = false
                if (rms > 0.01 / sensitivity) {
                    var zc = 0
                    for (i in 1 until w.size) if ((w[i] < 0) != (w[i - 1] < 0)) zc += 1
                    val f = zc * sampleRate / (2.0 * frame)
                    if (f >= 700 && f <= 4200) {
                        val lag = (sampleRate / f).roundToInt()
                        if (lag > 0 && lag < w.size / 2) {
                            var ab = 0.0; var aa = 0.0; var bb = 0.0
                            for (i in 0 until w.size - lag) {
                                val a = w[i].toDouble(); val b = w[i + lag].toDouble()
                                ab += a * b; aa += a * a; bb += b * b
                            }
                            val c = ab / (sqrt(aa * bb) + 1e-12)
                            if (c > 0.85 && (run == 0 || abs(f - pitch) < 0.12 * pitch)) { ok = true; pitch = f }
                        }
                    }
                }
                run = if (ok) run + 1 else 0
                if (run.toDouble() * frame / sampleRate >= 0.5) { run = 0; heard = true }
            }
            pending = buf.copyOfRange(start, buf.size)
            return heard
        }
    }
}

/**
 * Ringing at full alarm volume, then putting the volume back (14 Dec, twin of the iPhone's VolumeBoost; Manan's phone
 * rang silently with its volume at zero). Levels are the alarm stream's steps (0..max). Pure, for the JVM tests.
 */
class VolumeBoost {
    var saved: Int? = null
        private set
    var setTo: Int? = null
        private set

    /** Ringing starts: remember the level (only the first time) and ring at [max]. */
    fun begin(current: Int, max: Int): Int {
        if (saved == null) saved = current
        setTo = max
        return max
    }

    /** Ringing stops: the level to put back, or null (nothing to put back, or the person moved it themselves). */
    fun end(current: Int): Int? {
        val s = saved
        val t = setTo
        saved = null
        setTo = null
        if (s == null || t == null) return null
        if (current != t) return null
        if (current == s) return null
        return s
    }
}

/** The evening reminder: the next 8 PM strictly after [now] (milliseconds), in [zone]. */
object FindNudge {
    const val HOUR = 20
    fun next(now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault(), hour: Int = HOUR): Long {
        val c = java.util.Calendar.getInstance(zone)
        c.timeInMillis = now
        c.set(java.util.Calendar.HOUR_OF_DAY, hour)
        c.set(java.util.Calendar.MINUTE, 0)
        c.set(java.util.Calendar.SECOND, 0)
        c.set(java.util.Calendar.MILLISECOND, 0)
        if (c.timeInMillis <= now) c.add(java.util.Calendar.DAY_OF_MONTH, 1)
        return c.timeInMillis
    }
}
