package com.handytools.app.tools.builder

/**
 * Burned-in captions for "Add captions" (the iPhone's videoCaptions) on Android, the plan half: the phone's own
 * recogniser gives words without times, so the sound is cut into short stretches at its quiet moments and each
 * stretch is written out on its own; its words then show for exactly that stretch, at most two short lines at a time.
 * Pure, so a JVM test holds it.
 */
object CaptionPlan {
    data class Cue(val start: Double, val end: Double, val text: String)

    /**
     * Stretches of [samples] (16-bit mono at [rate]) between [minS] and [maxS] seconds long, each ending at the quietest
     * moment in its last part, so a word is never cut in half. Silent stretches are left out.
     */
    fun windows(samples: ShortArray, rate: Int, minS: Double = 2.5, maxS: Double = 5.0): List<Pair<Double, Double>> {
        if (samples.isEmpty() || rate <= 0) return emptyList()
        val hop = maxOf(1, rate / 20)                       // 50 ms
        val n = samples.size / hop
        if (n == 0) return emptyList()
        val rms = DoubleArray(n) { i ->
            var sum = 0.0
            for (j in i * hop until minOf(samples.size, (i + 1) * hop)) { val v = samples[j] / 32768.0; sum += v * v }
            Math.sqrt(sum / hop)
        }
        val loud = (rms.maxOrNull() ?: 0.0)
        val quiet = maxOf(0.01, loud * 0.08)
        val out = ArrayList<Pair<Double, Double>>()
        val step = hop.toDouble() / rate
        var start = 0
        while (start < n) {
            val lo = start + (minS / step).toInt(); val hi = minOf(n, start + (maxS / step).toInt())
            val end = if (lo >= n) n else (lo until hi).minByOrNull { rms[it] } ?: hi
            val stretch = start until maxOf(start + 1, end)
            if (stretch.any { rms[it] > quiet }) out += (start * step) to (minOf(n, end) * step)
            start = maxOf(end, start + 1)
        }
        return out
    }

    /** Words as caption lines of at most [maxChars] letters, broken between words. */
    fun lines(text: String, maxChars: Int = 32): List<String> {
        val out = ArrayList<String>(); val line = StringBuilder()
        for (w in text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }) {
            if (line.isNotEmpty() && line.length + 1 + w.length > maxChars) { out += line.toString(); line.setLength(0) }
            if (line.isNotEmpty()) line.append(' ')
            line.append(w)
        }
        if (line.isNotEmpty()) out += line.toString()
        return out
    }

    /** Each stretch's words on screen for that stretch; more than two lines are shared out over it in turn. */
    fun cues(windows: List<Pair<Double, Double>>, texts: List<String?>): List<Cue> {
        val out = ArrayList<Cue>()
        windows.forEachIndexed { i, (a, b) ->
            val t = texts.getOrNull(i)?.trim().orEmpty()
            if (t.isEmpty()) return@forEachIndexed
            val pages = lines(t).chunked(2).map { it.joinToString("\n") }
            val each = (b - a) / pages.size
            pages.forEachIndexed { k, pg -> out += Cue(a + k * each, a + (k + 1) * each, pg) }
        }
        return out
    }
}
