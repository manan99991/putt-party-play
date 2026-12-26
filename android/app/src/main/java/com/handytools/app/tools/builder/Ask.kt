package com.handytools.app.tools.builder

import com.handytools.app.ui.HomeShelves
import com.handytools.app.ui.MeaningSearch
import com.handytools.app.ui.SEARCHABLE

/**
 * One way of understanding a request, for Home's search box and for "Describe it / Build your own" alike (25 Dec): the rules engine (Describe, with
 * the safety rule in front), what people say for each tool (NearTools) and words/meaning (MeaningSearch), fused by rank into the best tool or the
 * steps lined up, plus two or three others. Other languages are read in English first. The same as the iPhone's Ask.swift: change them together.
 */
object Ask {
    enum class Kind { TOOL, FLOW, STEPS }
    data class Pick(val id: String, val kind: Kind, val score: Double)
    class Answer(val best: Pick?, val others: List<Pick>, val said: Describe.Said) {
        val topTool: String? get() = (listOfNotNull(best) + others).firstOrNull { it.kind == Kind.TOOL }?.id
        /** What the Describe page shows: what the rules read, with Ask's first tool in front where Ask put a tool first, so the page and search
         *  name the same tool. Steps the rules lined up stay one tap away. Same as the iPhone. */
        val shown: Describe.Said get() {
            val b = best ?: return said
            if (b.kind != Kind.TOOL) return said
            val rest = others.filter { it.kind == Kind.TOOL && it.id != b.id }.map { it.id }
            return when (said) {
                is Describe.Said.Own -> if (said.route == b.id) said else Describe.Said.Own(b.id, emptyList(), (listOf(said.route) + rest).take(3), said.steps)
                is Describe.Said.Plan -> Describe.Said.Own(b.id, emptyList(), rest.take(2), said)
                is Describe.Said.None -> Describe.Said.None(said.cannot, (listOf(b.id) + rest).take(3), said.maybe)
                // A question about steps for something else ("ingrandire la scritta piccola" asked about shrinking a photo): the tool it was.
                is Describe.Said.Ask -> if (said.plans.mapNotNull { it.second }.flatMap { it.chain.steps }.none { b.id in NearTools.homes(it.block) } && b.score >= W_RULES) Describe.Said.Own(b.id, emptyList(), rest.take(2), null) else said
            }
        }
    }
    private const val W_RULES = 3.0; private const val W_NEAR = 1.6; private const val W_WORDS = 1.0; private const val K = 2.0; private const val SPOT = 0.8; private const val EXACT = 1.2

    /** `offered`: only these tools count (the jobs for a file in hand, "What now?"); null weighs every tool. */
    fun understand(request0: String, flows: List<Chain> = emptyList(), offered: Set<String>? = null): Answer {
        val request = english(request0)
        val said = Describe.read(request)
        val all = SEARCHABLE.map { it.route }.toSet()
        val tools = offered?.let { all intersect it } ?: all
        val score = HashMap<String, Double>(); val kind = HashMap<String, Kind>()
        fun add(id: String, k: Kind, rank: Int, w: Double) { score[id] = (score[id] ?: 0.0) + w / (K + rank); kind.putIfAbsent(id, k) }
        var planned = false
        // Almost word for word what people say for one tool ("turn on the torch", "put text on a picture"): that beats a rule's guess about other words.
        val near = NearTools.ranked(request).take(3)
        val named = concepts(request0).let { if (it.isEmpty()) emptyList() else NearTools.ranked(it).take(3) }
        val spotted = (near + named).filter { it.second >= SPOT && it.first in tools }.maxByOrNull { it.second }
        val spot = spotted?.first
        // Word for word with its pairs ("put text on a picture"): strong enough to beat even a sure plan about other words.
        val exact = (spotted?.second ?: 0.0) >= EXACT
        when (said) {
            is Describe.Said.Own -> { if (said.route in tools) add(said.route, Kind.TOOL, 0, if (spot != null && near.none { it.first == said.route }) W_RULES * 0.5 else W_RULES * 2); said.near.forEachIndexed { i, n -> if (n in tools) add(n, Kind.TOOL, i + 1, W_RULES * 0.5) } }
            is Describe.Said.Plan -> { planned = said.chain.steps.isNotEmpty() && (said.sure && !exact || spot == null || said.chain.steps.any { spot in NearTools.homes(it.block) }); said.near.forEachIndexed { i, n -> if (n in tools) add(n, Kind.TOOL, i + 1, W_RULES * 0.4) } }
            is Describe.Said.Ask -> planned = false
            is Describe.Said.None -> said.near.forEachIndexed { i, n -> if (n in tools) add(n, Kind.TOOL, i, W_RULES * 0.6) }
        }
        val words = concepts(request0)
        if (words.isNotEmpty()) {
            NearTools.ranked(words).take(6).forEachIndexed { i, r -> if (r.first in tools && r.second >= 0.3) add(r.first, Kind.TOOL, i, W_NEAR) }
            hits(words, flows).take(6).forEachIndexed { i, h -> if (h.kind == MeaningSearch.Kind.TOOL && h.id in tools) add(h.id, Kind.TOOL, i, W_WORDS) }
        }
        // The near word-for-word match counts like a tool the rules named.
        spot?.let { add(it, Kind.TOOL, 0, W_RULES * 2) }
        NearTools.ranked(request).take(6).forEachIndexed { i, r -> if (r.first in tools && r.second >= 0.3) add(r.first, Kind.TOOL, i, W_NEAR) }
        val found = hits(PlanReader.english(request), flows)
        // Words that point at one tool far more than at any other (a typo of its name, "rnigtone") count like the rules naming it.
        if (found.size >= 1 && (found.size == 1 || found[0].score >= 2 * found[1].score) && found[0].kind == MeaningSearch.Kind.TOOL && found[0].id in tools && found[0].score >= 3.0) add(found[0].id, Kind.TOOL, 0, W_RULES)
        found.take(6).forEachIndexed { i, h ->
            if (h.kind == MeaningSearch.Kind.TOOL && h.id !in tools) return@forEachIndexed
            add(h.id, if (h.kind == MeaningSearch.Kind.TOOL) Kind.TOOL else Kind.FLOW, i, W_WORDS)
        }
        val picks = score.map { Pick(it.key, kind[it.key] ?: Kind.TOOL, it.value) }.sortedWith(compareByDescending<Pick> { it.score }.thenBy { it.id }).toMutableList()
        if (planned) {
            val s = Pick("steps", Kind.STEPS, (picks.firstOrNull()?.score ?: 0.0) + 0.01)
            val p = said as Describe.Said.Plan
            // Steps that do it are what was asked for, sure or not: the tools stay one tap away under them.
            if (p.not.isNotEmpty() && !p.sure && (picks.firstOrNull()?.score ?: 0.0) >= W_NEAR / K) picks.add(1, s) else picks.add(0, s)
        }
        // A ready-made or saved tool that is exactly the steps the words line up ("Read a receipt into your expenses"): that one, not a copy of it.
        val planSteps = when (said) { is Describe.Said.Plan -> said.chain.steps; is Describe.Said.Own -> said.steps?.chain?.steps; else -> null }?.map { it.block }?.toSet()
        if (planSteps != null && planSteps.size >= 2) flows.firstOrNull { f -> f.steps.map { it.block }.toSet() == planSteps }?.let { f ->
            picks.removeAll { it.id == f.id }; picks.add(0, Pick(f.id, Kind.FLOW, (picks.firstOrNull()?.score ?: 0.0) + 0.5))
        }
        // A saved tool called by its name ("run my receipt to sheet") is what was asked for.
        val low = request0.lowercase()
        flows.filter { it.name.length >= 3 && low.contains(it.name.lowercase()) }.maxByOrNull { it.name.length }?.let { f ->
            picks.removeAll { it.id == f.id }; picks.add(0, Pick(f.id, Kind.FLOW, (picks.firstOrNull()?.score ?: 0.0) + 1.0))
        }
        val top = picks.firstOrNull()?.score ?: 0.0
        val kept = picks.filter { it.kind == Kind.STEPS || it.score >= top * 0.2 }
        return Answer(kept.firstOrNull(), kept.drop(1).take(3), said)
    }

    // MARK: words in every language

    private val U = if (System.getProperty("java.vm.name").orEmpty().contains("Dalvik", ignoreCase = true)) "" else "(?U)"
    private class Word(val lang: String, val rx: Regex, val en: String) { val ci by lazy { Regex(rx.pattern, RegexOption.IGNORE_CASE) } }
    private val lexicon: List<Word> by lazy {
        (Ask::class.java.getResourceAsStream("/tenzy/ask-words.tsv")?.bufferedReader()?.use { it.readText() } ?: "").lines().mapNotNull { l ->
            val f = l.split("\t"); if (f.size < 3 || f[1].isEmpty()) null
            // \\w must take "é" as a letter ("aparqué"), as on the iPhone: (?U) on a computer; Android's own engine does it already and refuses the flag.
            else Word(f[0], Regex(U + if (f[0] in setOf("ja", "zh", "hi", "polite")) "(?:${f[1]})" else "(?<![\\p{L}])(?:${f[1]})(?![\\p{L}])"), f[2])
        }
    }
    /** The request as the rules read it: "please" and its kind dropped, the other languages read in English (PlanReader), and the words that carry a
     *  job in that language (ask-words.tsv: video, background, shrink… in all nine) added in English, so nothing said is lost. */
    fun english(request: String): String {
        var t = " " + request.lowercase().replace("\u2019", "'") + " "
        for (w in lexicon) if (w.lang == "polite") t = w.rx.replace(t, " ")
        t = t.replace(Regex("^[\\s,.!?、，]+"), " ").trim()
        if (t.isEmpty()) return request
        // English keeps its own letters (a password or the words to write are exactly as typed): only the fillers go.
        if (concepts(request).isEmpty()) {
            var o = " $request "
            for (w in lexicon) if (w.lang == "polite") o = w.ci.replace(o, " ")
            val kept = o.trim(' ', ',', '.', '!', '?', '、', '，', '\n', '\t')
            return if (kept.isEmpty()) request else if (PlanReader.english(t) == t) spell(kept) else spell(PlanReader.english(t))
        }
        // Portuguese "no"/"na" are "in the": left untranslated they read as English "no" (25 Dec: "colocar senha no meu pdf" asked about a "no").
        val pt = langOf(t) == "pt"
        val base = PlanReader.english(t).let { b -> if (pt) b.split(" ").filter { it !in setOf("no", "na", "nos", "nas") }.joinToString(" ") else b }
        return (base + " " + concepts(request)).trim()
    }
    /** Only the English words for what the request names, in a language other than English (empty in English): the sentences and words are matched
     *  on these too, so a sentence half read into English still finds its tool. */
    private fun langOf(t0: String): String? {
        val t = " " + t0 + " "
        val han = t.any { it in '\u4E00'..'\u9FFF' }; val kana = t.any { it in '\u3040'..'\u30FF' }; val deva = t.any { it in '\u0900'..'\u097F' }
        return when { kana -> "ja"; deva -> "hi"; han -> "zh"; else -> lexicon.filter { it.lang !in setOf("ja", "zh", "hi", "polite") && it.rx.containsMatchIn(t) }
            .groupingBy { it.lang }.eachCount().let { n -> val top = n.values.maxOrNull() ?: 0
                if (top >= 2 || top >= 1 && (PlanReader.english(t.trim()) != t.trim() || ENGLISH.none { " $it " in t })) listOf("es", "fr", "de", "it", "pt").firstOrNull { n[it] == top } else null } }
    }
    fun concepts(request: String): String {
        var t = " " + request.lowercase().replace("\u2019", "'") + " "
        for (w in lexicon) if (w.lang == "polite") t = w.rx.replace(t, " ")
        t = " " + t.trim() + " "
        val han = t.any { it in '\u4E00'..'\u9FFF' }; val kana = t.any { it in '\u3040'..'\u30FF' }; val deva = t.any { it in '\u0900'..'\u097F' }
        val lang = langOf(t.trim()) ?: return ""
        return lexicon.filter { it.lang == lang && it.en.isNotEmpty() && it.rx.containsMatchIn(t) }.map { it.en }.distinct().joinToString(" ")
    }

    private val ENGLISH = listOf("the", "my", "this", "to", "and", "of", "is", "it", "for", "from", "with")
    /** Every word Tenzy knows a job by: what people say for each tool, and the tools' names. */
    private val known: Set<String> by lazy {
        (NearTools.said.values.flatten() + com.handytools.app.ui.SEARCHABLE.flatMap { listOf(it.name) + it.keywords })
            .flatMap { it.lowercase().split(Regex("[^\\p{L}\\p{N}]+")) }.filter { it.length >= 4 }.toSet()
    }
    /** A slip of the fingers in a word Tenzy knows ("troch", "rnigtone", "vidoe") is read as that word, when only one word is that close.
     *  Words it doesn't know stay as they are (names, places, passwords); a word in the person's own casing is kept. */
    fun spell(text: String): String = text.split(" ").joinToString(" ") { w ->
        val low = w.lowercase(); if (low.length < 4 || low in known || low.any { !it.isLetter() } || w != low) return@joinToString w
        val slips = if (low.length <= 5) 1 else 2
        val near = known.filter { kotlin.math.abs(it.length - low.length) <= slips }.map { it to MeaningSearch.distance(it, low) }.filter { it.second <= slips }
        val best = near.minOfOrNull { it.second } ?: return@joinToString w
        near.filter { it.second == best }.map { it.first }.singleOrNull() ?: w
    }
    private val kept = LinkedHashMap<String, List<String>>()
    /** The quick first answer while typing skips Ask (the full one follows a moment later, off the main thread). */
    val quick: ThreadLocal<Boolean> = ThreadLocal.withInitial { false }
    /** Tool routes in the order search shows them. */
    @Synchronized fun order(request: String): List<String> = if (quick.get()) emptyList() else kept.getOrPut(request) {
        if (kept.size > 100) kept.clear()
        val a = SafetyLimits.without { understand(request) }; (listOfNotNull(a.best) + a.others).filter { it.kind == Kind.TOOL }.map { it.id }
    }

    fun hits(q: String, flows: List<Chain>): List<MeaningSearch.Hit> {
        val docs = SEARCHABLE.map { MeaningSearch.Doc(it.route, MeaningSearch.Kind.TOOL, listOfNotNull(HomeShelves.jobName(it.route), it.name).distinct().joinToString(" "), it.blurb, it.keywords) } +
            flows.map { c -> MeaningSearch.Doc(c.id, MeaningSearch.Kind.FLOW, c.name, c.steps.joinToString(" ") { it.block.name.lowercase().replace('_', ' ') }, emptyList()) }
        return MeaningSearch.rank(q, docs, MeaningSearch::synonyms)
    }

    /** The "Tell the developer" e-mail body: what was asked and what isn't in Tenzy yet. */
    fun tellBody(asked: String, missing: List<String>): String = "I asked Tenzy: $asked\n\nWhat it can't do yet: " + (if (missing.isEmpty()) "(the whole request)" else missing.joinToString(", "))
}

/**
 * On a phone with Gemini Nano (OnDeviceAI), the model looks at the few tools Tenzy found and says which fits the words best. It only reorders those
 * few: it never adds a tool and never overrules a tool the rules are sure of. On any other phone, or when it's slow or unsure, the order stays.
 * The same as the iPhone's Ask.judge. [standIn] lets tests play the model.
 */
object AskJudge {
    @Volatile var standIn: (suspend (String, List<String>) -> Int?)? = null
    suspend fun judge(request: String, ids: List<String>): List<String> {
        if (ids.size < 2) return ids
        val names = ids.map { id -> com.handytools.app.ui.SEARCHABLE.firstOrNull { it.route == id }?.let { "${com.handytools.app.ui.HomeShelves.jobName(id) ?: it.name}: ${it.blurb}" } ?: id }
        val pick = standIn?.invoke(request, names) ?: com.handytools.app.tools.ai.OnDeviceAI.ask(
            "You pick the one app tool that best does what a person asked. Answer with the number only.",
            "They asked: ${request.take(300)}\n\nTools:\n" + names.mapIndexed { i, n -> "${i + 1}. $n" }.joinToString("\n") + "\n\nNumber:", 4_000)
            ?.firstOrNull { it.isDigit() }?.digitToInt()?.minus(1)
        if (pick == null || pick !in ids.indices || pick == 0) return ids
        return listOf(ids[pick]) + ids.filterIndexed { i, _ -> i != pick }
    }
}
