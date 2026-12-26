package com.handytools.app.tools.untangle

/**
 * What someone typed into Plan My Day mainly is, read from the words alone (the iPhone's ThinkBrain.kind). A worry,
 * a decision, a question or a message to someone isn't a to-do list: Plan My Day hands it to Think it through
 * instead of chopping it into 20-minute "tasks". Pure, so a JVM test holds it.
 */
object ThinkKind {
    enum class Kind { JUDGE, MESSAGE, PLACES, ESTIMATE, DECISION, RECIPE, PREP, QUESTION, WORRY, IDEA, TASKS }

    private fun has(t: String, pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(t)
    private fun count(t: String, words: List<String>) = words.count { has(t, "\\b$it") }

    val worryWords = listOf("overwhelm", "stress", "anxious", "anxiety", "worried", "worry", "scared", "afraid", "panic", "lonely",
        "sad", "depress", "exhausted", "burn(t|ed)? ?out", "can'?t cope", "too much", "falling apart", "hopeless",
        "debt", "losses", "lost money", "broke\\b", "bills?\\b", "behind on", "loan", "margin", "overdraft", "bankrupt",
        "laid off", "fired", "divorce", "break ?up", "grief", "lfe\\b", "life\\b", "money", "stuck", "failing", "mess\\b")
    val taskVerbs = listOf("call", "buy", "email", "pick up", "drop off", "finish", "book", "clean", "pay", "send", "schedule", "fix",
        "order", "return", "cook", "wash", "file", "submit", "renew", "cancel", "meet", "write", "pack", "gym", "groceries")

    /** Several short items, one per line or three or more between commas or semicolons, or said to be a list. */
    fun looksLikeList(t: String): Boolean {
        if (has(t, "^(to ?do|todo|my list|list:|things to do)")) return true
        val lines = t.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size >= 2 && lines.all { it.split(" ").size <= 10 }) return true
        val parts = t.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        return parts.size >= 3 && parts.all { it.split(" ").size <= 7 }
    }

    fun kind(raw: String, isPlaces: (String) -> Boolean = { false }): Kind {
        val t = raw.trim()
        if (has(t, "(how does (this|it|that) (sound|come across|read|land)|what does (this|she|he|it|that|they) (mean|really mean)|is (this|it|that) (rude|ok|okay|passive|mean|too much|harsh)|(is|are) (he|she|they|my \\w+) (mad|upset|angry|annoyed|annoyed with me)|read between the lines|what'?s the tone|judge (this|the tone))")
            || has(t, "\\b(he|she|they|my (boss|manager|partner|wife|husband|friend|mum|mom|dad|landlord|client)) (said|wrote|texted|replied|messaged|sent)\\b.{0,20}[:\"“]")) return Kind.JUDGE
        if (has(t, "^(please\\s+)?(help me\\s+)?(re-?word|rewrite|rephrase|reply to|respond to|make (this|it) (sound|more|less|shorter|nicer|polite)|fix (this|my) (message|email|text)|(write|draft) (a|an|me a|me an|my) (message|email|text|note|reply|apology|thank ?you|complaint|resignation|condolence))")
            || has(t, "^(hi|hey|hello|dear)\\b.{25,}")) return Kind.MESSAGE
        if (isPlaces(t)) return Kind.PLACES
        if (has(t, "^how long (will|does|would|should|do|might)|\\bhow long (it|this|that) (will|would)? ?take|\\bestimate (how long|the time)|\\bhow much time\\b")) return Kind.ESTIMATE
        if (has(t, "\\bshould i\\b|\\bor not\\b|\\bvs\\.?\\b|\\bversus\\b|which (one|is better|should)|\\bdecid|\\bchoose between\\b|\\bworth it\\b|\\bpros and cons\\b")) return Kind.DECISION
        if (has(t, "(what (can|should) i (cook|make)|recipe|dinner (idea|with)|i have .*(eggs|chicken|rice|pasta|potato|tofu|beans|spinach|onion))")) return Kind.RECIPE
        if (has(t, "(getting ready|prepare|prep for|packing for|before (my|the) (interview|appointment|trip|meeting|surgery|exam)|first day|checklist for)")) return Kind.PREP
        val worry = count(t, worryWords)
        val doing = has(t, "\\b(" + taskVerbs.joinToString("|") + ")\\b")
        val asking = has(t, "\\?\\s*$") || has(t, "^(what|why|how|when|who|where|explain|is it|are|can|does|do)\\b")
        if (asking && worry < 3) return Kind.QUESTION
        if (worry >= 2 || (worry == 1 && !doing)) return Kind.WORRY
        if (asking) return Kind.QUESTION
        if (has(t, "\\b(idea|brainstorm|plan (a|an|my)|start (a|an)|launch|name for)\\b")) return Kind.IDEA
        val words = t.split(" ").filter { it.isNotEmpty() }.size
        val startsWithVerb = has(t, "^(" + taskVerbs.joinToString("|") + ")\\b")
        return if (looksLikeList(t) || count(t, taskVerbs) >= 2 || (words <= 8 && startsWithVerb)) Kind.TASKS else Kind.QUESTION
    }

    /** Plan My Day hands these to Think it through (the iPhone's: worry, decision, question, message). */
    fun forThinking(k: Kind) = k == Kind.WORRY || k == Kind.DECISION || k == Kind.QUESTION || k == Kind.MESSAGE
}

/** Text handed from one page to Think it through, picked up once when it opens. */
object ThinkSeed {
    @Volatile var text: String? = null
    fun take(): String? = text.also { text = null }
}
