package com.handytools.app.tools.lens

/** The gist: a frequency-based extractive summary that keeps the most informative sentences in their
 *  original order. No model needed, so it runs on every phone. */
object LensEngine {
    fun gist(text: String, maxSentences: Int = 4): String {
        val sentences = text.split(Regex("(?<=[.!?])\\s+")).map { it.trim() }.filter { it.length > 15 }
        if (sentences.size <= maxSentences) return sentences.joinToString("\n") { "• $it" }
        val freq = text.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length > 3 }
            .groupBy { it }.mapValues { it.value.size }
        val top = sentences
            .map { s -> s to s.lowercase().split(Regex("[^a-z0-9]+")).sumOf { freq[it] ?: 0 } }
            .sortedByDescending { it.second }
            .take(maxSentences)
            .map { it.first }
            .toSet()
        return sentences.filter { it in top }.joinToString("\n") { "• $it" }
    }

    /** The text as sentences to read aloud, none too long to skip past. */
    fun sentences(text: String): List<String> = text.replace(Regex("[ \\t]+"), " ").split(Regex("(?<=[.!?。！？])\\s+|\\n{2,}")).map { it.replace("\n", " ").trim() }.filter { s -> s.any(Char::isLetterOrDigit) }
        .flatMap { s -> if (s.length <= 400) listOf(s) else s.chunked(400) }

    /** About how long is left from sentence [at], at a normal reading speed. */
    fun secondsLeft(sentences: List<String>, at: Int, wordsAMinute: Int = 165): Int =
        sentences.drop(at).sumOf { s -> s.split(' ').size + if (s.any { it.code > 0x2E80 }) s.length / 3 else 0 } * 60 / wordsAMinute
}
