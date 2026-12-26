package com.handytools.app.ui

import java.text.Normalizer

/**
 * The search behind every search box (the iPhone's MeaningSearch, 10 Dec — Manan: "it has to understand the meaning and
 * pick the tool, even with vague words and typos"). A query word counts when it matches a whole word (never part of one:
 * "aloud" must not find "loud"), a word of the same family (read/reading), a two-word saying, or a near-spelling (typos:
 * "raed alowd"). The exact phrase in a title wins most, then how many of the words a tool answers.
 * Pure, so it's unit-tested; the same rules and numbers as the iPhone's.
 */
object MeaningSearch {
    enum class Kind { TOOL, FLOW }
    data class Doc(val id: String, val kind: Kind, val title: String, val body: String, val keywords: List<String>)
    data class Hit(val id: String, val kind: Kind, val score: Double)

    val stop = setOf("a", "an", "the", "to", "of", "and", "or", "for", "with", "into", "in", "on", "my", "me", "i",
        "it", "this", "that", "is", "be", "can", "how", "do", "please", "want", "need", "some", "from",
        "make", "get", "use", "help", "something", "thing", "app", "tool", "way", "just", "did", "does", "will", "would",
        "could", "should", "you", "your", "where", "what", "which", "when", "there", "here", "let", "like", "am", "are", "was")

    private fun raw(s: String): List<String> =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /** Whole words, lower-cased, folded to a simple family form (photos→photo, reading→read, cropped→crop). */
    fun words(s: String): List<String> = raw(s).map(::stem)

    /** The words that carry meaning: filler ("this", "my", "please") dropped before folding. */
    fun core(s: String): List<String> = raw(s).filter { it !in stop }.map(::stem)

    fun stem(word: String): String {
        var w = word
        if (w.length > 5 && w.endsWith("ing")) { w = w.dropLast(3); if (w.length > 3 && w.last() == w[w.length - 2]) w = w.dropLast(1) }
        else if (w.length > 4 && w.endsWith("ies")) w = w.dropLast(3) + "y"
        else if (w.length > 4 && w.endsWith("ed")) { w = w.dropLast(2); if (w.length > 3 && w.last() == w[w.length - 2]) w = w.dropLast(1) }
        else if (w.length > 3 && w.endsWith("s") && !w.endsWith("ss") && !w.endsWith("us")) w = w.dropLast(1)
        return w
    }

    /** Edits between two words (insert, delete, change, swap two neighbours). */
    fun distance(a: String, b: String): Int {
        if (a.isEmpty()) return b.length; if (b.isEmpty()) return a.length
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val c = if (a[i - 1] == b[j - 1]) 0 else 1
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + c)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
        }
        return d[a.length][b.length]
    }

    fun slips(n: Int) = if (n <= 3) 0 else if (n <= 5) 1 else 2

    class Prepared(val doc: Doc, val title: Set<String>, val keys: Set<String>, val body: Set<String>, val titleLine: String, val keyLines: List<String>)
    private val seen = object : LinkedHashMap<Doc, Prepared>(512, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<Doc, Prepared>?) = size > 2000 }
    /** Near spellings of a word not in the documents, kept: a word being typed is looked up on every keystroke. */
    private val spelled = object : LinkedHashMap<String, List<Pair<String, Int>>>(256, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, List<Pair<String, Int>>>?) = size > 2000 }
    private val vocabs = object : LinkedHashMap<Int, Set<String>>(8, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<Int, Set<String>>?) = size > 8 }

    fun rank(query: String, docs: List<Doc>, synonyms: (String) -> Set<String> = { emptySet() }): List<Hit> {
        val q = core(query).ifEmpty { words(query) }
        if (q.isEmpty()) return emptyList()
        val phrase = q.joinToString(" ")

        // Each document is read once and kept (26 Dec: reading every tool's words again on each keystroke took most of a second on a phone).
        val prepared = docs.map { d -> synchronized(seen) { seen.getOrPut(d) { Prepared(d, words(d.title).toSet(), d.keywords.flatMap(::words).toSet(), words(d.body).toSet(),
                core(d.title).joinToString(" "), d.keywords.map { core(it).joinToString(" ") }) } } }
        val vocab = synchronized(vocabs) { vocabs.getOrPut(docs.map { it.id }.hashCode() * 31 + docs.size) { HashSet<String>().apply { prepared.forEach { addAll(it.title); addAll(it.keys); addAll(it.body) } } } }

        // Two-word sayings ("read out", "out loud") carry their family to both of their words.
        val r = raw(query)
        val pairFamily = HashMap<String, MutableSet<String>>()
        for (i in 0 until r.size - 1) {
            val fam = synonyms(r[i] + " " + r[i + 1]); if (fam.isEmpty()) continue
            for (w in listOf(r[i], r[i + 1])) pairFamily.getOrPut(stem(w)) { HashSet() }.addAll(fam)
        }
        val forms = q.map { w ->
            val f = HashMap<String, Double>(); f[w] = 1.0
            for (s in synonyms(w) + (pairFamily[w] ?: emptySet())) for (t in words(s)) f.putIfAbsent(t, 0.55)
            if (w !in vocab && w.length >= 4) {
                val near = synchronized(spelled) { spelled.getOrPut(System.identityHashCode(vocab).toString() + "|" + w) {
                    vocab.filter { kotlin.math.abs(it.length - w.length) <= 2 }.map { it to distance(it, w) }.filter { it.second <= slips(w.length) } } }
                near.minOfOrNull { it.second }?.let { best ->
                    for ((v, dd) in near) if (dd == best) f[v] = maxOf(f[v] ?: 0.0, if (dd == 1) 0.9 else 0.75)
                }
                for ((v, _) in near) for (s in synonyms(v)) for (t in words(s)) f.putIfAbsent(t, 0.6)
            }
            f
        }

        val hits = ArrayList<Hit>()
        for (p in prepared) {
            var total = 0.0; var matched = 0
            for (f in forms) {
                var best = 0.0
                for ((t, strength) in f) {
                    best = maxOf(best, when { t in p.title -> 3 * strength; t in p.keys -> 2.4 * strength; t in p.body -> 1.2 * strength; else -> 0.0 })
                }
                if (best > 0) { matched++; total += best }
            }
            if (matched == 0) continue
            val coverage = matched.toDouble() / forms.size
            // Most words must be answered once the query is longer than one word.
            if (forms.size >= 2 && coverage < 0.5) continue
            var score = total * coverage
            if (q.size >= 2) {
                if (p.titleLine.contains(phrase)) score += 6 else if (p.keyLines.any { it.contains(phrase) }) score += 4.5
            }
            if (p.titleLine == phrase) score += 4
            hits.add(Hit(p.doc.id, p.doc.kind, score))
        }
        val sorted = hits.sortedWith(compareByDescending<Hit> { it.score }.thenBy { it.id })
        val top = sorted.firstOrNull()?.score ?: return emptyList()
        // Only real answers: a result far weaker than the best one is noise, not a suggestion.
        return sorted.filter { it.score >= maxOf(1.0, top * 0.45) }
    }

    /** Everyday families (the iPhone's SearchSynonyms, the groups that matter most for finding a tool). */
    private val groups: List<List<String>> = listOf(
        listOf("read", "aloud", "speak", "tts", "narrate", "listen", "spoken", "read out", "out loud", "say it", "hear"),
        listOf("photo", "picture", "pic", "image", "pics", "selfie"),
        listOf("video", "clip", "movie", "film", "reel"),
        listOf("shrink", "smaller", "compress", "reduce", "resize", "size"),
        listOf("pdf", "document", "doc", "paper", "page"),
        listOf("scan", "scanner", "digitize"),
        listOf("join", "merge", "combine", "stitch"),
        listOf("park", "parked", "parking", "car"),
        listOf("lost", "misplaced", "whistle", "find my phone", "where is my phone"),
        listOf("translate", "translation", "language"),
        listOf("remove", "erase", "delete", "clean"),
        listOf("background", "backdrop", "bg"),
        listOf("audio", "sound", "music", "song", "voice"),
        listOf("text", "words", "ocr"),
    )
    fun synonyms(w: String): Set<String> = groups.filter { g -> w in g || g.any { stem(it) == w } }.flatten().toSet()
}
