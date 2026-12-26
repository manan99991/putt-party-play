package com.handytools.app.tools.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Takes steady noise (a fan, traffic, hiss, an air conditioner) out from UNDER a voice, not only from the gaps between words
 * (the iPhone's NoiseReducer). Until 24 Dec Audio Cleanup only turned the quiet moments down, so the hiss came back with every
 * word. This looks at the sound in short overlapping slices, learns from the recording's own quietest moments what the noise
 * sounds like at every pitch, and turns down each pitch by how much of it is noise. Any length: a few thousand samples at a time.
 * Plain Kotlin, one or two channels, so it's tested without a phone.
 */
class NoiseSpectrum(rate: Int, val channels: Int) {
    val size = if (rate >= 32_000) 2048 else if (rate >= 16_000) 1024 else 512
    val hop = size / 4
    val half = size / 2
    val window = FloatArray(size) { sqrt(0.5 - 0.5 * cos(2 * PI * it / size)).toFloat() }
    private val co = FloatArray(half) { cos(2 * PI * it / size).toFloat() }
    private val si = FloatArray(half) { sin(2 * PI * it / size).toFloat() }
    private val turn = IntArray(size).also { t -> val bits = Integer.numberOfTrailingZeros(size); for (i in 0 until size) t[i] = Integer.reverse(i) ushr (32 - bits) }
    // Two real channels travel as one: the first in the real half, the second in the other.
    private val re = FloatArray(size); private val im = FloatArray(size)

    /** One slice of every channel (interleaved, [size] moments) into pitches. */
    fun forward(x: FloatArray) {
        for (i in 0 until size) { val k = turn[i]; re[k] = x[i * channels] * window[i]; im[k] = if (channels > 1) x[i * channels + 1] * window[i] else 0f }
        run()
    }
    private fun run() {
        var len = 2
        while (len <= size) {
            val h = len / 2; val step = size / len; var a = 0
            while (a < size) {
                for (j in 0 until h) {
                    val wr = co[j * step]; val wi = -si[j * step]; val p = a + j; val q = p + h
                    val xr = re[q] * wr - im[q] * wi; val xi = re[q] * wi + im[q] * wr
                    re[q] = re[p] - xr; im[q] = im[p] - xi; re[p] += xr; im[p] += xi
                }
                a += len
            }
            len *= 2
        }
    }
    /** How strong each pitch is, over all channels. */
    fun power(p: FloatArray) {
        for (k in 0..half) { val m = (size - k) % size; p[k] = (re[k] * re[k] + im[k] * im[k] + re[m] * re[m] + im[m] * im[m]) / 2 }
    }
    /** The slice back as sound, each pitch turned down by [g], added into [out] (interleaved). */
    fun back(g: FloatArray, out: FloatArray) {
        // Backwards is forwards with the second half's sign turned, before and after.
        val r = FloatArray(size); val i2 = FloatArray(size)
        for (k in 0 until size) { val v = g[min(k, size - k)]; val t = turn[k]; r[t] = re[k] * v; i2[t] = -im[k] * v }
        System.arraycopy(r, 0, re, 0, size); System.arraycopy(i2, 0, im, 0, size)
        run()
        val scale = 1f / size / 2          // the transform's own factor, and two for the four overlapping windows
        for (k in 0 until size) { val w = window[k] * scale; out[k * channels] += re[k] * w; if (channels > 1) out[k * channels + 1] -= im[k] * w }
    }
}

/** What the noise sounds like, learnt from the recording's quietest moments. */
class NoiseMeter(private val rate: Int, private val channels: Int) {
    /** [above]: how far the loud parts stand above it, in dB. A steady song has almost none, and then nothing may be taken out. */
    class Noise(val power: FloatArray, val above: Double, val rate: Int, val size: Int)
    private val s = NoiseSpectrum(rate, channels)
    private val buf = FloatArray(s.size * channels); private var fill = 0
    private val p = FloatArray(s.half + 1); private var block = FloatArray(s.half + 1); private var inBlock = 0
    private val quiet = ArrayList<Pair<Float, FloatArray>>(); private val energies = ArrayList<Float>()

    /** [n] interleaved samples. */
    fun push(x: FloatArray, n: Int = x.size) {
        var i = 0
        while (i + channels <= n) {
            for (c in 0 until channels) buf[fill * channels + c] = x[i + c]
            i += channels; fill++
            if (fill < s.size) continue
            s.forward(buf)
            System.arraycopy(buf, s.hop * channels, buf, 0, (s.size - s.hop) * channels); fill = s.size - s.hop
            s.power(p); for (k in p.indices) block[k] += p[k]; inBlock++
            if (inBlock < 8) continue
            var e = 0f; for (k in block.indices) { block[k] /= 8f; e += block[k] }
            energies += e
            // The quietest 64 stretches are enough; real silence (a paused recording) teaches nothing.
            if (e > SILENT && (quiet.size < 64 || e < quiet.last().first)) {
                val at = quiet.indexOfFirst { it.first > e }.let { if (it < 0) quiet.size else it }
                quiet.add(at, e to block.copyOf()); if (quiet.size > 64) quiet.removeAt(quiet.size - 1)
            }
            block.fill(0f); inBlock = 0
        }
    }
    val noise: Noise? get() {
        val heard = energies.filter { it > SILENT }.sorted()
        if (heard.size < 3) return null
        val use = quiet.take(max(3, min(64, heard.size / 10)))
        val sum = FloatArray(s.half + 1); for (q in use) for (k in sum.indices) sum[k] += q.second[k]
        for (k in sum.indices) sum[k] /= max(1, use.size)
        val total = sum.sum(); val loud = heard[min(heard.size - 1, heard.size * 8 / 10)]
        return if (total > 0) Noise(sum, 10 * log10((loud / total).toDouble()), rate, s.size) else null
    }
    private companion object { const val SILENT = 2.5e-7f }
}

/** Takes that noise out, moment by moment. */
class NoiseReducer private constructor(private val s: NoiseSpectrum, noise: NoiseMeter.Noise, rate: Int, how: Double) {
    private val floor = 10.0.pow(-(6 + 18 * how) / 20).toFloat()
    // Learnt at one speed and used at another (the file is saved at a different one): each pitch looks up its own.
    private val limit = FloatArray(s.half + 1) { k ->
        val at = k.toDouble() * rate / s.size * noise.size / noise.rate; val i = min(noise.power.size - 1, at.toInt()); val j = min(noise.power.size - 1, i + 1)
        val here = noise.power[i] + (noise.power[j] - noise.power[i]) * (at - at.toInt()).toFloat()
        here * (s.size.toFloat() / noise.size) * (rate.toFloat() / noise.rate) * (1 + 1.5 * how).toFloat() + 1e-12f
    }
    private val ch = s.channels
    private val buf = FloatArray(s.size * ch); private val ola = FloatArray(s.size * ch)
    private val p = FloatArray(s.half + 1); private val g = FloatArray(s.half + 1); private val last = FloatArray(s.half + 1)
    private var fill = s.size - s.hop; private var skip = s.size - s.hop; private var taken = 0L; private var given = 0L
    private var out = FloatArray(0); private var o = 0

    /** Moments in; finished moments out, a little later. */
    fun push(x: FloatArray, n: Int): FloatArray { taken += n / ch; return take(x, n) }
    /** The last moments, once everything is in. */
    fun finish(): FloatArray { val parts = ArrayList<FloatArray>(); val none = FloatArray(s.hop * ch); while (given < taken) parts += take(none, none.size)
        val r = FloatArray(parts.sumOf { it.size }); var at = 0; for (a in parts) { System.arraycopy(a, 0, r, at, a.size); at += a.size }; return r }

    private fun take(x: FloatArray, n: Int): FloatArray {
        out = FloatArray(n + s.size * ch); o = 0
        var i = 0
        while (i + ch <= n) { for (c in 0 until ch) buf[fill * ch + c] = x[i + c]; i += ch; fill++; if (fill == s.size) turn() }
        return out.copyOf(o)
    }
    private fun turn() {
        s.forward(buf); s.power(p)
        // How much of each pitch is more than noise, carried over from the slice before: without that, what's left sparkles.
        for (k in p.indices) {
            val over = p[k] / limit[k]; val xi = 0.94f * last[k] + 0.06f * max(over - 1, 0f); val v = max(xi / (1 + xi), floor)
            g[k] = v; last[k] = v * v * over
        }
        s.back(g, ola)
        for (i in 0 until s.hop) {
            if (skip > 0) { skip--; continue }
            if (given >= taken) break
            for (c in 0 until ch) out[o++] = ola[i * ch + c]
            given++
        }
        val keep = (s.size - s.hop) * ch
        System.arraycopy(buf, s.hop * ch, buf, 0, keep); System.arraycopy(ola, s.hop * ch, ola, 0, keep); ola.fill(0f, keep)
        fill = s.size - s.hop
    }
    companion object {
        private fun how(noise: NoiseMeter.Noise, strength: Double) = strength.coerceIn(0.0, 1.0) * ((noise.above - 3) / 6).coerceIn(0.0, 1.0)
        /** Is there steady noise that can be told from the sound itself? */
        fun worth(noise: NoiseMeter.Noise?, strength: Double) = noise != null && how(noise, strength) > 0.02
        /** Null when there's no steady noise to take out: the sound is left as it is. */
        fun of(rate: Int, channels: Int, noise: NoiseMeter.Noise?, strength: Double): NoiseReducer? =
            if (noise == null || !worth(noise, strength)) null else NoiseReducer(NoiseSpectrum(rate, channels), noise, rate, how(noise, strength))
    }
}
