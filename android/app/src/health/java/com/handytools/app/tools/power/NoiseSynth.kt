package com.handytools.app.tools.power

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Sleep sounds, all synthesised live on the phone (no audio files, so nothing ever loops audibly) — the iPhone's
 * NoiseSynth (Rest.swift) sample for sample: noise colours, nature (rain, rain on a roof, a storm, waves, a stream,
 * wind, birdsong, crickets, a campfire), steady rumbles (a fan, a plane cabin, a train) and calm tones (a singing bowl,
 * a slow warm pad, wind chimes, a music box, a heartbeat, the womb). Every sound is stereo and levelled to about the
 * same loudness, so a mix of two or three stays balanced. Plain Kotlin, no Android: unit-tested off the phone.
 */
object NoiseSynth {
    /** The first six keep the iPhone's numbers so a mix code ("4:0.80,11:0.55") means the same sounds on both phones. */
    enum class Kind(val title: String, val gain: Double) {
        WHITE("White", 0.76), PINK("Pink", 0.99), BROWN("Brown", 1.2), FAN("Fan", 0.84), RAIN("Rain", 2.11), OCEAN("Ocean", 0.79),
        THUNDER("Thunderstorm", 1.01), STREAM("Stream", 0.9), WIND("Wind", 1.09), FOREST("Forest", 3.06), CRICKETS("Crickets", 5.62),
        CAMPFIRE("Campfire", 1.03), CABIN("Plane cabin", 0.51), TRAIN("Train", 1.06),
        BOWL("Singing bowl", 1.91), PAD("Deep calm", 1.89), CHIMES("Wind chimes", 1.25), MUSIC_BOX("Music box", 3.0),
        HEARTBEAT("Heartbeat", 1.25), WOMB("Womb", 0.93), ROOF_RAIN("Roof rain", 0.9);

        val group: Group get() = Group.entries.firstOrNull { this in it.kinds } ?: Group.NOISE
    }

    /** The three shelves on the Sounds page — always whole rows of three. */
    enum class Group(val title: String, val blurb: String) {
        NATURE("Nature", "Rain, waves, wind and wild things."),
        NOISE("Noise", "Steady sound that hides traffic and snoring."),
        CALM("Calm", "Slow tones and heartbeats to breathe with.");

        val kinds: List<Kind> get() = when (this) {
            NATURE -> listOf(Kind.RAIN, Kind.ROOF_RAIN, Kind.THUNDER, Kind.OCEAN, Kind.STREAM, Kind.WIND, Kind.FOREST, Kind.CRICKETS, Kind.CAMPFIRE)
            NOISE -> listOf(Kind.WHITE, Kind.PINK, Kind.BROWN, Kind.FAN, Kind.CABIN, Kind.TRAIN)
            CALM -> listOf(Kind.BOWL, Kind.PAD, Kind.CHIMES, Kind.MUSIC_BOX, Kind.HEARTBEAT, Kind.WOMB)
        }
    }

    /** Ready-made mixes: one tap plays two or three sounds that belong together. */
    data class Mix(val id: String, val title: String, val layers: List<Pair<Kind, Double>>)

    const val MAX_LAYERS = 3
    val mixes = listOf(
        Mix("cabin", "Cosy cabin", listOf(Kind.ROOF_RAIN to 0.8, Kind.CAMPFIRE to 0.6)),
        Mix("summer", "Summer night", listOf(Kind.CRICKETS to 0.7, Kind.STREAM to 0.45, Kind.WIND to 0.25)),
        Mix("beach", "Ocean breeze", listOf(Kind.OCEAN to 0.85, Kind.WIND to 0.3)),
        Mix("deep", "Deep sleep", listOf(Kind.BROWN to 0.7, Kind.PAD to 0.35)),
        Mix("meditate", "Meditate", listOf(Kind.BOWL to 0.7, Kind.STREAM to 0.35, Kind.CHIMES to 0.3)),
        Mix("baby", "Baby sleep", listOf(Kind.WOMB to 0.8, Kind.MUSIC_BOX to 0.35)),
    )

    /** One sound in the mix and its level. */
    data class Layer(val kind: Kind, val level: Double)

    /** "4:0.80,11:0.55" — sound number and level (the iPhone's format). */
    fun encode(layers: List<Layer>): String = layers.joinToString(",") { "${it.kind.ordinal}:" + String.format(java.util.Locale.US, "%.2f", it.level) }
    fun decode(s: String): List<Layer> {
        val out = mutableListOf<Layer>()
        for (part in s.split(",")) {
            val f = part.split(":")
            if (f.size != 2) continue
            val n = f[0].trim().toIntOrNull() ?: continue
            val k = Kind.entries.getOrNull(n) ?: continue
            val v = f[1].trim().toDoubleOrNull() ?: continue
            if (out.any { it.kind == k }) continue
            out += Layer(k, v.coerceIn(0.0, 1.0))
        }
        return out.take(MAX_LAYERS)
    }

    /**
     * Tap a sound: on if it's off, off if it's on. A fourth sound replaces the one added first. Returns the new mix
     * and the sound that made way (for the one-line note), if any.
     */
    fun toggle(layers: List<Layer>, k: Kind): Pair<List<Layer>, Kind?> {
        if (layers.any { it.kind == k }) return layers.filter { it.kind != k } to null
        var l = layers
        var gone: Kind? = null
        if (l.size >= MAX_LAYERS) { gone = l.first().kind; l = l.drop(1) }
        return (l + Layer(k, if (l.isEmpty()) 0.8 else 0.55)) to gone
    }

    fun isMix(layers: List<Layer>, m: Mix): Boolean = layers.map { it.kind }.toSet() == m.layers.map { it.first }.toSet()

    private class Voice { var f = 0.0; var ph = 0.0; var a = 0.0; var dec = 0.0; var glide = 1.0; var pan = 0.5 }
    private class SVF { var low = 0.0; var band = 0.0 }
    private class Bird { var next = 0.0; var start = 0.0; var dur = 0.0; var f0 = 0.0; var f1 = 0.0; var amp = 0.0; var pan = 0.5; var ph = 0.0; var notes = 0; var species = 0 }

    /** Filter coefficients, worked out once per sample rate instead of every sample. */
    private class Consts(val fs: Double) {
        private fun c(hz: Double) = if (fs > 0) 1 - exp(-2 * PI * hz / fs) else 0.0
        private fun d(ms: Double) = if (fs > 0) exp(-1 / (ms * 0.001 * fs)) else 0.0
        val c140 = c(140.0); val c260 = c(260.0); val c300 = c(300.0); val c600 = c(600.0); val c700 = c(700.0); val c900 = c(900.0)
        val c1500 = c(1500.0); val c7000 = c(7000.0)
        val d3 = d(3.0); val d4 = d(4.0); val d5 = d(5.0); val d7 = d(7.0); val d12 = d(12.0); val d22 = d(22.0)
    }

    private val streamBands = doubleArrayOf(550.0, 1300.0, 3000.0)
    private val cricketHz = doubleArrayOf(4300.0, 4800.0, 3900.0); private val cricketEvery = doubleArrayOf(0.52, 0.41, 0.66)
    private val cricketOffset = doubleArrayOf(0.0, 0.17, 0.31); private val cricketPan = doubleArrayOf(0.2, 0.8, 0.5); private val cricketAmp = doubleArrayOf(0.16, 0.12, 0.09)
    private val trainPattern = doubleArrayOf(0.0, 0.13, 0.86, 0.99)
    private val bowlNotes = doubleArrayOf(174.6, 196.0, 220.0, 261.6)
    private val bowlRatio = doubleArrayOf(1.0, 2.71, 5.15, 8.4); private val bowlGain = doubleArrayOf(1.0, 0.45, 0.22, 0.08); private val bowlDecay = doubleArrayOf(16.0, 10.0, 5.0, 3.0)
    private val padChords = doubleArrayOf(110.0, 164.8, 246.9, 261.6, 87.3, 130.8, 164.8, 220.0, 130.8, 196.0, 293.7, 329.6, 98.0, 146.8, 246.9, 293.7)
    private val chimeNotes = doubleArrayOf(1046.5, 1174.7, 1318.5, 1568.0, 1760.0, 2093.0)
    private val chimeRatio = doubleArrayOf(1.0, 2.76, 5.4); private val chimeGain = doubleArrayOf(1.0, 0.4, 0.18); private val chimeDecay = doubleArrayOf(4.0, 2.5, 1.2)
    private val pentatonic = intArrayOf(0, 2, 4, 7, 9, 12, 14, 16, 19, 21)
    private val melodySteps = intArrayOf(-2, -1, 1, 2)
    private val boxRatio = doubleArrayOf(1.0, 2.0, 3.0, 4.2); private val boxGain = doubleArrayOf(1.0, 0.32, 0.1, 0.07); private val boxDecay = doubleArrayOf(1.8, 1.0, 0.6, 0.35)

    /**
     * One sound's running state: filters, a pool of ringing tones, and its own random numbers. [frame] writes one
     * stereo sample into [out]. Everything lives in fixed-size storage that [reset] clears in place, so the audio thread
     * never allocates.
     */
    class State(seed: Long? = null) {
        private var rng: Long = (seed ?: System.nanoTime() xor 0x5DEECE66DL) or 1L
        var t = 0.0; private set
        private var k = Consts(0.0)
        private val pb0 = DoubleArray(2); private val pb1 = DoubleArray(2); private val pb2 = DoubleArray(2)
        private val br = DoubleArray(4)
        private val p = DoubleArray(8)
        private val env = DoubleArray(2)
        private val aux = DoubleArray(8)
        private val sv = Array(6) { SVF() }
        private val v = Array(32) { Voice() }
        private val dv = DoubleArray(4) { 0.5 }; private val dt = DoubleArray(4) { 0.5 }
        private val bird = Array(2) { Bird() }
        private val ph = DoubleArray(8); private val pf = DoubleArray(4)
        private var nextEv = 0.0; private var t0 = 0.0; private var step = 0; private var idx = 0
        private var L = 0.0; private var R = 0.0

        /** Start the sound over without allocating (when a mix slot changes sound). */
        fun reset() {
            t = 0.0; nextEv = 0.0; t0 = 0.0; step = 0; idx = 0
            pb0.fill(0.0); pb1.fill(0.0); pb2.fill(0.0); br.fill(0.0); p.fill(0.0); env.fill(0.0); aux.fill(0.0)
            sv.forEach { it.low = 0.0; it.band = 0.0 }
            v.forEach { it.f = 0.0; it.ph = 0.0; it.a = 0.0; it.dec = 0.0; it.glide = 1.0; it.pan = 0.5 }
            dv.fill(0.5); dt.fill(0.5)
            bird.forEach { it.next = 0.0; it.start = 0.0; it.dur = 0.0; it.f0 = 0.0; it.f1 = 0.0; it.amp = 0.0; it.pan = 0.5; it.ph = 0.0; it.notes = 0; it.species = 0 }
            ph.fill(0.0); pf.fill(0.0)
        }

        /** One stereo sample, levelled and softly limited (never past ±1), into out[0] (left) and out[1] (right). */
        fun frame(kind: Kind, fs: Double, out: FloatArray) {
            if (k.fs != fs) k = Consts(fs)
            L = 0.0; R = 0.0
            val t = this.t
            this.t += 1 / fs
            when (kind) {
                Kind.WHITE -> { L = wn() * 0.35; R = wn() * 0.35 }
                Kind.PINK -> { val a = wn(); L = pink(0, a) * 0.5; val b = wn(); R = pink(1, b) * 0.5 }
                Kind.BROWN -> { val a = wn(); L = brown(0, a); val b = wn(); R = brown(1, b) }
                Kind.FAN -> {
                    val w = 1 + 0.12 * sin(2 * PI * 3.1 * t)
                    val hum = 0.025 * sin(2 * PI * 100 * t)
                    for (c in 0..1) {
                        val w0 = wn(); val n = brown(c, w0) * w
                        val x = pole(p, c, n, 0.08) * 1.6 + hum
                        if (c == 0) L = x else R = x
                    }
                }
                Kind.RAIN -> {
                    val swell = 0.85 + 0.3 * drift(0, 0.2, 0.3, fs)
                    for (c in 0..1) {
                        val w0 = wn(); val bed = pink(c, w0) * 0.32 * swell
                        val hp = bed - pole(p, c, bed, k.c300)
                        val dr = drops(c, 140.0, 1000.0, 3600.0, k.d4, 0.9, fs)
                        val x = pole(p, 2 + c, hp + dr, k.c7000)
                        if (c == 0) L = x else R = x
                    }
                }
                Kind.ROOF_RAIN -> {
                    for (c in 0..1) {
                        val w0 = wn(); val w1 = wn()
                        val n = brown(c, w0) * 0.9 + pink(c, w1) * 0.5
                        val bed = pole(p, c, n, k.c900)
                        val x = bed + drops(c, 260.0, 500.0, 2400.0, k.d7, 1.0, fs)
                        if (c == 0) L = x else R = x
                    }
                    if (t >= nextEv) {
                        val r1 = rnd(); val r2 = rnd(); val r3 = rnd()
                        nextEv = t + 0.7 + 2.2 * r1
                        trigger(650 + 450 * r2, 0.16, 0.12, exp(ln(1.7) / (0.04 * fs)), 0.2 + 0.6 * r3, fs)
                    }
                    voices(fs)
                }
                Kind.THUNDER -> {
                    for (c in 0..1) {
                        val w0 = wn(); val w1 = wn()
                        val pn = pink(c, w0) * 0.4; val bn = brown(c, w1)
                        val low = pole(p, 2 + c, bn, k.c600) * 0.4
                        val x = pn + low + drops(c, 220.0, 1200.0, 4500.0, k.d5, 0.9, fs)
                        if (c == 0) L = x else R = x
                    }
                    if (nextEv == 0.0) { val r = rnd(); nextEv = 2.5 + 3 * r }
                    if (t >= nextEv) {
                        val r1 = rnd(); val r2 = rnd(); val r3 = rnd(); val r4 = rnd()
                        t0 = t; aux[4] = 4 + 5 * r1; aux[5] = 0.5 + 0.5 * r2; aux[6] = r3; nextEv = t + 10 + 16 * r4
                    }
                    val tt = t - t0
                    if (t0 > 0 && tt < aux[4] * 2.5) {
                        val roll = 0.55 + 0.45 * drift(1, 3.0, 4.0, fs)
                        val rise = 1 - exp(-tt / 0.06)
                        val e = rise * exp(-tt / (aux[4] * 0.4)) * roll * aux[5]
                        val crack = exp(-tt / 0.18) * aux[5]
                        for (c in 0..1) {
                            val w0 = wn(); val b = brown(2 + c, w0)
                            val r1 = pole(p, 6 + c, b, k.c140)
                            val rum = pole(p, 4 + c, r1, k.c140) * 2.2
                            val w1 = wn(); val cr = band(sv[2 + c], w1, 900.0, 1.2, fs) * crack * 0.5
                            val pan = if (c == 0) 1 - 0.5 * aux[6] else 0.5 + 0.5 * aux[6]
                            val x = (rum * e + cr) * pan
                            if (c == 0) L += x else R += x
                        }
                    }
                }
                Kind.OCEAN -> {
                    if (t >= nextEv) {
                        val r1 = rnd(); val r2 = rnd()
                        t0 = t; aux[4] = 7 + 5 * r1; nextEv = t + aux[4]; aux[5] = 0.7 + 0.3 * r2
                    }
                    for (c in 0..1) {
                        var u = (t - t0) / aux[4] - c * 0.035
                        if (u < 0) u += 1
                        var e = if (u < 0.55) (u / 0.55).pow(2) else exp(-(u - 0.55) * 5.5)
                        e *= aux[5]
                        val w0 = wn(); val pn = pink(c, w0) * 1.6
                        val body = pole(p, c, pn, 0.015 + 0.22 * e) * (0.25 + 0.95 * e)
                        var foam = 0.0
                        if (u > 0.55) { val a = wn(); val b = wn(); foam = (a - pole(p, 2 + c, b, 0.3)) * e * 0.08 }
                        val w2 = wn(); val bd = brown(c, w2)
                        val deep = pole(p, 4 + c, bd, 0.05) * 0.35
                        val x = body + foam + deep
                        if (c == 0) L = x else R = x
                    }
                }
                Kind.STREAM -> {
                    for (c in 0..1) {
                        val w0 = wn(); val pn = pink(c, w0)
                        var x = 0.0
                        for (b in 0..2) {
                            val m = drift(b, 14.0, 60.0, fs)
                            val hz = streamBands[b] * (1 + 0.1 * c)
                            val babble = (0.15 + 0.85 * m * m) * 0.9
                            x += band(sv[c * 3 + b], pn, hz, 0.35, fs) * babble
                        }
                        x += pn * 0.08
                        if (c == 0) L = x else R = x
                    }
                    if (rnd() < 7 / fs) {
                        val r1 = rnd(); val r2 = rnd(); val r3 = rnd()
                        trigger(280 + 600 * r1, 0.07 + 0.08 * r2, 0.05, exp(ln(2.2) / (0.05 * fs)), r3, fs)
                    }
                    voices(fs)
                }
                Kind.WIND -> {
                    val g = drift(0, 0.25, 0.35, fs)
                    for (c in 0..1) {
                        val w0 = wn(); val w1 = wn()
                        val n = brown(c, w0) * 0.6 + pink(c, w1) * 0.6
                        val bp = band(sv[c], n, (230 + 650 * g) * (1 + 0.07 * c), 0.28, fs)
                        val lo = pole(p, c, n, 0.01)
                        val x = bp * (0.25 + 1.1 * g) + lo * 0.6
                        if (c == 0) L = x else R = x
                    }
                }
                Kind.FOREST -> {
                    val rustle = 0.4 + 0.6 * drift(0, 0.4, 0.5, fs)
                    for (c in 0..1) {
                        val w0 = wn(); val pn = pink(c, w0)
                        val hp = pn - pole(p, c, pn, k.c1500)
                        val w1 = wn(); val bn = brown(c, w1)
                        val x = hp * 0.22 * rustle + pole(p, 2 + c, bn, 0.02) * 0.25
                        if (c == 0) L = x else R = x
                    }
                    for (b in 0..1) sing(b, t, fs)
                }
                Kind.CRICKETS -> {
                    for (c in 0..1) {
                        val w0 = wn(); val bn = brown(c, w0)
                        val x = pole(p, c, bn, 0.03) * 0.1
                        if (c == 0) L = x else R = x
                    }
                    for (i in 0..2) {
                        val act = drift(i, 0.08, 0.6, fs)
                        if (act < 0.25) continue
                        val ct = (t + cricketOffset[i]).rem(cricketEvery[i])
                        val pulse = (ct / 0.032).toInt(); val pt = ct.rem(0.032)
                        if (pulse < 3 && pt < 0.014) {
                            val carrier = sin(2 * PI * cricketHz[i] * t)
                            val shape = sin(PI * pt / 0.014)
                            val fadeIn = min(1.0, (act - 0.25) * 3)
                            val x = carrier * shape * cricketAmp[i] * fadeIn
                            val pan = cricketPan[i] * PI / 2
                            L += x * cos(pan); R += x * sin(pan)
                        }
                    }
                }
                Kind.CAMPFIRE -> {
                    val fl = drift(0, 2.0, 3.0, fs); val burst = drift(1, 0.5, 1.0, fs)
                    for (c in 0..1) {
                        val w0 = wn(); val bn = brown(c, w0)
                        val r1 = pole(p, c, bn, k.c260)
                        val roar = pole(p, 2 + c, r1, k.c260) * (1.2 + 0.8 * fl)
                        val w1 = wn(); val w2 = wn()
                        val hiss = (w1 - pole(p, 4 + c, w2, 0.5)) * 0.012
                        if (rnd() < (6 + 50 * burst * burst * burst) / fs) { val r = rnd(); val f = rnd(); env[c] = 0.9 * r * r * r; aux[c] = 1500 + 4500 * f }
                        env[c] *= k.d3
                        val w3 = wn(); val ex = w3 * env[c]
                        val crack = band(sv[c], ex, aux[c], 0.7, fs) * 1.4
                        val x = roar + hiss + crack
                        if (c == 0) L = x else R = x
                    }
                    if (rnd() < 0.35 / fs) { val r1 = rnd(); val r2 = rnd(); trigger(160 + 120 * r1, 0.25, 0.04, 0.9999, r2, fs) }
                    voices(fs)
                }
                Kind.CABIN -> {
                    val wob = 1 + 0.06 * sin(2 * PI * 0.07 * t)
                    val tone = 0.02 * sin(2 * PI * 78 * t) + 0.012 * sin(2 * PI * 156.4 * t)
                    for (c in 0..1) {
                        val w0 = wn(); val w1 = wn()
                        val n = pink(c, w0) * 0.9 + brown(c, w1)
                        val x = pole(p, c, n, k.c700) * 1.3 * wob + tone
                        if (c == 0) L = x else R = x
                    }
                }
                Kind.TRAIN -> {
                    val sway = 0.8 + 0.2 * sin(2 * PI * 0.31 * t)
                    for (c in 0..1) {
                        val w0 = wn(); val bn = brown(c, w0)
                        val r1 = pole(p, c, bn, k.c300)
                        val x = pole(p, 2 + c, r1, k.c300) * 1.8 * sway
                        if (c == 0) L = x else R = x
                    }
                    if (t >= nextEv) {
                        val strength = if (idx % 2 == 1) 0.75 else 1.0
                        env[0] = 1.3 * strength; env[1] = 1.2 * strength
                        trigger(85.0, 0.4 * strength, 0.12, 0.99995, 0.5, fs)
                        val nx = (idx + 1) % 4
                        if (nx == 0) t0 += 1.72
                        val j = wn()
                        nextEv = t0 + trainPattern[nx] + 0.008 * j; idx = nx
                    }
                    for (c in 0..1) {
                        env[c] *= k.d22
                        val w0 = wn(); val ex = w0 * env[c]
                        val x = band(sv[c], ex, 1700.0, 0.8, fs)
                        if (c == 0) L += x else R += x
                    }
                    voices(fs)
                }
                Kind.BOWL -> {
                    if (t >= nextEv) {
                        val r1 = rnd(); val r2 = rnd(); val r3 = rnd()
                        nextEv = t + 8 + 6 * r1
                        strike(bowlNotes[min(3, (r2 * 4).toInt())], 0.22, bowlRatio, bowlGain, bowlDecay, 4, 0.35 + 0.3 * r3, 0.7, fs)
                        env[0] = 0.12
                    }
                    env[0] *= k.d12
                    val w0 = wn(); val mallet = pole(p, 0, w0, 0.1) * env[0]
                    val w1 = wn(); val pn = pink(0, w1)
                    val air = pole(p, 2, pn, 0.05) * 0.04
                    L = mallet + air; R = mallet + air
                    voices(fs)
                }
                Kind.PAD -> {
                    if (t >= nextEv) { nextEv = t + 16; if (t > 0) idx = (idx + 1) % 4 }
                    if (pf[0] == 0.0) for (i in 0..3) pf[i] = padChords[i]
                    for (i in 0..3) {
                        pf[i] += (padChords[idx * 4 + i] - pf[i]) * (1 / (2.5 * fs))
                        val rate = 0.05 + 0.013 * i
                        val lfo = 0.6 + 0.4 * sin(2 * PI * rate * t + i * 1.7)
                        ph[i] += pf[i] * 1.0015 / fs; ph[i] -= floor(ph[i])
                        ph[4 + i] += pf[i] * 0.9985 / fs; ph[4 + i] -= floor(ph[4 + i])
                        val a = sin(2 * PI * ph[i]) + 0.15 * sin(4 * PI * ph[i])
                        val b = sin(2 * PI * ph[4 + i]) + 0.15 * sin(4 * PI * ph[4 + i])
                        val amp = 0.07 * lfo * (if (i == 0) 1.2 else 1.0)
                        L += (a * 0.7 + b * 0.3) * amp; R += (a * 0.3 + b * 0.7) * amp
                    }
                    val w0 = wn(); val w1 = wn()
                    val p0 = pink(0, w0); val p1 = pink(1, w1)
                    L += pole(p, 0, p0, 0.03) * 0.03; R += pole(p, 1, p1, 0.03) * 0.03
                }
                Kind.CHIMES -> {
                    val gst = drift(0, 0.3, 0.4, fs)
                    for (c in 0..1) {
                        val w0 = wn(); val w1 = wn()
                        val n = brown(c, w0) * 0.6 + pink(c, w1) * 0.5
                        val bp = band(sv[c], n, (260 + 500 * gst) * (1 + 0.07 * c), 0.3, fs)
                        val lo = pole(p, c, n, 0.01)
                        val x = bp * (0.15 + 0.6 * gst) + lo * 0.3
                        if (c == 0) L = x else R = x
                    }
                    val r0 = rnd()
                    if (step == 0 || r0 < (0.25 + 3.0 * gst * gst) / fs) {
                        step = 1
                        val r1 = rnd(); val r2 = rnd(); val r3 = rnd()
                        strike(chimeNotes[min(5, (r1 * 6).toInt())], 0.06 + 0.07 * r2, chimeRatio, chimeGain, chimeDecay, 3, r3, 0.0, fs)
                    }
                    voices(fs)
                }
                Kind.MUSIC_BOX -> {
                    if (t >= nextEv) {
                        val n = step; step += 1
                        nextEv = t + (if (n % 8 == 7) 0.84 else 0.42)
                        if (n == 0) idx = 4
                        val r0 = rnd()
                        if (r0 > 0.12 || n == 0) {
                            if (n > 0) { val r = rnd(); idx += melodySteps[min(3, (r * 4).toInt())] }
                            if (idx < 0) idx = 1
                            if (idx > 9) idx = 8
                            val r2 = rnd()
                            strike(523.25 * 2.0.pow(pentatonic[idx] / 12.0), 0.11, boxRatio, boxGain, boxDecay, 4, 0.3 + 0.4 * r2, 0.0, fs)
                        }
                        if (n % 4 == 0) strike(261.63 * 2.0.pow((if (n % 8 == 0) 0 else 7) / 12.0), 0.07, boxRatio, boxGain, boxDecay, 3, 0.5, 0.0, fs)
                    }
                    voices(fs)
                }
                Kind.HEARTBEAT, Kind.WOMB -> {
                    val period = if (kind == Kind.HEARTBEAT) 1.0 else 0.86
                    val tb = t.rem(period)
                    var f = 0.0; var e = 0.0; var heart = 0.0
                    if (tb < 0.12) { val s = sin(PI * tb / 0.12); e = s * s; f = 58 - 120 * tb }
                    else if (tb >= 0.27 && tb < 0.37) { val u = (tb - 0.27) / 0.1; val s = sin(PI * u); e = 0.7 * s * s; f = 72 - 160 * (tb - 0.27) }
                    if (f > 0) { ph[0] += f / fs; ph[0] -= floor(ph[0]); heart = sin(2 * PI * ph[0]) * e } else ph[0] = 0.0
                    val pulse = exp(-tb / 0.28)
                    for (c in 0..1) {
                        val w0 = wn(); val bn = brown(c, w0)
                        val r1 = pole(p, c, bn, k.c300)
                        val wh = pole(p, 2 + c, r1, k.c300)
                        val x = if (kind == Kind.HEARTBEAT) heart * 0.55 + wh * 0.5 else wh * (1.2 + 1.6 * pulse) + heart * 0.18
                        if (c == 0) L = x else R = x
                    }
                }
            }
            val g = kind.gain
            out[0] = tanh(L * g).toFloat(); out[1] = tanh(R * g).toFloat()
        }

        // building blocks

        /** xorshift64*: fast, and plenty random for sound. */
        private fun rnd(): Double {
            var x = rng
            x = x xor (x ushr 12); x = x xor (x shl 25); x = x xor (x ushr 27)
            rng = x
            return ((x * 2685821657736338717L) ushr 11).toDouble() * (1.0 / 9007199254740992.0)
        }
        private fun wn() = rnd() * 2 - 1
        /** Pink noise: Paul Kellet's 3-pole approximation. */
        private fun pink(c: Int, w: Double): Double {
            pb0[c] = 0.99765 * pb0[c] + w * 0.0990460
            pb1[c] = 0.96300 * pb1[c] + w * 0.2965164
            pb2[c] = 0.57000 * pb2[c] + w * 1.0526913
            return (pb0[c] + pb1[c] + pb2[c] + w * 0.1848) * 0.18
        }
        /** Brown noise: a leaky integrator. */
        private fun brown(i: Int, w: Double): Double { br[i] = (br[i] + 0.02 * w) / 1.02; return br[i] * 2.2 }
        /** A slow random wander between 0 and 1 (gusts, flicker, a cricket stopping and starting). */
        private fun drift(i: Int, perSec: Double, speed: Double, fs: Double): Double {
            val r = rnd()
            if (r < perSec / fs) dt[i] = rnd()
            dv[i] += (dt[i] - dv[i]) * speed / fs
            return dv[i]
        }
        private fun pole(y: DoubleArray, i: Int, x: Double, a: Double): Double { y[i] += a * (x - y[i]); return y[i] }
        /** Chamberlin state-variable band-pass (q is damping: smaller rings more). */
        private fun band(f: SVF, x: Double, hz: Double, q: Double, fs: Double): Double {
            val g = 2 * sin(PI * min(hz, fs / 7) / fs)
            f.low += g * f.band
            val hi = x - f.low - q * f.band
            f.band += g * hi
            return f.band
        }
        /** Rain drops: short band-passed noise ticks, each in one ear. */
        private fun drops(c: Int, perSec: Double, lo: Double, hi: Double, decay: Double, amp: Double, fs: Double): Double {
            if (rnd() < perSec / fs) { val r = rnd(); val f = rnd(); env[c] = amp * r * r; aux[c] = lo + (hi - lo) * f }
            env[c] *= decay
            val w = wn(); val x = w * env[c]
            return band(sv[c], x, aux[c], 0.9, fs)
        }
        /** Start a ringing tone on the quietest voice in the pool. */
        private fun trigger(f: Double, a: Double, decaySeconds: Double, glide: Double, pan: Double, fs: Double) {
            var best = 0
            for (i in 1 until v.size) if (v[i].a < v[best].a) best = i
            val o = v[best]
            o.f = f; o.ph = 0.0; o.a = a; o.dec = exp(ln(0.001) / (decaySeconds * fs)); o.glide = glide; o.pan = pan
        }
        /** A struck bowl, chime or tine: inharmonic partials, each its own voice (a twin a touch sharp makes it sing). */
        private fun strike(f: Double, amp: Double, ratio: DoubleArray, gain: DoubleArray, decay: DoubleArray, count: Int, pan: Double, detune: Double, fs: Double) {
            for (i in 0 until min(count, ratio.size)) {
                trigger(f * ratio[i], amp * gain[i], decay[i], 1.0, pan, fs)
                if (detune > 0) trigger(f * ratio[i] + detune * (i + 1), amp * gain[i] * 0.8, decay[i] * 0.9, 1.0, min(1.0, pan + 0.15), fs)
            }
        }
        private fun voices(fs: Double) {
            for (o in v) {
                if (o.a < 1e-5) continue
                val x = sin(2 * PI * o.ph) * o.a
                L += x * cos(o.pan * PI / 2); R += x * sin(o.pan * PI / 2)
                o.ph += o.f / fs; o.ph -= floor(o.ph)
                o.a *= o.dec; o.f *= o.glide
                if (o.f > fs / 3) o.a = 0.0
            }
        }
        /** One bird: a phrase of a few notes, then a pause. Species 0 whistles down, 1 trills, 2 calls two notes. */
        private fun sing(b: Int, t: Double, fs: Double) {
            val bd = bird[b]
            if (bd.notes == 0 && t >= bd.next) {
                val r0 = rnd(); val r1 = rnd(); val r2 = rnd(); val r3 = rnd()
                bd.species = (b + (r0 * 1.6).toInt()) % 3
                bd.notes = if (bd.species == 1) 5 + (4 * r1).toInt() else 2 + (2 * r1).toInt()
                bd.start = t; bd.pan = 0.15 + 0.7 * r2; bd.amp = 0.05 + 0.06 * r3; bd.dur = 0.0
            }
            if (bd.notes > 0) {
                if (bd.dur == 0.0) {
                    val r = rnd()
                    when (bd.species) {
                        0 -> { bd.dur = 0.22 + 0.15 * r; bd.f0 = 3000 + 600 * rnd(); bd.f1 = bd.f0 * 0.72 }
                        1 -> { bd.dur = 0.06 + 0.04 * r; bd.f0 = 3600 + 1400 * rnd(); bd.f1 = bd.f0 * 1.3 }
                        else -> { bd.dur = 0.16; bd.f0 = if (bd.notes % 2 == 1) 2300.0 else 2850.0; bd.f1 = bd.f0 * 1.04 }
                    }
                }
                val u = (t - bd.start) / bd.dur
                if (u >= 0 && u < 1) {
                    var f = bd.f0 + (bd.f1 - bd.f0) * u
                    if (bd.species == 1) f *= 1 + 0.03 * sin(2 * PI * 28 * (t - bd.start))
                    bd.ph += f / fs; bd.ph -= floor(bd.ph)
                    val x = sin(2 * PI * bd.ph) * sin(PI * u) * bd.amp
                    L += x * cos(bd.pan * PI / 2); R += x * sin(bd.pan * PI / 2)
                } else if (u >= 1) {
                    val gap = if (bd.species == 1) 0.035 else 0.12
                    if (u >= 1 + gap / bd.dur) {
                        bd.notes -= 1; bd.start = t; bd.dur = 0.0
                        if (bd.notes == 0) bd.next = t + 1.2 + 4 * rnd()
                    }
                }
            }
        }
    }

    /** Render both channels (for tests and the level check). */
    fun renderStereo(kind: Kind, samples: Int, sampleRate: Double = 44100.0, seed: Long? = null): Pair<FloatArray, FloatArray> {
        val s = State(seed); val l = FloatArray(samples); val r = FloatArray(samples); val f = FloatArray(2)
        for (i in 0 until samples) { s.frame(kind, sampleRate, f); l[i] = f[0]; r[i] = f[1] }
        return l to r
    }

    /**
     * The whole mix, as the player makes it: each layer at its level, summed and softly limited, then the master
     * volume. Used by the player's audio thread and by the tests that check what a mix really sounds like.
     */
    fun mixDown(layers: List<Layer>, samples: Int, sampleRate: Double = 44100.0, master: Double = 0.7, seed: Long = 7L): Pair<FloatArray, FloatArray> {
        val states = layers.mapIndexed { i, _ -> State(seed + i) }
        val l = FloatArray(samples); val r = FloatArray(samples); val f = FloatArray(2)
        for (i in 0 until samples) {
            var a = 0.0; var b = 0.0
            for ((j, lay) in layers.withIndex()) { states[j].frame(lay.kind, sampleRate, f); a += f[0] * lay.level; b += f[1] * lay.level }
            l[i] = (tanh(a) * master).toFloat(); r[i] = (tanh(b) * master).toFloat()
        }
        return l to r
    }

    fun rms(x: FloatArray): Double { var s = 0.0; for (v in x) s += v.toDouble() * v; return kotlin.math.sqrt(s / max(1, x.size)) }
}

/**
 * Decides when the night recorder should capture: sound must rise well above the room's own baseline for a moment,
 * and a clip ends after things have been quiet for a while (the iPhone's SoundEventDetector).
 */
class SoundEventDetector(
    var baselineDB: Double = 35.0,
    val riseDB: Double = 12.0,
    val armSeconds: Double = 0.4,
    val holdSeconds: Double = 8.0,
    val maxSeconds: Double = 60.0,
) {
    enum class Change { NONE, START, STOP }
    data class Event(val start: Double, val end: Double, val peakDB: Double)

    var recording = false; private set
    private var loudSince: Double? = null
    private var lastLoud = 0.0
    private var startedAt = 0.0
    val events = mutableListOf<Event>()
    private var peak = 0.0
    /** The quietest level in each second of the last 20: steady noise (a fan switched on) never dips, snoring does. */
    private val floors = ArrayDeque<Pair<Int, Double>>()

    /** Feed a level at time [t] (seconds). Returns START / STOP when the recording state changes. */
    fun feed(db: Double, t: Double): Change {
        val loud = db > baselineDB + riseDB
        if (!recording) {
            // slowly learn the room while idle so a fan or a snoring partner's hum becomes "normal"
            if (!loud) baselineDB = baselineDB * 0.995 + db * 0.005
            loudSince = if (loud) loudSince ?: t else null
            val s = loudSince
            if (s != null && t - s >= armSeconds) {
                recording = true; startedAt = s; lastLoud = t; peak = db; loudSince = null
                return Change.START
            }
            return Change.NONE
        }
        if (loud) lastLoud = t
        peak = max(peak, db)
        val sec = t.toInt(); val last = floors.lastOrNull()
        if (last != null && last.first == sec) { floors.removeLast(); floors.addLast(sec to minOf(last.second, db)) } else floors.addLast(sec to db)
        while (floors.isNotEmpty() && floors.first().first < sec - 20) floors.removeFirst()
        if (t - lastLoud >= holdSeconds || t - startedAt >= maxSeconds) {
            // A whole clip that never dipped is the room's new normal: a fan coming on was recorded minute after minute until morning.
            val quietest = floors.minOfOrNull { it.second }
            if (loud && quietest != null && quietest > baselineDB + riseDB) baselineDB = quietest
            recording = false; loudSince = null; floors.clear()
            events += Event(startedAt, t, peak)
            return Change.STOP
        }
        return Change.NONE
    }
}

/** "How was the night": the night recorder's clips summed up by hour (the iPhone's RestNight.summary). */
object RestNight {
    data class Clip(val millis: Long, val seconds: Double, val peakDB: Double)
    data class Summary(val count: Int, val seconds: Double, val loudestDB: Double, val busiestHour: Int?, val byHour: List<Pair<Int, Double>>)

    /** The clips from one night (evening 6 pm → next 2 pm), bucketed by the hour they started. */
    fun summary(clips: List<Clip>, ending: java.time.LocalDateTime = java.time.LocalDateTime.now(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Summary? {
        val day = ending.toLocalDate().atStartOfDay()
        val to = day.plusHours(14).atZone(zone).toInstant().toEpochMilli()
        val from = day.minusHours(6).atZone(zone).toInstant().toEpochMilli()
        val night = clips.filter { it.millis in from until to }
        if (night.isEmpty()) return null
        val buckets = mutableMapOf<Int, Double>()
        for (c in night) {
            val h = java.time.Instant.ofEpochMilli(c.millis).atZone(zone).hour
            buckets[h] = (buckets[h] ?: 0.0) + c.seconds
        }
        val order = (18..23) + (0..13)
        val byHour = order.mapNotNull { h -> buckets[h]?.let { h to it } }
        val busiest = byHour.maxByOrNull { it.second }?.first
        return Summary(night.size, night.sumOf { it.seconds }, night.maxOf { it.peakDB }, busiest, byHour)
    }

    /** The next time the bedtime nudge is due, from [now]. */
    fun nextBedtime(hour: Int, minute: Int, now: java.time.LocalDateTime = java.time.LocalDateTime.now()): java.time.LocalDateTime {
        var at = now.toLocalDate().atTime(hour, minute)
        if (!at.isAfter(now)) at = at.plusDays(1)
        return at
    }
}

/** A plain 16-bit mono WAV, so a clip opens in any player and shares anywhere. */
object Wav {
    fun header(rate: Int, dataBytes: Long): ByteArray {
        val b = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()); b.putInt((36 + dataBytes).toInt()); b.put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()); b.putInt(16); b.putShort(1); b.putShort(1); b.putInt(rate); b.putInt(rate * 2); b.putShort(2); b.putShort(16)
        b.put("data".toByteArray()); b.putInt(dataBytes.toInt())
        return b.array()
    }
    fun le(s: ShortArray): ByteArray {
        val out = ByteArray(s.size * 2)
        for (i in s.indices) { out[2 * i] = (s[i].toInt() and 0xff).toByte(); out[2 * i + 1] = ((s[i].toInt() shr 8) and 0xff).toByte() }
        return out
    }
}


