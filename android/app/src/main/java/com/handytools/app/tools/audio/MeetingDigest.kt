package com.handytools.app.tools.audio

import kotlin.math.ln

/**
 * The written part of Meeting Notes, ported from the iPhone's MeetingDigest: the transcript cleaned of filler, then a
 * headline, 3–5 key points, the decisions and a tight to-do list (task, who, by when), and a crisp follow-up email made
 * from those — never from the raw transcript. The phone's own model does the reading when it has one (map each part,
 * then merge); every phone has the strict built-in engine. Pure and unit-tested.
 */
object MeetingDigest {
    enum class Engine { ON_DEVICE, BUILT_IN }

    data class Action(val task: String, val owner: String? = null, val due: String? = null) {
        /** "Send the revised deck — Sam · by Friday" */
        val line: String get() {
            val tail = listOfNotNull(owner, due?.let { "by $it" })
            return if (tail.isEmpty()) task else task + " — " + tail.joinToString(" · ")
        }
    }

    data class Result(val headline: String, val points: List<String>, val decisions: List<String>, val actions: List<Action>, val engine: Engine)

    // ---------------------------------------------------------------- words and sentences

    fun words(s: String): List<String> = Regex("[\\p{L}\\p{N}']+").findAll(s.lowercase()).map { it.value.trim('\'') }.filter { it.isNotEmpty() }.toList()

    /** Sentences, split at . ! ? and line breaks (a transcript with no stops is cut every ~25 words so it still reads). */
    fun sentences(text: String): List<String> {
        val out = ArrayList<String>()
        for (raw in Regex("(?<=[.!?])\\s+|\\n+").split(text)) {
            val s = raw.trim(); if (s.isEmpty()) continue
            val w = s.split(Regex("\\s+"))
            if (w.size > 45 && !s.contains(Regex("[.!?]\\s"))) w.chunked(25).forEach { out += it.joinToString(" ") } else out += s
        }
        return out
    }

    private val fillerPhrases = listOf("you know", "i mean", "sort of", "kind of", "like,", "um", "uh", "erm", "hmm", "mhm", "mm-hmm", "uh-huh",
        "basically", "literally", "actually,", "so yeah", "yeah yeah", "okay okay", "right right")

    /** Takes the filler out of spoken text without changing what was said. */
    fun clean(s: String): String {
        var t = " " + s.replace('’', '\'') + " "
        for (f in fillerPhrases) t = t.replace(Regex("(?i)(?<=[\\s,.])" + Regex.escape(f) + "(?=[\\s,.!?])[,]?"), "")
        t = t.replace(Regex("(?i)\\b(\\w+)( \\1\\b)+"), "$1")
        t = t.replace(Regex("\\s+,"), ",").replace(Regex(",\\s*,"), ",").replace(Regex("\\s{2,}"), " ").trim()
        t = t.replace(Regex("^[,.\\s]+"), "")
        return t.replaceFirstChar { it.uppercase() }
    }

    private val smallTalk = Regex("(?i)^(ok(ay)?|yeah|yes|no|sure|right|cool|great|thanks?( you)?|thank you( all| everyone| everybody)?|bye( guys| all| everyone)?|hi( all| everyone| guys)?|hello|good (morning|afternoon)|sounds good|perfect|got it|alright|all right)[.!,]?( (thanks|thank you|bye|guys|everyone|everybody|all))*[.!]?$")
    private val weak = setOf("yeah", "okay", "gonna", "wanna", "thing", "things", "stuff", "whatever", "really", "maybe", "something", "anything", "everything", "know", "mean", "said", "says", "say", "think", "guess", "well", "good", "right", "sure", "kinda", "sorta")
    private val stop = setOf("the", "a", "an", "and", "or", "but", "so", "to", "of", "in", "on", "at", "for", "with", "is", "are", "was", "were", "be", "been", "it", "its", "it's", "this", "that", "these", "those", "i", "we", "you", "he", "she", "they", "me", "us", "them", "my", "our", "your", "their", "his", "her", "will", "would", "can", "could", "should", "do", "does", "did", "have", "has", "had", "just", "not", "no", "yes", "if", "then", "than", "there", "here", "what", "when", "where", "who", "how", "why", "all", "some", "any", "about", "from", "by", "as", "up", "out", "also", "very", "too", "get", "got", "go", "going", "i'm", "we're", "you're", "that's", "don't", "i'll", "we'll", "let's")

    /** Filler, small talk or a fragment — never a point or a to-do. */
    fun isNoise(sentence: String): Boolean {
        val c = clean(sentence).trim(' ', '.', '!', '?', ',')
        if (c.isEmpty() || smallTalk.matches(c)) return true
        return contentWords(c).size < 4
    }

    fun contentWords(s: String): List<String> = words(s).filter { it !in weak && it !in stop }

    /** Cuts the cleaned transcript into parts of about [words] words, at sentence ends. */
    fun chunks(text: String, words: Int = 850): List<String> {
        val out = ArrayList<String>(); var cur = ArrayList<String>(); var n = 0
        for (s in sentences(text)) {
            val w = s.split(' ').size
            if (n + w > words && cur.isNotEmpty()) { out += cur.joinToString(" "); cur = ArrayList(); n = 0 }
            cur += s; n += w
        }
        if (cur.isNotEmpty()) out += cur.joinToString(" ")
        return out
    }

    // ---------------------------------------------------------------- reading the model's notes

    data class Notes(val headline: String? = null, val points: List<String> = emptyList(), val decisions: List<String> = emptyList(), val actions: List<Action> = emptyList())

    fun parse(out: String): Notes {
        var h: String? = null; val p = ArrayList<String>(); val d = ArrayList<String>(); val a = ArrayList<Action>()
        for (raw in out.lines()) {
            val line = raw.trim(' ', '*', '-', '•', '\t')
            val colon = line.indexOf(':'); if (colon < 0) continue
            val key = line.substring(0, colon).uppercase().trim()
            val value = line.substring(colon + 1).trim()
            if (value.isEmpty() || value.uppercase() == "NONE") continue
            when (key) {
                "HEADLINE", "TOPIC" -> h = value.trim(' ', '.')
                "POINT", "SUMMARY" -> p += sentence(value)
                "DECISION" -> d += sentence(value)
                "ACTION", "TODO", "TO-DO" -> action(value)?.let { a += it }
            }
        }
        return Notes(h, p, d, a)
    }

    /** "Send the deck | Sam | Friday" → Action. A dash or "none" means not said. */
    fun action(value: String): Action? {
        val parts = value.split('|').map { it.trim() }
        val task = sentence(parts[0], period = false)
        if (task.split(' ').size < 2) return null
        fun field(i: Int): String? {
            if (parts.size <= i) return null
            val v = parts[i].trim(' ', '.', '-', '–', '—')
            return if (v.isEmpty() || v.lowercase() in setOf("none", "n/a", "unknown", "unspecified", "not said", "tbd", "anyone", "someone")) null else v
        }
        return Action(task, field(1), field(2))
    }

    private fun sentence(s: String, period: Boolean = true): String {
        var t = s.trim(' ', '"', '\'').replaceFirstChar { it.uppercase() }
        if (period && t.isNotEmpty() && t.last() !in ".!?…") t += "."
        if (!period) t = t.trim('.')
        return t
    }

    // ---------------------------------------------------------------- merging

    fun similarity(a: String, b: String): Double {
        val x = contentWords(a).toSet(); val y = contentWords(b).toSet()
        if (x.isEmpty() || y.isEmpty()) return if (a.lowercase() == b.lowercase()) 1.0 else 0.0
        return (x intersect y).size.toDouble() / (x union y).size
    }

    /** Same task said twice → kept once (keeping whichever knows who and when). */
    fun dedupeActions(actions: List<Action>, limit: Int = 60): List<Action> {
        val out = ArrayList<Action>()
        for (a in actions) {
            val i = out.indexOfFirst { similarity(it.task, a.task) >= 0.5 }
            if (i >= 0) out[i] = out[i].copy(owner = out[i].owner ?: a.owner, due = out[i].due ?: a.due) else out += a
        }
        return out.take(limit)
    }

    fun dedupeLines(lines: List<String>, limit: Int): List<String> {
        val out = ArrayList<String>()
        for (l in lines) if (out.none { similarity(it, l) >= 0.5 }) out += l
        return out.take(limit)
    }

    // ---------------------------------------------------------------- the phone's own model

    const val MAP = "You turn one part of a meeting transcript into notes. The transcript is speech-to-text, so ignore filler, small talk, greetings, goodbyes and false starts. Write short, plain English.\n" +
        "Reply only with lines in exactly these forms:\nPOINT: <one key fact, update, question or problem that was discussed — under 20 words>\nDECISION: <something the group agreed or decided>\n" +
        "ACTION: <task, starting with a verb> | <who will do it, or -> | <deadline as said, or ->\nAt most 4 POINT lines. A DECISION only when something was clearly agreed. An ACTION only for a clear commitment or request that someone will do something — never for things merely mentioned. If nothing qualifies, reply NONE."
    const val REDUCE = "You write the final notes of a meeting from notes taken part by part, in order. Merge repeats, keep what matters most, write short plain English.\n" +
        "Reply only with lines in exactly these forms:\nHEADLINE: <what the meeting was about, under 12 words>\nPOINT: <the 3 to 5 most important things discussed, most important first, under 20 words each>\n" +
        "DECISION: <each decision that was made, if any>\nACTION: <task, starting with a verb> | <who, or -> | <deadline, or ->\nACTION lines for every real commitment, and only those, merged when they are the same task."

    private fun lines(n: Notes) = n.points.map { "POINT: $it" } + n.decisions.map { "DECISION: $it" } + n.actions.map { "ACTION: ${it.task} | ${it.owner ?: "-"} | ${it.due ?: "-"}" }

    fun chunkLines(lines: List<String>, words: Int): List<List<String>> {
        val out = ArrayList<List<String>>(); var cur = ArrayList<String>(); var n = 0
        for (l in lines) { val w = l.split(' ').size; if (n + w > words && cur.isNotEmpty()) { out += cur; cur = ArrayList(); n = 0 }; cur += l; n += w }
        if (cur.isNotEmpty()) out += cur
        return out
    }

    /** Map every part, then merge. Null when the model can't run (the caller uses [builtIn]). */
    suspend fun onDevice(transcript: String, ask: suspend (String, String) -> String?, progress: (Int, Int) -> Unit): Result? {
        val parts = chunks(clean(transcript)); if (parts.isEmpty()) return null
        val notes = ArrayList<Notes>()
        for ((i, p) in parts.withIndex()) { progress(i + 1, parts.size + 1); ask(MAP, p)?.let { notes += parse(it) } }
        if (notes.isEmpty()) return null
        progress(parts.size + 1, parts.size + 1)
        var ls = notes.flatMap { lines(it) }
        var merged: Notes? = null
        repeat(3) {
            if (merged != null) return@repeat
            val next = chunkLines(ls, 900).mapNotNull { g -> ask(REDUCE, g.joinToString("\n"))?.let { parse(it) } }
            if (next.isEmpty()) return@repeat
            if (next.size == 1) merged = next[0] else ls = next.flatMap { lines(it) }
        }
        val m = merged ?: Notes(null, notes.flatMap { it.points }, notes.flatMap { it.decisions }, notes.flatMap { it.actions })
        val points = dedupeLines(m.points, 5)
        if (points.isEmpty() && m.actions.isEmpty()) return null
        return Result(m.headline ?: headline(transcript), points, dedupeLines(m.decisions, 20), dedupeActions(m.actions), Engine.ON_DEVICE)
    }

    // ---------------------------------------------------------------- built in (every phone)

    fun builtIn(transcript: String): Result {
        val sents = sentences(transcript).map { clean(it) }.filter { !isNoise(it) }
        // "I'll send the budget to Priya" is short, and still a promise: only small talk is left out here.
        val all = sentences(transcript).map { clean(it) }.filter { s -> !smallTalk.matches(s.trim(' ', '.', '!', '?', ',')) }
        return Result(headline(transcript), keyPoints(sents), decisions(all), commitments(all), Engine.BUILT_IN)
    }

    private val notTopics = setOf("meeting", "time", "today", "week", "call", "people", "guys", "point", "part", "kind", "sort", "way", "lot", "yeah", "okay", "need", "want", "make", "take", "look", "come", "going", "doing", "done", "thanks", "great", "next")

    /** "About: installation, operator screen, notifications" — the words talked about most (no tagger on Android: the most frequent content words). */
    fun headline(text: String): String {
        val freq = HashMap<String, Int>()
        for (w in contentWords(text)) if (w.length > 3 && w !in notTopics && !w.all { it.isDigit() }) freq[w] = (freq[w] ?: 0) + 1
        val top = freq.entries.filter { it.value >= 2 }.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(3).map { it.key }
        return if (top.isEmpty()) "Meeting notes" else "About: " + top.joinToString(", ")
    }

    /** The sentences that carry the meeting: most typical content, spread over the beginning, middle and end, never two alike. */
    fun keyPoints(sents: List<String>, limit: Int = 4): List<String> {
        if (sents.isEmpty()) return emptyList()
        val df = HashMap<String, Int>()
        for (s in sents) for (w in contentWords(s).toSet()) df[w] = (df[w] ?: 0) + 1
        data class Scored(val i: Int, val s: String, val score: Double)
        val scored = sents.mapIndexed { i, s ->
            val ws = contentWords(s)
            if (ws.size < 5) Scored(i, s, 0.0) else {
                val central = ws.sumOf { ln(1.0 + (df[it] ?: 0)) } / ws.size
                Scored(i, s, central * (if (ws.size > 30) 0.7 else 1.0) * (if (s.endsWith("?")) 0.6 else 1.0))
            }
        }
        val picked = ArrayList<Pair<Int, String>>()
        for (t in 0 until 3) scored.filter { it.i * 3 / maxOf(1, sents.size) == t }.maxByOrNull { it.score }?.takeIf { it.score > 0 }?.let { picked += it.i to it.s }
        for (c in scored.sortedByDescending { it.score }) {
            if (picked.size >= limit || c.score <= 0) break
            if (picked.none { it.first == c.i || similarity(it.second, c.s) >= 0.4 }) picked += c.i to c.s
        }
        return picked.sortedBy { it.first }.take(limit).map { shorten(it.second) }
    }

    /** Keeps a point to about 30 words, at a clause break where it can. */
    fun shorten(s: String, words: Int = 30): String {
        val ws = s.split(' ')
        if (ws.size <= words) return sentence(s)
        var cut = ws.take(words).joinToString(" ")
        Regex("[,;:—–] [^,;:—–]*$").find(cut)?.let { if (it.range.first > 40) cut = cut.substring(0, it.range.first) }
        return sentence(cut.trim(' ', ',', ';', ':') + "…", period = false)
    }

    private val decisionWords = Regex("(?i)\\b(we (agreed|decided|'?re going with|will go with)|let'?s go with|decision is|we'?ll go with|agreed to|final(ly)? decided)\\b")
    fun decisions(sents: List<String>): List<String> = dedupeLines(sents.filter { decisionWords.containsMatchIn(it) }.map { shorten(it) }, 20)

    private val actionVerbs = setOf("do", "send", "share", "email", "call", "review", "update", "schedule", "book", "set", "fix", "finish", "prepare", "draft", "write", "create", "build", "test", "check", "confirm", "follow", "start", "deliver", "submit", "file", "order", "buy", "pay", "invite", "ask", "talk", "meet", "look", "add", "remove", "change", "move", "plan", "organize", "organise", "get", "put", "make", "sort", "finalize", "finalise", "approve", "sign", "publish", "deploy", "release", "ship", "upload", "document", "rebase", "merge", "push", "investigate", "find", "reach", "loop", "circle", "contact", "arrange", "complete", "cancel", "clean", "post", "print", "renew", "register", "install", "configure", "migrate", "present", "demo", "run", "work")
    private const val LEAD = "(?:^|[,;:] |\\b(?i:so|and|then|but|now|okay|yeah) )"
    private val commitment = Regex(LEAD + "(?<who>[Ii]|[Ww]e|[Yy]ou|[A-Z][a-z]+(?: [A-Z][a-z]+)?)(?i:'ll| will| need to| needs to| have to| has to| should| must|'re going to| are going to| is going to|'m going to| am going to)\\s+(?<rest>[^,;]+)")
    private val request = Regex(LEAD + "(?i:can|could|would) (?<who>you|[A-Z][a-z]+) (?:please )?(?<rest>[^,;?]+)")
    private val lets = Regex(LEAD + "(?i:let'?s|please|action item[:,]?|remember to|don'?t forget to) (?<rest>[^,;]+)")
    private val notPeople = setOf("this", "that", "it", "there", "which", "what", "he", "she", "they", "everybody", "everyone", "somebody", "someone", "nobody", "then", "yeah", "okay", "so", "and", "but", "now", "here", "who", "whoever", "anyone", "anybody")
    private val dueWords = Regex("(?i)\\b(?:by |before |on |until |next |this )?(today|tonight|tomorrow|monday|tuesday|wednesday|thursday|friday|saturday|sunday|next week|this week|end of (?:the )?(?:day|week|month)|eod|eow|\\d{1,2}(?:st|nd|rd|th)? of \\w+|(?:january|february|march|april|may|june|july|august|september|october|november|december) \\d{1,2})\\b")
    private val notActions = Regex("(?i)\\b(drop (?:off )?(?:another|the) call|hop off|jump off|talk to you|see you|have a (?:good|great|wonderful)|let me know if|i guess|whatever|if you want|you know what i mean)\\b")

    /** Real commitments and requests, rewritten to start with the verb, with who and when where it was said. */
    fun commitments(sents: List<String>, limit: Int = 60): List<Action> {
        val out = ArrayList<Action>()
        for (s in sents) {
            val t = s.trim(' ', '.', '!')
            if (notActions.containsMatchIn(t)) continue
            var who: String? = null; var rest: String? = null
            for (p in listOf(commitment, request, lets)) {
                val m = p.findAll(t).lastOrNull() ?: continue
                val before = t.substring(maxOf(0, m.range.first - 14), m.range.first).lowercase()
                if (Regex("\\b(maybe|probably|might|perhaps|possibly)\\b").containsMatchIn(before)) break
                rest = m.groups["rest"]?.value
                who = runCatching { m.groups["who"]?.value }.getOrNull()
                break
            }
            var task = rest ?: continue
            if (who != null && who.lowercase() in notPeople) continue
            if (Regex("(?i)^(?:maybe|probably|possibly|just|kind of|sort of)\\b").containsMatchIn(task)) continue
            task = task.replace(Regex("(?i)^(?:also|then|go ahead and|try to|start to|be able to)\\s+"), "")
            val first = task.split(' ').firstOrNull()?.lowercase() ?: continue
            if (first !in actionVerbs) continue
            if (t.endsWith("?") && who?.lowercase() != "you" && who?.firstOrNull()?.isUpperCase() != true) continue
            var due: String? = null
            dueWords.find(task)?.let { m ->
                due = m.value.replace(Regex("(?i)^(by|before|on|until) "), "")
                task = task.removeRange(m.range)
            }
            task = task.replace(Regex("\\s{2,}"), " ").trim(' ', ',', '.')
            task = task.replace(Regex("(?i)\\s+(?:for|by|on|before|until|in|at|to|from)$"), "")
            val ws = task.split(' ')
            if (ws.size < 2) continue
            if (ws.size > 16) task = ws.take(16).joinToString(" ") + "…"
            val owner = when (who?.lowercase()) { null -> null; "i" -> "Me"; "we" -> "Us"; "you" -> null; else -> who }
            out += Action(sentence(task, period = false), owner, due?.let { sentence(it, period = false) })
        }
        return dedupeActions(out, limit)
    }

    /** The people to address: those who took on a task by name (never invented). */
    fun people(r: Result): List<String> = r.actions.mapNotNull { it.owner }.filter { it != "Me" && it != "Us" }.distinct().take(4)

    // ---------------------------------------------------------------- the email

    /** A crisp follow-up: what we covered (3 points at most), what we decided, and next steps with who and when. */
    fun email(r: Result, people: List<String>, meeting: String): Pair<String, String> {
        val topic = if (r.headline.startsWith("About: ")) r.headline.removePrefix("About: ") else r.headline
        val subject = "Recap: " + if (topic.isEmpty() || topic == "Meeting notes") meeting else topic
        val b = StringBuilder()
        b.append(if (people.isEmpty()) com.handytools.app.I18n.t("Hi all,") else "Hi " + people.take(3).joinToString(", ") + ",").append("\n\n")
        b.append(com.handytools.app.I18n.t("Thanks for today. A quick recap:\n"))
        for (p in r.points.take(3)) b.append("\n• ").append(p)
        if (r.decisions.isNotEmpty()) { b.append(com.handytools.app.I18n.t("\n\nWe agreed:\n")); for (d in r.decisions.take(3)) b.append("\n• ").append(d) }
        if (r.actions.isEmpty()) b.append(com.handytools.app.I18n.t("\n\nNo action items came up — reply if I missed one."))
        else {
            b.append(com.handytools.app.I18n.t("\n\nNext steps:\n"))
            for (a in r.actions) {
                var l = "\n• "
                val o = a.owner
                l += if (o != null && o != "Us") (if (o == "Me") "I'll " + a.task.replaceFirstChar { it.lowercase() } else "$o: ${a.task}") else a.task
                a.due?.let { l += " — by $it" }
                b.append(l)
            }
            b.append(com.handytools.app.I18n.t("\n\nLet me know if I missed anything."))
        }
        b.append("\n\nBest,")
        return subject to b.toString()
    }
}
