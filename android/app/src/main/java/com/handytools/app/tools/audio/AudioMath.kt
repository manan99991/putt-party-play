package com.handytools.app.tools.audio

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * The deciding and the sample maths behind the audio tools, the same as the iPhone's AudioEdit / AudioClean /
 * AudioConvert / RingtoneSmart: pure Kotlin on plain numbers, so every rule is unit-tested on the JVM. The Android
 * plumbing (decode, encode, files) lives in [AudioCore].
 */
object AudioMath {

    // ---------------------------------------------------------------- formats (Audio Convert)

    /** What Android can really write on the phone. MP3 has no encoder on Android (as on the iPhone), so it's not offered. */
    enum class Format(val ext: String, val title: String, val mime: String, val detail: String) {
        M4A("m4a", "M4A (AAC)", "audio/mp4", "Small file, plays everywhere"),
        WAV("wav", "WAV", "audio/wav", "Uncompressed, universally supported"),
        FLAC("flac", "FLAC", "audio/flac", "Every detail kept, about half the size of WAV"),
        OGG("ogg", "OGG (Opus)", "audio/ogg", "Tiny, made for voice notes and the web");

        val isPCM get() = this == WAV
    }

    data class Purpose(val label: String, val format: Format, val why: String)

    /** "What's it for?" → the format that fits, so nobody has to know what Opus is. */
    val purposes = listOf(
        Purpose("Email or message it", Format.M4A, "M4A is about a tenth the size of WAV and plays on every phone and computer."),
        Purpose("Works everywhere", Format.WAV, "WAV opens in every app, website and car stereo — it's just bigger."),
        Purpose("Edit in an audio app", Format.WAV, "WAV keeps every bit of the sound, the way audio editors like it."),
        Purpose("Burn to a CD or DJ software", Format.WAV, "WAV is what CD burners and DJ apps expect."),
        Purpose("Keep every detail, half the size", Format.FLAC, "FLAC sounds exactly like the original and takes about half the space of WAV."),
        Purpose("Smallest for voice", Format.OGG, "Opus keeps a voice clear at a fraction of the size."),
        Purpose("Very long recording", Format.M4A, "M4A has no 4 GB limit, so hours of audio stay in one small file."),
    )

    /** Roughly how big the result will be, from the length — shown before converting. */
    fun estimatedBytes(f: Format, seconds: Double, sampleRate: Int = 44_100, channels: Int = 2): Long = when (f) {
        Format.M4A -> (seconds * 128_000 / 8).toLong()
        Format.OGG -> (seconds * 48_000 / 8).toLong()
        Format.WAV -> (seconds * sampleRate * channels * 2).toLong()
        Format.FLAC -> (seconds * sampleRate * channels * 2 * 0.55).toLong()
    }

    // ---------------------------------------------------------------- compress levels

    enum class Level(val title: String, val detail: String, val bitRate: Int, val channels: Int, val sampleRate: Int) {
        HIGH("High quality", "Stereo · 128 kbps — music sounds like the original", 128_000, 2, 44_100),
        BALANCED("Balanced", "Stereo · 96 kbps — great for most music", 96_000, 2, 44_100),
        SMALL("Small", "Mono · 64 kbps — podcasts, lectures, voice memos", 64_000, 1, 44_100),
        SMALLEST("Smallest (voice)", "Mono · 32 kbps — speech only, tiny files", 32_000, 1, 22_050);

        /** Expected output size for [seconds] of audio (AAC + container overhead ≈ 3%). */
        fun estimatedBytes(seconds: Double): Long = (bitRate / 8.0 * max(0.0, seconds) * 1.03).toLong()
    }

    /** The day in a recording's own details. A file without one says 1 January 1904 (where its clock starts), and some say 1970. */
    fun madeOn(raw: String, now: java.util.Date = java.util.Date()): java.util.Date? =
        runCatching { java.text.SimpleDateFormat("yyyyMMdd'T'HHmmss", java.util.Locale.US).parse(raw.take(15)) }.getOrNull()
            ?.takeIf { it.time >= 631_152_000_000L && it.time <= now.time + 2 * 86_400_000L }

    /** The levels that would really make a file of [bytes] smaller; the smallest is always there to try. */
    fun levelsFor(bytes: Long, seconds: Double): List<Level> =
        if (bytes <= 0 || seconds <= 0) Level.values().toList() else Level.values().filter { it == Level.SMALLEST || it.estimatedBytes(seconds) < bytes * 0.95 }

    /** The best-sounding level whose estimate fits under [bytes] — or the smallest when nothing does (the screen says so). */
    fun levelFitting(bytes: Long, seconds: Double): Pair<Level, Boolean> {
        for (l in Level.values()) if (l.estimatedBytes(seconds) <= bytes) return l to true
        return Level.SMALLEST to false
    }

    /** AAC can't take any bit rate at any sample rate: a phone-call recording at 8 kHz refuses 96 kbps. */
    fun safeAacRate(wanted: Int, sampleRate: Int, channels: Int): Int {
        val cap = sampleRate * 3 * max(1, channels)
        return max(16_000, min(wanted, cap))
    }

    /** Sample rates the AAC encoder takes; anything else is moved to the nearest one at or above (capped at 48 kHz). */
    fun aacRate(rate: Int): Int {
        val ok = intArrayOf(8000, 11025, 12000, 16000, 22050, 24000, 32000, 44100, 48000)
        return ok.firstOrNull { it >= rate } ?: 48000
    }

    // ---------------------------------------------------------------- the loudness envelope (Trim & Fade, Ringtone, Cleanup)

    /**
     * The loudness of the whole recording in 20 ms steps (linear RMS, mono), the same as the iPhone's
     * AudioEdit.Analysis: it drives the waveform, the pause finder, the quiet ends and the volume match.
     */
    class Analysis(val duration: Double, val env: FloatArray, val peak: Float) {
        companion object { const val WINDOW = 0.02 }

        private fun dB(x: Float): Double = 20 * log10(max(x, 1e-6f).toDouble())
        private fun idx(t: Double): Int = max(0, min(env.size, (t / WINDOW).toInt()))

        /** Where "quiet" starts for this recording: just above its own background. -40 dBFS when it has no clear quiet. */
        val quietDB: Double get() {
            if (env.size <= 10) return -40.0
            val s = env.sorted()
            val lo = dB(s[(s.size * 0.1).toInt()]); val hi = dB(s[(s.size * 0.8).toInt()])
            if (hi - lo < 15) return -40.0
            return min(-28.0, max(-55.0, min(lo + 8, hi - 14)))
        }

        /** Long pauses inside from…to (seconds), each shortened by [keep] so a natural breath stays. */
        fun pauses(from: Double, to: Double, minSilence: Double = 0.5, keep: Double = 0.3, thresholdDB: Double? = null): List<ClosedFloatingPointRange<Double>> {
            val thr = 10.0.pow((thresholdDB ?: quietDB) / 20).toFloat()
            val a = idx(from); val b = idx(to)
            if (b <= a) return emptyList()
            val out = ArrayList<ClosedFloatingPointRange<Double>>()
            var w = a
            while (w < b) {
                if (env[w] >= thr) { w++; continue }
                var e = w
                while (e < b && env[e] < thr) e++
                val lo = max(from, w * WINDOW); val hi = min(to, e * WINDOW)
                if (hi - lo >= minSilence) {
                    val half = keep / 2
                    if (hi - lo - keep > 0.05) out.add((lo + half)..(hi - half))
                }
                w = e
            }
            return out
        }

        /** The stretch between the first and last real sound, keeping a short lead-in so the first word isn't clipped. */
        fun soundSpan(): Pair<Double, Double> {
            val thr = 10.0.pow(quietDB / 20).toFloat()
            val f = env.indexOfFirst { it >= thr }; val l = env.indexOfLast { it >= thr }
            if (f < 0 || l < 0) return 0.0 to duration
            val s = max(0.0, f * WINDOW - 0.15)
            val e = min(duration, (l + 1) * WINDOW + 0.25)
            return if (e - s > 1) s to e else 0.0 to duration
        }

        /** Gain that brings the spoken / played parts of from…to to a clear, steady level (-20 dBFS RMS), -6…+15 dB. */
        fun boost(from: Double, to: Double, lowest: Double = -6.0): Float {
            val thr = 10.0.pow(quietDB / 20).toFloat()
            var sum = 0.0; var n = 0
            for (w in idx(from) until max(idx(from), idx(to))) if (env[w] >= thr) { sum += env[w].toDouble() * env[w]; n++ }
            if (n == 0) return 1f
            val level = 10 * log10(sum / n)
            var g = min(15.0, max(lowest, -20 - level))
            if (abs(g) < 1) g = 0.0
            return 10.0.pow(g / 20).toFloat()
        }

        /** [n] bar heights (0…1) for drawing the waveform, on a dB scale so quiet speech still shows. */
        fun bars(n: Int): FloatArray {
            if (n <= 0 || env.isEmpty()) return FloatArray(max(0, n)) { 0.04f }
            return FloatArray(n) { i ->
                val a = i * env.size / n; val b = max(a + 1, (i + 1) * env.size / n)
                var m = 0f
                for (k in a until min(env.size, b)) if (env[k] > m) m = env[k]
                ((dB(m) + 55) / 55).toFloat().coerceIn(0.04f, 1f)
            }
        }

        /** Loudness levels 0…1 (linear, the loudest = 1), [buckets] of them — the ringtone picker's view of the song. */
        fun levels(buckets: Int): FloatArray {
            if (env.isEmpty() || buckets <= 0) return FloatArray(0)
            val out = FloatArray(buckets) { i ->
                val a = i * env.size / buckets; val b = max(a + 1, (i + 1) * env.size / buckets)
                var s = 0.0; var c = 0
                for (k in a until min(env.size, b)) { s += env[k].toDouble() * env[k]; c++ }
                if (c > 0) sqrt(s / c).toFloat() else 0f
            }
            val top = out.maxOrNull() ?: 0f
            if (top <= 0f) return out
            for (i in out.indices) out[i] /= top
            return out
        }
    }

    /** Builds an [Analysis] window by window as mono samples stream in (any rate). */
    class EnvelopeBuilder(rate: Int) {
        private val win = max(1, (rate * Analysis.WINDOW).roundToInt())
        private val env = ArrayList<Float>(4096)
        private var acc = 0.0; private var n = 0; var peak = 0f; private set
        fun add(x: Float) {
            acc += x.toDouble() * x; n++
            val a = abs(x); if (a > peak) peak = a
            if (n == win) { env.add(sqrt(acc / win).toFloat()); acc = 0.0; n = 0 }
        }
        fun build(duration: Double): Analysis {
            if (n > 0) { env.add(sqrt(acc / n).toFloat()); acc = 0.0; n = 0 }
            val d = if (duration > 0) duration else env.size * Analysis.WINDOW
            return Analysis(d, env.toFloatArray(), peak)
        }
    }

    // ---------------------------------------------------------------- ringtone

    const val MAX_RINGTONE_SECONDS = 30.0
    const val MAX_ALERT_SECONDS = 10.0

    /** Where the best [length] seconds start: the window with the most sound, skipping a quiet intro (iPhone's RingtoneSmart). */
    fun bestStart(levels: FloatArray, total: Double, length: Double): Double {
        if (levels.isEmpty() || total <= length + 0.5) return 0.0
        val step = total / levels.size
        val w = max(1, min(levels.size, (length / step).roundToInt()))
        if (levels.size <= w) return 0.0
        var sum = 0f; for (i in 0 until w) sum += levels[i]
        var best = sum; var at = 0
        for (i in 1..(levels.size - w)) {
            sum += levels[i + w - 1] - levels[i - 1]
            // A loud stretch wins; a later one only when clearly louder (the first chorus beats the last).
            if (sum > best * 1.03f) { best = sum; at = i }
        }
        return min(at * step, max(0.0, total - length))
    }

    // ---------------------------------------------------------------- gain shapes

    /**
     * The gain at output time [t] (seconds) of a clip [length] seconds long with linear fades — 0 at the very ends,
     * 1 in the middle. Fades longer than half the clip are shortened so they never overlap past the middle.
     */
    fun fadeGain(t: Double, length: Double, fadeIn: Double, fadeOut: Double): Float {
        if (length <= 0) return 1f
        val fi = min(fadeIn, length / 2); val fo = min(fadeOut, length / 2)
        var g = 1.0
        if (fi > 0 && t < fi) g = min(g, max(0.0, t / fi))
        if (fo > 0 && t > length - fo) g = min(g, max(0.0, (length - t) / fo))
        return g.toFloat()
    }

    /** Soft limiter: unchanged below 0.8, then eased so a boosted peak never clips. */
    fun softLimit(x: Float): Float {
        val a = abs(x)
        if (a <= 0.8f) return x
        val over = (a - 0.8f) / 0.2f
        val y = 0.8f + 0.2f * tanh(over)
        return if (x < 0) -y else y
    }

    /** The keep-ranges left after cutting [cuts] out of start…end — what Trim & Fade actually renders. */
    fun keepRanges(start: Double, end: Double, cuts: List<ClosedFloatingPointRange<Double>>): List<ClosedFloatingPointRange<Double>> {
        val out = ArrayList<ClosedFloatingPointRange<Double>>()
        var cur = start
        for (c in cuts.sortedBy { it.start }) {
            val lo = max(start, c.start); val hi = min(end, c.endInclusive)
            if (hi <= lo) continue
            if (lo - cur > 0.01) out.add(cur..lo)
            cur = max(cur, hi)
        }
        if (end - cur > 0.01) out.add(cur..end)
        return out
    }

    // ---------------------------------------------------------------- filters (Audio Cleanup)

    /** One RBJ biquad, run sample by sample so a long file streams through in chunks. */
    class Biquad(kind: String, f: Double, rate: Double, q: Double = 0.707, gainDB: Double = 0.0) {
        private val b0: Double; private val b1: Double; private val b2: Double; private val a1: Double; private val a2: Double
        private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
        val active: Boolean = rate > 0 && f > 0 && f < rate / 2
        init {
            val w0 = 2 * Math.PI * f / max(rate, 1.0)
            val cw = cos(w0); val alpha = sin(w0) / (2 * q); val a = 10.0.pow(gainDB / 40)
            var nb0 = 1.0; var nb1 = 0.0; var nb2 = 0.0; var na0 = 1.0; var na1 = 0.0; var na2 = 0.0
            when (kind) {
                "highpass" -> { nb0 = (1 + cw) / 2; nb1 = -(1 + cw); nb2 = (1 + cw) / 2; na0 = 1 + alpha; na1 = -2 * cw; na2 = 1 - alpha }
                "lowpass" -> { nb0 = (1 - cw) / 2; nb1 = 1 - cw; nb2 = (1 - cw) / 2; na0 = 1 + alpha; na1 = -2 * cw; na2 = 1 - alpha }
                "notch" -> { nb0 = 1.0; nb1 = -2 * cw; nb2 = 1.0; na0 = 1 + alpha; na1 = -2 * cw; na2 = 1 - alpha }
                "peak" -> { nb0 = 1 + alpha * a; nb1 = -2 * cw; nb2 = 1 - alpha * a; na0 = 1 + alpha / a; na1 = -2 * cw; na2 = 1 - alpha / a }
            }
            b0 = nb0 / na0; b1 = nb1 / na0; b2 = nb2 / na0; a1 = na1 / na0; a2 = na2 / na0
        }
        fun run(x: Float): Float {
            if (!active) return x
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x.toDouble(); y2 = y1; y1 = y
            return y.toFloat()
        }
    }

    /** The downward noise gate as a running filter (the iPhone's GateState): quiet background pushed toward 1 - strength. */
    class Gate(rate: Double, floor: Float, strength: Double) {
        private val thr = floor * (1 + 2 * strength).toFloat()
        private val floorGain = max(0.0, 1 - strength).toFloat()
        private val atk = exp(-1.0 / (0.005 * max(rate, 1.0))).toFloat()
        private val rel = exp(-1.0 / (0.08 * max(rate, 1.0))).toFloat()
        private val smooth = exp(-1.0 / (0.02 * max(rate, 1.0))).toFloat()
        private var env = 0f; private var gain = 1f
        val active = rate > 0 && floor > 0 && strength > 0
        fun gain(level: Float): Float {
            if (!active) return 1f
            val a = abs(level)
            env = if (a > env) atk * env + (1 - atk) * a else rel * env + (1 - rel) * a
            gain = smooth * gain + (1 - smooth) * (if (env >= thr) 1f else floorGain)
            return gain
        }
    }

    /** A sample as a file keeps it. The same step up and down as when it's read, so a copy without loss is the same to the last bit. */
    fun pcm16(v: Float): Int = (v * 32768f).roundToInt().coerceIn(-32768, 32767)

    /** The steady background level: the 20th-percentile 20 ms window of the envelope. */
    fun noiseFloor(env: FloatArray): Float {
        if (env.isEmpty()) return 0f
        val s = env.sorted()
        return s[max(0, min(s.size - 1, (s.size * 0.2).toInt()))]
    }

    /** One gain that takes the loudest peak to about -1 dBFS, never more than +20 dB (a near-silent clip can't blow up). */
    fun peakGain(peak: Float, target: Float = 0.891f): Float {
        if (peak <= 1e-6f) return 1f
        return min(10f, target / peak)
    }

    /** Mains hum: 50 Hz (most of the world) or 60 Hz (the Americas), from which one has more energy; null when neither stands out. */
    fun humHz(mono: FloatArray, rate: Double): Double? {
        if (mono.size < rate / 2) return null
        fun power(hz: Double): Double {
            // Goertzel at hz and its first two harmonics.
            var total = 0.0
            for (h in 1..3) {
                val k = 2 * cos(2 * Math.PI * hz * h / rate)
                var s1 = 0.0; var s2 = 0.0
                for (x in mono) { val s = x + k * s1 - s2; s2 = s1; s1 = s }
                total += s1 * s1 + s2 * s2 - k * s1 * s2
            }
            return total
        }
        val p50 = power(50.0); val p60 = power(60.0); val ref = power(55.0) + power(67.0) + 1e-9
        val best = max(p50, p60)
        val floor = (mono.size * 0.002).let { it * it }   // a hum quieter than about -54 dBFS isn't worth a filter
        return if (best > floor && best > ref * 4) (if (p50 >= p60) 50.0 else 60.0) else null
    }

    // ---------------------------------------------------------------- streaming resample / channel change

    /**
     * Changes sample rate (linear) and channel count (mix down / copy up) as interleaved chunks stream through. Linear
     * interpolation is plenty for speech and fine for music at these rates; it keeps state across chunks so there's no
     * click at a chunk boundary.
     */
    class Converter(private val inRate: Int, private val inCh: Int, val outRate: Int, val outCh: Int) {
        private val step = inRate.toDouble() / outRate
        private var pos = 0.0            // position of the next output frame, in input frames, relative to [prev]
        private var prev = FloatArray(outCh)
        private var havePrev = false
        val passThrough = inRate == outRate && inCh == outCh

        private fun frame(x: FloatArray, i: Int, out: FloatArray) {
            val base = i * inCh
            if (outCh == inCh) { for (c in 0 until outCh) out[c] = x[base + c]; return }
            if (outCh == 1) { var s = 0f; for (c in 0 until inCh) s += x[base + c]; out[0] = s / inCh; return }
            // more channels out than in: mono copied to both, else first channels
            for (c in 0 until outCh) out[c] = x[base + min(c, inCh - 1)]
        }

        /** [n] interleaved input samples → interleaved output. */
        fun push(x: FloatArray, n: Int): FloatArray {
            val frames = n / inCh
            if (frames == 0) return FloatArray(0)
            if (passThrough) return x.copyOf(n)
            val cur = FloatArray(outCh)
            if (inRate == outRate) {
                val out = FloatArray(frames * outCh)
                for (i in 0 until frames) { frame(x, i, cur); System.arraycopy(cur, 0, out, i * outCh, outCh) }
                return out
            }
            // Frames as one stream: index -1 is [prev] (the last frame of the previous chunk).
            val est = ((frames + 1) / step).toInt() + 2
            val out = FloatArray(est * outCh)
            var o = 0
            val a = FloatArray(outCh); val b = FloatArray(outCh)
            if (!havePrev) { frame(x, 0, prev); havePrev = true; pos = 1.0 }
            // pos is measured with prev at 0 and this chunk's frame i at i + 1.
            while (true) {
                val ip = pos.toInt(); val fr = (pos - ip).toFloat()
                if (ip + 1 > frames) break
                if (ip == 0) System.arraycopy(prev, 0, a, 0, outCh) else frame(x, ip - 1, a)
                frame(x, ip, b)
                if (o + outCh > out.size) break
                for (c in 0 until outCh) out[o + c] = a[c] + (b[c] - a[c]) * fr
                o += outCh
                pos += step
            }
            frame(x, frames - 1, prev)
            pos -= frames
            return out.copyOf(o)
        }
    }

    // ---------------------------------------------------------------- words on screen

    fun clock(s: Double): String {
        val t = max(0, s.roundToInt())
        return if (t >= 3600) "%d:%02d:%02d".format(t / 3600, (t / 60) % 60, t % 60) else "%d:%02d".format(t / 60, t % 60)
    }

    fun clockTenths(s: Double): String {
        val t = max(0.0, s)
        val m = (t / 60).toInt(); val sec = t - m * 60
        return "%d:%04.1f".format(m, sec)
    }

    fun size(bytes: Long): String {
        if (bytes <= 0) return "0 KB"
        val kb = bytes / 1000.0
        if (kb < 1000) return "%.0f KB".format(kb)
        val mb = kb / 1000.0
        return if (mb < 1000) "%.1f MB".format(mb) else "%.2f GB".format(mb / 1000)
    }

    /** "About 2 min left" from how far along and how long it's taken; null until there's enough to judge. */
    fun timeLeft(progress: Float, elapsedMs: Long): Long? {
        if (progress < 0.04f || progress >= 1f || elapsedMs < 800) return null
        return (elapsedMs * (1 - progress) / progress).toLong()
    }

    /** A file name with no path characters, at most 60 letters, never empty. */
    fun safeName(raw: String, fallback: String = "Audio"): String {
        val t = raw.split('/', '\\', ':', '*', '?', '"', '<', '>', '|').joinToString("-").trim()
        return if (t.isEmpty()) fallback else t.take(60)
    }

    /** Names a phone or app made up ("Shared-C14AB7", "AUD-20241203-WA0004", "New Recording 12", a UUID) say nothing. */
    fun looksMachineMade(name: String): Boolean {
        val t = name.substringBeforeLast('.').trim()
        if (t.isEmpty()) return true
        val patterns = listOf("^(shared|img|vid|aud|audio|rec|recording|new recording|voice|ptt|track|file|untitled|sound)[-_ ]?[0-9a-f-]*\\s*\\d*$",
            "^[0-9a-f]{6,}(-[0-9a-f]+)*$", "^[\\d_\\- .]+$", "^tenzy-", "^(in|rec)-\\d+$")
        if (patterns.any { Regex(it, RegexOption.IGNORE_CASE).containsMatchIn(t) }) return true
        val digits = t.count { it.isDigit() }
        return digits >= 6 && digits * 2 >= t.length
    }

    /** The first sentence, cut to about six words, filler ("um", "so", "okay") taken off the front. */
    fun openingWords(words: String): String {
        val first = words.split('.', '?', '!', '\n').firstOrNull { it.isNotBlank() } ?: words
        val w = first.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
        val filler = setOf("um", "uh", "so", "okay", "ok", "well", "hi", "hey", "hello", "right", "yeah", "and")
        while (w.isNotEmpty() && w.first().lowercase().trim(',', '.', '!', '?') in filler) w.removeAt(0)
        val six = w.take(6).toMutableList()
        val small = setOf("on", "the", "a", "an", "to", "of", "for", "and", "with", "at", "in", "from", "by", "about", "is", "was")
        while (six.size > 2 && six.last().lowercase().trim(',', '.') in small) six.removeAt(six.size - 1)
        val t = six.joinToString(" ").trim(',', '.', '!', '?', ';', ':')
        if (t.isEmpty()) return "Voice recording"
        return t.replaceFirstChar { it.uppercase() }
    }
}
